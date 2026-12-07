
package com.wanweiju.browser;

import java.net.URLEncoder;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 0.29 网页翻译引擎：整句翻译，不是逐词替换。
 *
 * 按版本需求调整（注释已中性化，不收录对话原文）
 * 比如 GitHub 来智能」。0.28 之前 Net.offlineTranslate 是 the→这 / a→一个 的逐词拼接，
 * 这一版整条换掉，四层保证连贯：
 *
 *   ① 句型模板：整句匹配中文骨架，捕获的子句才进入下层（"You can X to Y" → "你可以 X 来 Y"）
 *   ② 短语整块：4→2 词最长匹配，"pull request" 作为一个块，绝不拆成"拉取"+"请求"
 *   ③ 词块重组：功能词由短语吸收或直接丢弃，实词按中文语序连成一句话；
 *      不产出现在那种"这 一个 的"碎片
 *   ④ 上下文：域名/路径/标题决定领域词表（GitHub 下 issue=议题、star=加星标、
 *      release=版本发布；别的站 issue=问题、star=星星），页级术语表锁死同词同译
 *
 * 代码 / 命令 / URL / 标识符 / 版本号 / @用户 / #编号 一律占位保护，原样回填 ——
 * 这是 GitHub 体验的关键，翻烂代码比不翻更糟。
 *
 * 边界（必须说清）：这是离线规则引擎，能做到"整句通顺 + 术语一致 + 上下文选义"，
 * 但它不是神经机器翻译，也不是大模型。要最高质量的"按上下文智能"，填自己的整句
 * 翻译服务模板（{q} {to} {ctx}），走 viaService；两种模式都明确标注，不装作 AI。
 */
public final class Translator {
    private Translator() {}

    public static final String MODE_OFFLINE = "离线整句规则（非 AI）";
    public static final String MODE_SERVICE = "自定义整句服务";

    /* ==================== 上下文 ==================== */
    public static final class Ctx {
        public String domain = "", path = "", title = "";
        public boolean git = false;
        /** 页级术语表：同一页同一个词永远同一个译法 */
        public final Map<String, String> glossary = new HashMap<String, String>();
        /** 从 title 抽出的项目名等专名，不翻 */
        public final Set<String> proper = new HashSet<String>();

        public Ctx(String host, String path, String title) {
            this.domain = host == null ? "" : host.toLowerCase(Locale.US);
            this.path = path == null ? "" : path;
            this.title = title == null ? "" : title;
            this.git = Lexicon.isGit(this.domain);
            // 标题里的 CamelCase / 连字符专名保留
            Matcher m = Pattern.compile("[A-Z][A-Za-z0-9]*[A-Z][A-Za-z0-9]*|[A-Za-z][A-Za-z0-9]*-[A-Za-z0-9-]+")
                    .matcher(this.title);
            while (m.find()) proper.add(m.group().toLowerCase(Locale.US));
        }
        public String describe() {
            return domain + path + (title.length() > 0 ? " | " + title : "");
        }
        /** 路径语境：/issues 下 issue 固定"议题"，/pull 下 pull 固定"拉取请求" */
        public String force(String en) {
            String p = path.toLowerCase(Locale.US);
            if (p.contains("/issue")) {
                if (en.equals("issue") || en.equals("issues")) return "议题";
                if (en.equals("open")) return "待处理";
                if (en.equals("closed")) return "已关闭";
            }
            if (p.contains("/pull")) {
                if (en.equals("pull") || en.equals("pr")) return "拉取请求";
                if (en.equals("request")) return "拉取请求";
            }
            if (p.contains("/blob") || p.contains("/tree")) {
                if (en.equals("raw")) return "原始文件";
            }
            return null;
        }
    }

