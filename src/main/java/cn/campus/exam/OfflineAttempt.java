package cn.campus.exam;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import java.io.*;
import java.nio.file.Path;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.*;

import static cn.campus.exam.OfflineApi.JSON;

final class OfflineAttempt {
    enum Phase { RUNNING, SEALED, QUEUED, SYNCED }

    /** Journal stores only the narrow submission token, never a session cookie. */
    static final class Data {
        public String server,number,name,clazz,title,notice,folder,token;
        public long attempt,exam,deadline,offset,lastTime;
        public volatile long saved;
        public Map<Integer,String> answers = new java.util.concurrent.ConcurrentHashMap<>();
        public String logs = "";
        public Map<String,String> index = Map.of();
        public List<Grader.Rule> rules;
        public volatile List<Grader.Item> items = List.of();
        public boolean auto;
        public volatile Phase phase = Phase.RUNNING;
        public volatile boolean late;
    }

    private static final DateTimeFormatter CLOCK = DateTimeFormatter.ofPattern("MM-dd HH:mm:ss")
            .withZone(ZoneId.systemDefault());
    final OfflineVault vault;
    final String id;
    final Data data;
    private final long baseTime,baseNanos;
    volatile String warning="";
    volatile String syncError="";

    private OfflineAttempt(OfflineVault vault,String id,Data data) {
        this.vault = vault;
        this.id = id;
        this.data = data;
        baseTime = Math.max(data.lastTime,System.currentTimeMillis()+data.offset);
        baseNanos = System.nanoTime();
    }

    static OfflineAttempt create(OfflineVault vault,String server,JsonNode user,Path path,JsonNode response) throws Exception {
        var d = new Data();
        d.server = server;
        d.number = user.path("username").asText();
        d.name = user.path("name").asText();
        d.clazz = user.path("clazz").asText();
        d.folder = path.toRealPath().toString();
        JsonNode exam = response.required("exam");
        d.title = exam.path("title").asText();
        d.notice = exam.path("notice").asText();
        d.exam = exam.required("id").asLong();
        d.rules = JSON.convertValue(exam.required("rules"),new TypeReference<>() {});
        d.attempt = response.required("attempt").required("id").asLong();
        d.deadline = response.required("attempt").required("deadline").asLong();
        d.offset = response.required("now").asLong() - System.currentTimeMillis();
        d.token = response.required("token").asText();
        if (d.token.isBlank() || d.rules.isEmpty()) throw new IOException("收到的试卷不完整");
        var job = new OfflineAttempt(vault, UUID.randomUUID().toString(),d);
        job.log("学生端领取试卷，准备答题目录");
        job.scan();
        return job;
    }

    static OfflineAttempt restore(OfflineVault vault,String id) throws Exception {
        return new OfflineAttempt(vault,id,JSON.readValue(vault.get(id+".ticket"),Data.class));
    }

    boolean matches(String server,String number,String name) {
        return data.number.equals(number) && data.name.equals(name)
                && (data.server.equals(server)||ClientUpdate.sameHost(data.server,server));
    }
    long now() {
        long monotonic = baseTime + (System.nanoTime()-baseNanos)/1_000_000L;
        return Math.max(monotonic,System.currentTimeMillis()+data.offset);
    }
    long seconds() { return Math.max(0, (data.deadline-now()+999)/1000); }
    boolean running() { return data.phase==Phase.RUNNING; }
    int total() { return data.rules.stream().mapToInt(Grader.Rule::points).sum(); }
    int score() { return data.items.stream().mapToInt(Grader.Item::earned).sum(); }
    private void log(String line) {
        String content = data.logs + CLOCK.format(Instant.ofEpochMilli(now()))+"  "
                +line.replace('\n',' ').replace('\r',' ')+"\n";
        if (content.length()>29000) content = "…较早日志已截断\n"+content.substring(content.indexOf('\n',content.length()-28000)+1);
        data.logs = content;
    }
    private void commit() throws Exception {
        data.lastTime = now();
        vault.put(id+".ticket",JSON.writeValueAsBytes(data));
    }
    private void change(Phase phase) throws Exception {
        Phase previous = data.phase;
        data.phase = phase;
        try { commit(); }
        catch (Exception e) { data.phase=previous; throw e; }
    }

