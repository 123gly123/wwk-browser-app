
package com.wanweiju.browser;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * 0.22 科普综合（用户这轮明确要「把抓取到的网页综合说一下」）。
 *
 * 之前几版按「别汇总」把答案卡整条删了；这版按新指令加回来，但严格限定，
 * 绝不回到「胡说八道」那条老路上：
 *
 *   ① **只取科普 / 解释类**：百科、知道、知乎问答、果壳、学术，或标题含
 *      「为什么 / 原理 / 成因 / 形成 / 是什么 / 科普 / 解析 / 详解 / 入门」等。
 *   ② **音乐 / MV / 歌曲 / 影视 / 娱乐一律不进**：既按标题词判，也按域名判，
 *      还把 VIDEO 分区整类排除 —— 搜「彩虹」不会再冒出周杰伦《彩虹》1080P MV。
 *   ③ **抽取式，不是生成式**：只从抓到的网页原文里挑完整句子，原样摘录、
 *      不改写字词、不拼接成新句子、不补因果。每句带 [序号] 和来源域名，
 *      下面列出可点出处。卡片上明写「原文摘录 · 非 AI 生成」。
 *   ④ 科普条目不足就如实说「不做综合」，不硬凑、不编。
 *   ⑤ JS 渲染页（例如 disk-vue 那句提示）没有实质正文，直接跳过。
 */
public final class Digest {
    private Digest() {}

    /** 音乐 / 影音 / 娱乐：命中即踢出综述 */
    private static final String[] FUN = {
        "mv", "1080p", "4k", "高清mv", "在线看", "在线观看", "歌词", "歌曲", "专辑",
        "演唱会", "试听", "修复版", "音乐", "mv在线", "主题曲", "原声", "ost", "翻唱",
        "电视剧", "电影", "综艺", "小说", "壁纸", "写真", "剧照", "票房", "开播", "演唱会"
    };
    private static final String[] FUN_HOST = {
        "y.qq.com", "music.163.com", "kugou.com", "kuwo.cn", "ximalaya.com", "qingting.fm",
        "bilibili.com/video", "douyin.com", "kuaishou.com", "youku.com", "iqiyi.com",
        "v.qq.com", "mgtv.com", "ixigua.com", "haokan.baidu.com", "acfun.cn",
        "youtube.com", "spotify.com", "douban.com/subject", "m.weibo.cn"
    };
    /** 科普 / 解释类站点优先 */
    private static final String[] SCI_HOST = {
        "baike.baidu.com", "baike.sogou.com", "baike.so.com", "baike.qq.com", "baike.com",
        "zhidao.baidu.com", "wenwen.sogou.com", "wenda.so.com", "zhihu.com", "guokr.com",
        "dxy.cn", "jiankang.baidu.com", "chunyuyisheng.com", "haodf.com",
        "xueshu.baidu.com", "wanfangdata", "cnki.net", "cqvip.com", "arxiv.org", "readpaper",
        "wikipedia.org", "sciencedaily", "phys.org", "nasa.gov", "noaa.gov", "nmc.cn",
        "weather.com.cn", "mozilla.org", "w3.org", "rfc-editor", "developer.mozilla",
        "mbalib.com", "moegirl.org.cn", "std.samr.gov.cn", "gov.cn"
    };
    /** 标题/摘要含这些词才算「在讲原理」，普通新闻、商品页不进综述 */
    private static final String[] EXPLAIN = {
        "为什么", "为何", "原理", "成因", "形成", "产生", "是怎么", "是什么", "原因",
        "科普", "解析", "解释", "详解", "入门", "指南", "教程", "知识", "介绍", "说明",
        "区别", "对比", "如何工作", "工作机制", "定义", "概念", "概述", "浅谈", "一文",
        "why ", "how ", "what is", "explained", "introduction", "guide", "tutorial"
    };
    /** 明显不是正文的占位文本 */
    private static final String[] NO_BODY = {
        "doesn't work properly without javascript", "please enable it to continue",
        "javascript is disabled", "请开启javascript", "页面加载中", "loading..."
    };

    public static class Line {
        public String text;     // 原样摘录的完整句子
        public String host;     // 来源域名
        public String url;      // 可点出处
        public int ref;         // [1] [2] …
    }
    public static class Out {
        public final List<Line> lines = new ArrayList<Line>();
        /** 可点出处（按 ref 顺序） */
        public final List<Line> refs = new ArrayList<Line>();
        public String label = "科普综合 · 原文摘录（非 AI 生成）";
        public String note = "";
        public boolean ok() { return !lines.isEmpty(); }
    }

