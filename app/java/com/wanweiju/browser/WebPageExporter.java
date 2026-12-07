
package com.wanweiju.browser;

import android.content.Context;
import android.os.Build;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * 0.66：把**当前正在看的整个网页**导出成 TXT / PDF / DOCX。
 *
 * 与 0.65 的「图书馆单本书导出」不是一回事：
 *   · 输入是当前 WebView 的 DOM（用户主动点「整页导出」时才取一次），
 *     不是图书内置文本，也不是服务器抓取；
 *   · 只在本机内存里转成三种格式，不落盘 HTML、不上传、不常驻扫描；
 *   · 纯 Java 解析，无第三方库，JVM 可逐条真跑（Test73）。
 *
 * 如实边界（写进每个导出文件的页脚）：
 *   · 导的是**当前 DOM 的可见文字 + 链接清单**，不是像素截图；
 *     canvas / 图片画面 / 跨域 iframe 内容 / blob 播放的视频都不在里面；
 *   · SPA 的 JS 占位页（例如 disk-vue 那句 without JavaScript enabled）
 *     导出来就是那句占位文字，不假装拿到了完整应用页面；
 *   · 已经翻译过的页面，导的是**当前显示的文字**，不是原始英文；
 *   · HTML 超过 1.8 MiB 会截断并写明（电话守卫那种内嵌 12.7 MB base64 的单文件
 *     会先被剥掉 script 块，不会把 base64 排进 PDF）；
 *   · PDF 走系统 PdfDocument（API 19+），低于 19 明确拒绝并提示降级，
 *     不静默给一个坏文件。
 */
public final class WebPageExporter {
    private WebPageExporter() {}

    public static final int MAX_HTML = 1800000;
    public static final int MAX_LINKS = 200;
    public static final String FOOT =
          "【导出说明】本文件由浏览器在本机从当前页面 DOM 生成，不是截图、不是服务器抓取。"
        + "内容为当前可见文字与链接清单；图片画面、canvas、跨域 iframe、blob 视频不在其中。"
        + "若页面是脚本占位页（如 disk-vue without JavaScript enabled），此处就是该占位文字，"
        + "不代表拿到了完整应用。已翻译的页面导出的是当前显示文字。";

    public static final class Page {
        public final String title, url, text;
        public final List<String> links;
        public final boolean truncated;
        public final int htmlChars;
        Page(String t, String u, String txt, List<String> l, boolean cut, int n) {
            title = t; url = u; text = txt; links = l; truncated = cut; htmlChars = n;
        }
        public int chars() { return text == null ? 0 : text.length(); }
    }

    /* ------------------------------------------------------- HTML → 可见文字 */

    private static final String[] SKIP = { "script", "style", "noscript", "template", "svg", "canvas" };
    private static final String[] BLOCK = { "p", "div", "br", "li", "tr", "h1", "h2", "h3", "h4",
            "h5", "h6", "section", "article", "header", "footer", "nav", "aside",
            "dt", "dd", "blockquote", "pre", "button", "summary", "table", "ul", "ol" };

    private static boolean startsTag(String s, int i, String name) {
        if (i + name.length() + 1 >= s.length()) return false;
        if (s.charAt(i) != '<') return false;
        int k = i + 1;
        if (s.charAt(k) == '/') k++;
        for (int j = 0; j < name.length(); j++) {
            char a = s.charAt(k + j), b = name.charAt(j);
            if (a != b && a != b - 32) return false;
        }
        char c = s.charAt(k + name.length());
        return c == '>' || c == ' ' || c == '\t' || c == '\r' || c == '\n' || c == '/';
    }

