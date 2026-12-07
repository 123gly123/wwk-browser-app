
package com.wanweiju.browser;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * 0.62：图书馆 —— 收录公有领域（无版权）的文章、诗词与四大名著。
 *
 * 如实边界（写进界面，不夸大）：
 *   · 只收**古籍原文**：作者逝世久远、著作权财产权保护期已届满，原文属公有领域；
 *   · 不含现代点校 / 注释 / 白话译文 / 插图 / 整理本，那些可能另有版权；
 *   · 四大名著**不内置数百万字全书**，只收开篇原文片段 + 书目信息，明确标「节选」；
 *   · 古文 / 诗词收全文（篇幅可控），标「全文」；
 *   · 全部内置，不联网、不下载、不上传、不统计；离线可读。
 *
 * 纯 Java、无 SDK 依赖，JVM 可逐条真跑（Test70）。
 */
public final class Library {
    private Library() {}

    public static final int CAT_PROSE = 0, CAT_POEM = 1, CAT_FOUR = 2;
    /** 0.63：导入的本地 TXT 全文单独一类 */
    public static final int CAT_IMPORTED = 3;
    /** 0.74：世界之最（公开汇编资料，不是古籍，另有免责说明） */
    public static final int CAT_WORLD = 4;
    /**
     * 0.82：博物馆**不在图书馆里**。它是独立的图文展陈（MuseumActivity），
     * 由主菜单单独进入；这里只放书（古文 / 诗词 / 四大名著 / 导入 TXT / 世界之最汇编）。
     * CATS 回到 5 类，不再有「🏛 博物馆」分类。
     */
    /** 0.88：世界之最整块移出图书馆 → 主菜单第 48 项独立入口；分类回到 4 类 */
    public static final String[] CATS = { "古文 · 全文", "诗词 · 全文", "四大名著 · 开篇节选",
                                          "导入的全文 · 本地 TXT" };
    public static final String IMPORTED_LABEL = "导入的全文 · 本地 TXT";

    public static final class Book {
        public final String id, title, author, era, note, text, kind;
        public final int cat;
        public final boolean full;
        Book(String id, String title, String author, String era, int cat,
             boolean full, String note, String text) {
            this(id, title, author, era, cat, full, note, null, text);
        }
        /** kind 非 null 时用它代替「原文全文 / 节选」，给非古籍资料用 */
        Book(String id, String title, String author, String era, int cat,
             boolean full, String note, String kind, String text) {
            this.id = id; this.title = title; this.author = author; this.era = era;
            this.cat = cat; this.full = full; this.note = note; this.kind = kind; this.text = text;
        }
        public String label() {
            return title + " · " + author + "（" + (kind != null ? "资料" : full ? "全文" : "节选") + "）";
        }
        public String meta() {
            return "分类：" + CATS[cat] + "\n作者：" + author + " · " + era
                 + "\n收录：" + (kind != null ? kind : full ? "原文全文" : "原文开篇节选") + "\n" + note;
        }
        public int chars() { return text.length(); }
    }

    public static final String PUBLIC_NOTE =
          "版权说明：下列作品的作者逝世久远，著作权财产权保护期已届满，古籍原文属公有领域，"
        + "可以自由收录与阅读。本库只放原文，不含现代点校、注释、白话译文、插图或出版社整理本"
        + "——这些二次成果可能另有版权。四大名著内置的是开篇原文片段，"
        + "不内置数百万字全书、也不把节选改标成全文。全部内容随 App 内置，离线可读，不联网、不上传。\n"
        + "本版新增《孙子兵法》通行十三篇**全文**（逐篇独立成书）与《出师表》《师说》"
        + "《醉翁亭记》《前赤壁赋》《滕王阁序》《诫子书》六篇古文全文，"
        + "共新增 19 部；逐字按通行本录入，不是白话改写、不是网页摘要拼接，"
        + "异文以权威校本为准。\n"
        + "四大名著仍不内置全书：去主菜单「🧩 插件」装公版 TXT，或直接点「＋ 导入本地 TXT 全文」；"
        + "装好 / 导入的书会自动出现在图书馆「📥 作者的书架」，点开即读，不用再回插件页。"
        + "0.88 起「🌍 世界之最」已移出图书馆，改为主菜单独立入口（只收现行 / 最新 / 有来源的条目）；"
        + "0.74 两册旧汇编、0.75 的 2020 条大全、0.86 的 6143 条历史进展与榜单排名全部下线，"
        + "图书馆里不再有任何汇编资料。"
        + "0.82 起《博物馆》是**独立入口**（主菜单「🏛 博物馆」→ 图文展陈页），"
        + "不在图书馆分类里；图书馆只放书。官网源码改以完整逐字节 TXT 交付，"
        + "改回 .html 即官网本体、可下载。\n"
        + "全部内容可导出 TXT / PDF / DOCX。";

