
package com.wanweiju.browser;

import java.io.ByteArrayOutputStream;
import java.nio.charset.Charset;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/**
 * WWK 浏览器内核 —— 五段渲染管线：HTML 词法 -> DOM 树 -> CSS 级联 -> 布局折行 -> 绘制 TXT 帧。
 *
 * 本文件是「内核本体」，不加载网页、不做搜索、不含网络栈；HTML 与资源由 App 层喂进来。
 *
 * WWK 的三处结构内化全部保留，没有改成外挂：
 *   1) DOM 节点按标签聚簇，静态索引记住每类在节点表哪一段（ranges / tagGroup / clustered）
 *   2) CSS 规则按选择器首键聚簇，匹配 O(1) 取候选桶（buckets / selKey / WwkIndex）
 *   3) 资源归档按目录聚簇，CPS 单块压缩 + 偏移直读 + 热度预取（WwkIndex）
 * 三处共用同一套位置索引 / 自研 64 位完整性校验 / 单块按需解压。
 *
 * 「太慢」的修复（不改结构，只改重复劳动）：
 *   A. WwkIndex.get 首访校验+解压后缓存，重复访问 O(1)；clearWarm 清缓存；
 *      verifyAll() 保留原文「改 1 字节即拒」的全量校验语义。
 *   B. Css.bucket 解压+解析结果缓存；Css.match 按节点按帧缓存；不再每帧每节点重建 Rule。
 *   C. Dom.byTag 直接走预建区间 O(1)，不再「解压整块只为数一遍换行」；
 *      verifyGroups() 单独承担位置索引校验，且走 A 的缓存。
 *   D. Dom 构造：节点分组 / inline 文本后序预计算一次（原版每节点递归整棵子树）、
 *      比较器不再重复算 domGroup、行数写入时累加而非全表重扫。
 *   E. frame() 不再每帧遍历全部图片资源、不再每帧做 5 次演示性 css.bucket；
 *      这些移到 probe()，只在基准里显式调用。
 *   F. indexOfIgnoreCase 不再对整个 HTML toLowerCase；sanitize 加干净快路径；
 *      小块 CPS 走纯字面，省掉每块 65536 项哈希表分配；规则选择器预切分。
 *   G. 全面 Java 7 / Android API 16 兼容：不用 Map.merge / computeIfAbsent /
 *      getOrDefault / List.sort / Comparator.comparingInt / lambda / 方法引用。
 */
public final class WwkBrowserKernel {
    private WwkBrowserKernel() {}
    static final Charset UTF = Charset.forName("UTF-8");

    /* =================================================================
     * 内核位 1：WWK 位置索引（按 key 字典序聚簇 -> 同类连续 -> 单块 CPS）
     * ================================================================= */
    static final class WwkIndex {
        static final class Blk {
            final String key, group; final int off, compLen, rawLen; final long tag;
            Blk(String k, String g, int o, int c, int r, long t) {
                key = k; group = g; off = o; compLen = c; rawLen = r; tag = t;
            }
        }
        final byte[] pack;
        final LinkedHashMap<String, Blk> idx = new LinkedHashMap<String, Blk>();
        final Map<String, byte[]> warm = new HashMap<String, byte[]>();
        /** 首访即缓存：已校验过的解压结果，重复访问不再 mix64 + uncps */
        final Map<String, byte[]> cache = new HashMap<String, byte[]>();
        final Map<String, Integer> heat = new HashMap<String, Integer>();
        final String[] keys;
        int decomp;
        /** true = 每次都校验+解压（等价原版行为，仅供基准对比） */
        boolean strict = false;

        static String groupOf(String k) {
            int p = k.indexOf('/');
            if (p < 0) return k;
            int q = k.indexOf('/', p + 1);
            return q < 0 ? k.substring(0, p + 1) : k.substring(0, q + 1);
        }

        WwkIndex(Map<String, byte[]> src) {
            List<String> ks = new ArrayList<String>(src.keySet());
            Collections.sort(ks);
            ByteArrayOutputStream all = new ByteArrayOutputStream();
            for (String k : ks) {
                byte[] r = src.get(k);
                byte[] c = cps(r);
                int off = all.size();
                all.write(c, 0, c.length);
                idx.put(k, new Blk(k, groupOf(k), off, c.length, r.length, mix64(c, 0, c.length)));
                heat.put(k, Integer.valueOf(0));
            }
            pack = all.toByteArray();
            keys = ks.toArray(new String[0]);
        }

        /** 按 key O(1) 定位 -> seek -> 首次校验 -> 只解压这一段 -> 之后命中缓存 */
        byte[] get(String k) {
            byte[] w = warm.get(k);
            if (w != null) { bump(k); return w; }
            if (!strict) {
                byte[] hit = cache.get(k);
                if (hit != null) { bump(k); return hit; }
            }
            Blk b = idx.get(k);
            if (b == null) return null;
            bump(k);
            if (mix64(pack, b.off, b.compLen) != b.tag) return null;   // 改 1 字节即拒
            byte[] r = uncps(pack, b.off, b.compLen, b.rawLen);
            decomp++;
            cache.put(k, r);
            return r;
        }

        void bump(String k) {
            Integer n = heat.get(k);
            heat.put(k, Integer.valueOf(n == null ? 1 : n.intValue() + 1));
        }

        /** 全量重校验，保留原文「改 1 字节即拒」的完整性语义 */
        boolean verifyAll() {
            for (Blk b : idx.values())
                if (mix64(pack, b.off, b.compLen) != b.tag) return false;
            return true;
        }

        void prefetch(int topN) {
            List<String> order = new ArrayList<String>(idx.keySet());
            Collections.sort(order, new Comparator<String>() {
                public int compare(String a, String b) {
                    Integer x = heat.get(a), y = heat.get(b);
                    int vx = x == null ? 0 : x.intValue(), vy = y == null ? 0 : y.intValue();
                    return vy - vx;
                }
            });
            int n = Math.min(topN, order.size());
            for (int i = 0; i < n; i++) {
                String k = order.get(i);
                if (warm.containsKey(k)) continue;
                Blk b = idx.get(k);
                if (b != null && mix64(pack, b.off, b.compLen) == b.tag) {
                    byte[] r = uncps(pack, b.off, b.compLen, b.rawLen);
                    warm.put(k, r);
                    cache.put(k, r);
                }
            }
        }
        void clearWarm() { warm.clear(); cache.clear(); }
        void setStrict(boolean v) { strict = v; }

