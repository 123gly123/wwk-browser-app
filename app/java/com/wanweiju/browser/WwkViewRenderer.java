
package com.wanweiju.browser;

import android.app.Activity;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.text.SpannableStringBuilder;
import android.text.method.LinkMovementMethod;
import android.text.style.ClickableSpan;
import android.view.Gravity;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.net.URL;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 0.26：按版本需求调整（注释已中性化，不收录对话原文）
 * WWK 从「等宽字符帧」升级成**自研的原生 View 渲染器**。
 *
 * 仍然是自研、不碰 android.webkit.WebView：
 *   HTML  → 复用 WWK 词法 / DOM 构建（WwkBrowserKernel.tokenize / buildDom）
 *   JS    → 复用自研子集引擎 WwkScript.Env，脚本改过的 DOM 会体现在最终 UI
 *   CSS   → 自写规则解析 + 选择器匹配 + 内联样式覆盖，算出颜色/字号/间距/显隐
 *   渲染  → 递归生成 Android 原生 View 树（TextView / ImageView / LinearLayout）
 *
 * 输出的是真 UI：有颜色、字号、内边距、圆角、背景、图片、可点链接、自动折行，
 * 不再是截图里那种 `[ 首页 ][ 番剧 ]` 加 `+---+` 的等宽字符画。
 *
 * 分两步是为了不卡：后台只构建纯 Java 的 Plan（VNode 树），主线程才 inflate 成 View；
 * 图片在独立小线程池异步解码，不阻塞首屏。
 *
 * 诚实边界：这是 HTML/CSS **子集**，不是 Chromium。不支持 flex/grid/Canvas/WebGL/
 * 动画/完整 ES；B站这类 SPA 的视频卡片由 JS 异步取，静态解析拿不到，
 * 因此会给出原生说明卡与外部浏览器出口，不假装是完整站点。
 */
public final class WwkViewRenderer {
    private WwkViewRenderer() {}

    /* ==================== 后台产物：纯 Java 的 VNode 树 ==================== */

    public static final class Link {
        public int start, end;
        public String href;
        Link(int s, int e, String h) { start = s; end = e; href = h; }
    }

    public static final class VNode {
        public String tag = "div";
        public String text = "";
        public Map<String, String> st = new LinkedHashMap<String, String>();
        public List<VNode> kids = new ArrayList<VNode>();
        public List<Link> links = new ArrayList<Link>();
        public String img = "", href = "";
        public boolean block = true;
        public boolean notice = false;      // 说明卡（SPA / 画布站 / 失败兜底）
        /* 0.27：像 WebView 那样的布局 —— 横排 / 网格 / 卡片流 */
        public boolean row = false;
        public int columns = 0;             // >0 时按列排网格
        public int gap = 0;
        public int maxLines = 0;
        public String gradient = "", shadow = "";
        public float alpha = 1f;
        public List<SpaCards.Card> cards = null;
    }

    public static final class Plan {
        public VNode root = new VNode();
        public String url = "", title = "";
        public int nodes = 0, scripts = 0, domWrites = 0;
        public boolean spa = false;
        public boolean scriptSkipped = false;
        public int cards = 0;
        public String debugFrame = "";      // 仅用户切「源码帧」时才生成，不再默认算
    }

    public interface OnLink { void open(String url); }

    /* ==================== CSS 子集 ==================== */

    private static final class Rule {
        String sel; int spec; Map<String, String> d = new LinkedHashMap<String, String>();
    }
    private static final Pattern DECL = Pattern.compile("([a-z\\-]+)\\s*:\\s*([^;]+)");

    private static List<Rule> parseCss(String css) {
        List<Rule> out = new ArrayList<Rule>();
        if (css == null) return out;
        String s = css.replaceAll("(?s)/\\*.*?\\*/", " ");
        int pos = 0;
        while (pos < s.length() && out.size() < 900) {
            int rb = s.indexOf('}', pos); if (rb < 0) rb = s.length();
            String part = s.substring(pos, rb); pos = rb + 1;
            int br = part.indexOf('{'); if (br < 0) continue;
            String sels = part.substring(0, br).trim(), body = part.substring(br + 1).trim();
            for (String selRaw : sels.split(",")) {
                String sel = selRaw.trim();
                if (sel.length() == 0 || sel.startsWith("@")) continue;
                Rule r = new Rule(); r.sel = sel.toLowerCase(Locale.US);
                // 只取选择器最后一段（后代/子代简化），够覆盖 tag/.class/#id 绝大多数场景
                int sp = r.sel.lastIndexOf(' ');
                if (sp >= 0) r.sel = r.sel.substring(sp + 1).trim();
                r.spec = specificity(r.sel);
                Matcher m = DECL.matcher(body);
                while (m.find()) r.d.put(m.group(1).trim().toLowerCase(Locale.US),
                                        m.group(2).trim().toLowerCase(Locale.US));
                out.add(r);
            }
        }
        return out;
    }

