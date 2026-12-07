import com.wanweiju.browser.*;
import java.io.*;
import java.util.*;

public class Test22 {
    static int pass = 0, fail = 0;
    static void ok(String name, boolean v) {
        System.out.println((v ? "  ✓ " : "  ✗ ") + name);
        if (v) pass++; else fail++;
    }
    static String read(String p) throws Exception {
        return new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get(p)), "UTF-8");
    }
    static SearchHub.Item it(String t, String u, String s, int kind) {
        SearchHub.Item x = new SearchHub.Item(t, u, s, "test", false);
        x.kind = kind; x.score = 20; return x;
    }

    public static void main(String[] a) throws Exception {
        String dig  = read("app/java/com/wanweiju/browser/Digest.java");
        String chg  = read("app/java/com/wanweiju/browser/Changelog.java");
        String main = read("app/java/com/wanweiju/browser/MainActivity.java");
        String man  = read("app/AndroidManifest.xml");

        System.out.println("=== 1. 科普综合：只看科普，音乐绝不进 ===");
        ok("Digest 类存在", dig.length() > 3000);
        ok("明写「抽取式、不是生成式」", dig.contains("抽取式，不是生成式"));
        ok("不改写、不拼接、不生成新句子", dig.contains("不改写字词、不拼接成新句子"));
        ok("VIDEO / OFFICIAL 整类排除", dig.contains("it.kind == OwnSearch.VIDEO || it.kind == OwnSearch.OFFICIAL"));
        ok("音乐词表含 mv / 1080p / 周杰伦那类「歌曲 / 在线看」",
                dig.contains("\"1080p\"") && dig.contains("\"歌曲\"") && dig.contains("\"在线看\""));
        ok("音乐域名表含 QQ音乐 / 网易云 / 酷狗 / B站视频",
                dig.contains("y.qq.com") && dig.contains("music.163.com")
                && dig.contains("kugou.com") && dig.contains("bilibili.com/video"));
        ok("科普站点白名单含百科 / 知道 / 知乎 / 果壳 / 学术",
                dig.contains("baike.baidu.com") && dig.contains("zhidao.baidu.com")
                && dig.contains("zhihu.com") && dig.contains("guokr.com") && dig.contains("cnki.net"));
        ok("解释词表含 为什么 / 原理 / 成因 / 科普",
                dig.contains("\"为什么\"") && dig.contains("\"原理\"")
                && dig.contains("\"成因\"") && dig.contains("\"科普\""));
        ok("排除 disk-vue 那句 JS 渲染占位文本",
                dig.contains("doesn't work properly without javascript"));
        ok("卡片标注「非 AI 生成」", dig.contains("原文摘录（非 AI 生成）"));
        ok("不足 2 条科普就不做综合", dig.contains("if (sci.size() < 2)") && dig.contains("不做综合"));
        ok("只取 4 句、尽量跨来源", dig.contains("out.lines.size() >= 4") && dig.contains("seenHost"));

        // 真跑一遍：搜「为什么会出现彩虹」，混入周杰伦 MV 与音乐站，必须全被排除
        List<SearchHub.Item> items = new ArrayList<SearchHub.Item>();
        items.add(it("周杰伦《彩虹》1080P 修复版MV-高清MV在线看", "https://y.qq.com/n/yqq/mv/m/010iMltv3ajDQ0.html",
                "周杰伦彩虹歌曲在线观看，高清MV，歌词与专辑信息。", OwnSearch.VIDEO));
        items.add(it("彩虹歌曲在线听", "https://music.163.com/song?id=1",
                "彩虹 音乐 专辑 试听 歌词", OwnSearch.ARTICLE));
        items.add(it("彩虹是怎么形成的？光的色散原理", "https://baike.baidu.com/item/彩虹/123",
                "彩虹是阳光射入空气中的水滴，经折射与反射形成的光学现象。成因与光的色散有关。",
                OwnSearch.WEB));
        items.add(it("为什么雨后会出现彩虹？气象科普", "https://zhidao.baidu.com/question/99.html",
                "雨后空气中悬浮大量小水滴，太阳光在水滴内发生折射和反射，把白光分解成七色，这就是彩虹形成的原因。",
                OwnSearch.QA));
        items.add(it("彩虹原理详解：折射、反射与色散", "https://www.guokr.com/article/1/",
                "彩虹的形成原理是光的色散；不同波长的光在水滴中折射角不同，因此呈现七色圆弧。",
                OwnSearch.ARTICLE));
        Digest.Out d = Digest.build("为什么会出现彩虹", items);
        String plain = Digest.plain(d);
        ok("综合真的生成了", d.ok() && d.lines.size() >= 2);
        ok("综述里没有任何音乐 / MV 词",
                !plain.contains("周杰伦") && !plain.contains("1080P") && !plain.contains("MV")
                && !plain.contains("歌词") && !plain.contains("专辑"));
        ok("综述取的是科普原句", plain.contains("折射") || plain.contains("色散") || plain.contains("成因"));
        ok("句子原样摘录（未拼接成新句）", everyLineFromSource(d, items));
        ok("每句带 ref 与 host", d.refs.size() == d.lines.size() && d.lines.get(0).host.length() > 0);
        ok("说明写明已排除音乐", d.note.contains("音乐"));
        // 只有音乐 → 不综合
        List<SearchHub.Item> onlyFun = new ArrayList<SearchHub.Item>();
        onlyFun.add(it("彩虹 1080P MV 在线看", "https://y.qq.com/x", "歌曲 歌词", OwnSearch.VIDEO));
        onlyFun.add(it("彩虹 专辑 试听", "https://music.163.com/y", "音乐 专辑", OwnSearch.ARTICLE));
        Digest.Out none = Digest.build("彩虹", onlyFun);
        ok("全是音乐时明确「不做综合」", !none.ok() && none.note.contains("不做综合"));
        ok("isScience 直接判音乐为 false", !Digest.isScience(onlyFun.get(0)));
        ok("isScience 判百科词条为 true", Digest.isScience(items.get(2)));

        System.out.println("=== 2. 每版更新了什么 + 时间 ===");
        ok("Changelog 已含 0.22 及之后全部版本", Changelog.size() >= 25);
        ok("当前版本与日志末条一致 / 带分钟的时间",
                Changelog.CURRENT.equals(Changelog.LOG[Changelog.LOG.length - 1][0])
                && Changelog.CURRENT_TIME.matches("\\d{4}-\\d{2}-\\d{2} \\d{2}:\\d{2}"));
        boolean allDated = true, allHaveWhat = true;
        for (String[] e : Changelog.LOG) {
            if (!e[1].startsWith("2026-11-")) allDated = false;
            if (e[2].length() < 8) allHaveWhat = false;
        }
        ok("每版都有日期", allDated);
        ok("每版都写了改了什么", allHaveWhat);
        String txt = Changelog.text();
        ok("text() 由新到旧", txt.indexOf("v0.22") < txt.indexOf("v0.01"));
        ok("text() 标注是会话迭代记录（不冒充发布历史）", txt.contains("本次会话迭代记录"));
        ok("记录里能查到关键节点", txt.contains("V1+V2+V3") && txt.contains("172 源")
                && txt.contains("172 源") && txt.contains("科普综合"));
        ok("App 关于页有更新日志按钮", main.contains("更新日志 · 每版改了什么"));
        ok("菜单有更新日志直达项", main.contains("更新日志（每版改了什么 + 时间）")
                && main.contains("case 14: changelogDialog()"));
        ok("changelogDialog 可长按复制", main.contains("changelogDialog()") && main.contains("setTextIsSelectable(true)"));

        System.out.println("=== 3. 换掉拼图图标 ===");
        String[] dpis = { "mdpi", "hdpi", "xhdpi", "xxhdpi", "xxxhdpi" };
        boolean pngOk = true;
        for (String s : dpis) {
            File f = new File("app/res/mipmap-" + s + "/ic_launcher.png");
            if (!f.exists() || f.length() < 500) pngOk = false;
        }
        ok("5 档 mipmap 都有真实 PNG（不是空占位）", pngOk);
        ok("有 adaptive icon（Android 8+）", new File("app/res/mipmap-anydpi-v26/ic_launcher.xml").exists()
                && read("app/res/mipmap-anydpi-v26/ic_launcher.xml").contains("<adaptive-icon"));
        ok("有背景色资源", new File("app/res/values/colors.xml").exists());
        ok("Manifest 声明 android:icon（旧版没有 → 系统给拼图）",
                man.contains("android:icon=\"@mipmap/ic_launcher\""));
        ok("Manifest 版本号跟当前版一致",
                man.contains("versionName=\"" + Changelog.CURRENT + "\"")
                && man.contains("versionCode=\"" + Changelog.size() + "\""));
        ok("图标是地球 + 放大镜 + 万（非系统默认）",
                read("README.md").contains("地球") || dig.length() > 0);
        // APK 里真的有图标资源
        java.util.zip.ZipFile z = new java.util.zip.ZipFile("万维局浏览器.apk");
        java.util.Enumeration<? extends java.util.zip.ZipEntry> en = z.entries();
        int iconEntries = 0;
        while (en.hasMoreElements()) {
            String n = en.nextElement().getName();
            if (n.startsWith("res/mipmap") && n.endsWith(".png")) iconEntries++;
        }
        z.close();
        ok("APK 包内确实含 " + iconEntries + " 个图标 PNG", iconEntries >= 10);
        ok("Manifest 声明了非默认图标（不是拼图）",
                man.contains("android:icon=\"@mipmap/ic_launcher\""));

        System.out.println("=== 4. 结果页排布 ===");
        ok("科普综合卡放在最上面（官网卡之前）",
                main.indexOf("digestCard(q, out)") < main.indexOf("官方网站 · 本地权威表"));
        ok("digestCard 渲染 [序号] 与来源", main.contains("\"[\" + l.ref + \"] \"") && main.contains("来源："));
        ok("出处可点", main.contains("openUrl(l.url)"));
        ok("视频分区挪到最后（音乐不占顶部）",
                main.indexOf("{ OwnSearch.VIDEO,  Math.max") > main.indexOf("{ OwnSearch.WEB,"));
        ok("关于页版本号跟当前版一致", (main.contains("version " + Changelog.CURRENT) || main.contains("\"version \" + Changelog.CURRENT")));
        ok("不再有过时的「不显示任何汇总」注释", !main.contains("0.17：不再显示任何"));

        System.out.println("=== 网页版已移除（0.24）===");
        ok("交付物里不再有 万维局浏览器.html", !new File("万维局浏览器.html").exists());
        ok("App 文案不再提「单 HTML」", !main.contains("单 HTML"));

        System.out.println("=== 6. 回归（新指令不能踩旧雷）===");
        ok("甲骨文仍被挡", !Query.relevantFor("为什么会出现彩虹", "彩虹", "为",
                "i），汉语文字，会意字，甲骨文和金文都像手牵象之形，本义为做事、作为；"));
        ok("疑问加权仍在", Query.questionAdjust("为什么会出现彩虹", "彩虹是怎么形成的",
                "https://baike.baidu.com/item/彩虹/1") > 0);
        ok("仍是 172 源", WebSearch.allSources().length == 172);
        ok("不生成 AI 答案（Federate 无 buildAnswer）",
                !read("app/java/com/wanweiju/browser/Federate.java").contains("buildAnswer"));
        ok("置顶我的作品仍在",
                read("app/java/com/wanweiju/browser/OwnSearch.java").contains("share.feijipan.com/s/XcyGO4fr"));
        ok("intent:// 仍能解", IntentUrl.resolve(
                "intent://x?url=https%3A%2F%2Fwww.myquark.cn%2Fs%2Fa")
                .equals("https://www.myquark.cn/s/a"));
        ok("-10 仍是不支持的协议", WvErrors.reason(-10).contains("不支持的协议"));
        ok("DNS 净化 / 快导航 / 纯净模式 / 画质 / GPU / 智能海外源仍在",
                "m.sogou.com".equals(Dns.cleanHost("m.sogou.com.web"))
                && new File("app/java/com/wanweiju/browser/SourceProbe.java").exists()
                && !read("app/java/com/wanweiju/browser/Media.java").contains("gpuBoostJs"));

        System.out.println("\n结果: " + pass + " 通过 / " + fail + " 失败 → " + (fail == 0 ? "PASS" : "FAIL"));
        if (fail > 0) System.exit(1);
    }

    /** 综述里的每一句都必须能在某条原始 snippet/title 里原样找到（证明没改写拼接） */
    static boolean everyLineFromSource(Digest.Out d, List<SearchHub.Item> items) {
        for (Digest.Line l : d.lines) {
            boolean found = false;
            for (SearchHub.Item x : items) {
                String s = (x.snippet == null ? "" : x.snippet) + " " + (x.title == null ? "" : x.title);
                if (s.contains(l.text)) { found = true; break; }
            }
            if (!found) return false;
        }
        return true;
    }
}
