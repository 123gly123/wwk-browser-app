
package com.wanweiju.browser;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.database.Cursor;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.webkit.MimeTypeMap;
import java.io.File;
import java.io.FileNotFoundException;

/**
 * 纯 framework 实现，供系统应用以 content:// 打开任意格式。
 * 硬性只读：无论外部传什么 mode，都只给 MODE_READ_ONLY；
 * insert / update / delete 一律拒绝 —— 第三方 App 改不了本 App 的文件。
 */
public class FilesProvider extends ContentProvider {
    @Override public boolean onCreate() { return true; }

    private File resolve(Uri uri) throws FileNotFoundException {
        String p = uri.getPath();
        String n = uri.getLastPathSegment();
        if (n == null || n.length() == 0 || n.contains("/") || n.contains(".."))
            throw new FileNotFoundException("非法路径");
        // 0.68：音乐仓库的 MP4 也走 content:// 给网页 video 标签读。
        // 只放行两个白名单目录，且文件名不含路径分隔，绝不落到任意路径。
        // 0.99：公共「下载」目录也放行，通知点开 APK 才能交给系统安装器。
        // 仍是白名单目录 + 文件名不含路径分隔，绝不落到任意路径。
        File base;
        if (p != null && p.startsWith("/music/"))
            base = new File(getContext().getFilesDir(), "music");
        else if (p != null && p.startsWith("/download/"))
            base = Store.publicDir();
        else
            base = new File(getContext().getFilesDir(), "shared");
        File f = new File(base, n);
        if (!f.exists() || !f.isFile()) throw new FileNotFoundException(f.getPath());
        return f;
    }

    @Override public ParcelFileDescriptor openFile(Uri uri, String mode) throws FileNotFoundException {
        if (mode != null && (mode.indexOf('w') >= 0 || mode.indexOf('a') >= 0
                || mode.indexOf('+') >= 0 || mode.indexOf('W') >= 0)) {
            throw new SecurityException("本应用文件只对外提供只读访问");
        }
        return ParcelFileDescriptor.open(resolve(uri), ParcelFileDescriptor.MODE_READ_ONLY);
    }

    @Override public String getType(Uri uri) {
        String n = uri.getLastPathSegment();
        if (n == null) return "application/octet-stream";
        int i = n.lastIndexOf('.');
        String e = i < 0 ? "" : n.substring(i + 1).toLowerCase();
        if ("apk".equals(e)) return "application/vnd.android.package-archive";
        String m = MimeTypeMap.getSingleton().getMimeTypeFromExtension(e);
        return m == null ? "application/octet-stream" : m;
    }

    @Override public Cursor query(Uri u, String[] p, String s, String[] a, String o) { return null; }
    @Override public Uri insert(Uri u, ContentValues v) {
        throw new SecurityException("只读");
    }
    @Override public int delete(Uri u, String s, String[] a) {
        throw new SecurityException("只读");
    }
    @Override public int update(Uri u, ContentValues v, String s, String[] a) {
        throw new SecurityException("只读");
    }
}

