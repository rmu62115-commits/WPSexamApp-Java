package cn.campus.exam;

import java.io.*;
import java.net.*;
import java.nio.file.*;
import java.security.*;
import java.security.cert.X509Certificate;
import java.util.*;
import static java.nio.charset.StandardCharsets.UTF_8;

/** Classroom startup. No firewall, system trust store or startup settings are changed. */
final class RoomSetup {
    private RoomSetup(){}
    record Adapter(String address,String name,boolean virtual){}
    static List<Adapter> adapters()throws SocketException{
        var choices=new ArrayList<Adapter>();
        for(var nic:Collections.list(NetworkInterface.getNetworkInterfaces())){
            if(!nic.isUp()||nic.isLoopback())continue;
            String name=nic.getDisplayName()==null?nic.getName():nic.getDisplayName();
            boolean virtual=nic.isVirtual()||name.toLowerCase(Locale.ROOT).matches(".*(vmware|virtual|hyper-v|wsl|vpn|tunnel|docker).*");
            for(var address:Collections.list(nic.getInetAddresses()))
                if(address instanceof Inet4Address && address.isSiteLocalAddress())
                    choices.add(new Adapter(address.getHostAddress(),name,virtual));
        }
        choices.sort(Comparator.comparing(Adapter::virtual).thenComparing(Adapter::address));
        return choices;
    }
    static String select(List<Adapter> choices,String preferred,Console terminal){
        if(choices.isEmpty())throw new IllegalStateException("未找到可用的局域网 IPv4 地址，请检查网线或无线连接。");
        if(preferred!=null&&!preferred.isBlank()){
            if(choices.stream().noneMatch(a->a.address().equals(preferred)))
                throw new IllegalArgumentException("配置的地址不属于本机局域网网卡。");
            return preferred;
        }
        if(terminal==null)throw new IllegalStateException("无人值守时请配置 EXAM_LAN_ADDRESS。");
        for(int i=0;i<choices.size();i++){
            var a=choices.get(i);
            terminal.printf("%d. %s    %s%s%n",i+1,a.address(),a.name(),a.virtual()?"（虚拟网卡）":"");
        }
        while(true){
            String line=terminal.readLine("请选择机房网卡编号，直接回车使用第 1 项。 ");
            if(line==null)throw new IllegalStateException("已取消启动");
            if(line.isBlank())return choices.get(0).address();
            if(line.matches("[1-9][0-9]?")&&Integer.parseInt(line)<=choices.size())return choices.get(Integer.parseInt(line)-1).address();
        }
    }
    private static boolean validPassword(String value){
        return value!=null&&!value.isBlank()&&value.length()>=8&&value.getBytes(UTF_8).length<=72
                &&!"Teach@2026".equals(value);
    }
    private static void teacherPassword(boolean interactive){
        boolean graphical=interactive&&!java.awt.GraphicsEnvironment.isHeadless();
        String key="EXAM_TEACHER_PASSWORD";
        Console c=System.console();
        String value=System.getenv(key);
        while(!validPassword(value)){
            char[] input,again;
            if(graphical){
                var first=new javax.swing.JPasswordField(24);
                var second=new javax.swing.JPasswordField(24);
                var fields=new Object[]{"教师账号  teacher","请设置至少 8 位的独立密码，不超过 72 字节，不可用演示密码。",
                        "登录密码",first,"再次输入",second};
                if(javax.swing.JOptionPane.showConfirmDialog(null,fields,"首次启动机房服务",
                        javax.swing.JOptionPane.OK_CANCEL_OPTION,javax.swing.JOptionPane.PLAIN_MESSAGE)!=0)
                    throw new IllegalStateException("已取消启动");
                input=first.getPassword();again=second.getPassword();
            }else{
                if(c==null)throw new IllegalArgumentException("请先设置 "+key+"，不要使用公开演示密码。");
                input=c.readPassword("设置教师 teacher 初始密码，至少 8 位，不使用演示密码。 ");
                if(input==null)throw new IllegalStateException("已取消启动");
                again=c.readPassword("请再次输入。 ");
                if(again==null)throw new IllegalStateException("已取消启动");
            }
            value=Arrays.equals(input,again)?new String(input):null;
            if(!validPassword(value)){
                String error=value==null?"两次密码不一致，请重新输入。":"密码不符合要求，请重新设置。";
                if(graphical)
                    javax.swing.JOptionPane.showMessageDialog(null,error);
                else System.out.println(error);
            }
            Arrays.fill(input,' ');Arrays.fill(again,' ');
        }
        System.setProperty(key,value);
    }
    static void certificate(Path home,String ip)throws Exception{
        Files.createDirectories(home);
        var store=home.resolve("teacher-"+ip+".p12");
        var secret=home.resolve("teacher-"+ip+".key");
        if(Files.notExists(secret)){
            if(Files.exists(store))throw new IOException("证书密码文件缺失，请恢复原密钥。");
            var bytes=new byte[32];new SecureRandom().nextBytes(bytes);
            Files.writeString(secret,HexFormat.of().formatHex(bytes),StandardOpenOption.CREATE_NEW);
        }
        String password=Files.readString(secret).strip();
        if(Files.notExists(store)){
            String exe=File.separatorChar=='\\'?"keytool.exe":"keytool";
            Path tool=Path.of(System.getProperty("java.home"),"bin",exe);
            if(!Files.isRegularFile(tool))throw new IOException("生成机房证书需要含 keytool 的 JDK 17 或更高版本。");
            var proc=new ProcessBuilder(tool.toString(),"-genkeypair","-alias","classroom","-keyalg","RSA","-keysize","3072",
                    "-validity","365","-dname","CN="+ip,"-ext","SAN=ip:"+ip,"-ext","EKU=serverAuth","-storetype","PKCS12",
                    "-keystore",store.toAbsolutePath().toString(),"-storepass:env","ROOM_STORE_PASSWORD","-noprompt");
            proc.environment().put("ROOM_STORE_PASSWORD",password);
            if(proc.inheritIO().start().waitFor()!=0)throw new IOException("生成服务证书失败。");
        }
        var ks=KeyStore.getInstance("PKCS12");
        try(var in=Files.newInputStream(store)){ks.load(in,password.toCharArray());}
        var leaf=(X509Certificate)ks.getCertificate("classroom");leaf.checkValidity();
        Path publicCert=home.resolve("teacher-"+ip+".cer");
        Files.write(publicCert,leaf.getEncoded());
        System.out.println("公开证书  "+publicCert.toAbsolutePath());
        System.out.println("SHA-256  "+ClientUpdate.digest(publicCert));
        System.out.println("有效期至  "+leaf.getNotAfter()+"。学生只接收专用包或已核验的公开证书。");
        System.setProperty("EXAM_TLS_STORE",store.toUri().toString());
        System.setProperty("EXAM_TLS_PASSWORD",password);
    }
    static String automatic(List<Adapter> choices,String preferred){
        if(preferred!=null&&!preferred.isBlank()){
            if("127.0.0.1".equals(preferred))return preferred;
            return select(choices,preferred,null);
        }
        return choices.stream().filter(a->!a.virtual()).map(Adapter::address).findFirst().orElse("127.0.0.1");
    }
    static void configure(boolean choose,boolean interactive)throws Exception{
        var choices=adapters();
        var ip=choose?select(choices,null,System.console()):automatic(choices,System.getenv("EXAM_LAN_ADDRESS"));
        if("127.0.0.1".equals(ip))System.out.println("当前仅限本机。接入机房网络后重启服务，或用 --choose-network 选择网卡。");
        else System.out.println("已选择机房地址 "+ip+"。如需切换网卡，使用 --choose-network 启动。");
        System.setProperty("spring.profiles.active","lan");
        System.setProperty("EXAM_LAN_ADDRESS",ip);
        if(Files.notExists(Path.of("data","lan-campus.mv.db")))
            teacherPassword(interactive);
        if(System.getenv("EXAM_TLS_STORE")==null)certificate(Path.of("data","room"),ip);
    }
}
