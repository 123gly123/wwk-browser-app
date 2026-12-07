
package com.wanweiju.browser;

import android.app.Activity;
import android.app.DownloadManager;
import android.content.Context;
import android.database.Cursor;
import android.net.Uri;
import android.os.Environment;
import android.webkit.CookieManager;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

/**
 * 0.119：把下载交回系统 DownloadManager —— 用户实测自研太慢，认账。
 *
 * 为什么系统那条路在慢链路 / 时效签名直链上常常更快：
 *  · DownloadManager 是**系统独立进程**，App 从最近任务划掉后台它照样在跑
 *    （这正好补上 0.118 用户遇到的「划掉后台下载就没法下」）；
 *  · 系统侧有连接复用、后台保活、厂商对自家 CDN 的调度与重试策略；
 *  · 自研引擎每次都要自己 DNS / TCP / TLS / CDN 鉴权，且只能单流时更吃亏。
 * 0.96 收回全部下载的理由（ROM 剥掉多连接分段）只对大文件分段成立，不该一刀切。
 *
 * 如实边界：
 *  · 系统 DownloadManager **没有公开 pause / resume**，只有 remove；
 *    所以记录里给「取消下载（会删任务）」，不假装有暂停按钮；
 *  · 系统自己出下载/完成通知，不依赖 App 的通知权限，本版不新增任何权限申请；
 *  · 进度/速度/ETA 由系统算，App 只在打开记录时回查一次真实字节数，不编数字；
 *  · 部分 ROM 精简了系统下载服务 → enqueue 抛错就自动回退 App 自研，不静默丢任务。
 */
public final class SysDownload {
    private SysDownload() {}

    public static final String BACKEND = "sys";

    /** 交给系统下载器；返回系统 downloadId。失败抛异常，由 Dl 回退自研。 */
    public static long enqueue(Activity a, String url, String name, String referer) throws Exception {
        DownloadManager dm = (DownloadManager) a.getSystemService(Context.DOWNLOAD_SERVICE);
        if (dm == null) throw new Exception("本机没有系统下载服务（可能被 ROM 精简）");
        final String fname = Store.safeName(
                name != null && name.trim().length() > 0 ? name.trim() : AppDownload.guessName(url));

        DownloadManager.Request q = new DownloadManager.Request(Uri.parse(url));
        try { q.addRequestHeader("User-Agent", Net.UA); } catch (Throwable ignore) {}
        try { q.addRequestHeader("Accept", "*/*"); } catch (Throwable ignore) {}
        if (referer != null && referer.startsWith("http"))
            try { q.addRequestHeader("Referer", referer); } catch (Throwable ignore) {}
        try {
            String ck = CookieManager.getInstance().getCookie(url);
            if (ck != null && ck.length() > 0) q.addRequestHeader("Cookie", ck);
        } catch (Throwable ignore) {}
        try { q.setTitle(fname); } catch (Throwable ignore) {}
        try { q.setDescription("万维局浏览器 → 系统下载器"); } catch (Throwable ignore) {}
        try {
            q.setNotificationVisibility(
                    DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED);
        } catch (Throwable ignore) {}
        try { q.setMimeType(Store.mime(fname)); } catch (Throwable ignore) {}
        // 落到公共 Download：安装器 / 文件管理器都能看到，App 不需要额外存储权限
        q.setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, fname);

