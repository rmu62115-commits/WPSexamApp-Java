package cn.campus.exam;

import com.fasterxml.jackson.databind.JsonNode;
import java.awt.*;
import java.awt.event.*;
import java.nio.file.*;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.*;
import javax.swing.*;
import javax.swing.Timer;
import static cn.campus.exam.OfflineAttempt.Phase.*;
import static cn.campus.exam.OfflineUi.*;

/** Windows student application. All file operations, grading and network I/O run outside the EDT. */
public final class OfflineClient {
    private static final DateTimeFormatter CLOCK=DateTimeFormatter.ofPattern("HH:mm:ss").withZone(ZoneId.systemDefault());
    private static final DateTimeFormatter DATE=DateTimeFormatter.ofPattern("MM-dd HH:mm").withZone(ZoneId.systemDefault());
    private final JFrame frame=new JFrame("WPS 技能考核   /   学生端");
    private final OfflineVault vault;
    private final java.util.List<OfflineAttempt> jobs=new CopyOnWriteArrayList<>();
    private final ScheduledExecutorService local=worker("exam-files"), uploads=worker("exam-upload"), web=worker("exam-login");
    private final JLabel status=text("",13,MUTED,false);
    private final JTextField number=field(""), name=field(""), server;
    private final JLabel queue=text("",13,MUTED,false);
    private final JLabel timer=text("",31,BLUE,true), summary=text("",13,MUTED,false);
    private final JPanel page=pane(new BorderLayout());
    private OfflineAttempt current;
    private JDialog compact;
    private TaskPanel instructions;
    private OfflineAttempt.Phase displayed;
    private volatile OfflineApi api;
    private final ScheduledExecutorService link=worker("exam-realtime");
    private JsonNode user;
    private boolean busy;
    private int revision, unreadable;
    private long poll;
    private boolean listing;
    private final Set<Long> received=new HashSet<>();

    public static void main(String[] args) {
        String address=Arrays.stream(args).filter(x->x.startsWith("http://")||x.startsWith("https://"))
                .findFirst().orElseGet(()->{
                    String preset=ClientUpdate.configured(ClientUpdate.activeConfigDir());
                    return preset.isEmpty()?ClientUpdate.demo():preset;
                });
        System.setProperty("java.awt.headless","false");
        SwingUtilities.invokeLater(()->{
            try {
                for (String key : new String[]{"OptionPane.messageFont","OptionPane.buttonFont","FileChooser.font","Label.font","Button.font"})
                    UIManager.put(key,font(14,false));
                new OfflineClient(address,new OfflineVault(Path.of(System.getProperty("wps.client.dir","student-data"))));
            } catch (Exception e) {
                JOptionPane.showMessageDialog(null,message(e),"学生端无法启动",JOptionPane.ERROR_MESSAGE);
            }
        });
    }

    private static ScheduledExecutorService worker(String name) {
        return Executors.newSingleThreadScheduledExecutor(r->{
            Thread t=new Thread(r,name);
            t.setDaemon(true);
            return t;
        });
    }
    private OfflineClient(String address,OfflineVault vault) throws Exception {
        this.vault=vault;
        server=field(address);
        for (String id:vault.ids()) {
            try { jobs.add(OfflineAttempt.restore(vault,id)); }
            catch (Exception e) { unreadable++; }
        }
        jobs.sort(Comparator.comparingLong((OfflineAttempt j)->j.data.lastTime).reversed());
        frame.setDefaultCloseOperation(WindowConstants.DO_NOTHING_ON_CLOSE);
        frame.addWindowListener(new WindowAdapter() {
            @Override public void windowClosing(WindowEvent e) { close(); }
            @Override public void windowDeactivated(WindowEvent e) { onFocus("离开考试窗口"); }
            @Override public void windowActivated(WindowEvent e) { onFocus("回到考试窗口"); }
        });
        JPanel outer=new JPanel(new BorderLayout(14,14));
        outer.setBackground(BG);
        outer.setBorder(BorderFactory.createEmptyBorder(22,28,16,28));
        JPanel bar=pane(new BorderLayout());
        bar.add(text("WPS  /  校园技能考核",18,INK,true),BorderLayout.WEST);
        bar.add(queue,BorderLayout.EAST);
        outer.add(bar,BorderLayout.NORTH);
        outer.add(page);
        outer.add(status,BorderLayout.SOUTH);
        frame.setContentPane(outer);
        frame.setMinimumSize(new Dimension(860,670));
        frame.setSize(1040,742);
        frame.setLocationRelativeTo(null);
        login();
        frame.setVisible(true);
        local.execute(()->advance(true));
        local.scheduleWithFixedDelay(()->advance(false),1,1,TimeUnit.SECONDS);
        uploads.scheduleWithFixedDelay(this::sendAll,1,10,TimeUnit.SECONDS);
        new Timer(500,e->tick()).start();
        link.scheduleWithFixedDelay(this::keepOnline,15,15,TimeUnit.SECONDS);
        autoDiscover();
    }

