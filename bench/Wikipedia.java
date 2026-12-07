package com.wanweiju.browser;

import java.net.URLEncoder;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 0.15：搜索时顺带把维基百科词条接进来。
 *
 * 之前维基百科只在「内容站表 / 网址大全 / 官网表」里躺着，搜东西时最多混在
 * 网页分区里当一条普通链接。这版做成：每次搜索（混合 / 仅第三方模式）**并行**
 * 查中文 + 英文维基百科，给一张「词条卡」（标题 + 摘要 + 来源），其余候选作为
 * WEB 结果并入统一排序，每条标语言与来源。
 *
 * 用维基媒体官方公开 MediaWiki API（不是搜索 API、不是索引库）：
 *   action=query&generator=search&prop=extracts|info&exintro&explaintext&inprop=url
 * 取回来的 JSON **自己解析**：自写对象扫描器 + 字段抽取 + Unicode 转义解码，
 * 不依赖 org.json（android.jar 里的 stub 在 JVM 单测会炸）。
 *
 * 诚实边界：
 *  - 这一路会把查询词发给 zh/en.wikipedia.org；纯自研 / 仅本地模式**不启用**，
 *    保持「零第三方」承诺（那两个模式里维基仍可通过已入库的本地索引出现）。
 *  - wikipedia.org 在国内常连不上，两路都失败会如实写明，绝不阻塞主检索、
 *    不装作成功、也不偷偷改去调别家搜索。
 *  - 摘要是维基原文的 intro 纯文本，自己截断，不改写、不生成。
 */
public final class Wikipedia {
    private Wikipedia() {}

    private static final String[] LANGS = { "zh", "en" };
    /** 0.16 并发端点数：REST summary + zh api + en api + zh 搜索页 HTML */
    public static final int ENDPOINT_COUNT = 4;

    public static String summaryUrl(String term) {
        try {
            return "https://zh.wikipedia.org/api/rest_v1/page/summary/"
                    + java.net.URLEncoder.encode(term, "UTF-8");
        } catch (Exception e) { return "https://zh.wikipedia.org/"; }
    }
    public static String searchUrl(String term) {
        try {
            return "https://zh.wikipedia.org/w/index.php?search="
                    + java.net.URLEncoder.encode(term, "UTF-8");
        } catch (Exception e) { return "https://zh.wikipedia.org/"; }
    }

    public static final class Hit {
        public String title, url, snippet, lang;
        public Hit(String t, String u, String s, String l) {
            title = t; url = u; snippet = s; lang = l;
        }
    }
    public static final class Card {
        public String title = "", extract = "", url = "", lang = "";
        public boolean ok() { return title.length() > 0 && url.length() > 0; }
    }
    public static final class Out {
        public final Card card = new Card();
        public final List<Hit> hits = new ArrayList<Hit>();
        public int okLangs = 0, okEndpoints = 0;
        /** 连不上时给用户的可点搜索页（不装作成功） */
        public String fallbackUrl = "";
        public String term = "";
        public String note = "";
    }

