
package com.wanweiju.browser;

import java.util.ArrayList;
import java.util.List;

/**
 * 0.88：世界之最 **独立资料库** —— 只收「现行 / 最新 / 有明确来源」的条目。
 *
 * 按用户要求「把没用的、旧的都去掉」：
 *   · 0.74 两册跑步专项 / 自然地理旧汇编 —— 下线，不进本库
 *   · 0.75 的 2020 条《综合世界纪录与百科大全》（含 2023 年 2:00:35 等废弃值）—— 下线
 *   · 0.86 的 6143 条结构化集（1464 条历史 progression 全是已被打破的旧纪录、
 *     4300 条榜单排名不是世界纪录）—— 下线；assets/world_dataset.tsv 一并删除
 *   · 不再有「待批准 / 已废弃 / 2023 马拉松」混在现行列表里
 *
 * 全部条目 2026-11-28 联网复核，逐条带来源名 + 可点地址 + 核实日。
 * 状态只有四种：RATIFIED（管理机构已批准）/ CURRENT（现行有效）/ UNRATIFIED（明确未批准，
 * 只作反例收录，绝不混充纪录）/ APPROX（地理气候通行约数，写明口径差异）。
 *
 * 如实边界：地理类多为约数、不同测法有差异；Chepngetich 禁赛说明来自二手源；
 * 2026-11-10 那批批准公告在本环境检索只拿到摘要、未附直链，逐条标「未附直链」，
 * 不编 URL；本库不是官方数据库，刷新快的项目以管理机构最新公告为准。
 */
public final class WorldBests {
    private WorldBests() {}

    public static final String CHECKED = "2026-11-28";
    public static final String CHECKED_TZ = "Asia/Shanghai";

    public static final String S_RATIFIED = "已批准";
    public static final String S_CURRENT = "现行";
    public static final String S_UNRATIFIED = "未批准";
    public static final String S_APPROX = "约数";

    public static final String C_TRACK = "🏃 田径";
    public static final String C_SWIM = "🏊 游泳";
    public static final String C_GEO = "🌍 地理 · 气候";
    public static final String C_REJECT = "⚠️ 未批准 / 非纪录口径";

    private static final String WA8 =
        "https://worldathletics.org/news/press-releases/ratified-world-records-sawe-ehammer-charlton-mcrae-yan-duplantis-assefa";
    private static final String WA_LONDON =
        "https://worldathletics.org/competitions/world-athletics-label-road-races/news/sawe-two-hour-assefa-world-record-london-marathon";
    private static final String WA_MARA =
        "https://worldathletics.org/records/by-discipline/road-running/marathon?__nextLocale=en";
    private static final String WA_PV =
        "https://worldathletics.org/records/by-progression/15143?type=2";
    private static final String WA_BOLT =
        "https://worldathletics.org/hu/competitions/world-athletics-ultimate-championship/world-athletics-ultimate-championships-7212925/news/feature/whats-your-ultimate-usain-bolt";
    private static final String GUINNESS =
        "https://www.guinnessworldrecords.cn/news/2025/8/usain-bolt-icon";
    private static final String OMEGA =
        "https://www.omegatiming.com/File/00011A0003FFFFFFFFFFFFFFFFFFFF1F.pdf";
    private static final String SWIM100 =
        "https://swimmersworld.co.uk/?p=2864";
    private static final String RUNPACE =
        "https://www.runpace.co/guides/womens-marathon-world-record";
    private static final String GOV_EVEREST =
        "https://www.gov.cn/xinwen/2020-12/08/content_5568012.htm";
    private static final String WMO =
        "https://public.wmo.int/sites/default/files/2025-07/Table_Records_25Jul2025.pdf";
    private static final String MNR =
        "https://www.mnr.gov.cn/zt/hd/dqr/34/xg/200711/t20071123_2052230.html";
    private static final String TRENCH =
        "https://baike.baidu.com/item/%E9%A9%AC%E9%87%8C%E4%BA%9A%E7%BA%B3%E6%B5%B7%E6%B2%9F/172541";
    private static final String XINHUA_KIPLIMO =
        "https://www.news.cn/sports/20260309/988c4c6d8a674fecb8e815c259ddc99e/c.html";
    private static final String QQ_KIPLIMO =
        "https://news.qq.com/rain/a/20260205A05ICV00?id=20260205A05ICV00";
    private static final String BAIKE_HALF =
        "https://baike.baidu.com/item/%E7%94%B7%E5%AD%90%E5%8D%8A%E7%A8%8B%E9%A9%AC%E6%8B%89%E6%9D%BE%E4%B8%96%E7%95%8C%E7%BA%AA%E5%BD%95";
    private static final String NO_URL = "";
    private static final String WA_NOV10 = "世界田联 2026-11-10 新闻稿《Ratified: world records for Dos Santos, Kejelcha, Kerr and Russell》（本环境检索只拿到摘要，未附直链）";

