package cn.campus.exam;

import jakarta.servlet.http.*;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.http.*;
import java.nio.file.*;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.*;
import static cn.campus.exam.Models.*;
import static cn.campus.exam.Failure.*;

@RestController
@RequestMapping("/api")
public class ExamController {
    private static final String PENDING_EXAMS="pendingExamReceipts";
    private final ExamService service;
    private final Store store;
    private final BankFiles importer;
    private final LiveHub hub;
    public ExamController(ExamService service,Store store,BankFiles importer,LiveHub hub){
        this.hub=hub;
        this.service=service;this.store=store;this.importer=importer;
    }
    @PostMapping("/banks/import") BankFiles.Preview importBank(@RequestAttribute User me,@RequestParam MultipartFile file,
          @RequestParam(defaultValue="false") boolean save,@RequestParam(required=false) String name) throws Exception{
        allowed(me.isTeacher());return importer.read(file,save,name);
    }
    @GetMapping("/banks/template") ResponseEntity<byte[]> template(@RequestAttribute User me)throws Exception {
        allowed(me.isTeacher());return file(ExcelQuestions.template(),"选择题导入模板.xlsx");
    }
    @PostMapping("/banks/{id}/trial") List<Grader.Item> trial(@RequestAttribute User me,@PathVariable long id,
            @RequestParam(required=false) MultipartFile file,@RequestParam(defaultValue="{}") String answers)throws Exception{
        allowed(me.isTeacher());return service.preview(id,file,answers);
    }
    @GetMapping("/banks/{id}/materials") ResponseEntity<byte[]> trialFiles(@RequestAttribute User me,@PathVariable long id){
        allowed(me.isTeacher());
        byte[] bytes=found(store.materials(id)).materials;
        return file(bytes==null?Grader.materials():bytes,"题库素材-"+id+".zip");
    }
    @GetMapping("/banks/{id}/export") ResponseEntity<byte[]> exportBank(@RequestAttribute User me,@PathVariable long id)throws Exception {
        allowed(me.isTeacher());return file(importer.export(id),"题库-"+id+".zip");
    }

