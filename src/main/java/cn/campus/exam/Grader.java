package cn.campus.exam;

import java.util.*;
import static cn.campus.exam.GradingChecks.*;

/**
 * No network, database or local filesystem dependencies. The desktop client and the
 * authoritative server use this exact code on the same immutable ZIP bytes.
 */
public final class Grader {
    private Grader() {}

    public record Rule(String type, String path, String param, String expected, String label, int points, String explanation) {
        public Rule(String type,String path,String param,String expected,String label,int points) {
            this(type,path,param,expected,label,points,"");
        }
        public Rule {
            type = text(type).strip().toUpperCase(Locale.ROOT);
            path = text(path).replace('\\','/');
            param = text(param);
            expected = text(expected);
            label = text(label);
            explanation = text(explanation);
        }
        private static String text(String value) { return value == null ? "" : value; }
    }
    public record Item(Rule rule, int earned, String reason) {}

    public static List<Rule> defaults() { return GradingSample.RULES; }
    public static byte[] materials() { return GradingSample.Materials.DATA.clone(); }

    /** Hints double as the public list of supported rule IDs for authoring. */
    public static Map<String,String> types() {
        Map<String,String> m = new LinkedHashMap<>();
        m.put("FILE_DIR","新建目录，路径写目标文件夹");
        m.put("FILE_EXISTS","存在指定文件，期望值可填 SHA-256");
        m.put("FILE_TEXT","UTF-8 文本与期望值相同");
        m.put("FILE_ABSENT","删除文件或目录，父目录须保留");
        m.put("FILE_COPY","复制文件，参数为原路径，期望值可填 SHA-256");
        m.put("FILE_MOVE","移动或改名，参数为原路径，期望值必填原文件 SHA-256");
        m.put("FILE_ATTRIBUTE","DOS 属性，参数为 hidden、readonly 或 archive，期望 true 或 false");
        m.put("FILE_CHILDREN","文件夹直接子项，期望值为逗号分隔的完整名单");
        m.put("FILE_ZIP","压缩文件，参数为压缩包内路径，期望值可填 SHA-256");
        m.put("FILE_UNZIP","解压文件，参数为 压缩包路径!内部路径，期望值可填 SHA-256");
        m.put("WORD_CONTAINS","正文包含指定文字");
        m.put("WORD_NOT_CONTAINS","正文非空且不含指定文字");
        m.put("WORD_TEXT","段落文字，参数为段号，从 1 开始");
        m.put("WORD_ALIGN","段落对齐，参数为段号，期望 CENTER、LEFT、RIGHT 或 BOTH");
        m.put("WORD_BOLD","段落全部文字加粗，参数为段号，期望 true 或 false");
        m.put("WORD_SIZE","段落全部文字字号，参数为段号，期望值单位为磅");
        m.put("WORD_FONT","段落全部文字字体，参数为段号");
        m.put("WORD_COLOR","段落直接字体颜色，参数为段号，期望如 1F4E79");
        m.put("WORD_STYLE","段落样式，参数为段号，期望样式 ID 或名称");
        m.put("WORD_INDENT","段落首行缩进，参数为段号，单位为磅");
        m.put("WORD_LINE","段落多倍行距，参数为段号，例 1.5");
        m.put("WORD_IMAGE","文档最少内嵌图片数");
        m.put("WORD_HEADER","页眉包含指定文字");
        m.put("WORD_FOOTER","页脚包含指定文字");
        m.put("WORD_TOC","包含目录域，期望 true");
        m.put("WORD_PAGE","页眉或页脚包含页码域，期望 true");
        m.put("SHEET_VALUE","单元格值，参数如 B3 或 数据!B3");
        m.put("SHEET_FORMULA","公式，参数如 B5，期望如 =SUM(B2:B4)");
        m.put("SHEET_BOLD","单元格字体加粗，期望 true 或 false");
        m.put("SHEET_FONT","单元格字体名称");
        m.put("SHEET_SIZE","单元格字号，单位为磅");
        m.put("SHEET_FORMAT","单元格数字格式代码，如 0.00");
        m.put("SHEET_ALIGN","单元格水平对齐，如 CENTER");
        m.put("SHEET_BORDER","单元格四边均有边框，期望 true");
        m.put("SHEET_FILL","填充背景，期望 true 或六位 RGB");
        m.put("SHEET_MERGE","合并区域，参数如 A1:C1，期望 true");
        m.put("SHEET_SORT","数字排序，参数如 A2:A9，期望 ASC 或 DESC");
        m.put("SHEET_FILTER","自动筛选，参数可填工作表名，期望范围如 A1:D5 或 true");
        m.put("SHEET_CHART","图表，参数可填工作表名，期望 true 或 barChart、lineChart 等");
        m.put("SHEET_PIVOT","数据透视表，参数可填工作表名，期望 true");
        m.put("SHEET_CONDITIONAL","条件格式已覆盖指定单元格，期望 true");
        m.put("SLIDE_COUNT","幻灯片张数，参数留空");
        m.put("SLIDE_TEXT","页面包含指定文字，参数为页码，从 1 开始");
        m.put("SLIDE_LAYOUT","版式名称，参数为页码");
        m.put("SLIDE_SIZE","页面含指定字号的文字，参数为页码，单位为磅");
        m.put("SLIDE_BOLD","页面含加粗文字，参数为页码，期望 true");
        m.put("SLIDE_IMAGE","内嵌图片，参数为页码，期望 true");
        m.put("SLIDE_AUDIO","内嵌音频，参数为页码，期望 true");
        m.put("SLIDE_ANIMATION","对象动画，参数为页码，期望 true");
        m.put("SLIDE_TRANSITION","页面切换，参数为页码，期望 true 或 fade、push 等");
        m.put("SLIDE_MASTER","母版包含指定文字，参数为页码");
        m.put("CHOICE_SINGLE","单选题，选择一个正确选项");
        m.put("CHOICE_MULTI","多选题，选对全部选项得分");
        return Collections.unmodifiableMap(m);
    }

