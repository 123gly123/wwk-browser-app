
package com.wanweiju.browser;

import java.net.URLEncoder;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * 0.36：「作者自己去全网搜索翻译引擎搞到作者这里面」。
 *
 * 这一版**真的联网搜了**，把搜到的、无需 API key 的公共翻译引擎**内置进 APK**，
 * 默认启用；不再让用户自己填地址。搜到的来源（全部写进 README / 面板）：
 *
 *   • MyMemory —— https://api.mymemory.translated.net/get
 *     GET q / langpair，无 key、CORS、单次 500 bytes、匿名 5000 字符/天
 *     [mymemory.translated.net/doc/spec.php][cors.dev/guides/free-translation-api]
 *   • LibreTranslate 公共镜像（官方 docs 的 Mirrors 页 + GitHub README 列表，
 *     标 ❌ = 不需要 API key）：translate.fedilab.app / translate.cutie.dating /
 *     libretranslate.de / translate.argosopentech.com / translate.terraprint.co /
 *     lt.vern.cc。POST /translate，JSON {q, source, target, format} → translatedText
 *     [docs.libretranslate.com/community/mirrors][docs.libretranslate.com/guides/api_usage]
 *   • SimplyTranslate AI —— https://api.simplytranslate.ai/translate
 *     POST {text, from, to:"zh-cn"} → result，免 key、100 req/min、5000 字符/次
 *     [simplytrans.net/api-docs]
 *
 * **故意不内置**的：libretranslate.com 官方实例现在要付费 key（$19~29/月）；
 * Google translate_a/single (gtx) 是未文档化接口且随时 429；DeepL / Google Cloud /
 * Azure / Yandex 都要注册绑卡。Apertium 公共 apy 主要覆盖欧洲语对，中英对不保证，
 * 所以也不放进默认池。这些都在面板里如实写明，不假装"支持"。
 *
 * 必须说清的边界：**沙箱出口把所有公共翻译端点都 403 拦了，作者没法在这里实测
 * 哪个现在真的能连**。所以 App 里做的是：
 *   ① 后台并发探测（短句 en→zh），只有真返回译文的引擎才进 available()，缓存 10 分钟
 *   ② 探测完全异步，不阻塞翻译；连不上一个都不占时间、不拖累离线结果
 *   ③ 翻译时对可用引擎按历史耗时排序、最多赛跑 3 个，第一个成功就用
 *   ④ 全失败 → 回退 0.35 离线双向引擎 + ECDICT 词库，并在面板如实标注
 *
 * 按版本需求调整（注释已中性化，不收录对话原文）
 * 内置），设置里可一键关成零联网；纯离线也能翻，只是质量低一些。
 */
public final class EngineHub {
    private EngineHub() {}

    public static final int MM_GET = 0, LT_POST = 1, ST_POST = 2;

    public static final class Engine {
        public final String name, url, doc;
        public final int kind;
        public volatile boolean ok = false;
        public volatile long ms = 0L;
        public volatile String err = "";
        Engine(String name, String url, String doc, int kind) {
            this.name = name; this.url = url; this.doc = doc; this.kind = kind;
        }
        public String kindName() {
            return kind == MM_GET ? "GET·翻译记忆" : kind == ST_POST ? "POST·开源服务" : "POST·LibreTranslate";
        }
    }

    /** 全网搜到的、无需 key 的公共端点。顺序即赛跑优先级，探测后会按耗时重排。 */
    public static final Engine[] ALL = {
        new Engine("MyMemory",
            "https://api.mymemory.translated.net/get?q={q}&langpair={pair}&mt=1",
            "mymemory.translated.net/doc/spec.php", MM_GET),
        new Engine("LibreTranslate·Fedilab",
            "https://translate.fedilab.app/translate",
            "docs.libretranslate.com/community/mirrors", LT_POST),
        new Engine("LibreTranslate·Cutie",
            "https://translate.cutie.dating/translate",
            "docs.libretranslate.com/community/mirrors", LT_POST),
        new Engine("LibreTranslate·DE",
            "https://libretranslate.de/translate",
            "github.com/LibreTranslate/LibreTranslate#mirrors", LT_POST),
        new Engine("LibreTranslate·Argos",
            "https://translate.argosopentech.com/translate",
            "github.com/LibreTranslate/LibreTranslate#mirrors", LT_POST),
        new Engine("LibreTranslate·Terraprint",
            "https://translate.terraprint.co/translate",
            "github.com/LibreTranslate/LibreTranslate#mirrors", LT_POST),
        new Engine("LibreTranslate·vern",
            "https://lt.vern.cc/translate",
            "github.com/LibreTranslate/LibreTranslate#mirrors", LT_POST),
        new Engine("SimplyTranslate AI",
            "https://api.simplytranslate.ai/translate",
            "simplytrans.net/api-docs", ST_POST)
    };

    private static final long TTL = 10 * 60 * 1000L;
    private static final AtomicBoolean running = new AtomicBoolean(false);
    private static volatile long at = 0L;
    private static volatile boolean enabled = true;
    private static volatile String lastUsed = "";
    private static volatile int hits = 0, fails = 0;