    private ResponseEntity<byte[]> file(byte[] data,String name){
        String type=name.endsWith(".xlsx")?"application/vnd.openxmlformats-officedocument.spreadsheetml.sheet":"application/zip";
        String encoded=URLEncoder.encode(name,StandardCharsets.UTF_8).replace("+","%20");
        return ResponseEntity.ok().contentType(MediaType.parseMediaType(type))
            .header("Content-Disposition","attachment; filename*=UTF-8''"+encoded).body(data);
    }
    @GetMapping("/banks") List<Bank> banks(@RequestAttribute User me){
        allowed(me.isTeacher());return service.banks();
    }
    @GetMapping("/types") Map<String,String> types(@RequestAttribute User me){
        allowed(me.isTeacher());return Grader.types();
    }
    @PostMapping("/banks") Bank add(@RequestAttribute User me,@RequestParam String name,@RequestParam String rules,
                                     @RequestParam(required=false) MultipartFile file,@RequestParam(required=false) Long sourceId) throws Exception{
        allowed(me.isTeacher());
        byte[] asset=file!=null&&!file.isEmpty()?file.getBytes():sourceId==null?null:found(store.materials(sourceId)).materials;
        return service.addBank(name,service.rules(rules),asset);
    }
    @DeleteMapping("/banks/{id}") Map<String,Boolean> delete(@PathVariable long id,@RequestAttribute User me){
        allowed(me.isTeacher());
        if(store.deleteBank(id)==0)throw new Failure(404,"题库不存在或已删除");
        return Map.of("deleted",true);
    }
    @GetMapping("/exams") List<Exam> exams(@RequestAttribute User me,HttpSession session){
        var papers=service.exams(me);
        if(me.isStudent()){
            // A GET can be interrupted. Wait for this session to acknowledge the parsed list.
            var pending=new HashSet<Long>();
            for(var paper:papers)if(!paper.closed&&!paper.received)pending.add(paper.id);
            session.setAttribute(PENDING_EXAMS,Set.copyOf(pending));
        }
        return papers;
    }
    @PostMapping("/exams/received") Map<String,Boolean> received(@RequestAttribute User me,
            @RequestBody Receipt receipt,HttpSession session){
        allowed(me.isStudent());
        var ids=receipt.ids();
        check(ids!=null&&ids.size()<=1000&&!ids.contains(null),"请一次确认至多 1000 场考试");
        if(session.getAttribute(PENDING_EXAMS) instanceof Set<?> pending){
            var confirmed=new HashSet<>(ids);
            confirmed.retainAll(pending);
            if(!confirmed.isEmpty()&&store.markReceived(me.username,confirmed,System.currentTimeMillis())>0)hub.staff();
        }
        // Do not disclose whether any of the supplied IDs exist or are assigned to other students.
        return Map.of("ok",true);
    }
    @PostMapping("/exams") Exam publish(@RequestAttribute User me,@RequestBody Publish form){
        allowed(me.isTeacher());var e=service.publish(form);hub.exam(store.recipients(e.id));return e;
    }
    @GetMapping("/exams/{id}") Exam exam(@PathVariable long id,@RequestAttribute User me){return service.detail(id,me);}
    @PostMapping("/exams/{id}/close") Exam close(@PathVariable long id,@RequestAttribute User me){
        allowed(me.isTeacher());store.close(id);var e=service.detail(id,me);hub.exam(store.recipients(id));return e;
    }
    @PostMapping("/exams/{id}/start") Start start(@PathVariable long id,@RequestAttribute User me,
                                                  @RequestParam(defaultValue="WEB") String client){
        var started=service.start(id,me,client);hub.staff();return started;
    }
    @GetMapping("/exams/{id}/materials") ResponseEntity<byte[]> materials(@PathVariable long id,@RequestAttribute User me){
        var exam=service.detail(id,me);
        check(!me.isStudent()||exam.now>=exam.startAt,"未到开考时间");
        byte[] zip=found(store.examMaterials(id)).materials;
        return file(zip==null?Grader.materials():zip,"考试素材-"+id+".zip");
    }
    @PostMapping("/attempts/{id}/submit") Result submit(@PathVariable long id,
        @RequestAttribute(required=false) User me,@RequestHeader(value="X-Submit-Token",required=false) String token,
        @RequestParam(required=false) MultipartFile file,@RequestParam(defaultValue="") String logs,
        @RequestParam(defaultValue="false") boolean auto,@RequestParam(defaultValue="{}") String answers) throws Exception {
        var result=service.submit(id,me,token,file,logs,auto,answers);hub.staff();return result;
    }
    @GetMapping("/attempts/{id}") Result result(@PathVariable long id,@RequestAttribute User me){
        return service.result(id,me);
    }
    @GetMapping("/attempts/{id}/file") ResponseEntity<byte[]> original(@PathVariable long id,@RequestAttribute User me){
        allowed(me.isTeacher());var data=found(store.answer(id)).answer;check(data!=null && data.length>0,"未上传答卷");
        return file(data,"原始答卷-"+id+".zip");
    }
    @GetMapping("/exams/{id}/monitor") Monitor monitor(@PathVariable long id,@RequestAttribute User me){
        allowed(me.isTeacher());return service.monitor(id);
    }
    @GetMapping("/exams/{id}/export") ResponseEntity<byte[]> export(@PathVariable long id,@RequestAttribute User me) throws Exception{
        allowed(me.isTeacher());
        return file(Spreadsheets.report(service.monitor(id),service),"班级成绩与扣分明细-"+id+".xlsx");
    }
    @GetMapping("/backup") void backup(@RequestAttribute User me,HttpServletResponse res) throws Exception{
        allowed(me.isTeacher());
        Path path=Files.createTempFile("campus-", ".zip");
        try{
            store.backup(path.toString());
            String encoded=URLEncoder.encode("机房数据库-"+System.currentTimeMillis()+".zip",StandardCharsets.UTF_8).replace("+","%20");
            res.setContentType("application/zip");
            res.setContentLengthLong(Files.size(path));
            res.setHeader("Content-Disposition","attachment; filename*=UTF-8''"+encoded);
            Files.copy(path,res.getOutputStream());
        }finally{Files.deleteIfExists(path);}
    }
}
