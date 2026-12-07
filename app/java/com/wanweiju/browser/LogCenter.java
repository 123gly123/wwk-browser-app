
package com.wanweiju.browser;

/**
 * 0.51：「还可以看完整日志」。
 *
 * 0.51 ⑳：只合成「本次运行」的五类信息，不再把 44K 的更新日志全文拼进来 ——
 * 每版改了什么由菜单「更新日志」独立展示，两者互不重复。
 * 合成一份完整文本，一处滚动看全、可长按复制、可分享。
 *
 * 纯函数 full(String crashText) 供 JVM 真跑；full(Context) 只多读一次崩溃文件。
 * 如实：运行日志是本次会话内存记录，重启清空；崩溃日志是本机文件，可清空；
 * 完整日志不联网、不上报。
 */
public final class LogCenter {
    private LogCenter() {}

    public static final String SEP = "\n────────────────────────────────\n";

    public static String full(String crashText) {
        StringBuilder b = new StringBuilder();
        b.append("万维局浏览器 · 完整日志\n");
        b.append("版本 v").append(Changelog.CURRENT)
         .append(" · ").append(Changelog.CURRENT_TIME)
         .append(" · Asia/Shanghai\n");
        b.append("包名 com.wanweiju.browser · 更新日志共 ").append(Changelog.size())
         .append(" 版，请点菜单「更新日志」单独查看（本页不再重复全文）\n");
        b.append("本文件不联网、不上报；运行日志重启清空，崩溃日志可手动清空。\n");
        b.append("排列：最新操作在最上面，不用往下滑找。\n");

        b.append(SEP).append("【1】本次会话操作记录（由新到旧）\n\n");
        b.append(OpLog.latestFirst()).append('\n');
        b.append("说明：").append(OpLog.note()).append('\n');

        b.append(SEP).append("【1.5】打开网页 · 微秒时间戳（最近 12 条，全部见菜单「🕒 打开网页 · 微秒时间戳」）\n\n");
        b.append(MicroLog.pageRecentText(12)).append('\n');
        b.append(MicroLog.note()).append('\n');

        b.append(SEP).append("【2】网络 / 导航 / 超时\n\n");
        b.append(TimeoutWatch.noteText()).append('\n');
        b.append(NavAbort.note()).append('\n');
        b.append(GithubGuard.note()).append('\n');
        b.append("DNS 池：").append(Dns.poolStats()).append('\n');
        b.append("晚高峰加速常开：").append(Peak.alwaysFast()).append('\n');
        b.append("主文档始终 WebView 直连；正常网页不走自研 socket 代发。\n");

        b.append(SEP).append("【3】翻译 / 词库\n\n");
        b.append("离线词条 ").append(UiCoverage.size()).append(" 条 · ");
        b.append(TranslateQuality.note()).append('\n');

        b.append(SEP).append("【4】崩溃日志（本机 crash.log）\n\n");
        String c = crashText == null ? "" : crashText.trim();
        b.append(c.length() == 0 ? "（没有崩溃记录）" : c).append('\n');

        b.append(SEP).append("【5】如实说明\n\n");
        b.append("· 更新日志在独立入口，只记功能描述与技术原因，不收录对话原文；本页不重复。\n")
         .append("· 运行日志只在内存里，杀进程 / 重启后从第 1 条重新开始。\n")
         .append("· 沙箱跑不了 Android：日志聚合与文案是 JVM 真跑，不是真机抓包。\n")
         .append("· GitHub 连接超时是跨境链路问题，App 不承诺能打开；见更新日志 0.51。\n");
        return b.toString();
    }

    public static String full(android.content.Context c) {
        String crash = "";
        try { crash = CrashLog.read(c); } catch (Throwable ignore) {}
        return full(crash);
    }

    public static String title() {
        return "完整日志 · 运行 / 网络 / 翻译 / 崩溃 · v" + Changelog.CURRENT;
    }

    public static String note() {
        return "一处看全本次运行：操作（最新在前）/ 网络与超时 / 翻译词条 / 崩溃日志；"
             + "更新日志 44K 全文在菜单「更新日志」，不再塞进这里挡住开头。"
             + "可长按复制、可分享、可清空崩溃日志；不联网、不上报。";
    }
}