    /** 分类 \t 项目 \t 数值 \t 保持者/对象 \t 地点 \t 日期 \t 状态 \t 来源名 \t 来源URL \t 备注 */
    public static final String[] ROWS = {
        C_TRACK+"\t男子马拉松\t1:59:30\t萨巴斯蒂安·萨维 Sabastian Sawe（肯尼亚）\t伦敦马拉松\t2026-04-26\t"+S_RATIFIED+"\t世界田联 8 项纪录批准公告 / 伦敦赛报\t"+WA8+"\t正式比赛首次跑进 2 小时；把基普图姆 2:00:35（2023 芝加哥）提升 65 秒。亚军科杰尔查 1:59:41、季军基普利莫 2:00:28 也快于旧纪录。后半程 59:01 负分割。",
        C_TRACK+"\t女子马拉松（混合赛 Mx）\t2:09:56\t露丝·切普恩杰蒂奇 Ruth Chepngetich（肯尼亚）\t芝加哥马拉松\t2024-10-13\t"+S_CURRENT+"\t世界田联马拉松纪录页\t"+WA_MARA+"\t女子马拉松有两套官方口径：混合赛与纯女子赛。该成绩仍在纪录表；运动员正服三年禁赛、成绩未被取消（禁赛说明来自 RunPace 二手源，非官方裁决原文）。",
        C_TRACK+"\t女子马拉松（纯女子 Wo）\t2:15:41\t蒂格斯特·阿塞法 Tigst Assefa（埃塞俄比亚）\t伦敦马拉松\t2026-04-26\t"+S_RATIFIED+"\t世界田联 8 项纪录批准公告 / 纪录页\t"+WA8+"\t提升自己 2:15:50（2025 伦敦）9 秒；该场首次三人同破 2:16。与上条混合赛纪录并列，不是同一口径，不互相替代。",
        C_TRACK+"\t男子半程马拉松\t56:51\t约米夫·科杰尔查 Yomif Kejelcha（埃塞俄比亚）\t布宜诺斯艾利斯半马\t2026-08-23\t"+S_RATIFIED+"\t"+WA_NOV10+"\t"+NO_URL+"\t提升里斯本 57:20 共 29 秒，合规条件下首位破 57 分。百度百科等二手页仍写「待认证」，以 2026-11-10 官方批准公告为准。",
        C_TRACK+"\t男子 1 英里\t3:42.66\t乔什·科尔 Josh Kerr（英国）\t伦敦钻石联赛\t2026-07-18\t"+S_RATIFIED+"\t"+WA_NOV10+"\t"+NO_URL+"\t破奎罗伊 3:43.13（1999 罗马）；1500m 分段 3:27.62。",
        C_TRACK+"\t男子 400 米栏\t45.80\t艾莉森·多斯桑托斯 Alison dos Santos（巴西）\t苏黎世钻石联赛\t2026-08-27\t"+S_RATIFIED+"\t"+WA_NOV10+"\t"+NO_URL+"\t破瓦尔霍姆 45.94（2021 东京）0.14 秒。",
        C_TRACK+"\t女子 100 米栏\t12.09\t马赛·拉塞尔 Masai Russell（美国）\t苏黎世钻石联赛\t2026-08-27\t"+S_RATIFIED+"\t"+WA_NOV10+"\t"+NO_URL+"\t破阿穆桑 12.12（2022 俄勒冈）0.03 秒。",
        C_TRACK+"\t男子撑杆跳高\t6.31 m\t阿曼德·杜普兰蒂斯 Armand Duplantis（瑞典）\t乌普萨拉 Mondo Classic\t2026-03-12\t"+S_RATIFIED+"\t世界田联 8 项批准公告 / 撑杆跳进展表\t"+WA_PV+"\t第 15 次刷新世界纪录，比 6.30 m（2025 东京）+1 cm。进展表里 6.30 及以下全是历史值，不列为现行条目。",
        C_TRACK+"\t男子室内 400 米\t44.52\t卡莱布·麦克雷 Khaleb McRae（美国）\t费城 Fayetteville\t2026-02-13\t"+S_RATIFIED+"\t世界田联 8 项纪录批准公告\t"+WA8+"\t短道（short track）口径，不与室外 400m 43.03 混写。",
        C_TRACK+"\t男子室内 4×800 米接力\t7:10.29\t美国队（Pender / Houser / Fiore / Dolan）\t费城\t2026-02-06\t"+S_RATIFIED+"\t世界田联 8 项纪录批准公告\t"+WA8+"\t短道接力口径。",
        C_TRACK+"\t男子室内七项全能\t6670 分\t西蒙·埃哈默 Simon Ehammer（瑞士）\t托伦室内世锦赛\t2026-03-21\t"+S_RATIFIED+"\t世界田联 8 项纪录批准公告\t"+WA8+"\t破伊顿 6645（2012 伊斯坦布尔）。",
        C_TRACK+"\t女子 60 米栏\t7.65\t德文·查尔顿 Devynne Charlton（巴哈马）\t托伦室内世锦赛\t2026-03-22\t"+S_RATIFIED+"\t世界田联 8 项纪录批准公告\t"+WA8+"\t追平自己 2024 格拉斯哥的世界纪录，公告列为批准项。",
        C_TRACK+"\t女子标枪（世界 U20）\t71.74 m\t严子怡（中国）\t厦门钻石联赛\t2026-05-23\t"+S_RATIFIED+"\t世界田联 8 项批准公告 / 国内报道\t"+WA8+"\t世界 U20 纪录，同时是成年组亚洲纪录、钻石联赛赛会纪录；成年组世界纪录仍是斯波塔科娃 72.28 m，不混写。",
        C_TRACK+"\t男子 100 米\t9.58\t尤塞恩·博尔特 Usain Bolt（牙买加）\t柏林世锦赛\t2009-08-16\t"+S_CURRENT+"\t世界田联 2026-06-09 专访 / 吉尼斯 2025\t"+WA_BOLT+"\t2026 年官方仍确认博尔特是 100m 与 200m 双项纪录保持者，旧汇编里写「已被超越」的说法不成立。",
        C_TRACK+"\t男子 200 米\t19.19\t尤塞恩·博尔特 Usain Bolt（牙买加）\t柏林世锦赛\t2009-08-20\t"+S_CURRENT+"\t世界田联 2026-06-09 专访 / 吉尼斯 2025\t"+GUINNESS+"\t同上，现行有效。",
        C_TRACK+"\t男子 4×100 米接力\t36.84\t牙买加队\t伦敦奥运会\t2012-08-11\t"+S_CURRENT+"\t吉尼斯世界纪录 2025 官方页\t"+GUINNESS+"\t现行有效。",
        C_SWIM+"\t男子 100 米自由泳（长池）\t46.40\t潘展乐（中国）\t巴黎奥运会\t2024-07-31\t"+S_CURRENT+"\tOMEGA 官方纪录表（截至 2026-08-09）\t"+OMEGA+"\t长池 50m 口径；短池 25m 另有一套纪录，不混写。",
        C_SWIM+"\t女子 100 米自由泳（长池）\t51.68\t玛丽特·斯滕贝亨 Marrit Steenbergen（荷兰）\t罗马 Sette Colli\t2026-06-27\t"+S_CURRENT+"\tSwimmers World 2026 汇总（二手源）\t"+SWIM100+"\t破舍斯特伦 51.71（2017）0.03 秒。本轮只核到二手汇总，未逐项核对 OMEGA 女子表，如实标注。",
        C_SWIM+"\t男子 50 米自由泳（长池）\t20.88\t卡梅伦·麦克沃伊 Cameron McEvoy（澳大利亚）\t深圳\t2026-03-20\t"+S_CURRENT+"\tOMEGA 官方纪录表（截至 2026-08-09）\t"+OMEGA+"\t长池口径。",
        C_SWIM+"\t男子 400 米自由泳（长池）\t3:39.96\t卢卡斯·马滕斯 Lukas Märtens（德国）\t斯德哥尔摩\t2025-04-12\t"+S_CURRENT+"\tOMEGA 官方纪录表（截至 2026-08-09）\t"+OMEGA+"\t长池口径。",
        C_SWIM+"\t男子 1500 米自由泳（长池）\t14:30.67\t鲍比·芬克 Bobby Finke（美国）\t巴黎奥运会\t2024-08-04\t"+S_CURRENT+"\tOMEGA 官方纪录表（截至 2026-08-09）\t"+OMEGA+"\t长池口径。",
        C_GEO+"\t最高山峰（雪面高程）\t8848.86 m\t珠穆朗玛峰（中国 · 尼泊尔）\t中尼联合测定\t2020-12-08\t"+S_CURRENT+"\t中国政府网 / 新华社\t"+GOV_EVEREST+"\t基于全球高程基准的官方雪面高程；8848 m 是旧值，只在此说明里提，不另列条目。",
        C_GEO+"\t海洋已知最深处\t约 10,925 m\t挑战者深渊 · 马里亚纳海沟\t西太平洋\t—\t"+S_APPROX+"\t百度百科（科普中国认证）\t"+TRENCH+"\t约数：不同测法有 10,934 / 10,935 / 11,034 m 等数值，自然资源部旧页写 11034 m。不写死唯一值，也不冒充精确测量。",
        C_GEO+"\t最深的湖泊\t约 1640 m\t贝加尔湖（俄罗斯）\t西伯利亚\t—\t"+S_APPROX+"\t自然资源部《地球之最》/ 星球研究所\t"+MNR+"\t约数：常见 1620 / 1642 / 1640+ m 三种写法；平均深度超 740 m、蓄水量约 23600 km³ 为世界第一。",
        C_GEO+"\t落差最大的瀑布\t979 m\t安赫尔瀑布（委内瑞拉）\t奥扬特普伊山\t—\t"+S_APPROX+"\t自然资源部《地球之最》\t"+MNR+"\t常见写法 979 m / 979.6 m，属约数。",
        C_GEO+"\t最大的咸水湖\t约 37.1 万 km²\t里海\t欧亚交界\t—\t"+S_APPROX+"\t自然资源部《地球之最》\t"+MNR+"\t面积随水位变化，属约数；最大淡水湖按面积是苏必利尔湖，口径不同。",
        C_GEO+"\t最大的热带沙漠\t约 777 万 km²\t撒哈拉沙漠\t北非\t—\t"+S_APPROX+"\t自然资源部《地球之最》\t"+MNR+"\t口径说明：若把极地荒漠算作沙漠，最大的是南极沙漠；这里只收「热带沙漠」口径，不把两个都写成世界第一。",
        C_GEO+"\t最长的河流\t约 6671 km\t尼罗河\t非洲\t—\t"+S_APPROX+"\t自然资源部《地球之最》\t"+MNR+"\t有争议：部分测法以亚马逊河为最长；这里按官方科普页口径并标约数，不假装无争议。",
        C_GEO+"\t流量最大的河流\t约 11 万 m³/s\t亚马逊河\t南美洲\t—\t"+S_APPROX+"\t自然资源部《地球之最》\t"+MNR+"\t入海流量约占全球 1/5；与「最长河流」不是同一指标。",
        C_GEO+"\t最大的岛屿\t约 217.56 万 km²\t格陵兰岛\t北美洲\t—\t"+S_APPROX+"\t自然资源部《地球之最》\t"+MNR+"\t约数，原页数字有 OCR 讹字，按通行值写并标注。",
        C_GEO+"\t最大的珊瑚礁\t约 21 万 km²\t大堡礁（澳大利亚）\t珊瑚海\t—\t"+S_APPROX+"\t自然资源部《地球之最》\t"+MNR+"\t约数。",
        C_GEO+"\t全球最高气温\t56.7 °C\tFurnace Creek（死亡谷，美国）\t1913-07-10\t"+S_CURRENT+"\t世界气象组织 WMO 天气气候极值表（2025-07 版）\t"+WMO+"\tWMO 官方表；旧汇编里的「巴士拉 58.8 °C」不获 WMO 承认，不列条目。",
        C_GEO+"\t全球最低气温\t-89.2 °C\t东方站 Vostok（南极）\t1983-07-21\t"+S_CURRENT+"\tWMO 极值表 / 央视网新华社\t"+WMO+"\t地面实测最低；卫星遥感更低值不是同一口径。",
        C_GEO+"\t最低海平面气压（不含龙卷）\t870 hPa\t台风 Tip 风眼\t西北太平洋\t1979-10-12\t"+S_CURRENT+"\tWMO 天气气候极值表\t"+WMO+"\t热带气旋口径。",
        C_GEO+"\t24 小时最大降雨\t1.825 m\tFoc-Foc（留尼汪）\t1966-08-07/08\t"+S_CURRENT+"\tWMO 天气气候极值表\t"+WMO+"\tWMO 官方表。",
        C_GEO+"\t最长连续无雨期\t172 个月\t阿里卡 Arica（智利）\t1903-10 至 1918-01\t"+S_CURRENT+"\tWMO 天气气候极值表\t"+WMO+"\tWMO 官方表。",
        C_GEO+"\t最重冰雹\t1.02 kg\tGopalganj（孟加拉国）\t1986-04-14\t"+S_CURRENT+"\tWMO 天气气候极值表\t"+WMO+"\tWMO 官方表。",
        C_REJECT+"\t男子半马 56:42（不是世界纪录）\t56:42\t雅各布·基普利莫 Jacob Kiplimo（乌干达）\t巴塞罗那半马\t2025-02\t"+S_UNRATIFIED+"\t新华网 / 腾讯新闻 / 百度百科\t"+XINHUA_KIPLIMO+"\t世界田联 2026-02-05 依技术规则 6.3.1 驳回：紧跟引导车破风、接受场外指导。只是史上最快成绩，不是纪录，绝不混进现行列表。",
        C_REJECT+"\t基普乔格 1:59:41（不计纪录）\t1:59:41\t埃鲁德·基普乔格 Eliud Kipchoge（肯尼亚）\t维也纳 INEOS 挑战\t2019\t"+S_UNRATIFIED+"\t世界田联伦敦赛报 / 大公文汇网\t"+WA_LONDON+"\t非合规竞赛（轮换配速员、表演赛），官方赛报写作 1:59:41、常见报道 1:59:40.2；萨维 2026 伦敦才是正式赛首次破 2。",
    };

