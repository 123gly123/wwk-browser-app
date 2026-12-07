import com.wanweiju.browser.*;
import java.io.*;

public class Test23 {
    static int pass = 0, fail = 0;
    static void ok(String name, boolean v) {
        System.out.println((v ? "  ✓ " : "  ✗ ") + name);
        if (v) pass++; else fail++;
    }
    static String read(String p) throws Exception {
        return new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get(p)), "UTF-8");
    }

    public static void main(String[] a) throws Exception {
        String main = read("app/java/com/wanweiju/browser/MainActivity.java");
        String fix  = read("app/java/com/wanweiju/browser/UrlFix.java");
        String chg  = read("app/java/com/wanweiju/browser/Changelog.java");
        String man  = read("app/AndroidManifest.xml");

        System.out.println("=== 1. 截图根因：m.sogou.co 少了末尾 m ===");
        UrlFix.Fix f = UrlFix.check("https://m.sogou.co");
        ok("被判可疑", f.suspicious);
        ok("补成 https://m.sogou.com", "https://m.sogou.com".equals(f.corrected));
        ok("host 记录正确", "m.sogou.co".equals(f.host) && "m.sogou.com".equals(f.correctedHost));
        ok("说明写明 .co 是合法后缀", f.reason.contains("合法后缀"));
        ok("带路径查询也保留",
                "https://m.sogou.com/web?query=abc".equals(
                        UrlFix.check("https://m.sogou.co/web?query=abc").corrected));
        ok("带端口也保留",
                "https://m.sogou.com:8443/a".equals(
                        UrlFix.check("https://m.sogou.co:8443/a").corrected));
        ok("少两个字符 com→c 也能补",
                "https://www.baidu.com".equals(UrlFix.check("https://www.baidu.c").corrected));
        ok("cn.bing.co → cn.bing.com",
                "https://cn.bing.com".equals(UrlFix.check("https://cn.bing.co").corrected));
        ok("m.sogou.co 的 .co 本身合法 → 正则没拦住（根因记录）",
                fix.contains(".co 是哥伦比亚的合法顶级域") || fix.contains("合法顶级域"));

        System.out.println("=== 2. 不误伤：真实网址一律零干扰 ===");
        ok("完整 m.sogou.com 正常", !UrlFix.suspicious("https://m.sogou.com"));
        ok("www.sogou.com 正常", !UrlFix.suspicious("https://www.sogou.com"));
        ok("真实 .co 站 mycompany.co 不误报", !UrlFix.suspicious("https://mycompany.co"));
        ok("真实 .co 站 startup.co/about 不误报", !UrlFix.suspicious("https://startup.co/about"));
        ok("真实 .io / .ai 站不误报",
                !UrlFix.suspicious("https://example.io") && !UrlFix.suspicious("https://x.ai"));
        ok("纯 IP 不碰", !UrlFix.suspicious("http://192.168.1.1:8080/a"));
        ok("localhost 不碰", !UrlFix.suspicious("http://localhost:8080"));
        ok("普通域名不碰", !UrlFix.suspicious("https://www.windy.com/forecast"));
        ok("未知长尾域名不碰", !UrlFix.suspicious("https://a.b.c.example.org/x"));
        ok("空 / null 不崩", !UrlFix.suspicious(null) && !UrlFix.suspicious(""));

        System.out.println("=== 3. 只提示、不静默改写 ===");
        ok("弹的是确认框不是直接改", main.contains("网址可能少了字符")
                && main.contains("new AlertDialog.Builder(this)"));
        ok("三选一：补全 / 原样 / 取消", main.contains("打开补全后的")
                && main.contains("仍按原样打开") && main.contains("setNeutralButton(\"取消\""));
        ok("补全分支走 skipFix=true 防递归", main.contains("openUrl(fx.corrected, true)"));
        ok("原样分支也走 skipFix=true", main.contains("openUrl(u, true)"));
        ok("所有导航统一过 openUrl（手输/结果点/页内链接都体检）",
                main.contains("private void openUrl(String url) { openUrl(url, false); }"));
        ok("确认框明说不是 DNS / 网络问题", main.contains("不是 DNS 或网络问题"));
        ok("UrlFix 注释写明不静默改写", fix.contains("不静默改写"));

        System.out.println("=== 4. 版本日志 / 版本号 ===");
        ok("Changelog 23 版", Changelog.size() >= 25);
        ok("当前版本与日志末条一致、时间有效",
                Changelog.CURRENT.equals(Changelog.LOG[Changelog.LOG.length-1][0])
                && Changelog.CURRENT_TIME.matches("\\d{4}-\\d{2}-\\d{2} \\d{2}:\\d{2}"));
        ok("0.23 条目写明截图根因", Changelog.text().contains("m.sogou.co")
                && Changelog.text().contains("合法 TLD"));
        ok("0.22 时间没被覆盖（仍是 19:38）", Changelog.text().contains("v0.22  2026-11-20 19:38"));
        ok("Manifest 版本号跟当前版一致",
                man.contains("versionName=\"" + Changelog.CURRENT + "\"")
                && man.contains("versionCode=\"" + Changelog.size() + "\""));
        ok("关于页版本号跟当前版一致", (main.contains("version " + Changelog.CURRENT) || main.contains("\"version \" + Changelog.CURRENT")));

        System.out.println("=== 网页版已移除（0.24）===");
        ok("交付物里不再有 万维局浏览器.html", !new File("万维局浏览器.html").exists());
        ok("App 文案不再提「单 HTML」", !main.contains("单 HTML"));

        System.out.println("=== 6. 回归（别为修这个踩旧雷）===");
        ok("老的 DNS 搜索域污染仍在修", "m.sogou.com".equals(Dns.cleanHost("m.sogou.com.web")));
        ok("172 源没少", WebSearch.allSources().length == 172);
        ok("科普综合仍在且仍排除音乐", Digest.isScience(fakeSci())
                && !Digest.isScience(fakeMv()));
        ok("图标资源仍在（5 档 PNG）", new File("app/res/mipmap-xxxhdpi/ic_launcher.png").exists());
        ok("置顶我的作品仍在", read("app/java/com/wanweiju/browser/OwnSearch.java").contains("share.feijipan.com/s/XcyGO4fr"));
        ok("甲骨文仍被挡", !Query.relevantFor("为什么会出现彩虹", "彩虹", "为",
                "i），汉语文字，会意字，甲骨文和金文都像手牵象之形，本义为做事、作为；"));
        ok("intent:// 仍能解", IntentUrl.resolve(
                "intent://x?url=https%3A%2F%2Fwww.myquark.cn%2Fs%2Fa")
                .equals("https://www.myquark.cn/s/a"));
        ok("-10 仍是不支持的协议", WvErrors.reason(-10).contains("不支持的协议"));
        ok("V1/V2/V3 签名链路没动", new File("_build/Signer.java").exists());

        System.out.println("\n结果: " + pass + " 通过 / " + fail + " 失败 → " + (fail == 0 ? "PASS" : "FAIL"));
        if (fail > 0) System.exit(1);
    }

    static SearchHub.Item fakeSci() {
        SearchHub.Item x = new SearchHub.Item("彩虹是怎么形成的？", "https://baike.baidu.com/item/彩虹/1",
                "阳光在水滴里折射形成彩虹，是光的色散原理。", "test", false);
        x.kind = OwnSearch.WEB; return x;
    }
    static SearchHub.Item fakeMv() {
        SearchHub.Item x = new SearchHub.Item("周杰伦《彩虹》1080P修复版MV-高清MV在线看",
                "https://y.qq.com/n/yqq/mv/m/x.html", "歌曲 歌词 专辑", "test", false);
        x.kind = OwnSearch.VIDEO; return x;
    }
}