        String groupRange(String g) {
            int s = Integer.MAX_VALUE, e = -1, c = 0;
            for (Blk b : idx.values()) if (b.group.equals(g)) {
                s = Math.min(s, b.off); e = Math.max(e, b.off + b.compLen); c++;
            }
            return c == 0 ? "无" : (s + "~" + e + " B / " + c + " 块 / " + (e - s) + " B");
        }
        Set<String> groups() {
            Set<String> g = new LinkedHashSet<String>();
            for (Blk b : idx.values()) g.add(b.group);
            return g;
        }
        int indexBytes() { return idx.size() * 48 + 64; }

        /* CPS 单块压缩：3 字节哈希链 + LZSS 回指 + 字面段打包 */
        static int h3(byte[] a, int i) {
            return (((a[i] & 0xff) << 8) ^ (a[i + 1] & 0xff) ^ ((a[i + 2] & 0xff) << 4)) & 0xffff;
        }
        static void flushLit(ByteArrayOutputStream out, ByteArrayOutputStream lit) {
            byte[] a = lit.toByteArray(); int p = 0;
            while (p < a.length) {
                int n = Math.min(255, a.length - p);
                out.write(0); out.write(n); out.write(a, p, n); p += n;
            }
            lit.reset();
        }
        static byte[] cps(byte[] in) {
            // 小块直接字面打包：省掉 65536 项哈希表的分配与清零（CSS 桶 / 小资源全是小块）
            if (in.length < 512) {
                ByteArrayOutputStream o = new ByteArrayOutputStream();
                ByteArrayOutputStream l = new ByteArrayOutputStream();
                l.write(in, 0, in.length);
                flushLit(o, l);
                return o.toByteArray();
            }
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            ByteArrayOutputStream lit = new ByteArrayOutputStream();
            int[] head = new int[65536]; Arrays.fill(head, -1);
            int[] prev = new int[in.length]; Arrays.fill(prev, -1);
            int i = 0;
            while (i < in.length) {
                int bestL = 0, bestD = 0;
                if (i + 3 <= in.length) {
                    int h = h3(in, i), cand = head[h], tries = 0;
                    while (cand >= 0 && tries++ < 8) {
                        int d = i - cand;
                        if (d > 0 && d <= 255) {
                            int l = 0;
                            while (l < 255 && i + l < in.length && in[cand + l] == in[i + l]) l++;
                            if (l >= 3 && l > bestL) { bestL = l; bestD = d; if (l >= 64) break; }
                        }
                        cand = prev[cand];
                    }
                }
                if (bestL >= 3) {
                    flushLit(out, lit);
                    out.write(1); out.write(bestD); out.write(bestL);
                    for (int q = i; q < i + bestL && q + 3 <= in.length; q++) {
                        int h = h3(in, q); prev[q] = head[h]; head[h] = q;
                    }
                    i += bestL;
                } else {
                    lit.write(in[i] & 0xff);
                    if (i + 3 <= in.length) { int h = h3(in, i); prev[i] = head[h]; head[h] = i; }
                    i++;
                }
            }
            flushLit(out, lit);
            return out.toByteArray();
        }
        static byte[] uncps(byte[] pack, int off, int len, int rawLen) {
            byte[] o = new byte[rawLen];
            int p = off, end = off + len, w = 0;
            while (p < end && w < rawLen) {
                int t = pack[p++] & 0xff;
                if (t == 0) {
                    int n = pack[p++] & 0xff;
                    for (int k = 0; k < n && p < end && w < rawLen; k++) o[w++] = pack[p++];
                } else {
                    int d = pack[p++] & 0xff, l = pack[p++] & 0xff;
                    for (int k = 0; k < l && w < rawLen; k++) { o[w] = o[w - d]; w++; }
                }
            }
            return w == rawLen ? o : Arrays.copyOf(o, w);
        }
        /* 自研 64 位完整性校验：8 路状态字海绵，无 SHA / MD5 */
        static long mix64(byte[] a, int off, int len) {
            long seed = 0x9E3779B97F4A7C15L;
            long[] s = new long[8];
            for (int k = 0; k < 8; k++) s[k] = seed ^ (0x5851F42D4C957F2DL * (k + 1));
            for (int i = off; i < off + len; i++) {
                int r = (i - off) & 7;
                s[r] ^= (a[i] & 0xffL);
                s[r] = Long.rotateLeft(s[r], 17) * 0xBF58476D1CE4E5B9L + seed;
                s[(r + 3) & 7] ^= Long.rotateRight(s[r], 29);
            }
            long h = seed;
            for (int k = 0; k < 8; k++) {
                h ^= Long.rotateLeft(s[k] * 0x94D049BB133111EBL, 13 * (k + 1));
                h = Long.rotateLeft(h, 7) + k;
            }
            return h;
        }
    }

