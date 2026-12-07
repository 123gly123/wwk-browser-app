
package com.wanweiju.browser;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.CharBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.Charset;
import java.nio.charset.CharsetDecoder;
import java.nio.charset.CodingErrorAction;
import java.util.ArrayList;
import java.util.Enumeration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import java.util.zip.ZipInputStream;

/**
 * 0.140：ZIP 转 TXT —— 不用再解压，直接打开就能看到完整的。
 * 0.141：**一个条目都不丢**。
 *
 * 用户原话：「二进制作者不能丢掉，半截也不能丢掉，目录节点也是，超大也是」。
 * 所以 0.140 里那套「二进制 / 目录节点 / 超大 / 半截逐条写明原因跳过」全部作废：
 *   · 目录节点   → 也占一段，写明「目录节点 · ZIP 内无文件字节」，编号 + 名字照给
 *   · 二进制     → **完整字节用 Base64 收进 TXT**（纯文本，不乱码、不丢一个字节，可解回原文件）
 *   · 超大文件   → 取消 8 MiB / 64 MiB 上限，全量读、全量写，不截断
 *   · 半截 / 尾部损坏的 ZIP → 已读到的条目与字节全部收进，头部如实写「尾部不完整」，
 *                            不静默少给、不编造后面读不到的内容
 *
 * TXT 结构固定：
 *   ① 头部：文件名 / 模式 / 条目数 / 收录段数 / 丢弃数（恒 0）/ 完整判定
 *   ② **目录在最开头**：逐行「第 N 段 + 代码名字 + 大小 + 编码 + 类型」
 *   ③ 正文：每段前一行块头 `##### 第 N 段 · 代码名字 #####`，两样都给
 *
 * 带目录 / 不带目录由 Options.withPaths 控制，**两种模式都有第几段 + 代码名字**：
 *   · 带目录   → 显示 ZIP 内完整相对路径 `src/main/Main.java`
 *   · 不带目录 → 只显示文件名 `Main.java`，重名 -2 / -3，全文不写任何路径层级
 *
 * 真机 ZipFile 随机访问；尾部损坏时回退 ZipInputStream 流式尽量收。
 * 纯 Java，JVM 可用真 ZIP 字节整条真跑；不执行源码、不联网、不建任何子目录。
 */
public final class ZipToTxt {
    private ZipToTxt() {}

    public static final String MARK = "##### 第 ";
    public static final String TOC_HEAD = "—— 目录（在最开头）——";
    public static final String BODY_HEAD = "—— 正文（每段前标第几段 + 代码名字）——";
    public static final int PAGE_CHARS = 12000;
    /** 0.141：只作「大文件」提示，不再当截断 / 跳过阈值。 */
    public static final long SOFT_WARN = 8L * 1024 * 1024;
    public static final String B64_HINT = "# BASE64 完整字节（按行拼接后解码即可还原原文件，不丢一个字节）";

    public static final class Options {
        public boolean withPaths = true;   // 带目录 / 不带目录（默认带）
        public boolean toc = true;         // 目录清单在最开头
        public boolean index = true;       // 每段标「第几段」
        public String label(){ return withPaths?"带目录":"不带目录"; }
    }

    public static final class Seg {
        public int no;
        public String rel="", name="", title="", body="", charset="UTF-8", kind="文本";
        public boolean dir, binary, partial, huge;
        public long size;
        public String kindNote(){
            if(dir) return "目录节点";
            if("空文件".equals(kind)) return "空文件 · 0 B";
            if(binary) return "二进制 · Base64 完整保留";
            if(partial) return "半截 · 已读到的字节全收";
            if(huge) return "超大 · 已全量收进、未截断";
            return "文本 · "+charset;
        }
    }

    public static final class Result {
        public String txt="", fileName="", mode="", err="", zipNote="";
        public int entries, dirs, skipped;      // skipped 恒 0（0.141 起不丢任何条目）
        public boolean zipTruncated;
        public long bytes;
        public final List<Seg> segs = new ArrayList<Seg>();
        public final List<String> skips = new ArrayList<String>();  // 语义改为「提示」，不再是丢弃清单
        public String tocBlock = "";

