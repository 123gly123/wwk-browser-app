
package com.wanweiju.browser;

import android.content.Context;
import android.database.Cursor;
import android.net.Uri;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;

/**
 * 0.58：HTML 仓库的本机存储。
 * 文件放 getFilesDir()/htmlrepo/（App 私有），索引放 getFilesDir()/html_repo.txt，
 * 与主浏览器的 shared/、music/、SharedPreferences 规则**完全分开**。
 *
 * 首次启动（索引文件不存在）从 assets/htmlrepo/ 拷入两份默认 HTML 并登记；
 * 之后即便用户删了内置仓库，重启也不会偷偷加回来。
 */
public final class HtmlRepoFiles {
    private HtmlRepoFiles() {}

    /** 0.83：与导入 HTML 同名的编码旁文件后缀 */
    public static final String CHARSET_SUFFIX = ".wwjcharset";

    public static File dir(Context c) {
        File d = new File(c.getFilesDir(), "htmlrepo");
        if (!d.exists()) d.mkdirs();
        return d;
    }
    private static File db(Context c) { return new File(c.getFilesDir(), "html_repo.txt"); }

    public static HtmlRepo load(Context c) {
        File f = db(c);
        if (!f.exists()) return firstRun(c);
        try { return HtmlRepo.parse(Util.decode(Util.all(f, 0))); }
        catch (Throwable e) { return HtmlRepo.empty(); }
    }

    /** 只有第一次（索引不存在）才内置这两份，纯拷贝不改一个字节 */
    private static HtmlRepo firstRun(Context c) {
        HtmlRepo d = HtmlRepo.empty();
        String[] names = HtmlRepo.builtinNames();
        String[] assets = HtmlRepo.builtinAssets();
        String[] files = HtmlRepo.builtinFiles();
        for (int i = 0; i < assets.length; i++) {
            try {
                File out = new File(dir(c), files[i]);
                if (!out.exists()) {
                    InputStream in = c.getAssets().open(assets[i]);
                    OutputStream os = new FileOutputStream(out);
                    try {
                        byte[] b = new byte[32768]; int n;
                        while ((n = in.read(b)) > 0) os.write(b, 0, n);
                    } finally { Util.close(in); Util.close(os); }
                }
                d.add(names[i], out.getAbsolutePath(), HtmlRepo.BUILTIN);
            } catch (Throwable ignore) {}
        }
        save(c, d);
        return d;
    }

    public static void save(Context c, HtmlRepo d) {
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

    /** 用户导入的 HTML：content:// 拷进私有目录，返回登记用的名字与路径 */
    public static String[] importFrom(Context c, Uri src, String fallback) throws Exception {
        String name = fallback;
        Cursor cur = null;
        try {
            cur = c.getContentResolver().query(src, null, null, null, null);
            if (cur != null && cur.moveToFirst()) {
                int i = cur.getColumnIndex("_display_name");
                if (i >= 0) { String s = cur.getString(i); if (s != null && s.length() > 0) name = s; }
            }
        } catch (Throwable ignore) {}
        finally { if (cur != null) try { cur.close(); } catch (Throwable ignore) {} }
        if (name == null || name.trim().length() == 0) name = "imported.html";
        String clean = HtmlRepoFiles.safeName(name);
        if (!isHtmlName(clean)) clean = clean + ".html";
        File out = unique(dir(c), clean);
        InputStream in = null; OutputStream os = null;
        try {
            in = c.getContentResolver().openInputStream(src);
            if (in == null) throw new Exception("无法读取所选 HTML");
            os = new FileOutputStream(out);
            byte[] b = new byte[32768]; int n;
            while ((n = in.read(b)) > 0) os.write(b, 0, n);
        } finally { Util.close(in); Util.close(os); }
        // 0.83：按文件真实编码探测，写旁文件给 HtmlViewActivity 用 —— 不假设都是 UTF-8
        String cs = "UTF-8";
        try {
            byte[] head = new byte[65536];
            java.io.FileInputStream hi = new java.io.FileInputStream(out);
            int hn = 0, r;
            try { while (hn < head.length && (r = hi.read(head, hn, head.length - hn)) > 0) hn += r; }
            finally { hi.close(); }
            cs = TextCodec.probeHtmlCharset(java.util.Arrays.copyOf(head, hn));
            java.io.FileOutputStream co = new java.io.FileOutputStream(out.getAbsolutePath() + CHARSET_SUFFIX);
            try { co.write(cs.getBytes("UTF-8")); } finally { co.close(); }
        } catch (Throwable ignore) {}
        String title = out.getName();
        int dot = title.lastIndexOf('.');
        if (dot > 0) title = title.substring(0, dot);
        return new String[] { title, out.getAbsolutePath(), cs };
    }

    public static boolean isHtmlName(String s) {
        if (s == null) return false;
        String l = s.toLowerCase(java.util.Locale.US);
        return l.endsWith(".html") || l.endsWith(".htm") || l.endsWith(".xhtml")
            || l.endsWith(".mhtml");
    }

    public static String safeName(String s) {
        if (s == null) return "";
        String n = s.replaceAll("[\\\\/:*?\"<>|\\r\\n\\t]", "_").trim();
        if (n.length() > 90) n = n.substring(n.length() - 90);
        return n;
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

    /** 删除仓库时把它自己的 HTML 文件也删掉；内置文件删了也不会自动恢复 */
    public static void deleteFile(HtmlRepo.Item i) {
        try { if (i != null && i.path != null) {
            new File(i.path).delete();
            new File(i.path + CHARSET_SUFFIX).delete();
        } }
        catch (Throwable ignore) {}
    }

    public static boolean exists(HtmlRepo.Item i) {
        try { return i != null && new File(i.path).isFile(); }
        catch (Throwable e) { return false; }
    }
}

