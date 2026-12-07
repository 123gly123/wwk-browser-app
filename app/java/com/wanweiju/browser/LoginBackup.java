
package com.wanweiju.browser;

import android.content.Context;
import android.net.Uri;

import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 0.109：把「各个网站的登录」顺带导出进 .wwjbackup。
 *
 * 真因（为什么以前没有）：1.00 的备份只收 shared_prefs 的原始 XML，头注释里明确
 * 「不导出 Cookie / WebView 数据库」；0.73 的开发者面板也只「只读当前页 Cookie，
 * 不导出、不写回」。Android WebView 的 CookieManager **没有列举所有域名的 API**，
 * getCookie(url) 必须传具体 URL，所以「各个网站的登录」不是顺手就能拿全。
 *
 * 这版办法（只用公开 API，不碰私有数据库结构）：
 *   ① flush() 把内存里的 Cookie 落到 WebView 私有库；
 *   ② 从三个来源凑出域名清单：浏览历史、站点权限里记过的 host、
 *      以及 WebView 的 Cookies 库文件里**明文 host_key 字节**（只用来取域名，不解析 SQLite）；
 *   ③ 对每个 host 分别问 getCookie("https://host") / getCookie("http://host")，
 *      有值就收一条；导入时逐条 setCookie + flush，立即生效。
 *
 * 如实边界：导出的是 **Cookie 会话**，不是明文账号密码；HttpOnly / 分区 Cookie 由
 * 系统 WebView 管理，公开 API 取不到；getCookie 返回的是 name=value 串、不含
 * Expires / Domain / Path / Secure 属性，导入后按目标 URL 重建，持久「记住作者」
 * 可能变成会话级；把 token 存在 localStorage / IndexedDB 的站点，还原后可能仍需重登。
 * Cookie 值只在内存里活到写进备份为止，不打印、不写 OpLog、不进日志、不上传。
 */
public final class LoginBackup {
    private LoginBackup() {}

    public static final String PREFIX = "@login\t";
    private static final Pattern HOST_OK = Pattern.compile(
            "^[a-z0-9](?:[a-z0-9.-]*[a-z0-9])?\\.[a-z]{2,24}$");
    /** SQLite 文件里 host_key 是明文 ASCII，扫出来只当域名候选，不解析页结构 */
    private static final Pattern HOST_IN_DB = Pattern.compile(
            "(?<![a-z0-9-])(?:\\.?[a-z0-9-]+\\.)+[a-z]{2,24}(?![a-z0-9-])");
    private static final Set<String> NOT_HOST = new HashSet<String>(java.util.Arrays.asList(
            "sqlite", "android", "webkit", "cookie", "table", "index", "create", "localhost",
            "example.com", "google.com", "gstatic.com", "schema", "version", "meta"));

    public static final class Row {
        public final String host, scheme, raw;
        public Row(String h, String s, String r) { host = h; scheme = s; raw = r; }
    }

    /** 纯字符串取 host：JVM 可跑，不依赖 android.net.Uri */
    public static String hostOf(String url) {
        if (url == null) return "";
        String s = url.trim().toLowerCase(Locale.US);
        int p = s.indexOf("://");
        if (p >= 0) s = s.substring(p + 3);
        int slash = s.indexOf('/');
        if (slash >= 0) s = s.substring(0, slash);
        int at = s.lastIndexOf('@');
        if (at >= 0) s = s.substring(at + 1);
        int colon = s.indexOf(':');
        if (colon >= 0) s = s.substring(0, colon);
        if (s.startsWith(".")) s = s.substring(1);
        return s;
    }

    public static boolean validHost(String h) {
        return h != null && h.length() <= 253 && HOST_OK.matcher(h).matches()
                && !NOT_HOST.contains(h) && h.indexOf("..") < 0;
    }

