
package com.wanweiju.browser;

import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * 0.33：外国兼容 —— 国外站可以用 Chromium / Edge 的路子。
 *
 * 必须先把边界说清：一个 APK **不可能内嵌 Chromium / Edge 的内核**（那是几百 MB
 * 的原生引擎 + 各自签名与许可）。所以「可以用」落地成两条真能做到的路：
 *
 *   ① App 内：国外站自动切 Chromium / Edge 的桌面 UA（Windows 10 x64），
 *      很多国外站只认桌面 Chromium 才给完整版；语言头由 LocaleKit 跟系统。
 *   ② 交给系统里**已经装好的真 Chromium / Chrome / Edge / Brave / Vivaldi…**，
 *      用 setPackage 的 ACTION_VIEW 打开同一网址，失败才回落通用浏览器。
 *
 * 不做：不假装内置内核、不自动把用户踢出 App（只给按钮 / 错误页出口）、
 * 不改系统语言、不注入 navigator.language。
 */
public final class Foreign {
    private Foreign() {}

    public static final int AUTO = 0, CHROMIUM = 1, EDGE = 2, SYSTEM = 3, MOBILE = 4;

    /** App 启动时由 Prefs 写入；Net 抓取器与 WebView 共用，默认 AUTO */
    private static volatile int sMode = AUTO;
    public static void setMode(int m) { sMode = m; }
    public static int mode() { return sMode; }

