
package com.wanweiju.browser;

import java.util.Locale;

/**
 * 0.23：修截图里「https://m.sogou.co → 搜狗搜索提示：抱歉，URL不合法」。
 *
 * 根因不是 DNS、不是网络、不是被墙：地址栏里是 <b>m.sogou.co</b>，
 * 比 m.sogou.com 少了最后一个 m。而 <b>.co 是哥伦比亚的合法顶级域</b>，
 * 所以 Net.normalize / isUrl 的网址正则认为它完全合法，App 直接加载；
 * 请求通了、页面也回来了，只是搜狗返回了「URL不合法」的错误页。
 *
 * 这类「少敲一个字符」在手机输入法里很常见。这里做一层**很窄**的体检：
 * 只有当域名恰好是「已知常见大站 + 常见子域」被截掉末尾 1~2 个字符时才提示，
 * 真实的 .co / .io / .ai 网站一律不碰。
 *
 * 关键：**不静默改写**。给一个确认，用户可选「打开补全后的」或「仍按原样打开」。
 * 之前因为自作主张加东西被说过，这里把决定权留给用户。
 */
public final class UrlFix {
    private UrlFix() {}

    /** 常见主域（不含子域）。命中前缀截断才提示 */
    private static final String[] KNOWN = {
        "sogou.com", "baidu.com", "bing.com", "so.com", "sm.cn", "qq.com", "weixin.qq.com",
        "bilibili.com", "zhihu.com", "csdn.net", "juejin.cn", "taobao.com", "jd.com",
        "douyin.com", "weibo.com", "toutiao.com", "163.com", "sina.com.cn", "sohu.com",
        "github.com", "gitee.com", "windy.com", "microsoft.com", "google.com", "apple.com",
        "mi.com", "huawei.com", "oppo.com", "vivo.com", "dxy.cn", "guokr.com",
        "xueqiu.com", "eastmoney.com", "ctrip.com", "meituan.com", "pinduoduo.com",
        "share.feijipan.com", "quark.cn", "myquark.cn", "uc.cn", "variflight.com",
        "gotokeep.com", "didiglobal.com", "ele.me", "amap.com", "12306.cn"
    };
    /** 常见子域前缀，用来拼出 m.sogou.com / cn.bing.com 这类候选 */
    private static final String[] SUBS = { "", "www.", "m.", "cn.", "mobile.", "wap.", "h5.", "map." };

    public static class Fix {
        public boolean suspicious = false;
        /** 建议的完整 URL（保留原协议 / 端口 / 路径 / 查询） */
        public String corrected = "";
        public String host = "";
        public String correctedHost = "";
        public String reason = "";
    }

    /** 体检一个 URL；正常网址返回 suspicious=false，零干扰 */
    public static Fix check(String url) {
        Fix f = new Fix();
        if (url == null) return f;
        String u = url.trim();
        int p = u.indexOf("://");
        if (p < 0) return f;                       // 裸域名交给 Net.normalize 补 scheme
        String scheme = u.substring(0, p + 3);
        String rest = u.substring(p + 3);
        int cut = -1;
        for (int i = 0; i < rest.length(); i++) {
            char c = rest.charAt(i);
            if (c == '/' || c == '?' || c == '#') { cut = i; break; }
        }
        String authority = cut < 0 ? rest : rest.substring(0, cut);
        String tail = cut < 0 ? "" : rest.substring(cut);
        int at = authority.lastIndexOf('@');
        if (at >= 0) authority = authority.substring(at + 1);
        int colon = authority.lastIndexOf(':');
        String host = colon > 0 ? authority.substring(0, colon) : authority;
        String port = colon > 0 ? authority.substring(colon) : "";
        String hl = host.toLowerCase(Locale.US);
        f.host = hl;
        // 0.31：夸克 / UC 这类短域名与分享域名列入白名单，
        // 按版本需求调整（注释已中性化，不收录对话原文）
        try { if (AppHub.safeFromUrlFix(hl)) return new Fix(); } catch (Throwable ignore) {}
        if (hl.length() < 4 || hl.indexOf('.') < 0) return f;
        // 纯 IP / localhost 不碰
        if (hl.matches("\\d+\\.\\d+\\.\\d+\\.\\d+") || hl.equals("localhost")) return f;

        for (String k : KNOWN) {
            for (String sub : SUBS) {
                String full = sub + k;              // 例如 m.sogou.com
                // 本身完全正确 → 直接判正常，别再往下比
                if (hl.equals(full)) return new Fix();
                // 被截掉末尾 1~2 个字符：full.startsWith(hl) 且差 1~2
                int diff = full.length() - hl.length();
                if (diff >= 1 && diff <= 2 && full.startsWith(hl)) {
                    // 只认「差在域名尾巴」，且截掉后剩下的末段看起来不是合法 TLD
                    // （co / c / con / cmo / ne / or 这类都算可疑尾巴）
                    String lastSeg = hl.substring(hl.lastIndexOf('.') + 1);
                    if (!looksLikeRealTld(lastSeg, k)) {
                        f.suspicious = true;
                        f.correctedHost = full;
                        f.corrected = scheme + full + port + tail;
                        f.reason = "「" + hl + "」比「" + full + "」少了末尾 "
                                 + diff + " 个字符。." + lastSeg
                                 + " 本身是合法后缀，所以网址检查没拦住它，但对端站点会报 URL 不合法。";
                        return f;
                    }
                }
            }
        }
        return f;
    }

    /**
     * 末段是不是「看起来就是完整 TLD」。
     * com / cn / net / org / io / ai / co 等完整 TLD 不提示；
     * 只有 co(疑似com缺m) / c / con / cmo / ne / or / c 这类截断尾巴才提示。
     */
    private static boolean looksLikeRealTld(String seg, String known) {
        String[] real = { "com", "cn", "net", "org", "gov", "edu", "io", "ai", "cc", "tv",
                          "me", "us", "uk", "jp", "kr", "de", "fr", "ru", "hk", "tw",
                          "xyz", "top", "site", "online", "app", "dev", "tech", "info", "biz" };
        for (String r : real) if (seg.equals(r)) return true;
        // 已知主域自己的 TLD（例如 sogou.com 的 com）也算完整
        int d = known.lastIndexOf('.');
        if (d >= 0 && seg.equals(known.substring(d + 1))) return true;
        return false;
    }

    /** 单测用：只判断 host 是否被判可疑 */
    public static boolean suspicious(String url) { return check(url).suspicious; }
}

