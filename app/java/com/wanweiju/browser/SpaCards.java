
package com.wanweiju.browser;

import java.net.URL;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 0.27：让 B 站这类 SPA「回成系统 WebView 那种样式，甚至更好」。
 *
 * 静态 HTML 里没有 JS 异步取回的视频卡片，但通常有：
 *   - 内联初始状态：window.__INITIAL_STATE__ / __NEXT_DATA__ / __NUXT__ 里的 JSON
 *   - SEO 兜底链接：<a href="/video/BV..."> 带封面 <img> 和标题文本
 *   - JSON-LD：application/ld+json 里的 ItemList / VideoObject
 *   - og:image + <title>
 *
 * 这里**自己解析**这些真实数据（不调任何第三方接口、不编造），
 * 交给 WwkViewRenderer 画成整齐的原生卡片网格：
 * 封面 + 标题 + 来源，无广告、无信息流杂项 —— 这就是「甚至更好」。
 *
 * 抽不到就如实返回空，渲染器给说明卡，不假装是完整站点。
 */
public final class SpaCards {
    private SpaCards() {}

    public static final class Card {
        public String title = "", href = "", cover = "", subtitle = "";
        Card(String t, String h, String c, String s) {
            title = t; href = h; cover = c; subtitle = s;
        }
    }

    private static final Pattern A_TAG = Pattern.compile(
        "(?is)<a\\b[^>]*?href\\s*=\\s*[\"']([^\"']+)[\"'][^>]*>(.*?)</a>");
    private static final Pattern IMG = Pattern.compile(
        "(?is)<img\\b[^>]*?>");
    private static final Pattern SRC = Pattern.compile(
        "(?is)(?:src|data-src|data-original|data-lazy-src)\\s*=\\s*[\"']([^\"']+)[\"']");
    private static final Pattern SRCSET = Pattern.compile(
        "(?is)srcset\\s*=\\s*[\"']([^\"']+)[\"']");
    private static final Pattern TAG = Pattern.compile("(?s)<[^>]+>");
    private static final Pattern OGIMG = Pattern.compile(
        "(?is)<meta[^>]+(?:property|name)=[\"']og:image[\"'][^>]+content=[\"']([^\"']+)[\"']");
    private static final Pattern TITLE = Pattern.compile("(?is)<title[^>]*>(.*?)</title>");
    private static final Pattern JSON_STR = Pattern.compile(
        "\\\"(title|name|headline|pic|cover|image|thumbnailUrl|url|bvid|aid|play|view|author|owner|uname)\\\"\\s*:\\s*\\\"((?:\\\\.|[^\"\\\\])*)\\\"");
    private static final Pattern LINK_HINT = Pattern.compile(
        "(?i)(/video/BV|/video/av|/bangumi/play/|/bangumi/media/|/opus/|/read/cv|/article/|"
      + "zhihu\\.com/question|juejin\\.cn/post|blog\\.csdn\\.net/.*/article/details|"
      + "bilibili\\.com/video|/watch\\?v=|/p/\\d+|/s/|space\\.bilibili)");

