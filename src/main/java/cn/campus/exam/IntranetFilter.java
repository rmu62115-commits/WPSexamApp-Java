package cn.campus.exam;

import org.springframework.core.annotation.Order;
import org.springframework.core.Ordered;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;
import jakarta.servlet.*;
import jakarta.servlet.http.*;
import java.net.*;
import java.io.IOException;
import java.util.*;
import static cn.campus.exam.Models.User;

@Component
@Order(Ordered.HIGHEST_PRECEDENCE+20)
class IntranetFilter extends OncePerRequestFilter {
    private final Portals portals;
    IntranetFilter(Portals portals){this.portals=portals;}
    static void deny(HttpServletResponse res,int code,String reason) throws IOException {
        res.setStatus(code);
        res.setContentType("application/json;charset=UTF-8");
        res.getWriter().write("{\"message\":\""+reason+"\"}");
    }
    static boolean local(InetAddress ip){
        return ip.isSiteLocalAddress() || ip.isLoopbackAddress() ||
            (ip instanceof Inet6Address && (ip.getAddress()[0]&254)==252);
    }
    @Override protected void doFilterInternal(HttpServletRequest req,HttpServletResponse res,FilterChain chain)
            throws ServletException,IOException {
        res.setHeader("X-Content-Type-Options","nosniff");
        res.setHeader("X-Frame-Options","DENY");
        res.setHeader("Referrer-Policy","same-origin");
        res.setHeader("Content-Security-Policy","default-src 'self'; style-src 'self' 'unsafe-inline'; img-src 'self' data: blob:; frame-ancestors 'none'; object-src 'none'; base-uri 'self'");
        InetAddress ip=InetAddress.getByName(req.getRemoteAddr());
        if(!local(ip)){deny(res,403,"仅限机房内网访问");return;}
        if(portals.teacher(req) && (!ip.isLoopbackAddress() ||
                !Set.of("127.0.0.1","localhost").contains(req.getServerName()))){
            deny(res,403,"教师入口仅限本机");return;
        }
        String origin=req.getHeader("Origin");
        if(origin!=null && !origin.equalsIgnoreCase(req.getScheme()+"://"+req.getHeader("Host"))){
            deny(res,403,"请从本服务页面操作");return;
        }
        String path=req.getRequestURI();
        if(path.startsWith("/api/")){
            res.setHeader("Cache-Control","no-store");
            boolean submit=path.matches("/api/attempts/[0-9]+/submit") && req.getHeader("X-Submit-Token")!=null;
            HttpSession session=req.getSession(false);
            User me=session==null?null:(User)session.getAttribute("who");
            boolean guest=Set.of("/api/login","/api/demo-accounts","/api/entry").contains(path);
            if(submit && !portals.accepts(req,"STUDENT")){deny(res,403,"请通过学生端交卷");return;}
            if(!guest && !submit && me==null){deny(res,401,"请先登录");return;}
            if(me!=null && !portals.accepts(req,me.role)){
                if(!guest){deny(res,403,"请使用对应的登录入口");return;}
                me=null;
            }
            if(me!=null)req.setAttribute("me",me);
        }
        chain.doFilter(req,res);
    }
}