    static boolean choice(Rule r) { return r.type().startsWith("CHOICE_"); }
    static List<Rule> forStudent(List<Rule> rules) {
        return rules.stream().map(r -> choice(r) ? new Rule(r.type(),r.path(),r.param(),"",r.label(),r.points()) : r).toList();
    }
    static String letters(String raw) {
        return raw.toUpperCase(Locale.ROOT).replaceAll("[,，、 \\t]+","").chars().distinct().sorted()
            .collect(StringBuilder::new,StringBuilder::appendCodePoint,StringBuilder::append).toString();
    }
    public static List<Item> grade(List<Rule> rules,byte[] zip,Map<Integer,String> answers) {
        if (rules.stream().noneMatch(Grader::choice)) return grade(rules,zip);
        var ops=grade(rules.stream().filter(r->!choice(r)).toList(),zip).iterator();
        var items=new ArrayList<Item>();
        for (int i=0;i<rules.size();i++) {
            var r=rules.get(i);
            if(!choice(r)){ items.add(ops.next()); continue; }
            String selected=letters(Objects.toString(answers.get(i),""));
            if(r.expected().isBlank()){
                items.add(new Item(r,0,"已记录选择，等待教师端判分")); continue;
            }
            boolean correct=selected.equals(letters(r.expected()));
            String reason="作答 "+(selected.isEmpty()?"未选择":selected)+"　正确答案 "+letters(r.expected())+
                (r.explanation().isBlank()?"":"。"+r.explanation());
            items.add(new Item(r,correct?r.points():0,reason));
        }
        return items;
    }
    public static List<Item> grade(List<Rule> rules, byte[] zip) {
        if (rules.stream().anyMatch(Grader::choice)) return grade(rules,zip,Map.of());
        if (rules.isEmpty()) return List.of();
        if (zip == null || zip.length == 0) return blank(rules,"未收到作答文件");
        GradingArchive archive;
        try {
            archive = GradingArchive.read(zip, false);
            archive.unwrap(rules);
        } catch (Rejected e) {
            return blank(rules, e.getMessage());
        } catch (Exception e) {
            return blank(rules,"答卷 ZIP 无法读取，请检查压缩格式、加密或文件损坏情况");
        }
        if (archive.files.isEmpty() && archive.dirs.isEmpty()) return blank(rules,"空白答卷");
        // Group by file rather than by rule. Parse each document once, release it
        // before opening another, and restore the order chosen by the teacher.
        Map<String,List<Integer>> groups = new LinkedHashMap<>();
        for (int i=0; i<rules.size(); i++) {
            Rule r = rules.get(i);
            String kind = r.type().split("_", 2)[0];
            groups.computeIfAbsent(kind + '\0' + r.path(), key->new ArrayList<>()).add(i);
        }
        Item[] scored = new Item[rules.size()];
        var budget = new GradingArchive.Budget();
        for (List<Integer> indices : groups.values()) {
            Rule first = rules.get(indices.get(0));
            boolean file = first.type().startsWith("FILE_");
            try (GradingOffice document = file ? null :
                    GradingOffice.open(first, archive.file(first.path()), budget)) {
                for (int index : indices) {
                    Rule rule = rules.get(index);
                    try {
                        if (file) archive.check(rule,budget);
                        else document.check(rule);
                        scored[index] = new Item(rule,rule.points(),"符合要求");
                    } catch (Rejected e) {
                        scored[index] = new Item(rule,0,e.getMessage());
                    } catch (Exception e) {
                        scored[index] = new Item(rule,0,"无法核对该项，请检查题目参数或文档结构");
                    }
                }
            } catch (Exception e) {
                String note = e instanceof Rejected ? e.getMessage() : "文档损坏、加密或格式不兼容，请用 WPS 另存为 Office 开放格式";
                for (int index : indices) if (scored[index] == null)
                    scored[index] = new Item(rules.get(index),0,note);
            }
        }
        return List.of(scored);
    }
    private static List<Item> blank(List<Rule> rules,String reason) {
        return rules.stream().map(r -> new Item(r,0,reason)).toList();
    }
}
