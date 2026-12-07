
package com.wanweiju.browser;

import java.util.ArrayList;
import java.util.LinkedList;
import java.util.List;
import java.util.Locale;

/**
 * 0.77：微秒级时间戳 —— 主表改成「打开网页」的访问记录。
 *
 * 如实定位：
 *   · System.currentTimeMillis() 只有毫秒粒度；用 currentTimeMillis()*1000 作绝对基准，
 *     叠加 System.nanoTime() 的相对差值 /1000 得到**微秒级绝对时间戳**。
 *     nanoTime 单调递增，不受用户改系统时间影响；两者在进程启动时对齐一次。
 *   · 0.73 的通用时间轴（event / span）保留给内部调试；**菜单查看器默认只列网页打开记录**：
 *     每次真正发起一个网页，记「起始绝对微秒 + 本地时钟 HH:mm:ss.ffffff + 相对启动 +N μs + URL」，
 *     onPageFinished 再补「完成微秒 / 耗时微秒」。同一 URL 的重复 onPageStarted 不重复记，
 *     重定向 / 页内跳转到新 URL 另记一条（如实，不合并成一条）。
 *   · URL 只保留地址本身，query 里疑似令牌 / 签名的参数值打码；不记网页正文、Cookie、
 *     表单内容、对话原文。内外两层都是内存环形 300 条，重启清空，不落盘、不联网、不上报。
 *   · 纯 Java，JVM 可单测（Test80 通用轴 / Test84 网页记录）。
 */
public final class MicroLog {
    private MicroLog() {}

    private static final long BASE_US = System.currentTimeMillis() * 1000L;
    private static final long BASE_NS = System.nanoTime();
    private static final int MAX = 300;

    public static final class Rec {
        public final long fromUs, toUs;
        public final String action;
        Rec(long f, long t, String a) { fromUs = f; toUs = t; action = a; }
        public long durUs() { return Math.max(0L, toUs - fromUs); }
        public String line() {
            return String.format(Locale.US, "%d ~ %d μs（耗时 %d μs · 相对启动 +%d μs）  %s  %s",
                    fromUs, toUs, durUs(), fromUs - BASE_US, clock(fromUs), action);
        }
    }

    private static final LinkedList<Rec> L = new LinkedList<Rec>();

    /** 0.77：一条「打开网页」记录。0.78 起带网站名称（host）与页面标题（title） */
    public static final class PageRec {
        public final String url, host;
        public final long fromUs, relUs;
        public String title = "";
        public long toUs = -1L;
        PageRec(String u, long f) {
            url = u; host = hostOf(u); fromUs = f; relUs = f - BASE_US;
        }
        public long durUs() { return toUs < 0 ? -1L : Math.max(0L, toUs - fromUs); }
        public boolean done() { return toUs >= 0; }
        /** 显示名：优先页面标题，拿不到就用域名，再不行用 URL 前缀 */
        public String name() {
            if (title != null && title.trim().length() > 0) return title.trim();
            return host;
        }
        public String line() {
            String secondLine = toUs < 0
                    ? String.format(Locale.US, "  ↳ %s  |  起 %d μs · 加载中 / 未完成 · 相对启动 +%d μs",
                            url, fromUs, relUs)
                    : String.format(Locale.US, "  ↳ %s  |  %d → %d μs（耗时 %d μs · 相对启动 +%d μs）",
                            url, fromUs, toUs, durUs(), relUs);
            // 第一行就是「精确到秒的日期时间 + 网站名称」，微秒余量跟在秒后面
            return String.format(Locale.US, "%s  【%s】打开网页\n%s",
                    dateTime(fromUs), name(), secondLine);
        }
    }
    private static final LinkedList<PageRec> P = new LinkedList<PageRec>();

