import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;

public class OrigKernel {

    static final java.nio.charset.Charset UTF = StandardCharsets.UTF_8;

    /* =================================================================
     * 内核位 1：WWK 位置索引（长自 WWKARC2 内核）
     * 按 key 字典序聚簇 -> 同类连续 -> 每类一段 CPS -> 索引记偏移
     * ================================================================= */
    static final class WwkIndex {
        static final class Blk {
            final String key, group; final int off, compLen, rawLen; final long tag;
            Blk(String k, String g, int o, int c, int r, long t) {
                key=k; group=g; off=o; compLen=c; rawLen=r; tag=t;
            }
        }
        final byte[] pack;
        final LinkedHashMap<String,Blk> idx = new LinkedHashMap<>();
        final Map<String,byte[]> warm = new HashMap<>();
        final Map<String,Integer> heat = new HashMap<>();
        final String[] keys;
        int decomp;

        static String groupOf(String k) {
            int p = k.indexOf('/');
            if (p < 0) return k;
            int q = k.indexOf('/', p+1);
            return q < 0 ? k.substring(0,p+1) : k.substring(0,q+1);
        }

        WwkIndex(Map<String,byte[]> src) {
            List<String> ks = new ArrayList<>(src.keySet());
            Collections.sort(ks);                       // 字典序 => 同组连续，绝不交错
            ByteArrayOutputStream all = new ByteArrayOutputStream();
            for (String k : ks) {
                byte[] r = src.get(k);
                byte[] c = cps(r);
                int off = all.size();
                all.write(c, 0, c.length);
                idx.put(k, new Blk(k, groupOf(k), off, c.length, r.length,
                                   mix64(c, 0, c.length)));
                heat.put(k, 0);
            }
            pack = all.toByteArray();
            keys = ks.toArray(new String[0]);
        }

        /** 按 key O(1) 定位 -> seek -> 校验 -> 只解压这一段 */
        byte[] get(String k) {
            byte[] w = warm.get(k);
            if (w != null) { bump(k); return w; }
            Blk b = idx.get(k);
            if (b == null) return null;
            bump(k);
            if (mix64(pack, b.off, b.compLen) != b.tag) return null;   // 改 1 字节即拒
            byte[] r = uncps(pack, b.off, b.compLen, b.rawLen);
            decomp++;
            return r;
        }
        void bump(String k) { heat.merge(k, 1, Integer::sum); }

        /** 只记「被点了几次」，常点的 TopN 空闲提前驻留；冷数据不提前加载 */
        void prefetch(int topN) {
            List<String> order = new ArrayList<>(idx.keySet());
            order.sort((a,b) -> Integer.compare(heat.getOrDefault(b,0), heat.getOrDefault(a,0)));
            for (int i=0; i<Math.min(topN, order.size()); i++) {
                String k = order.get(i);
                if (warm.containsKey(k)) continue;
                Blk b = idx.get(k);
                if (mix64(pack,b.off,b.compLen) == b.tag)
                    warm.put(k, uncps(pack,b.off,b.compLen,b.rawLen));
            }
        }
        void clearWarm() { warm.clear(); }

        /** 「记住哪一类在哪一段」——把组的偏移区间摊开给人看 */
        String groupRange(String g) {
            int s=Integer.MAX_VALUE, e=-1, c=0;
            for (Blk b : idx.values()) if (b.group.equals(g)) {
                s=Math.min(s,b.off); e=Math.max(e,b.off+b.compLen); c++;
            }
            return c==0 ? "无" : (s+"~"+e+" B / "+c+" 块 / "+(e-s)+" B");
        }
        Set<String> groups() {
            Set<String> g = new LinkedHashSet<>();
            for (Blk b : idx.values()) g.add(b.group);
            return g;
        }
        int indexBytes() { return idx.size()*48 + 64; }

