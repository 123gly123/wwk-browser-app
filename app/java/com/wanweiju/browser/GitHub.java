
package com.wanweiju.browser;

import java.io.ByteArrayInputStream;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * 0.32：GitHub 加载太慢。
 *
 * 真根因不是 DNS，也不是被墙，是「请求太多 + 脚本太重」：
 *   ① GitHub 一个页面几十个头像，全走 avatars.githubusercontent.com，
 *      国内这个域经常排队几秒；一个头像慢，页面就一直转
 *   ② 0.29 的网页翻译若在设置里开着，GitHub 会被当成普通站注入整页脚本
 *      （TreeWalker + 分批 Bridge + 常驻 MutationObserver），GitHub 又是 SPA，
 *      DOM 一变就重新批一次 —— 这是「越用越卡」的主因
 *   ③ 追踪像素 / analytics 又多几个跨域请求
 *
 * 这版做三件事，都是「少干活」，不改页面结构：
 *   - 只拦明确头像域与追踪路径，回 1×1 透明 GIF（不留破图）
 *   - raw / user-images / camo / gist / githubassets（CSS/JS）一律放行，绝不误伤
 *   - 导航前预热 github.com / raw / camo 三个域，0.30 的自研 DNS 提前拿到 IP
 *
 * 翻译改 0.32 的「右上角提示式」后默认不注入，天然就把 ② 去掉了。
 *
 * 诚实边界：改不了跨境链路。github.com 主文档本身慢时，只能靠 0.30 的
 * 预热 + 慢启动抢切自研线路，不能凭空变快。
 */
public final class GitHub {
    private GitHub() {}

    /** 本轮跳过的请求数，状态栏用；不联网、不上报 */
    public static final AtomicInteger skipped = new AtomicInteger(0);

    private static final String[] HOSTS = {
        "github.com", "gist.github.com", "raw.githubusercontent.com",
        "user-images.githubusercontent.com", "camo.githubusercontent.com",
        "githubassets.com", "githubusercontent.com", "github.blog"
    };

    /** 这些是内容资源，一个都不许拦 */
    private static final String[] KEEP = {
        "raw.githubusercontent.com", "user-images.githubusercontent.com",
        "camo.githubusercontent.com", "gist.github.com", "githubassets.com",
        "objects.githubusercontent.com", "repository-images.githubusercontent.com"
    };

    /** 明确头像域：拦了不影响正文与代码 */
    private static final String[] AVATAR = {
        "avatars.githubusercontent.com", "avatars0.githubusercontent.com",
        "avatars1.githubusercontent.com", "avatars2.githubusercontent.com",
        "avatars3.githubusercontent.com", "avatars4.githubusercontent.com",
        "avatars5.githubusercontent.com", "avatars6.githubusercontent.com",
        "avatars7.githubusercontent.com", "avatars8.githubusercontent.com",
        ".gravatar.com/avatar", "identicons.github.com",
        "private-avatars.githubusercontent.com"
    };

    /** 明确追踪 / beacon 路径 */
    private static final String[] TRACK = {
        "collector.github.com", "analytics.github.com", "github.com/u/",
        "github.com/_/analytics", "github.com/images/modules/",
        "/pixel.gif", "/beacon", "/_stats", "octolytics", "/sponsors/explore/avatar"
    };

    public static boolean isGithub(String url) {
        if (url == null) return false;
        String u = url.toLowerCase(Locale.US);
        for (String h : HOSTS) if (u.contains(h)) return true;
        return false;
    }

    /**
     * 0.50：GitHub Pages / GitHub Docs 文档站**必须整页翻译**，
     * 不用等用户先点「翻译网页」。其它站点保持手动翻译的既有口径。
     */
    public static boolean mustTranslate(String url) {
        if (url == null) return false;
        String u = url.toLowerCase(Locale.US);
        return u.contains("pages.github.com") || u.contains("docs.github.com");
    }

