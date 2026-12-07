
package com.wanweiju.browser;

import android.content.Context;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * 0.71：阅读插件 —— 词典从 GitHub 拉，**不写进 APK**。
 *
 * 如实定位：
 *   · 插件就是一份纯 TXT（英文<TAB>音标<TAB>中文释义<TAB>星级），系统文本编辑器能直接打开；
 *     交付时带 UTF-8 BOM 并附一份 GB18030 备用版，避免预览器把 UTF-8 当 GBK 读成乱码；
 *     不是自研二进制格式，不加载 dex、不反射、不执行插件里的任何代码；
 *   · 词库来源 GitHub cd155/collins-vocabulary @master（上游 ECDICT，MIT 许可），
 *     运行时可点「从 GitHub 拉取」下载到本机；APK 里只有**读取与查词的代码**，没有词库数据；
 *   · 提供的是**词典注释**（逐词释义），不是整句机器翻译，不假装能神经翻译；
 *     中文原文没有英译中词条时明确写「中文原文无需英译中」；
 *   · 拉不到就写明失败原因（超时 / 403 / 需登录 / 跨域），不假装已经安装。
 */
public final class ReadPlugin {
    private ReadPlugin() {}

    public static final String DIR = "readplugins";
    /** 0.83：词库 8 MiB → 32 MiB（仍不写死 UTF-8） */
    public static final int MAX_BYTES = 32 * 1024 * 1024;

    /** GitHub 上的公开词库；jsDelivr 为 CDN 镜像，raw 为备用。都是 MIT 上游数据。 */
    public static final String[][] GITHUB_SOURCES = {
        { "柯林斯五星（630 词）", "https://cdn.jsdelivr.net/gh/cd155/collins-vocabulary@master/lists/collins_5_star.txt" },
        { "柯林斯四星（1009 词）", "https://cdn.jsdelivr.net/gh/cd155/collins-vocabulary@master/lists/collins_4_star.txt" },
        { "柯林斯三星（1418 词）", "https://cdn.jsdelivr.net/gh/cd155/collins-vocabulary@master/lists/collins_3_star.txt" },
        { "柯林斯二星（3036 词）", "https://cdn.jsdelivr.net/gh/cd155/collins-vocabulary@master/lists/collins_2_star.txt" },
        { "柯林斯一星（7540 词）", "https://cdn.jsdelivr.net/gh/cd155/collins-vocabulary@master/lists/collins_1_star.txt" },
        { "ECDICT mini（54 条，带音标）", "https://cdn.jsdelivr.net/gh/skywind3000/ECDICT@master/ecdict.mini.csv" }
    };

    public static final String SOURCE_NOTE =
          "来源：GitHub cd155/collins-vocabulary @master（13,633 词），上游 skywind3000/ECDICT（MIT 许可）。\n"
        + "词库不在 APK 里，装到本机 filesDir/readplugins/ 后才生效；只做离线查词，不上传任何内容。";

    public static final class Entry {
        public final String word, phonetic, translation;
        public final int stars;
        Entry(String w, String p, String t, int s) { word = w; phonetic = p; translation = t; stars = s; }
    }

    /** 解析后的只读词典：大小写不敏感，长词优先在注释里排前 */
    public static final class Dict {
        public final List<Entry> entries;
        private final Map<String, String> map;
        Dict(List<Entry> e, Map<String, String> m) { entries = e; map = m; }
        public int size() { return map.size(); }
        /** 去掉首尾标点再查，避免 "world." 查不到 world */
        public String lookup(String w) {
            if (w == null) return "";
            String k = w.toLowerCase(Locale.US).replaceAll("^[^a-zA-Z']+|[^a-zA-Z']+$", "");
            if (k.length() == 0) return "";
            String v = map.get(k);
            return v == null ? "" : v;
        }
        /**
         * 给一段英文做**词典注释**：列出命中的实词与释义，不是整句翻译。
         * 只挑长度 >=3、去重、最多 max 条；中文原文返回空串。
         */
        public String gloss(String paragraph, int max) {
            if (paragraph == null || paragraph.length() == 0) return "";
            if (chineseRatio(paragraph) > 0.30) return "";
            LinkedHashMap<String, String> hit = new LinkedHashMap<String, String>();
            for (String tok : paragraph.split("[^a-zA-Z']+")) {
                if (tok.length() < 3) continue;
                String v = lookup(tok);
                if (v.length() == 0) continue;
                String k = tok.toLowerCase(Locale.US);
                if (!hit.containsKey(k)) hit.put(k, truncate(v, 40));
                if (hit.size() >= Math.max(1, max)) break;
            }
            if (hit.isEmpty()) return "";
            StringBuilder b = new StringBuilder();
            for (Map.Entry<String, String> e : hit.entrySet()) {
                if (b.length() > 0) b.append("；");
                b.append(e.getKey()).append(' ').append(e.getValue());
            }
            return b.toString();
        }
        /** 段落对照：原文 + 一行词典注释。中文原文原样返回，不伪造译文 */
        public String annotate(String paragraph, int max) {
            String g = gloss(paragraph, max);
            if (g.length() == 0) return paragraph;
            return paragraph + "\n    〔词典注释〕" + g;
        }
    }

    public static double chineseRatio(String s) {
        if (s == null || s.length() == 0) return 0;
        int n = Math.min(s.length(), 2000), c = 0;
        for (int i = 0; i < n; i++) if (s.charAt(i) >= 0x4E00 && s.charAt(i) <= 0x9FFF) c++;
        return (double) c / n;
    }

    private static String truncate(String s, int n) {
        String t = s.replace('\n', ' ').replace('\r', ' ').trim();
        return t.length() <= n ? t : t.substring(0, n) + "…";
    }

