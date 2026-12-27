package cn.campus.exam;

import java.awt.*;
import java.awt.event.*;
import javax.swing.*;
import javax.swing.text.*;
import java.util.Map;

final class OfflineUi {
    static final Color INK=new Color(0x152341), MUTED=new Color(0x52637b), BLUE=new Color(0x344ddc),
            PALE=new Color(0xe9edff), GREEN=new Color(0x047962), RED=new Color(0xb53732),
            BG=new Color(0xf2f5fb), LINE=new Color(0xdfe5f1), WHITE=Color.WHITE;
    static final Map<String,String> SUBJECTS=Map.of(
            "CHOICE","选择题","FILE","文件操作","WORD","WPS 文字","SHEET","WPS 表格","SLIDE","WPS 演示");
    private OfflineUi() {}

    static Font font(int size,boolean bold) {
        return new Font("Microsoft YaHei",bold?Font.BOLD:Font.PLAIN,size);
    }
    static JLabel text(String value,int size,Color color,boolean bold) {
        JLabel label=new JLabel();
        label.putClientProperty("html.disable",Boolean.TRUE);
        label.setText(value);
        label.setFont(font(size,bold));
        label.setForeground(color);
        return label;
    }
    static JPanel pane(LayoutManager layout) {
        JPanel panel=new JPanel(layout);
        panel.setOpaque(false);
        return panel;
    }
    static JPanel card(LayoutManager layout,Color bg,int pad) {
        JPanel panel=new JPanel(layout) {
            @Override protected void paintComponent(Graphics g) {
                Graphics2D pen=(Graphics2D) g.create();
                pen.setRenderingHint(RenderingHints.KEY_ANTIALIASING,RenderingHints.VALUE_ANTIALIAS_ON);
                pen.setColor(bg);
                pen.fillRoundRect(0,0,getWidth(),getHeight(),24,24);
                pen.dispose();
                super.paintComponent(g);
            }
        };
        panel.setOpaque(false);
        panel.setBorder(BorderFactory.createEmptyBorder(pad,pad,pad,pad));
        return panel;
    }
    static JPanel row(Component ... children) {
        JPanel panel=pane(new FlowLayout(FlowLayout.LEFT,8,0));
        for (Component component:children) panel.add(component);
        return panel;
    }
    static JPanel col(Component ... children) {
        JPanel panel=pane(null);
        panel.setLayout(new BoxLayout(panel,BoxLayout.Y_AXIS));
        for(Component c:children) addLine(panel,c);
        return panel;
    }
    static void addLine(JPanel panel, Component c) {
        if (c instanceof JComponent jc) jc.setAlignmentX(Component.LEFT_ALIGNMENT);
        panel.add(c);
    }
    static Component gap(int height) { return Box.createVerticalStrut(height); }

