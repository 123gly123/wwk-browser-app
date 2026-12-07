
package com.wanweiju.browser;

import java.util.*;

/**
 * 0.113 安卓版优化：本机效果评估。只按天留计数，近 7 / 30 天趋势用文字条形。
 * 不联网、不上传、不记号码 / 网址 / 文件名，可一键清空。纯 JVM 可测。
 */
public final class LocalStats {
    private LocalStats() {}
    public static final String[] KINDS = {"hit", "miss", "dlOk", "dlFail"};
    private final Map<String, int[]> days = new LinkedHashMap<String, int[]>();
    private long clock = System.currentTimeMillis();
    public void setClock(long c) { clock = c; }
    private long now() { return clock > 0 ? clock : System.currentTimeMillis(); }
    private String day(long ts) {
        Calendar c = Calendar.getInstance(TimeZone.getTimeZone("UTC"));
        c.setTimeInMillis(ts);
        return String.format(Locale.ROOT, "%04d-%02d-%02d",
            c.get(Calendar.YEAR), c.get(Calendar.MONTH) + 1, c.get(Calendar.DAY_OF_MONTH));
    }
    public void add(String kind) {
        int i = Arrays.asList(KINDS).indexOf(kind);
        if (i < 0) return;
        String k = day(now());
        int[] a = days.get(k);
        if (a == null) { a = new int[4]; days.put(k, a); }
        a[i]++;
    }
    public String trend(int n) {
        StringBuilder s = new StringBuilder("近 " + n + " 天 · 翻译命中 / 未命中 · 下载成功 / 失败\n");
        long base = now();
        for (int i = n - 1; i >= 0; i--) {
            String k = day(base - i * 86400000L);
            int[] a = days.get(k);
            if (a == null) a = new int[4];
            StringBuilder bar = new StringBuilder();
            int w = Math.min(20, Math.round(a[0] / 2f));
            for (int j = 0; j < w; j++) bar.append('█');
            s.append(k).append("  ").append(bar).append(' ').append(a[0]).append('/').append(a[1])
             .append("  ⬇ ").append(a[2]).append('/').append(a[3]).append('\n');
        }
        return s.toString();
    }
    public String export() {
        StringBuilder s = new StringBuilder("# 本机效果评估（只含计数）\n# 不联网、不上传、不含号码/网址/文件名\n\n");
        s.append(trend(30));
        return s.toString();
    }
    public void clear() { days.clear(); }
    public int dayCount() { return days.size(); }
    public String note() { return "本机 7 / 30 天趋势 · 只留计数 · 可一键清空 · 不进云端"; }
}

