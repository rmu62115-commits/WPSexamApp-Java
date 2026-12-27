package cn.campus.exam;

import java.io.*;
import java.net.URI;
import java.net.http.*;
import java.nio.file.*;
import java.security.*;
import java.security.cert.*;
import java.time.Duration;
import java.util.*;
import java.util.jar.JarFile;
import javax.net.ssl.*;

/** Only a teacher-provisioned HTTPS endpoint can provide client updates. */
final class ClientUpdate {
    private ClientUpdate(){}
    static final String VERSION="2.4.0";
    static final Path DIST=Path.of("dist");
    static final long LIMIT=128L<<20;
    record Release(String version,long size,String sha256){}
    private static Path fallbackDir(){
        return Path.of(System.getProperty("wps.client.dir","student-data"));
    }
    static Path activeConfigDir(){
        Path fallback=fallbackDir();
        if(!configured(fallback).isEmpty())return fallback;
        if(!configured(DIST).isEmpty())return DIST;
        return writableConfigDir();
    }
    static Path writableConfigDir(){
        try{
            if(Files.isDirectory(DIST)&&Files.isWritable(DIST))return DIST;
        }catch(SecurityException ignored){}
        return fallbackDir();
    }
    static String configured(Path dir){
        try{
            var addr=Files.readString(dir.resolve("server.txt")).strip();
            if(!addr.startsWith("https://")||!Files.isRegularFile(dir.resolve("teacher.cer")))return "";
            return addr;
        }catch(IOException e){return "";}
    }
    static String demo(){
        try{
            String value=Files.readString(Path.of("data","room","demo-student.txt")).strip();
            if(value.matches("http://(localhost|127\\.0\\.0\\.1):[1-9][0-9]{0,4}"))return value;
        }catch(IOException ignored){}
        return "";
    }
    static HttpClient.Builder connection(Path dir)throws IOException{
        var builder=HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(3))
                .followRedirects(HttpClient.Redirect.NEVER);
        if(Files.exists(dir.resolve("teacher.cer"))||Files.exists(dir.resolve("server.txt"))){
            try{builder.sslContext(trust(dir));}
            catch(Exception e){throw new IOException("教师证书无效，请重新领取机房专用包",e);}
        }
        return builder;
    }
    // Discovery only supplies a candidate port. Never switch teacher hosts or send credentials
    // before a TLS-verified, anonymous probe has identified the student connector.
    static boolean sameHost(String old,String next){
        try{
            URI a=URI.create(old),b=URI.create(next);
            return a.getHost()!=null && a.getHost().equals(b.getHost()) && a.getScheme().equals(b.getScheme())
                    && ("https".equals(a.getScheme()) || ("http".equals(a.getScheme()) &&
                        Set.of("127.0.0.1","localhost").contains(a.getHost())))
                    && b.getPort()>0 && b.getPort()<=65535 && b.getUserInfo()==null && b.getPath().isEmpty()
                    && b.getQuery()==null && b.getFragment()==null;
        }catch(IllegalArgumentException|NullPointerException ignored){return false;}
    }
    private static boolean student(HttpClient http,String server)throws InterruptedException{
        try{
            var req=HttpRequest.newBuilder(URI.create(server+"/api/entry")).timeout(Duration.ofSeconds(4)).build();
            var res=http.send(req,HttpResponse.BodyHandlers.ofByteArray());
            if(res.statusCode()!=200)return false;
            var role=OfflineApi.JSON.readTree(res.body()).path("role").asText();
            return "STUDENT".equals(role);
        }catch(IOException|RuntimeException ignored){return false;}
    }
    static String endpoint(Path dir,HttpClient http,String address)throws Exception{
        String server=OfflineApi.validated(address);
        String preset=configured(dir);
        boolean room=server.startsWith("https://");
        if(!preset.isEmpty() && !server.equals(preset) && !sameHost(preset,server))
            throw new IOException("学生端地址与专用包不匹配，请核对教师机 IP 和证书");
        if(student(http,server))return server;
        String fallback=room?preset:demo();
        if(!server.equals(fallback)&&sameHost(server,fallback)&&student(http,fallback))return fallback;
        String host=URI.create(server).getHost();
        if(room&&host.matches("[0-9.]+")){
            for(String next:RoomDiscovery.findAt(host)){
                if(!next.equals(server)&&sameHost(server,next)&&student(http,next))return next;
            }
        }
        throw new IOException("未连接到学生端，请核对地址、网络和教师证书，或重新查找机房服务");
    }
    static SSLContext trust(Path dir)throws Exception{
        X509Certificate leaf;
        try(var in=Files.newInputStream(dir.resolve("teacher.cer"))){
            leaf=(X509Certificate)CertificateFactory.getInstance("X.509").generateCertificate(in);
        }
        return trust(leaf);
    }
    static SSLContext trust(X509Certificate leaf)throws Exception{
        leaf.checkValidity();
        var store=KeyStore.getInstance("PKCS12");
        store.load(null,null);store.setCertificateEntry("teacher",leaf);
        var tm=TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm());
        tm.init(store);
        var ctx=SSLContext.getInstance("TLS");ctx.init(null,tm.getTrustManagers(),null);
        return ctx;
    }
    private static void saveAtomic(Path file,byte[] bytes)throws IOException{
        Files.createDirectories(file.getParent());
        Path tmp=Files.createTempFile(file.getParent(),"cfg-",".tmp");
        try{
            Files.write(tmp,bytes);
            try{Files.move(tmp,file,StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);}
            catch(AtomicMoveNotSupportedException e){Files.move(tmp,file,StandardCopyOption.REPLACE_EXISTING);}
        }finally{Files.deleteIfExists(tmp);}
    }
    private static void saveConfig(Path dir,String server,X509Certificate leaf)throws Exception{
        Path target=dir;
        try{
            if(leaf!=null)saveAtomic(target.resolve("teacher.cer"),leaf.getEncoded());
            saveAtomic(target.resolve("server.txt"),server.getBytes(java.nio.charset.StandardCharsets.UTF_8));
        }catch(IOException readOnly){
            Path fallback=fallbackDir();
            if(fallback.toAbsolutePath().normalize().equals(target.toAbsolutePath().normalize()))throw readOnly;
            if(leaf!=null)saveAtomic(fallback.resolve("teacher.cer"),leaf.getEncoded());
            saveAtomic(fallback.resolve("server.txt"),server.getBytes(java.nio.charset.StandardCharsets.UTF_8));
        }
    }
    static X509Certificate fetchCertificate(String address)throws Exception{
        String server=OfflineApi.validated(address);
        if(!server.startsWith("https://"))throw new IOException("仅支持从 HTTPS 教师端获取证书");
        URI uri=URI.create(server);
        int port=uri.getPort()>0?uri.getPort():443;
        var captured=new X509Certificate[1];
        X509TrustManager probe=new X509TrustManager(){
            @Override public void checkClientTrusted(X509Certificate[] chain,String authType){}
            @Override public void checkServerTrusted(X509Certificate[] chain,String authType){
                if(chain!=null&&chain.length>0)captured[0]=chain[0];
            }
            @Override public X509Certificate[] getAcceptedIssuers(){return new X509Certificate[0];}
        };
        var ctx=SSLContext.getInstance("TLS");
        ctx.init(null,new TrustManager[]{probe},null);
        try(var socket=(SSLSocket)ctx.getSocketFactory().createSocket()){
            socket.connect(new java.net.InetSocketAddress(uri.getHost(),port),3000);
            socket.setSoTimeout(3000);
            socket.startHandshake();
        }
        X509Certificate leaf=captured[0];
        if(leaf==null)throw new IOException("教师端未提供有效证书");
        leaf.checkValidity();
        List<String> eku=leaf.getExtendedKeyUsage();
        if(eku!=null&&!eku.contains("1.3.6.1.5.5.7.3.1"))
            throw new IOException("服务器证书用途不匹配");
        return leaf;
    }
    static boolean adopt(Path dir,String address)throws Exception{
        String server=OfflineApi.validated(address);
        if(!server.startsWith("https://")){
            var plain=HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(3))
                    .followRedirects(HttpClient.Redirect.NEVER).build();
            return student(plain,server);
        }
        try{
            if(Files.isRegularFile(dir.resolve("teacher.cer"))){
                var existing=connection(dir).build();
                if(student(existing,server)){
                    if(!server.equals(configured(dir))){
                        try{saveConfig(dir,server,null);}catch(IOException ignored){}
                    }
                    return true;
                }
            }
        }catch(Exception ignored){}
        X509Certificate leaf;
        try{leaf=fetchCertificate(server);}
        catch(Exception e){return false;}
        var pinned=HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(3))
                .followRedirects(HttpClient.Redirect.NEVER).sslContext(trust(leaf)).build();
        if(!student(pinned,server))return false;
        saveConfig(dir,server,leaf);
        OfflineApi.resetClient();
        return true;
    }
    static List<String> discoverAll()throws Exception{
        var found=new LinkedHashSet<>(RoomDiscovery.find());
        if(found.isEmpty())found.addAll(RoomDiscovery.findAt("127.0.0.1"));
        return List.copyOf(found);
    }
    static String resolveAndAdopt(Path dir,String address)throws Exception{
        String trimmed=address==null?"":address.strip().replaceFirst("/+$","");
        if(!trimmed.isEmpty()){
            String server=OfflineApi.validated(trimmed);
            if(adopt(dir,server))return server;
            String host=URI.create(server).getHost();
            if(server.startsWith("https://")&&host.matches("[0-9.]+")){
                for(String next:RoomDiscovery.findAt(host)){
                    if(!next.equals(server)&&adopt(dir,next))return next;
                }
            }else if(!server.startsWith("https://")){
                String local=demo();
                if(!local.isEmpty()&&sameHost(server,local)&&adopt(dir,local))return local;
            }
        }
        List<String> discovered=discoverAll();
        if(discovered.size()==1){
            String candidate=discovered.get(0);
            if(adopt(dir,candidate))return candidate;
        }else if(discovered.size()>1){
            if(!trimmed.isEmpty()){
                try{
                    String wantedHost=URI.create(OfflineApi.validated(trimmed)).getHost();
                    for(String candidate:discovered){
                        if(wantedHost.equals(URI.create(candidate).getHost())&&adopt(dir,candidate))return candidate;
                    }
                }catch(Exception ignored){}
            }
            throw new IOException("发现多个机房服务，请点击“自动查找”选择本班教师机");
        }
        if(trimmed.isEmpty()){
            String local=demo();
            if(!local.isEmpty()&&adopt(dir,local))return local;
        }
        throw new IOException("未找到可用的机房教师端，请确认教师端已启动且在同一局域网内");
    }
    static String digest(Path file)throws Exception{
        var md=MessageDigest.getInstance("SHA-256");
        try(var stream=new DigestInputStream(Files.newInputStream(file),md)){stream.transferTo(OutputStream.nullOutputStream());}
        return HexFormat.of().formatHex(md.digest());
    }
    static String version(Path file)throws Exception{
        try(var jar=new JarFile(file.toFile())){
            var attrs=jar.getManifest().getMainAttributes();
            if(!ExamApplication.class.getName().equals(attrs.getValue("Start-Class")) ||
                    jar.getEntry("BOOT-INF/classes/cn/campus/exam/OfflineClient.class")==null)
                throw new IOException("Invalid WPS student program");
            return attrs.getValue("Implementation-Version");
        }
    }
    static boolean newer(String candidate,String local){
        if(candidate==null||local==null||!candidate.matches("[0-9]{1,6}(\\.[0-9]{1,6}){2}")||
                !local.matches("[0-9]{1,6}(\\.[0-9]{1,6}){2}"))return false;
        String[] a=candidate.split("\\."),b=local.split("\\.");
        for(int i=0;i<3;i++){
            int cmp=Integer.compare(Integer.parseInt(a[i]),Integer.parseInt(b[i]));
            if(cmp!=0)return cmp>0;
        }
        return false;
    }
    static boolean prepare(Path dir,String installed){
        String host=configured(dir);
        if(host.isEmpty())return false;
        Path latest=dir.resolve("student-new.jar");
        boolean cached=false;
        try{
            if(Files.isRegularFile(latest)){
                String v=version(latest);
                if(newer(v,installed)){installed=v;cached=true;}
            }
        }catch(Exception ignored){}
        try{
            var http=connection(dir).build();
            String server=endpoint(dir,http,host);
            if(!host.equals(server)){
                // A read-only installation can still use the rediscovered port for this update.
                try{
                    var tmp=Files.createTempFile(dir,"server-", ".tmp");
                    try{
                        Files.writeString(tmp,server);
                        Files.move(tmp,dir.resolve("server.txt"),StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);
                    }finally{Files.deleteIfExists(tmp);}
                }catch(IOException ignored){}
            }
            var metadata=HttpRequest.newBuilder(URI.create(server+"/client/release")).timeout(Duration.ofSeconds(5)).build();
            var response=http.send(metadata,HttpResponse.BodyHandlers.ofByteArray());
            if(response.statusCode()!=200)throw new IOException("Release unavailable");
            Release release=OfflineApi.JSON.readValue(response.body(),Release.class);
            if(!newer(release.version(),installed))return cached;
            if(release.size()<=0||release.size()>LIMIT)throw new IOException("Unexpected file size");
            Path tmp=Files.createTempFile(dir,"student-",".part");
            try{
                var download=HttpRequest.newBuilder(URI.create(server+"/client/program")).timeout(Duration.ofSeconds(90)).build();
                var result=http.send(download,resp->resp.statusCode()==200 &&
                    resp.headers().firstValueAsLong("Content-Length").orElse(-1)==release.size()
                        ? HttpResponse.BodyHandlers.ofFile(tmp).apply(resp)
                        : HttpResponse.BodySubscribers.replacing((Path)null));
                if(result.body()==null||Files.size(tmp)!=release.size()||!digest(tmp).equals(release.sha256())
                        ||!release.version().equals(version(tmp)))throw new IOException("Update verification failed");
                Files.move(tmp,latest,StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);
                System.out.println("Student client updated to "+release.version());
                return true;
            }finally{Files.deleteIfExists(tmp);}
        }catch(Exception e){System.out.println("Update unavailable. Continuing with local version.");return cached;}
    }
}