        public boolean complete(){
            return err.length()==0 && !zipTruncated && skipped==0 && segs.size()==entries && !segs.isEmpty();
        }
        public String summary(){
            StringBuilder b=new StringBuilder();
            b.append("文件：").append(fileName).append(" · 模式：").append(mode).append('\n');
            b.append("ZIP 条目 ").append(entries).append(" · 目录节点 ").append(dirs)
             .append(" · 收录 ").append(segs.size()).append(" 段 · **丢弃 ").append(skipped)
             .append(" 条** · 正文 ").append(bytes).append(" B\n");
            b.append("目录在最开头；每段前都标「第几段 + 代码名字」；"
                    + "带目录显示相对路径，不带目录只显示文件名（重名 -2）。\n");
            b.append("0.141：目录节点成段、二进制用 Base64 完整收进、超大不截断、半截 ZIP 已读到的全收。\n");
            if(zipTruncated) b.append("⚠ ").append(zipNote).append('\n');
            b.append(complete()?"✅ 完整：全部条目逐段全量收进，0 丢弃。"
                              :"· 未标完整（见上面的如实说明），但已解析到的内容一段没丢。\n");
            for(String s:skips) b.append("· ").append(s).append('\n');
            return b.toString();
        }
        /** 分页：所有页拼回来就是全文，不截断。 */
        public int pageCount(){ return Math.max(1,(txt.length()+PAGE_CHARS-1)/PAGE_CHARS); }
        public String page(int i){
            int n=pageCount(); if(i<0)i=0; if(i>=n)i=n-1;
            int a=i*PAGE_CHARS, b=Math.min(txt.length(),a+PAGE_CHARS);
            return a>=txt.length()?"":txt.substring(a,b);
        }
    }

    private static final class Raw {
        String rel=""; byte[] data=new byte[0]; boolean dir, partial; String skip="";
    }

    /** JVM / 内存字节版：ZipInputStream 逐条读，尾部损坏也把已读到的全收。 */
    public static Result convert(byte[] zip, String name, Options o) throws Exception {
        if(zip==null||zip.length<4) throw new Exception("不是有效 ZIP（文件太短）");
        List<Raw> raws=new ArrayList<Raw>();
        boolean truncated=false; String tn="";
        ZipInputStream zis=new ZipInputStream(new ByteArrayInputStream(zip));
        try{
            ZipEntry e;
            while(true){
                try{ e=zis.getNextEntry(); }
                catch(Exception ex){
                    truncated=true;
                    tn="ZIP 尾部不完整 / 损坏（"+ex.getClass().getSimpleName()
                      +"）：已解析 "+raws.size()+" 条并全部收进，后面读不到的不编造";
                    break;
                }
                if(e==null) break;
                Raw r=new Raw(); r.rel=e.getName(); r.dir=e.isDirectory()||r.rel.endsWith("/");
                if(!r.dir){
                    ByteArrayOutputStream bo=new ByteArrayOutputStream();
                    byte[] buf=new byte[16384]; int n; boolean broke=false;
                    try{
                        while((n=zis.read(buf))>0) bo.write(buf,0,n);   // 0.141：不 break、不截断
                    }catch(Exception ex){ broke=true; r.partial=true; }
                    r.data=bo.toByteArray();
                    if(broke) r.skip="ZIP 流在此条目中途断了，已读到的 "+r.data.length+" 字节全部收进";
                }
                raws.add(r);
                try{ zis.closeEntry(); }catch(Exception ignore){}
            }
        } finally { try{ zis.close(); }catch(Exception ignore){} }
        // 0.141：ZipInputStream 只读本地条目头，中央目录 / EOCD 被砍掉时它照样读全、
        // 不抛异常 —— 会「看起来完整」地骗过去。主动查 EOCD 魔数，如实标尾部不完整，
        // 但已解析到的条目一个都不丢。
        if(!truncated && !hasEocd(zip)){
            truncated=true;
            tn="ZIP 尾部（中央目录 / EOCD 记录）不完整：已解析 "+raws.size()
              +" 条并全部收进，缺的是尾部结构不是正文，后面读不到的不编造";
        }
        Result res=build(raws,name,o);
        res.zipTruncated=truncated; res.zipNote=tn;
        // 头部要带上尾部说明，重新拼一次 TXT
        if(truncated) res.txt=rebuildWithNote(res);
        return res;
    }

    /** 末尾 64 KiB + 22 字节范围内找 EOCD（PK 05 06）；兼容带注释 / ZIP64 定位块。 */
    private static boolean hasEocd(byte[] z){
        if(z==null||z.length<22) return false;
        int from=Math.max(0,z.length-65557);
        for(int i=z.length-4;i>=from;i--){
            if(z[i]=='P'&&z[i+1]=='K'&&z[i+2]==5&&z[i+3]==6) return true;
        }
        return false;
    }