    private void autoDiscover(){
        int version=revision;
        String initial=address();
        web.execute(()->{
            try{
                Path dir=ClientUpdate.writableConfigDir();
                if(!initial.isEmpty()&&ClientUpdate.adopt(dir,initial)){
                    SwingUtilities.invokeLater(()->{
                        if(version==revision&&!busy)info("已连接机房教师端："+initial,false);
                    });
                    return;
                }
                var found=ClientUpdate.discoverAll();
                if(found.size()==1&&ClientUpdate.adopt(dir,found.get(0))){
                    String url=found.get(0);
                    SwingUtilities.invokeLater(()->{
                        if(version==revision&&!busy){
                            if(address().equals(initial))server.setText(url);
                            info("已自动发现教师端并更新证书："+url,false);
                        }
                    });
                }else if(found.size()>1){
                    SwingUtilities.invokeLater(()->{
                        if(version==revision&&!busy)info("发现 "+found.size()+" 个机房服务，请点击“自动查找”选择本班教师机。",false);
                    });
                }else if(initial.isEmpty()){
                    String local=ClientUpdate.demo();
                    if(!local.isEmpty()&&ClientUpdate.adopt(dir,local)){
                        SwingUtilities.invokeLater(()->{
                            if(version==revision&&!busy&&address().isEmpty()){
                                server.setText(local);
                                info("已自动连接本机演示服务："+local,false);
                            }
                        });
                    }
                }
            }catch(Exception ignored){}
        });
    }

    private void keepOnline(){
        var session=api;
        if(session!=null)session.syncChannel(topic->SwingUtilities.invokeLater(()->{
            if(session!=api||!listing)return;
            poll=0;refresh();
        }));
    }
    private void discover(){
        work(web,"正在查找机房服务并获取证书…",()->{
            var addresses=ClientUpdate.discoverAll();
            if(addresses.size()==1){
                String url=addresses.get(0);
                if(ClientUpdate.adopt(ClientUpdate.writableConfigDir(),url))return java.util.List.of("ADOPTED",url);
            }
            return addresses;
        },addresses->{
            if(addresses.isEmpty()){info("没有收到教师端回应，可确认教师端已启动或手动填写学生端地址。",true);return;}
            if(addresses.size()==2&&"ADOPTED".equals(addresses.get(0))){
                server.setText(addresses.get(1));
                info("已自动发现并更新教师端地址与证书："+addresses.get(1),false);
                return;
            }
            Object chosen=JOptionPane.showInputDialog(frame,"请选择本班教师端地址，选定后将自动获取证书。","找到机房服务",
                    JOptionPane.QUESTION_MESSAGE,null,addresses.toArray(),addresses.get(0));
            if(chosen!=null){
                String url=chosen.toString();
                work(web,"正在核验并保存教师端证书…",()->{
                    if(!ClientUpdate.adopt(ClientUpdate.writableConfigDir(),url))
                        throw new java.io.IOException("所选地址不是有效的学生端服务");
                    return url;
                },verified->{
                    server.setText(verified);
                    info("已自动获取教师端证书："+verified,false);
                });
            }
        });
    }

    private void advance(boolean startup) {
        for (var job : jobs) if (job.running() || job.data.phase==SEALED) {
            job.tick(startup);
            if (job.data.phase==QUEUED) uploads.execute(this::sendAll);
        }
    }

