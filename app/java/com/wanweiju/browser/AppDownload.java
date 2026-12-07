
package com.wanweiju.browser;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.ProgressDialog;
import android.content.DialogInterface;
import android.os.Environment;

import java.io.*;
import java.net.HttpURLConnection;
import java.net.URLDecoder;
import java.util.*;

/**
 * 0.96：**所有下载都走 App 自研引擎，不再交给系统 DownloadManager**。
 *
 * 为什么改：部分 ROM（小米 / 华为 / OPPO / vivo 等）的下载服务会接管任务，
 * 把 App 里的多连接分段、断点续传、保底看门狗统统剥掉，退回单连接，
 * 于是 1–2 GB 的文件又变成几小时。0.94 只把「≥16 MiB 且后缀命中」切到自研，
 * 其余下载仍默认走系统下载器 —— 这版把这条路径整个关掉。
 *
 * 分派：
 *   · 命中本地缓存 → 毫秒级「秒回」，报告写明「本地复用、未走网络」
 *   · < 16 MiB      → 单连接 GET 流式写盘（1 个数据请求，零 Range）
 *   · ≥ 16 MiB      → head 探测 206 后走 FastDownload（多连接 / Plus / 检查点）
 *   · 服务端不支持 Range / head 失败 → 老实退回单连接整包，不假装并发
 *
 * 落盘：公共 Download 可写就用（APK 能被安装器扫到），否则 App 私有目录；
 * 两级都失败才明确报错，不静默丢文件。带 UA / Referer / Cookie，不再像旧回退那样裸连。
 */
public final class AppDownload {
    private AppDownload() {}

    public static final String ENGINE = "App 自研下载引擎（不交系统下载器）";

    public static void run(final Activity a, final String url, final String customName,
                           final String referer) { run(a, url, customName, referer, false); }

    public static void run(final Activity a, final String url, final String customName,
                           final String referer, final boolean force) {
        run(a, url, customName, referer, force, null, null);
    }

    /** 0.118：记录里点「继续」走这里，复用原路径与已下字节，不另起一个文件。 */
    public static void resume(Activity a, String id) {
        DownloadBook.Task t = DownloadBook.find(a, id);
        if (t == null) { Util.toast(a, "这条记录已不存在，可能已被清空"); return; }
        DownloadBook.resume(a, id);
        File out = new File(t.path);
        if (out.getParentFile() != null && !out.getParentFile().exists())
            out.getParentFile().mkdirs();
        run(a, t.url, t.name, t.referer, false, out, t);
        Util.toast(a, "已从记录继续：" + t.name);
    }

