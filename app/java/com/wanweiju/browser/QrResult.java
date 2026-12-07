
package com.wanweiju.browser;

import java.util.Locale;

/**
 * 0.120：扫出来之后怎么分发 —— URL 就打开网页，文本就直接显示。
 *
 * 纯函数、不碰 Android，JVM 可真跑。判定刻意保守：宁可把可疑串当文本显示，
 * 也不擅自把一段文字拼成网址打开（避免误导航 / 打开恶意 scheme）。
 */
public final class QrResult {
    private QrResult() {}

    public static final int TEXT = 0, URL = 1;

    /** 是不是一个能当网页打开的 http(s) 地址。 */
    public static boolean isUrl(String s) {
        if (s == null) return false;
        String t = s.trim();
        if (t.length() == 0 || t.length() > 4096) return false;
        String low = t.toLowerCase(Locale.US);
        if (low.startsWith("http://") || low.startsWith("https://")) {
            // 至少要有主机名，且中间不能有空格 / 换行
            if (low.indexOf(' ') >= 0 || low.indexOf('\n') >= 0 || low.indexOf('\r') >= 0) return false;
            int hostStart = low.indexOf("://") + 3;
            return low.length() > hostStart + 2;
        }
        if (low.startsWith("www.")) return noSpace(low) && low.length() > 6;
        // github.com/xxx、example.org:8080/a 这种省略协议的域名
        if (low.indexOf("://") >= 0 || low.indexOf(' ') >= 0) return false;
        int slash = low.indexOf('/');
        String host = slash > 0 ? low.substring(0, slash) : low;
        int colon = host.indexOf(':');
        if (colon > 0) host = host.substring(0, colon);
        if (host.indexOf('.') <= 0 || host.endsWith(".")) return false;
        for (int i = 0; i < host.length(); i++) {
            char c = host.charAt(i);
            if (!((c >= 'a' && c <= 'z') || (c >= '0' && c <= '9') || c == '.' || c == '-')) return false;
        }
        return true;
    }

    private static boolean noSpace(String s) {
        return s.indexOf(' ') < 0 && s.indexOf('\n') < 0 && s.indexOf('\r') < 0;
    }

    public static int kind(String s) { return isUrl(s) ? URL : TEXT; }

    /** 省略协议的补 https://；已经是完整 URL 的原样返回。 */
    public static String normalize(String s) {
        if (s == null) return "";
        String t = s.trim();
        if (!isUrl(t)) return t;
        String low = t.toLowerCase(Locale.US);
        if (low.startsWith("http://") || low.startsWith("https://")) return t;
        return "https://" + t;
    }

    /** 文本结果的一行摘要（列表里用），不截断正文。 */
    public static String summary(String s) {
        if (s == null) return "";
        String t = s.replace('\n', ' ').replace('\r', ' ').trim();
        return t.length() <= 60 ? t : t.substring(0, 60) + "…";
    }

    public static String note() {
        return "0.120：扫码结果按内容分发。http(s) / www. / 域名形式判为 URL，"
             + "补 https:// 后在浏览器里打开那个网页；其余（中文句子、WiFi 串、数字、乱码）"
             + "按文本原样显示，可复制、可继续扫，不擅自拼网址、不执行任何脚本。";
    }
}