    /* ==================== 不可翻片段保护 ==================== */
    private static final char PH0 = '\uE000', PH1 = '\uE001';
    private static final Pattern[] PROTECT = {
        Pattern.compile("`[^`\\n]{1,200}`"),                                  // 行内代码
        Pattern.compile("https?://[^\\s<>\"'）)]+"),                          // URL
        Pattern.compile("(?:[\\w.~-]+/){2,}[\\w.~-]*"),                     // 路径 a/b/c
        Pattern.compile("@[A-Za-z0-9_-]{2,}"),                               // @user
        Pattern.compile("#\\d+"),                                             // #123
        Pattern.compile("\\b[A-Z][a-z0-9]+(?:[A-Z][a-z0-9]+)+\\b"),         // CamelCase
        Pattern.compile("\\b[a-z][a-z0-9]*(?:_[a-z0-9]+)+\\b"),             // snake_case
        Pattern.compile("\\bv?\\d+\\.\\d+(?:\\.\\d+)*\\b"),                  // v1.2.3
        Pattern.compile("(?<![\\w-])--?[a-z][a-z0-9-]*"),                    // --flag
        Pattern.compile("\\$[A-Z_][A-Z0-9_]*"),                               // $HOME
        Pattern.compile("\\b[\\w.-]+\\.(?:git|js|ts|py|java|json|md|yml|yaml|zip|apk|png|jpg|mp4|html|css|sh|rb|go|rs)\\b"),
    };

    private static final class Guarded {
        String s; List<String> saved = new ArrayList<String>();
        Guarded(String s) { this.s = s; }
        String restore(String x) {
            for (int i = 0; i < saved.size(); i++)
                x = x.replace(String.valueOf(PH0) + i + PH1, saved.get(i));
            return x;
        }
    }