    /** 真机版：ZipFile 随机访问逐条读；打不开（截断包）就回退流式尽量收。 */
    public static Result convert(File f, Options o) throws Exception {
        if(f==null||!f.exists()) throw new Exception("文件不存在");
        List<Raw> raws=new ArrayList<Raw>();
        ZipFile z=null;
        try{
            z=new ZipFile(f);
            Enumeration<? extends ZipEntry> en=z.entries();
            while(en.hasMoreElements()){
                ZipEntry e=en.nextElement();
                Raw r=new Raw(); r.rel=e.getName(); r.dir=e.isDirectory()||r.rel.endsWith("/");
                if(!r.dir){
                    InputStream in=z.getInputStream(e);
                    ByteArrayOutputStream bo=new ByteArrayOutputStream();
                    byte[] buf=new byte[16384]; int n; boolean broke=false;
                    try{ while((n=in.read(buf))>0) bo.write(buf,0,n); }   // 全量，不设上限
                    catch(Exception ex){ broke=true; r.partial=true; }
                    try{ in.close(); }catch(Exception ignore){}
                    r.data=bo.toByteArray();
                    if(broke) r.skip="读取中途断了，已读到的 "+r.data.length+" 字节全部收进";
                }
                raws.add(r);
            }
        } catch(Exception bad){
            try{ if(z!=null) z.close(); }catch(Exception ignore){}
            // 截断 / 损坏 ZIP：读全文件字节走流式，已解析到的一个不丢
            ByteArrayOutputStream bo=new ByteArrayOutputStream();
            java.io.FileInputStream fi=new java.io.FileInputStream(f);
            byte[] buf=new byte[16384]; int n;
            while((n=fi.read(buf))>0) bo.write(buf,0,n);
            fi.close();
            Result back=convert(bo.toByteArray(),f.getName(),o);
            back.zipTruncated=true;
            back.zipNote="ZipFile 打不开这个 ZIP（"+bad.getClass().getSimpleName()
                        +"），已回退流式解析："+back.entries+" 条全收，后面读不到的不编造";
            back.txt=rebuildWithNote(back);
            return back;
        } finally { try{ if(z!=null) z.close(); }catch(Exception ignore){} }
        return build(raws,f.getName(),o);
    }

    private static Result build(List<Raw> raws,String name,Options opt) throws Exception {
        Options o=opt==null?new Options():opt;
        Result r=new Result(); r.fileName=name; r.mode=o.label();
        r.entries=raws.size();
        Map<String,Integer> used=new LinkedHashMap<String,Integer>();
        long total=0;
        for(Raw x:raws){
            // 0.141：**没有 continue、没有跳过** —— 目录节点 / 二进制 / 超大 / 半截一律成段
            Seg s=new Seg();
            s.rel=x.rel.replace('\\','/');
            s.no=r.segs.size()+1;
            s.dir=x.dir; s.partial=x.partial;
            String clean=s.rel;
            while(clean.endsWith("/")) clean=clean.substring(0,clean.length()-1);
            s.name=unique(s.dir?base(clean):base(s.rel),used);
            s.title=o.withPaths?s.rel:(s.dir?base(clean):s.name);
            s.size=x.data.length;
            if(s.dir){
                r.dirs++;
                s.kind="目录节点"; s.charset="无文件字节";
                s.body="（目录节点 · ZIP 内没有文件字节 · 完整保留，没丢）\n";
                r.skips.add("目录节点 "+s.title+"（已收进第 "+s.no+" 段，不是丢弃）");
            } else if(x.data.length==0){
                s.kind="空文件"; s.charset="0 B"; s.body="";
                r.skips.add(s.title+"（空文件，已收进第 "+s.no+" 段）");
            } else {
                Dec d=decode(x.data);
                if(d.ok){
                    s.body=d.text; s.charset=d.cs; s.kind="文本";
                    if(x.data.length>SOFT_WARN){ s.huge=true; s.kind="超大文本";
                        r.skips.add(s.title+"（"+(x.data.length/1024/1024)+" MiB 超大，已全量收进、未截断）"); }
                } else {
                    s.binary=true; s.kind="二进制";
                    s.charset="BASE64(原始 "+x.data.length+" B)";
                    s.body=B64_HINT+"\n"+wrap64(encode64(x.data));
                    r.skips.add(s.title+"（二进制，Base64 完整 "+x.data.length+" B 收进第 "+s.no+" 段）");
                }
                if(s.partial){ s.kind="半截"; s.charset+=" · 半截";
                    r.skips.add(s.title+"（"+x.skip+"）"); }
            }
            long add;
            try{ add=s.body.getBytes("UTF-8").length; }catch(Exception e){ add=s.body.length(); }
            total+=add;
            r.segs.add(s);
        }
        r.bytes=total; r.skipped=0;   // 0.141：恒 0，一个条目都不丢
        r.txt=render(r,o);
        return r;
    }

