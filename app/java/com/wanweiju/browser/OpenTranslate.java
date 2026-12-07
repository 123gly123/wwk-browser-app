
package com.wanweiju.browser;

import java.net.URLEncoder;
import java.util.Locale;

/**
 * 0.35：「翻译引擎去 GitHub 找」—— 做成一个**可插拔的开源源层**。
 *
 * 先把边界说清（不装能）：
 *   - App 里**没有 GitHub 代码搜索**，也没法替作者「去 GitHub 搜一个引擎」再自动编进 APK
 *   - 更没有内置某个具体仓库并谎称已接入
 *   - 真正落地的是：把作者在 GitHub 上找到的**开源翻译服务地址**或**raw 词库 TXT 地址**
 *     填进设置，App 用它自己的抓取器拉回来、自己解析、自己并入双向引擎
 *
 * 两种源（默认都不启用，用内置离线双向引擎）：
 *
 *   ① ENDPOINT：LibreTranslate 兼容的开源翻译服务（GitHub 上那批自托管机器翻译项目
 *      普遍用这个接口形状）。模板 `{q}`=整段原文、`{from}`=en/zh、
 *      `{to}`=zh/en、`{ctx}`=域名+路径+标题。App 自己发 GET、自己解 JSON
 *      里第一个字符串或纯文本，不引第三方 SDK。
 *
 *   ② LEXICON：GitHub raw 的 TXT 词库（`中文=English` 或 `English=中文` 每行一条）。
 *      App 自己 Net 取回 → Bilingual.importTxt 解析 → 覆盖内置表，重启后可从
 *      Prefs 里缓存的文本重新导入。
 *
 * 失败一律**回退内置**并标注，不白屏、不假装成功。查询词只发给作者填的那个地址，
 * 内置模式一个字节都不出手机。
 *
 * 纯 Java，可 JVM 单测（解析与模板部分不联网）。
 */
public final class OpenTranslate {
    private OpenTranslate() {}

    public static final int BUILTIN = 0, ENDPOINT = 1, LEXICON = 2;

    public static final String MODE_BUILTIN = "builtin";
    public static final String MODE_ENDPOINT = "endpoint";
    public static final String MODE_LEXICON = "lexicon";

    /** 模板占位符；用整段原文，不是逐词 */
    public static final String DEFAULT_ENDPOINT =
        "https://your-libretranslate.example/translate?q={q}&source={from}&target={to}";
    public static final String DEFAULT_LEXICON =
        "https://raw.githubusercontent.com/your-name/your-repo/main/terms.txt";

    private static volatile int sMode = BUILTIN;
    private static volatile String sEndpoint = "";
    private static volatile String sLexiconUrl = "";

    public static void configure(int mode, String endpoint, String lexiconUrl) {
        sMode = mode;
        sEndpoint = endpoint == null ? "" : endpoint.trim();
        sLexiconUrl = lexiconUrl == null ? "" : lexiconUrl.trim();
    }
    public static int mode() { return sMode; }
    public static String endpoint() { return sEndpoint; }
    public static String lexiconUrl() { return sLexiconUrl; }

    public static int modeOf(String k) {
        if (MODE_ENDPOINT.equals(k)) return ENDPOINT;
        if (MODE_LEXICON.equals(k)) return LEXICON;
        return BUILTIN;
    }
    public static String modeKey(int m) {
        return m == ENDPOINT ? MODE_ENDPOINT : m == LEXICON ? MODE_LEXICON : MODE_BUILTIN;
    }
    public static String modeName(int m) {
        return m == ENDPOINT ? "GitHub 开源翻译服务（自填端点）"
             : m == LEXICON ? "GitHub raw 开源词库（自填 TXT）"
             : "内置公共引擎池 + 离线双向（默认，引擎不可达自动回退）";
    }

    /** 是不是一个用户真的填过、看起来像 GitHub / http 的地址（不预填假仓库也能用自建域） */
    public static boolean looksConfigured(int mode, String endpoint, String lexiconUrl) {
        if (mode == ENDPOINT) {
            String u = endpoint == null ? "" : endpoint.trim();
            return u.startsWith("https://") && u.contains("{q}") && !u.contains("your-libretranslate.example");
        }
        if (mode == LEXICON) {
            String u = lexiconUrl == null ? "" : lexiconUrl.trim();
            return u.startsWith("https://") && !u.contains("your-name/your-repo");
        }
        return false;
    }
    public static boolean configured() { return looksConfigured(sMode, sEndpoint, sLexiconUrl); }

