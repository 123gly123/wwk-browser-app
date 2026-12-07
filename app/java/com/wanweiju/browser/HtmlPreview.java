
package com.wanweiju.browser;


/**
 * 0.55：HTML 预览卡死防护。
 *
 * 真根因（0.54 及以前）：打开本地 HTML 文件时，UI 线程同步做一串重活 ——
 *   Util.all(400000) 读 400 KB → UTF-8 解码 → WwkViewRenderer.plan() 把整份
 *   tokenize / buildDom / CSS / JS 子集 / SpaCards 多轮正则 → inflate 最多 1400 个 View；
 * 兜底路径 htmlText() 又跑 FastRender.stripHeavy 的 5 条 <code>.*?</code> 正则
 * 加 replaceAll("&lt;[^&gt;]+&gt;") 再全扫一遍，最后把几十万字符塞进单个 TextView。
 * 官网内嵌版这类 10~18 MB 单文件，前 400 KB 全是内嵌 base64 与源码明文，
 * 于是点一下就 ANR。
 *
 * 这里不引第三方库、不改渲染引擎，只做三件「少干活」的事：
 *   ① 按文件大小 / 内容长度分级，大文件默认走轻量文本，不跑真 UI 渲染；
 *   ② preStrip / lightText 用一次线性扫描，完全不用会回溯的正则；
 *   ③ 喂给内核与 TextView 的字符串都有硬上限，超出明确标注截断。
 *
 * 纯 Java，JVM 可直接单测；Activity 侧负责把调用放到后台线程。
 */
public final class HtmlPreview {
    private HtmlPreview() {}

    /** 从文件里最多读这么多字节；大文件只读开头，绝不整份进内存 */
    public static final int READ_LIMIT = 160000;
    /** 喂给 WWK 渲染内核的硬上限 */
    public static final int WWK_LIMIT = 120000;
    /** 塞进单个 TextView 的硬上限（setTextIsSelectable 对超大文本极贵） */
    public static final int TEXT_LIMIT = 30000;
    /** 超过这个大小的文件默认不跑真 UI 渲染 */
    public static final long LARGE_FILE = 512L * 1024;

    public static final int MODE_WWK = 0;   // 小文件：仍可试真 UI 渲染
    public static final int MODE_TEXT = 1;  // 大文件 / 超限：稳定文本预览

    /** 分级：真 UI 只在文件与内容都不大时启用 */
    public static int decide(long fileSize, int rawLen) {
        if (fileSize > LARGE_FILE || rawLen > WWK_LIMIT) return MODE_TEXT;
        return MODE_WWK;
    }

    /** 是否该提醒「这是大文件，只读了开头」 */
    public static boolean truncated(long fileSize, int rawLen) {
        return fileSize > READ_LIMIT || rawLen >= READ_LIMIT;
    }

    /**
     * 线性减负：去掉 script / canvas / svg / 注释 / 超长 base64，
     * 保留 &lt;style&gt;（内核 CSS 级联要用）与可见文本。
     * 一次扫描，不上任何 <code>.*?</code> 正则，所以 400 KB base64 不会回溯卡死。
     */
    public static String preStrip(String html) {
        if (html == null || html.length() == 0) return "";
        String s = html;
        StringBuilder out = new StringBuilder(Math.min(s.length(), WWK_LIMIT + 1024));
        int i = 0, n = s.length();
        while (i < n) {
            // 注释
            if (starts(s, i, "<!--")) {
                int e = s.indexOf("-->", i + 4);
                i = e < 0 ? n : e + 3;
                out.append(' ');
                continue;
            }
            // script / canvas / svg 整块跳过（大小写不敏感）
            int skip = blockEnd(s, i, "script");
            if (skip < 0) skip = blockEnd(s, i, "canvas");
            if (skip < 0) skip = blockEnd(s, i, "svg");
            if (skip > i) { out.append(' '); i = skip; continue; }
            // 超长 base64 / 十六进制数据串：连续 200+ 个数据字符直接抹掉
            char c = s.charAt(i);
            if (isDataChar(c)) {
                int j = i + 1;
                while (j < n && isDataChar(s.charAt(j))) j++;
                if (j - i >= 200) { out.append(' '); i = j; continue; }
            }
            out.append(c);
            i++;
            if (out.length() > WWK_LIMIT) break;   // 硬上限，绝不无限增长
        }
        return out.toString();
    }

    private static int blockEnd(String s, int i, String tag) {
        if (s.charAt(i) != '<') return -1;
        int j = i + 1;
        if (j >= s.length() || s.charAt(j) == '/') return -1;
        int k = j;
        while (k < s.length() && isNameChar(s.charAt(k))) k++;
        if (k == j || !s.substring(j, k).equalsIgnoreCase(tag)) return -1;
        // 越过开标签属性，找 '>'
        int gt = s.indexOf('>', k);
        if (gt < 0) return s.length();
        String close = "</" + tag;
        int e = indexOfIgnoreCase(s, close, gt + 1);
        return e < 0 ? s.length() : e + close.length() + 1;
    }

