
package com.wanweiju.browser;

import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/**
 * 0.31：常用应用直达 / 站点适配表。
 *
 * 用户点名「飞常准、Keep、携程、滴滴等 10 余款应用」。这里做 16 款，
 * 每款给四样东西：网页版地址、Android 包名、别名（中文名也能地址栏直达）、
 * 站点渲染策略、搜索触发词。
 *
 * 必须说清的边界（不装能）：
 *   - 实时航班动态、作者的订单、行程、运动记录、打车下单这类**账号级数据**，
 *     需要各服务自己的账号授权 / 登录态，浏览器不代查、不代登录、不抓用户数据。
 *   - 这里只做：网页版直达、已安装 App 唤起（失败回落网页版）、
 *     站点专属渲染策略（SPA 一律系统 WebView 纯净模式，不注入脚本）、
 *     搜索时的垂直直达卡。
 *   - 打开网页版后能不能看到完整内容，取决于对方站点是否要求登录，不假装能绕过。
 */
public final class AppHub {
    private AppHub() {}

    /** 渲染策略 */
    public static final int WEBVIEW = 0;   // 真网页，系统 WebView 承接（默认）
    public static final int PURE    = 1;   // SPA / 登录态重站：纯净模式，零注入零代发
    public static final int TEXT    = 2;   // WWK 文本模式可读兜底（不假装完整渲染）

    public static final class App {
        public final String name, web, pkg, cat;
        public final String[] alias, keys;
        public final int policy;
        App(String name, String web, String pkg, String cat, int policy, String alias, String keys) {
            this.name = name; this.web = web; this.pkg = pkg; this.cat = cat;
            this.policy = policy;
            this.alias = alias.split("\\|");
            this.keys = keys.split("\\|");
        }
        public boolean matches(String q) {
            if (q == null) return false;
            String s = q.trim().toLowerCase(Locale.US);
            if (s.length() == 0) return false;
            if (s.contains(name.toLowerCase(Locale.US))) return true;
            for (String a : alias) if (a.length() > 0 && s.contains(a.toLowerCase(Locale.US))) return true;
            String h = host(web);
            if (h.length() > 0 && s.contains(h)) return true;
            return false;
        }
        public boolean triggers(String q) {
            if (q == null) return false;
            String s = q.trim().toLowerCase(Locale.US);
            for (String k : keys) if (k.length() > 0 && s.contains(k.toLowerCase(Locale.US))) return true;
            return false;
        }
    }

    /** 16 款：航旅 / 出行 / 生活 / 内容，均为国内可达站点 */
    public static final App[] ALL = {
        new App("飞常准", "https://www.variflight.com/", "com.feeyo.vz.cloud", "航旅", PURE,
                "飞常准|variFlight|航班动态|航班管家", "航班|航班动态|准点率|延误|取消|机场大屏|航旅纵横|起飞|落地"),
        new App("携程", "https://www.ctrip.com/", "ctrip.android.view", "航旅", PURE,
                "携程旅行|携程网|ctrip|trip.com", "机票|酒店|民宿|火车票|旅游|度假|订票|行程"),
        new App("滴滴", "https://www.didiglobal.com/", "com.sdu.didi.psnger", "出行", PURE,
                "滴滴出行|滴滴打车|didi|滴滴快车", "打车|网约车|叫车|顺风车|代驾|出行"),
        new App("Keep", "https://www.gotokeep.com/", "com.gotokeep.keep", "运动", PURE,
                "keep健身|keep运动|gotokeep", "跑步|健身|运动|训练|瑜伽|计步|卡路里|减脂"),
        new App("12306", "https://www.12306.cn/", "com.MobileTicket", "出行", PURE,
                "铁路12306|中国铁路|火车票官网", "火车票|高铁|动车|车票|余票|列车时刻|抢票"),
        new App("美团", "https://www.meituan.com/", "com.sankuai.meituan", "生活", PURE,
                "美团外卖|美团团购|meituan", "外卖|团购|美食|到店|电影票|酒店预订"),
        new App("饿了么", "https://www.ele.me/", "me.ele", "生活", PURE,
                "饿了么外卖|eleme", "外卖|点餐|送餐|夜宵"),
        new App("高德地图", "https://www.amap.com/", "com.autonavi.minimap", "出行", PURE,
                "高德|amap|地图导航", "地图|导航|路线|公交|地铁|路况|打车"),
        new App("百度地图", "https://map.baidu.com/", "com.baidu.BaiduMap", "出行", PURE,
                "baidu地图|百度导航", "地图|导航|路线|街景|公交"),
        new App("支付宝", "https://www.alipay.com/", "com.eg.android.AlipayGphone", "生活", PURE,
                "alipay|支付包", "付款|收款|扫码|生活缴费|余额|转账"),
        new App("淘宝", "https://www.taobao.com/", "com.taobao.taobao", "购物", PURE,
                "淘宝网|taobao", "购物|买东西|商品|店铺|快递"),
        new App("京东", "https://www.jd.com/", "com.jingdong.app.mall", "购物", PURE,
                "京东商城|jd.com", "购物|下单|自营|物流|快递"),
        new App("微信", "https://weixin.qq.com/", "com.tencent.mm", "社交", WEBVIEW,
                "wechat|weixin|微信网页版", "微信|公众号|聊天|扫码登录"),
        new App("哔哩哔哩", "https://www.bilibili.com/", "tv.danmaku.bili", "内容", PURE,
                "b站|bilibili|B站|哔哩", "视频|番剧|up主|弹幕|动画|纪录片"),
        new App("抖音", "https://www.douyin.com/", "com.ss.android.ugc.aweme", "内容", PURE,
                "douyin|tiktok|短视频", "短视频|直播|视频|抖音号"),
        new App("知乎", "https://www.zhihu.com/", "com.zhihu.android", "内容", PURE,
                "zhihu|知乎网", "问答|回答|话题|专栏|讨论"),
    };

