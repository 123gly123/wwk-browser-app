
package com.wanweiju.browser;

/**
 * 0.51 ⑯：打开文件里的「统计字数 / 缩放 / 全屏阅读」。
 *
 * 统计与字号钳制做成纯 Java，JVM 可逐条真跑；真实界面在 ReaderActivity /
 * ViewerActivity 工具条里。统计口径写在面板上，不把「字符数」冒充「字数」。
 */
public final class Reader {
    private Reader() {}

    public static final int MIN_SP = 10, MAX_SP = 36, DEFAULT_SP = 16;
    public static final String PREF_SP = "readerSp";

    public static class Stats {
        public int chars, lines, cjk, words, paragraphs;
        public long bytes;
    }

    /** 字符数 / 行数 / 汉字 / 英文词 / 段落 / 字节，全部按传入文本实算 */
    public static Stats of(String s, long bytes) {
        Stats r = new Stats();
        if (s == null) { r.lines = 1; r.bytes = Math.max(0, bytes); return r; }
        r.chars = s.length();
        r.lines = 1;
        r.paragraphs = s.length() == 0 ? 0 : 1;
        boolean inWord = false;
        int blank = 0;
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '\n') {
                r.lines++;
                blank++;
                if (blank >= 2) r.paragraphs++;
            } else if (c != '\r' && c != ' ' && c != '\t') {
                blank = 0;
            }
            if (c >= 0x4E00 && c <= 0x9FFF) r.cjk++;
            boolean w = (c >= 'A' && c <= 'Z') || (c >= 'a' && c <= 'z')
                     || (c >= '0' && c <= '9') || c == '_' || c == '-' || c == '\'';
            if (w && !inWord) r.words++;
            inWord = w;
        }
        r.bytes = bytes > 0 ? bytes : s.getBytes().length;
        return r;
    }

    public static int clamp(int sp) {
        return sp < MIN_SP ? MIN_SP : (sp > MAX_SP ? MAX_SP : sp);
    }

    public static String line(Stats s) {
        return "字符 " + s.chars + "  ·  汉字 " + s.cjk + "  ·  英文词 " + s.words
             + "  ·  行 " + s.lines + "  ·  段 " + s.paragraphs
             + "  ·  " + com.wanweiju.browser.Util.size(s.bytes);
    }

    public static String note() {
        return "统计按当前打开的文本实算：字符数含标点与换行，汉字按 CJK 基本区，"
             + "英文词按连续字母数字串；二进制文件给的是可打印字符串，不是全文。"
             + "字号 10~36sp 可加减并记住，全屏阅读隐藏状态栏与导航栏，退出点右上角。";
    }
}