    private static final List<Book> ALL = new ArrayList<Book>();
    /**
     * 0.88：世界之最整块移出图书馆，改为主菜单第 48 项独立入口（WorldActivity）。
     * 0.74 两册旧汇编 / 0.75 的 2020 条大全 / 0.86 的 6143 条结构化集全部下线；
     * 旧数据类只作编译兼容层、App 里零入口零引用，assets/world_dataset.tsv 已删。
     */
    /**
     * 0.80：依要求**撤掉**图书馆里那条「官网 HTML 源码」展览书。
     * 它注入的是挖空 base64 的纯净版，既不能下载、也不能当展览品，留着碍眼。
     * 官网 HTML 源码改以**完整逐字节 TXT**交付（改回 .html 即官网本体，含内嵌安装包），
     * 不放进图书馆、不在 App 里装着自己（APK 内嵌官网会形成循环自引用）。
     * 保留两个空实现方法只为兼容旧调用，不再注册任何条目。
     */
    public static final String SITE_SOURCE_ID = "src_wwj_site";
    public static void setSiteSource(String s) { }
    public static String siteSource() { return ""; }
    public static void ensureSiteSource() { }
    static {
        /* ------------------------------ 古文 · 原文全文 ------------------------------ */
        add("prose_loushi", "陋室铭", "刘禹锡", "唐", CAT_PROSE, true,
            "《全唐文》所收短文，81 字。",
            "山不在高，有仙则名。水不在深，有龙则灵。斯是陋室，惟吾德馨。\n"
          + "苔痕上阶绿，草色入帘青。谈笑有鸿儒，往来无白丁。\n"
          + "可以调素琴，阅金经。无丝竹之乱耳，无案牍之劳形。\n"
          + "南阳诸葛庐，西蜀子云亭。孔子云：何陋之有？");

        add("prose_ailian", "爱莲说", "周敦颐", "北宋", CAT_PROSE, true,
            "《周元公集》所收短文。",
            "水陆草木之花，可爱者甚蕃。晋陶渊明独爱菊。自李唐来，世人甚爱牡丹。\n"
          + "予独爱莲之出淤泥而不染，濯清涟而不妖，中通外直，不蔓不枝，香远益清，亭亭净植，"
          + "可远观而不可亵玩焉。\n"
          + "予谓菊，花之隐逸者也；牡丹，花之富贵者也；莲，花之君子者也。\n"
          + "噫！菊之爱，陶后鲜有闻。莲之爱，同予者何人？牡丹之爱，宜乎众矣！");

        add("prose_chengtian", "记承天寺夜游", "苏轼", "北宋", CAT_PROSE, true,
            "《东坡志林》所收，元丰六年作。",
            "元丰六年十月十二日夜，解衣欲睡，月色入户，欣然起行。念无与为乐者，"
          + "遂至承天寺寻张怀民。怀民亦未寝，相与步于中庭。\n"
          + "庭下如积水空明，水中藻、荇交横，盖竹柏影也。\n"
          + "何夜无月？何处无竹柏？但少闲人如吾两人者耳。");

        add("prose_mashuo", "马说", "韩愈", "唐", CAT_PROSE, true,
            "《昌黎先生集·杂说》第四篇。",
            "世有伯乐，然后有千里马。千里马常有，而伯乐不常有。\n"
          + "故虽有名马，祗辱于奴隶人之手，骈死于槽枥之间，不以千里称也。\n"
          + "马之千里者，一食或尽粟一石。食马者不知其能千里而食也。\n"
          + "是马也，虽有千里之能，食不饱，力不足，才美不外见，且欲与常马等不可得，"
          + "安求其能千里也？\n"
          + "策之不以其道，食之不能尽其材，鸣之而不能通其意，执策而临之，曰：「天下无马！」\n"
          + "呜呼！其真无马邪？其真不知马也！");

        add("prose_sanxia", "三峡", "郦道元", "北魏", CAT_PROSE, true,
            "《水经注·江水》节（自成短文，通称《三峡》）。",
            "自三峡七百里中，两岸连山，略无阙处。重岩叠嶂，隐天蔽日，"
          + "自非亭午夜分，不见曦月。\n"
          + "至于夏水襄陵，沿溯阻绝。或王命急宣，有时朝发白帝，暮到江陵，"
          + "其间千二百里，虽乘奔御风，不以疾也。\n"
          + "春冬之时，则素湍绿潭，回清倒影，绝巘多生怪柏，悬泉瀑布，飞漱其间，"
          + "清荣峻茂，良多趣味。\n"
          + "每至晴初霜旦，林寒涧肃，常有高猿长啸，属引凄异，空谷传响，哀转久绝。\n"
          + "故渔者歌曰：「巴东三峡巫峡长，猿鸣三声泪沾裳。」");

        add("prose_taohua", "桃花源记", "陶渊明", "东晋", CAT_PROSE, true,
            "《陶渊明集》卷六，《桃花源诗》前记。",
            "晋太元中，武陵人捕鱼为业。缘溪行，忘路之远近。忽逢桃花林，夹岸数百步，"
          + "中无杂树，芳草鲜美，落英缤纷。渔人甚异之，复前行，欲穷其林。\n"
          + "林尽水源，便得一山，山有小口，仿佛若有光。便舍船，从口入。初极狭，才通人。"
          + "复行数十步，豁然开朗。土地平旷，屋舍俨然，有良田、美池、桑竹之属。"
          + "阡陌交通，鸡犬相闻。其中往来种作，男女衣着，悉如外人。黄发垂髫，并怡然自乐。\n"
          + "见渔人，乃大惊，问所从来。具答之。便要还家，设酒杀鸡作食。"
          + "村中闻有此人，咸来问讯。自云先世避秦时乱，率妻子邑人来此绝境，不复出焉，"
          + "遂与外人间隔。问今是何世，乃不知有汉，无论魏晋。此人一一为具言所闻，皆叹惋。"
          + "余人各复延至其家，皆出酒食。停数日，辞去。此中人语云：「不足为外人道也。」\n"
          + "既出，得其船，便扶向路，处处志之。及郡下，诣太守，说如此。太守即遣人随其往，"
          + "寻向所志，遂迷，不复得路。\n"
          + "南阳刘子骥，高尚士也，闻之，欣然规往。未果，寻病终，后遂无问津者。");

        add("prose_xiaoshitan", "小石潭记", "柳宗元", "唐", CAT_PROSE, true,
            "《永州八记》第四篇。",
            "从小丘西行百二十步，隔篁竹，闻水声，如鸣珮环，心乐之。伐竹取道，"
          + "下见小潭，水尤清冽。全石以为底，近岸，卷石底以出，为坻，为屿，为嵁，为岩。"
          + "青树翠蔓，蒙络摇缀，参差披拂。\n"
          + "潭中鱼可百许头，皆若空游无所依，日光下澈，影布石上。佁然不动，俶尔远逝，"
          + "往来翕忽，似与游者相乐。\n"
          + "潭西南而望，斗折蛇行，明灭可见。其岸势犬牙差互，不可知其源。\n"
          + "坐潭上，四面竹树环合，寂寥无人，凄神寒骨，悄怆幽邃。以其境过清，"
          + "不可久居，乃记之而去。\n"
          + "同游者：吴武陵，龚古，余弟宗玄。隶而从者，崔氏二小生，曰恕己，曰奉壹。");

        add("prose_yueyang", "岳阳楼记", "范仲淹", "北宋", CAT_PROSE, true,
            "《范文正公集》，庆历六年作。",
            "庆历四年春，滕子京谪守巴陵郡。越明年，政通人和，百废具兴，"
          + "乃重修岳阳楼，增其旧制，刻唐贤今人诗赋于其上，属予作文以记之。\n"
          + "予观夫巴陵胜状，在洞庭一湖。衔远山，吞长江，浩浩汤汤，横无际涯，"
          + "朝晖夕阴，气象万千，此则岳阳楼之大观也，前人之述备矣。\n"
          + "然则北通巫峡，南极潇湘，迁客骚人，多会于此，览物之情，得无异乎？\n"
          + "若夫淫雨霏霏，连月不开，阴风怒号，浊浪排空，日星隐曜，山岳潜形，"
          + "商旅不行，樯倾楫摧，薄暮冥冥，虎啸猿啼。登斯楼也，则有去国怀乡，"
          + "忧谗畏讥，满目萧然，感极而悲者矣。\n"
          + "至若春和景明，波澜不惊，上下天光，一碧万顷，沙鸥翔集，锦鳞游泳，"
          + "岸芷汀兰，郁郁青青。而或长烟一空，皓月千里，浮光跃金，静影沉璧，"
          + "渔歌互答，此乐何极！登斯楼也，则有心旷神怡，宠辱偕忘，把酒临风，其喜洋洋者矣。\n"
          + "嗟夫！予尝求古仁人之心，或异二者之为，何哉？不以物喜，不以己悲，"
          + "居庙堂之高则忧其民，处江湖之远则忧其君。是进亦忧，退亦忧，"
          + "然则何时而乐耶？其必曰「先天下之忧而忧，后天下之乐而乐」乎！\n"
          + "噫！微斯人，吾谁与归？时六年九月十五日。");

        /* ------------------------------ 诗词 · 原文全文 ------------------------------ */
        add("poem_jingye", "静夜思", "李白", "唐", CAT_POEM, true, "《李太白集》。",
            "床前明月光，疑是地上霜。\n举头望明月，低头思故乡。");
        add("poem_chunxiao", "春晓", "孟浩然", "唐", CAT_POEM, true, "《孟浩然集》。",
            "春眠不觉晓，处处闻啼鸟。\n夜来风雨声，花落知多少。");
        add("poem_guanque", "登鹳雀楼", "王之涣", "唐", CAT_POEM, true, "《全唐诗》。",
            "白日依山尽，黄河入海流。\n欲穷千里目，更上一层楼。");
        add("poem_jiangxue", "江雪", "柳宗元", "唐", CAT_POEM, true, "《柳河东集》。",
            "千山鸟飞绝，万径人踪灭。\n孤舟蓑笠翁，独钓寒江雪。");
        add("poem_jueju", "绝句", "杜甫", "唐", CAT_POEM, true, "《杜工部集》。",
            "两个黄鹂鸣翠柳，一行白鹭上青天。\n窗含西岭千秋雪，门泊东吴万里船。");
        add("poem_lushan", "望庐山瀑布", "李白", "唐", CAT_POEM, true, "《李太白集》。",
            "日照香炉生紫烟，遥看瀑布挂前川。\n飞流直下三千尺，疑是银河落九天。");
        add("poem_cao", "赋得古原草送别", "白居易", "唐", CAT_POEM, true, "《白氏长庆集》。",
            "离离原上草，一岁一枯荣。\n野火烧不尽，春风吹又生。\n"
          + "远芳侵古道，晴翠接荒城。\n又送王孙去，萋萋满别情。");
        add("poem_shuidiao", "水调歌头·明月几时有", "苏轼", "北宋", CAT_POEM, true,
            "《东坡乐府》，丙辰中秋作。",
            "丙辰中秋，欢饮达旦，大醉，作此篇，兼怀子由。\n\n"
          + "明月几时有？把酒问青天。不知天上宫阙，今夕是何年。\n"
          + "作者欲乘风归去，又恐琼楼玉宇，高处不胜寒。起舞弄清影，何似在人间。\n\n"
          + "转朱阁，低绮户，照无眠。不应有恨，何事长向别时圆？\n"
          + "人有悲欢离合，月有阴晴圆缺，此事古难全。\n"
          + "但愿人长久，千里共婵娟。");
        add("poem_chibi", "念奴娇·赤壁怀古", "苏轼", "北宋", CAT_POEM, true,
            "《东坡乐府》。",
            "大江东去，浪淘尽，千古风流人物。\n"
          + "故垒西边，人道是，三国周郎赤壁。\n"
          + "乱石穿空，惊涛拍岸，卷起千堆雪。\n"
          + "江山如画，一时多少豪杰。\n\n"
          + "遥想公瑾当年，小乔初嫁了，雄姿英发。\n"
          + "羽扇纶巾，谈笑间，樯橹灰飞烟灭。\n"
          + "故国神游，多情应笑作者，早生华发。\n"
          + "人生如梦，一尊还酹江月。");
        add("poem_jiangjinjiu", "将进酒", "李白", "唐", CAT_POEM, true, "《李太白集·乐府》。",
            "君不见黄河之水天上来，奔流到海不复回。\n"
          + "君不见高堂明镜悲白发，朝如青丝暮成雪。\n"
          + "人生得意须尽欢，莫使金樽空对月。\n"
          + "天生作者材必有用，千金散尽还复来。\n"
          + "烹羊宰牛且为乐，会须一饮三百杯。\n"
          + "岑夫子，丹丘生，将进酒，杯莫停。\n"
          + "与君歌一曲，请君为作者倾耳听。\n"
          + "钟鼓馔玉不足贵，但愿长醉不复醒。\n"
          + "古来圣贤皆寂寞，惟有饮者留其名。\n"
          + "陈王昔时宴平乐，斗酒十千恣欢谑。\n"
          + "主人何为言少钱，径须沽取对君酌。\n"
          + "五花马，千金裘，呼儿将出换美酒，与尔同销万古愁。");

        /* ------------------------------ 四大名著 · 开篇原文节选 ------------------------------ */
        add("four_sanguo", "三国演义 · 第一回开篇", "罗贯中", "元末明初", CAT_FOUR, false,
            "卷首《临江仙》与第一回起首。全书一百二十回，此处只收开篇，不内置全书。",
            "【卷首词 · 临江仙】\n"
          + "滚滚长江东逝水，浪花淘尽英雄。是非成败转头空。\n"
          + "青山依旧在，几度夕阳红。\n"
          + "白发渔樵江渚上，惯看秋月春风。一壶浊酒喜相逢。\n"
          + "古今多少事，都付笑谈中。\n\n"
          + "【第一回 宴桃园豪杰三结义 斩黄巾英雄首立功】\n"
          + "话说天下大势，分久必合，合久必分。周末七国分争，并入于秦。\n"
          + "及秦灭之后，楚、汉分争，又并入于汉。汉朝自高祖斩白蛇而起义，一统天下，\n"
          + "后来光武中兴，传至献帝，遂分为三国。");

        add("four_shuihu", "水浒传 · 第一回开篇", "施耐庵", "元末明初", CAT_FOUR, false,
            "第一回起首。全书常见版本七十回 / 一百回 / 一百二十回，此处只收开篇。",
            "【第一回 张天师祈禳瘟疫 洪太尉误走妖魔】\n"
          + "话说大宋仁宗天子在位，嘉祐三年三月三日五更三点，天子驾坐紫宸殿，\n"
          + "受百官朝贺。但见：\n"
          + "祥云迷凤阁，瑞气罩龙楼。含烟御柳拂旌旗，带露宫花迎剑戟。\n"
          + "天香影里，玉簪珠履聚丹墀；仙乐声中，绣袄锦衣扶御驾。\n"
          + "珍珠帘卷，黄金殿上现金舆；凤尾扇开，白玉阶前停宝辇。\n"
          + "隐隐净鞭三下响，层层文武两班齐。");

        add("four_xiyou", "西游记 · 第一回开篇", "吴承恩", "明", CAT_FOUR, false,
            "第一回起首开篇诗与缘起。全书一百回，此处只收开篇。",
            "【第一回 灵根育孕源流出 心性修持大道生】\n"
          + "混沌未分天地乱，茫茫渺渺无人见。\n"
          + "自从盘古破鸿蒙，开辟从兹清浊辨。\n"
          + "覆载群生仰至仁，发明万物皆成善。\n"
          + "欲知造化会元功，须看西游释厄传。\n\n"
          + "盖闻天地之数，有十二万九千六百岁为一元。\n"
          + "将一元分为十二会，乃子、丑、寅、卯、辰、巳、午、未、申、酉、戌、亥之十二支也。\n"
          + "感盘古开辟，三皇治世，五帝定伦，世界之间，遂分为四大部洲：\n"
          + "曰东胜神洲，曰西牛贺洲，曰南赡部洲，曰北俱芦洲。");

        add("four_honglou", "红楼梦 · 第一回开篇", "曹雪芹", "清", CAT_FOUR, false,
            "第一回起首与题诗。通行本一百二十回，此处只收开篇，不内置全书。",
            "【第一回 甄士隐梦幻识通灵 贾雨村风尘怀闺秀】\n"
          + "此开卷第一回也。作者自云：因曾历过一番梦幻之后，故将真事隐去，\n"
          + "而借「通灵」之说，撰此《石头记》一书也，故曰「甄士隐」云云。\n"
          + "但书中所记何事何人？自又云：今风尘碌碌，一事无成，\n"
          + "忽念及当日所有之女子，一一细考较去，觉其行止见识，皆出于作者之上。\n\n"
          + "【题诗】\n满纸荒唐言，一把辛酸泪。\n都云作者痴，谁解其中味。");

        /* ---------------- 0.65 扩充：《孙子兵法》十三篇全文 ---------------- */
        for (int i = 0; i < Classics.SUNZI.length; i++) {
            String[] p = Classics.SUNZI[i];
            add("sunzi_" + (i + 1), "孙子兵法 · " + p[0], "孙武", "春秋", CAT_PROSE, true,
                "通行十三篇全文之第 " + (i + 1) + " 篇。十三篇合计约 "
                  + Classics.sunziChars() + " 字，逐篇可读、可搜、可导出。" + Classics.NOTE,
                p[1]);
        }
        /* ---------------- 0.65 扩充：另外六篇公版古文全文 ---------------- */
        for (int i = 0; i < Classics.EXTRA.length; i++) {
            String[] p = Classics.EXTRA[i];
            add("extra_" + (i + 1), p[0], p[1], p[2], CAT_PROSE, true,
                "公版古文原文全文。" + Classics.NOTE, p[3]);
        }
    }

