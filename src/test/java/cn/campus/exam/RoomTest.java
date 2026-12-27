package cn.campus.exam;

import java.util.*;
import java.net.*;
import java.nio.file.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import static org.junit.jupiter.api.Assertions.*;

class RoomTest {
    @TempDir Path root;
    @Test void discoveryRespectsInterfaceAndReturnsOnlyResponsesToThisQuery()throws Exception{
        var ip=InetAddress.getByName("127.0.0.1");
        var entry=NetworkInterface.getByInetAddress(ip).getInterfaceAddresses().stream()
            .filter(a->ip.equals(a.getAddress())).findFirst().orElseThrow();
        assertFalse(RoomDiscovery.sameNetwork(entry,InetAddress.getByName("192.168.4.5")));
        try(var socket=new DatagramSocket(0,ip)){
            Thread server=new Thread(()->RoomDiscovery.respond(socket,entry,8443));
            server.setDaemon(true);server.start();
            assertEquals(List.of("https://127.0.0.1:8443"),RoomDiscovery.query(Set.of(ip),socket.getLocalPort(),700));
        }
    }
    @Test void setupRejectsUnassignedAddress(){
        var local=List.of(new RoomSetup.Adapter("192.168.20.5","Class",false));
        assertEquals("192.168.20.5",RoomSetup.select(local,"192.168.20.5",null));
        assertThrows(IllegalArgumentException.class,()->RoomSetup.select(local,"0.0.0.0",null));
        assertThrows(IllegalStateException.class,()->RoomSetup.select(List.of(),null,null));
    }
    @Test void updaterRequiresPinnedHttpsAndNewVersion()throws Exception{
        assertTrue(ClientUpdate.newer("2.10.0","2.9.7"));
        assertFalse(ClientUpdate.newer("2.3.0","2.3.0"));
        assertFalse(ClientUpdate.newer("2.2.0","2.3.0"));
        assertFalse(ClientUpdate.newer("unknown","2.3.0"));
        Files.writeString(root.resolve("server.txt"),"https://127.0.0.1:8443");
        assertFalse(ClientUpdate.prepare(root,"2.3.0"));
        Files.writeString(root.resolve("teacher.cer"),"invalid");
        Files.writeString(root.resolve("server.txt"),"http://127.0.0.1:8443");
        assertTrue(ClientUpdate.configured(root).isEmpty());
        Files.writeString(root.resolve("server.txt"),"https://127.0.0.1:8443");
        assertFalse(ClientUpdate.prepare(root,"2.3.0"));
        assertTrue(Files.notExists(root.resolve("student-new.jar")));
    }
    @Test void localCertificateCanBeReusedWithoutChangingSystemTrust()throws Exception{
        RoomSetup.certificate(root,"127.0.0.1");
        Path cert=root.resolve("teacher-127.0.0.1.cer");
        String id=ClientUpdate.digest(cert);
        RoomSetup.certificate(root,"127.0.0.1");
        assertEquals(id,ClientUpdate.digest(cert));
        Files.copy(cert,root.resolve("teacher.cer"));
        assertNotNull(ClientUpdate.trust(root));
        System.clearProperty("EXAM_TLS_PASSWORD");System.clearProperty("EXAM_TLS_STORE");
    }
}