    private static boolean starts(String s, int i, String w) {
        return i + w.length() <= s.length() && s.regionMatches(true, i, w, 0, w.length());
    }
    /** 线性大小写不敏感查找：不复制整份字符串（toLowerCase 全串会变 O(n²)） */
    private static int indexOfIgnoreCase(String s, String w, int from) {
        int start = Math.max(0, from), n = s.length() - w.length();
        for (int k = start; k <= n; k++) {
            if (s.regionMatches(true, k, w, 0, w.length())) return k;
        }
        return -1;
    }
    private static boolean isNameChar(char c) {
        return (c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z') || (c >= '0' && c <= '9');
    }
    private static boolean isDataChar(char c) {
        return (c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z')
            || (c >= '0' && c <= '9') || c == '+' || c == '/' || c == '=';
    }

    /**
     * 稳定文本预览：线性去标签 + 去实体 + 折叠空白 + 截断。
     * 不用 replaceAll("&lt;[^&gt;]+&gt;")，也不跑 stripHeavy 的 5 条正则。
     */
    public static String lightText(String html, int max) {
        if (html == null || html.length() == 0) return "";
        String s = preStrip(html);
        StringBuilder b = new StringBuilder(Math.min(s.length(), max + 256));
        boolean inTag = false, space = true;
        for (int i = 0; i < s.length() && b.length() < max; i++) {
            char c = s.charAt(i);
            if (c == '<') { inTag = true; continue; }
            if (c == '>') { inTag = false; if (!space) { b.append(' '); space = true; } continue; }
            if (inTag) continue;
            if (c == '&') {
                int semi = s.indexOf(';', i + 1);
                if (semi > i && semi - i <= 8) {
                    String ent = s.substring(i, semi + 1);
                    String dec = entity(ent);
                    if (dec != null) {
                        b.append(dec); i = semi; space = false; continue;
                    }
                }
            }
            if (Character.isWhitespace(c)) {
                if (!space) { b.append(' '); space = true; }
            } else { b.append(c); space = false; }
        }
        String r = b.toString().trim();
        if (s.length() > max || r.length() >= max)
            r += "\n\n—— 文本预览已截断到 " + max + " 字符；完整内容请点「源码」或「系统打开」。";
        return r;
    }

    private static String entity(String e) {
        if (e.equals("&nbsp;")) return " ";
        if (e.equals("&amp;")) return "&";
        if (e.equals("&lt;")) return "<";
        if (e.equals("&gt;")) return ">";
        if (e.equals("&quot;")) return "\"";
        if (e.equals("&#39;") || e.equals("&apos;")) return "'";
        if (e.startsWith("&#") && e.length() > 3) {
            try {
                boolean hex = e.charAt(2) == 'x' || e.charAt(2) == 'X';
                int v = Integer.parseInt(e.substring(hex ? 3 : 2, e.length() - 1), hex ? 16 : 10);
                if (v > 0 && v < 0x10FFFF) return String.valueOf((char) v);
            } catch (Throwable ignore) {}
        }
        return null;
    }

    /** 任何要塞进 TextView 的字符串都过一遍，硬上限 + 明确标注 */
    public static String cap(String s, int max) {
        if (s == null) return "";
        if (s.length() <= max) return s;
        return s.substring(0, max)
             + "\n\n—— 内容已截断到 " + max + " 字符（原文 " + s.length()
             + " 字符）。完整内容请点「源码」「HEX」或「系统打开」。";
    }

    public static String note(long fileSize, int rawLen, int mode, boolean forceWwk) {
        StringBuilder b = new StringBuilder();
        b.append("【大文件预览保护 · 0.55 / 0.60】\n");
        b.append("文件 ").append(Util.size(fileSize)).append("（").append(fileSize)
         .append(" B），本次最多读 ").append(Math.min(rawLen, READ_LIMIT))
         .append(" 字符；解析在后台线程，主线程不再等渲染。\n");
        if (truncated(fileSize, rawLen)) {
            b.append("超过 ").append(READ_LIMIT / 1024).append(" KiB 就只读开头，"
                 + "这是刻意设置的上限，不是「打不开」：内建预览不把整份大文件塞进内存。\n");
            b.append("要看完整内容：文本用「源码 / HEX」，二进制用「HEX / 容器条目 / 系统打开」；"
                 + "视频音频图片走各自的预览或系统播放器。\n");
        }
        if (fileSize >= 8L * 1024 * 1024)
            b.append("这份文件超过 8 MiB：内建查看器只做轻量预览，"
                 + "完整请交给「系统打开」或专业应用，App 不会假装能渲染整份。\n");
        if (mode == MODE_TEXT && !forceWwk)
            b.append("大文件默认走稳定文本预览，不跑真 UI 渲染（那正是之前卡住的地方）。\n");
        return b.toString().trim();
    }
}

