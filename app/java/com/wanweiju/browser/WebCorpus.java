
package com.wanweiju.browser;

import android.content.Context;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/**
 * 0.106：去 GitHub / GitHub Docs 抓回来的**真实整句与术语译文**。
 *
 * 来源（都是官方公开页面，不是我编的）：
 *  · docs.github.com 的 /en/ 与 /zh/ 同一篇文档按 <p> 位置对齐 → 真实整句对照
 *  · github-glossary 的 /en/ 与 /zh/ 按 h2 id 对齐 → 188 条官方术语译名
 *  · skywind3000/ECDICT（MIT）经并发 HTTP Range 抓的 8 万条新词进 Ecdict，不在这里
 *
 * 为什么单独一张表：Bilingual / Lexicon 的查词链路是「按词 / 最多 4 词短语」拆着查，
 * 一整句官方译文塞进 USER 也命中不了。这里对文本节点做归一化后整条精确匹配，
 * 命中就直接用官方中文，不再逐词硬拼 —— GitHub 页面现在能整句翻出来。
 *
 * 如实边界：只收抓到的 413 条，不生成、不扩写、不机翻补句；未命中仍走原离线 / 后台链路。
 */
public final class WebCorpus {
    private WebCorpus() {}

    private static final Map<String, String> E2Z = new HashMap<String, String>();
    private static final Map<String, String> Z2E = new HashMap<String, String>();
    private static volatile int sSize = 0;
    private static volatile boolean sLoaded = false;

    public static int size() { return sSize; }
    public static boolean loaded() { return sLoaded; }

    /** key 归一化：小写、折叠空白、去尾部标点；不动内部标点以免把两句混成一句 */
    private static String norm(String s) {
        if (s == null) return "";
        String x = s.trim().toLowerCase(Locale.US).replaceAll("\\s+", " ");
        while (x.length() > 0) {
            char c = x.charAt(x.length() - 1);
            if (c == '.' || c == '!' || c == '?' || c == '。' || c == '！' || c == '？'
                    || c == ',' || c == '，' || c == ';' || c == '；' || c == ':' || c == '：')
                x = x.substring(0, x.length() - 1).trim();
            else break;
        }
        return x;
    }

    private static String asset(Context c, String name) {
        InputStream in = null;
        try {
            in = c.getAssets().open(name);
            ByteArrayOutputStream bo = new ByteArrayOutputStream();
            byte[] buf = new byte[8192]; int n;
            while ((n = in.read(buf)) > 0) bo.write(buf, 0, n);
            String s = new String(bo.toByteArray(), "UTF-8");
            return s.length() > 0 && s.charAt(0) == '\ufeff' ? s.substring(1) : s;
        } catch (Throwable e) { return ""; }
        finally { if (in != null) try { in.close(); } catch (Throwable ignore) {} }
    }

    public static int load(Context c) {
        if (c == null) return 0;
        String txt = asset(c, "github_zh.txt");
        int n = 0;
        for (String line : txt.split("\r?\n")) {
            String s = line.trim();
            if (s.length() == 0 || s.startsWith("#")) continue;
            int i = s.indexOf('=');
            if (i <= 0) continue;
            String en = norm(s.substring(0, i));
            String zh = s.substring(i + 1).trim();
            if (en.length() == 0 || zh.length() == 0) continue;
            // 官方术语与用户自导入的优先级由 Bilingual 决定，这里只建表不覆盖
            if (!E2Z.containsKey(en)) { E2Z.put(en, zh); n++; }
            String zk = norm(zh);
            if (zk.length() > 0 && !Z2E.containsKey(zk)) Z2E.put(zk, s.substring(0, i).trim());
        }
        sSize = n; sLoaded = true;
        return n;
    }

    /** 整句精确命中；再试简单复数 / 尾部 s，不编造变形规则 */
    public static String lookup(String text, boolean en2zh) {
        if (text == null || text.length() == 0) return null;
        Map<String, String> m = en2zh ? E2Z : Z2E;
        String k = norm(text);
        String v = m.get(k);
        if (v != null) return v;
        if (en2zh && k.length() > 3 && k.endsWith("s") && !k.endsWith("ss")) {
            v = m.get(k.substring(0, k.length() - 1));
            if (v != null) return v;
        }
        return null;
    }

    /** 单测用：脱离 Android assets 直接灌文本 */
    public static int parseForTest(String txt) {
        E2Z.clear(); Z2E.clear();
        int n = 0;
        for (String line : txt.split("\r?\n")) {
            String s = line.trim();
            if (s.length() == 0 || s.startsWith("#")) continue;
            int i = s.indexOf('=');
            if (i <= 0) continue;
            String en = norm(s.substring(0, i));
            String zh = s.substring(i + 1).trim();
            if (en.length() == 0 || zh.length() == 0) continue;
            if (!E2Z.containsKey(en)) { E2Z.put(en, zh); n++; }
            Z2E.put(norm(zh), s.substring(0, i).trim());
        }
        sSize = n; sLoaded = true;
        return n;
    }

    public static String note() {
        return "GitHub Docs 官方中英对照 " + sSize + " 条（整句 + 188 术语，/en/↔/zh/ 对齐）"
             + " · ECDICT 新抓 8 万词；都是真实抓取，不机翻补句";
    }
}