    private static int specificity(String sel) {
        int n = 0;
        if (sel.indexOf('#') >= 0) n += 100;
        int dots = 0; for (int i = 0; i < sel.length(); i++) if (sel.charAt(i) == '.') dots++;
        n += dots * 10;
        if (sel.length() > 0 && !sel.startsWith(".") && !sel.startsWith("#") && !sel.equals("*")) n += 1;
        return n;
    }

    private static boolean matches(String sel, WwkBrowserKernel.Node n) {
        if (sel.equals("*")) return true;
        String s = sel;
        String tag = null, id = null; List<String> cls = new ArrayList<String>();
        // 拆 tag / .class / #id
        StringBuilder tb = new StringBuilder();
        int i = 0;
        while (i < s.length()) {
            char c = s.charAt(i);
            if (c == '.') { int j = i + 1; while (j < s.length() && isSelChar(s.charAt(j))) j++; cls.add(s.substring(i + 1, j)); i = j; }
            else if (c == '#') { int j = i + 1; while (j < s.length() && isSelChar(s.charAt(j))) j++; id = s.substring(i + 1, j); i = j; }
            else if (c == '[' || c == ':' || c == '>' || c == '+') break;   // 属性/伪类暂不支持，跳过该规则
            else { tb.append(c); i++; }
        }
        tag = tb.toString().trim();
        if (tag.length() > 0 && !tag.equals(n.tag)) return false;
        if (id != null && !id.equals(n.id())) return false;
        for (String c : cls) if (!n.hasClass(c)) return false;
        return true;
    }
    private static boolean isSelChar(char c) {
        return Character.isLetterOrDigit(c) || c == '-' || c == '_' || c == ':';
    }

    private static Map<String, String> computed(WwkBrowserKernel.Node n, List<Rule> rules) {
        Map<String, String> out = new LinkedHashMap<String, String>();
        // 按特异性升序，后者覆盖前者
        List<Rule> hit = new ArrayList<Rule>();
        for (Rule r : rules) if (matches(r.sel, n)) hit.add(r);
        java.util.Collections.sort(hit, new java.util.Comparator<Rule>() {
            public int compare(Rule a, Rule b) { return a.spec - b.spec; }
        });
        for (Rule r : hit) out.putAll(r.d);
        // 内联 style 最高优先
        String inline = n.attr("style");
        if (inline.length() > 0) {
            Matcher m = DECL.matcher(inline);
            while (m.find()) out.put(m.group(1).trim().toLowerCase(Locale.US),
                                     m.group(2).trim().toLowerCase(Locale.US));
        }
        return out;
    }

    private static boolean hidden(Map<String, String> st) {
        String d = st.get("display"), v = st.get("visibility");
        return "none".equals(d) || "hidden".equals(v) || "collapse".equals(v);
    }

    /* ==================== Plan 构建（后台线程） ==================== */

    private static final Set<String> SKIP = new LinkedHashSet<String>(java.util.Arrays.asList(
        "script", "style", "meta", "link", "title", "head", "noscript", "iframe",
        "canvas", "svg", "template", "object", "embed", "map", "base"));
    private static final Set<String> INLINE = new LinkedHashSet<String>(java.util.Arrays.asList(
        "span", "a", "b", "strong", "i", "em", "u", "small", "big", "code", "label",
        "abbr", "cite", "time", "mark", "sub", "sup", "font", "s", "del", "ins", "q"));
    private static final Set<String> RAWTEXT = new LinkedHashSet<String>(java.util.Arrays.asList(
        "h1", "h2", "h3", "h4", "h5", "h6", "p", "li", "dt", "dd", "figcaption",
        "blockquote", "pre", "button", "caption", "th", "td", "legend", "summary"));

