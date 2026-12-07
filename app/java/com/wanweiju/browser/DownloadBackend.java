
package com.wanweiju.browser;

import android.content.Context;

import java.util.Locale;

/**
 * 0.119：下载后端选择 —— 用户实测「自研太慢，还不如交给系统下载」，认账并把选择权交回去。
 *
 * 0.96 当年把所有下载从系统 DownloadManager 收回来，理由是部分 ROM 会剥掉
 * 多连接分段 / 断点续传 / 保底看门狗，退回单连接。这条理由**只对大文件分段成立**，
 * 不该一刀切：自研引擎每次要自己 DNS / TCP / TLS / CDN 鉴权，App 进程一死就全停
 * （0.118 用户刚遇到的「划掉后台就没法下」）；系统下载服务是独立进程，
 * 有后台保活、连接复用、厂商对自家 CDN 的调度，慢链路 / 时效签名直链上常常更快。
 *
 * 三档：
 *  · SYSTEM（默认，本轮按用户诉求改）：全部交系统下载器
 *  · AUTO：零探测，只看 URL 特征 —— 时效签名 / 分享盘 / CDN 直链交系统，其余留自研分段
 *  · SELF：全部自研，保留大文件多连接、精确暂停 / 续传、任务簿速度 ETA
 *
 * 如实：系统 DownloadManager 没有公开 pause/resume API，只有 remove；
 * 所以系统后端记录里给的是「取消下载（会删任务）」，不假装有暂停按钮。
 */
public final class DownloadBackend {
    private DownloadBackend() {}

    public static final String SYSTEM = "system", AUTO = "auto", SELF = "self";
    public static final String PREF = "dlBackend";
    public static final String DEFAULT = SYSTEM;

    public static boolean isMode(String m) {
        return SYSTEM.equals(m) || AUTO.equals(m) || SELF.equals(m);
    }

    public static String mode(Context c) {
        try {
            String m = Prefs.raw(c, PREF, DEFAULT);
            return isMode(m) ? m : DEFAULT;
        } catch (Throwable e) { return DEFAULT; }
    }
    public static void setMode(Context c, String m) {
        Prefs.setRaw(c, PREF, isMode(m) ? m : DEFAULT);
    }

    public static String label(String m) {
        if (SELF.equals(m)) return "App 自研（大文件多连接 / 可暂停续传）";
        if (AUTO.equals(m)) return "自动（签名直链交系统，其余自研，零探测）";
        return "系统下载器（默认 · 快 / 划掉后台继续 / 系统通知）";
    }

    /** 纯函数，JVM 可真跑：按后端档位 + URL 决定这次用谁，不发任何探测请求。 */
    public static String choose(String mode, String url) {
        if (SELF.equals(mode)) return SELF;
        if (SYSTEM.equals(mode)) return SYSTEM;
        return isSlowOrSigned(url) ? SYSTEM : SELF;   // AUTO
    }

    /**
     * 时效签名 / 一次性 token / 分享盘 / GitHub release CDN：这些正是自研最容易慢的
     * 场景（每次自己重做鉴权回源、单流限速），交系统下载器更划算。零探测、只看字符串。
     */
    public static boolean isSlowOrSigned(String u) {
        if (u == null) return false;
        String low = u.toLowerCase(Locale.US);
        String[] keys = { "jwt=", "token=", "signature=", "q-signature", "x-amz-signature",
                          "x-cos-security-token", "sign=", "ossaccesskeyid", "expires=",
                          "release-assets.githubusercontent.com", "objects.githubusercontent.com",
                          "codeload.github.com", "share.feijipan.com", "pan.", "aliyuncs.com",
                          "myqcloud.com", "q-sign-time" };
        for (String k : keys) if (low.contains(k)) return true;
        return false;
    }

    /** 系统后端不支持暂停 / 续传，记录里按钮必须如实换文案。 */
    public static String pauseLabel(String backend) {
        return "sys".equals(backend) ? "⏹ 取消下载（系统无暂停接口）" : "⏸ 暂停";
    }

    public static String note() {
        return "0.119：默认把下载交回系统 DownloadManager（独立进程 / 后台保活 / 划掉 App 也继续），"
             + "设置里可切「自动」或「App 自研」；AUTO 零探测只看 URL 特征。"
             + "如实：系统下载器没有公开 pause/resume，只有 remove，记录里给的是取消而非暂停。";
    }
}

