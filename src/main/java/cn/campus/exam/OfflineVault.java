package cn.campus.exam;

import javax.crypto.*;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.io.*;
import java.nio.ByteBuffer;
import java.nio.channels.*;
import java.nio.file.*;
import java.security.SecureRandom;
import java.util.*;
import static java.nio.charset.StandardCharsets.UTF_8;

/** Encrypted journal and atomic commits for one Windows account. */
final class OfflineVault implements AutoCloseable {
    final Path root;
    private final SecretKeySpec key;
    private final SecureRandom rng = new SecureRandom();
    private final FileChannel guard;

    OfflineVault(Path base) throws IOException {
        root = Files.createDirectories(base).toRealPath();
        guard = FileChannel.open(root.resolve(".client.lock"), StandardOpenOption.CREATE, StandardOpenOption.WRITE);
        try {
            if (guard.tryLock() == null) throw new IOException("此目录已有学生端正在使用");
            Path keyFile = root.resolve("device.key");
            if (!Files.exists(keyFile)) {
                if (!ids().isEmpty()) throw new IOException("缓存密钥缺失，请联系教师恢复 device.key");
                byte[] fresh = new byte[32];
                rng.nextBytes(fresh);
                atomic(keyFile, fresh);
            }
            byte[] material = Files.readAllBytes(keyFile);
            if (material.length != 32) throw new IOException("本地缓存密钥损坏");
            key = new SecretKeySpec(material, "AES");
        } catch (RuntimeException | IOException e) {
            guard.close();
            throw e;
        }
    }

    List<String> ids() throws IOException {
        try (var files = Files.list(root)) {
            return files.map(p -> p.getFileName().toString())
                    .filter(n -> n.matches("[0-9a-f-]{36}\\.ticket"))
                    .map(n -> n.substring(0,36)).toList();
        }
    }

    private Cipher cipher(int mode, String name, byte[] nonce) throws Exception {
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(mode, key, new GCMParameterSpec(128, nonce));
        cipher.updateAAD(name.getBytes(UTF_8));
        return cipher;
    }

    void put(String name, byte[] value) throws Exception {
        byte[] nonce = new byte[12];
        rng.nextBytes(nonce);
        byte[] encrypted = cipher(Cipher.ENCRYPT_MODE, name, nonce).doFinal(value);
        atomic(root.resolve(name), ByteBuffer.allocate(nonce.length+encrypted.length)
                .put(nonce).put(encrypted).array());
    }

    byte[] get(String name) throws Exception {
        byte[] data = Files.readAllBytes(root.resolve(name));
        if (data.length < 28) throw new IOException("缓存文件不完整");
        return cipher(Cipher.DECRYPT_MODE, name, Arrays.copyOf(data,12))
                .doFinal(data,12,data.length-12);
    }

    private static void atomic(Path dest, byte[] bytes) throws IOException {
        Path tmp = Files.createTempFile(dest.getParent(), "save-", ".tmp");
        try {
            try (var stream = new FileOutputStream(tmp.toFile())) {
                stream.write(bytes);
                stream.getFD().sync();
            }
            try {
                Files.move(tmp,dest,StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);
            } catch (AtomicMoveNotSupportedException e) {
                Files.move(tmp,dest,StandardCopyOption.REPLACE_EXISTING);
            }
        } finally {
            Files.deleteIfExists(tmp);
        }
    }

    @Override public void close() throws IOException { guard.close(); }
}
