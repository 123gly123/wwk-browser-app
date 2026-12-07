
package com.wanweiju.browser;

import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 0.113：手写数字/重复文案模板 —— 按「以前的方式」优化安卓版，不改发版流程。
 *
 * 真因：GitHub 首页把数字与标签渲染成两遍（800M800M / 90%90%、
 * facebookresearch / faissfacebookresearch / faiss），整句词库按归一化精确匹配
 * 一条都命中不了；"175 new stars this week" 这类带动态数字的句子也不可能逐条进词库。
 * 旧链路只能把它们留原文，看起来就像「翻译不了」。
 *
 * 做法（不编造数据，只把原文里已有的数字原样搬进中文模板）：
 *   ① dedupe：整串由两个完全相同的半串组成时取一半（严格判定，不误伤 "very very"）；
 *   ② match：手写 4 类模板，数值取自原文，中文措辞逐条手写校对。
 * 纯 JVM，无 Context、无网络、无账号，Test119 逐条真跑。
 */
public final class NumPhrase {
    private NumPhrase() {}

    private static final Pattern STARS = Pattern.compile(
            "^([0-9][0-9,]*)\\s+new stars this week\\.?$", Pattern.CASE_INSENSITIVE);
    private static final Pattern FORTUNE = Pattern.compile(
            "^([0-9]+(?:\\.[0-9]+)?)\\s*%\\s*of the fortune 100 uses github\\.?$",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern REPOS = Pattern.compile(
            "^([0-9][0-9,.]*)\\s*([MKB])\\s+public and open source repositories\\.?$",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern STARS_SHORT = Pattern.compile(
            "^([0-9][0-9,]*)\\s+new stars\\.?$", Pattern.CASE_INSENSITIVE);

    /** 整串 = X+X 时取一半；长度≥4、且不是纯中文，避免误伤正常重复词 */
    public static String dedupe(String raw) {
        if (raw == null) return "";
        String s = raw.trim();
        int n = s.length();
        if (n < 4 || (n & 1) != 0) return raw;
        String a = s.substring(0, n / 2), b = s.substring(n / 2);
        if (!a.equals(b)) return raw;
        if (a.matches(".*[\\u4e00-\\u9fff].*")) return raw;
        return a;
    }

    /** 单位字母原样保留：0.110 起「纯数字不翻」，这里只把旁边的英文文字翻成中文 */
    private static String keep(String n, String u) {
        return n + u.toUpperCase(Locale.US);
    }

    /** 返回手写中文模板；不匹配返回 null，交回原离线链路 */
    public static String match(String raw, int dir) {
        if (dir != Bilingual.EN2ZH) return null;
        String s = dedupe(raw).trim();
        if (s.length() == 0) return null;
        Matcher m;
        m = STARS.matcher(s);
        if (m.matches()) return "本周新增 " + m.group(1) + " 颗星";
        m = STARS_SHORT.matcher(s);
        if (m.matches()) return "新增 " + m.group(1) + " 颗星";
        m = FORTUNE.matcher(s);
        if (m.matches()) return "财富 100 强中 " + m.group(1) + "% 在用 GitHub";
        m = REPOS.matcher(s);
        // 数值与单位原样搬过来（800M 不擅自换算成 8 亿），只翻后面的英文
        if (m.matches()) return keep(m.group(1), m.group(2)) + " 个公开与开源仓库";
        return null;
    }

    public static int rules() { return 3; }
    public static String note() {
        return "手写 " + rules() + " 类数字模板 · 数值与单位原样取自页面、不换算不编造 · "
             + "重复渲染 X+X 先去重再查表 · 纯本地无联网";
    }
}

