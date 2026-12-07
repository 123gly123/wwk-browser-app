import com.wanweiju.browser.*;
import java.io.*;
import java.util.*;

public class Test18 {
    static int pass = 0, fail = 0;
    static void ok(String name, boolean v) {
        System.out.println((v ? "  ✓ " : "  ✗ ") + name);
        if (v) pass++; else fail++;
    }
    static String read(String p) throws Exception {
        return new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get(p)), "UTF-8");
    }
    static String ORACLE = "i），汉语文字，会意字，甲骨文和金文都像手牵象之形，本义为做事、作为；";

    public static void main(String[] a) throws Exception {
        String main = read("app/java/com/wanweiju/browser/MainActivity.java");
        String media = read("app/java/com/wanweiju/browser/Media.java");
        String prof  = read("app/java/com/wanweiju/browser/SiteProfile.java");
        String prefs = read("app/java/com/wanweiju/browser/Prefs.java");
        String web   = read("app/java/com/wanweiju/browser/WebSearch.java");

        System.out.println("=== 1. 全屏视频 ===");
        ok("接管 onShowCustomView", main.contains("public void onShowCustomView(View view, CustomViewCallback cb)"));
        ok("接管 onHideCustomView", main.contains("onHideCustomView() { hideFullscreen(); }"));
        ok("隐藏系统栏 + immersive", main.contains("SYSTEM_UI_FLAG_HIDE_NAVIGATION") && main.contains("0x1000"));
        ok("隐藏顶栏与底栏", main.contains("topBar.setVisibility(View.GONE)") && main.contains("bottomBar.setVisibility(View.GONE)"));
        ok("退出时恢复 systemUi", main.contains("setSystemUiVisibility(savedSystemUi)"));
        ok("回调 onCustomViewHidden", main.contains("fullscreenCallback.onCustomViewHidden()"));
        ok("开关默认开", prefs.contains("getBoolean(\"fullscreenVideo\", true)"));

        System.out.println("=== 2. 画质拉到该站最高（诚实边界）===");
        String m3u8 = "#EXTM3U\n#EXT-X-VERSION:3\n"
            + "#EXT-X-STREAM-INF:BANDWIDTH=800000,RESOLUTION=640x360\nlow.m3u8\n"
            + "#EXT-X-STREAM-INF:BANDWIDTH=5000000,RESOLUTION=1920x1080\nhigh.m3u8\n"
            + "#EXT-X-STREAM-INF:BANDWIDTH=12000000,RESOLUTION=3840x2160\n4k.m3u8\n";
        ok("识别 master", Media.isMasterPlaylist(m3u8));
        String best = Media.highestVariant(m3u8);
        ok("选最高码率档", best != null && best.contains("4k.m3u8") && best.contains("BANDWIDTH=12000000"));
        ok("只留一组 variant", best != null && best.split("#EXT-X-STREAM-INF", -1).length == 2);
        ok("保留全局头", best != null && best.startsWith("#EXTM3U") && best.contains("#EXT-X-VERSION:3"));
        ok("media playlist 不改", Media.highestVariant("#EXTM3U\n#EXTINF:10,\na.ts\n") == null);
        ok("坏 master 返回 null", Media.highestVariant("#EXTM3U\n#EXT-X-STREAM-INF:BANDWIDTH=1\n") == null);
        ok("RESOLUTION 解析", Media.resolutionPixels("1920x1080") == 2073600);
        ok("按面积比较（同带宽选更大）", Media.highestVariant(
                "#EXTM3U\n#EXT-X-STREAM-INF:BANDWIDTH=100,RESOLUTION=640x360\na.m3u8\n"
              + "#EXT-X-STREAM-INF:BANDWIDTH=100,RESOLUTION=1920x1080\nb.m3u8\n").contains("b.m3u8"));
        ok("注入不降质脚本", media.contains("capLevelToPlayerSize:false") && media.contains("abrEwmaDefaultEstimate"));
        ok("native 层真改写 m3u8", main.contains("Media.highestVariant(body)"));
        ok("明确写「不能把低清源变 4K」", media.contains("不能把网站只有 360p 的源凭空变成 4K"));
        ok("开关默认开", prefs.contains("getBoolean(\"maxQuality\", true)"));

        System.out.println("=== 3. 不拖慢视频：HLS 只筛主列表 + 缓存 ===");
        ok("master 预筛存在", main.contains("Media.mayBeMaster(low0)"));
        ok("不是每个 m3u8 都 fetch", !main.contains("low0.contains(\".m3u8\") && hotHq"));
        ok("明确的 master URL 通过", Media.mayBeMaster("https://x.com/live/master.m3u8"));
        ok("分片列表被排除", !Media.mayBeMaster("https://x.com/live/seg/1080/index.m3u8"));
        ok("chunk 被排除", !Media.mayBeMaster("https://x.com/chunk/part1/playlist.m3u8"));
        ok("非 m3u8 直接否", !Media.mayBeMaster("https://x.com/a.mp4"));
        Media.hlsClear();
        ok("缓存初始为空", Media.hlsSize() == 0 && !Media.hlsCached("u1"));
        Media.hlsPut("u1", "#EXTM3U\n#EXT-X-STREAM-INF:BANDWIDTH=1\na.m3u8\n");
        ok("缓存写入可读", Media.hlsCached("u1") && Media.hlsGet("u1").contains("BANDWIDTH=1"));
        Media.hlsPut("u2", null);
        ok("非 master 也记缓存（不再 fetch）", Media.hlsCached("u2") && Media.hlsGet("u2") == null);
        Media.hlsClear();
        ok("可清空", Media.hlsSize() == 0);
        ok("视频资源一律放行", main.contains("Media.isMediaUrl(low0) && !masterHls) return null"));

        System.out.println("=== 4. 0.25：WebGL / WebGPU 支持已按用户要求移除 ===");
        ok("Media 里没有 gpuBoostJs / gpuProbeJs", !media.contains("gpuBoostJs") && !media.contains("gpuProbeJs"));
        ok("Media 里没有 getContext / requestAdapter hook",
                !media.contains("HTMLCanvasElement.prototype") && !media.contains("navigator.gpu"));
        ok("MainActivity 不再注入 GPU 脚本", !main.contains("Media.gpuBoostJs()")
                && !main.contains("Media.gpuProbeJs()"));
        ok("设置里没有 WebGL / WebGPU 开关", !main.contains("优化 WebGL / WebGPU"));
        ok("没有硬件层 / 离屏预栅格那套", !main.contains("View.LAYER_TYPE_HARDWARE")
                && !main.contains("setOffscreenPreRaster"));
        ok("0.25 文案写明只留单内核", main.contains("未添加 WebGL / WebGPU 支持"));

        System.out.println("=== 5. 豆包「服务器繁忙」/ Windy 太慢 → 纯净模式 ===");
        ok("识别豆包", SiteProfile.isAi("https://www.doubao.com/chat/123"));
        ok("识别 ChatGPT / 元宝 / Kimi", SiteProfile.isAi("https://chatgpt.com/c/1")
                && SiteProfile.isAi("https://so.qq.com/") && SiteProfile.isAi("https://kimi.moonshot.cn/"));
        ok("识别 Windy", SiteProfile.isHeavy("https://www.windy.com/?48.856,2.352,8"));
        ok("识别 Ventusky / 地图", SiteProfile.isHeavy("https://www.ventusky.com/")
                && SiteProfile.isHeavy("https://earth.google.com/"));
        ok("普通站点不进纯净", !SiteProfile.pure("https://www.baidu.com/s?wd=x", true));
        ok("开关可关", !SiteProfile.pure("https://www.doubao.com/chat/", false));
        ok("说明文案不编造对方状态", SiteProfile.why("https://www.doubao.com/chat/").contains("已跳过全部注入"));
        ok("AI 站点 reason 含防繁忙", SiteProfile.why("https://www.doubao.com/chat/").contains("服务器繁忙"));
        ok("API 请求识别", SiteProfile.isApiRequest("https://www.doubao.com/api/v1/chat/completion"));
        ok("SSE / 流式识别", SiteProfile.isApiRequest("https://x.com/sse/stream?q=1")
                && SiteProfile.isApiRequest("https://x.com/v1/conversation/message"));
        ok("WebSocket 识别", SiteProfile.isApiRequest("wss://x.com/ws/chat"));
        ok("普通网页不误判", !SiteProfile.isApiRequest("https://www.baidu.com/s?wd=api"));
        ok("IO 线程一步短路纯净站点", main.contains("SiteProfile.pure(url, hotPure)"));
        ok("API 请求一律放行", main.contains("if (SiteProfile.isApiRequest(low0)) return null"));
        ok("onPageFinished 纯净站点跳过注入", main.contains("if (pure) {") && main.contains("return;"));
        ok("hotPure 参与刷新", main.contains("hotPure = Prefs.pureAi(this)"));
        ok("开关默认开", prefs.contains("getBoolean(\"pureAi\", true)"));
        ok("设置里有纯净模式开关", main.contains("Prefs.setPureAi(MainActivity.this, pure.isChecked())"));

        System.out.println("=== 6. 收录太少 / 比百度必应少 ===");
        ok("第三方源 " + WebSearch.DEFAULT_SOURCES.length + " 个（0.17 是 24）",
                WebSearch.DEFAULT_SOURCES.length >= 40);
        ok("每源抽取上限 300", web.contains("out.size() < 300"));
        ok("第三方总上限 600", web.contains("subList(0, 600)"));
        ok("结果页默认 300 条", prefs.contains("getInt(\"resultCap\", 300)"));
        ok("可设到 600", main.contains("60, 120, 300, 600"));
        ok("有「显示全部」按钮", main.contains("显示全部 "));
        ok("本地索引上限 100", read("app/java/com/wanweiju/browser/OwnSearch.java").contains("keep.size() >= 100"));
        // 放宽过滤后结果确实更多，但甲骨文仍被挡
        ok("中文短词放宽（标题零命中但摘要命中也留）",
                Query.relevant("彩虹", "气象小知识", "雨后出现彩虹是光的色散"));
        ok("搜「浏览器」不会因过滤变空",
                Query.relevantFor("浏览器", "浏览器", "好用的浏览器推荐", "2026 年浏览器对比"));
        ok("但有字典垃圾仍丢", !Query.relevantFor("为什么会出现彩虹", "彩虹", "为", ORACLE));
        ok("单字标题且无核心词命中 → 丢", !Query.relevant("彩虹", "虹", "一种天气现象"));
        ok("单字标题但摘要明确讲彩虹 → 保留（放宽后不再误杀）",
                Query.relevant("彩虹", "虹", "彩虹是阳光在水滴中折射形成的光学现象"));
        ok("甲骨文释义仍丢", !Query.relevant("彩虹", "字形解析", "甲骨文和金文都像手牵象之形"));
        ok("ASCII 缩写保持严格", !Query.relevantFor("QQ", "QQ", "AI 工具排行", "人工智能"));

        System.out.println("=== 7. 回归 ===");
        ok("核心词仍正确", "彩虹".equals(Query.core("为什么会出现彩虹")));
        ok("intent:// 仍能解", IntentUrl.resolve(
                "intent://x?url=https%3A%2F%2Fwww.myquark.cn%2Fs%2Fa")
                .equals("https://www.myquark.cn/s/a"));
        ok("-10 仍是不支持的协议", WvErrors.reason(-10).contains("不支持的协议"));
        ok("DNS 搜索域仍净化", "m.sogou.com".equals(Dns.cleanHost("m.sogou.com.web")));
        ok("快导航仍在", prefs.contains("getBoolean(\"fastNav\", true)"));
        ok("搜索缓存仍在", new File("app/java/com/wanweiju/browser/SearchCache.java").exists());

        System.out.println("\n结果: " + pass + " 通过 / " + fail + " 失败 → " + (fail == 0 ? "PASS" : "FAIL"));
        if (fail > 0) System.exit(1);
    }
}
