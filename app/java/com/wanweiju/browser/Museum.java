
package com.wanweiju.browser;

import java.util.ArrayList;
import java.util.List;

/**
 * 0.80：博物馆 —— 综合性线上博物馆第一辑（208 件展品图文总目录）。
 *
 * 书名依要求只叫《博物馆》，不拿原文标题「没有围墙的博物馆」当书名；
 * 原文第一行是原始文档标题，逐字保留不改（和四大名著 / 世界之最同一口径）。
 *
 * 逐行 String[] + 运行时拼接：绕开 Java 单字符串常量 65535 字节上限，
 * JVM 真跑校验 FULL 与用户文档逐字节相等（Test87）。
 *
 * 0.81 如实边界：原文 84 张图片外链的「编号 / 图注 / URL / 展厅 / 行号」全部内置，
 * 由 MuseumAssets + MuseumActivity 做专用图文展陈页，真实 <img> 尝试加载、
 * 失败降级为图注卡片；原图地址逐条实测 84/84 返回 403，二进制拿不到，
 * 故未内嵌图片文件、不拿替代图冒充、不假装离线能看图；授权依据原样保留、不逐条复核。
 */
public final class Museum {
    private Museum() {}

    /** 原文逐字（449 行），一行不改、一行不删 */
    public static final String[] RAW_LINES = {
        "# 没有围墙的博物馆",
        "",
        "**综合性线上博物馆 · 第一辑 · 208件展品图文总目录**",
        "",
        "**2026年11月28日**",
        "",
        "## 摘要",
        "",
        "这座线上博物馆第一辑登记展品208件，按五个展厅布陈：中国出土文物47件（国博、上博、陕历博、三星堆、曾侯乙、马王堆、法门寺、海昏侯及钱币玺印铜镜杂项）、中外馆藏中国古典艺术41件（台北故宫开放数据、数字敦煌、大都会开放集与维基共享资源）、西方艺术38件（从米洛的维纳斯到19世纪摄影）、世界诸文明藏品43件（日本、南亚、东南亚、非洲、美洲、伊斯兰、朝鲜半岛与拉美）、自然标本39件（GBIF动物、史密森尼化石矿物与NMNH植物标本）。全部图片取自CC0、公共领域或署名开放许可平台并逐件标注授权依据；全部介绍经多源比对后重写，出土时间、地点、尺寸、馆藏编号等硬事实保留原始出处。尾厅附开放图片渠道清单与展品著录规范，供后续批次扩充时沿用。",
        "## 1. 开馆致辞：一座没有围墙的综合性博物馆",
        "",
        "### 1.1 展陈格局与参观路线",
        "",
        "这是一座把馆藏目录直接搬到屏幕上的博物馆。全馆设五个常设展厅与一个策展尾厅，第一辑共登记展品条目208件，其中国内出土与传世文物47件、中外机构所藏中国古典艺术41件、西方艺术38件、世界诸文明藏品43件、自然标本39件。每件展品均按统一格式著录年代、出土或采集信息、现藏机构与图片授权类型，介绍文字依据博物馆、考古报告与开放数据平台等多方资料重新撰写，并逐条保留可回溯的参考链接。",
        "",
        "![中国自然博物馆馆藏化石标本陈列场景](https://agent.qianwen.com/service/efe442c2f16440bc/c927ef659aae76267111f957c82c8663)",
        "",
        "**表1：第一辑展陈分区统计**",
        "",
        "| 展区 | 条目数 | 代表展品 | 主要图片授权 |",
        "|------|--------|----------|--------------|",
        "| 第一展厅 中国出土文物 | 47件 | 后母戊鼎、曾侯乙编钟、素纱单衣 | 博物馆公开影像、维基共享资源CC0与CC BY-SA |",
        "| 第二展厅 中国古典艺术 | 41件 | 翠玉白菜、汝窑莲花式温碗、反弹琵琶壁画 | 台北故宫开放数据CC BY 4.0、数字敦煌公益授权、CC0 |",
        "| 第三展厅 西方艺术 | 38件 | 《夜巡》《日出·印象》、贝尼尼《大卫》 |  Rijksmuseum与大都会CC0、PD-Art |",
        "| 第四展厅 世界诸文明 | 43件 | 犍陀罗立佛、贝宁青铜、慕伊斯卡金筏 | CC0、PD、CC BY-SA、韩国开放政府许可 |",
        "| 第五展厅 自然标本 | 39件 | 史密森尼矿物、NMNH植物模式标本 | Smithsonian开放获取CC0、公共领域 |",
        "| 尾厅 策展方法与版权合规 | 2节 | 平台渠道清单、著录字段规范 | — |",
        "",
        "### 1.2 每一件藏品为什么可以放心看",
        "",
        "线上博物馆最容易踩的雷是图片侵权，本馆的选图纪律只有一条：能进馆的图，必须能说清楚授权依据。入选图片集中在三类。第一类是CC0或公共领域奉献，如史密森尼开放获取计划明确其标注Open Access的资产可商用、可修改、无需署名、无需联系馆方[si.edu](https://www.si.edu/openaccess/faq)；克利夫兰艺术博物馆、布鲁克林博物馆对馆藏诺克陶俑等作品做过CC0 1.0贡献。第二类是PD-Art，即基于维基共享资源的通行认定——对二维公共领域艺术品的忠实摄影复制品本身不再产生新版权[wikimedia.org](https://commons.wikimedia.org/wiki/Category:19th-century_photographs)，伦勃朗、莫奈等逝世超百年的画家作品均属此类。第三类是署名或限定用途的开放许可，如台北故宫博物院的开放数据采用政府资料开放授权条款与CC BY 4.0，无需申请、不限用途、不需付费，但要求显式声明来源[知乎](https://zhuanlan.zhihu.com/p/264569777?utm_medium=openapi_platform&utm_source=4f75f6bcc4f2)；数字敦煌开放素材库对个人注册者免费开放公益用途，商业用途需一事一议协商授权[gswbj.gov.cn](https://www.gswbj.gov.cn/a/2022/12/13/15888.html)。",
        "",
        "文字同样如此。全部展品介绍均为多源比对后的改写汇总，出土时间、地点、尺寸、馆藏编号等硬事实保留原始出处，叙述顺序、句式和措辞重新组织，不搬运任何机构或媒体的原文段落。顺带一提，2026年11月1日起施行的《国有文物资源数据管理办法》对国有文物资源数据实行分类管理，公益使用免费、商业开发协商授权[腾讯网](https://mp.weixin.qq.com/s?__biz=Mzg5ODExNDYyNw==&idx=2&mid=2247486034&sn=4dbddeb56f2e3c32a27c6cda922bb98a)——本馆定位即公益展示，选图与著录均在此框架内从严自律。",
        "",
        "## 2. 第一展厅 中国出土文物",
        "",
        "### 2.1 青铜与陶瓷、玉器与金银：十二件镇馆之器",
        "",
        "青铜重器是这个展厅的门面。以下十二件条目均出自中国国家博物馆、上海博物馆、陕西历史博物馆与故宫博物院的公开藏品资料，信息经过官网藏品页与专题页交叉核对。",
        "",
        "![国家博物馆馆藏战国嵌孔雀石几何勾连云纹钫](https://agent.qianwen.com/service/efe442c2f16440bc/48162f768550b92e11e14a667517a62e)",
        "",
        "**后母戊鼎**：商代晚期（约公元前14—前11世纪）青铜礼器，1939年3月出土于河南安阳武官村，现藏中国国家博物馆。通高133厘米、口长110厘米、重832.84公斤，是迄今所见中国古代最重的单体青铜礼器；腹内壁铸有“后母戊”三字铭文，学界多认为系商王为祭祀母亲妇妌所铸，器身饰饕餮纹、夔龙纹与云雷纹，列入首批禁止出国（境）展览文物目录[baike.com](https://www.baike.com/wiki/%E5%90%8E%E6%AF%8D%E6%88%8A%E9%BC%8E/19902119)。",
        "",
        "![中国国家博物馆馆藏商代后母戊鼎标准影像](https://agent.qianwen.com/service/efe442c2f16440bc/ebd08d6b48048e2be0ae08ca6c1c9d8a)",
        "",
        "**四羊青铜方尊**：商代青铜器，1938年出土于湖南宁乡黄材镇，现藏中国国家博物馆。现存商代青铜方尊中体型最大者，肩腹足三部巧妙铸出四只卷角立羊，以细密云雷纹铺地，颈部饰蕉叶纹与带状饕餮纹，圆雕与浮雕并用，证明商文化影响已抵长江以南[chnmuseum.cn](https://www.chnmuseum.cn/zp/zpml/kgfjp/202108/t20210806_250991.shtml)。",
        "",
        "**利簋**：西周早期青铜器，1976年3月出土于陕西临潼零口公社，现藏中国国家博物馆。通高28厘米、重7.95千克，上圆下方、双兽耳垂珥。内底32字铭文记述武王伐纣在甲子日清晨岁星当空而克商，是迄今唯一直接记述牧野之战的古文字材料，夏商周断代工程据此将武王克商锚定在公元前1046年；亦属首批禁止出国（境）展览文物[baike.com](https://www.baike.com/wikiid/6757961208690498463)。",
        "",
        "![西周利簋及其方座整体外观](https://agent.qianwen.com/service/efe442c2f16440bc/c9274c1ba99fafcab7b6acefe0defc89)",
        "",
        "故宫博物院数字文物库另藏有商代青铜邐簋，其内底铭文高清影像公开供学习研究，可见青铜器“以铭证史”的普遍价值。",
        "",
        "![故宫博物院藏商代青铜器邐簋内底铭文特写](https://agent.qianwen.com/service/efe442c2f16440bc/04062b9fceab7c2e9e859d72f283e12e)",
        "",
        "陶瓷类取三件对照。国博藏青瓷莲花尊为南北朝南朝作品，传河南上蔡出土，高49.5厘米，腹部四层凸雕莲瓣间夹菩提叶纹，颈侧贴塑交脚佛像与飞天，代表南朝青瓷最高水平[chnmuseum.cn](https://www.chnmuseum.cn/Portals/0/web/zt/100n/guobao.html)；1948年河北景县封氏墓群曾出土同类器四件。上海博物馆的汝窑青釉盘为北宋传世品，原为吴大澂、吴湖帆家族旧藏，1960年转让入馆，天青釉满釉支烧，底留五粒芝麻状支钉痕，胎色香灰；汝窑全球存世不足百件，上博一家即藏8件。上博另藏新石器时代良渚文化黑陶高柄盖罐，1986年出土于上海青浦福泉山遗址，胎质细腻、表面磨光漆黑，高柄镂孔，是长江下游史前制陶的代表作。",
        "",
        "![上海博物馆藏长沙窑胡人搏狮四足炉陶瓷文物](https://agent.qianwen.com/service/efe442c2f16440bc/55d2c118c230a7c9bbdff7174d547032)",
        "",
        "![上海博物馆藏南宋官窑双耳炉陶瓷文物](https://agent.qianwen.com/service/efe442c2f16440bc/fc938b048065149044231134da32377b)",
        "",
        "玉器类同样取三件。红山文化玉龙新石器时代作品，1971年出土于内蒙古翁牛特旗赛沁塔拉，现藏中国国家博物馆，墨绿色岫岩玉整料圆雕，躯体卷曲呈C形，颈背长鬃飞扬，被誉为“中华第一龙”，2013年列入第三批禁止出国（境）展览文物[百度百科](https://baike.baidu.com/item/%E6%96%B0%E7%9F%B3%E5%99%A8%E6%97%B6%E4%BB%A3%E7%BA%A2%E5%B1%B1%E6%96%87%E5%8C%96%E7%B1%BB%E9%BE%99%E7%BA%B9/23160408)。凤形佩属肖家屋脊文化（约公元前2600—前2300年），1955年出土于湖北天门罗家柏岭，团凤造型开凤纹之先河，称“中华第一凤”[fujian.gov.cn](http://wwj.wlt.fujian.gov.cn/xwzx/wbyw/202408/t20240829_6508459.htm)。玉熊为商代晚期圆雕，1976年出土于河南安阳殷墟妇好墓，通高仅3.4厘米，抱膝蹲坐，颈部有贯穿佩系孔，臀部圆孔内残留朱砂，妇好墓一例便出土玉器755件[百度百科](https://baike.baidu.com/item/%E7%8E%89%E7%86%8A/10501739)。",
        "",
        "![中国国家博物馆藏商代玉鸮出土文物](https://agent.qianwen.com/service/efe442c2f16440bc/30efc84d6817d2b20f38d364350b242c)",
        "",
        "金银器以唐代为核心。国博藏唐狮纹金花银盘1956年出土于西安八府庄东北，葵瓣形盘心錾一回头嘶吼的狮子，盘缘饰牡丹纹，是盛唐金花银器的典型样式[百度百科](https://baike.baidu.com/item/%E5%94%90%E7%8B%AE%E7%BA%B9%E9%87%91%E8%8A%B1%E9%93%B6%E7%9B%98/1682188)。陕西历史博物馆藏鸳鸯莲瓣纹金碗1970年10月与鎏金舞马衔杯纹银壶同出西安南郊何家村窖藏：金碗纯金捶揲而成，双层莲瓣内刻鸳鸯鹦鹉，内壁墨书“九两半”重量标记[shaanxi.gov.cn](https://wwj.shaanxi.gov.cn/wwsx/szjs/202204/t20220407_2216580.html)；银壶模仿契丹皮囊造型，壶腹两侧模压衔杯跪拜的舞马，再现唐玄宗千秋节舞马祝寿场景，为中国目前所见唯一舞马题材唐代金银器，首批禁止出国（境）展览文物[百度百科](https://baike.baidu.com/item/%E9%8E%8F%E9%87%91%E8%88%9E%E9%A9%AC%E8%A1%94%E6%9D%AF%E7%BA%B9%E9%93%B6%E5%A3%B6/2402359?fromid=6335260&fromtitle=%E5%94%90%E8%88%9E%E9%A9%AC%E8%A1%94%E6%9D%AF%E4%BB%BF%E7%9A%AE%E5%9B%8A%E5%BC%8F%E9%93%B6%E5%A3%B6)。",
        "",
        "![陕历博藏唐代鸳鸯莲瓣纹金碗](https://agent.qianwen.com/service/efe442c2f16440bc/5b35693597ffa6b3da2ef22d523f1664)",
        "",
        "![陕历博藏唐代鎏金双狮纹银碗](https://agent.qianwen.com/service/efe442c2f16440bc/b07b3643e617a675fd4be3704c6ebaa0)",
        "",
        "清代宫廷金银器可从中华珍宝馆开放影像中看到另一脉精致：金錾云龙纹嵌珠杯盘以整玉为盘、金錾为托，龙纹与东珠组合尽显皇家礼制。",
        "",
        "![中华珍宝馆清代金錾云龙纹嵌珠杯盘文物图](https://agent.qianwen.com/service/efe442c2f16440bc/a2205e247913d50ae8518a888ae4e87a)",
        "",
        "### 2.2 五大遗址特辑：三星堆、曾侯乙、马王堆、法门寺、海昏侯",
        "",
        "如果说上一节是按材质巡礼，这一节按考古现场重走一遍。15件条目全部来自近几十年中国最受关注的五处发现。",
        "",
        "![三星堆遗址代表性出土文物概览](https://agent.qianwen.com/service/efe442c2f16440bc/2e10f2f55b0afa6a45a6a7593df339ae)",
        "",
        "**三星堆遗址**（四川广汉）：1986年7月18日至8月14日发掘一号祭祀坑。**商金杖**以金条捶打成金皮后包卷木芯制成，出土时木芯已炭化，残长142厘米、重约463克，是商代体量最大的金器，一端錾刻对称人头像与鱼鸟叠压箭纹，学界多视为古蜀鱼凫王权与神权的象征。**商青铜神树**同坑出土，通高396厘米，底座构拟神山，三层九枝各立神鸟，树侧一龙逶迤而下，被认为是古蜀人沟通天地的建木或扶桑，为我国迄今所见形体最大的单件青铜文物。",
        "",
        "![三星堆博物馆馆藏金杖整体外观](https://agent.qianwen.com/service/efe442c2f16440bc/3ed7a7d6341937fda24aa2e4faeaff72)",
        "",
        "**曾侯乙墓**（湖北随州擂鼓墩）：1978年发掘。**曾侯乙编钟**全套65件，分三层八组悬于曲尺形钟架，钟架长748厘米、高265厘米、重约4.5吨，每件钟能敲出两个乐音，音域跨五个八度、十二半音齐备，代表先秦礼乐文明与青铜铸造的最高成就，2002年列入首批禁止出国（境）展览文物，2024年入选联合国教科文组织《世界记忆名录》[peoplehibl.com](https://www.peoplehibl.com/html/2026/zixun_1010/3303.html)。**彩绘乐舞图鸳鸯形漆盒**长20.1厘米，鸳鸯腹部两侧分绘撞钟击磬与击鼓舞蹈图，被视为编钟的“使用说明书”[百度百科](https://baike.baidu.com/item/%E5%BD%A9%E7%BB%98%E4%B9%90%E8%88%9E%E5%9B%BE%E9%B8%B3%E9%B8%AF%E5%BD%A2%E6%BC%86%E7%9B%92/0)。**彩绘二十八星宿图衣箱**高40.5厘米，箱盖朱漆书写全套二十八宿名，配绘青龙白龙，是二十八宿与四象相配的最早记录[china.com.cn](http://cul.china.com.cn/2026-05/19/content_43430499.htm)。",
        "",
        "![曾侯乙墓西室展出的大型青铜编钟阵列](https://agent.qianwen.com/service/efe442c2f16440bc/366b8d64574fd157ceca97817f7821da)",
        "",
        "![曾侯乙墓出土的珍贵彩绘漆木器细节](https://agent.qianwen.com/service/efe442c2f16440bc/68047c8aa8fb172076d47454ce95582e)",
        "",
        "**马王堆汉墓**（湖南长沙）：1972至1974年发掘一号、三号墓，墓主为轪侯夫人辛追家族。**素纱单衣**（直裾）衣长128厘米、通袖长190厘米，重量仅49克，透空率约75%，是迄今所见最早、最薄、最轻的丝织衣物[gmw.cn](https://reader.gmw.cn/2026-07/27/content_38909553.htm)。**T形帛画**通长205厘米，三块细绢拼成，天上金乌蟾蜍、人间墓主升天、地下巨人托地，是中国绘画史的里程碑[百度百科](https://baike.baidu.com/item/%E8%A5%BF%E6%B1%89%E9%95%BF%E6%B2%99%E9%A9%AC%E7%8E%8B%E5%A0%86%E5%B8%9B%E7%94%BB%E9%BE%99%E7%BA%B9/23160514)。两墓出土简帛1430余件、50多篇、13万多字，《五十二病方》所载部分疗法比西方医学史记载早一千余年，《导引图》为现存最早彩绘导引操练图，三号墓《长沙国南部地形图》《驻军图》改写了中国古代地图学史[百度百科](https://baike.baidu.com/item/%E9%95%BF%E6%B2%99%E9%A9%AC%E7%8E%8B%E5%A0%86%E6%B1%89%E5%A2%93%E9%99%88%E5%88%97/68245080)。",
        "",
        "![马王堆汉墓出土的丝织品漆器与简牍文物概览](https://agent.qianwen.com/service/efe442c2f16440bc/ee67563678732c407f3fcb4aec986ab8)",
        "",
        "![湖南博物院展出的西汉马王堆T形帛画全貌](https://agent.qianwen.com/service/efe442c2f16440bc/05d2f90bc341c84d0fb86f06cf0f594f)",
        "",
        "**法门寺塔地宫**（陕西宝鸡扶风）：1987年4月3日开启。**鎏金迎真身银金花双轮十二环锡杖**长196厘米、重2390克，用银58两、金2两，唐懿宗咸通十四年敕令文思院打造，四股双轮象征四谛、十二环象征十二因缘，为世界现存年代最早、体量最大、等级最高的佛教锡杖[百度百科](https://baike.baidu.com/item/%E5%94%90%E9%8E%8F%E9%87%91%E8%BF%8E%E7%9C%9F%E8%BA%AB%E9%93%B6%E9%87%91%E8%8A%B1%E5%9B%9B%E8%82%A1%E5%8D%81%E4%BA%8C%E7%8E%AF%E9%94%A1%E6%9D%96/22578933)。**秘色瓷碗**与地宫《衣物账》碑记载的“瓷秘色”对上号，为失传千年的唐代皇家秘色瓷提供了第一件可对照实物。**八瓣团花描金蓝琉璃盘**属9世纪阿拉伯阿拔斯王朝产品，无模吹制、刻纹描金，经丝绸之路入唐供于佛塔[中国日报网](http://ex.chinadaily.com.cn/exchange/partners/45/rss/channel/www/columns/z09u33/stories/WS5afd45bda3103f6866ee90a7.html)。**素面淡黄色琉璃茶碗与茶托**账碑著录为“琉璃茶碗托子一副”，科技检测属西方钠钙玻璃系统，是唐代人用域外玻璃烹茶的直接证据[ncha.gov.cn](http://www.ncha.gov.cn/art/2025/3/5/art_722_194497.html)。",
        "",
        "![法门寺地宫一九八七年出土银花双轮十二环锡杖](https://agent.qianwen.com/service/efe442c2f16440bc/57cb0030820b9c08bf92ead4f6b500dc)",
        "",
        "![法门寺地宫出土秘色瓷精美特写](https://agent.qianwen.com/service/efe442c2f16440bc/69029098b1f668bf692bea2fcb438d6f)",
        "",
        "**海昏侯墓**（江西南昌新建）：2011年发现、2015年开启主棺，墓主为西汉废帝、海昏侯刘贺。**孔子徒人图漆衣镜**镜背以红漆为底绘孔子及五弟子像与传记，是迄今所见最早的孔子画像，镜匣另绘西王母、青龙等神仙图案并《衣镜赋》铭文[hhhmuseum.cn](http://hhhmuseum.cn/html/detail.html?articleID=28f082e3-fd29-4bfa-9ac8-45d7796761ec&id=da6bc95d-6786-4c47-bbf2-bd03ff573b7d&parentID=58fae6a0-76cd-48e7-a76c-689f81df93f3)。**刘贺玉印**和田白玉高浮雕螭纽，印面阴刻篆书“刘贺”，直接锁定墓主身份[hhh.gov.cn](http://hhh.gov.cn/article/6499.html)。主椁室出土竹简5200余枚，含失传1800多年的《齐论语》传本[百度百科](https://baike.baidu.com/item/%E6%B5%B7%E6%98%8F%E4%BE%AF%E5%88%98%E8%B4%BA%E5%A2%93%E6%96%87%E7%89%A9%E7%B2%BE%E5%93%81/63086234)。",
        "",
        "![海昏侯墓出土文物整体陈列场景](https://agent.qianwen.com/service/efe442c2f16440bc/9d3b0606a64496dcac34fcafeb5b6463)",
        "",
        "![海昏侯墓出土汉代奏章简牍细节](https://agent.qianwen.com/service/efe442c2f16440bc/886a07772d68292df02551ed1a6f7da5)",
        "",
        "### 2.3 钱币、玺印、铜镜与服饰法器",
        "",
        "这一批20件条目覆盖面更广：钱、印、镜、冠、带、法器与少数民族金银饰，来源包括中国国家博物馆、上海博物馆、故宫博物院及维基共享资源的开放影像。",
        "",
        "![中国国家博物馆展出唐代乾封泉宝与开元通宝](https://agent.qianwen.com/service/efe442c2f16440bc/7f287af05d8b7a3cb7ce67b293068a1e)",
        "",
        "**钱币类四件**：西汉上林三官五铢，元狩五年（公元前118年）起由中央统一铸造，现藏上海博物馆中国历代货币馆[shanghaimuseum.net](https://www.shanghaimuseum.net/mu/frontend/pg/article/id/CI00000775)；东汉建武十七年五铢叠铸铜制范盒，纵13.4厘米、横8.3厘米、高1.4厘米，一件范盒可同时叠铸多枚钱币，是汉代批量化铸币工艺的实证[百度百科](https://baike.baidu.com/item/%E5%BB%BA%E6%AD%A6%E5%8D%81%E4%B8%83%E5%B9%B4%E4%BA%94%E9%93%A2%E5%8F%A0%E9%93%B8%E9%93%9C%E5%88%B6%E8%8C%83%E7%9B%92/55895416)；唐开元通宝，武德四年（621年）始铸，径4.3厘米，钱文传为欧阳询所书[百度百科](https://baike.baidu.com/item/%E8%A5%BF%E6%B1%89%C2%B7%E4%B8%89%E5%AE%98%E2%80%9C%E4%BA%94%E9%93%A2%E2%80%9D%E9%9D%92%E9%93%9C%E9%92%B1/66763263)；唐开元通宝背“蓝”字会昌五年（845年）铸，背铸州名，是研究会昌毁佛后钱政的标本[shanghaimuseum.net](https://www.shanghaimuseum.net/mu/frontend/pg/m/article/id/CI00000457)。国博另展出含乾封泉宝在内的一组唐钱，可与开元通宝对照看初唐至盛唐币制演变。",
        "",
        "![中国国家博物馆藏元代至正通宝古代钱币特写](https://agent.qianwen.com/service/efe442c2f16440bc/a58789ace2a7e094fe7f6e651520c9f5)",
        "",
        "**玺印类四件**：晋归义氐王金印，西晋册封内附氐族首领的颁印，现藏上海博物馆[cca1981.org.cn](https://www.cca1981.org.cn/xwtj/202407/t20240711_1324525.html)；战国“陈之新都”铜玺，战国都邑官印[百度百科](https://baike.baidu.com/item/%E6%88%98%E5%9B%BD%E2%80%9C%E9%99%88%E4%B9%8B%E6%96%B0%E9%83%BD%E2%80%9D%E9%93%9C%E7%8E%BA/55886182)；匈奴相邦玉玺，记录汉匈关系的玺印实物，现藏上海博物馆；元八思巴文银印，元代官印使用八思巴文的实例。方寸印面背后是边疆治理史，这四件是上博玺印收藏的代表。",
        "",
        "![上海博物馆藏西晋归义氐王金印](https://agent.qianwen.com/service/efe442c2f16440bc/8eeedd812582fa152745d80842c56b13)",
        "",
        "![上海博物馆藏西汉河间王玺封泥](https://agent.qianwen.com/service/efe442c2f16440bc/ac6a29b20831264674ee0ae9ca8b38b5)",
        "",
        "![上海博物馆藏宋代上清天枢院铜印](https://agent.qianwen.com/service/efe442c2f16440bc/2e03a6b6bbd6522413bdf825b73f8055)",
        "",
        "**铜镜类四件**：殷墟妇好墓商代铜镜，1976年出土，现藏中国国家博物馆，维基共享资源存有其CC0高清照片，可自由复用[谷歌](https://www.google.com/goto?url=CAESfwHEIkXXaXk8IOSgQ_dcYmKhngPWyvTBQRFHNfIuwzpwQ9Z_2y3Zn2McAH7XmNKv6dYpv3gUH6YLPuGi8efdRmxlJvP5BIKjOb8ha2tMFdihxICiFZps3gbPGgTsfbKzlqtvEhKHil9OAUjwjeunoCzslvAHP1ajxq8ElFI8ZAk&gsessionid=nXrfBrVU2Vu0GsRJodtm_4Z0tuDqf3NvA5DDrR2_Uw2hI2MHs0PjuQ)；齐家文化星纹铜镜，新石器时代晚期甘肃出土，是中国最早的铜镜类型之一；唐鹦鹉衔枝绶带纹铜镜，2012年上海青浦青龙镇遗址出土，现藏上海博物馆[shanghaimuseum.net](https://www.shanghaimuseum.net/mu/frontend/pg/article/id/CI00004854)；明戏曲人物铜镜，1992年上海黄浦区斜桥肇嘉浜路明墓出土，镜背满绘戏文故事[百度百科](https://baike.baidu.com/item/%E6%98%8E%E6%88%8F%E6%9B%B2%E4%BA%BA%E7%89%A9%E9%93%9C%E9%95%9C/60903124)。",
        "",
        "![上海博物馆藏唐代海兽葡萄纹铜镜](https://agent.qianwen.com/service/efe442c2f16440bc/33741986954f1e6bcbc46f59d02abebb)",
        "",
        "![上海博物馆藏西汉昭明蟠螭纹铜镜](https://agent.qianwen.com/service/efe442c2f16440bc/73f8ae8f6a241304246f1c95ded69ac4)",
        "",
        "**服饰配饰类**：明孝端皇后九龙九凤冠，1957年出土于北京昌平明定陵，金丝编冠、点翠为底、宝石珍珠满缀，现藏中国国家博物馆[chnmuseum.cn](https://www.chnmuseum.cn/zl/ztcl/202610/t20261030_283260.shtml)；清嘉庆朝吉服带，缎面金线缀玉饰，清宫旧藏，故宫博物院数字文物库有高清影像[百度百科](https://baike.baidu.com/item/%E6%B8%85%E5%98%89%E5%BA%86%E5%90%89%E6%9C%8D%E5%B8%A6/22676695)；辽代鎏金鹿纹银鸡冠壶，内蒙古辽墓出土，模仿游牧民族皮囊容器造型，现藏中国国家博物馆[百度百科](https://baike.baidu.com/item/%E5%9B%BD%E5%AE%B6%E5%8D%9A%E7%89%A9%E9%A6%86)。",
        "",
        "![故宫藏清代银镀金镶珊瑚领约细节展示](https://agent.qianwen.com/service/efe442c2f16440bc/f05201739ca4c0408407e5e8e974a76f)",
        "",
        "![清代蒙古族妇女头饰展现少数民族服饰配饰之美](https://agent.qianwen.com/service/efe442c2f16440bc/3b9712feb9714707f747002e3dcc0d21)",
        "",
        "**宗教法器类三件**：乾隆款嘎巴拉碗，银鎏金嵌宝石，藏传佛教密宗法器，清宫旧藏[hkpm.org.hk](https://www.hkpm.org.hk/sc/exhibition/qing-court-in-four-seasons-life-and-culture-of-the-imperial-household)；铁镀金佛首三棱形独股降魔杵，清代宫廷造办工艺[dpm.org.cn](https://digicol.dpm.org.cn/cultural/detail?id=4b05707c82384b5caab15615e9db423e)；明永乐款铜法铃与铜杵组合，永乐朝廷赏赐藏区的标准器[腾讯网](https://mp.weixin.qq.com/s?__biz=Mzg2MDQ2MzE2Nw==&idx=1&mid=2247486114&sn=443cb76204ef405f302b7eb8a9c84546)。三件均可在故宫数字文物库在线检索高清影像，个人学习研究免费浏览。",
        "",
        "![故宫博物院清代藏传佛教五叶冠实物图](https://agent.qianwen.com/service/efe442c2f16440bc/2f5791814d0e75045b2044f3d00d2b69)",
        "",
        "**少数民族金银饰**：清代内蒙古巴尔虎部落妇女头饰银鎏金錾花，嵌红珊瑚与绿松石，形制于清中期定型；国博与贵州民族博物馆所藏苗族银饰项圈、银角以拉丝、编结工艺见长，与北方草原头饰形成两个审美系统。",
        "",
        "![国博收藏的苗族传统银饰项圈](https://agent.qianwen.com/service/efe442c2f16440bc/178d72240d66b186e6ea481d1f82d64f)",
        "## 3. 第二展厅 中国古典艺术的馆藏与海外流播",
        "",
        "### 3.1 台北故宫开放数据：翠玉、名瓷与法书名画",
        "",
        "台北故宫博物院开放数据专区共收录10万余笔文物图像，授权采用政府资料开放授权条款1.0版与CC BY 4.0：无需申请、不限用途、不需付费，下载后可自由使用，唯须显式声明来源[知乎](https://zhuanlan.zhihu.com/p/264569777?utm_medium=openapi_platform&utm_source=4f75f6bcc4f2)。本厅即依该专区可公开下载的名作整理出11件条目，含翠玉白菜、肉形石、毛公鼎、《快雪时晴帖》《自叙帖》《溪山行旅图》《早春图》《万壑松风图》、汝窑青瓷莲花式温碗、成化斗彩鸡缸杯与雍正珐琅彩孔雀纹碗[xinmin.cn](https://wap.xinmin.cn/content/31158420.html)。",
        "",
        "![台北故宫开放数据中的翠玉白菜图像](https://agent.qianwen.com/service/efe442c2f16440bc/33a4fd386d9119dcc60e969166e571ba)",
        "",
        "**翠玉白菜**：清代玉雕，以翡翠白绿双色巧雕菜叶与菜虫，虫为螽斯与蝗虫，寓多子之兆。这件台北故宫人气第一的小件玉器，其开放数据图像可在专区直接下载用于线上展陈[xinmin.cn](https://wap.xinmin.cn/content/31158420.html)。",
        "",
        "![雕有昆虫的台北故宫翠玉白菜特写](https://agent.qianwen.com/service/efe442c2f16440bc/ae64403da65ebe7239a8ee13d1d45cd6)",
        "",
        "**汝窑青瓷莲花式温碗**：北宋汝窑传世名品，莲瓣形敞口、高圈足，天青釉色如玉。其馆藏详情与高清影像经台北故宫Open Data平台发布，属可公开使用条目[百度百科](https://baike.baidu.com/item/%E8%8E%B2%E8%8A%B1%E5%8F%A3%E7%A2%97/15718231)。",
        "",
        "![北宋汝窑青瓷莲花式温碗侧俯底多视角全览](https://agent.qianwen.com/service/efe442c2f16440bc/839a206374eac9124a768618cb561cc8)",
        "",
        "**《快雪时晴帖》**：传东晋王羲之书迹，唐摹本，乾隆题“天下无双，古今鲜对”，与《中秋帖》《伯远帖》同列清内府“三希”。馆藏编号故書000141N000000000，图像以CC BY 4.0开放[腾讯网](https://mp.weixin.qq.com/s?__biz=Mzg3NzgwNjA5Ng==&idx=1&mid=2247490356&sn=ce3a4fae01279d13902b03e2d1c6effc)。",
        "",
        "![台北故宫馆藏王羲之快雪时晴帖书法全卷](https://agent.qianwen.com/service/efe442c2f16440bc/e0707448e3844eaa4a80d8b17765ab0a)",
        "",
        "**《溪山行旅图》**：北宋范宽巨嶂山水，主峰占画面三分之二，商用绢本，是中国山水画史绕不过的坐标。**《早春图》**郭熙、**《万壑松风图》**李唐与**《自叙帖》**怀素同属开放数据清单中的书画重器。**毛公鼎**为西周晚期青铜器，内壁近500字铭文是所见最长青铜铭文，肉形石则与翠玉白菜并称清代象生巧雕双璧。",
        "",
        "陶瓷两件补充馆藏趣味：成化斗彩鸡缸杯以子母鸡群与牡丹湖石构成大明色彩，明斗彩瓷器的头牌；雍正珐琅彩孔雀纹碗则把西洋颜料与中国工笔装进一只茶钟。",
        "",
        "![台北故宫博物院成化斗彩鸡缸杯瓷器](https://agent.qianwen.com/service/efe442c2f16440bc/0774fcbdac8e6fe65054c97c11478c15)",
        "",
        "![台北故宫博物院雍正珐琅彩孔雀纹碗](https://agent.qianwen.com/service/efe442c2f16440bc/01f43b12532fade4407e7d056a4eb518)",
        "",
        "### 3.2 数字敦煌：壁画高清影像与藏经洞文献",
        "",
        "数字敦煌开放素材库由敦煌研究院建设，汇集莫高窟、榆林窟、麦积山石窟等6处遗址的壁画、塑像、藏经洞文献与数字创意作品9000余件，个人实名注册后可免费下载用于公益用途，平台还开放元素、像素、颜色三种检索方式[gswbj.gov.cn](https://www.gswbj.gov.cn/a/2022/12/13/15888.html)。以下10件条目取自素材库公开展示的高清内容。",
        "",
        "**观无量寿经变壁画**：盛唐经变画代表，整铺画面以阿弥陀经世界为轴，楼阁水面乐舞一气呵成，素材库提供数字化影像。",
        "",
        "![数字敦煌莫高窟观无量寿经变壁画数字化影像](https://agent.qianwen.com/service/efe442c2f16440bc/dd1f9cd52bdf9c6adab0e8891ad7c311)",
        "",
        "**反弹琵琶（第112窟）**：中唐壁画中最著名的舞乐形象，反弹琵琶的伎乐天与炫技的踢踏舞姿已成为敦煌的文化符号[e-dunhuang.com](https://e-dunhuang.com/2020/index.html?from=timeline)。",
        "",
        "![数字敦煌第112窟反弹琵琶壁画公益资源展示](https://agent.qianwen.com/service/efe442c2f16440bc/b6f223cb826391a3aa08fcd901d8d597)",
        "",
        "**张骞出使西域图（第323窟）**：初唐壁画，画史罕见的张骞凿空题材，匈奴乞台献像、汉武帝礼部等场景并存，是丝路叙事的重要图像证据[e-dunhuang.com](https://e-dunhuang.com/2020/index.html?from=timeline)。",
        "",
        "![数字敦煌第323窟张骞出使西域图壁画局部](https://agent.qianwen.com/service/efe442c2f16440bc/9771fc23ab83486f022b85e3868c58c9)",
        "",
        "**九色鹿（第257窟）**：北魏本生故事连环画式构图，从右向左的横卷布局与犍陀罗叙事传统呼应。**美人菩萨（第57窟）**以初唐线描见长，**五台山图（第61窟）**是面积达45平方米的世界最早山水地图式全景图，**胡旋舞（第220窟）**记录粟特旋舞于唐代的流行，**千手千眼观音（第3窟）**为元代白描精品。以上均收录于素材库的壁画分类清单[e-dunhuang.com](https://e-dunhuang.com/2020/index.html?from=timeline)。",
        "",
        "![数字敦煌开放素材库共创作品列表展示](https://agent.qianwen.com/service/efe442c2f16440bc/780cdd347ab1f282deb40b8ff79638e1)",
        "",
        "藏经洞文献三件：**《金刚经》**唐咸通九年（868年）刻本为世界上最早有明确纪年的雕版印刷书籍之一；**《放妻书》**即唐代离婚协议文书，语气平和、愿彼此安好；**《太公家教》**为唐五代蒙学读物，均见于数字敦煌素材库展示条目[e-dunhuang.com](https://e-dunhuang.com/2020/index.html?from=timeline)。",
        "",
        "### 3.3 海外收藏：大都会开放集与维基共享资源中的中国艺术",
        "",
        "大都会艺术博物馆开放获取计划提供49万余件公共领域藏品的高清图像与元数据API，均按CC0发布，可商用、可修改、无需署名[metmuseum.org](https://www.metmuseum.org/hubs/open-access)。以下20件条目分三组：经API逐一验证为大都会开放获取的中国艺术品5件，维基共享资源确认授权的流散与传世作品10件，公共领域书画5件。",
        "",
        "瓷器与工艺5件：清康熙青花山水纹瓶、明正德青花莲瓣纹碗、清康熙五彩鹤马纹盖罐三件均为大都会开放集确认的公共领域瓷器；唐代金质花形服饰饰片（新疆出土，直径3.2厘米）与明代织金锦残片五件则是丝路与宫廷织造的小证据[metmuseum.org](https://www.metmuseum.org/hubs/open-access)。",
        "",
        "![大都会博物馆藏元青花人物纹大盘细节](https://agent.qianwen.com/service/efe442c2f16440bc/f53f6c01256c9685d1e8dd29befcbdd2)",
        "",
        "青铜与佛教造像5件：西汉青铜三足盘（广西博物馆藏）、汉代青铜盖罐（洛阳博物馆藏）、北魏石造像题记五通（开封博物馆藏）三组为维基共享资源CC0 1.0文件；战国曾侯乙墓尊盘的维基共享影像采用CC BY-SA 4.0；唐代天龙山石窟坐佛流失海外后再归视野，石灰岩贴金菩萨像（宾夕法尼亚大学博物馆藏）、辽代鎏金铜佛坐像、宋代与明代木雕观音像共同拼出中国佛教雕刻的千年序列。",
        "",
        "![展示隋唐干漆夹纻工艺的中国佛教造像](https://agent.qianwen.com/service/efe442c2f16440bc/4c23393ea226536f5436efa198b7e847)",
        "",
        "![西周晚期青铜礼器盂造型展示](https://agent.qianwen.com/service/efe442c2f16440bc/370d2e26decc2ec3c5f4dd6bb35a1d22)",
        "",
        "![西周作宝彝簋青铜礼器细节](https://agent.qianwen.com/service/efe442c2f16440bc/0aa43f1ffaf56e98e4ea8067cc10e69e)",
        "",
        "文人书画5件：明代陈洪绶《秋林曳杖图》以屈铁之线写高士，清代黄鞠《松声云影》立轴承扬州画派余韵，明代张宏青绿山水、南宋夏圭《山市晴岚》、明代仇英《独乐园图》均已有高清影像入藏维基共享资源公共领域分类，网络可合法获取。",
        "",
        "![陈洪绶秋林曳杖图呈现明代文人画清冷风格](https://agent.qianwen.com/service/efe442c2f16440bc/e59f9bef348e4c6af7e1ca3673323563)",
        "",
        "![黄鞠松声云影立轴展示清代文人山水韵味](https://agent.qianwen.com/service/efe442c2f16440bc/73a728bd1043cf37142f1bd41d6b8f04)",
        "",
        "![明代张宏青绿山水局部展现古代书画韵味](https://agent.qianwen.com/service/efe442c2f16440bc/9563ab235f1d6afb9431dda41073a688)",
        "",
        "![南宋夏圭山市晴岚呈现古代书画意境](https://agent.qianwen.com/service/efe442c2f16440bc/7bdad8711d09576eecdbbb0040801e48)",
        "",
        "![明代仇英独乐园描绘古代书画场景](https://agent.qianwen.com/service/efe442c2f16440bc/586991b9b96cdb7ee808307078cd2f8c)",
        "## 4. 第三展厅 西方艺术",
        "",
        "### 4.1 希腊、罗马、埃及与两幅现代名作",
        "",
        "本厅的选件标准与前两章一致：图像必须来自公共领域或CC授权平台。卢浮宫在线馆藏超48万件，大英博物馆在线馆藏超500万件并通过API与维基共享资源提供公共领域或CC-BY-SA图像[wikimedia.org](https://commons.wikimedia.org/wiki/File:Rosetta_Stone_BW.jpeg)，以下7件是其中最具公众认知度的入口。",
        "",
        "**米洛的维纳斯**：约公元前130—前100年希腊化时期大理石雕像，帕里安大理石制成，1820年发现于爱琴海米洛斯岛，现藏巴黎卢浮宫（馆藏编号Ma 399），维基共享资源存有多个CC0与公共领域版本[wikimedia.org](https://commons.wikimedia.org/wiki/File:V%C3%A9nus_de_Milo_-_Mus%C3%A9e_du_Louvre_AGER_LL_299,_Ma_399.jpg)。**斗拳的拳击手**：约公元前3世纪—前1世纪希腊青铜雕塑，出土于罗马卡拉卡拉浴场遗址，现藏罗马国立博物馆，公共领域影像大量收录于维基共享资源。",
        "",
        "**罗塞塔石碑**：约公元前196年托勒密五世诏书石碑，花岗闪长岩质，出土于埃及拉希德，现藏大英博物馆（编号EA 24），碑文以象形文字、世俗体与希腊文三种文字对照，是破译象形文字的钥匙，大英博物馆对其提供开放授权影像[wikimedia.org](https://commons.wikimedia.org/wiki/File:Rosetta_Stone_BW.jpeg)。**埃及古王国人物雕像**：约公元前2686—前2181年作品，现藏大都会艺术博物馆，属该馆CC0开放访问藏品，可通过其API直接获取高清图[metmuseum.org](https://www.metmuseum.org/hubs/open-access)。",
        "",
        "![卢浮宫馆藏古罗马皇帝马克森提乌斯头像雕塑](https://agent.qianwen.com/service/efe442c2f16440bc/525cdc4d1a2004a19192afee3be5633b)",
        "",
        "现代名作两件。**《舞蹈II》**：亨利·马蒂斯1910年布面油画，260×391厘米，1910年秋季沙龙展出后入藏圣彼得堡艾尔米塔什博物馆（编号ГЭ-9673），其忠实摄影复制品按PD-Art原则属公共领域。**艾尔米塔什藏《蒙娜丽莎》复制品**：16世纪匿名摹本，布面油画71×53厘米（编号ГЭ-7746），2011年曾被俄国收藏家购回送还博物馆，是研究蒙娜丽莎早期传播的重要样本。",
        "",
        "**土耳其铜合金头盔**：约1550—1600年奥斯曼时期作品，tombak铜合金加金、皮革与纺织品，现藏大都会艺术博物馆（编号36.25.125），CC0开放[metmuseum.org](https://www.metmuseum.org/hubs/open-access)。",
        "",
        "### 4.2 巴洛克雕塑与新古典主义绘图",
        "",
        "**贝尼尼《大卫》**：1623—1624年大理石像，高170厘米，藏罗马博尔盖塞美术馆，捕捉投石前一刻的扭转动势，维基共享资源该像影像标注CC0 1.0[wikimedia.org](https://commons.wikimedia.org/wiki/File:David_by_Bernini,_1623-1624,_Villa_Borghese,_Rome.jpg)。**卡诺瓦《丘比特唤醒普赛克》**：新古典主义大理石名作，石膏模型与大都会博物馆藏版本展示了雕塑从草稿到成品的过程，相关影像经开放渠道流通。",
        "",
        "![大都会艺术博物馆内卡诺瓦雕塑拥抱实景展示](https://agent.qianwen.com/service/efe442c2f16440bc/537fec22eb550513eeb221cd3a732891)",
        "",
        "**布瓦尔《牛顿纪念堂立面设计》**：约1784年纸本墨水绘图，空想建筑的代表——一个悬浮在黑暗中的巨大球体，内嵌星空，现经法国国家图书馆Gallica数字馆藏公开，PD-Art[wikimedia.org](https://commons.wikimedia.org/wiki/File:Boull%C3%A9e_-_C%C3%A9notaphe_%C3%A0_Newton_-_%C3%A9l%C3%A9vation.jpg)。**Hawkhurst《伊特鲁里亚或庞贝风格房间设计（立面）》**：1833年钢笔水彩加金墨图纸，约24.1×31.4厘米，大都会开放获取藏品，CC0 1.0。",
        "",
        "![19世纪欧洲古典建筑天花角部装饰素描公共领域作品](https://agent.qianwen.com/service/efe442c2f16440bc/31d933149f8c8c4ad248164704c47a84)",
        "",
        "### 4.3 荷兰黄金时代、法国印象派与版画蚀刻",
        "",
        "荷兰黄金时代三件均出自阿姆斯特丹国立博物馆与公共领域影像：维米尔**《挤奶女工》**（约1658—1660年，布面油画45.5×41厘米，藏品号SK-A-2344）源自Rijksmuseum开放数据[wikimedia.org](https://commons.wikimedia.org/wiki/File:Johannes_Vermeer_-_Het_melkmeisje_-_Google_Art_Project.jpg)；伦勃朗**《夜巡》**（1642年，363×437厘米，藏品号SK-C-5）的网络高清全幅扫描同样来自该馆开放集，最高分辨率超14000像素[wikimedia.org](https://commons.wikimedia.org/wiki/File:The_Nightwatch_by_Rembrandt_-_Rijksmuseum.jpg)；哈尔斯**《疯女玛莉》**（约1640—1646年，78.5×66.2厘米，柏林国立画廊藏）为CC0 1.0。",
        "",
        "![荷兰黄金时代维米尔画作一杯酒](https://agent.qianwen.com/service/efe442c2f16440bc/c817e4be963828745a5a26bfa81db0ae)",
        "",
        "![维米尔戴珍珠项链的年轻女子肖像](https://agent.qianwen.com/service/efe442c2f16440bc/00e3e45db5537974369d086b4d6eb542)",
        "",
        "![荷兰画家维米尔写信的女孩油画](https://agent.qianwen.com/service/efe442c2f16440bc/794e1aac45ee0d1b7b53d226dc58522a)",
        "",
        "法国印象派两件：**莫奈《日出·印象》**（1872年，48×63厘米，马蒙丹莫奈美术馆藏）——“印象派”之名即源于此作[wikimedia.org](https://commons.wikimedia.org/wiki/File:Monet_-_Impression,_Sunrise.jpg)；**雷诺阿《船宴》**（1880—1881年，130×181.1厘米，华盛顿菲利普斯收藏馆藏），源自Google Arts & Culture开放数据，最高分辨率9025×6684[wikimedia.org](https://commons.wikimedia.org/wiki/File:Pierre-Auguste_Renoir_-_Luncheon_of_the_Boating_Party_-_Google_Art_Project.jpg)。",
        "",
        "伦勃朗蚀刻自画像四件单列：约1633年青年自画像蚀刻（原藏加德纳博物馆影像系）[wikimedia.org](https://commons.wikimedia.org/wiki/File:Rembrandt_-_Self_portrait_etching_-_ISGM.jpg)、1630年《戴帽笑着的自画像》（大英博物馆藏，编号1848,0911.18）、1636年《与萨斯基亚的自画像》、1639年《倚石台自画像》（斯泰德尔博物馆与阿姆斯特丹国立博物馆均藏），蚀刻版画因存世印数多，是公共领域艺术品影像中最易合法获取的门类。",
        "",
        "### 4.4 十九世纪摄影与装饰艺术",
        "",
        "摄影史五件原件级作品：**尼埃普斯《Le Gras窗景》**（1826或1827年，沥青锡板，20×25厘米，藏德克萨斯大学兰索姆中心），世界现存最早的成功永久照片；**达盖尔《圣殿大道》**（1838年银版摄影，巴黎法国国家工艺博物馆藏），银版上因曝光过长而“消失”的街道，只留下一个擦鞋人和他的顾客；**达盖尔自拍像**（1839年）；**塔尔博特《打开的门》**（约1843年卡罗特摄影，大英博物馆等藏）；**卡梅伦《朱莉娅·杰克逊》**（1864年蛋清银盐照片，240×191毫米，墨尔本维多利亚国家美术馆藏）。",
        "",
        "![十九世纪室内装饰艺术老照片](https://agent.qianwen.com/service/efe442c2f16440bc/1dcbe0bd7a1319521c6de5dc5e99e657)",
        "",
        "![十九世纪俄国女大公着色肖像摄影](https://agent.qianwen.com/service/efe442c2f16440bc/2fe09c6bbc5a7e88efe3a043fec41743)",
        "",
        "![十九世纪珍珠项链静物摄影作品](https://agent.qianwen.com/service/efe442c2f16440bc/0358a8e144d07438e8b4d3e96b284007)",
        "",
        "装饰艺术与工艺12件：布勒作坊**柜式立柜**（约1675—1680年，路易十四时期，橡木镶黄铜玳瑁，高229.9厘米，盖蒂博物馆藏，编号77.DA.1）[wikimedia.org](https://commons.wikimedia.org/wiki/File:A_cabinet-on-stand_attributed_to_Andr%C3%A9-Charles_Boulle_at_the_Getty_Museum.jpg)；**奇彭代尔式厅椅**（桃花心木，图像出自1893年《家具插图史》，出版超百年属公共领域）[wikimedia.org](https://commons.wikimedia.org/wiki/User:Chris_73/Work2)；**舒托家族银茶壶**（约1815—1820年，密苏里历史博物馆藏）；**米松银茶具**、**梅森瓷器人物群像**、**18世纪桃花心木衣柜**、**19世纪巴黎青铜座钟**、**洛可可梳妆柜**、**黑森林布谷鸟钟**等条目均按PD-Art整理，具体馆藏信息以各馆开放数据页面为准[wikimedia.org](https://commons.wikimedia.org/wiki/File:Chouteau_Family_Silver_Teapot.jpg)。此外**明青花瓷瓶**、**汉青铜镜**两件中国器物流传西方后的影像、以及**瓦特蒸汽机模型**这一科技史标本，也在同一批开放清单之内。",
        "## 5. 第四展厅 世界诸文明",
        "",
        "### 5.1 东亚浮世绘与茶道、南亚佛教雕刻",
        "",
        "浮世绘版画作者逝世逾百年，版印原作与忠实复制品按维基共享资源PD-Art原则属公共领域[wikimedia.org](https://commons.wikimedia.org/wiki/File:The_Great_Wave_off_Kanagawa.jpg)。**《神奈川冲浪里》**：葛饰北斋（1760—1849）约1829—1832年作，锦绘25.7×37.9厘米，属《富岳三十六景》系列，大都会艺术博物馆等机构藏有原版[wikimedia.org](https://commons.wikimedia.org/wiki/File:The_Great_Wave_off_Kanagawa.jpg)。**《百人一首》插页“尼僧咏诗”**：歌川丰国等，约1788年，大英博物馆等藏。**歌川广重《东海道五十三次》**：1833—1834年，大英博物馆、波士顿美术馆等藏。",
        "",
        "茶道器物两件：**光悦白乐茶碗“不二山”**，本阿弥光悦（1558—1637）作，17世纪江户初期，高8.6厘米、口径11.5厘米，藏サンリツ服部美术馆，影像取自1954年《日本文化财图录》[wikimedia.org](https://commons.wikimedia.org/wiki/File:White_RAKU_BOWL_KOETSU_FUJISAN.JPG)；**黑乐茶碗“甘露台”**，乐家17世纪作品[wikimedia.org](https://commons.wikimedia.org/wiki/File:Black_Raku_tea_bowl_Amadera.jpg)。",
        "",
        "南亚佛教雕刻两件：**犍陀罗立佛**，贵霜帝国1—2世纪，今巴基斯坦北部与阿富汗东部造，希腊化衣纹与佛教题材合流，东京国立博物馆藏，登录号TC-733，公共领域；**朱罗王朝帕尔瓦蒂青铜像**，13世纪南印度，檀香山艺术学院藏[wikimedia.org](https://commons.wikimedia.org/wiki/File:Parvati,_India,_Chola_dynasty,_13th_century,_bronze,_Honolulu_Academy_of_Arts.JPG)。",
        "",
        "![公元二世纪犍陀罗石雕菩萨像呈现独特佛教艺术风貌](https://agent.qianwen.com/service/efe442c2f16440bc/40bf5f8ef080642694e58c5876dfed10)",
        "",
        "### 5.2 东南亚石雕与大洋洲木雕",
        "",
        "**吴哥窟阿普萨拉浮雕**：高棉帝国12世纪作品，至今仍饰于柬埔寨暹粒省吴哥窟寺 wall，维基共享资源收录其影像[wikimedia.org](https://commons.wikimedia.org/wiki/File:Apsara_sculpture_on_the_wall_of_Angkor_Wat.jpg)。**素可泰行走佛**：13—14世纪素可泰王国铜铸佛像样式，被公认为泰式佛像最优雅的规范造型，曼谷国家博物馆等藏。**毛利雕刻窗饰（Tene Waitere与Neke Kapua作）**：1905年新西兰作品，罗托鲁瓦博物馆藏，公共领域[wikimedia.org](https://commons.wikimedia.org/wiki/File:Maori_carving,_Rotorua_Museum.jpg)；**毛利战棍与雕刻木器（mere）**：18—19世纪，奥克兰博物馆、大英博物馆等藏。",
        "",
        "![吴哥窟七头那伽与金翅鸟石雕细节](https://agent.qianwen.com/service/efe442c2f16440bc/7d3967a7a702347ed885f2d4cf3bf36d)",
        "",
        "![吴哥时期多臂石雕佛像造型特写](https://agent.qianwen.com/service/efe442c2f16440bc/b545bab6f93cfc84bcfae5b07b78c509)",
        "",
        "![吴哥窟风格大象人物浮雕纹饰](https://agent.qianwen.com/service/efe442c2f16440bc/4378a33b4472343b2ea193dbf582b4fe)",
        "",
        "![博物馆馆藏典型毛利文化木雕作品](https://agent.qianwen.com/service/efe442c2f16440bc/be87da624cfe4f2b356bcf117e7bc59a)",
        "",
        "![陈列于博物馆展柜的毛利风格木雕](https://agent.qianwen.com/service/efe442c2f16440bc/c1110ab833b3f75e35c7a62c94454256)",
        "",
        "### 5.3 非洲青铜与陶塑、美洲前哥伦布雕刻",
        "",
        "非洲四件：**贝宁“女孩与豹”铜板**，埃多人约1600年作，旧金山德扬博物馆藏，CC0 1.0；**贝宁青铜王室头像**，约1500—1600年，大英博物馆等藏[wikimedia.org](https://commons.wikimedia.org/wiki/Category:Benin_bronzes)；**诺克文化男性陶俑头像**，公元前550年—公元50年，今尼日利亚卡杜纳、高原或纳萨拉瓦州出土，布鲁克林博物馆藏，CC0 1.0[wikimedia.org](https://commons.wikimedia.org/wiki/File:Male_Head,_Nok_culture,_Kaduna,_Plateau,_or_Nassarawa_state,_Nigeria,_550-50_BC,_terracotta_-_Brooklyn_Museum_-_Brooklyn,_NY_-_DSC08511.JPG)；**诺克陶俑头像**，公元前7世纪—公元3世纪，克利夫兰艺术博物馆藏，编号1995.21，CC0 1.0[谷歌](https://www.google.com/goto?url=CAESewHEIkXX9JazU_uSSoDgRejTAbw5r2heoJ81Iji3QIJf01SePJbrPtulJ4Dh9U-LxVE5tFMnblcSk4SvtMJs94lCXs7pqiOhKI6rDvk40QDAEIOSk04nxSm5SrPPJ4ucIDF2Jm75dLQzE1_yQo8DZa32D4Pmyi6ka7gRWg&gsessionid=n5yT7hL1T10iAQ8Vrw2dX5c0ASGgGFjKkbhzoiaS5YiGwfk8vQafug)。需要交代的语境：贝宁青铜器多为1897年英国军事行动中的掠获品，尼日利亚方面持续追索，展陈时应呈现这段殖民史。",
        "",
        "美洲六件与新几内亚一件：**玛雅古典晚期陶瓷雕塑**（约250—900年，美国自然历史博物馆藏，CC0 1.0）[wikimedia.org](https://commons.wikimedia.org/wiki/File:Ceramic_sculpture,_Maya,_Late_Classic_Period_-_Mesoamerican_objects_in_the_American_Museum_of_Natural_History_-_DSC06040.JPG)；**玛雅古典期石雕面具**与**玛雅玉面具**（大都会等机构藏，开放获取）；**阿兹特克石雕**（14—15世纪，墨西哥国家人类学博物馆INAH，CC0 1.0）；**阿兹特克太阳石（日历石）拓片**（约15世纪末，特诺奇蒂特兰）；**阿兹特克黑曜石刀**（15世纪，大英博物馆等藏）。**阿斯马特祖先柱**：20世纪早期，印度尼西亚西巴布亚，大都会艺术博物馆开放获取藏品[metmuseum.org](https://www.metmuseum.org/ko/art/collection/search/311724)。",
        "",
        "### 5.4 伊斯兰金属器与中亚丝路遗珍",
        "",
        "伊斯兰艺术四件：**夸斯姆埃米尔清真寺灯**，马穆鲁克埃及约1329年，大都会艺术博物馆藏，CC0 1.0[谷歌](https://www.google.com/goto?url=CAESggEBxCJF12iVOBNjZxMPHpqZbr9wCa-9MjLKGdh4UdvGwKp3M9Z27A2U0Xmidv0c1gCNF7MLSafwe-bNrWWo7YukC6UqIEagPGx2u20i2GuTzC4mWMmNYaw0mOmpqZzkBGQZyimMwsdj1pUOPWnBP6EBFI7nRyJDiL0PI5HFtIeCkUgh&gsessionid=navOVa91VO-Eq4UVIkoKpLKZxRYHIFWMRFW9pec14_8DzGdDJ3n4ig)；**突斯香炉**，1181—1182年，叙利亚与埃及之间造，大都会藏[wikimedia.org](https://commons.wikimedia.org/wiki/File:Incense_Burner_of_Amir_Saif_al-Dunya_wa%E2%80%99l-Din_ibn_Muhammad_al-Mawardi_MET_DP239730.jpg)；**后萨珊镀金银盘**，倭马亚时期伊朗约8世纪，PD-Art[wikimedia.org](https://commons.wikimedia.org/wiki/File:A_POST-SASSANIAN_PARCEL_GILT_SILVER_DISHUMAYYAD_IRAN,_CIRCA_8TH_CENTURY.jpg)；**马穆鲁克风格青铜香炉**，12世纪末，大都会藏。",
        "",
        "![萨珊王朝时期的精美刻纹银碗](https://agent.qianwen.com/service/efe442c2f16440bc/c8118dbb68056f91a8a7d69af486894b)",
        "",
        "![蕴含波斯文化的萨珊王朝银盘](https://agent.qianwen.com/service/efe442c2f16440bc/4d25c475d171cf756ece0211078e309c)",
        "",
        "![大英博物馆馆藏萨珊王朝银盘](https://agent.qianwen.com/service/efe442c2f16440bc/fd21323550d22b4a8f984d3895cbb21e)",
        "",
        "丝路六件：**西夏骑兵像**，党项族作品，大都会藏，CC0[wikimedia.org](https://commons.wikimedia.org/wiki/File:Anonymous_-_Tangut_Horseman_-_13.100.19_-_Metropolitan_Museum_of_Art.jpg)；**西夏皇帝与侍从**，13世纪，艾尔米塔什博物馆藏[wikimedia.org](https://commons.wikimedia.org/wiki/File:Hermitage_Museum_XX-2531_Tangut_Emperor_and_a_Boy.jpg)；**巴克特里亚双峰驼**与**巴克特里亚坐姿女性雕像**，BMAC考古复合体（公元前3—2千纪，今土库曼斯坦与阿富汗一带），均藏大都会，CC0[谷歌](https://www.google.com/goto?url=CAEShwEBxCJF1yABudJJnvX0gEoNl61twFmZllpeTsCbQRtAATJcMFwzfrwgizAkQbq8YomguYcgBXqLPcHidHxUxldQyqk2J-xnC06BcZ0rpApMQVb_IMk8YDKUSUA4lLsomqYwVaeoXa5k1prXCquLy_YVbyjW_MPP5KfWMZ4IqR_-uK3sD0xa590&gsessionid=Rq56h9XZuKo6wr05t7jZHTmWrW3mehfQh925K7eC6Samd1LWX9bFyw)；**克孜尔石窟家庭供养人壁画**，龟兹6—7世纪，现藏艾尔米塔什博物馆——上世纪初德国与俄国探险队的切割带走了一批克孜尔壁画，这段流散史本身也是展览叙事的一部分；**息火村吐蕃妇女壁画**，9—10世纪，艾尔米塔什藏，CC BY-SA 4.0。",
        "",
        "### 5.5 高丽陶瓷与拉美前哥伦布金器",
        "",
        "朝鲜半岛六件：**高丽青瓷刻花碗**（1150—1200年，旧金山亚洲艺术博物馆藏）；**高丽青瓷梅瓶**（13世纪，韩国国宝第68号，首尔涧松美术馆藏）[wikimedia.org](https://commons.wikimedia.org/wiki/File:Goryeo_Celadon.jpg)；**高丽青瓷镶嵌菊花纹瓶**（1300年代，东京国立博物馆藏，CC0）[wikimedia.org](https://commons.wikimedia.org/wiki/File:Vase_with_chrysanthemum_design_in_inlay,_Korea,_Goryeo_dynasty,_1300s_AD,_ceramic,_celadon_glaze_-_Tokyo_National_Museum_-_Tokyo,_Japan_-_DSC08179.jpg)；**青瓷鱼龙形龟形注子**（12世纪，韩国国宝第61号，韩国国立中央博物馆藏，以韩国开放政府许可第1种发布）；**百济金铜香炉**（约4—7世纪）[谷歌](https://www.google.com/goto?url=CAESiAEBxCJF14d-TwcHF1me5zaQygFq2yWrH6kuWqjIWOUoF-JG3DwD9rP4OM4pBpmBsMg7-lmcR8tLZY5edF-oug58lqfIlMFbzBD_Q11mc-zcvkSA-10AkmWOWCnCviNCjGIT7VA9T7epL6tswmpgk3qwYyrR3ijvRBsB2NiYhAkvx0tpP8kT1a2q&gsessionid=a40ErsBZMqFcbTeXJBgRknbVD8Q86yko9KuSRWQ6GTpC-_w_u2npYQ)；**新罗金冠**（三国时期）[wikimedia.org](https://commons.wikimedia.org/wiki/File:Korea-Silla_Kingdom-Golden_hat-01.jpg)。高丽翡色青瓷的釉配方与镶嵌技法，在东亚陶瓷史上自成一路。",
        "",
        "拉美金器五件：**哥斯达黎加美洲豹形金吊坠**（700—1550年，圣何塞前哥伦布黄金博物馆）；**萨满金吊坠**（同馆，CC BY-SA 4.0）；**泰罗纳金鸟形吊坠**（10—16世纪，哥伦比亚，大都会藏，CC0）；**奇穆文化黄金丧葬头饰**（1100—1400年，秘鲁利马拉科考古博物馆）；**慕伊斯卡黄金筏**（600—1600年，波哥大黄金博物馆）——筏上再现新王即位以金粉涂身的仪式，正是西方“黄金国”传说的原型[wikimedia.org](https://commons.wikimedia.org/wiki/File:Balsa_Muisca_BOG_03_2018_8506.jpg)。",
        "## 6. 第五展厅 自然标本",
        "",
        "### 6.1 动物标本与古生物化石",
        "",
        "自然标本的数字化起步早：GBIF自2016年8月起要求所有开放访问的物种出现数据集携带标准化机器可读许可，已整合超30亿条记录[百度百科](https://baike.baidu.com/item/Global%20Biodiversity%20Information%20Facility/63363008)。本馆动物条目即取自GBIF聚合的博物馆开放数据，每条附学名、采集地、采集时间、标本编号与保存机构。",
        "",
        "**纯白海兔螺（Naria eburnea）**：1976年5月采自巴布亚新几内亚东新不列颠省马图皮特岛附近海域，水深约27米，风干壳体3枚，编号NMR993000041662，荷兰鹿特丹自然历史博物馆藏，CC BY 4.0[gbif.org](https://www.gbif.org/zh-tw/occurrence/2570114944)。**真菌甲（Mycetophagus属）**：采自美国阿拉斯加Quartz Lake北岸（北纬64.22度、海拔295.5米），针插标本UAM:Ento:321893，采集人Derek S. Sikes，阿拉斯加大学北方博物馆藏，CC BY[gbif.org](https://www.gbif.org/occurrence/5099976603)。**草螟（Polypogon属）**：采自加蓬海拔530米，编号BC ZSM Lep 106184，巴伐利亚州动物标本收藏馆藏，CC BY-NC-SA 4.0[gbif.org](https://www.gbif.org/occurrence/4916350044)。",
        "",
        "![国家动物博物馆鹿类标本陈列实景](https://agent.qianwen.com/service/efe442c2f16440bc/132a8513fff3d629a4cb417d9eebb14e)",
        "",
        "![国家动物标本资源平台鸟类标本特写](https://agent.qianwen.com/service/efe442c2f16440bc/2083ccf322587e95849711b0a5cf6513)",
        "",
        "化石四件均来自史密森尼国家自然历史博物馆，影像由美国联邦政府雇员制作，属公共领域，可自由使用[wikimedia.org](https://commons.wikimedia.org/wiki/File:Fossil_specimen_of_Rhineastes.png)：**Dimetrodon grandis**（大型异齿龙，俗称“长棘背帆”的合弓纲动物）[wikimedia.org](https://commons.wikimedia.org/wiki/File:Dimetrodon_grandis_-_National_Museum_of_Natural_History_-_IMG_1982.JPG)、**Eryops**（离片椎类两栖动物）[wikimedia.org](https://commons.wikimedia.org/wiki/File:Eryops_-_National_Museum_of_Natural_History_-_IMG_1974.JPG)、**Poebrotherium属**（早期偶蹄类）[wikimedia.org](https://commons.wikimedia.org/wiki/File:Poebrotherium_sp._-_National_Museum_of_Natural_History_-_IMG_2016.JPG)与**Rhineastes化石**。",
        "",
        "![中国自然博物馆展柜内的琥珀化石标本特写](https://agent.qianwen.com/service/efe442c2f16440bc/0455858e68600719a17b38c9bd50aa23)",
        "",
        "![中国自然博物馆展厅中的巨型恐龙化石标本](https://agent.qianwen.com/service/efe442c2f16440bc/bca9b8beffa82d3d4e6590560afab958)",
        "",
        "### 6.2 矿物与岩石",
        "",
        "史密森尼矿物科学馆藏在线记录逾40万件，多数标注CC0；其对象页明确声明“可复制、修改并分发，无需联系史密森尼”[si.edu](https://www.si.edu/openaccess/faq)。以下12件标本均带IGSN国际 specimen 标识；采集时间在公开页面未统一显示，故不设该列。化学式对照Mindat矿物数据库[mindat.org](https://www.mindat.org/a/mineralpages)。",
        "",
        "**表2：史密森尼开放获取矿物标本12件**",
        "",
        "| 标本 | 化学式 | 产地 |  Smithsonian编号 |",
        "|------|--------|------|------------------|",
        "| 紫石英（石英变种） | SiO₂ | 墨西哥格雷罗州 | NMNH 125254-00 |",
        "| 方解石（27.95克拉） | CaCO₃ | 墨西哥 | NMNH G11682-00 |",
        "| 红宝石（刚玉变种） | Al₂O₃ | 巴基斯坦阿扎德克什米尔 | NMNH 176171-00 |",
        "| 尖晶石（32件） | MgAl₂O₄ | 越南 | NMNH G11463-00 |",
        "| 宝石级镁橄榄石（46.16克拉） | Mg₂SiO₄ | 巴基斯坦 | NMNH G10640-00 |",
        "| 方铅矿 | PbS | 俄罗斯滨海边疆区达尔涅戈尔斯克 | NMNH R19497-00 |",
        "| 含铜水锌矿 | ZnCO₃ | 纳米比亚茨穆贝 | NMNH R8520-00 |",
        "| 钠沸石 | Na₂Al₂Si₃O₁₀·3H₂O | 美国新泽西州Prospect Park | NMNH 119717-00 |",
        "| 萤石（2件） | CaF₂ | 美国新罕布什尔州韦斯特莫兰德 | NMNH C967-00 |",
        "| 石膏（伴生芒硝） | CaSO₄·2H₂O | 美国亚利桑那州坎普维尔德 | NMNH 123385-00 |",
        "| 自然铜（伴生石膏） | Cu | 美国亚利桑那州大峡谷 | NMNH M4463-00 |",
        "| 孔雀石（伴生蓝铜矿） | Cu₂CO₃(OH)₂ | 纳米比亚茨穆贝 | NMNH C5549-00 |",
        "",
        "![史密森尼博物馆矿物标本展柜陈列](https://agent.qianwen.com/service/efe442c2f16440bc/1c3994e9cad274f8d611b17404c56e16)",
        "",
        "![展示黑色二氧化锰晶体形态的矿物标本特写](https://agent.qianwen.com/service/efe442c2f16440bc/22251bddda921986661f14a046c1535e)",
        "",
        "![呈现石英与黄铁矿共生结构的矿物标本细节](https://agent.qianwen.com/service/efe442c2f16440bc/29e42c37b2117f6601f7f91b2e937f04)",
        "",
        "另有两点提醒：史密森尼国家陨石收藏逾4.5万件，但图片覆盖率低，公开页面中能同时满足CC0与完整元数据的条目少[谷歌](https://www.google.com/goto?url=CAESlQEBxCJF16vEifjeqLo7lbTYhDCEzIVnvLpQ3hSJtmxapyMesxdyJJwnUarxge7E6hokIMIU9L9IOw6oNQFrwQ3POYpdBLDni1an6NCM69R2YYIS57tnfPlvq3t2_8LQkQY64JLz8pbJ51xAvHnj6sGVMMZ_zEFCd2kMwKzz1y6z-kBEg8dKEFD273NHIDD2FeUTNCdkng&gsessionid=prpwOr54CBFWBfGzEusDzvuLDDY2-6LNy26isnbIKts7NhR1uC8NCA)；Mindat收录超6000种矿物与40万个产地[mindat.org](https://www.mindat.org/a/mineralpages)，照片版权多归贡献者，引用时须逐图核对。",
        "",
        "![史密森尼开放获取石英晶体标本](https://agent.qianwen.com/service/efe442c2f16440bc/d324be40a19750b29eaba10f29982495)",
        "",
        "![史密森尼馆藏多彩水晶矿物标本](https://agent.qianwen.com/service/efe442c2f16440bc/b19b7d69dd3f065d82dbf9e5ad0d9e84)",
        "",
        "### 6.3 植物标本与数字标本馆",
        "",
        "植物条目先交代国内底盘：国家植物标本资源库整合全国125家标本馆，在线共享数字化标本863万份、照片697万幅、模式标本数据6.6万条，覆盖中国84.32%的植物物种[腾讯网](https://mp.weixin.qq.com/s?__biz=MzUxOTgwMzc5OQ==&idx=1&mid=2247490804&sn=e4dff83bb65885b591bcd1ecb821f14b)。本馆以下20条以史密森尼NMNH植物标本馆经维基共享资源发布的CC0扫描为主，扫描分辨率达6736×8956像素以上，前18条均有完整元数据，其中5条具模式标本身份。",
        "",
        "**表3：植物标本开放数据20条**",
        "",
        "| 学名 | 中文名 | 状态 | 采集地 | 采集时间 | 标本编号 |",
        "|------|--------|------|--------|----------|----------|",
        "| Sympetalandra unijuga | 单脉山柑 | 正模 | 马来西亚沙巴州Marutai河畔 | 1932-04-14 | NMNH-00227252[谷歌](https://www.google.com/goto?url=CAESqAEBxCJF106ZP4opKYA0B0dNv6H2t-8LPqlVI_gglr2WZF7Y_8F5DS1zWwmytLQdRVsyGB6MxVXcDZuiIaw8Aep_lmDGxEJNHKxFhvbROZ-fvSSNOf7s4wyKrk5-gIA2ENzctOvGfDh0zeHNbvrpzmgk_7RXphwLLixl0-GgLconw2CKOdyi7h7rGNu4NTljE9yJxFsx5OiiiMzcpJYO0KUnQLFFynEu4Mo&gsessionid=A7Ecz4TBA6EA7EoUcfxyyu8oql2eVKgS_ZItZPM_Vcqc7I_L8ptzYg) |",
        "| Begonia tetragona | 四角秋海棠 | 可能为模式 | 中国云南蒙自东南山地 | 约1900年代8月 | NMNH-00327687[谷歌](https://www.google.com/goto?url=CAEShwEBxCJF114kNJiuUs6D2B3nvEi0reKxLS-tqDFYSX-b73K5BaEZroTXUPGxDXHfKx2MfqdvtCI3W27u9oaIJn8r3qhKpj-w1GBoaRM_qFHwXmyCAk0UJ2YO8b0xU7tUPS_crFrkk96Q7dfpd-0raep3lmCvjlxArBQqg0bEB0tsy972UlNkGsk&gsessionid=A7Ecz4TBA6EA7EoUcfxyyu8oql2eVKgS_ZItZPM_Vcqc7I_L8ptzYg) |",
        "| Gluema korupensis | 克鲁普瓜拉木 | 同模 | 喀麦隆Korup国家公园 | — | NMNH-01105744[谷歌](https://www.google.com/goto?url=CAEShwEBxCJF15bHMROwDdIW4ui-92pIXrIDp14orXP71lUYh184hmUelEXjaYzMQwyFGGDecuyWRoDJOBHTxOO3qps4fMuXKtYz3nilLuxW-L7K7BdXeDmZ_3DM8BTGbnpEYqkfNEY1J8-JcHuV8mxICct_mYVqhUae_r_aQbR9RumAQXGtM2fXj2I&gsessionid=A7Ecz4TBA6EA7EoUcfxyyu8oql2eVKgS_ZItZPM_Vcqc7I_L8ptzYg) |",
        "| Hypseochloa cameroonensis | 喀麦隆草 | 同模 | 喀麦隆Buea山 | 1928-12-22 | NMNH-01268552[wikimedia.org](https://commons.wikimedia.org/wiki/File:Hypseochloa_cameroonensis-NMNH-01268552.jpg) |",
        "| Petersianthus quadrialatus | 四果鹅掌柴 | 模式首发材料 | 菲律宾萨马岛东部 | 1915-11-19 | NMNH-03042591[谷歌](https://www.google.com/goto?url=CAESnwEBxCJF14FHytCzeLhW5kowwVTehRqAr5zJXv7DKaRA0-MF3DSJmdIzKkU93yGr1jf9ZB9jDuew8w8oyFHOA-9OBO0rKL3cE43f6NW-c9fiy1ffKO555kUniywgcGRxUJ-99cdNHxPjETbXteauXvzfgOGiVw5GHDA_fhJcKBF-OAB37wfKwjjP0f3LruLzy4hHdFI3Aiu3FMemuEdb27E&gsessionid=XvzX8vgpUB1DurjIpQwO7cl09UvTqoJYubqz68IhTskOF2BCp1i5-Q) |",
        "| Ginkgo biloba | 银杏 | 标本 | 刚果（Edouard Luja采集） | — | 法国国家自然历史博物馆档案[wikimedia.org](https://commons.wikimedia.org/wiki/File:Edouard_Luja_herbarium_sheet_Ginkgo_biloba.jpg) |",
        "| Encephalartos gratus | 格兰特苏铁 | 栽培记录 | 美国佛罗里达州Marie Selby植物园 | 2017-03-20（拍摄） | CC0摄影（Daderot）[wikimedia.org](https://commons.wikimedia.org/wiki/File:Encephalartos_gratus_-_Marie_Selby_Botanical_Gardens_-_Sarasota,_Florida_-_DSC01768.jpg) |",
        "| Begonia abbottii | 阿博特秋海棠 | 标本 | 海地 | 1933年 | NMNH-00062832[wikimedia.org](https://commons.wikimedia.org/wiki/File:Begonia_abbottii-NMNH-00062832.jpg) |",
        "| Desmodium hirtum | 毛山蚂蟥 | 标本 | 贝宁 | 1998年 | NMNH-13473348[谷歌](https://www.google.com/goto?url=CAEShgEBxCJF12joo18JkeJHDntbPYqlIvjzHBUV_WaAFJMcsPrOpTpbduhPYkgKiqp0v8jm2pOIIRKG5wo444eBeRhp2DGCSuPN4a7kqXx84W4tzaa7B0onNgXqjiHL1t6IWml-5ZEh_aBOCAC7-admS3nKKdAZ93Fzu-oH6ZibP9wz9EjwmKb-3w&gsessionid=usCHKvMafWlH3nzc8tFMxjg09gqeuqgpqrKnB7od4R5W3PEFPKSXeQ) |",
        "| Vernonia purpurea | 紫斑鸠菊 | 标本 | 贝宁 | 1998年 | NMNH-13140595[谷歌](https://www.google.com/goto?url=CAEShwEBxCJF1z9ZzZM-FNYagN9OdZ1yG8ETodNUmWDjLXm-ErnMNmivlVReV9F8hYb7hZkfPohJvQHUgC_lrej0duvI7jIhx_Tojm7DfKjekBQGxcXl-iMGnO_JMbUKj5LyWikmxp9XOCJqQOkoFMDzP7YbgY9_I7QtvRf8X2dDpSotpomg3ZFXWpo&gsessionid=usCHKvMafWlH3nzc8tFMxjg09gqeuqgpqrKnB7od4R5W3PEFPKSXeQ) |",
        "| Carex vulcani | 火山薹草 | 标本 | 葡萄牙亚速尔群岛圣米格尔岛 | 1894-08-26 | NMNH-02143617 |",
        "| Anisocarpus scabridus | 粗糙异花草 | 标本 | 美国加州莱克县Hull山 | 1977-07-26 | NMNH-01613134 |",
        "| Corymbia bloxsomei | 布洛克斯伞房桉 | 标本 | 澳大利亚昆士兰州 | 1925年3月 | NMNH-03060147[谷歌](https://www.google.com/goto?url=CAEShwEBxCJF1_FrSioksMHuuMgVxukJodheBmf9KftkdmtI4BvVTUH_z18S-eHhrEW9DEWKsUkO5Q_97Kvg1UrGleXWOWVPObRik8RUlyxg3nGJiwyyzCVySCEvSXYfcbTrknL2f-CBs6u5lYH2cqRB8HBbXSBqc2SmaFjr09KOaTyLrcBtcpcrLNU&gsessionid=XvzX8vgpUB1DurjIpQwO7cl09UvTqoJYubqz68IhTskOF2BCp1i5-Q) |",
        "| Aeschynomene afraspera | 非洲羽叶蝶豆 | 标本 | 贝宁博尔戈省Parakou | 1998-12-21 | NMNH-02046388[谷歌](https://www.google.com/goto?url=CAESjAEBxCJF17DGFLF909VxbZKoAMFKpzaDqgs1HKHSGsmoSse-y00F3cPkO4zu0KFoVw2QBDINm318zTvEVdWCA35RdkmqZP5sxYLykqhLgCy2KebKOaRUnaV689_VPi0W7-CqJVNDxuaYat-s6QGgt7eQEiUQyiuExt215pP7e3JlKxCTZ8fA84snxCYIlg&gsessionid=A7Ecz4TBA6EA7EoUcfxyyu8oql2eVKgS_ZItZPM_Vcqc7I_L8ptzYg) |",
        "| Isoberlinia doka | 多哥仪林木 | 标本 | 加纳 | — | NMNH-00243079[谷歌](https://www.google.com/goto?url=CAEShQEBxCJF19rQMQXtcQ7CpzoWjRcuCRhLmXVxtK99nMxektR0B4DBZpL6ILSDDsEkRff1z-NLF0J570V6b9HOMaUlAaZlbZaYr7nzkBE8tvKHUrq8acc12ebCRs13WBA7Hb7LGTIGIHX1KD7_U0Ud3sbVbwtQgBlJRlaHZL4gtqQXLnPCWsVC&gsessionid=A7Ecz4TBA6EA7EoUcfxyyu8oql2eVKgS_ZItZPM_Vcqc7I_L8ptzYg) |",
        "| Terminalia glaucescens | 灰绿榄仁 | 标本 | 刚果民主共和国Wamba河 | 1937-07-15 | NMNH-03048291[谷歌](https://www.google.com/goto?url=CAESjAEBxCJF1-PdwuQbG6yhWHIX4no5fn15qlfAKuigqZBwKZ_5nusgpx4-WrZ5LqR_d9VUtjWo57uviGZiYgmo9P-89OaWwiIX1Qwhs4eCEoF7ORNx36K44gbbY504aQ2PXgoRFHF9eL_NLJWjWZHD4nP_eiIkP_ELGvQMSo3uEohVuKkkFzMihVDl0dYZTQ&gsessionid=A7Ecz4TBA6EA7EoUcfxyyu8oql2eVKgS_ZItZPM_Vcqc7I_L8ptzYg) |",
        "| Justicia camerunensis | 喀麦隆爵床 | 标本 | 喀麦隆Kupe山Nyasoso | 1995-10-26 | NMNH-02882225 |",
        "| Schaueria populifolia | 柳叶肖里亚 | 标本 | 喀麦隆Kupe山 | 1995-11-14 | NMNH-02874032 |",
        "| Metasequoia glyptostroboides | 水杉 | 模式产地类群 | 中国鄂湘交界 | 待补 | 经CVH/GBIF检索扩充[谷歌](https://www.google.com/goto?url=CAEShwEBxCJF11gpp7kcv0LbD5xNKjsBKMSgd2DizrsgefmrEOdabTnNII2ImDFRSW1zgvanBX_PWNmWLFxMhM1Sy4zeVQ6y_DemNDbsL_z_HHxF85Znrl4tURvULxvbg0HdgEL04UMWH92D3i97bbM5-z9fOGOuuPmrnba_X-AiMIJL8WaJOmNnMzI&gsessionid=LvFOgpwtxO3XTrEwiDw1kQilUyk2gxymYqGgoyB1WBeqFuleNuV0Lg) |",
        "| Welwitschia mirabelis | 百岁兰 | 珍稀活化石 | 纳米比亚与安哥拉沙漠 | 待补 | 维基共享资源分类扩充[谷歌](https://www.google.com/goto?url=CAEShwEBxCJF11gpp7kcv0LbD5xNKjsBKMSgd2DizrsgefmrEOdabTnNII2ImDFRSW1zgvanBX_PWNmWLFxMhM1Sy4zeVQ6y_DemNDbsL_z_HHxF85Znrl4tURvULxvbg0HdgEL04UMWH92D3i97bbM5-z9fOGOuuPmrnba_X-AiMIJL8WaJOmNnMzI&gsessionid=LvFOgpwtxO3XTrEwiDw1kQilUyk2gxymYqGgoyB1WBeqFuleNuV0Lg) |",
        "",
        "![珍稀植物标本在展览中的陈列展示画面](https://agent.qianwen.com/service/efe442c2f16440bc/dd8318d180fb4eaaf15fb552bdb7a273)",
        "",
        "![国家植物标本资源库收录的枸杞模式标本影像](https://agent.qianwen.com/service/efe442c2f16440bc/f987db572167d399fdaf8a7f2479685f)",
        "",
        "![带有NSII标识的国家植物标本资源库数字化拼图](https://agent.qianwen.com/service/efe442c2f16440bc/39512a715f1d412afec90aa2f482cc8a)",
        "",
        "![展示叶片果实与标签信息的杜梨植物标本](https://agent.qianwen.com/service/efe442c2f16440bc/88690361362f2f26585227baa50a19a4)",
        "",
        "## 7. 尾厅：策展方法与版权合规",
        "",
        "### 7.1 开放图片授权渠道一览",
        "",
        "后续扩充藏品时，检索入口按“机器可读性+授权明确度”排序如下。",
        "",
        "**表4：主要开放图片平台**",
        "",
        "| 平台 | 规模 | 授权要点 | 批量能力 |",
        "|------|------|----------|----------|",
        "| Wikimedia Commons | 全球自由版权图库 | 仅收自由内容，文件结构化数据CC0[wikimedia.org](https://commons.wikimedia.org/wiki/MediaWiki_talk:Copyupload-allowed-domains) | MediaWiki API检索过滤[kghub.org](https://kghub.org/kg-registry/resource/wikimedia-commons/wikimedia-commons.api.html) |",
        "| Smithsonian Open Access | 19馆数百万件 | 标记资产CC0，可商用免署名[si.edu](https://www.si.edu/openaccess/faq) | Open Access API与全量下载[apis.io](https://apis.io/providers/smithsonian-institution/) |",
        "| The Met开放获取 | 超49.2万件CC0图像[metmuseum.org](https://www.metmuseum.org/hubs/open-access) | CC0，可修改再分发 | RESTful JSON API[github.io](https://metmuseum.github.io/)，Hugging Face数据集[Hugging Face](https://huggingface.co/datasets/metmuseum/openaccess) |",
        "| Rijksmuseum | 超12万件高清图像 | 公共领域标记，免费下载可商用[腾讯网](https://mp.weixin.qq.com/s?__biz=Mzg5ODExNDYyNw==&idx=2&mid=2247486034&sn=4dbddeb56f2e3c32a27c6cda922bb98a) | Rijksstudio与API[脸书 Facebook](https://www.facebook.com/fb-answers/rijksmuseum-public-domain-images/) |",
        "| Europeana | 欧洲数千机构聚合 | 元数据CC0，图像逐条核对[谷歌](https://www.google.com/goto?url=CAESpAEBxCJF1yIDvorZ5HHVF-Wl55v6SOlRknp2Ut4a566XyQA4fb6yFq8rPUrYZhD8Slo_fbnXSYpuHyL1rxWgJ1WpD2-xgcxPX7N3Ubh4HWjWm2AnDLIIeOlkL7XnGe8R7-cOIO34NzhCOY1C8KrcN9J5863nn1i5XbbR4UPTMq4G4pcQGlpZkcHoJ_ZFvX5mPKS5x0gvXfH6E5med1xbR0Oy41UO4A&gsessionid=seEFfODZFz-Ml9uMkTxMbytUZBPvU2cOhkD5sougyvy5NBpAKpZC4g) | SPARQL与FTP批量[lod-cloud.net](https://lod-cloud.net/dataset/europeana-sparql) |",
        "| 美国国家美术馆 | 近6万张开放图像 | 开放获取免费[nga.gov](https://www.nga.gov/artworks/free-images-and-open-access) | 官网检索 |",
        "| 台北故宫Open Data | 10.86万笔[知乎](https://zhuanlan.zhihu.com/p/264569777?utm_medium=openapi_platform&utm_source=4f75f6bcc4f2) | 政府资料开放授权1.0与CC BY 4.0，须声明来源 | 专区打包下载 |",
        "| 数字敦煌开放素材库 | 6500余份，另载9000余件素材[gswbj.gov.cn](https://www.gswbj.gov.cn/a/2022/12/13/15888.html) | 公益免费，商用一事一议（单张约300—800元） | 实名注册下载+电子授权 |",
        "| 故宫数字文物库 | 5万—15万件影像[hifa.edu.cn](https://lib.hifa.edu.cn/info/1103/1386.htm) | 著作权归故宫，个人研究免费，转载须书面同意[dpm.org.cn](https://digicol.dpm.org.cn/page/applyimage) | 无公开API，禁止系统性抓取 |",
        "| 国家图书馆中华古籍资源库 | 超10.7万部（件）[nlc.cn](https://www.nlc.cn/pcab/zx/xw/20260104_2650321.shtml) | 免登录阅览，未声明CC协议[whlpa.com](https://www.whlpa.com/app/common/model/news.php/76969350.shtml) | 站内多库检索 |",
        "| GBIF | 30亿条物种记录[百度百科](https://baike.baidu.com/item/Global%20Biodiversity%20Information%20Facility/63363008) | 数据集自带机器可读许可[inaturalist.org](https://www.inaturalist.org/posts/10306-creative-commons-licensing-on-images) | API检索 |",
        "| 国家植物/动物标本资源库 | 863万份、2400万号[百度百科](https://baike.baidu.com/item/%E5%9B%BD%E5%AE%B6%E5%8A%A8%E7%89%A9%E6%A0%87%E6%9C%AC%E8%B5%84%E6%BA%90%E5%BA%93/56209979?bst=1794303500.639cba001d3f58db) | 部分CC BY-NC-ND，需申请[plantplus.cn](https://www.plantplus.cn/doi/10.12282/plantdata.0166) | 平台内检索 |",
        "| 博物中国 | 全国文博资源聚合 | 公益免费注明出处，商用需许可[museumschina.cn](https://www.museumschina.cn/public/copyright) | 站内检索 |",
        "| 中华珍宝馆 | 66万张书画文物影像 | 符合条件者可下载用于教学[百度百科](https://baike.baidu.com/item/%E4%B8%AD%E5%8D%8E%E7%8F%8D%E5%AE%9D%E9%A6%86/19105381) | 站内检索 |",
        "",
        "![故宫博物院数字文物库网页界面展示](https://agent.qianwen.com/service/efe442c2f16440bc/d1fd244651828f348fcdaea118a6a312)",
        "",
        "![故宫数字文物库陶瓷玉器分类缩略图](https://agent.qianwen.com/service/efe442c2f16440bc/0e1fafd094d9d83502eaca2cd324d7c1)",
        "",
        "使用CC0与公共领域图片也并非零风险：仍需逐图排查肖像权、商标权等第三方权利，CC BY-NC-ND类只能非商业原样分享[metropolitan.museum](https://metropolitan.museum/the-museum/open-access-free-images/)。对贝宁青铜、克孜尔壁画这类流失文物，附上返还争议与收藏史说明是行业的基本伦理。",
        "",
        "### 7.2 展品著录字段与介绍撰写规范",
        "",
        "本馆条目著录参照国内外通行标准执行：国内采用T/HCPA 003-2025《文化遗产 博物馆藏品元数据》与故宫CRM-ACA模型思路[dpm.org.cn](https://digicol.dpm.org.cn/specialTopic/knowledgeGraph?single=1)，国际互操作采用LIDO（基于CIDOC-CRM）或CDWA Lite[lido-schema.org](http://www.lido-schema.org/documents/LIDO-Booklet.pdf)。核心字段包括：唯一标识符；名称（100字符内，别名另设）[renrendoc.com](https://m.renrendoc.com/paper/509521582.html)；类型与受控词表分类；创作者（支持多值）；年代采用起止范围并留余量，争议写入注释[getty.edu](https://www.getty.edu/publications/categories-description-works-art/general-guidelines/)；朝代与公元年份双记录[腾讯网](https://mp.weixin.qq.com/s?__biz=MzkzODk2MDIwNg==&idx=1&mid=2247484416&sn=291499e6ab01566f54df0af5ecf99fa1)；出土地与创作地分设，考古品精确到遗址编号[scol.com.cn](http://cbgc.scol.com.cn/news/4854847)；来源流转（Provenience/Credit line）记录入藏时间与方式，如上博云冈造像“1939—1940年采集→运回日本→1948年经李济等追索回国→1955年入藏”的链条[scol.com.cn](http://cbgc.scol.com.cn/news/4854847)；现藏地独立类目[obs-traffic.museum](https://www.obs-traffic.museum/sites/default/files/ressources/files/Getty_CDWA.pdf)；材质工艺、尺寸重量与展览出版史[szlib.com](https://cgrs.szlib.com/Qk/Paper/174282)。",
        "",
        "每件展品的介绍按六段式撰写：情境引入、信息锚定、形态工艺、历史背景、价值提炼、结语升华[renrendoc.com](https://m.renrendoc.com/paper/509521582.html)；行文“以物为本”，术语给出必要解释而不牺牲准确[今日头条](https://www.toutiao.com/article/7674811986626101794/)。防抄写操作固定为三步：至少3—5个独立来源交叉比对、分歧并列呈现；“阅读—掩码—重写”，合上资料从零成文；打散事实单元按“视觉—工艺—历史—价值”新逻辑重组[搜狐](https://www.sohu.com/a/978721418_100209503)。同一概念统一术语（“出土”与“采集”不混用、“通高”口径一致）[腾讯网](https://mp.weixin.qq.com/s?__biz=MzkzODk2MDIwNg==&idx=1&mid=2247484416&sn=291499e6ab01566f54df0af5ecf99fa1)，原创观察与跨器物类比作为增量信息保留[搜狐](https://www.sohu.com/a/978721418_100209503)。",
        "",
    };