        long id = dm.enqueue(q);
        File pub = Store.publicDir();
        String path = new File(pub == null ? new File("/sdcard/Download") : pub, fname)
                .getAbsolutePath();
        DownloadBook.beginSys(a, url, fname, path, referer, id);
        DlBanner.message(a, "⬇ 已交给系统下载器", fname + "\n系统下载服务是独立进程，"
                + "划掉 App 后台也会继续；下载与完成通知由系统自己出。\n"
                + "回到「当前下载 / 往日下载」可回查真实进度。\n"
                + "如实：系统下载器不支持暂停 / 续传，只能取消任务。");
        return id;
    }

    /**
     * 回查所有系统任务的真实状态：完成就标 done 并写一条完成记录，
     * 失败写明原因，进行中更新真实已下字节。划掉后台再回来也能对上账。
     */
    public static int sync(Context c) {
        final List<DownloadBook.Task> sys = new ArrayList<DownloadBook.Task>();
        try {
            for (DownloadBook.Task t : DownloadBook.list(c))
                if (DownloadBook.isSys(t) && !DownloadBook.DONE.equals(t.state)
                        && t.sysId >= 0) sys.add(t);
        } catch (Throwable ignore) { return 0; }
        if (sys.isEmpty()) return 0;

        DownloadManager dm;
        try { dm = (DownloadManager) c.getSystemService(Context.DOWNLOAD_SERVICE); }
        catch (Throwable e) { return 0; }
        if (dm == null) return 0;

        long[] ids = new long[sys.size()];
        for (int i = 0; i < sys.size(); i++) ids[i] = sys.get(i).sysId;
        int changed = 0;
        Cursor cur = null;
        try {
            cur = dm.query(new DownloadManager.Query().setFilterById(ids));
            if (cur == null) return 0;
            int iId = cur.getColumnIndex(DownloadManager.COLUMN_ID);
            int iSt = cur.getColumnIndex(DownloadManager.COLUMN_STATUS);
            int iDone = cur.getColumnIndex(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR);
            int iTotal = cur.getColumnIndex(DownloadManager.COLUMN_TOTAL_SIZE_BYTES);
            int iReason = cur.getColumnIndex(DownloadManager.COLUMN_REASON);
            while (cur.moveToNext()) {
                long id = iId >= 0 ? cur.getLong(iId) : -1;
                DownloadBook.Task t = null;
                for (DownloadBook.Task x : sys) if (x.sysId == id) { t = x; break; }
                if (t == null) continue;
                int st = iSt >= 0 ? cur.getInt(iSt) : 0;
                long done = iDone >= 0 ? cur.getLong(iDone) : 0;
                long total = iTotal >= 0 ? cur.getLong(iTotal) : 0;
                if (st == DownloadManager.STATUS_SUCCESSFUL) {
                    File f = new File(t.path);
                    long size = f.exists() ? f.length() : (total > 0 ? total : done);
                    if (DownloadBook.doneFirst(c, t.id, size)) {
                        Store.addRec(c, new Store.Rec(t.name, t.url, t.path));
                        changed++;
                    }
                } else if (st == DownloadManager.STATUS_FAILED) {
                    String why = iReason >= 0 ? cur.getString(iReason) : "系统下载器返回失败";
                    if (why == null || why.length() == 0) why = "系统下载器返回失败（未给原因）";
                    if (DownloadBook.failFirst(c, t.id, why)) changed++;
                } else if (st == DownloadManager.STATUS_PAUSED) {
                    DownloadBook.sysProgress(c, t.id, done, total,
                            "系统下载器已暂停（多为等待 WiFi / 存储空间），由系统自行恢复");
                    changed++;
                } else {
                    DownloadBook.sysProgress(c, t.id, done, total,
                            "系统下载器进行中 · 真实已下 " + Util.size(done)
                                    + (total > 0 ? " / " + Util.size(total) : ""));
                    changed++;
                }
            }
        } catch (Throwable ignore) {
            // ROM 的 DownloadManager 可能不给查询权限：保持原记录，不编状态
        } finally { if (cur != null) try { cur.close(); } catch (Throwable ignore) {} }
        return changed;
    }

    /** 系统下载器没有 pause/resume，只有 remove；取消后任务留在记录里标失败，可再「移除记录」。 */
    public static boolean cancel(Context c, DownloadBook.Task t) {
        boolean removed = false;
        try {
            DownloadManager dm = (DownloadManager) c.getSystemService(Context.DOWNLOAD_SERVICE);
            if (dm != null && t.sysId >= 0) { dm.remove(t.sysId); removed = true; }
        } catch (Throwable ignore) {}
        DownloadBook.fail(c, t.id,
                "已取消系统下载任务（系统下载器没有公开暂停 / 续传接口，remove 会删任务与部分文件）");
        return removed;
    }

    public static String note() {
        return "0.119：下载默认交回系统 DownloadManager（独立进程 / 后台保活 / 划掉 App 也继续 / "
             + "系统自己出通知），UA / Referer / Cookie 照带；打开记录时回查真实字节数与状态，"
             + "完成补写一条完成记录。如实：系统没有 pause/resume，只有 remove，记录里给「取消」而非暂停；"
             + "ROM 精简掉下载服务时自动回退 App 自研。";
    }
}

