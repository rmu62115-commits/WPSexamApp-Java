package cn.campus.exam;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.net.*;
import java.net.http.*;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import static org.junit.jupiter.api.Assertions.*;

/** Real connectors and sessions, including attempts to reuse a cookie on the other port. */
@SpringBootTest(webEnvironment=SpringBootTest.WebEnvironment.RANDOM_PORT,properties={
    "spring.datasource.url=jdbc:h2:mem:split;DB_CLOSE_DELAY=-1",
    "spring.datasource.password=testing", "exam.demo=true","EXAM_TEACHER_PASSWORD=Teach@2026"})
class PortalsTest {
    @Autowired Portals portals;
    final HttpClient http=HttpClient.newBuilder().proxy(HttpClient.Builder.NO_PROXY).build();
    final ObjectMapper json=new ObjectMapper();
    HttpResponse<String> send(String url,String path,String cookie,Map<String,String> login,int status)throws Exception{
        var req=HttpRequest.newBuilder(URI.create(url+"/api/"+path));
        if(cookie!=null)req.header("Cookie",cookie);
        if(login!=null)req.header("Content-Type","application/json")
            .POST(HttpRequest.BodyPublishers.ofByteArray(json.writeValueAsBytes(login)));
        var response=http.send(req.build(),HttpResponse.BodyHandlers.ofString());
        assertEquals(status,response.statusCode(),()->response.uri()+" "+response.body());
        return response;
    }
    String session(String url,Map<String,String> login)throws Exception{
        return send(url,"login",null,login,200).headers().firstValue("Set-Cookie").orElseThrow().split(";")[0];
    }
    @Test void teacherAndStudentSessionsStayOnTheirOwnPorts()throws Exception{
        var t=portals.teacherUrl();
        var s=portals.studentUrl();
        assertNotEquals(URI.create(t).getPort(),URI.create(s).getPort());
        assertTrue(ServerLauncher.isTeacher(t));
        assertFalse(ServerLauncher.isTeacher(s));
        var info=json.readTree(send(s,"entry",null,null,200).body());
        assertEquals("STUDENT",info.path("role").asText());
        assertTrue(info.path("teacherUrl").asText().isEmpty());
        assertEquals("[]",send(s,"demo-accounts",null,null,200).body());
        var teacher=Map.of("username","teacher","credential","Teach@2026");
        var student=Map.of("username","24202010315","credential","黄志旺");
        send(t,"login",null,student,401);
        send(s,"login",null,teacher,401);
        send(s,"login",null,Map.of("username","teacher","role","STUDENT","credential","Teach@2026"),401);
        var tc=session(t,teacher);
        var sc=session(s,student);
        send(t,"me",sc,null,403);
        send(s,"me",tc,null,403);
        send(s,"users",sc,null,403);
        send(t,"users",tc,null,200);
        assertEquals(s,json.readTree(send(t,"room",tc,null,200).body()).path("server").asText());
        send(s,"exams",sc,null,200);
    }
    @Test void automaticSetupAvoidsVirtualNetworksAndWorksWithoutLan(){
        var vpn=new RoomSetup.Adapter("10.10.0.1","VPN",true);
        var lan=new RoomSetup.Adapter("192.168.0.11","Class",false);
        assertEquals("127.0.0.1",RoomSetup.automatic(List.of(vpn),null));
        assertEquals("127.0.0.1",RoomSetup.automatic(List.of(),null));
        assertEquals(lan.address(),RoomSetup.automatic(List.of(vpn,lan),null));
        assertEquals(vpn.address(),RoomSetup.automatic(List.of(vpn,lan),vpn.address()));
    }
}
