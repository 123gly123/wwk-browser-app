
package com.wanweiju.browser;

import android.content.Context;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;

/**
 * 0.65：四大名著不写进 APK，做成**可下载安装的插件**。
 *
 * 设计取向（如实）：
 *   · APK 本体不内置 270 万字全书 —— 当前环境拿不到可信的逐字节公版 TXT，
 *     把节选 / 白话缩写 / 网页摘要拼成「全文」是虚假宣传，所以不做；
 *   · 插件格式 .wwjbook = zip（manifest.json + book.txt），纯 Java 读写，JVM 可真跑；
 *   · 支持两种安装：① 选别人做好的 .wwjbook；② 直接选作者从国内站下载的 .txt，
 *     App 自动打包成插件，校验 SHA-256、记录字数与来源，不改动原文一个字；
 *   · 官方四个槽位（三国演义 / 水浒传 / 西游记 / 红楼梦）只登记「去哪下载」，
 *     不假装已经内置、不假装能自动抓取；
 *   · 插件只存 filesDir/wwjplugins/，不联网、不上传、不越权、不执行插件里的代码
 *     —— 插件是纯文本，不是可执行程序，没有反射、没有 dex 加载。
 */
public final class BookPlugin {
    private BookPlugin() {}

    public static final String FORMAT = "wwjbook/1";
    public static final String DIR = "wwjplugins";
    public static final String MANIFEST = "manifest.json";
    public static final String BOOK = "book.txt";
    /** 0.83：12 MiB → 64 MiB，官网源码级 TXT 能整份导入 */
    public static final int MAX_BYTES = 64 * 1024 * 1024;

    public static final class Meta {
        public final String id, title, author, source, full, sha256;
        public final long chars;
        Meta(String i, String t, String a, String s, String f, long c, String h) {
            id = i; title = t; author = a; source = s; full = f; chars = c; sha256 = h;
        }
        public String label() {
            return title + " · " + chars + " 字 · " + ("true".equals(full) ? "插件声明为全文" : "未声明全文");
        }
    }

    /** 官方槽位：只给国内可下载入口，不内置正文 */
    public static final String[][] SLOTS = {
        { "三国演义", "罗贯中", "https://gitee.com/onsour-llm/SiDaMingZhu/tree/master/src",
          "src/三国演义.txt（1.71 MB）· 码云 Gitee，下载需登录" },
        { "水浒传", "施耐庵", "https://www.sdmz.net/",
          "四大名著网 · 原文精校 · 全文在线阅读 / 也可在 Gitee 取 水浒全传.txt" },
        { "西游记", "吴承恩", "https://gitee.com/onsour-llm/SiDaMingZhu/tree/master/src",
          "src/西游记.txt · 码云 Gitee，下载需登录" },
        { "红楼梦", "曹雪芹", "https://www.sdmz.net/",
          "四大名著网 · 原文精校 · 全文在线阅读 / 也可在 Gitee 取 红楼梦.txt" }
    };

    public static String slotsText() {
        StringBuilder b = new StringBuilder();
        b.append("四大名著不写进 APK。插件就是**一份 TXT**：从下面国内站下载公版全文 TXT，")
         .append("回本页点「＋ 从本地安装」选它，App 自动登记字数 / 来源 / SHA-256，")
         .append("按回 / 章分章离线读。系统文本编辑器直接能打开 TXT，没有自研格式、不用解压。\n")
         .append("对话里另给一份《孙子兵法》全文 TXT 可直接试装。\n\n");
        for (String[] s : SLOTS)
            b.append("· 《").append(s[0]).append("》〔").append(s[1]).append("〕 ").append(s[2])
             .append("\n  ").append(s[3]).append('\n');
        b.append("\nApp 不代抓、不合并、不把白话缩写或出版社整理本当原文；")
         .append("插件里装的是作者自己选的 TXT，App 只校验、只存储、只显示。");
        return b.toString();
    }

