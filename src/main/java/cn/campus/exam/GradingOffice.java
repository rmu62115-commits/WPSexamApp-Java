package cn.campus.exam;

import java.io.*;
import java.util.*;
import java.util.regex.Pattern;
import org.apache.poi.hslf.usermodel.HSLFSlideShow;
import org.apache.poi.hssf.usermodel.HSSFWorkbook;
import org.apache.poi.hwpf.HWPFDocument;
import org.apache.poi.poifs.filesystem.FileMagic;
import org.apache.poi.sl.usermodel.PictureShape;
import org.apache.poi.sl.usermodel.SlideShow;
import org.apache.poi.sl.usermodel.TextRun;
import org.apache.poi.sl.usermodel.TextShape;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.xslf.usermodel.*;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.apache.poi.xwpf.usermodel.*;
import org.w3c.dom.Node;
import cn.campus.exam.Grader.Rule;
import static cn.campus.exam.GradingChecks.*;

/** OOXML and compatible classic OLE documents. No Office automation, macros or formula execution. */
final class GradingOffice implements Closeable {
    private final Closeable document;
    private GradingOffice(Closeable document) { this.document=document; }

    static GradingOffice open(Rule r, byte[] bytes, GradingArchive.Budget budget) throws IOException {
        require(bytes.length>0, "文件内容为空");
        String kind=r.type().split("_",2)[0];
        FileMagic magic=FileMagic.valueOf(bytes);
        boolean xml=magic==FileMagic.OOXML;
        require(xml || magic==FileMagic.OLE2, "未识别的文件格式，请在 WPS 中另存为 DOCX、XLSX 或 PPTX");
        if (xml) {
            // Bound the complete package before giving it to POI. Limit zip recursion to one level.
            var parts = GradingArchive.nested(bytes,true,budget);
            String main = switch (kind) {
                case "WORD" -> "word/document.xml";
                case "SHEET" -> "xl/workbook.xml";
                case "SLIDE" -> "ppt/presentation.xml";
                default -> throw new Rejected("未知的文档类型");
            };
            require(parts.files.containsKey("[Content_Types].xml") && parts.files.containsKey(main),
                    "文档类型与题型不符或缺少主文档");
        } else {
            budget.reserve();
            budget.use(bytes.length);
        }
        var in = new ByteArrayInputStream(bytes);
        Closeable doc = switch (kind) {
            case "WORD" -> xml ? new XWPFDocument(in) : new HWPFDocument(in);
            case "SHEET" -> xml ? new XSSFWorkbook(in) : new HSSFWorkbook(in);
            case "SLIDE" -> xml ? new XMLSlideShow(in) : new HSLFSlideShow(in);
            default -> throw new Rejected("不支持的文档类型");
        };
        return new GradingOffice(doc);
    }
    @Override public void close() throws IOException { document.close(); }

    void check(Rule r) {
        if (document instanceof XWPFDocument doc) word(doc,r);
        else if (document instanceof HWPFDocument doc) classic(doc,r);
        else if (document instanceof Workbook book) GradingSheet.check(book,r);
        else if (document instanceof SlideShow<?,?> deck) slide(deck,r);
        else throw new Rejected("不支持此文档");
    }

