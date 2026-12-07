# -*- coding: utf-8 -*-
p = '/data/workspace/app/java/com/wanweiju/browser/Dl.py'.replace('Dl.py','Dl.java')
t = open(p, encoding='utf-8').read()

old = '''    public static void start(final Activity a, String url, final String customName) {
        start(a, url, customName, null);
    }

    /**
     * 0.51 ⑮：媒体嗅探专用重载。很多视频站校验 Referer / Cookie，
     * 裸交给 DownloadManager 会 403；这里带上当前页来源与本机该域 Cookie。
     * 回退自连写盘那条路不带自定义头，如实说明，不假装一致。
     */
    public static void start(final Activity a, String url, final String customName, final String referer) {
        String u = url == null ? "" : url.trim();
        if (u.length() == 0) { Util.toast(a, "先填下载地址"); return; }
        if (!Net.isUrl(u)) u = "https://" + u;
        final String finalUrl = u;

        if (!Prefs.sysDownload(a)) {
            ownDownload(a, finalUrl, customName);
            return;
        }
        sysDownload(a, finalUrl, customName, referer);
    }'''

new = '''    public static void start(final Activity a, String url, final String customName) {
        start(a, url, customName, null);
    }

    /**
     * 0.51 ⑯：所有下载入口（保存视频 / 音乐 / 图片 / 媒体、嗅探列表、下载当前地址、
     * 下载文件列表、查看器自填地址）统一先过「下载前确认」。
     * 确认框给「先预览（任意格式）/ 确认下载 / 复制地址 / 取消」四个出口；
     * 设置里可关掉确认回到点一下直接下。失败回退走 startNow，不会重复弹窗。
     */
    public static void start(final Activity a, String url, final String customName, final String referer) {
        String u = url == null ? "" : url.trim();
        if (u.length() == 0) { Util.toast(a, "先填下载地址"); return; }
        if (!Net.isUrl(u)) u = "https://" + u;
        final String finalUrl = u;
        if (DownloadGate.enabled(a)) {
            try { DownloadGate.confirm(a, finalUrl, customName, referer); return; }
            catch (Throwable e) { CrashLog.appendStatic(e); /* 弹窗失败就直下，不把下载卡死 */ }
        }
        startNow(a, finalUrl, customName, referer);
    }

    /**
     * 真正发起下载。带 Referer / Cookie 是 0.51 ⑮ 给媒体站校验用的；
     * 回退自连写盘那条路不带自定义头，如实说明，不假装一致。
     */
    public static void startNow(final Activity a, String url, final String customName, final String referer) {
        String u = url == null ? "" : url.trim();
        if (u.length() == 0) { Util.toast(a, "先填下载地址"); return; }
        if (!Net.isUrl(u)) u = "https://" + u;
        final String finalUrl = u;

        if (!Prefs.sysDownload(a)) {
            ownDownload(a, finalUrl, customName);
            return;
        }
        sysDownload(a, finalUrl, customName, referer);
    }'''

assert old in t, 'Dl.start 锚点未命中'
t = t.replace(old, new, 1)
open(p, 'w', encoding='utf-8').write(t)
print('Dl.java 收口完成')