    private static void add(String id, String title, String author, String era,
                            int cat, boolean full, String note, String text) {
        ALL.add(new Book(id, title, author, era, cat, full, note, text));
    }

    public static List<Book> all() { return new ArrayList<Book>(ALL); }
    public static int size() { return ALL.size(); }
    public static Book byId(String id) {
        for (Book b : ALL) if (b.id.equals(id)) return b;
        return null;
    }
    /** 按分类取；cat 传 -1 表示全部 */
    public static List<Book> byCat(int cat) {
        List<Book> r = new ArrayList<Book>();
        for (Book b : ALL) if (cat < 0 || b.cat == cat) r.add(b);
        return r;
    }
    /** 搜书名 / 作者 / 正文，大小写不敏感 */
    public static List<Book> search(String q) {
        List<Book> r = new ArrayList<Book>();
        if (q == null) return r;
        String s = q.trim().toLowerCase(Locale.US);
        if (s.length() == 0) return all();
        for (Book b : ALL) {
            if (b.title.toLowerCase(Locale.US).contains(s)
                    || b.author.toLowerCase(Locale.US).contains(s)
                    || b.era.toLowerCase(Locale.US).contains(s)
                    || b.text.toLowerCase(Locale.US).contains(s)) r.add(b);
        }
        return r;
    }
    public static int fourCount() { return byCat(CAT_FOUR).size(); }
    public static int fullCount() {
        int n = 0; for (Book b : ALL) if (b.full) n++;
        return n;
    }
    public static String note() { return PUBLIC_NOTE; }
    /** 给界面 / 验证用的目录摘要 */
    public static String catalog() {
        StringBuilder b = new StringBuilder();
        for (int c = 0; c < CATS.length; c++) {
            java.util.List<Book> bs = byCat(c);
            if (bs.isEmpty()) continue;
            b.append(CATS[c]).append("（").append(bs.size()).append(" 部）\n");
            for (Book x : bs) b.append("  · ").append(x.label())
                                   .append(" · ").append(x.chars()).append(" 字\n");
        }
        return b.toString().trim();
    }
}

