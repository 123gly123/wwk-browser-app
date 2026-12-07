
package com.wanweiju.browser;

import android.content.Context;
import android.net.Uri;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.charset.Charset;
import java.nio.charset.CharsetDecoder;
import java.nio.charset.CodingErrorAction;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 0.63：图书馆「导入本地 TXT 全文」。
 *
 * 如实定位：App 不内置来路不明的 270 万字全文，也不伪造「全文收录」。
 * 用户自己选一份公版 TXT（维基文库 / 古登堡 / 公开精校古籍仓库等），
 * 原生读字节存到 filesDir/library/，按「第…回 / 第…章 / 第…卷」自动切章，
 * 阅读时只渲染当前章，不把百万字一次塞进 TextView（沿用 0.55 防卡死经验）。
 *
 * 不联网、不上传、不校验版权（界面明确写「请自行确认是公有领域文本」）。
 * 切章 / 取章 / 读文本是纯 JVM 逻辑，可真跑验证（Test71）。
 */
public final class LibraryImport {
    private LibraryImport() {}

    /**
     * 0.83：导入上限 12 MiB → 64 MiB。
     * 真因：官网 HTML 的 TXT 源码 13,091,795 B ≈ 12.48 MiB，旧上限把它截断在
     * 12 MiB，且常切在多字节 UTF-8 字符中间 → 整篇被错判成 GB18030，
     * 用户看到的就是「导入失败 / 满屏生僻字」。64 MiB 足够装下单文件官网。
     */
    public static final int MAX_BYTES = 64 * 1024 * 1024;
    public static final String DIR = "library";

    public static final class Chapter {
        public final String title;
        public final int start, end;   // end 为下一章起点或文本末尾
        Chapter(String t, int s, int e) { title = t; start = s; end = e; }
        public int chars() { return end - start; }
    }

    /**
     * 章标题：行首「第一回 …」「第 12 章」「第一百二十回」「卷之三」等。
     * 兼容中文数字、阿拉伯数字、全角数字与行首空白；标题行本身算进本章正文。
     */
    /**
     * 0.71：允许回目前带《书名》，例如「《西游记》第一回 灵根育孕源流出」。
     * 四大名著合集把四部放在一份 TXT 里，不加书名时四部的「第一回」会混在一起
     * 看不出是哪本；现在标题本身带书名，章节目录一眼可辨。
     */
    private static final Pattern HEAD = Pattern.compile(
        "(?m)^[ \\t\\u3000]*(?:《[^》\\n]{1,24}》)?[ \\t\\u3000]*"
      + "第[零〇一二三四五六七八九十百千两0-9０-９]+[回章节卷部篇折][^\\n]{0,80}$");

    /** 没有识别到回目时，按长度自动分段，标清是「自动分段」而不是回目 */
    public static final int FALLBACK_CHARS = 8000;

    public static List<Chapter> split(String text) {
        List<Chapter> r = new ArrayList<Chapter>();
        if (text == null || text.length() == 0) return r;
        Matcher m = HEAD.matcher(text);
        int prev = -1;
        String prevTitle = null;
        while (m.find()) {
            int s = m.start();
            if (prev >= 0) r.add(new Chapter(prevTitle, prev, s));
            prev = s;
            prevTitle = m.group().trim();
        }
        if (prev >= 0) {
            r.add(new Chapter(prevTitle, prev, text.length()));
        } else {
            // 没有回目：按长度自动分段，标题写清「自动分段」
            for (int i = 0, n = 1; i < text.length(); i += FALLBACK_CHARS, n++) {
                int e = Math.min(text.length(), i + FALLBACK_CHARS);
                r.add(new Chapter("自动分段 " + n + "（未识别到回目）", i, e));
            }
        }
        return r;
    }

    public static boolean hasRealChapters(String text) {
        return text != null && HEAD.matcher(text).find();
    }

