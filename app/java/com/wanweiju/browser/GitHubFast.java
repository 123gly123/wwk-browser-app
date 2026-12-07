
package com.wanweiju.browser;

import java.net.*;
import java.util.*;

/**
 * 0.96：GitHub 下载专用优化。
 *
 * 真因：github.com 的 release / archive 链接会 302 到带时效签名的
 * objects.githubusercontent.com / release-assets.githubusercontent.com。
 * 旧链路每段都各自走一次 302，16 段就是 16 次往返 + 16 次签名校验；
 * 签名还可能在分段期间过期，导致个别段 403 → 整包重试，越下越慢。
 *
 * 做法：
 *  ① 先 resolve 一次拿到**最终 CDN 直链**，之后所有段都打这个 URL，省掉 N-1 次 302；
 *  ② codeload.github.com（zipball / tarball）实测不支持 Range → 直接单连接流式，
 *     不浪费一次 head 探测，也不假装并发；
 *  ③ 带 Accept: application/octet-stream，避免被当成网页返回；
 *  ④ 报告写明最终主机与省下的重定向次数，不谎称加速了多少。
 *
 * 如实边界：GitHub 的 CDN 是否按单 IP 总带宽限速由服务端决定，客户端突破不了；
 * 签名链接过期仍会 403，此时明确报错并提示重新点一次（会重新 resolve）。
 */
public final class GitHubFast {
    private GitHubFast() {}

    private static final String[] HOSTS = {
        "github.com", "www.github.com", "raw.githubusercontent.com",
        "objects.githubusercontent.com", "codeload.github.com",
        "release-assets.githubusercontent.com",
        "github-releases.githubusercontent.com", "avatars.githubusercontent.com"
    };

    public static boolean isGithub(String url) {
        try {
            String h = new URL(url).getHost().toLowerCase(Locale.US);
            for (String x : HOSTS) if (h.equals(x) || h.endsWith("." + x)) return true;
        } catch (Throwable ignore) {
            String low = url == null ? "" : url.toLowerCase(Locale.US);
            return low.contains("github.com") || low.contains("githubusercontent.com");
        }
        return false;
    }

    public static final class Resolved {
        public String url = "", host = "", note = "";
        public long total = -1;
        public boolean ranges, codeload;
        public int redirects;
    }

    /** 跟随重定向拿最终 URL；不下载正文（拿到头就断开）。 */
    public static Resolved resolve(String url) throws Exception {
        Resolved r = new Resolved();
        HttpURLConnection c = FastDownload.openPublic(url);
        try {
            c.setConnectTimeout(FastDownload.CONNECT_TIMEOUT);
            c.setReadTimeout(FastDownload.READ_TIMEOUT);
            c.setInstanceFollowRedirects(true);
            c.setRequestProperty("Accept", "application/octet-stream");
            String loc = url;
            for (int i = 0; i < 6; i++) {
                int code = c.getResponseCode();
                if (code == 301 || code == 302 || code == 303 || code == 307 || code == 308) {
                    String to = c.getHeaderField("Location");
                    if (to == null || to.length() == 0) break;
                    loc = new URL(new URL(loc), to).toString();
                    r.redirects++;
                    c.disconnect();
                    c = FastDownload.openPublic(loc);
                    c.setConnectTimeout(FastDownload.CONNECT_TIMEOUT);
                    c.setReadTimeout(FastDownload.READ_TIMEOUT);
                    c.setInstanceFollowRedirects(true);
                    c.setRequestProperty("Accept", "application/octet-stream");
                    continue;
                }
                if (code < 200 || code >= 300) throw new Exception("GitHub " + HttpStatus.message(code));
                break;
            }
            r.url = c.getURL().toString();
            try { r.host = new URL(r.url).getHost(); } catch (Throwable ignore) {}
            String cl = c.getHeaderField("Content-Length");
            try { if (cl != null) r.total = Long.parseLong(cl.trim()); } catch (Throwable ignore) {}
            String ar = c.getHeaderField("Accept-Ranges");
            r.ranges = ar != null && ar.toLowerCase(Locale.US).contains("bytes");
            r.codeload = r.host.toLowerCase(Locale.US).contains("codeload");
            if (r.codeload) r.ranges = false;   // 实测 archive 不支持 Range，不假装并发
            r.note = "GitHub 专用：已解析到 " + r.host + " · 省下 "
                   + (r.redirects > 0 ? r.redirects : 0) + " 次重定向（各段不再各自 302）"
                   + (r.codeload ? " · archive 不支持 Range，直接单连接" : "");
            return r;
        } finally { try { c.disconnect(); } catch (Throwable ignore) {} }
    }
}

