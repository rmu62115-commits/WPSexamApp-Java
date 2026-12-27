package cn.campus.exam;

import org.apache.poi.ss.usermodel.*;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.apache.poi.xssf.streaming.SXSSFWorkbook;
import org.apache.poi.ss.util.CellRangeAddress;
import org.springframework.web.multipart.MultipartFile;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.io.*;
import java.util.*;
import java.nio.charset.StandardCharsets;
import static cn.campus.exam.Models.*;
import static cn.campus.exam.Failure.*;

final class Spreadsheets {
    private Spreadsheets(){}
    private static String clean(String value){return value.replace("\uFEFF","").strip();}
    private static void student(List<Account> result,String[] line){
        if(Arrays.stream(line).allMatch(String::isBlank))return;
        if(result.isEmpty()&&clean(line[0]).equals("学号"))return;
        check(line.length>=3,"名单需要学号、姓名、班级三列");
        result.add(new Account(clean(line[0]),clean(line[1]),clean(line[2]),"STUDENT",null));
        check(result.size()<=1000,"每次最多导入 1000 人");
    }
    static List<Account> roster(MultipartFile file){
        check(file.getSize()<=4*1024*1024,"名单最大为 4 MiB");
        List<Account> result=new ArrayList<>();
        try{
            String name=Objects.toString(file.getOriginalFilename(),"").toLowerCase(Locale.ROOT);
            if(name.endsWith(".xlsx")){
                byte[] bytes=file.getBytes();
                GradingArchive.read(bytes,true);
                try(var wb=new XSSFWorkbook(new ByteArrayInputStream(bytes))){
                    Sheet sheet=wb.getSheetAt(0);
                    var fmt=new DataFormatter(Locale.ROOT);
                    for(var r:sheet){
                        var values=new String[3];
                        for(int i=0;i<3;i++){
                            var c=r.getCell(i);
                            check(c==null||c.getCellType()!=CellType.FORMULA,"名单中不能包含公式");
                            values[i]=c!=null&&c.getCellType()==CellType.NUMERIC?
                                java.math.BigDecimal.valueOf(c.getNumericCellValue()).stripTrailingZeros().toPlainString():fmt.formatCellValue(c);
                        }
                        student(result,values);
                    }
                }
            }else{
                check(name.endsWith(".csv"),"名单仅支持 .xlsx 和 UTF-8 CSV");
                try(var reader=new BufferedReader(new InputStreamReader(file.getInputStream(),StandardCharsets.UTF_8))){
                    String line;
                    while((line=reader.readLine())!=null){
                        check(!line.contains("\uFFFD"),"CSV 请使用 UTF-8 编码");
                        String[] parts=line.split("[,，\\t]",-1);
                        for(int i=0;i<parts.length;i++)parts[i]=clean(parts[i]).replaceAll("^\"|\"$","");
                        student(result,parts);
                    }
                }
            }
        }catch(Failure e){throw e;}catch(GradingChecks.Rejected e){throw new Failure(400,e.getMessage());}catch(Exception e){throw new Failure(400,"无法读取名单，请检查文件格式");}
        return result;
    }
    private static String time(Long ms){
        return ms==null?"":Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault()).format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss"));
    }
    private static void line(Sheet sheet,Object...values){
        var row=sheet.createRow(sheet.getPhysicalNumberOfRows());
        row.setHeightInPoints(22);
        for(int i=0;i<values.length;i++){
            var cell=row.createCell(i);Object v=values[i];
            if(v instanceof Number n)cell.setCellValue(n.doubleValue());
            else cell.setCellValue(Objects.toString(v,""));
        }
    }
    private static Sheet tab(Workbook wb,String title,int[] widths,String...cols){
        var sheet=wb.createSheet(title);
        var style=wb.createCellStyle();
        var font=wb.createFont();font.setBold(true);font.setColor(IndexedColors.WHITE.getIndex());
        style.setFont(font);style.setFillForegroundColor(IndexedColors.DARK_TEAL.getIndex());
        style.setFillPattern(FillPatternType.SOLID_FOREGROUND);style.setVerticalAlignment(VerticalAlignment.CENTER);
        line(sheet,(Object[])cols);
        for(int i=0;i<cols.length;i++){
            sheet.setColumnWidth(i,widths[i]*256);
            sheet.getRow(0).getCell(i).setCellStyle(style);
        }
        sheet.createFreezePane(2,1);
        return sheet;
    }
    static byte[] report(Monitor monitor,ExamService service) throws IOException {
        try(var wb=new SXSSFWorkbook(80);var output=new ByteArrayOutputStream()){
            var main=tab(wb,"班级成绩",new int[]{20,15,20,32,17,10,10,10,12,12,12,12,12,24,24,16,14,13,17,24},
                    "学号","姓名","班级","考试","状态","排名","得分","满分","文件操作","文字","表格","演示","是否及格","开考时间","答卷接收时间","交卷方式","超时收卷","选择题","下发方式","考试接收时间");
            var details=tab(wb,"扣分明细",new int[]{20,15,20,12,26,35,60,10,10,10,60},
                    "学号","姓名","班级","题号","考点","文件路径","题目要求","应得","实得","扣分","错误原因");
            var stats=tab(wb,"薄弱考点",new int[]{28,66,16},"类型","题目要求","错误人数");
            var exam=monitor.exam();
            for(var r:monitor.rows()){
                var u=r.user();var a=r.attempt();var p=r.parts();boolean done=a!=null&&a.score!=null;
                String state=a==null?(u.seenAt==null?"待接收":"已接收未开考"):done?"已提交":a.status.equals("ACTIVE")?"考试中":"超时未交";
                line(main,u.username,u.name,u.clazz,exam.title,state,r.rank(),done?a.score:null,exam.total,
                    done?p.get("FILE"):null,done?p.get("WORD"):null,done?p.get("SHEET"):null,done?p.get("SLIDE"):null,
                    done?(a.score*100>=60*exam.total?"及格":"未及格"):"",
                    a==null?"":time(a.startedAt),done?time(a.submittedAt):"",done?(a.auto?"自动":"手动"):"",done?(r.late()?"是":"否"):"",done?p.get("CHOICE"):null,
                    "DIRECT".equals(exam.mode)?"点对点":"全班广播",u.seenAt==null?"":time(u.seenAt));
                if(!done)continue;
                int i=0;
                for(var item:service.items(a)){
                    i++;
                    var rule=item.rule();
                    if(item.earned()<rule.points())line(details,u.username,u.name,u.clazz,i,rule.type(),rule.path(),rule.label(),
                        rule.points(),item.earned(),rule.points()-item.earned(),item.reason());
                }
            }
            for(var miss:monitor.errors())line(stats,miss.type(),miss.label(),miss.count());
            main.setAutoFilter(new CellRangeAddress(0,main.getLastRowNum(),0,19));
            details.setAutoFilter(new CellRangeAddress(0,details.getLastRowNum(),0,10));
            stats.setAutoFilter(new CellRangeAddress(0,stats.getLastRowNum(),0,2));
            wb.write(output);return output.toByteArray();
        }
    }
}
