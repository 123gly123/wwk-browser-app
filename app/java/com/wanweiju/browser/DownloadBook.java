
package com.wanweiju.browser;

import android.content.Context;
import android.content.SharedPreferences;

import java.io.File;
import java.net.URLDecoder;
import java.net.URLEncoder;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 0.118：下载任务簿 —— 把「正在下 / 已暂停 / 已下多少」真正写进本机记录。
 *
 * 真因：以前下载状态只活在内存（DlBanner.State + 线程），从最近任务里划掉 App，
 * 进程一死，线程没了、进度也没了，记录（Store.Rec）只有「下载完成」才写，
 * 所以用户看到的是「下不了了，记录里也没有」。
 *
 * 这版：
 *  · 每次开下载就登记一条；进度按 1 MiB / 2 秒节流落盘（不每块刷 SharedPreferences）；
 *  · 进程重启时把还停在「运行中」的**自研**条目自动改成「已暂停」，写明是上次被回收；
 *    系统下载器（0.119）是独立进程，不误标暂停，由 SysDownload.sync 回查真实状态；
 *  · 记录里给「暂停 / 继续」按钮：暂停只发信号，下载循环下一块自己收住，
 *    不 kill 线程、不删已写字节 / 段文件；继续时从已下字节或已完成的段续传；
 *  · 如实：安卓划掉后台后线程必停，**不能真正后台继续下**（前台服务在 0.101
 *    因 5 秒超时杀 App 已回退，不再走那条路）。这里保证的是「状态不丢、能接着下」。
 *
 * 同一时间只跟踪一条活动任务（App 本来也只起一组下载线程），用 ACTIVE_PATH 标识。
 * 纯解析 / 格式化方法不碰 Android，JVM 单测可真跑。
 */
public final class DownloadBook {
    private DownloadBook() {}

    public static final String RUNNING = "running", PAUSED = "paused",
                              DONE = "done", FAILED = "failed";
    private static final String PREF = "yb_tasks";
    private static final String SEP = "\u0001";
    private static final long THROTTLE_MS = 2000L;
    private static final long THROTTLE_BYTES = 1024L * 1024L;

    /** 本次进程启动时刻：类每次进程启动重新装载，天然用来判定「上次没来得及收尾」。 */
    private static long BOOT_MS = System.currentTimeMillis();
    /** 仅 JVM 真跑用：把 SharedPreferences 换成进程内内存，不改线上行为。 */
    private static boolean TEST_MODE = false;
    private static String TEST_RAW = "";
    /** 只在进程第一次启动扫一次；旋屏 / Activity 重建不能把真在跑的任务误判成「上次没收尾」。 */
    private static boolean STARTED = false;
    public static synchronized void setTestMode(boolean on) {
        TEST_MODE = on; TEST_RAW = ""; PAUSED_IDS.clear(); LAST.clear();
        ACTIVE_PATH = ""; STARTED = false;
    }
    /** 仅 JVM 真跑用：模拟「进程刚重启」，让残留运行中任务被判成上次没收尾。 */
    public static void setBootMsForTest(long ms) { BOOT_MS = ms; }
    /** 内存态暂停集合；进程重启后由 autoPauseStale 重新灌入。 */
    private static final Set<String> PAUSED_IDS =
            Collections.synchronizedSet(new HashSet<String>());
    private static final Map<String, long[]> LAST =
            Collections.synchronizedMap(new HashMap<String, long[]>());
    private static volatile String ACTIVE_PATH = "";

    public static final class Task {
        public String id = "", url = "", name = "", path = "", referer = "";
        public String state = RUNNING, note = "";
        public long total, done, updatedAt;
        /** 0.119：self = App 自研；sys = 系统 DownloadManager。新字段一律追加在行尾，旧行照常能读。 */
        public String backend = "self";
        public long sysId = -1;

