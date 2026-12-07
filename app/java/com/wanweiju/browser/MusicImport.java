
package com.wanweiju.browser;

import android.content.Context;
import android.webkit.CookieManager;
import java.io.File;
import java.util.HashMap;
import java.util.Map;

/**
 * 0.56：网页嗅探导入链路。
 * 内核拦到音频请求 → 这条类把带 Referer / Cookie 的字节流真正取回本机，
 * 再交给 MusicFiles / MusicRepo 落成一条普通记录。
 *
 * 不绕鉴权、不改响应、不拦 WebView 自己的请求：这里是一次独立的 GET，
 * 主文档与页面播放依旧由 WebView 走原路。取不到就明确报错，不写空文件假装入库。
 */
public final class MusicImport {
    private MusicImport() {}

    public static final long MAX_BYTES = 48L * 1024 * 1024;

    public static class Result {
        public File file;
        public String name;
        public long bytes;
        public String via = "";
    }

    public static Result fetch(Context c, String url, String referer) throws Exception {
        if (url == null || !url.startsWith("http"))
            throw new Exception("不是可取的 http(s) 音频/视频地址");
        Map<String, String> h = new HashMap<String, String>();
        if (referer != null && referer.length() > 0) h.put("Referer", referer);
        h.put("Accept", "audio/*,video/*,application/octet-stream,*/*");
        try {
            String ck = CookieManager.getInstance().getCookie(url);
            if (ck != null && ck.length() > 0) h.put("Cookie", ck);
        } catch (Throwable ignore) {}

        Net.Raw r = Net.fetchRaw(url, 20000, h, MAX_BYTES);
        if (r == null || r.data == null || r.data.length == 0)
            throw new Exception("没取到字节（站点可能要求登录 / 防盗链）");
        if (r.code >= 400) throw new Exception("服务器返回 " + HttpStatus.message(r.code));
        // 403 页 / HTML 错误页不能当成 mp3 入库，否则播放器只会报错
        if (looksHtml(r.data, r.contentType))
            throw new Exception("取回的是网页而不是音频/视频（多半是鉴权或防盗链页）");

        String name = MusicFiles.titleFromUrl(r.finalUrl != null && r.finalUrl.length() > 0 ? r.finalUrl : url);
        Result out = new Result();
        out.name = name;
        out.bytes = r.data.length;
        out.via = r.viaIp ? "自研 DNS 直连" : "常规连接";
        out.file = MusicFiles.saveBytes(c, name, r.data);
        return out;
    }

    private static boolean looksHtml(byte[] b, String ct) {
        if (ct != null && ct.toLowerCase(java.util.Locale.US).contains("text/html")) return true;
        int n = Math.min(b.length, 256), head = 0;
        for (int i = 0; i < n; i++) {
            char c = (char) (b[i] & 0xFF);
            if (c == '<') head++;
        }
        String s = new String(b, 0, n).toLowerCase(java.util.Locale.US);
        return s.contains("<!doctype html") || s.contains("<html") || head > 8;
    }

    /** 后台线程入口：返回 null 表示失败，reason 写进 out[0] */
    public static void asyncImport(final Context app, final String url, final String referer,
                                   final long repoId, final MusicImport.Callback cb) {
        new Thread(new Runnable() {
            public void run() {
                try {
                    Result r = fetch(app, url, referer);
                    MusicRepo d = MusicFiles.load(app);
                    long tid = d.addTrack(repoId, r.name, r.file.getAbsolutePath(),
                            MusicRepo.WEB, url);
                    if (tid < 0) throw new Exception("仓库已不存在，请重新选择");
                    MusicFiles.save(app, d);
                    cb.done(true, "已导入《" + r.name + "》· " + Util.size(r.bytes)
                            + " · " + r.via);
                } catch (final Exception e) {
                    cb.done(false, "导入失败：" + e.getMessage());
                }
            }
        }, "wwj-music-import").start();
    }

    public interface Callback { void done(boolean ok, String msg); }
}