    private void onFocus(String action) {
        OfflineAttempt job=current;
        if (job!=null && job.running()) local.execute(()->job.event(action));
    }

    private static String message(Throwable e) {
        return Objects.requireNonNullElse(e.getMessage(),"请检查文件、考试服务与网络后重试");
    }
    private void info(String value,boolean problem) {
        status.setForeground(problem?RED:MUTED);
        status.setText(value);
    }
    private void view(JPanel panel) {
        page.removeAll();
        page.add(panel);
        page.revalidate();
        page.repaint();
        frame.getRootPane().setDefaultButton(null);
        revision++;
        listing=false;
    }

    private <T> void work(Executor worker,String text,Callable<T> loader,Consumer<T> success) {
        if (busy) return;
        int version=revision;
        busy=true;
        info(text,false);
        worker.execute(()->{
            try {
                T value=loader.call();
                SwingUtilities.invokeLater(()->{
                    busy=false;
                    if (version==revision) { info(" ",false); success.accept(value); }
                });
            } catch (Exception e) {
                SwingUtilities.invokeLater(()->{
                    busy=false;
                    if (version==revision) info(message(e),true);
                });
            }
        });
    }

    private void login() {
        if (busy) return;
        current=null; api=null; user=null; received.clear();
        var panel=pane(new GridBagLayout());
        var split=card(new GridLayout(1,2,18,0),WHITE,18);
        split.setPreferredSize(new Dimension(780,478));
        split.add(welcome());
        JButton enter=button("连接并查看考试",true,this::signIn);
        JButton reconnect=button("离线恢复",false,this::recover);
        var location=pane(new BorderLayout(6,0));
        location.add(server);location.add(button("自动查找",false,this::discover),BorderLayout.EAST);
        location.setMaximumSize(new Dimension(Integer.MAX_VALUE,46));
        var form=col(text("学生登录",25,INK,true),gap(17),
                text("学生端地址",13,MUTED,true),gap(6),location,gap(13),
                text("学号",13,MUTED,true),gap(6),number,gap(13),
                text("姓名",13,MUTED,true),gap(6),name,gap(22),
                row(enter,reconnect),gap(13),text("恢复本机考试时也需填写原地址与身份。",13,MUTED,false));
        form.setBorder(BorderFactory.createEmptyBorder(13,9,9,12));
        split.add(form);
        panel.add(split);
        view(panel);
        frame.getRootPane().setDefaultButton(enter);
        info("本窗口仅供学生登录。启动时会自动查找教师端并获取证书，也可留空地址直接登录。",false);
        number.requestFocusInWindow();
    }

    private String address() { return server.getText().strip().replaceFirst("/+$",""); }
    private boolean validFields(boolean requireAddress) {
        if (name.getText().isBlank()||number.getText().isBlank()||(requireAddress&&address().isBlank())) {
            info(requireAddress?"请填写学生端地址、学号和姓名":"请填写学号和姓名",true);
            return false;
        }
        return true;
    }
    private Optional<OfflineAttempt> cached() {
        return jobs.stream().filter(j->j.matches(address(),number.getText().strip(),name.getText().strip()))
                .filter(j->j.data.phase!=SYNCED).min(Comparator.comparingInt(j->j.running()?0:1));
    }
    private void recover() {
        if (!busy && validFields(true)) cached().ifPresentOrElse(this::exam,
                ()->info("本机没有该身份的未完成或待同步考试。已同步的成绩可在网页端查看。",true));
    }
    private void signIn() {
        if (!validFields(false) || busy) return;
        if (!address().isEmpty() && cached().filter(OfflineAttempt::running).isPresent()) { recover(); return; }
        String a=address(),n=number.getText().strip(),s=name.getText().strip();
        work(web,a.isEmpty()?"正在自动查找机房教师端…":"正在连接教师端…",()->{
            OfflineApi conn=OfflineApi.connect(a);
            return Map.entry(conn,conn.login(n,s));
        },result->{
            api=result.getKey(); user=result.getValue();link.execute(this::keepOnline);
            uploads.execute(this::sendAll);
            server.setText(api.server);
            name.setText(user.path("name").asText());
            number.setText(user.path("username").asText());
            showExams();
        });
    }