        /* CPS 单块压缩位：3 字节哈希链 + LZSS 回指 + 字面段打包
         * token 0 = 字面段(0,len,bytes...)   token 1 = 回指(1,dist,len)
         * 字面段打包避免「每字节 2 字节」把短文本撑胖。 */
        static int h3(byte[] a, int i) {
            return (((a[i]&0xff)<<8) ^ (a[i+1]&0xff) ^ ((a[i+2]&0xff)<<4)) & 0xffff;
        }
        static void flushLit(ByteArrayOutputStream out, ByteArrayOutputStream lit) {
            byte[] a=lit.toByteArray(); int p=0;
            while (p<a.length) {
                int n=Math.min(255, a.length-p);
                out.write(0); out.write(n); out.write(a,p,n); p+=n;
            }
            lit.reset();
        }
        static byte[] cps(byte[] in) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            ByteArrayOutputStream lit = new ByteArrayOutputStream();
            int[] head = new int[65536]; Arrays.fill(head, -1);
            int[] prev = new int[in.length]; Arrays.fill(prev, -1);
            int i = 0;
            while (i < in.length) {
                int bestL=0, bestD=0;
                if (i+3 <= in.length) {
                    int h = h3(in,i), cand = head[h], tries = 0;
                    while (cand >= 0 && tries++ < 8) {
                        int d = i-cand;
                        if (d>0 && d<=255) {
                            int l=0;
                            while (l<255 && i+l<in.length && in[cand+l]==in[i+l]) l++;
                            if (l>=3 && l>bestL) { bestL=l; bestD=d; if (l>=64) break; }
                        }
                        cand = prev[cand];
                    }
                }
                if (bestL>=3) {
                    flushLit(out, lit);
                    out.write(1); out.write(bestD); out.write(bestL);
                    for (int q=i; q<i+bestL && q+3<=in.length; q++) {
                        int h=h3(in,q); prev[q]=head[h]; head[h]=q;
                    }
                    i+=bestL;
                } else {
                    lit.write(in[i]&0xff);
                    if (i+3 <= in.length) { int h=h3(in,i); prev[i]=head[h]; head[h]=i; }
                    i++;
                }
            }
            flushLit(out, lit);
            return out.toByteArray();
        }
        static byte[] uncps(byte[] pack, int off, int len, int rawLen) {
            byte[] o = new byte[rawLen];
            int p=off, end=off+len, w=0;
            while (p<end && w<rawLen) {
                int t = pack[p++]&0xff;
                if (t==0) {
                    int n = pack[p++]&0xff;
                    for (int k=0;k<n && p<end && w<rawLen;k++) o[w++]=pack[p++];
                } else {
                    int d = pack[p++]&0xff, l = pack[p++]&0xff;
                    for (int k=0;k<l && w<rawLen;k++) { o[w]=o[w-d]; w++; }
                }
            }
            return w==rawLen ? o : Arrays.copyOf(o,w);
        }
        /* 自研 64 位完整性校验：8 路状态字海绵，无 SHA / MD5 */
        static long mix64(byte[] a, int off, int len) {
            long seed = 0x9E3779B97F4A7C15L;
            long[] s = new long[8];
            for (int k=0;k<8;k++) s[k] = seed ^ (0x5851F42D4C957F2DL*(k+1));
            for (int i=off;i<off+len;i++) {
                int r = (i-off)&7;
                s[r] ^= (a[i]&0xffL);
                s[r] = Long.rotateLeft(s[r],17) * 0xBF58476D1CE4E5B9L + seed;
                s[(r+3)&7] ^= Long.rotateRight(s[r],29);
            }
            long h = seed;
            for (int k=0;k<8;k++) { h ^= Long.rotateLeft(s[k]*0x94D049BB133111EBL, 13*(k+1)); h = Long.rotateLeft(h,7)+k; }
            return h;
        }
    }

    /* =================================================================
     * 内核位 2：HTML 词法分析器
     * ================================================================= */
    static final class Tok {
        static final int START=1, END=2, TEXT=3, COMMENT=4, DOCTYPE=5;
        int type; String name="", data="";
        Map<String,String> attrs = new LinkedHashMap<>();
    }
    static void addText(List<Tok> out, String s) {
        s = decode(s);
        if (s.isEmpty()) return;
        Tok t = new Tok(); t.type=Tok.TEXT; t.data=s; out.add(t);
    }
    static int tagEnd(String s, int lt) {
        char q = 0;
        for (int i=lt+1;i<s.length();i++) {
            char c = s.charAt(i);
            if (q!=0) { if (c==q) q=0; continue; }
            if (c=='"' || c=='\'') { q=c; continue; }
            if (c=='>') return i;
        }
        return s.length()-1;
    }
    static int firstWs(String s) {
        for (int i=0;i<s.length();i++) if (Character.isWhitespace(s.charAt(i))) return i;
        return -1;
    }
    static Map<String,String> parseAttrs(String s) {
        Map<String,String> m = new LinkedHashMap<>();
        int i=0, n=s.length();
        while (i<n) {
            while (i<n && Character.isWhitespace(s.charAt(i))) i++;
            if (i>=n) break;
            int a=i;
            while (i<n && !Character.isWhitespace(s.charAt(i)) && s.charAt(i)!='=' && s.charAt(i)!='/') i++;
            String k = s.substring(a,i).toLowerCase();
            while (i<n && Character.isWhitespace(s.charAt(i))) i++;
            String v = "";
            if (i<n && s.charAt(i)=='=') {
                i++;
                while (i<n && Character.isWhitespace(s.charAt(i))) i++;
                if (i<n && (s.charAt(i)=='"'||s.charAt(i)=='\'')) {
                    char q=s.charAt(i++); int b=i;
                    while (i<n && s.charAt(i)!=q) i++;
                    v=s.substring(b,Math.min(i,n)); if (i<n) i++;
                } else {
                    int b=i; while (i<n && !Character.isWhitespace(s.charAt(i))) i++;
                    v=s.substring(b,i);
                }
            }
            if (!k.isEmpty()) m.put(k, decode(v));
        }
        return m;
    }
    static int indexOfIgnoreCase(String s, String needle, int from) {
        return s.toLowerCase(Locale.ROOT).indexOf(needle.toLowerCase(Locale.ROOT), from);
    }
    static List<Tok> tokenize(String s) {
        List<Tok> out = new ArrayList<>();
        int i=0, n=s.length();
        while (i<n) {
            int lt = s.indexOf('<', i);
            if (lt<0) { addText(out, s.substring(i)); break; }
            if (lt>i) addText(out, s.substring(i,lt));
            if (s.startsWith("<!--", lt)) {
                int e=s.indexOf("-->",lt+4);
                Tok t=new Tok(); t.type=Tok.COMMENT; t.data=s.substring(lt+4, e<0?n:e); out.add(t);
                i = e<0 ? n : e+3; continue;
            }
            if (s.regionMatches(true, lt, "<!DOCTYPE", 0, 9)) {
                int e=tagEnd(s,lt);
                Tok t=new Tok(); t.type=Tok.DOCTYPE; t.data=s.substring(lt,e); out.add(t);
                i=e+1; continue;
            }
            if (s.startsWith("</", lt)) {
                int e=tagEnd(s,lt);
                Tok t=new Tok(); t.type=Tok.END; t.name=s.substring(lt+2,e).trim().toLowerCase(Locale.ROOT);
                out.add(t); i=e+1; continue;
            }
            int e=tagEnd(s,lt);
            String raw=s.substring(lt+1,e).trim();
            boolean self=raw.endsWith("/");
            if (self) raw=raw.substring(0,raw.length()-1).trim();
            int sp=firstWs(raw);
            String name=(sp<0?raw:raw.substring(0,sp)).toLowerCase(Locale.ROOT);
            Tok t=new Tok(); t.type=Tok.START; t.name=name;
            t.attrs=parseAttrs(sp<0?"":raw.substring(sp));
            if (name.isEmpty()) { i=e+1; continue; }
            out.add(t); i=e+1;
            if (name.equals("script") || name.equals("style")) {
                int ce=indexOfIgnoreCase(s, "</"+name, i);
                if (ce<0) ce=n;
                Tok tx=new Tok(); tx.type=Tok.TEXT; tx.data=s.substring(i,ce); out.add(tx);
                Tok en=new Tok(); en.type=Tok.END; en.name=name; out.add(en);
                int gt=s.indexOf('>',ce); i = gt<0 ? n : gt+1;
            }
        }
        return out;
    }
    static String decode(String s) {
        if (s.indexOf('&')<0) return s;
        StringBuilder b=new StringBuilder();
        for (int i=0;i<s.length();) {
            if (s.charAt(i)!='&') { b.append(s.charAt(i++)); continue; }
            int sc=s.indexOf(';', i+1);
            if (sc<0 || sc-i>10) { b.append('&'); i++; continue; }
            String e=s.substring(i+1,sc);
            String r=null;
            switch (e) {
                case "amp": r="&"; break; case "lt": r="<"; break; case "gt": r=">"; break;
                case "quot": r="\""; break; case "apos": r="'"; break;
                case "nbsp": r=" "; break; case "copy": r="(c)"; break;
                default:
                    if (e.startsWith("#x") || e.startsWith("#X")) {
                        try { r=new String(Character.toChars(Integer.parseInt(e.substring(2),16))); } catch(Exception ignored){}
                    } else if (e.startsWith("#")) {
                        try { r=new String(Character.toChars(Integer.parseInt(e.substring(1)))); } catch(Exception ignored){}
                    }
            }
            if (r==null) { b.append('&'); i++; } else { b.append(r); i=sc+1; }
        }
        return b.toString();
    }
    static String sanitize(String s) {
        StringBuilder b=new StringBuilder();
        for (int i=0;i<s.length();i++) {
            char c=s.charAt(i);
            if (c=='\r'||c=='\n'||c=='\t') b.append(' ');
            else if (c<0x20 || c==0xFFFD) continue;
            else b.append(c);
        }
        return b.toString();
    }

    /* =================================================================
     * 内核位 3：DOM 树 + 聚簇节点表（位置索引内化在这里）
     * ================================================================= */
    static final Set<String> VOID = new HashSet<>(Arrays.asList(
        "br","img","meta","link","input","hr","area","base","col","embed","source","track","wbr"));
    static final Set<String> BLOCK = new HashSet<>(Arrays.asList(
        "html","body","head","div","p","h1","h2","h3","h4","h5","h6",
        "ul","ol","li","section","article","header","footer","blockquote",
        "pre","table","tr","td","th","form","nav","main","aside"));
    static final Set<String> SKIP = new HashSet<>(Arrays.asList(
        "script","style","meta","link","title","head"));

    static final class Node {
        final String tag;
        Map<String,String> attrs = new LinkedHashMap<>();
        final List<Node> kids = new ArrayList<>();
        Node parent; String text=""; int order;
        Node(String t) { tag=t; }
        String attr(String k) { return attrs.getOrDefault(k,""); }
        String id() { return attr("id"); }
        boolean hasClass(String c) { for (String x : attr("class").trim().split("\\s+")) if (x.equals(c)) return true; return false; }
        List<String> classes() { List<String> l=new ArrayList<>(); for (String x:attr("class").trim().split("\\s+")) if(!x.isEmpty()) l.add(x); return l; }
    }
    static void collect(Node n, List<Node> all, int[] ord) {
        n.order = ord[0]++;
        all.add(n);
        for (Node k : n.kids) collect(k, all, ord);
    }
    static Node topTag(Deque<Node> st, String tag) {
        for (Node n : st) if (n.tag.equals(tag)) return n;
        return null;
    }
    static void closeTo(Deque<Node> st, Node target) {
        while (st.size()>1 && st.peek()!=target) st.pop();
        if (st.peek()==target) st.pop();
    }
    static Dom buildDom(List<Tok> toks) {
        Node root = new Node("#document");
        Deque<Node> st = new ArrayDeque<>(); st.push(root);
        for (Tok t : toks) {
            if (t.type==Tok.START) {
                String tag=t.name;
                if (BLOCK.contains(tag) && st.peek()!=null && st.peek().tag.equals("p")) st.pop();
                if (tag.equals("li") && st.peek()!=null && st.peek().tag.equals("li")) st.pop();
                Node n=new Node(tag); n.attrs=t.attrs; n.parent=st.peek();
                st.peek().kids.add(n);
                if (!VOID.contains(tag)) st.push(n);
            } else if (t.type==Tok.END) {
                Node m=topTag(st,t.name);
                if (m!=null && m!=st.peek()) closeTo(st,m);
                else if (m==st.peek()) st.pop();
            } else if (t.type==Tok.TEXT) {
                String d=sanitize(t.data);
                if (d.isEmpty()) continue;
                Node n=new Node("#text"); n.text=d; n.parent=st.peek(); st.peek().kids.add(n);
            }
        }
        return new Dom(root);
    }
    static String domGroup(String tag) {
        if (tag.equals("#text")) return "dom/txt";
        if (tag.equals("#document") || tag.equals("html")) return "dom/root";
        if (BLOCK.contains(tag)) return "dom/blk";
        return "dom/inl";
    }
    static final class Dom {
        final Node root; final Node[] clustered;
        final Map<String,int[]> ranges = new LinkedHashMap<>();
        final Map<String,String> tagGroup = new LinkedHashMap<>();
        final Map<String,Integer> groupLines = new LinkedHashMap<>();
        final WwkIndex store;
        int total;
        Dom(Node r) {
            root=r;
            List<Node> all=new ArrayList<>(); collect(r, all, new int[]{0});
            // 先按「大类」聚簇，段内再按 tag 连续、按文档序排列
            all.sort((a,b) -> {
                int c=domGroup(a.tag).compareTo(domGroup(b.tag));
                if (c!=0) return c;
                c=a.tag.compareTo(b.tag);
                return c!=0?c:Integer.compare(a.order,b.order);
            });
            clustered=all.toArray(new Node[0]); total=all.size();
            Map<String,StringBuilder> g=new TreeMap<>();
            int idx=0;
            while (idx<clustered.length) {
                String grp=domGroup(clustered[idx].tag);
                StringBuilder sb=g.computeIfAbsent(grp, k->new StringBuilder());
                String tag=clustered[idx].tag;
                int tstart=idx;
                while (idx<clustered.length && domGroup(clustered[idx].tag).equals(grp)) {
                    if (!clustered[idx].tag.equals(tag)) {
                        ranges.put(tag, new int[]{tstart, idx-tstart});
                        tagGroup.put(tag, grp);
                        tag=clustered[idx].tag; tstart=idx;
                    }
                    Node x=clustered[idx];
                    sb.append(x.order).append('\t').append(x.tag).append('\t')
                      .append(x.id()).append('\t').append(x.attr("class")).append('\t')
                      .append(sanitize(inlineText(x))).append('\n');
                    idx++;
                }
                ranges.put(tag, new int[]{tstart, idx-tstart});
                tagGroup.put(tag, grp);
                int lines=0; for (int i=0;i<sb.length();i++) if (sb.charAt(i)=='\n') lines++;
                groupLines.put(grp, lines);
            }
            Map<String,byte[]> src=new TreeMap<>();
            for (Map.Entry<String,StringBuilder> e : g.entrySet())
                src.put(e.getKey(), e.getValue().toString().getBytes(UTF));
            store=new WwkIndex(src);
        }
        /** 走位置索引 -> 校验 -> 按需解压整段 -> 按区间 O(1) 取该类节点 */
        List<Node> byTag(String tag) {
            String grp=tagGroup.get(tag);
            int[] rg=ranges.get(tag);
            if (grp==null || rg==null) return Collections.emptyList();
            byte[] b=store.get(grp);
            if (b==null) return Collections.emptyList();
            int lines=0; for (int i=0;i<b.length;i++) if (b[i]=='\n') lines++;
            if (lines != groupLines.getOrDefault(grp,-1)) return Collections.emptyList();
            List<Node> out=new ArrayList<>();
            for (int i=rg[0]; i<rg[0]+rg[1]; i++) out.add(clustered[i]);
            return out;
        }
    }
    static String inlineText(Node n) {
        if (n.tag.equals("#text")) return n.text;
        StringBuilder b=new StringBuilder();
        for (Node k : n.kids) if (!SKIP.contains(k.tag)) b.append(inlineText(k));
        return b.toString();
    }

    /* =================================================================
     * 内核位 4：CSS 解析 + 级联匹配（规则桶走位置索引）
     * ================================================================= */
    static final class Rule {
        String sel; final Map<String,String> decl=new LinkedHashMap<>(); int spec; String key;
    }
    static final class Css {
        final WwkIndex store; final List<Rule> all=new ArrayList<>();
        Css(String text) {
            text = text.replaceAll("/\\*.*?\\*/", "");
            Map<String,List<String>> buckets = new TreeMap<>();
            for (String part : text.split("\\}")) {
                int br=part.indexOf('{'); if (br<0) continue;
                String sels=part.substring(0,br).trim();
                String body=part.substring(br+1).trim();
                if (sels.isEmpty()) continue;
                for (String sel : sels.split(",")) {
                    sel=sel.trim(); if (sel.isEmpty()) continue;
                    Rule r=new Rule(); r.sel=sel; r.key=selKey(sel); r.spec=spec(sel);
                    for (String d : body.split(";")) {
                        int c=d.indexOf(':'); if (c<0) continue;
                        r.decl.put(d.substring(0,c).trim().toLowerCase(Locale.ROOT),
                                   d.substring(c+1).trim().toLowerCase(Locale.ROOT));
                    }
                    all.add(r);
                    buckets.computeIfAbsent(r.key, k->new ArrayList<>())
                           .add(r.sel+"\t"+r.spec+"\t"+declStr(r.decl)+"\n");
                }
            }
            Map<String,byte[]> src=new TreeMap<>();
            for (Map.Entry<String,List<String>> e : buckets.entrySet()) {
                StringBuilder sb=new StringBuilder(); for (String s:e.getValue()) sb.append(s);
                src.put(e.getKey(), sb.toString().getBytes(UTF));
            }
            store=new WwkIndex(src);
        }
        static String declStr(Map<String,String> d) {
            StringBuilder b=new StringBuilder();
            for (Map.Entry<String,String> e:d.entrySet()) b.append(e.getKey()).append('=').append(e.getValue()).append(';');
            return b.toString();
        }
        static String selKey(String sel) {
            String s=sel.trim().split("\\s+")[0];
            if (s.startsWith("#")) return "css/#"+s.substring(1);
            if (s.startsWith(".")) return "css/."+s.substring(1);
            int d=s.indexOf('.');
            if (d>0) return "css/"+s.substring(0,d);
            return "css/"+s;
        }
        static int spec(String sel) {
            int n=0;
            if (sel.contains("#")) n+=100;
            if (sel.contains(".")) n+=10;
            String first=sel.trim().split("\\s+")[0];
            if (!first.startsWith("#") && !first.startsWith(".") && !first.isEmpty()) n+=1;
            return n;
        }
        List<Rule> bucket(String key) {
            byte[] b=store.get(key);
            List<Rule> out=new ArrayList<>();
            if (b==null) return out;
            for (String line : new String(b,UTF).split("\n")) {
                if (line.trim().isEmpty()) continue;
                String[] f=line.split("\t",3);
                if (f.length<3) continue;
                Rule r=new Rule(); r.sel=f[0]; r.key=key;
                try { r.spec=Integer.parseInt(f[1]); } catch(Exception e){ r.spec=0; }
                for (String d : f[2].split(";")) {
                    int c=d.indexOf('='); if (c>0) r.decl.put(d.substring(0,c), d.substring(c+1));
                }
                out.add(r);
            }
            return out;
        }
        static boolean matches(Node n, String sel) {
            String[] chain = sel.trim().split("\\s+");
            int i=chain.length-1;
            if (!simpleMatch(n, chain[i])) return false;
            i--;
            Node cur = n.parent;
            while (i>=0 && cur!=null) {
                if (simpleMatch(cur, chain[i])) i--;
                cur=cur.parent;
            }
            return i<0;
        }
        static boolean simpleMatch(Node n, String s) {
            if (s.startsWith("#")) return n.id().equals(s.substring(1));
            String tag=s; String cls=null;
            int d=s.indexOf('.');
            if (d>=0) { tag=s.substring(0,d); cls=s.substring(d+1); }
            if (!tag.isEmpty() && !tag.equals("*") && !n.tag.equals(tag)) return false;
            if (cls!=null && !n.hasClass(cls)) return false;
            return true;
        }
        Map<String,String> match(Node n) {
            Map<String,String> out=new LinkedHashMap<>();
            List<Rule> cand=new ArrayList<>();
            cand.addAll(bucket("css/"+n.tag));
            if (!n.id().isEmpty()) cand.addAll(bucket("css/#"+n.id()));
            for (String c : n.classes()) cand.addAll(bucket("css/."+c));
            cand.addAll(bucket("css/*"));
            cand.sort(Comparator.comparingInt(r -> r.spec));
            for (Rule r : cand) if (matches(n, r.sel)) out.putAll(r.decl);
            // 内联 style 最高优先级
            String inline=n.attr("style");
            if (!inline.isEmpty()) for (String d:inline.split(";")) {
                int c=d.indexOf(':'); if (c>0) out.put(d.substring(0,c).trim().toLowerCase(Locale.ROOT), d.substring(c+1).trim().toLowerCase(Locale.ROOT));
            }
            return out;
        }
    }

    /* =================================================================
     * 内核位 5：布局 + 绘制（输出 TXT 帧）
     * ================================================================= */
    static final class Painter {
        final int width; final List<String> lines=new ArrayList<>();
        Painter(int w) { width=w; }
        void blank() { lines.add(""); }
        void rule(char c) { StringBuilder b=new StringBuilder(); for(int i=0;i<width;i++) b.append(c); lines.add(b.toString()); }
        void add(String s, boolean center) {
            if (s.length()>width) s=s.substring(0,width);
            if (center) {
                int pad=(width-s.length())/2; if (pad<0) pad=0;
                StringBuilder b=new StringBuilder(); for(int i=0;i<pad;i++) b.append(' '); b.append(s);
                lines.add(b.toString());
            } else lines.add(s);
        }
        String frame(int max) {
            StringBuilder b=new StringBuilder();
            b.append('+'); for(int i=0;i<width;i++) b.append('-'); b.append("+\n");
            int n=0;
            for (String l:lines) { b.append('|').append(l); for(int i=l.length();i<width;i++) b.append(' '); b.append("|\n"); if(++n>=max) break; }
            b.append('+'); for(int i=0;i<width;i++) b.append('-'); b.append('+');
            return b.toString();
        }
        int lineCount() { return lines.size(); }
    }
    static String inlineOf(Node n, Css css) {
        StringBuilder b=new StringBuilder();
        for (Node k : n.kids) {
            if (SKIP.contains(k.tag)) continue;
            if ("none".equals(css.match(k).getOrDefault("display",""))) continue;
            if (k.tag.equals("#text")) { b.append(k.text); continue; }
            if (BLOCK.contains(k.tag)) continue;
            String t=inlineOf(k,css);
            if (k.tag.equals("a")) b.append('[').append(t).append(']');
            else if (k.tag.equals("img")) b.append("[IMG:").append(k.attr("alt")).append(']');
            else b.append(t);
        }
        return b.toString();
    }
    static void wrap(String s, int indent, int width, Map<String,String> st, Painter p) {
        s=sanitize(s).trim();
        int avail=Math.max(8, width-indent);
        boolean center="center".equals(st.getOrDefault("text-align",""));
        String pre=center?"":repeat(' ',indent);
        if (s.isEmpty()) return;
        for (int i=0;i<s.length();i+=avail) {
            String seg=s.substring(i, Math.min(s.length(), i+avail));
            p.add(pre+seg, center);
        }
    }
    static String repeat(char c,int n){ StringBuilder b=new StringBuilder(); for(int i=0;i<n;i++) b.append(c); return b.toString(); }
    static boolean hasBlockKid(Node n) { for (Node k:n.kids) if (BLOCK.contains(k.tag)) return true; return false; }
    static void draw(Node n, Css css, int indent, int width, Painter p) {
        if (n.tag.equals("#document")||n.tag.equals("html")||n.tag.equals("body")) {
            for (Node k:n.kids) draw(k,css,indent,width,p); return;
        }
        if (SKIP.contains(n.tag) || n.tag.equals("#text")) return;
        Map<String,String> st=css.match(n);
        if ("none".equals(st.getOrDefault("display",""))) return;
        String txt=inlineOf(n,css);
        if (n.tag.equals("h1")) {
            p.rule('='); wrap(txt,0,width,st,p); p.rule('=');
        } else if (n.tag.equals("h2")||n.tag.equals("h3")) {
            p.rule('-'); wrap(txt,indent,width,st,p); p.rule('-');
        } else if (n.tag.equals("p")) {
            p.blank(); wrap(txt,indent,width,st,p); p.blank();
        } else if (n.tag.equals("li")) {
            wrap("- "+txt,indent+2,width,st,p);
        } else if (n.tag.equals("img")) {
            wrap("[IMG:"+n.attr("alt")+"]",indent,width,st,p);
        } else {
            if (!txt.trim().isEmpty()) wrap(txt,indent,width,st,p);
        }
        if (hasBlockKid(n)) {
            int step = (n.tag.equals("ul")||n.tag.equals("ol")) ? 2 : indent;
            for (Node k:n.kids) if (BLOCK.contains(k.tag)) draw(k,css,step,width,p);
        }
    }

    /* =================================================================
     * 编排：五个子系统组成一次 frame()
     * ================================================================= */
    static final class Kernel {
        final WwkIndex res; final Dom dom; final Css css; final int width;
        long indexNanos;
        Kernel(String html, Map<String,byte[]> resources, int w) {
            width=w;
            res=new WwkIndex(resources);
            dom=buildDom(tokenize(html));
            StringBuilder style=new StringBuilder();
            for (Node n : dom.byTag("style")) style.append(inlineText(n)).append('\n');
            // 用资源归档里以 /static/css/ 开头的样式表（按 key 取，不联网）
            for (String k : res.idx.keySet()) if (k.startsWith("/static/css/")) {
                byte[] b=res.get(k); if (b!=null) style.append(new String(b,UTF)).append('\n');
            }
            css=new Css(style.toString());
        }
        String frame() {
            long a=System.nanoTime();
            // 三个查询都走位置索引 + 校验 + 按需解压
            int h1=dom.byTag("h1").size(), p=dom.byTag("p").size(), li=dom.byTag("li").size();
            for (String k : res.idx.keySet()) if (k.startsWith("/static/img/")) res.get(k);
            // 样式规则桶同样按前缀 O(1) 定位
            css.bucket("css/p"); css.bucket("css/li"); css.bucket("css/h1");
            css.bucket("css/.hide"); css.bucket("css/#hero");
            indexNanos += System.nanoTime()-a;
            Painter painter=new Painter(width);
            painter.add("WWK 内核帧 | DOM "+dom.total+" 节点 | h1="+h1+" p="+p+" li="+li, false);
            painter.rule('.');
            draw(dom.root, css, 0, width, painter);
            return painter.frame(240);
        }
        void prefetch(int topN) { res.prefetch(topN); dom.store.prefetch(topN); css.store.prefetch(topN); }
        void clearWarm() { res.clearWarm(); dom.store.clearWarm(); css.store.clearWarm(); }
    }

    /* =================================================================
     * 示例：内容由外部喂进来，这里没有 URL、没有搜索、没有网络栈
     * ================================================================= */
    static String sampleHtml() {
        StringBuilder b=new StringBuilder();
        b.append("<!DOCTYPE html>\n")
         .append("<html><head><meta charset=\"utf-8\"><title>WWK 内核演示</title>\n")
         .append("<style> p { margin: 1; } .hide { display: none; } #hero { text-align: center; } </style>\n")
         .append("</head><body>\n")
         .append("<div id=\"hero\"><h1>WWK 浏览器内核</h1><p>位置索引与按需解压驱动的渲染管线</p></div>\n")
         .append("<p>快递小哥 来电记录：未接、响一声、深夜规则。</p>\n")
         .append("<ul><li>样式表按选择器前缀聚簇连续存放</li><li>DOM 节点记住偏移直接 seek</li><li>冷资源不提前加载</li></ul>\n");
        // 一段结构化重复的列表，模拟真实页面的同构节点（CPS 吃的就是这个）
        b.append("<ul>\n");
        for (int q=0;q<60;q++)
            b.append("<li>规则项 ").append(q).append("：命中前缀索引直接 seek，按需解压单块</li>\n");
        b.append("</ul>\n")
         .append("<p class=\"hide\">这行应当被 display:none 吃掉</p>\n")
         .append("<p><span>内联 span </span><a href=\"/x\">链接锚点</a> 与 &amp; 实体结束。</p>\n")
         .append("<script>var x=1;</script>\n")
         .append("</body></html>");
        return b.toString();
    }

    static Map<String,byte[]> sampleResources() {
        Map<String,byte[]> m=new TreeMap<>();
        m.put("/static/css/main.css", "h1 { text-align: center; } p { text-align: left; }".getBytes(UTF));
        m.put("/static/js/app.js", "/* 无 JS 执行引擎：只占位校验，不执行 */".getBytes(UTF));
        StringBuilder png=new StringBuilder(); Random r=new Random(7);
        for (int i=0;i<512;i++) png.append((char)(32+r.nextInt(95)));
        m.put("/static/img/logo.bin", png.toString().getBytes(UTF));
        m.put("/font/glyph.bin", "font-table-placeholder".getBytes(UTF));
        return m;
    }

    public static void main(String[] args) {
        Map<String,byte[]> resources=sampleResources();
        Kernel k=new Kernel(sampleHtml(), resources, 60);
        int ROUNDS=40, TOPN=4;

        k.clearWarm(); k.indexNanos=0;
        long t0=System.nanoTime(); String frame=null;
        for (int i=0;i<ROUNDS;i++) frame=k.frame();
        long cold=System.nanoTime()-t0;
        long coldIdx=k.indexNanos;

        k.prefetch(TOPN); k.indexNanos=0;
        long t1=System.nanoTime();
        for (int i=0;i<ROUNDS;i++) frame=k.frame();
        long hot=System.nanoTime()-t1;
        long hotIdx=k.indexNanos;

        boolean chinese = frame.contains("快递小哥");
        boolean hiddenGone = !frame.contains("这行应当被");
        boolean clean = frame.indexOf('\uFFFD')<0 && frame.indexOf('\0')<0;
        boolean entity = frame.contains("& 实体");
        int pNodes = k.dom.byTag("p").size();

        WwkIndex tampered=new WwkIndex(resources);
        String tk="/static/css/main.css";
        WwkIndex.Blk b=tampered.idx.get(tk);
        tampered.pack[b.off]^=1;
        boolean rejected = tampered.get(tk)==null;

        System.out.println("=== WWK 浏览器内核 ===");
        System.out.println("管线：HTML词法 -> DOM("+k.dom.total+"节点) -> CSS("+k.css.all.size()+"规则) -> 布局折行 -> 绘制TXT帧");
        System.out.println("DOM节点表：原始="+nodeTableBytes(k.dom)+"B -> CPS包="+k.dom.store.pack.length+"B 索引="+k.dom.store.indexBytes()+"B");
        System.out.println("CSS规则桶：包="+k.css.store.pack.length+"B 索引="+k.css.store.indexBytes()+"B");
        System.out.println("资源归档：包="+k.res.pack.length+"B 索引="+k.res.indexBytes()+"B");
        System.out.println("--- 「记住哪一类在哪一段」---");
        for (WwkIndex.Blk blk : k.res.idx.values())
            System.out.println("  res "+blk.key+" -> "+blk.off+"~"+(blk.off+blk.compLen)+" B / 原始 "+blk.rawLen+" B");
        for (WwkIndex.Blk blk : k.dom.store.idx.values())
            System.out.println("  dom "+blk.key+" -> "+blk.off+"~"+(blk.off+blk.compLen)+" B / 原始 "+blk.rawLen+" B");
        System.out.println("--- 帧基准（"+ROUNDS+" 帧，宽60）---");
        System.out.println("整帧 冷="+(cold/1000)+" us | 预热Top"+TOPN+"后="+(hot/1000)+" us | 提速="+String.format("%.1f",(double)cold/Math.max(1,hot))+"x");
        System.out.println("索引/资源到位子段 冷="+(coldIdx/1000)+" us | 预热后="+(hotIdx/1000)+" us | 提速="+String.format("%.1f",(double)coldIdx/Math.max(1,hotIdx))+"x");
        System.out.println("解压次数 res="+k.res.decomp+" dom="+k.dom.store.decomp+" css="+k.css.store.decomp);
        System.out.println("--- 自检 ---");
        System.out.println("中文不乱码="+chinese+" display:none生效="+hiddenGone+" 无替换字符/NUL="+clean
                 +" 实体解码="+entity+" p节点数="+pNodes+" 改1字节拒="+rejected);
        System.out.println("--- 渲染帧（前 26 行）---");
        String[] fl=frame.split("\n");
        for (int i=0;i<Math.min(26,fl.length);i++) System.out.println(fl[i]);
    }
    static int nodeTableBytes(Dom d) {
        int n=0;
        for (String k : d.store.idx.keySet()) { byte[] b=d.store.get(k); if(b!=null) n+=b.length; }
        return n;
    }
}
