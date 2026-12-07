
package com.wanweiju.browser;

import java.util.ArrayList;
import java.util.List;

/**
 * 0.81：博物馆的「图片资产索引」—— 与图书馆纯文字书彻底分开。
 *
 * 用户要求「把链接图片保留，要么就保存下来内置到里头」。如实结果：
 *   · 84 张图片地址在本环境逐条并发实测 84/84 返回 HTTP 403
 *     （网关返回 policy_default_denied / No policy rule matched the request），
 *     原图二进制拿不到，所以没有把图片文件塞进 APK，也不拿替代图冒充原图。
 *   · 真正落地的是「链接图片保留」：84 条图片记录（编号 / 说明 / 原始 URL /
 *     所属展厅 / 原文行号）全部逐字内置；图文展陈页用真实 <img src=原URL>
 *     尝试加载，失败自动降级成「图注 + 复制地址 + 用主浏览器打开」卡片，
 *     绝不显示破图；全部链接可一键复制 / 导出 TXT。
 *   · 这些记录本身就是「保存下来内置到里头」的部分：不依赖网络也能看到完整
 *     图片目录、每条图的说明与原始地址，联网时点开即可看图。
 */
public final class MuseumAssets {
    private MuseumAssets() {}

    public static final int IMG_COUNT = 157;
    /** 编号 \t 说明 \t 原始URL \t 所属章节 */
    public static final String[] RECORDS = {
        "1\t中国自然博物馆馆藏化石标本陈列场景\thttps://agent.qianwen.com/service/efe442c2f16440bc/c927ef659aae76267111f957c82c8663\t2",
        "2\t国家博物馆馆藏战国嵌孔雀石几何勾连云纹钫\thttps://agent.qianwen.com/service/efe442c2f16440bc/48162f768550b92e11e14a667517a62e\t3",
        "3\t中国国家博物馆馆藏商代后母戊鼎标准影像\thttps://agent.qianwen.com/service/efe442c2f16440bc/ebd08d6b48048e2be0ae08ca6c1c9d8a\t3",
        "4\t西周利簋及其方座整体外观\thttps://agent.qianwen.com/service/efe442c2f16440bc/c9274c1ba99fafcab7b6acefe0defc89\t3",
        "5\t故宫博物院藏商代青铜器邐簋内底铭文特写\thttps://agent.qianwen.com/service/efe442c2f16440bc/04062b9fceab7c2e9e859d72f283e12e\t3",
        "6\t上海博物馆藏长沙窑胡人搏狮四足炉陶瓷文物\thttps://agent.qianwen.com/service/efe442c2f16440bc/55d2c118c230a7c9bbdff7174d547032\t3",
        "7\t上海博物馆藏南宋官窑双耳炉陶瓷文物\thttps://agent.qianwen.com/service/efe442c2f16440bc/fc938b048065149044231134da32377b\t3",
        "8\t中国国家博物馆藏商代玉鸮出土文物\thttps://agent.qianwen.com/service/efe442c2f16440bc/30efc84d6817d2b20f38d364350b242c\t3",
        "9\t陕历博藏唐代鸳鸯莲瓣纹金碗\thttps://agent.qianwen.com/service/efe442c2f16440bc/5b35693597ffa6b3da2ef22d523f1664\t3",
        "10\t陕历博藏唐代鎏金双狮纹银碗\thttps://agent.qianwen.com/service/efe442c2f16440bc/b07b3643e617a675fd4be3704c6ebaa0\t3",
        "11\t中华珍宝馆清代金錾云龙纹嵌珠杯盘文物图\thttps://agent.qianwen.com/service/efe442c2f16440bc/a2205e247913d50ae8518a888ae4e87a\t3",
        "12\t三星堆遗址代表性出土文物概览\thttps://agent.qianwen.com/service/efe442c2f16440bc/2e10f2f55b0afa6a45a6a7593df339ae\t3",
        "13\t三星堆博物馆馆藏金杖整体外观\thttps://agent.qianwen.com/service/efe442c2f16440bc/3ed7a7d6341937fda24aa2e4faeaff72\t3",
        "14\t曾侯乙墓西室展出的大型青铜编钟阵列\thttps://agent.qianwen.com/service/efe442c2f16440bc/366b8d64574fd157ceca97817f7821da\t3",
        "15\t曾侯乙墓出土的珍贵彩绘漆木器细节\thttps://agent.qianwen.com/service/efe442c2f16440bc/68047c8aa8fb172076d47454ce95582e\t3",
        "16\t马王堆汉墓出土的丝织品漆器与简牍文物概览\thttps://agent.qianwen.com/service/efe442c2f16440bc/ee67563678732c407f3fcb4aec986ab8\t3",
        "17\t湖南博物院展出的西汉马王堆T形帛画全貌\thttps://agent.qianwen.com/service/efe442c2f16440bc/05d2f90bc341c84d0fb86f06cf0f594f\t3",
        "18\t法门寺地宫一九八七年出土银花双轮十二环锡杖\thttps://agent.qianwen.com/service/efe442c2f16440bc/57cb0030820b9c08bf92ead4f6b500dc\t3",
        "19\t法门寺地宫出土秘色瓷精美特写\thttps://agent.qianwen.com/service/efe442c2f16440bc/69029098b1f668bf692bea2fcb438d6f\t3",
        "20\t海昏侯墓出土文物整体陈列场景\thttps://agent.qianwen.com/service/efe442c2f16440bc/9d3b0606a64496dcac34fcafeb5b6463\t3",
        "21\t海昏侯墓出土汉代奏章简牍细节\thttps://agent.qianwen.com/service/efe442c2f16440bc/886a07772d68292df02551ed1a6f7da5\t3",
        "22\t中国国家博物馆展出唐代乾封泉宝与开元通宝\thttps://agent.qianwen.com/service/efe442c2f16440bc/7f287af05d8b7a3cb7ce67b293068a1e\t3",
        "23\t中国国家博物馆藏元代至正通宝古代钱币特写\thttps://agent.qianwen.com/service/efe442c2f16440bc/a58789ace2a7e094fe7f6e651520c9f5\t3",
        "24\t上海博物馆藏西晋归义氐王金印\thttps://agent.qianwen.com/service/efe442c2f16440bc/8eeedd812582fa152745d80842c56b13\t3",
        "25\t上海博物馆藏西汉河间王玺封泥\thttps://agent.qianwen.com/service/efe442c2f16440bc/ac6a29b20831264674ee0ae9ca8b38b5\t3",
        "26\t上海博物馆藏宋代上清天枢院铜印\thttps://agent.qianwen.com/service/efe442c2f16440bc/2e03a6b6bbd6522413bdf825b73f8055\t3",
        "27\t上海博物馆藏唐代海兽葡萄纹铜镜\thttps://agent.qianwen.com/service/efe442c2f16440bc/33741986954f1e6bcbc46f59d02abebb\t3",
        "28\t上海博物馆藏西汉昭明蟠螭纹铜镜\thttps://agent.qianwen.com/service/efe442c2f16440bc/73f8ae8f6a241304246f1c95ded69ac4\t3",
        "29\t故宫藏清代银镀金镶珊瑚领约细节展示\thttps://agent.qianwen.com/service/efe442c2f16440bc/f05201739ca4c0408407e5e8e974a76f\t3",
        "30\t清代蒙古族妇女头饰展现少数民族服饰配饰之美\thttps://agent.qianwen.com/service/efe442c2f16440bc/3b9712feb9714707f747002e3dcc0d21\t3",
        "31\t故宫博物院清代藏传佛教五叶冠实物图\thttps://agent.qianwen.com/service/efe442c2f16440bc/2f5791814d0e75045b2044f3d00d2b69\t3",
        "32\t国博收藏的苗族传统银饰项圈\thttps://agent.qianwen.com/service/efe442c2f16440bc/178d72240d66b186e6ea481d1f82d64f\t3",
        "33\t台北故宫开放数据中的翠玉白菜图像\thttps://agent.qianwen.com/service/efe442c2f16440bc/33a4fd386d9119dcc60e969166e571ba\t4",
        "34\t雕有昆虫的台北故宫翠玉白菜特写\thttps://agent.qianwen.com/service/efe442c2f16440bc/ae64403da65ebe7239a8ee13d1d45cd6\t4",
        "35\t北宋汝窑青瓷莲花式温碗侧俯底多视角全览\thttps://agent.qianwen.com/service/efe442c2f16440bc/839a206374eac9124a768618cb561cc8\t4",
        "36\t台北故宫馆藏王羲之快雪时晴帖书法全卷\thttps://agent.qianwen.com/service/efe442c2f16440bc/e0707448e3844eaa4a80d8b17765ab0a\t4",
        "37\t台北故宫博物院成化斗彩鸡缸杯瓷器\thttps://agent.qianwen.com/service/efe442c2f16440bc/0774fcbdac8e6fe65054c97c11478c15\t4",
        "38\t台北故宫博物院雍正珐琅彩孔雀纹碗\thttps://agent.qianwen.com/service/efe442c2f16440bc/01f43b12532fade4407e7d056a4eb518\t4",
        "39\t数字敦煌莫高窟观无量寿经变壁画数字化影像\thttps://agent.qianwen.com/service/efe442c2f16440bc/dd1f9cd52bdf9c6adab0e8891ad7c311\t4",
        "40\t数字敦煌第112窟反弹琵琶壁画公益资源展示\thttps://agent.qianwen.com/service/efe442c2f16440bc/b6f223cb826391a3aa08fcd901d8d597\t4",
        "41\t数字敦煌第323窟张骞出使西域图壁画局部\thttps://agent.qianwen.com/service/efe442c2f16440bc/9771fc23ab83486f022b85e3868c58c9\t4",
        "42\t数字敦煌开放素材库共创作品列表展示\thttps://agent.qianwen.com/service/efe442c2f16440bc/780cdd347ab1f282deb40b8ff79638e1\t4",
        "43\t大都会博物馆藏元青花人物纹大盘细节\thttps://agent.qianwen.com/service/efe442c2f16440bc/f53f6c01256c9685d1e8dd29befcbdd2\t4",
        "44\t展示隋唐干漆夹纻工艺的中国佛教造像\thttps://agent.qianwen.com/service/efe442c2f16440bc/4c23393ea226536f5436efa198b7e847\t4",
        "45\t西周晚期青铜礼器盂造型展示\thttps://agent.qianwen.com/service/efe442c2f16440bc/370d2e26decc2ec3c5f4dd6bb35a1d22\t4",
        "46\t西周作宝彝簋青铜礼器细节\thttps://agent.qianwen.com/service/efe442c2f16440bc/0aa43f1ffaf56e98e4ea8067cc10e69e\t4",
        "47\t陈洪绶秋林曳杖图呈现明代文人画清冷风格\thttps://agent.qianwen.com/service/efe442c2f16440bc/e59f9bef348e4c6af7e1ca3673323563\t4",
        "48\t黄鞠松声云影立轴展示清代文人山水韵味\thttps://agent.qianwen.com/service/efe442c2f16440bc/73a728bd1043cf37142f1bd41d6b8f04\t4",
        "49\t明代张宏青绿山水局部展现古代书画韵味\thttps://agent.qianwen.com/service/efe442c2f16440bc/9563ab235f1d6afb9431dda41073a688\t4",
        "50\t南宋夏圭山市晴岚呈现古代书画意境\thttps://agent.qianwen.com/service/efe442c2f16440bc/7bdad8711d09576eecdbbb0040801e48\t4",
        "51\t明代仇英独乐园描绘古代书画场景\thttps://agent.qianwen.com/service/efe442c2f16440bc/586991b9b96cdb7ee808307078cd2f8c\t4",
        "52\t卢浮宫馆藏古罗马皇帝马克森提乌斯头像雕塑\thttps://agent.qianwen.com/service/efe442c2f16440bc/525cdc4d1a2004a19192afee3be5633b\t5",
        "53\t大都会艺术博物馆内卡诺瓦雕塑拥抱实景展示\thttps://agent.qianwen.com/service/efe442c2f16440bc/537fec22eb550513eeb221cd3a732891\t5",
        "54\t19世纪欧洲古典建筑天花角部装饰素描公共领域作品\thttps://agent.qianwen.com/service/efe442c2f16440bc/31d933149f8c8c4ad248164704c47a84\t5",
        "55\t荷兰黄金时代维米尔画作一杯酒\thttps://agent.qianwen.com/service/efe442c2f16440bc/c817e4be963828745a5a26bfa81db0ae\t5",
        "56\t维米尔戴珍珠项链的年轻女子肖像\thttps://agent.qianwen.com/service/efe442c2f16440bc/00e3e45db5537974369d086b4d6eb542\t5",
        "57\t荷兰画家维米尔写信的女孩油画\thttps://agent.qianwen.com/service/efe442c2f16440bc/794e1aac45ee0d1b7b53d226dc58522a\t5",
        "58\t十九世纪室内装饰艺术老照片\thttps://agent.qianwen.com/service/efe442c2f16440bc/1dcbe0bd7a1319521c6de5dc5e99e657\t5",
        "59\t十九世纪俄国女大公着色肖像摄影\thttps://agent.qianwen.com/service/efe442c2f16440bc/2fe09c6bbc5a7e88efe3a043fec41743\t5",
        "60\t十九世纪珍珠项链静物摄影作品\thttps://agent.qianwen.com/service/efe442c2f16440bc/0358a8e144d07438e8b4d3e96b284007\t5",
        "61\t公元二世纪犍陀罗石雕菩萨像呈现独特佛教艺术风貌\thttps://agent.qianwen.com/service/efe442c2f16440bc/40bf5f8ef080642694e58c5876dfed10\t6",
        "62\t吴哥窟七头那伽与金翅鸟石雕细节\thttps://agent.qianwen.com/service/efe442c2f16440bc/7d3967a7a702347ed885f2d4cf3bf36d\t6",
        "63\t吴哥时期多臂石雕佛像造型特写\thttps://agent.qianwen.com/service/efe442c2f16440bc/b545bab6f93cfc84bcfae5b07b78c509\t6",
        "64\t吴哥窟风格大象人物浮雕纹饰\thttps://agent.qianwen.com/service/efe442c2f16440bc/4378a33b4472343b2ea193dbf582b4fe\t6",
        "65\t博物馆馆藏典型毛利文化木雕作品\thttps://agent.qianwen.com/service/efe442c2f16440bc/be87da624cfe4f2b356bcf117e7bc59a\t6",
        "66\t陈列于博物馆展柜的毛利风格木雕\thttps://agent.qianwen.com/service/efe442c2f16440bc/c1110ab833b3f75e35c7a62c94454256\t6",
        "67\t萨珊王朝时期的精美刻纹银碗\thttps://agent.qianwen.com/service/efe442c2f16440bc/c8118dbb68056f91a8a7d69af486894b\t6",
        "68\t蕴含波斯文化的萨珊王朝银盘\thttps://agent.qianwen.com/service/efe442c2f16440bc/4d25c475d171cf756ece0211078e309c\t6",
        "69\t大英博物馆馆藏萨珊王朝银盘\thttps://agent.qianwen.com/service/efe442c2f16440bc/fd21323550d22b4a8f984d3895cbb21e\t6",
        "70\t国家动物博物馆鹿类标本陈列实景\thttps://agent.qianwen.com/service/efe442c2f16440bc/132a8513fff3d629a4cb417d9eebb14e\t7",
        "71\t国家动物标本资源平台鸟类标本特写\thttps://agent.qianwen.com/service/efe442c2f16440bc/2083ccf322587e95849711b0a5cf6513\t7",
        "72\t中国自然博物馆展柜内的琥珀化石标本特写\thttps://agent.qianwen.com/service/efe442c2f16440bc/0455858e68600719a17b38c9bd50aa23\t7",
        "73\t中国自然博物馆展厅中的巨型恐龙化石标本\thttps://agent.qianwen.com/service/efe442c2f16440bc/bca9b8beffa82d3d4e6590560afab958\t7",
        "74\t史密森尼博物馆矿物标本展柜陈列\thttps://agent.qianwen.com/service/efe442c2f16440bc/1c3994e9cad274f8d611b17404c56e16\t7",
        "75\t展示黑色二氧化锰晶体形态的矿物标本特写\thttps://agent.qianwen.com/service/efe442c2f16440bc/22251bddda921986661f14a046c1535e\t7",
        "76\t呈现石英与黄铁矿共生结构的矿物标本细节\thttps://agent.qianwen.com/service/efe442c2f16440bc/29e42c37b2117f6601f7f91b2e937f04\t7",
        "77\t史密森尼开放获取石英晶体标本\thttps://agent.qianwen.com/service/efe442c2f16440bc/d324be40a19750b29eaba10f29982495\t7",
        "78\t史密森尼馆藏多彩水晶矿物标本\thttps://agent.qianwen.com/service/efe442c2f16440bc/b19b7d69dd3f065d82dbf9e5ad0d9e84\t7",
        "79\t珍稀植物标本在展览中的陈列展示画面\thttps://agent.qianwen.com/service/efe442c2f16440bc/dd8318d180fb4eaaf15fb552bdb7a273\t7",
        "80\t国家植物标本资源库收录的枸杞模式标本影像\thttps://agent.qianwen.com/service/efe442c2f16440bc/f987db572167d399fdaf8a7f2479685f\t7",
        "81\t带有NSII标识的国家植物标本资源库数字化拼图\thttps://agent.qianwen.com/service/efe442c2f16440bc/39512a715f1d412afec90aa2f482cc8a\t7",
        "82\t展示叶片果实与标签信息的杜梨植物标本\thttps://agent.qianwen.com/service/efe442c2f16440bc/88690361362f2f26585227baa50a19a4\t7",
        "83\t故宫博物院数字文物库网页界面展示\thttps://agent.qianwen.com/service/efe442c2f16440bc/d1fd244651828f348fcdaea118a6a312\t8",
        "84\t故宫数字文物库陶瓷玉器分类缩略图\thttps://agent.qianwen.com/service/efe442c2f16440bc/0e1fafd094d9d83502eaca2cd324d7c1\t8",
        "85\t中国考古博物馆展柜陈列的古代青铜器文物\thttps://agent.qianwen.com/service/a40b2ba8f5c04590/9565c3f2f3b62162cb9e7f65bbef93cc\t10",
        "86\t大都会艺术博物馆第五大道主入口外观\thttps://agent.qianwen.com/service/a40b2ba8f5c04590/8f44c8d4a3171b418a1ce1979edd2507\t10",
        "87\t古代中国陶俑侧面特写\thttps://agent.qianwen.com/service/a40b2ba8f5c04590/cdcdcf519d9bac3241ef9a35e218bb79\t11",
        "88\t中国国家博物馆馆藏绿色釉面古代陶瓷文物\thttps://agent.qianwen.com/service/a40b2ba8f5c04590/da010bd6b31f6c8fae02791d0abf7c26\t11",
        "89\t陶寺遗址出土彩绘龙盘文物特写\thttps://agent.qianwen.com/service/a40b2ba8f5c04590/3cd0ffe91f8237d3a11a5546b0cd3547\t11",
        "90\t中国博物馆馆藏造型庄重的古代青铜鼎文物\thttps://agent.qianwen.com/service/a40b2ba8f5c04590/8373e74a59aca37173328edcac71a4f1\t11",
        "91\t中国古代青铜鼎出土文物展示\thttps://agent.qianwen.com/service/a40b2ba8f5c04590/6dfdf7e57c89c82e99ccf90e08c3fba8\t11",
        "92\t大英博物馆GaryLeeTodd摄中国青铜器展柜\thttps://agent.qianwen.com/service/a40b2ba8f5c04590/b871c21b4ab795e0429f71bc3507bcbf\t11",
        "93\t东京国立博物馆陈列的精美玉器\thttps://agent.qianwen.com/service/a40b2ba8f5c04590/82e7820fb79327b2f0b50a4d825cceb7\t11",
        "94\t湖南省博物馆藏商代青铜猪尊文物展示\thttps://agent.qianwen.com/service/a40b2ba8f5c04590/a97d36d1b46dbbfaf658be61ae09833d\t11",
        "95\t西汉海昏侯墓出土的中国漆器耳杯\thttps://agent.qianwen.com/service/a40b2ba8f5c04590/eae10ca22dfcabad219c7b660f3f89eb\t11",
        "96\t战国楚墓出土的中国漆器彩绘耳杯\thttps://agent.qianwen.com/service/a40b2ba8f5c04590/46edcf372246837d7adb47413696b444\t11",
        "97\t汉代简牍实物展示清晰隶书墨迹\thttps://agent.qianwen.com/service/a40b2ba8f5c04590/7806c18eff84dcb044690cb59e69ddda\t11",
        "98\t汉代简牍真迹可见木简隶书细节\thttps://agent.qianwen.com/service/a40b2ba8f5c04590/69905bfc141b3de365d00fdba9cf2fe5\t11",
        "99\t何家村窖藏出土的鎏金飞马纹银碗\thttps://agent.qianwen.com/service/a40b2ba8f5c04590/19afc27e2aed1ceef175e36591d0c265\t11",
        "100\t唐代莲瓣花鸟纹高足银杯出土影像\thttps://agent.qianwen.com/service/a40b2ba8f5c04590/3f4d89e23fc680cfa35f6b1bb69fa558\t11",
        "101\t唐代葡萄花鸟纹银香囊出土影像\thttps://agent.qianwen.com/service/a40b2ba8f5c04590/0e2b1246114f9fe5db1fce8c730ba0da\t11",
        "102\t唐代鎏金双翼纹贝形银盒展现中国古代金银器工艺之美\thttps://agent.qianwen.com/service/a40b2ba8f5c04590/15060db1a0d6f43e6c6c31cb1030cf5e\t11",
        "103\t宋代银釦金梅纹花口盏出土影像\thttps://agent.qianwen.com/service/a40b2ba8f5c04590/0cfa8a8ba3eeb18ce0edc6f4c295b002\t11",
        "104\t湖北省博物馆馆藏战国彩漆木雕龙纹豆\thttps://agent.qianwen.com/service/a40b2ba8f5c04590/1c9519136b64a5b10abbb3f3835b7bd3\t11",
        "105\t清代陈元复山行图轴展现传统水墨山水意境\thttps://agent.qianwen.com/service/a40b2ba8f5c04590/78b26e29a06931eebbae536a903ad2de\t11",
        "106\t明代蓝瑛云壑清声图呈现苍劲笔墨风格\thttps://agent.qianwen.com/service/a40b2ba8f5c04590/0736304a9fbc3201c4869322de72b1c3\t11",
        "107\t新疆维吾尔自治区博物馆藏彩绘泥塑伏羲女娲像\thttps://agent.qianwen.com/service/a40b2ba8f5c04590/a35653e2fafbae7e38cc44e121a7b777\t11",
        "108\t新疆维吾尔自治区博物馆展出唐代女舞木俑\thttps://agent.qianwen.com/service/a40b2ba8f5c04590/d8018c0abc4271257d76c833e4d2226f\t11",
        "109\t湖南省博物馆清代刘海戏蟾铜香炉特写\thttps://agent.qianwen.com/service/a40b2ba8f5c04590/59cdc3c5d21322193f41fd1cc03f147d\t11",
        "110\t卢浮宫开放资源里的德农馆雕塑展厅\thttps://agent.qianwen.com/service/a40b2ba8f5c04590/7590f52878f00ec8771de9884e42434c\t12",
        "111\t东京国立博物馆藏鎏金莲花形银盏\thttps://agent.qianwen.com/service/a40b2ba8f5c04590/159f22ff68671e610349769b7faea437\t12",
        "112\t东京国立博物馆展出的埴轮陶俑\thttps://agent.qianwen.com/service/a40b2ba8f5c04590/30ffa440b989c7aecfaa23d6a69d3429\t12",
        "113\t韩国国立中央博物馆高丽青瓷梅瓶特写\thttps://agent.qianwen.com/service/a40b2ba8f5c04590/47b5f9e0a296eafb24d1367034743854\t12",
        "114\t韩国国立中央博物馆馆藏佛头像实拍\thttps://agent.qianwen.com/service/a40b2ba8f5c04590/70ca96c7660704ff8d72bd4e56df6fe3\t12",
        "115\t梵高星月夜画作展现漩涡状星空与宁静村庄景象\thttps://agent.qianwen.com/service/a40b2ba8f5c04590/7ee70295bb6314400ea4e022567d5550\t13",
        "116\t米勒素描收工属公共领域经典绘画\thttps://agent.qianwen.com/service/a40b2ba8f5c04590/4e436b2d905172448874537abfeb1060\t13",
        "117\t卢浮宫萨莫色雷斯胜利女神像全身立姿展示\thttps://agent.qianwen.com/service/a40b2ba8f5c04590/d128d8f53aaedca9278380e91e4f6c4a\t13",
        "118\t卢浮宫萨莫色雷斯胜利女神像近景局部刻画\thttps://agent.qianwen.com/service/a40b2ba8f5c04590/3f148c4d34b4094db8fb056f23cf4d6b\t13",
        "119\t卢浮宫珍藏的萨莫特拉斯胜利女神展翅瞬间\thttps://agent.qianwen.com/service/a40b2ba8f5c04590/9a904b58b3a6a25d15fc0686a77d6a8c\t13",
        "120\t大都会艺术博物馆开放获取卡诺瓦雕塑名作\thttps://agent.qianwen.com/service/a40b2ba8f5c04590/a78e88aaed121a387962aee084b8b2fa\t13",
        "121\t大都会博物馆馆藏休憩的萨提尔雕塑\thttps://agent.qianwen.com/service/a40b2ba8f5c04590/b964951a433b8681305572bd1561e71f\t13",
        "122\t大都会博物馆古典雕塑展厅实景\thttps://agent.qianwen.com/service/a40b2ba8f5c04590/f2f0f874ff4ef7508c38e72feccda926\t13",
        "123\t古罗马德鲁苏斯大理石肖像雕塑\thttps://agent.qianwen.com/service/a40b2ba8f5c04590/cb90b38f51f798d9fedb8ca06d81c398\t13",
        "124\t古罗马图拉真皇帝大理石半身像\thttps://agent.qianwen.com/service/a40b2ba8f5c04590/0df88ceebe1cab00c9d1c0b153f3d04d\t13",
        "125\t19世纪纪实摄影展现图书馆内两人查阅资料场景\thttps://agent.qianwen.com/service/a40b2ba8f5c04590/38dd363b4bfa4ad807d607ec7b9e03e5\t13",
        "126\t艾尔米塔什博物馆藏20世纪初室内人物油画\thttps://agent.qianwen.com/service/a40b2ba8f5c04590/7f5252bd3076965da9bb093fad577438\t13",
        "127\t博物馆展厅内汉谟拉比法典石柱陈列\thttps://agent.qianwen.com/service/a40b2ba8f5c04590/4ffd83adc3a02bd5ee3dd052c9bcafc7\t14",
        "128\t卢浮宫藏汉谟拉比法典石柱直立全景\thttps://agent.qianwen.com/service/a40b2ba8f5c04590/07dfc51ade2297f3da5a20e6ccd4d5f2\t14",
        "129\t汉谟拉比法典石柱顶部浮雕与楔形文字特写\thttps://agent.qianwen.com/service/a40b2ba8f5c04590/95d890cd93b66266fc9eda409479ae89\t14",
        "130\t卢浮宫萨莫色雷斯胜利女神像展厅环境实拍\thttps://agent.qianwen.com/service/a40b2ba8f5c04590/cee2648ff2e96cfcf91764693f728a8f\t14",
        "131\t卢浮宫陈列的詹波隆那作飞翔姿态墨丘利像\thttps://agent.qianwen.com/service/a40b2ba8f5c04590/966e95abf822393d2c088a035560ddf0\t14",
        "132\t艾尔米塔什博物馆馆藏骑士盔甲与战马雕塑\thttps://agent.qianwen.com/service/a40b2ba8f5c04590/6458e4161f79af8e603a1dfc69b24534\t14",
        "133\t艾尔米塔什博物馆展厅陈列的金银器藏品\thttps://agent.qianwen.com/service/a40b2ba8f5c04590/95a087138ac681ed84130df1edbac0c9\t14",
        "134\t国立扶余博物馆藏百济金铜大香炉整体造型\thttps://agent.qianwen.com/service/a40b2ba8f5c04590/c71cbe5e4dc7126323b29e7b3dd701ac\t14",
        "135\t韩国国立扶余博物馆国宝级百济金铜大香炉局部\thttps://agent.qianwen.com/service/a40b2ba8f5c04590/c8ad0a9de6fcc7ebbb835273c23c5a95\t14",
        "136\t韩国国立中央博物馆敕命之宝实物展示\thttps://agent.qianwen.com/service/a40b2ba8f5c04590/cf8f72a5beae9fd97c82a9e905639166\t14",
        "137\t黑色背景下展示的蓝色矿物晶体标本\thttps://agent.qianwen.com/service/a40b2ba8f5c04590/595d0be62c3ab42e3ff4b057e617d261\t15",
        "138\t史密森尼开放数据中的黑色背景磁铁矿晶体标本\thttps://agent.qianwen.com/service/a40b2ba8f5c04590/062fef0b7fce29c0c56c0c8fb54b5036\t15",
        "139\t史密森尼馆藏带气印特征的陨石标本\thttps://agent.qianwen.com/service/a40b2ba8f5c04590/bc8c6978a439bfef13caa14f83b43d93\t15",
        "140\t博物馆支架陈列的陨石标本特写\thttps://agent.qianwen.com/service/a40b2ba8f5c04590/dcf552093e1357f417e8dc82ca20cfd8\t15",
        "141\t黑色背景下带球粒结构的陨石切片\thttps://agent.qianwen.com/service/a40b2ba8f5c04590/04bc242e33fcdff788f6e136eb30ae2d\t15",
        "142\t伦敦自然历史博物馆大厅展示的巨型恐龙化石标本\thttps://agent.qianwen.com/service/a40b2ba8f5c04590/00427e77eae3e984b86dee8c5de1e90f\t15",
        "143\t伦敦自然历史博物馆大厅梁龙骨架与长颈鹿标本陈列场景\thttps://agent.qianwen.com/service/a40b2ba8f5c04590/ee8881a3095d65af697f22c7e7f7ddc2\t15",
        "144\t伦敦自然历史博物馆展柜内陈列的自然化石标本特写\thttps://agent.qianwen.com/service/a40b2ba8f5c04590/82adae5531daa49a3693a0048b541d16\t15",
        "145\t史密森尼博物馆展柜陈列的多种鸟类标本\thttps://agent.qianwen.com/service/a40b2ba8f5c04590/f812fc7d40f877ddd855c87d2a99311b\t15",
        "146\t史密森尼馆内渡渡鸟等珍稀鸟类标本群\thttps://agent.qianwen.com/service/a40b2ba8f5c04590/7900ade5a6acbbce2e10d42ac3a1e043\t15",
        "147\t史密森尼馆藏鸟类骨骼解剖结构展示\thttps://agent.qianwen.com/service/a40b2ba8f5c04590/0b8a4cc0528b679fa9c8653846748ed9\t15",
        "148\t枯枝上的橙黄色真菌标本\thttps://agent.qianwen.com/service/a40b2ba8f5c04590/749f56defa23127eaef6b0627660ac0c\t15",
        "149\t土壤中的野生蘑菇群落\thttps://agent.qianwen.com/service/a40b2ba8f5c04590/11f6f598d527e3ea1d2e813a3be52650\t15",
        "150\t邱园馆藏压制干燥植物标本档案页\thttps://agent.qianwen.com/service/a40b2ba8f5c04590/9848317f71b9b6db621a2cd62611a22d\t15",
        "151\t国家平台收录带学名条码腊叶标本\thttps://agent.qianwen.com/service/a40b2ba8f5c04590/e1dfd748b4df3cdc940f41715316bf50\t15",
        "152\t蒂帕帕博物馆植物标本高清扫描件\thttps://agent.qianwen.com/service/a40b2ba8f5c04590/37bc46e3a0ac9ab901db10d8fad92058\t15",
        "153\t马蒂斯名作画家的一家藏于艾尔米塔什\thttps://agent.qianwen.com/service/a40b2ba8f5c04590/a04899191337179cc0afb07876068205\t16",
        "154\t亨利马蒂斯油画画家的一家埃尔米塔日\thttps://agent.qianwen.com/service/a40b2ba8f5c04590/cd0adcd14ab4e709c2ac26370ed36fd8\t16",
        "155\t艾尔米塔什馆藏马蒂斯画家的一家真迹\thttps://agent.qianwen.com/service/a40b2ba8f5c04590/486dead6d791c78613d203ce2a62bf43\t16",
        "156\t故宫博物院公共领域藏品总目数据库界面\thttps://agent.qianwen.com/service/a40b2ba8f5c04590/688581ba607295d581e38cdd730514c6\t16",
        "157\t故宫博物院开放数据青铜玉器文物列表\thttps://agent.qianwen.com/service/a40b2ba8f5c04590/3fbcf789cf4d42f40b6602ba8b3c3da0\t16",
    };
    /** 每张图在 Museum.RAW_LINES 里的行号 */
    public static final int[] IMG_LINES = { 15,40,44,50,54,58,60,64,68,70,74,80,84,88,90,94,96,100,102,106,108,114,118,122,124,126,130,132,136,138,142,146,153,157,161,165,171,173,181,185,189,193,203,207,209,211,215,217,219,221,223,234,244,248,254,256,258,268,270,272,285,291,293,295,297,299,311,313,315,332,334,338,340,363,365,367,371,373,404,406,408,410,437,439,
            465, 467, 489, 493, 501, 507, 509, 515, 519, 525, 530, 532, 538, 540, 546, 548, 550, 554, 558, 566, 570, 572, 576, 578, 582, 589, 593, 603, 607, 609, 653, 655, 661, 663, 665, 671, 673, 675, 677, 679, 687, 689, 698, 704, 706, 714, 718, 720, 722, 732, 734, 738, 746, 748, 752, 754, 756, 762, 766, 768, 774, 776, 778, 782, 784, 788, 790, 792, 800, 802, 804, 810, 812};