    private void showExams(){
        if(busy)return;
        current=null;
        tasks(null);refresh();
    }
    static String delivery(JsonNode entry){
        return "DIRECT".equals(entry.path("mode").asText())?"点对点下发":"全班广播";
    }
    private void tasks(JsonNode entries) {
        JPanel box=pane(new BorderLayout(0,16));
        JPanel title=pane(new BorderLayout());
        title.add(text(user.path("name").asText()+"    /    "+user.path("clazz").asText()+"",19,INK,true));
        title.add(row(button("刷新考试",false,this::refresh),button("退出登录",false,this::logout)),BorderLayout.EAST);
        box.add(title,BorderLayout.NORTH);
        JPanel list=col();
        String notice="列表每 10 秒自动刷新。交卷后，教师端会返回回执和成绩。";
        if (entries==null || entries.isEmpty()) {
            addLine(list,text(entries==null?"正在加载…":"暂未收到考试，请保持登录。",16,MUTED,false));
        } else for (JsonNode entry:entries) {
            JPanel paper=card(new BorderLayout(10,6),WHITE,20);
            paper.setMaximumSize(new Dimension(Integer.MAX_VALUE,125));
            var latest=entry.path("myAttempt");
            String state=latest.path("status").asText();
            long examId=entry.path("id").asLong();
            long start=entry.path("startAt").asLong();
            long delay=(start-entry.path("now").asLong(System.currentTimeMillis())+999)/1000;
            boolean waiting=jobs.stream().anyMatch(j->j.data.phase!=SYNCED
                    && j.matches(address(),number.getText().strip(),name.getText().strip()) && j.data.exam==examId);
            boolean examClosed=entry.path("closed").asBoolean() && state.isEmpty();
            if(received.add(examId)&&state.isEmpty()&&!examClosed)
                notice="已收到"+delivery(entry)+"的考试《"+entry.path("title").asText()+"》。领取后开始计时。";
            String action=switch(state) {
                case "SUBMITTED" -> latest.path("score").asText()+" 分 · 教师已收卷";
                case "OVERDUE" -> "已超时";
                case "ACTIVE" -> "继续作答";
                default -> examClosed?"已停止开考":delay>0?DATE.format(Instant.ofEpochMilli(start))+" 开考":"领取试卷";
            };
            String line=delivery(entry)+"    ·    "+entry.path("bankName").asText()+"      "+entry.path("minutes").asInt()+" 分钟      "+
                    entry.path("total").asInt()+" 分";
            paper.add(col(text(entry.path("title").asText(),18,INK,true),gap(7),
                    text(line,14,BLUE,false),gap(4),text(entry.path("notice").asText(),13,MUTED,false)));
            boolean onWeb="WEB".equals(latest.path("clientMode").asText()) && !state.isEmpty() && !state.equals("SUBMITTED");
            JButton go=button(waiting?"等待回执":onWeb?"请返回原浏览器":action,true,()->start(entry));
            go.setEnabled(!onWeb && !waiting && !examClosed && !state.equals("SUBMITTED") && !state.equals("OVERDUE") && delay<=0);
            var right=pane(new GridBagLayout()); right.add(go);
            paper.add(right,BorderLayout.EAST);
            addLine(list,paper);
            addLine(list,gap(12));
        }
        var scroll=scroll(list,BG);
        if (page.getComponentCount()>0 && listing && page.getComponent(0) instanceof JPanel old) {
            for (var item:old.getComponents()) if (item instanceof JScrollPane prev) {
                Point position=prev.getViewport().getViewPosition();
                SwingUtilities.invokeLater(()->scroll.getViewport().setViewPosition(position));
            }
        }
        box.add(scroll);
        view(box); listing=true;
        info(notice,false);
    }

    private void refresh() {
        if (!listing || busy) return;
        poll=System.currentTimeMillis()+10000;
        work(web,"正在接收考试…",api::exams,this::tasks);
    }
    private void logout() {
        if (busy) return;
        if(api!=null)link.execute(api::signOut);
        name.setText(""); number.setText("");
        login();
    }