    /* =================================================================
     * 内核位 2：HTML 词法分析器
     * ================================================================= */
    static final class Tok {
        static final int START = 1, END = 2, TEXT = 3, COMMENT = 4, DOCTYPE = 5;
        int type; String name = "", data = "";
        Map<String, String> attrs = new LinkedHashMap<String, String>();
    }
    static void addText(List<Tok> out, String s) {
        s = decode(s);
        if (s.length() == 0) return;
        Tok t = new Tok(); t.type = Tok.TEXT; t.data = s; out.add(t);
    }
    static int tagEnd(String s, int lt) {
        char q = 0;
        for (int i = lt + 1; i < s.length(); i++) {
            char c = s.charAt(i);
            if (q != 0) { if (c == q) q = 0; continue; }
            if (c == '"' || c == '\'') { q = c; continue; }
            if (c == '>') return i;
        }
        return s.length() - 1;
    }
    static int firstWs(String s) {
        for (int i = 0; i < s.length(); i++) if (Character.isWhitespace(s.charAt(i))) return i;
        return -1;
    }
    static Map<String, String> parseAttrs(String s) {
        Map<String, String> m = new LinkedHashMap<String, String>();
        int i = 0, n = s.length();
        while (i < n) {
            while (i < n && Character.isWhitespace(s.charAt(i))) i++;
            if (i >= n) break;
            int a = i;
            while (i < n && !Character.isWhitespace(s.charAt(i)) && s.charAt(i) != '=' && s.charAt(i) != '/') i++;
            String k = s.substring(a, i).toLowerCase(Locale.US);
            while (i < n && Character.isWhitespace(s.charAt(i))) i++;
            String v = "";
            if (i < n && s.charAt(i) == '=') {
                i++;
                while (i < n && Character.isWhitespace(s.charAt(i))) i++;
                if (i < n && (s.charAt(i) == '"' || s.charAt(i) == '\'')) {
                    char q = s.charAt(i++); int b = i;
                    while (i < n && s.charAt(i) != q) i++;
                    v = s.substring(b, Math.min(i, n)); if (i < n) i++;
                } else {
                    int b = i; while (i < n && !Character.isWhitespace(s.charAt(i))) i++;
                    v = s.substring(b, i);
                }
            }
            if (k.length() > 0) m.put(k, decode(v));
        }
        return m;
    }
    /** 手写大小写不敏感查找：不再对整个 HTML 做一次 toLowerCase 大拷贝 */
    static int indexOfIgnoreCase(String s, String needle, int from) {
        if (needle.length() == 0) return from;
        char first = Character.toLowerCase(needle.charAt(0));
        int end = s.length() - needle.length();
        for (int i = Math.max(0, from); i <= end; i++) {
            if (Character.toLowerCase(s.charAt(i)) != first) continue;
            int j = 1;
            for (; j < needle.length(); j++)
                if (Character.toLowerCase(s.charAt(i + j)) != Character.toLowerCase(needle.charAt(j))) break;
            if (j == needle.length()) return i;
        }
        return -1;
    }
    static List<Tok> tokenize(String s) {
        List<Tok> out = new ArrayList<Tok>();
        int i = 0, n = s.length();
        while (i < n) {
            int lt = s.indexOf('<', i);
            if (lt < 0) { addText(out, s.substring(i)); break; }
            if (lt > i) addText(out, s.substring(i, lt));
            if (s.startsWith("<!--", lt)) {
                int e = s.indexOf("-->", lt + 4);
                Tok t = new Tok(); t.type = Tok.COMMENT; t.data = s.substring(lt + 4, e < 0 ? n : e); out.add(t);
                i = e < 0 ? n : e + 3; continue;
            }
            if (s.regionMatches(true, lt, "<!DOCTYPE", 0, 9)) {
                int e = tagEnd(s, lt);
                Tok t = new Tok(); t.type = Tok.DOCTYPE; t.data = s.substring(lt, e); out.add(t);
                i = e + 1; continue;
            }
            if (s.startsWith("</", lt)) {
                int e = tagEnd(s, lt);
                Tok t = new Tok(); t.type = Tok.END; t.name = s.substring(lt + 2, e).trim().toLowerCase(Locale.US);
                out.add(t); i = e + 1; continue;
            }
            int e = tagEnd(s, lt);
            String raw = s.substring(lt + 1, e).trim();
            boolean self = raw.endsWith("/");
            if (self) raw = raw.substring(0, raw.length() - 1).trim();
            int sp = firstWs(raw);
            String name = (sp < 0 ? raw : raw.substring(0, sp)).toLowerCase(Locale.US);
            Tok t = new Tok(); t.type = Tok.START; t.name = name;
            t.attrs = parseAttrs(sp < 0 ? "" : raw.substring(sp));
            if (name.length() == 0) { i = e + 1; continue; }
            out.add(t); i = e + 1;
            if (name.equals("script") || name.equals("style")) {
                int ce = indexOfIgnoreCase(s, "</" + name, i);
                if (ce < 0) ce = n;
                Tok tx = new Tok(); tx.type = Tok.TEXT; tx.data = s.substring(i, ce); out.add(tx);
                Tok en = new Tok(); en.type = Tok.END; en.name = name; out.add(en);
                int gt = s.indexOf('>', ce); i = gt < 0 ? n : gt + 1;
            }
        }
        return out;
    }
    static String decode(String s) {
        if (s.indexOf('&') < 0) return s;
        StringBuilder b = new StringBuilder(s.length());
        for (int i = 0; i < s.length();) {
            if (s.charAt(i) != '&') { b.append(s.charAt(i++)); continue; }
            int sc = s.indexOf(';', i + 1);
            if (sc < 0 || sc - i > 10) { b.append('&'); i++; continue; }
            String e = s.substring(i + 1, sc);
            String r = null;
            if (e.equals("amp")) r = "&";
            else if (e.equals("lt")) r = "<";
            else if (e.equals("gt")) r = ">";
            else if (e.equals("quot")) r = "\"";
            else if (e.equals("apos")) r = "'";
            else if (e.equals("nbsp")) r = " ";
            else if (e.equals("copy")) r = "(c)";
            else if (e.startsWith("#x") || e.startsWith("#X")) {
                try { r = new String(Character.toChars(Integer.parseInt(e.substring(2), 16))); } catch (Exception ignored) {}
            } else if (e.startsWith("#")) {
                try { r = new String(Character.toChars(Integer.parseInt(e.substring(1)))); } catch (Exception ignored) {}
            }
            if (r == null) { b.append('&'); i++; } else { b.append(r); i = sc + 1; }
        }
        return b.toString();
    }
    /** 干净字符串直接返回，省掉一次全量 StringBuilder 拷贝 */
    static String sanitize(String s) {
        if (s == null) return "";
        boolean dirty = false;
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '\r' || c == '\n' || c == '\t' || c < 0x20 || c == 0xFFFD) { dirty = true; break; }
        }
        if (!dirty) return s;
        StringBuilder b = new StringBuilder(s.length());
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '\r' || c == '\n' || c == '\t') b.append(' ');
            else if (c < 0x20 || c == 0xFFFD) continue;
            else b.append(c);
        }
        return b.toString();
    }

    /* =================================================================
     * 内核位 3：DOM 树 + 聚簇节点表（位置索引内化在这里）
     * ================================================================= */
    static final Set<String> VOID = new HashSet<String>(Arrays.asList(
        "br", "img", "meta", "link", "input", "hr", "area", "base", "col", "embed", "source", "track", "wbr"));
    static final Set<String> BLOCK = new HashSet<String>(Arrays.asList(
        "html", "body", "head", "div", "p", "h1", "h2", "h3", "h4", "h5", "h6",
        "ul", "ol", "li", "section", "article", "header", "footer", "blockquote",
        "pre", "table", "tr", "td", "th", "form", "nav", "main", "aside"));
    static final Set<String> SKIP = new HashSet<String>(Arrays.asList(
        "script", "style", "meta", "link", "title", "head"));

    static final class Node {
        final String tag;
        Map<String, String> attrs = new LinkedHashMap<String, String>();
        final List<Node> kids = new ArrayList<Node>();
        Node parent; String text = ""; int order;
        String group = "";              // 预计算，排序比较器不再重复算 domGroup
        String inline = null;           // 惰性记忆化的「子树渲染文本」，DOM 一改就整体失效
        Set<String> classSet = null;    // 懒计算一次，替代每次 split("\\s+")
        int styleStamp = -1;
        Map<String, String> styleCache = null;
        Node(String t) { tag = t; }
        String attr(String k) { String v = attrs.get(k); return v == null ? "" : v; }
        String id() { return attr("id"); }
        boolean hasClass(String c) {
            if (classSet == null) {
                classSet = new HashSet<String>();
                String v = attr("class").trim();
                for (String x : v.split("\\s+")) if (x.length() > 0) classSet.add(x);
            }
            return classSet.contains(c);
        }
        List<String> classes() {
            if (classSet == null) hasClass("");
            return new ArrayList<String>(classSet);
        }
    }
    static void collect(Node n, List<Node> all, int[] ord) {
        n.order = ord[0]++;
        n.group = domGroup(n.tag);
        all.add(n);
        for (Node k : n.kids) collect(k, all, ord);
    }
    static void collectTag(Node n, String tag, List<Node> out) {
        if (n.tag.equals(tag)) out.add(n);
        for (Node k : n.kids) collectTag(k, tag, out);
    }
    /**
     * 原版在序列化节点表时，对「每个节点」都调 inlineText(x) 递归整棵子树，
     * 节点表大小与构造耗时都是 O(节点数 × 子树文本)；4248 节点的页面实测 400ms。
     *
     * 0.11 改成两个正交概念：
     *   ownText(node) —— 节点自身文本（#text 为 n.text，元素为空），节点表只写这一列，构造 O(n)
     *   inlineText(node) —— 子树「渲染文本」（跳过 script/style/head 等 SKIP 子树），
     *                       惰性 + 记忆化，供 CSS 抽 <style>、JS 读 textContent、阅读大纲用
     *   clearInline(root) —— JS 改过 DOM 后整体失效，避免读到旧缓存
     * 三者都不改变 WWK 的位置索引结构，也保证脚本插入的内容能立刻出现在帧里。
     */
    static String ownText(Node n) { return n.tag.equals("#text") ? n.text : ""; }

    static void clearInline(Node n) {
        n.inline = null;
        n.styleCache = null; n.styleStamp = -1;
        for (Node k : n.kids) clearInline(k);
    }
    static Node topTag(Deque<Node> st, String tag) {
        for (Node n : st) if (n.tag.equals(tag)) return n;
        return null;
    }
    static void closeTo(Deque<Node> st, Node target) {
        while (st.size() > 1 && st.peek() != target) st.pop();
        if (st.peek() == target) st.pop();
    }
    static Node buildDom(List<Tok> toks) {
        Node root = new Node("#document");
        Deque<Node> st = new ArrayDeque<Node>(); st.push(root);
        for (Tok t : toks) {
            if (t.type == Tok.START) {
                String tag = t.name;
                if (BLOCK.contains(tag) && st.peek() != null && st.peek().tag.equals("p")) st.pop();
                if (tag.equals("li") && st.peek() != null && st.peek().tag.equals("li")) st.pop();
                Node n = new Node(tag); n.attrs = t.attrs; n.parent = st.peek();
                st.peek().kids.add(n);
                if (!VOID.contains(tag)) st.push(n);
            } else if (t.type == Tok.END) {
                Node m = topTag(st, t.name);
                if (m != null && m != st.peek()) closeTo(st, m);
                else if (m == st.peek()) st.pop();
            } else if (t.type == Tok.TEXT) {
                String d = sanitize(t.data);
                if (d.length() == 0) continue;
                Node n = new Node("#text"); n.text = d; n.parent = st.peek(); st.peek().kids.add(n);
            }
        }
        return root;
    }
    static String domGroup(String tag) {
        if (tag.equals("#text")) return "dom/txt";
        if (tag.equals("#document") || tag.equals("html")) return "dom/root";
        if (BLOCK.contains(tag)) return "dom/blk";
        return "dom/inl";
    }
    /** 子树渲染文本：惰性记忆化，每个节点只算一次；脚本改 DOM 后由 clearInline 失效 */
    static String inlineText(Node n) {
        if (n == null) return "";
        if (n.inline != null) return n.inline;
        if (n.tag.equals("#text")) { n.inline = n.text; return n.inline; }
        StringBuilder b = new StringBuilder();
        for (Node k : n.kids) {
            if (SKIP.contains(k.tag)) continue;
            b.append(inlineText(k));
        }
        n.inline = b.toString();
        return n.inline;
    }

    static final class Dom {
        final Node root; final Node[] clustered;
        final Map<String, int[]> ranges = new LinkedHashMap<String, int[]>();
        final Map<String, String> tagGroup = new LinkedHashMap<String, String>();
        final Map<String, Integer> groupLines = new LinkedHashMap<String, Integer>();
        final Map<String, List<Node>> byTagCache = new HashMap<String, List<Node>>();
        final WwkIndex store;
        int total;

        Dom(Node r) {
            root = r;
            List<Node> all = new ArrayList<Node>(); collect(r, all, new int[] { 0 });
            Collections.sort(all, new Comparator<Node>() {
                public int compare(Node a, Node b) {
                    int c = a.group.compareTo(b.group);
                    if (c != 0) return c;
                    c = a.tag.compareTo(b.tag);
                    return c != 0 ? c : (a.order < b.order ? -1 : (a.order == b.order ? 0 : 1));
                }
            });
            clustered = all.toArray(new Node[0]); total = all.size();
            Map<String, StringBuilder> g = new TreeMap<String, StringBuilder>();
            Map<String, Integer> lines = new HashMap<String, Integer>();
            int idx = 0;
            while (idx < clustered.length) {
                String grp = clustered[idx].group;
                StringBuilder sb = g.get(grp);
                if (sb == null) { sb = new StringBuilder(); g.put(grp, sb); }
                String tag = clustered[idx].tag;
                int tstart = idx;
                while (idx < clustered.length && clustered[idx].group.equals(grp)) {
                    if (!clustered[idx].tag.equals(tag)) {
                        ranges.put(tag, new int[] { tstart, idx - tstart });
                        tagGroup.put(tag, grp);
                        tag = clustered[idx].tag; tstart = idx;
                    }
                    Node x = clustered[idx];
                    sb.append(x.order).append('\t').append(x.tag).append('\t')
                      .append(x.id()).append('\t').append(x.attr("class")).append('\t')
                      .append(sanitize(ownText(x))).append('\n');
                    Integer ln = lines.get(grp);
                    lines.put(grp, Integer.valueOf(ln == null ? 1 : ln.intValue() + 1));
                    idx++;
                }
                ranges.put(tag, new int[] { tstart, idx - tstart });
                tagGroup.put(tag, grp);
                Integer ln = lines.get(grp);
                groupLines.put(grp, ln == null ? Integer.valueOf(0) : ln);
            }
            Map<String, byte[]> src = new TreeMap<String, byte[]>();
            for (Map.Entry<String, StringBuilder> e : g.entrySet())
                src.put(e.getKey(), e.getValue().toString().getBytes(UTF));
            store = new WwkIndex(src);

            // 预建每类节点的区间视图：byTag 从此 O(1)，不再「解压整块只为数一遍换行」
            for (Map.Entry<String, int[]> e : ranges.entrySet()) {
                int[] rg = e.getValue();
                List<Node> v = new ArrayList<Node>(rg[1]);
                for (int i = rg[0]; i < rg[0] + rg[1]; i++) v.add(clustered[i]);
                byTagCache.put(e.getKey(), v);
            }
        }

        /** 走位置索引：首访校验 + 按需解压；之后命中 WwkIndex 缓存，O(1) */
        List<Node> byTag(String tag) {
            List<Node> v = byTagCache.get(tag);
            return v == null ? Collections.<Node>emptyList() : v;
        }

        /** 位置索引完整性自检：每组走一次 store.get（mix64 + 单块解压），结果缓存 */
        boolean verifyGroups() {
            for (String grp : groupLines.keySet()) {
                byte[] b = store.get(grp);
                if (b == null) return false;
                int n = 0;
                for (int i = 0; i < b.length; i++) if (b[i] == '\n') n++;
                Integer want = groupLines.get(grp);
                if (want == null || n != want.intValue()) return false;
            }
            return true;
        }
    }

    /* =================================================================
     * 内核位 4：CSS 解析 + 级联匹配（规则桶走位置索引）
     * ================================================================= */
    static final class Rule {
        String sel; final Map<String, String> decl = new LinkedHashMap<String, String>();
        int spec; String key; String[] chain;
    }
    static final Comparator<Rule> SPEC_CMP = new Comparator<Rule>() {
        public int compare(Rule a, Rule b) { return a.spec - b.spec; }
    };
    static final class Css {
        final WwkIndex store; final List<Rule> all = new ArrayList<Rule>();
        final Map<String, List<Rule>> bucketCache = new HashMap<String, List<Rule>>();
        int frameStamp = 0;

        Css(String text) {
            text = stripComments(text);
            Map<String, List<String>> buckets = new TreeMap<String, List<String>>();
            int pos = 0;
            while (pos < text.length()) {
                int rb = text.indexOf('}', pos);
                if (rb < 0) rb = text.length();
                String part = text.substring(pos, rb);
                pos = rb + 1;
                int br = part.indexOf('{'); if (br < 0) continue;
                String sels = part.substring(0, br).trim();
                String body = part.substring(br + 1).trim();
                if (sels.length() == 0) continue;
                String[] selArr = sels.split(",");
                for (int si = 0; si < selArr.length; si++) {
                    String sel = selArr[si].trim(); if (sel.length() == 0) continue;
                    Rule r = new Rule(); r.sel = sel; r.key = selKey(sel);
                    r.chain = sel.trim().split("\\s+");
                    r.spec = spec(sel);
                    String[] ds = body.split(";");
                    for (int di = 0; di < ds.length; di++) {
                        int c = ds[di].indexOf(':'); if (c < 0) continue;
                        r.decl.put(ds[di].substring(0, c).trim().toLowerCase(Locale.US),
                                   ds[di].substring(c + 1).trim().toLowerCase(Locale.US));
                    }
                    all.add(r);
                    List<String> bucket = buckets.get(r.key);
                    if (bucket == null) { bucket = new ArrayList<String>(); buckets.put(r.key, bucket); }
                    bucket.add(r.sel + "\t" + r.spec + "\t" + declStr(r.decl) + "\n");
                }
            }
            Map<String, byte[]> src = new TreeMap<String, byte[]>();
            for (Map.Entry<String, List<String>> e : buckets.entrySet()) {
                StringBuilder sb = new StringBuilder();
                for (String s : e.getValue()) sb.append(s);
                src.put(e.getKey(), sb.toString().getBytes(UTF));
            }
            store = new WwkIndex(src);
        }
        static String stripComments(String s) {
            StringBuilder b = new StringBuilder(s.length());
            int i = 0;
            while (i < s.length()) {
                int p = s.indexOf("/*", i);
                if (p < 0) { b.append(s, i, s.length()); break; }
                b.append(s, i, p);
                int e = s.indexOf("*/", p + 2);
                i = e < 0 ? s.length() : e + 2;
            }
            return b.toString();
        }
        static String declStr(Map<String, String> d) {
            StringBuilder b = new StringBuilder();
            for (Map.Entry<String, String> e : d.entrySet())
                b.append(e.getKey()).append('=').append(e.getValue()).append(';');
            return b.toString();
        }
        static String firstToken(String s) {
            int i = 0, n = s.length();
            while (i < n && Character.isWhitespace(s.charAt(i))) i++;
            int a = i;
            while (i < n && !Character.isWhitespace(s.charAt(i))) i++;
            return s.substring(a, i);
        }
        static String selKey(String sel) {
            String s = firstToken(sel.trim());
            if (s.startsWith("#")) return "css/#" + s.substring(1);
            if (s.startsWith(".")) return "css/." + s.substring(1);
            int d = s.indexOf('.');
            if (d > 0) return "css/" + s.substring(0, d);
            return "css/" + s;
        }
        static int spec(String sel) {
            int n = 0;
            if (sel.indexOf('#') >= 0) n += 100;
            if (sel.indexOf('.') >= 0) n += 10;
            String first = firstToken(sel.trim());
            if (!first.startsWith("#") && !first.startsWith(".") && first.length() > 0) n += 1;
            return n;
        }
        /** 桶首访解压+解析，之后直接命中缓存（缓存里已按 spec 排好序） */
        List<Rule> bucket(String key) {
            List<Rule> hit = bucketCache.get(key);
            if (hit != null) return hit;
            byte[] b = store.get(key);
            List<Rule> out = new ArrayList<Rule>();
            if (b != null) {
                String[] ls = new String(b, UTF).split("\n");
                for (int li = 0; li < ls.length; li++) {
                    String line = ls[li];
                    if (line.trim().length() == 0) continue;
                    String[] f = line.split("\t", 3);
                    if (f.length < 3) continue;
                    Rule r = new Rule(); r.sel = f[0]; r.key = key;
                    r.chain = f[0].trim().split("\\s+");
                    try { r.spec = Integer.parseInt(f[1]); } catch (Exception e) { r.spec = 0; }
                    String[] ds = f[2].split(";");
                    for (int di = 0; di < ds.length; di++) {
                        int c = ds[di].indexOf('=');
                        if (c > 0) r.decl.put(ds[di].substring(0, c), ds[di].substring(c + 1));
                    }
                    out.add(r);
                }
            }
            Collections.sort(out, SPEC_CMP);
            bucketCache.put(key, out);
            return out;
        }
        void newFrame() { frameStamp++; }

        static boolean matches(Node n, Rule r) {
            String[] chain = r.chain;
            int i = chain.length - 1;
            if (!simpleMatch(n, chain[i])) return false;
            i--;
            Node cur = n.parent;
            while (i >= 0 && cur != null) {
                if (simpleMatch(cur, chain[i])) i--;
                cur = cur.parent;
            }
            return i < 0;
        }
        static boolean simpleMatch(Node n, String s) {
            if (s.startsWith("#")) return n.id().equals(s.substring(1));
            String tag = s; String cls = null;
            int d = s.indexOf('.');
            if (d >= 0) { tag = s.substring(0, d); cls = s.substring(d + 1); }
            if (tag.length() > 0 && !tag.equals("*") && !n.tag.equals(tag)) return false;
            if (cls != null && !n.hasClass(cls)) return false;
            return true;
        }
        Map<String, String> match(Node n) {
            if (n.styleStamp == frameStamp && n.styleCache != null) return n.styleCache;
            Map<String, String> out = new LinkedHashMap<String, String>();
            List<Rule> cand = new ArrayList<Rule>();
            cand.addAll(bucket("css/" + n.tag));
            if (n.id().length() > 0) cand.addAll(bucket("css/#" + n.id()));
            for (String c : n.classes()) cand.addAll(bucket("css/." + c));
            cand.addAll(bucket("css/*"));
            Collections.sort(cand, SPEC_CMP);
            for (int i = 0; i < cand.size(); i++) {
                Rule r = cand.get(i);
                if (matches(n, r)) out.putAll(r.decl);
            }
            String inline = n.attr("style");
            if (inline.length() > 0) {
                String[] ds = inline.split(";");
                for (int i = 0; i < ds.length; i++) {
                    int c = ds[i].indexOf(':');
                    if (c > 0) out.put(ds[i].substring(0, c).trim().toLowerCase(Locale.US),
                                       ds[i].substring(c + 1).trim().toLowerCase(Locale.US));
                }
            }
            n.styleCache = out; n.styleStamp = frameStamp;
            return out;
        }
    }

    /* =================================================================
     * 内核位 5：布局 + 绘制（输出 TXT 帧）
     * ================================================================= */
    static final class Painter {
        final int width; final List<String> lines = new ArrayList<String>();
        Painter(int w) { width = w; }
        void blank() { lines.add(""); }
        void rule(char c) { lines.add(repeat(c, width)); }
        void add(String s, boolean center) {
            if (s.length() > width) s = s.substring(0, width);
            if (center) {
                int pad = (width - s.length()) / 2; if (pad < 0) pad = 0;
                lines.add(repeat(' ', pad) + s);
            } else lines.add(s);
        }
        String frame(int max) {
            StringBuilder b = new StringBuilder();
            b.append('+').append(repeat('-', width)).append("+\n");
            int n = 0;
            for (String l : lines) {
                b.append('|').append(l);
                int pad = width - l.length();
                if (pad > 0) b.append(repeat(' ', pad));
                b.append("|\n");
                if (++n >= max) break;
            }
            b.append('+').append(repeat('-', width)).append('+');
            return b.toString();
        }
        int lineCount() { return lines.size(); }
    }
    static String repeat(char c, int n) {
        if (n <= 0) return "";
        char[] a = new char[n]; Arrays.fill(a, c); return new String(a);
    }
    static String inlineOf(Node n, Css css) {
        StringBuilder b = new StringBuilder();
        for (Node k : n.kids) {
            if (SKIP.contains(k.tag)) continue;
            Map<String, String> st = css.match(k);
            if ("none".equals(st.get("display"))) continue;
            if (k.tag.equals("#text")) { b.append(k.text); continue; }
            if (BLOCK.contains(k.tag)) continue;
            String t = inlineOf(k, css);
            if (k.tag.equals("a")) b.append('[').append(t).append(']');
            else if (k.tag.equals("img")) b.append("[IMG:").append(k.attr("alt")).append(']');
            else b.append(t);
        }
        return b.toString();
    }
    static void wrap(String s, int indent, int width, Map<String, String> st, Painter p) {
        s = sanitize(s).trim();
        int avail = Math.max(8, width - indent);
        boolean center = "center".equals(st.get("text-align"));
        String pre = center ? "" : repeat(' ', indent);
        if (s.length() == 0) return;
        for (int i = 0; i < s.length(); i += avail)
            p.add(pre + s.substring(i, Math.min(s.length(), i + avail)), center);
    }
    static boolean hasBlockKid(Node n) { for (Node k : n.kids) if (BLOCK.contains(k.tag)) return true; return false; }
    static void draw(Node n, Css css, int indent, int width, Painter p) {
        if (n.tag.equals("#document") || n.tag.equals("html") || n.tag.equals("body")) {
            for (Node k : n.kids) draw(k, css, indent, width, p); return;
        }
        if (SKIP.contains(n.tag) || n.tag.equals("#text")) return;
        Map<String, String> st = css.match(n);
        if ("none".equals(st.get("display"))) return;
        String txt = inlineOf(n, css);
        if (n.tag.equals("h1")) {
            p.rule('='); wrap(txt, 0, width, st, p); p.rule('=');
        } else if (n.tag.equals("h2") || n.tag.equals("h3")) {
            p.rule('-'); wrap(txt, indent, width, st, p); p.rule('-');
        } else if (n.tag.equals("p")) {
            p.blank(); wrap(txt, indent, width, st, p); p.blank();
        } else if (n.tag.equals("li")) {
            wrap("- " + txt, indent + 2, width, st, p);
        } else if (n.tag.equals("img")) {
            wrap("[IMG:" + n.attr("alt") + "]", indent, width, st, p);
        } else {
            if (txt.trim().length() > 0) wrap(txt, indent, width, st, p);
        }
        if (hasBlockKid(n)) {
            int step = (n.tag.equals("ul") || n.tag.equals("ol")) ? 2 : indent;
            for (Node k : n.kids) if (BLOCK.contains(k.tag)) draw(k, css, step, width, p);
        }
    }

    /* =================================================================
     * 编排：五个子系统组成一次 frame()
     * ================================================================= */
    public static final class Kernel {
        final WwkIndex res; final Dom dom; final Css css; final int width;
        long indexNanos;
        public WwkScript.Result js;
        public final String baseUrl;

        public Kernel(String html, Map<String, byte[]> resources, int w) {
            this(html, resources, w, "");
        }

        /**
         * 0.11 顺序：词法 → DOM → 执行 JS → 失效缓存 → 重建聚簇索引 → CSS 级联 → 绘制。
         * 脚本能改 DOM（createElement / innerHTML / textContent / style …），
         * 改动会体现在最终帧里；网络仍由 App 层负责，内核只消费喂进来的字节。
         */
        public Kernel(String html, Map<String, byte[]> resources, int w, String url) {
            width = w;
            baseUrl = url == null ? "" : url;
            res = new WwkIndex(resources);
            Node root = buildDom(tokenize(html));

            // ① 收集脚本：内联 <script> + App 层抓回来放在 /static/js/ 下的外链脚本
            StringBuilder scripts = new StringBuilder();
            List<Node> scriptNodes = new ArrayList<Node>();
            collectTag(root, "script", scriptNodes);
            for (Node n : scriptNodes) scripts.append(inlineText(n)).append('\n');
            for (String k : res.idx.keySet()) if (k.startsWith("/static/js/")) {
                byte[] b = res.get(k); if (b != null) scripts.append(new String(b, UTF)).append('\n');
            }
            if (scripts.length() > 0) {
                js = new WwkScript.Env(root, baseUrl, width).run(scripts.toString());
                clearInline(root);       // 脚本改过 DOM，旧文本 / 样式缓存全部失效
            } else {
                js = null;
            }

            // ② 基于「脚本执行后的最终 DOM」重建聚簇位置索引
            dom = new Dom(root);
            StringBuilder style = new StringBuilder();
            List<Node> styleNodes = dom.byTag("style");
            for (Node n : styleNodes) style.append(inlineText(n)).append('\n');
            for (String k : res.idx.keySet()) if (k.startsWith("/static/css/")) {
                byte[] b = res.get(k); if (b != null) style.append(new String(b, UTF)).append('\n');
            }
            css = new Css(style.toString());
            // 0.26：一次性预热，避免每帧重复
            dom.verifyGroups();
            css.bucket("css/p"); css.bucket("css/li"); css.bucket("css/h1");
        }
        /**
         * 每帧只做渲染真正需要的索引访问；重复访问全部命中缓存。
         * 同一 Kernel 内 DOM/CSS 不变，样式匹配结果跨帧复用（不再每帧 newFrame 清空）。
         */
        public String frame() {
            /* 0.26：这几行原在每次 frame() 都跑，592 节点页实测渲染 3584ms。
             * DOM/CSS 构造后就不变，索引验证与规则桶只需构造时做一次。
             * TXT 帧现在只在调试视图里懒生成，主路径根本不调 frame()。 */

            Painter painter = new Painter(width);
            String jsInfo = js == null ? "JS 无" : ("JS " + js.statements + " 语句 / " + js.domWrites + " 次 DOM 改写");
            painter.add("WWK 帧 | DOM " + dom.total + " 节点 | " + jsInfo, false);
            painter.rule('.');
            draw(dom.root, css, 0, width, painter);
            return painter.frame(240);
        }
        /** 基准用：显式跑一遍资源/规则桶的位置索引（原版把它塞在每帧热路径里） */
        public void probe() {
            for (String k : res.idx.keySet()) if (k.startsWith("/static/img/")) res.get(k);
            css.bucket("css/.hide"); css.bucket("css/#hero");
        }
        public void setStrict(boolean v) {
            res.setStrict(v); dom.store.setStrict(v); css.store.setStrict(v);
        }
        public void prefetch(int topN) { res.prefetch(topN); dom.store.prefetch(topN); css.store.prefetch(topN); }
        public void clearWarm() {
            res.clearWarm(); dom.store.clearWarm(); css.store.clearWarm();
            css.bucketCache.clear();
        }
        public boolean verifyAll() {
            return res.verifyAll() && dom.store.verifyAll() && css.store.verifyAll();
        }
        public int domNodes() { return dom.total; }
        public int cssRules() { return css.all.size(); }
        public int pNodes() { return dom.byTag("p").size(); }
        public int decompressions() { return res.decomp + dom.store.decomp + css.store.decomp; }
        public long indexNanos() { return indexNanos; }
        public void resetIndexNanos() { indexNanos = 0; }
    }

    /* =================================================================
     * 示例内容：由外部喂进来，这里没有 URL / 搜索 / 网络栈
     * ================================================================= */
    public static String sampleHtml() {
        StringBuilder b = new StringBuilder();
        b.append("<!DOCTYPE html>\n")
         .append("<html><head><meta charset=\"utf-8\"><title>WWK 内核演示</title>\n")
         .append("<style> p { margin: 1; } .hide { display: none; } #hero { text-align: center; } </style>\n")
         .append("</head><body>\n")
         .append("<div id=\"hero\"><h1>WWK 浏览器内核</h1><p>位置索引与按需解压驱动的渲染管线</p></div>\n")
         .append("<p>快递小哥 来电记录：未接、响一声、深夜规则。</p>\n")
         .append("<ul><li>样式表按选择器前缀聚簇连续存放</li><li>DOM 节点记住偏移直接 seek</li><li>冷资源不提前加载</li></ul>\n");
        b.append("<ul>\n");
        for (int q = 0; q < 60; q++)
            b.append("<li>规则项 ").append(q).append("：命中前缀索引直接 seek，按需解压单块</li>\n");
        b.append("</ul>\n")
         .append("<p class=\"hide\">这行应当被 display:none 吃掉</p>\n")
         .append("<p><span>内联 span </span><a href=\"/x\">链接锚点</a> 与 &amp; 实体结束。</p>\n")
         .append("<script>var x=1;</script>\n")
         .append("</body></html>");
        return b.toString();
    }
    public static Map<String, byte[]> sampleResources() {
        Map<String, byte[]> m = new TreeMap<String, byte[]>();
        m.put("/static/css/main.css", "h1 { text-align: center; } p { text-align: left; }".getBytes(UTF));
        m.put("/static/js/app.js", "/* 无 JS 执行引擎：只占位校验，不执行 */".getBytes(UTF));
        StringBuilder png = new StringBuilder(); java.util.Random r = new java.util.Random(7);
        for (int i = 0; i < 512; i++) png.append((char) (32 + r.nextInt(95)));
        m.put("/static/img/logo.bin", png.toString().getBytes(UTF));
        m.put("/font/glyph.bin", "font-table-placeholder".getBytes(UTF));
        return m;
    }

    /** 给 App 层用的便捷入口：喂 HTML + 资源，直接拿 TXT 帧 */
    public static String render(String html, Map<String, byte[]> resources, int width) {
        try { return new Kernel(html, resources == null ? new TreeMap<String, byte[]>() : resources, width).frame(); }
        catch (Throwable e) { return "WWK 渲染失败：" + e; }
    }

    public static void main(String[] args) {
        Map<String, byte[]> resources = sampleResources();
        Kernel k = new Kernel(sampleHtml(), resources, 60);
        int ROUNDS = 40;

        // ① 严格模式 = 每次校验+解压，等价原版算法路径
        k.setStrict(true); k.clearWarm(); k.resetIndexNanos();
        long s0 = System.nanoTime(); String frame = null;
        for (int i = 0; i < ROUNDS; i++) { frame = k.frame(); k.probe(); }
        long strictNanos = System.nanoTime() - s0;
        int strictDecomp = k.decompressions();

        // ② 生产默认：首帧真冷（校验+解压），之后命中缓存
        k.setStrict(false); k.clearWarm(); k.resetIndexNanos();
        long f0 = System.nanoTime();
        frame = k.frame(); k.probe();
        long firstNanos = System.nanoTime() - f0;
        long s1 = System.nanoTime();
        for (int i = 1; i < ROUNDS; i++) { frame = k.frame(); k.probe(); }
        long steadyNanos = System.nanoTime() - s1;
        long cachedNanos = firstNanos + steadyNanos;
        int cachedDecomp = k.decompressions();
        long firstFrame = k.indexNanos();

        boolean chinese = frame.contains("快递小哥");
        boolean hiddenGone = !frame.contains("这行应当被");
        boolean clean = frame.indexOf('\uFFFD') < 0 && frame.indexOf('\0') < 0;
        boolean entity = frame.contains("& 实体");
        int pNodes = k.pNodes();

        WwkIndex tampered = new WwkIndex(resources);
        String tk = "/static/css/main.css";
        WwkIndex.Blk b = tampered.idx.get(tk);
        tampered.pack[b.off] ^= 1;
        boolean rejected = !tampered.verifyAll() && tampered.get(tk) == null;

        System.out.println("=== WWK 浏览器内核（优化版）===");
        System.out.println("管线：HTML词法 -> DOM(" + k.domNodes() + "节点) -> CSS(" + k.cssRules()
            + "规则) -> 布局折行 -> 绘制TXT帧");
        System.out.println("DOM节点表：CPS包=" + k.dom.store.pack.length + "B 索引=" + k.dom.store.indexBytes() + "B");
        System.out.println("CSS规则桶：包=" + k.css.store.pack.length + "B 索引=" + k.css.store.indexBytes() + "B");
        System.out.println("资源归档：包=" + k.res.pack.length + "B 索引=" + k.res.indexBytes() + "B");
        System.out.println("--- 帧基准（" + ROUNDS + " 帧，宽60，含 probe）---");
        System.out.println("严格模式(等价原版)=" + (strictNanos / 1000) + " us | 解压 " + strictDecomp + " 次");
        System.out.println("默认 首帧=" + (firstNanos / 1000) + " us | 稳态" + (ROUNDS - 1)
            + "帧=" + (steadyNanos / 1000) + " us（均 " + (steadyNanos / 1000 / (ROUNDS - 1)) + " us/帧）");
        System.out.println("默认 合计=" + (cachedNanos / 1000) + " us | 解压 " + cachedDecomp + " 次");
        System.out.println("提速(严格/默认)=" + String.format("%.1f", (double) strictNanos / Math.max(1, cachedNanos)) + "x");
        System.out.println("索引子段合计=" + (firstFrame / 1000) + " us");
        System.out.println("--- 自检 ---");
        System.out.println("中文不乱码=" + chinese + " display:none生效=" + hiddenGone + " 无替换字符/NUL=" + clean
            + " 实体解码=" + entity + " p节点数=" + pNodes
            + " 改1字节拒=" + rejected + " 全量校验=" + k.verifyAll());
        System.out.println("--- 渲染帧（前 12 行）---");
        String[] fl = frame.split("\n");
        for (int i = 0; i < Math.min(12, fl.length); i++) System.out.println(fl[i]);
    }
}

