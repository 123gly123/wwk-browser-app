package com.wanweiju.browser;

import java.util.ArrayList;
import java.util.List;

/**
 * 0.136：零依赖 Python 的轻量语法查错，**自包含、不碰 CodeLint**。
 *
 * 以用户修过 bug 的源码为基线时，CodeLint 里没有 0.133 加的 PY 分支；
 * 与其去改用户改过的类，不如把 Python 查错独立成一份纯 Java，
 * PyCodeActivity 直接调这里 —— 整机零外部依赖，JVM 可逐条真跑。
 *
 * 查：块头缺冒号、括号 / 引号未闭合、缩进跳级落不到上一级、Tab 混空格、
 *     PyLite 不支持的关键字。逐条「第 N 行 · 什么错」。
 * 如实：不是 pylint / CPython 解析器，不查名字未定义、类型、运行时错误。
 */
public final class PyLint {
    private PyLint() {}

    public static final class Issue {
        public final int line; public final String rule, msg;
        public Issue(int l,String r,String m){ line=l; rule=r; msg=m; }
        public String text(){ return "✗ 第 "+line+" 行 · "+rule+"："+msg; }
    }
    public static final class Report {
        public final List<Issue> issues = new ArrayList<Issue>();
        public int lines;
        public String text(){
            StringBuilder b=new StringBuilder();
            b.append("【Python 语法检查】共 ").append(lines).append(" 行\n");
            if(issues.isEmpty()) b.append("✔ 没发现括号 / 引号 / 冒号 / 缩进方面的硬错。\n");
            else { b.append("发现 ").append(issues.size()).append(" 处：\n");
                int n=0; for(Issue i:issues){ b.append(i.text()).append('\n');
                    if(++n>=60){ b.append("…（只列前 60 处）\n"); break; } } }
            b.append("如实边界：轻量词法 / 缩进检查，不是 pylint / CPython 编译器；"
                   + "不查变量未定义、类型与运行时错误。没报错不等于代码一定能跑。\n"
                   + "本机 PyLite 零外部依赖，查错不需要手机装任何解释器 App。");
            return b.toString();
        }
    }

    public static Report check(String src){
        Report r=new Report();
        String[] lines=(src==null?"":src).replace("\r\n","\n").split("\n",-1);
        r.lines=lines.length;
        int[] stack=new int[256]; int sp=0; stack[0]=0;
        boolean sawSpace=false,sawTab=false;
        int paren=0,bracket=0,brace=0,openLine=1;
        boolean prevBlock=false;   // 上一行是不是以 : 结尾的块头
        String[] BLOCK={"if","elif","else","for","while","def","class","try","except",
                        "finally","with","match","case"};
        // 0.137 起 PyLite 已真实现 import/from/class/lambda/try/raise/del，不再误报「不支持」
        String[] UNSUP={"with","yield","async","await","global","nonlocal"};
        for(int i=0;i<lines.length;i++){
            String ln=lines[i];
            int indent=0; boolean tab=false;
            for(int j=0;j<ln.length();j++){
                char c=ln.charAt(j);
                if(c==' '){ indent++; }
                else if(c=='\t'){ tab=true; indent=(indent/4+1)*4; }
                else break;
            }
            String code=strip(ln.substring(indentEnd(ln))).trim();
            if(code.length()==0) continue;
            char q=0; int qLine=i+1;
            for(int j=0;j<code.length();j++){
                char c=code.charAt(j);
                if(q!=0){ if(c=='\\') j++; else if(c==q) q=0; continue; }
                if(c=='\''||c=='"'){ q=c; qLine=i+1; continue; }
                if(c=='#') break;
                if(c=='('){ if(paren==0)openLine=i+1; paren++; }
                else if(c==')'){ paren--; if(paren<0){ r.issues.add(new Issue(i+1,"括号","多了一个 )")); paren=0; } }
                else if(c=='['){ if(bracket==0)openLine=i+1; bracket++; }
                else if(c==']'){ bracket--; if(bracket<0){ r.issues.add(new Issue(i+1,"括号","多了一个 ]")); bracket=0; } }
                else if(c=='{'){ if(brace==0)openLine=i+1; brace++; }
                else if(c=='}'){ brace--; if(brace<0){ r.issues.add(new Issue(i+1,"括号","多了一个 }")); brace=0; } }
            }
            if(q!=0) r.issues.add(new Issue(qLine,"引号","字符串引号没闭合"));
            String head=code.split("[ (:=]",2)[0];
            boolean isBlock=false; for(String k:BLOCK) if(k.equals(head)){ isBlock=true; break; }
            if(isBlock && !code.endsWith(":") && paren==0 && bracket==0 && brace==0)
                r.issues.add(new Issue(i+1,"冒号",head+" 块头末尾缺 :"));
            for(String k:UNSUP) if(code.equals(k)||code.startsWith(k+" ")){
                r.issues.add(new Issue(i+1,"PyLite 边界","'"+k+"' 这个运行时场景本机按同步脚本执行，请改写法或走可选外部 CPython"));
                break; }
            if(tab) sawTab=true; if(indent>0&&!tab) sawSpace=true;
            int cur=stack[sp];
            if(indent>cur){
                if(!prevBlock)
                    r.issues.add(new Issue(i+1,"缩进","缩进多了，但上一行不是以 : 结尾的块头"
                            +"（Python 会报 unexpected indent）"));
                if(sp+1<stack.length) stack[++sp]=indent;
            }
            else if(indent<cur){
                while(sp>0&&stack[sp]>indent) sp--;
                if(stack[sp]!=indent)
                    r.issues.add(new Issue(i+1,"缩进","缩进 "+indent+" 落不到上一级（"+stack[sp]
                            +"），Python 会报 IndentationError"));
            }
            prevBlock = code.endsWith(":");
        }
        if(paren>0) r.issues.add(new Issue(openLine,"括号","有 "+paren+" 个 ( 没闭合"));
        if(bracket>0) r.issues.add(new Issue(openLine,"括号","有 "+bracket+" 个 [ 没闭合"));
        if(brace>0) r.issues.add(new Issue(openLine,"括号","有 "+brace+" 个 { 没闭合"));
        if(sawSpace&&sawTab) r.issues.add(new Issue(1,"缩进","空格与 Tab 混用，Python 会报 TabError"));
        return r;
    }
    private static int indentEnd(String s){ int i=0; while(i<s.length()&&(s.charAt(i)==' '||s.charAt(i)=='\t'))i++; return i; }
    private static String strip(String s){
        char q=0;
        for(int i=0;i<s.length();i++){
            char c=s.charAt(i);
            if(q!=0){ if(c=='\\')i++; else if(c==q)q=0; }
            else if(c=='\''||c=='"')q=c;
            else if(c=='#')return s.substring(0,i);
        }
        return s;
    }
    public static String note(){
        return "0.136：Python 查错独立成自包含纯 Java（不碰用户修过的 CodeLint），"
             + "报「第几行 · 什么错」；零外部依赖，不需要装 QPython / Pydroid / Termux。";
    }
}
