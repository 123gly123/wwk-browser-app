
package com.wanweiju.browser;

import java.net.URLDecoder;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 0.14：修截图里的 intent://www.uc.cn/... 报 -10。
 *
 * 夸克 / UC / 百度网盘 / 淘宝这类分享链接是 Android 的 intent: URI，
 * 它不是网页，WebView 加载必然 ERROR_UNSUPPORTED_SCHEME(-10)。
 * QQ 浏览器 / Chrome 的做法不是「拦掉」，而是：
 *   ① 从 intent 里把 fallback 的真实 http(s) 地址解出来，直接打开网页；
 *   ② 解不出来才交给系统 Intent 唤起对应 App。
 *
 * 两种常见形态都支持：
 *   A. query 形式（截图就是这个）：
 *      intent://www.uc.cn/xxx?src_ch=kk&action=open_url&url=https%3A%2F%2Fwww.myquark.cn%2F...
 *   B. #Intent 形式：
 *      intent://...#Intent;package=com.ucmobile;S.browser_fallback_url=https%3A%2F%2F...;end
 *
 * 只做 URL 解码与查参，不起 Activity、不联网、不依赖任何第三方 SDK。
 */
public final class IntentUrl {
    private IntentUrl() {}

    private static final Pattern HTTP = Pattern.compile(
        "(?i)https?://[^\\s\"'<>\\\\]+");
    private static final Pattern FALLBACK_KEYS = Pattern.compile(
        "(?i)(?:^|[?&;#])(?:url|u|target|link|browser_fallback_url|fallback_url|"
      + "S\\.browser_fallback_url|load_url|web_url|share_url|jump_url)=([^&;#\\s]*)");

    /** 是不是「非网页 scheme」，需要走这套解析 */
    public static boolean isAppScheme(String raw) {
        if (raw == null) return false;
        String t = raw.trim().toLowerCase(Locale.US);
        if (t.startsWith("http://") || t.startsWith("https://") || t.startsWith("file://")
            || t.startsWith("about:") || t.startsWith("data:") || t.startsWith("javascript:")
            || t.startsWith("content://")) return false;
        return t.contains(":");
    }

    /**
     * 从任意非网页 URI 里解出真实 http(s) 地址。
     * 解不出返回 null（调用方再决定交给系统 App 还是提示）。
     */
    public static String resolve(String raw) {
        if (raw == null || raw.length() == 0) return null;
        String s = raw.trim();
        if (!isAppScheme(s)) {
            // 已经是网页，也顺手做一次解码解包（?url= 包裹的普通链接）
            return unwrapHttp(s);
        }
        // ① 显式 fallback 参数优先（可能是多重编码）
        Matcher m = FALLBACK_KEYS.matcher(s);
        while (m.find()) {
            String v = deepDecode(m.group(1), 3);
            String u = firstHttp(v);
            if (u != null) return sanitize(u);
        }
        // ② 整个串深解码后再找 http（有些分享把整条 intent 再编一层）
        String all = deepDecode(s, 3);
        String u = firstHttp(all);
        if (u != null) return sanitize(u);
        return null;
    }

    /** 普通 http 链接里若带 ?url= / ?u= 包裹，也解出内层真实地址 */
    private static String unwrapHttp(String s) {
        Matcher m = FALLBACK_KEYS.matcher(s);
        while (m.find()) {
            String v = deepDecode(m.group(1), 3);
            if (v.startsWith("http://") || v.startsWith("https://")) return sanitize(v);
        }
        return s;
    }

    /** 多重 URL 解码（%252F → %2F → /），最多 n 层；不抛异常 */
    public static String deepDecode(String s, int n) {
        if (s == null) return "";
        String cur = s;
        for (int i = 0; i < n; i++) {
            String next;
            try { next = URLDecoder.decode(cur, "UTF-8"); }
            catch (Throwable e) { break; }
            if (next.equals(cur)) break;
            cur = next;
        }
        // Android 的 intent #Intent 段里常用 S.xxx= 与 ;end，分号不是 URL 的一部分
        return cur;
    }

    private static String firstHttp(String s) {
        if (s == null || s.length() == 0) return null;
        Matcher m = HTTP.matcher(s);
        if (!m.find()) return null;
        String u = m.group();
        // 截掉 intent 自己的尾部标记
        int cut = u.indexOf(";end");
        if (cut > 0) u = u.substring(0, cut);
        cut = u.indexOf("#Intent");
        if (cut > 0) u = u.substring(0, cut);
        return u;
    }

    /** 去掉末尾标点 / 引号，并剥掉 DNS 搜索域污染 */
    private static String sanitize(String u) {
        String x = u.trim();
        while (x.length() > 0) {
            char c = x.charAt(x.length() - 1);
            if (c == '.' || c == ',' || c == ';' || c == ')' || c == ']' || c == '\''
                || c == '"' || c == '\\' || c == '&') x = x.substring(0, x.length() - 1);
            else break;
        }
        String clean = Dns.cleanUrl(x);
        return clean == null ? x : clean;
    }

    /** 给错误页看的短说明 */
    public static String describe(String raw) {
        if (raw == null) return "";
        String t = raw.trim().toLowerCase(Locale.US);
        if (t.startsWith("intent:")) return "UC / 夸克 / 网盘分享的 intent 链接";
        if (t.startsWith("android-app:")) return "唤起 App 的 android-app 链接";
        if (t.startsWith("market:")) return "应用商店链接";
        if (t.startsWith("weixin:") || t.startsWith("alipays:") || t.startsWith("mqq"))
            return "唤起微信 / 支付宝 / QQ 的链接";
        if (t.startsWith("tel:") || t.startsWith("sms:") || t.startsWith("mailto:"))
            return "拨号 / 短信 / 邮件链接";
        return "非网页协议链接";
    }
}

