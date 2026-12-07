
package com.wanweiju.browser;

import android.content.Context;
import android.database.Cursor;
import android.net.Uri;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.URLDecoder;
import java.util.Locale;

/**
 * 0.56：音乐仓库的本机存储。
 * 文件放在 getFilesDir()/music/（App 私有，不进公共 Download、不进备份扫描），
 * 索引放在 getFilesDir()/music_repo.txt，写时先 tmp 再 rename，断电不写半截。
 */
public final class MusicFiles {
    private MusicFiles() {}

    private static final String[] AUDIO_EXT = {
        ".mp3", ".wav", ".m4a", ".aac", ".flac", ".ogg", ".oga", ".opus", ".wma", ".amr", ".aiff"
    };
    /** 0.68：音乐仓库也能装 MP4 / 其它视频，画面由 MusicVideoActivity 挂到同一个播放器 */
    private static final String[] VIDEO_EXT = {
        ".mp4", ".m4v", ".mov", ".3gp", ".webm", ".mkv", ".avi", ".ts", ".m2ts", ".flv"
    };

    public static boolean isAudioUrl(String url) {
        if (url == null) return false;
        String full = url.toLowerCase(Locale.US);
        // 0.56：mime=audio 常挂在查询串里，必须先判，剥了 ? 就永远命中不了
        if (full.contains("mime=audio")) return true;
        int q = full.indexOf('?');
        String path = q > 0 ? full.substring(0, q) : full;
        if (path.contains("/audio/")) return true;
        for (String e : AUDIO_EXT) if (path.endsWith(e) || path.contains(e + "/")) return true;
        return false;
    }

    /** 0.68：视频直链也能从网页嗅探条导入到仓库 */
    public static boolean isVideoUrl(String url) {
        if (url == null) return false;
        String full = url.toLowerCase(Locale.US);
        if (full.contains("mime=video")) return true;
        int q = full.indexOf('?');
        String path = q > 0 ? full.substring(0, q) : full;
        if (path.contains("/video/")) return true;
        for (String e : VIDEO_EXT) if (path.endsWith(e)) return true;
        return false;
    }

    public static boolean isMediaUrl(String url) { return isAudioUrl(url) || isVideoUrl(url); }

    public static boolean isAudioName(String name) {
        if (name == null) return false;
        String low = name.toLowerCase(Locale.US);
        for (String e : AUDIO_EXT) if (low.endsWith(e)) return true;
        return false;
    }

    public static boolean isVideoName(String name) {
        if (name == null) return false;
        String low = name.toLowerCase(Locale.US);
        for (String e : VIDEO_EXT) if (low.endsWith(e)) return true;
        return false;
    }

    /** 本地导入 / 网页导入都用它：音频或视频都收，其它一律跳过 */
    public static boolean isMediaName(String name) {
        return isAudioName(name) || isVideoName(name);
    }

    /**
     * 0.70：从相册 / 系统媒体库选回来的 content:// 常没有扩展名
     * （如 VID_20261126_193000），按 MIME 补一个真实后缀，不再误判成 .mp3。
     * 图片 MIME 返回 "" 表示「这不是音频也不是视频，应跳过」。
     */
    public static String extForMime(String mime) {
        if (mime == null) return "";
        String m = mime.toLowerCase(Locale.US);
        int q = m.indexOf(';'); if (q > 0) m = m.substring(0, q);
        if (m.startsWith("image/")) return "";
        if (m.equals("video/mp4") || m.equals("video/m4v")) return ".mp4";
        if (m.equals("video/3gpp") || m.equals("video/3gpp2")) return ".3gp";
        if (m.equals("video/webm")) return ".webm";
        if (m.equals("video/x-matroska")) return ".mkv";
        if (m.equals("video/quicktime")) return ".mov";
        if (m.equals("video/x-flv")) return ".flv";
        if (m.equals("video/mp2t")) return ".ts";
        if (m.startsWith("video/")) return ".mp4";
        if (m.equals("audio/mpeg") || m.equals("audio/mp3")) return ".mp3";
        if (m.equals("audio/mp4") || m.equals("audio/x-m4a") || m.equals("audio/aac")) return ".m4a";
        if (m.equals("audio/wav") || m.equals("audio/x-wav") || m.equals("audio/vnd.wave")) return ".wav";
        if (m.equals("audio/flac") || m.equals("audio/x-flac")) return ".flac";
        if (m.equals("audio/ogg") || m.equals("application/ogg")) return ".ogg";
        if (m.equals("audio/opus")) return ".opus";
        if (m.equals("audio/amr") || m.equals("audio/3gpp")) return ".amr";
        if (m.startsWith("audio/")) return ".mp3";
        return "";
    }

    /** 已是媒体名就原样返回；否则按 MIME 补后缀；图片 / 未知返回 "" 让调用方跳过 */
    public static String ensureMediaName(String name, String mime) {
        String n = name == null ? "" : name.trim();
        if (isMediaName(n)) return n;
        String ext = extForMime(mime);
        if (ext.length() == 0) return "";
        if (n.length() == 0) n = "album_" + Integer.toHexString((n + mime).hashCode());
        // 去掉可能存在的非媒体后缀，避免 "xxx.jpg.mp4" 这种怪名
        int dot = n.lastIndexOf('.');
        if (dot > 0 && n.length() - dot <= 5) n = n.substring(0, dot);
        return safeName(n + ext);
    }