        public String toLine() {
            StringBuilder b = new StringBuilder();
            String[] v = { id, url, name, path, referer, state, note };
            for (int i = 0; i < v.length; i++) {
                if (i > 0) b.append(SEP);
                b.append(enc(v[i]));
            }
            b.append(SEP).append(total).append(SEP).append(done).append(SEP).append(updatedAt)
             .append(SEP).append(enc(backend)).append(SEP).append(sysId);
            return b.toString();
        }
        public static Task parse(String line) {
            if (line == null || line.length() == 0) return null;
            String[] p = line.split(SEP, -1);
            if (p.length < 10) return null;
            Task t = new Task();
            t.id = dec(p[0]); t.url = dec(p[1]); t.name = dec(p[2]);
            t.path = dec(p[3]); t.referer = dec(p[4]);
            t.state = dec(p[5]); t.note = dec(p[6]);
            try {
                t.total = Long.parseLong(p[7]); t.done = Long.parseLong(p[8]);
                t.updatedAt = Long.parseLong(p[9]);
            } catch (Throwable ignore) {}
            // 0.118 的旧行只有 10 段：默认自研后端、无系统 ID，不丢记录
            if (p.length >= 11) t.backend = dec(p[10]);
            if (p.length >= 12) try { t.sysId = Long.parseLong(p[11]); } catch (Throwable ignore) {}
            if (t.backend.length() == 0) t.backend = "self";
            return t;
        }
    }

    public static boolean isSys(Task t) { return t != null && "sys".equals(t.backend); }

    /** 暂停信号：继承 RuntimeException，进度回调 / Callable 里都能直接抛，不改一堆签名。 */
    public static final class PausedException extends RuntimeException {
        public final long done;
        public PausedException(long done) {
            super("下载已暂停，已保留 " + done + " 字节");
            this.done = done;
        }
    }

    /** 从 Future.get() 的 ExecutionException / 包装异常里把暂停信号解出来。 */
    public static PausedException unwrapPaused(Throwable e) {
        int hop = 0;
        while (e != null && hop++ < 8) {
            if (e instanceof PausedException) return (PausedException) e;
            if (e.getCause() == e) break;
            e = e.getCause();
        }
        return null;
    }