    private static void run(final Activity a, final String url, final String customName,
                            final String referer, final boolean force,
                            final File outOverride, final DownloadBook.Task resumeTask) {
        final String name = Store.safeName(customName != null && customName.trim().length() > 0
                ? customName.trim() : guessName(url));
        final File dir = pickDir(a);
        final File out = outOverride != null ? outOverride : new File(dir, name);
        final File fallback = new File(Store.sharedDir(a), name);
        final long t0 = System.nanoTime();

        ProConfig.sync(a); ProConfig.markSynced();
        PlusConfig.sync(a);
        // 0.118：开任务就登记，进度会节流落盘；划掉后台后记录里仍能看到这条
        DownloadBook.begin(a, url, name, out.getAbsolutePath(), referer);
        // 0.116：把设置里的「额外占用上限」灌进下载线程，并清掉上一条任务的基线
        FairShare.setRuntimePct(FairShare.pct(a));
        FairShare.global().reset();
        Map<String, String> headers = headers(url, referer, a);
        FastDownload.setRequestHeaders(headers);

        // ① 本地复用：不联网、不发请求。10 MB / 1 ms 只有这种「已经下过」才做得到。
        if (!force) {
            SmallCache.Hit hit = SmallCache.hit(a, url, out, fallback);
            if (hit.ok) {
                long us = (System.nanoTime() - t0) / 1000L;
                FastDownload.clearRequestHeaders();
                Store.addRec(a, new Store.Rec(name, url, hit.file.getAbsolutePath()));
                DownloadBook.done(a, out.getAbsolutePath(), hit.len);   // 0.118：秒回也算完成
                DownloadNotice.done(a, hit.file, hit.len, url);   // 0.99：秒回也弹通知，照样点开
                report(a, url, name, hit.file, hit.len, us, 0, true,
                        "本地复用 · 未走网络（本地文件完整且在 30 分钟内）", "");
                return;
            }
        } else SmallCache.invalidate(a, url);

        final ProgressDialog pd = new ProgressDialog(a);
        pd.setTitle("App 自研下载");
        pd.setMessage(name + "  ·  正在建立连接（探测最多 8 秒）…");
        pd.setProgressStyle(ProgressDialog.STYLE_HORIZONTAL);
        pd.setMax(100); pd.setCancelable(true);
        pd.setButton(DialogInterface.BUTTON_NEGATIVE, "后台继续", new DialogInterface.OnClickListener() {
            public void onClick(DialogInterface d, int w) { pd.dismiss(); }
        });
        pd.show();

        new Thread(new Runnable() { public void run() {
            DownloadNotice.start(a, name, out.getAbsolutePath());   // 0.99：一开始就弹通知
            FastDownload.setRequestHeaders(headers(url, referer, a));
            String hold = PlusConfig.active(PlusConfig.KEEPALIVE)
                    ? DownloadKeepAlive.acquire(a, DownloadKeepAlive.MAX_HOLD_MS) : "未开启 Plus 防休眠";
            String mode = "", extra = "";
            long size = 0; int requests = 0; String err = "";
            File result = out;
            try {
                // 0.96：GitHub 先解析到最终 CDN 直链，后续 head / 分段都打这个 URL
                String dlUrl = url;
                GitHubFast.Resolved gh = null;
                if (GitHubFast.isGithub(url)) {
                    gh = GitHubFast.resolve(url);
                    dlUrl = gh.url.length() > 0 ? gh.url : url;
                    mode = gh.note + " · ";
                }
                // 0.97：旧链路首字节之前要串行发 2 次独立探测
                //      （AppDownload.head 的 HEAD + FastDownload.head 的 Range 0-0），
                //      每次都是全新 TCP + TLS + CDN 鉴权，带 jwt 的分享链接尤其慢，
                //      UI 就一直卡在「连接中 0%」。现在：
                //        · 签名 / 一次性 token 链接 → 零探测，直接 GET 流式写盘
                //        · 其余 → 只由 FastDownload 内部做唯一一次探测，不再重复发 HEAD
                final ProgressDialog fpd = pd;
                final String fname = name;
                final Runnable connected = new Runnable() { public void run() {
                    a.runOnUiThread(new Runnable() { public void run() {
                        if (fpd.isShowing()) fpd.setMessage(fname + "  ·  已连上，正在接收数据…");
                    }});
                }};
                final long[] lastPaint = { 0L };
                final FastDownload.Progress prog = new FastDownload.Progress() {
                    public void on(final long done, final long tot, final String msg) {
                        // 0.115：先喂测速器，进度框 / 横幅 / 通知共用同一行速度与 ETA
                        DownloadNotice.progress(a, fname, out.getAbsolutePath(), done, tot);
                        // 0.118：进度按 1 MiB / 2 秒节流写进记录，杀后台也不丢
                        DownloadBook.progress(a, out.getAbsolutePath(), done, tot);
                        // 0.116：实测吞吐作为公平带宽的基线，不自己另算一套
                        FairShare.global().noteThroughput(
                                DownloadNotice.currentBps(out.getAbsolutePath()),
                                FairShare.runtimePct());
                        final String sp = DownloadNotice.speedLine(out.getAbsolutePath());
                        // 0.119：首 256 KiB 每 64 KiB 都回调，但对话框不必每块都 post 主线程；
                        // 400 ms 刷一次，测速/任务簿落盘照常走，不丢数据、不拖慢下载。
                        long now = System.currentTimeMillis();
                        if (done > 0 && done < tot && now - lastPaint[0] < 400L) return;
                        lastPaint[0] = now;
                        a.runOnUiThread(new Runnable() { public void run() {
                            if (!fpd.isShowing()) return;
                            if (tot > 0) fpd.setProgress((int) Math.min(100, done * 100 / tot));
                            fpd.setMessage(fname + "  ·  " + Util.size(done) + " / "
                                    + Util.size(tot) + (sp.length() > 0 ? "  ·  " + sp : "")
                                    + "  ·  " + msg);
                        }});
                    }
                };
                boolean signed = isSignedUrl(dlUrl);
                // 0.118：从记录「继续」时先看段文件还在不在——
                // 在 → 交回 FastDownload，由检查点 / 已完成段自动跳过；
                // 不在 → 单连接发 Range 从已下字节续写，不再从头重下。
                File seg0 = out.getParentFile() == null ? null
                        : new File(out.getParentFile(), "." + out.getName() + ".part.s0");
                boolean hasSegFiles = seg0 != null && seg0.exists();
                boolean resumeDirect = resumeTask != null && resumeTask.done > 0 && !hasSegFiles;
                // 0.117：签名直链不再一律单连接。一次 1.5 s 的 0-0 Range 探测，
                // 支持分段且 ≥16 MiB 就走多连接；不支持立即回退，最多多花 1.5 s。
                SignedProbe sp = (!resumeDirect && signed) ? signedRangeProbe(dlUrl) : null;
                if (resumeDirect) {
                    mode += "从记录恢复 · 单连接续传（已下 " + Util.size(resumeTask.done)
                          + "）· 不删已写字节";
                    Direct d = direct(dlUrl, out, resumeTask.total, connected, prog,
                            resumeTask.done);
                    requests = 1;
                    size = d.len; result = out;
                } else if (signed || gh != null && gh.codeload) {
                    if (sp != null && sp.ok) {
                        mode += "签名直链 · 1 次 Range 探测确认可分段（" + sp.why
                              + "）→ 多连接分段，不再单流干等";
                        FastDownload.Result r = FastDownload.fetch(
                                Collections.singletonList(dlUrl), out, null, null, 0,
                                prog, FastDownload.Strategy.AUTO, ProConfig.Caps.ALL);
                        requests = (int) r.requestCount + 1;   // +1 = 那次 0-0 探测
                        if (r.error.length() > 0) throw new Exception(r.error);
                        size = r.size; result = out; extra = r.text();
                    } else {
                        mode += signed
                                ? "签名 / 一次性 token 链接 · 零探测单连接（不白等 HEAD / Range 探测）"
                                  + (sp != null ? "〔探测：" + sp.why + "，已回退〕" : "")
                                : "GitHub archive · 单连接流式（跳过 Range 探测）";
                        Direct d = direct(dlUrl, out, -1, connected, prog);
                        requests = 1 + (sp != null ? 1 : 0);
                        size = d.len; result = out;
                    }
                } else {
                    mode += "≥16 MiB 自动分流 · App 不再重复发 HEAD（唯一一次探测在引擎内）";
                    FastDownload.Result r = FastDownload.fetch(
                            Collections.singletonList(dlUrl), out, null, null, 0,
                            prog, FastDownload.Strategy.AUTO, ProConfig.Caps.ALL);
                    requests = (int) r.requestCount;
                    if (r.error.length() > 0) throw new Exception(r.error);
                    size = r.size;
                    extra = r.text();
                }
                if (size <= 0) throw new Exception("没有收到数据");
                FastDownload.clearRequestHeaders();
                SmallCache.put(a, url, result, "");
                FastDownload.markSuccess();
                if (PlusConfig.active(PlusConfig.KEEPALIVE)) DownloadKeepAlive.release();
                long us = (System.nanoTime() - t0) / 1000L;
                finish(a, pd, url, name, result, size, us, requests, false,
                        mode + " · " + ENGINE + "\n防休眠：" + hold, extra);
            } catch (Exception e) {
                FastDownload.clearRequestHeaders();
                if (PlusConfig.active(PlusConfig.KEEPALIVE)) DownloadKeepAlive.release();
                // 0.118：记录里点「暂停」→ 不是失败，不删段、不弹失败框，状态写进记录
                final DownloadBook.PausedException paused = DownloadBook.unwrapPaused(e);
                if (paused != null) {
                    DownloadBook.pause(a, out.getAbsolutePath(),
                            "已暂停于 " + Util.size(paused.done) + "；点记录里的「继续」接着下",
                            paused.done);
                    a.runOnUiThread(new Runnable() { public void run() {
                        if (pd.isShowing()) pd.dismiss();
                        DlBanner.message(a, "⏸ 下载已暂停", name + "\n已保留 "
                                + Util.size(paused.done) + "，记录里点「继续」从已下字节接着下。\n"
                                + "划掉后台不会继续下载，但这条记录不会丢。");
                        Util.toast(a, "已暂停，已下 " + Util.size(paused.done) + " 已写进记录");
                    }});
                    return;
                }
                err = e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage();
                DownloadBook.fail(a, out.getAbsolutePath(), err);
                DownloadNotice.fail(a, name, out.getAbsolutePath(), url, err);
                final String why = err;
                a.runOnUiThread(new Runnable() { public void run() {
                    if (pd.isShowing()) pd.dismiss();
                    new AlertDialog.Builder(a).setTitle("下载失败")
                        .setMessage(name + "\n" + why + "\n\n未交系统下载器；已下好的段保留，"
                                + "重下会自动续传。可复制地址到系统浏览器，或点「重新下载」清缓存再试。")
                        .setPositiveButton("好", null).show();
                }});
            }
        }}, "wwj-appdl").start();
    }