    private static String join(String[] a, int from, int to) {
        StringBuilder b = new StringBuilder();
        for (int i = from; i < to; i++) {
            b.append(a[i]);
            if (i < to - 1) b.append('\n');
        }
        return b.toString();
    }

    /** 全文：与用户提供的 .md 逐字节相等 */
    /** 0.87：第二辑依要求「添加到第一集」，合并进同一本《博物馆》。
     * 两段之间只加一个换行分隔，原文一行不删、一字不改。 */
    public static final String FULL = join(RAW_LINES, 0, RAW_LINES.length)
            + "\n" + Museum2.full();
    /** 合并后的全部原文行（第一辑 449 + 第二辑 365，后者 3 处粘连已拆行） */
    public static String[] allLines() {
        String[] r = new String[RAW_LINES.length + Museum2.RAW_LINES2.length];
        System.arraycopy(RAW_LINES, 0, r, 0, RAW_LINES.length);
        System.arraycopy(Museum2.RAW_LINES2, 0, r, RAW_LINES.length, Museum2.RAW_LINES2.length);
        return r;
    }

    private static int[] lineOffsets() {
        String[] all = allLines();
        int[] o = new int[all.length + 1];
        int cur = 0;
        for (int i = 0; i < all.length; i++) {
            o[i] = cur;
            cur += all[i].length() + 1;
        }
        o[all.length] = Math.max(0, cur - 1);
        return o;
    }

