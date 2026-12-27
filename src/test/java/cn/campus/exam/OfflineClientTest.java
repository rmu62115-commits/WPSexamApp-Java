package cn.campus.exam;

import com.fasterxml.jackson.databind.JsonNode;
import com.sun.net.httpserver.HttpServer;
import com.sun.net.httpserver.HttpsServer;
import com.sun.net.httpserver.HttpsConfigurator;
import javax.net.ssl.*;
import java.security.KeyStore;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.*;
import java.net.*;
import java.nio.file.*;
import java.nio.file.attribute.DosFileAttributeView;
import java.util.*;
import java.util.concurrent.atomic.*;
import java.util.zip.*;

import static cn.campus.exam.OfflineApi.JSON;
import static java.nio.charset.StandardCharsets.UTF_8;
import static org.junit.jupiter.api.Assertions.*;

class OfflineClientTest {
    @TempDir Path base;

    private static JsonNode user() {
        return JSON.valueToTree(Map.of("username","001","name","测试学生","clazz","一班"));
    }
    private static JsonNode ticket(long seconds) {
        long now=System.currentTimeMillis();
        var rule=new Grader.Rule("FILE_TEXT","测试.txt","","原文","填写原文",10);
        return JSON.valueToTree(Map.of("now",now,"token","once-only-ticket",
                "attempt",Map.of("id",123,"deadline",now+seconds*1000),
                "exam",Map.of("id",1,"title","演练","rules",List.of(rule))));
    }
    private static byte[] archive(String path) throws Exception {
        var data=new ByteArrayOutputStream();
        try (var zip=new ZipOutputStream(data)) {
            zip.putNextEntry(new ZipEntry(path));
            zip.write("原文".getBytes(UTF_8));
            zip.closeEntry();
        }
        return data.toByteArray();
    }

    @Test void compactViewShowsOnlyOperationsAndScalesWithoutChangingAnswers()throws Exception{
        var rules=List.of(new Grader.Rule("CHOICE_SINGLE","单选题","选项1\n选项2","","选择",20),
                new Grader.Rule("FILE_TEXT","阅读.txt","","正文","填写读书笔记",40),
                new Grader.Rule("WORD_TEXT","通知.docx","","正文","完成通知",40));
        javax.swing.SwingUtilities.invokeAndWait(()->{
            var panel=new OfflineUi.TaskPanel(rules,()->{});
            assertEquals(2,panel.jump.getItemCount());
            assertTrue(panel.instruction.getText().contains("填写读书笔记"));
            assertFalse(panel.instruction.isEditable());
            assertFalse(panel.prev.isEnabled());
            panel.next.doClick(0);
            assertTrue(panel.instruction.getText().contains("通知.docx"));
            assertFalse(panel.next.isEnabled());
            panel.size.setSelectedItem("75%");
            assertEquals(12,panel.instruction.getFont().getSize());
            assertEquals("2 / 2",panel.position.getText());
            panel.size.setSelectedItem("150%");
            assertEquals(24,panel.instruction.getFont().getSize());
            panel.prev.doClick(0);
            assertEquals(0,panel.jump.getSelectedIndex());
        });
    }

    @Test void offlineChoicesSurviveRestart() throws Exception {
        try(var vault=new OfflineVault(base)) {
            Path folder=OfflineFiles.prepare(base,archive("测试.txt"));
            var job=OfflineAttempt.create(vault,"http://127.0.0.1",user(),folder,ticket(120));
            job.data.rules=List.of(
                    new Grader.Rule("CHOICE_SINGLE","单选题","甲\n乙","","选一项",40),
                    new Grader.Rule("CHOICE_MULTI","多选题","甲\n乙\n丙","","选多项",60));
            javax.swing.SwingUtilities.invokeAndWait(()->{
                var doc=OfflineUi.paper(job,Runnable::run).getStyledDocument();
                var buttons=new ArrayList<javax.swing.AbstractButton>();
                for(int i=0;i<doc.getLength();i++){
                    var attrs=doc.getCharacterElement(i).getAttributes();
                    var control=javax.swing.text.StyleConstants.getComponent(attrs);
                    if(control instanceof javax.swing.AbstractButton b)buttons.add(b);
                }
                assertEquals(5,buttons.size());
                for(int index:new int[]{0,1,4,2})buttons.get(index).doClick(0);
            });
            assertEquals(Map.of(0,"B",1,"AC"),job.data.answers);
            assertEquals(job.data.answers,OfflineAttempt.restore(vault,job.id).data.answers);
        }
    }