    private static String render(Result r,Options o){
        StringBuilder b=new StringBuilder();
        b.append("【ZIP → TXT · 不用解压直接看完整正文 · 0.141 一个条目都不丢】\n");
        b.append(r.summary());
        if(r.err.length()>0) b.append("\n✗ ").append(r.err).append('\n');
        if(o.toc){
            StringBuilder toc=new StringBuilder();
            toc.append(TOC_HEAD).append("（共 ").append(r.segs.size()).append(" 段 · 全部条目都在）\n");
            for(Seg s:r.segs){
                toc.append("  ").append(o.index?"第 "+s.no+" 段  ":"")
                   .append(s.title).append("  ").append(s.size).append(" B  [")
                   .append(s.charset).append("]  ").append(s.kindNote()).append('\n');
            }
            r.tocBlock=toc.toString();
            b.append('\n').append(r.tocBlock);
        }
        b.append('\n').append(BODY_HEAD).append('\n');
        for(Seg s:r.segs){
            b.append(blockHead(s.no,s.title,o.index)).append('\n');
            b.append(s.body);
            if(s.body.length()>0 && !s.body.endsWith("\n")) b.append('\n');
        }
        return b.toString();
    }
    private static String rebuildWithNote(Result r){
        // 尾部损坏时把 zipNote 补进头部（summary 已含），其余正文不动
        if(r.zipNote.length()==0) return r.txt;
        int i=r.txt.indexOf("—— 目录（在最开头）——");
        if(i<0) return r.txt+"\n⚠ "+r.zipNote+"\n";
        return r.txt.substring(0,i)+"⚠ "+r.zipNote+"\n\n"+r.txt.substring(i);
    }

    /** 每段前的块头：第几段 + 代码名字，两样都给。 */
    public static String blockHead(int no,String title,boolean index){
        return "##### "+(index?"第 "+no+" 段 · ":"")+title+" #####";
    }

    /** 把 TXT 按块头切回「名字 → 正文」，供逐字节还原校验。 */
    public static Map<String,String> segments(String txt){
        Map<String,String> m=new LinkedHashMap<String,String>();
        Pattern p=Pattern.compile("^##### (?:第 \\d+ 段 · )?(.+) #####$",Pattern.MULTILINE);
        Matcher mm=p.matcher(txt==null?"":txt);
        List<int[]> pos=new ArrayList<int[]>(); List<String> names=new ArrayList<String>();
        while(mm.find()){ pos.add(new int[]{mm.end(),mm.start()}); names.add(mm.group(1)); }
        for(int i=0;i<pos.size();i++){
            int st=pos.get(i)[0], en=(i+1<pos.size())?pos.get(i+1)[1]:txt.length();
            String s=txt.substring(st,en);
            if(s.startsWith("\n")) s=s.substring(1);
            m.put(names.get(i),s);
        }
        return m;
    }

    /** 二进制段正文 → 原始字节（跳过 # 说明行），供还原校验 / 外部取回。 */
    public static byte[] binaryBytes(String segBody){
        if(segBody==null) return new byte[0];
        StringBuilder b=new StringBuilder();
        for(String line:segBody.split("\n")){
            String t=line.trim();
            if(t.length()==0||t.startsWith("#")) continue;
            b.append(t);
        }
        return decode64(b.toString());
    }

    public static String base(String rel){
        String s=rel.replace('\\','/'); int i=s.lastIndexOf('/');
        String n=i>=0?s.substring(i+1):s;
        return n.length()==0?"未命名":n;
    }
    private static String unique(String n,Map<String,Integer> used){
        Integer c=used.get(n);
        if(c==null){ used.put(n,1); return n; }
        c=c+1; used.put(n,c);
        int dot=n.lastIndexOf('.');
        return dot>0?n.substring(0,dot)+"-"+c+n.substring(dot):n+"-"+c;
    }

