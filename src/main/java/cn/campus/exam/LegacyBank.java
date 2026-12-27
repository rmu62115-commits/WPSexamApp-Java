package cn.campus.exam;

import com.fasterxml.jackson.databind.JsonNode;
import java.util.*;
import java.io.*;
import org.apache.poi.xwpf.usermodel.*;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.apache.poi.xslf.usermodel.*;
import org.apache.poi.ss.usermodel.*;
import static cn.campus.exam.Failure.*;
import static cn.campus.exam.Grader.Rule;

/** Data-only conversion of the first TeacherApp's exam.json, Source and Standard documents. */
record LegacyBank(String name,List<Rule> rules,byte[] materials) {
    private static JsonNode property(JsonNode n,String key){
        return n.has(key)?n.get(key):n.path(Character.toLowerCase(key.charAt(0))+key.substring(1));
    }
    private static String value(JsonNode n,String key){
        return property(n,key).asText("").strip();
    }
    private static String locate(Map<String,byte[]> files,JsonNode q,int index,String role){
        String path=value(q,role+"File").replace('\\','/');
        if(!path.isBlank()){
            var matches=files.keySet().stream().filter(k->k.equalsIgnoreCase(path)||k.endsWith("/"+path)||path.endsWith("/"+k)).toList();
            if(matches.size()==1)return matches.get(0);
        }
        String id=value(q,"Id"), seq=String.valueOf(index);
        for(String num:List.of(id.isBlank()?seq:id,seq)){
            var found=files.keySet().stream().filter(k->{
                String[] p=k.split("/");
                return p.length>=2 && p[p.length-2].equalsIgnoreCase("Question_"+num)
                        && p[p.length-1].toLowerCase(Locale.ROOT).startsWith(role.toLowerCase(Locale.ROOT)+".");
            }).toList();
            if(found.size()==1)return found.get(0);
        }
        throw new Failure(400,"第 "+index+" 题找不到唯一的 "+role+" 文件，请核对考试包目录");
    }
    static LegacyBank convert(JsonNode root,Map<String,byte[]> files)throws IOException {
        var questions=property(root,"Questions");
        check(questions.isArray() && !questions.isEmpty() && questions.size()<=16,"旧版考试包需要 1 至 16 道文档题");
        var budget=new GradingArchive.Budget();
        List<Rule> all=new ArrayList<>();
        var assets=new LinkedHashMap<String,byte[]>();
        int n=0;
        for(var q:questions){
            n++;
            String source=locate(files,q,n,"Source"), key=locate(files,q,n,"Standard");
            String ext=source.substring(source.lastIndexOf('.')+1).toLowerCase(Locale.ROOT);
            check(Set.of("docx","xlsx","pptx").contains(ext) && key.toLowerCase(Locale.ROOT).endsWith("."+ext)
                && !key.equals(source),"第 "+n+" 题需要成对的 docx、xlsx 或 pptx 原题和标准答案");
            String target="第"+n+"题/Source."+ext;
            byte[] start=files.get(source), standard=files.get(key);
            GradingArchive.nested(start,true,budget);GradingArchive.nested(standard,true,budget);
            String title=value(q,"Title");
            if(title.isBlank())title=value(q,"Name");
            if(title.isBlank())title="第"+n+"题";
            List<Rule> diff=new ArrayList<>();
            try(var input=new ByteArrayInputStream(standard)){
                switch(ext){
                    case "docx" -> word(target,input,diff);
                    case "xlsx" -> sheet(target,input,diff);
                    case "pptx" -> slides(target,input,diff);
                }
            }
            check(!diff.isEmpty(),"第 "+n+" 题未找到可评分的标准内容");
            var old=Grader.grade(diff,BankFiles.zip(Map.of(target,start)));
            var good=Grader.grade(diff,BankFiles.zip(Map.of(target,standard)));
            var usable=new LinkedHashSet<Rule>();
            for(int i=0;i<diff.size();i++){
                if(good.get(i).earned()==1 && old.get(i).earned()==0){
                    Rule r=diff.get(i);
                    usable.add(new Rule(r.type(),target,r.param(),r.expected(),title+" · "+r.label(),1));
                }
            }
            int score=property(q,"Score").asInt(0);
            check(!usable.isEmpty(),"第 "+n+" 题没有可识别的评分差异，请检查原题和标准答案，或在题库中手动设置规则");
            check(score>=usable.size() && score<=1000,"第 "+n+" 题的分值需覆盖 "+usable.size()+" 个评分点，请调整分值或拆分题目");
            all.addAll(ExamService.scale(List.copyOf(usable),score));
            assets.put(target,start);
        }
        String name=value(root,"Name");
        if(name.isBlank())name=value(root,"Title");
        return new LegacyBank(name.isBlank()?"旧版导入题库":name,all,BankFiles.zip(assets));
    }
    private static void add(List<Rule> out,String kind,String path,String pos,Object expected,String label){
        if(expected==null||expected.toString().isBlank()||expected.toString().length()>300)return;
        check(out.size()<30000,"旧版文件过大，请拆分后导入");
        out.add(new Rule(kind,path,pos,expected.toString(),label,1));
    }
    private static void word(String path,InputStream in,List<Rule> out)throws IOException {
        try(var doc=new XWPFDocument(in)){
            int i=0;
            for(var p:doc.getParagraphs()){
                String n=""+(++i), title="第 "+n+" 段";
                if(p.getText().isBlank())continue;
                add(out,"WORD_TEXT",path,n,p.getText(),title+"改为“"+p.getText()+"”");
                if(p.getAlignment()!=null)add(out,"WORD_ALIGN",path,n,p.getAlignment().name(),title+"对齐方式为 "+p.getAlignment().name());
                for(var r:p.getRuns()){
                    if(r.text().isBlank())continue;
                    if(r.isBold())add(out,"WORD_BOLD",path,n,"true",title+"加粗");
                    add(out,"WORD_SIZE",path,n,r.getFontSizeAsDouble(),title+"设为 "+r.getFontSizeAsDouble()+" 磅");
                    String east=r.getFontFamily(XWPFRun.FontCharRange.eastAsia);
                    boolean chinese=r.text().codePoints().anyMatch(c->Character.UnicodeScript.of(c)==Character.UnicodeScript.HAN);
                    String font=chinese && east!=null ? east : r.getFontFamily();
                    add(out,"WORD_FONT",path,n,font,title+"字体设为 "+font);
                    add(out,"WORD_COLOR",path,n,r.getColor(),title+"字体颜色设为 "+r.getColor());
                    break;
                }
            }
        }
    }
    private static void sheet(String path,InputStream in,List<Rule> out)throws IOException {
        try(var wb=new XSSFWorkbook(in)){
            for(Sheet s:wb)for(Row row:s)for(Cell c:row){
                var addr=s.getSheetName()+"!"+c.getAddress().formatAsString();
                if(c.getCellType()==CellType.FORMULA)
                    add(out,"SHEET_FORMULA",path,addr,c.getCellFormula(),addr+" 按题目要求填写公式");
                else if(c.getCellType()!=CellType.BLANK){
                    String val=c.getCellType()==CellType.NUMERIC?Double.toString(c.getNumericCellValue()):c.toString();
                    add(out,"SHEET_VALUE",path,addr,val,addr+" 填入 "+val);
                }
                var style=c.getCellStyle();
                if(wb.getFontAt(style.getFontIndex()).getBold())add(out,"SHEET_BOLD",path,addr,"true",addr+" 加粗");
                if(style.getAlignment()!=HorizontalAlignment.GENERAL)
                    add(out,"SHEET_ALIGN",path,addr,style.getAlignment().name(),addr+" 对齐方式设为 "+style.getAlignment());
                if(style.getDataFormat()!=0)add(out,"SHEET_FORMAT",path,addr,style.getDataFormatString(),addr+" 数字格式设为 "+style.getDataFormatString());
            }
        }
    }
    private static void slides(String path,InputStream in,List<Rule> out)throws IOException {
        try(var deck=new XMLSlideShow(in)){
            add(out,"SLIDE_COUNT",path,"",deck.getSlides().size(),"调整为 "+deck.getSlides().size()+" 张幻灯片");
            int i=0;
            for(var s:deck.getSlides()){
                String n=""+(++i);
                for(var shape:s.getShapes()){
                    if(shape instanceof XSLFTextShape t)add(out,"SLIDE_TEXT",path,n,t.getText(),"第 "+n+" 页添加文字“"+t.getText()+"”");
                    if(shape instanceof XSLFPictureShape)add(out,"SLIDE_IMAGE",path,n,true,"第 "+n+" 页插入图片");
                }
            }
        }
    }
}