    /**
     * 把 HTML/CSS/JS 变成 VNode 树。JS 用自研子集引擎跑，脚本对 DOM 的改写在这里生效。
     */
    public static Plan plan(String html, Map<String, byte[]> cssRes, String baseUrl) {
        Plan p = new Plan();
        p.url = baseUrl == null ? "" : baseUrl;
        String src = html == null ? "" : html;
        WwkBrowserKernel.Node dom = WwkBrowserKernel.buildDom(WwkBrowserKernel.tokenize(src));

        // ① 自研 JS 子集：先执行，再基于最终 DOM 渲染
        StringBuilder scripts = new StringBuilder();
        List<WwkBrowserKernel.Node> sn = new ArrayList<WwkBrowserKernel.Node>();
        WwkBrowserKernel.collectTag(dom, "script", sn);
        final int MAX_SCRIPT = 24000;   // 0.26：B站这类 SPA 脚本几十万字节，子集引擎全扫会卡
        for (WwkBrowserKernel.Node n : sn) {
            String one = WwkBrowserKernel.inlineText(n);
            if (scripts.length() + one.length() > MAX_SCRIPT) {
                p.scriptSkipped = true;
                int left = MAX_SCRIPT - scripts.length();
                if (left > 0) scripts.append(one, 0, Math.min(left, one.length()));
                break;
            }
            scripts.append(one).append('\n');
        }
        if (scripts.length() > 0) {
            try {
                WwkScript.Result r = new WwkScript.Env(dom, p.url, 80).run(scripts.toString());
                p.scripts = r.statements; p.domWrites = r.domWrites;
                WwkBrowserKernel.clearInline(dom);
            } catch (Throwable ignore) {}
        }

        // ② CSS：<style> + App 层抓回的外链样式表
        StringBuilder css = new StringBuilder();
        List<WwkBrowserKernel.Node> stn = new ArrayList<WwkBrowserKernel.Node>();
        WwkBrowserKernel.collectTag(dom, "style", stn);
        for (WwkBrowserKernel.Node n : stn) css.append(WwkBrowserKernel.inlineText(n)).append('\n');
        if (cssRes != null) for (byte[] b : cssRes.values())
            if (b != null && b.length < 300000) css.append(new String(b, java.nio.charset.Charset.forName("UTF-8"))).append('\n');
        List<Rule> rules = parseCss(css.toString());

        // ③ 标题
        List<WwkBrowserKernel.Node> tn = new ArrayList<WwkBrowserKernel.Node>();
        WwkBrowserKernel.collectTag(dom, "title", tn);
        if (!tn.isEmpty()) p.title = FastRender.unent(WwkBrowserKernel.inlineText(tn.get(0)));

        // ④ SPA 判定：脚本多、可见静态文本少 → 内容是 JS 异步取的
        String visible = FastRender.unent(FastRender.stripHeavy(src).replaceAll("(?s)<[^>]+>", " "));
        p.spa = sn.size() >= 3 && visible.length() < 600;

        p.root = new VNode();
        p.root.tag = "body";
        p.root.st.put("background", "#ffffff");
        // 0.27：从内联初始状态 / SEO 链接 / JSON-LD 抽真实内容，画成整齐卡片网格。
        // 这是「回成系统 WebView 那种样式，甚至更好」：有封面、标题、来源，且无广告位。
        List<SpaCards.Card> cards = SpaCards.extract(src, p.url);
        if (p.spa) p.root.kids.add(noticeCard(p.url,
            "这一页的主要内容由站点 JavaScript 异步加载。\n"
          + "自研内核已把服务端返回的 HTML/CSS 渲染成正常界面，并从页面数据里"
          + (cards.isEmpty() ? "尝试抽取内容卡片" : "抽出 " + cards.size() + " 张内容卡片")
          + "（见下方卡片流，无广告）。\n"
          + "要看完整交互站点，点「外部浏览器打开当前页」。"));
        if (!cards.isEmpty()) {
            VNode grid = new VNode();
            grid.tag = "cards"; grid.block = true; grid.columns = 2; grid.gap = 8;
            grid.cards = cards;
            p.root.kids.add(grid);
            p.cards = cards.size();
        }
        build(dom, rules, p.root, p, baseUrl, 0);
        return p;
    }

    /** 说明卡：原生 TextView + 可点链接，不是 TXT 边框 */
    public static VNode noticeCard(String url, String msg) {
        VNode v = new VNode();
        v.tag = "notice"; v.notice = true; v.block = true;
        v.text = msg;
        v.st.put("background", "#eef4ff");
        v.st.put("color", "#1f3a68");
        v.st.put("font-size", "13");
        v.st.put("padding", "12");
        v.st.put("radius", "10");
        return v;
    }

    /** 0.27：CSS 装饰属性统一应用（inline 元素和块容器都要有，否则 .card 的渐变/阴影会丢） */
    private static void decor(VNode v, Map<String, String> st) {
        if (v == null || st == null) return;
        String bg = st.get("background") == null ? "" : st.get("background");
        if (bg.contains("gradient")) v.gradient = bg;
        v.shadow = st.get("box-shadow") == null ? "" : st.get("box-shadow");
        if (st.containsKey("opacity")) try { v.alpha = Float.parseFloat(st.get("opacity")); }
        catch (Throwable ignore) {}
        if (st.containsKey("-webkit-line-clamp")) try { v.maxLines = Integer.parseInt(st.get("-webkit-line-clamp")); }
        catch (Throwable ignore) {}
    }