    private static String enc(String s) {
        try { return URLEncoder.encode(s == null ? "" : s, "UTF-8"); }
        catch (Exception e) { return ""; }
    }
    private static String dec(String s) {
        try { return URLDecoder.decode(s == null ? "" : s, "UTF-8"); }
        catch (Exception e) { return s == null ? "" : s; }
    }
    private static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences(PREF, Context.MODE_PRIVATE);
    }
    private static String load(Context c) {
        return TEST_MODE ? TEST_RAW : prefs(c).getString("tasks", "");
    }
    private static void store(Context c, String s) {
        if (TEST_MODE) { TEST_RAW = s; return; }
        // 0.119：commit() 是同步写盘，下载线程每 1 MiB 被卡一次；改 apply() 异步落盘。
        // 如实代价：进程被瞬间杀掉时最后 2 秒节流窗口内的进度可能没刷到盘，
        // 续传一律以磁盘文件长度为准，不拿记录里的数字当真。
        prefs(c).edit().putString("tasks", s).apply();
    }

    public static synchronized List<Task> list(Context c) {
        List<Task> out = new ArrayList<Task>();
        try {
            String s = load(c);
            for (String line : s.split("\n")) {
                Task t = Task.parse(line);
                if (t != null && t.id.length() > 0) out.add(t);
            }
        } catch (Throwable ignore) {}
        return out;
    }
    private static synchronized void saveAll(Context c, List<Task> l) {
        StringBuilder b = new StringBuilder();
        for (Task t : l) b.append(t.toLine()).append('\n');
        store(c, b.toString());
    }
    public static synchronized Task find(Context c, String id) {
        for (Task t : list(c)) if (t.id.equals(id)) return t;
        return null;
    }
    private static synchronized void put(Context c, Task t) {
        List<Task> l = list(c);
        boolean hit = false;
        for (int i = 0; i < l.size(); i++) if (l.get(i).id.equals(t.id)) {
            l.set(i, t); hit = true; break;
        }
        if (!hit) l.add(t);
        // 只留最近 40 条，避免记录无限涨
        while (l.size() > 40) l.remove(0);
        saveAll(c, l);
    }

    public static void setActivePath(String p) { ACTIVE_PATH = p == null ? "" : p; }
    public static String activePath() { return ACTIVE_PATH; }
    public static boolean shouldPause() {
        String p = ACTIVE_PATH;
        return p.length() > 0 && PAUSED_IDS.contains(p);
    }

    /** 开一条自研下载（或把同一路径的旧记录重新激活）。 */
    public static void begin(Context c, String url, String name, String path, String referer) {
        PAUSED_IDS.remove(path);
        LAST.remove(path);
        Task t = find(c, path);
        if (t == null) { t = new Task(); t.id = path; t.done = 0; t.total = 0; }
        t.url = url; t.name = name; t.path = path;
        t.referer = referer == null ? "" : referer;
        t.backend = "self"; t.sysId = -1;
        t.state = RUNNING; t.note = "运行中（App 自研引擎）";
        t.updatedAt = System.currentTimeMillis();
        put(c, t);
        setActivePath(path);
    }

    /** 0.119：登记一条交给系统 DownloadManager 的任务，带系统下载 ID 便于回查状态。 */
    public static void beginSys(Context c, String url, String name, String path,
                                String referer, long sysId) {
        LAST.remove(path);
        Task t = find(c, path);
        if (t == null) { t = new Task(); t.id = path; t.done = 0; t.total = 0; }
        t.url = url; t.name = name; t.path = path;
        t.referer = referer == null ? "" : referer;
        t.backend = "sys"; t.sysId = sysId;
        t.state = RUNNING;
        t.note = "系统下载器接管 · 划掉 App 后台也会继续（系统不支持暂停/续传，只能取消）";
        t.updatedAt = System.currentTimeMillis();
        put(c, t);
    }

    /** 系统任务回查到的真实进度，保留后端说明，不被「运行中」覆盖。 */
    public static void sysProgress(Context c, String id, long done, long total, String statusText) {
        Task t = find(c, id);
        if (t == null) return;
        t.done = done; if (total > 0) t.total = total;
        t.state = RUNNING;
        t.note = statusText;
        t.updatedAt = System.currentTimeMillis();
        put(c, t);
    }

    /** 进度落盘：1 MiB 或 2 秒节流，GB 级下载不会把 SharedPreferences 写爆。 */
    public static void progress(Context c, String id, long done, long total) {
        long now = System.currentTimeMillis();
        long[] last = LAST.get(id);
        if (last == null) { last = new long[]{ 0, 0 }; LAST.put(id, last); }
        if (done < last[0]) last[0] = 0;
        if (done - last[0] < THROTTLE_BYTES && now - last[1] < THROTTLE_MS) return;
        last[0] = done; last[1] = now;
        Task t = find(c, id);
        if (t == null) return;
        t.done = done; if (total > 0) t.total = total;
        t.state = RUNNING; t.note = "运行中"; t.updatedAt = now;
        put(c, t);
    }

    /** 0.118 原签名保持 void，旧调用点 / 已编译测试不受影响。 */
    public static void done(Context c, String id, long size) { doneFirst(c, id, size); }
    public static void fail(Context c, String id, String why) { failFirst(c, id, why); }

    /** 返回 true 表示「首次标记完成」，调用方可据此只写一次完成记录，不重复。 */
    public static boolean doneFirst(Context c, String id, long size) {
        PAUSED_IDS.remove(id);
        Task t = find(c, id);
        if (t == null || DONE.equals(t.state)) return false;
        t.state = DONE; t.done = size; if (size > 0) t.total = size;
        t.note = "已完成" + (isSys(t) ? "（系统下载器）" : "");
        t.updatedAt = System.currentTimeMillis();
        put(c, t);
        return true;
    }
    public static boolean failFirst(Context c, String id, String why) {
        PAUSED_IDS.remove(id);
        Task t = find(c, id);
        if (t == null || FAILED.equals(t.state)) return false;
        t.state = FAILED; t.note = "失败：" + why; t.updatedAt = System.currentTimeMillis();
        put(c, t);
        return true;
    }
    /** 0.119：系统下载器没有 pause 接口，这里不改状态、不假装暂停成功。 */
    public static void pause(Context c, String id, String note, long done) {
        Task t = find(c, id);
        if (t == null || isSys(t)) return;
        PAUSED_IDS.add(id);
        t.state = PAUSED; if (done > 0) t.done = done;
        t.note = note; t.updatedAt = System.currentTimeMillis();
        put(c, t);
    }
    public static void resume(Context c, String id) {
        Task t = find(c, id);
        if (t == null || isSys(t)) return;
        PAUSED_IDS.remove(id);
        LAST.remove(id);
        t.state = RUNNING; t.note = "已点继续，正在从已下字节续传";
        t.updatedAt = System.currentTimeMillis();
        put(c, t);
        setActivePath(id);
    }
    public static synchronized void remove(Context c, String id) {
        List<Task> l = list(c), keep = new ArrayList<Task>();
        for (Task t : l) if (!t.id.equals(id)) keep.add(t);
        saveAll(c, keep);
        PAUSED_IDS.remove(id); LAST.remove(id);
    }

    /** 进程刚起来：上次没来得及收尾的「运行中」一律改「已暂停」，并写清原因。 */
    public static synchronized int autoPauseStale(Context c) {
        if (STARTED) return 0;
        STARTED = true;
        List<Task> l = list(c);
        int n = 0;
        for (Task t : l) {
            // 0.119：系统下载器是独立进程，App 被划掉后台它还在下，不能误标暂停
            if (isSys(t)) continue;
            if (RUNNING.equals(t.state) && t.updatedAt < BOOT_MS) {
                t.state = PAUSED;
                t.note = "上次 App 被划掉后台 / 进程被系统回收，已自动暂停；点「继续」从已下 "
                       + Util.size(t.done) + " 续传";
                t.updatedAt = System.currentTimeMillis();
                PAUSED_IDS.add(t.id);
                n++;
            }
        }
        if (n > 0) saveAll(c, l);
        return n;
    }

    /* ------------------------- 纯展示逻辑（JVM 可跑） ------------------------- */

    public static String stateLabel(String state) {
        if (RUNNING.equals(state)) return "▶ 运行中";
        if (PAUSED.equals(state)) return "⏸ 已暂停";
        if (DONE.equals(state)) return "✓ 已完成";
        if (FAILED.equals(state)) return "✗ 失败";
        return "· " + state;
    }

    public static String taskLine(Task t) {
        if (t == null) return "";
        String prog = t.total > 0
                ? Util.size(t.done) + " / " + Util.size(t.total)
                  + "（" + Math.min(100, t.done * 100 / t.total) + "%）"
                : "已下 " + Util.size(t.done) + "（总长未知）";
        File f = null; boolean exists = false;
        try { f = new File(t.path); exists = f.exists(); } catch (Throwable ignore) {}
        return stateLabel(t.state) + "  ·  "
             + (isSys(t) ? "系统下载器" : "App 自研") + "  ·  " + t.name + "\n    "
             + prog + (exists ? "" : "  ·  部分文件已不在")
             + (t.note.length() > 0 ? "\n    " + t.note : "")
             + "\n    " + t.path;
    }

    public static String note() {
        return "0.118：任务簿把「运行中 / 已暂停 / 已下多少」写进本机记录，进度按 1 MiB 或 2 秒节流落盘；"
             + "进程重启把残留的运行中自动改「已暂停」；记录里给暂停 / 继续按钮，"
             + "暂停不删已写字节与段文件，继续时续传。如实：划掉后台线程必停，不能真正后台继续下。";
    }
}

