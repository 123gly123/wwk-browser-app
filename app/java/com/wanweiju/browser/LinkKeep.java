
package com.wanweiju.browser;

import android.content.Context;

import java.util.Calendar;
import java.util.Locale;
import java.util.TimeZone;

/**
 * 0.115：复制下载地址的保管时长，24 / 48 / 92 小时 / 一周可选，默认 24 小时。
 *
 * 必须先把一件事说清（用户给的 release-assets.githubusercontent.com 链接就是例子）：
 * 这类地址里的 `se` / `ske` / `jwt.exp` 是 **GitHub CDN 自己签的过期时间**，
 * 客户端改不了签名、续不了期、也不能把 1 小时的票变成 24 小时。
 * 用户感觉「复制的地址两小时就废了」，真因就在这里，不在剪贴板。
 *
 * App 能做到的、也确实做了的：
 *  ① 复制的地址按用户选的时长在本机保管，期间「再次复制」秒回，不用重新翻页面找链接；
 *  ② 复制时把链接解析一遍：带签名就明确写出「服务端签名 X 时过期」，并取
 *     min(本机保管到期, 服务端签名到期) 作为**真实可用截止时间**；
 *  ③ 到期后不假装地址还能用，提示回原站重新点下载（App 下载链路会重新 resolve
 *     到一条新的签名直链，见 GitHubFast）。
 *
 * 纯逻辑（解析 / 取小 / 过期判定）不碰 Android，JVM 单测可真跑。
 */
public final class LinkKeep {
    private LinkKeep() {}

    public static final int[] OPTIONS_HOURS = { 24, 48, 92, 168 };
    public static final int DEFAULT_HOURS = 24;
    public static final String PREF_HOURS = "linkKeepHours";
    public static final String PREF_URL = "linkKeepUrl";
    public static final String PREF_UNTIL = "linkKeepUntil";
    public static final String PREF_SOURCE = "linkKeepSource";

    public static boolean isOption(int h) {
        for (int x : OPTIONS_HOURS) if (x == h) return true;
        return false;
    }

    public static String hoursLabel(int h) {
        if (h == 168) return "一周（168 小时）";
        return h + " 小时";
    }

    public static int hours(Context c) {
        try {
            int h = Integer.parseInt(Prefs.raw(c, PREF_HOURS, String.valueOf(DEFAULT_HOURS)));
            return isOption(h) ? h : DEFAULT_HOURS;
        } catch (Throwable e) { return DEFAULT_HOURS; }
    }

    public static void setHours(Context c, int h) {
        Prefs.setRaw(c, PREF_HOURS, String.valueOf(isOption(h) ? h : DEFAULT_HOURS));
    }

    public static long keepUntilMs(long nowMs, int hours) {
        return nowMs + (long) hours * 3600L * 1000L;
    }

    /* -------------------- 服务端签名过期解析（纯逻辑） -------------------- */

    /** "2026-11-30T06:13:51Z" → epoch ms；解析不了返回 -1。 */
    public static long parseIsoUtc(String s) {
        if (s == null) return -1;
        try {
            String v = java.net.URLDecoder.decode(s, "UTF-8").trim();
            if (!v.matches("\\d{4}-\\d{2}-\\d{2}T\\d{2}:\\d{2}:\\d{2}(Z|\\.\\d+Z)")) return -1;
            int y = Integer.parseInt(v.substring(0, 4));
            int mo = Integer.parseInt(v.substring(5, 7));
            int d = Integer.parseInt(v.substring(8, 10));
            int h = Integer.parseInt(v.substring(11, 13));
            int mi = Integer.parseInt(v.substring(14, 16));
            int se = Integer.parseInt(v.substring(17, 19));
            Calendar c = Calendar.getInstance(TimeZone.getTimeZone("UTC"), Locale.US);
            c.clear();
            c.set(y, mo - 1, d, h, mi, se);
            return c.getTimeInMillis();
        } catch (Throwable e) { return -1; }
    }

    private static String query(String url, String key) {
        if (url == null) return "";
        int q = url.indexOf('?');
        String s = q >= 0 ? url.substring(q + 1) : url;
        for (String kv : s.split("&")) {
            int i = kv.indexOf('=');
            if (i <= 0) continue;
            if (kv.substring(0, i).equalsIgnoreCase(key)) {
                try { return java.net.URLDecoder.decode(kv.substring(i + 1), "UTF-8"); }
                catch (Throwable e) { return kv.substring(i + 1); }
            }
        }
        return "";
    }

    /** JWT 的 payload 是 base64url；只取 exp，不验签、不读其它字段。 */
    public static long jwtExpMs(String url) {
        String jwt = query(url, "jwt");
        if (jwt.length() == 0) return -1;
        try {
            String[] p = jwt.split("\\.");
            if (p.length < 2) return -1;
            String s = p[1].replace('-', '+').replace('_', '/');
            while (s.length() % 4 != 0) s += "=";
            StringBuilder bin = new StringBuilder();
            final String B64 = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/";
            for (int i = 0; i < s.length(); i += 4) {
                int n = 0, valid = 0;
                for (int k = 0; k < 4; k++) {
                    char ch = s.charAt(i + k);
                    int v = ch == '=' ? 0 : B64.indexOf(ch);
                    if (v < 0) return -1;
                    n = (n << 6) | v; valid += ch == '=' ? 0 : 1;
                }
                for (int k = 0; k < valid - 1; k++)
                    bin.append((char) ((n >> (16 - 8 * k)) & 0xff));
            }
            String payload = bin.toString();
            java.util.regex.Matcher m = java.util.regex.Pattern
                    .compile("\"exp\"\\s*:\\s*(\\d+)").matcher(payload);
            if (!m.find()) return -1;
            return Long.parseLong(m.group(1)) * 1000L;
        } catch (Throwable e) { return -1; }
    }

