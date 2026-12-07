
package com.wanweiju.browser;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * 0.16：修「为什么会出现彩虹」搜出甲骨文「为」字的根因。
 *
 * 之前把整句原样塞给各个站内检索页，中文检索会把长句拆成单字，
 * 于是「为 / 什 / 么 / 会 / 出 / 现 / 彩 / 虹」里权重最高的单字「为」
 * 召回百度百科的「为（甲骨文、会意字、本义为做事）」，整页全是甲骨文。
 * 维基百科那边拿整句去 generator=search 也一样召回不到东西。
 *
 * 这版做两件事：
 *  ① core(q)：剥掉疑问词 / 停用词，抽出真正要查的核心词（彩虹 / rainbow）；
 *     检索页和维基 API 一律用 core，本地 BM25 仍用原句分词（不损失语义）。
 *  ② relevant()：结果的标题+摘要必须命中核心词，否则直接丢，
 *     甲骨文、广告、单字释义一律进不来。
 *
 * 纯本地字符串处理，不联网、不依赖分词库。
 */
public final class Query {
    private Query() {}

    /** 长词优先，反复剥离；按长度降序排好 */
    private static final String[] STOP = {
        "为什么会出现", "为什么会有", "为什么会", "为什么是", "为什么",
        "是什么意思", "是怎么回事", "怎么回事", "是什么原因", "什么原因", "是什么原因造成的",
        "怎么形成", "怎么产生", "怎么来的", "怎么样", "怎么办", "怎么做", "怎么",
        "是什么", "什么是", "有哪些", "有多少", "能不能", "可不可以", "会不会", "有没有",
        "作者想知道", "告诉作者", "请问", "请教", "帮作者查", "查一下", "解释一下", "说一下",
        "是如何", "如何", "为何", "为啥", "何以", "凭什么", "怎样", "怎样才",
        "的原因", "原因", "原理", "由来", "成因", "形成", "产生", "出现", "造成", "导致",
        "变成", "发生", "存在", "关于", "对于", "有关", "请问一下",
        "这个", "那个", "一个", "一下", "一些", "真的", "到底", "究竟", "难道",
        "的", "了", "着", "过", "吗", "呢", "吧", "呀", "嘛", "啊", "哦", "嗯",
        "和", "与", "或", "在", "是", "有", "会", "把", "被", "给", "让", "对",
        "从", "到", "就", "都", "也", "还", "又", "再", "很", "太", "更", "最",
        "不", "没", "无", "能", "可以", "要", "作者", "作者", "他", "它", "这", "那",
        "什么", "哪", "哪个", "哪些", "多少", "几", "为", "啥"
    };

    private static final String[] EN_STOP = {
        "why", "what", "how", "when", "where", "who", "which", "does", "do", "did",
        "is", "are", "was", "were", "be", "been", "being", "the", "a", "an", "of",
        "to", "in", "on", "at", "for", "with", "and", "or", "that", "this", "there",
        "appear", "appears", "form", "forms", "formed", "happen", "happens", "occur",
        "cause", "causes", "caused", "make", "makes", "made", "get", "gets", "can",
        "could", "would", "should", "will", "about", "explain", "tell", "me", "please"
    };

    private static final Set<String> EN_SET = new HashSet<String>(Arrays.asList(EN_STOP));