    // ------------------------------ 内部 ------------------------------

    private static File pickDir(Activity a) {
        File pub = Store.publicDir();
        if (pub != null && pub.exists() && pub.canWrite()) return pub;
        try {
            File t = new File(pub, ".wwj_probe");
            if (t.createNewFile()) { t.delete(); return pub; }
        } catch (Throwable ignore) {}
        return Store.sharedDir(a);
    }

    private static Map<String, String> headers(String url, String referer, Activity a) {
        LinkedHashMap<String, String> h = new LinkedHashMap<String, String>();
        h.put("User-Agent", Net.UA);
        h.put("Accept", "*/*");
        h.put("Accept-Encoding", "identity");
        if (referer != null && referer.startsWith("http")) h.put("Referer", referer);
        try {
            String ck = android.webkit.CookieManager.getInstance().getCookie(url);
            if (ck != null && ck.length() > 0) h.put("Cookie", ck);
        } catch (Throwable ignore) {}
        return h;
    }

    /** 0.97：带时效签名 / 一次性 token 的分享下载链接。
     *  这类 CDN 往往不支持 HEAD / Range，探测纯属白等鉴权回源；直接 GET 最快。 */
    public static boolean isSignedUrl(String u) {
        if (u == null) return false;
        String low = u.toLowerCase(Locale.US);
        String[] keys = { "jwt=", "token=", "signature=", "q-signature", "x-amz-signature",
                          "x-cos-security-token", "sign=", "ossaccesskeyid", "expires=" };
        for (String k : keys) if (low.contains(k)) return true;
        return false;
    }