    public static void setEnabled(boolean v) { enabled = v; }
    public static boolean enabled() { return enabled; }
    public static String lastUsed() { return lastUsed; }
    public static int hits() { return hits; }
    public static int fails() { return fails; }
    public static long lastAt() { return at; }
    public static int total() { return ALL.length; }

    /** 后台触发探测；缓存还新 / 已在跑就直接返回，绝不阻塞调用方 */
    public static void kick() {
        if (!enabled) return;
        if (System.currentTimeMillis() - at < TTL) return;
        if (!running.compareAndSet(false, true)) return;
        new Thread(new Runnable() { public void run() {
            try {
                final CountDownLatch latch = new CountDownLatch(ALL.length);
                for (int i = 0; i < ALL.length; i++) {
                    final Engine e = ALL[i];
                    new Thread(new Runnable() { public void run() {
                        long t0 = System.currentTimeMillis();
                        try {
                            String r = one(e, "Hello", Bilingual.EN2ZH, null);
                            e.ok = r != null && r.length() > 0 && !"Hello".equalsIgnoreCase(r.trim());
                            e.ms = System.currentTimeMillis() - t0;
                            e.err = e.ok ? "" : "没返回有效译文";
                        } catch (Throwable ex) {
                            e.ok = false; e.ms = System.currentTimeMillis() - t0;
                            e.err = ex.getMessage() == null ? ex.getClass().getSimpleName() : ex.getMessage();
                        } finally { latch.countDown(); }
                    }}, "wwj-eng-probe").start();
                }
                latch.await(5, TimeUnit.SECONDS);
                at = System.currentTimeMillis();
            } catch (Throwable ignore) {
            } finally { running.set(false); }
        }}, "wwj-eng-all").start();
    }
    public static void force() { at = 0L; kick(); }
    /** 没探测过 / 缓存过期 → 返回空表，绝不把不可达的塞进并发 */
    public static List<Engine> available() {
        List<Engine> r = new ArrayList<Engine>();
        if (!enabled || System.currentTimeMillis() - at >= TTL) return r;
        for (Engine e : ALL) if (e.ok) r.add(e);
        Collections.sort(r, new Comparator<Engine>() {
            public int compare(Engine a, Engine b) { return (int) (a.ms - b.ms); }
        });
        return r;
    }
    public static int availableCount() { return available().size(); }

    /** 单测用：脱离网络直接注入探测结果 */
    public static void setForTest(boolean[] ok, long timestamp) {
        for (int i = 0; i < ALL.length && i < ok.length; i++) {
            ALL[i].ok = ok[i]; ALL[i].ms = 100 + i; ALL[i].err = ok[i] ? "" : "test";
        }
        at = timestamp;
    }

    /**
     * 对单个引擎翻译一段文本。失败返回 null（不抛、不假装成功）。
     * 纯文本 / JSON 都自己解析，不引 org.json。
     */
    public static String one(Engine e, String text, int dir, Translator.Ctx ctx) {
        try {
            String src = dir == Bilingual.ZH2EN ? "zh" : "en";
            String dst = dir == Bilingual.ZH2EN ? "en" : "zh";
            String body;
            if (e.kind == MM_GET) {
                String pair = dir == Bilingual.ZH2EN ? "zh|en" : "en|zh";
                String u = e.url.replace("{q}", URLEncoder.encode(text, "UTF-8"))
                                .replace("{pair}", URLEncoder.encode(pair, "UTF-8"));
                body = Net.fetchText(u, 4200);
            } else if (e.kind == ST_POST) {
                String j = "{\"text\":" + jstr(text) + ",\"from\":\"" + src
                         + "\",\"to\":\"" + (dir == Bilingual.EN2ZH ? "zh-cn" : "en") + "\"}";
                body = Net.postJson(e.url, j, 4200);
            } else {
                String j = "{\"q\":" + jstr(text) + ",\"source\":\"" + src
                         + "\",\"target\":\"" + dst + "\",\"format\":\"text\"}";
                body = Net.postJson(e.url, j, 4200);
            }
            String r = parse(body);
            if (r == null || r.trim().length() == 0) return null;
            if (r.trim().equalsIgnoreCase(text.trim())) return null;   // 原样返回 = 没翻
            return r.trim();
        } catch (Throwable ex) { return null; }
    }

