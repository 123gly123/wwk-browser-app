
package com.wanweiju.browser;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * 0.58 HTML 仓库：把一个 .html/.htm 文件当成一个独立网页 App 来跑。
 *
 * 【最重要的边界】这里的所有规则与设置都**只属于这个 HTML 仓库自己**，
 * 和主浏览器完全隔离：
 *   · 不读 PerSiteRules（主网页「禁止此网页下载 APK / 禁止弹到另一个网页」）
 *   · 不读 Prefs 的广告 / 翻译 / DNS / 晚高峰 / 持续翻译 / 站点规则
 *   · 不注入翻译、广告隐藏、懒加载、点击安全等任何主网页脚本
 *   · 不复用主浏览器的 WebView 实例与 WebViewClient
 * 主网页里设了什么，HTML 仓库一律不受影响；反过来亦然。
 * 状态存在独立的 html_repo.txt，序列化格式自带版本头，JVM 可真跑。
 *
 * 规则位（每个仓库独立）：
 *   BLOCK_APK      禁止下载 APK / XAPK / APKS
 *   BLOCK_POPUP    禁止弹到另一个网页（window.open / target=_blank / 新窗口）
 *   BLOCK_EXTERNAL 禁止跳到外部 http(s) 域名（本仓库文件内的链接不受影响）
 *   OFFLINE        禁止本仓库联网（只允许 file:// / content:// / data: / blob:）
 *   ALLOW_DOWNLOAD 允许「在仓库里下载文件」（a[download] / blob: / data: / http(s)）
 *
 * 默认两个内置仓库由 HtmlRepoFiles 在首次启动时从 assets 拷入，只是示例，
 * 可任意改名 / 删除；用户导入的 HTML 走完全相同的路径。
 */
public final class HtmlRepo {
    private HtmlRepo() {}

    public static final int BLOCK_APK      = 1;
    public static final int BLOCK_POPUP    = 2;
    public static final int BLOCK_EXTERNAL = 4;
    public static final int OFFLINE        = 8;
    public static final int ALLOW_DOWNLOAD = 16;

    public static final int DEFAULT_FLAGS = ALLOW_DOWNLOAD;

    public static final String BUILTIN = "builtin", IMPORTED = "imported";

    public static class Item {
        public long id;
        public String name = "", path = "", origin = IMPORTED;
        public int flags = DEFAULT_FLAGS;
        /** 仓库自己的 WebView 设置，与主网页无关 */
        public boolean js = true, domStorage = true, fileAccess = true,
                       zoom = true, mixedContent = true;
        public long addedAt;
    }

    public final List<Item> items = new ArrayList<Item>();
    private long nextId = 1;

    private long id() { return nextId++; }

    public static HtmlRepo empty() { return new HtmlRepo(); }

    /** 内置两份示例的登记（真正的文件拷贝由 HtmlRepoFiles 做） */
    public static String[] builtinNames() {
        return new String[] { "APEX RACER 极限竞速", "云办公 · 网页版 Office 套件" };
    }
    public static String[] builtinAssets() {
        return new String[] { "htmlrepo/apex_racer.html", "htmlrepo/cloud_office.html" };
    }
    public static String[] builtinFiles() {
        return new String[] { "apex_racer.html", "cloud_office.html" };
    }

    public long add(String name, String path, String origin) {
        if (name == null || name.trim().length() == 0 || path == null || path.length() == 0) return -1;
        for (Item it : items) if (path.equals(it.path)) return it.id;   // 同文件不重复登记
        Item i = new Item();
        i.id = id(); i.name = name.trim(); i.path = path;
        i.origin = BUILTIN.equals(origin) ? BUILTIN : IMPORTED;
        i.flags = DEFAULT_FLAGS;
        i.addedAt = System.currentTimeMillis();
        items.add(i);
        return i.id;
    }

    public Item byId(long id) {
        for (Item i : items) if (i.id == id) return i;
        return null;
    }

    public boolean rename(long id, String name) {
        Item i = byId(id);
        if (i == null || name == null || name.trim().length() == 0) return false;
        i.name = name.trim();
        return true;
    }

    /** 删除仓库：连它的私有 HTML 文件一起删（这是仓库自己的文件，不是主网页数据） */
    public boolean remove(long id) {
        Item i = byId(id);
        if (i == null) return false;
        items.remove(i);
        return true;
    }

    public boolean has(long id, int mask) {
        Item i = byId(id);
        return i != null && (i.flags & mask) != 0;
    }
    public boolean setFlag(long id, int mask, boolean on) {
        Item i = byId(id);
        if (i == null) return false;
        i.flags = on ? (i.flags | mask) : (i.flags & ~mask);
        return true;
    }
    public int flags(long id) {
        Item i = byId(id);
        return i == null ? 0 : i.flags;
    }

    public int count() { return items.size(); }

    public static String flagLabel(int mask) {
        switch (mask) {
            case BLOCK_APK: return "禁止下载 APK";
            case BLOCK_POPUP: return "禁止弹到另一个网页";
            case BLOCK_EXTERNAL: return "禁止跳到外部网站";
            case OFFLINE: return "禁止联网（纯本地运行）";
            case ALLOW_DOWNLOAD: return "允许在仓库里下载文件";
            default: return "";
        }
    }
    public static int[] allFlags() {
        return new int[] { BLOCK_APK, BLOCK_POPUP, BLOCK_EXTERNAL, OFFLINE, ALLOW_DOWNLOAD };
    }

