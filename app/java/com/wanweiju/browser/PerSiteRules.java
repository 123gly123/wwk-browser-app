
package com.wanweiju.browser;

import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

/**
 * 0.44：「禁止此网页下载 APK，禁止此网页弹到另一个网页」。
 *
 * 关键在于**粒度是当前网页（域名），不是全局开关** ——
 * 全局禁跳转会重演 0.38 的老毛病（Windy / B 站打不开、点不动），
 * 所以规则只挂在用户主动勾选的那个 host 上，别的站一个都不受影响。
 *
 * 两条规则：
 *   APK   = 该网页触发的 APK / XAPK / APKS 下载一律不交给系统下载器
 *   POPUP = 该网页的弹窗 / 新窗口 / target=_blank / window.open 一律拦
 *
 * 「弹到另一个网页」的口径写清楚：**只拦弹出来的新窗口与自动打开**，
 * 用户在本标签里主动点链接跳到别的站仍放行 —— 否则就是把浏览器改成不能上网。
 *
 * 纯 Java、无 SDK 依赖、可 JVM 单测。持久化由 Prefs 存序列化串。
 */
public final class PerSiteRules {
    private PerSiteRules() {}

    public static final int APK   = 1;
    public static final int POPUP = 2;

    private static final LinkedHashMap<String, Integer> RULES = new LinkedHashMap<String, Integer>();
    private static volatile int blockedApk = 0, blockedPopup = 0;

    /** host 规范化：小写、去端口、去末尾点；URL 也接受 */
    public static String host(String urlOrHost) {
        if (urlOrHost == null) return "";
        String s = urlOrHost.trim().toLowerCase(Locale.US);
        if (s.length() == 0) return "";
        if (s.contains("://")) {
            int p = s.indexOf("://") + 3;
            int e = s.indexOf('/', p);
            s = e > p ? s.substring(p, e) : s.substring(p);
            int q = s.indexOf('?'); if (q > 0) s = s.substring(0, q);
            int h = s.indexOf('#'); if (h > 0) s = s.substring(0, h);
            int at = s.lastIndexOf('@'); if (at >= 0) s = s.substring(at + 1);
        } else {
            int slash = s.indexOf('/'); if (slash > 0) s = s.substring(0, slash);
        }
        int c = s.indexOf(':'); if (c > 0) s = s.substring(0, c);
        while (s.endsWith(".")) s = s.substring(0, s.length() - 1);
        // www. 与裸域视为同一个网页，避免用户在 www.x.com 设了规则、
        // 跳到 x.com 就失效（m. / api. 等真实子域保留，不误合并）。
        if (s.startsWith("www.")) s = s.substring(4);
        return s;
    }

    public static void clear() { synchronized (RULES) { RULES.clear(); } blockedApk = 0; blockedPopup = 0; }

    /** 序列化："host|flags;host|flags"，无特殊字符 */
    public static String serialize() {
        StringBuilder b = new StringBuilder();
        synchronized (RULES) {
            for (Map.Entry<String, Integer> e : RULES.entrySet()) {
                if (e.getValue() == 0) continue;
                if (b.length() > 0) b.append(';');
                b.append(e.getKey()).append('|').append(e.getValue());
            }
        }
        return b.toString();
    }

    public static int load(String saved) {
        clear();
        if (saved == null || saved.trim().length() == 0) return 0;
        int n = 0;
        for (String part : saved.split(";")) {
            int bar = part.indexOf('|');
            if (bar <= 0) continue;
            String h = host(part.substring(0, bar));
            if (h.length() == 0) continue;
            int f;
            try { f = Integer.parseInt(part.substring(bar + 1).trim()); } catch (Throwable e) { continue; }
            if (f <= 0) continue;
            synchronized (RULES) { RULES.put(h, f & (APK | POPUP)); }
            n++;
        }
        return n;
    }

    public static int flags(String urlOrHost) {
        String h = host(urlOrHost);
        if (h.length() == 0) return 0;
        synchronized (RULES) {
            Integer f = RULES.get(h);
            return f == null ? 0 : f;
        }
    }
    public static boolean has(String urlOrHost, int mask) { return (flags(urlOrHost) & mask) != 0; }
    public static boolean blockApk(String urlOrHost) { return has(urlOrHost, APK); }
    public static boolean blockPopup(String urlOrHost) { return has(urlOrHost, POPUP); }

    public static void set(String urlOrHost, int mask, boolean on) {
        String h = host(urlOrHost);
        if (h.length() == 0) return;
        synchronized (RULES) {
            int f = RULES.containsKey(h) ? RULES.get(h) : 0;
            f = on ? (f | mask) : (f & ~mask);
            if (f == 0) RULES.remove(h); else RULES.put(h, f);
        }
    }
    public static void remove(String urlOrHost) {
        String h = host(urlOrHost);
        if (h.length() == 0) return;
        synchronized (RULES) { RULES.remove(h); }
    }

    public static int count() { synchronized (RULES) { return RULES.size(); } }

    public static int blockedApk() { return blockedApk; }
    public static int blockedPopup() { return blockedPopup; }
    public static void noteApk() { blockedApk++; }
    public static void notePopup() { blockedPopup++; }

    /**
     * 是不是 APK 类下载：按 URL 路径、MIME、Content-Disposition 三处判定，
     * 改后缀 / 带查询串 / 服务器乱报 MIME 都认得出来。
     */
    public static boolean isApk(String url, String mime, String disposition) {
        String u = url == null ? "" : url.toLowerCase(Locale.US);
        int q = u.indexOf('?'); String path = q > 0 ? u.substring(0, q) : u;
        int h = u.indexOf('#'); if (h > 0 && h < path.length()) path = path.substring(0, h);
        if (path.endsWith(".apk") || path.endsWith(".xapk") || path.endsWith(".apks")
                || path.contains(".apk?") || path.contains(".apk/")) return true;
        String m = mime == null ? "" : mime.toLowerCase(Locale.US);
        if (m.contains("vnd.android.package-archive") || m.contains("application/apk")) return true;
        String d = disposition == null ? "" : disposition.toLowerCase(Locale.US);
        return d.contains(".apk\"") || d.contains(".apk'") || d.contains("filename=.apk")
            || d.contains(".xapk") || d.contains(".apks");
    }

    /** 目标是「另一个网页」：跨域 http(s)，不含同站、about / data / javascript / 下载 */
    public static boolean crossSite(String from, String to) {
        if (to == null) return false;
        String low = to.toLowerCase(Locale.US);
        if (!low.startsWith("http://") && !low.startsWith("https://")) return false;
        String a = host(from), b = host(to);
        if (a.length() == 0 || b.length() == 0) return false;
        return !a.equals(b);
    }

    public static String note() {
        return "按站点规则 " + count() + " 个 · 本会话拦 APK " + blockedApk
             + " 次 / 弹窗 " + blockedPopup + " 次\n"
             + "只作用于勾选的域名；本标签里主动点链接跳别的站仍放行，"
             + "拦的是弹出来的新窗口与自动打开，不会把浏览器改成不能上网。";
    }
}