    /**
     * 0.16：修「维基百科跑哪去了」。
     * 旧版只有 zh/en 两个 api.php 端点、单路 5 秒、还拿整句
     * 「为什么会出现彩虹」去查，国内直连又常挂 → 截图里只剩一句「连不上」。
     *
     * 现在四路并发（都用核心词「彩虹」）：
     *   ① zh REST summary  /api/rest_v1/page/summary/彩虹   —— 最轻，直接出词条卡
     *   ② zh api.php generator=search
     *   ③ en api.php generator=search
     *   ④ zh 搜索页 HTML /w/index.php?search=彩虹            —— 自己抽 /wiki/ 链接兜底
     * 单路 7 秒、总闸 8 秒；任一路成功就有结果。
     */
    public static Out query(final String q) {
        final String term = Query.core(q);
        final Out out = new Out();
        out.term = term;
        out.fallbackUrl = searchUrl(term);

        final int N = ENDPOINT_COUNT;
        final CountDownLatch latch = new CountDownLatch(N);
        final List<Hit> bucket = Collections.synchronizedList(new ArrayList<Hit>());
        final int[] ok = { 0 };
        final java.util.Set<String> okLang = Collections.synchronizedSet(new java.util.HashSet<String>());

        // ① zh REST summary
        start(latch, ok, "wwj-wiki-rest", new Runnable() { public void run() {
            try {
                String url = summaryUrl(term);
                String body = Util.decode(Net.fetch(url, 7000).data);
                Hit h = parseSummary(body, "zh");
                if (h != null && Query.relevant(term, h.title, h.snippet)) {
                    bucket.add(h); okLang.add("zh"); bump(ok);
                }
            } catch (Throwable ignore) {}
        }});
        // ② zh api.php
        start(latch, ok, "wwj-wiki-zh", new Runnable() { public void run() {
            try {
                String body = Util.decode(Net.fetch(apiUrl(term, "zh"), 7000).data);
                List<Hit> got = parseApi(body, "zh");
                if (!got.isEmpty()) { bucket.addAll(got); okLang.add("zh"); bump(ok); }
            } catch (Throwable ignore) {}
        }});
        // ③ en api.php
        start(latch, ok, "wwj-wiki-en", new Runnable() { public void run() {
            try {
                String body = Util.decode(Net.fetch(apiUrl(term, "en"), 7000).data);
                List<Hit> got = parseApi(body, "en");
                if (!got.isEmpty()) { bucket.addAll(got); okLang.add("en"); bump(ok); }
            } catch (Throwable ignore) {}
        }});
        // ④ zh 搜索页 HTML（自己解析，不依赖 API）
        start(latch, ok, "wwj-wiki-html", new Runnable() { public void run() {
            try {
                String body = Util.decode(Net.fetch(out.fallbackUrl, 7000).data);
                List<Hit> got = parseSearchHtml(body, "zh");
                if (!got.isEmpty()) { bucket.addAll(got); okLang.add("zh"); bump(ok); }
            } catch (Throwable ignore) {}
        }});

        try { latch.await(8, TimeUnit.SECONDS); } catch (InterruptedException ignore) {}
        out.okEndpoints = ok[0];
        out.okLangs = okLang.size();

        List<Hit> all;
        synchronized (bucket) { all = new ArrayList<Hit>(bucket); }
        // 只留与核心词相关的词条，避免拆字召回「为 / 甲骨文」
        List<Hit> rel = new ArrayList<Hit>();
        for (Hit h : all) if (Query.relevant(term, h.title, h.snippet)) rel.add(h);

        Hit zh = firstOf(rel, "zh"), en = firstOf(rel, "en");
        Hit main = zh != null ? zh : en;
        if (main != null) {
            out.card.title = main.title;
            out.card.extract = main.snippet;
            out.card.url = main.url;
            out.card.lang = main.lang;
        }
        java.util.Set<String> seen = new java.util.HashSet<String>();
        for (Hit h : rel) {
            String k = OwnSearch.canon(h.url);
            if (k.length() == 0 || !seen.add(k)) continue;
            out.hits.add(h);
            if (out.hits.size() >= 6) break;
        }
        if (!out.card.ok()) {
            out.note = "维基百科「" + term + "」这一轮没取到（4 个端点都没通，多为国内网络不可达）。"
                    + "下面给了可直接点开的维基搜索入口；主检索不受影响，也不会用别家结果冒充维基。";
        }
        return out;
    }

    private static void bump(int[] ok) { synchronized (ok) { ok[0]++; } }

    private static void start(final CountDownLatch latch, final int[] ok, String name, Runnable body) {
        new Thread(new Runnable() {
            public void run() {
                try { body.run(); } catch (Throwable ignore) {}
                finally { latch.countDown(); }
            }
        }, name).start();
    }

    /** REST summary 返回：{"title":"彩虹","extract":"...","content_urls":{"desktop":{"page":"https://..."}}} */
    public static Hit parseSummary(String body, String lang) {
        if (body == null || body.length() < 20) return null;
        String title = field(body, "title");
        String extract = clean(field(body, "extract"), 420);
        if (title.length() == 0 || extract.length() == 0) return null;   // 错误页也有 title，必须用 extract 判
        String url = field(body, "page");
        if (url.length() == 0 || !url.startsWith("http")) {
            try { url = "https://" + lang + ".wikipedia.org/wiki/"
                    + java.net.URLEncoder.encode(title.replace(' ', '_'), "UTF-8"); }
            catch (Exception e) { url = "https://" + lang + ".wikipedia.org/wiki/" + title; }
        }
        String cleanUrl = Dns.cleanUrl(url);
        if (cleanUrl != null) url = cleanUrl;
        return new Hit(title, url, extract, lang);
    }

    /** 维基搜索结果页里抽 /wiki/ 词条链接（API 全挂时的兜底） */
    public static List<Hit> parseSearchHtml(String html, String lang) {
        List<Hit> out = new ArrayList<Hit>();
        if (html == null || html.length() < 100) return out;
        java.util.regex.Matcher m = java.util.regex.Pattern.compile(
            "(?is)<a[^>]+href=[\"'](/wiki/[^\"'#?]+)[\"'][^>]*>(.*?)</a>").matcher(html);
        java.util.Set<String> seen = new java.util.HashSet<String>();
        while (m.find() && out.size() < 6) {
            String path = m.group(1);
            if (path.contains(":") || path.contains("Special") || path.contains("File")) continue;
            if (!seen.add(path)) continue;
            String title = clean(Util.strip(m.group(2)), 80);
            if (title.length() < 2) {
                try { title = java.net.URLDecoder.decode(path.substring(6).replace('_', ' '), "UTF-8"); }
                catch (Exception e) { continue; }
            }
            String url = "https://" + lang + ".wikipedia.org" + path;
            out.add(new Hit(title, url, "", lang));
        }
        return out;
    }

    private static Hit firstOf(List<Hit> all, String lang) {
        for (Hit h : all) if (h.lang.equals(lang)) return h;
        return null;
    }