    public static String slice(String text, List<Chapter> cs, int idx) {
        if (text == null || cs == null || idx < 0 || idx >= cs.size()) return "";
        Chapter c = cs.get(idx);
        int s = Math.max(0, Math.min(c.start, text.length()));
        int e = Math.max(s, Math.min(c.end, text.length()));
        return text.substring(s, e);
    }

    /** 0.83：导入结果（文本 / 实际字符集 / 是否截断），界面要显示真实编码 */
    public static final class Loaded {
        public final String text, charset;
        public final boolean truncated;
        public final long bytes;
        Loaded(String t, String c, boolean tr, long b) { text=t; charset=c; truncated=tr; bytes=b; }
    }

    /** 截断时回退到最后一个完整 UTF-8 边界，绝不把半个汉字留给解码器 */
    private static int utf8Boundary(byte[] raw, int len) {
        int i = len;
        while (i > 0 && (raw[i-1] & 0xC0) == 0x80) i--;   // 退到续字节串开头之前
        if (i <= 0) return len;
        int lead = raw[i-1] & 0xFF;
        int need = lead >= 0xF0 ? 4 : lead >= 0xE0 ? 3 : lead >= 0xC0 ? 2 : 1;
        return (len - i + 1) >= need ? len : i - 1;
    }

    /** 从流里读文本：BOM / UTF-8 / UTF-16 / GB18030 / GBK / Big5 全认，64 MiB 上限 */
    public static Loaded readDecoded(InputStream in) throws Exception {
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        byte[] buf = new byte[32768];
        int n, total = 0;
        boolean truncated = false;
        while ((n = in.read(buf)) > 0) {
            if (total + n > MAX_BYTES) {
                bos.write(buf, 0, MAX_BYTES - total);
                truncated = true;
                break;
            }
            bos.write(buf, 0, n);
            total += n;
        }
        byte[] raw = bos.toByteArray();
        int len = truncated ? utf8Boundary(raw, raw.length) : raw.length;
        byte[] cut = len == raw.length ? raw : java.util.Arrays.copyOf(raw, len);
        Decoded d = decodeSmart(cut);
        String s = truncated ? d.text + "\n\n【已截断：文件超过 " + (MAX_BYTES / 1048576)
                + " MiB，后面的内容没有读入。】" : d.text;
        return new Loaded(s, d.charset, truncated, total);
    }

    /** 兼容旧调用 */
    public static String readText(InputStream in) throws Exception { return readDecoded(in).text; }

    /** 0.69 解码结果：文本 + 实际用的字符集，界面会明写，不再静默乱码 */
    public static final class Decoded {
        public final String text, charset;
        Decoded(String t, String c) { text = t; charset = c; }
    }

    /**
     * 0.82：解码统一委托 TextCodec。
     * 旧版把「生僻 / 异体字」也算 +2 分，错解出的一屏怪字照样得高分，
     * 于是 GBK 常被判成别的编码；现在常用字加权、生僻字与典型乱码串重罚。
     */
    public static Decoded decodeSmart(byte[] raw) {
        TextCodec.Decoded d = TextCodec.decode(raw);
        // 兼容 0.69 起的旧标签：UTF-8 BOM 仍报 "UTF-8 BOM"，UTF-16 带 BOM 仍报 "UTF-16LE"
        String cs = d.hadBom && d.charset.equals("UTF-8") ? "UTF-8 BOM" : d.charset;
        return new Decoded(d.text, cs);
    }

    /** 兼容 0.63 起的旧调用（BookPlugin / readText） */
    public static String decode(byte[] raw) { return decodeSmart(raw).text; }
    public static String detect(byte[] raw) { return decodeSmart(raw).charset; }

    private static File dir(Context c) {
        File d = new File(c.getFilesDir(), DIR);
        if (!d.exists()) d.mkdirs();
        return d;
    }

    /** 文件名只留安全字符，避免路径穿越；同名覆盖并明确返回文件名 */
    public static String safeName(String raw) {
        if (raw == null) raw = "导入文本";
        String s = raw.replaceAll("[\\\\/:*?\"<>|\\r\\n\\t]", "_").trim();
        if (s.length() > 60) s = s.substring(0, 60);
        if (s.length() == 0) s = "导入文本";
        if (!s.endsWith(".txt")) s = s + ".txt";
        return s;
    }