    /** 第一辑 84/84 + 第二辑 73/73 逐条并发实测，合计 157/157 均 403，如实写进界面与日志 */
    public static final int PROBE_TOTAL = 157;
    public static final int PROBE_OK = 0;
    public static final int PROBE_DENIED = 157;

    public static String alt(int i)     { return RECORDS[i].split("\t", 4)[1]; }
    public static String url(int i)     { return RECORDS[i].split("\t", 4)[2]; }
    public static int chapterOf(int i)  { return Integer.parseInt(RECORDS[i].split("\t", 4)[3]); }

    /** 某章包含的图片编号（0 基），按原文顺序 */
    public static int[] imagesOfChapter(int ch) {
        List<Integer> r = new ArrayList<Integer>();
        for (int i = 0; i < RECORDS.length; i++) if (chapterOf(i) == ch) r.add(i);
        int[] a = new int[r.size()];
        for (int i = 0; i < a.length; i++) a[i] = r.get(i);
        return a;
    }

    /** 全部 84 条图片链接清单，可复制 / 导出 TXT */
    public static String allLinksText() {
        StringBuilder b = new StringBuilder();
        b.append("《博物馆》· 图片链接清单 · 共 ").append(IMG_COUNT)
         .append(" 张（第一辑 84 + 第二辑 73）\n");
        b.append("实测：").append(PROBE_DENIED).append("/").append(PROBE_TOTAL)
         .append(" 条原站返回 403（网关策略拒绝），App 未内嵌图片二进制；")
         .append("链接逐字保留，联网时点开或粘到系统浏览器即可查看。\n\n");
        for (int i = 0; i < RECORDS.length; i++)
            b.append(String.format("%03d", i + 1)).append("  [第 ").append(chapterOf(i))
             .append(" 章] ").append(alt(i)).append("\n    ").append(url(i)).append('\n');
        return b.toString();
    }