    /** 官方公开 API；| 必须编码，formatversion=2 让 pages 变成数组更好解析 */
    public static String apiUrl(String q, String lang) {
        String enc;
        try { enc = URLEncoder.encode(q == null ? "" : q, "UTF-8"); }
        catch (Exception e) { enc = ""; }
        return "https://" + lang + ".wikipedia.org/w/api.php"
             + "?action=query&generator=search&gsrsearch=" + enc
             + "&gsrlimit=4&prop=extracts%7Cinfo&exintro&explaintext"
             + "&inprop=url&format=json&formatversion=2&redirects=1";
    }

    /* ==================== 自写 JSON 解析（不依赖 org.json） ==================== */

    private static final Pattern FIELD = Pattern.compile(
        "(?s)\"([a-zA-Z_]+)\"\\s*:\\s*\"((?:\\\\.|[^\"\\\\])*)\"");

    /** 解析 MediaWiki API 返回的 pages 数组 */
    public static List<Hit> parseApi(String body, String lang) {
        List<Hit> out = new ArrayList<Hit>();
        if (body == null || body.length() < 20) return out;
        for (String obj : pageObjects(body)) {
            String title = field(obj, "title");
            if (title.length() == 0) continue;
            // 消歧义页 / 列表页不作为主词条卡，但仍可作为候选
            String extract = clean(field(obj, "extract"), 420);
            String url = field(obj, "fullurl");
            if (url.length() == 0 || !url.startsWith("http")) {
                String slug;
                try { slug = URLEncoder.encode(title.replace(' ', '_'), "UTF-8"); }
                catch (Exception e) { slug = title.replace(' ', '_'); }
                url = "https://" + lang + ".wikipedia.org/wiki/" + slug;
            }
            String cleanUrl = Dns.cleanUrl(url);
            if (cleanUrl != null) url = cleanUrl;
            if (Guard.isAdResult(title, url, extract)) continue;
            out.add(new Hit(title, url, extract, lang));
            if (out.size() >= 4) break;
        }
        return out;
    }

    /**
     * 找出 JSON 里所有含 "pageid" 的对象：从 key 回溯到最近的 '{'，
     * 再用括号计数取完整对象（跳过字符串里的括号与转义引号）。
     * 比正则稳，extract 里出现 { } " 都不会切坏。
     */
    public static List<String> pageObjects(String body) {
        List<String> out = new ArrayList<String>();
        int i = 0;
        while ((i = body.indexOf("\"pageid\"", i)) >= 0) {
            int start = body.lastIndexOf('{', i);
            if (start < 0) { i += 8; continue; }
            int depth = 0, end = -1;
            boolean inStr = false, esc = false;
            int limit = Math.min(body.length(), start + 30000);
            for (int j = start; j < limit; j++) {
                char c = body.charAt(j);
                if (inStr) {
                    if (esc) esc = false;
                    else if (c == '\\') esc = true;
                    else if (c == '"') inStr = false;
                } else {
                    if (c == '"') inStr = true;
                    else if (c == '{') depth++;
                    else if (c == '}') { if (--depth == 0) { end = j + 1; break; } }
                }
            }
            if (end > start) { out.add(body.substring(start, end)); i = end; }
            else i += 8;
        }
        return out;
    }

    /** 取对象里某个字符串字段，含 Unicode 转义与常见 JSON 转义解码 */
    public static String field(String obj, String key) {
        Matcher m = FIELD.matcher(obj);
        while (m.find()) {
            if (!m.group(1).equals(key)) continue;
            return jsonString(m.group(2));
        }
        return "";
    }

    /** 解码 JSON 字符串转义；不抛异常，坏转义原样留着 */
    public static String jsonString(String s) {
        if (s == null || s.length() == 0) return "";
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c != '\\') { b.append(c); continue; }
            if (++i >= s.length()) { b.append('\\'); break; }
            char e = s.charAt(i);
            switch (e) {
                case 'n': b.append('\n'); break;
                case 'r': b.append('\r'); break;
                case 't': b.append('\t'); break;
                case 'b': b.append('\b'); break;
                case 'f': b.append('\f'); break;
                case '"': b.append('"'); break;
                case '\\': b.append('\\'); break;
                case '/': b.append('/'); break;
                case 'u':
                    if (i + 4 < s.length()) {
                        try {
                            b.append((char) Integer.parseInt(s.substring(i + 1, i + 5), 16));
                            i += 4;
                        } catch (Exception ignore) { b.append('u'); }
                    } else b.append('u');
                    break;
                default: b.append(e);
            }
        }
        return b.toString();
    }

    private static String clean(String s, int max) {
        if (s == null) return "";
        String t = s.replaceAll("\\s+", " ").trim();
        return t.length() > max ? t.substring(0, max) + "…" : t;
    }

    /** UI 用：语言标签 */
    public static String langName(String lang) {
        return "zh".equals(lang) ? "中文维基百科" : "英文维基百科";
    }
}