    /* ==================== 句型模板 ==================== */
    private static final class Tpl {
        final Pattern p; final String[] parts; final int[] groups;
        /** parts 与 groups 交错：parts[i] 是中文骨架，groups[i] 是接在它后面的捕获组（0 表示无） */
        Tpl(String re, String[] parts, int[] groups) {
            p = Pattern.compile(re, Pattern.CASE_INSENSITIVE);
            this.parts = parts; this.groups = groups;
        }
    }
    private static final List<Tpl> TEMPLATES = new ArrayList<Tpl>();
    static {
        TEMPLATES.add(new Tpl("^(?:please\\s+)?sign in to (.+)$",
                new String[]{"请先登录以", ""}, new int[]{1, 0}));
        TEMPLATES.add(new Tpl("^(?:please\\s+)?log in to (.+)$",
                new String[]{"请先登录以", ""}, new int[]{1, 0}));
        TEMPLATES.add(new Tpl("^you can (.+?) to (.+)$",
                new String[]{"你可以", "到", ""}, new int[]{1, 2, 0}));
        TEMPLATES.add(new Tpl("^you can (.+?) by (.+)$",
                new String[]{"你可以", "，方法是", ""}, new int[]{1, 2, 0}));
        TEMPLATES.add(new Tpl("^you (?:need|have) to (.+)$",
                new String[]{"你需要", ""}, new int[]{1, 0}));
        TEMPLATES.add(new Tpl("^you must (.+)$",
                new String[]{"你必须", ""}, new int[]{1, 0}));
        TEMPLATES.add(new Tpl("^click (.+?) to (.+)$",
                new String[]{"点击", "以", ""}, new int[]{1, 2, 0}));
        TEMPLATES.add(new Tpl("^no (.+?) found[.!]?$",
                new String[]{"未找到", ""}, new int[]{1, 0}));
        TEMPLATES.add(new Tpl("^there (?:is|are) no (.+)$",
                new String[]{"没有", ""}, new int[]{1, 0}));
        TEMPLATES.add(new Tpl("^there (?:is|are) (.+)$",
                new String[]{"有", ""}, new int[]{1, 0}));
        TEMPLATES.add(new Tpl("^make sure (.+)$",
                new String[]{"请确保", ""}, new int[]{1, 0}));
        TEMPLATES.add(new Tpl("^if you (.+?), (.+)$",
                new String[]{"如果你", "，则", ""}, new int[]{1, 2, 0}));
        TEMPLATES.add(new Tpl("^learn more about (.+)$",
                new String[]{"了解更多关于", "的内容", ""}, new int[]{1, 0, 0}));
        TEMPLATES.add(new Tpl("^learn more[.!]?$",
                new String[]{"了解更多"}, new int[]{0}));
        TEMPLATES.add(new Tpl("^this (.+?) (?:is|was) (.+)$",
                new String[]{"此", "为", ""}, new int[]{1, 2, 0}));
        TEMPLATES.add(new Tpl("^(.+?) is not (.+)$",
                new String[]{"", "不是", ""}, new int[]{1, 2, 0}));
        TEMPLATES.add(new Tpl("^are you sure(?: you want)? to (.+)\\??$",
                new String[]{"确定要", "吗？", ""}, new int[]{1, 0, 0}));
        TEMPLATES.add(new Tpl("^you (?:don't|do not) have permission to (.+)$",
                new String[]{"你没有权限", ""}, new int[]{1, 0}));
        TEMPLATES.add(new Tpl("^view all (.+)$",
                new String[]{"查看全部", ""}, new int[]{1, 0}));
        TEMPLATES.add(new Tpl("^(?:created|committed|updated|merged|opened|closed) (.+?) ago$",
                new String[]{"发生于 ", " 前", ""}, new int[]{1, 0, 0}));
        TEMPLATES.add(new Tpl("^last updated (.+)$",
                new String[]{"最后更新于 ", ""}, new int[]{1, 0}));
        TEMPLATES.add(new Tpl("^(?:for more information|see also|please note|keep in mind)[:,]? (.+)$",
                new String[]{"提示：", ""}, new int[]{1, 0}));
        // 0.29 补充：更连贯的中文语序（放在通用模板之前优先匹配）
        java.util.List<Tpl> more = new ArrayList<Tpl>();
        more.add(new Tpl("^there (?:is|are) no (.+?) in (.+)$",
                new String[]{"", "中没有", ""}, new int[]{2, 1, 0}));
        more.add(new Tpl("^no (.+?) found for (.+)$",
                new String[]{"未找到与", "相关的", ""}, new int[]{2, 1, 0}));
        more.add(new Tpl("^(.+?) is (\\d+) commits? ahead of (.+)$",
                new String[]{"", " 比 ", " 多 ", " 个提交", ""}, new int[]{1, 3, 2, 0, 0}));
        more.add(new Tpl("^(.+?) is (?:a|an|the) (.+?) for (.+)$",
                new String[]{"", " 是用于 ", " 的 ", ""}, new int[]{1, 3, 2, 0}));
        more.add(new Tpl("^(.+?) (?:is|are) (?:a|an|the) (.+)$",
                new String[]{"", " 是 ", ""}, new int[]{1, 2, 0}));
        more.add(new Tpl("^compare (.+?) across (.+)$",
                new String[]{"跨", "比较", ""}, new int[]{2, 1, 0}));
        TEMPLATES.addAll(0, more);
    }

    /* ==================== 功能词 ==================== */
    private static final Map<String, String> KEEP = new HashMap<String, String>();
    private static final Set<String> DROP = new HashSet<String>();
    static {
        String[][] k = {
            {"not","不"},{"no","无"},{"can","可以"},{"cannot","无法"},{"can't","无法"},
            {"must","必须"},{"should","应当"},{"will","将"},{"may","可以"},{"might","可能"},
            {"do not","不要"},{"don't","不要"},{"always","总是"},{"never","从不"},{"only","仅"},
            {"also","也"},{"very","非常"},{"more","更多"},{"most","最"},{"all","全部"},
            {"any","任意"},{"some","一些"},{"if","如果"},{"then","则"},{"because","因为"},
            {"but","但是"},{"and","和"},{"or","或"},{"with","与"},{"without","无"},
            {"please","请"},{"now","现在"},{"here","在此"},{"there","那里"},{"still","仍"},
            {"already","已经"},{"again","再次"},{"just","仅"},{"even","甚至"},{"really","确实"}
        };
        for (String[] x : k) KEEP.put(x[0], x[1]);
        // 注意括号：split 必须作用于**整条拼接结果**，否则只切最后一段、其余变成一个长串
        DROP.addAll(Arrays.asList((
            "the a an of to in on at by from for as is are was were be been being am do does did "
          + "have has had it its this that these those i you he she we they me him her us them "
          + "my your his their our mine yours theirs so thus however therefore while though "
          + "although which who whom whose when where why how what onto into over under about "
          + "above below between during before after per via").split(" ")));
    }