    /* --------------------------------------------------------------- manifest 读写 */

    private static String esc(String s) {
        return s == null ? "" : s.replace("\\", "\\\\").replace("\"", "\\\"")
                .replace("\r", " ").replace("\n", " ");
    }

    private static String manifest(String id, String title, String author,
                                   String source, String full, long chars, String sha) {
        return "{\"format\":\"" + FORMAT + "\",\"id\":\"" + esc(id)
             + "\",\"title\":\"" + esc(title) + "\",\"author\":\"" + esc(author)
             + "\",\"source\":\"" + esc(source) + "\",\"full\":\"" + esc(full)
             + "\",\"chars\":" + chars + ",\"sha256\":\"" + esc(sha) + "\"}";
    }

    private static String field(String json, String key) {
        Matcher m = Pattern.compile("\"" + key + "\"\\s*:\\s*\"((?:\\\\.|[^\"\\\\])*)\"").matcher(json);
        if (!m.find()) return "";
        return m.group(1).replace("\\\"", "\"").replace("\\\\", "\\");
    }

    private static long numField(String json, String key) {
        Matcher m = Pattern.compile("\"" + key + "\"\\s*:\\s*(\\d+)").matcher(json);
        return m.find() ? Long.parseLong(m.group(1)) : 0;
    }

    public static String sha(byte[] b) {
        try {
            byte[] d = MessageDigest.getInstance("SHA-256").digest(b);
            StringBuilder s = new StringBuilder();
            for (byte v : d) s.append(String.format("%02x", v & 0xff));
            return s.toString();
        } catch (Throwable e) { return ""; }
    }

    private static String safeId(String s) {
        String r = (s == null ? "" : s).replaceAll("[^A-Za-z0-9_\\u4e00-\\u9fa5]", "_").trim();
        if (r.length() > 40) r = r.substring(0, 40);
        if (r.length() == 0) r = "plugin_" + System.currentTimeMillis();
        return r;
    }

    private static File dir(Context c) {
        File d = new File(c.getFilesDir(), DIR);
        if (!d.exists()) d.mkdirs();
        return d;
    }

    /* ------------------------------------------------- 纯 Java 打包 / 解包（JVM 可测） */

    /** 把一份正文打成 .wwjbook；与 install 用同一 manifest 结构，不依赖 Android */
    public static byte[] pack(String id, String title, String author,
                              String source, String full, String text) throws Exception {
        if (text == null || text.length() < 20) throw new Exception("正文太短，不像是一本书");
        byte[] bk = text.getBytes("UTF-8");
        if (bk.length > MAX_BYTES) throw new Exception("超过 64 MiB 上限");
        String mf = manifest(safeId(id), title, author, source, full, text.length(), sha(bk));
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        ZipOutputStream z = new ZipOutputStream(o);
        z.putNextEntry(new ZipEntry(MANIFEST)); z.write(mf.getBytes("UTF-8")); z.closeEntry();
        z.putNextEntry(new ZipEntry(BOOK)); z.write(bk); z.closeEntry();
        z.close();
        return o.toByteArray();
    }

    /** 解包：返回 {manifest.json, book.txt}；不校验格式签名，由 install 再判 */
    public static String[] unpack(byte[] raw) throws Exception {
        if (raw == null || !(raw.length > 4 && raw[0] == 'P' && raw[1] == 'K'))
            throw new Exception("不是 .wwjbook（zip）包");
        ZipInputStream zi = new ZipInputStream(new ByteArrayInputStream(raw));
        String mf = null, book = null;
        ZipEntry e;
        while ((e = zi.getNextEntry()) != null) {
            ByteArrayOutputStream part = new ByteArrayOutputStream();
            byte[] buf = new byte[8192]; int n;
            while ((n = zi.read(buf)) > 0) part.write(buf, 0, n);
            if (MANIFEST.equals(e.getName())) mf = new String(part.toByteArray(), "UTF-8");
            else if (BOOK.equals(e.getName())) book = new String(part.toByteArray(), "UTF-8");
            zi.closeEntry();
        }
        zi.close();
        if (mf == null || book == null) throw new Exception("包里缺 manifest.json 或 book.txt");
        if (!FORMAT.equals(field(mf, "format"))) throw new Exception("插件格式不匹配");
        return new String[] { mf, book };
    }