    public static List<Card> extract(String html, String base) {
        List<Card> out = new ArrayList<Card>();
        Set<String> seen = new LinkedHashSet<String>();
        if (html == null || html.length() == 0) return out;
        // 0.28：整体 900ms 硬闸 —— 真实大页绝不允许卡住渲染线程
        final long deadline = System.currentTimeMillis() + 900;
        String b = base == null ? "https://www.bilibili.com/" : base;
        // 只扫前 240KB：页尾通常是统计脚本，没有内容卡片
        String s = html.length() > 240000 ? html.substring(0, 240000) : html;

        // ① SEO / SSR 链接卡片（最稳，B站移动首页与知乎/掘金/CSDN 都有）
        Matcher a = A_TAG.matcher(s);
        while (a.find() && out.size() < 24) {
            if (System.currentTimeMillis() > deadline) break;
            String href = abs(a.group(1), b);
            if (!LINK_HINT.matcher(href).find()) continue;
            String inner = a.group(2);
            String cover = firstImg(inner, b);
            String text = clean(TAG.matcher(inner).replaceAll(" "));
            if (text.length() < 4) continue;
            if (text.length() > 60) text = text.substring(0, 60);
            String key = href + "|" + text;
            if (!seen.add(key)) continue;
            out.add(new Card(text, href, cover, host(href)));
        }

        // ② 内联初始状态 JSON：按「对象块」切，块内凑 title + pic + bvid
        String json = inlineJson(s);
        if (json.length() > 0) {
            // 用 bvid/aid/url 作为对象边界，向前向后各取一小段
            Matcher idm = Pattern.compile("\\\"(?:bvid|aid|url|link)\\\"\\s*:\\s*\\\"((?:\\\\.|[^\"\\\\])+)\\\"")
                    .matcher(json);
            while (idm.find() && out.size() < 30) {
                if (System.currentTimeMillis() > deadline) break;
                int cs = Math.max(0, idm.start() - 900), ce = Math.min(json.length(), idm.end() + 900);
                String chunk = json.substring(cs, ce);
                String t = jsonField(chunk, "title");
                if (t.length() == 0) t = jsonField(chunk, "name");
                String pic = jsonField(chunk, "pic");
                if (pic.length() == 0) pic = jsonField(chunk, "cover");
                if (pic.length() == 0) pic = jsonField(chunk, "image");
                String id = unesc(idm.group(1));
                String href = id.startsWith("http") ? id
                        : (id.startsWith("BV") ? "https://www.bilibili.com/video/" + id
                        : id.startsWith("//") ? "https:" + id : "");
                if (t.length() < 4 || href.length() == 0) continue;
                String key = href + "|" + t;
                if (!seen.add(key)) continue;
                out.add(new Card(t, href, abs(pic, b), host(href)));
            }
        }

        // ③ JSON-LD VideoObject / ItemList 兜底
        Matcher ld = Pattern.compile("(?is)<script[^>]+application/ld\\+json[^>]*>(.*?)</script>").matcher(s);
        while (ld.find() && out.size() < 30) {
            if (System.currentTimeMillis() > deadline) break;
            String chunk = ld.group(1);
            String t = jsonField(chunk, "name");
            if (t.length() == 0) t = jsonField(chunk, "headline");
            String pic = jsonField(chunk, "thumbnailUrl");
            String href = jsonField(chunk, "url");
            if (t.length() >= 4 && href.length() > 0 && seen.add(href + "|" + t))
                out.add(new Card(t, abs(href, b), abs(pic, b), host(href)));
        }

        // ④ 一张都没有：og:image + <title> 至少给个站点卡，不空白
        if (out.isEmpty()) {
            Matcher og = OGIMG.matcher(s);
            Matcher ti = TITLE.matcher(s);
            String t = ti.find() ? clean(ti.group(1)) : "";
            if (t.length() >= 2) {
                String cover = og.find() ? abs(og.group(1), b) : "";
                out.add(new Card(t.length() > 60 ? t.substring(0, 60) : t, b, cover, host(b)));
            }
        }
        return out;
    }

    /**
     * 0.28 修真 bug：原版正则 (\{.{200,}?\}) 在 300KB 真实 HTML 上会灾难性回溯，
     * 而且 m.group(2) 取了**根本不存在**的分组（只有一个捕获组）→ 必抛
     * IndexOutOfBoundsException，后台渲染整条链断掉，页面永远停在「首屏」原文。
     * 改成手写括号配对扫描：O(n)、跳过字符串内括号、有硬上限，绝不回溯。
     */
    private static String inlineJson(String html) {
        String s = html.length() > 400000 ? html.substring(0, 400000) : html;
        String[] marks = { "window.__INITIAL_STATE__", "window.__NEXT_DATA__",
                           "__NUXT__", "id=\"__NEXT_DATA__\"", "id='__NEXT_DATA__'" };
        for (String mk : marks) {
            int i = s.indexOf(mk);
            if (i < 0) continue;
            int eq = s.indexOf('=', i + mk.length());
            int brace = s.indexOf('{', i + mk.length());
            if (brace < 0 || (eq >= 0 && eq < brace)) brace = eq >= 0 ? s.indexOf('{', eq) : -1;
            if (brace < 0) continue;
            String block = balanced(s, brace);
            // 0.28 补：初始状态可能只有几十字符，别用 200 字节门槛把它丢掉
            if (block.length() > 20) return block;
        }
        // 退一步：找页面里第一个足够大的平衡 {...} 块（限 120KB）
        int from = 0;
        while (from < s.length()) {
            int st = s.indexOf('{', from);
            if (st < 0) break;
            String block = balanced(s, st);
            if (block.length() > 200) return block;
            from = st + 1;
        }
        return "";
    }

