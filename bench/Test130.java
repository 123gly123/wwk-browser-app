import com.wanweiju.browser.*;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** 0.125：贴代码/文本搜寻 + JS/HTML/CSS 报「第几行怎么错了」，JVM 真跑 + 接入点静态核查。 */
public class Test130 {
    static int pass=0, fail=0;
    static void ok(String n, boolean v){ System.out.println((v?"  ✓ ":"  ✗ ")+n); if(v)pass++;else fail++; }
    static String read(String p) throws Exception {
        return new String(Files.readAllBytes(Paths.get(p)), StandardCharsets.UTF_8);
    }
    static boolean has(String s,String... x){ for(String k:x) if(!s.contains(k)) return false; return true; }
    static final String WS="/data/workspace/";
    static final String APP=WS+"app/java/com/wanweiju/browser/";

    static CodeLint.Report lint(String src,String type){ return CodeLint.check(src,type); }
    static boolean hasRule(CodeLint.Report r,String rule,int line){
        for(CodeLint.Issue i:r.issues) if(i.rule.equals(rule) && i.line==line) return true;
        return false;
    }

    public static void main(String[] a) throws Exception {
        System.out.println("=== 1. 自动识别四类 ===");
        ok("JS / HTML / CSS / 纯文本各自判对",
                CodeLint.detect("function f(){ return 1; }").equals(CodeLint.JS)
             && CodeLint.detect("<!DOCTYPE html><html><body><p>x</p></body></html>").equals(CodeLint.HTML)
             && CodeLint.detect("body { color: red; font-size: 12px; }").equals(CodeLint.CSS)
             && CodeLint.detect("今天天气不错，随便写点字").equals(CodeLint.TEXT));
        ok("HTML 里带 <script> 仍判 HTML（内嵌会单独查 JS）",
                CodeLint.detect("<html><script>var x=1;</script></html>").equals(CodeLint.HTML));

        System.out.println("\n=== 2. JS：哪行怎么错了 ===");
        CodeLint.Report js1=lint("function f() {\n  if (x > 1) {\n    return x;\n}\n",CodeLint.JS);
        ok("少个 } → 第 1 行报括号没闭合", hasRule(js1,"括号没闭合",1));
        CodeLint.Report js2=lint("var s = \"abc;\nconsole.log(s);\n",CodeLint.JS);
        ok("字符串没闭合 → 第 1 行", hasRule(js2,"字符串没闭合",1));
        CodeLint.Report js3=lint("/* 说明\nvar a = 1;\n",CodeLint.JS);
        ok("/* 没关 → 第 1 行", hasRule(js3,"注释没闭合",1));
        CodeLint.Report js4=lint("if () { doIt(); }\n",CodeLint.JS);
        ok("if () 空条件 → 第 1 行且写明怎么改", hasRule(js4,"条件为空",1)
                && js4.text().contains("得填条件"));
        CodeLint.Report js5=lint("let a = 1;\nfunction f(x) { return x + a; }\n",CodeLint.JS);
        ok("正常 JS 0 处，不误报", js5.issues.isEmpty());
        ok("字符串里的 }) ({ 不误报",
                lint("var s = \"})({\";\nconsole.log(s);\n",CodeLint.JS).issues.isEmpty());
        ok("正则字面量里的括号 / 斜杠不误报",
                lint("var re = /\\d+\\/[a-z]+/g;\nif (re.test(x)) { ok(); }\n",CodeLint.JS).issues.isEmpty());
        CodeLint.Report js6=lint("let s = `abc;\n",CodeLint.JS);
        ok("模板 ` 没关 → 第 1 行", hasRule(js6,"模板字符串没闭合",1));
        CodeLint.Report js7=lint("var a = (1 + 2];\n",CodeLint.JS);
        ok("闭合顺序反了 → 第 1 行报顺序反", hasRule(js7,"括号闭合顺序反了",1));
        ok("报告写明不是 ESLint / 不查变量",
                has(js1.text(),"如实边界","ESLint","变量未定义","第 1 行"));

        System.out.println("\n=== 3. HTML：标签与属性 ===");
        CodeLint.Report h1=lint("<html>\n<body>\n<div>hello\n<p>world</p>\n</body>\n</html>\n",CodeLint.HTML);
        ok("标签没关 → 第 3 行 <div> 没闭合", hasRule(h1,"标签没闭合",3));
        ok("顺带报第 5 行闭合顺序反了", hasRule(h1,"标签闭合顺序反了",5));
        CodeLint.Report h2=lint("<div><span>x</div></span>\n",CodeLint.HTML);
        ok("闭合顺序反 → 第 1 行写明先关谁", hasRule(h2,"标签闭合顺序反了",1)
                && h2.text().contains("得先关 </span>"));
        CodeLint.Report h3=lint("<a href=\"https://x.com>link</a>\n",CodeLint.HTML);
        ok("属性引号没闭合 → 第 1 行", hasRule(h3,"属性引号没闭合",1));
        CodeLint.Report h4=lint("<!DOCTYPE html>\n<html>\n<body><br><img src=\"a.png\"></body>\n</html>\n",CodeLint.HTML);
        ok("正常 HTML + void 标签 + 自闭合 0 处", h4.issues.isEmpty());
        CodeLint.Report h5=lint("<html>\n<script>\nfunction f() {\n  return 1;\n</script>\n</html>\n",CodeLint.HTML);
        ok("内嵌 <script> 的 JS 错映射到整份第 3 行", hasRule(h5,"括号没闭合",3)
                && h5.text().contains("内嵌 <script>"));
        CodeLint.Report h6=lint("<html>\n<style>\nbody { color red; }\n</style>\n</html>\n",CodeLint.HTML);
        ok("内嵌 <style> 的 CSS 错映射到整份第 3 行", hasRule(h6,"声明缺冒号",3)
                && h6.text().contains("内嵌 <style>"));
        CodeLint.Report h7=lint("<div><!-- 没关\n<p>x</p>\n",CodeLint.HTML);
        ok("<!-- 没关 → 第 1 行", hasRule(h7,"注释没闭合",1));

        System.out.println("\n=== 4. CSS：花括号与声明 ===");
        CodeLint.Report c1=lint("body {\n  color red;\n  font-size: 12px;\n}\n",CodeLint.CSS);
        ok("声明缺冒号 → 精确第 2 行", hasRule(c1,"声明缺冒号",2));
        CodeLint.Report c2=lint("body { color: red;\n",CodeLint.CSS);
        ok("花括号没关 → 第 1 行", hasRule(c2,"括号没闭合",1));
        CodeLint.Report c3=lint("{\n  color: red;\n}\n",CodeLint.CSS);
        ok("{ 前没选择器 → 第 1 行", hasRule(c3,"缺选择器",1));
        CodeLint.Report c4=lint("@media (max-width: 600px) {\n  .box { color: red; }\n}\n",CodeLint.CSS);
        ok("@media 嵌套不误报", c4.issues.isEmpty());
        CodeLint.Report c5=lint("body { /* 说明\n color: red; }\n",CodeLint.CSS);
        ok("CSS 注释没关 → 第 1 行", hasRule(c5,"注释没闭合",1));
        CodeLint.Report c6=lint("a { background: url(data:image/png;base64,AAA); color: red; }\n",CodeLint.CSS);
        ok("url(data:...;base64,...) 里的分号不误报", c6.issues.isEmpty());
        ok("纯文本类型不报语法错", lint("随便写几句中文，不是代码",CodeLint.TEXT).issues.isEmpty());

        System.out.println("\n=== 5. 搜寻：单行 / 整段 / 大小写 / 字面 ===");
        String doc="第一行\nfunction f() {\n  return 1;\n}\n最后一行\n";
        ok("单行命中给第 2 行与原文", CodeSearch.searchText(doc,"function f()",false).size()==1
                && CodeSearch.searchText(doc,"function f()",false).get(0).line==2);
        List<CodeSearch.Hit> block=CodeSearch.searchText(doc,"function f() {\n  return 1;\n}",false);
        ok("贴一段代码 → 整段连续命中第 2 行", block.size()==1 && block.get(0).wholeBlock
                && block.get(0).line==2 && block.get(0).text.contains("连续 3 行"));
        ok("缩进不同仍按去首尾空白匹配",
                CodeSearch.searchText("    function f() {\n      return 1;\n    }\n","function f() {\n  return 1;\n}",false).size()==1);
        ok("整段找不到 → 退回任意一行单行命中并标注",
                CodeSearch.searchText(doc,"function f() {\n  return 999;\n}",false).size()==1
             && !CodeSearch.searchText(doc,"function f() {\n  return 999;\n}",false).get(0).wholeBlock);
        ok("区分大小写默认：小写查不到大写", CodeSearch.searchText("Let A = 1;\n","let",false).isEmpty());
        ok("关掉大小写就能查到", CodeSearch.searchText("Let A = 1;\n","let",true).size()==1);
        ok("字面匹配：查询里的 . * ( ) 不当正则乱炸",
                CodeSearch.searchText("var re = /a.*(b)/;\n","a.*(b)",false).size()==1);
        ok("空查询不报命中", CodeSearch.searchText(doc,"   ",false).isEmpty());

        System.out.println("\n=== 6. 扫目录：统计 / 跳过 / 点开路径 ===");
        File dir=Files.createTempDirectory("wwj130").toFile();
        File sub=new File(dir,"sub"); sub.mkdirs();
        File deep=new File(sub,"deep"); deep.mkdirs();
        Files.write(new File(dir,"a.html").toPath(),
                "<html>\n<body>\n<div class=\"box\">hello</div>\n</body>\n</html>\n".getBytes("UTF-8"));
        Files.write(new File(sub,"b.js").toPath(),
                "function f() {\n  return 1;\n}\n".getBytes("UTF-8"));
        Files.write(new File(deep,"c.txt").toPath(), "第三层不该被扫\n".getBytes("UTF-8"));
        Files.write(new File(dir,"bin.dat").toPath(), new byte[]{0,1,2,3,0,0,0,89});
        List<File> roots=new ArrayList<File>(Arrays.asList(dir));
        CodeSearch.Result sr=CodeSearch.searchFiles(roots,"<div class=\"box\">",false);
        ok("命中 1 处且给绝对路径与第 3 行", sr.hits.size()==1
                && sr.hits.get(0).line==3 && sr.hits.get(0).file.endsWith("a.html"));
        ok("扫到 2 个文本文件、跳过 1 个二进制、跳过 1 个深层目录",
                sr.filesScanned==2 && sr.skippedBinary==1 && sr.skippedDeep==1);
        ok("报告写明文件名 / 行号 / 跳过数量",
                has(sr.text(),"a.html","第 3 行","跳过","二进制"));
        CodeSearch.Result none=CodeSearch.searchFiles(roots,"根本不存在的一句",false);
        ok("没命中如实说没找到", none.hits.isEmpty() && none.text().contains("没找到"));
        ok("报告写明字面匹配不是正则 / 模糊搜索",
                has(CodeSearch.note(),"字面匹配","不是","正则"));

        System.out.println("\n=== 7. 页面接入点（静态真查）===");
        String ma=read(APP+"MainActivity.java"), fa=read(APP+"FileActivity.java");
        String vw=read(APP+"ViewerActivity.java"), cs=read(APP+"CodeSearchActivity.java");
        String mf=read(WS+"app/AndroidManifest.xml"), cl=read(APP+"Changelog.java");
        String rd=read(WS+"README.md"), site=read(WS+"_t71/site_clean.html");
        ok("菜单 case 60 单独 add、不动 rawItems 映射",
                has(ma,"acts.add(60)","case 60:","代码搜索 / 语法检查"));
        ok("「打开文件」页 FileActivity 有搜索按钮", has(fa,"贴代码 / 文本搜寻","CodeSearchActivity.class"));
        ok("查看器工具行有按钮且带当前文件路径",
                has(vw,"贴代码搜 + 查语法","EXTRA_PATH","CodeSearchActivity.EXTRA_PATH"));
        ok("查看器命中词标黄 + 滚到第一处",
                has(vw,"EXTRA_HIGHLIGHT","BackgroundColorSpan","SpannableString","sv.scrollTo","t.getLineHeight"));
        ok("CodeSearchActivity 搜寻 / 查语法 / 类型切换 / 范围 / 大小写 / 复制 / 保存都在",
                has(cs,"doSearch()","doLint()","TYPE_LABELS","wholeFiles","ignoreCase","copyReport()","saveReport()"));
        ok("搜不到时退回全部文件、后台线程读文件",
                has(cs,"wwj-code-search","new Thread","getExternalFilesDir(null)"));
        ok("Manifest 125 且注册 CodeSearchActivity", mf.contains("versionCode=\"125\"")
                && mf.contains("android:name=\".CodeSearchActivity\""));
        ok("日志 0.125 / README / 官网卡片都在",
                has(cl,"{ \"0.125\", CURRENT_TIME","共 125 版")
             && has(rd,"## 0.125","哪行","CodeLint")
             && has(site,"贴代码","第几行","CodeSearch"));
        ok("0.124 下线的三个类仍不存在、未复活",
                !new File(APP+"ColorGrid.java").exists() && !new File(APP+"FrameSeq.java").exists()
             && !new File(APP+"PixelActivity.java").exists());

        System.out.println("\n=== Test130: "+pass+" 通过 / "+fail+" 失败 ===");
        if(fail>0) System.exit(1);
    }
}