    /** 方向 → 开源服务常用的语言码 */
    public static String from(int dir) { return dir == Bilingual.ZH2EN ? "zh" : "en"; }
    public static String to(int dir)   { return dir == Bilingual.ZH2EN ? "en" : "zh"; }

    /** 把模板展开成 URL（单测可跑） */
    public static String buildUrl(String tpl, String text, int dir, Translator.Ctx ctx) throws Exception {
        if (tpl == null || tpl.trim().length() == 0) throw new Exception("未配置端点");
        return tpl.replace("{q}", URLEncoder.encode(text, "UTF-8"))
                  .replace("{from}", from(dir))
                  .replace("{to}", to(dir))
                  .replace("{ctx}", URLEncoder.encode(ctx == null ? "" : ctx.describe(), "UTF-8"));
    }

    /**
     * 走开源端点翻译整段原文。失败抛异常，调用方回退内置并标注。
     * 返回纯文本或 JSON 里第一个字符串（自己写扫描，不依赖 org.json）。
     */
    public static String viaEndpoint(String text, int dir, Translator.Ctx ctx) throws Exception {
        String url = buildUrl(sEndpoint, text, dir, ctx);
        String body = Util.decode(Net.fetch(url, 6500).data).trim();
        if (body.length() == 0) throw new Exception("端点返回空");
        String v = firstString(body);
        if (v.length() == 0) throw new Exception("端点没返回译文");
        return v;
    }

    /** 从纯文本 / JSON 里取第一个字符串值，自己扫描转义 */
    public static String firstString(String body) {
        String s = body.trim();
        if (!s.startsWith("{") && !s.startsWith("[")) return s.length() <= 8000 ? s : s.substring(0, 8000);
        int i = s.indexOf("\"translatedText\"");
        if (i < 0) i = s.indexOf("\"translation\"");
        if (i < 0) i = s.indexOf("\"text\"");
        if (i >= 0) {
            int q = s.indexOf(':', i);
            if (q >= 0) {
                int a = s.indexOf('"', q + 1);
                if (a >= 0) return unescape(s, a + 1);
            }
        }
        int a = s.indexOf('"');
        return a >= 0 ? unescape(s, a + 1) : "";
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

    /**
     * 从 GitHub raw 拉开源词库 TXT → 自己解析 → 并入双向表。
     * 返回条数；0 或异常表示没导入，调用方回退内置。
     */
    public static int loadLexicon() {
        String u = sLexiconUrl;
        if (!looksConfigured(LEXICON, "", u)) return 0;
        try {
            String txt = Net.getText(u);
            if (txt == null || txt.length() < 8) return 0;
            return Bilingual.importTxt(txt);
        } catch (Throwable e) { return 0; }
    }

    public static String note() {
        if (!configured()) return EngineHub.enabled()
                ? "内置公共引擎池 " + EngineHub.total() + " 个（后台探测中）· 离线 " + Ecdict.size() + " 词兜底"
                : "纯离线双向 · 零联网（端点 / 词库都没填，公共引擎已关）";
        return modeName(sMode) + (sMode == LEXICON ? " · 已导入词 " + Bilingual.userSize() + " 条" : "");
    }

    /** 面板说明：如实写怎么去 GitHub 找，不编造已接入的仓库 */
    public static String guide() {
        return "去 GitHub 找翻译引擎的两种可用方式：\n"
             + "① 开源机器翻译服务：搜 LibreTranslate / Argos Translate 这类自托管项目，"
             + "部署后把 /translate 端点填到下面（模板 {q} {from} {to} {ctx}）。"
             + "App 自己发请求、自己解 JSON，不引第三方 SDK。\n"
             + "② 开源词库：找 GitHub 上的中英对照 TXT，复制它的 raw 地址填到下面，"
             + "每行「中文=English」或「English=中文」，App 自己拉回来解析，覆盖内置表。\n"
             + "如实说：App 里没有 GitHub 代码搜索，不会替作者自动搜一个仓库编进 APK；"
             + "也不预填任何具体仓库名，避免死链。填了作者找到的地址才生效，"
             + "失败一律回退内置并在结果里标注。";
    }
}

