package cn.campus.exam;

import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;
import org.springframework.core.env.Environment;
import org.slf4j.LoggerFactory;
import jakarta.annotation.PreDestroy;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.*;

/** A single local classroom advertisement query. No personal data is sent by this protocol. */
@Component
final class RoomDiscovery {
    static final int PORT=38443;
    private static final Set<Integer> DISCOVERY_PORTS=Set.of(PORT,PORT+1,PORT+2);
    private final Environment env;
    private final Portals portals;
    private volatile DatagramSocket listener;
    RoomDiscovery(Environment env,Portals portals){this.env=env;this.portals=portals;}
    @EventListener(ApplicationReadyEvent.class)
    public void start(){
        if(!env.getProperty("exam.discovery",Boolean.class,false)||!env.getProperty("server.ssl.enabled",Boolean.class,false))return;
        try{
            var addr=InetAddress.getByName(env.getRequiredProperty("server.address"));
            if(!(addr instanceof Inet4Address)||!IntranetFilter.local(addr))return;
            var nic=NetworkInterface.getByInetAddress(addr);
            var entry=nic.getInterfaceAddresses().stream().filter(a->addr.equals(a.getAddress())).findFirst().orElseThrow();
            var server=bind(addr.isLoopbackAddress()?addr:InetAddress.getByName("0.0.0.0"));
            listener=server;
            int port=portals.studentPort();
            Thread worker=new Thread(()->respond(server,entry,port),"classroom-discovery");
            worker.setDaemon(true);worker.start();
        }catch(Exception e){LoggerFactory.getLogger(RoomDiscovery.class).warn("局域网发现不可用，学生仍可通过教师端地址连接。",e);}
    }
    @PreDestroy void stop(){if(listener!=null)listener.close();}
    static DatagramSocket bind(InetAddress bindAddress)throws SocketException{
        for(int port:DISCOVERY_PORTS.stream().sorted().toList()){
            try{return new DatagramSocket(port,bindAddress);}
            catch(BindException busy){ /* Try the next discovery port. */ }
        }
        throw new BindException("机房发现端口已被占用");
    }
    static boolean sameNetwork(InterfaceAddress entry,InetAddress other){
        if(!(other instanceof Inet4Address))return false;
        byte[] left=entry.getAddress().getAddress(),right=other.getAddress();
        for(int bit=0;bit<entry.getNetworkPrefixLength();bit++)
            if(((left[bit/8]^right[bit/8])&(128>>(bit%8)))!=0)return false;
        return true;
    }
    static void respond(DatagramSocket s,InterfaceAddress entry,int port){
        byte[] data=new byte[96];
        while(!s.isClosed()){
            var packet=new DatagramPacket(data,data.length);
            try{
                s.receive(packet);
                if(!sameNetwork(entry,packet.getAddress()))continue;
                String query=new String(data,0,packet.getLength(),StandardCharsets.US_ASCII);
                if(!query.matches("WPS-ROOM/1 FIND [a-f0-9-]{36}"))continue;
                var response=(query.replace(" FIND "," HERE ")+" "+port).getBytes(StandardCharsets.US_ASCII);
                s.send(new DatagramPacket(response,response.length,packet.getSocketAddress()));
            }catch(java.io.IOException ignored){if(s.isClosed())break;}
        }
    }
    static List<String> findAt(String ip)throws Exception{
        if(!ip.matches("[0-9]{1,3}(\\.[0-9]{1,3}){3}"))return List.of();
        var target=InetAddress.getByName(ip);
        if(!(target instanceof Inet4Address)||!IntranetFilter.local(target))return List.of();
        String prefix="https://"+target.getHostAddress()+":";
        return query(Set.of(target),DISCOVERY_PORTS,700).stream().filter(url->url.startsWith(prefix)).toList();
    }
    static List<String> find()throws Exception{
        var targets=new HashSet<InetAddress>();
        for(var nic:Collections.list(NetworkInterface.getNetworkInterfaces())){
            if(!nic.isUp()||nic.isLoopback())continue;
            for(var a:nic.getInterfaceAddresses()){
                if(!a.getAddress().isSiteLocalAddress())continue;
                if(a.getBroadcast()!=null)targets.add(a.getBroadcast());
                if(a.getAddress() instanceof Inet4Address)targets.add(a.getAddress());
            }
        }
        return query(targets,DISCOVERY_PORTS,1500);
    }
    static List<String> query(Set<InetAddress> targets,int port,int ms)throws Exception{
        return query(targets,Set.of(port),ms);
    }
    private static List<String> query(Set<InetAddress> targets,Set<Integer> ports,int ms)throws Exception{
        String nonce=UUID.randomUUID().toString();
        String expected="WPS-ROOM/1 HERE "+nonce+" ";
        var query=("WPS-ROOM/1 FIND "+nonce).getBytes(StandardCharsets.US_ASCII);
        var result=new TreeSet<String>();
        try(var s=new DatagramSocket()){
            s.setBroadcast(true);
            for(var addr:targets)for(int port:ports)
                try{s.send(new DatagramPacket(query,query.length,addr,port));}catch(java.io.IOException ignored){}
            long until=System.currentTimeMillis()+ms;
            while(System.currentTimeMillis()<until&&result.size()<16){
                s.setSoTimeout((int)Math.max(1,until-System.currentTimeMillis()));
                var p=new DatagramPacket(new byte[96],96);
                try{s.receive(p);}catch(SocketTimeoutException e){break;}
                if(!ports.contains(p.getPort())||!IntranetFilter.local(p.getAddress())||!(p.getAddress() instanceof Inet4Address))continue;
                String reply=new String(p.getData(),0,p.getLength(),StandardCharsets.US_ASCII);
                if(!reply.startsWith(expected))continue;
                String suffix=reply.substring(expected.length());
                if(suffix.matches("[1-9][0-9]{0,4}")&&Integer.parseInt(suffix)<=65535)
                    result.add("https://"+p.getAddress().getHostAddress()+":"+suffix);
            }
        }
        return List.copyOf(result);
    }
}