    private static void word(XWPFDocument doc, Rule r) {
        var paragraphs=doc.getParagraphs();
        switch (r.type()) {
            case "WORD_CONTAINS" -> require(wordTexts(doc).stream().anyMatch(text -> !r.expected().isBlank()
                    && text.contains(r.expected())), "正文未找到「"+shortText(r.expected())+"」");
            case "WORD_NOT_CONTAINS" -> {
                var texts=wordTexts(doc);
                require(texts.stream().anyMatch(text->!text.isBlank()),"正文为空");
                require(texts.stream().noneMatch(text->text.contains(r.expected())),
                        "正文仍有「"+shortText(r.expected())+"」");
            }
            case "WORD_IMAGE" -> images(doc.getAllPictures().size(),r);
            case "WORD_HEADER" -> require(doc.getHeaderList().stream().anyMatch(h->h.getText().contains(r.expected())),
                    "页眉未找到指定文字");
            case "WORD_FOOTER" -> require(doc.getFooterList().stream().anyMatch(h->h.getText().contains(r.expected())),
                    "页脚未找到指定文字");
            case "WORD_PAGE" -> {
                var headers = new ArrayList<XWPFHeaderFooter>(doc.getHeaderList());
                headers.addAll(doc.getFooterList());
                flag(r,headers.stream().flatMap(h->h.getParagraphs().stream()).anyMatch(
                        p->field(p.getCTP().getDomNode(),"PAGE")));
            }
            case "WORD_TOC" -> flag(r,field(doc.getDocument().getDomNode(),"TOC"));
            default -> {
                XWPFParagraph p=paragraphs.get(index(r,paragraphs.size(),"段"));
                require(!p.getText().isBlank(),"指定段落为空");
                switch (r.type()) {
                    case "WORD_TEXT" -> match(r,p.getText());
                    case "WORD_ALIGN" -> token(r,p.getAlignment().name());
                    case "WORD_INDENT" -> number(r,firstLineIndent(p));
                    case "WORD_LINE" -> {
                        require(p.getSpacingLineRule()==LineSpacingRule.AUTO,"行距没有设置为倍数");
                        number(r,p.getSpacingBetween());
                    }
                    case "WORD_STYLE" -> {
                        String id=p.getStyleID();
                        if (id==null || !id.equals(r.expected())) {
                            XWPFStyle style=id!=null && doc.getStyles()!=null ? doc.getStyles().getStyle(id) : null;
                            match(r,style==null ? "" : style.getName());
                        }
                    }
                    default -> {
                        boolean checked=false;
                        for (XWPFRun run:p.getRuns()) {
                            if (run.text().isBlank()) continue;
                            checked=true;
                            switch (r.type()) {
                                case "WORD_BOLD" -> flag(r,run.isBold());
                                case "WORD_SIZE" -> number(r,run.getFontSizeAsDouble());
                                case "WORD_COLOR" -> token(r,run.getColor());
                                case "WORD_FONT" -> {
                                    String east=run.getFontFamily(XWPFRun.FontCharRange.eastAsia);
                                    boolean chinese=run.text().codePoints().anyMatch(c->Character.UnicodeScript.of(c)==Character.UnicodeScript.HAN);
                                    token(r,chinese && east!=null ? east : run.getFontFamily());
                                }
                                default -> throw new Rejected("不支持该文字规则");
                            }
                        }
                        require(checked,"段落没有可检查的文字");
                    }
                }
            }
        }
    }
    private static List<String> wordTexts(XWPFDocument doc) {
        var texts=new ArrayList<String>();
        for(var p:doc.getParagraphs()) texts.add(p.getText());
        for(var t:doc.getTables()) collectTableTexts(t,texts);
        return texts;
    }
    private static void collectTableTexts(XWPFTable table,List<String> texts) {
        for(var row:table.getRows()) for(var cell:row.getTableCells()) {
            for(var p:cell.getParagraphs()) texts.add(p.getText());
            for(var nested:cell.getTables()) collectTableTexts(nested,texts);
        }
    }
    private static Double firstLineIndent(XWPFParagraph p) {
        int twips=p.getIndentationFirstLine();
        if(twips>=0) return twips/20.0;
        var pPr=p.getCTP().getPPr();
        var ind=pPr==null ? null : pPr.getInd();
        var chars=ind==null ? null : ind.getFirstLineChars();
        if(chars!=null && chars.signum()>0) {
            Double size=null;
            for(var run:p.getRuns()) {
                if(!run.text().isBlank() && run.getFontSizeAsDouble()!=null) { size=run.getFontSizeAsDouble(); break; }
            }
            if(size!=null) return Math.round(chars.doubleValue()*size)/100.0;
        }
        return twips/20.0;
    }
    private static void images(int count,Rule r) {
        int n=r.expected().isBlank()?1:Integer.parseInt(r.expected());
        require(n>0 && count>=n,"至少需要 "+n+" 张嵌入图片，实际为 "+count+" 张");
    }

    // Read actual field instructions only. A typed word "PAGE" or "TOC" is not a field.
    private static boolean field(Node root,String name) {
        Pattern p=Pattern.compile("(?i)^\\s*"+name+"(?:\\s|$)");
        Deque<Node> nodes=new ArrayDeque<>();
        nodes.add(root);
        while(!nodes.isEmpty()) {
            Node n=nodes.removeLast();
            if ("instrText".equals(n.getLocalName()) && n.getFirstChild()!=null
                    && p.matcher(n.getFirstChild().getNodeValue()).find()) return true;
            if ("fldSimple".equals(n.getLocalName()) && n.getAttributes()!=null) {
                var instruction=n.getAttributes().getNamedItemNS(n.getNamespaceURI(),"instr");
                if (instruction!=null && p.matcher(instruction.getNodeValue()).find()) return true;
            }
            for (Node c=n.getFirstChild();c!=null;c=c.getNextSibling())
                if(c.getNodeType()==Node.ELEMENT_NODE) nodes.add(c);
        }
        return false;
    }