    /** 0.83：旧接口，内部统一 UTF-8 保存（App 自己的副本） */
    public static String save(Context c, String name, String text) throws Exception {
        String n = safeName(name);
        File f = new File(dir(c), n);
        java.io.FileOutputStream out = new java.io.FileOutputStream(f);
        try { out.write(text.getBytes("UTF-8")); }
        finally { out.close(); }
        return n;
    }

    /**
     * 0.83：按**导入时的原编码**保存副本 —— 用户说「不只是支持 UTF8 的编码格式」。
     * GBK / Big5 / UTF-16 文件不再被强行转 UTF-8；App 每次读用 TextCodec 自动认，
     * 界面显示实际字符集。截断过的文件仍写 UTF-8（尾部提示是 App 自己加的）。
     */
    public static String save(Context c, String name, Loaded d) throws Exception {
        String n = safeName(name);
        File f = new File(dir(c), n);
        byte[] bs = d.truncated ? d.text.getBytes("UTF-8")
                                : TextCodec.encode(d.text, d.charset);
        java.io.FileOutputStream out = new java.io.FileOutputStream(f);
        try { out.write(bs); } finally { out.close(); }
        return n;
    }

    public static String[] names(Context c) {
        File[] fs = dir(c).listFiles();
        if (fs == null) return new String[0];
        List<String> r = new ArrayList<String>();
        for (File f : fs) if (f.isFile() && f.getName().endsWith(".txt")) r.add(f.getName());
        java.util.Collections.sort(r);
        return r.toArray(new String[0]);
    }

    /** 0.69：给界面显示「按 GB18030 解码」，不再让人对着乱码猜 */
    public static String detectSaved(Context c, String name) {
        try {
            File f = new File(dir(c), safeName(name));
            if (!f.exists()) return "";
            java.io.FileInputStream in = new java.io.FileInputStream(f);
            try {
                byte[] b = new byte[(int) Math.min(f.length(), 65536L)];
                int r = in.read(b);
                return detect(r > 0 ? java.util.Arrays.copyOf(b, r) : new byte[0]);
            } finally { in.close(); }
        } catch (Throwable e) { return ""; }
    }

    public static String load(Context c, String name) throws Exception {
        File f = new File(dir(c), safeName(name));
        if (!f.exists()) return "";
        FileInputStream in = new FileInputStream(f);
        try { return readText(in); }
        finally { in.close(); }
    }

    public static boolean delete(Context c, String name) {
        File f = new File(dir(c), safeName(name));
        return f.exists() && f.delete();
    }

    public static String sizeNote(long bytes) {
        return bytes < 1024 ? bytes + " B"
             : bytes < 1024 * 1024 ? (bytes / 1024) + " KiB"
             : (bytes / 1024 / 1024) + " MiB";
    }

    /** 给界面展示的版权提示，不夸大 */
    public static String note() {
        return "导入的是作者自己选的本地 TXT，App 只存到本机 filesDir/library/，不联网、不上传、不统计。\n"
             + "App 不校验版权，请自行确认文本是公有领域原文；不含现代点校 / 注释 / 白话译文 / "
             + "出版社整理本。想读四大名著全书，可从中文维基文库、古登堡计划或公开精校古籍仓库"
             + "取一份公版 TXT，用这里的「＋ 导入本地 TXT 全文」选进来，即可自动分章离线阅读。";
    }

    /** 供 Activity 从 Uri 取显示名（不依赖特定 ROM） */
    public static String displayName(Context c, Uri u) {
        String s = u != null ? u.getLastPathSegment() : null;
        if (s == null || s.length() == 0) return "导入文本_" + System.currentTimeMillis() + ".txt";
        try { return java.net.URLDecoder.decode(s, "UTF-8"); }
        catch (Throwable e) { return s; }
    }
}

