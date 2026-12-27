package cn.campus.exam;

import java.awt.Color;
import java.awt.geom.Rectangle2D;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.zip.*;
import org.apache.poi.xwpf.usermodel.*;
import org.apache.poi.xssf.usermodel.*;
import org.apache.poi.ss.usermodel.*;
import org.apache.poi.xslf.usermodel.*;
import org.apache.poi.sl.usermodel.ShapeType;
import org.apache.poi.common.usermodel.fonts.FontGroup;
import cn.campus.exam.Grader.Rule;

/** Original practice exercise; no network downloads or proprietary exam content. */
final class GradingSample {
    private GradingSample() {}
    private static final String WORD="通知.docx", SHEET="借阅.xlsx", SLIDE="推介.pptx";
    private static final byte[] BOOKS=utf8("春季推荐书单\r\n《朝花夕拾》\r\n《乡土中国》\r\n《昆虫记》\r\n");
    private static final byte[] POSTER=utf8("请在图书馆门厅张贴读书节海报，活动结束后回收。\r\n");
    private static final String TITLE="校园读书节活动通知";
    private static final String PLACE="活动地点：图书馆一楼报告厅";
    private static final List<String> CAPTIONS=List.of("春日读书节","好书交换会","欢迎报名");

    static final List<Rule> RULES=List.of(
        rule("FILE_DIR","归档","","","在答题目录中新建文件夹“归档”。"),
        rule("FILE_COPY","归档/书单.txt","素材/书单.txt",GradingArchive.sha(BOOKS),"将素材文件夹中的书单.txt 复制到归档，保留原件和内容。"),
        rule("FILE_MOVE","归档/说明.txt","素材/海报说明.txt",GradingArchive.sha(POSTER),"将素材中的海报说明.txt 移至归档并改名为说明.txt，内容不变。"),
        rule("FILE_ABSENT","素材/临时.txt","","","删除素材中的临时.txt，保留素材文件夹。"),
        rule("FILE_ZIP","归档/书单.zip","书单.txt",GradingArchive.sha(BOOKS),"将书单.txt 压缩为归档下的书单.zip，压缩包根目录直接放原书单.txt。"),

        rule("WORD_TEXT",WORD,"1",TITLE,"将正文第一段改为“"+TITLE+"”。"),
        rule("WORD_ALIGN",WORD,"1","CENTER","将第一段设置为居中对齐。"),
        rule("WORD_BOLD",WORD,"1","true","将第一段全部文字直接设置为加粗。"),
        rule("WORD_SIZE",WORD,"1","18","将第一段全部文字直接设为 18 磅（小二）。"),
        rule("WORD_TEXT",WORD,"2",PLACE,"将第二段改为“"+PLACE+"”，使用中文冒号。"),

        rule("SHEET_VALUE",SHEET,"B3","36","在借阅统计工作表的 B3 单元格输入数字 36。"),
        rule("SHEET_FORMULA",SHEET,"B5","SUM(B2:B4)","在 B5 输入公式 =SUM(B2:B4) 计算借阅总数。"),
        rule("SHEET_FORMULA",SHEET,"B6","AVERAGE(B2:B4)","在 B6 输入公式 =AVERAGE(B2:B4) 计算平均数。"),
        rule("SHEET_BOLD",SHEET,"A1","true","将 A1 单元格的文字加粗。"),
        rule("SHEET_ALIGN",SHEET,"B1","CENTER","将 B1 单元格的水平对齐方式设为居中。"),

        rule("SLIDE_TEXT",SLIDE,"1",CAPTIONS.get(0),"将第 1 张幻灯片的标题改为“春日读书节”。"),
        rule("SLIDE_TEXT",SLIDE,"2",CAPTIONS.get(1),"将第 2 张幻灯片的标题改为“好书交换会”。"),
        rule("SLIDE_COUNT",SLIDE,"","3","在末尾新建一张幻灯片，使总页数为 3 张。"),
        rule("SLIDE_TEXT",SLIDE,"3",CAPTIONS.get(2),"在第 3 张幻灯片上输入“欢迎报名”。"),
        rule("SLIDE_TRANSITION",SLIDE,"1","fade","将第 1 张幻灯片的切换效果设置为淡出（淡化，Fade）。")
    );
    private static Rule rule(String type,String path,String param,String expected,String label) {
        return new Rule(type,path,param,expected,label,5);
    }

    // Build the starter archive only when requested. The answer key is not packaged.
    static final class Materials { static final byte[] DATA = build(); }
    private static byte[] build() {
        try {
            Map<String,byte[]> files = new LinkedHashMap<>();
            files.put("素材/书单.txt",BOOKS);
            files.put("素材/海报说明.txt",POSTER);
            files.put("素材/临时.txt",utf8("旧版活动安排，已作废。"));
            files.put(WORD,word());
            files.put(SHEET,sheet());
            files.put(SLIDE,slides());
            return zip(files);
        } catch (IOException e) { throw new UncheckedIOException(e); }
    }