    public static String statusNote() {
        return "🖼 图片：原文 " + IMG_COUNT + " 张（第一辑 84 + 第二辑 73），链接与图注逐字内置、可点可复制；"
             + "逐条实测 " + PROBE_DENIED + "/" + PROBE_TOTAL + " 返回 403（原站网关拒绝），"
             + "故未把图片文件塞进 APK、也不拿替代图冒充。联网时 <img> 会直接尝试原地址，"
             + "失败自动降级为图注卡片，不显示破图。";
    }

    private static String esc(String s) {
        return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
                .replace("\"", "&quot;");
    }
    /** 内联链接 [文字](url) 与 **加粗** 转成 HTML，其余原样转义 */
    private static String rich(String s) {
        String out = esc(s);
        java.util.regex.Matcher m = java.util.regex.Pattern
                .compile("\\[([^\\]]+)\\]\\((https?://[^)\\s]+)\\)").matcher(out);
        StringBuffer sb = new StringBuffer();
        while (m.find()) m.appendReplacement(sb,
                java.util.regex.Matcher.quoteReplacement(
                    "<a href=\"" + m.group(2) + "\">" + m.group(1) + "</a>"));
        m.appendTail(sb);
        out = sb.toString();
        StringBuilder b = new StringBuilder(); boolean bold = false;
        for (int i = 0; i < out.length(); ) {
            if (i + 1 < out.length() && out.charAt(i) == '*' && out.charAt(i + 1) == '*') {
                b.append(bold ? "</b>" : "<b>"); bold = !bold; i += 2;
            } else { b.append(out.charAt(i)); i++; }
        }
        if (bold) b.append("</b>");
        return b.toString();
    }

