package cn.campus.exam;

import jakarta.servlet.http.*;
import org.springframework.boot.system.ApplicationHome;
import org.springframework.core.env.Environment;
import org.springframework.core.io.*;
import org.springframework.web.bind.annotation.*;
import java.io.*;
import java.security.*;
import java.security.cert.X509Certificate;
import java.nio.file.*;
import java.util.*;
import java.util.zip.*;
import static java.nio.charset.StandardCharsets.UTF_8;
import static cn.campus.exam.Failure.*;

@RestController
class RoomController {
    private final LiveHub hub;
    private final Portals portals;
    private final Store store;
    private final Environment env;
    private final ResourceLoader resources;
    private final File file=new ApplicationHome(ExamApplication.class).getSource();
    private volatile ClientUpdate.Release release;
    RoomController(LiveHub hub,Store store,Environment env,ResourceLoader resources,Portals portals){
        this.portals=portals;
        this.hub=hub;this.store=store;this.env=env;this.resources=resources;
    }
    private boolean enabled(){
        return portals.secure() && !env.getProperty("exam.demo",Boolean.class,true) &&
                file!=null&&file.isFile()&&file.getName().endsWith(".jar");
    }
    @GetMapping("/api/entry") Portals.Entry entry(HttpServletRequest req){
        return portals.entry(req);
    }
    @GetMapping("/api/room") Map<String,Object> room(@RequestAttribute Models.User me,HttpServletRequest req){
        allowed(me.isTeacher());
        var online=hub.online();
        var list=store.users().stream().filter(Models.User::isStudent).toList();
        list.forEach(u->u.online=online.contains(u.username));
        return Map.of("students",list,"server",portals.studentUrl(),"version",ClientUpdate.VERSION,
                "packageReady",enabled(),"demo",env.getProperty("exam.demo",Boolean.class,true));
    }
    @GetMapping("/client/release") synchronized ClientUpdate.Release release(HttpServletRequest req)throws Exception{
        allowed(enabled() && req.isSecure());
        if(release==null)release=new ClientUpdate.Release(ClientUpdate.version(file.toPath()),file.length(),ClientUpdate.digest(file.toPath()));
        return release;
    }
    @GetMapping("/client/program") void program(HttpServletRequest req,HttpServletResponse res)throws IOException{
        allowed(enabled() && req.isSecure());
        res.setContentType("application/java-archive");res.setContentLengthLong(file.length());
        Files.copy(file.toPath(),res.getOutputStream());
    }
    @GetMapping("/api/room/package") void bundle(@RequestAttribute Models.User me,HttpServletRequest req,HttpServletResponse res)throws Exception{
        allowed(me.isTeacher()&&enabled());
        var ks=KeyStore.getInstance("PKCS12");
        try(var in=resources.getResource(env.getRequiredProperty("server.ssl.key-store")).getInputStream()){
            ks.load(in,env.getRequiredProperty("server.ssl.key-store-password").toCharArray());
        }
        String alias=env.getProperty("server.ssl.key-alias");
        if(alias==null)for(var key:Collections.list(ks.aliases()))if(ks.isKeyEntry(key)){alias=key;break;}
        check(alias!=null,"服务证书缺少密钥条目");
        var cert=(X509Certificate)ks.getCertificate(alias);
        cert.checkValidity();
        res.setContentType("application/zip");
        res.setHeader("Content-Disposition","attachment; filename=WPS-Student-"+ClientUpdate.VERSION+".zip");
        try(var zip=new ZipOutputStream(res.getOutputStream())){
            zip.setLevel(0);
            put(zip,"dist/server.txt",portals.studentUrl().getBytes(UTF_8));
            put(zip,"dist/teacher.cer",cert.getEncoded());
            put(zip,"启动学生端.cmd",new ClassPathResource("student.cmd").getContentAsByteArray());
            put(zip,"使用说明.txt",("仅从任课教师处领取本包。请将整个目录解压后运行“启动学生端.cmd”，需要 Java 17 和 WPS。\r\n服务地址为 "+portals.studentUrl()+"。启动时检查更新，断网时保留本地版本。请保留 student-data 和答题目录。").getBytes(UTF_8));
            zip.putNextEntry(new ZipEntry("WPS-Student/dist/wps-exam.jar"));
            Files.copy(file.toPath(),zip);zip.closeEntry();
        }
    }
    private static void put(ZipOutputStream out,String name,byte[] bytes)throws IOException{
        out.putNextEntry(new ZipEntry("WPS-Student/"+name));out.write(bytes);out.closeEntry();
    }
}
