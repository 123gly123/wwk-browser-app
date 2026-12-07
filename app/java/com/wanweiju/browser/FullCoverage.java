
package com.wanweiju.browser;

import java.util.Locale;

/**
 * 0.97 全量翻译的兜底层。
 *
 * 目标：开启全量后，页面上**不再因为「短」「在代码块里」「不在整句表里」被主动跳过**。
 * 精确表 / UI 词条 / 站点术语 / 后台补翻照常跑；仍没命中的句子，这里用内置词典给出
 * 「原文（词：中文义；…）」的**词典注释**，让每个可读文本节点都有中文可读内容。
 *
 * 如实边界：这是逐词词典注释，**不是整句机器翻译**，不改写原句、不编造释义；
 * 一个词都不认识就返回 null（原文保留，等后台补翻），不拿空壳凑数。
 * 纯凭据 / 哈希 / 版本号不当可读文本处理，也不把它们写回 DOM。
 */
public final class FullCoverage {
    private FullCoverage() {}

    private static final int MAX_WORDS = 12;

    public static String annotate(String s, int dir) {
        if (s == null) return null;
        String t = s.trim();
        if (t.length() == 0) return null;
        if (Translator.isProtected(t) || Bilingual.isBareSecretWord(t)) return null;

        if (dir == Bilingual.ZH2EN) {
            String en = UiCoverage.lookup(t, dir);
            if (en == null || en.equals(t)) return null;
            return t + "（" + en + "）";
        }
        if (dir != Bilingual.EN2ZH) return null;

        String[] ws = t.split("[^A-Za-z0-9\\u3400-\\u9fff']+");
        StringBuilder b = new StringBuilder();
        int hit = 0;
        for (String w : ws) {
            if (w == null || w.length() == 0) continue;
            String lo = w.toLowerCase(Locale.US);
            String zh = UiCoverage.lookup(w, dir);
            if (zh == null || zh.equals(w)) zh = Lexicon.lookup(lo, "");
            if (zh == null || zh.equals(w)) zh = Lexicon.lookupPhrase(lo);
            if (zh == null || zh.equals(w)) continue;
            zh = TranslateQuality.cleanDictText(zh).trim();
            if (zh.length() == 0 || zh.length() > 28 || zh.equals(w)) continue;
            if (hit > 0) b.append('；');
            b.append(w).append('：').append(zh);
            if (++hit >= MAX_WORDS) break;
        }
        if (hit == 0) return null;
        return t + "（" + b + "）";
    }

    public static String note() {
        return "全量翻译：所有文本节点 + title / alt / placeholder / aria-label / 按钮 value 都送引擎；"
             + "脚本与样式表不动（改了会坏页面），输入框里正在输入的值不动（改了会坏表单提交）；"
             + "未命中的整句给词典注释，不是整句译文。";
    }
}

