package cn.campus.exam;

import java.io.*;
import java.nio.charset.*;
import java.security.*;
import java.util.*;
import java.util.zip.CRC32;
import java.util.zip.ZipEntry;
import org.apache.commons.compress.archivers.zip.ZipFile;
import org.apache.commons.compress.utils.SeekableInMemoryByteChannel;

import static cn.campus.exam.GradingChecks.*;
import cn.campus.exam.Grader.Rule;

/** Read in memory, never extract untrusted entries to the server's filesystem. */
final class GradingArchive {
    private static final int MB = 1 << 20;
    final Map<String,byte[]> files = new LinkedHashMap<>();
    final Set<String> dirs = new LinkedHashSet<>();
    private final Map<String,Long> attributes = new HashMap<>();
    private int expanded;

    /** Bounds total work even when several rules concern nested archives. */
    static final class Budget {
        private int total, count;
        void reserve() { require(++count <= 32,"文档或内嵌压缩包过多"); }
        void use(int size) { require((total += size) <= 128*MB,"内嵌文档展开总量超过限制"); }
    }

    static GradingArchive read(byte[] data, boolean office) throws IOException {
        require(data.length > 0 && data.length <= 20*MB, "ZIP 为空或超过 20 MiB");
        GradingArchive result = new GradingArchive();
        try (var zip = ZipFile.builder().setSeekableByteChannel(new SeekableInMemoryByteChannel(data))
                .setCharset(Charset.forName("GBK")).get()) {
            var entries = zip.getEntries();
            int count = 0;
            while (entries.hasMoreElements()) {
                var e = entries.nextElement();
                require(++count <= (office ? 1500 : 512), "ZIP 条目过多");
                require(!e.isUnixSymlink() && (e.getMethod()==ZipEntry.DEFLATED || e.getMethod()==ZipEntry.STORED)
                        && zip.canReadEntryData(e), "不支持加密、链接或特殊压缩方式");
                String path = e.getName().replace('\\','/');
                if (e.isDirectory() && path.endsWith("/")) path = path.substring(0,path.length()-1);
                String[] parts = path.split("/",-1);
                require(path.length() <= 512 && parts.length<=40 && !path.contains(":")
                        && path.chars().noneMatch(Character::isISOControl), "ZIP 文件名无效");
                for (String part: parts)
                    require(!part.isEmpty() && !part.equals(".") && !part.equals(".."), "ZIP 路径不合法");
                require(result.attributes.putIfAbsent(path, e.getExternalAttributes()) == null,
                        "压缩包内存在重名条目");
                int split = path.indexOf('/');
                while (split>=0) {
                    String parent = path.substring(0,split);
                    require(!result.files.containsKey(parent),"ZIP 内目录和文件同名");
                    result.dirs.add(parent);
                    split = path.indexOf('/',split+1);
                }
                if (e.isDirectory()) {
                    require(e.getSize()==0,"文件夹条目异常");
                    result.dirs.add(path);
                    continue;
                }
                require(!result.dirs.contains(path),"ZIP 内目录和文件同名");
                long n = e.getSize();
                require(n>=0 && n <= 40*MB-result.expanded,"展开体积超过 40 MiB");
                result.expanded+=(int)n;
                if (office && (path.endsWith(".xml") || path.endsWith(".rels"))) {
                    require(n<=6*MB,"文档 XML 过大，无法自动批改");
                }
                try (var in = zip.getInputStream(e)) {
                    byte[] body = new byte[(int)n];
                    require(in.readNBytes(body,0,(int)n)==n && in.read()==-1,"ZIP 长度不一致");
                    CRC32 sum = new CRC32();
                    sum.update(body);
                    require(sum.getValue()==e.getCrc(),"ZIP 校验失败");
                    result.files.put(path,body);
                }
            }
        }
        return result;
    }

    static GradingArchive nested(byte[] data, boolean office, Budget budget) throws IOException {
        budget.reserve();
        var child = read(data,office);
        budget.use(child.expanded);
        return child;
    }