    public static final class Probe {
        public boolean ok, ranges; public long total = -1, requests;
        public String etag = "", err = "";
    }

    /** 0.117 结果：签名直链到底支不支持分段。 */
    public static final class SignedProbe {
        public boolean ok, ranges; public long total = -1; public String why = "";
    }

    /**
     * 0.117：签名直链以前一律「零探测单连接」，跨洋 CDN 单流常常只有几十 KiB/s，
     * 1 MB 要下很久。这里只发**一次** 0-0 Range（1.5 s 超时、不读正文）：
     * 返回 206 就说明 CDN 允许分段，改走多连接；200 / 403 / 超时立即回退单连接，
     * 最多多花 1.5 s，不白等也不假装加速。
     */
    public static SignedProbe signedRangeProbe(String url) {
        SignedProbe p = new SignedProbe();
        HttpURLConnection c = null;
        try {
            c = FastDownload.openPublic(url);
            c.setConnectTimeout(1500);
            c.setReadTimeout(1500);
            c.setInstanceFollowRedirects(true);
            c.setRequestProperty("Accept-Encoding", "identity");
            c.setRequestProperty("Range", "bytes=0-0");
            int code = c.getResponseCode();
            String cr = c.getHeaderField("Content-Range");
            String ar = c.getHeaderField("Accept-Ranges");
            if (code == 206) {
                p.ranges = true;
                if (cr != null) {
                    int i = cr.lastIndexOf('/');
                    if (i >= 0) try { p.total = Long.parseLong(cr.substring(i + 1).trim()); }
                    catch (Throwable ignore) {}
                }
                p.ok = p.total > 16L * 1024 * 1024;   // 小文件分段反而慢，照旧单连接
                p.why = p.ok ? "206 支持分段，总长 " + Util.size(p.total)
                             : "206 但文件太小，分段不划算";
            } else {
                p.why = HttpStatus.shortLabel(code) + " 不支持 Range（无法续传，将从头下载）";
            }
            if (ar != null && ar.toLowerCase(Locale.US).contains("bytes")) p.ranges = true;
        } catch (Throwable e) {
            p.why = "探测超时/失败：" + (e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage());
        } finally { if (c != null) try { c.disconnect(); } catch (Throwable ignore) {} }
        return p;
    }

