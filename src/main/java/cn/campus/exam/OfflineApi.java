package cn.campus.exam;

import com.fasterxml.jackson.databind.*;
import java.io.*;
import java.net.*;
import java.net.http.*;
import java.nio.file.Path;
import java.time.Duration;
import java.util.*;
import static java.net.http.HttpRequest.*;
import static java.nio.charset.StandardCharsets.UTF_8;

/** Cookie login for receiving a paper. Queued submissions only carry a per-attempt token. */
final class OfflineApi {
    static final ObjectMapper JSON = new ObjectMapper().disable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES);
    private static volatile HttpClient submissionClient;
    private static volatile String connectedServer;
    private static synchronized HttpClient client() throws IOException {
        // Do not initialize network I/O while loading an offline journal or scoring.
        if (submissionClient == null)
            submissionClient = ClientUpdate.connection(ClientUpdate.activeConfigDir()).build();
        return submissionClient;
    }
    static synchronized void resetClient() {
        submissionClient = null;
    }
    private final HttpClient session;
    final String server;

    OfflineApi(String address) throws Exception {
        Path dir = ClientUpdate.activeConfigDir();
        server = ClientUpdate.endpoint(dir,client(),address);
        session = ClientUpdate.connection(dir)
                .cookieHandler(new CookieManager(null,CookiePolicy.ACCEPT_ORIGINAL_SERVER)).build();
    }
    private OfflineApi(String verifiedServer, Path dir) throws Exception {
        server = verifiedServer;
        session = ClientUpdate.connection(dir)
                .cookieHandler(new CookieManager(null,CookiePolicy.ACCEPT_ORIGINAL_SERVER)).build();
    }
    static OfflineApi connect(String address) throws Exception {
        Path dir = ClientUpdate.writableConfigDir();
        String verified = ClientUpdate.resolveAndAdopt(dir, address);
        return new OfflineApi(verified, ClientUpdate.activeConfigDir());
    }

    static String validated(String address) throws IOException {
        URI url;
        try {
            url = URI.create(address.trim().replaceFirst("/+$",""));
        } catch (IllegalArgumentException e) {
            throw new IOException("请输入包含 http:// 或 https:// 的学生端地址");
        }
        if (url.getHost() == null || !("http".equalsIgnoreCase(url.getScheme()) || "https".equalsIgnoreCase(url.getScheme()))
                || url.getPort()==0 || url.getPort()>65535 || url.getRawUserInfo() != null
                || !url.getPath().isEmpty() || url.getQuery() != null || url.getFragment() != null)
            throw new IOException("仅填写学生端协议、内网主机地址与端口");
        for (InetAddress ip : InetAddress.getAllByName(url.getHost())) {
            boolean ula = ip instanceof Inet6Address && (ip.getAddress()[0] & 254) == 252;
            if (!(ip.isLoopbackAddress() || ip.isSiteLocalAddress() || ula)) throw new IOException("仅支持回环或内网地址");
            if(!ip.isLoopbackAddress()&&!"https".equalsIgnoreCase(url.getScheme()))throw new IOException("机房网络请使用 HTTPS 学生端地址");
        }
        return url.toString();
    }

    private static byte[] execute(HttpClient client, HttpRequest request) throws IOException, InterruptedException {
        HttpResponse<byte[]> response;
        try {
            response = client.send(request,HttpResponse.BodyHandlers.ofByteArray());
        } catch (IOException e) {
            throw new IOException("无法连接教师端，请检查地址、机房网络及证书",e);
        }
        byte[] body = response.body();
        if (response.statusCode() < 200 || response.statusCode() > 299) {
            String message = "教师端返回 HTTP " + response.statusCode();
            try { message = JSON.readTree(body).path("message").asText(message); } catch (Exception ignored) {}
            throw new IOException(message);
        }
        return body;
    }

    private Builder request(String path) {
        return HttpRequest.newBuilder(URI.create(server+"/api/"+path)).timeout(Duration.ofSeconds(12));
    }

    private JsonNode post(String path, Object body) throws Exception {
        return JSON.readTree(execute(session, request(path).header("Content-Type","application/json")
                .POST(BodyPublishers.ofByteArray(JSON.writeValueAsBytes(body))).build()));
    }
    JsonNode login(String number, String name) throws Exception {
        JsonNode me=post("login",Map.of("username",number,"name",name,"role","STUDENT"));
        if(!"STUDENT".equals(me.path("role").asText()))throw new IOException("此处仅支持学生账号");
        connectedServer=server;
        return me;
    }
    private volatile WebSocket socket;
    private volatile boolean closed;
    void syncChannel(java.util.function.Consumer<String> notification){
        if(closed)return;
        try{
            execute(session,request("pulse").GET().build());
            if(socket!=null&&!socket.isInputClosed()&&!socket.isOutputClosed()){
                socket.sendText("keep",true);return;
            }
            WebSocket connected=session.newWebSocketBuilder().connectTimeout(Duration.ofSeconds(4))
                .buildAsync(URI.create(server.replaceFirst("^http","ws")+"/api/live"),new WebSocket.Listener(){
                    @Override public java.util.concurrent.CompletionStage<?> onText(WebSocket s,CharSequence data,boolean last){
                        String topic=data.toString();
                        if(!closed&&topic.equals("EXAM"))notification.accept(topic);
                        s.request(1);return null;
                    }
                }).get(5,java.util.concurrent.TimeUnit.SECONDS);
            socket=connected;if(closed)connected.abort();
        }catch(Exception ignored){/* The regular task poll remains available. */}
    }
    void signOut(){
        closed=true;
        if(socket!=null)socket.abort();
        try{post("logout",Map.of());}catch(Exception ignored){}
    }
    JsonNode exams() throws Exception {
        var papers=JSON.readTree(execute(session,request("exams").GET().build()));
        var ids=new ArrayList<Long>();
        for(var paper:papers)if(!paper.path("closed").asBoolean()&&!paper.path("received").asBoolean())
            ids.add(paper.required("id").asLong());
        for(int i=0;i<ids.size();i+=1000){
            try{post("exams/received",Map.of("ids",ids.subList(i,Math.min(i+1000,ids.size()))));}
            catch(IOException ignored){ /* Next poll retries missing receipts without hiding the list. */ }
        }
        return papers;
    }
    JsonNode start(long id) throws Exception {
        return post("exams/"+id+"/start?client=DESKTOP", Map.of());
    }
    byte[] materials(long id) throws Exception {
        return execute(session,request("exams/"+id+"/materials").GET().build());
    }

    static JsonNode upload(String server,long attempt,String token,String logs,boolean auto,byte[] zip) throws Exception {
        return upload(server,attempt,token,logs,auto,zip,Map.of());
    }
    static JsonNode upload(String server,long attempt,String token,String logs,boolean auto,byte[] zip,Map<Integer,String> answers) throws Exception {
        String sep = "WPS-" + UUID.randomUUID();
        String part = "--" + sep + "\r\nContent-Disposition: form-data; name=\"";
        var body = BodyPublishers.concat(
                BodyPublishers.ofString(part+"auto\"\r\n\r\n"+auto+"\r\n"
                        +part+"answers\"\r\n\r\n"+JSON.writeValueAsString(answers)+"\r\n"
                        +part+"logs\"\r\nContent-Type: text/plain; charset=UTF-8\r\n\r\n"+logs+"\r\n"
                        +part+"file\"; filename=\"work.zip\"\r\nContent-Type: application/zip\r\n\r\n", UTF_8),
                BodyPublishers.ofByteArray(zip),BodyPublishers.ofString("\r\n--"+sep+"--\r\n"));
        // A student can also type the new HTTPS port when the room blocks UDP discovery.
        String recent=connectedServer;
        if(recent!=null && recent.startsWith("https://") && ClientUpdate.sameHost(server,recent))server=recent;
        String endpoint=ClientUpdate.endpoint(ClientUpdate.activeConfigDir(),client(),server);
        var request = HttpRequest.newBuilder(URI.create(endpoint+"/api/attempts/"+attempt+"/submit"))
                .header("X-Submit-Token",token).header("Content-Type","multipart/form-data; boundary="+sep)
                .timeout(Duration.ofSeconds(40)).POST(body).build();
        JsonNode result = JSON.readTree(execute(client(),request));
        if (result.path("attempt").path("id").asLong(-1)!=attempt
                || !"SUBMITTED".equals(result.path("attempt").path("status").asText()))
            throw new IOException("未收到交卷确认");
        return result;
    }
}