    // Windows' "compress this folder" may add one enclosing directory.
    void unwrap(List<Rule> rules) {
        if (dirs.isEmpty()) return;
        String first = dirs.iterator().next();
        String prefix = first+"/";
        if (files.keySet().stream().anyMatch(p -> !p.startsWith(prefix))
                || dirs.stream().anyMatch(p -> !p.equals(first) && !p.startsWith(prefix))) return;
        if (rules.stream().anyMatch(r -> r.path().equals(first) || r.path().startsWith(prefix))) return;
        if (rules.stream().noneMatch(r -> files.containsKey(prefix+r.path()) || dirs.contains(prefix+r.path()))) return;
        var original = new LinkedHashMap<>(files);
        files.clear();
        original.forEach((p,b) -> files.put(p.substring(prefix.length()),b));
        var oldAttrs = new HashMap<>(attributes);
        attributes.clear();
        oldAttrs.forEach((p,b) -> { if (p.startsWith(prefix)) attributes.put(p.substring(prefix.length()),b); });
        var oldDirs = new LinkedHashSet<>(dirs);
        dirs.clear();
        for (String dir : oldDirs) if (!dir.equals(first)) dirs.add(dir.substring(prefix.length()));
    }
    byte[] file(String path) {
        byte[] bytes = files.get(path);
        require(bytes!=null, "缺少文件「"+shortText(path)+"」，请核对目录、大小写和扩展名");
        return bytes;
    }
    private static String parent(String path) {
        int i = path.lastIndexOf('/');
        return i < 0 ? "" : path.substring(0,i);
    }
    static String sha(byte[] body) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(body));
        } catch (NoSuchAlgorithmException e) { throw new IllegalStateException(e); }
    }
    private static void verify(byte[] bytes, Rule r) {
        if (!r.expected().isBlank()) require(sha(bytes).equalsIgnoreCase(r.expected().strip()),
                "文件内容与原始素材不一致");
    }
    void check(Rule r, Budget budget) throws IOException {
        String path = r.path(), source = r.param().replace('\\','/');
        switch (r.type()) {
            case "FILE_DIR" -> require(dirs.contains(path),"未找到文件夹「"+shortText(path)+"」");
            case "FILE_EXISTS" -> verify(file(path),r);
            case "FILE_TEXT" -> {
                String t = new String(file(path),StandardCharsets.UTF_8).replaceFirst("^\uFEFF","").replace("\r\n","\n");
                match(r,t);
            }
            case "FILE_ABSENT" -> {
                require(!files.isEmpty() && (parent(path).isEmpty() || dirs.contains(parent(path))), "答卷缺少原文件所在目录或全部文件已被删除");
                require(!dirs.contains(path) && !files.containsKey(path),"应删除的项目仍存在");
            }
            case "FILE_COPY" -> {
                require(!source.equals(path) && Arrays.equals(file(path),file(source)), "副本与原文件不一致");
                verify(file(path),r);
            }
            case "FILE_MOVE" -> {
                require(!source.isBlank() && !r.expected().isBlank(),"移动规则需要原路径和原文件摘要");
                require(!files.containsKey(source) && !dirs.contains(source),"原位置仍保留同名项目");
                verify(file(path),r);
            }
            case "FILE_ATTRIBUTE" -> {
                Long attr = attributes.get(path);
                require(attr!=null && attr!=0,"缺少文件或 ZIP 未记录 DOS 属性，请使用学生客户端");
                int mask = switch (r.param().toLowerCase(Locale.ROOT)) {
                    case "hidden" -> 2;
                    case "readonly" -> 1;
                    case "archive" -> 32;
                    default -> throw new Rejected("无法识别属性名称");
                };
                flag(r,(attr & mask)!=0);
            }
            case "FILE_CHILDREN" -> {
                require(dirs.contains(path),"指定文件夹不存在");
                Set<String> actual = new TreeSet<>(), expected = new TreeSet<>();
                for (String name : r.expected().split("[,，]")) if (!name.isBlank()) expected.add(name.strip());
                for (var paths:List.of(files.keySet(),dirs)) for (var p:paths)
                    if (parent(p).equals(path)) actual.add(p.substring(path.length()+1));
                require(actual.equals(expected),mismatch(r,String.join("，",actual)));
            }
            case "FILE_ZIP" -> {
                var inner = nested(file(path),false,budget);
                verify(inner.file(source),r);
            }
            case "FILE_UNZIP" -> {
                String[] pair = source.split("!",2);
                require(pair.length==2,"解压规则参数缺少内部路径");
                byte[] original = nested(file(pair[0]),false,budget).file(pair[1]);
                require(Arrays.equals(file(path),original),"解压文件内容不匹配");
                verify(original,r);
            }
            default -> throw new Rejected("不支持的文件操作规则");
        }
    }
}