    private static void build(WwkBrowserKernel.Node n, List<Rule> rules, VNode parent,
                              Plan p, String base, int depth) {
        if (depth > 28 || p.nodes > 1400) return;
        if (n.tag.equals("#text")) {
            String t = n.text == null ? "" : n.text;
            if (t.trim().length() == 0) return;
            VNode v = new VNode(); v.tag = "span"; v.block = false;
            v.text = FastRender.unent(t);
            parent.kids.add(v); p.nodes++;
            return;
        }
        if (SKIP.contains(n.tag)) return;
        Map<String, String> st = computed(n, rules);
        if (hidden(st)) return;
        p.nodes++;

        // 图片：自研异步加载，失败只留占位底色
        if ("img".equals(n.tag) || "input".equals(n.tag) && "image".equals(n.attr("type"))) {
            String u = abs(n.attr("src"), base);
            if (u.length() == 0) u = abs(n.attr("data-src"), base);
            if (u.startsWith("http")) {
                VNode v = new VNode(); v.tag = "img"; v.img = u; v.st = st; v.block = false;
                parent.kids.add(v);
            }
            return;
        }
        // 视频 / 音频：给一个可点的原生条目（可保存媒体）
        if ("video".equals(n.tag) || "audio".equals(n.tag)) {
            String u = abs(n.attr("src"), base);
            VNode v = new VNode(); v.tag = "media"; v.block = true;
            v.text = ("video".equals(n.tag) ? "▶ 视频" : "♫ 音频") + "  " + (u.length() > 0 ? u : n.tag);
            if (u.startsWith("http")) v.href = u;
            v.st.put("background", "#f2f4f8"); v.st.put("color", "#2b5bd7");
            v.st.put("padding", "10"); v.st.put("radius", "8");
            parent.kids.add(v); return;
        }

        String href = "";
        if ("a".equals(n.tag)) href = abs(n.attr("href"), base);

        boolean inline = INLINE.contains(n.tag);
        // inline 连续段合并成一个可折行的 Spannable 文本（链接用 ClickableSpan）
        if (inline || RAWTEXT.contains(n.tag)) {
            StringBuilder sb = new StringBuilder();
            List<Link> links = new ArrayList<Link>();
            collectInline(n, sb, links, base, st, rules, p, depth);
            String s = sb.toString().trim();
            if (s.length() > 0) {
                VNode v = new VNode(); v.tag = n.tag; v.block = !inline;
                v.text = s; v.links = links; v.st = st;
                decor(v, st);
                if (n.tag.startsWith("h")) {
                    int lv = Character.isDigit(n.tag.charAt(1)) ? n.tag.charAt(1) - '0' : 3;
                    v.st.put("font-size", String.valueOf(24 - lv * 2));
                    v.st.put("bold", "1");
                }
                if ("p".equals(n.tag) || "li".equals(n.tag) || "blockquote".equals(n.tag))
                    v.st.put("margin-bottom", "6");
                parent.kids.add(v);
            }
            return;
        }

        // 块级容器：0.27 支持 flex 横排 / grid 多列 / 间距 / 渐变 / 阴影 / 行数
        VNode v = new VNode(); v.tag = n.tag; v.st = st; v.block = true;
        String disp = st.get("display") == null ? "" : st.get("display");
        if (disp.contains("flex")) {
            String dir = st.get("flex-direction") == null ? "" : st.get("flex-direction");
            v.row = !dir.contains("column");
            if (st.containsKey("flex-wrap") && st.get("flex-wrap").contains("wrap")) v.columns = 3;
        } else if (disp.contains("grid") || disp.contains("inline-grid")) {
            v.columns = 2;
            String gtc = st.get("grid-template-columns");
            if (gtc != null) {
                Matcher gm = Pattern.compile("(?i)repeat\\s*\\(\\s*(\\d+)").matcher(gtc);
                if (gm.find()) try { v.columns = Math.max(1, Math.min(4, Integer.parseInt(gm.group(1)))); }
                catch (Throwable ignore) {}
                else { int cnt = gtc.trim().split("\\s+").length; v.columns = Math.max(1, Math.min(4, cnt)); }
            }
        }
        String gap = st.get("gap") == null ? st.get("grid-gap") : st.get("gap");
        if (gap != null) { String n2 = gap.replaceAll("[^0-9]", ""); if (n2.length() > 0)
            try { v.gap = Math.min(24, Integer.parseInt(n2)); } catch (Throwable ignore) {} }
        decor(v, st);
        if ("ul".equals(n.tag) || "ol".equals(n.tag) || "nav".equals(n.tag)) { v.row = false; }
        if (href.length() > 0) v.href = href;
        parent.kids.add(v);
        // 合并相邻 inline 子节点，避免每个 <span> 都生成一个 View
        List<WwkBrowserKernel.Node> pending = new ArrayList<WwkBrowserKernel.Node>();
        for (WwkBrowserKernel.Node k : n.kids) {
            if (k.tag.equals("#text") || INLINE.contains(k.tag)) { pending.add(k); continue; }
            flushInline(pending, v, rules, p, base, depth);
            build(k, rules, v, p, base, depth + 1);
        }
        flushInline(pending, v, rules, p, base, depth);
    }