    /** 只取 host，用于显示；解析失败就原样给，不假装解析成功 */
    private static String hostOf(String u) {
        try {
            String s = u.replaceFirst("^[a-zA-Z][a-zA-Z0-9+.\\-]*://", "");
            int i = s.indexOf('/');
            if (i > 0) s = s.substring(0, i);
            int at = s.lastIndexOf('@');
            if (at >= 0) s = s.substring(at + 1);
            int colon = s.lastIndexOf(':');
            if (colon > 0) s = s.substring(0, colon);
            return s.length() == 0 ? u : s;
        } catch (Throwable e) { return u; }
    }

    /**
     * 0.77：URL 脱敏。只留地址本身；query 里疑似令牌 / 签名的参数值换成 [已隐藏]，
     * 不把 q-signature / token / 密钥类参数写进日志（呼应隐私协议「不上传令牌」）。
     */
    public static String cleanUrl(String url) {
        if (url == null) return "";
        String u = url.trim().replace('\n', ' ').replace('\r', ' ');
        int q = u.indexOf('?');
        if (q >= 0) {
            String head = u.substring(0, q), query = u.substring(q + 1);
            String[] kv = query.split("&");
            StringBuilder b = new StringBuilder(head).append('?');
            for (int i = 0; i < kv.length; i++) {
                if (i > 0) b.append('&');
                int eq = kv[i].indexOf('=');
                String k = eq < 0 ? kv[i] : kv[i].substring(0, eq);
                String kl = k.toLowerCase(Locale.US);
                // q-sign-algorithm 这类「算法名」不是令牌，保留原值；其余疑似密钥的值打码
                boolean secret = !kl.contains("algorithm") && (
                        kl.contains("token") || kl.contains("sign") || kl.contains("sig")
                        || kl.contains("key") || kl.contains("auth") || kl.contains("secret")
                        || kl.contains("password") || kl.contains("pwd") || kl.contains("ak"));
                b.append(k);
                if (eq >= 0) b.append('=').append(secret ? "[已隐藏]" : kv[i].substring(eq + 1));
            }
            u = b.toString();
        }
        return u.length() > 300 ? u.substring(0, 300) + "…" : u;
    }

    /** 记录一次网页打开发起，返回起始绝对微秒；同一事件也进通用时间轴 */
    public static synchronized long pageOpen(String url) {
        long t = nowUs();
        String u = cleanUrl(url);
        if (u.length() == 0) return t;
        if (!P.isEmpty()) {
            PageRec last = P.getLast();
            if (last.url.equals(u) && t - last.fromUs < 300000L) return last.fromUs;  // 重复回调去重
        }
        P.addLast(new PageRec(u, t));
        while (P.size() > MAX) P.removeFirst();
        put(new Rec(t, t, "打开网页 " + u));
        return t;
    }

    /** onPageStarted：只有换到新 URL 才补记（重定向 / 页内跳转），同 URL 重复回调不刷屏 */
    public static synchronized long pageOpenIfNew(String url) {
        String u = cleanUrl(url);
        if (u.length() == 0) return nowUs();
        if (!P.isEmpty() && P.getLast().url.equals(u)) return P.getLast().fromUs;
        return pageOpen(u);
    }

    /** onPageFinished：给最近一条同 URL 的未完成记录补完成时间、耗时与页面标题 */
    public static synchronized void pageFinish(String url) { pageFinish(url, null); }
    public static synchronized void pageFinish(String url, String title) {
        String u = cleanUrl(url);
        if (u.length() == 0) return;
        long t = nowUs();
        for (int i = P.size() - 1; i >= 0; i--) {
            PageRec r = P.get(i);
            if (r.url.equals(u) && r.toUs < 0) {
                r.toUs = t;
                if (title != null && title.trim().length() > 0 && !"about:blank".equals(title.trim()))
                    r.title = title.trim();
                return;
            }
        }
    }