    /** 从 Cookies 库字节里扫明文域名候选；扫不到就返回空，不影响主流程 */
    public static List<String> hostsFromDbBytes(byte[] db) {
        List<String> out = new ArrayList<String>();
        if (db == null || db.length == 0) return out;
        String s;
        try { s = new String(db, "ISO-8859-1"); } catch (Exception e) { return out; }
        Matcher m = HOST_IN_DB.matcher(s.toLowerCase(Locale.US));
        while (m.find()) {
            String h = m.group().startsWith(".") ? m.group().substring(1) : m.group();
            if (validHost(h) && !out.contains(h)) out.add(h);
        }
        return out;
    }

    /** 三来源合并去重排序；纯函数，JVM 真跑 */
    public static List<String> collectHosts(List<String> historyUrls,
                                            List<String> permKeys, byte[] dbBytes) {
        LinkedHashSet<String> set = new LinkedHashSet<String>();
        if (historyUrls != null) for (String u : historyUrls) {
            String h = hostOf(u);
            if (validHost(h)) set.add(h);
        }
        if (permKeys != null) for (String k : permKeys) {
            if (k == null) continue;
            int bar = k.indexOf('|');
            String h = bar > 0 ? k.substring(0, bar) : k;
            if (validHost(h)) set.add(h);
        }
        for (String h : hostsFromDbBytes(dbBytes)) if (validHost(h)) set.add(h);
        List<String> out = new ArrayList<String>(set);
        Collections.sort(out);
        return out;
    }

    /** 序列化一行：@login\t<host>\t<https|http>\t<base64(cookie 串)> */
    public static String encodeRow(Row r) {
        return PREFIX + r.host + "\t" + r.scheme + "\t" + Backup.b64e(utf8(r.raw));
    }

    /** 反序列化并严格校验：非法 host / scheme / Base64 一律抛，绝不写进 CookieManager */
    public static Row decodeRow(String line) throws Exception {
        if (line == null || !line.startsWith(PREFIX))
            throw new Exception("不是登录段行");
        String[] x = line.substring(PREFIX.length()).split("\t", -1);
        if (x.length != 3) throw new Exception("登录段字段数不对");
        String h = x[0].trim().toLowerCase(Locale.US);
        if (!validHost(h)) throw new Exception("登录段里有非法域名");
        if (!"https".equals(x[1]) && !"http".equals(x[1]))
            throw new Exception("登录段里有非法协议");
        String raw = new String(Backup.b64d(x[2]), "UTF-8");
        if (raw.length() == 0) throw new Exception("登录段 Cookie 是空的");
        return new Row(h, x[1], raw);
    }

    public static boolean isLoginLine(String line) {
        return line != null && line.startsWith(PREFIX);
    }

    /** 只列域名，绝不列 Cookie 值；给用户看、写进备份头、进提示都用它 */
    public static String hostSummary(List<Row> rows) {
        LinkedHashSet<String> hs = new LinkedHashSet<String>();
        if (rows != null) for (Row r : rows) hs.add(r.host);
        List<String> l = new ArrayList<String>(hs);
        Collections.sort(l);
        StringBuilder b = new StringBuilder();
        for (String h : l) { if (b.length() > 0) b.append(','); b.append(h); }
        return b.toString();
    }

    private static byte[] utf8(String s) {
        try { return s.getBytes("UTF-8"); } catch (Exception e) { return new byte[0]; }
    }

    /* ---------------- Android 侧：公开 CookieManager API ---------------- */

    /** 找 WebView 的 Cookies 库文件（只为主机名候选，不解析、不修改） */
    private static File cookieDb(Context c) {
        try {
            File base = c.getFilesDir().getParentFile();
            File[] tops = { new File(base, "app_webview"), new File(base, "databases"),
                            new File(base, "webview") };
            for (File top : tops) {
                if (top == null || !top.isDirectory()) continue;
                File[] fs = top.listFiles();
                if (fs == null) continue;
                for (File f : fs) {
                    String n = f.getName().toLowerCase(Locale.US);
                    if (f.isFile() && (n.equals("cookies")
                            || n.equals("webviewcookieschromium.db"))) return f;
                    if (f.isDirectory() && n.equals("default")) {
                        File d = new File(f, "Cookies");
                        if (d.isFile()) return d;
                    }
                }
            }
        } catch (Throwable ignore) {}
        return null;
    }

