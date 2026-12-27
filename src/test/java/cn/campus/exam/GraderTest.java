package cn.campus.exam;

import cn.campus.exam.Grader.Item;
import cn.campus.exam.Grader.Rule;
import org.apache.commons.compress.archivers.zip.ZipArchiveEntry;
import org.apache.commons.compress.archivers.zip.ZipArchiveOutputStream;
import org.apache.poi.hssf.usermodel.HSSFWorkbook;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.apache.poi.xwpf.usermodel.XWPFDocument;
import org.junit.jupiter.api.Test;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;

import static org.junit.jupiter.api.Assertions.*;

class GraderTest {
    private static byte[] solution() throws IOException {
        return Files.readAllBytes(Path.of("examples","读书节-满分样例.zip"));
    }
    private static Rule rule(String type,String path,String param,String expected) {
        return new Rule(type,path,param,expected,type,5);
    }
    private static int score(List<Item> result) {
        return result.stream().mapToInt(Item::earned).sum();
    }
    private static byte[] zip(Map<String,byte[]> entries) throws IOException {
        var buffer = new ByteArrayOutputStream();
        try (var out=new ZipArchiveOutputStream(buffer)) {
            for(var e:entries.entrySet()) {
                var part=new ZipArchiveEntry(e.getKey());
                part.setExternalAttributes(0x23);
                out.putArchiveEntry(part);
                out.write(e.getValue());
                out.closeArchiveEntry();
            }
        }
        return buffer.toByteArray();
    }

    @Test void fullMarksAndBlankMaterial() throws IOException {
        var rules=Grader.defaults();
        assertEquals(20,rules.size());
        for(var r:rules) assertTrue(Grader.types().containsKey(r.type()));
        var result=Grader.grade(rules,solution());
        assertEquals(100,score(result),()->result.stream().filter(i->i.earned()==0).toList().toString());
        assertEquals(0,score(Grader.grade(rules,Grader.materials())));
        assertEquals(0,score(Grader.grade(rules,null)));
        assertEquals(0,score(Grader.grade(rules,new byte[]{1,2,3})));
        assertEquals(0,score(Grader.grade(rules,new byte[0])));
        assertEquals(rules,result.stream().map(Item::rule).toList());
    }

    @Test void windowsFolderAndPartialCredit() throws IOException {
        var files = new LinkedHashMap<String,byte[]>();
        GradingArchive.read(solution(),false).files.forEach((path,bytes)->files.put("试卷/"+path,bytes));
        assertEquals(100,score(Grader.grade(Grader.defaults(),zip(files))));
        files.put("试卷/通知.docx",new byte[]{4});
        files.put("试卷/素材/临时.txt",new byte[]{4});
        var result=Grader.grade(Grader.defaults(),zip(files));
        assertEquals(70,score(result));
        assertTrue(result.stream().filter(i->i.earned()==0).noneMatch(i->i.reason().isBlank()));
    }

    @Test void rejectInvalidPathsAndRecogniseDosMetadata() throws IOException {
        var r=rule("FILE_ATTRIBUTE","作业.txt","readonly","true");
        assertEquals(0,score(Grader.grade(List.of(r),zip(Map.of("../作业.txt",new byte[5])))));
        var bytes = "节日".getBytes(StandardCharsets.UTF_8);
        var archive = zip(Map.of("作业.txt",bytes,"练习.zip",zip(Map.of("作业.txt",bytes))));
        assertEquals(15,score(Grader.grade(List.of(r,rule("FILE_ATTRIBUTE","作业.txt","hidden","true"),
                rule("FILE_UNZIP","作业.txt","练习.zip!作业.txt","")),archive)));
        assertEquals(0,score(Grader.grade(List.of(rule("FILE_ABSENT","应删除","","")),zip(Map.of()))));
    }

    @Test void wordMustCheckAllRuns() throws IOException {
        var out=new ByteArrayOutputStream();
        try(var w=new XWPFDocument()) {
            var p=w.createParagraph();
            var a=p.createRun();
            a.setText("第一段");
            a.setBold(true);
            p.createRun().setText("未加粗");
            w.write(out);
        }
        var result=Grader.grade(List.of(rule("WORD_BOLD","测试.wps","1","true"),
                        rule("WORD_TEXT","测试.wps","1","第一段未加粗")),
                zip(Map.of("测试.wps",out.toByteArray())));
        assertEquals(0,result.get(0).earned());
        assertEquals(5,result.get(1).earned());
    }

    @Test void formulaRequiresActualFormulaInBothSpreadsheetFormats() throws IOException {
        for (var book:List.of(new HSSFWorkbook(),new XSSFWorkbook())) {
            var out=new ByteArrayOutputStream();
            try(book) {
                var row=book.createSheet("数据").createRow(0);
                row.createCell(0).setCellValue(30);
                row.createCell(1).setCellFormula("SUM(A1:A2)");
                book.write(out);
            }
            var result=Grader.grade(List.of(rule("SHEET_FORMULA","测试.et","数据!A1","=SUM(A1:A2)"),
                            rule("SHEET_FORMULA","测试.et","数据!B1","=sum( A1:A2 )")),
                    zip(Map.of("测试.et",out.toByteArray())));
            assertEquals(0,result.get(0).earned());
            assertEquals(5,result.get(1).earned());
        }
        assertNotEquals(GradingSheet.formula("=\"a b\""),GradingSheet.formula("=\"ab\""));
    }

}
