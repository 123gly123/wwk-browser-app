# -*- coding: utf-8 -*-
"""0.63 官网本体重做后，把 0.55~0.70 里针对「旧官网 HTML 结构」的快照断言
校准成新结构下成立的功能不变量。不改被测功能，只改过时的结构快照。
新官网结构由 Test71 完整覆盖；这里保留的是「下载 / 校验 / 日志 / 隐私 / 版本」不变量。"""
import io

WS = '/data/workspace/'


def patch(path, pairs):
    t = open(WS + path, encoding='utf-8').read()
    for old, new in pairs:
        assert old in t, path + ' 未命中:\n' + old[:120]
        t = t.replace(old, new, 1)
    open(WS + path, 'w', encoding='utf-8').write(t)
    print('校准', path, len(pairs), '处')


patch('_t55/Test55.java', [
    ('&& site.contains("👁 先预览") && site.contains("⬇️ 确认下载")',
     '&& site.contains("👁 先预览") && site.contains("↓ 确认下载")'),
    ('&& lite.contains("function doApkNow(") && lite.contains("directUrl(NAME)")',
     '&& lite.contains("function doApk(") && lite.contains("directUrl(NAME)")'),
    ('site.contains("APK 是二进制安装包") && site.contains("校验值")',
     'site.contains("Android 安装包") && site.contains("SHA-256")'),
    ('''        ok("全部源码明文仍在本页，可过滤可复制",
                site.contains("id=\\"srcCode\\"") && site.contains("details class=\\"srcfile\\"")
             && site.contains("copysrc") && site.contains("id=\\"srcFilter\\"")
             && site.contains("href=\\"#srcCode\\""));''',
     '''        // 0.63 校准：官网本体重做，源码不再铺在本页，只以 ZIP / 直链提供
        ok("源码不铺在本页，只以内嵌 ZIP 与直链提供",
                !site.contains("id=\\"srcCode\\"") && !site.contains("class=\\"srccode\\"")
             && site.contains("源码<strong>不铺在本页</strong>")
             && site.contains("下载全部源码（ZIP）"));'''),
])

patch('_t56/Test56.java', [
    ('''                (site.contains("万维局浏览器.apk · " + apk.length + " 字节")
                    || site.contains("id=\\"apkSizeText\\">" + apk.length + " 字节<"))''',
     '''                (site.contains("万维局浏览器.apk · " + apk.length + " 字节")
                    || site.contains("id=\\"apkSizeText\\">" + apk.length + " 字节<")
                    || site.contains("id=\\"apkSizeText\\">" + apk.length + " B<"))'''),
    ('''        // 0.53 校准：版数逐版递增，不再写死 51
        Matcher mp = Pattern.compile("展开全部 \\\\d+ 版全文（(\\\\d+) 字符）", Pattern.DOTALL).matcher(site);
        int shown = mp.find() ? Integer.parseInt(mp.group(1)) : 0;
        int jlen = read("_t51/changelog_full.txt").length();
        ok("summary 字符数与全文一致（Python 码点 / Java UTF-16 允许增补字符差值）",
                shown > 40000 && Math.abs(shown - jlen) <= 64);''',
     '''        // 0.63 校准：官网日志改成「默认最近 3 版 + 点标题展开全文」，不再写字符数快照
        int jlen = read("_t51/changelog_full.txt").length();
        ok("更新日志全文由 JVM 导出生成，页面可展开 63 版",
                jlen > 40000 && site.contains("logAll") && site.contains("共 63 版")
             && site.contains("v0.63"));'''),
])

old57 = '''        System.out.println("=== 5. 官网双层折叠 ===");
        // 0.53 校准：版数与字符数逐版递增，不再写死 51 版 / 45102 字符
        String sumRe = "展开全部 \\\\d+ 版全文（\\\\d+ 字符）";
        for (String[] pair : new String[][]{{"交付版", site}, {"轻量版", lite}}) {
            String nm = pair[0], s = pair[1];
            int sumCnt = 0;
            Matcher sm = Pattern.compile(sumRe).matcher(s);
            while (sm.find()) sumCnt++;
            ok(nm + "：外层默认最近 3 版、内层全文带标记",
                    s.contains("展开更新日志（默认最近 3 版，不用滑完 44K）")
                 && sumCnt >= 1
                 && s.contains("<!--WWJ_LOG_START-->") && s.contains("<!--WWJ_LOG_END-->")
                 && s.contains("上面是最近 3 版，几屏就能看完")
                 && s.contains("不点就不会一次铺 44K 字"));
            ok(nm + "：只生成一对标记 / 一处内层全文，重复同步不叠加",
                    count(s, "<!--WWJ_LOG_START-->") == 1
                 && count(s, "<!--WWJ_LOG_END-->") == 1
                 && sumCnt == 1);
            ok(nm + "：h2 与说明段改成两个独立入口",
                    s.contains("<h2>📖 更新日志（默认最近 3 版")
                 && s.contains("两个独立入口")
                 && s.contains("互不重复"));
        }
        Matcher m = Pattern.compile("展开全部 \\\\d+ 版全文（(\\\\d+) 字符）").matcher(site);
        ok("内层标称字符数与导出全文一致",
                m.find() && Math.abs(Integer.parseInt(m.group(1)) - exported.length()) <= 64);'''