    /**
     * 提取核心检索词。
     * 「为什么会出现彩虹」→「彩虹」；「彩虹是怎么形成的」→「彩虹」；
     * 「why do rainbows appear」→「rainbows」；「QQ」→「QQ」。
     */
    public static String core(String q) {
        if (q == null) return "";
        String s = q.trim();
        if (s.length() == 0) return "";
        // 0.31：品牌 / 应用名整体保留。否则「飞常准怎么样」会被停用词剥成
        // 「飞常准」还行，但「Keep 怎么用」「滴滴打车」这类会被拆开，
        // 检索页拿到碎片就召回不到官网 —— 就是「有些查询变好」要修的那类。
        String brand = AppHub.brandIn(s);
        if (brand.length() > 0) return brand;
        // 0.21 型号 / 编号优先：「RTX 4090 显卡参数」「iPhone 15 Pro」「GB/T 12345」
        // 这类查询里真正要找的是型号，不是「参数」「显卡」。旧版中文停用词剥离会把
        // 数字混着丢掉，搜出来一堆无关条目 —— 这就是「有的条目就没有」的一类根因。
        String[] toks = s.split("[\\p{P}\\p{S}\\s]+");
        StringBuilder model = new StringBuilder();
        int asciiTok = 0; boolean hasDigit = false, hasMix = false;
        for (String w : toks) {
            if (w.length() < 2 || w.length() > 18) continue;
            boolean ascii = true;
            for (int i = 0; i < w.length(); i++) if (w.charAt(i) >= 128) { ascii = false; break; }
            if (!ascii) continue;
            boolean digit = false, letter = false;
            for (int i = 0; i < w.length(); i++) {
                char ch = w.charAt(i);
                if (Character.isDigit(ch)) digit = true;
                if ((ch >= 'A' && ch <= 'Z') || (ch >= 'a' && ch <= 'z')) letter = true;
            }
            if (!digit && !letter) continue;
            if (digit) hasDigit = true;
            if (digit && letter) hasMix = true;
            asciiTok++;
            if (model.length() > 0) model.append(' ');
            model.append(w);
        }
        if (hasDigit && (hasMix || asciiTok >= 2) && model.length() > 0 && model.length() <= 28)
            return model.toString().trim();
        // 英文句子：按词过滤
        if (asciiRatio(s) > 0.85) return coreEn(s);
        // 中文：去标点 → 反复剥停用词
        String t = s.replaceAll("[\\p{P}\\p{S}\\s]+", "");
        String prev;
        int guard = 0;
        do {
            prev = t;
            for (String w : STOP) {
                if (w.length() == 0) continue;
                int i = t.indexOf(w);
                if (i >= 0) { t = t.substring(0, i) + t.substring(i + w.length()); break; }
            }
        } while (!t.equals(prev) && t.length() > 0 && ++guard < 40);
        // 剥完剩单字或为空，说明停用词表过激，退回原句去标点版本
        String cleaned = s.replaceAll("[\\p{P}\\p{S}\\s]+", "");
        if (t.length() < 2) return cleaned.length() > 0 ? cleaned : s;
        return t;
    }

    private static String coreEn(String s) {
        StringBuilder b = new StringBuilder();
        for (String w : s.split("[\\p{P}\\p{S}\\s]+")) {
            if (w.length() == 0) continue;
            if (EN_SET.contains(w.toLowerCase(Locale.US))) continue;
            if (b.length() > 0) b.append(' ');
            b.append(w);
        }
        return b.length() > 0 ? b.toString() : s.trim();
    }

    private static double asciiRatio(String s) {
        int n = 0;
        for (int i = 0; i < s.length(); i++) if (s.charAt(i) < 128) n++;
        return (double) n / s.length();
    }

    /**
     * 结果是否与核心词相关。
     * 核心词 >= 2 字时，标题或摘要必须包含它（或它的字覆盖率 >= 0.6），
     * 否则判为拆字召回的垃圾，直接丢弃。
     */
    /** 字典/字书释义特征：核心词不是这些字时，出现就判为拆字召回垃圾 */
    private static final String[] DICT_JUNK = {
        "甲骨文", "金文", "小篆", "会意字", "形声字", "象形字", "本义为", "本义",
        "汉语文字", "汉语字词", "《说文解字》", "说文解字", "部首", "笔画", "读音",
        "多音字", "通假", "古同", "字源", "字形"
    };

