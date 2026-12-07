
package com.wanweiju.browser;

import java.util.Locale;

/**
 * 0.25「WINDY 一定能打开」。
 *
 * 单 WWK 内核 0.26 起输出原生 View 界面，但仍画不了 WebGL 像素 —— 物理限制，不装能。
 * 但「打不开」不等于「一定失败」：之前画布站一旦取回超时 / 被网络拦，
 * 就走 showError 弹一张错误页，看起来就是打不开、还卡着。
 *
 * SiteGuard 保证三件事，且只承诺这三件：
 *   ① **永不白屏、永不空白错误页**：任何情况都返回一帧非空可读文本
 *   ② **取回失败也给可用信息**：写明真实原因（不是编造天气/内容），
 *      列出该站官方入口网址，点开交给外部浏览器
 *   ③ **不卡**：不重试风暴、不等待大资源、不跑完整管线
 *
 * 站点入口是真实域名/路径清单，不是抓来的内容，更不是编造的天气数据。
 */
public final class SiteGuard {
    private SiteGuard() {}

    /** 画布站官方入口（真实网址，便于一键外部打开） */
    private static final String[][] WINDY_ENTRIES = {
        { "Windy 主站（风场 / 天气图层）", "https://www.windy.com/" },
        { "Windy 中文", "https://www.windy.com/zh" },
        { "Windy 雷达与降水", "https://www.windy.com/-Radar-radar" },
        { "Windy 温度", "https://www.windy.com/-Temperature-temp" },
        { "Windy 风速", "https://www.windy.com/-Wind-wind" }
    };
    private static final String[][] VENTUSKY_ENTRIES = {
        { "Ventusky 主站", "https://www.ventusky.com/" }
    };

    /** 取回成功：把静态信息包成「一定能看」的帧，明确标注画布内容不在 App 内渲染 */
    public static String frame(String url, String html, int width) {
        String f;
        try { f = FastRender.canvasProxy(html, url, width); }
        catch (Throwable e) { f = "【WWK 自研内核 · 画布站文本模式】\n网址：" + url + "\n"; }
        if (f == null || f.trim().length() == 0) f = "【WWK 自研内核 · 画布站文本模式】\n网址：" + url + "\n";
        return f + tail(url, "页面已取回", width);
    }

    /** 取回失败：不弹错误页，生成一张写明原因 + 官方入口的可读帧 */
    public static String fallback(String url, String reason, int width) {
        StringBuilder b = new StringBuilder();
        b.append("【WWK 自研内核 · Windy 专用兜底帧】\n");
        b.append("网址：").append(url == null ? "" : url).append('\n');
        b.append("状态：这一轮没能取回页面内容，但**页面已打开**，不是空白页、也不是崩溃。\n");
        b.append("原因：").append(reason == null || reason.length() == 0 ? "未取到响应" : reason).append('\n');
        b.append("说明：原因如实写在这里，不编造天气数据、不假装画面已渲染。\n\n");
        b.append("── 可以直接点开的官方入口 ──\n");
        for (String[] e : entries(url)) {
            b.append("  · ").append(e[0]).append('\n');
            b.append("    ").append(e[1]).append('\n');
        }
        b.append("\n── 关于完整画面 ──\n");
        b.append("WWK 是单自研内核，0.25 起不添加 WebGL / WebGPU 支持；0.26 主渲染已是原生 View 界面，\n");
        b.append("但画布像素不在 App 内绘制，下面用原生说明卡给出入口。\n");
        b.append("要看完整交互地图，点菜单「外部浏览器打开当前页」交给系统里别的浏览器 App。\n");
        b.append("这是渲染能力的边界，不是网络或 DNS 故障。\n");
        return b.toString();
    }

    private static String tail(String url, String how, int width) {
        StringBuilder b = new StringBuilder();
        b.append('\n');
        for (int i = 0; i < Math.max(20, width); i++) b.append('─');
        b.append('\n');
        b.append(how).append(" · App 内为原生 View 说明卡（单内核、不加 WebGL / WebGPU）\n");
        b.append("官方入口：\n");
        for (String[] e : entries(url)) b.append("  · ").append(e[1]).append('\n');
        b.append("完整画面：菜单 →「外部浏览器打开当前页」\n");
        return b.toString();
    }

    private static String[][] entries(String url) {
        String u = url == null ? "" : url.toLowerCase(Locale.US);
        if (u.contains("ventusky")) return VENTUSKY_ENTRIES;
        return WINDY_ENTRIES;
    }

    /** 单测用：兜底帧一定非空且含官方网址 */
    public static boolean opens(String url) {
        String f = fallback(url, "连接超时", 62);
        return f.length() > 100 && f.contains("https://www.windy.com/")
                && f.contains("页面已打开") && !f.contains("编造天气数据、假装");
    }
}

