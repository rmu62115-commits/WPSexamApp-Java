package cn.campus.exam;

import com.fasterxml.jackson.databind.*;
import org.apache.poi.ss.usermodel.*;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;
import java.io.*;
import java.util.*;
import java.util.zip.*;
import static cn.campus.exam.Failure.*;
import static cn.campus.exam.Grader.*;

@Service
final class BankFiles {
    private final ObjectMapper json;
    private final ExamService exams;
    private final Store store;
    BankFiles(ObjectMapper json,ExamService exams,Store store){
        this.json=json;this.exams=exams;this.store=store;
    }
    record Preview(Models.Bank bank,String note) {}
    static byte[] zip(Map<String,byte[]> entries) throws IOException {
        var bytes=new ByteArrayOutputStream();
        try(var out=new ZipOutputStream(bytes)){
            for(var e:entries.entrySet()){
                out.putNextEntry(new ZipEntry(e.getKey()));out.write(e.getValue());out.closeEntry();
            }
        }
        return bytes.toByteArray();
    }
    byte[] export(long id) throws IOException {
        var bank=found(store.bank(id));
        byte[] materials=found(store.materials(id)).materials;
        var files=new LinkedHashMap<String,byte[]>();
        files.put("bank.json",json.writeValueAsBytes(Map.of("name",bank.name,"rules",exams.rules(bank.rulesJson))));
        if(materials!=null)files.put("materials.zip",materials);
        return zip(files);
    }
    Preview read(MultipartFile file,boolean save,String override) throws IOException {
        String filename=Objects.toString(file.getOriginalFilename(),"").replace('\\','/');
        filename=filename.substring(filename.lastIndexOf('/')+1);
        check(!file.isEmpty()&&file.getSize()<=20*1024*1024,"题库文件为空或超过 20 MiB");
        String extension=filename.substring(filename.lastIndexOf('.')+1).toLowerCase(Locale.ROOT);
        String name=filename.replaceFirst("\\.[^.]*$",""), note="";
        List<Rule> rules;byte[] materials=null;
        try {
            byte[] bytes=file.getBytes();
            switch(extension){
                case "xlsx" -> rules=ExcelQuestions.read(bytes);
                case "json" -> {
                    check(bytes.length<=1024*1024,"题库清单最大 1 MiB");
                    JsonNode spec=json.readTree(bytes);
                    name=spec.path("name").asText(name);
                    rules=exams.rules((spec.isArray()?spec:spec.required("rules")).toString());
                }
                case "zip","wpexam" -> {
                    var files=GradingArchive.read(bytes,false).files;
                    var specs=files.keySet().stream().filter(k->k.matches("(?i)(.*/)?(bank|exam)\\.json")).toList();
                    check(specs.size()==1,"需要一个 bank.json 或 exam.json。旧版请在教师端生成 .wpexam 考试包，不能上传软件安装包。");
                    String key=specs.get(0);
                    check(files.get(key).length<=1024*1024,"题库清单最大 1 MiB");
                    var spec=json.readTree(files.get(key));
                    if(spec.has("rules")){
                        name=spec.path("name").asText(name);
                        rules=exams.rules(spec.get("rules").toString());
                        materials=files.get(key.substring(0,key.lastIndexOf('/')+1)+"materials.zip");
                    }else{
                        var legacy=LegacyBank.convert(spec,files);
                        name=legacy.name(); rules=legacy.rules(); materials=legacy.materials();
                        note="已按旧版原题与标准答案的可识别差异生成考点，分值按原题分配。请核对题意与得分点，旧版自定义评分逻辑不会执行。只向学生下发原题文件。";
                    }
                }
                default -> throw new Failure(400,"请选择 .xlsx、.json、.zip 或 .wpexam 题库文件");
            }
            if(override!=null&&!override.isBlank()) name=override;
            return new Preview(save?exams.addBank(name,rules,materials):exams.validateBank(name,rules,materials),note);
        }catch(Failure e){throw e;}
        catch(GradingChecks.Rejected e){throw new Failure(400,e.getMessage());}
        catch(Exception e){throw new Failure(400,"题库文件读取失败，请核对表头、题库清单、原题和标准答案文件格式");}
    }
}

