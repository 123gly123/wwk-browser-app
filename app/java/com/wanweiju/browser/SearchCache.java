
package com.wanweiju.browser;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 0.17 搜索提速：同词短时结果缓存。
 *
 * 之前每次搜索都要重新抓 12 个自研站内页 + 16 个第三方源 + 维基，最坏 9 秒。
 * 现在：同一个词 + 同一模式在 45 秒内直接复用上一次结果，毫秒级返回；
 * 后台补抓/建索引仍可在下一次过期后生效。缓存只存「已经真实搜到的条目」，
 * 不合成、不汇总、不编内容 —— 用户明确要求「搜索到的也不要胡说八道」。
 *
 * 线程安全：搜索线程写、UI 线程读，全部方法 synchronized；条目做浅拷贝，
 * Out 里的 List 只在渲染时读，不修改，避免重复序列化开销。
 */
public final class SearchCache {
    private SearchCache() {}

    private static final long TTL = 45_000L;
    private static final int MAX = 24;

    private static final class Entry {
        long at;
        SearchHub.Out out;
        Entry(long a, SearchHub.Out o) { at = a; out = o; }
    }

    private static final Map<String, Entry> MAP =
            new LinkedHashMap<String, Entry>(MAX, 0.75f, true);

    private static String key(String q, int mode) {
        return mode + "|" + (q == null ? "" : q.trim().toLowerCase(java.util.Locale.US));
    }

    public static synchronized SearchHub.Out get(String q, int mode) {
        Entry e = MAP.get(key(q, mode));
        if (e == null) return null;
        if (System.currentTimeMillis() - e.at > TTL) { MAP.remove(key(q, mode)); return null; }
        return e.out;
    }

    public static synchronized void put(String q, int mode, SearchHub.Out out) {
        if (out == null || out.items.isEmpty()) return;   // 空结果不缓存，下次要真重试
        MAP.put(key(q, mode), new Entry(System.currentTimeMillis(), out));
        while (MAP.size() > MAX) {
            String oldest = MAP.keySet().iterator().next();
            MAP.remove(oldest);
        }
    }

    /** 扩了索引 / 换了源 / 用户点重试后清掉，强制真搜一次 */
    public static synchronized void clear() { MAP.clear(); }

    public static synchronized int size() { return MAP.size(); }
}