    public static boolean relevant(String core, String title, String snippet) {
        String c = core == null ? "" : core.trim().toLowerCase(Locale.US);
        if (c.length() < 2) return true;                 // 单字/空不过滤，避免全丢
        String ti = title == null ? "" : title.toLowerCase(Locale.US);
        String sn = snippet == null ? "" : snippet.toLowerCase(Locale.US);
        String t = ti + " " + sn;

        // ① 字典释义特征（甲骨文 / 会意字 / 本义为…）优先判垃圾
        for (String j : DICT_JUNK) {
            if (t.contains(j.toLowerCase(Locale.US)) && !c.contains(j.toLowerCase(Locale.US)))
                return false;
        }
        // ② 完整命中核心词（标题或摘要都算）直接放行
        if (t.contains(c)) return true;
        // ③ 单字标题（「为」「虹」）→ 拆字召回
        if (ti.trim().length() <= 1) return false;
        // ② 英文多词：0.21 放宽为「至少命中一半」。
        // 旧版要求每个词都出现，「RTX 4090 散热」这类型号查询会砍掉只写
        // 「4090 温度实测」的条目 —— 用户说「有的条目就没有」就包括这种。
        if (c.indexOf(' ') > 0) {
            String[] ws = c.split("\\s+");
            int total = 0, hit = 0;
            for (String w : ws) {
                if (w.length() <= 1) continue;
                total++;
                if (t.contains(w)) hit++;
            }
            return total == 0 || hit >= (total + 1) / 2;
        }
        // ③ 中文：标题或摘要命中任一核心字就留。
        // 0.18 放宽：旧版要求「标题必须命中 + 覆盖率 0.8」，把大量正常结果
        // （标题写「光学现象」、正文讲彩虹；或长尾词只出现部分字）误杀，
        // 用户搜「浏览器」觉得比百度必应少一大截，这是主因之一。
        // 反甲骨文底线仍在：① 字典释义特征、② 单字标题已在上面拦掉。
        for (int i = 0; i < c.length(); i++) {
            char ch = c.charAt(i);
            if (Character.isWhitespace(ch)) continue;
            if (t.indexOf(ch) >= 0) return true;
        }
        return false;
    }

    /**
     * 0.18：按「用户到底输的是长句还是短词」分级过滤。
     *
     * 0.16/0.17 为了防止「为什么会出现彩虹 → 为/甲骨文」，把过滤做得很严
     * （标题必须命中核心字 + 覆盖率 0.8）。结果用户直接搜「浏览器」时，
     * 「Chrome 下载」「Edge 官方」这类标题一个字都不含「浏览器」就被全砍了 ——
     * 这正是「搜一个浏览器都比作者这多」的另一个根因。
     *
     * 规则：
     *  - 原查询就是核心词本身（用户直接输的短词，如「浏览器」「QQ」「Windy」）→ 宽松：
     *    标题或摘要包含核心词即可；只丢单字标题与明显字典释义垃圾
     *  - 长句提问（core != 原查询）→ 继续用严格的 relevant()，防拆字召回
     */
    public static boolean relevantFor(String rawQuery, String core, String title, String snippet) {
        return relevantFor(rawQuery, core, title, snippet, "");
    }

    /**
     * 0.21：多传一个 url。搜「QQ」时，qq.com 官方页标题常常只写「腾讯QQ」甚至
     * 只写产品名，旧版要求标题/摘要完整命中「QQ」会把这类真条目砍掉。
     * 网址里命中核心词就放行；但「AI 工具排行」配 x.com 仍会被挡住，不会泛滥。
     */
    public static boolean relevantFor(String rawQuery, String core, String title,
                                      String snippet, String url) {
        String c = core == null ? "" : core.trim().toLowerCase(Locale.US);
        if (c.length() < 2) return true;
        boolean ascii = true;
        for (int i = 0; i < c.length(); i++) if (c.charAt(i) >= 128) { ascii = false; break; }
        if (ascii && c.length() <= 4) {
            String ti2 = title == null ? "" : title.toLowerCase(Locale.US);
            String t2 = ti2 + " " + (snippet == null ? "" : snippet.toLowerCase(Locale.US));
            if (ti2.trim().length() <= 1) return false;
            for (String j : DICT_JUNK) {
                String jl = j.toLowerCase(Locale.US);
                if (t2.contains(jl) && !c.contains(jl)) return false;
            }
            String u = url == null ? "" : url.toLowerCase(Locale.US);
            return t2.contains(c) || u.contains(c);
        }
        return relevant(core, title, snippet);
    }

