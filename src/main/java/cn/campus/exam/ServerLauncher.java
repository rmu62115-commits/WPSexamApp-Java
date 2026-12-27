package cn.campus.exam;

import java.awt.Desktop;
import java.io.IOException;
import java.net.*;
import java.nio.channels.FileChannel;
import java.nio.file.*;
import static java.nio.file.StandardOpenOption.*;

/** One launcher per database. A second click opens the existing teacher window. */
final class ServerLauncher {
    private final Path lockFile,teacherFile,studentFile;
    private final boolean browse;
    ServerLauncher(boolean room,boolean browse){
        this(Path.of("data","room"),room,browse);
    }
    ServerLauncher(Path folder,boolean room,boolean browse){
        String name=room?"lan":"demo";
        lockFile=folder.resolve(name+".lock");
        teacherFile=folder.resolve(name+"-teacher.txt");
        studentFile=folder.resolve(name+"-student.txt");
        this.browse=browse;
    }
    boolean acquire()throws Exception{
        Files.createDirectories(lockFile.getParent());
        var channel=FileChannel.open(lockFile,CREATE,WRITE);
        if(channel.tryLock()!=null){
            Runtime.getRuntime().addShutdownHook(new Thread(()->{
                try{channel.close();}catch(IOException ignored){}
            },"launcher-lock"));
            Files.deleteIfExists(teacherFile);
            // A stable student origin also preserves the browser's local upload queue on restarts.
            preferLastPort();
            return true;
        }
        channel.close();
        for(int i=0;i<80;i++){
            if(Files.isRegularFile(teacherFile)){
                String url=Files.readString(teacherFile).strip();
                if(isTeacher(url)){
                    System.out.println("服务已启动，教师登录  "+url);
                    if(Files.exists(studentFile))System.out.println("学生登录  "+Files.readString(studentFile));
                    open(url);
                    return false;
                }
            }
            Thread.sleep(300);
        }
        throw new IllegalStateException("同一目录已有启动窗口。请在原窗口完成首次密码设置或查看启动提示。");
    }
    private void preferLastPort(){
        if(System.getProperty("server.port")!=null||System.getenv("SERVER_PORT")!=null)return;
        try{
            URI last=URI.create(Files.readString(studentFile).strip());
            int port=last.getPort();
            if(port<1024||port>65535)return;
            try(var probe=new ServerSocket()){
                probe.setReuseAddress(false);
                probe.bind(new InetSocketAddress(port));
            }
            System.setProperty("server.port",Integer.toString(port));
        }catch(IOException|IllegalArgumentException ignored){
            // First launch or port occupied. Tomcat binds to port 0 to let the OS select a free port.
        }
    }
    static boolean isTeacher(String url){
        if(!url.matches("http://(127\\.0\\.0\\.1|localhost):[1-9][0-9]{0,4}"))return false;
        try{
            var conn=(HttpURLConnection)URI.create(url+"/api/entry").toURL().openConnection(Proxy.NO_PROXY);
            conn.setInstanceFollowRedirects(false);
            conn.setConnectTimeout(500);conn.setReadTimeout(1000);
            try(var in=conn.getInputStream()){
                var entry=OfflineApi.JSON.readTree(in.readNBytes(2048));
                return "TEACHER".equals(entry.path("role").asText())&&url.equals(entry.path("teacherUrl").asText());
            }finally{conn.disconnect();}
        }catch(Exception e){return false;}
    }
    void ready(Portals portals){
        String teacher=portals.teacherUrl(),student=portals.studentUrl();
        System.out.println("\n教师登录（仅本机）  "+teacher);
        System.out.println("学生登录            "+student);
        System.out.println("请保留本窗口，按 Ctrl+C 停止服务。");
        try{
            Files.writeString(studentFile,student);
            Files.writeString(teacherFile,teacher);
        }catch(IOException e){System.err.println("无法保存启动地址，请使用上面的地址登录。");}
        open(teacher);
    }
    private void open(String url){
        if(!browse)return;
        try{Desktop.getDesktop().browse(URI.create(url));}
        catch(Exception e){System.out.println("请在浏览器打开 "+url);}
    }
}
