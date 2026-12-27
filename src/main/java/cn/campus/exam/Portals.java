package cn.campus.exam;

import jakarta.servlet.http.HttpServletRequest;
import org.apache.catalina.connector.Connector;
import org.springframework.boot.web.embedded.tomcat.TomcatServletWebServerFactory;
import org.springframework.boot.web.server.WebServerFactoryCustomizer;
import org.springframework.boot.web.servlet.context.ServletWebServerInitializedEvent;
import org.springframework.context.event.EventListener;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;

/** One process and database. Only the student connector can listen on a classroom adapter. */
@Component
final class Portals implements WebServerFactoryCustomizer<TomcatServletWebServerFactory> {
    record Entry(String role,boolean room,String studentUrl,String teacherUrl){}
    private final boolean secure;
    private final String address;
    private final Connector teacher;
    private volatile int studentPort;
    Portals(Environment env){
        secure=env.getProperty("server.ssl.enabled",Boolean.class,false);
        address=env.getRequiredProperty("server.address");
        teacher=new Connector(TomcatServletWebServerFactory.DEFAULT_PROTOCOL);
    }
    @Override public void customize(TomcatServletWebServerFactory factory){
        teacher.setPort(0); // kernel assigns a free port at bind time, including on repeated starts
        teacher.setProperty("address","127.0.0.1");
        teacher.setMaxPostSize(22*1024*1024);
        teacher.setProperty("maxSwallowSize",Integer.toString(22*1024*1024));
        factory.addAdditionalTomcatConnectors(teacher);
    }
    @EventListener void bound(ServletWebServerInitializedEvent event){
        studentPort=event.getWebServer().getPort();
    }
    boolean teacher(HttpServletRequest req){
        return !req.isSecure() && req.getLocalPort()==teacher.getLocalPort()
                && "127.0.0.1".equals(req.getLocalAddr());
    }
    boolean accepts(HttpServletRequest req,String role){
        return role(req).equals(role);
    }
    boolean secure(){return secure;}
    int studentPort(){return studentPort;}
    String studentUrl(){
        // Use separate hostnames on the demo so the two browser sessions do not share a cookie.
        String host=!secure && address.equals("127.0.0.1")?"localhost":address;
        if(host.contains(":"))host="["+host+"]";
        return (secure?"https://":"http://")+host+":"+studentPort;
    }
    String teacherUrl(){
        String host=secure && address.equals("127.0.0.1")?"localhost":"127.0.0.1";
        return "http://"+host+":"+teacher.getLocalPort();
    }
    String role(HttpServletRequest req){return teacher(req)?"TEACHER":"STUDENT";}
    Entry entry(HttpServletRequest req){
        String role=role(req);
        return new Entry(role,secure,studentUrl(),role.equals("STUDENT")?"":teacherUrl());
    }
}
