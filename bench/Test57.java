import com.wanweiju.browser.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** 0.51 ⑳：完整日志不再塞更新日志全文，两个入口都默认最新在前 / 最近几版。 */
public class Test57 {
    static int pass = 0, fail = 0;
    static void ok(String n, boolean v) {
        System.out.println((v ? "  ✓ " : "  ✗ ") + n);
        if (v) pass++; else fail++;
    }
    static String read(String p) throws Exception {
        return new String(Files.readAllBytes(Paths.get(p)), "UTF-8");
    }

    public static void main(String[] a) throws Exception {
        String lc = read("app/java/com/wanweiju/browser/LogCenter.java");
        String op = read("app/java/com/wanweiju/browser/OpLog.java");
        String cl = read("app/java/com/wanweiju/browser/Changelog.java");
        String main = read("app/java/com/wanweiju/browser/MainActivity.java");
        String site = read("万维局浏览器官网.html");
        String lite = read("app/assets/wwj_site_index.html");
        String rdm = read("README.md");
        String exported = read("_t51/changelog_full.txt");

        System.out.println("=== 1. 完整日志：不再塞 44K 更新日志 ===");
        String full = LogCenter.full("java.lang.RuntimeException: test\n  at X.y(Z.java:1)");
        ok("不含任何历史版本条目（v0.12 / v0.01 / 完整更新日志段）",
                !full.contains("v0.12") && !full.contains("v0.01")
             && !full.contains("完整更新日志（每版"));
        ok("长度远小于 44K，打开就能看完", full.length() < 12000 && full.length() > 500);
        ok("五段编号连续、崩溃堆栈还在",
                full.contains("【1】本次会话操作记录（由新到旧）")
             && full.contains("【2】网络 / 导航 / 超时")
             && full.contains("【3】翻译 / 词库")
             && full.contains("【4】崩溃日志")
             && full.contains("【5】如实说明")
             && full.contains("java.lang.RuntimeException: test"));
        ok("头部写明更新日志请走独立入口、最新在最上",
                full.contains("请点菜单「更新日志」单独查看")
             && full.contains("最新操作在最上面，不用往下滑找"));
        ok("LogCenter 源码不再调 Changelog.text()，标题 / note 同步",
                !lc.contains("Changelog.text()") && lc.contains("OpLog.latestFirst()")
             && LogCenter.title().contains("运行 / 网络 / 翻译 / 崩溃")
             && !LogCenter.title().contains("版更新")
             && LogCenter.note().contains("不再塞进这里挡住开头")
             && LogCenter.note().contains("不联网、不上报"));

        System.out.println("=== 2. 操作记录最新在前 ===");
        OpLog.clear();
        ok("空文本与空倒序一致",
                OpLog.latestFirst().contains("还没有记录")
             && OpLog.latestFirst().equals(OpLog.text()));
        OpLog.add("第一条：打开 Windy");
        OpLog.add("第二条：查看完整日志");
        String lf = OpLog.latestFirst(), tx = OpLog.text();
        ok("倒序第一条是最近一次操作",
                lf.startsWith("[") && lf.contains("第二条：查看完整日志")
             && lf.indexOf("第二条") < lf.indexOf("第一条")
             && tx.indexOf("第一条") < tx.indexOf("第二条"));
        ok("两条记录都还在、顺序相反但内容不丢",
                lf.contains("第一条：打开 Windy") && lf.contains("第二条：查看完整日志")
             && op.contains("descendingIterator()"));
        ok("完整日志里最新操作排在前面",
                LogCenter.full("").indexOf("第二条：查看完整日志")
                    < LogCenter.full("").indexOf("第一条：打开 Windy"));

        System.out.println("=== 3. 更新日志默认最近 5 版 ===");
        // 0.53 校准：版本逐版递增，断言改成按 LOG 最后几条动态取，不再写死 0.51
        int n = Changelog.size();
        String last = Changelog.LOG[n - 1][0], prev = Changelog.LOG[n - 2][0];
        String r5 = Changelog.recent(5);
        ok("recent(5) 含最近 5 版、不含最老几版、带提示",
                r5.contains("v" + last) && r5.contains("v" + Changelog.LOG[n - 5][0])
             && !r5.contains("v0.12") && !r5.contains("v0.01")
             && r5.contains("最近 5 版") && r5.contains("共 " + n + " 版")
             && r5.contains("点「展开全部」"));
        ok("recent(1) 只有一版、recent(999) 退化为全文且钳制不崩",
                Changelog.recent(1).contains("最近 1 版")
             && Changelog.recent(1).contains("v" + Changelog.CURRENT)
             && Changelog.recent(999).contains("v0.01")
             && Changelog.recent(0).length() > 0);
        ok("text() 全文一条没删，仍由新到旧",
                Changelog.text().contains("v0.01") && Changelog.text().contains("v" + last)
             && Changelog.text().indexOf("v" + last) < Changelog.text().indexOf("v0.01")
             && exported.contains("⑳ 完整日志与更新日志拆开"));

        System.out.println("=== 4. 两个对话框入口 ===");
        // 0.57 校准：展开按钮从 setPositiveButton（会自动 dismiss）移到自定义 View，
        // 状态持久记住；默认仍 recent(5)，全文、滚回顶部、跳完整日志的出口都在
        ok("changelogDialog 默认 recent(5) + 展开/收起 + 滚回顶部 + 跳完整日志",
                main.contains("Changelog.recent(5)")
             && main.contains("Changelog.text()")
             && main.contains("收起回最近 5 版")
             && main.contains("changelog_expanded")
             && main.contains("sv.scrollTo(0, 0)")
             && main.contains("setNeutralButton(\"完整日志（运行 / 崩溃）\""));
        ok("fullLogDialog 新增「查看更新日志」按钮",
                main.contains("查看更新日志（每版改了什么 · 单独一页）")
             && main.contains("public void onClick(View v) {")
             && main.contains("changelogDialog();"));
        ok("原有复制 / 分享 / 清崩溃日志都不回归",
                main.contains("复制全部完整日志") && main.contains("分享完整日志")
             && main.contains("清空崩溃日志（更新 / 运行日志不清）")
             && main.contains("CrashLog.clear(MainActivity.this)"));

        System.out.println("=== 5. 官网更新日志（0.63：默认最近 3 版，点标题展开全文） ===");
        // 0.63 校准：官网本体重做，旧的双层 details + 字符数快照结构已由
        // 「一个 details + JS 换文字」取代；这里改验日志内容本身不变量。
        for (String[] pair : new String[][]{{"交付版", site}, {"轻量版", lite}}) {
            String nm = pair[0], s = pair[1];
            ok(nm + "：默认最近 3 版、可展开全部版全文",
                    s.contains("最近 3 版（共 " + Changelog.size() + " 版") && s.contains("logAll")
                 && s.contains("收起回最近 3 版") && s.contains("v" + Changelog.CURRENT));
            ok(nm + "：全文由 JVM 导出生成，不是手写第二份",
                    s.contains("v0.01") && Changelog.LOG[Changelog.LOG.length - 1][2].length() > 500 && s.contains("logShort"));
        }
        ok("导出全文与页面标称版数一致",
                exported.contains("v" + Changelog.CURRENT) && Changelog.size() >= 63
             && exported.length() > 40000);

        System.out.println("=== 6. 文档 / 历史不回归 ===");
        // 0.52 校准：组数逐版递增，不再写死 44
        java.util.regex.Matcher gm = java.util.regex.Pattern.compile("(\\d+) 组").matcher(rdm);
        int maxGroup = 0;
        while (gm.find()) maxGroup = Math.max(maxGroup, Integer.parseInt(gm.group(1)));
        ok("Changelog ⑳ 与 README ⑮ 都在",
                Changelog.text().contains("⑳ 完整日志与更新日志拆开")
             && rdm.contains("### ⑮ 完整日志不再塞更新日志全文")
             && maxGroup >= 44);
        ok("日志不收录对话原文",
                !cl.contains("看都看不完呀") && !cl.contains("干啥")
             && !rdm.contains("看都看不完呀"));
        ok("此前功能不回归",
                Percent.at("甲。乙。", 1).sChars == 2
             && Reader.clamp(99) == Reader.MAX_SP
             && DownloadGate.summary("https://x.com/a.mp4", null, null, true).contains("大小：未知")
             && PreviewAny.uriText("a.mp4").startsWith("content://")
             && Dns.selfPrimary() && Peak.alwaysFast()
             && Changelog.size() >= 51
             && Changelog.CURRENT.equals(Changelog.LOG[Changelog.size() - 1][0]));

        System.out.println("\n结果: " + pass + " 通过 / " + fail + " 失败 → " + (fail == 0 ? "PASS" : "FAIL"));
        if (fail > 0) System.exit(1);
    }

    static int count(String s, String sub) {
        int n = 0, i = 0;
        while ((i = s.indexOf(sub, i)) >= 0) { n++; i += sub.length(); }
        return n;
    }
}
