package cn.campus.exam;

import com.fasterxml.jackson.databind.*;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import java.net.*;
import java.net.http.*;
import java.nio.file.*;
import java.io.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.zip.*;
import static java.nio.charset.StandardCharsets.UTF_8;
import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest(webEnvironment=SpringBootTest.WebEnvironment.RANDOM_PORT,properties={
    "spring.datasource.url=jdbc:h2:file:./target/sandbox/${random.uuid};CIPHER=AES;DB_CLOSE_ON_EXIT=FALSE",
    "spring.datasource.password=testing testing", "exam.demo=true",
    "EXAM_TEACHER_PASSWORD=Teach@2026"})
class WorkflowTest {
    @org.springframework.beans.factory.annotation.Autowired Portals portals;
    @LocalServerPort int port;
    final ObjectMapper mapper=new ObjectMapper();
    String server(){return "http://127.0.0.1:"+port;}
    class Session{
        final HttpClient http=HttpClient.newBuilder().cookieHandler(new CookieManager(null,CookiePolicy.ACCEPT_ALL)).build();
        String base=server();
        HttpRequest.Builder api(String p){return HttpRequest.newBuilder(URI.create(base+"/api/"+p));}
        byte[] execute(HttpRequest.Builder request,int code)throws Exception{
            var response=http.send(request.build(),HttpResponse.BodyHandlers.ofByteArray());
            assertEquals(code,response.statusCode(),()->response.uri()+" -> "+new String(response.body(),UTF_8));
            return response.body();
        }
        JsonNode post(String p,Object o,int code)throws Exception{
            return mapper.readTree(execute(api(p).header("Content-Type","application/json")
                .POST(HttpRequest.BodyPublishers.ofByteArray(mapper.writeValueAsBytes(o))),code));
        }
        JsonNode get(String p)throws Exception{return mapper.readTree(execute(api(p),200));}
        JsonNode upload(String csv,int code)throws Exception{
            String data="--test\r\nContent-Disposition: form-data; name=\"file\"; filename=\"list.csv\"\r\n"+
                "Content-Type: text/csv\r\n\r\n"+csv+"\r\n--test--\r\n";
            return mapper.readTree(execute(api("users/import").header("Content-Type","multipart/form-data; boundary=test")
                .POST(HttpRequest.BodyPublishers.ofString(data)),code));
        }
        Session login(String login,String password)throws Exception{
            base=portals.teacherUrl();
            post("login",Map.of("role","TEACHER","username",login,"password",password),200);return this;
        }
    }
    @Test void onlyTeacherAndStudentRolesRemain()throws Exception{
        var session=new Session();
        session.base=portals.teacherUrl();
        assertEquals(List.of("teacher"),mapper.convertValue(session.get("demo-accounts"),List.class));
        session.execute(session.api("me"),401);
        session.post("login",Map.of("username","teacher","credential","Teach＠2026"),401);
        session.post("login",Map.of("username","teacher","credential","Teach@2026","role","STUDENT"),401);
        session.post("login",Map.of("username","admin","credential","Admin@2026"),401);
        var teacher=session.post("login",Map.of("username","teacher","credential","Teach@2026"),200);
        assertEquals("TEACHER",teacher.path("role").asText());
        assertEquals("teacher",session.get("me").get("username").asText());
        for(var user:session.get("users"))assertTrue(Set.of("STUDENT","TEACHER").contains(user.path("role").asText()));
        session.post("users",Map.of("username","newstaff","name","新账号","role","ADMIN","password","testPassword"),400);
        session.execute(session.api("practices"),404);
        session.post("practices",Map.of(),404);
        session.post("logout",Map.of(),200);
    }

