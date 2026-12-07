
package com.wanweiju.browser;

import java.util.Locale;

/**
 * 0.51 ⑲：百分之模式。
 *
 * 进入模式后，点全文任意位置：
 *   · 点「一个字」→ 给出这个字之前的总字数、占全文百分之多少；
 *   · 点「一个句子 / 一段」→ 给出该句 / 该段的字数、占全文百分之多少。
 * 一次点击把字、句、段三层都列出来，不用切换模式再点一遍。
 *
 * 口径如实写在界面上：按 Java char 计（含标点、空格、换行），
 * 汉字 / 英文词另算在 Reader 里；百分比 = 部分 ÷ 全文 × 100，保留两位。
 * 纯 Java，无 SDK 依赖，JVM 可逐条真跑。
 */
public final class Percent {
    private Percent() {}

    public static class Info {
        public int total, offset, before;
        public int sStart, sEnd, sChars;       // 所在句子
        public int pStart, pEnd, pChars;       // 所在段落
        public double beforePct, sPct, pPct;
        public char ch;
    }

    private static boolean sentenceEnd(char c) {
        return c == '。' || c == '！' || c == '？' || c == '!' || c == '?'
            || c == '；' || c == ';' || c == '\n';
    }

    /** 以 offset 所在字符为界，向前向后找句子 / 段落边界 */
    public static Info at(String s, int offset) {
        Info i = new Info();
        if (s == null) s = "";
        i.total = s.length();
        i.offset = Math.max(0, Math.min(i.total, offset));
        i.before = i.offset;
        i.ch = i.offset < i.total ? s.charAt(i.offset) : '\0';
        i.beforePct = i.total == 0 ? 0 : i.before * 100.0 / i.total;

        // 句子：向前找上一个句末标点（标点归上一句），向后找下一个句末标点（含）
        int st = i.offset;
        while (st > 0 && !sentenceEnd(s.charAt(st - 1))) st--;
        int en = i.offset;
        while (en < i.total && !sentenceEnd(s.charAt(en))) en++;
        if (en < i.total) en++;                    // 把句末标点算进本句
        i.sStart = st; i.sEnd = en; i.sChars = en - st;
        i.sPct = i.total == 0 ? 0 : i.sChars * 100.0 / i.total;

        // 段落：按换行切
        int ps = i.offset;
        while (ps > 0 && s.charAt(ps - 1) != '\n') ps--;
        int pe = i.offset;
        while (pe < i.total && s.charAt(pe) != '\n') pe++;
        i.pStart = ps; i.pEnd = pe; i.pChars = pe - ps;
        i.pPct = i.total == 0 ? 0 : i.pChars * 100.0 / i.total;
        return i;
    }

    public static String pct(double v) {
        if (v < 0) v = 0;
        if (v > 100) v = 100;
        return String.format(Locale.US, "%.2f%%", v);
    }

    /** 点一下之后贴在全文上方的那几行，一次把字 / 句 / 段都给全 */
    public static String line(Info i) {
        String c = i.ch == '\0' ? "（文末）" : (i.ch == '\n' ? "⏎" : String.valueOf(i.ch));
        return "全文 " + i.total + " 字  ·  点中第 " + (i.offset + 1) + " 字「" + c + "」\n"
             + "▸ 这个字之前：" + i.before + " 字  ·  占全文 " + pct(i.beforePct) + "\n"
             + "▸ 所在句子：" + i.sChars + " 字  ·  占全文 " + pct(i.sPct)
             + "（第 " + (i.sStart + 1) + "–" + i.sEnd + " 字）\n"
             + "▸ 所在段落：" + i.pChars + " 字  ·  占全文 " + pct(i.pPct)
             + "（第 " + (i.pStart + 1) + "–" + i.pEnd + " 字）";
    }

    public static String note() {
        return "百分之模式：点任意字给「它之前的总字数 + 占全文百分比」，"
             + "同时给所在句子与段落的字数和占比；按 Java char 计（含标点空格换行），"
             + "不是词数，也不把字符数冒充字数。退出点同一个按钮，阅读与缩放不受影响。";
    }
}