    private void start(JsonNode entry) {
        if (busy) return;
        listing=false;
        try {
            boolean choiceOnly=entry.path("modules").size()==1 && "CHOICE".equals(entry.at("/modules/0").asText());
            JFileChooser chooser=new JFileChooser(vault.root.toFile());
            chooser.setDialogTitle("选择存放位置，系统会新建一个专属作答文件夹");
            chooser.setFileSelectionMode(JFileChooser.DIRECTORIES_ONLY);
            if (!choiceOnly && chooser.showDialog(frame,"选择目录")!=JFileChooser.APPROVE_OPTION) return;
            Path base=choiceOnly?vault.root:chooser.getSelectedFile().toPath();
            String prompt=entry.path("title").asText()+"\n"+entry.path("notice").asText()
                    +"\n\n系统只收集新建作答文件夹内的文件、目录变化及考试窗口切换记录。"
                    +"\n请及时在 WPS 中保存文件，倒计时结束时自动封卷。"
                    +"\n同一场考试请只用一台设备，继续作答不会恢复其他设备上的文件。\n\n确认领取试卷并开始计时？";
            if(choiceOnly)prompt=entry.path("title").asText()+"\n"+entry.path("notice").asText()+
                "\n\n在窗口中直接答题。单选题选一项，多选题全部选对才得分。交卷后由教师服务自动评分。\n\n确认开始计时？";
            JTextArea detail=new JTextArea(prompt,10,36);
            detail.setLineWrap(true); detail.setEditable(false); detail.setFont(font(14,false));
            if (JOptionPane.showConfirmDialog(frame,new JScrollPane(detail),"开考确认",JOptionPane.OK_CANCEL_OPTION)!=JOptionPane.OK_OPTION)
                return;
            long id=entry.path("id").asLong();
            work(web,"正在下载并核验素材，请稍候…",()->{
                Path folder=choiceOnly?Files.createTempDirectory(base,"quiz-"):OfflineFiles.prepare(base,api.materials(id));
                try {
                    OfflineAttempt job=OfflineAttempt.create(vault,api.server,user,folder,api.start(id));
                    jobs.add(0,job);
                    return job;
                } catch (Exception e) {
                    deleteQuietly(folder);
                    throw e;
                }
            },this::exam);
        } finally { listing=true; poll=System.currentTimeMillis()+10000; }
    }

    private void exam(OfflineAttempt job) {
        restorePaper();
        current=job;
        var d=job.data;
        displayed=d.phase;
        boolean active=displayed==RUNNING;
        JPanel body=pane(new BorderLayout(18,0));
        JPanel left=card(new BorderLayout(0,12),WHITE,22);
        left.setPreferredSize(new Dimension(262,500));
        var top=col(text(d.name+"  /  "+d.clazz,15,INK,true),gap(7),text(d.number,13,MUTED,false),gap(26),
                text(active?"剩余作答时间":displayed==SYNCED?"教师端成绩":"本地初评",14,MUTED,true),
                gap(4),timer,gap(7),summary,gap(18),new JSeparator(),gap(18));
        boolean files=d.rules.stream().anyMatch(r->!Grader.choice(r));
        if (active && files) {
            JTextArea folder=new JTextArea(d.folder);
            folder.setEditable(false); folder.setLineWrap(true); folder.setForeground(INK); folder.setFont(font(13,false));
            folder.setBackground(BG); folder.setBorder(BorderFactory.createEmptyBorder(6,8,6,8));
            var path=scroll(folder,BG);
            path.setMaximumSize(new Dimension(Integer.MAX_VALUE,68)); path.setPreferredSize(new Dimension(214,68));
            addLine(top,text("专属作答文件夹",14,INK,true));
            addLine(top,gap(8)); addLine(top,path);
            addLine(top,gap(12));
            addLine(top,button("打开作答文件夹",false,()->open(job)));
            addLine(top,gap(12));
            addLine(top,button("立即保存快照",false,()->work(local,"正在保存…",()->{job.scan();return job;},j->{})));
            left.add(button("提交试卷",true,()->submit(job)),BorderLayout.SOUTH);
        } else if(active){
            addLine(top,text("单选题选择一项",14,INK,true));
            addLine(top,text("多选题需选对全部选项",14,MUTED,false));
            left.add(button("提交试卷",true,()->submit(job)),BorderLayout.SOUTH);
        } else {
            if (displayed==SYNCED) {
                addLine(top,text(d.late?"延迟送达，教师端已收卷":"教师端已收卷并记录成绩",14,GREEN,true));
                addLine(top,gap(12)); addLine(top,text("交卷回执  #"+d.attempt,13,MUTED,false));
            } else if (displayed==QUEUED) {
                addLine(top,text("点对点回传，等待教师端确认",14,BLUE,true));
                addLine(top,gap(12)); addLine(top,button("立即重试",false,()->uploads.execute(this::sendAll)));
            }
            left.add(api!=null?button("返回考试列表",true,this::showExams):button("返回登录",false,this::logout),BorderLayout.SOUTH);
        }
        left.add(top,BorderLayout.NORTH);
        body.add(left,BorderLayout.WEST);
        JPanel right=card(new BorderLayout(0,16),WHITE,22);
        var title=pane(new BorderLayout(12,0));
        if(active && files)title.add(button("缩小题目",false,()->compactPaper(job)),BorderLayout.EAST);
        title.add(col(text(d.title,20,INK,true),gap(8),text(d.rules.size()+" 个评分点    /    满分 "+job.total()
                +" 分    /    "+(active?(files?"请完成全部题目并保存文件":"请直接勾选答案"):"逐项得分及扣分原因"),13,MUTED,false)));
        right.add(title,BorderLayout.NORTH);
        right.add(scroll(paper(job,local),WHITE));
        body.add(right);
        view(body);
        update(job);
    }