    @Test void websocketUpdatesOnlyNotifyEnrolledClassAndLogoutRemovesPresence()throws Exception{
        var teacher=new Session().login("teacher","Teach@2026");
        teacher.upload("学号,姓名,班级\n0552,在线生,同步班\n0553,同班生,同步班",200);
        var student=new Session();
        student.post("login",Map.of("username","0552","credential","在线生"),200);
        var address=URI.create("ws://127.0.0.1:"+port+"/api/live");
        var inbox=new LinkedBlockingQueue<String>();
        WebSocket.Listener listener=new WebSocket.Listener(){
            public CompletionStage<?> onText(WebSocket ws,CharSequence data,boolean end){
                inbox.offer(data.toString());ws.request(1);return null;
            }
        };
        assertThrows(ExecutionException.class,()->new Session().http.newWebSocketBuilder().buildAsync(address,listener).get(5,TimeUnit.SECONDS));
        var socket=student.http.newWebSocketBuilder().buildAsync(address,listener).get(5,TimeUnit.SECONDS);
        assertEquals("READY",inbox.poll(5,TimeUnit.SECONDS));
        teacher.post("exams",Map.of("title","其它班试卷","clazz","软件一班","bankId",1,"minutes",30,"total",100),200);
        var other=teacher.post("exams",Map.of("title","指定同学","clazz","同步班","bankId",1,"minutes",30,"total",100,
                "mode","DIRECT","recipients",List.of("0553")),200);
        teacher.post("exams/"+other.get("id")+"/close",Map.of(),200);
        assertNull(inbox.poll(900,TimeUnit.MILLISECONDS));
        var exam=teacher.post("exams",Map.of("title","同步试卷","clazz","同步班","bankId",1,"minutes",30,"total",100),200);
        assertEquals("BROADCAST",exam.path("mode").asText());
        assertEquals("EXAM",inbox.poll(5,TimeUnit.SECONDS));
        student.get("pulse");
        student.execute(student.api("room"),403);
        teacher.execute(teacher.api("room/package"),403);
        assertTrue(teacher.get("room").path("students").toString().contains("0552"));
        String monitor="exams/"+exam.path("id").asLong()+"/monitor";
        assertTrue(teacher.get(monitor).at("/rows/0/user/online").asBoolean());
        student.post("logout",Map.of(),200);
        assertFalse(teacher.get(monitor).at("/rows/0/user/online").asBoolean());
        socket.abort();
        OfflineApi desktop=new OfflineApi(server());
        desktop.login("0552","在线生");
        desktop.syncChannel(inbox::offer);
        teacher.post("exams",Map.of("title","桌面同步","clazz","同步班","bankId",1,"minutes",30,"total",100,
                "mode","DIRECT","recipients",List.of("0552")),200);
        assertEquals("EXAM",inbox.poll(5,TimeUnit.SECONDS));
        desktop.signOut();
        assertFalse(teacher.get(monitor).at("/rows/0/user/online").asBoolean());
    }