    /** 主站（不是静态资源域）才需要翻译提示 / 轻加载统计 */
    public static boolean isMain(String url) {
        if (url == null) return false;
        String u = url.toLowerCase(Locale.US);
        return u.contains("github.com/") || u.contains("github.com:") || u.endsWith("github.com");
    }

    /** 该不该拦：先保护内容域，再判头像 / 追踪 */
    public static boolean isAvatarOrTracking(String url) {
        if (url == null) return false;
        String u = url.toLowerCase(Locale.US);
        // 头像域不一定挂 github.com 下（gravatar 是第三方），所以守卫单独放行
        boolean known = isGithub(u);
        if (!known) {
            for (String a : AVATAR) if (u.contains(a)) { known = true; break; }
        }
        if (!known) return false;
        for (String k : KEEP) if (u.contains(k)) return false;   // 内容资源优先放行
        for (String a : AVATAR) if (u.contains(a)) return true;
        for (String t : TRACK) if (u.contains(t)) return true;
        return false;
    }

    /**
     * 0.43：「至少还可以打开 GitHub 之类的」。
     * 登录 / 设备验证 / 改密 / 2FA 这些表单页，翻译脚本**不装常驻 Observer**：
     * 0.37 的持续翻译靠 MutationObserver，GitHub 这类页 DOM 一变就重批，
     * 会把输入框与验证按钮拖住。这些页用 light（只翻一次 + 一次延迟补）。
     */
    private static final String[] FORM_PATH = {
        "/login", "/session", "/sessions", "/password_reset", "/two-factor",
        "/verify", "/account_recovery", "/settings/two-factor",
        "/settings/security", "/settings/sessions", "/signup", "/join"
    };
    public static boolean isFormPage(String url) {
        if (url == null) return false;
        String u = url.toLowerCase(Locale.US);
        if (!u.contains("github.com") && !u.contains("gitee.com")) return false;
        for (String p : FORM_PATH) if (u.contains(p)) return true;
        return false;
    }
    public static int formPathCount() { return FORM_PATH.length; }

    /** 内容资源明确不拦（单测用） */
    public static boolean keep(String url) { return !isAvatarOrTracking(url); }

    /** 1×1 透明 GIF：头像位不显示破图图标，也不发请求 */
    private static final byte[] GIF = new byte[] {
        (byte)0x47,(byte)0x49,(byte)0x46,(byte)0x38,(byte)0x39,(byte)0x61,
        (byte)0x01,(byte)0x00,(byte)0x01,(byte)0x00,(byte)0x80,(byte)0x00,
        (byte)0x00,(byte)0x00,(byte)0x00,(byte)0x00,(byte)0xFF,(byte)0xFF,
        (byte)0xFF,(byte)0x21,(byte)0xF9,(byte)0x04,(byte)0x01,(byte)0x00,
        (byte)0x00,(byte)0x00,(byte)0x00,(byte)0x2C,(byte)0x00,(byte)0x00,
        (byte)0x00,(byte)0x00,(byte)0x01,(byte)0x00,(byte)0x01,(byte)0x00,
        (byte)0x00,(byte)0x02,(byte)0x02,(byte)0x44,(byte)0x01,(byte)0x00,(byte)0x3B
    };
    public static boolean gifValid() { return GIF.length == 43 && GIF[0] == 0x47; }

    public static android.webkit.WebResourceResponse transparentGif() {
        return new android.webkit.WebResourceResponse("image/gif", "utf-8",
                new ByteArrayInputStream(GIF));
    }

    /** 导航前预热的域名（0.30 Dns.preheat 已在 openUrl 统一调，这里给补充域） */
    public static String[] preheatHosts() {
        return new String[] {
            "github.com", "raw.githubusercontent.com", "camo.githubusercontent.com"
        };
    }
    public static int hostCount() { return HOSTS.length; }

    public static String note() {
        return "GitHub 轻加载 · 已跳过 " + skipped.get() + " 个头像/追踪请求"
             + "（README 图、raw、gist、CSS/JS 全部放行）";
    }
}

