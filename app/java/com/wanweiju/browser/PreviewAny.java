
package com.wanweiju.browser;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.ProgressDialog;
import android.content.DialogInterface;
import android.net.Uri;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.io.File;
import java.io.FileOutputStream;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/**
 * 0.51 ⑯：「下载前先预览一下」，而且任何格式都能预览。
 *
 * 之前 showFilePreview 只接本地 Uri，媒体嗅探出来的却是 http 地址，
 * 用户点「先预览」无从下手。这里把 URL 在后台取成一个临时副本
 * （≤ 8 MiB，带 Referer / Cookie），通过 FilesProvider 的 content:// Uri
 * 交给同一个预览对话框：文本看字、视频 / 音频原生播、图片真渲染、其它给 HEX。
 *
 * 如实边界：
 *   · 不是正式下载，只是本机临时副本，确认后才会落 Download；
 *   · 超过 8 MiB 只取前 8 MiB 并标截断，大视频可能只播开头或播不了；
 *   · 站点校验登录 / 防盗链时可能取不到，弹原因但保留「仍然下载」；
 *   · blob: / data: 没有可取的网络地址，直接说明，不假装能预览。
 */
public final class PreviewAny {
    private PreviewAny() {}

    /** 0.97：预览副本上限 8 → 32 MiB（只用于看一眼；正式下载仍写完整文件、不截断）。 */
    public static final long MAX = 32L * 1024 * 1024;
    public static final String AUTHORITY = "com.wanweiju.browser.files";

    /** 宿主负责把 content:// Uri 交给已有的预览对话框 */
    public interface Host {
        void onPreview(Uri u, String name, boolean truncated, long size, String onlineUrl);
    }

    public static boolean supported(String url) {
        return url != null && url.startsWith("http");
    }

    public static String refuseReason(String url) {
        if (url == null || url.length() == 0) return "下载地址为空";
        if (url.startsWith("blob:") || url.startsWith("data:"))
            return "这是浏览器内部地址，没有可下载的网络直链（blob: / MSE 常见）";
        if (!url.startsWith("http")) return "不是 http/https 地址，App 不能取来预览";
        return "";
    }

    /** 稳定文件名：同名覆盖，避免缓存无限膨胀；保留扩展名让预览能判类型 */
    public static String fileNameFor(String url, String name) {
        String ext = FilePreview.ext(name);
        if (ext.length() == 0) ext = FilePreview.ext(DownloadGate.guess(url));
        String e = ext.length() > 0 ? "." + ext.replaceAll("[^a-z0-9]", "").substring(0, Math.min(8, ext.length())) : ".bin";
        int h = (url == null ? 0 : url.hashCode());
        return "wwj_preview_" + Integer.toHexString(h) + e;
    }

    /** 纯字符串版本：JVM 验证用，不触发 android.net.Uri 的 Stub! */
    public static String uriText(String file) {
        return "content://" + AUTHORITY + "/" + file;
    }

    public static Uri uriFor(String file) {
        return Uri.parse(uriText(file));
    }

    public static String headersNote(boolean truncated, long size) {
        return truncated
            ? "临时预览副本：按需取前 " + FilePreview.sizeText(size) + "（预览上限 32 MiB，只用于看一眼）；正式下载会另存完整文件，不截断。大视频预览可能只播开头。"
            : "临时预览副本：" + FilePreview.sizeText(size) + "，不是正式下载，确认后才会落 Download。";
    }

