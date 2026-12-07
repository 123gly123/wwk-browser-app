
package com.wanweiju.browser;

import java.util.*;

/**
 * 0.113 安卓版优化：词库前缀聚簇索引 + 按位置直取 + 按需预热。
 *
 * 思路来自「百万号段库按聚簇连续存放、索引记住每一类在哪，查询按偏移取那一块」：
 * 把所有 key 按前 3 个字符聚簇、簇内排序后连续铺进两个平行数组，索引只记
 * 每个前缀的起点与长度。查询先算前 3 位 → 直接定位那一块 → 簇内二分，
 * 不做全库扫描，也没有「第一次搜索」。
 *
 * 预热只记「前 3 位」的时间戳，不记完整词条、不记网页内容、不落盘、不进备份；
 * 7 天自动过期，可一键清空。纯 JVM 可测，不依赖 Context。
 */
public final class PrefixIndex {
    private PrefixIndex() {}

    private static final long KEEP_MS = 7L * 24 * 3600 * 1000;

    private final List<String> keys = new ArrayList<String>();
    private final List<String> vals = new ArrayList<String>();
    private final Map<String, int[]> clusters = new HashMap<String, int[]>();
    private final Map<String, List<Long>> warm = new HashMap<String, List<Long>>();
    private int sentences = 0, words = 0;
    private long clock = System.currentTimeMillis();

    public void setClock(long c) { this.clock = c; }
    private long now() { return clock > 0 ? clock : System.currentTimeMillis(); }

    public static String norm(String s) {
        if (s == null) return "";
        String x = s.trim().toLowerCase(Locale.ROOT).replaceAll("\\s+", " ");
        String tails = ".!?。，！？,;；:：";
        while (x.length() > 0 && tails.indexOf(x.charAt(x.length() - 1)) >= 0)
            x = x.substring(0, x.length() - 1).trim();
        return x;
    }
    private static String pre(String k) {
        String p = norm(k);
        return p.length() <= 3 ? p : p.substring(0, 3);
    }

    /** 逐行喂 "英文=中文"，# 开头是注释；同 key 只留第一条 */
    public void feed(String line) {
        if (line == null) return;
        String s = line.trim();
        if (s.length() == 0 || s.charAt(0) == '#') return;
        int i = s.indexOf('=');
        if (i <= 0) return;
        String k = norm(s.substring(0, i));
        String v = s.substring(i + 1).trim();
        if (k.length() == 0 || v.length() == 0) return;
        String p = pre(k);
        List<String[]> b = buckets.get(p);
        if (b == null) { b = new ArrayList<String[]>(); buckets.put(p, b); }
        for (String[] pair : b) if (pair[0].equals(k)) return;
        b.add(new String[]{k, v});
        if (k.indexOf(' ') >= 0) sentences++; else words++;
    }
    private final Map<String, List<String[]>> buckets = new LinkedHashMap<String, List<String[]>>();

    /** 排序后连续铺开，索引记 offset / length —— 必须在 feed 全部完成后调一次 */
    public void build() {
        keys.clear(); vals.clear(); clusters.clear();
        List<String> ps = new ArrayList<String>(buckets.keySet());
        Collections.sort(ps);
        for (String p : ps) {
            List<String[]> arr = buckets.get(p);
            Collections.sort(arr, new Comparator<String[]>() {
                public int compare(String[] a, String[] b) { return a[0].compareTo(b[0]); }
            });
            int start = keys.size();
            for (String[] pair : arr) { keys.add(pair[0]); vals.add(pair[1]); }
            clusters.put(p, new int[]{start, arr.size()});
        }
    }

    /** 按位置直取：前 3 位定位簇 → 簇内二分；没命中返回原串，绝不逐词硬拼 */
    public String lookup(String s) {
        if (s == null || s.length() == 0) return s;
        String k = norm(s);
        int[] c = clusters.get(pre(k));
        if (c == null) return s;
        int lo = c[0], hi = c[0] + c[1] - 1;
        while (lo <= hi) {
            int mid = (lo + hi) >>> 1;
            int cmp = keys.get(mid).compareTo(k);
            if (cmp == 0) return vals.get(mid);
            if (cmp < 0) lo = mid + 1; else hi = mid - 1;
        }
        return s;
    }

    /** 只记前 3 位与时间戳，不记内容 */
    public void touch(String key) {
        String p = pre(key);
        if (p.length() == 0) return;
        List<Long> a = warm.get(p);
        if (a == null) { a = new ArrayList<Long>(); warm.put(p, a); }
        List<Long> keep = new ArrayList<Long>();
        long n = now();
        for (Long t : a) if (n - t < KEEP_MS) keep.add(t);
        keep.add(n);
        warm.put(p, keep);
    }
    /** 常查的前缀，按次数降序；格式 "前缀|次数" */
    public List<String> hot(int top) {
        List<String> out = new ArrayList<String>();
        long n = now();
        for (Map.Entry<String, List<Long>> e : warm.entrySet()) {
            int c = 0;
            for (Long t : e.getValue()) if (n - t < KEEP_MS) c++;
            out.add(e.getKey() + "|" + c);
        }
        Collections.sort(out, new Comparator<String>() {
            public int compare(String a, String b) {
                return Integer.valueOf(b.split("\\|")[1]).compareTo(Integer.valueOf(a.split("\\|")[1]));
            }
        });
        return out.subList(0, Math.min(top, out.size()));
    }
    public void clearWarm() { warm.clear(); }
    public int size() { return keys.size(); }
    public int clusterCount() { return clusters.size(); }
    public int sentences() { return sentences; }
    public int words() { return words; }
    public String note() {
        return "前缀聚簇 " + clusters.size() + " 个 / " + keys.size() + " 条 · 按偏移直取，不扫全库 · "
             + "预热只记前 3 位近 7 天（" + warm.size() + " 个前缀），不记内容、不进备份、可一键清空";
    }
    /** 明确不提供序列化：预热数据不进备份，这是设计不是遗漏 */
    public String backupSegment() { return ""; }
}