    /** 某一章的正文 HTML：文字 + 真实图片标签 + 失败降级卡片 */
    public static String chapterHtml(int ch) {
        List<LibraryImport.Chapter> cs = Museum.chapters();
        if (ch < 0 || ch >= cs.size()) ch = 0;
        LibraryImport.Chapter c = cs.get(ch);
        // 0.87 真 bug 修复：原实现写死第一辑 449 行，第二辑 8 章的 offset 全算不出来、
        // 图片一个都不渲染。改用合并后的 allLines()，与 Museum.lineOffsets() 口径一致。
        String[] all = Museum.allLines();
        int[] off = new int[all.length + 1];
        int cur = 0;
        for (int i = 0; i < all.length; i++) { off[i] = cur; cur += all[i].length() + 1; }
        off[all.length] = Math.max(0, cur - 1);
        int from = 0, to = all.length;
        for (int i = 0; i < all.length; i++) if (off[i] == c.start) from = i;
        for (int i = 0; i <= all.length; i++)
            if (i == all.length || off[i] >= c.end) { to = i; break; }

        StringBuilder b = new StringBuilder();
        b.append("<h2>").append(esc(c.title)).append("</h2>");
        StringBuilder table = new StringBuilder();
        for (int i = from; i < to; i++) {
            String l = all[i];
            java.util.regex.Matcher mi = java.util.regex.Pattern
                    .compile("^!\\[([^\\]]*)\\]\\((https?://[^)\\s]+)\\)\\s*$").matcher(l);
            if (mi.find()) {
                if (table.length() > 0) { b.append("<pre class=tbl>").append(table).append("</pre>"); table.setLength(0); }
                int no = -1;
                for (int k = 0; k < RECORDS.length; k++) if (url(k).equals(mi.group(2))) { no = k; break; }
                String id = "im" + (no < 0 ? i : no), fb = "fb" + (no < 0 ? i : no);
                b.append("<figure>")
                 .append("<img id=\"").append(id).append("\" src=\"").append(esc(mi.group(2)))
                 .append("\" alt=\"").append(esc(mi.group(1)))
                 .append("\" loading=\"lazy\" ")
                 .append("onerror=\"this.style.display='none';var e=document.getElementById('").append(fb)
                 .append("');if(e)e.style.display='block'\" ")
                 .append("onload=\"var e=document.getElementById('").append(fb)
                 .append("');if(e)e.style.display='none'\">")
                 .append("<div id=\"").append(fb).append("\" class=fb>")
                 .append("<div class=fi>🖼</div><div class=ft>").append(esc(mi.group(1))).append("</div>")
                 .append("<div class=fx>原图地址返回 403 / 或当前离线，图片未加载；链接已逐字保留。</div>")
                 .append("<div class=fa><a href=\"copy:").append(esc(mi.group(2)))
                 .append("\">📋 复制图片地址</a><a href=\"open:").append(esc(mi.group(2)))
                 .append("\">🌐 用主浏览器打开</a></div></div>")
                 .append("<figcaption>").append(String.format("第 %03d 张 · ", no + 1))
                 .append(esc(mi.group(1))).append("</figcaption></figure>");
                continue;
            }
            if (l.startsWith("|")) { table.append(esc(l)).append('\n'); continue; }
            if (table.length() > 0) { b.append("<pre class=tbl>").append(table).append("</pre>"); table.setLength(0); }
            if (l.startsWith("### ")) b.append("<h3>").append(esc(l.substring(4))).append("</h3>");
            else if (l.startsWith("## ")) b.append("<h2>").append(esc(l.substring(3))).append("</h2>");
            else if (l.startsWith("# ")) b.append("<h1>").append(esc(l.substring(2))).append("</h1>");
            else if (l.trim().length() == 0) b.append("<div class=sp></div>");
            else b.append("<p>").append(rich(l)).append("</p>");
        }
        if (table.length() > 0) b.append("<pre class=tbl>").append(table).append("</pre>");
        return b.toString();
    }

