
package com.wanweiju.browser;

import android.webkit.JavascriptInterface;

/**
 * 0.29 网页注入脚本与翻译引擎之间的桥；0.36 接公共引擎；**0.40 重做同步/异步边界**。
 *
 * 0.40 修「翻译压根没翻译还会卡死」：
 *   @JavascriptInterface 的 translate() 是**同步**的，JS 里
 *   `String(WWJTranslate.translate(...))` 会一直等返回值。0.36 把
 *   OpenTranslate.viaEndpoint() / EngineHub.race() / one() 这些**网络调用**
 *   塞进了这个同步方法（单条 4.2s、赛跑等 5s），页面几百句分十几批，
 *   每批同步等网络 → JS 线程钉死 = 「卡死」；公共端点国内常不可达，
 *   返回原文 → 脚本 `zh===原文` 就跳过 → 「压根没翻译」。两个症状同源。
 *
 * 现在：
 *   ① translate() **只跑纯内存离线**（0.35 双向 UI 短句表 + 句型模板 +
 *      Lexicon + 0.36 ECDICT 5.3 万词），毫秒级返回，离线译文立刻插进页面。
 *   ② 离线没翻出的句子由脚本调 queueMiss() → AsyncTranslate 后台补翻
 *      （网络全在 daemon 线程），结果 evaluateJavascript 回灌 __wwjApply()。
 *      queueMiss 只入队、立即返回，JS 从不等待网络。
 *   ③ 关掉公共引擎就是零联网，离线译文仍在，不会空白。
 *
 * 方向 / 严格模式由 App 在注入前 setConfig() 写进静态字段。
 */
public final class TranslateBridge {
    private static final String SEP = "\u0001", RSEP = "\u0002";

    /** 0.32 语言探测回调（0.35 起默认不启用） */
    public interface OnLang { void onEnglish(String host, String title, String url); }
    /** 0.40：后台补翻结果的回灌通道（Activity 用 evaluateJavascript 实现） */
    public interface Sink { void eval(String js); }

    private final OnLang lang;
    private final Sink sink;

    private static volatile int sDir = Bilingual.EN2ZH;
    private static volatile boolean sStrict = false;
    /** 0.97：全量翻译总开关，由 App 注入前写入 */
    private static volatile boolean sFull = false;
    private static volatile String sNote = "";
    private static volatile int sEndpointFails = 0;
    /* 0.110：页面侧真实回报。以前注入脚本语法错了 / 桥没挂上，Java 侧完全看不见，
       用户只看到「一行都不翻」，只能猜「是不是没词库」。现在脚本在首轮 batch 后把
       收集数 / 已翻数 / 待补数报回来，App 自检页直接显示，并能自动补注入一次。 */
    private static volatile int sDiagNodes = 0, sDiagApplied = 0, sDiagPending = 0;
    private static volatile long sDiagAt = 0L;
    private static volatile String sDiagHost = "";
    private static volatile int sUncovered = 0;
    private static volatile int sTotal = 0;
    /** 0.43：会话累计覆盖率，供「完整覆盖」面板显示 */
    private static volatile int sSessionTotal = 0, sSessionHit = 0;

    public static void setConfig(int dir, boolean strict) { setConfig(dir, strict, false); }
    public static void setConfig(int dir, boolean strict, boolean full) {
        sDir = dir; sStrict = strict; sFull = full; sEndpointFails = 0;
    }
    public static boolean full() { return sFull; }
    public static void setFull(boolean v) { sFull = v; }
    public static int dir() { return sDir; }
    public static boolean strict() { return sStrict; }
    public static String note() { return sNote; }
    public static int endpointFails() { return sEndpointFails; }
    public static int uncovered() { return sUncovered; }
    public static int total() { return sTotal; }
    public static int sessionTotal() { return sSessionTotal; }
    public static int sessionHit() { return sSessionHit; }
    public static int sessionCoveredPct() {
        return sSessionTotal == 0 ? 0 : (int) (100L * sSessionHit / sSessionTotal);
    }
    /** 0.43：如实写覆盖率，不空口说「完整覆盖」 */
    /** 页面侧回报：nodes=本轮收集的文本节点，applied=已改成中文，pending=交后台补翻 */
    @JavascriptInterface
    public void diag(int nodes, int applied, int pending, String host) {
        sDiagNodes = nodes; sDiagApplied = applied; sDiagPending = pending;
        sDiagAt = System.currentTimeMillis();
        sDiagHost = host == null ? "" : host;
    }
    public static boolean diagFresh(long withinMs) {
        return sDiagAt > 0 && System.currentTimeMillis() - sDiagAt < withinMs;
    }
    public static String diagNote() {
        if (sDiagAt == 0) return "本会话还没有页面回报（注入脚本可能没跑起来）";
        return sDiagHost + " · 收集 " + sDiagNodes + " 条 / 已翻 " + sDiagApplied
                + " 条 / 待补 " + sDiagPending + " 条";
    }
    /** 词库自检：把「到底有没有库」摊开给用户看，不靠猜 */
    public static String dictNote() {
        return "内置词条 " + Lexicon.size() + " · ECDICT " + Ecdict.size()
                + "（web2 " + Ecdict.web2Size() + "）· 官方整句 " + WebCorpus.size()
                + " · UI 短标签 " + UiCoverage.size()
                + " · 数字模板 " + NumPhrase.rules();
    }
    public static int diagApplied() { return sDiagApplied; }
    public static int diagNodes() { return sDiagNodes; }
    public static long diagAt() { return sDiagAt; }

