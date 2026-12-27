package cn.campus.exam;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.annotation.Bean;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import java.nio.file.*;
import java.security.SecureRandom;
import java.util.HexFormat;

@SpringBootApplication
public class ExamApplication {
    public static void main(String[] args) throws Exception {
        if(args.length>0 && "--prepare-student".equals(args[0])){
            if(ClientUpdate.prepare(ClientUpdate.DIST,ClientUpdate.VERSION))System.exit(42);
            return;
        }
        if (args.length > 0 && "--student".equals(args[0])) {
            OfflineClient.main(args);
            return;
        }
        var options=java.util.Arrays.asList(args);
        boolean room=options.contains("--room");
        boolean browse=options.contains("--open-browser");
        var launcher=new ServerLauncher(room,browse);
        if(!launcher.acquire())return;
        if(room)RoomSetup.configure(options.contains("--choose-network"),browse);
        // H2 AES uses a file password and a separate user password.
        if (System.getenv("EXAM_DB_PASSWORD") == null && System.getProperty("EXAM_DB_PASSWORD")==null) {
            Path key = Path.of("data", "db.key");
            Files.createDirectories(key.getParent());
            if (Files.notExists(key)) {
                if(Files.exists(Path.of("data","campus.mv.db"))||Files.exists(Path.of("data","lan-campus.mv.db")))
                    throw new IllegalStateException("原数据库的 data/db.key 缺失，请恢复配套密钥后再启动。");
                byte[] bytes = new byte[48];
                new SecureRandom().nextBytes(bytes);
                String hex = HexFormat.of().formatHex(bytes);
                Files.writeString(key, hex.substring(0,48)+" "+hex.substring(48), StandardOpenOption.CREATE_NEW);
            }
            System.setProperty("EXAM_DB_PASSWORD", Files.readString(key).strip());
        }
        SpringApplication app = new SpringApplication(ExamApplication.class);
        Path data = Path.of("data");
        if (System.getProperty("os.name").startsWith("Windows") && Files.isDirectory(data) && !Files.isWritable(data)) {
            org.h2.store.fs.FilePath.register(new CampusFilePath());
            app.setDefaultProperties(java.util.Map.of("exam.db-scheme", "campusfile"));
        }
        if(browse)app.setHeadless(false);
        var context=app.run(args);
        launcher.ready(context.getBean(Portals.class));
    }

    @Bean
    BCryptPasswordEncoder passwords() { return new BCryptPasswordEncoder(); }
}