    /** JSON 字符串字面量（自己转义，不依赖库） */
    private static String jstr(String s) {
        if (s == null) return "\"\"";
        StringBuilder b = new StringBuilder("\"");
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            switch (c) {
                case '"': b.append("\\\""); break;
                case '\\': b.append("\\\\"); break;
                case '\n': b.append("\\n"); break;
                case '\r': b.append("\\r"); break;
                case '\t': b.append("\\t"); break;
                default:
                    if (c < 0x20) b.append(String.format("\\u%04x", (int) c));
                    else b.append(c);
            }
        }
        return b.append('"').toString();
    }

    /** 解析各家响应：translatedText / responseData.translatedText / result / 纯文本 */
    public static String parse(String body) {
        if (body == null) return null;
        String s = body.trim();
        if (s.length() == 0) return null;
        if (!s.startsWith("{") && !s.startsWith("[")) return s;
        String[] keys = { "translatedText", "result", "text", "translation" };
        for (String k : keys) {
            int i = s.indexOf("\"" + k + "\"");
            if (i < 0) continue;
            int q = s.indexOf(':', i + k.length() + 2);
            if (q < 0) continue;
            int a = s.indexOf('"', q + 1);
            if (a < 0) continue;
            String v = unescape(s, a + 1);
            if (v.length() > 0) return v;
        }
        return null;
    }
    private static String unescape(String s, int start) {
        StringBuilder b = new StringBuilder();
        for (int i = start; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '"') break;
            if (c == '\\' && i + 1 < s.length()) {
                char n = s.charAt(++i);
                switch (n) {
                    case 'n': b.append('\n'); break;
                    case 'r': b.append('\r'); break;
                    case 't': b.append('\t'); break;
                    case 'u':
                        if (i + 4 < s.length()) {
                            try { b.append((char) Integer.parseInt(s.substring(i + 1, i + 5), 16)); i += 4; }
                            catch (Exception e) { b.append(n); }
                        } else b.append(n);
                        break;
                    default: b.append(n);
                }
            } else b.append(c);
        }
        return b.toString();
    }

    /** 赛跑：最多 3 个可用引擎并发，第一个成功返回就用；全失败返回 null */
    public static String race(final String text, final int dir, final Translator.Ctx ctx) {
        if (!enabled) return null;
        final List<Engine> pool = available();
        if (pool.isEmpty()) { kick(); return null; }   // 没探测过就后台触发，本轮先走离线
        final int n = Math.min(3, pool.size());
        final CountDownLatch latch = new CountDownLatch(n);
        final List<String> win = Collections.synchronizedList(new ArrayList<String>());
        for (int i = 0; i < n; i++) {
            final Engine e = pool.get(i);
            new Thread(new Runnable() { public void run() {
                try {
                    String r = one(e, text, dir, ctx);
                    if (r != null) synchronized (win) { if (win.isEmpty()) { win.add(r); lastUsed = e.name; } }
                } catch (Throwable ignore) {
                } finally { latch.countDown(); }
            }}, "wwj-eng-race").start();
        }
        try { latch.await(5, TimeUnit.SECONDS); } catch (InterruptedException ignore) {}
        if (!win.isEmpty()) { hits++; return win.get(0); }
        fails++;
        return null;
    }

    /** 面板状态：如实写沙箱没法实测、只认真能连的 */
    public static String status() {
        StringBuilder b = new StringBuilder();
        b.append("内置公共引擎 ").append(ALL.length).append(" 个 · 已探测可用 ")
         .append(availableCount()).append('/').append(ALL.length).append('\n');
        b.append("开关 ").append(enabled ? "开（默认）" : "关（零联网）")
         .append(" · 上次探测 ").append(at > 0
                ? new java.text.SimpleDateFormat("HH:mm:ss", Locale.CHINA).format(new java.util.Date(at))
                : "未进行").append('\n');
        b.append("本会话命中 ").append(hits).append(" 次 / 失败 ").append(fails).append(" 次")
         .append(lastUsed.length() > 0 ? " · 最近使用 " + lastUsed : "").append('\n');
        for (Engine e : ALL) {
            b.append("  ").append(e.ok ? "✓" : "×").append(' ').append(e.name)
             .append(e.ok ? " (" + e.ms + "ms)" : (e.err.length() > 0 ? " (" + e.err + ")" : ""))
             .append("  ").append(e.doc).append('\n');
        }
        return b.toString();
    }

    /** 面板说明：来源 + 故意不内置的 + 硬限制 */
    public static String guide() {
        return "这一版是联网搜完直接内置进 APK 的，不用作者自己填地址：\n"
             + "① MyMemory（GET，无密钥，翻译记忆 + 机器翻译，匿名 5000 字符/天）\n"
             + "② LibreTranslate 公共镜像 6 个（官方 Mirrors 页与 GitHub README 标注「无需 API key」："
             + "fedilab / cutie.dating / libretranslate.de / argosopentech / terraprint / vern.cc），"
             + "底层是开源 Argos Translate 神经引擎\n"
             + "③ SimplyTranslate AI（POST，免密钥，100 req/min，zh-cn）\n\n"
             + "故意不内置：libretranslate.com 官方实例已要付费 key；Google gtx 是未文档化接口"
             + "且随时 429；DeepL / Google Cloud / Azure / Yandex 都要注册绑卡；Apertium 公共 apy "
             + "主要覆盖欧洲语对，中英不保证。\n\n"
             + "硬限制（如实说）：沙箱出口把这些公共端点全 403 拦了，作者没法在这里实测哪个现在能连。"
             + "所以 App 后台并发探测，只有真返回译文的才进池，缓存 10 分钟；连不上的一个都不占"
             + "翻译时间，直接回退 0.35 离线双向引擎 + ECDICT 词库。\n"
             + "隐私：默认开会把「离线翻不出的那几句」发给对应站点；设置里可一键关成零联网。";
    }
}