    private void compactPaper(OfflineAttempt job) {
        if(busy || current!=job || !job.running() || compact!=null)return;
        var window=new JDialog((Frame)null,"WPS 操作要求",false);
        var panel=new TaskPanel(job.data.rules,this::restorePaper);
        panel.remaining.setText(timer.getText());
        window.setContentPane(panel);
        window.setDefaultCloseOperation(WindowConstants.DO_NOTHING_ON_CLOSE);
        window.addWindowListener(new WindowAdapter(){
            @Override public void windowClosing(WindowEvent e){restorePaper();}
        });
        if(window.isAlwaysOnTopSupported()){
            window.setAlwaysOnTop(true);
            panel.pin.addActionListener(e->window.setAlwaysOnTop(panel.pin.isSelected()));
        }else{panel.pin.setSelected(false);panel.pin.setEnabled(false);}
        window.setMinimumSize(new Dimension(315,255));window.setSize(380,395);
        var screen=frame.getGraphicsConfiguration().getBounds();
        var insets=Toolkit.getDefaultToolkit().getScreenInsets(frame.getGraphicsConfiguration());
        window.setLocation(screen.x+screen.width-insets.right-window.getWidth()-16,screen.y+insets.top+24);
        instructions=panel;compact=window;
        frame.setVisible(false);window.setVisible(true);
    }
    private void restorePaper(){
        if(compact==null)return;
        compact.dispose();compact=null;instructions=null;
        frame.setVisible(true);frame.toFront();
    }