    /* ------------------------------------------------------------------- 安装 */

    /** 输入：.wwjbook（zip）或裸 TXT 的字节；返回 Meta，失败抛异常并写明原因 */
    public static Meta install(Context c, byte[] raw, String fileName) throws Exception {
        if (raw == null || raw.length == 0) throw new Exception("文件是空的");
        if (raw.length > MAX_BYTES) throw new Exception("超过 64 MiB 上限，请分卷或换小文件");

        String name = fileName == null ? "导入文本" : fileName;
        boolean isZip = raw.length > 4 && raw[0] == 'P' && raw[1] == 'K';
        String json = null, text;
        if (isZip) {
            ZipInputStream zi = new ZipInputStream(new ByteArrayInputStream(raw));
            ByteArrayOutputStream book = new ByteArrayOutputStream();
            ZipEntry e;
            while ((e = zi.getNextEntry()) != null) {
                ByteArrayOutputStream part = new ByteArrayOutputStream();
                byte[] buf = new byte[8192]; int n;
                while ((n = zi.read(buf)) > 0) part.write(buf, 0, n);
                if (MANIFEST.equals(e.getName())) json = new String(part.toByteArray(), "UTF-8");
                else if (BOOK.equals(e.getName())) book.write(part.toByteArray());
                zi.closeEntry();
            }
            zi.close();
            if (book.size() == 0) throw new Exception("插件包里没有 " + BOOK);
            text = new String(book.toByteArray(), "UTF-8");
        } else {
            text = LibraryImport.decode(raw);
        }
        if (text.length() < 20) throw new Exception("正文太短（不足 20 字），不像是一本书");

        String id, title, author, source, full;
        if (json != null) {
            if (!FORMAT.equals(field(json, "format")))
                throw new Exception("插件格式不匹配（需要 " + FORMAT + "）");
            id = safeId(field(json, "id"));
            title = field(json, "title");
            author = field(json, "author");
            source = field(json, "source");
            full = field(json, "full");
        } else {
            String base = name.replaceFirst("\\.(txt|wwjbook|TXT|WWJBOOK)$", "");
            id = safeId(base);
            title = base.length() == 0 ? "导入文本" : base;
            author = "由用户导入";
            source = "本地 TXT · 用户自行确认是公版原文";
            full = "unknown";
        }
        if (id.length() == 0) id = "plugin";
        if (title.length() == 0) title = id;

        byte[] bytes = text.getBytes("UTF-8");
        String digest = sha(bytes);
        String mf = manifest(id, title, author, source, full, text.length(), digest);
        File d = new File(dir(c), id);
        if (!d.exists() && !d.mkdirs()) throw new Exception("建插件目录失败");
        write(new File(d, MANIFEST), mf.getBytes("UTF-8"));
        write(new File(d, BOOK), bytes);
        return new Meta(id, title, author, source, full, text.length(), digest);
    }

    private static void write(File f, byte[] b) throws Exception {
        FileOutputStream o = new FileOutputStream(f);
        try { o.write(b); } finally { o.close(); }
    }

    /* -------------------------------------------------------------- 列表 / 读取 */