    @Test void chinesePathsDosFlagsAndTemporaryFiles() throws Exception {
        Path folder=OfflineFiles.prepare(base,archive("操作/测试.txt"));
        assertNotEquals(base,folder);
        Files.writeString(folder.resolve("~$测试.txt"),"临时文件");
        Files.createDirectory(folder.resolve("空文件夹"));
        var view=Files.getFileAttributeView(folder.resolve("操作/测试.txt"),DosFileAttributeView.class);
        if (view!=null) view.setHidden(true);
        var snapshot=OfflineFiles.scan(folder);
        assertEquals(Set.of("操作/","操作/测试.txt","空文件夹/"),snapshot.index().keySet());
        var rules=List.of(new Grader.Rule("FILE_TEXT","操作/测试.txt","","原文","原文",10),
                new Grader.Rule("FILE_ATTRIBUTE","操作/测试.txt","hidden","true","隐藏",5));
        var items=Grader.grade(rules,snapshot.zip());
        assertEquals(10,items.get(0).earned());
        if (view!=null) assertEquals(5,items.get(1).earned());
    }

    @Test void suppliedExampleSurvivesFullExtractionAndRepack() throws Exception {
        Path folder=OfflineFiles.prepare(base,Files.readAllBytes(Path.of("examples/读书节-满分样例.zip")));
        var items=Grader.grade(Grader.defaults(),OfflineFiles.scan(folder).zip());
        assertEquals(100,items.stream().mapToInt(Grader.Item::earned).sum(),items.toString());
    }

    @Test void rejectUnsafePathsAndExternalServers() throws Exception {
        for (String name:List.of("../bad.txt","dir/../f","/foo","C:\\bad.txt","NUL.txt","x:ads"))
            assertThrows(IOException.class,()->OfflineFiles.prepare(base,archive(name)));
        assertFalse(Files.exists(base.resolve("bad.txt")));
        assertThrows(IOException.class,()->OfflineApi.validated("https://8.8.8.8/"));
        assertThrows(IOException.class,()->OfflineApi.validated("file:///C:/"));
        assertThrows(IOException.class,()->OfflineApi.validated("http://192.168.0.5:1234"));
        assertThrows(IOException.class,()->OfflineApi.validated("https://192.168.0.5:99999"));
        assertEquals("http://127.0.0.1:8080",OfflineApi.validated("http://127.0.0.1:8080/"));
    }

    @Test void studentPortalReceivesRoleAndExamDeliveryMode() throws Exception {
        var service=HttpServer.create(new InetSocketAddress("127.0.0.1",0),0);
        var login=new AtomicReference<JsonNode>();
        var role=new AtomicReference<>("TEACHER");
        service.createContext("/api/entry",x->{
            try(x){
                byte[] body=JSON.writeValueAsBytes(Map.of("role",role.get()));
                x.sendResponseHeaders(200,body.length);x.getResponseBody().write(body);
            }
        });
        service.createContext("/api/login",x->{
            try(x){
                login.set(JSON.readTree(x.getRequestBody()));
                byte[] body=JSON.writeValueAsBytes(Map.of("role","STUDENT"));
                x.sendResponseHeaders(200,body.length);x.getResponseBody().write(body);
            }
        });
        service.start();
        try{
            String address="http://127.0.0.1:"+service.getAddress().getPort();
            assertThrows(IOException.class,()->new OfflineApi(address).login("001","张三"));
            assertNull(login.get());
            role.set("STUDENT");
            new OfflineApi(address).login("001","张三");
            assertEquals("STUDENT",login.get().path("role").asText());
            assertEquals("点对点下发",OfflineClient.delivery(JSON.valueToTree(Map.of("mode","DIRECT"))));
            assertEquals("全班广播",OfflineClient.delivery(JSON.valueToTree(Map.of("mode","BROADCAST"))));
        }finally{service.stop(0);}
    }