    public static final class E {
        public final String cat, item, value, holder, place, date, status, src, url, note;
        E(String[] f) {
            cat=f[0]; item=f[1]; value=f[2]; holder=f[3]; place=f[4];
            date=f[5]; status=f[6]; src=f[7]; url=f[8]; note=f[9];
        }
        public boolean match(String q) {
            if (q == null || q.length() == 0) return true;
            String s = q.toLowerCase(java.util.Locale.US);
            return (cat+" "+item+" "+value+" "+holder+" "+place+" "+date+" "
                    +status+" "+src+" "+note).toLowerCase(java.util.Locale.US).contains(s);
        }
        public String detail() {
            StringBuilder b = new StringBuilder();
            b.append("【").append(status).append("】").append(item).append('\n')
             .append("数值：").append(value).append('\n')
             .append("保持者 / 对象：").append(holder).append('\n')
             .append("地点：").append(place).append("   日期：").append(date).append('\n')
             .append("分类：").append(cat).append('\n')
             .append("来源：").append(src).append('\n');
            if (url.length() > 0) b.append("地址：").append(url).append('\n');
            else b.append("地址：本轮检索未附直链，不编 URL\n");
            b.append("核实日：").append(CHECKED).append("（").append(CHECKED_TZ).append("）\n\n")
             .append("说明：").append(note);
            return b.toString();
        }
    }

