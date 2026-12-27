package cn.campus.exam;

import org.springframework.beans.factory.SmartInitializingSingleton;
import org.springframework.boot.sql.init.dependency.DependsOnDatabaseInitialization;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import java.util.*;
import static cn.campus.exam.Models.*;

// Finish the seed transaction before the embedded server starts accepting logins.
@Component
@DependsOnDatabaseInitialization
class Bootstrap implements SmartInitializingSingleton {
    private final Store store;
    private final ExamService exams;
    private final Accounts accounts;
    private final Environment env;
    Bootstrap(Store store,ExamService exams,Accounts accounts,Environment env){
        this.store=store;this.exams=exams;this.accounts=accounts;this.env=env;
    }
    @Override @Transactional
    public void afterSingletonsInstantiated(){
        boolean demo=env.getProperty("exam.demo",Boolean.class,true);
        if(store.userCount()!=0)return;
        initialize(demo);
        if(demo){
            var quiz=List.of(
                new Grader.Rule("CHOICE_SINGLE","单选题","Ctrl + S\nCtrl + C\nCtrl + V\nCtrl + X","A","在 WPS 文字中，保存当前文档的快捷键是哪一个？",20,"Ctrl + S 保存文档。"),
                new Grader.Rule("CHOICE_SINGLE","单选题","=COUNT(B2:B4)\n=SUM(B2:B4)\n=MAX(B2:B4)\n=AVERAGE(B2:B4)","B","要在表格中计算 B2 到 B4 的总和，应使用哪个公式？",20,"SUM 求和，AVERAGE 求平均值。"),
                new Grader.Rule("CHOICE_MULTI","多选题","修改字体\n设置段落对齐\n设置幻灯片切换\n调整行距","ABD","下列哪些属于 WPS 文字中的常用排版操作？",20,"幻灯片切换属于演示功能。"),
                new Grader.Rule("CHOICE_SINGLE","单选题","剪切\n重命名\n复制\n删除","C","要在另一个文件夹保留一份相同文件，同时保留原件，应该用哪种操作？",20,"复制后粘贴可以保留原件。"),
                new Grader.Rule("CHOICE_MULTI","多选题","插入图片\n应用版式\n设置切换效果\n清空回收站","ABC","在 WPS 演示中，哪些操作可以用于制作幻灯片？",20,"清空回收站属于系统文件管理操作。"));
            exams.addBank("办公基础 · 选择题",quiz,null);
            var mixed=new ArrayList<>(quiz);mixed.addAll(Grader.defaults());
            exams.addBank("读书节 · 选择与实操综合卷",mixed,null);
        }
    }
    private void initialize(boolean demo){
        String teacher=env.getProperty("EXAM_TEACHER_PASSWORD",demo?"Teach@2026":"");
        if(!demo && (teacher.isBlank()||"Teach@2026".equals(teacher)))
            throw new IllegalArgumentException("首次启动请为 teacher 设置独立的教师密码");
        accounts.create(new Account("teacher","陈老师","","TEACHER",teacher));
        var all=Grader.defaults();
        var main=exams.addBank("校园读书节 · 综合模拟",all,null);
        String[] types={"FILE","WORD","SHEET","SLIDE"};
        String[] names={"文件管理","WPS 文字","WPS 表格","WPS 演示"};
        for(int i=0;i<types.length;i++){
            String prefix=types[i]+"_";
            exams.addBank(names[i]+" · 专项训练",all.stream().filter(r->r.type().startsWith(prefix)).toList(),null);
        }
        if(demo){
            String[] namesDemo={"黄志旺","周晨曦","陆欣然","林远","张航","李思齐","秦川","赵宁"};
            for(int i=0;i<namesDemo.length;i++) accounts.create(new Account(""+(24202010315L+i),namesDemo[i],
                i<6?"软件一班":"软件二班","STUDENT",null));
            exams.publish(new Publish("校园读书节 · WPS 综合实操","软件一班",45,100,main.id,
                "下载并解压素材，用 WPS 在原目录完成各题。保留文件名和目录结构，保存并关闭文档后将全部作答文件一起压缩成一个 ZIP 提交。",0));
        }
    }
}