    private static void flushInline(List<WwkBrowserKernel.Node> pending, VNode parent,
                                    List<Rule> rules, Plan p, String base, int depth) {
        if (pending.isEmpty()) return;
        StringBuilder sb = new StringBuilder();
        List<Link> links = new ArrayList<Link>();
        Map<String, String> st = new LinkedHashMap<String, String>();
        for (WwkBrowserKernel.Node k : pending) {
            if (k.tag.equals("#text")) { sb.append(FastRender.unent(k.text == null ? "" : k.text)); continue; }
            if (SKIP.contains(k.tag)) continue;
            Map<String, String> ks = computed(k, rules);
            if (hidden(ks)) continue;
            if (st.isEmpty()) st = ks;
            String href = "a".equals(k.tag) ? abs(k.attr("href"), base) : "";
            int s = sb.length();
            sb.append(FastRender.unent(WwkBrowserKernel.inlineText(k)));
            if (href.startsWith("http") && sb.length() > s) links.add(new Link(s, sb.length(), href));
        }
        String s = sb.toString().trim();
        if (s.length() > 0) {
            VNode v = new VNode(); v.tag = "span"; v.block = false;
            v.text = s; v.links = links; v.st = st;
            decor(v, st);
            parent.kids.add(v); p.nodes++;
        }
        pending.clear();
    }

    private static void collectInline(WwkBrowserKernel.Node n, StringBuilder sb,
                                      List<Link> links, String base, Map<String, String> st,
                                      List<Rule> rules, Plan p, int depth) {
        if (depth > 24) return;
        if (n.tag.equals("#text")) { sb.append(FastRender.unent(n.text == null ? "" : n.text)); return; }
        String href = "a".equals(n.tag) ? abs(n.attr("href"), base) : "";
        int s = sb.length();
        for (WwkBrowserKernel.Node k : n.kids) {
            if (k.tag.equals("#text")) sb.append(FastRender.unent(k.text == null ? "" : k.text));
            else if (!SKIP.contains(k.tag)) collectInline(k, sb, links, base, st, rules, p, depth + 1);
        }
        if (href.startsWith("http") && sb.length() > s) links.add(new Link(s, sb.length(), href));
    }

    private static String abs(String u, String base) {
        if (u == null) return "";
        String s = u.trim();
        if (s.length() == 0 || s.startsWith("data:") || s.startsWith("javascript:")) return "";
        if (s.startsWith("//")) return "https:" + s;
        if (s.startsWith("http")) return s;
        try { return new URL(new URL(base == null ? "https://x.com/" : base), s).toString(); }
        catch (Throwable e) { return ""; }
    }

    /* ==================== 主线程 inflate：真 Android View ==================== */

    /* ==================== 0.27：真 View 树（递归）+ 图片缓存 ==================== */

    private static final ExecutorService IMG_POOL = Executors.newFixedThreadPool(4, new java.util.concurrent.ThreadFactory() {
        private int n = 1;
        public Thread newThread(Runnable r) {
            Thread t = new Thread(r, "wwk-img-" + (n++)); t.setDaemon(true);
            t.setPriority(Thread.NORM_PRIORITY - 1); return t;
        }
    });
    /** 图片内存 LRU：同页重复封面、后退、刷新都不再重复下载解码 */
    private static final Map<String, android.graphics.Bitmap> IMG_CACHE =
        java.util.Collections.synchronizedMap(new LinkedHashMap<String, android.graphics.Bitmap>(16, 0.75f, true) {
            private static final long serialVersionUID = 1L;
            @Override protected boolean removeEldestEntry(Map.Entry<String, android.graphics.Bitmap> e) {
                return size() > 48;
            }
        });
    private static volatile int imgBudget = 0;
    public static int imgCacheSize() { return IMG_CACHE.size(); }

    public static View inflate(final Activity a, final Plan p, final OnLink onLink) {
        imgBudget = 0;
        ScrollView sv = new ScrollView(a);
        sv.setBackgroundColor(Color.parseColor("#ffffff"));
        sv.setFillViewport(true);
        LinearLayout host = new LinearLayout(a);
        host.setOrientation(LinearLayout.VERTICAL);
        host.setPadding(Util.dp(a, 10), Util.dp(a, 8), Util.dp(a, 10), Util.dp(a, 24));
        sv.addView(host, new ScrollView.LayoutParams(-1, -2));
        for (VNode v : p.root.kids) {
            View one = renderNode(a, v, onLink);
            if (one != null) host.addView(one, layout(a, v, -2));
        }
        return sv;
    }