    /**
     * 0.19：识别「为什么 / 怎么 / 是什么 / 原理 / 成因」这类提问。
     * 截图里搜「为什么会出现彩虹」，排第一的却是周杰伦《彩虹》1080P MV ——
     * 标题命中「彩虹」但完全不是要问的东西。不删除（避免又误杀），只调排序。
     */
    public static boolean isQuestion(String q) {
        if (q == null) return false;
        String s = q.trim().toLowerCase(Locale.US);
        if (s.length() == 0) return false;
        String[] zh = { "为什么", "为何", "为啥", "怎么", "怎样", "如何", "是什么",
                        "怎么回事", "什么原因", "成因", "原理", "由来", "怎么形成",
                        "怎么产生", "是怎么", "?", "？" };
        for (String w : zh) if (s.contains(w)) return true;
        String[] en = { "why ", "how ", "what is", "what are", "how does", "why does",
                        "explain ", "reason for", "cause of" };
        for (String w : en) if (s.startsWith(w) || s.contains(" " + w)) return true;
        return s.endsWith("?");
    }

    /** 疑问句专用加减分：百科/问答/科普上浮，影音娱乐词条下沉 */
    public static double questionAdjust(String raw, String title, String url) {
        if (!isQuestion(raw)) return 0;
        String t = (title == null ? "" : title.toLowerCase(Locale.US));
        String u = (url == null ? "" : url.toLowerCase(Locale.US));
        double s = 0;
        String[] good = { "baike.", "zhidao.baidu", "zhihu.com", "wenwen.sogou", "wenda.so.com",
                          "xueshu.baidu", "wanfangdata", "tieba.baidu", "guokr.com", "dxy.cn",
                          "sciencedaily", "phys.org", "nasa.gov", "noaa.gov", "nmc.cn",
                          "weather.com.cn", "wikipedia.org", "baike.so.com" };
        for (String g : good) if (u.contains(g)) { s += 14; break; }
        String[] explain = { "为什么", "原理", "成因", "形成", "是怎么", "是什么", "原因",
                             "科普", "解析", "解释", "how ", "why ", "what is" };
        for (String g : explain) if (t.contains(g)) { s += 10; break; }
        String[] fun = { "mv", "1080p", "4k", "高清mv", "在线看", "在线观看", "歌词",
                         "歌曲", "专辑", "演唱会", "试听", "修复版", "音乐", "下载",
                         "电视剧", "电影", "综艺", "小说", "游戏", "壁纸" };
        for (String f : fun) if (t.contains(f)) { s -= 28; break; }
        return s;
    }

    /** 给结果打分时用的「核心词命中加成」 */
    public static double boost(String core, String title) {
        String c = core == null ? "" : core.trim().toLowerCase(Locale.US);
        if (c.length() < 2) return 0;
        String t = title == null ? "" : title.toLowerCase(Locale.US);
        return t.contains(c) ? 18 : 0;
    }

    /** 把核心词包成短语，给支持引号的检索页用（减少拆字） */
    public static String phrase(String core) {
        String c = core == null ? "" : core.trim();
        if (c.length() < 2) return c;
        return "\"" + c + "\"";
    }

    /** 供 UI 显示：这次实际拿去检索的词 */
    public static String describe(String q) {
        String c = core(q);
        return c.equals(q.trim()) ? c : c + "（已从「" + q.trim() + "」提取核心词）";
    }

    /** 单测用：停用词表长度 */
    public static int stopCount() { return STOP.length; }
}

