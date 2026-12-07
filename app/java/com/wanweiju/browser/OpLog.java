
package com.wanweiju.browser;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.LinkedList;
import java.util.Locale;

/**
 * 0.51：本次会话操作记录（内存环形，最多 200 条）。
 * 按版本需求调整（注释已中性化，不收录对话原文）
 * 供完整日志面板与网络诊断查看。纯 Java，JVM 可单测。
 */
public final class OpLog {
    private OpLog() {}
    private static final int MAX = 200;
    private static final LinkedList<String> L = new LinkedList<String>();

    public static synchronized void add(String action) {
        if (action == null || action.trim().length() == 0) return;
        String ts = new SimpleDateFormat("HH:mm:ss", Locale.US).format(new Date());
        L.addLast("[" + ts + "] " + action.trim());
        MicroLog.event(action.trim());   // 0.73：同一动作也进微秒时间轴
        while (L.size() > MAX) L.removeFirst();
    }

    public static synchronized int size() { return L.size(); }
    public static synchronized void clear() { L.clear(); MicroLog.clear(); }

    public static synchronized String text() {
        if (L.isEmpty()) return "（本次会话还没有记录操作）";
        StringBuilder b = new StringBuilder();
        for (String s : L) b.append(s).append('\n');
        return b.toString().trim();
    }

    /** 0.51 ⑳：由新到旧，完整日志开头就是最近一次操作，不用往下滑 */
    public static synchronized String latestFirst() {
        if (L.isEmpty()) return text();
        StringBuilder b = new StringBuilder();
        java.util.Iterator<String> it = L.descendingIterator();
        while (it.hasNext()) b.append(it.next()).append('\n');
        return b.toString().trim();
    }

    public static String note() {
        return "只记操作名与时间，不记网页正文 / 令牌 / 对话原文；最多 200 条，重启清空。\n"
             + "每条同时写入微秒时间轴，可在菜单「🕒 打开网页 · 微秒时间戳」按起止微秒查。";
    }
}