    /** 线性扫描：剥脚本/样式/注释、收集链接、按块级标签断行、解实体。 */
    public static Page fromHtml(String html, boolean truncated) {
        if (html == null) html = "";
        String s = html;
        StringBuilder out = new StringBuilder();
        Set<String> links = new LinkedHashSet<String>();
        int i = 0, n = s.length();
        while (i < n) {
            // 注释
            if (s.startsWith("<!--", i)) {
                int e = s.indexOf("-->", i + 4);
                i = e < 0 ? n : e + 3;
                continue;
            }
            if (s.charAt(i) != '<') { out.append(s.charAt(i)); i++; continue; }
            // 跳过整块 script / style / svg / ...
            boolean skipped = false;
            for (String tag : SKIP) {
                if (startsTag(s, i, tag) && s.charAt(i + 1) != '/') {
                    int e = closeOf(s, i, tag);
                    i = e < 0 ? n : e;
                    skipped = true;
                    break;
                }
            }
            if (skipped) continue;

            int e = s.indexOf('>', i);
            if (e < 0) { out.append(s.substring(i)); break; }
            String tagAll = s.substring(i, e + 1);
            String low = tagAll.toLowerCase(Locale.US);

            // 链接（只收 http/https，去重，上限）
            collectAttr(tagAll, "href", links);
            collectAttr(tagAll, "src", links);
            if (links.size() >= MAX_LINKS) { /* 继续解析正文，但不再收链接 */ }

            // 图片 / 媒体占位
            if (low.startsWith("<img")) {
                String alt = attr(tagAll, "alt");
                out.append("[图片").append(alt.length() == 0 ? "" : "：" + alt).append("] ");
            } else if (low.startsWith("<video")) out.append("[视频] ");
            else if (low.startsWith("<audio")) out.append("[音频] ");

            // 块级换行
            for (String b : BLOCK) {
                if (startsTag(s, i, b)) { out.append('\n'); break; }
            }
            i = e + 1;
        }
        String text = decodeEntities(out.toString());
        text = text.replace('\u00a0', ' ').replace('\r', '\n');
        // 压空格、压连续空行
        StringBuilder c = new StringBuilder();
        int blanks = 0;
        for (int k = 0; k < text.length(); k++) {
            char ch = text.charAt(k);
            if (ch == '\n') {
                blanks++;
                if (blanks <= 2) c.append('\n');
            } else if (ch == ' ' || ch == '\t') {
                if (c.length() > 0 && c.charAt(c.length() - 1) != ' '
                        && c.charAt(c.length() - 1) != '\n') c.append(' ');
            } else { blanks = 0; c.append(ch); }
        }
        text = c.toString().trim();
        // 0.82：截断提示不再塞进正文（用户要「TXT 不要显示那些」）。
        // 只留 truncated 标志，在预览 / DOCX / PDF 的结构化说明里如实写。
        List<String> ls = new ArrayList<String>(links);
        if (ls.size() > MAX_LINKS) ls = ls.subList(0, MAX_LINKS);
        return new Page("", "", text, ls, truncated, html.length());
    }

    private static int closeOf(String s, int from, String tag) {
        String end = "</" + tag;
        int i = from + 1;
        while (true) {
            int k = s.toLowerCase(Locale.US).indexOf(end, i);
            if (k < 0) return -1;
            int e = s.indexOf('>', k);
            if (e < 0) return -1;
            return e + 1;
        }
    }

    private static String attr(String tag, String key) {
        int k = tag.toLowerCase(Locale.US).indexOf(key + "=");
        if (k < 0) return "";
        int q = k + key.length() + 1;
        if (q >= tag.length()) return "";
        char c = tag.charAt(q);
        if (c != '"' && c != '\'') return "";
        int e = tag.indexOf(c, q + 1);
        return e < 0 ? "" : decodeEntities(tag.substring(q + 1, e));
    }

    private static void collectAttr(String tag, String key, Set<String> set) {
        if (set.size() >= MAX_LINKS) return;
        String v = attr(tag, key).trim();
        if (v.startsWith("http://") || v.startsWith("https://")) set.add(v);
    }

