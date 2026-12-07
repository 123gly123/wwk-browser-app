
package com.wanweiju.browser;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * 0.34：按版本需求调整（注释已中性化，不收录对话原文）
 *
 * Chrome 默认搜索引擎 = Google；Edge 默认 = Microsoft Bing。这里把它们做成
 * 两组**检索源**，在判定为「国外场景」时并进本轮搜索，跟国内 172 源一起并发，
 * 取回的 HTML 仍由 WebSearch 自己解析、自己去重、自己打分、每条标来源。
 * 不调用任何搜索 API、不接对方的排序、不把索引搬进手机。
 *
 * 「国外的时候」怎么判（AUTO 模式，任一命中即启用）：
 *   ① 系统语言不是中文（0.33 LocaleKit，语言随系统）
 *   ② 查询词主要是英文（GitHub / Windy / RTX 4090 这类）
 *   ③ 查询里出现国外站点或技术生态词
 *   ④ 当前打开的页面是国外站（0.33 Foreign.isForeign）
 *   ⑤ 后台探测到 Google 或 Bing 真的能连（能在国内连上，通常说明网络允许）
 *
 * 三态：AUTO（默认）/ ALWAYS（总是开）/ OFF（关，回到纯国内源）。
 * 绝不重演 0.19 的坑：国内纯中文查询一个国外源都不加，不占并发；
 * Google / Bing 连不上时那组失败即跳过，国内源照常出结果，并如实标注。
 *
 * 诚实边界：
 *   - 不是内嵌 Chrome / Edge 内核，也不是调它们的搜索 API；只是把这两家
 *     公开结果页当一份 HTML 抓回来自己解析，跟抓普通网页同一套代码
 *   - Google 在国内常被网络层挡住，不是 DNS / UA 能救的；不可达就退回国内源
 *   - 「系统语言非中文」只是意图信号，不等于人在国外，界面上写明
 *
 * 纯 Java，可 JVM 单测，不联网、不存查询词、不写用户源列表（动态追加）。
 */
public final class ForeignSearch {
    private ForeignSearch() {}

    public static final int AUTO = 0, ALWAYS = 1, OFF = 2;

    public static final String CHROME_NAME = "Chrome·Google";
    public static final String EDGE_NAME   = "Edge·Bing";

    /** Chrome 默认搜索引擎：Google 网页搜索，三页 */
    public static final String[] CHROME_SOURCES = {
        "https://www.google.com/search?q={q}&num=50",
        "https://www.google.com/search?q={q}&num=50&start=50",
        "https://www.google.com/search?q={q}&num=50&start=100"
    };

    /** Edge 默认搜索引擎：Bing 全球版（form=QBLH 是 Bing 搜索框真实参数，无害）。
     *  刻意不与 DEFAULT_SOURCES 里那条 www.bing.com 完全重合，避免去重后分不清组。 */
    public static final String[] EDGE_SOURCES = {
        "https://www.bing.com/search?q={q}&count=50&form=QBLH",
        "https://www.bing.com/search?q={q}&count=50&first=51&form=QBLH",
        "https://www.bing.com/search?q={q}&count=50&first=101&form=QBLH"
    };

    /** 探测用：每组取一条，SourceProbe 拿它判可达性 */
    public static final String[] HEADS = { CHROME_SOURCES[0], EDGE_SOURCES[0] };

    /** 全部模板（去重），不写进用户源列表，由 Federate 动态追加 */
    public static String[] sources() {
        Set<String> s = new LinkedHashSet<String>();
        s.addAll(Arrays.asList(CHROME_SOURCES));
        s.addAll(Arrays.asList(EDGE_SOURCES));
        return s.toArray(new String[s.size()]);
    }
    public static int groupCount() { return 2; }
    public static int templateCount() { return sources().length; }

    /** 这个模板属于哪一组：0=Chrome·Google 1=Edge·Bing -1=不属于 */
    public static int groupOf(String tpl) {
        if (tpl == null) return -1;
        String l = tpl.toLowerCase(Locale.US);
        if (l.contains("google.com/search")) return 0;
        if (l.contains("bing.com/search")) return 1;
        return -1;
    }
    public static String nameOf(int g) { return g == 0 ? CHROME_NAME : g == 1 ? EDGE_NAME : ""; }

    /**
     * 0.34：源模板 → 展示名。WebSearch（Item.source）与 Federate（本轮源列表）
     * 共用这一处，避免两处判断不一致。返回空串表示「不是这两组，交给调用方按域名取名」。
     */
    public static String displayName(String tpl) {
        String l = (tpl == null ? "" : tpl.toLowerCase(Locale.US));
        if (l.contains("google.com/search")) return CHROME_NAME;
        if (l.contains("cn.bing.com")) return "必应";
        if (l.contains("bing.com/search")) return EDGE_NAME;
        return "";
    }

    /** 当前打开的页（MainActivity.openUrl 里设），给 AUTO 判定用 */
    private static volatile String sCurrentUrl = "";
    public static void setCurrentUrl(String u) { sCurrentUrl = u == null ? "" : u; }
    public static String currentUrl() { return sCurrentUrl; }

