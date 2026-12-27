package cn.campus.exam;

import java.math.BigDecimal;
import cn.campus.exam.Grader.Rule;

final class GradingChecks {
    private GradingChecks() {}
    static final class Rejected extends RuntimeException {
        Rejected(String message) { super(message, null, false, false); }
    }
    static void require(boolean condition, String reason) {
        if (!condition) throw new Rejected(reason);
    }
    static String shortText(String text) {
        if (text == null || text.isEmpty()) return "空";
        text = text.replaceAll("\\p{Cntrl}", " ");
        return text.length() > 90 ? text.substring(0,89)+"…" : text;
    }
    static void match(Rule r, String actual) {
        require(r.expected().equals(actual), mismatch(r,actual));
    }
    static void token(Rule r,String actual) {
        require(r.expected().strip().equalsIgnoreCase(actual), mismatch(r,actual));
    }
    static void number(Rule r, Number value) {
        require(value != null,"没有找到数值");
        require(new BigDecimal(r.expected().strip()).compareTo(new BigDecimal(value.toString())) == 0,
                mismatch(r,value.toString()));
    }
    static String mismatch(Rule r, String actual) {
        return "要求「"+shortText(r.expected())+"」，实际为「"+shortText(actual)+"」";
    }
    static void contains(Rule r,String actual) {
        require(!r.expected().isBlank() && actual.contains(r.expected()),"未找到指定文字「"+shortText(r.expected())+"」");
    }
    static void flag(Rule r, boolean actual) {
        boolean good = actual ? r.expected().isBlank() || r.expected().equalsIgnoreCase("true")
                : r.expected().equalsIgnoreCase("false");
        require(good,actual ? "检测到题目要求移除的设置" : "未检测到要求的设置");
    }
    static int index(Rule r,int count,String unit) {
        int number = Integer.parseInt(r.param().strip());
        require(number>=1 && number<=count,"未找到第 "+number+" "+unit+"，当前共 "+count+" "+unit);
        return number-1;
    }
}