    private static LinearLayout.LayoutParams layout(Activity a, VNode v, int height) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, height);
        Map<String, String> st = v.st == null ? new HashMap<String, String>() : v.st;
        int mb = 3, mt = 0;
        if (st.containsKey("margin-bottom")) { String n = st.get("margin-bottom").replaceAll("[^0-9]", "");
            if (n.length() > 0) try { mb = Math.min(48, Integer.parseInt(n)); } catch (Throwable ignore) {} }
        if (st.containsKey("margin-top")) { String n = st.get("margin-top").replaceAll("[^0-9]", "");
            if (n.length() > 0) try { mt = Math.min(48, Integer.parseInt(n)); } catch (Throwable ignore) {} }
        float den = Math.max(0.5f, a.getResources().getDisplayMetrics().density);
        lp.setMargins(0, (int) (mt * den), 0, (int) (mb * den));
        return lp;
    }

    /** 0.27 核心：递归渲染整棵 VNode 树（0.26 只画了顶层，嵌套内容会丢） */
    private static View renderNode(final Activity a, final VNode v, final OnLink onLink) {
        if (v == null) return null;

        // 卡片网格：封面 + 标题 + 来源，点击进入
        if (v.tag.equals("cards") && v.cards != null && !v.cards.isEmpty()) {
            LinearLayout grid = new LinearLayout(a);
            grid.setOrientation(LinearLayout.VERTICAL);
            int cols = Math.max(1, Math.min(4, v.columns));
            LinearLayout row = null;
            int inRow = 0;
            for (final SpaCards.Card c : v.cards) {
                if (row == null || inRow >= cols) {
                    row = new LinearLayout(a);
                    row.setOrientation(LinearLayout.HORIZONTAL);
                    row.setWeightSum(cols);
                    grid.addView(row, new LinearLayout.LayoutParams(-1, -2));
                    inRow = 0;
                }
                final LinearLayout card = new LinearLayout(a);
                card.setOrientation(LinearLayout.VERTICAL);
                GradientDrawable bg = new GradientDrawable();
                bg.setColor(Color.WHITE); bg.setCornerRadius(Util.dp(a, 10));
                bg.setStroke(1, Color.parseColor("#e6eaf1"));
                card.setBackgroundDrawable(bg);
                int pad = Util.dp(a, 6);
                card.setPadding(pad, pad, pad, pad);
                final ImageView cover = new ImageView(a);
                cover.setAdjustViewBounds(true);
                cover.setScaleType(ImageView.ScaleType.CENTER_CROP);
                GradientDrawable ph = new GradientDrawable();
                ph.setColor(Color.parseColor("#e9edf3")); ph.setCornerRadius(Util.dp(a, 8));
                cover.setImageDrawable(ph);
                LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(-1, Util.dp(a, 92));
                card.addView(cover, cp);
                loadImage(a, cover, c.cover);
                TextView ti = new TextView(a);
                ti.setText(c.title);
                ti.setTextSize(13);
                ti.setTextColor(Color.parseColor("#1b1f27"));
                ti.setTypeface(Typeface.DEFAULT_BOLD);
                ti.setMaxLines(2);
                ti.setEllipsize(android.text.TextUtils.TruncateAt.END);
                card.addView(ti, new LinearLayout.LayoutParams(-1, -2));
                TextView sub = new TextView(a);
                sub.setText(c.subtitle.length() > 0 ? c.subtitle : "内容卡片");
                sub.setTextSize(10);
                sub.setTextColor(Color.parseColor("#8a93a3"));
                card.addView(sub, new LinearLayout.LayoutParams(-1, -2));
                if (c.href.startsWith("http")) card.setOnClickListener(new View.OnClickListener() {
                    public void onClick(View x) { if (onLink != null) onLink.open(c.href); }
                });
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -2, 1f);
                lp.setMargins(Util.dp(a, 3), Util.dp(a, 3), Util.dp(a, 3), Util.dp(a, 6));
                row.addView(card, lp);
                inRow++;
            }
            return grid;
        }

        // 图片叶子
        if (v.tag.equals("img")) return imageView(a, v);

        // 容器：有子节点就递归（横排 / 网格 / 竖排）
        if (!v.kids.isEmpty()) {
            LinearLayout box = new LinearLayout(a);
            box.setOrientation(v.row ? LinearLayout.HORIZONTAL : LinearLayout.VERTICAL);
            applyContainerBg(a, box, v);
            if (v.alpha < 1f) box.setAlpha(v.alpha);
            if (v.columns > 1) {
                // 简化 grid：按列分组塞进横向 row
                LinearLayout cur = null; int in = 0;
                for (VNode k : v.kids) {
                    if (cur == null || in >= v.columns) {
                        cur = new LinearLayout(a); cur.setOrientation(LinearLayout.HORIZONTAL);
                        cur.setWeightSum(v.columns);
                        box.addView(cur, new LinearLayout.LayoutParams(-1, -2));
                        in = 0;
                    }
                    View one = renderNode(a, k, onLink);
                    if (one != null) {
                        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -2, 1f);
                        if (v.gap > 0) lp.setMargins(v.gap, 0, v.gap, v.gap);
                        cur.addView(one, lp);
                    }
                    in++;
                }
            } else {
                for (VNode k : v.kids) {
                    View one = renderNode(a, k, onLink);
                    if (one == null) continue;
                    LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                            v.row ? 0 : -1, -2, v.row ? 1f : 0f);
                    if (v.gap > 0) lp.setMargins(v.gap, 0, v.gap, v.gap);
                    box.addView(one, lp);
                }
            }
            return box;
        }

        // 文本叶子
        if (v.text == null || v.text.length() == 0) return null;
        TextView tv = new TextView(a);
        SpannableStringBuilder ssb = new SpannableStringBuilder(v.text);
        if (v.links != null) for (final Link l : v.links) {
            if (l.end <= ssb.length()) ssb.setSpan(new ClickableSpan() {
                public void onClick(View w) { if (onLink != null) onLink.open(l.href); }
            }, l.start, l.end, SpannableStringBuilder.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
        if (!v.links.isEmpty()) {
            tv.setMovementMethod(LinkMovementMethod.getInstance());
            tv.setLinksClickable(true);
        }
        tv.setText(ssb);
        tv.setTextIsSelectable(true);
        if (v.maxLines > 0) { tv.setMaxLines(v.maxLines);
            tv.setEllipsize(android.text.TextUtils.TruncateAt.END); }
        if (v.alpha < 1f) tv.setAlpha(v.alpha);
        applyStyle(a, tv, v);
        if (v.href.startsWith("http")) tv.setOnClickListener(new View.OnClickListener() {
            public void onClick(View x) { if (onLink != null) onLink.open(v.href); }
        });
        return tv;
    }

    private static void applyContainerBg(Activity a, LinearLayout box, VNode v) {
        String bg = v.st == null ? "" : (v.st.get("background") == null ? "" : v.st.get("background"));
        if (v.gradient != null && v.gradient.contains("gradient")) {
            Matcher cm = Pattern.compile("#[0-9a-fA-F]{3,8}").matcher(v.gradient);
            String c1 = cm.find() ? cm.group() : "#f5f7fb";
            String c2 = cm.find() ? cm.group() : c1;
            box.setBackgroundDrawable(new GradientDrawable(
                    GradientDrawable.Orientation.TOP_BOTTOM, new int[]{ color(c1, "#f5f7fb"), color(c2, c1) }));
        } else if (bg.length() > 0 && !bg.contains("url(")) {
            GradientDrawable g = new GradientDrawable();
            g.setColor(color(bg, "#ffffff"));
            String r = v.st.get("border-radius");
            if (r != null) { String n = r.replaceAll("[^0-9]", ""); if (n.length() > 0)
                try { g.setCornerRadius(Math.min(Util.dp(a, 24), Integer.parseInt(n))); } catch (Throwable ignore) {} }
            box.setBackgroundDrawable(g);
        }
        if (v.shadow != null && v.shadow.length() > 0) {
            try {
                java.lang.reflect.Method m = box.getClass().getMethod("setElevation", float.class);
                m.invoke(box, (float) Util.dp(a, 3));
            } catch (Throwable ignore) {}
        }
        int pad = px(a, v.st == null ? null : v.st.get("padding"), 0);
        if (pad > 0) box.setPadding(pad, pad, pad, pad);
    }

    private static View imageView(final Activity a, final VNode v) {
        final ImageView iv = new ImageView(a);
        iv.setAdjustViewBounds(true);
        iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
        GradientDrawable ph = new GradientDrawable();
        ph.setColor(Color.parseColor("#e9edf3")); ph.setCornerRadius(Util.dp(a, 6));
        iv.setImageDrawable(ph);
        iv.setPadding(0, Util.dp(a, 4), 0, Util.dp(a, 4));
        loadImage(a, iv, v.img);
        return iv;
    }

    private static void loadImage(final Activity a, final ImageView iv, final String url) {
        if (url == null || !url.startsWith("http")) return;
        android.graphics.Bitmap hit = IMG_CACHE.get(url);
        if (hit != null && !hit.isRecycled()) { iv.setImageBitmap(hit); return; }
        if (imgBudget >= 30) return;
        imgBudget++;
        IMG_POOL.submit(new Runnable() {
            public void run() {
                try {
                    Net.Page pg = Net.fetch(url, 6000);
                    byte[] d = pg.data;
                    if (d == null || d.length == 0) return;
                    android.graphics.BitmapFactory.Options o = new android.graphics.BitmapFactory.Options();
                    o.inJustDecodeBounds = true;
                    BitmapFactory.decodeByteArray(d, 0, d.length, o);
                    int sample = 1;
                    while (o.outWidth / sample > 720 || o.outHeight / sample > 720) sample *= 2;
                    android.graphics.BitmapFactory.Options o2 = new android.graphics.BitmapFactory.Options();
                    o2.inSampleSize = sample;
                    final android.graphics.Bitmap bm = BitmapFactory.decodeByteArray(d, 0, d.length, o2);
                    if (bm == null) return;
                    IMG_CACHE.put(url, bm);
                    if (a.isFinishing()) return;
                    a.runOnUiThread(new Runnable() {
                        public void run() { try { iv.setImageBitmap(bm); } catch (Throwable ignore) {} }
                    });
                } catch (Throwable ignore) {}
            }
        });
    }

    private static void applyStyle(Activity a, TextView tv, VNode v) {
        Map<String, String> st = v.st == null ? new HashMap<String, String>() : v.st;
        int fs = 15;
        try { fs = Integer.parseInt(st.get("font-size") == null ? "15" : st.get("font-size").replaceAll("[^0-9]", "")); }
        catch (Throwable ignore) {}
        fs = Math.max(10, Math.min(30, fs));
        tv.setTextSize(fs);
        tv.setTextColor(color(st.get("color"), "#1b1f27"));
        if ("1".equals(st.get("bold")) || "bold".equals(st.get("font-weight")) || "700".equals(st.get("font-weight")))
            tv.setTypeface(Typeface.DEFAULT_BOLD);
        String align = st.get("text-align");
        if ("center".equals(align)) tv.setGravity(Gravity.CENTER);
        else if ("right".equals(align) || "end".equals(align)) tv.setGravity(Gravity.RIGHT);
        else tv.setGravity(Gravity.LEFT);
        String bg = st.get("background") != null ? st.get("background") : st.get("background-color");
        int pad = px(a, st.get("padding"), 2);
        int rad = px(a, st.get("radius"), v.notice ? 10 : 0);
        if (bg != null && !bg.contains("url(")) {
            GradientDrawable g = new GradientDrawable();
            g.setColor(color(bg, "#ffffff")); g.setCornerRadius(rad);
            tv.setBackgroundDrawable(g);
        }
        tv.setPadding(pad, Math.max(pad, Util.dp(a, 2)), pad, Math.max(pad, Util.dp(a, 2)));
        // 外边距
        int mb = px(a, v.st == null ? null : v.st.get("margin-bottom"), 3);
        int mt = px(a, v.st == null ? null : v.st.get("margin-top"), 0);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.setMargins(0, mt, 0, mb);
        tv.setLayoutParams(lp);
        if (v.notice) tv.setLineSpacing(Util.dp(a, 3), 1f);
    }

    private static int px(Activity a, String s, int defDp) {
        if (s == null) return Util.dp(a, defDp);
        String n = s.replaceAll("[^0-9]", "");
        if (n.length() == 0) return Util.dp(a, defDp);
        try { return Math.min(Util.dp(a, 48), Integer.parseInt(n)); } catch (Throwable e) { return Util.dp(a, defDp); }
    }

    private static int color(String s, String fallback) {
        if (s == null) { try { return Color.parseColor(fallback); } catch (Throwable e) { return Color.DKGRAY; } }
        String v = s.trim().toLowerCase(Locale.US);
        if (v.startsWith("#")) {
            try { return Color.parseColor(v); } catch (Throwable ignore) {}
        }
        if (v.startsWith("rgb")) {
            Matcher m = Pattern.compile("(\\d+)\\s*,\\s*(\\d+)\\s*,\\s*(\\d+)").matcher(v);
            if (m.find()) try { return Color.rgb(Integer.parseInt(m.group(1)), Integer.parseInt(m.group(2)), Integer.parseInt(m.group(3))); }
            catch (Throwable ignore) {}
        }
        Map<String, String> named = new HashMap<String, String>();
        named.put("white", "#ffffff"); named.put("black", "#000000"); named.put("red", "#d32f2f");
        named.put("blue", "#1976d2"); named.put("green", "#388e3c"); named.put("gray", "#757575");
        named.put("grey", "#757575"); named.put("orange", "#f57c00"); named.put("pink", "#e91e63");
        if (named.containsKey(v)) return Color.parseColor(named.get(v));
        try { return Color.parseColor(fallback); } catch (Throwable e) { return Color.DKGRAY; }
    }

    /** 0.26 启动预热用：造一个最小 DOM 根（Node 是同包可见） */
    public static WwkBrowserKernel.Node emptyDom() {
        return new WwkBrowserKernel.Node("body");
    }

    /** 单测用：不依赖 Android，只验证 Plan 构建 */
    public static boolean planOk(String html, String base) {
        Plan p = plan(html, null, base);
        return p.root.kids.size() > 0 && p.nodes > 0;
    }
}

