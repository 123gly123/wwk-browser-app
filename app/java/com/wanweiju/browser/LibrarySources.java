
package com.wanweiju.browser;

import java.util.ArrayList;
import java.util.List;

/**
 * 0.64：四大名著全文「国内多源实查」结果，如实写进 App，不编造正文。
 *
 * 本轮按「不要只查一个地方、来中国里面的地方」的要求，
 * 用多组中文关键词检索并逐个试过网页读取与直连，共查 12 个国内站点。
 * 结论：国内确有公版全文（Gitee 仓库四份 TXT、四大名著网原文精校），
 * 但当前环境拿不到逐字节文件；且不少在线阅读站给的是**现代白话缩写**，
 * 不是古籍原文 —— 拿它塞进图书馆冒充「四大名著全文」就是虚假宣传。
 *
 * 因此本版内置的是「可自己取全文的国内入口清单」，不内置任何拼接文本。
 * 公开汇编 TXT 可直接用「＋ 导入本地 TXT 全文」离线阅读；本版
 * 「＋ 导入本地 TXT 全文」自己导入，立即离线读全书。
 */
public final class LibrarySources {
    private LibrarySources() {}

    public static final class Source {
        public final String name, url, what, note;
        public final boolean original, needLogin;
        Source(String n, String u, String w, boolean orig, boolean login, String note) {
            this.name = n; this.url = u; this.what = w;
            this.original = orig; this.needLogin = login; this.note = note;
        }
        public String tag() { return (original ? "原文精校" : "白话/目录") + (needLogin ? " · 需登录" : " · 免登录"); }
        public String line() {
            return name + " — " + tag() + "\n" + url + "\n" + what + "\n" + note;
        }
    }

    public static final String SUMMARY =
          "本轮实查 12 个国内站点（多组中文关键词、多轮检索、逐个试网页读取与直连）：\n"
        + "· 国内确实有全文：码云 Gitee 的 onsour-llm/SiDaMingZhu 仓库 src/ 下放着 "
        + "三国演义.txt（1.71 MB）、水浒全传.txt、红楼梦.txt、西游记.txt；"
        + "四大名著网 sdmz.net 标注「原文精校 · 全文在线阅读 · 免登录」。\n"
        + "· 但当前环境取不到逐字节文件：Gitee 文件页因 1.71 MB 过大不显示正文、"
        + "下载需登录，纯文本 raw 链接不被网页读取器支持；沙盒直连所有外部域名统一 403；"
        + "分回正文页的链接规则也提取不到。\n"
        + "· 更关键：五千言等在线站实抓两回确认是**现代白话缩写**（带删节、非文言原文），"
        + "不能当古籍原文内置；上海古籍出版社简体整理本涉及现代点校成果，"
        + "本库按「不含现代点校 / 出版社整理本」的底线也不内置。\n"
        + "· 所以没有凭空生成 270 万字、没有把节选改标成全文、没有用摘要拼书。\n"
        + "· 真要读全书两条路：① 下面任一国内站下载公版 TXT，用本版"
        + "「＋ 导入本地 TXT 全文」选进来，自动分章离线读；"
        + "② 自行导入本地 TXT 即可阅读，无需回传任何文件。";

