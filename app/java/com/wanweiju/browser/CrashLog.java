
package com.wanweiju.browser;

import java.io.File;
import java.io.FileOutputStream;
import java.io.PrintWriter;
import java.io.StringWriter;

/** 把未捕获异常落盘，供「关于 → 查看崩溃日志」直接看到真实堆栈 */
public final class CrashLog {
    private CrashLog() {}
    public static final String FILE = "crash.log";
    private static android.content.Context app;

    public static void init(android.content.Context c) { app = c.getApplicationContext(); }

    public static File file(android.content.Context c) {
        return new File(c.getFilesDir(), FILE);
    }

    public static void install(final android.content.Context c) {
        final Thread.UncaughtExceptionHandler old = Thread.getDefaultUncaughtExceptionHandler();
        Thread.setDefaultUncaughtExceptionHandler(new Thread.UncaughtExceptionHandler() {
            public void uncaughtException(Thread t, Throwable e) {
                try { write(c, t, e); } catch (Throwable ignore) {}
                try { Prefs.markCrashed(c); } catch (Throwable ignore) {}
                if (old != null) {
                    try { old.uncaughtException(t, e); return; } catch (Throwable ignore) {}
                }
                try { android.os.Process.killProcess(android.os.Process.myPid()); } catch (Throwable ignore) {}
            }
        });
    }

    private static void write(android.content.Context c, Thread t, Throwable e) throws Exception {
        StringWriter sw = new StringWriter();
        PrintWriter pw = new PrintWriter(sw);
        pw.println("时间: " + new java.util.Date().toString());
        pw.println("线程: " + (t == null ? "?" : t.getName()));
        pw.println("App: 万维局浏览器 / com.wanweiju.browser");
        pw.println("Android: " + android.os.Build.VERSION.RELEASE + " / API " + android.os.Build.VERSION.SDK_INT);
        pw.println("设备: " + android.os.Build.MANUFACTURER + " " + android.os.Build.MODEL);
        pw.println("");
        e.printStackTrace(pw);
        Throwable cause = e.getCause();
        while (cause != null) { pw.println("\n--- cause ---"); cause.printStackTrace(pw); cause = cause.getCause(); }
        pw.flush();

        FileOutputStream os = null;
        try {
            File f = file(c);
            // 保留最近 3 次，避免日志无限增长
            File prev = new File(c.getFilesDir(), "crash_prev.log");
            if (f.exists() && f.length() > 0) {
                try { java.io.FileInputStream in = new java.io.FileInputStream(f);
                      FileOutputStream o2 = new FileOutputStream(prev);
                      byte[] b = new byte[8192]; int n;
                      while ((n = in.read(b)) > 0) o2.write(b, 0, n);
                      in.close(); o2.close(); } catch (Throwable ignore) {}
            }
            os = new FileOutputStream(f, false);
            os.write(sw.toString().getBytes("UTF-8"));
            os.flush();
        } finally { if (os != null) try { os.close(); } catch (Exception x) {} }
    }

    public static String read(android.content.Context c) {
        try {
            File f = file(c);
            if (!f.exists() || f.length() == 0) return "";
            return Util.decode(Util.all(f, 200000));
        } catch (Throwable e) { return "日志读取失败：" + e; }
    }
    public static void clear(android.content.Context c) {
        try { file(c).delete(); } catch (Throwable e) {}
    }

    /** 非致命异常也留一行，方便排查内核回落原因（不覆盖主崩溃日志） */
    public static void appendStatic(Throwable e) {
        try {
            if (app == null) return;
            StringWriter sw = new StringWriter();
            e.printStackTrace(new PrintWriter(sw));
            java.io.File f = new java.io.File(app.getFilesDir(), "kernel.log");
            java.io.FileOutputStream os = new java.io.FileOutputStream(f, true);
            os.write(("\n" + new java.util.Date() + " " + sw.toString()).getBytes("UTF-8"));
            os.close();
        } catch (Throwable ignore) {}
    }
}

