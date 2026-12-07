
package com.wanweiju.browser;

import java.net.URLEncoder;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 0.13 覆盖扩容层：从「开放网页 URL 清单」发现更多网址，再交给自研抓取器
 * 自己抓、自己解析、自己写 SQLite 倒排索引。
 *
 * 划清边界（很重要）：
 *   - 这里只借一份 **URL 清单**（哪些网页存在），不借任何搜索排序、不借摘要、
 *     不借内容、不调用搜索 API。
 *   - 抓页面 / 抽正文 / 分词 / 倒排 / BM25 / 排序 / 渲染，全部还是 App 自己写。
 *   - 索引库仍然是这台手机一条条攒出来的，不是别人的机房。
 *
 * 源是开放的网页索引清单（Common Crawl CDX / Wayback CDX），不是搜索引擎结果页。
 * 设置里可换成作者自己的 {q} 清单源，也可全删空退回纯本地。
 *
 * 诚实边界：手机存不下全网，发现到的 URL 也只是「候选」，能不能入库取决于
 * 这一轮抓不抓得动。Common Crawl / Wayback 在国内常连不上，失败会如实返回 0 条，
 * 不装作成功，也不偷偷改去调搜索引擎。
 */
public final class Discover {
    private Discover() {}

    /** {q} = 查询词（会 URL 编码）。可配置为任意返回 URL 列表的开放清单。 */
    public static final String[] DEFAULT_SOURCES = {
        "https://index.commoncrawl.org/CC-MAIN-2025-33-index?url=*" + "{q}"
            + "*&output=json&filter=status:200&filter=mime:text/html&collapse=urlkey&limit=120",
        "https://web.archive.org/cdx/search/cdx?url=*" + "{q}"
            + "*&output=json&filter=statuscode:200&filter=mimetype:text/html&collapse=urlkey&limit=80&fl=original"
    };

    public static final class Out {
        public final List<String> urls = new ArrayList<String>();
        public int okSources = 0, triedSources = 0;
        public String note = "";
    }

    private static final Pattern JSON_URL = Pattern.compile(
        "(?i)\"url\"\\s*:\\s*\"(https?://[^\"\\s]+)\"");
    private static final Pattern BARE_URL = Pattern.compile(
        "(?i)https?://[a-z0-9\\-._~%:/?#\\[\\]@!$&'()*+,;=]+", Pattern.CASE_INSENSITIVE);
    private static final Pattern ORIGINAL = Pattern.compile(
        "(?i)\"?(https?://[^\"\\s,]+)\"?");

    /** 自写解析：JSON 的 url 字段 / CDX 的 original 列 / 裸链接，全都能吃 */
    public static List<String> urlsFrom(String body, int limit) {
        List<String> out = new ArrayList<String>();
        if (body == null || body.length() == 0) return out;
        Set<String> seen = new HashSet<String>();
        // ① JSON 字段
        Matcher j = JSON_URL.matcher(body);
        while (j.find() && out.size() < limit) if (seen.add(j.group(1))) out.add(j.group(1));
        // ② CDX / 纯文本里的裸链接
        Matcher b = BARE_URL.matcher(body);
        while (b.find() && out.size() < limit) {
            String u = b.group().replaceAll("[),;]+$", "");
            if (seen.add(u)) out.add(u);
        }
        // ③ 最后一兜：CDX fl=original 每行第一个字符串
        if (out.isEmpty()) {
            Matcher o = ORIGINAL.matcher(body);
            while (o.find() && out.size() < limit) if (seen.add(o.group(1))) out.add(o.group(1));
        }
        return clean(out);
    }

    private static List<String> clean(List<String> in) {
        List<String> out = new ArrayList<String>();
        for (String u : in) {
            if (u == null) continue;
            String x = u.trim().replace("\\u0026", "&").replace("\\/", "/");
            if (!x.startsWith("http")) continue;
            // 排除清单服务自己的链接 / 明显非网页
            String low = x.toLowerCase(Locale.US);
            if (low.contains("commoncrawl.org") || low.contains("web.archive.org/cdx")) continue;
            if (low.endsWith(".jpg") || low.endsWith(".png") || low.endsWith(".gif")
                || low.endsWith(".pdf") || low.endsWith(".zip") || low.endsWith(".apk")) continue;
            if (x.length() > 500) continue;
            out.add(x);
        }
        return out;
    }

    /** 并行取开放清单 → 自己解析 URL → 去重。总闸 6 秒。 */
    public static Out query(final String q, List<String> templates) {
        final Out out = new Out();
        final List<String> srcs = new ArrayList<String>();
        if (templates != null) for (String s : templates)
            if (s != null && s.trim().length() > 0) srcs.add(s.trim());
        if (srcs.isEmpty()) for (String s : DEFAULT_SOURCES) srcs.add(s);
        out.triedSources = srcs.size();

        final CountDownLatch latch = new CountDownLatch(srcs.size());
        final List<String> bucket = Collections.synchronizedList(new ArrayList<String>());
        final int[] ok = { 0 };
        for (int i = 0; i < srcs.size(); i++) {
            final String tpl = srcs.get(i);
            new Thread(new Runnable() {
                public void run() {
                    try {
                        String u = tpl.replace("{q}", URLEncoder.encode(q, "UTF-8"));
                        String body = Net.getText(u);
                        List<String> got = urlsFrom(body, 150);
                        if (!got.isEmpty()) { synchronized (ok) { ok[0]++; } bucket.addAll(got); }
                    } catch (Throwable ignore) {}
                    finally { latch.countDown(); }
                }
            }, "wwj-discover").start();
        }
        try { latch.await(6, TimeUnit.SECONDS); } catch (InterruptedException ignore) {}
        out.okSources = ok[0];

        Set<String> seen = new HashSet<String>();
        for (String u : bucket) {
            String c = Dns.cleanUrl(u);           // 清单里也可能带搜索域污染
            if (c == null) c = u;
            if (!seen.add(OwnSearch.canon(c))) continue;
            out.urls.add(c);
            if (out.urls.size() >= 120) break;
        }
        if (out.urls.isEmpty())
            out.note = "开放清单这一轮没返回可用 URL（源被墙 / 限流 / 查询词太窄），本地自研索引不受影响。";
        else
            out.note = "发现 " + out.urls.size() + " 个候选网址，正在交给自研抓取器逐条抓回并写入本机索引。";
        return out;
    }
}