    public static String coverageNote() {
        return "本会话覆盖 " + sSessionHit + "/" + sSessionTotal + " 条（"
             + sessionCoveredPct() + "%）· " + UiCoverage.note() + "\n"
             + "未收录的长句保留原文（不乱翻），由后台补翻异步补；"
             + (sFull ? "全量模式：不主动跳过短标签 / 代码块 / 属性文本；未命中给词典注释。"
                      : "短标签已尽量收全，覆盖率不是 100% 也不是逐词硬翻。");
    }

    public TranslateBridge() { this(null, null); }
    public TranslateBridge(OnLang lang) { this(lang, null); }
    public TranslateBridge(OnLang lang, Sink sink) { this.lang = lang; this.sink = sink; }

    /**
     * 同步桥：**绝不联网**。所有网络都在 AsyncTranslate 后台线程。
     * JS 拿到返回后立即插入离线译文，页面不卡、也不会一个字都没有。
     */
    @JavascriptInterface
    public String translate(String batch, String host, String path, String title) {
        if (batch == null || batch.length() == 0) return "";
        String[] arr = batch.split(SEP, -1);
        Translator.Ctx ctx = new Translator.Ctx(host, path, title);
        final int dir = sDir;
        final boolean strict = sStrict;
        String[] out = new String[arr.length];
        sTotal = arr.length;

        for (int i = 0; i < arr.length; i++) {
            // 0.113：先把网页重复渲染的 X+X 去重，再过手写数字模板；
            // 都不命中才走原来的离线链路，原链路一行没删。
            String s = NumPhrase.dedupe(arr[i]);
            String r;
            String np = null;
            try { np = NumPhrase.match(s, dir); } catch (Throwable ignore) {}
            if (np != null) r = np;
            else {
                try { r = Bilingual.translate(s, dir, ctx, strict); }
                catch (Throwable e) {
                    try { r = Translator.translate(s, ctx); } catch (Throwable e2) { r = s; }
                }
            }
            // 0.97 全量：精确链路没翻出，就用内置词典给一条如实标注的注释，
            // 不再留白；一个词都不认识仍保留原文交后台补翻。
            if (sFull && (r == null || r.trim().equals(s.trim()))) {
                try { String f = FullCoverage.annotate(s, dir); if (f != null) r = f; }
                catch (Throwable ignore) {}
            }
            out[i] = (r == null) ? s : r;
        }

        int uncovered = 0;
        for (int i = 0; i < arr.length; i++) {
            String s = arr[i].trim();
            String r = out[i] == null ? "" : out[i].trim();
            if ((r.length() == 0 || r.equals(s)) && !Translator.isProtected(s)
                    && s.length() >= 3 && !Bilingual.isBareSecretWord(s)) uncovered++;
        }
        sUncovered = uncovered;
        sSessionTotal += arr.length;
        sSessionHit += Math.max(0, arr.length - uncovered);
        sNote = "内置离线双向 · " + Ecdict.note() + " · " + Bilingual.dirName(dir)
              + (uncovered > 0 ? " · " + uncovered + " 句后台补翻中（不阻塞页面）" : "")
              + (AsyncTranslate.allowed() ? "" : " · 零联网");

        StringBuilder b = new StringBuilder();
        for (String s : out)
            b.append((s == null ? "" : s).replace(SEP, " ").replace(RSEP, " ")).append(RSEP);
        return b.toString();
    }

    /**
     * 0.40：脚本把「离线没翻出的」节点 id + 原文交过来。
     * **只入队，立即返回**；网络在 AsyncTranslate 后台线程，结果异步回灌。
     */
    @JavascriptInterface
    public void queueMiss(String idsJoined, String textsJoined,
                          String host, String path, String title) {
        if (sink == null) return;
        try {
            // 两个 Sink 是各自内部接口，签名相同，这里做一次适配
            AsyncTranslate.submit(idsJoined, textsJoined, host, path, title,
                    sDir, sStrict, new AsyncTranslate.Sink() {
                        public void eval(String js) { if (sink != null) sink.eval(js); }
                    });
        } catch (Throwable ignore) {}
    }

    /** 0.32 一次性语言探测；0.35 起默认不注入，保留仅为兼容设置开关 */
    @JavascriptInterface
    public void probe(String sample, String host, String title, String url) {
        if (lang == null) return;
        try { if (LangDetect.english(sample)) lang.onEnglish(host, title, url); }
        catch (Throwable ignore) {}
    }

    @JavascriptInterface
    public String mode() { return Translator.MODE_OFFLINE; }

    /** 单测用 */
    public static String[] split(String batch) { return batch.split(SEP, -1); }
    public static String join(String[] a) {
        StringBuilder b = new StringBuilder();
        for (String s : a) b.append(s).append(RSEP);
        return b.toString();
    }
}