    @Test void publishGradeReplayReportAndBackup()throws Exception{
        Session teacher=new Session().login("teacher","Teach@2026");
        new Session().execute(teacher.api("exams"),401);
        assertTrue(teacher.get("banks").size()>=5);
        assertFalse(teacher.get("users").toString().contains("passwordHash"));
        assertEquals(2,teacher.upload("学号,姓名,班级\n0901,学生甲,验收班\n0902,学生乙,验收班",200).path("count").asInt());
        teacher.upload("0903,学生丙,验收班\n0902,学生乙,验收班",400);
        assertFalse(teacher.get("users").toString().contains("0903"));
        JsonNode e=teacher.post("exams",Map.of("clazz","验收班","title","验收","minutes",30,"bankId",1,"total",100),200);
        long id=e.path("id").asLong();
        String base="exams/"+id;
        assertEquals(2,e.path("count").asInt());
        var client=new OfflineApi(server());
        client.login("0901","学生甲");
        assertEquals(1,client.exams().size());
        assertTrue(client.materials(id).length>500);
        var start=client.start(id);
        long attempt=start.at("/attempt/id").asLong();
        assertEquals(attempt,client.start(id).at("/attempt/id").asLong());
        assertEquals(20,start.at("/exam/rules").size());
        String token=start.get("token").asText();
        assertThrows(IOException.class,()->OfflineApi.upload(server(),attempt,"incorrect","",false,new byte[0]));
        var done=Files.readAllBytes(Path.of("examples","读书节-满分样例.zip"));
        JsonNode res=OfflineApi.upload(server(),attempt,token,"切换到 WPS",false,done);
        assertEquals(100,res.at("/attempt/score").asInt());
        assertEquals("切换到 WPS",res.get("logs").asText());
        assertEquals(100,OfflineApi.upload(server(),attempt,token,"",true,Grader.materials()).at("/attempt/score").asInt());
        String result="attempts/"+attempt;
        assertArrayEquals(done,teacher.execute(teacher.api(result+"/file"),200));
        assertFalse(teacher.get(result).toString().contains(token));
        var other=new Session();
        other.post("login",Map.of("role","STUDENT","username","0902","name","学生乙"),200);
        other.execute(other.api(result),403);
        other.execute(other.api(base+"/monitor"),403);
        other.execute(other.api("exams/1/materials"),403);
        var a=other.post(base+"/start",Map.of(),200);
        var blank=OfflineApi.upload(server(),a.at("/attempt/id").asLong(),a.path("token").asText(),"",true,new byte[0]);
        assertEquals(0,blank.at("/attempt/score").asInt());
        var m=teacher.get(base+"/monitor");
        assertEquals(50,m.get("average").asInt());assertEquals(50,m.get("passRate").asInt());
        assertEquals(20,m.path("errors").size());assertEquals(2,m.at("/exam/submitted").asInt());
        assertEquals(25,m.at("/rows/0/parts/SHEET").asInt());
        try(var wb=new XSSFWorkbook(new ByteArrayInputStream(teacher.execute(teacher.api(base+"/export"),200)))){
            assertEquals(3,wb.getNumberOfSheets());
            assertEquals(21,wb.getSheetAt(1).getPhysicalNumberOfRows());
            assertEquals("0901",wb.getSheetAt(0).getRow(1).getCell(0).getStringCellValue());
            assertEquals("全班广播",wb.getSheetAt(0).getRow(1).getCell(18).getStringCellValue());
            assertFalse(wb.getSheetAt(0).getRow(1).getCell(19).getStringCellValue().isBlank());
        }
        assertTrue(teacher.post(base+"/close",Map.of(),200).get("closed").asBoolean());
        try(var z=new ZipInputStream(new ByteArrayInputStream(teacher.execute(teacher.api("backup"),200)))){
            assertTrue(z.getNextEntry().getName().endsWith("mv.db"));
        }
    }
    @Test void deliveryReceiptsAreExplicitScopedAndIdempotent() throws Exception {
        var teacher=new Session().login("teacher","Teach@2026");
        teacher.upload("0711,甲,回执班\n0712,乙,回执班",200);
        var form=Map.of("title","待签收","clazz","回执班","bankId",1,"minutes",10,"total",100);
        long first=teacher.post("exams",form,200).get("id").asLong();
        long closed=teacher.post("exams",form,200).get("id").asLong();
        var student=new Session();
        student.post("login",Map.of("username","0711","credential","甲"),200);
        var papers=student.get("exams");
        assertEquals(2,papers.size());
        for(var paper:papers)assertEquals(Boolean.FALSE,paper.required("received").booleanValue());
        String path="exams/"+first;
        assertFalse(teacher.get(path).has("received"));
        // Discard a complete response to model a lost connection before the client can acknowledge it.
        student.execute(student.api("exams"),200);
        assertTrue(teacher.get(path+"/monitor").at("/rows/0/user/seenAt").isNull());
        teacher.post("exams/"+closed+"/close",Map.of(),200);
        long recent=teacher.post("exams",form,200).get("id").asLong();
        var receipt=Map.of("ids",List.of(first,first,closed,recent,999999L));
        teacher.post("exams/received",receipt,403);
        new Session().post("exams/received",receipt,401);
        assertEquals(Map.of("ok",true),mapper.convertValue(student.post("exams/received",receipt,200),Map.class));
        var rows=teacher.get(path+"/monitor").path("rows");
        long stamp=rows.at("/0/user/seenAt").asLong();
        assertTrue(stamp>0);
        assertTrue(rows.at("/1/user/seenAt").isNull());
        student.post("exams/received",receipt,200);
        assertEquals(stamp,teacher.get(path+"/monitor").at("/rows/0/user/seenAt").asLong());
        assertTrue(teacher.get("exams/"+closed+"/monitor").at("/rows/0/user/seenAt").isNull());
        assertTrue(teacher.get("exams/"+recent+"/monitor").at("/rows/0/user/seenAt").isNull());
        assertTrue(student.get(path).required("received").asBoolean());
        for(var paper:student.get("exams"))assertEquals(first==paper.get("id").asLong(),paper.required("received").asBoolean());
    }
    @Test void desktopAndBrowserCannotSubmitOverEachOther() throws Exception {
        Session teacher=new Session().login("teacher","Teach@2026");
        Session student=new Session();
        long exam=teacher.post("exams",Map.of("title","跨端保护","clazz","软件二班","bankId",1,
            "minutes",10,"total",100),200).get("id").asLong();
        String path="exams/"+exam;
        assertTrue(teacher.get(path+"/monitor").at("/rows/0/user/seenAt").isNull());
        student.post("login",Map.of("role","STUDENT","username","24202010321","name","秦川"),200);
        student.get("exams");
        assertTrue(teacher.get(path+"/monitor").at("/rows/0/user/seenAt").isNull());
        var client=new OfflineApi(server());
        client.login("24202010321","秦川");
        var paper=client.start(exam);
        assertTrue(paper.at("/exam/received").asBoolean());
        assertTrue(teacher.get(path+"/monitor").at("/rows/0/user/seenAt").asLong()>0);
        long attempt=paper.at("/attempt/id").asLong();
        student.post(path+"/start",Map.of(),400);
        student.execute(student.api("attempts/"+attempt+"/submit").POST(HttpRequest.BodyPublishers.noBody()),403);
        assertEquals(0,teacher.get(path+"/monitor").at("/exam/submitted").asInt());
        var web=new Session();
        web.post("login",Map.of("role","STUDENT","username","24202010322","name","赵宁"),200);
        var webPaper=web.post(path+"/start",Map.of(),200);
        web.post(path+"/start?client=DESKTOP",Map.of(),400);
        assertEquals("WEB",webPaper.at("/attempt/clientMode").asText());
        assertEquals("DESKTOP",paper.at("/attempt/clientMode").asText());
    }
    @Test void hundredCandidatesSubmitTogether() throws Exception {
        Session teacher=new Session().login("teacher","Teach@2026");
        StringBuilder csv=new StringBuilder("学号,姓名,班级\n");
        for(int i=0;i<100;i++) csv.append("s").append(i).append(",考生").append(i).append(",并发班\n");
        assertEquals(100,teacher.upload(csv.toString(),200).path("count").asInt());
        long examId=teacher.post("exams",Map.of("clazz","并发班","title","百人联测","minutes",30,
            "bankId",1,"total",100),200).path("id").asLong();
        String path="exams/"+examId;
        var correct=Files.readAllBytes(Path.of("examples","读书节-满分样例.zip"));
        var raw=Files.readAllBytes(Path.of("examples","读书节-初始素材.zip"));
        // Share connections, but keep the actual session cookie and submission token per student.
        var http=HttpClient.newHttpClient();
        var pool=Executors.newFixedThreadPool(100);
        var ready=new CountDownLatch(100);
        var release=new CountDownLatch(1);
        List<Future<Long>> jobs=new ArrayList<>();
        try {
            for(int i=0;i<100;i++){
                final int n=i;
                jobs.add(pool.submit(()->{
                    var login=HttpRequest.newBuilder(URI.create(server()+"/api/login"))
                        .header("Content-Type","application/json")
                        .POST(HttpRequest.BodyPublishers.ofByteArray(mapper.writeValueAsBytes(
                            Map.of("role","STUDENT","username","s"+n,"name","考生"+n)))).build();
                    var auth=http.send(login,HttpResponse.BodyHandlers.discarding());
                    assertEquals(200,auth.statusCode());
                    String cookie=auth.headers().firstValue("set-cookie").orElseThrow().split(";",2)[0];
                    var start=HttpRequest.newBuilder(URI.create(server()+"/api/"+path+"/start"))
                        .header("Cookie",cookie).POST(HttpRequest.BodyPublishers.noBody()).build();
                    var assigned=http.send(start,HttpResponse.BodyHandlers.ofByteArray());
                    assertEquals(200,assigned.statusCode());
                    var paper=mapper.readTree(assigned.body());
                    long id=paper.at("/attempt/id").asLong();
                    ready.countDown();
                    assertTrue(release.await(60,TimeUnit.SECONDS));
                    var graded=OfflineApi.upload(server(),id,paper.path("token").asText(),"联测",false,n%2==0?correct:raw);
                    assertEquals(n%2==0?100:0,graded.at("/attempt/score").asInt(-1));
                    assertEquals("s"+n,graded.at("/user/username").asText());
                    return id;
                }));
            }
            assertTrue(ready.await(40,TimeUnit.SECONDS),"未全部领取试卷");
            assertEquals(100,teacher.get(path+"/monitor").at("/exam/active").asInt());
            long t=System.nanoTime();
            release.countDown();
            Set<Long> ids=new HashSet<>();
            for(var job:jobs) assertTrue(ids.add(job.get(50,TimeUnit.SECONDS)));
            System.out.printf("100 concurrent submissions: %d ms in total%n",(System.nanoTime()-t)/1_000_000);
            var stats=teacher.get(path+"/monitor");
            assertEquals(100,stats.at("/exam/submitted").asInt());
            assertEquals(50,stats.get("average").asInt());
            assertEquals(50,stats.get("passRate").asInt());
            assertEquals(50,stats.get("excellentRate").asInt());
            try(var wb=new XSSFWorkbook(new ByteArrayInputStream(teacher.execute(teacher.api(path+"/export"),200)))){
                assertEquals(101,wb.getSheetAt(0).getPhysicalNumberOfRows());
                assertEquals(1001,wb.getSheetAt(1).getPhysicalNumberOfRows());
                assertEquals(21,wb.getSheetAt(2).getPhysicalNumberOfRows());
            }
        } finally {
            release.countDown();
            pool.shutdownNow();
        }
    }
    JsonNode importSet(Session staff,String name,byte[] bytes,boolean save,int code) throws Exception{
        var data=HttpRequest.BodyPublishers.concat(
            HttpRequest.BodyPublishers.ofString("--item\r\nContent-Disposition: form-data; name=\"file\"; filename=\""+name+"\"\r\nContent-Type: application/octet-stream\r\n\r\n"),
            HttpRequest.BodyPublishers.ofByteArray(bytes),HttpRequest.BodyPublishers.ofString("\r\n--item--\r\n"));
        return mapper.readTree(staff.execute(staff.api("banks/import?save="+save)
                .header("Content-Type","multipart/form-data; boundary=item").POST(data),code));
    }
    private JsonNode submitOptions(Session student,long id,String answers)throws Exception{
        String raw="--test\r\nContent-Disposition: form-data; name=\"answers\"\r\n\r\n"+answers+"\r\n--test--\r\n";
        return mapper.readTree(student.execute(student.api("attempts/"+id+"/submit")
            .header("Content-Type","multipart/form-data; boundary=test").POST(HttpRequest.BodyPublishers.ofString(raw)),200));
    }
    @Test void directDeliveryIsAtomicAndResultsArePrivate()throws Exception{
        var teacher=new Session().login("teacher","Teach@2026");
        teacher.upload("001234,考生甲,定向班\n001235,考生乙,定向班\n001236,考生丙,定向班\n001237,考生丁,其他班",200);
        var student=new Session();
        student.post("login",Map.of("username","001234","credential","不匹配"),401);
        student.post("login",Map.of("username","001234","credential","考生甲","role","ADMIN"),401);
        var login=student.post("login",Map.of("username","001234","credential","考生甲"),200);
        assertEquals("STUDENT",login.get("role").asText());
        assertTrue(student.get("exams").isEmpty());
        for(String route:List.of("users","banks","backup"))student.execute(student.api(route),403);
        student.execute(student.api("practices"),404);
        student.post("practices/1/open",Map.of(),404);
        var xlsx=teacher.execute(teacher.api("banks/template"),200);
        var before=teacher.get("banks").size();
        importSet(student,"test.xlsx",xlsx,true,403);
        assertEquals(2,importSet(teacher,"test.xlsx",xlsx,false,200).at("/bank/rules").size());
        assertEquals(before,teacher.get("banks").size());
        var saved=importSet(teacher,"test.xlsx",xlsx,true,200).get("bank");
        assertEquals(before+1,teacher.get("banks").size());
        var bankId=saved.get("id").asLong();
        assertTrue(bankId>0);
        int examsBefore=teacher.get("exams").size();
        String trial="banks/"+bankId+"/trial";
        student.execute(student.api(trial).POST(HttpRequest.BodyPublishers.noBody()),403);
        student.execute(student.api("banks/"+bankId+"/materials"),403);
        var scores=mapper.readTree(teacher.execute(teacher.api(trial+"?answers="+
            URLEncoder.encode("{\"0\":\"B\",\"1\":\"ABC\"}",UTF_8)).POST(HttpRequest.BodyPublishers.noBody()),200));
        assertEquals(5,scores.get(0).get("earned").asInt());assertEquals(5,scores.get(1).get("earned").asInt());
        assertEquals(examsBefore,teacher.get("exams").size());
        var form=new HashMap<String,Object>(Map.of("title","选择考试","clazz","定向班","bankId",bankId,"minutes",10,"total",100));
        form.put("mode","DIRECT");
        teacher.post("exams",form,400);
        for(var invalid:List.of(List.of(),List.of("001234","001234"),List.of("001234","001237"),List.of("teacher"),List.of("absent"))){
            form.put("recipients",invalid);
            teacher.post("exams",form,400);
        }
        form.put("recipients",List.of("001234","001236"));
        form.put("mode","BROADCAST");
        teacher.post("exams",form,400);
        assertEquals(examsBefore,teacher.get("exams").size());
        form.put("mode","DIRECT");
        student.post("exams",form,403);
        var formal=teacher.post("exams",form,200);
        var f="exams/"+formal.get("id");
        assertEquals(2,formal.get("count").asInt());
        assertEquals("DIRECT",formal.get("mode").asText());
        assertEquals("DIRECT",student.get("exams").get(0).get("mode").asText());
        student.post("exams/received",Map.of("ids",List.of(formal.get("id"))),200);
        var roster=teacher.get(f+"/monitor").path("rows");
        assertEquals(2,roster.size());
        assertTrue(roster.at("/0/user/seenAt").asLong()>0);
        assertTrue(roster.at("/1/user/seenAt").isNull());
        var other=new Session();
        other.post("login",Map.of("username","001235","credential","考生乙"),200);
        assertTrue(other.get("exams").isEmpty());
        var response=other.post("exams/received",Map.of("ids",List.of(formal.get("id"))),200);
        assertEquals(Map.of("ok",true),mapper.convertValue(response,Map.class));
        assertEquals(roster,teacher.get(f+"/monitor").path("rows"));
        other.execute(other.api(f),403);
        other.execute(other.api(f+"/materials"),403);
        other.post(f+"/start",Map.of(),403);
        var started=student.post(f+"/start",Map.of(),200);
        assertEquals("",started.at("/exam/rules/0/expected").asText());
        assertEquals("",started.at("/exam/rules/0/explanation").asText());
        assertTrue(started.at("/exam/rules/0/param").asText().contains("xlsx"));
        var attempt=started.at("/attempt/id").asLong();
        var result=submitOptions(student,attempt,"{\"0\":\"B\"}");
        assertEquals("SUBMITTED",result.at("/attempt/status").asText());
        assertTrue(result.at("/items/1/reason").asText().contains("ABC"));
        other.execute(other.api("attempts/"+attempt),403);
        // A student who was offline at publication time still receives the paper.
        var later=new Session();
        later.post("login",Map.of("username","001236","credential","考生丙"),200);
        assertEquals(1,later.get("exams").size());
        assertEquals(50,result.at("/attempt/score").asInt());
        teacher.post(f+"/close",Map.of(),200);
        assertEquals(1,student.get("exams").size());
        student.post(f+"/start",Map.of(),400);
        var stats=teacher.get(f+"/monitor");
        assertEquals(1,stats.at("/exam/submitted").asInt());
        assertEquals(50,stats.at("/rows/0/parts/CHOICE").asInt());
        assertEquals(1,stats.at("/rows/0/rank").asInt());
        try(var wb=new XSSFWorkbook(new ByteArrayInputStream(teacher.execute(teacher.api(f+"/export"),200)))){
            assertEquals("选择题",wb.getSheetAt(0).getRow(0).getCell(17).getStringCellValue());
            assertEquals(50,wb.getSheetAt(0).getRow(1).getCell(17).getNumericCellValue());
            assertEquals(2,wb.getSheetAt(1).getPhysicalNumberOfRows());
        }
    }
    @Test void mixedExamAndDesktopUpload()throws Exception{
        var teacher=new Session().login("teacher","Teach@2026");
        teacher.upload("003456,桌面考生,混合卷班",200);
        var client=new OfflineApi(server());client.login("003456","桌面考生");
        assertTrue(client.exams().isEmpty());
        var correct=Map.of(0,"A",1,"B",2,"ABD",3,"C",4,"ABC");
        var mixed=java.util.stream.StreamSupport.stream(teacher.get("banks").spliterator(),false)
            .filter(b->b.get("name").asText().contains("选择与实操")).findFirst().orElseThrow();
        var form=Map.of("title","混合统一考试","clazz","混合卷班","bankId",mixed.get("id"),"minutes",30,"total",100);
        var exam=teacher.post("exams",form,200);
        var id=exam.get("id").asLong();
        var start=client.start(id);
        var done=Files.readAllBytes(Path.of("examples/读书节-满分样例.zip"));
        var result=OfflineApi.upload(server(),start.at("/attempt/id").asLong(),start.get("token").asText(),"",false,done,correct);
        assertEquals(100,result.at("/attempt/score").asInt());
        assertEquals(25,result.get("items").size());
        assertEquals(50,teacher.get("exams/"+id+"/monitor").at("/rows/0/parts/CHOICE").asInt());
    }
    @Test void oldPackageConversionAndRoundTrip()throws Exception{
        var staff=new Session().login("teacher","Teach@2026");
        var original=GradingArchive.read(Files.readAllBytes(Path.of("examples/读书节-初始素材.zip")),false).files;
        var solution=GradingArchive.read(Files.readAllBytes(Path.of("examples/读书节-满分样例.zip")),false).files;
        Map<String,byte[]> pkg=new LinkedHashMap<>(),perfect=new LinkedHashMap<>();
        var questions=new ArrayList<Object>();
        int i=0;
        for(String f:List.of("通知.docx","借阅.xlsx","推介.pptx")){
            i++;
            String dir="Questions/Question_"+i+"/";
            String ext=f.substring(f.indexOf('.'));
            var src=dir+"Source"+ext;var std=dir+"Standard"+ext;
            pkg.put(src,original.get(f));pkg.put(std,solution.get(f));
            perfect.put("第"+i+"题/Source"+ext,solution.get(f));
            questions.add(Map.of("Title","题目"+i,"Id",i,"Score",30,"SourceFile",src.replace('/','\\'),"StandardFile",std));
        }
        pkg.put("exam.json",mapper.writeValueAsBytes(Map.of("Name","兼容测试","Questions",questions)));
        var bank=importSet(staff,"demo.wpexam",BankFiles.zip(pkg),true,200).get("bank");
        var rules=mapper.convertValue(bank.get("rules"),new com.fasterxml.jackson.core.type.TypeReference<List<Grader.Rule>>(){});
        assertEquals(90,Grader.grade(rules,BankFiles.zip(perfect)).stream().mapToInt(Grader.Item::earned).sum());
        var portable=staff.execute(staff.api("banks/"+bank.get("id")+"/export"),200);
        var assets=GradingArchive.read(GradingArchive.read(portable,false).files.get("materials.zip"),false).files;
        assertEquals(3,assets.size());
        assertTrue(assets.keySet().stream().allMatch(x->x.contains("Source.")));
        assertEquals(0,Grader.grade(rules,BankFiles.zip(assets)).stream().mapToInt(Grader.Item::earned).sum());
        var again=importSet(staff,"demo.zip",portable,true,200).get("bank");
        assertEquals(bank.get("rules"),again.get("rules"));
        importSet(staff,"bad.zip",BankFiles.zip(Map.of("bad.txt",new byte[1])),true,400);
        importSet(staff,"bad.json","[{\"type\":\"CHOICE_SINGLE\",\"expected\":\"B\",\"param\":\"A\"}]".getBytes(UTF_8),true,400);
    }
    @Test void deletingBankDoesNotBreakExistingPapersOrGrades()throws Exception{
        var teacher=new Session().login("teacher","Teach@2026");
        var student=new Session();
        student.post("login",Map.of("username","24202010315","credential","黄志旺"),200);
        int before=teacher.get("banks").size();
        byte[] original=Files.readAllBytes(Path.of("examples","读书节-初始素材.zip"));
        var content=BankFiles.zip(Map.of("materials.zip",original,
                "bank.json",mapper.writeValueAsBytes(Map.of("name","待删除题库","rules",Grader.defaults()))));
        var bank=importSet(teacher,"bank.zip",content,true,200).get("bank");
        String path="banks/"+bank.get("id");
        var form=Map.of("title","保留的已发考试","clazz","软件一班","bankId",bank.get("id"),"minutes",15,"total",100);
        var exam=teacher.post("exams",form,200);
        String paper="exams/"+exam.get("id");
        student.execute(student.api(path).DELETE(),403);
        assertTrue(mapper.readTree(teacher.execute(teacher.api(path).DELETE(),200)).path("deleted").asBoolean());
        assertEquals(before,teacher.get("banks").size());
        teacher.execute(teacher.api(path).DELETE(),404);
        teacher.execute(teacher.api(path+"/materials"),404);
        teacher.execute(teacher.api(path+"/export"),404);
        teacher.post(path+"/trial",Map.of(),404);
        teacher.post("banks?name=copy&rules=%5B%5D&sourceId="+bank.get("id"),Map.of(),404);
        teacher.post("exams",form,404);
        assertArrayEquals(original,student.execute(student.api(paper+"/materials"),200));
        var start=student.post(paper+"/start",Map.of(),200);
        var answer=Files.readAllBytes(Path.of("examples","读书节-满分样例.zip"));
        var score=OfflineApi.upload(server(),start.at("/attempt/id").asLong(),start.get("token").asText(),"",false,answer);
        assertEquals(100,score.at("/attempt/score").asInt());
        assertEquals(100,teacher.get(paper+"/monitor").get("average").asInt());
    }
    @Test void singleModuleAndSchedule() throws Exception {
        var teacher=new Session().login("teacher","Teach@2026");
        var e=teacher.post("exams",Map.of("title","专项","clazz","软件一班","minutes",5,"bankId",2,
            "total",33,"startAt",System.currentTimeMillis()+600000),200);
        int sum=0;
        for(var r:e.get("rules"))sum+=r.get("points").asInt();
        assertEquals(33,sum); assertEquals(1,e.get("modules").size());
        var student=new Session();
        student.post("login",Map.of("role","STUDENT","username","24202010315","name","同名"),401);
        student.post("login",Map.of("role","STUDENT","username","24202010315","name","黄志旺"),200);
        String path="exams/"+e.get("id");
        student.post(path+"/start",Map.of(),400);
        student.execute(student.api(path+"/materials"),400);
        student.post(path+"/close",Map.of(),403);
    }
}
