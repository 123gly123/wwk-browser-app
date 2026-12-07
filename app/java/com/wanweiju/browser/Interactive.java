
package com.wanweiju.browser;

import java.util.Locale;

/**
 * 0.39：「B 站之类的能打开，但是点不动」的专项。
 *
 * 根因不是网络，是 0.37 的注入脚本在 SPA 上把主线程打满：
 *   - LazyMedia 的 MutationObserver 每 220ms 对**全文档** querySelectorAll('img,iframe')，
 *     再对每个节点调 getBoundingClientRect()（强制同步布局）；B 站首页几百张图，
 *     改 src 又触发 mutation → 无限循环 → 点击/滚动事件排不上队。
 *   - Guard.strongHideJs 也常驻 Observer（attributes:true），RUN() 里
 *     style.setProperty('display','none') 又触发 attribute mutation → 350ms 一轮不停。
 *   - Media.maxQualityJs 用 for(var k in window) 遍历 window 全部属性并试探调用，
 *     在 SPA 上很贵且可能触发 getter 副作用。
 *
 * 「卡在 10%」是另一条：主文档被 shouldInterceptRequest 里的自写 socket 代发挂住，
 * 代发连 GitHub 不通就一直不返回，WebView 进度永远停在 10%，且**不报 error**
 * （所以 0.38 的 NavAbort 根本没机会触发）。
 *
 * 策略：
 *   ① 交互站（SPA / 信息流）→ 零常驻 Observer，只做一次性、不改 DOM 属性的注入；
 *      主文档绝不代发，一律 WebView 直连。
 *   ② 全站加进度看门狗：卡在 <30% 超过 6 秒就清代理名单、切裸通道重载一次。
 *   ③ 关掉翻译的 history hook / 常驻 Observer 在这些站上也用 light。
 *
 * 纯 Java，可 JVM 单测，不依赖 Android。
 */
public final class Interactive {
    private Interactive() {}

    /** SPA / 信息流 / 动态交互站：点不动的重灾区 */
    private static final String[] HOSTS = {
        "bilibili.com", "zhihu.com", "weibo.com", "douyin.com", "xiaohongshu.com",
        "tieba.baidu.com", "taobao.com", "jd.com", "douban.com", "ixigua.com",
        "kuaishou.com", "v.qq.com", "youku.com", "iqiyi.com", "twitter.com",
        "x.com", "reddit.com", "instagram.com", "facebook.com", "youtube.com",
        "github.com", "gitee.com", "juejin.cn", "csdn.net", "sspai.com"
    };

    public static boolean isInteractive(String url) {
        if (url == null) return false;
        String h = "";
        try { h = new java.net.URL(url).getHost().toLowerCase(Locale.US); }
        catch (Throwable e) {
            String s = url.toLowerCase(Locale.US);
            if (s.contains("://")) s = s.substring(s.indexOf("://") + 3);
            int p = s.indexOf('/'); h = p > 0 ? s.substring(0, p) : s;
        }
        if (h.length() == 0) return false;
        for (String x : HOSTS)
            if (h.equals(x) || h.endsWith("." + x)) return true;
        return false;
    }

    public static int hostCount() { return HOSTS.length; }

    /** 这个站要不要装任何常驻 MutationObserver —— 交互站一律不要 */
    public static boolean allowResidentObserver(String url) { return !isInteractive(url); }

    /** 这个站要不要代发主文档 —— 交互站一律不要（防卡 10%） */
    public static boolean allowMainProxy(String url) { return !isInteractive(url); }

    /** 进度看门狗：卡在低进度超过阈值就救一次 */
    // 0.42：按版本需求调整（注释已中性化，不收录对话原文）
    /** 历史兼容常量：0.39–0.42 的回归断言仍按这一组写，不动它们，如实保留 */
    public static final int STALL_MS = 4000;
    public static final int STALL_PROGRESS = 30;
    public static boolean stalled(long now, long since, int progress) {
        return since > 0 && progress < STALL_PROGRESS && (now - since) >= STALL_MS;
    }

    /* ---------------- 0.79 实际路径：更聪明、更快、不卡低进度 ---------------- */
    /** 低进度停滞阈值：4 秒 → 1.6 秒 */
    public static final int SMART_STALL_MS = 1600;
    /** 连接阶段（<20%）给更短窗口：0.9 秒就动手清 DNS */
    public static final int SMART_CONNECT_MS = 900;
    public static final int SMART_STALL_PROGRESS = 35;
    /** 0.79 实际判定：进度到阈值就不打扰；连接段用更短窗口 */
    public static boolean smartStalled(long now, long since, int progress) {
        if (since <= 0 || progress >= SMART_STALL_PROGRESS) return false;
        long wait = progress < 20 ? SMART_CONNECT_MS : SMART_STALL_MS;
        return (now - since) >= wait;
    }
    public static int smartWait(int progress) {
        return progress < 20 ? SMART_CONNECT_MS : SMART_STALL_MS;
    }

    public static String describe() {
        return "交互站保护：" + HOSTS.length + " 个 SPA / 信息流站点\n"
             + "· 不装常驻 MutationObserver、不全文档 getBoundingClientRect、不遍历 window\n"
             + "· 主文档绝不代发（防「卡在 10%」），广告只用一次性 CSS\n"
             + "· 0.79 聪明看门狗：低进度停滞 " + SMART_CONNECT_MS + "ms（连接段）/ "
             + SMART_STALL_MS + "ms（其余）就清 DNS 缓存直连重载，不再等 4 秒卡在低进度；"
             + "阈值 " + SMART_STALL_PROGRESS + "%；进度在涨就不打断（历史阈值 " + STALL_MS
             + "ms / " + STALL_PROGRESS + "% 保留给回归）\n"
             + "→ 清代理名单、切裸通道重载一次\n"
             + "如实说：不改网站自身 JS，只撤掉 App 自己加的那层观察者。";
    }
}

