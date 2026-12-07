
package com.wanweiju.browser;

import java.util.Locale;
import java.util.regex.Pattern;

/**
 * 0.41：修截图里「翻译的是个啥」—— 词典 dump 与逐词拼接的闸门。
 *
 * 截图实证（六张 GitHub 页）：
 *   「设备 Verification 代码」「Verify / 验证」
 *   「Having 故障验证邮箱?」「Re-send authentication 代码」
 *   「尝试 GitHub a. 移动的, 易变的, 机动的\n. 活动物体 simplified 设备 verification」
 *   「2(英国)足球协会, 战地救护车, 野战炮, 野战炮兵, 美术, 急救\n[医] 脂肪酸」
 *   「模型( model的名词复数 ); 模特儿; 模式; 典型」
 *   「管理家常小甜饼, 饼干, 普通小饼, 巨型炸弹, (非正式)(女)厨师, 厨师助手」
 *   「让副驾驶员处理模型…」「全部 a. 没有人读过的, 读书不多的, 无…」
 *
 * 根因不是「词不够」，是**把 ECDICT 的原始 translation 字段整条塞进句子**：
 * 词性前缀 a./n.、学科标记 [医]、字面 \n、分号多义项、括号注释全带上了；
 * 中文页里出现的英文缩写（2FA / TOTP）也被逐词拆去查词典。
 *
 * 本类做两件事（纯 Java，JVM 可单测）：
 *   ① cleanMeaning：词典释义只保留一个干净义项
 *   ② accept：宁可保留原文，也绝不插入垃圾译文
 */
public final class TranslateQuality {
    private TranslateQuality() {}

    private static final Pattern SUBJECT_TAG = Pattern.compile("\\[[^\\]]{1,10}\\]");
    private static final Pattern POS_PREFIX  = Pattern.compile(
        "^(a|n|v|vt|vi|ad|adv|prep|pron|conj|int|num|art|aux|pl|abbr)\\.\\s*", Pattern.CASE_INSENSITIVE);
    private static final Pattern PAREN_NOTE = Pattern.compile(
        "[（(][^）)]{0,40}[）)]");
    private static final Pattern MORPH_NOTE = Pattern.compile(
        "(的名词复数|的过去式|的过去分词|的现在分词|的第三人称单数|词性|\\bpl\\.)");

    /** 明显是词典原始字段的噪声（含字面 \n，不是真换行） */
    private static final String[] DUMPS = {
        "\\n", "[医]", "[计]", "[化]", "[生]", "(英国)", "a. ", "n. ", "v. ",
        "的名词复数", "; 模特儿", "; 模式", ", 易变的", ", 战地救护车",
        "家常小甜饼", "巨型炸弹", "副驾驶员", "读书不多的"
    };

    /** 词典释义 → 单一干净义项；无法清洗返回 ""（调用方应丢弃该词条） */
    public static String cleanMeaning(String raw) {
        if (raw == null) return "";
        String s = raw.trim();
        // 字面 \n（assets 里是反斜杠+n 两个字符）与真实换行都切成空格
        s = s.replace("\\n", " ").replace("\r", " ").replace("\n", " ");
        s = SUBJECT_TAG.matcher(s).replaceAll(" ");
        s = PAREN_NOTE.matcher(s).replaceAll(" ");
        s = MORPH_NOTE.matcher(s).replaceAll(" ");
        s = s.replace('；', ';').replace('，', ',');
        // 只取第一个义项
        int p = s.indexOf(';');
        if (p > 0) s = s.substring(0, p);
        p = s.indexOf(',');
        if (p > 0) s = s.substring(0, p);
        s = POS_PREFIX.matcher(s.trim()).replaceAll("").trim();
        s = s.replaceAll("\\s{2,}", " ").trim();
        // 清洗完仍不含汉字 → 这条释义没用
        if (!hasHan(s)) return "";
        // 清洗完仍过长（十有八九还是 dump）
        if (s.length() > 14) return "";
        return s;
    }

    /** 整条词典文本清洗，供 Ecdict.load 用；返回可直接 importTxt 的文本 */
    public static String cleanDictText(String txt) {
        if (txt == null) return "";
        StringBuilder b = new StringBuilder();
        for (String line : txt.split("\r?\n")) {
            String s = line.trim();
            if (s.length() == 0 || s.startsWith("#") || s.startsWith("//")) continue;
            int i = s.indexOf('=');
            if (i <= 0) { b.append(s).append('\n'); continue; }
            String en = s.substring(0, i).trim().toLowerCase(Locale.US);
            String zh = cleanMeaning(s.substring(i + 1));
            if (zh.length() == 0) continue;              // 垃圾释义整条丢弃
            if (DomainTerms.reserved(en)) continue;      // 交给站点术语表，不进通用词库
            b.append(en).append('=').append(zh).append('\n');
        }
        return b.toString();
    }