    public static List<Meta> list(Context c) {
        List<Meta> r = new ArrayList<Meta>();
        File[] ds = dir(c).listFiles();
        if (ds == null) return r;
        for (File d : ds) {
            File m = new File(d, MANIFEST);
            if (!d.isDirectory() || !m.exists()) continue;
            try {
                String j = new String(readAll(m), "UTF-8");
                r.add(new Meta(d.getName(), field(j, "title"), field(j, "author"),
                        field(j, "source"), field(j, "full"), numField(j, "chars"),
                        field(j, "sha256")));
            } catch (Throwable ignore) {}
        }
        Collections.sort(r, new java.util.Comparator<Meta>() {
            public int compare(Meta a, Meta b) { return a.title.compareTo(b.title); }
        });
        return r;
    }

    public static String load(Context c, String id) throws Exception {
        return new String(readAll(new File(new File(dir(c), safeId(id)), BOOK)), "UTF-8");
    }

    public static boolean remove(Context c, String id) {
        File d = new File(dir(c), safeId(id));
        if (!d.exists()) return false;
        File[] fs = d.listFiles();
        if (fs != null) for (File f : fs) f.delete();
        return d.delete();
    }

    private static byte[] readAll(File f) throws Exception {
        java.io.FileInputStream in = new java.io.FileInputStream(f);
        try {
            ByteArrayOutputStream o = new ByteArrayOutputStream();
            byte[] b = new byte[8192]; int n;
            while ((n = in.read(b)) > 0) o.write(b, 0, n);
            return o.toByteArray();
        } finally { in.close(); }
    }

    /** 把已装插件导出成 .wwjbook，发给别人也能装；逐字节带原文与 manifest */
    public static byte[] exportBytes(Context c, String id) throws Exception {
        File d = new File(dir(c), safeId(id));
        byte[] mf = readAll(new File(d, MANIFEST));
        byte[] bk = readAll(new File(d, BOOK));
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        ZipOutputStream z = new ZipOutputStream(o);
        z.putNextEntry(new ZipEntry(MANIFEST)); z.write(mf); z.closeEntry();
        z.putNextEntry(new ZipEntry(BOOK)); z.write(bk); z.closeEntry();
        z.close();
        return o.toByteArray();
    }

    /** 导出给别人：就是一份 UTF-8 带 BOM 的 TXT，系统直接能看，不包自研格式 */
    public static byte[] exportTxt(Context c, String id) throws Exception {
        byte[] body = load(c, id).getBytes("UTF-8");
        java.io.ByteArrayOutputStream o = new java.io.ByteArrayOutputStream();
        o.write(0xEF); o.write(0xBB); o.write(0xBF);
        o.write(body);
        return o.toByteArray();
    }

    /** 纯 Java 版（JVM 可测）：UTF-8 BOM + 原文，逐字不改 */
    public static byte[] exportTxtBytes(String text) throws Exception {
        byte[] body = text.getBytes("UTF-8");
        java.io.ByteArrayOutputStream o = new java.io.ByteArrayOutputStream();
        o.write(0xEF); o.write(0xBB); o.write(0xBF);
        o.write(body);
        return o.toByteArray();
    }

    /** 校验插件正文与登记 SHA 是否一致（防止中途被改坏） */
    public static boolean verify(Context c, Meta m) {
        try {
            return m.sha256.equalsIgnoreCase(sha(load(c, m.id).getBytes("UTF-8")));
        } catch (Throwable e) { return false; }
    }

    public static String note() {
        return "插件就是一份普通 TXT：系统文本编辑器、文件管理器、任意阅读器都能直接打开，"
             + "不产出自研容器、不用解压、不联网、不加载 dex、不反射、不执行任何代码。\n"
             + "安装时 App 只做三件事：读字节、算 SHA-256、存到本机 filesDir/wwjplugins/；"
             + "导出给别人也是同一份 TXT，原文一个字不改。\n"
             + "「full」字段是插件作者自己声明的，App 不替它背书；是不是真全文，"
             + "请以字数与正文为准，别只看标签。\n"
             + "版权由作者负责：只导入作者确认进入公有领域的古籍原文，"
             + "现代点校 / 注释 / 白话译文 / 出版社整理本可能另有版权。";
    }
}