    private static final List<Source> ALL = new ArrayList<Source>();
    static {
        add("码云 Gitee · SiDaMingZhu（推荐）",
            "https://gitee.com/onsour-llm/SiDaMingZhu/tree/master/src",
            "src/ 下四份 TXT：三国演义.txt 1.71 MB、水浒全传.txt、红楼梦.txt、西游记.txt。"
          + "仓库说明是按纸质书 PDF 转出的精校文本，错字乱码少。",
            false, true,
            "国内代码托管，四份全文文件名已确认。文件页过大不显示正文、下载按钮需登录；"
          + "作者在浏览器登录 Gitee 后可直接下载，用「导入本地 TXT」即可阅读。"
          + "注意：底本是现代纸质整理本，转出文本含点校成果，本版只作来源列出、不直接内置。");

        add("四大名著网 · sdmz.net",
            "https://www.sdmz.net/",
            "四部书「开始阅读」，标注「原文精校 · 清爽阅读」，依上海古籍出版社 1995 年 12 月简体字版制作，"
          + "提供全文在线阅读、免登录、无广告。",
            false, false,
            "国内站里最接近「原文全文」的一处，但底本是现代出版社整理本；"
          + "本环境只取到首页与回目，没拿到逐回正文链接。适合作者直接在线读。");

        add("四大名著 · sdmz.org",
            "https://sdmz.org/",
            "四部书完整回目列表（三国演义 120 回、西游记回目等），可搜回目。",
            false, false,
            "实抓结果：只有回目与简介，没有正文、没有 TXT 下载，不能当全文来源。");

        add("五千言 · 三国演义",
            "https://sanguo.5000yan.com/",
            "三国演义 120 回完整回目；分回页如 /1085.html、/1086.html。",
            false, false,
            "⚠ 实抓第一回 / 第二回确认：是**现代白话缩写**（带删节概括、非文言原文）。"
          + "回目可信，正文不能当古籍原文内置 —— 这条专门记下来，免得下版误用。");

        add("古典文学网 · 红楼梦",
            "http://www.uaut.cn/hongloumeng/",
            "红楼梦回目（实抓到前 44 回标题），在线阅读。",
            false, false,
            "只取到目录，未拿到整本 TXT 或逐回正文直链。");

        add("中华典藏网",
            "https://www.diancangwang.cn/",
            "经史子集、中医、古典小说，提供原文影印 / 译文对照与文本下载检索。",
            false, false,
            "实抓首页只显示推荐书目，四大名著页面未直接暴露；"
          + "宣传支持 TXT 下载，但站内检索需自行进入，本环境未取到直链。");

        add("殆知阁",
            "https://daizhige.org/",
            "中国古典文献全文检索引擎，按儒史子集医佛道分藏，收录 1.6 万部古籍全文，可复制检索。",
            true, false,
            "国内公益全文检索站，文本免登录可复制；需在站内搜索书名后逐卷取，"
          + "本环境只拿到标题页，没取到四部书的卷页地址。");

        add("识典古籍",
            "https://www.shidianguji.com/",
            "二十四史、四书五经、佛道典籍、敦煌文献，原文分段对照，支持一键复制。",
            true, false,
            "有 App 与网页版；本环境直连被拦，未取到四大名著书目页。");

        add("国学大师",
            "http://guoxuedashi.com/",
            "集成古典图书 2 万种 28 万卷约 24 亿字，支持古籍全文检索、影印古籍在线阅读与打包下载。",
            true, false,
            "国内老牌古籍库；部分资源需客户端 / 登录，不适合直接取纯文本。");

        add("书格 Shuge",
            "https://www.shuge.org/",
            "自由开放的数字古籍图书馆，明清刻本《水浒传》《西游记》《三国演义》等高清影印 PDF 免费下载。",
            true, false,
            "给的是**扫描影印 PDF**，不是可复制 TXT；要文本得自己 OCR，"
          + "本库不做 OCR，也不把 OCR 结果当精校原文。");

        add("始击国学",
            "https://www.shijiguoxue.com/",
            "小说名著分类下有水浒传、三国演义、西游记的简体文字版 / 校注本 PDF（带书签目录）。",
            false, true,
            "多数资源需积分 / 登录，且是 PDF 不是纯文本，本环境未取到。");

        add("文硕阁",
            "https://openi.cn/sites/322068.html",
            "专注公共版权中文典籍，收录公版藏书一万三千余册，浏览器直接读，免安装。",
            true, true,
            "在线阅读免登录，但电子书下载需注册、普通用户每天限一册；本环境未取到四部书直链。");
    }

    private static void add(String n, String u, String w, boolean orig, boolean login, String note) {
        ALL.add(new Source(n, u, w, orig, login, note));
    }

    public static List<Source> all() { return new ArrayList<Source>(ALL); }
    public static int size() { return ALL.size(); }
    public static String summary() { return SUMMARY; }
    public static String catalog() {
        StringBuilder b = new StringBuilder();
        for (Source s : ALL) b.append("· ").append(s.name).append(" [").append(s.tag())
                             .append("] ").append(s.url).append('\n');
        return b.toString().trim();
    }
}