    /** 兼容 0.81/0.82 调用：默认 100% 字号 */
    public static String pageHtml(int ch, boolean dark) { return pageHtml(ch, dark, 1.0f); }

    /**
     * 0.83：完整单页 HTML。按截图把正文从 15px 起到 18px、标题 21→27px，
     * 图注 12→15px、表格 12→14px，行距 1.75→1.9，四边留白 14→18px；
     * zoom 由 MuseumActivity 的 A− / A+ 传入，全局字号一起缩，记住不丢。
     */
    public static String pageHtml(int ch, boolean dark, float zoom) {
        float z = zoom < 0.75f ? 0.75f : (zoom > 1.75f ? 1.75f : zoom);
        int body = Math.round(18 * z), h1 = Math.round(27 * z), h2 = Math.round(23 * z),
            h3 = Math.round(20 * z), tbl = Math.round(14 * z), cap = Math.round(15 * z),
            fb = Math.round(15 * z), act = Math.round(14 * z), pad = Math.round(18 * z);
        String bg = dark ? "#0f1420" : "#f7f9fc", card = dark ? "#182031" : "#ffffff";
        String tx = dark ? "#e8edf7" : "#1c2430", sub = dark ? "#9aa7bd" : "#6b7688";
        String acc = dark ? "#8aa4ff" : "#406ad8", line = dark ? "#2b3648" : "#e3e8f0";
        return "<!doctype html><html><head><meta charset=\"utf-8\">"
             + "<meta name=\"viewport\" content=\"width=device-width,initial-scale=1\">"
             + "<style>"
             + "*{box-sizing:border-box}body{margin:0;padding:" + pad + "px;background:" + bg + ";color:" + tx
             + ";font:" + body + "px/1.9 -apple-system,'Noto Sans CJK SC',sans-serif}"
             + "h1{font-size:" + h1 + "px;margin:8px 0 18px;color:" + acc + ";line-height:1.45}"
             + "h2{font-size:" + h2 + "px;margin:24px 0 12px;padding-left:12px;border-left:5px solid " + acc + "}"
             + "h3{font-size:" + h3 + "px;margin:20px 0 10px;color:" + acc + "}"
             + "p{margin:10px 0}a{color:" + acc + ";text-decoration:none;border-bottom:1px dotted " + acc + "}"
             + "b{color:" + acc + "}.sp{height:8px}"
             + ".tbl{white-space:pre-wrap;overflow-x:auto;background:" + card + ";padding:12px;border-radius:10px;font-size:" + tbl + "px;color:" + sub + ";line-height:1.7}"
             + "figure{margin:18px 0;background:" + card + ";border:1px solid " + line
             + ";border-radius:14px;overflow:hidden;box-shadow:0 2px 10px rgba(0,0,0,.06)}"
             + "figure img{display:block;width:100%;height:auto;max-height:560px;object-fit:contain;background:" + bg + "}"
             + "figcaption{padding:11px 14px;font-size:" + cap + "px;color:" + sub + ";border-top:1px solid " + line + "}"
             + ".fb{display:none;padding:26px 16px;text-align:center;background:" + bg + "}"
             + ".fi{font-size:40px}.ft{font-size:" + fb + "px;margin:10px 0;color:" + tx + "}"
             + ".fx{font-size:" + cap + "px;color:" + sub + "}.fa{margin-top:14px}"
             + ".fa a{display:inline-block;margin:5px 6px;padding:9px 14px;border:1px solid " + acc
             + ";border-radius:22px;font-size:" + act + "px}"
             + "</style></head><body>" + chapterHtml(ch) + "</body></html>";
    }
}

