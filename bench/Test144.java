import com.wanweiju.browser.*;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.zip.*;

/** 0.140：ZIP 转 TXT —— 不用解压直接看完整，目录在开头，带/不带目录可选，每段标第几段 + 代码名。 */
public class Test144 {
    static int pass=0, fail=0;
    static void ok(String n,boolean v){ System.out.println((v?"  ✓ ":"  ✗ ")+n); if(v)pass++;else fail++; }
    static final String WS="/data/workspace/";
    static final String APP=WS+"app/java/com/wanweiju/browser/";
    static String read(String p)throws Exception{return new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get(p)),"UTF-8");}
    static boolean has(String s,String... x){ for(String k:x) if(!s.contains(k)) return false; return true; }

    static final String MAIN="public class Main {\n    public static void main(String[] a) {}\n}\n";
    static final String MAIN2="package lib;\nclass Main {}\n";
    static final String CN="# 中文文档\nUTF-8 正文，不解压也能看。\n";
    static final String GBK="中文 GBK 文本\n第二行\n";

    static byte[] zip() throws Exception {
        ByteArrayOutputStream bo=new ByteArrayOutputStream(); ZipOutputStream z=new ZipOutputStream(bo);
        put(z,"src/",null);
        put(z,"src/main/Main.java",MAIN.getBytes(StandardCharsets.UTF_8));
        put(z,"lib/Main.java",MAIN2.getBytes(StandardCharsets.UTF_8));
        put(z,"docs/中文.md",CN.getBytes(StandardCharsets.UTF_8));
        put(z,"old/gbk.txt",GBK.getBytes("GBK"));
        put(z,"empty.txt",new byte[0]);
        put(z,"assets/logo.png",new byte[]{(byte)0x89,'P','N','G',0,1,2,3});
        put(z,"big/",null);
        z.close(); return bo.toByteArray();
    }
    static void put(ZipOutputStream z,String name,byte[] d) throws Exception {
        if(d==null){ z.putNextEntry(new ZipEntry(name)); z.closeEntry(); }
        else { z.putNextEntry(new ZipEntry(name)); z.write(d); z.closeEntry(); }
    }
    static byte[] cleanZip() throws Exception {
        ByteArrayOutputStream bo=new ByteArrayOutputStream(); ZipOutputStream z=new ZipOutputStream(bo);
        put(z,"a/One.java","one\n".getBytes(StandardCharsets.UTF_8));
        put(z,"b/Two.java","two\n".getBytes(StandardCharsets.UTF_8));
        z.close(); return bo.toByteArray();
    }

    public static void main(String[] a) throws Exception {
        byte[] zip=zip();
        System.out.println("=== 1. 带目录模式：目录在最开头、每段标第几段 + 完整代码名 ===");
        ZipToTxt.Options wp=new ZipToTxt.Options(); wp.withPaths=true;
        ZipToTxt.Result r=ZipToTxt.convert(zip,"demo.zip",wp);
        ok("头部是 ZIP→TXT、模式写明「带目录」",
             r.txt.startsWith("【ZIP → TXT") && has(r.txt,"模式：带目录","不用解压直接看完整正文"));
        int toc=r.txt.indexOf(ZipToTxt.TOC_HEAD), first=r.txt.indexOf("##### 第 1 段");
        ok("目录清单在最开头（排在正文第一段之前）",
             toc>=0 && first>toc && r.txt.indexOf(ZipToTxt.BODY_HEAD)>toc
             && r.txt.indexOf(ZipToTxt.BODY_HEAD)<first);
        // 0.141 规格：目录节点也占段，编号整体后移一位
        ok("目录清单逐行列「第 N 段 + 代码名字 + 大小」（0.141 含目录节点）",
             has(r.tocBlock,"第 1 段  src/","第 2 段  src/main/Main.java",
                    "第 3 段  lib/Main.java","第 8 段  big/","B  ["));
        ok("每段块头同时给「第几段」和「代码名字」（带路径，0.141 目录节点也占号）",
             has(r.txt,"##### 第 1 段 · src/ #####",
                       "##### 第 2 段 · src/main/Main.java #####",
                       "##### 第 3 段 · lib/Main.java #####",
                       "##### 第 4 段 · docs/中文.md #####"));
        Map<String,String> seg=ZipToTxt.segments(r.txt);
        ok("逐段正文完整可还原（UTF-8 / 中文）",
             seg.containsKey("src/main/Main.java") && seg.get("src/main/Main.java").equals(MAIN)
             && seg.containsKey("docs/中文.md") && seg.get("docs/中文.md").equals(CN)
             && seg.containsKey("lib/Main.java") && seg.get("lib/Main.java").equals(MAIN2));
        ok("GBK 条目正确转 UTF-8、标出编码",
             seg.containsKey("old/gbk.txt") && seg.get("old/gbk.txt").equals(GBK)
             && has(r.txt,"GBK→UTF-8"));
        // 0.141 规格变更：二进制 / 目录节点 / 超大 / 半截一律不丢，全部成段
        ok("空文件 / 目录节点 / 二进制全部成段，0 丢弃",
             seg.containsKey("empty.txt") && seg.get("empty.txt").length()==0
             && r.dirs==2 && r.skipped==0
             && seg.containsKey("src/") && seg.containsKey("big/")
             && seg.containsKey("assets/logo.png")
             && Arrays.equals(ZipToTxt.binaryBytes(seg.get("assets/logo.png")),
                              new byte[]{(byte)0x89,'P','N','G',0,1,2,3})
             && has(r.summary(),"丢弃 0 条","✅ 完整"));
        ok("统计口径：8 条目 / 8 段 / 0 丢弃 / ✅ 完整",
             r.entries==8 && r.segs.size()==8 && r.complete());

        System.out.println("\n=== 2. 不带目录模式：只文件名、重名 -2，但仍有第几段 + 代码名 ===");
        ZipToTxt.Options np=new ZipToTxt.Options(); np.withPaths=false;
        ZipToTxt.Result q=ZipToTxt.convert(zip,"demo.zip",np);
        ok("块头只文件名、不带任何路径层级（0.141 目录节点也成段）",
             has(q.txt,"##### 第 1 段 · src #####",
                       "##### 第 2 段 · Main.java #####",
                       "##### 第 3 段 · Main-2.java #####",
                       "##### 第 4 段 · 中文.md #####")
             && !q.txt.contains("src/main/") && !q.txt.contains("##### 第 1 段 · docs/"));
        ok("不带目录模式目录清单仍在最开头、且每行仍有序号",
             q.txt.indexOf(ZipToTxt.TOC_HEAD)>=0
             && q.txt.indexOf(ZipToTxt.TOC_HEAD)<q.txt.indexOf("##### 第 1 段")
             && has(q.tocBlock,"第 1 段  src","第 2 段  Main.java","第 3 段  Main-2.java")
             && has(q.txt,"模式：不带目录"));
        Map<String,String> seg2=ZipToTxt.segments(q.txt);
        ok("不带目录也能逐段还原、重名用 -2 区分",
             seg2.get("Main.java").equals(MAIN) && seg2.get("Main-2.java").equals(MAIN2)
             && seg2.get("中文.md").equals(CN));
        ok("两种模式段数与正文一致，只是标题口径不同",
             q.segs.size()==r.segs.size() && q.bytes==r.bytes);

        System.out.println("\n=== 3. 完整不截断：分页拼回 == 全文，写盘逐字节一致 ===");
        StringBuilder allPages=new StringBuilder();
        for(int i=0;i<r.pageCount();i++) allPages.append(r.page(i));
        ok("所有页拼回来就是未截断全文（"+r.pageCount()+" 页 / "+r.txt.length()+" 字）",
             r.pageCount()>=1 && allPages.toString().equals(r.txt));
        File tmp=File.createTempFile("wwj_zip2txt_",".txt"); tmp.deleteOnExit();
        ZipToTxt.write(tmp,r.txt);
        byte[] back=java.nio.file.Files.readAllBytes(tmp.toPath());
        ok("落盘只一份 UTF-8 纯 TXT、逐字节一致",
             Arrays.equals(back,r.txt.getBytes("UTF-8")) && tmp.getParentFile().list().length>0);
        ZipToTxt.Result clean=ZipToTxt.convert(cleanZip(),"clean.zip",wp);
        ok("纯文本 ZIP 判 ✅ 完整（0 漏 0 失败）",
             clean.complete() && clean.skipped==0 && has(clean.summary(),"✅ 完整"));
        // 真机版 ZipFile 路径与内存版一致
        File zf=File.createTempFile("wwj_zip_",".zip"); zf.deleteOnExit();
        java.nio.file.Files.write(zf.toPath(),zip);
        ZipToTxt.Result rf=ZipToTxt.convert(zf,wp);
        ZipToTxt.Result mem=ZipToTxt.convert(zip,zf.getName(),wp);
        ok("ZipFile 真机路径与内存字节路径结果一致（同文件名比对）",
             rf.txt.equals(mem.txt) && rf.segs.size()==r.segs.size());

        System.out.println("\n=== 4. 接入点 / 版本 / 文案 ===");
        String va=read(APP+"ViewerActivity.java"), zt=read(APP+"ZipToTxt.java"),
               mf=read(WS+"app/AndroidManifest.xml"), cl=read(APP+"Changelog.java"),
               rm=read(WS+"README.md"), site=read(WS+"_t71/site_clean.html"),
               sf=read(APP+"SourceFlat.java");
        ok("打开 ZIP 默认直接进 ZIP→TXT，不再先显示条目清单",
             has(va,"else if (Fmt.isZip(kind))","showZipTxt();","正在把 ZIP 转成完整 TXT"));
        ok("工具行三件套：重看全文 / 切带不带目录 / 存 TXT",
             has(va,"📄 ZIP 转 TXT（完整）","🔀 带目录 / 不带目录","💾 存成 TXT",
                    "zipTxtWithPaths","saveZipTxt()"));
        ok("分页完整不截断、目录在第 1 页开头、每段有块头",
             has(va,"r.page(zipTxtPage)","分页未截断 · 目录在第 1 页开头","pageCount()"));
        ok("ZipToTxt 纯 Java 且两种模式都给序号与代码名（0.141 不丢口径）",
             has(zt,"目录在最开头","blockHead","withPaths","pageCount()",
                    "一个条目都不丢","r.skipped=0")
             && !has(zt,"android.","import android"));
        ok("Manifest 版本 ≥140（0.140 规格持续成立）", manifestAtLeast(mf,140));
        ok("日志版本 ≥140 / 0.140 条目唯一且记下用户原话口径",
             versionAtLeast(cl,140)
             && cl.indexOf("{ \"0.140\", CURRENT_TIME")==cl.lastIndexOf("{ \"0.140\", CURRENT_TIME")
             && has(cl,"ZIP 转 TXT","目录在最开头","带目录 / 不带目录","第几段"));
        ok("README / 官网 0.140 卡片",
             has(rm,"（v0.140）","ZIP 转 TXT","目录在最开头","带目录")
             && has(site,"（v0.140）","ZipToTxt","目录在最开头","第 N 段"));
        ok("0.122 平铺导入不回归（SourceFlat 原样保留）",
             has(sf,"OUT_NAME","只写正文","不建任何子目录")
             && SourceFlat.flatten(cleanZip(),"clean.zip").files==2);
        ok("0.139 爬虫不回归：冒号串仍判完整代码爬取",
             GitHubSpider.classify("123gly123:wwk-browser-app")==GitHubSpider.MODE_REPO_PAGE);

        System.out.println("\n=== Test144: "+pass+" 通过 / "+fail+" 失败 ===");
        if(fail>0) System.exit(1);
    }

    static boolean manifestAtLeast(String mf,int v){
        java.util.regex.Matcher m=java.util.regex.Pattern.compile("versionCode=\"(\\d+)\"").matcher(mf);
        return m.find() && Integer.parseInt(m.group(1))>=v;
    }
    static boolean versionAtLeast(String cl,int v){
        java.util.regex.Matcher m=java.util.regex.Pattern.compile("return \"0\\.(\\d+)\"").matcher(cl);
        return m.find() && Integer.parseInt(m.group(1))>=v;
    }
}