    /** 轻量 HEAD：不下载正文。405 / 不支持就返回 ok=false，调用方退回单连接 GET。 */
    public static Probe head(String url) {
        Probe p = new Probe();
        HttpURLConnection c = null;
        try {
            c = FastDownload.openPublic(url);
            c.setRequestMethod("HEAD");
            c.setConnectTimeout(FastDownload.PROBE_CONNECT_MS);
            c.setReadTimeout(FastDownload.PROBE_READ_MS);
            c.setInstanceFollowRedirects(true);
            p.requests = 1;
            int code = c.getResponseCode();
            if (code >= 200 && code < 300) {
                p.ok = true;
                p.total = parseLen(c.getHeaderField("Content-Length"));
                p.etag = nullToEmpty(c.getHeaderField("ETag"));
                String ar = nullToEmpty(c.getHeaderField("Accept-Ranges"));
                p.ranges = "bytes".equalsIgnoreCase(ar) || ar.toLowerCase(Locale.US).contains("bytes");
            } else p.err = HttpStatus.shortLabel(code);
        } catch (Throwable e) { p.err = e.getClass().getSimpleName(); }
        finally { if (c != null) try { c.disconnect(); } catch (Throwable ignore) {} }
        return p;
    }

    public static final class Direct { public long len; public String etag = ""; public int code; }
    /** 单连接 GET 流式写盘：内存恒定 64 KiB，小文件最快，不做 Range、不合并。 */
    /** 0.97：正式下载始终写完整文件，绝不截前 N MiB。onConnected 在响应头到达时回调，
     *  让 UI 立刻从「连接中」变成「已连上」，不再 0% 干等。 */
    public static Direct direct(String url, File out, long expect) throws Exception {
        return direct(url, out, expect, null, null);
    }
    public static Direct direct(String url, File out, long expect, Runnable onConnected) throws Exception {
        return direct(url, out, expect, onConnected, null);
    }
    /** 0.115：带进度回调。带 jwt 的 GitHub 签名直链以前走这条单连接分支，
     *  循环里一次回调都没有 → 横幅永远「连接中…」，更没有速度 / ETA。 */
    public static Direct direct(String url, File out, long expect, Runnable onConnected,
                                FastDownload.Progress cb) throws Exception {
        return direct(url, out, expect, onConnected, cb, 0);
    }