    /** 按原文 8 个「## 」展厅 / 章节切，加 1 章前言，共 9 章；只渲染当前章 */
    public static List<LibraryImport.Chapter> chapters() {
        List<LibraryImport.Chapter> r = new ArrayList<LibraryImport.Chapter>();
        int[] o = lineOffsets();
        List<Integer> at = new ArrayList<Integer>();
        List<String> names = new ArrayList<String>();
        String[] all = allLines();
        for (int i = 0; i < all.length; i++)
            if (all[i].startsWith("## ")) { at.add(i); names.add(all[i].substring(3).trim()); }
        if (at.isEmpty()) { r.add(new LibraryImport.Chapter("博物馆 · 全文", 0, FULL.length())); return r; }
        if (at.get(0) > 0) r.add(new LibraryImport.Chapter("开馆信息 · 摘要", 0, o[at.get(0)]));
        for (int i = 0; i < at.size(); i++) {
            int s = o[at.get(i)];
            int e = i + 1 < at.size() ? o[at.get(i + 1)] : FULL.length();
            r.add(new LibraryImport.Chapter(names.get(i), s, e));
        }
        return r;
    }

    public static int chapterCount() { return chapters().size(); }
    public static int imageLinks() {
        int n = 0;
        for (String l : allLines()) if (l.startsWith("![")) n++;
        return n;
    }