    /** 给人看的隔离说明，界面与日志都用它，不手写第二份 */
    public static String isolationNote() {
        return "这个仓库的规则与设置是独立的：主网页里设的「禁止 APK 下载 / 禁止弹跳」、"
             + "翻译、广告、DNS、加速等一律不影响这里；这里改的也不影响主网页。";
    }

    /* ------------------------------ 规则判定（纯逻辑） ------------------------------ */
    /** 是不是 APK 类下载：后缀 / MIME / Content-Disposition 三处，带查询串也认 */
    public static boolean isApk(String url, String mime, String disposition) {
        String u = url == null ? "" : url.toLowerCase(Locale.US);
        int q = u.indexOf('?'); String path = q > 0 ? u.substring(0, q) : u;
        int h = u.indexOf('#'); if (h > 0 && h < path.length()) path = path.substring(0, h);
        if (path.endsWith(".apk") || path.endsWith(".xapk") || path.endsWith(".apks")
                || path.contains(".apk/") || path.contains(".xapk/") || path.contains(".apks/"))
            return true;
        String m = mime == null ? "" : mime.toLowerCase(Locale.US);
        if (m.contains("vnd.android.package-archive") || m.contains("application/apk")) return true;
        String d = disposition == null ? "" : disposition.toLowerCase(Locale.US);
        return d.contains(".apk") || d.contains(".xapk") || d.contains(".apks");
    }

    /** 是不是要跳到「外部」http(s) 网站（file:// / content:// / data: / blob: 都不算外部） */
    public static boolean isExternal(String from, String to) {
        if (to == null) return false;
        String low = to.toLowerCase(Locale.US);
        if (!low.startsWith("http://") && !low.startsWith("https://")) return false;
        String a = host(from), b = host(to);
        if (b.length() == 0) return false;
        return !a.equals(b);
    }

    public static String host(String urlOrHost) {
        if (urlOrHost == null) return "";
        String s = urlOrHost.trim().toLowerCase(Locale.US);
        int p = s.indexOf("://");
        if (p >= 0) s = s.substring(p + 3);
        int cut = -1;
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '/' || c == '?' || c == '#') { cut = i; break; }
        }
        if (cut >= 0) s = s.substring(0, cut);
        int at = s.lastIndexOf('@'); if (at >= 0) s = s.substring(at + 1);
        int col = s.lastIndexOf(':');
        if (col > 0) {
            String port = s.substring(col + 1);
            if (port.matches("\\d+")) s = s.substring(0, col);
        }
        while (s.endsWith(".")) s = s.substring(0, s.length() - 1);
        if (s.startsWith("www.")) s = s.substring(4);
        return s;
    }

    /** 是不是浏览器内部地址（blob / data / about / javascript），没有可下载直链 */
    public static boolean isInternal(String url) {
        if (url == null) return true;
        String l = url.toLowerCase(Locale.US);
        return l.startsWith("blob:") || l.startsWith("data:") || l.startsWith("about:")
            || l.startsWith("javascript:") || l.startsWith("content:") || l.startsWith("file:");
    }

    /* ------------------------------ 持久化 ------------------------------ */
    public String serialize() {
        StringBuilder b = new StringBuilder("WWJ_HTML_REPO_1\n");
        b.append("N\t").append(nextId).append('\n');
        for (Item i : items)
            b.append("I\t").append(i.id).append('\t').append(esc(i.name)).append('\t')
             .append(esc(i.path)).append('\t').append(esc(i.origin)).append('\t')
             .append(i.flags).append('\t')
             .append(i.js ? 1 : 0).append(i.domStorage ? 1 : 0)
             .append(i.fileAccess ? 1 : 0).append(i.zoom ? 1 : 0)
             .append(i.mixedContent ? 1 : 0).append('\t')
             .append(i.addedAt).append('\n');
        return b.toString();
    }

    public static HtmlRepo parse(String s) {
        HtmlRepo d = empty();
        if (s == null || !s.startsWith("WWJ_HTML_REPO_1")) return d;
        for (String line : s.split("\n")) {
            String[] f = line.split("\t", -1);
            try {
                if (f[0].equals("N") && f.length > 1) d.nextId = Long.parseLong(f[1]);
                else if (f[0].equals("I") && f.length >= 8) {
                    Item i = new Item();
                    i.id = Long.parseLong(f[1]);
                    i.name = unesc(f[2]); i.path = unesc(f[3]); i.origin = unesc(f[4]);
                    i.flags = Integer.parseInt(f[5]);
                    String bits = f[6];
                    i.js          = bits.length() > 0 && bits.charAt(0) == '1';
                    i.domStorage  = bits.length() > 1 && bits.charAt(1) == '1';
                    i.fileAccess  = bits.length() > 2 && bits.charAt(2) == '1';
                    i.zoom        = bits.length() > 3 && bits.charAt(3) == '1';
                    i.mixedContent= bits.length() > 4 && bits.charAt(4) == '1';
                    i.addedAt = Long.parseLong(f[7]);
                    d.items.add(i);
                }
            } catch (Throwable ignore) { /* 坏行跳过，不让整份库打不开 */ }
        }
        if (d.nextId < 1) d.nextId = 1;
        return d;
    }

    private static String esc(String s) {
        if (s == null) return "";
        return s.replace("\\", "\\\\").replace("\t", "\\t")
                .replace("\n", "\\n").replace("\r", "\\r");
    }
    private static String unesc(String s) {
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '\\' && i + 1 < s.length()) {
                char n = s.charAt(++i);
                if (n == 't') b.append('\t');
                else if (n == 'n') b.append('\n');
                else if (n == 'r') b.append('\r');
                else b.append(n);
            } else b.append(c);
        }
        return b.toString();
    }
}