    /** 产品 / 框架 / 系统名：首字母大写时一律保留原文（GitHub 上 React≠"响应"） */
    private static final Set<String> PROPER_ALWAYS = new HashSet<String>(Arrays.asList((
        "react vue angular svelte node nodejs deno bun python java javascript typescript go rust "
      + "github gitlab gitee bitbucket linux windows android ios macos chrome edge firefox safari "
      + "docker kubernetes nginx apache mysql postgresql redis mongodb sqlite graphql webpack vite "
      + "babel eslint jest vitess tensorflow pytorch numpy pandas spring django flask rails "
      + "windy youtube bilibili zhihu baidu google microsoft apple tencent qq wechat").split(" ")));

    private static final Pattern WORD = Pattern.compile(
        "[A-Za-z][A-Za-z'\\-]*|\\d+(?:\\.\\d+)?|[^A-Za-z\\d\\s\\uE000\\uE001]+|[\\uE000][0-9]+[\\uE001]");

    /* ==================== 对外入口 ==================== */

    /** 翻译一段文本：按句子切，逐句整译；整行像代码就原样保留 */
    public static String translate(String text, Ctx ctx) {
        if (text == null || text.length() == 0) return "";
        if (looksLikeCode(text)) return text;
        if (isProtected(text.trim())) return text;   // 0.32 整行就是凭据/名字/路径，原样
        // 0.29：只在「句末标点 + 空白/结尾」处切句。
        // 不能用 [^.!?]+ 切 —— URL / 版本号 / 文件名里的点会被误当句号，
        // 把 https://example.com/docs 切成两段，占位保护也就失效了。
        StringBuilder out = new StringBuilder();
        int st = 0;
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c == '\n') {
                if (i > st) out.append(sentence(text.substring(st, i).trim(), ctx));
                out.append('\n'); st = i + 1; continue;
            }
            if (c == '.' || c == '!' || c == '?') {
                boolean end = i + 1 >= text.length() || Character.isWhitespace(text.charAt(i + 1));
                if (end) {
                    out.append(sentence(text.substring(st, i + 1).trim(), ctx));
                    st = i + 1;
                }
            }
        }
        if (st < text.length()) out.append(sentence(text.substring(st).trim(), ctx));
        String r = out.toString();
        // 0.41：Bridge catch 兜底会直接调本方法，也过同一道质量闸门
        if (!TranslateQuality.accept(text, r, Bilingual.EN2ZH)) return text;
        return r;
    }

    /** 整句翻译 */
    public static String sentence(String s, Ctx ctx) {
        if (s == null || s.length() == 0) return "";
        if (s.length() > 900) s = s.substring(0, 900);
        if (isProtected(s.trim())) return s;      // 0.32 代码/名字/密码/路径整句不动
        String tail = "";
        char last = s.charAt(s.length() - 1);
        if (last == '.' || last == '!' || last == '?' || last == ':' || last == ';') {
            tail = String.valueOf(last);
            s = s.substring(0, s.length() - 1);
        }

        Guarded g = protectObj(s);
        String body = g.s;

        String zh = byTemplate(body, ctx);
        if (zh == null) zh = clause(body, ctx);

        zh = g.restore(zh);
        // 中文标点
        if (".".equals(tail)) tail = "。";
        else if ("!".equals(tail)) tail = "！";
        else if ("?".equals(tail)) tail = "？";
        else if (";".equals(tail)) tail = "；";
        return tidy(zh + tail);
    }

    private static Guarded protectObj(String s) {
        Guarded gd = new Guarded(s);
        String x = s;
        for (Pattern p : PROTECT) {
            Matcher m = p.matcher(x);
            StringBuffer sb = new StringBuffer();
            while (m.find()) {
                int idx = gd.saved.size();
                gd.saved.add(m.group());
                m.appendReplacement(sb, Matcher.quoteReplacement(String.valueOf(PH0) + idx + PH1));
            }
            m.appendTail(sb);
            x = sb.toString();
        }
        gd.s = x;
        return gd;
    }

    /** 句型模板：命中就整句重组，不逐词拼 */
    private static String byTemplate(String s, Ctx ctx) {
        String low = s.trim();
        if (low.equalsIgnoreCase("show more")) return "显示更多";
        if (low.equalsIgnoreCase("show less")) return "收起";
        for (Tpl t : TEMPLATES) {
            Matcher m = t.p.matcher(low);
            if (!m.matches()) continue;
            StringBuilder b = new StringBuilder();
            for (int i = 0; i < t.parts.length; i++) {
                if (t.parts[i].length() > 0) appendPart(b, t.parts[i]);
                int gi = t.groups[i];
                if (gi > 0 && gi <= m.groupCount() && m.group(gi) != null) {
                    String seg = clause(m.group(gi), ctx);
                    if (seg.length() > 0) appendPart(b, seg);
                }
            }
            return b.toString();
        }
        return null;
    }

    private static void appendPart(StringBuilder b, String s) {
        if (s.length() == 0) return;
        char n = s.charAt(0);
        if (b.length() > 0 && !isPunct(b.charAt(b.length() - 1)) && !isPunct(n)
                && b.charAt(b.length() - 1) != ' ' && n != ' '
                && !((b.charAt(b.length() - 1) >= 0x4e00) && (n >= 0x4e00 && n <= 0x9fff))) {
            b.append(' ');
        }
        b.append(s);
    }

    /** 词块重组：短语最长匹配 + 领域词 + 功能词吸收 + 术语一致 */
    public static String clause(String s, Ctx ctx) {
        if (s == null) return "";
        Matcher wm = WORD.matcher(s);
        List<String> toks = new ArrayList<String>();
        while (wm.find()) toks.add(wm.group());

        StringBuilder out = new StringBuilder();
        int i = 0;
        while (i < toks.size()) {
            String t = toks.get(i);
            // 占位符 / 标点 / 数字：原样
            if (t.length() > 0 && (t.charAt(0) == PH0)) { space(out, t); out.append(t); i++; continue; }
            if (!Character.isLetter(t.charAt(0))) {
                String p = t.replace(',', '，').replace(':', '：');
                out.append(p); i++; continue;
            }
            // 多词短语：4 → 2 词，最长优先，整块输出
            boolean hit = false;
            for (int n = Math.min(4, toks.size() - i); n >= 2; n--) {
                StringBuilder key = new StringBuilder();
                boolean ok = true;
                for (int k = 0; k < n; k++) {
                    String q = toks.get(i + k);
                    if (q.length() == 0 || !Character.isLetter(q.charAt(0))) { ok = false; break; }
                    if (k > 0) key.append(' ');
                    key.append(q.toLowerCase(Locale.US));
                }
                if (!ok) continue;
                String zh = phraseLookup(key.toString(), ctx);
                if (zh != null) {
                    space(out, zh); out.append(zh); i += n; hit = true; break;
                }
            }
            if (hit) continue;

            String low = t.toLowerCase(Locale.US);
            // 专名（标题里抽出的项目名 / 框架产品名）不翻
            if (ctx.proper.contains(low)
                    || (Character.isUpperCase(t.charAt(0)) && PROPER_ALWAYS.contains(low))
                    || (ctx.git && (low.equals("main") || low.equals("master") || low.equals("develop")))) {
                space(out, t); out.append(t); i++; continue;
            }

            String keep = KEEP.get(low);
            if (keep != null) { space(out, keep); out.append(keep); i++; continue; }
            if (DROP.contains(low)) { i++; continue; }

            String zh = term(low, ctx);
            if (zh != null) { space(out, zh); out.append(zh); i++; continue; }

            // 未登录词：GitHub 里多半是项目名 / 包名 / 缩写，保留原文反而准确
            space(out, t); out.append(t);
            i++;
        }
        return out.toString();
    }

    private static String phraseLookup(String key, Ctx ctx) {
        String u = Lexicon.USER.get(key); if (u != null) return u;
        String forced = forcePhrase(key, ctx); if (forced != null) return forced;
        String ph = Lexicon.PHRASES.get(key); if (ph != null) return lock(ctx, key, ph);
        String g = ctx.git ? Lexicon.GIT.get(key) : null; if (g != null) return lock(ctx, key, g);
        String w = Lexicon.WORDS.get(key); if (w != null) return lock(ctx, key, w);
        return null;
    }

    private static String forcePhrase(String key, Ctx ctx) {
        String p = ctx.path.toLowerCase(Locale.US);
        if (p.contains("/issue")) {
            if (key.equals("open issues")) return "待处理议题";
            if (key.equals("closed issues")) return "已关闭议题";
        }
        if (p.contains("/pull") && key.equals("pull requests")) return "拉取请求";
        return null;
    }

    /** 术语查词 + 页级一致性锁定 */
    private static String term(String en, Ctx ctx) {
        String cached = ctx.glossary.get(en);
        if (cached != null) return cached;
        String forced = ctx.force(en);
        if (forced != null) { ctx.glossary.put(en, forced); return forced; }
        String zh = Lexicon.lookup(en, ctx.domain);
        if (zh == null) zh = Lexicon.lookup(stem(en), ctx.domain);   // 词形还原兜底
        if (zh != null) { ctx.glossary.put(en, zh); return zh; }
        return null;
    }
    /** 简单词形还原：复数 / 过去 / 进行 → 词干，覆盖词库没收的变形 */
    private static String stem(String w) {
        if (w.length() < 4) return w;
        if (w.endsWith("ies") && w.length() > 4) return w.substring(0, w.length() - 3) + "y";
        if (w.endsWith("ing") && w.length() > 5) {
            String s = w.substring(0, w.length() - 3);
            if (s.length() > 2 && s.charAt(s.length() - 1) == s.charAt(s.length() - 2)) s = s.substring(0, s.length() - 1);
            return s.endsWith("e") || Lexicon.WORDS.containsKey(s) ? s : s + "e";
        }
        if (w.endsWith("ed") && w.length() > 4) {
            String s = w.substring(0, w.length() - 2);
            return s.endsWith("e") ? s.substring(0, s.length() - 1) : s;
        }
        if (w.endsWith("es") && w.length() > 4) {
            String one = w.substring(0, w.length() - 1);   // interfaces → interface
            if (Lexicon.WORDS.containsKey(one) || Lexicon.GIT.containsKey(one)) return one;
            return w.substring(0, w.length() - 2);
        }
        if (w.endsWith("s") && !w.endsWith("ss")) return w.substring(0, w.length() - 1);
        return w;
    }

    private static String lock(Ctx ctx, String k, String v) {
        if (!ctx.glossary.containsKey(k)) ctx.glossary.put(k, v);
        return ctx.glossary.get(k);
    }

    private static void space(StringBuilder b, String next) {
        if (b.length() == 0 || next.length() == 0) return;
        char prev = b.charAt(b.length() - 1);
        char n = next.charAt(0);
        boolean prevCjk = prev >= 0x4e00 && prev <= 0x9fff;
        boolean nextCjk = n >= 0x4e00 && n <= 0x9fff;
        // 中文之间不加空格；中英之间加空格；标点前后不加
        if (prevCjk && nextCjk) return;
        if (isPunct(prev) || isPunct(n)) return;
        if (prev == ' ' || n == ' ') return;
        b.append(' ');
    }
    private static boolean isPunct(char c) {
        return c == '，' || c == '。' || c == '、' || c == '：' || c == '；'
            || c == '！' || c == '？' || c == ',' || c == '.' || c == ':' || c == ';'
            || c == '(' || c == ')' || c == '（' || c == '）';
    }
    private static String tidy(String s) {
        return s.replaceAll("([\\u4e00-\\u9fff]) +([\\u4e00-\\u9fff])", "$1$2")
                .replaceAll("([\\u4e00-\\u9fff]) +(is|are|of|for|to|by|with|in|on|a|an|the)\\b", "$1")
                .replaceAll("\\s+([，。：；！？、])", "$1")
                .replaceAll("([，。：；！？、])\\s+", "$1")
                .replaceAll(" {2,}", " ").trim();
    }

    /** 整行像代码 / 命令 / 路径：原样保留，一个字都不翻 */
    /* ==================== 0.32：绝不翻译的东西 ====================
     * 按版本需求调整（注释已中性化，不收录对话原文）
     *
     * 已有 looksLikeCode 管命令 / 代码 / 标识符，这里补齐四类：
     *   ① 名字：@用户名、作者名、仓库名 / 分支名 / 文件名 / 路径、CamelCase 专名
     *   ② 密码之类：密码框文案、令牌 / 密钥 / API key / Bearer / base64 长串、掩码密码
     *   ③ 版本与标识：commit sha、版本号、URL、邮箱
     *   ④ 整个密码输入框本身由注入脚本的 SKIP 选择器跳过，这里兜住它旁边的短标签
     *
     * 刻意保守：宁可不翻，也绝不把 ghp_xxx 或 @octocat 翻坏。
     * 普通英语句子（有空格、含功能词）不受影响，照常整句翻译。
     */
    private static final Pattern P_MENTION = Pattern.compile("^@[A-Za-z0-9_\\-]{1,39}$");
    private static final Pattern P_SHA     = Pattern.compile("(?i)^[0-9a-f]{7,40}$");
    private static final Pattern P_TOKEN   = Pattern.compile(
        "(?i)^(sk-|gh[pousr]_|github_pat_|AKIA|xox[baprs]-|Bearer\\s+)[A-Za-z0-9_\\-]{6,}={0,2}$");
    private static final Pattern P_LONG    = Pattern.compile("^[A-Za-z0-9+/=]{32,}$");
    private static final Pattern P_MASK    = Pattern.compile("^[•*xX]{4,}$");
    private static final Pattern P_FILE    = Pattern.compile(
        "(?i)^[\\w.\\-/]+\\.[A-Za-z0-9]{1,10}$");
    private static final Pattern P_PATH    = Pattern.compile(
        "^[\\w.\\-/:@]*[/.:@][\\w.\\-/:@]*$");
    private static final Pattern P_URL     = Pattern.compile("(?i)^(https?://|www\\.|mailto:|ftp://).*");
    private static final Pattern P_VER     = Pattern.compile("^v?\\d+(\\.\\d+){1,3}([.\\-][\\w]+)?$");
    private static final Pattern P_SECRET_WORD = Pattern.compile(
        "(?i).*\\b(password|passwd|secret|token|api[_ -]?key|credential|private[_ -]?key|"
      + "access[_ -]?key|client[_ -]?secret|otp|2fa|pin|passphrase)\\b.*");
    private static final Pattern P_CAMEL   = Pattern.compile(".*[a-z][A-Z].*");

    public static boolean isProtected(String s) {
        if (s == null) return false;
        String t = s.trim();
        if (t.length() == 0) return false;
        if (looksLikeCode(t)) return true;                 // 命令 / 代码 / 多符号表达式
        if (P_MENTION.matcher(t).matches()) return true;   // @octocat
        if (P_SHA.matcher(t).matches()) return true;       // 7~40 位 commit hash
        if (P_TOKEN.matcher(t).matches()) return true;     // ghp_ / sk- / Bearer / AKIA
        if (P_LONG.matcher(t).matches()) return true;      // 长 hex / base64 密钥
        if (P_MASK.matcher(t).matches()) return true;      // •••••• / ******
        if (P_FILE.matcher(t).matches()) return true;      // README.md / build.gradle
        if (P_PATH.matcher(t).matches()) return true;      // src/main/java / a:b:c
        if (P_URL.matcher(t).matches()) return true;       // 网址 / 邮箱前缀
        if (P_VER.matcher(t).matches()) return true;       // v1.2.3 / 2026.11
        if (t.length() <= 60 && P_SECRET_WORD.matcher(t).matches()) return true;
        if (!t.contains(" ") && (t.indexOf('_') >= 0 || t.indexOf('-') >= 0
                || P_CAMEL.matcher(t).matches())) return true;  // 名字 / 标识符
        return false;
    }

    public static boolean looksLikeCode(String s) {
        String t = s.trim();
        if (t.length() == 0) return false;
        if (t.startsWith("$") || t.startsWith("> ") || t.startsWith("#!")) return true;
        if (t.matches("(?i)^(git|npm|yarn|pnpm|pip|cd|sudo|docker|make|curl|wget|chmod|./|bash|sh|python|java|adb|gradle|mvn)\\b.*")) return true;
        int sym = 0;
        for (int i = 0; i < t.length(); i++) {
            char c = t.charAt(i);
            if (c == '{' || c == '}' || c == ';' || c == '=' || c == '<' || c == '>'
                || c == '(' || c == ')' || c == '|' || c == '&') sym++;
        }
        if (sym >= 3) return true;
        // 无空格且含下划线/点/大驼峰 → 标识符
        if (!t.contains(" ") && (t.contains("_") || t.contains(".") || t.matches(".*[A-Z][a-z]+[A-Z].*"))) return true;
        return false;
    }

    /* ==================== 自定义整句服务（最高质量路径） ==================== */
    /**
     * 模板 {q}=整段原文（不逐词）、{to}=zh、{ctx}=域名+路径+标题。
     * 服务端拿到整句和上下文，才能给出真正连贯、按语境选义的译文。
     * 返回纯文本或 JSON 里第一个字符串；失败抛异常，调用方回退离线并标注。
     */
    public static String viaService(String text, Ctx ctx, String endpoint) throws Exception {
        if (endpoint == null || endpoint.trim().length() == 0) throw new Exception("未配置服务");
        String u = endpoint.replace("{q}", URLEncoder.encode(text, "UTF-8"))
                           .replace("{to}", "zh")
                           .replace("{ctx}", URLEncoder.encode(ctx.describe(), "UTF-8"));
        String r = Util.decode(Net.fetch(u, 6500).data).trim();
        if (r.length() == 0) throw new Exception("服务返回空");
        if (r.startsWith("{") || r.startsWith("[")) {
            Matcher m = Pattern.compile("\"((?:[^\"\\\\]|\\\\.)*)\"").matcher(r);
            while (m.find()) {
                String v = m.group(1);
                if (v.matches("[a-z]{2,3}(-[A-Za-z]{2,4})?")) continue;  // 语言标签跳过
                if (v.length() < 2) continue;
                return unesc(v);
            }
            throw new Exception("服务返回里没有译文");
        }
        return r.length() > 8000 ? r.substring(0, 8000) : r;
    }
    private static String unesc(String s) {
        return s.replace("\\n", "\n").replace("\\t", "\t").replace("\\\"", "\"")
                .replace("\\\\", "\\").replace("\\u0026", "&");
    }

    /** 供网页注入的 bridge 用：一段文本 + 上下文，返回整句中文 */
    public static String quick(String text, String host, String path, String title) {
        Ctx c = new Ctx(host, path, title);
        return translate(text, c);
    }

    /** 单测用：词库规模 */
    public static int lexiconSize() { return Lexicon.size(); }
}