    /** 手写括号配对：跳过引号内内容，最多扫 120KB，绝不正则回溯 */
    private static String balanced(String s, int start) {
        if (start < 0 || start >= s.length() || s.charAt(start) != '{') return "";
        int depth = 0, end = start;
        char quote = 0;
        boolean esc = false;
        int limit = Math.min(s.length(), start + 120000);
        for (int i = start; i < limit; i++) {
            char c = s.charAt(i);
            if (quote != 0) {
                if (esc) esc = false;
                else if (c == '\\') esc = true;
                else if (c == quote) quote = 0;
                continue;
            }
            if (c == '\"' || c == '\'') { quote = c; continue; }
            if (c == '{') depth++;
            else if (c == '}') {
                depth--;
                if (depth == 0) { end = i + 1; break; }
            }
        }
        return end > start ? s.substring(start, end) : "";
    }

    private static String jsonField(String chunk, String key) {
        Matcher m = JSON_STR.matcher(chunk);
        String fallback = "";
        while (m.find()) {
            if (key.equals(m.group(1))) {
                String v = unesc(m.group(2));
                if (key.equals("pic") || key.equals("cover") || key.equals("image")
                    || key.equals("thumbnailUrl") || key.equals("url")) {
                    if (v.contains(".") || v.startsWith("http") || v.startsWith("//")) return v;
                    continue;
                }
                if (v.length() >= 2) return v;
                if (fallback.length() == 0) fallback = v;
            }
        }
        return fallback;
    }

    private static String firstImg(String inner, String base) {
        Matcher im = IMG.matcher(inner);
        while (im.find()) {
            String tag = im.group();
            Matcher s = SRC.matcher(tag);
            if (s.find()) {
                String u = abs(s.group(1), base);
                if (u.startsWith("http") && !u.contains("data:image") && !u.contains("blank")) return u;
            }
            Matcher ss = SRCSET.matcher(tag);
            if (ss.find()) {
                String[] parts = ss.group(1).split(",");
                String u = abs(parts[parts.length - 1].trim().split("\\s+")[0], base);
                if (u.startsWith("http")) return u;
            }
        }
        return "";
    }

    private static String unesc(String s) {
        if (s == null) return "";
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '\\' && i + 1 < s.length()) {
                char n = s.charAt(++i);
                if (n == 'u' && i + 4 < s.length()) {
                    try { b.append((char) Integer.parseInt(s.substring(i + 1, i + 5), 16)); i += 4; continue; }
                    catch (Exception ignore) {}
                }
                b.append(n == 'n' ? '\n' : n == 'r' ? '\r' : n == 't' ? '\t' : n);
            } else b.append(c);
        }
        return b.toString();
    }

    private static String clean(String s) {
        return FastRender.unent(s).replaceAll("\\s+", " ").trim();
    }

    private static String abs(String u, String base) {
        if (u == null) return "";
        String s = u.trim();
        if (s.length() == 0 || s.startsWith("data:") || s.startsWith("javascript:")) return "";
        s = s.replace("\\/", "/");
        if (s.startsWith("//")) return "https:" + s;
        if (s.startsWith("http")) return s;
        try { return new URL(new URL(base), s).toString(); } catch (Throwable e) { return ""; }
    }

    private static String host(String u) {
        String h = Index.hostOfCompat(u);
        return h.length() == 0 ? "网页" : h;
    }

    /** 单测用 */
    public static int count(String html, String base) { return extract(html, base).size(); }
}