    private static byte[] utf8(String s) { return s.getBytes(StandardCharsets.UTF_8); }
    private static byte[] zip(Map<String,byte[]> files) throws IOException {
        var bytes = new ByteArrayOutputStream();
        try (var zip = new ZipOutputStream(bytes,StandardCharsets.UTF_8)) {
            for (var file:files.entrySet()) {
                zip.putNextEntry(new ZipEntry(file.getKey()));
                zip.write(file.getValue());
                zip.closeEntry();
            }
        }
        return bytes.toByteArray();
    }

    private static byte[] word() throws IOException {
        var bytes = new ByteArrayOutputStream();
        try (var doc = new XWPFDocument()) {
            List<String> lines = List.of("活动通知", "活动地点：待定",
                    "各位同学：",
                    "本周五下午三点，图书馆将举办读书分享会。欢迎带上一本喜欢的书，向大家介绍一段让你印象深刻的文字，并和同学交换书签。",
                    "请参加活动的同学提前十分钟到场，在入口处领取阅读卡。","校图书馆");
            for (int i=0;i<lines.size();i++) {
                XWPFParagraph p = doc.createParagraph();
                p.setAlignment(i==5 ? ParagraphAlignment.RIGHT : ParagraphAlignment.LEFT);
                if (i==3 || i==4) p.setIndentationFirstLine(480);
                p.setSpacingAfter(i==0 ? 360 : 180);
                p.setSpacingBetween(1.5);
                XWPFRun run=p.createRun();
                run.setFontFamily("宋体");
                run.setFontSize(12);
                if (i==0) run.setBold(false);
                run.setText(lines.get(i));
            }
            doc.write(bytes);
        }
        return bytes.toByteArray();
    }
    private static byte[] sheet() throws IOException {
        var bytes = new ByteArrayOutputStream();
        try (var workbook = new XSSFWorkbook()) {
            Sheet s = workbook.createSheet("借阅统计");
            s.setColumnWidth(0,22*256);
            s.setColumnWidth(1,19*256);
            String[] labels = {"图书类别","文学","科普","历史","合计","平均"};
            for(int i=0;i<labels.length;i++) {
                Row row=s.createRow(i);
                row.setHeightInPoints(i==0 ? 30 : 24);
                Cell a=row.createCell(0), b=row.createCell(1);
                a.setCellValue(labels[i]);
                switch(i) {
                    case 0 -> b.setCellValue("借阅量（册）");
                    case 1 -> b.setCellValue(48);
                    case 3 -> b.setCellValue(24);
                }
                for (Cell c:List.of(a,b)) {
                    CellStyle style = workbook.createCellStyle();
                    style.setVerticalAlignment(VerticalAlignment.CENTER);
                    style.setBorderBottom(BorderStyle.THIN);
                    style.setBottomBorderColor(IndexedColors.GREY_25_PERCENT.getIndex());
                    if (i==0) {
                        style.setFillForegroundColor(IndexedColors.DARK_TEAL.getIndex());
                        Font font=workbook.createFont();
                        font.setColor(IndexedColors.WHITE.getIndex());
                        font.setBold(false);
                        style.setFont(font);
                    } else if (c==b && (i==2 || i>=4)) {
                        style.setFillForegroundColor(IndexedColors.LIGHT_YELLOW.getIndex());
                    } else {
                        style.setFillForegroundColor(IndexedColors.WHITE.getIndex());
                    }
                    style.setFillPattern(FillPatternType.SOLID_FOREGROUND);
                    c.setCellStyle(style);
                }
            }
            workbook.write(bytes);
        }
        return bytes.toByteArray();
    }
    private static byte[] slides() throws IOException {
        var bytes = new ByteArrayOutputStream();
        try (var deck = new XMLSlideShow()) {
            deck.setPageSize(new java.awt.Dimension(960,540));
            String[] subs = {"把你最想推荐的一本书，带到图书馆来。","每人带一本旧书，换一段新故事。"};
            for(int i=0;i<subs.length;i++) {
                XSLFSlide slide = deck.createSlide();
                slide.getBackground().setFillColor(new Color(0x112F3E));
                XSLFAutoShape bar=slide.createAutoShape();
                bar.setShapeType(ShapeType.RECT);
                bar.setAnchor(new Rectangle2D.Double(72,147,86,7));
                bar.setFillColor(new Color(0x72DFC3));
                bar.setLineColor(null);
                box(slide,"校图书馆     /     春季活动",66,61,16,0x72DFC3);
                box(slide,"请编辑标题",66,188,48,0xFFFFFF);
                box(slide,subs[i],66,303,23,0xD3E6E4);
                box(slide,"0"+(i+1),66,451,18,0x72DFC3);
            }
            deck.write(bytes);
        }
        return bytes.toByteArray();
    }
    private static void box(XSLFSlide s,String text,double x,double y,double size,int color) {
        XSLFTextBox box = s.createTextBox();
        box.setAnchor(new Rectangle2D.Double(x,y,810,size*1.55+12));
        XSLFTextRun r = box.setText(text);
        r.setFontFamily("微软雅黑",FontGroup.EAST_ASIAN);
        r.setFontSize(size);
        r.setFontColor(new Color(color));
        r.setBold(size>=40);
    }
}