    private static final class Dec { boolean ok; String text="",cs="UTF-8"; }
    private static Dec decode(byte[] d){
        Dec r=new Dec();
        if(d.length==0){ r.ok=true; r.cs="空文件"; return r; }
        try{ r.text=strict(d,"UTF-8"); r.cs="UTF-8"; r.ok=true; return r; }
        catch(Exception e){
            try{ r.text=strict(d,"GBK"); r.cs="GBK→UTF-8"; r.ok=true; return r; }
            catch(Exception e2){ r.ok=false; return r; }   // → Base64，不丢字节
        }
    }
    private static String strict(byte[] b,String cs) throws Exception {
        CharsetDecoder dec=Charset.forName(cs).newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT);
        CharBuffer cb=dec.decode(ByteBuffer.wrap(b));
        String s=cb.toString();
        int bad=0;
        for(int i=0;i<s.length();i++){ char c=s.charAt(i); if(c==0||(c<32&&c!=9&&c!=10&&c!=13)||c==127) bad++; }
        if(bad*20>s.length()) throw new CharacterCodingException();
        return s;
    }

    private static final char[] T64="ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/".toCharArray();
    public static String encode64(byte[] d){
        StringBuilder b=new StringBuilder();
        int i=0;
        while(i+2<d.length){
            int v=((d[i]&255)<<16)|((d[i+1]&255)<<8)|(d[i+2]&255);
            b.append(T64[(v>>>18)&63]).append(T64[(v>>>12)&63])
             .append(T64[(v>>>6)&63]).append(T64[v&63]); i+=3;
        }
        int left=d.length-i;
        if(left==1){
            int v=(d[i]&255)<<16;
            b.append(T64[(v>>>18)&63]).append(T64[(v>>>12)&63]).append("==");
        } else if(left==2){
            int v=((d[i]&255)<<16)|((d[i+1]&255)<<8);
            b.append(T64[(v>>>18)&63]).append(T64[(v>>>12)&63])
             .append(T64[(v>>>6)&63]).append('=');
        }
        return b.toString();
    }
    public static byte[] decode64(String s){
        ByteArrayOutputStream o=new ByteArrayOutputStream();
        int acc=0,bits=0;
        for(int i=0;i<s.length();i++){
            char c=s.charAt(i); int v;
            if(c>='A'&&c<='Z') v=c-'A';
            else if(c>='a'&&c<='z') v=c-'a'+26;
            else if(c>='0'&&c<='9') v=c-'0'+52;
            else if(c=='+') v=62;
            else if(c=='/') v=63;
            else if(c=='=') break;
            else continue;
            acc=(acc<<6)|v; bits+=6;
            if(bits>=8){ bits-=8; o.write((acc>>>bits)&255); }
        }
        return o.toByteArray();
    }
    private static String wrap64(String s){
        StringBuilder b=new StringBuilder();
        for(int i=0;i<s.length();i+=76){
            b.append(s,i,Math.min(s.length(),i+76)).append('\n');
        }
        return b.toString();
    }

    /** 只写一份 UTF-8 纯 TXT，不建任何子目录。 */
    public static File write(File out,String txt) throws Exception {
        File p=out.getParentFile();
        if(p!=null&&!p.exists()&&!p.mkdirs()) throw new Exception("建不了目录 "+p);
        FileOutputStream o=new FileOutputStream(out);
        try{ o.write((txt==null?"":txt).getBytes("UTF-8")); } finally { o.close(); }
        return out;
    }

    public static String note(){
        return "**ZIP 转 TXT，不用解压**：打开 ZIP 直接显示完整正文（分页，所有页拼回来就是全文，不截断），"
             + "**目录在最开头**，每段前都标「第 N 段 + 代码名字」。"
             + "一键切「带目录 / 不带目录」：带目录显示 ZIP 内相对路径，不带目录只显示文件名"
             + "（重名 -2，全文不写任何路径）；两种模式都有序号与代码名。可存成一份 UTF-8 TXT 到公共下载。\n"
             + "**0.141：一个条目都不丢** —— 目录节点也成段（写明 ZIP 内无文件字节）；"
             + "二进制用 Base64 把**完整原始字节**收进 TXT，不乱码不丢字节，按行拼接解码即可还原；"
             + "超大文件取消 8 MiB / 64 MiB 上限、全量读全量写不截断；"
             + "尾部损坏 / 半截的 ZIP 把已读到的条目与字节全收，头部如实写「尾部不完整」，"
             + "不静默少给、不编造后面读不到的内容。\n"
             + "如实：Base64 段是编码文本不是乱码，体积约为原文件 4/3；"
             + "加密条目仍解不出（会如实写明），RAR 专有压缩不支持；"
             + "超大 ZIP 会占较多内存，真机内存不足会明确报错而不是悄悄丢；"
             + "不执行源码、不联网、不建子目录，AI 也能直接解析这份纯文本。";
    }
}