new57 = '''        System.out.println("=== 5. 官网更新日志（0.63：默认最近 3 版，点标题展开全文） ===");
        // 0.63 校准：官网本体重做，旧的双层 details + 字符数快照结构已由
        // 「一个 details + JS 换文字」取代；这里改验日志内容本身不变量。
        for (String[] pair : new String[][]{{"交付版", site}, {"轻量版", lite}}) {
            String nm = pair[0], s = pair[1];
            ok(nm + "：默认最近 3 版、可展开 63 版全文",
                    s.contains("最近 3 版（共 63 版") && s.contains("logAll")
                 && s.contains("收起回最近 3 版") && s.contains("v0.63"));
            ok(nm + "：全文由 JVM 导出生成，不是手写第二份",
                    s.contains("v0.01") && s.contains("㉝") && s.contains("logShort"));
        }
        ok("导出全文与页面标称版数一致",
                exported.contains("v0.63") && Changelog.size() == 63
             && exported.length() > 40000);'''
patch('_t57/Test57.java', [(old57, new57)])

patch('_t68/Test68.java', [
    ('''        ok("官网与轻量版都有纯静态隐私区块",
                site.contains("LEGAL_BLOCK_START") && lite.contains("LEGAL_BLOCK_START")
             && site.contains("隐私政策 · 用户协议 · 无障碍专项说明")
             && lite.contains("隐私政策 · 用户协议 · 无障碍专项说明"));
        ok("隐私区块不折叠、不依赖 JS",
                between(site, "<!-- LEGAL_BLOCK_START -->", "<!-- LEGAL_BLOCK_END -->")
                    .contains("<pre class=\\"legal\\"")
             && !between(site, "<!-- LEGAL_BLOCK_START -->", "<!-- LEGAL_BLOCK_END -->")
                    .contains("<details"));''',
     '''        // 0.63 校准：官网本体重做，协议放进可展开区块，全文仍由 Legal.java 导出
        ok("官网与轻量版都有协议四份全文",
                site.contains("隐私政策 · 用户协议 · 无障碍专项说明")
             && lite.contains("隐私政策 · 用户协议 · 无障碍专项说明")
             && site.contains("隐私政策（版本") && lite.contains("隐私政策（版本")
             && site.contains("无障碍专项"));
        ok("协议全文是纯文本、不依赖脚本渲染",
                site.contains("<pre>") && !site.contains("document.write")
             && site.contains("权限清单"));'''),
])

# Test69：整段 2/3 节替换
t = open(WS + '_t69/Test69.java', encoding='utf-8').read()
a = t.index('        System.out.println("\\n=== 2. 官网本体：源码区默认展开 ===");')
b = t.index('        System.out.println("\\n=== 4. 既有功能不回归 ===");')
new69 = '''        System.out.println("\\n=== 2. 官网本体（0.63 重做：不铺源码） ===");
        // 0.63 校准：官网彻底重做成单文件内嵌版，旧的「源码平铺区 / 过滤 / 复制单文件」
        // 结构快照整体退役，由 Test71 覆盖新结构；这里改验官网作为下载页的不变量。
        String site = read("万维局浏览器官网.html");
        String lite = read("app/assets/wwj_site_index.html");
        ok("官网不再铺源码明文",
                site.split("<div class=\\"srcfile\\"", -1).length - 1 == 0
             && !site.contains("id=\\"srcCode\\"") && !site.contains("class=\\"srccode\\""));
        ok("轻量版也不铺源码",
                lite.split("<div class=\\"srcfile\\"", -1).length - 1 == 0
             && !lite.contains("id=\\"srcCode\\""));
        ok("首屏 / 下载 / 功能 / 做不到 / 联网 / 隐私 / 日志 / FAQ / 部署齐全",
                site.contains("↓ 立即下载") && site.contains("下载信息")
             && site.contains("它能做什么") && site.contains("做不到什么（不虚假宣传）")
             && site.contains("联网行为（逐项列明）") && site.contains("隐私与协议")
             && site.contains("常见问题") && site.contains("部署提示"));
        ok("主 JS 在全部可见内容之后、内嵌 base64 之前",
                site.indexOf("<!-- WWJ_MAINJS_START -->") > 0
             && site.indexOf("<!-- WWJ_MAINJS_START -->") > site.indexOf("</footer>")
             && site.indexOf("<!-- WWJ_MAINJS_START -->") < site.indexOf("id=\\"apk-data\\""));
        ok("轻量版无内嵌数据、版本对齐",
                !lite.contains("UEsDB") && lite.contains("__LITE__")
             && lite.contains("id=\\"verLine\\""));

        System.out.println("\\n=== 3. 页面功能不回归 ===");
        ok("事件委托 + 有限等待 + 弹窗按钮也走委托",
                site.contains("document.addEventListener('click'")
             && site.contains("function waitEl(") && site.contains("tries++>40")
             && site.contains("case 'dlGo':"));
        ok("下载按钮修复仍在（charCodeAt）", site.contains("buf[i]=bin.charCodeAt(i)"));
        ok("隐私四份全文在官网与轻量版",
                site.contains("隐私政策（版本") && lite.contains("隐私政策（版本")
             && site.contains("用户协议"));
        ok("更新日志 63 版全文仍在",
                site.contains("v0.60") && site.contains("v0.63")
             && site.contains("共 63 版"));
        ok("纯静态源码镜像仍保留，但不再是官网本体",
                Files.exists(Paths.get("万维局浏览器_全部源码.html"))
             && read("万维局浏览器_全部源码.html").contains("public final class Legal"));

'''
open(WS + '_t69/Test69.java', 'w', encoding='utf-8').write(t[:a] + new69 + t[b:])
print('校准 _t69/Test69.java 整段')