    /**
     * 0.78：会话启动时恢复的标签页 / 当前已打开的页。
     * 如实标「会话恢复」，不假装成用户刚点开的一次导航，也不冒充当时的真实微秒。
     */
    public static synchronized void pageRestore(String url) {
        String u = cleanUrl(url);
        if (u.length() == 0 || u.startsWith("about:") || u.startsWith("data:")) return;
        long t = nowUs();
        if (!P.isEmpty() && P.getLast().url.equals(u)) return;
        PageRec r = new PageRec(u, t);
        r.title = "当前页 [补记 · 非真实打开时刻]";
        r.toUs = t;
        P.addLast(r);
        while (P.size() > MAX) P.removeFirst();
        put(new Rec(t, t, "会话恢复当前页 " + u));
    }

    public static synchronized int pageCount() { return P.size(); }
    public static synchronized List<PageRec> pageList() {
        return new ArrayList<PageRec>(P);
    }

    /** 网页打开记录全文，由新到旧 */
    public static synchronized String pageText() {
        if (P.isEmpty()) return "（本次会话还没有打开过网页）";
        StringBuilder b = new StringBuilder();
        java.util.Iterator<PageRec> it = P.descendingIterator();
        while (it.hasNext()) b.append(it.next().line()).append('\n');
        return b.toString().trim();
    }

    /** 最近 n 次网页打开，由新到旧（日志中心用） */
    public static synchronized String pageRecentText(int n) {
        if (P.isEmpty()) return "（本次会话还没有打开过网页）";
        StringBuilder b = new StringBuilder();
        java.util.Iterator<PageRec> it = P.descendingIterator();
        int k = 0;
        while (it.hasNext() && k++ < Math.max(1, n)) b.append(it.next().line()).append('\n');
        return b.toString().trim();
    }

    /** 按绝对微秒区间筛「这段时间打开了什么网页」；由新到旧 */
    public static synchronized List<PageRec> pageBetween(long fromUs, long toUs) {
        List<PageRec> r = new ArrayList<PageRec>();
        java.util.Iterator<PageRec> it = P.descendingIterator();
        while (it.hasNext()) {
            PageRec x = it.next();
            long end = x.done() ? x.toUs : x.fromUs;
            if (fromUs >= 0 && end < fromUs) continue;
            if (toUs >= 0 && x.fromUs > toUs) continue;
            r.add(x);
        }
        return r;
    }

    public static String pageRangeText(long fromUs, long toUs) {
        List<PageRec> r = pageBetween(fromUs, toUs);
        if (r.isEmpty()) return "这个微秒区间里没有打开过网页。\n\n" + note();
        StringBuilder b = new StringBuilder();
        b.append("区间 ").append(fromUs < 0 ? "不限起点" : fromUs + " μs")
         .append("  ~  ").append(toUs < 0 ? "不限终点" : toUs + " μs")
         .append("，命中 ").append(r.size()).append(" 次网页打开（由新到旧）\n\n");
        for (PageRec x : r) b.append(x.line()).append('\n');
        return b.toString().trim();
    }


    /** 当前微秒绝对时间戳 */
    public static long nowUs() {
        return BASE_US + (System.nanoTime() - BASE_NS) / 1000L;
    }
    public static long baseUs() { return BASE_US; }

    /**
     * 0.78：把绝对微秒转成本地时钟 HH:mm:ss.SSSuuu（6 位小数 = 毫秒 3 位 + 微秒 3 位）。
     * 修 0.73 的真 bug：旧实现用 us*1000 拼 6 位，末三位恒为 000，看着像微秒其实是假精度。
     */
    public static String clock(long absUs) {
        long ms = absUs / 1000L;
        int us = (int) (absUs % 1000L);
        java.text.SimpleDateFormat f = new java.text.SimpleDateFormat("HH:mm:ss.SSS", Locale.US);
        return f.format(new java.util.Date(ms)) + String.format(Locale.US, "%03d", us);
    }

    /** 0.78：精确到秒的完整日期时间（秒可读，后面仍带真实微秒余量） */
    public static String dateTime(long absUs) {
        long ms = absUs / 1000L;
        int us = (int) (absUs % 1000L);
        java.text.SimpleDateFormat f = new java.text.SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS", Locale.US);
        return f.format(new java.util.Date(ms)) + String.format(Locale.US, "%03d", us);
    }