    static JButton button(String caption,boolean primary,Runnable action) {
        JButton b=new JButton(caption) {
            @Override protected void paintComponent(Graphics g) {
                Graphics2D pen=(Graphics2D)g.create();
                pen.setRenderingHint(RenderingHints.KEY_ANTIALIASING,RenderingHints.VALUE_ANTIALIAS_ON);
                Color fill=primary ? BLUE : PALE;
                if (getModel().isRollover() || getModel().isPressed()) fill=primary ? BLUE.darker(): new Color(0xdce3ff);
                pen.setColor(isEnabled()?fill:LINE);
                pen.fillRoundRect(0,0,getWidth(),getHeight(),14,14);
                pen.dispose();
                super.paintComponent(g);
            }
        };
        b.setContentAreaFilled(false);
        b.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        b.setBorder(BorderFactory.createEmptyBorder(10,18,10,18));
        b.setFont(font(14,true));
        b.setForeground(primary ? WHITE : BLUE);
        b.addActionListener(e->action.run());
        return b;
    }
    static JTextField field(String value) {
        JTextField field=new JTextField(value);
        field.setFont(font(15,false));
        field.setForeground(INK);
        field.setBorder(BorderFactory.createCompoundBorder(BorderFactory.createLineBorder(LINE),BorderFactory.createEmptyBorder(9,12,9,12)));
        field.setMaximumSize(new Dimension(Integer.MAX_VALUE,42));
        return field;
    }
    static JScrollPane scroll(JComponent c,Color background) {
        JScrollPane pane=new JScrollPane(c,ScrollPaneConstants.VERTICAL_SCROLLBAR_AS_NEEDED,
                ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER);
        pane.setBorder(null);
        pane.getVerticalScrollBar().setUnitIncrement(24);
        pane.getViewport().setBackground(background);
        return pane;
    }
    /** Read-only view of operation requirements; the full paper retains all answer controls. */
    static final class TaskPanel extends JPanel {
        final JLabel remaining=text("",16,BLUE,true);
        final JCheckBox pin=new JCheckBox("置顶",true);
        final JComboBox<String> size=new JComboBox<>(new String[]{"75%","85%","100%","115%","130%","150%"});
        final JComboBox<String> jump=new JComboBox<>();
        final JTextArea instruction=new JTextArea();
        final JLabel position=text("",14,MUTED,true);
        final JButton prev=button("上一题",false,()->move(-1));
        final JButton next=button("下一题",true,()->move(1));
        private final java.util.List<Grader.Rule> steps;
        TaskPanel(java.util.List<Grader.Rule> rules,Runnable back){
            super(new BorderLayout(0,10));
            steps=rules.stream().filter(r->!Grader.choice(r)).toList();
            if(steps.isEmpty())throw new IllegalArgumentException("没有操作题");
            setBackground(WHITE);
            setBorder(BorderFactory.createEmptyBorder(12,12,12,12));
            var header=pane(new BorderLayout(8,0));
            pin.setOpaque(false);pin.setFont(font(13,false));
            header.add(remaining,BorderLayout.WEST);
            header.add(pin);
            header.add(button("返回答题",false,back),BorderLayout.EAST);
            var config=pane(new BorderLayout(8,0));
            for(int i=0;i<steps.size();i++){
                var r=steps.get(i);
                jump.addItem((i+1)+" · "+SUBJECTS.getOrDefault(r.type().split("_",2)[0],"操作题")+" · "+r.path());
            }
            jump.setFont(font(13,false));size.setFont(font(13,false));
            jump.setPrototypeDisplayValue("题目选择");size.setSelectedIndex(2);
            size.setToolTipText("调整题目字号");jump.setToolTipText("跳转到操作题");
            config.add(jump);config.add(size,BorderLayout.EAST);
            var top=pane(new BorderLayout(0,10));
            top.add(header,BorderLayout.NORTH);top.add(config);
            add(top,BorderLayout.NORTH);
            instruction.setEditable(false);instruction.setLineWrap(true);
            instruction.setForeground(INK);instruction.setBackground(BG);
            instruction.setMargin(new Insets(12,12,12,12));
            add(scroll(instruction,BG));
            var nav=pane(new BorderLayout(8,0));
            position.setHorizontalAlignment(SwingConstants.CENTER);
            nav.add(prev,BorderLayout.WEST);nav.add(position);nav.add(next,BorderLayout.EAST);
            add(nav,BorderLayout.SOUTH);
            jump.addActionListener(e->draw());
            size.addActionListener(e->draw());
            draw();
        }
        private void move(int delta){
            int n=jump.getSelectedIndex()+delta;
            if(n>=0 && n<steps.size())jump.setSelectedIndex(n);
        }
        private void draw(){
            int i=jump.getSelectedIndex();
            var rule=steps.get(i);
            int percent=Integer.parseInt(size.getSelectedItem().toString().replace("%",""));
            instruction.setFont(font(Math.round(16f*percent/100),false));
            instruction.setText(rule.path()+"    ·    "+rule.points()+" 分\n\n"+rule.label());
            instruction.setCaretPosition(0);
            prev.setEnabled(i>0);next.setEnabled(i+1<steps.size());
            position.setText((i+1)+" / "+steps.size());
        }
    }