    synchronized void event(String reason) {
        if (!running()) return;
        log(reason);
        try { commit(); }
        catch (Exception e) { warning="本地日志写入失败，请检查磁盘空间"; }
    }

    synchronized void answer(int i,String selected) {
        if(!running()||seconds()==0)return;
        data.answers.put(i,selected);
        try {commit();} catch(Exception e){warning="选择题缓存失败，请检查磁盘空间";}
    }
    synchronized void scan() throws Exception {
        if (!running()) return;
        var snap = OfflineFiles.scan(Path.of(data.folder));
        if (data.saved==0 || !snap.index().equals(data.index)) {
            vault.put(id+".answer",snap.zip());
            if (data.saved == 0) log("已载入 "+snap.index().size()+" 项素材");
            else {
                for (String key : data.index.keySet()) if (!snap.index().containsKey(key)) log("移除 "+key);
                snap.index().forEach((key,v) -> {
                    if (!data.index.containsKey(key)) log("新建 "+key);
                    else if (!data.index.get(key).equals(v)) log("修改 "+key);
                });
            }
            data.index = snap.index();
        }
        data.saved = now();
        commit();
        warning = "";
    }

    /** Freeze the archive first. A crash during grading must never reopen the work folder. */
    synchronized void finish(boolean auto,boolean missedDeadline) throws Exception {
        if (running()) {
            auto |= seconds() == 0;
            if (missedDeadline) log("客户端重启时已到时，使用上次成功快照");
            else {
                try { scan(); }
                catch (Exception e) {
                    if (!auto || data.saved==0) throw e;
                    log("到时扫描失败，采用上次成功快照。"+e.getMessage());
                    warning="文件读取失败，已使用上次成功快照";
                }
            }
            data.auto = auto;
            log(auto ? "时间到，自动封卷" : "学生确认交卷");
            change(Phase.SEALED);
        }
        if (data.phase == Phase.SEALED) {
            byte[] bytes = vault.get(id+".answer");
            try {
                data.items = Grader.grade(data.rules,bytes,data.answers);
                log("本地初评 "+score()+" / "+total()+" 分，等待教师端复核");
            } catch (Exception e) {
                log("本地解析异常，等待教师端重新评分");
                warning="本地阅卷异常，原始答卷已保留";
            }
            change(Phase.QUEUED);
        }
    }

    synchronized void sync() throws Exception {
        if (data.phase != Phase.QUEUED) return;
        var result = OfflineApi.upload(data.server,data.attempt,data.token,data.logs,data.auto,vault.get(id+".answer"),data.answers);
        List<Grader.Item> checked = JSON.convertValue(result.required("items"),new TypeReference<>() {});
        if(!data.number.equals(result.at("/user/username").asText()) || data.exam!=result.at("/exam/id").asLong(-1)
                || checked==null || checked.size()!=data.rules.size()
                || checked.stream().mapToInt(Grader.Item::earned).sum()!=result.at("/attempt/score").asInt(-1))
            throw new IOException("收卷回执与本场考试不符，已保留本地答卷");
        String old = data.token;
        data.items=checked;
        data.late=result.path("late").asBoolean();
        data.token="";
        log("教师端已确认收卷并重新评分");
        try { change(Phase.SYNCED); }
        catch (Exception e) { data.token=old; throw e; }
        syncError="";
    }

    /** Called on launch and periodically, even when the student has not signed back in. */
    synchronized void tick(boolean restart) {
        if (data.phase != Phase.RUNNING && data.phase != Phase.SEALED) return;
        try {
            if (data.phase == Phase.SEALED || seconds()==0) {
                finish(true,restart);
            } else if (restart || now()-data.saved>=12_000) {
                scan();
            }
        } catch (Exception e) {
            warning="保存失败，请关闭占用文件或检查目录和容量。"+e.getMessage();
        }
    }
}