    /** 判定一条结果是否「科普类、可进综述」 */
    public static boolean isScience(SearchHub.Item it) {
        if (it == null) return false;
        if (it.kind == OwnSearch.VIDEO || it.kind == OwnSearch.OFFICIAL) return false;
        String t = (it.title == null ? "" : it.title).toLowerCase(Locale.US);
        String u = (it.url == null ? "" : it.url).toLowerCase(Locale.US);
        String s = (it.snippet == null ? "" : it.snippet).toLowerCase(Locale.US);
        for (String f : FUN_HOST) if (u.contains(f)) return false;
        for (String f : FUN) if (t.contains(f)) return false;
        for (String f : NO_BODY) if (s.contains(f)) return false;
        for (String h : SCI_HOST) if (u.contains(h)) return true;
        String ts = t + " " + s;
        for (String e : EXPLAIN) if (ts.contains(e)) return true;
        return false;
    }

    /** 从抓到的网页里挑句子，做抽取式综合 */
    public static Out build(String q, List<SearchHub.Item> items) {
        Out out = new Out();
        if (items == null || items.isEmpty()) {
            out.note = "本轮没有抓到网页，不做综合。";
            return out;
        }
        final String core = Query.core(q).toLowerCase(Locale.US);
        List<SearchHub.Item> sci = new ArrayList<SearchHub.Item>();
        for (SearchHub.Item it : items) if (isScience(it)) sci.add(it);
        if (sci.size() < 2) {
            out.note = "本轮科普 / 解释类条目不足 " + sci.size() + " 条，不做综合；"
                     + "音乐、MV、歌曲、影视与娱乐内容已全部排除。";
            return out;
        }

        // 候选句：优先摘要，其次标题；只切句、不改写
        List<Cand> cands = new ArrayList<Cand>();
        for (SearchHub.Item it : sci) {
            String body = it.snippet == null ? "" : it.snippet.trim();
            if (body.length() < 10 && it.title != null) body = it.title.trim();
            String[] parts = body.split("[。！？!?；;\\n]+");
            for (String p : parts) {
                String s = p.replaceAll("\\s+", " ").trim();
                if (s.length() < 12 || s.length() > 180) continue;
                if (NO_BODY_hit(s)) continue;
                double sc = 0;
                String sl = s.toLowerCase(Locale.US);
                if (core.length() >= 2 && sl.contains(core)) sc += 12;
                for (String e : EXPLAIN) if (sl.contains(e)) { sc += 6; break; }
                String u = (it.url == null ? "" : it.url).toLowerCase(Locale.US);
                for (String h : SCI_HOST) if (u.contains(h)) { sc += 8; break; }
                sc += Math.min(4, it.score / 12.0);
                // 广告 / 导航尾巴不进综述
                if (sl.contains("广告") || sl.contains("赞助") || sl.contains("推广")
                    || sl.contains("点击下载") || sl.contains("阅读全文")) sc -= 30;
                cands.add(new Cand(s, it, sc));
            }
        }
        // 去重（前 18 字相同视为同一句），按分数取前 4
        java.util.Collections.sort(cands, new java.util.Comparator<Cand>() {
            public int compare(Cand a, Cand b) { return Double.compare(b.score, a.score); }
        });
        Set<String> seen = new HashSet<String>();
        Set<String> seenHost = new HashSet<String>();
        for (Cand c : cands) {
            if (out.lines.size() >= 4) break;
            String k = c.text.length() > 18 ? c.text.substring(0, 18) : c.text;
            if (!seen.add(k)) continue;
            // 尽量跨来源，别 4 句全来自同一站
            String host = Index.hostOfCompat(c.item.url);
            if (seenHost.contains(host) && out.lines.size() >= 2) continue;
            seenHost.add(host);
            Line l = new Line();
            l.text = c.text; l.host = host.isEmpty() ? (c.item.source == null ? "本地" : c.item.source) : host;
            l.url = c.item.url == null ? "" : c.item.url;
            l.ref = out.lines.size() + 1;
            out.lines.add(l);
            out.refs.add(l);
        }
        if (out.lines.isEmpty()) {
            out.note = "科普条目里没有可摘录的完整句子（多为无正文的 JS 渲染页），不做综合；"
                     + "音乐 / 娱乐内容已排除。";
        } else {
            out.note = "从 " + sci.size() + " 条科普类网页里摘录 " + out.lines.size()
                     + " 句原文；音乐 / MV / 歌曲 / 影视一律未采用。句子未改写、未拼接，点出处看原文。";
        }
        return out;
    }

    private static boolean NO_BODY_hit(String s) {
        String l = s.toLowerCase(Locale.US);
        for (String f : NO_BODY) if (l.contains(f)) return true;
        return false;
    }

    private static class Cand {
        String text; SearchHub.Item item; double score;
        Cand(String t, SearchHub.Item i, double s) { text = t; item = i; score = s; }
    }

    /** 单测用：把综合说明拼成纯文本，便于断言不含音乐词 */
    public static String plain(Out o) {
        StringBuilder b = new StringBuilder();
        for (Line l : o.lines) b.append('[').append(l.ref).append("] ").append(l.text).append('\n');
        return b.toString();
    }
}

