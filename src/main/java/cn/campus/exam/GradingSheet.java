package cn.campus.exam;

import java.math.BigDecimal;
import java.util.*;

import org.apache.poi.ss.usermodel.*;
import org.apache.poi.ss.util.CellAddress;
import org.apache.poi.ss.util.CellRangeAddress;
import org.apache.poi.xssf.usermodel.*;
import cn.campus.exam.Grader.Rule;
import static cn.campus.exam.GradingChecks.*;

final class GradingSheet {
    private GradingSheet() {}
    private static final Set<String> WHOLE=Set.of("SHEET_FILTER","SHEET_CHART","SHEET_PIVOT");

    static void check(Workbook book, Rule r) {
        String param=r.param().strip();
        int sep=param.lastIndexOf('!');
        String name=WHOLE.contains(r.type()) ? param : sep<0 ? "" : param.substring(0,sep);
        if (name.length()>=2 && name.startsWith("'") && name.endsWith("'"))
            name=name.substring(1,name.length()-1).replace("''","'");
        Sheet sheet=name.isEmpty() ? book.getSheetAt(0) : book.getSheet(name);
        require(sheet!=null,"缺少工作表「"+shortText(name)+"」");
        String address=param.substring(sep+1).replace("$","").toUpperCase(Locale.ROOT);
        switch (r.type()) {
            case "SHEET_MERGE" -> {
                var area=CellRangeAddress.valueOf(address);
                flag(r,sheet.getMergedRegions().stream().anyMatch(area::equals));
            }
            case "SHEET_SORT" -> sorted(sheet,r,address);
            case "SHEET_FILTER","SHEET_CHART","SHEET_PIVOT" -> {
                if (!(sheet instanceof XSSFSheet x)) throw new Rejected("该项仅支持 XLSX 结构");
                switch (r.type()) {
                    case "SHEET_FILTER" -> {
                        var filter=x.getCTWorksheet().getAutoFilter();
                        if (isBool(r)) flag(r,filter!=null);
                        else token(r,filter==null ? "未设置筛选" : filter.getRef().replace("$",""));
                    }
                    case "SHEET_PIVOT" -> flag(r,!x.getPivotTables().isEmpty());
                    case "SHEET_CHART" -> {
                        var drawing=x.getDrawingPatriarch();
                        var charts=drawing==null ? List.<XSSFChart>of() : drawing.getCharts();
                        if(isBool(r)) flag(r,!charts.isEmpty());
                        else require(charts.stream().anyMatch(ch -> GradingOffice.has(
                                ch.getCTChart().getDomNode(),Set.of(r.expected()))),"未找到指定类型图表");
                    }
                }
            }
            default -> {
                require(address.matches("[A-Z]{1,3}[1-9][0-9]{0,6}"),"单元格地址无效");
                CellAddress a=new CellAddress(address);
                if (r.type().equals("SHEET_CONDITIONAL")) {
                    var formatting=sheet.getSheetConditionalFormatting();
                    boolean covers=false;
                    for(int i=0;i<formatting.getNumConditionalFormattings();i++)
                        for (var range:formatting.getConditionalFormattingAt(i).getFormattingRanges())
                            if (range.isInRange(a.getRow(),a.getColumn())) covers=true;
                    flag(r,covers);
                } else {
                    Row row=sheet.getRow(a.getRow());
                    Cell cell=row==null ? null : row.getCell(a.getColumn());
                    require(cell!=null,address+" 单元格为空或不存在");
                    cell(book,cell,r);
                }
            }
        }
    }
    private static boolean isBool(Rule r) {
        return r.expected().isBlank() || r.expected().equalsIgnoreCase("true") || r.expected().equalsIgnoreCase("false");
    }
    private static void cell(Workbook book, Cell c, Rule r) {
        CellStyle s=c.getCellStyle();
        Font font=book.getFontAt(s.getFontIndex());
        switch (r.type()) {
            case "SHEET_VALUE" -> {
                switch (c.getCellType()) {
                    case NUMERIC -> {
                        try { number(r,c.getNumericCellValue()); }
                        catch(NumberFormatException ex){ throw new Rejected(mismatch(r,BigDecimal.valueOf(c.getNumericCellValue()).toPlainString())); }
                    }
                    case BOOLEAN -> token(r,Boolean.toString(c.getBooleanCellValue()));
                    case STRING -> match(r,c.getStringCellValue());
                    default -> throw new Rejected("该格应直接输入数据，检测到公式、错误或空值");
                }
            }
            case "SHEET_FORMULA" -> {
                require(c.getCellType()==CellType.FORMULA,"该格未使用公式，直接输入结果不计分");
                String value=c.getCellFormula();
                require(formula(r.expected()).equals(formula(value)),mismatch(r,"="+value));
            }
            case "SHEET_BOLD" -> flag(r,font.getBold());
            case "SHEET_FONT" -> token(r,font.getFontName());
            case "SHEET_SIZE" -> number(r,font.getFontHeight()/20.0);
            case "SHEET_FORMAT" -> match(r,s.getDataFormatString());
            case "SHEET_ALIGN" -> token(r,s.getAlignment().name());
            case "SHEET_BORDER" -> flag(r,s.getBorderTop()!=BorderStyle.NONE && s.getBorderRight()!=BorderStyle.NONE
                    && s.getBorderLeft()!=BorderStyle.NONE && s.getBorderBottom()!=BorderStyle.NONE);
            case "SHEET_FILL" -> {
                boolean fill=s.getFillPattern()!=FillPatternType.NO_FILL;
                if (isBool(r)) flag(r,fill);
                else {
                    require(fill && s.getFillForegroundColorColor() instanceof XSSFColor,
                            "缺少背景色或非 XLSX 颜色");
                    byte[] rgb=((XSSFColor)s.getFillForegroundColorColor()).getRGB();
                    require(rgb!=null,"主题色未提供 RGB 值");
                    token(r,HexFormat.of().withUpperCase().formatHex(rgb));
                }
            }
            default -> throw new Rejected("不支持该表格规则");
        }
    }
    private static void sorted(Sheet sheet, Rule r,String address) {
        var area=CellRangeAddress.valueOf(address);
        boolean ascending="ASC".equalsIgnoreCase(r.expected());
        require(ascending || "DESC".equalsIgnoreCase(r.expected()),"排序规则应为 ASC 或 DESC");
        require(area.getFirstColumn()==area.getLastColumn() && area.getFirstRow()>=0
                && area.getLastRow()>area.getFirstRow() && area.getLastRow()-area.getFirstRow()<10000,
                "排序范围需为连续单列，2 至 10000 行");
        Double last=null;
        for(int i=area.getFirstRow();i<=area.getLastRow();i++) {
            Row row=sheet.getRow(i);
            Cell cell=row==null ? null : row.getCell(area.getFirstColumn());
            require(cell!=null && cell.getCellType()==CellType.NUMERIC,"第 "+(i+1)+" 行没有数字");
            double v=cell.getNumericCellValue();
            require(last==null || (ascending ? last<=v : last>=v),"第 "+(i+1)+" 行顺序不正确");
            last=v;
        }
    }
    // Keep string literals and quoted sheet names intact. Never evaluate imported formulas.
    static String formula(String formula) {
        String s=formula.strip().replaceFirst("^=","");
        StringBuilder out=new StringBuilder();
        char quote=0;
        for(int i=0;i<s.length();i++) {
            char c=s.charAt(i);
            if (quote!=0) {
                out.append(c);
                if (quote==c) quote=0;
            } else if (c=='"' || c=='\'') {
                out.append(c); quote=c;
            } else if (!Character.isWhitespace(c)) out.append(Character.toUpperCase(c));
        }
        return out.toString();
    }
}