    public static void open(final Activity a, final String url, final String name,
                            final String referer) {
        final String bad = refuseReason(url);
        if (bad.length() > 0) { fail(a, url, name, referer, bad); return; }

        final ProgressDialog pd = new ProgressDialog(a);
        pd.setTitle("正在取临时预览副本");
        pd.setMessage("预览按需取前 32 MiB · 正式下载写完整文件、不截断");
        pd.setCancelable(true);
        pd.show();

        new Thread(new Runnable() {
            public void run() {
                String err = null;
                Uri uri = null;
                boolean truncated = false;
                long size = 0;
                try {
                    Map<String, String> h = new HashMap<String, String>();
                    h.put("User-Agent", Net.UA_MOBILE);
                    h.put("Accept", "*/*");
                    if (referer != null && referer.startsWith("http")) h.put("Referer", referer);
                    try {
                        String ck = android.webkit.CookieManager.getInstance().getCookie(url);
                        if (ck != null && ck.length() > 0) h.put("Cookie", ck);
                    } catch (Throwable ignore) {}

                    Net.Raw r = Net.fetchRaw(url, 8000, h, MAX);
                    byte[] data = r.data;
                    size = data.length;
                    truncated = size >= MAX;
                    if (size == 0) throw new Exception("服务器返回空内容");

                    File dir = new File(a.getFilesDir(), "shared");
                    if (!dir.exists() && !dir.mkdirs()) throw new Exception("缓存目录不可用");
                    File f = new File(dir, fileNameFor(url, name));
                    FileOutputStream os = new FileOutputStream(f);
                    try { os.write(data); } finally { try { os.close(); } catch (Throwable ignore) {} }
                    uri = uriFor(f.getName());
                } catch (Throwable e) {
                    err = e.getMessage() == null || e.getMessage().length() == 0
                        ? e.getClass().getSimpleName() : e.getMessage();
                }
                final String why = err;
                final Uri u = uri;
                final boolean cut = truncated;
                final long sz = size;
                a.runOnUiThread(new Runnable() { public void run() {
                    try { if (pd.isShowing()) pd.dismiss(); } catch (Throwable ignore) {}
                    if (why != null || u == null) { fail(a, url, name, referer, why); return; }
                    if (a instanceof Host) {
                        ((Host) a).onPreview(u, name, cut, sz, url);
                    } else {
                        // 非 MainActivity（FileActivity / ViewerActivity）：至少把类型与地址摊开，不假装预览成功
                        LinearLayout box = new LinearLayout(a);
                        box.setOrientation(LinearLayout.VERTICAL);
                        int p = Util.dp(a, 16); box.setPadding(p, p, p, p);
                        TextView tv = Util.tv(a, "已取到临时副本：" + name + "\n"
                            + headersNote(cut, sz) + "\n\n" + url, 12, Util.TEXT);
                        tv.setTextIsSelectable(true);
                        box.addView(tv);
                        new AlertDialog.Builder(a).setTitle("预览信息").setView(box)
                            .setPositiveButton("仍然下载", new DialogInterface.OnClickListener() {
                                public void onClick(DialogInterface d, int w) { Dl.startNow(a, url, name, referer); }
                            }).setNegativeButton("关闭", null).show();
                    }
                }});
            }
        }, "wwj-preview").start();
    }

    private static void fail(final Activity a, final String url, final String name,
                             final String referer, String reason) {
        LinearLayout box = new LinearLayout(a);
        box.setOrientation(LinearLayout.VERTICAL);
        int p = Util.dp(a, 16); box.setPadding(p, p, p, p);
        box.addView(Util.tv(a, "预览不了这个文件", 16, Util.TEXT));
        TextView tv = Util.tv(a, reason + "\n\n" + (url == null ? "" : url)
            + "\n\n预览失败不等于下载失败，仍可直接交给系统下载器。", 12, Util.TEXT);
        tv.setTextIsSelectable(true);
        box.addView(tv);
        new AlertDialog.Builder(a).setTitle("预览失败 · " + name).setView(box)
            .setPositiveButton("仍然下载", new DialogInterface.OnClickListener() {
                public void onClick(DialogInterface d, int w) { Dl.startNow(a, url, name, referer); }
            })
            .setNegativeButton("取消", null).show();
    }

    public static String note() {
        return "任意格式下载前预览：后台取 ≤8 MiB 临时副本（带 Referer / Cookie），"
             + "文本 / 视频 / 音频 / 图片 / 二进制 HEX 都能看；blob: 与 MSE 没有直链如实说明；"
             + "超过 8 MiB 标截断；预览失败保留「仍然下载」；临时副本不等于正式下载。";
    }
}