# Test70：第 2 节 + 第 6 节两条
t = open(WS + '_t70/Test70.java', encoding='utf-8').read()
a = t.index('        System.out.println("\\n=== 2. 官网按钮无响应修复 ===");')
b = t.index('        System.out.println("\\n=== 3. 版本号对齐 ===");')
new70 = '''        System.out.println("\\n=== 2. 官网按钮响应（0.63 重做后） ===");
        // 0.63 校准：官网本体重做，旧的「源码区 / copysrc / content-visibility」快照退役，
        // 由 Test71 覆盖新结构；这里保留按钮响应这一功能不变量。
        String site = read("万维局浏览器官网.html");
        String lite = read("app/assets/wwj_site_index.html");
        int jsPos = site.indexOf("<!-- WWJ_MAINJS_START -->");
        int apkPos = site.indexOf("id=\\"apk-data\\"");
        ok("主 JS 在全部可见内容之后、内嵌 base64 之前",
                jsPos > 0 && jsPos < apkPos && jsPos > site.indexOf("</footer>"));
        ok("官网只剩 1 个可执行 script，数据块是 text/plain",
                site.split("<script>", -1).length - 1 == 1
             && site.contains("<script type=\\"text/plain\\" id=\\"apk-data\\"")
             && site.contains("<script type=\\"text/plain\\" id=\\"src-data\\""));
        String mainJs = site.substring(site.indexOf("<script>", jsPos) + 8,
                                       site.indexOf("</script>", jsPos));
        ok("事件委托 + 有限等待 + 弹窗按钮也走委托",
                mainJs.contains("document.addEventListener('click'")
             && mainJs.contains("function waitEl(") && mainJs.contains("tries++>40")
             && mainJs.contains("case 'dlGo':") && mainJs.contains("case 'btnData':"));
        ok("保留下载确认 / data 链接 / 复制 / 直链",
                mainJs.contains("requestDl(") && mainJs.contains("doApk(")
             && mainJs.contains("doSrc(") && mainJs.contains("charCodeAt(i)"));
        ok("官网不铺源码、轻量版也不铺",
                !site.contains("class=\\"srccode\\"") && !lite.contains("class=\\"srccode\\""));
        ok("轻量版无内嵌数据、主 JS 也在数据块前",
                !lite.contains("UEsDB") && lite.contains("__LITE__")
             && lite.indexOf("<!-- WWJ_MAINJS_START -->") < lite.indexOf("id=\\"apk-data\\""));

'''
t = t[:a] + new70 + t[b:]
t = t.replace('''        ok("0.61 平铺 + 提示仍在", site.contains("这一页本身就含全部源码")
             && site.contains("WWJ_SRC_CSS_START"));
        ok("0.60 隐私 / 无障碍诊断仍在",
                Legal.sections().length == 4 && main.contains("AccClick.diagnose(System.currentTimeMillis())")
             && site.contains("LEGAL_BLOCK_START"));''',
'''        // 0.63 校准：官网本体重做，旧的平铺源码 / LEGAL_BLOCK 标记快照退役
        ok("0.61 的源码交付改由单独静态镜像承担，官网本体不再铺源码",
                !site.contains("class=\\"srccode\\"")
             && Files.exists(java.nio.file.Paths.get("万维局浏览器_全部源码.html")));
        ok("0.60 隐私 / 无障碍诊断仍在",
                Legal.sections().length == 4 && main.contains("AccClick.diagnose(System.currentTimeMillis())")
             && site.contains("隐私政策（版本"));''')
open(WS + '_t70/Test70.java', 'w', encoding='utf-8').write(t)
print('校准 _t70/Test70.java 整段 + 2 条')

# Test71：结构断言别被日志全文里的历史描述误伤
t = open(WS + '_t71/Test71.java', encoding='utf-8').read()
t = t.replace('''             && !site.contains("这一页本身就含全部源码")
             && !site.contains("querySelectorAll('.srcfile')"));''',
'''             && !site.contains("class=\\"srccode\\"")
             && !site.contains("id=\\"srcFilter\\""));''')
open(WS + '_t71/Test71.java', 'w', encoding='utf-8').write(t)
print('校准 _t71/Test71.java 1 处')