final class ExcelQuestions {
    private ExcelQuestions(){}
    static final String[] HEADER={"题型","题干","选项A","选项B","选项C","选项D","选项E","选项F","选项G","选项H","正确答案","分值","解析"};
    static byte[] template() throws IOException {
        try(var wb=new XSSFWorkbook();var bytes=new ByteArrayOutputStream()){
            var s=wb.createSheet("选择题");
            var head=wb.createCellStyle();var font=wb.createFont();font.setBold(true);font.setColor(IndexedColors.WHITE.getIndex());
            head.setFont(font);head.setFillForegroundColor(IndexedColors.DARK_TEAL.getIndex());head.setFillPattern(FillPatternType.SOLID_FOREGROUND);
            var first=s.createRow(0);first.setHeightInPoints(25);
            for(int i=0;i<HEADER.length;i++){
                var c=first.createCell(i);c.setCellValue(HEADER[i]);c.setCellStyle(head);
                s.setColumnWidth(i,(i==1||i==12?52:i==0||i>9?14:22)*256);
            }
            String[][] questions={
              {"单选题","下列哪个扩展名表示电子表格？","docx","xlsx","pptx","txt","","","","","B","5","xlsx 是工作簿格式。"},
              {"多选题","哪些函数能用于数值统计？","SUM","AVERAGE","MAX","LEFT","","","","","ABC","5","LEFT 用于从左侧提取文本。"}};
            for(int i=0;i<questions.length;i++){
                var row=s.createRow(i+1);
                for(int j=0;j<HEADER.length;j++)row.createCell(j).setCellValue(questions[i][j]);
            }
            s.createFreezePane(2,1);
            wb.write(bytes);return bytes.toByteArray();
        }
    }
    static String cell(Row row,int col){
        var c=row.getCell(col);
        check(c==null||c.getCellType()!=CellType.FORMULA,"第 "+(row.getRowNum()+1)+" 行含公式，请将题干或选项设置为文本");
        return new DataFormatter(Locale.ROOT).formatCellValue(c).strip();
    }
    static List<Rule> read(byte[] bytes) throws IOException {
        GradingArchive.read(bytes,true);
        try(var wb=new XSSFWorkbook(new ByteArrayInputStream(bytes))){
            Sheet sheet=wb.getSheetAt(0);
            var head=foundHeader(sheet);
            Map<String,Integer> cols=new HashMap<>();
            for(var c:head){
                var key=cell(head,c.getColumnIndex()).replace(" ","").replace("选项","").toUpperCase(Locale.ROOT);
                if(key.equals("答案"))key="正确答案";
                if(key.equals("题目"))key="题干";
                cols.put(key,c.getColumnIndex());
            }
            check(cols.keySet().containsAll(List.of("题干","A","B","正确答案")),"缺少题干、选项 A、选项 B 或正确答案，请下载模板填写");
            var rules=new ArrayList<Rule>();
            for(Row row:sheet){
                if(row.getRowNum()==0)continue;
                var values=new HashMap<String,String>();
                cols.forEach((k,i)->values.put(k,cell(row,i)));
                if(values.values().stream().allMatch(String::isBlank))continue;
                String msg="第 "+(row.getRowNum()+1)+" 行";
                String answer=letters(values.get("正确答案"));
                String kind=values.getOrDefault("题型","");
                if(kind.isBlank())kind=answer.length()>1?"多选":"单选";
                check(Set.of("单选题","单选","多选题","多选").contains(kind),msg+"题型应为单选或多选");
                boolean multi=kind.startsWith("多");
                var choices=new ArrayList<String>();
                for(int i=0;i<8;i++){
                    String opt=values.getOrDefault(String.valueOf((char)('A'+i)),"");
                    if(!opt.isBlank()){
                        check(i==choices.size()&&!opt.matches("(?s).*[\\r\\n].*"),msg+"选项必须连续排列且不能换行");
                        choices.add(opt);
                    }
                }
                check(choices.size()>=2&&!answer.isBlank()&&(multi?answer.length()>1:answer.length()==1)
                    && answer.chars().allMatch(c->c>='A'&&c<'A'+choices.size()),msg+"正确答案或选项不符合题型");
                String pts=values.getOrDefault("分值","");
                check(pts.isBlank()||pts.matches("[1-9][0-9]{0,2}|1000"),msg+"分值应为 1 到 1000 之间的整数");
                rules.add(new Rule(multi?"CHOICE_MULTI":"CHOICE_SINGLE",multi?"多选题":"单选题",
                    String.join("\n",choices),answer,field(values.get("题干"),msg+"题干",500),
                    pts.isBlank()?5:Integer.parseInt(pts),values.getOrDefault("解析","")));
                check(rules.size()<=100,"每份题库最多 100 题");
            }
            return rules;
        }
    }
    private static Row foundHeader(Sheet s){
        check(s.getRow(0)!=null,"请在第一行填写表头"); return s.getRow(0);
    }
}
