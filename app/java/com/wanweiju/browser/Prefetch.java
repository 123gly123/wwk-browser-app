
package com.wanweiju.browser;

import java.net.URL;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** 0.27：同域链接抽取，供 WarmConn 预取（纯 Java，可单测） */
public final class Prefetch {
    private Prefetch() {}
    private static final Pattern HREF = Pattern.compile(
        "(?is)<a\\b[^>]*?href\\s*=\\s*[\"']([^\"']+)[\"']");
    private static final Pattern BAD = Pattern.compile(
        "(?i)(javascript:|mailto:|tel:|#|/login|/logout|/signin|/register|/download|\\.apk|\\.zip|\\.pdf|\\.mp4)");

    /** 取同域、看起来是内容页的 http(s) 链接，最多 max 条 */
    public static String[] sameHostLinks(String html, String base, int max) {
        Set<String> out = new LinkedHashSet<String>();
        if (html == null || base == null || max <= 0) return new String[0];
        String bh;
        try { bh = new URL(base).getHost(); } catch (Throwable e) { return new String[0]; }
        Matcher m = HREF.matcher(html);
        while (m.find() && out.size() < max) {
            String h = m.group(1).trim();
            if (BAD.matcher(h).find()) continue;
            String u;
            try { u = new URL(new URL(base), h).toString(); } catch (Throwable e) { continue; }
            String q = u.split("#")[0];
            if (!q.startsWith("http")) continue;
            String host;
            try { host = new URL(q).getHost(); } catch (Throwable e) { continue; }
            if (!host.equalsIgnoreCase(bh)) continue;      // 只预取同域，不外发
            if (q.length() > 300) continue;
            if (q.equals(base) || q.equals(base.split("#")[0])) continue;   // 不预取自己
            out.add(q);
        }
        List<String> r = new ArrayList<String>(out);
        return r.toArray(new String[r.size()]);
    }

    /** 0.92：Pro 开且开了「同域预取更积极」→ 16 条，否则保持 8 条 */
    public static int count(String html, String base) {
        int max = 8;
        try { max = ProConfig.prefetchMax(); } catch (Throwable ignore) {}
        return sameHostLinks(html, base, max).length;
    }
}

