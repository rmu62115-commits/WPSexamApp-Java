package cn.campus.exam;

import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import jakarta.servlet.http.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import static cn.campus.exam.Models.*;
import static cn.campus.exam.Failure.*;

@Service
class Accounts {
    private final Store store;
    private final BCryptPasswordEncoder encoder;
    Accounts(Store store,BCryptPasswordEncoder encoder){this.store=store;this.encoder=encoder;}
    private String hash(String text){
        check(text!=null && !text.isBlank() && text.length()>=8 && text.getBytes(StandardCharsets.UTF_8).length<=72,"密码至少 8 位且不超过 72 字节");
        return encoder.encode(text);
    }
    record Login(String username,String credential,String name,String password,String role) {
        public String password(){return credential!=null?credential:password;}
    }
    boolean hasDemoPassword(String username,String role,String initial){
        var user=store.user(username);
        return user!=null && role.equals(user.role) && user.passwordHash!=null && encoder.matches(initial,user.passwordHash);
    }
    User login(Login form,String requiredRole){
        var u=store.user(field(form.username(),"账号",50));
        boolean ok=u!=null && requiredRole.equals(u.role) && (form.role()==null||form.role().equals(u.role)) && (u.isStudent()?
            u.name.equals(Objects.toString(form.credential()!=null?form.credential():form.name(),"").strip()):
            u.isTeacher() && u.passwordHash!=null && form.password()!=null
            && form.password().getBytes(StandardCharsets.UTF_8).length<=72 && encoder.matches(form.password(),u.passwordHash));
        if(!ok)throw new Failure(401,"账号、姓名或密码不匹配");
        u.passwordHash=null;
        return u;
    }
    User create(Account form){
        var u=new User();
        u.role=field(form.role(),"角色",10);
        check(Set.of("STUDENT","TEACHER").contains(u.role),"角色无效");
        u.username=field(form.username(),"账号",50);
        check(!"admin".equalsIgnoreCase(u.username),"请使用其他账号");
        check(!u.username.matches(".*\\s.*"),"账号不能包含空格");
        u.name=field(form.name(),"姓名",100);
        u.clazz=u.isStudent()?field(form.clazz(),"班级",100):"";
        if(!u.isStudent()) u.passwordHash=hash(form.password());
        check(!store.userExists(u.username),"账号已存在："+u.username);
        store.addUser(u);
        return u;
    }
    @Transactional
    public int enroll(List<Account> students){
        check(!students.isEmpty() && students.size()<=1000,"请提供 1 至 1000 行名单");
        for(var student:students)create(student);
        return students.size();
    }
    void change(User me,String old,String replacement){
        allowed(me.isTeacher());
        var user=store.user(me.username);
        check(old!=null && old.getBytes(StandardCharsets.UTF_8).length<=72
                && user!=null && user.passwordHash!=null && encoder.matches(old,user.passwordHash),"当前密码不正确");
        store.changePassword(me.username,hash(replacement));
    }
}

@RestController
@RequestMapping("/api")
class AccountController {
    private final Store store;
    private final Accounts accounts;
    private final LiveHub hub;
    private final Portals portals;
    AccountController(Store store,Accounts accounts,LiveHub hub,Portals portals){
        this.portals=portals;this.store=store;this.accounts=accounts;this.hub=hub;}
    @org.springframework.beans.factory.annotation.Value("${exam.demo:false}")
    private boolean demo;

    // Only advertise unchanged public examples on the local demo. Never return database passwords.
    @GetMapping("/demo-accounts") List<String> demoAccounts(HttpServletRequest request) {
        if(!demo || !portals.accepts(request,"TEACHER") || !Set.of("127.0.0.1","localhost","[::1]","::1").contains(request.getServerName())
            || !Set.of("127.0.0.1","::1","0:0:0:0:0:0:0:1").contains(request.getRemoteAddr()))return List.of();
        var names=new ArrayList<String>();
        if(accounts.hasDemoPassword("teacher","TEACHER","Teach@2026"))names.add("teacher");
        return names;
    }

    @PostMapping("/login") User login(@RequestBody Accounts.Login form,HttpServletRequest request) throws Exception {
        User me=accounts.login(form,portals.role(request));
        var old=request.getSession(false);
        if(old!=null){hub.forget(old);old.invalidate();}
        request.getSession().setAttribute("who",me);
        hub.touch(request.getSession(),me);
        return me;
    }
    @GetMapping("/pulse") Map<String,Boolean> pulse(@RequestAttribute User me,HttpSession session){
        hub.touch(session,me);return Map.of("ok",true);
    }
    @GetMapping("/me") User me(@RequestAttribute User me){return me;}
    @PostMapping("/logout") Map<String,Boolean> logout(HttpSession session){
        hub.forget(session);session.invalidate(); return Map.of("ok",true);
    }
    @PostMapping("/password") Map<String,Boolean> password(@RequestAttribute User me,@RequestBody Map<String,String> input){
        accounts.change(me,input.get("oldPassword"),input.get("newPassword"));return Map.of("ok",true);
    }
    @GetMapping("/classes") List<String> classes(@RequestAttribute User me){
        allowed(me.isTeacher());return store.classes();
    }
    @GetMapping("/users") List<User> users(@RequestAttribute User me){
        allowed(me.isTeacher());return store.users();
    }
    @PostMapping("/users") User add(@RequestAttribute User me,@RequestBody Account form){
        allowed(me.isTeacher());return accounts.create(form);
    }
    @PostMapping("/users/import") Map<String,Integer> enroll(@RequestAttribute User me,@RequestParam MultipartFile file){
        allowed(me.isTeacher());return Map.of("count",accounts.enroll(Spreadsheets.roster(file)));
    }
}