    public static List<E> all() {
        List<E> r = new ArrayList<E>();
        for (String s : ROWS) {
            String[] f = s.split("\t", -1);
            if (f.length == 10) r.add(new E(f));
        }
        return r;
    }

    public static int count(String status) {
        int n = 0;
        for (E e : all()) if (e.status.equals(status)) n++;
        return n;
    }

    public static String statLine() {
        List<E> a = all();
        return "共 " + a.size() + " 条 · " + S_RATIFIED + " " + count(S_RATIFIED)
             + " · " + S_CURRENT + " " + count(S_CURRENT)
             + " · " + S_UNRATIFIED + " " + count(S_UNRATIFIED)
             + " · " + S_APPROX + " " + count(S_APPROX)
             + " · 核实 " + CHECKED + "（" + CHECKED_TZ + "）";
    }

    public static String retiredNote() {
        return "🧹 已下线（按「把没用的、旧的都去掉」）：\n"
             + "· 0.74 两册旧汇编《世界田联跑步世界纪录汇编》《自然地理极限》\n"
             + "· 0.75 的 2020 条《综合世界纪录与百科大全》（含 2023 年 2:00:35 等废弃值）\n"
             + "· 0.79 的 2026 专卡（与官方批准条目重复）\n"
             + "· 0.86 的 6143 条结构化集：1464 条历史 progression 全是已被打破的旧纪录，"
             + "4300 条是榜单排名、不是世界纪录；assets/world_dataset.tsv 一并删除\n"
             + "· 图书馆里的「🌍 世界之最」分类与 4 本旧书全部移除；本馆改为主菜单独立入口，"
             + "与图书馆、博物馆互不隶属。\n\n"
             + "⚠ 如实边界：地理类多为约数、不同测法有差异；Chepngetich 禁赛说明来自二手源；"
             + "2026-11-10 那批批准公告在本环境只拿到摘要、未附直链，逐条标「未附直链」，不编 URL；"
             + "女子 100 自只核到二手汇总，未逐项核对 OMEGA 女子表。刷新快的项目以管理机构最新公告为准。";
    }

    public static String exportTxt() {
        StringBuilder b = new StringBuilder();
        b.append("世界之最 · 现行 / 最新 / 权威条目\n")
         .append(statLine()).append("\n\n")
         .append(retiredNote()).append("\n\n");
        String cat = "";
        for (E e : all()) {
            if (!e.cat.equals(cat)) { cat = e.cat; b.append("\n=== ").append(cat).append(" ===\n"); }
            b.append("[").append(e.status).append("] ").append(e.item)
             .append("  ").append(e.value).append("  ").append(e.holder).append("\n")
             .append("    ").append(e.place).append(" · ").append(e.date).append("\n")
             .append("    ").append(e.note).append("\n")
             .append("    来源：").append(e.src);
            if (e.url.length() > 0) b.append("  ").append(e.url);
            b.append('\n');
        }
        return b.toString();
    }
}

