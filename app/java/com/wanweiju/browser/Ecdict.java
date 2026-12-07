
package com.wanweiju.browser;

import android.content.Context;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;

/**
 * 0.36：内置开源英汉词库，修「有些翻译不了」的离线那一半。
 *
 * 来源：skywind3000/ECDICT（GitHub，MIT），原文件 ecdict.csv 约 66MB / 77 万行。
 * 这里用 39 个跨字母表的 HTTP Range 区间抽取并清洗，得到 5.3 万条
 * `word=中文第一释义`，放在 assets/ecdict_zh.txt（约 2.1MB，APK 内压缩）。
 *
 * 为什么不是整份：66MB 塞进一个浏览器 APK 不现实，而且逐词翻译只需要常见词。
 * 为什么不是自己编：这些是真实开源词典条目，不是我生成的；每行的中文释义都来自
 * ECDICT 的 translation 字段，只剥掉了 `n.` / `[医]` 这类词性学科前缀。
 *
 * 加载后灌进 Lexicon.USER（优先级最高），于是 0.29 的 clause()、
 * 0.35 的 Bilingual.uiWordFallback() 自动都吃得到，不用改两处查词逻辑。
 * 在用户自导入词库**之前**调用，保证用户词条仍可覆盖它。
 *
 * 诚实边界：逐词词典不等于整句翻译。整句质量靠 EngineHub 的公共神经引擎；
 * 词库只在引擎不可达 / 用户关掉联网时兜底，让任意英文句子至少能给出可读译文。
 */
public final class Ecdict {
    private Ecdict() {}

    private static volatile int sSize = 0;
    private static volatile boolean sLoaded = false;
    private static volatile int sPlugin = 0, sExtra = 0, sDerived = 0, sWeb2 = 0;

    public static int size() { return sSize; }
    public static boolean loaded() { return sLoaded; }
    public static int pluginSize() { return sPlugin; }
    public static int extraSize() { return sExtra; }
    public static int derivedSize() { return sDerived; }
    public static int web2Size() { return sWeb2; }

    /** 0.97：一份 assets 读成文本；缺文件返回空串，不抛异常、不拖垮离线引擎。 */
    private static String asset(Context c, String name) {
        InputStream in = null;
        try {
            in = c.getAssets().open(name);
            ByteArrayOutputStream bo = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) > 0) bo.write(buf, 0, n);
            String s = new String(bo.toByteArray(), "UTF-8");
            return s.length() > 0 && s.charAt(0) == '\ufeff' ? s.substring(1) : s;
        } catch (Throwable e) { return ""; }
        finally { if (in != null) try { in.close(); } catch (Throwable ignore) {} }
    }

    /** 后台线程调用；读 assets → 自己按行解析 → 灌进 Lexicon */
    public static int load(Context c) {
        if (c == null) return 0;
        try {
            // 0.41：原始 ECDICT 的 translation 字段带 a./n. 词性、[医] 学科标记、
            // 字面 \n、分号多义项。整条灌进 Lexicon 就是截图里那串
            // 「2(英国)足球协会, 战地救护车…」「模型( model的名词复数 ); 模特儿」。
            int base = Lexicon.importTxt(TranslateQuality.cleanDictText(asset(c, "ecdict_zh.txt")));
            // 0.97「翻译再多一点」：把独立插件词库与在线增量语料一并内置，
            // 都是 en=单一中文义项，已是干净格式，不再走 cleanDictText 二次切分。
            int plugin = Lexicon.importTxt(asset(c, "plugin_ecdict.txt"));
            int extra = Lexicon.importTxt(asset(c, "ecdict_extra.txt"));
            // 0.106：去 GitHub raw 用 106 个并发 HTTP Range 片段新抓的 8 万条真实词条
            // （散布 18.6 MiB，不是整份 66 MB），按考纲标签 / 词频筛过，仍走清洗。
            int web2 = Lexicon.importTxt(TranslateQuality.cleanDictText(asset(c, "ecdict_web2.txt")));
            int derived = expandForms();
            sPlugin = plugin; sExtra = extra; sDerived = derived; sWeb2 = web2;
            sSize = base + plugin + extra + web2 + derived;
            sLoaded = true;
            return sSize;
        } catch (Throwable e) {
            // assets 缺失 / 读失败都不该崩，离线引擎仍按 0.35 的 8623 条跑
            sLoaded = true;
            return 0;
        }
    }

    /**
     * 0.97：只做**查询键的形态扩展**，不新增任何释义。
     * 页面里出现的是 runs / running / studied 这类屈折形式，词典里往往只有原形；
     * 给同一个中文释义补几个常见拼写键，让全量翻译能命中它们。
     * 不存在的拼写只是多一个查不到的键，不会污染译文，也不编造词义。
     */
    public static int expandForms() {
        int n = 0;
        try {
            java.util.List<String> keys = new java.util.ArrayList<String>(Lexicon.USER.keySet());
            for (String k : keys) {
                if (k == null || k.length() < 3 || k.length() > 22
                        || !k.matches("[a-z]+")) continue;
                String zh = Lexicon.USER.get(k);
                if (zh == null || zh.length() == 0) continue;
                char last = k.charAt(k.length() - 1);
                String[] forms = {
                    k + "s", k + "es", k + "ed", k + "ing",
                    last == 'y' ? k.substring(0, k.length() - 1) + "ies" : k,
                    k + last + "ing", k + last + "ed"
                };
                for (String f : forms) {
                    if (f.equals(k) || Lexicon.USER.containsKey(f)) continue;
                    Lexicon.USER.put(f, zh);
                    n++;
                }
            }
        } catch (Throwable ignore) {}
        return n;
    }

    /** 单测用：脱离 Android assets 直接校验解析格式 */
    public static int parseForTest(String txt) { return Lexicon.importTxt(txt); }

    public static String note() {
        return sLoaded ? "ECDICT 开源词库 " + sSize + " 条已内置并清洗（MIT · skywind3000/ECDICT）"
                       + " · 插件 " + sPlugin + " · 在线增量 " + sExtra
                       + " · GitHub 新抓 " + sWeb2 + " · 形态键 " + sDerived
                       : "ECDICT 词库加载中…";
    }
}

