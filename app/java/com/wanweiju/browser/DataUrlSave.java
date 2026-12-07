
package com.wanweiju.browser;

import android.app.Activity;
import java.io.*;

/** 0.96：把网页 data: URL 直接解码写盘，不联网、不交系统下载器。 */
public final class DataUrlSave {
    private DataUrlSave() {}

    public static void go(final Activity a, final String dataUrl, final String hintName) {
        new Thread(new Runnable() { public void run() {
            File out = null; long len = 0; String err = "";
            try {
                int comma = dataUrl.indexOf(',');
                if (comma < 0) throw new Exception("data URL 无分隔符");
                String meta = dataUrl.substring(5, comma);
                String body = dataUrl.substring(comma + 1);
                byte[] data;
                if (meta.contains(";base64")) {
                    data = android.util.Base64.decode(body.replaceAll("\\s+", ""),
                            android.util.Base64.DEFAULT);
                } else {
                    data = java.net.URLDecoder.decode(body, "UTF-8").getBytes("UTF-8");
                }
                String n = Store.safeName(hintName != null && hintName.trim().length() > 0
                        ? hintName.trim() : guess(meta));
                File pub = Store.publicDir();
                File dir = (pub != null && pub.exists() && pub.canWrite()) ? pub : Store.sharedDir(a);
                out = new File(dir, n);
                FileOutputStream fo = new FileOutputStream(out);
                try { fo.write(data); fo.flush(); } finally { fo.close(); }
                len = data.length;
                if (Prefs.protectFiles(a)) out.setReadOnly();
                Store.addRec(a, new Store.Rec(n, "网页 data URL（本地写盘，未联网）",
                        out.getAbsolutePath()));
            } catch (Throwable e) {
                err = e.getClass().getSimpleName() + (e.getMessage() == null ? "" : "：" + e.getMessage());
            }
            final File f = out; final long L = len; final String why = err;
            a.runOnUiThread(new Runnable() { public void run() {
                if (why.length() == 0)
                    Util.toast(a, "已由 App 自研引擎写盘：" + (f == null ? "" : f.getName())
                            + "（" + Util.size(L) + "，未联网、未交系统下载器）");
                else Util.toast(a, "data URL 写盘失败：" + why);
            }});
        }}, "wwj-dataurl").start();
    }

    private static String guess(String meta) {
        String low = meta.toLowerCase(java.util.Locale.US);
        if (low.contains("apk") || low.contains("android.package")) return "wwj_embedded.apk";
        if (low.contains("zip")) return "wwj_embedded.zip";
        if (low.contains("pdf")) return "wwj_embedded.pdf";
        if (low.contains("text")) return "wwj_embedded.txt";
        return "wwj_embedded.bin";
    }
}

