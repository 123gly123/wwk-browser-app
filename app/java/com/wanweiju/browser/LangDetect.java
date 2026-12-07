
package com.wanweiju.browser;

import java.util.Locale;
import java.util.regex.Pattern;

/**
 * 0.32：右上角「检测到英文 → 弹翻译网页」的语言判定。
 *
 * 按版本需求调整（注释已中性化，不收录对话原文）
 * 这里只做「这一页要不要弹提示」，不翻译任何内容；翻译仍由 Translator 负责。
 *
 * 判定刻意保守，宁可不弹也不误弹：
 *   - 汉字占比 > 12% → 中文/中日混排页，不弹
 *   - 拉丁字母太少 / 占比太低 → 不弹
 *   - 英文功能词或 GitHub/技术 UI 词至少命中 2 个 → 才算英文页
 *   - SPA 的「请开启 JavaScript」占位文本一律不弹（小飞机网盘那种）
 *
 * 纯 Java，可 JVM 单测，不联网、不采集、不存任何页面文本。
 */
public final class LangDetect {
    private LangDetect() {}

    private static final String[] STOP = {
        "the", "and", "for", "with", "this", "that", "you", "are", "from", "not",
        "have", "has", "can", "will", "your", "their", "there", "here", "what",
        "when", "where", "how", "why", "which", "who", "into", "about", "over",
        "all", "any", "one", "use", "using", "used", "see", "also", "more",
        "please", "click", "open", "close", "search", "show", "view", "add",
        "create", "delete", "update", "sign", "log", "need", "must", "should"
    };

    /** GitHub / 技术站常见 UI 词：页面没几句散文时也能判出英文 */
    private static final String[] UI = {
        "repository", "commit", "branch", "issues", "pull", "request", "star",
        "fork", "clone", "readme", "license", "contributors", "settings",
        "notifications", "actions", "projects", "wiki", "security", "insights",
        "code", "files", "merge", "push", "release", "tag", "workflow",
        "documentation", "package", "install", "download", "upload", "sign in",
        "sign up", "log in", "search", "explore", "profile", "account"
    };

    /** SPA 占位 / 错误页：不是给人读的正文，别弹翻译 */
    private static final String[] PLACEHOLDER = {
        "doesn't work properly without javascript",
        "please enable javascript",
        "javascript is required",
        "you need to enable javascript",
        "loading", "just a moment", "checking your browser",
        "access denied", "403 forbidden", "404 not found"
    };

    private static final Pattern LATIN_WORD = Pattern.compile("[A-Za-z]{2,}");

    /** 页面正文本是不是英文（传 body.innerText 的前 1500 字即可） */
    public static boolean english(String sample) {
        if (sample == null) return false;
        String s = sample.trim();
        if (s.length() < 40) return false;
        String low = s.toLowerCase(Locale.US);
        for (String p : PLACEHOLDER) if (low.contains(p)) return false;
        // 去掉 URL / 代码块片段，避免拿代码里的英文单词当正文
        String clean = s.replaceAll("https?://\\S+", " ")
                        .replaceAll("[`{}|;<>=]{2,}", " ");
        int han = 0, latin = 0, total = 0;
        for (int i = 0; i < clean.length(); i++) {
            char c = clean.charAt(i);
            if (Character.isWhitespace(c)) continue;
            total++;
            if ((c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z')) latin++;
            else if (c >= 0x3400 && c <= 0x9fff) han++;
        }
        if (total < 40 || latin < 40) return false;
        if ((double) han / total > 0.12) return false;          // 中文页不弹
        if ((double) latin / total < 0.45) return false;        // 日文/俄文/符号页不弹

        java.util.regex.Matcher m = LATIN_WORD.matcher(clean.toLowerCase(Locale.US));
        java.util.HashSet<String> words = new java.util.HashSet<String>();
        while (m.find()) words.add(m.group());
        int hits = 0;
        for (String w : STOP) if (words.contains(w)) hits++;
        for (String w : STOP) if (low.contains(" " + w + " ")) hits++;
        int ui = 0;
        for (String w : UI) if (low.contains(w)) ui++;
        return hits >= 2 || ui >= 2 || (hits >= 1 && ui >= 1);
    }

    /**
     * 0.32 唯一注入系统 WebView 的脚本：**一次性、极轻、不改 DOM**。
     *
     * 0.28 定下「安全模式一个脚本都不注入」（防豆包「服务器繁忙」）。这一条是
     * 用户明确要的功能所需的最小例外，并且：
     *   - 只取 innerText 前 1500 字，不遍历 DOM、不 TreeWalker、不 Observer
     *   - 每个 URL 只报一次（SPA pushState 也只报一次），不常驻
     *   - 全程 try/catch，回调是 void，不阻塞页面
     *   - 设置里「自动提示翻译」关掉后，这个脚本也不会注入
     */
    public static String probeJs() {
        return "(function(){try{"
          + "var k=location.href;if(window.__wwjLangAt===k)return;window.__wwjLangAt=k;"
          + "var t=(document.body&&document.body.innerText||'').slice(0,1500);"
          + "try{WWJTranslate.probe(t,location.host||'',document.title||'',k);}catch(e){}"
          + "}catch(e){}})();";
    }

    /** 单测用：探测脚本不含常驻观察 / 不改节点 */
    public static boolean lightweight() {
        String s = probeJs();
        return s.contains("slice(0,1500)") && !s.contains("MutationObserver")
                && !s.contains("TreeWalker") && !s.contains("nodeValue")
                && !s.contains("setInterval");
    }
}