    /** 触发「国外场景」的站点 / 技术生态词，保守列举，宁可少判也不误加源 */
    private static final String[] HINTS = {
        "github", "stackoverflow", "stackexchange", "mdn", "windy", "wikipedia",
        "chrome", "chromium", "edge", "google", "bing", "duckduckgo", "reddit",
        "quora", "medium", "dev.to", "arxiv", "ieee", "nasa", "youtube", "twitter",
        "figma", "notion", "spotify", "imdb", "pypi", "npmjs", "crates.io",
        "react", "vue", "python", "docker", "kubernetes", "rust", "golang", "tensorflow",
        "pytorch", "node.js", "typescript", "swift", "linux", "sdk", "api"
    };

    /** 纯英文 / 型号类查询：ASCII 字母占非空白 ≥ 0.6，且无汉字 */
    public static boolean englishQuery(String q) {
        if (q == null) return false;
        String s = q.trim();
        if (s.length() < 2) return false;
        int total = 0, latin = 0;
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (Character.isWhitespace(c)) continue;
            if (c >= 0x3400 && c <= 0x9fff) return false;   // 有汉字就不算纯英文
            if ((c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z')) { total++; latin++; }
            // 数字 / 点 / + / - 等型号与文件名符号跳过，不拉低占比：
            // 「RTX 4090」「node.js」「C++」都该判成英文技术查询
        }
        return total >= 2 && (double) latin / total >= 0.6;
    }

    public static boolean foreignHint(String q) {
        if (q == null) return false;
        String l = q.toLowerCase(Locale.US);
        for (String h : HINTS) if (l.contains(h)) return true;
        return false;
    }

    /**
     * 本轮要不要把 Chrome·Google / Edge·Bing 两组并进检索。
     * @param mode          AUTO / ALWAYS / OFF
     * @param systemZh      系统语言是否中文（0.33 LocaleKit.isZh()）
     * @param googleReach   后台探测 Google 可连
     * @param bingReach     后台探测 Bing 全球版可连
     */
    public static boolean shouldEnable(String q, String curUrl, int mode,
                                       boolean systemZh,
                                       boolean googleReach, boolean bingReach) {
        if (mode == OFF) return false;
        if (mode == ALWAYS) return true;
        // AUTO
        if (!systemZh) return true;                              // ① 系统非中文
        if (englishQuery(q)) return true;                        // ② 英文查询
        if (foreignHint(q)) return true;                         // ③ 国外站点 / 技术生态词
        String u = (curUrl == null || curUrl.length() == 0) ? sCurrentUrl : curUrl;
        if (u.length() > 0 && Foreign.isForeign(u)) return true; // ④ 当前页是国外站
        if (googleReach || bingReach) return true;               // ⑤ 探测到能连
        return false;
    }

    public static int modeOf(String k) {
        if ("always".equals(k)) return ALWAYS;
        if ("off".equals(k)) return OFF;
        return AUTO;
    }
    public static String modeKey(int m) {
        return m == ALWAYS ? "always" : m == OFF ? "off" : "auto";
    }
    public static String modeName(int m) {
        return m == ALWAYS ? "总是开" : m == OFF ? "关" : "自动（国外场景才用）";
    }

    /** 状态页如实说明：不编造「已连上」，不可达就写不可达 */
    public static String note(int mode, boolean systemZh,
                              boolean googleReach, boolean bingReach, String q) {
        boolean on = shouldEnable(q, currentUrl(), mode, systemZh, googleReach, bingReach);
        StringBuilder b = new StringBuilder();
        b.append("Chrome 默认引擎 = Google，Edge 默认引擎 = Microsoft Bing。\n");
        b.append("系统语言 ").append(LocaleKit.tag()).append("（").append(systemZh ? "中文" : "非中文")
         .append("）· 模式 ").append(modeName(mode)).append('\n');
        b.append("后台探测：Google ").append(googleReach ? "可连" : "不可连/未探测")
         .append(" · Bing ").append(bingReach ? "可连" : "不可连/未探测").append('\n');
        b.append("本轮").append(on ? "已启用两组" : "未启用（").append(reason(q, mode, systemZh, googleReach, bingReach))
         .append("）");
        return b.toString();
    }
    private static String reason(String q, int mode, boolean systemZh, boolean g, boolean b) {
        if (mode == OFF) return "设置里关了";
        if (mode == ALWAYS) return "总是开";
        if (!systemZh) return "系统非中文";
        if (englishQuery(q)) return "英文查询";
        if (foreignHint(q)) return "命中国外站点词";
        if (g || b) return "探测到可连";
        return "国内中文场景，且两家都不可达";
    }

    /** 单测用：两组模板都带 {q}、且不与默认表混为一谈 */
    public static boolean templatesValid() {
        for (String s : sources()) if (!s.contains("{q}") || !s.startsWith("https://")) return false;
        return CHROME_SOURCES.length == 3 && EDGE_SOURCES.length == 3;
    }
}

