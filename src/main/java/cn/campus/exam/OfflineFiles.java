package cn.campus.exam;

import org.apache.commons.compress.archivers.zip.ZipArchiveEntry;
import org.apache.commons.compress.archivers.zip.ZipArchiveOutputStream;
import org.apache.commons.compress.archivers.zip.ZipFile;
import org.apache.commons.compress.utils.SeekableInMemoryByteChannel;

import java.io.*;
import java.nio.file.*;
import java.nio.file.attribute.*;
import java.security.*;
import java.util.*;
import java.util.regex.Pattern;

import static java.nio.file.LinkOption.NOFOLLOW_LINKS;

/** Only the contents of a newly created, dedicated work folder become part of an answer. */
final class OfflineFiles {
    private static final int ZIP_LIMIT = 20 * 1024 * 1024, EXPANDED = 40 * 1024 * 1024, COUNT = 512;
    private static final Pattern RESERVED = Pattern.compile("(?i)(con|prn|aux|nul|com[0-9]|lpt[0-9])(\\..*)?");
    private OfflineFiles() {}

    private static Path safe(Path folder, String name) throws IOException {
        name = name.replace('\\','/');
        if (name.endsWith("/")) name = name.substring(0, name.length() - 1);
        String[] parts = name.split("/", -1);
        if (parts.length > 32 || name.length() > 512) throw new IOException("目录层级过深或相对路径过长");
        for (String part : parts) {
            if (part.isBlank() || part.endsWith(".") || part.endsWith(" ") || RESERVED.matcher(part).matches()
                    || part.matches(".*[<>:\"|?*\\p{Cntrl}].*")) {
                throw new IOException("素材或答卷包含不安全的文件名");
            }
        }
        Path dest = folder.resolve(name).normalize();
        if (dest.equals(folder) || !dest.startsWith(folder)) throw new IOException("非法素材路径");
        return dest;
    }

    static Path prepare(Path base, byte[] zip) throws IOException {
        if (zip.length > ZIP_LIMIT) throw new IOException("素材包超过 20 MiB");
        Path folder = Files.createTempDirectory(base.toRealPath(), "WPS-").toRealPath();
        int count = 0, budget = EXPANDED;
        try (ZipFile input = ZipFile.builder().setSeekableByteChannel(new SeekableInMemoryByteChannel(zip))
                .setCharset(java.nio.charset.Charset.forName("GBK")).get()) {
            Enumeration<ZipArchiveEntry> entries = input.getEntries();
            while (entries.hasMoreElements()) {
                ZipArchiveEntry entry = entries.nextElement();
                if (++count > COUNT || entry.isUnixSymlink() || !input.canReadEntryData(entry))
                    throw new IOException("素材包超过 512 项或含有不支持的条目");
                Path dest = safe(folder, entry.getName());
                Path parent = Files.createDirectories(dest.getParent());
                checkPath(folder, parent);
                if (entry.isDirectory()) {
                    Files.createDirectories(dest);
                    checkPath(folder, dest);
                } else {
                    var crc = new java.util.zip.CRC32();
                    try (InputStream in = new java.util.zip.CheckedInputStream(input.getInputStream(entry),crc);
                         OutputStream out = Files.newOutputStream(dest, StandardOpenOption.CREATE_NEW)) {
                        int copied=copyLimited(in, out, budget);
                        if (copied!=entry.getSize() || crc.getValue()!=entry.getCrc()) throw new IOException("素材文件损坏");
                        budget -= copied;
                    }
                }
                var view = Files.getFileAttributeView(dest, DosFileAttributeView.class, NOFOLLOW_LINKS);
                if (view != null) {
                    long attr = entry.getExternalAttributes();
                    if ((attr & 2) != 0) view.setHidden(true);
                    if ((attr & 1) != 0) view.setReadOnly(true);
                    if (attr != 0) view.setArchive((attr & 32) != 0);
                }
            }
        }
        return folder;
    }

    private static void checkPath(Path folder, Path p) throws IOException {
        if (Files.isSymbolicLink(p) || !p.toRealPath().equals(p) || !p.toRealPath().startsWith(folder))
            throw new IOException("答题目录内不允许链接或重定向");
    }

    private static int copyLimited(InputStream in, OutputStream out, int limit) throws IOException {
        byte[] buf = new byte[16384];
        int n, used = 0;
        while ((n = in.read(buf)) != -1) {
            if ((used += n) > limit) throw new IOException("文件展开后超过 40 MiB");
            out.write(buf, 0, n);
        }
        return used;
    }

    record Snapshot(byte[] zip, Map<String,String> index) {}

    static Snapshot scan(Path folder) throws IOException, NoSuchAlgorithmException {
        if (!folder.isAbsolute() || !Files.isDirectory(folder, NOFOLLOW_LINKS))
            throw new IOException("作答目录不存在");
        checkPath(folder, folder);
        Map<String,String> index = new TreeMap<>();
        int budget = EXPANDED;
        var bytes = new ByteArrayOutputStream();
        try (var out = new ZipArchiveOutputStream(bytes); var stream = Files.walk(folder, 33)) {
            out.setEncoding("UTF-8");
            out.setUseLanguageEncodingFlag(true);
            var files = stream.skip(1).iterator();
            var digest = MessageDigest.getInstance("SHA-256");
            while (files.hasNext()) {
                Path file = files.next();
                String last = file.getFileName().toString();
                if (last.startsWith("~$") || last.startsWith(".~") || last.equalsIgnoreCase("desktop.ini")
                        || last.equalsIgnoreCase("Thumbs.db")) continue;
                if (index.size() >= COUNT) throw new IOException("作答目录不能超过 512 项");
                checkPath(folder, file);
                var basic = Files.readAttributes(file, BasicFileAttributes.class, NOFOLLOW_LINKS);
                boolean dir = basic.isDirectory();
                if (!dir && !basic.isRegularFile()) throw new IOException("请移除特殊文件或目录链接");
                String name = folder.relativize(file).toString().replace('\\','/') + (dir ? "/" : "");
                safe(folder, name);
                var entry = new ZipArchiveEntry(name);
                int bits = dir ? 16 : 0;
                var view = Files.getFileAttributeView(file, DosFileAttributeView.class, NOFOLLOW_LINKS);
                if (view != null) {
                    DosFileAttributes attr = view.readAttributes();
                    bits |= (attr.isReadOnly() ? 1 : 0) | (attr.isHidden() ? 2 : 0) | (attr.isArchive() ? 32 : 0);
                }
                entry.setExternalAttributes(bits);
                entry.setTime(basic.lastModifiedTime().toMillis());
                out.putArchiveEntry(entry);
                digest.reset();
                if (!dir) {
                    try (var in = new DigestInputStream(Files.newInputStream(file, NOFOLLOW_LINKS), digest)) {
                        budget -= copyLimited(in, out, budget);
                    }
                }
                out.closeArchiveEntry();
                if (bytes.size() > ZIP_LIMIT) throw new IOException("答卷压缩后超过 20 MiB");
                index.put(name, bits + "-" + HexFormat.of().formatHex(digest.digest()));
            }
        } catch (UncheckedIOException e) {
            throw e.getCause();
        }
        if (bytes.size() > ZIP_LIMIT) throw new IOException("答卷压缩后超过 20 MiB");
        return new Snapshot(bytes.toByteArray(), index);
    }
}
