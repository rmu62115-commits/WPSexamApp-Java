package cn.campus.exam;

import jakarta.servlet.ServletContext;
import jakarta.servlet.http.HttpSession;
import jakarta.websocket.*;
import jakarta.websocket.server.*;
import org.springframework.beans.factory.SmartInitializingSingleton;
import org.springframework.scheduling.annotation.*;
import org.springframework.stereotype.Component;
import java.util.*;
import java.util.concurrent.*;
import static cn.campus.exam.Models.User;

/** Notifications contain no exam or identity data. Clients refresh through the normal authorized API. */
@Component
@EnableScheduling
final class LiveHub implements SmartInitializingSingleton {
    static final long AGE=45000;
    private record Peer(HttpSession http,User user){}
    private record Beat(String student,long at){}
    private record Notice(String topic,Set<String> recipients){}
    private final Map<Session,Peer> peers=new ConcurrentHashMap<>();
    private final Map<String,Beat> beats=new ConcurrentHashMap<>();
    private final Set<Notice> pending=new HashSet<>();
    private final ServletContext servlet;
    LiveHub(ServletContext servlet){this.servlet=servlet;}

    @Override public void afterSingletonsInstantiated(){
        var container=(ServerContainer)servlet.getAttribute(ServerContainer.class.getName());
        if(container==null)return;
        var config=ServerEndpointConfig.Builder.create(Channel.class,"/api/live").configurator(
            new ServerEndpointConfig.Configurator(){
                @Override public void modifyHandshake(ServerEndpointConfig c,HandshakeRequest r,HandshakeResponse response){
                    if(r.getHttpSession() instanceof HttpSession http)c.getUserProperties().put("http",http);
                }
            }).build();
        config.getUserProperties().put("hub",this);
        try{container.addEndpoint(config);}catch(DeploymentException e){throw new IllegalStateException(e);}
    }
    public static final class Channel extends Endpoint {
        private LiveHub hub;
        @Override public void onOpen(Session socket,EndpointConfig config){
            hub=(LiveHub)config.getUserProperties().get("hub");
            var http=(HttpSession)config.getUserProperties().get("http");
            try {
                if(http!=null && http.getAttribute("who") instanceof User user){
                    socket.setMaxTextMessageBufferSize(32);
                    socket.getAsyncRemote().setSendTimeout(4000);
                    socket.addMessageHandler(String.class,text->{if(!"keep".equals(text))disconnect(socket);});
                    hub.peers.put(socket,new Peer(http,user));
                    socket.getAsyncRemote().sendText("READY");
                    return;
                }
            }catch(IllegalStateException ignored){}
            disconnect(socket);
        }
        @Override public void onClose(Session socket,CloseReason reason){if(hub!=null)hub.peers.remove(socket);}
        @Override public void onError(Session socket,Throwable error){disconnect(socket);}
    }
    private static void disconnect(Session s){try{s.close();}catch(Exception ignored){}}
    void touch(HttpSession session,User user){
        if(user.isStudent()){
            var old=beats.put(session.getId(),new Beat(user.username,System.currentTimeMillis()));
            if(old==null)staff();
        }
    }
    void forget(HttpSession session){
        if(beats.remove(session.getId())!=null)staff();
        peers.forEach((ws,p)->{if(p.http().getId().equals(session.getId()))disconnect(ws);});
    }
    Set<String> online(){
        long cutoff=System.currentTimeMillis()-AGE;
        var users=new HashSet<String>();
        beats.values().forEach(b->{if(b.at()>cutoff)users.add(b.student());});
        return users;
    }
    // Target the published roster, including for broadcasts. Students joining a class later
    // should neither get the old paper nor its close notification.
    synchronized void exam(Set<String> recipients){pending.add(new Notice("EXAM",Set.copyOf(recipients)));}
    synchronized void staff(){pending.add(new Notice("ROSTER",Set.of()));}
    private synchronized List<Notice> drain(){
        var events=List.copyOf(pending);
        pending.clear();
        return events;
    }
    @Scheduled(fixedDelay=350)
    public void flush(){
        long cutoff=System.currentTimeMillis()-AGE;
        if(beats.values().removeIf(b->b.at()<=cutoff))staff();
        var events=drain();
        if(events.isEmpty())return;
        peers.forEach((ws,p)->{
            try{
                if(!ws.isOpen()||p.http().getAttribute("who")!=p.user()){disconnect(ws);return;}
                for(var n:events)if(p.user().isTeacher()||n.recipients().contains(p.user().username))
                    ws.getAsyncRemote().sendText(n.topic(),result->{if(!result.isOK())disconnect(ws);});
            }catch(IllegalStateException ex){disconnect(ws);}
        });
    }
}