    public static int size() { return ALL.length; }

    /* ==================== 0.31：夸克 / UC 专项 ====================
     * 按版本需求调整（注释已中性化，不收录对话原文）
     *   - 分享页是 Vue SPA，服务端只回一句 JS 提示，注入脚本容易把它搞坏
     *   - intent://www.uc.cn/... 与 quark:// / ucbrowser:// 是非网页协议
     *   - www.quark.cn / myquark.cn / quark.sm.cn 三个域名互相跳，子域短容易被
     *     UrlFix 的「少一个字符」启发式误判
     * 这里只做：列全域名、判纯净模式、给 UrlFix 白名单。不假装能绕过登录。
     */
    private static final String[] QUARK_HOSTS = {
        "quark.cn", "myquark.cn", "quark.sm.cn", "uc.cn", "ucweb.com",
        "ucbrowser.com", "quark.sm.cn", "alipayobjects.com/quark", "quarkcloud.cn"
    };
    public static boolean isQuark(String url) {
        if (url == null) return false;
        String u = url.toLowerCase(Locale.US);
        for (String h : QUARK_HOSTS) if (u.contains(h)) return true;
        return false;
    }
    /** UrlFix 白名单：这些域名一律不判「少了字符」 */
    public static boolean safeFromUrlFix(String host) {
        if (host == null) return false;
        String h = host.toLowerCase(Locale.US);
        for (String q : QUARK_HOSTS) if (h.equals(q) || h.endsWith("." + q)) return true;
        return false;
    }
    public static int quarkCount() { return QUARK_HOSTS.length; }

    /** 夸克 / UC 分享页纯净模式：零注入、零代发，交还 WebView 自己跑 JS */
    public static boolean pure(String url) {
        if (isQuark(url)) return true;
        App a = forUrl(url);
        return a != null && a.policy == PURE;
    }

    /** 夸克 / UC 的网页入口，供错误页与菜单直达 */
    public static final String QUARK_WEB   = "https://www.quark.cn/";
    public static final String QUARK_DISK  = "https://www.myquark.cn/";
    public static final String UC_WEB      = "https://www.uc.cn/";


    private static String host(String u) {
        try { return new java.net.URL(u).getHost().toLowerCase(Locale.US); }
        catch (Throwable e) { return ""; }
    }

    /** 0.31：查询里若含应用名 / 别名，整体返回该名字，绝不拆字 */
    public static String brandIn(String q) {
        if (q == null) return "";
        String s = q.trim().toLowerCase(Locale.US);
        if (s.length() == 0) return "";
        String best = "";
        for (App a : ALL) {
            if (s.contains(a.name.toLowerCase(Locale.US))) {
                String n = a.name;
                if (n.length() > best.length()) best = n;
            }
            for (String al : a.alias) {
                if (al.length() >= 2 && s.contains(al.toLowerCase(Locale.US))
                        && al.length() > best.length()) best = al;
            }
        }
        return best;
    }