    /** 这条译文是不是词典 dump / 逐词拼接的残骸 */
    public static boolean isDictDump(String s) {
        if (s == null || s.length() == 0) return false;
        for (String d : DUMPS) if (s.contains(d)) return true;
        // 三个以上逗号/分号义项
        int n = 0;
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == ',' || c == '，' || c == ';' || c == '；') n++;
        }
        if (n >= 3) return true;
        // 词性标注残留在句中
        if (POS_PREFIX.matcher(s).find()) return true;
        return false;
    }

    public static boolean hasHan(String s) {
        if (s == null) return false;
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c >= 0x3400 && c <= 0x9fff) return true;
        }
        return false;
    }

    /** 汉字占比 */
    public static double hanRatio(String s) {
        if (s == null || s.length() == 0) return 0;
        int n = 0;
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c >= 0x3400 && c <= 0x9fff) n++;
        }
        return (double) n / s.length();
    }

    /** 主体是中文 → 英→中方向不该再翻（截图 14/15 就是把中文页里的 2FA 拆了）。
     *  0.53：中文文档里夹「GitHub Pages / Cookie / 2FA」这类产品名时，
     *  英文字符会把 hanRatio 拉到 0.45 以下，旧逻辑误判成英文页，
     *  于是把「GitHub Pages」翻成「GitHub 页面」，中文页被改坏。
     *  补一条按「汉字数 vs 英文单词数」的判定：汉字明显多于英文词就是中文页。 */
    public static boolean mostlyChinese(String s) {
        if (s == null || s.length() == 0) return false;
        if (hanRatio(s) > 0.45) return true;
        int han = 0, words = 0;
        boolean inWord = false;
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c >= 0x3400 && c <= 0x9fff) { han++; inWord = false; }
            else if ((c >= 'A' && c <= 'Z') || (c >= 'a' && c <= 'z')) {
                if (!inWord) { words++; inWord = true; }
            } else inWord = false;
        }
        return han >= 4 && han >= words * 2;
    }

    /**
     * 最终闸门：不合格就保留原文。宁可不翻，也不翻错。
     * 站点术语表 / 整句表的命中由 Bilingual 直接放行，不在这里判。
     */
    public static boolean accept(String orig, String tr, int dir) {
        if (orig == null || tr == null) return false;
        String o = orig.trim(), t = tr.trim();
        if (t.length() == 0 || t.equals(o)) return false;
        if (isDictDump(t)) return false;
        if (dir == Bilingual.EN2ZH && mostlyChinese(o)) return false;   // 中文页不翻
        if (dir == Bilingual.EN2ZH) {
            if (!hasHan(t)) return false;                  // 译文必须真的有中文
            if (hanRatio(t) < 0.32) return false;         // 「设备 Verification 代码」这类
            // 中文译文通常比英文短；过长基本是逐词堆砌 / 重复
            if (t.length() > Math.max(o.length() * 1.8, o.length() + 12)) return false;
        } else {
            if (mostlyChinese(t)) return false;            // 中→英不该还留满屏中文
            if (t.length() > o.length() * 6 + 12) return false;
        }
        return true;
    }

    /** 注入脚本里同一套规则的 JS 版，防 Bridge 漏过 */
    public static String jsGuard() {
        return "function quality(zh,o){if(!zh||zh===o)return false;"
             + "if(zh.indexOf('\\\\n')>=0||/\\[[^\\]]{1,10}\\]/.test(zh))return false;"
             + "if(/^\\s*(a|n|v|ad|adv|pl)\\./.test(zh)||zh.indexOf('a. ')>=0"
             + "||zh.indexOf('的名词复数')>=0)return false;"
             + "var sep=(zh.match(/[,，;；]/g)||[]).length;if(sep>=3)return false;"
             + "var han=(zh.match(/[\\u3400-\\u9fff]/g)||[]).length;"
             + "if(han===0||han/zh.length<0.32)return false;"
             + "if(zh.length>Math.max(o.length*1.8,o.length+12))return false;"
             + "return true;}";
    }

    public static String note() {
        return "译文质量闸门：清词性 / 学科标记 / 字面换行 / 多义项，"
             + "中文页不翻，逐词拼接与词典 dump 一律保留原文。宁可不翻，也不翻错。";
    }
}

