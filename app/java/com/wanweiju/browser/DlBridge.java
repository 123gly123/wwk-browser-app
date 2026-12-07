
package com.wanweiju.browser;

import android.app.Activity;
import android.os.Environment;
import android.webkit.JavascriptInterface;

import java.io.*;

/**
 * 0.96：官网单文件内嵌版的下载桥。
 *
 * 「官网下载会下载失败」的真因：官网用 Blob / data URL 触发下载，App 的
 * DownloadListener 把这类 URL 当普通 http 地址交给下载器，拼上 https:// 前缀后必然失败。
 * 现在官网 JS 检测到本桥，直接把内嵌的 base64 交给 App 自己写盘：
 * 零网络、零 Blob、零系统下载器，也不受内置预览拦下载的影响。
 *
 * 返回 true 只代表「已受理」；真正写盘在子线程，完成后弹提示并登记到「下载文件」。
 */
public final class DlBridge {
    private final Activity a;

    public DlBridge(Activity a) { this.a = a; }

    @JavascriptInterface
    public boolean saveBase64(final String b64, final String name) {
        if (b64 == null || b64.length() < 16) return false;
        new Thread(new Runnable() { public void run() {
            File out = null; long len = 0; String err = "";
            try {
                String n = Store.safeName(name == null || name.trim().length() == 0
                        ? "wwj_embedded.bin" : name.trim());
                File pub = Store.publicDir();
                File dir = (pub != null && pub.exists() && pub.canWrite()) ? pub : Store.sharedDir(a);
                out = new File(dir, n);
                byte[] data = android.util.Base64.decode(
                        b64.replaceAll("\\s+", ""), android.util.Base64.DEFAULT);
                FileOutputStream fo = new FileOutputStream(out);
                try { fo.write(data); fo.flush(); } finally { fo.close(); }
                len = data.length;
                if (Prefs.protectFiles(a)) out.setReadOnly();
                Store.addRec(a, new Store.Rec(n, "内嵌版官网（本地写盘，未联网）", out.getAbsolutePath()));
                // 0.99：从官网点「立即下载」也弹同一条通知，点通知直接安装
                DownloadNotice.done(a, out, len, null);
            } catch (Throwable e) {
                err = e.getClass().getSimpleName() + (e.getMessage() == null ? "" : "：" + e.getMessage());
                if (out != null) DownloadNotice.fail(a, out.getName(), out.getAbsolutePath(), null, err);
            }
            final File f = out; final long L = len; final String why = err;
            a.runOnUiThread(new Runnable() { public void run() {
                if (why.length() == 0)
                    Util.toast(a, "已写盘并弹出通知：" + (f == null ? "" : f.getName())
                            + "（" + Util.size(L) + "）· 点通知直接安装");
                else Util.toast(a, "内嵌写盘失败：" + why + "；请点「用 data 链接另存」或系统浏览器打开本页");
            }});
        }}, "wwj-embeddl").start();
        return true;
    }

    /** 供 JS 探测，避免旧官网误判 */
    @JavascriptInterface
    public String engine() { return AppDownload.ENGINE; }
}