    /** 取 se / ske / expires / jwt.exp 里最早的那个；都不是签名参数就返回 -1。 */
    public static long serverExpiryMs(String url) {
        long best = -1;
        String[] iso = { query(url, "se"), query(url, "ske") };
        for (String v : iso) {
            long t = parseIsoUtc(v);
            if (t > 0 && (best < 0 || t < best)) best = t;
        }
        String ex = query(url, "expires");
        if (ex.length() > 0) {
            try {
                long t = Long.parseLong(ex.trim());
                if (t < 100000000000L) t *= 1000L;   // epoch 秒
                if (t > 0 && (best < 0 || t < best)) best = t;
            } catch (Throwable ignore) {}
        }
        long j = jwtExpMs(url);
        if (j > 0 && (best < 0 || j < best)) best = j;
        return best;
    }

    public static boolean isSigned(String url) {
        return AppDownload.isSignedUrl(url) || serverExpiryMs(url) > 0;
    }

    /** 真实可用截止 = min(本机保管到期, 服务端签名到期)。 */
    public static long effectiveExpiryMs(long keepUntil, long serverExpiry) {
        return serverExpiry > 0 ? Math.min(keepUntil, serverExpiry) : keepUntil;
    }

    public static boolean expired(long until, long now) { return until > 0 && now >= until; }

    /** UTC epoch → 北京时间「11-30 14:13」，自己算，不吃 SimpleDateFormat 时区坑。 */
    public static String beijing(long epochMs) {
        if (epochMs <= 0) return "—";
        Calendar c = Calendar.getInstance(TimeZone.getTimeZone("UTC"), Locale.US);
        c.setTimeInMillis(epochMs + 8L * 3600L * 1000L);
        return String.format(Locale.US, "%02d-%02d %02d:%02d",
                c.get(Calendar.MONTH) + 1, c.get(Calendar.DAY_OF_MONTH),
                c.get(Calendar.HOUR_OF_DAY), c.get(Calendar.MINUTE));
    }

    public static String remainText(long until, long now) {
        long left = until - now;
        if (left <= 0) return "已过期";
        long h = left / 3600000L, m = (left % 3600000L) / 60000L;
        return h > 0 ? h + " 小时 " + m + " 分" : m + " 分钟";
    }

    /* ------------------------------ 本机保管 ------------------------------ */

    /** 复制时调用：保存地址 + 到期，返回给用户看的如实提示。 */
    public static String copyAndSave(Context c, String url, String source, long now) {
        int h = hours(c);
        long keep = keepUntilMs(now, h);
        Prefs.setRaw(c, PREF_URL, url == null ? "" : url);
        Prefs.setRaw(c, PREF_UNTIL, String.valueOf(keep));
        Prefs.setRaw(c, PREF_SOURCE, source == null ? "" : source);
        return toast(c, url, keep, now);
    }

    public static String toast(Context c, String url, long keep, long now) {
        int h = hours(c);
        long srv = serverExpiryMs(url);
        String base = "已复制地址 · 本机保管 " + hoursLabel(h);
        if (srv > 0) {
            long eff = effectiveExpiryMs(keep, srv);
            return base + "；但这是带签名直链，服务端签名 " + beijing(srv)
                 + "（北京时间）到期，实际可用到 " + beijing(eff)
                 + "，到期请回原页重新点下载（不续签、不改签名）";
        }
        return base + "（可在设置里改 24 / 48 / 92 小时 / 一周）";
    }

    /** 「再次复制」：还在有效期就返回保管地址，否则返回空并提示重取。 */
    public static String cached(Context c, long now) {
        long until = 0;
        try { until = Long.parseLong(Prefs.raw(c, PREF_UNTIL, "0")); } catch (Throwable ignore) {}
        String u = Prefs.raw(c, PREF_URL, "");
        if (u.length() == 0 || expired(effectiveExpiryMs(until, serverExpiryMs(u)), now)) return "";
        return u;
    }

    public static String statusText(Context c, long now) {
        String u = Prefs.raw(c, PREF_URL, "");
        if (u.length() == 0) return "还没复制过下载地址";
        long until = 0;
        try { until = Long.parseLong(Prefs.raw(c, PREF_UNTIL, "0")); } catch (Throwable ignore) {}
        long eff = effectiveExpiryMs(until, serverExpiryMs(u));
        String tail = expired(eff, now) ? "已过期，请回原页重新点下载"
                : "剩余 " + remainText(eff, now) + "（截止 " + beijing(eff) + " 北京时间）";
        return "保管时长 " + hoursLabel(hours(c)) + " · " + tail;
    }

    public static String note() {
        return "0.115：复制下载地址可设 24 / 48 / 92 小时 / 一周（默认 24 小时）；"
             + "带 se / ske / jwt.exp 的签名直链会解析出服务端过期时间，"
             + "实际可用截止取两者较小值。客户端不续签、不改签名，过期提示回原页重取。";
    }
}

