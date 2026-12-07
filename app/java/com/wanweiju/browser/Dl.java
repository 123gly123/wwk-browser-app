
package com.wanweiju.browser;

import android.app.Activity;

/**
 * 下载入口。0.119：**恢复系统下载器，并做成可切后端**。
 *
 * 0.96 曾把所有下载收归 App 自研（理由：部分 ROM 会剥掉多连接分段 / 断点续传 /
 * 保底看门狗，退回单连接）。但用户实测自研在慢链路 / 时效签名直链上更慢：
 * 自研每次要自己 DNS / TCP / TLS / CDN 鉴权，App 进程一死就全停；
 * 系统 DownloadManager 是独立进程，有后台保活与厂商 CDN 调度，划掉后台也继续。
 *
 * 现在按 {@link DownloadBackend} 分派：
 *  · 默认 SYSTEM → {@link SysDownload}（交系统，独立进程）
 *  · AUTO       → 签名直链 / 分享盘交系统，其余留自研，零探测
 *  · SELF       → {@link AppDownload}（大文件多连接、精确暂停续传、速度 ETA）
 *
 * 下载前确认（DownloadGate）保留；它只是弹窗，不决定由谁下载。
 * 系统下载服务被 ROM 精简时自动回退自研，不静默丢任务。
 */
public final class Dl {
    private Dl() {}

    public static void start(final Activity a, String url, final String customName) {
        start(a, url, customName, null);
    }

    public static void start(final Activity a, String url, final String customName, final String referer) {
        String u = url == null ? "" : url.trim();
        if (u.length() == 0) { Util.toast(a, "先填下载地址"); return; }
        if (!Net.isUrl(u)) u = "https://" + u;
        final String finalUrl = u;
        if (DownloadGate.enabled(a)) {
            try { DownloadGate.confirm(a, finalUrl, customName, referer); return; }
            catch (Throwable e) { CrashLog.appendStatic(e); }
        }
        startNow(a, finalUrl, customName, referer);
    }

    public static void startNow(final Activity a, String url, final String customName, final String referer) {
        String u = url == null ? "" : url.trim();
        if (u.length() == 0) { Util.toast(a, "先填下载地址"); return; }
        if (!Net.isUrl(u)) u = "https://" + u;
        // 0.119：默认交回系统下载器（独立进程 / 后台保活 / 划掉 App 也继续）。
        // 设置里可切「自动」或「App 自研」；零探测，不再为分派发任何额外请求。
        final String backend = DownloadBackend.choose(DownloadBackend.mode(a), u);
        if (DownloadBackend.SYSTEM.equals(backend)) {
            try {
                SysDownload.enqueue(a, u, customName, referer);
                Util.toast(a, "已交给系统下载器（划掉后台也会继续）");
                return;
            } catch (Throwable e) {
                String why = e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage();
                Util.toast(a, "系统下载器不可用（" + why + "），已自动回退 App 自研引擎");
                CrashLog.appendStatic(e);
            }
        }
        AppDownload.run(a, u, customName, referer);
    }

    /** 兼容旧调用点 */
    public static String guessName(String u) { return AppDownload.guessName(u); }
}