    /** 稳定版本号，不编造不存在的 Chrome 140 / Edge 140 */
    private static final String BASE =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36";
    public static final String UA_CHROMIUM = BASE;
    public static final String UA_EDGE =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) "
      + "Chrome/120.0.0.0 Safari/537.36 Edg/120.0.0.0";

    /** 系统里常见的国外浏览器：显示名 + 包名（用户点名 Chromium / Edge 排最前） */
    public static final String[][] BROWSERS = {
        { "Chromium",             "org.chromium.chrome" },
        { "Microsoft Edge",       "com.microsoft.emmx" },
        { "Google Chrome",        "com.android.chrome" },
        { "Brave",                "com.brave.browser" },
        { "Vivaldi",              "com.vivaldi.browser" },
        { "Opera",                "com.opera.browser" },
        { "Firefox",              "org.mozilla.firefox" },
        { "Kiwi Browser",         "com.kiwibrowser.browser" },
        { "Samsung Internet",     "com.sec.android.app.sbrowser" },
        { "Yandex Browser",       "com.yandex.browser" },
        { "DuckDuckGo",           "com.duckduckgo.mobile.android" }
    };

    /** 国内常见域：先排除，避免把 .com 的国内站误切桌面 UA */
    private static final String[] CN = {
        "baidu.com", "qq.com", "weixin.qq.com", "sogou.com", "so.com", "sm.cn",
        "taobao.com", "jd.com", "tmall.com", "pinduoduo.com", "alipay.com", "meituan.com",
        "ele.me", "ctrip.com", "didiglobal.com", "gotokeep.com", "variflight.com", "amap.com",
        "bilibili.com", "zhihu.com", "csdn.net", "juejin.cn", "weibo.com", "douyin.com",
        "toutiao.com", "163.com", "sina.com.cn", "sohu.com", "cnki.net", "wanfangdata.com.cn",
        "mi.com", "huawei.com", "oppo.com", "vivo.com", "dxy.cn", "guokr.com",
        "share.feijipan.com", "quark.cn", "myquark.cn", "uc.cn", "gitee.com", "gitcode.com",
        "people.com.cn", "cctv.com", "xueqiu.com", "eastmoney.com", "weather.com.cn"
    };

    /** 国外站判定：国内域先排除，再看 0.18 画像（OVERSEAS / CODE / CANVAS 都算） */
    public static boolean isForeign(String url) {
        if (url == null) return false;
        String h;
        try { h = Index.hostOfCompat(url).toLowerCase(Locale.US); }
        catch (Throwable e) { h = ""; }
        if (h.length() == 0) return false;
        // .cn 及其二级后缀一律国内（含 example.com.cn / myquark.cn）
        if (h.endsWith(".cn") || h.endsWith(".gov.cn") || h.endsWith(".edu.cn")
            || h.endsWith(".net.cn") || h.endsWith(".com.cn")) return false;
        for (String d : CN) if (h.equals(d) || h.endsWith("." + d)) return false;
        try {
            if (SiteProfile.isOftenBlocked(url)) return true;
            int p = SiteProfile.profile(url);
            // GitHub / StackOverflow / MDN 被 0.18 归为 CODE，Figma / Windy 归 CANVAS，
            // 它们同样需要 Chromium 桌面 UA；旧版只认 OVERSEAS 会漏掉。
            return p == SiteProfile.OVERSEAS || p == SiteProfile.CODE || p == SiteProfile.CANVAS;
        } catch (Throwable ignore) { return false; }
    }

    /** 按模式给 UA；AUTO 下国内站保持移动 UA，国外站用 Chromium */
    public static String ua(String url, int mode) {
        switch (mode) {
            case CHROMIUM: return UA_CHROMIUM;
            case EDGE:     return UA_EDGE;
            case MOBILE:   return Net.UA_MOBILE;
            case SYSTEM:   return "";         // 空串 = 不覆盖系统 WebView 自带 UA
            case AUTO:
            default:
                return isForeign(url) ? UA_CHROMIUM : Net.UA_MOBILE;
        }
    }
    public static String uaName(int mode) {
        switch (mode) {
            case CHROMIUM: return "Chromium";
            case EDGE:     return "Edge";
            case MOBILE:   return "Mobile";
            case SYSTEM:   return "System";
            default:       return "Auto";
        }
    }
    public static int modeOf(String s) {
        if ("chromium".equals(s)) return CHROMIUM;
        if ("edge".equals(s)) return EDGE;
        if ("system".equals(s)) return SYSTEM;
        if ("mobile".equals(s)) return MOBILE;
        return AUTO;
    }
    public static String modeKey(int m) {
        switch (m) {
            case CHROMIUM: return "chromium";
            case EDGE:     return "edge";
            case SYSTEM:   return "system";
            case MOBILE:   return "mobile";
            default:       return "auto";
        }
    }

    /** 已安装的国外浏览器（真查 PackageManager，不假装装了） */
    public static List<String[]> installed(Context c) {
        List<String[]> out = new ArrayList<String[]>();
        if (c == null) return out;
        try {
            PackageManager pm = c.getPackageManager();
            for (String[] b : BROWSERS) {
                try {
                    Intent i = pm.getLaunchIntentForPackage(b[1]);
                    if (i != null) out.add(b);
                } catch (Throwable ignore) {}
            }
        } catch (Throwable ignore) {}
        return out;
    }
    public static int browserCount() { return BROWSERS.length; }

    /** 用指定的真浏览器打开；没装 / 唤起失败返回 false，调用方回落通用 ACTION_VIEW */
    public static boolean open(Context c, String url, String pkg) {
        if (c == null || url == null || pkg == null || pkg.length() == 0) return false;
        try {
            Intent i = new Intent(Intent.ACTION_VIEW, Uri.parse(url));
            i.setPackage(pkg);
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            c.startActivity(i);
            return true;
        } catch (Throwable e) { return false; }
    }

    /** 状态页一句话，如实展示，不编加速数字 */
    public static String status(String url, int mode, boolean followSystem) {
        return LocaleKit.t("foreign.status") + " " + LocaleKit.tag() + " · " + LocaleKit.acceptLanguage(followSystem)
             + "\nUA " + uaName(mode) + " · " + (isForeign(url) ? "Overseas" : "Domestic")
             + "\n" + BROWSERS.length + " browsers";
    }
}