    private void open(OfflineAttempt job) {
        if (!job.running() || busy) return;
        work(web,"正在打开文件夹…",()->{
            Desktop.getDesktop().open(Path.of(job.data.folder).toFile());
            return job;
        },j->local.execute(()->j.event("打开作答目录")));
    }
    private void submit(OfflineAttempt job) {
        if (busy || !job.running()) return;
        boolean files=job.data.rules.stream().anyMatch(r->!Grader.choice(r));
        long count=job.data.rules.stream().filter(Grader::choice).count();
        long done=job.data.answers.values().stream().filter(v->!v.isBlank()).count();
        String msg=(files?"请在 WPS 中保存并关闭作答文件。\n":"")+(count>0?"选择题已答 "+done+" / "+count+" 道。\n":"")+"提交后本次作答将结束，确认交卷吗？";
        if (JOptionPane.showConfirmDialog(frame,msg,
                "提交试卷",JOptionPane.YES_NO_OPTION)==JOptionPane.YES_OPTION && job.running())
            work(local,"正在保存答卷并自动评分…",()->{job.finish(false,false);return job;},
                    j->{exam(j); uploads.execute(this::sendAll);});
    }
    private void sendAll() {
        for (var j:jobs) if (j.data.phase==QUEUED) {
            try {
                j.sync();
                cleanupQuizFolder(j);
            }
            catch (Exception e) { j.syncError=message(e); }
        }
    }
    private void cleanupQuizFolder(OfflineAttempt job) {
        if (job.data.phase!=SYNCED || job.data.folder==null) return;
        try {
            Path folder=Path.of(job.data.folder).toAbsolutePath().normalize();
            if (vault.root.equals(folder.getParent()) && folder.getFileName().toString().startsWith("quiz-"))
                deleteQuietly(folder);
        } catch (Exception ignored) {}
    }
    private static void deleteQuietly(Path dir) {
        if (dir==null || !Files.exists(dir)) return;
        try (var walk=Files.walk(dir)) {
            walk.sorted(Comparator.reverseOrder()).forEach(p->{ try { Files.deleteIfExists(p); } catch (Exception ignored) {} });
        } catch (Exception ignored) {}
    }

    private void update(OfflineAttempt job) {
        var d=job.data;
        long s=job.seconds();
        timer.setForeground(job.running()?(s<120?RED:BLUE):GREEN);
        timer.setText(job.running()?String.format("%02d:%02d:%02d",s/3600,s/60%60,s%60):
                d.items.isEmpty()?"阅卷中":(d.phase!=SYNCED&&d.rules.stream().anyMatch(Grader::choice))?"待同步评分":job.score()+" / "+job.total());
        if(instructions!=null){
            instructions.remaining.setText(timer.getText());
            instructions.remaining.setForeground(timer.getForeground());
        }
        summary.setText(switch(d.phase) {
            case RUNNING -> "最近保存  "+CLOCK.format(Instant.ofEpochMilli(d.saved));
            case SEALED -> "已封卷，正在核对答卷";
            case QUEUED -> "已保存，等待回执";
            case SYNCED -> d.auto?"自动交卷已确认":"点对点回传已确认";
        });
        if (!busy) {
            if (!job.warning.isEmpty()) info(job.warning,true);
            else if (d.phase==QUEUED && !job.syncError.isBlank()) info("答卷已安全保存在本机，稍后自动重试。"+job.syncError,true);
            else if (job.running()&&job.data.rules.stream().allMatch(Grader::choice))info("选项会保存在本机，倒计时结束时自动交卷。",false);
            else if (job.running()) info("每 12 秒备份已保存的文件。目录限 512 项，展开 40 MiB，压缩后 20 MiB。",false);
            else info("本机保留作答快照。最终成绩以教师端复核结果为准。",false);
        }
    }

    private void tick() {
        long waiting=jobs.stream().filter(j->j.data.phase==QUEUED || j.data.phase==SEALED).count();
        queue.setText((unreadable==0?"":"有 "+unreadable+" 份缓存读取失败，请联系教师    /    ")+
                (waiting==0?"学生端    ·    本机存档":"待同步 "+waiting+" 份    ·    自动重试中"));
        if (current!=null) {
            if (current.data.phase!=displayed && !busy) exam(current);
            else update(current);
        } else if (listing && System.currentTimeMillis()>=poll) refresh();
    }

    private void close() {
        if (busy) { info("当前操作尚未完成，请稍候",true); return; }
        if (jobs.stream().anyMatch(OfflineAttempt::running)) {
            if (JOptionPane.showConfirmDialog(frame,"仍有考试正在计时。请保持学生端运行，确保按时交卷。\n是否最小化到任务栏？",
                    "考试进行中",JOptionPane.YES_NO_OPTION)==JOptionPane.YES_OPTION) frame.setState(Frame.ICONIFIED);
            return;
        }
        if (jobs.stream().anyMatch(j->j.data.phase!=SYNCED) && JOptionPane.showConfirmDialog(frame,
                "部分答卷尚未同步，重新启动本学生端后将继续补交。\n确认退出吗？","等待同步",JOptionPane.YES_NO_OPTION)!=JOptionPane.YES_OPTION) return;
        frame.dispose();
        System.exit(0);
    }
}