    public static String disclaimer() {
        return "🏛 书名：《博物馆》（依要求，不用「没有围墙的博物馆」当书名；"
             + "原文第一行是原始文档标题，逐字保留不改）。\n"
             + "· **0.87 第二辑依要求合并进第一集**：第一辑 208 件（5 展厅 + 尾厅，9 章 / 449 行 / 84 张图）"
             + "与第二辑约 250 件（第 6~10 展厅 + 授权复核尾厅，8 章）**合并为同一馆**，"
             + "不另开「第二辑」独立入口、不新增菜单项；合并后共 " + chapterCount() + " 章可跳读。\n"
             + "· 原文第一辑 " + RAW_LINES.length + " 行 / 44686 字符 + 第二辑 "
             + Museum2.RAW_LINES2.length + " 行，合计 " + FULL.length()
             + " 字符逐字内置；第二辑原文 3 处「图片行尾粘住 ## / ### 标题」只插入换行拆开，"
             + "一个字符没删、没改、没润色。出土时间、地点、尺寸、馆藏编号等硬事实、"
             + "全部参考链接与授权依据原样保留。\n"
             + "· **图片如实说明（0.81 / 0.87）**：原文含 " + imageLinks()
             + " 张图片外链（第一辑 84 + 第二辑 73），编号 / 图注 / 原始地址 / 所属展厅 / 原文行号 "
             + MuseumAssets.IMG_COUNT + " 条**全部内置进 APK**，并做专用图文展陈页："
             + "用真实 <img src=原地址> 尝试加载，失败自动降级为「图注 + 复制地址 + 主浏览器打开」卡片，"
             + "不显示破图；全部链接可一键复制、导出 TXT。\n"
             + "· **没做到的事，如实说**：第一辑 84/84、第二辑 73/73 逐条并发实测，"
             + "合计 157/157 条地址均返回 HTTP 403（原站网关 policy_default_denied）；"
             + "本环境对 " + MuseumAssets.PROBE_TOTAL + " 条地址逐条实测，"
             + MuseumAssets.PROBE_DENIED + " 条均返回 HTTP 403，**原图二进制拿不到，"
             + "所以没有把图片文件塞进 APK，也不拿别的图冒充原图**。"
             + "不假装离线能看图；联网时点开链接即可查看。\n"
             + "· 授权依据按原文逐件标注（CC0 / 公共领域 / PD-Art / CC BY / 政府资料开放授权等），"
             + "App **不背书、不逐条复核**；介绍文字是原文多源比对后的改写，未搬运机构原文段落。\n"
             + "· 这不是古籍，不适用「公有领域原文」说明；只是资料收录。"
             + "0.82 起本馆是**主菜单独立入口**，不在图书馆分类里——图书馆只放纯文字书，"
             + "0.87 第二辑合并后仍是这个独立入口；本馆是按展厅分章的图文展陈，"
             + "可搜正文、跳章、朗读、复制 / 导出 TXT、PDF、DOCX。";
    }

    public static String note() {
        return "《博物馆》· 第一辑 208 件 + 第二辑约 250 件合并为一馆 · "
             + chapterCount() + " 章（第一辑 9 章 + 第二辑 8 章）· "
             + RAW_LINES.length + " 行 + " + Museum2.RAW_LINES2.length
             + " 行原文逐字内置 · 第一辑 84 张 + 第二辑 73 张 = " + imageLinks()
             + " 张图片链接与图注内置（图文展陈页可点可复制；原图 157/157 返回 403 未内嵌文件）";
    }
}

