package cn.campus.exam;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;
import java.util.*;
import java.util.concurrent.Semaphore;
import java.util.stream.Collectors;
import java.security.MessageDigest;
import java.nio.charset.StandardCharsets;
import static cn.campus.exam.Models.*;
import static cn.campus.exam.Grader.*;
import static cn.campus.exam.Failure.*;

@Service
public class ExamService {
    private final ObjectMapper json;
    private final Store store;
    // Limit simultaneous in-memory Office parses, without tying up database connections.
    private final Semaphore grading = new Semaphore(Math.min(6,Math.max(2,Runtime.getRuntime().availableProcessors()/2)),true);
    private final LiveHub hub;
    public ExamService(ObjectMapper json,Store store,LiveHub hub){this.json=json;this.store=store;this.hub=hub;}

    private String write(Object data){
        try{return json.writeValueAsString(data);}catch(Exception e){throw new IllegalStateException(e);}
    }
    List<Rule> rules(String data){
        try{return json.readValue(data,new TypeReference<List<Rule>>(){});}
        catch(Exception e){throw new Failure(400,"题目列表不是有效的 JSON 数组");}
    }
    List<Item> items(Attempt a){
        if(a.itemsJson==null)return List.of();
        try{return json.readValue(a.itemsJson,new TypeReference<List<Item>>(){});}
        catch(Exception e){throw new IllegalStateException(e);}
    }
    List<Bank> banks(){
        var result=store.banks();
        result.forEach(b->b.rules=rules(b.rulesJson));
        return result;
    }
    Bank addBank(String name,List<Rule> input,byte[] asset){
        var b=validateBank(name,input,asset);
        store.addBank(b);return b;
    }
    Bank validateBank(String name,List<Rule> input,byte[] asset){
        check(input!=null && !input.isEmpty() && input.size()<=100,"请设置 1 至 100 个评分点");
        var types=Grader.types();
        for(var r:input){
            check(r!=null && types.containsKey(r.type()),"不支持的评分类型");
            check(r.points()>0 && r.points()<=1000,"单项分值需在 1 至 1000 之间");
            field(r.label(),"题目要求",500);
            if(choice(r)){
                var choices=r.param().split("\\R",-1);
                check(choices.length>=2 && choices.length<=8 && Arrays.stream(choices).allMatch(c->!c.isBlank() && c.length()<=500)
                        && Arrays.stream(choices).map(String::strip).distinct().count()==choices.length,"每道选择题需要 2 至 8 个不同的非空选项");
                String key=letters(r.expected());
                check(!key.isEmpty() && key.chars().allMatch(c->c>='A' && c<'A'+choices.length)
                        && (r.type().equals("CHOICE_SINGLE") ? key.length()==1 : key.length()>=2),
                        "正确答案与选项不匹配，请检查单选或多选设置");
                check(r.path().length()<=300 && r.explanation().length()<=1000 && r.expected().length()<=32,"选择题参数过长");
                continue;
            }
            String path=field(r.path(),"相对路径",300);
            check(!path.startsWith("/")&&!path.contains(":")&&!Arrays.asList(path.split("/")).contains(".."),"请使用相对路径");
            check(r.expected().length()<=2000 && r.param().length()<=500,"评分参数过长");
        }
        if(asset!=null){
            try{check(!GradingArchive.read(asset,false).files.isEmpty(),"素材为空");}
            catch(Exception invalid){throw new Failure(400,"请提供包含有效文件的安全 ZIP 素材包");}
        }
        Bank b=new Bank();b.name=field(name,"题库名称",100);b.rules=input;b.rulesJson=write(input);
        b.materials=asset;b.hasMaterials=asset!=null;
        return b;
    }
    // Scale by weight while retaining at least one point for every rubric entry.
    static List<Rule> scale(List<Rule> source,int total){
        check(total>=source.size() && total<=1000,"满分不能小于评分点个数或超过 1000");
        int sum=source.stream().mapToInt(Rule::points).sum();
        if(sum==total)return source;
        double accum=0;int given=0;
        List<Rule> result=new ArrayList<>();
        for(var r:source){
            accum+=r.points()*(double)total/sum;
            int target=Math.min(total-source.size()+result.size()+1,Math.max(given+1,(int)Math.round(accum)));
            result.add(new Rule(r.type(),r.path(),r.param(),r.expected(),r.label(),target-given,r.explanation()));given=target;
        }
        return result;
    }
    @Transactional
    public Exam publish(Publish form){
        var e=new Exam();
        e.mode=Objects.requireNonNullElse(form.mode(),"BROADCAST");
        Set<String> recipients=null;
        if("DIRECT".equals(e.mode)){
            check(form.recipients()!=null && !form.recipients().isEmpty() && form.recipients().size()<=1000,
                "点对点下发需选择 1 至 1000 名学生");
            recipients=new HashSet<>();
            for(String id:form.recipients())check(recipients.add(field(id,"学号",50)),"收件人学号重复");
        }else{
            check("BROADCAST".equals(e.mode),"下发方式无效");
            check(form.recipients()==null || form.recipients().isEmpty(),"指定收件人时请使用点对点下发");
        }
        var bank=found(store.lockBank(form.bankId()));
        e.title=field(form.title(),"考试名称",100);e.clazz=field(form.clazz(),"班级",100);
        e.notice=Objects.toString(form.notice(),"").strip();e.minutes=form.minutes();
        check(e.notice.length()<=2000 && e.minutes>0 && e.minutes<=360,"时长为 1 至 360 分钟，须知不超过 2000 字");
        e.bankName=bank.name;e.bankId=bank.id;e.total=form.total();
        e.createdAt=System.currentTimeMillis();e.startAt=form.startAt()>0?form.startAt():e.createdAt;
        e.rulesJson=write(scale(rules(bank.rulesJson),form.total()));
        store.addExam(e);
        e.count=store.snapshot(e.id,e.clazz,recipients);
        // Roll back the entire paper if even one target is missing or belongs to another class.
        check(recipients==null || e.count==recipients.size(),"部分收件人不在所选班级，考试未下发");
        check(e.count>0,"班级暂无学生，请先导入名单");
        return decorate(e,null,true);
    }
    private String module(Rule r){return r.type().split("_",2)[0];}
    private Attempt status(Attempt a){
        if(a!=null)a.status=a.submittedAt!=null?"SUBMITTED":a.deadline<=System.currentTimeMillis()?"OVERDUE":"ACTIVE";
        return a;
    }
    private Exam decorate(Exam e,User u,boolean details){
        List<Rule> list=rules(e.rulesJson);
        e.modules=list.stream().map(this::module).collect(Collectors.toCollection(LinkedHashSet::new));
        e.now=System.currentTimeMillis();
        if(u!=null && u.isStudent()){
            e.myAttempt=status(store.attemptOf(e.id,u.username));
            e.count=e.submitted=e.active=0;e.average=0;
            if(e.myAttempt==null)details=false;
            else list=forStudent(list);
        }
        e.rules=details?list:null;
        return e;
    }
    List<Exam> exams(User u){
        var es=store.exams(u.isStudent()?u.username:null,System.currentTimeMillis());
        es.forEach(e->decorate(e,u,false));return es;
    }
    Exam detail(long id,User u){
        var exam=found(store.exam(id));
        if(u.isStudent()){
            exam.received=store.receiptStatus(id,u.username);
            allowed(exam.received!=null);
        }
        return decorate(exam,u,true);
    }
    @Transactional
    public Start start(long id,User u,String client){
        allowed(u.isStudent());
        check(Set.of("WEB","DESKTOP").contains(client),"未知的作答方式");
        store.lockUser(u.username);
        var exam=detail(id,u);
        var a=exam.myAttempt;
        if(a==null){
            long now=System.currentTimeMillis();
            check(!exam.closed,"本场已停止开考");
            check(now>=exam.startAt,"还未到开考时间");
            a=new Attempt();a.examId=id;a.username=u.username;a.startedAt=now;a.clientMode=client;
            a.deadline=now+exam.minutes*60000L;
            a.token=UUID.randomUUID().toString()+UUID.randomUUID();
            store.begin(a);exam.myAttempt=status(a);exam.rules=forStudent(rules(exam.rulesJson));
        }
        check(a.submittedAt==null,"本场考试已交卷");
        check(client.equals(a.clientMode),"请返回原先领卷的"+("WEB".equals(a.clientMode)?"浏览器":"学生客户端")+"继续作答或同步");
        if(!exam.received&&!exam.closed){
            store.markReceived(u.username,Set.of(id),a.startedAt);
            exam.received=true;
        }
        return new Start(a,exam,a.token,System.currentTimeMillis());
    }
    private boolean late(Attempt a){return a!=null && a.submittedAt!=null && a.submittedAt>a.deadline;}
    private Result result(Attempt a){
        User candidate=store.user(a.username);
        return new Result(status(a),detail(a.examId,candidate),candidate,items(a),a.logs,late(a));
    }
    Result result(long id,User u){
        var a=found(store.attempt(id));
        allowed(!u.isStudent() || u.username.equals(a.username));
        check(a.submittedAt!=null,"尚未提交");return result(a);
    }
    Result submit(long id,User u,String token,MultipartFile file,String logs,boolean auto,String answers) throws Exception {
        long received=System.currentTimeMillis();
        var a=found(store.attempt(id));
        boolean own="WEB".equals(a.clientMode) && u!=null && u.isStudent() && u.username.equals(a.username);
        allowed(own || token!=null && MessageDigest.isEqual(a.token.getBytes(StandardCharsets.UTF_8),token.getBytes(StandardCharsets.UTF_8)));
        if(a.submittedAt!=null)return result(a);
        check(file==null || file.getSize()<=20*1024*1024,"答卷超过 20 MiB");
        var exam=found(store.exam(a.examId));
        String note=Objects.toString(logs,"");
        a.logs=note.substring(0,Math.min(32000,note.length()));
        a.auto=auto;a.submittedAt=received;
        grading.acquire();
        try{
            a.answer=file==null?new byte[0]:file.getBytes();
            var list=evaluate(rules(exam.rulesJson),a.answer,answers);
            a.itemsJson=write(list);a.score=list.stream().mapToInt(Item::earned).sum();
            // Only the first successful submission writes this student's attempt.
            store.finish(a);
        }finally{grading.release();}
        return result(found(store.attempt(id)));
    }
    List<Item> preview(long id,MultipartFile file,String answers)throws Exception{
        var sheet=rules(found(store.bank(id)).rulesJson);
        grading.acquire();
        try{return evaluate(sheet,file==null?new byte[0]:file.getBytes(),answers);}
        finally{grading.release();}
    }
    private List<Item> evaluate(List<Rule> sheet,byte[] answer,String answers){
            Map<Integer,String> selected;
            try {
                check(answers.length()<=8000,"答案过长");
                selected=json.readValue(answers,new TypeReference<Map<Integer,String>>(){});
                check(selected!=null && selected.size()<=sheet.size(),"答案数据无效");
                for(var x:selected.entrySet()){
                    int index=x.getKey();String value=x.getValue();
                    check(index>=0 && index<sheet.size() && choice(sheet.get(index)) && value!=null
                        && value.matches("[A-H]{0,8}"),"选项数据无效");
                }
            } catch(Exception invalid) {throw new Failure(400,"选择题作答格式错误");}
            return Grader.grade(sheet,answer,selected);
    }
    Monitor monitor(long id){
        var exam=decorate(found(store.exam(id)),null,true);
        var roster=store.roster(id);
        var online=hub.online();
        roster.forEach(u->u.online=online.contains(u.username));
        var attempts=store.attempts(id);
        var byStudent=new HashMap<String,Attempt>();
        var scores=new ArrayList<Integer>();
        for(var a:attempts){
            byStudent.put(a.username,status(a));
            if(a.score!=null)scores.add(a.score);
            else if(a.status.equals("ACTIVE"))exam.active++;
        }
        scores.sort(Comparator.reverseOrder());
        Map<Integer,Integer> ranks=new HashMap<>();
        for(int i=0;i<scores.size();i++)ranks.putIfAbsent(scores.get(i),i+1);
        Map<Rule,Integer> misses=new LinkedHashMap<>();
        var rows=new ArrayList<Row>();
        for(var u:roster){
            var a=byStudent.get(u.username);
            Map<String,Integer> parts=new LinkedHashMap<>();
            exam.modules.forEach(m->parts.put(m,0));
            if(a!=null)for(var item:items(a)){
                parts.merge(module(item.rule()),item.earned(),Integer::sum);
                if(item.earned()<item.rule().points())misses.merge(item.rule(),1,Integer::sum);
            }
            rows.add(new Row(u,a,parts,a==null?null:ranks.get(a.score),late(a)));
        }
        List<Miss> errors=misses.entrySet().stream()
            .map(x->new Miss(x.getKey().label(),x.getKey().type(),x.getValue()))
            .sorted(Comparator.comparingInt(Miss::count).reversed()).toList();
        exam.count=roster.size();exam.submitted=scores.size();
        exam.average=Math.round(scores.stream().mapToInt(i->i).average().orElse(0)*10)/10d;
        return new Monitor(exam,rows,exam.average,rate(scores,exam.total,60),rate(scores,exam.total,90),errors);
    }
    private double rate(List<Integer> scores,int total,int threshold){
        return scores.isEmpty()?0:Math.round(scores.stream().filter(v->v*100>=total*threshold).count()*1000.0/scores.size())/10d;
    }
}