    static JTextPane paper(OfflineAttempt job,java.util.concurrent.Executor local) {
        var paper=new JTextPane();
        paper.setEditable(false);
        paper.setMargin(new Insets(0,0,8,10));
        var d=job.data;
        if (!d.notice.isBlank()) line(paper,d.notice,14,MUTED,false,12);
        String last="";
        for (int i=0;i<d.rules.size();i++) {
            var rule=d.rules.get(i);
            String category=rule.type().split("_",2)[0];
            if (!category.equals(last)) {
                int sum=d.rules.stream().filter(r->r.type().startsWith(category+"_")).mapToInt(Grader.Rule::points).sum();
                line(paper,SUBJECTS.getOrDefault(category,category)+"    /    "+sum+" 分",17,BLUE,true,10);
                last=category;
            }
            line(paper,String.format("%02d    %s",i+1,rule.label()),15,INK,true,4);
            line(paper,rule.path()+"      "+rule.points()+" 分",13,MUTED,false,
                    i<d.items.size()?4:16);
            if(Grader.choice(rule)){
                final int index=i;
                var group=new ButtonGroup();
                boolean multi=rule.type().equals("CHOICE_MULTI");
                String[] options=rule.param().split("\\R");
                java.util.List<AbstractButton> controls=new java.util.ArrayList<>();
                for(int k=0;k<options.length;k++){
                    String letter=Character.toString('A'+k);
                    AbstractButton button=multi?new JCheckBox(letter):new JRadioButton(letter);
                    button.setOpaque(false);button.setFont(font(15,true));button.setForeground(BLUE);
                    if(!multi)group.add(button);
                    controls.add(button);
                    button.setSelected(d.answers.getOrDefault(index,"").contains(letter));
                    button.setEnabled(job.running());
                    button.addActionListener(e->{
                        var selected=new StringBuilder();
                        for(var c:controls)if(c.isSelected())selected.append(c.getText());
                        String value=selected.toString();
                        local.execute(()->job.answer(index,value));
                    });
                    paper.setCaretPosition(paper.getDocument().getLength());
                    paper.insertComponent(button);
                    line(paper,"  "+options[k],15,INK,false,6);
                }
            }
            if (i<d.items.size()) {
                var item=d.items.get(i);
                if(Grader.choice(rule) && d.phase!=OfflineAttempt.Phase.SYNCED)
                    line(paper,"选择已保存，联网后由教师端评分",14,MUTED,false,16);
                else line(paper,"得分 "+item.earned()+" / "+rule.points()+"    "+item.reason(),14,
                        item.earned()==rule.points()?GREEN:RED,false,16);
            }
        }
        paper.setCaretPosition(0);
        return paper;
    }
    private static void line(JTextPane pane,String value,int size,Color color,boolean bold,int after) {
        SimpleAttributeSet a=new SimpleAttributeSet();
        StyleConstants.setFontFamily(a,font(size,bold).getFamily());
        StyleConstants.setFontSize(a,size);
        StyleConstants.setBold(a,bold);
        StyleConstants.setForeground(a,color);
        StyleConstants.setSpaceBelow(a,after);
        StyleConstants.setLineSpacing(a,.18f);
        var doc=pane.getStyledDocument();
        int start=doc.getLength();
        try {
            doc.insertString(start,value+"\n",a);
            doc.setParagraphAttributes(start,value.length(),a,false);
        } catch (BadLocationException e) { throw new IllegalStateException(e); }
    }

    static JPanel welcome() {
        var panel=card(new BorderLayout(),BLUE,30);
        panel.add(col(text("WPS 技能考核",27,WHITE,true),gap(8),
                text("接收考试  /  点对点交卷",15,PALE,false)),BorderLayout.NORTH);
        JComponent motif=new JComponent() {
            @Override protected void paintComponent(Graphics g) {
                Graphics2D pen=(Graphics2D)g.create();
                pen.setRenderingHint(RenderingHints.KEY_ANTIALIASING,RenderingHints.VALUE_ANTIALIAS_ON);
                pen.translate(getWidth()/2,getHeight()/2);
                pen.rotate(-.11);
                pen.setColor(new Color(0x8395ff));
                pen.fillRoundRect(-76,-69,136,159,20,20);
                pen.rotate(.22);
                pen.setColor(WHITE);
                pen.fillRoundRect(-55,-82,134,157,20,20);
                pen.setColor(BLUE);
                pen.fillRoundRect(-31,-56,57,9,8,8);
                pen.setColor(new Color(0xcad3ff));
                pen.fillRoundRect(-31,-32,90,6,6,6);
                pen.fillRoundRect(-31,-17,74,6,6,6);
                pen.setColor(new Color(0x21ba9c));
                pen.fillOval(26,8,73,73);
                pen.setStroke(new BasicStroke(7,BasicStroke.CAP_ROUND,BasicStroke.JOIN_ROUND));
                pen.setColor(WHITE);
                pen.drawPolyline(new int[]{45,57,80},new int[]{45,56,32},3);
                pen.dispose();
            }
        };
        panel.add(motif);
        panel.add(col(text("领卷后可以离线作答",16,WHITE,true),gap(8),
                text("断网时保存答卷，重连后自动补交。",13,PALE,false),
                text("收到教师端回执后查看成绩。",13,PALE,false)),BorderLayout.SOUTH);
        return panel;
    }
}
