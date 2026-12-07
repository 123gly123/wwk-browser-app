import com.wanweiju.browser.*;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.zip.*;

/** 0.141：ZIP 转 TXT —— 二进制 / 半截 / 目录节点 / 超大，一个条目都不丢。 */
public class Test145 {
    static int pass=0, fail=0;
    static void ok(String n,boolean v){ System.out.println((v?"  ✓ ":"  ✗ ")+n); if(v)pass++;else fail++; }
    static final String WS="/data/workspace/";
    static final String APP=WS+"app/java/com/wanweiju/browser/";
    static String read(String p)throws Exception{return new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get(p)),"UTF-8");}
    static boolean has(String s,String... x){ for(String k:x) if(!s.contains(k)) return false; return true; }

    static final byte[] BIN=new byte[]{(byte)0x89,'P','N','G',0,1,2,3,(byte)0xFF,(byte)0xFE,0,(byte)0x80,10,13};
    static final String MAIN="public class Main {\n    public static void main(String[] a) {}\n}\n";
    static final String CN="# 中文文档\nUTF-8 正文，不解压也能看。\n";

    static void put(ZipOutputStream z,String n,byte[] d) throws Exception {
        z.putNextEntry(new ZipEntry(n)); if(d!=null) z.write(d); z.closeEntry();
    }
    static byte[] zip() throws Exception {
        ByteArrayOutputStream bo=new ByteArrayOutputStream(); ZipOutputStream z=new ZipOutputStream(bo);
        put(z,"src/",null);
        put(z,"src/main/Main.java",MAIN.getBytes(StandardCharsets.UTF_8));
        put(z,"docs/中文.md",CN.getBytes(StandardCharsets.UTF_8));
        put(z,"assets/logo.png",BIN);
        put(z,"empty.txt",new byte[0]);
        put(z,"big/",null);
        z.close(); return bo.toByteArray();
    }
    static byte[] zipWithHuge() throws Exception {
        ByteArrayOutputStream bo=new ByteArrayOutputStream(); ZipOutputStream z=new ZipOutputStream(bo);
        put(z,"small.txt","small\n".getBytes(StandardCharsets.UTF_8));
        byte[] big=new byte[9*1024*1024]; Arrays.fill(big,(byte)'A');
        big[0]='#'; big[1]=' '; big[2]='H'; big[3]='U'; big[4]='G'; big[5]='E'; big[6]='\n';
        put(z,"huge/9MiB.txt",big);
        put(z,"tail.bin",BIN);
        z.close(); return bo.toByteArray();
    }

    public static void main(String[] a) throws Exception {
        byte[] zip=zip();
        System.out.println("=== 1. 一个条目都不丢：目录节点 / 二进制 / 空文件全部成段 ===");
        ZipToTxt.Result r=ZipToTxt.convert(zip,"demo.zip",new ZipToTxt.Options());
        ok("6 个条目 = 6 段，丢弃恒 0，标 ✅ 完整",
             r.entries==6 && r.segs.size()==6 && r.skipped==0 && r.complete()
             && has(r.summary(),"丢弃 0 条","✅ 完整"));
        ok("目录节点也占段、编号连续 1..6、写明 ZIP 内无文件字节",
             r.dirs==2 && r.segs.get(0).dir && r.segs.get(5).dir
             && r.segs.get(0).no==1 && r.segs.get(5).no==6
             && has(r.txt,"##### 第 1 段 · src/ #####","##### 第 6 段 · big/ #####",
                    "目录节点 · ZIP 内没有文件字节"));
        Map<String,String> seg=ZipToTxt.segments(r.txt);
        ok("目录清单在最开头且把所有条目（含 dir / Base64）都列上",
             r.txt.indexOf(ZipToTxt.TOC_HEAD)<r.txt.indexOf("##### 第 1 段")
             && has(r.tocBlock,"第 1 段  src/","第 4 段  assets/logo.png","BASE64(原始","目录节点"));
        ok("二进制完整字节用 Base64 收进、解码回原文件逐字节一致",
             seg.containsKey("assets/logo.png")
             && has(seg.get("assets/logo.png"),ZipToTxt.B64_HINT,ZipToTxt.encode64(BIN))
             && Arrays.equals(ZipToTxt.binaryBytes(seg.get("assets/logo.png")),BIN));
        ok("文本 / 中文 / 空文件正文完整，空文件保持 0 字节",
             seg.get("src/main/Main.java").equals(MAIN) && seg.get("docs/中文.md").equals(CN)
             && seg.containsKey("empty.txt") && seg.get("empty.txt").length()==0);

        System.out.println("\n=== 2. 超大不截断（取消 8 MiB / 64 MiB 上限） ===");
        byte[] hugeZip=zipWithHuge();
        ZipToTxt.Result h=ZipToTxt.convert(hugeZip,"huge.zip",new ZipToTxt.Options());
        Map<String,String> hs=ZipToTxt.segments(h.txt);
        ok("9 MiB 单文件全量收进（> 旧 8 MiB 阈值），正文长度一致、无截断字样",
             h.segs.size()==3 && h.skipped==0
             && hs.containsKey("huge/9MiB.txt")
             && hs.get("huge/9MiB.txt").length()>=9*1024*1024
             && hs.get("huge/9MiB.txt").length()<=9*1024*1024+1
             && has(h.txt,"超大 · 已全量收进、未截断")
             && !has(h.txt,"只有半截，不写进正文","超过 64 MiB 总量上限"));
        ok("超大段后面的二进制段也没被挤掉",
             hs.containsKey("tail.bin")
             && Arrays.equals(ZipToTxt.binaryBytes(hs.get("tail.bin")),BIN));
        ok("取消累计上限（源码里不再有总量丢弃分支）",
             !has(read(APP+"ZipToTxt.java"),"累计超过 64 MiB","MAX_TOTAL","MAX_FILE"));

        System.out.println("\n=== 3. 半截 / 尾部损坏 ZIP：已读到的全收，不静默少给 ===");
        byte[] cut=Arrays.copyOf(zip,zip.length-90);
        ZipToTxt.Result c=ZipToTxt.convert(cut,"cut.zip",new ZipToTxt.Options());
        ok("不抛异常、已解析条目全部成段、头部如实写「尾部不完整」",
             c.entries>0 && c.entries<=6 && c.segs.size()==c.entries && c.skipped==0
             && c.zipTruncated && has(c.txt,"尾部","不完整","不编造"));
        ok("尾部损坏不假称 ✅ 完整，但已读到的文本段仍在",
             !c.complete() && has(c.txt,"##### 第 1 段 · src/ #####")
             && has(c.txt,"public class Main"));
        File zf=File.createTempFile("wwj_cut_",".zip"); zf.deleteOnExit();
        java.nio.file.Files.write(zf.toPath(),cut);
        ZipToTxt.Result cf=ZipToTxt.convert(zf,new ZipToTxt.Options());
        ok("真机 ZipFile 打不开截断包 → 回退流式，照样全收不丢",
             cf.entries>0 && cf.segs.size()==cf.entries && cf.zipTruncated
             && has(cf.txt,"回退流式解析","不编造"));

        System.out.println("\n=== 4. 两模式仍都有第几段 + 代码名，分页 / 写盘不截断 ===");
        ZipToTxt.Options np=new ZipToTxt.Options(); np.withPaths=false;
        ZipToTxt.Result q=ZipToTxt.convert(zip,"demo.zip",np);
        ok("不带目录：目录节点 / 二进制 / 重名都成段，序号与名字照给",
             q.segs.size()==6 && q.skipped==0
             && has(q.txt,"##### 第 1 段 · src #####","##### 第 4 段 · logo.png #####",
                    "##### 第 6 段 · big #####")
             && !q.txt.contains("src/main/") && !q.txt.contains("assets/logo.png"));
        ok("不带目录二进制也能解回原字节",
             Arrays.equals(ZipToTxt.binaryBytes(ZipToTxt.segments(q.txt).get("logo.png")),BIN));
        StringBuilder pages=new StringBuilder();
        for(int i=0;i<h.pageCount();i++) pages.append(h.page(i));
        ok("超大 TXT 分页拼回 == 未截断全文（"+h.pageCount()+" 页）",
             pages.toString().equals(h.txt));
        File out=File.createTempFile("wwj_zip2txt_",".txt"); out.deleteOnExit();
        ZipToTxt.write(out,h.txt);
        ok("落盘 UTF-8 纯 TXT 逐字节一致",
             Arrays.equals(java.nio.file.Files.readAllBytes(out.toPath()),h.txt.getBytes("UTF-8")));

        System.out.println("\n=== 5. 接入点 / 版本 / 文案 / 不回归 ===");
        String va=read(APP+"ViewerActivity.java"), zt=read(APP+"ZipToTxt.java"),
               mf=read(WS+"app/AndroidManifest.xml"), cl=read(APP+"Changelog.java"),
               rm=read(WS+"README.md"), site=read(WS+"_t71/site_clean.html"),
               sf=read(APP+"SourceFlat.java");
        ok("打开 ZIP 仍默认直接进 ZIP→TXT", has(va,"else if (Fmt.isZip(kind))","showZipTxt();"));
        ok("工具行三件套仍在", has(va,"📄 ZIP 转 TXT（完整）","🔀 带目录 / 不带目录","💾 存成 TXT"));
        ok("ZipToTxt 写明四类都不丢、Base64 完整、无跳过 continue",
             has(zt,"一个条目都不丢","目录节点成段","Base64","超大不截断","半截","r.skipped=0")
             && !has(zt,"只有半截，不写进正文","逐条写明原因跳过，不中断"));
        ok("note() 写清 0.141 口径", has(ZipToTxt.note(),"一个条目都不丢","Base64","超大","半截","目录节点"));
        ok("Manifest 版本 ≥141（0.141 规格持续成立）", manifestAtLeast(mf,141));
        ok("日志版本 ≥141 且 0.141 唯一 / 记下「不能丢掉」原话",
             versionAtLeast(cl,141)
             && cl.indexOf("{ \"0.141\", CURRENT_TIME")==cl.lastIndexOf("{ \"0.141\", CURRENT_TIME")
             && has(cl,"二进制作者不能丢掉","半截","目录节点","超大"));
        ok("README / 官网 0.141 卡片",
             has(rm,"（v0.141）","一个条目都不丢","Base64")
             && has(site,"（v0.141）","一个条目都不丢","Base64","目录节点"));
        ok("0.140 历史卡片仍在 / 0.122 平铺导入不回归",
             has(rm,"（v0.140）") && has(site,"（v0.140）")
             && has(sf,"OUT_NAME","不建任何子目录"));
        ok("0.139 爬虫 / 0.138 黑白名单不回归",
             GitHubSpider.classify("123gly123:wwk-browser-app")==GitHubSpider.MODE_REPO_PAGE
             && TranslateGate.allow("https://a.cn/x") && WebBlack.blocked("https://a.xxx/x"));

        System.out.println("\n=== Test145: "+pass+" 通过 / "+fail+" 失败 ===");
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
