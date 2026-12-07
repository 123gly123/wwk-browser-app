
package com.wanweiju.browser;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ThreadFactory;

/**
 * 0.40：修「翻译压根没翻译还会卡死」的**主因**。
 *
 * 0.36 起 TranslateBridge.translate() 是 @JavascriptInterface 的**同步**方法，
 * 里面却跑 OpenTranslate.viaEndpoint() / EngineHub.race() / EngineHub.one()
 * ——全是网络（单条 4.2s、赛跑等 5s）。而注入脚本 batch() 里
 * `String(WWJTranslate.translate(...))` 是同步等返回值的，页面几百句分成
 * 十几批，每批同步等好几秒网络 → JS 线程被钉死，表现就是「卡死」；
 * 公共端点国内常不可达/403，返回原文 → `zh===原文` 就 continue，
 * 一句译文都不插 → 表现就是「压根没翻译」。两个症状同源。
 *
 * 修法：同步桥只跑纯内存离线引擎（毫秒级），未覆盖的句子交给本类
 * **后台补翻**，结果用 evaluateJavascript 回灌 window.__wwjApply()。
 * JS 侧从不等待网络。
 *
 * 纯 Java，可 JVM 单测（encode/decode/缓存/去重，不联网部分）。
 */
public final class AsyncTranslate {
    private AsyncTranslate() {}

    public interface Sink { void eval(String js); }

    private static final ExecutorService POOL = Executors.newFixedThreadPool(2, new ThreadFactory() {
        public Thread newThread(Runnable r) {
            Thread t = new Thread(r, "wwj-async-tr"); t.setDaemon(true); return t;
        }
    });

    private static final String SEP = "\u0001", RSEP = "\u0002";
    private static final long TTL = 10 * 60 * 1000L;
    private static final LinkedHashMap<String, CacheEntry> CACHE =
        new LinkedHashMap<String, CacheEntry>(128, 0.75f, true) {
            protected boolean removeEldestEntry(Map.Entry<String, CacheEntry> e) { return size() > 200; }
        };
    private static final class CacheEntry { final String text; final long at;
        CacheEntry(String t) { text = t; at = System.currentTimeMillis(); } }

    private static volatile int batches = 0, filled = 0, misses = 0, skipped = 0;
    private static volatile String lastNote = "后台补翻未运行";

    public static int batches() { return batches; }
    public static int filled() { return filled; }
    public static int misses() { return misses; }
    public static int skipped() { return skipped; }
    public static String lastNote() { return lastNote; }

