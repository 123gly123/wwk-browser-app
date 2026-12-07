
package com.wanweiju.browser;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.database.Cursor;
import android.net.Uri;
import android.os.Environment;
import android.webkit.MimeTypeMap;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.URLDecoder;
import java.net.URLEncoder;
import java.util.ArrayList;
import java.util.List;

public final class Store {
    private Store() {}
    private static final String PREF = "yb_store";
    public static final String AUTHORITY = "com.wanweiju.browser.files";

    public static class Rec {
        public String name, url, path;
        public Rec(String n, String u, String p) { name = n; url = u; path = p; }
    }

    /** App 自己下载的文件就落在这里，查看器可直接按路径解析 */
    public static File sharedDir(Context c) {
        File d = new File(c.getFilesDir(), "shared");
        if (!d.exists()) d.mkdirs();
        return d;
    }
    /** 公共「下载」目录：让安装器 / 文件管理器也能看到 */
    public static File publicDir() {
        File d = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS);
        if (d != null && !d.exists()) d.mkdirs();
        return d;
    }
    /** 0.99：公共 Download 目录的文件走 /download/ 分支，否则点通知会指向不存在的 shared 路径。 */
    public static Uri uriFor(Context c, File f) {
        File pub = publicDir();
        boolean isPub = pub != null && f != null
                && f.getAbsolutePath().startsWith(pub.getAbsolutePath());
        return new Uri.Builder().scheme("content").authority(AUTHORITY)
                .path((isPub ? "/download/" : "/") + (f == null ? "" : f.getName())).build();
    }
    public static String mime(String name) {
        int i = name.lastIndexOf('.');
        String e = i < 0 ? "" : name.substring(i + 1).toLowerCase();
        String m = MimeTypeMap.getSingleton().getMimeTypeFromExtension(e);
        return m == null ? "application/octet-stream" : m;
    }
    public static String safeName(String s) {
        if (s == null || s.trim().length() == 0) return "file";
        return s.replaceAll("[\\\\/:*?\"<>|\\r\\n]", "_").trim();
    }

    /**
     * 0.127：把已下载 / 已改名的文件另存一份到手机公共下载目录（APK 可被安装器扫到）。
     *
     * 旧版这里一刀切 `if (Prefs.protectFiles(c)) throw` —— 那个开关本意是挡
     * **第三方 App 通过 content:// 改写私有文件**（FilesProvider 已硬性只读保证），
     * 却把本 App 自己在「下载文件」页点的「存到公共下载」也拦了，用户改完 ZIP 存不了。
     * 现在按「谁发起」判定：所有内部调用点都是 appInitiated=true，一律放行；
     * 写出的是公共目录的**副本**，私有原件不动、仍保持只读。
     */
    public static File exportPublic(Context c, File f, String name) throws Exception {
        return exportPublic(c, f, name, true);
    }

    /** 显式带发起方的版本；非本 App 发起且保护开启时仍按设置拦下。 */
    public static File exportPublic(Context c, File f, String name,
                                    boolean appInitiated) throws Exception {
        ExportGuard.Decision d = ExportGuard.decide(Prefs.protectFiles(c), appInitiated);
        if (!d.allowed) throw new Exception(d.reason);
        final String safe = safeName(name == null || name.length() == 0 ? f.getName() : name);
        File dir = publicDir();
        // ① 公共目录直写：成功时返回的是真实存在的文件
        if (dir != null) {
            try {
                File out = new File(dir, safe);
                copy(f, out);
                lastExportKind = 0;
                return out;
            } catch (Throwable ignore) {}   // Android 10+ 分区存储会抛 EACCES，落 ②
        }
        // ② MediaStore.Downloads 反射登记：系统「下载」里可见，0.69 BookExporter 同款
        Object uriObj = null;
        try {
            Class<?> cv = Class.forName("android.content.ContentValues");
            Object vals = cv.newInstance();
            cv.getMethod("put", String.class, String.class).invoke(vals, "_display_name", safe);
            cv.getMethod("put", String.class, String.class).invoke(vals, "mime_type", mime(safe));
            Object resolver = c.getContentResolver();
            uriObj = resolver.getClass().getMethod("insert", Uri.class, cv)
                    .invoke(resolver, Class.forName("android.provider.MediaStore$Downloads")
                            .getField("EXTERNAL_CONTENT_URI").get(null), vals);
            if (uriObj != null) {
                OutputStream os = (OutputStream) resolver.getClass()
                        .getMethod("openOutputStream", Uri.class).invoke(resolver, uriObj);
                if (os == null) throw new Exception("openOutputStream 返回空");
                InputStream in = new FileInputStream(f);
                try {
                    byte[] b = new byte[32768]; int n;
                    while ((n = in.read(b)) > 0) os.write(b, 0, n);
                    os.flush();
                } finally { Util.close(in); Util.close(os); }
                lastExportKind = 1;
                // 名义路径：只用于显示文件名，真实字节在 content:// 里
                return new File(dir == null ? c.getFilesDir() : dir, safe);
            }
        } catch (Throwable e) {
            if (uriObj != null) try { c.getContentResolver().delete((Uri) uriObj, null, null); }
            catch (Throwable ignore) {}
        }
        // ③ 都写不了：退回 App 私有目录，如实说明，不假装在系统「下载」
        File back = null;
        try { back = c.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS); } catch (Throwable ignore) {}
        if (back == null) back = c.getFilesDir();
        if (!back.exists() && !back.mkdirs()) back = c.getFilesDir();
        File out = new File(back, safe);
        copy(f, out);
        lastExportKind = 2;
        return out;
    }

    /** 0.127：导出真实落点，供调用方与「自研加速同步到系统下载」共用的诚实文案 */
    public static volatile int lastExportKind = 0;   // 0=公共直写 1=MediaStore 2=私有回退

    private static void copy(File src, File dst) throws Exception {
        InputStream in = null; OutputStream os = null;
        try {
            in = new FileInputStream(src);       // 只读原件，不 setWritable、不改私有目录
            os = new FileOutputStream(dst);      // 写的是副本
            byte[] b = new byte[32768]; int n;
            while ((n = in.read(b)) > 0) os.write(b, 0, n);
            os.flush();
        } finally { Util.close(in); Util.close(os); }
    }

    /** 副本不设只读：公共「下载」目录由用户自己管理，设只读反而添乱。 */
    public static String exportNote(File o) {
        String n = o == null ? "" : o.getName();
        if (lastExportKind == 1)
            return "已登记到系统「下载」：" + n + "（经 MediaStore 写入，路径只用于显示文件名）";
        if (lastExportKind == 2)
            return "公共下载写不了，已存到 App 私有目录：" + (o == null ? n : o.getAbsolutePath());
        return "已另存到 " + (o == null ? n : o.getAbsolutePath()) + "（系统「下载」里可见）";
    }

    private static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences(PREF, Context.MODE_PRIVATE);
    }
    private static String enc(String s) {
        try { return URLEncoder.encode(s == null ? "" : s, "UTF-8"); }
        catch (Exception e) { return ""; }
    }
    private static String dec(String s) {
        try { return URLDecoder.decode(s, "UTF-8"); }
        catch (Exception e) { return s; }
    }
    private static List<Rec> all(Context c) {
        List<Rec> r = new ArrayList<Rec>();
        for (String line : prefs(c).getString("recs", "").split("\n")) {
            if (line.length() == 0) continue;
            String[] p = line.split("\t", -1);
            if (p.length < 3) continue;
            r.add(new Rec(dec(p[0]), dec(p[1]), dec(p[2])));
        }
        return r;
    }
    public static List<Rec> records(Context c) { return all(c); }
    public static void addRec(Context c, Rec r) {
        List<Rec> l = all(c);
        l.add(r);
        StringBuilder s = new StringBuilder();
        for (Rec x : l)
            s.append(enc(x.name)).append('\t').append(enc(x.url)).append('\t').append(enc(x.path)).append('\n');
        prefs(c).edit().putString("recs", s.toString()).commit();
    }
    public static void clearRecs(Context c) { prefs(c).edit().remove("recs").commit(); }

    /** 从系统文件选择器拿到的 content:// 复制一份到本应用私有目录 */
    public static File copyFrom(Context c, Uri src, String fallback) throws Exception {
        String name = fallback;
        Cursor cur = null;
        try {
            cur = c.getContentResolver().query(src, null, null, null, null);
            if (cur != null && cur.moveToFirst()) {
                int i = cur.getColumnIndex("_display_name");
                if (i >= 0) { String s = cur.getString(i); if (s != null && s.length() > 0) name = s; }
            }
        } catch (Exception e) {}
        finally { if (cur != null) try { cur.close(); } catch (Exception e) {} }
        name = safeName(name);
        File out = new File(sharedDir(c), name);
        InputStream in = null; OutputStream os = null;
        try {
            in = c.getContentResolver().openInputStream(src);
            if (in == null) throw new Exception("无法读取该文件");
            os = new FileOutputStream(out);
            byte[] b = new byte[16384]; int n;
            while ((n = in.read(b)) > 0) os.write(b, 0, n);
        } finally { Util.close(in); Util.close(os); }
        return out;
    }

    /** App 自己编辑文件：临时放开只读，写完设回。第三方 App 仍然改不了 */
    public static void writeBytes(Context c, File f, byte[] data) throws Exception {
        boolean ro = Prefs.protectFiles(c);
        if (ro) f.setWritable(true, false);
        FileOutputStream os = null;
        try {
            os = new FileOutputStream(f);
            os.write(data);
            os.flush();
        } finally {
            Util.close(os);
            if (ro) f.setReadOnly();
        }
    }

    /** 只覆盖文件头部若干字节，其余保持原样（HEX 编辑用，不把整个大文件读进内存） */
    public static void writeHead(Context c, File f, byte[] head) throws Exception {
        boolean ro = Prefs.protectFiles(c);
        if (ro) f.setWritable(true, false);
        java.io.RandomAccessFile raf = null;
        try {
            raf = new java.io.RandomAccessFile(f, "rw");
            long keep = raf.length() - head.length;
            if (keep < 0) raf.setLength(head.length);
            raf.seek(0);
            raf.write(head);
        } finally {
            if (raf != null) try { raf.close(); } catch (Exception e) {}
            if (ro) f.setReadOnly();
        }
    }

    /** 用新文件原子替换旧文件（容器条目编辑用） */
    public static void replaceWith(Context c, File target, File tmp) throws Exception {
        boolean ro = Prefs.protectFiles(c);
        if (ro) target.setWritable(true, false);
        String name = target.getName();
        File dir = target.getParentFile();
        File bak = new File(dir, ".bak_" + name);
        if (bak.exists()) bak.delete();
        if (!target.renameTo(bak)) throw new Exception("无法备份原文件");
        if (tmp.renameTo(target)) { bak.delete(); }
        else {
            bak.renameTo(target);           // 回滚
            throw new Exception("替换失败，已回滚");
        }
        if (ro) target.setReadOnly();
    }

    public static boolean rename(Context c, File f, String newName) {
        String n = safeName(newName);
        if (n.length() == 0 || n.equals(f.getName())) return false;
        boolean ro = Prefs.protectFiles(c);
        if (ro) f.setWritable(true, false);      // 改名是目录项操作，临时放开
        boolean ok = f.renameTo(new File(f.getParentFile(), n));
        if (ro && ok) new File(f.getParentFile(), n).setReadOnly();
        else if (!ok) f.setReadOnly();
        return ok;
    }

    /** 用自定义 ContentProvider 暴露 content:// ，Android 7+ 也能交给系统 App 打开/安装 */
    public static void systemOpen(Context c, File f) {
        try {
            String type = mime(f.getName());
            Intent i = new Intent(Intent.ACTION_VIEW);
            i.setDataAndType(uriFor(c, f), type);
            // 只授读，不授写：第三方 App 拿到 URI 也改不了文件
            i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            c.startActivity(Intent.createChooser(i, "用系统应用打开 " + f.getName()));
        } catch (Exception e) { Util.toast(c, "没有能打开该格式的应用：" + e.getMessage()); }
    }
}