    /** 0.118：resumeFrom>0 时发 Range 从已下字节续写；服务端回 200 就老实从头重下。 */
    public static Direct direct(String url, File out, long expect, Runnable onConnected,
                                FastDownload.Progress cb, long resumeFrom) throws Exception {
        Direct d = new Direct();
        HttpURLConnection c = FastDownload.openPublic(url);
        InputStream in = null; FileOutputStream fo = null;
        try {
            c.setConnectTimeout(FastDownload.CONNECT_TIMEOUT);
            c.setReadTimeout(FastDownload.READ_TIMEOUT);
            c.setInstanceFollowRedirects(true);
            long existing = 0;
            if (resumeFrom > 0 && out.exists() && out.length() >= resumeFrom) {
                existing = resumeFrom;
                c.setRequestProperty("Range", "bytes=" + existing + "-");
            }
            d.code = c.getResponseCode();
            if (onConnected != null) try { onConnected.run(); } catch (Throwable ignore) {}
            if (d.code != 200 && d.code != 206) throw new Exception(HttpStatus.message(d.code));
            d.etag = nullToEmpty(c.getHeaderField("ETag"));
            boolean append = d.code == 206 && existing > 0;
            if (d.code == 200) existing = 0;   // 忽略 Range：不假装续传，从头重下
            long cl = parseLen(c.getHeaderField("Content-Length"));
            if (cl > 0) expect = existing + cl;   // 206 的 Content-Length 只是剩余长度
            in = c.getInputStream();
            fo = new FileOutputStream(out, append);
            byte[] b = new byte[FastDownload.STREAM_BUF]; int x; long got = 0, lastCb = 0;
            while ((x = in.read(b)) > 0) {
                fo.write(b, 0, x); got += x;
                if (DownloadBook.shouldPause())
                    throw new DownloadBook.PausedException(existing + got);
                // 0.117：慢速签名直链上 1 MiB 要几十秒，旧版前 1 MiB 一个数字都不给，
                // 用户看到的就是「下 1MB 好久、预计时间算半天」。首 256 KiB 每块
                // （64 KiB）就回报一次，之后仍按 1 MiB 降频，不往主线程狂 post
                // （其余时段仍是每 1 MiB 才回报一次，GB 级不会退化成按块刷 UI）。
                long step = got < 256L * 1024L ? 64L * 1024L : 1024L * 1024L;
                if (cb != null && got - lastCb >= step) {
                    lastCb = got;
                    cb.on(existing + got, expect > 0 ? expect : existing + got, "单连接流式写盘");
                }
            }
            fo.flush();
            long total = existing + got;
            if (cb != null) cb.on(total, expect > 0 ? expect : total, "单连接接收完成");
            if (expect > 0 && total != expect)
                throw new Exception("收到 " + total + " B ≠ 声明的 " + expect + " B");
            d.len = total;
            return d;
        } finally {
            Util.close(in); Util.close(fo);
            try { c.disconnect(); } catch (Throwable ignore) {}
        }
    }

    /** 0.127：自动同步到系统「下载」的上限，超了不拖慢完成回调，如实写明 */
    public static final long MAX_PUBLISH = 512L * 1024 * 1024;

    private static void finish(Activity a, ProgressDialog pd, final String url, final String name,
                               final File f, final long size, final long us, final int requests,
                               final boolean cache, final String mode, final String extra) {
        if (Prefs.protectFiles(a)) f.setReadOnly();
        Store.addRec(a, new Store.Rec(name, url, f.getAbsolutePath()));
        DownloadBook.done(a, f.getAbsolutePath(), size);   // 0.118：记录里标「已完成」
        DownloadNotice.done(a, f, size, url);   // 0.99：完成即弹，点通知直接打开 / 安装

        // 0.127：「表面放系统下载，后台却是万维局加速」—— 传输仍由自研引擎跑
        // （.part / 检查点 / 暂停续传全在私有目录不动），完成后把**成品副本**发布到
        // 公共 Download，让文件管理器 / 安装器能看见。系统下载器的任务列表里不会有
        // 这条（那条只能由 DownloadManager 自己 enqueue），如实写，不假装。
        final String publish = publishNote(a, f, name, size, cache);
        final String fullExtra = (extra == null ? "" : extra) + publish;
        a.runOnUiThread(new Runnable() { public void run() {
            if (pd.isShowing()) pd.dismiss();
            report(a, url, name, f, size, us, requests, cache, mode, fullExtra);
            if (a instanceof FileActivity) ((FileActivity) a).reload();
        }});
    }