    private static void classic(HWPFDocument doc,Rule r) {
        var body=doc.getRange();
        switch (r.type()) {
            case "WORD_CONTAINS" -> contains(r,body.text());
            case "WORD_NOT_CONTAINS" -> require(!body.text().isBlank()&&!body.text().contains(r.expected()),
                    "正文为空或仍有需要替换的文字");
            case "WORD_IMAGE" -> images(doc.getPicturesTable().getAllPictures().size(),r);
            default -> {
                var p=body.getParagraph(index(r,body.numParagraphs(),"段"));
                require(!p.text().isBlank(),"指定段落为空");
                switch (r.type()) {
                    case "WORD_TEXT" -> match(r,p.text().replaceFirst("\\r$",""));
                    case "WORD_ALIGN" -> token(r,switch (p.getJustification()) {
                        case 0 -> "LEFT"; case 1 -> "CENTER"; case 2 -> "RIGHT"; case 3 -> "BOTH"; default -> "其他";
                    });
                    case "WORD_INDENT" -> number(r,p.getFirstLineIndent()/20.0);
                    default -> {
                        boolean checked=false;
                        for(int i=0;i<p.numCharacterRuns();i++) {
                            var run=p.getCharacterRun(i);
                            if (run.text().isBlank()) continue;
                            checked=true;
                            switch (r.type()) {
                                case "WORD_BOLD" -> flag(r,run.isBold());
                                case "WORD_SIZE" -> number(r,run.getFontSizeAsDouble());
                                case "WORD_FONT" -> token(r,run.getFontName());
                                default -> throw new Rejected("该项仅支持 DOCX 结构");
                            }
                        }
                        require(checked,"段落没有可检查的文字");
                    }
                }
            }
        }
    }

    private static void slide(SlideShow<?,?> deck,Rule r) {
        var slides=deck.getSlides();
        if (r.type().equals("SLIDE_COUNT")) { number(r,slides.size()); return; }
        var s=slides.get(index(r,slides.size(),"张幻灯片"));
        List<TextRun> runs = new ArrayList<>();
        List<String> lines=new ArrayList<>();
        boolean image=false;
        for (Object shape:s.getShapes()) {
            if (shape instanceof TextShape<?,?> t) {
                lines.add(t.getText());
                for(var p:t.getTextParagraphs()) for(TextRun run:p.getTextRuns())
                    if (!run.getRawText().isBlank()) runs.add(run);
            }
            if (shape instanceof PictureShape<?,?> pic && pic.getPictureData()!=null) image=true;
        }
        switch (r.type()) {
            case "SLIDE_TEXT" -> contains(r,String.join("\n",lines));
            case "SLIDE_BOLD" -> flag(r,runs.stream().anyMatch(TextRun::isBold));
            case "SLIDE_IMAGE" -> flag(r,image);
            case "SLIDE_SIZE" -> require(runs.stream().anyMatch(run ->
                    run.getFontSize()!=null && run.getFontSize().equals(Double.valueOf(r.expected()))),
                    "未找到要求字号的文字");
            default -> {
                if (!(s instanceof XSLFSlide x)) throw new Rejected("该项仅支持 PPTX 结构");
                var xml=x.getXmlObject().getDomNode();
                switch (r.type()) {
                    case "SLIDE_LAYOUT" -> token(r,x.getSlideLayout().getName());
                    case "SLIDE_MASTER" -> require(x.getSlideMaster().getShapes().stream()
                            .anyMatch(shape->shape instanceof XSLFTextShape t && t.getText().contains(r.expected())),
                            "对应母版没有指定文字");
                    case "SLIDE_AUDIO" -> flag(r,
                            has(xml,Set.of("audio","audioFile","snd","media"))
                            && x.getRelations().stream().anyMatch(part->part.getPackagePart().getContentType().startsWith("audio/")));
                    case "SLIDE_ANIMATION" -> flag(r,has(xml,Set.of("anim","animEffect","animMotion","animRot","animScale","animClr")));
                    case "SLIDE_TRANSITION" -> {
                        Node t=find(xml,Set.of("transition"));
                        Node effect=t==null ? null:t.getFirstChild();
                        while (effect!=null && (effect.getNodeType()!=Node.ELEMENT_NODE
                                || Set.of("sndAc","extLst").contains(effect.getLocalName()))) effect=effect.getNextSibling();
                        if (r.expected().isBlank() || r.expected().equalsIgnoreCase("true") || r.expected().equalsIgnoreCase("false"))
                            flag(r,effect!=null);
                        else token(r,effect==null ? "未设置切换" : effect.getLocalName());
                    }
                    default -> throw new Rejected("不支持该演示规则");
                }
            }
        }
    }
    static boolean has(Node root,Set<String> names) { return find(root,names)!=null; }
    private static Node find(Node root,Set<String> names) {
        Deque<Node> nodes = new ArrayDeque<>();
        nodes.push(root);
        while (!nodes.isEmpty()) {
            Node n=nodes.pop();
            if (n.getLocalName()!=null && names.contains(n.getLocalName())) return n;
            for(Node c=n.getFirstChild();c!=null;c=c.getNextSibling())
                if (c.getNodeType()==Node.ELEMENT_NODE) nodes.push(c);
        }
        return null;
    }
}