    private static byte[] dbBytes(Context c) {
        File f = cookieDb(c);
        if (f == null || !f.isFile()) return new byte[0];
        try { return Backup.readAll(f); } catch (Throwable e) { return new byte[0]; }
    }

    /** 导出：flush → 凑域名 → 逐域问 CookieManager，返回可直接写进 payload 的行 */
    public static List<Row> exportLogin(Context c) {
        List<Row> rows = new ArrayList<Row>();
        try {
            android.webkit.CookieManager cm = android.webkit.CookieManager.getInstance();
            try { android.webkit.CookieManager.class.getMethod("flush").invoke(cm); }
            catch (Throwable ignore) {}
            List<String> hist = new ArrayList<String>();
            try {
                for (Prefs.Entry e : Prefs.history(c)) if (e != null) hist.add(e.url);
            } catch (Throwable ignore) {}
            List<String> perms = new ArrayList<String>();
            try {
                java.util.Map<String, ?> all = c.getSharedPreferences("wwj_siteperms",
                        Context.MODE_PRIVATE).getAll();
                perms.addAll(all.keySet());
            } catch (Throwable ignore) {}
            List<String> hosts = collectHosts(hist, perms, dbBytes(c));
            for (String h : hosts) {
                for (String scheme : new String[] { "https", "http" }) {
                    try {
                        String raw = cm.getCookie(scheme + "://" + h);
                        if (raw != null && raw.length() > 0)
                            rows.add(new Row(h, scheme, raw));
                    } catch (Throwable ignore) {}
                }
            }
        } catch (Throwable ignore) {}
        return rows;
    }

    /** 导入：逐条 setCookie + flush；失败如实报，不影响已经还原好的设置 */
    public static String restoreLogin(Context c, List<Row> rows) {
        int n = 0, fail = 0;
        try {
            android.webkit.CookieManager cm = android.webkit.CookieManager.getInstance();
            try { cm.setAcceptCookie(true); } catch (Throwable ignore) {}
            for (Row r : rows) {
                try { cm.setCookie(r.scheme + "://" + r.host, r.raw); n++; }
                catch (Throwable e) { fail++; }
            }
            try { android.webkit.CookieManager.class.getMethod("flush").invoke(cm); }
            catch (Throwable ignore) {}
        } catch (Throwable e) { return "登录还原失败：" + e.getClass().getSimpleName(); }
        java.util.Set<String> hs = new java.util.HashSet<String>();
        for (Row r : rows) hs.add(r.host);
        return "已还原 " + hs.size() + " 个站点的登录（" + n + " 条 Cookie 会话"
                + (fail > 0 ? "，" + fail + " 条写入失败" : "") + "）"
                + "\n下次打开这些站点通常不用重新登录；服务端校验设备或 token 轮换的站仍可能要求重登。";
    }

    /** SAF 之外的小工具：本机现在能导出几个站的登录（不取值，只数域名） */
    public static int localLoginCount(Context c) {
        return exportLogin(c).size();
    }

    public static String note() {
        return "导出的是各网站的登录会话（Cookie），不是明文账号密码；"
             + "拿到这份备份等于拿到这些站的登录态，别传到公开地方。"
             + "HttpOnly / 分区 Cookie 与 localStorage 里的 token 取不到，还原后可能仍需重登。";
    }

    /** 单测用：从备份 payload 里挑出登录行 */
    public static List<Row> parsePayload(byte[] payload) throws Exception {
        List<Row> out = new ArrayList<Row>();
        String s = new String(payload, "UTF-8");
        for (String line : s.split("\n")) {
            if (line.length() == 0) continue;
            if (isLoginLine(line)) out.add(decodeRow(line));
        }
        return out;
    }

    /** 供 Backup 写头部：域名清单，不含任何 Cookie 值 */
    public static String hostsField(List<Row> rows) { return hostSummary(rows); }
}