    /** JS 回灌用的编码：id + SEP + 译文 + RSEP …… */
    public static String encode(String[] ids, String[] texts) {
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < ids.length && i < texts.length; i++) {
            if (texts[i] == null || texts[i].length() == 0) continue;
            b.append(ids[i]).append(SEP)
             .append(texts[i].replace(SEP, " ").replace(RSEP, " ").replace("\n", " "))
             .append(RSEP);
        }
        return b.toString();
    }

    /** 单测：把编码再拆回 id→译文 */
    public static Map<String, String> decode(String s) {
        LinkedHashMap<String, String> m = new LinkedHashMap<String, String>();
        if (s == null || s.length() == 0) return m;
        for (String rec : s.split(RSEP, -1)) {
            if (rec.length() == 0) continue;
            int p = rec.indexOf(SEP);
            if (p <= 0) continue;
            m.put(rec.substring(0, p), rec.substring(p + 1).trim());
        }
        return m;
    }

    /** 0.40 开发者模式：清后台补翻 LRU，离线词库不受影响 */
    public static void clearCache() {
        synchronized (CACHE) { CACHE.clear(); }
        lastNote = "后台补翻缓存已清（开发者模式）";
    }

    public static String cached(String text) {
        synchronized (CACHE) {
            CacheEntry e = CACHE.get(text);
            if (e == null) return null;
            if (System.currentTimeMillis() - e.at > TTL) { CACHE.remove(text); return null; }
            return e.text;
        }
    }
    static void put(String text, String translated) {
        if (text == null || translated == null || translated.length() == 0) return;
        synchronized (CACHE) { CACHE.put(text, new CacheEntry(translated)); }
    }

    /** 关掉公共引擎（零联网）时，一行都不发 */
    public static boolean allowed() {
        return EngineHub.enabled() || (OpenTranslate.mode() == OpenTranslate.ENDPOINT
                && OpenTranslate.configured());
    }

    /**
     * 由 @JavascriptInterface queueMiss 调用：**只入队，立即返回**。
     * @param idsJoined   SEP 分隔的节点 id
     * @param textsJoined SEP 分隔的原文
     */
    public static void submit(final String idsJoined, final String textsJoined,
                             final String host, final String path, final String title,
                             final int dir, final boolean strict, final Sink sink) {
        if (sink == null || idsJoined == null || textsJoined == null) return;
        if (!allowed()) { skipped++; lastNote = "零联网：后台补翻已跳过"; return; }
        final String[] ids = idsJoined.split(SEP, -1);
        final String[] texts = textsJoined.split(SEP, -1);
        if (ids.length == 0 || ids.length != texts.length) return;
        final List<String> todoT = new ArrayList<String>();
        final List<String> todoI = new ArrayList<String>();
        final String[] instant = new String[ids.length];
        for (int i = 0; i < ids.length && i < 12; i++) {
            String c = cached(texts[i].trim());
            if (c != null) { instant[i] = c; filled++; }
            else { todoI.add(ids[i]); todoT.add(texts[i].trim()); }
        }
        if (instantHas(instant)) sink.eval(call(encode(ids, instant)));
        if (todoT.isEmpty()) { lastNote = "后台补翻命中缓存 " + filled + " 条"; return; }
        misses += todoT.size();
        POOL.execute(new Runnable() { public void run() {
            try {
                String[] res = new String[ids.length];
                System.arraycopy(instant, 0, res, 0, Math.min(instant.length, ids.length));
                Translator.Ctx ctx = new Translator.Ctx(host, path, title);
                String[] got = fetch(todoT, dir, ctx);
                for (int k = 0; k < got.length && k < todoT.size(); k++) {
                    int at = indexOf(ids, todoI.get(k));
                    if (at < 0) continue;
                    String v = got[k];
                    if (v == null || v.trim().length() == 0) continue;
                    if (v.trim().equalsIgnoreCase(todoT.get(k).trim())) continue;
                    // 0.41：公共端点返回的词典 dump / 逐词拼接也一律不插
                    if (!TranslateQuality.accept(todoT.get(k), v, dir)) continue;
                    res[at] = v.trim(); put(todoT.get(k), v.trim()); filled++;
                }
                String enc = encode(ids, res);
                if (enc.length() > 0) sink.eval(call(enc));
                lastNote = "后台补翻 " + batches + " 批 / 已回灌 " + filled + " 条"
                        + (EngineHub.lastUsed().length() > 0 ? " · " + EngineHub.lastUsed() : "");
            } catch (Throwable e) { lastNote = "后台补翻失败已跳过（离线译文不受影响）"; }
        }});
        batches++;
    }

    private static String[] fetch(List<String> texts, int dir, Translator.Ctx ctx) {
        String[] out = new String[texts.size()];
        // ① 用户自填开源端点：整批一次，行数对得上才用
        if (OpenTranslate.mode() == OpenTranslate.ENDPOINT && OpenTranslate.configured()) {
            try {
                StringBuilder j = new StringBuilder();
                for (int i = 0; i < texts.size(); i++) {
                    if (i > 0) j.append('\n');
                    j.append(texts.get(i).replace('\n', ' '));
                }
                String r = OpenTranslate.viaEndpoint(j.toString(), dir, ctx);
                String[] lines = r.split("\\r?\\n", -1);
                if (lines.length == texts.size())
                    for (int i = 0; i < lines.length; i++) out[i] = lines[i].trim();
            } catch (Throwable ignore) {}
        }
        // ② 内置公共引擎赛跑（整批，自带 5s 上限），不再逐条补，避免慢
        if (EngineHub.enabled()) {
            StringBuilder j = new StringBuilder();
            for (int i = 0; i < texts.size(); i++) {
                if (out[i] != null && out[i].length() > 0) continue;
                if (j.length() > 0) j.append('\n');
                j.append(texts.get(i).replace('\n', ' '));
            }
            if (j.length() > 0) {
                String r = EngineHub.race(j.toString(), dir, ctx);
                if (r != null) {
                    String[] lines = r.split("\\r?\\n", -1);
                    int n = Math.min(lines.length, texts.size());
                    for (int i = 0; i < n; i++)
                        if (out[i] == null || out[i].length() == 0) out[i] = lines[i].trim();
                }
            }
        }
        return out;
    }

    private static boolean instantHas(String[] a) {
        for (String s : a) if (s != null && s.length() > 0) return true;
        return false;
    }
    private static int indexOf(String[] a, String v) {
        for (int i = 0; i < a.length; i++) if (a[i].equals(v)) return i;
        return -1;
    }
    /** JS 字符串字面量（单引号，转义反斜杠/引号/控制字符/换行） */
    public static String call(String enc) {
        String s = enc.replace("\\", "\\\\").replace("'", "\\'")
                      .replace("\n", "\\n").replace("\r", "\\r")
                      .replace(SEP, "\\u0001").replace(RSEP, "\\u0002");
        return "window.__wwjApply&&window.__wwjApply('" + s + "')";
    }

    public static String describe() {
        return "翻译后台补翻：" + batches + " 批 / 回灌 " + filled + " 条 / 待补 "
             + misses + " 条 / 零联网跳过 " + skipped + " 批\n"
             + lastNote + "\n"
             + "同步桥只跑离线词库（毫秒级），网络全部在后台线程，JS 不再等待 → 不卡死、离线译文立刻可见。";
    }
}