    @Test void queuedExamCanFollowChangedPortOnVerifiedTeacherOnly() throws Exception {
        RoomSetup.certificate(base,"127.0.0.1");
        System.clearProperty("EXAM_TLS_PASSWORD");System.clearProperty("EXAM_TLS_STORE");
        Files.copy(base.resolve("teacher-127.0.0.1.cer"),base.resolve("teacher.cer"));
        var keys=KeyStore.getInstance("PKCS12");
        char[] pass=Files.readString(base.resolve("teacher-127.0.0.1.key")).strip().toCharArray();
        try(var input=Files.newInputStream(base.resolve("teacher-127.0.0.1.p12"))){keys.load(input,pass);}
        var managers=KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm());
        managers.init(keys,pass);
        var context=SSLContext.getInstance("TLS");
        context.init(managers.getKeyManagers(),null,null);
        var service=HttpsServer.create(new InetSocketAddress("127.0.0.1",0),0);
        service.setHttpsConfigurator(new HttpsConfigurator(context));
        service.createContext("/api/entry",x->{
            try(x){
                byte[] body=JSON.writeValueAsBytes(Map.of("role","STUDENT"));
                x.sendResponseHeaders(200,body.length);x.getResponseBody().write(body);
            }
        });
        service.start();
        try(var vault=new OfflineVault(base)){
            String current="https://127.0.0.1:"+service.getAddress().getPort();
            String old;
            try(var prior=new ServerSocket(0,1,InetAddress.getByName("127.0.0.1"))){
                old="https://127.0.0.1:"+prior.getLocalPort();
            }
            var job=OfflineAttempt.create(vault,old,user(),OfflineFiles.prepare(base,archive("测试.txt")),ticket(90));
            job.finish(false,false);
            assertTrue(OfflineAttempt.restore(vault,job.id).matches(current,"001","测试学生"));
            Files.writeString(base.resolve("server.txt"),current);
            var http=ClientUpdate.connection(base).build();
            assertEquals(current,ClientUpdate.endpoint(base,http,old));
            assertFalse(ClientUpdate.sameHost(old,"https://127.0.0.2:8443"));
            assertFalse(ClientUpdate.sameHost(old,"https://other@127.0.0.1:8443"));
            assertFalse(ClientUpdate.sameHost(old,"http://127.0.0.1:8443"));
            assertThrows(IOException.class,()->ClientUpdate.endpoint(base,http,"http://127.0.0.1:8443"));
            Files.writeString(base.resolve("teacher.cer"),"invalid");
            assertThrows(IOException.class,()->ClientUpdate.connection(base));
        }finally{service.stop(0);}
    }

    @Test void rebootAfterDeadlineSealsLastSnapshotAndProtectsToken() throws Exception {
        String id;
        Path folder=OfflineFiles.prepare(base,archive("测试.txt"));
        try(var vault=new OfflineVault(base)) {
            var job=OfflineAttempt.create(vault,"http://127.0.0.1",user(),folder,ticket(-1));
            id=job.id;
            assertFalse(new String(Files.readAllBytes(base.resolve(id+".ticket")),UTF_8).contains("once-only-ticket"));
        }
        Files.writeString(folder.resolve("测试.txt"),"过期作答");
        try(var vault=new OfflineVault(base)) {
            var restored=OfflineAttempt.restore(vault,id);
            restored.tick(true);
            assertEquals(OfflineAttempt.Phase.QUEUED,restored.data.phase);
            assertTrue(restored.data.auto);
            assertEquals(10,restored.score());
            byte[] data=Files.readAllBytes(base.resolve(id+".ticket"));
            data[data.length-1]^=1;
            Files.write(base.resolve(id+".ticket"),data);
            assertThrows(javax.crypto.AEADBadTagException.class,()->OfflineAttempt.restore(vault,id));
        }
    }

    @Test void timeoutIncludesLatestSavedEditAndIgnoresLaterChanges() throws Exception {
        try(var vault=new OfflineVault(base)) {
            Path folder=OfflineFiles.prepare(base,archive("测试.txt"));
            var job=OfflineAttempt.create(vault,"http://127.0.0.1",user(),folder,ticket(-1));
            Files.writeString(folder.resolve("测试.txt"),"新答案");
            job.tick(false);
            assertEquals(OfflineAttempt.Phase.QUEUED,job.data.phase);
            assertTrue(job.data.auto);
            assertEquals(0,job.score());
            assertTrue(job.data.logs.contains("修改 测试.txt"));
            Files.writeString(folder.resolve("测试.txt"),"原文");
            job.scan();
            job.tick(false);
            assertEquals(0,OfflineAttempt.restore(vault,job.id).score());
        }
    }

    @Test void interruptedFolderCannotOverwriteBackup() throws Exception {
        try(var vault=new OfflineVault(base)) {
            Path folder=OfflineFiles.prepare(base,archive("测试.txt"));
            var job=OfflineAttempt.create(vault,"http://127.0.0.1",user(),folder,ticket(120));
            Files.move(folder,folder.resolveSibling("已移动"));
            assertThrows(IOException.class,()->job.finish(false,false));
            assertTrue(job.running());
            job.finish(true,false);
            assertEquals(10,job.score());
            assertTrue(job.data.logs.contains("上次成功快照"));
        }
    }

    @Test void manualSubmitRetryIsDurableAndNeedsNoSessionCookie() throws Exception {
        HttpServer server=HttpServer.create(new InetSocketAddress("127.0.0.1",0),0);
        AtomicInteger count=new AtomicInteger();
        AtomicReference<String> body=new AtomicReference<>(),token=new AtomicReference<>(),cookie=new AtomicReference<>();
        server.createContext("/api/entry",x->{
            try(x){
                byte[] data=JSON.writeValueAsBytes(Map.of("role","STUDENT"));
                x.sendResponseHeaders(200,data.length);x.getResponseBody().write(data);
            }
        });
        server.createContext("/api/attempts/123/submit",x->{
            try (x) {
                body.set(new String(x.getRequestBody().readAllBytes(),UTF_8));
                token.set(x.getRequestHeaders().getFirst("X-Submit-Token"));
                cookie.set(x.getRequestHeaders().getFirst("Cookie"));
                boolean fail=count.incrementAndGet()==1;
                var result=Map.of("attempt",Map.of("id",123,"status","SUBMITTED","score",10),
                        "user",Map.of("username",count.get()==2?"002":"001"),"exam",Map.of("id",1),
                        "items", List.of(Map.of("rule",ticket(1).at("/exam/rules/0"),"earned",10,"reason","符合要求")));
                byte[] bytes=JSON.writeValueAsBytes(fail?Map.of("message","暂时离线"):result);
                x.sendResponseHeaders(fail?503:200,bytes.length);
                x.getResponseBody().write(bytes);
            }
        });
        server.start();
        try(var vault=new OfflineVault(base)) {
            Path folder=OfflineFiles.prepare(base,archive("测试.txt"));
            var job=OfflineAttempt.create(vault,"http://127.0.0.1:"+server.getAddress().getPort(),user(),folder,ticket(100));
            job.event("切换窗口");
            job.finish(false,false);
            assertEquals(10,job.score());
            assertThrows(IOException.class,job::sync);
            var resume=OfflineAttempt.restore(vault,job.id);
            assertEquals(OfflineAttempt.Phase.QUEUED,resume.data.phase);
            assertThrows(IOException.class,resume::sync);
            assertEquals(OfflineAttempt.Phase.QUEUED,resume.data.phase);
            assertEquals("once-only-ticket",resume.data.token);
            resume.sync();
            assertEquals("once-only-ticket",token.get());
            assertNull(cookie.get());
            assertTrue(body.get().contains("切换窗口"));
            assertTrue(body.get().contains("filename=\"work.zip\""));
            assertEquals(OfflineAttempt.Phase.SYNCED,resume.data.phase);
            var end=OfflineAttempt.restore(vault,job.id);
            assertTrue(end.data.token.isEmpty());
            end.sync();
            assertEquals(3,count.get());
        } finally {server.stop(0);}
    }
}