    /** 列表角标：一眼看出是音频还是视频，不把 MP4 混成「歌」 */
    public static String mediaBadge(String name) {
        return isVideoName(name) ? "🎬 视频" : "♫ 音频";
    }

    /** 从 URL 取文件名，解 %XX，去掉查询串；拿不到就给默认名 */
    public static String titleFromUrl(String url) {
        if (url == null) return "audio";
        String u = url;
        int q = u.indexOf('?');
        if (q > 0) u = u.substring(0, q);
        int s = Math.max(u.lastIndexOf('/'), u.lastIndexOf('\\'));
        String n = s < 0 ? u : u.substring(s + 1);
        try { n = URLDecoder.decode(n, "UTF-8"); } catch (Throwable ignore) {}
        n = safeName(n);
        if (n.length() == 0 || !isMediaName(n)) {
            n = isVideoUrl(url)
              ? "video_" + Integer.toHexString(url.hashCode()) + ".mp4"
              : "audio_" + Integer.toHexString(url.hashCode()) + ".mp3";
        }
        return n;
    }

    public static String safeName(String s) {
        if (s == null) return "";
        String n = s.replaceAll("[\\\\/:*?\"<>|\\r\\n\\t]", "_").trim();
        if (n.length() > 90) n = n.substring(n.length() - 90);
        return n;
    }

    public static File dir(Context c) {
        File d = new File(c.getFilesDir(), "music");
        if (!d.exists()) d.mkdirs();
        return d;
    }
    private static File db(Context c) { return new File(c.getFilesDir(), "music_repo.txt"); }

    public static MusicRepo load(Context c) {
        try {
            File f = db(c);
            if (!f.exists()) return MusicRepo.fresh();
            byte[] b = Util.all(f, 0);
            return MusicRepo.parse(Util.decode(b));
        } catch (Throwable e) { return MusicRepo.fresh(); }
    }

    public static void save(Context c, MusicRepo d) {
        try {
            File f = db(c);
            File tmp = new File(f.getAbsolutePath() + ".tmp");
            FileOutputStream o = new FileOutputStream(tmp);
            try { o.write(d.serialize().getBytes("UTF-8")); }
            finally { Util.close(o); }
            if (f.exists()) f.delete();
            tmp.renameTo(f);
        } catch (Throwable ignore) {}
    }

    /** 网页嗅探下载回来的字节流，落成本地文件；同名自动加后缀，不覆盖已入库的歌 */
    public static File saveBytes(Context c, String name, byte[] data) throws Exception {
        String n = safeName(name);
        if (n.length() == 0) n = "audio.mp3";
        File d = dir(c);
        File out = unique(d, n);
        FileOutputStream o = new FileOutputStream(out);
        try { o.write(data); } finally { Util.close(o); }
        return out;
    }

    /** 本地导入：content:// 拷进私有 music 目录，返回新文件；不改动原文件 */
    public static File copyLocal(Context c, Uri src, String fallback) throws Exception {
        String name = fallback;
        Cursor cur = null;
        try {
            cur = c.getContentResolver().query(src, null, null, null, null);
            if (cur != null && cur.moveToFirst()) {
                int i = cur.getColumnIndex("_display_name");
                if (i >= 0) {
                    String s = cur.getString(i);
                    if (s != null && s.length() > 0) name = s;
                }
            }
        } catch (Throwable ignore) {}
        finally { if (cur != null) try { cur.close(); } catch (Throwable ignore) {} }
        name = safeName(name);
        if (name.length() == 0) name = "local.mp3";
        File out = unique(dir(c), name);
        InputStream in = null; OutputStream os = null;
        try {
            in = c.getContentResolver().openInputStream(src);
            if (in == null) throw new Exception("无法读取所选文件");
            os = new FileOutputStream(out);
            byte[] b = new byte[16384]; int n;
            while ((n = in.read(b)) > 0) os.write(b, 0, n);
        } finally { Util.close(in); Util.close(os); }
        return out;
    }

    private static File unique(File d, String name) {
        File f = new File(d, name);
        if (!f.exists()) return f;
        int dot = name.lastIndexOf('.');
        String stem = dot > 0 ? name.substring(0, dot) : name;
        String ext = dot > 0 ? name.substring(dot) : "";
        for (int i = 2; i < 9999; i++) {
            File g = new File(d, stem + "_" + i + ext);
            if (!g.exists()) return g;
        }
        return new File(d, stem + "_" + System.currentTimeMillis() + ext);
    }

    /** 曲目文件是否还在（外部清了私有目录时列表要如实显示，不假装能播） */
    public static boolean exists(String path) {
        try { return path != null && new File(path).isFile(); }
        catch (Throwable e) { return false; }
    }
}