    /** 解析插件 TXT；兼容 # 注释、4 列制表符、以及 ECDICT mini.csv 的 CSV 头 */
    public static Dict parse(String text) {
        // 0.72：UTF-8 BOM 版被某些读取器连 BOM 一起传进来时，先剥掉，
        // 否则第一行注释不会被跳过（虽不影响词条数，但口径要干净）。
        if (text != null && text.length() > 0 && text.charAt(0) == '\uFEFF')
            text = text.substring(1);
        Map<String, String> map = new HashMap<String, String>();
        List<Entry> es = new ArrayList<Entry>();
        if (text == null) return new Dict(es, map);
        boolean csv = text.startsWith("word,phonetic");
        for (String ln : text.split("\n")) {
            ln = ln.trim();
            if (ln.length() == 0 || ln.startsWith("#")) continue;
            if (csv && ln.startsWith("word,")) continue;
            String w, ph, tr;
            int stars = 0;
            if (csv) {
                // ecdict.mini.csv：引号里可能含换行，这里只取单行可用部分，不假装能解析完整 CSV
                String[] p = ln.split(",", 5);
                if (p.length < 4) continue;
                w = p[0].replace("\"", "").trim();
                ph = p[1].replace("\"", "").trim();
                tr = p[3].replace("\"", "").replace("\\n", " ").trim();
            } else {
                String[] p = ln.split("\t", 4);
                if (p.length < 3) continue;
                w = p[0].trim(); ph = p[1].trim();
                tr = p[2].trim();
                if (p.length > 3) { try { stars = Integer.parseInt(p[3].trim()); } catch (Throwable ignore) {} }
            }
            if (w.length() == 0 || tr.length() == 0) continue;
            es.add(new Entry(w, ph, tr, stars));
            String k = w.toLowerCase(Locale.US);
            if (!map.containsKey(k)) map.put(k, truncate(tr, 120));
        }
        return new Dict(es, map);
    }

    /** 合并所有已安装插件，后装的覆盖先装的同名词 */
    public static Dict active(Context c) {
        Map<String, String> map = new HashMap<String, String>();
        List<Entry> es = new ArrayList<Entry>();
        for (File f : files(c)) {
            try {
                // 0.72：不写死 UTF-8，BOM / UTF-8 / GB18030 / Big5 都自动识别
                String t = LibraryImport.decodeSmart(Util.all(f, MAX_BYTES)).text;
                Dict d = parse(t);
                for (Entry e : d.entries) {
                    String k = e.word.toLowerCase(Locale.US);
                    if (!map.containsKey(k)) es.add(e);
                    map.put(k, truncate(e.translation, 120));
                }
            } catch (Throwable ignore) {}
        }
        return new Dict(es, map);
    }

    public static List<File> files(Context c) {
        File d = dir(c);
        File[] fs = d.listFiles();
        List<File> r = new ArrayList<File>();
        if (fs != null) for (File f : fs) if (f.isFile() && f.getName().endsWith(".txt")) r.add(f);
        Collections.sort(r);
        return r;
    }

    public static File dir(Context c) {
        File d = new File(c.getFilesDir(), DIR);
        if (!d.exists()) d.mkdirs();
        return d;
    }

    /** 安装：纯文本落盘，不改动原文一个字节；返回条目数 */
    public static int install(Context c, String name, byte[] data) throws Exception {
        if (data == null || data.length == 0) throw new Exception("插件是空的");
        if (data.length > MAX_BYTES) throw new Exception("词库超过 32 MiB，请拆分后再装");
        String n = MusicFiles.safeName(name == null ? "dict.txt" : name);
        if (!n.endsWith(".txt")) n = n + ".txt";
        File out = new File(dir(c), n);
        FileOutputStream o = new FileOutputStream(out);
        try { o.write(data); } finally { Util.close(o); }
        return parse(LibraryImport.decodeSmart(data).text).size();
    }

    public static boolean remove(Context c, File f) {
        try { return f != null && f.delete(); } catch (Throwable e) { return false; }
    }

    /** 运行时从 GitHub 拉词库到本机；失败抛带原因的异常，不假装成功 */
    public static byte[] fetch(String url, int timeoutMs) throws Exception {
        if (url == null || !url.startsWith("https://")) throw new Exception("只接受 https:// 的公开地址");
        HttpURLConnection conn = null;
        InputStream in = null;
        try {
            conn = (HttpURLConnection) new URL(url).openConnection();
            conn.setConnectTimeout(timeoutMs);
            conn.setReadTimeout(timeoutMs);
            conn.setRequestProperty("User-Agent", "WanWeiJuBrowser/0.71 (offline dictionary plugin)");
            conn.setInstanceFollowRedirects(true);
            int code = conn.getResponseCode();
            if (code != 200) throw new Exception(HttpStatus.message(code)
                    + (code == 403 ? "\n该地址拒绝访问，可改用本地导入。" : ""));
            in = conn.getInputStream();
            java.io.ByteArrayOutputStream bo = new java.io.ByteArrayOutputStream();
            byte[] b = new byte[16384]; int n, total = 0;
            while ((n = in.read(b)) > 0) {
                total += n;
                if (total > MAX_BYTES) throw new Exception("词库超过 32 MiB，已中止");
                bo.write(b, 0, n);
            }
            byte[] data = bo.toByteArray();
            if (data.length == 0) throw new Exception("拉回来是空文件");
            return data;
        } catch (java.net.SocketTimeoutException e) {
            throw new Exception("连接超时：该 GitHub 镜像在当前网络下不可达，请改用本地导入");
        } finally {
            Util.close(in);
            if (conn != null) try { conn.disconnect(); } catch (Throwable ignore) {}
        }
    }
}