    /** 地址栏输入中文名 / 别名 → 直达网页版；没命中返回原串 */
    public static String normalize(String raw) {
        if (raw == null) return "";
        String s = raw.trim();
        if (s.length() == 0 || s.contains("://") || s.contains(" ") || s.contains(".")) return s;
        String low = s.toLowerCase(Locale.US);
        for (App a : ALL) {
            if (low.equals(a.name.toLowerCase(Locale.US))) return a.web;
            for (String al : a.alias) if (al.length() > 0 && low.equals(al.toLowerCase(Locale.US))) return a.web;
        }
        return s;
    }

    /** 按查询词找垂直直达卡（最多 max 张） */
    public static App[] forQuery(String q, int max) {
        List<App> out = new ArrayList<App>();
        if (q == null || max <= 0) return new App[0];
        for (App a : ALL) {
            if (a.matches(q) || a.triggers(q)) out.add(a);
            if (out.size() >= max) break;
        }
        return out.toArray(new App[0]);
    }

    /** 按 URL / 域名找所属应用 */
    public static App forUrl(String url) {
        if (url == null) return null;
        String u = url.toLowerCase(Locale.US);
        for (App a : ALL) {
            String h = host(a.web);
            if (h.length() > 0 && u.contains(h)) return a;
        }
        return null;
    }

    public static int policy(String url) {
        App a = forUrl(url);
        return a == null ? WEBVIEW : a.policy;
    }

    /** 是否装了对应 App */
    public static boolean installed(Context c, App a) {
        if (c == null || a == null || a.pkg.length() == 0) return false;
        try {
            PackageManager pm = c.getPackageManager();
            Intent i = pm.getLaunchIntentForPackage(a.pkg);
            return i != null;
        } catch (Throwable e) { return false; }
    }

    /** 唤起已安装 App；没装 / 唤起失败返回 false，调用方回落网页版 */
    public static boolean openApp(Context c, App a) {
        if (!installed(c, a)) return false;
        try {
            Intent i = c.getPackageManager().getLaunchIntentForPackage(a.pkg);
            if (i == null) return false;
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            c.startActivity(i);
            return true;
        } catch (Throwable e) { return false; }
    }

    /** 交给系统处理的外部 App 链接（不代查数据，只做协议分发） */
    public static boolean isAppScheme(String url) {
        if (url == null) return false;
        String s = url.toLowerCase(Locale.US);
        String[] schemes = { "weixin://", "alipays://", "alipay://", "diditaxi://", "didi://",
            "ctrip://", "keep://", "amapuri://", "baidumap://", "taobao://", "jdlingdou://",
            "openapp.jdmobile://", "bilibili://", "zhihu://", "snssdk1128://", "intent://",
            "quark://", "ucbrowser://", "ucweb://", "android-app://", "market://" };
        for (String k : schemes) if (s.startsWith(k)) return true;
        return false;
    }

    /** 从 App scheme 里尽量挖出内嵌的 http(s) 网页；挖不到就交系统 App */
    public static String embeddedHttp(String url) {
        if (url == null) return "";
        try {
            String dec = java.net.URLDecoder.decode(url, "UTF-8");
            dec = java.net.URLDecoder.decode(dec, "UTF-8");   // 双重编码常见
            java.util.regex.Matcher m = java.util.regex.Pattern
                    .compile("https?://[^\\s\"'<>\\)]+").matcher(dec);
            if (m.find()) {
                String u = m.group().replaceAll("[;,&]+$", "");
                if (u.length() > 12) return u;
            }
            // #Intent;S.browser_fallback_url=...
            int i = dec.indexOf("browser_fallback_url=");
            if (i > 0) {
                String v = dec.substring(i + "browser_fallback_url=".length()).split("[;,&]")[0];
                if (v.startsWith("http")) return java.net.URLDecoder.decode(v, "UTF-8");
            }
        } catch (Throwable ignore) {}
        return "";
    }

    public static Intent externalIntent(String url) {
        try { return new Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK); }
        catch (Throwable e) { return null; }
    }

    /** 单测用：别名表完整性 */
    public static String[] names() {
        String[] r = new String[ALL.length];
        for (int i = 0; i < ALL.length; i++) r[i] = ALL[i].name;
        return r;
    }
    public static List<String> pureHosts() {
        List<String> r = new ArrayList<String>();
        for (App a : ALL) if (a.policy == PURE) { String h = host(a.web); if (h.length() > 0) r.add(h); }
        return r;
    }
}