    /** 只要到秒：yyyy-MM-dd HH:mm:ss */
    public static String second(long absUs) {
        return new java.text.SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US)
                .format(new java.util.Date(absUs / 1000L));
    }

    /** 记一个瞬时事件（起止相同，耗时 0） */
    public static synchronized void event(String action) {
        long t = nowUs();
        put(new Rec(t, t, clean(action)));
    }

    /** 记一个区间：从 fromUs 到现在，动作名 action */
    public static synchronized void span(String action, long fromUs) {
        long t = nowUs();
        put(new Rec(Math.min(fromUs, t), Math.max(fromUs, t), clean(action)));
    }

    /** 便捷：返回一个起始微秒，给调用方包住一段操作 */
    public static long begin() { return nowUs(); }
    public static void end(long fromUs, String action) { span(action, fromUs); }

    private static String clean(String s) {
        if (s == null) return "";
        String t = s.trim().replace('\n', ' ').replace('\r', ' ');
        return t.length() > 160 ? t.substring(0, 160) + "…" : t;
    }
    private static void put(Rec r) {
        if (r.action.length() == 0) return;
        L.addLast(r);
        while (L.size() > MAX) L.removeFirst();
    }

    public static synchronized int size() { return L.size(); }
    public static synchronized void clear() { L.clear(); P.clear(); }

    /** 全部，由新到旧 */
    public static synchronized String text() {
        if (L.isEmpty()) return "（本次会话还没有微秒时间戳记录）";
        StringBuilder b = new StringBuilder();
        java.util.Iterator<Rec> it = L.descendingIterator();
        while (it.hasNext()) b.append(it.next().line()).append('\n');
        return b.toString().trim();
    }

    /** 最近 n 条，由新到旧 */
    public static synchronized String recentText(int n) {
        if (L.isEmpty()) return "（本次会话还没有微秒时间戳记录）";
        StringBuilder b = new StringBuilder();
        java.util.Iterator<Rec> it = L.descendingIterator();
        int k = 0;
        while (it.hasNext() && k++ < Math.max(1, n)) b.append(it.next().line()).append('\n');
        return b.toString().trim();
    }

    /** 按绝对微秒区间筛选：fromUs / toUs 传 -1 表示不限；结果由新到旧 */
    public static synchronized List<Rec> between(long fromUs, long toUs) {
        List<Rec> r = new ArrayList<Rec>();
        java.util.Iterator<Rec> it = L.descendingIterator();
        while (it.hasNext()) {
            Rec x = it.next();
            if (fromUs >= 0 && x.toUs < fromUs) continue;
            if (toUs >= 0 && x.fromUs > toUs) continue;
            r.add(x);
        }
        return r;
    }

    /** 区间文本，查看器直接用 */
    public static String rangeText(long fromUs, long toUs) {
        List<Rec> r = between(fromUs, toUs);
        if (r.isEmpty()) return "这个微秒区间里没有记录。\n\n" + note();
        StringBuilder b = new StringBuilder();
        b.append("区间 ").append(fromUs < 0 ? "不限起点" : fromUs + " μs")
         .append("  ~  ").append(toUs < 0 ? "不限终点" : toUs + " μs")
         .append("，命中 ").append(r.size()).append(" 条（由新到旧）\n\n");
        for (Rec x : r) b.append(x.line()).append('\n');
        return b.toString().trim();
    }

    public static String note() {
        return "口径：绝对微秒 = 进程启动时的 epoch 微秒 + nanoTime 差值/1000；"
             + "nanoTime 单调，不因改系统时间倒退。瞬时事件耗时 0 μs；"
             + "区间事件写明起止与耗时。\n"
             + "0.77 主表改成「打开网页」：发起记起始微秒 + URL，完成补耗时；"
             + "URL 里令牌 / 签名参数打码，不记正文。两层各 300 条，重启清空，不落盘、不上报。";
    }
}