    /** 0.127：生成「落点 / 传输」如实说明，纯逻辑不弹窗。 */
    private static String publishNote(Activity a, File f, String name, long size, boolean cache) {
        if (cache) return "\n落点：本地复用，未重复同步到系统「下载」。";
        if (!Prefs.selfDlPublish(a))
            return "\n落点：App 私有目录（设置里「自研下载同步到系统下载」已关）。";
        if (size > MAX_PUBLISH)
            return "\n落点：超过 " + Util.size(MAX_PUBLISH) + "，未自动同步；"
                 + "可在文件页点「存到公共下载」手动另存。";
        try {
            File pub = Store.exportPublic(a, f, name);
            return "\n落点：" + Store.exportNote(pub)
                 + "\n传输：万维局加速（App 自研引擎）· 私有原件仍是任务簿 / 续传主本。"
                 + "\n如实：系统「下载」目录看得见，但系统下载器的任务列表不会有这条记录。";
        } catch (Throwable e) {
            String why = e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage();
            return "\n落点：同步到系统「下载」失败（" + why
                 + "），文件仍完整保存在 App 私有目录。";
        }
    }

    private static void report(Activity a, final String url, final String name, final File f,
                               final long size, final long us, final int requests,
                               final boolean cache, final String mode, final String extra) {
        long ms = us / 1000;
        double bps = ms > 0 ? size * 1000.0 / ms : 0;
        StringBuilder b = new StringBuilder();
        b.append("文件：").append(name).append(" · ").append(Util.size(size)).append('\n');
        b.append("引擎：").append(ENGINE).append('\n');
        b.append(mode).append('\n');
        b.append("耗时 ").append(us).append(" μs（").append(ms).append(" ms）· HTTP 请求 ")
         .append(requests).append(" 个 · 实测 ").append(Util.size((long) bps)).append("/s\n");
        b.append(FairShare.global().summary(FairShare.runtimePct())).append('\n')
         .append("（按 RFC 6817 的 100 ms 目标附加时延让路；只约束本机连接，"
                 + "不改内核拥塞控制 / 不改路由器 / 不碰别的设备）\n");
        if (cache) {
            b.append("✔ 本地复用，未走网络；再点一次仍是秒回。\n")
             .append("要拿新版请点「重新下载」清掉这一条缓存。\n");
        } else {
            b.append("分档目标：").append(PlusConfig.planTextFor(size)).append('\n');
            b.append("本次 ").append(PlusConfig.meetsDeadline(size, bps) ? "达标 ✔" : "未达标（如实写，不保证）")
             .append(" · 预计 ").append(PlusConfig.hms(PlusConfig.etaSeconds(size, bps))).append('\n');
        }
        if (size < 10L * 1024 * 1024)
            b.append("\n").append(PlusConfig.instantNote(size)).append('\n');
        if (extra != null && extra.length() > 0) b.append('\n').append(extra);
        b.append("\n位置：").append(f.getAbsolutePath())
         .append("\n\n已弹系统通知：点通知直接打开 / 安装，或点「复制路径」。");
        AlertDialog.Builder d = new AlertDialog.Builder(a).setTitle(cache ? "已秒回（本地复用）" : "下载完成")
                .setMessage(b.toString()).setPositiveButton("好", null);
        if (cache) d.setNeutralButton("重新下载", new DialogInterface.OnClickListener() {
            public void onClick(DialogInterface x, int w) { run(a, url, name, null, true); }
        });
        d.show();
    }

    private static long parseLen(String s) {
        try { return s == null ? -1 : Long.parseLong(s.trim()); } catch (Exception e) { return -1; }
    }
    private static String nullToEmpty(String s) { return s == null ? "" : s; }

    public static String guessName(String u) {
        String name = "";
        try {
            int q = u.indexOf('?');
            String path = q > 0 ? u.substring(0, q) : u;
            int slash = path.lastIndexOf('/');
            name = slash >= 0 ? path.substring(slash + 1) : path;
            name = java.net.URLDecoder.decode(name, "UTF-8");
        } catch (Exception e) { name = ""; }
        name = name.replaceAll("[\\\\/:*?\"<>|\\r\\n]", "_").trim();
        if (name.length() == 0 || name.length() > 80
                || !name.matches("(?i).+\\.[a-z0-9]{1,8}")) {
            name = "wwj_" + System.currentTimeMillis();
            String low = u.toLowerCase(Locale.US);
            if (low.contains(".apk")) name += ".apk";
            else if (low.contains(".zip")) name += ".zip";
            else if (low.contains(".pdf")) name += ".pdf";
            else if (low.contains(".mp4")) name += ".mp4";
            else name += ".bin";
        }
        return name;
    }
}