    private static String decodeEntities(String s) {
        if (s.indexOf('&') < 0) return s;
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < s.length(); i++) {
            if (s.charAt(i) != '&') { b.append(s.charAt(i)); continue; }
            int e = s.indexOf(';', i + 1);
            if (e < 0 || e - i > 10) { b.append('&'); continue; }
            String k = s.substring(i + 1, e);
            String v = null;
            if (k.equals("nbsp")) v = " ";
            else if (k.equals("amp")) v = "&";
            else if (k.equals("lt")) v = "<";
            else if (k.equals("gt")) v = ">";
            else if (k.equals("quot")) v = "\"";
            else if (k.equals("apos") || k.equals("#39")) v = "'";
            else if (k.equals("mdash")) v = "—";
            else if (k.equals("ndash")) v = "–";
            else if (k.equals("hellip")) v = "…";
            else if (k.equals("middot")) v = "·";
            else if (k.startsWith("#x") || k.startsWith("#X")) {
                try { v = String.valueOf((char) Integer.parseInt(k.substring(2), 16)); }
                catch (Throwable ignore) {}
            } else if (k.startsWith("#")) {
                try { v = String.valueOf((char) Integer.parseInt(k.substring(1))); }
                catch (Throwable ignore) {}
            }
            if (v == null) { b.append('&'); continue; }
            b.append(v); i = e;
        }
        return b.toString();
    }

    /* ------------------------------------------------------------- 拼整页文本 */

    public static String buildText(Page p, String url, String title) {
        String t = title == null || title.trim().length() == 0 ? "未命名网页" : title.trim();
        String u = url == null ? "" : url.trim();
        StringBuilder b = new StringBuilder();
        b.append("《").append(t).append("》· 整页导出\n");
        b.append("网页地址：").append(u).append('\n');
        b.append("导出时间：").append(new SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.CHINA)
                .format(new Date())).append("（Asia/Shanghai）\n");
        b.append("正文字符：").append(p.chars()).append(" · 页面链接 ").append(p.links.size()).append(" 条\n");
        b.append("────────────────────────\n\n");
        b.append(p.text).append("\n\n");
        if (!p.links.isEmpty()) {
            b.append("────────────────────────\n页面链接（").append(p.links.size()).append(" 条）\n");
            int i = 1;
            for (String l : p.links) b.append(i++).append(". ").append(l).append('\n');
            b.append('\n');
        }
        b.append("────────────────────────\n").append(FOOT).append('\n');
        if (p.truncated) b.append("注意：原始 HTML 已截断，此文件不是整页全部内容。\n");
        return b.toString();
    }

    /**
     * 0.82：TXT 专用 —— 只有当前页可见文字，一个字的包装都不加。
     * 不写《标题》、网页地址、导出时间、分隔线、页面链接清单、页脚、截断提示。
     * 脚本占位页就只有那句占位文字，不假装拿到了完整网盘页。
     */
    public static String plainText(Page p) {
        return p == null || p.text == null ? "" : p.text;
    }

    public static String preview(Page p, String url, String title, int fmt) {
        return "格式：" + BookExporter.FORMATS[fmt]
             + "\n标题：" + (title == null || title.length() == 0 ? "未命名网页" : title)
             + "\n地址：" + (url == null ? "" : url)
             + "\n正文：" + p.chars() + " 字 · 链接 " + p.links.size() + " 条"
             + (p.truncated ? " · ⚠ 原始 HTML 已截断" : "")
             + "\n保存：本机「下载 / Download」目录\n"
             + "说明：导的是当前页可见文字与链接，不是截图；"
             + "脚本占位页只会导出那句占位文字。";
    }

    /* ------------------------------------------------------------ 三格式落盘 */

    public static BookExporter.Result export(Context c, Page p, String url,
                                             String title, int fmt) {
        if (Build.VERSION.SDK_INT < 19 && fmt == BookExporter.FORMAT_PDF)
            return new BookExporter.Result(false, "",
                    "当前系统低于 Android 4.4（API 19），没有系统 PDF 渲染能力；请改导出 TXT 或 DOCX。");
        String safe = (title == null ? "整页导出" : title)
                .replaceAll("[\\\\/:*?\"<>|\\r\\n\\t]", "_").trim();
        if (safe.length() > 50) safe = safe.substring(0, 50);
        if (safe.length() == 0) safe = "整页导出";
        // 0.82：TXT 纯正文；DOCX / PDF 仍带标题、地址、链接清单等结构化信息。
        String body = fmt == BookExporter.FORMAT_TXT ? plainText(p) : buildText(p, url, title);
        return BookExporter.export(c, safe + "_整页", body, fmt);
    }

    /* --------------------------------------------- evaluateJavascript 回传解包 */

    /** WebView evaluateJavascript 把 JS 字符串包成 JSON 字符串，这里解一层 */
    public static String unquoteJson(String s) {
        if (s == null) return "";
        s = s.trim();
        if (s.equals("null") || s.length() == 0) return "";
        if (s.length() >= 2 && s.charAt(0) == '"' && s.charAt(s.length() - 1) == '"')
            s = s.substring(1, s.length() - 1);
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c != '\\' || i + 1 >= s.length()) { b.append(c); continue; }
            char d = s.charAt(++i);
            switch (d) {
                case 'n': b.append('\n'); break;
                case 'r': b.append('\r'); break;
                case 't': b.append('\t'); break;
                case 'b': b.append('\b'); break;
                case 'f': b.append('\f'); break;
                case '"': b.append('"'); break;
                case '\'': b.append('\''); break;
                case '\\': b.append('\\'); break;
                case '/': b.append('/'); break;
                case 'u':
                    if (i + 4 < s.length()) {
                        try { b.append((char) Integer.parseInt(s.substring(i + 1, i + 5), 16)); i += 4; }
                        catch (Throwable e) { b.append('u'); }
                    } else b.append('u');
                    break;
                default: b.append(d);
            }
        }
        return b.toString();
    }

    /** 注入脚本：返回 截位标记 / 标题 / 地址 / HTML，前面三行固定 */
    public static final String JS =
        "(function(){var M=" + MAX_HTML + ",h=(document.documentElement&&document.documentElement.outerHTML)||'',c=0;"
      + "if(h.length>M){h=h.substring(0,M);c=1;}"
      + "return c+'\\n'+(document.title||'')+'\\n'+(location.href||'')+'\\n'+h;})()";

    public static String[] splitCallback(String raw) {
        String s = unquoteJson(raw);
        String[] h = s.split("\\n", 4);
        if (h.length < 4) return new String[] { "0", "", "", s };
        return new String[] { h[0], h[1], h[2], h[3] };
    }
}

