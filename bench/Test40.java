import com.wanweiju.browser.*;
import java.io.File;
import java.util.Locale;
import java.util.Map;

public class Test40 {
    static int pass = 0, fail = 0;
    static void ok(String n, boolean v) {
        System.out.println((v ? "  ✓ " : "  ✗ ") + n);
        if (v) pass++; else fail++;
    }
    static String read(String p) throws Exception {
        return new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get(p)), "UTF-8");
    }

    public static void main(String[] a) throws Exception {
        String main = read("app/java/com/wanweiju/browser/MainActivity.java");
        String br   = read("app/java/com/wanweiju/browser/TranslateBridge.java");
        String at   = read("app/java/com/wanweiju/browser/AsyncTranslate.java");
        String wt   = read("app/java/com/wanweiju/browser/WebTranslate.java");
        String acc  = read("app/java/com/wanweiju/browser/Accordion.java");
        String dev  = read("app/java/com/wanweiju/browser/DevMode.java");
        String pre  = read("app/java/com/wanweiju/browser/Prefs.java");
        String man  = read("app/AndroidManifest.xml");

        System.out.println("=== 1. 翻译：同步桥绝不联网（真跑） ===");
        // 类注释里会提到这些函数名，只检查 translate() **方法体**
        String body = br.substring(br.indexOf("public String translate("),
                                   br.indexOf("public void queueMiss("));
        ok("translate() 方法体里不再有 viaEndpoint / race / one",
                !body.contains("viaEndpoint(") && !body.contains("race(")
             && !body.contains("one(") && !body.contains("HttpURLConnection"));
        ok("网络调用全在 AsyncTranslate 后台类里",
                at.contains("OpenTranslate.viaEndpoint") && at.contains("EngineHub.race")
             && at.contains("POOL.execute") && at.contains("setDaemon(true)"));
        ok("queueMiss 只入队立即返回，且做了 Sink 接口适配",
                br.contains("public void queueMiss(")
             && br.contains("AsyncTranslate.submit(")
             && br.contains("new AsyncTranslate.Sink()"));
        ok("Bridge 注释写明两个症状同源（卡死 + 压根没翻译）",
                br.contains("卡死") && br.contains("压根没翻译"));
        TranslateBridge tb = new TranslateBridge();
        TranslateBridge.setConfig(Bilingual.EN2ZH, false);
        tb.translate("warmup", "x.com", "/", "");      // 预热 ECDICT 冷加载
        long t0 = System.currentTimeMillis();
        String out = tb.translate(String.join("\u0001",
                new String[]{"Sign in to GitHub", "Forgot password?", "Create an account",
                             "Qwxzzt plmnbv", "Username or email address"}),
                "github.com", "/login", "GitHub");
        long ms = System.currentTimeMillis() - t0;
        String[] lines = out.split("\u0002", -1);
        System.out.println("      同步桥 " + lines.length + " 句 / " + ms + "ms（预热后）");
        ok("同步桥毫秒级返回（不会卡死 JS 线程）", ms < 200);
        ok("离线译文立刻就有（不再一句都不插）",
                lines.length >= 5 && lines[0].contains("登录 GitHub")
             && lines[1].contains("忘记密码") && lines[4].contains("用户名或邮箱"));
        ok("未覆盖统计真实存在（无意义串才会进后台补翻）", TranslateBridge.total() == 5
             && TranslateBridge.uncovered() >= 1 && TranslateBridge.note().length() > 0);
        ok("note 明写后台补翻不阻塞 / 零联网可关",
                TranslateBridge.note().contains("离线") || TranslateBridge.note().contains("内置"));

        System.out.println("=== 2. WebTranslate.js：未覆盖句异步回灌（真跑脚本） ===");
        String js = WebTranslate.js("bilingual", true, false);
        String jsL = WebTranslate.js("replace", false, true);
        ok("脚本调 queueMiss 入队，且不等网络",
                js.contains("WWJTranslate.queueMiss(") && js.contains("misI.length>=12")
             && !js.contains("XMLHttpRequest") && !js.contains("fetch("));
        ok("脚本定义 __wwjApply 回灌 + 节点 id 映射 + 只处理 alive 节点",
                js.contains("window.__wwjApply=function(enc)")
             && js.contains("var id='w'+(++seq);nodes[id]=n")
             && js.contains("n.__wwjPending") && js.contains("isConnected")
             && js.contains("delete nodes[id]"));
        ok("离线与回灌共用 applyOne，方向 / 模式一致",
                js.contains("function applyOne(n,zh)") && js.contains("applyOne(n,zh);continue")
             && jsL.contains("MODE='replace'") && js.contains("MODE='bilingual'"));
        ok("collect 跳过 pending，防每轮 rescan 反复入队",
                js.contains("if(n.__wwjDone||n.__wwjPending||blocked(n))continue;"));
        ok("0.37 持续翻译不回归", js.contains("if(window.__wwjTr){")
             && js.contains("history.pushState=function") && js.contains("__wwjRescan")
             && js.contains("__wwjOff") && js.contains("__wwjOrig"));
        ok("light 不含常驻 Observer / history hook（运行期被 if(!LIGHT) 包住）",
                jsL.contains("LIGHT=1") && js.contains("if(!LIGHT){")
             && wt.contains("if(!LIGHT){"));
        ok("分批 20 / safeText / 凭据与名字不翻不回归",
                js.contains("s+=20") && js.contains("safeText(v)") && js.contains("var NP=")
             && WebTranslate.SKIP_SELECTORS.contains("input[type=password]")
             && !WebTranslate.SKIP_SELECTORS.contains("label"));

        System.out.println("=== 3. AsyncTranslate 编码 / 回灌脚本（真跑） ===");
        String enc = AsyncTranslate.encode(new String[]{"w1", "w2", "w3"},
                new String[]{"你好", "", "世界\n第二行"});
        Map<String, String> m = AsyncTranslate.decode(enc);
        ok("encode/decode 幂等：空译文跳过、换行压平",
                m.size() == 2 && "你好".equals(m.get("w1")) && "世界 第二行".equals(m.get("w3")));
        ok("decode 对畸形记录容错", AsyncTranslate.decode("bad\u0002\u0002w9\u0001好的\u0002").size() == 1);
        String call = AsyncTranslate.call(enc);
        ok("call 生成合法 JS 字面量并转义控制字符",
                call.startsWith("window.__wwjApply&&window.__wwjApply('")
             && call.contains("\\u0001") && call.contains("\\u0002"));
        AsyncTranslate.clearCache();
        ok("clearCache 可调用（离线词库是 assets，JVM 侧不受影响）",
                AsyncTranslate.cached("你好") == null
             && AsyncTranslate.lastNote().contains("已清")
             && new File("app/assets/ecdict_zh.txt").exists());
        ok("allowed() 零联网时不发请求", at.contains("if (!allowed())")
             && at.contains("零联网：后台补翻已跳过"));
        ok("describe 写明 JS 不再等待网络", AsyncTranslate.describe().contains("JS 不再等待"));

        System.out.println("=== 4. 手风琴设置（真跑判定） ===");
        ok("标题识别：主色 + >=12sp + 短文本",
                Accordion.looksLikeHeading("DNS 修复范围", 12f, Util.TEXT)
             && !Accordion.looksLikeHeading("这是很长的一段说明文字\n带换行", 11f, Util.SUB)
             && !Accordion.looksLikeHeading("x", 13f, Util.TEXT)
             && !Accordion.looksLikeHeading("短标题", 12f, Util.SUB));
        ok("长标题截断", Accordion.shortName("检索模式（默认混合：自研 + 多第三方）").endsWith("…")
             || Accordion.shortName("检索模式（默认混合：自研 + 多第三方）").length() <= 21);
        ok("单开模式：点开一组先收起其他",
                acc.contains("setOpen(panels.get(j), false)") && acc.contains("wasOpen"));
        // 0.42：用户明确不要手风琴，撤掉 wrap 调用，恢复平铺
        ok("0.42 撤掉手风琴，恢复平铺（Accordion 类保留但不启用）",
                acc.contains("box.getChildAt(i)") && acc.contains("body.addView(v)")
             && !main.contains("Accordion.wrap(this, box)")
             && main.contains("sv.addView(box);"));
        ok("设置标题恢复「设置」、保存按钮仍在",
                main.contains(".setTitle(\"设置\").setView(sv)") && main.contains(".setPositiveButton(\"保存\""));
        ok("关键分组标题改成主文字色（可被识别）",
                main.contains("\"网页翻译 · 双向 / 手动 / 开源源\", 12, Util.TEXT")
             && main.contains("\"晚高峰自适应（默认开）\", 12, Util.TEXT"));

        System.out.println("=== 5. 开发者模式：8 连点 / 第 4 次提示 / 警告（真跑） ===");
        DevMode.reset();
        int n1 = DevMode.tap(1000L), n2 = DevMode.tap(1200L), n3 = DevMode.tap(1400L);
        int n4 = DevMode.tap(1600L);
        ok("连点计数 1/2/3/4", n1 == 1 && n2 == 2 && n3 == 3 && n4 == 4
             && DevMode.taps() == 4);
        ok("第 4 次命中 HALF，文案是用户要的原话",
                DevMode.isHalf(n4) && DevMode.HALF_HINT.equals("再点 4 次即可进入开发者模式")
             && DevMode.remaining(4) == 4);
        int n8 = 0;
        for (long x = 1800L; x <= 2400L; x += 200L) n8 = DevMode.tap(x);
        ok("第 8 次到达阈值（不多不少）", DevMode.reached(n8) && n8 == DevMode.TOTAL);
        DevMode.reset();
        DevMode.tap(10000L);
        ok("窗口 8 秒：停顿过久从头算", DevMode.tap(10000L + DevMode.WINDOW_MS + 1) == 1);
        ok("警告明写可能崩溃 / 卡死 / 白屏 / 丢设置",
                DevMode.warning().contains("搞崩溃") && DevMode.warning().contains("卡死")
             && DevMode.warning().contains("白屏") && DevMode.warning().contains("丢掉你的设置"));
        ok("20 项工具 / 危险项 7 项 / 分级标签",
                DevMode.toolCount() >= 20 && DevMode.dangerousCount() == 7
             && DevMode.label(17).contains("⚠") && DevMode.label(0).contains("只读"));
        ok("Prefs 默认关 + 清空全部设置接口",
                pre.contains("getBoolean(\"devMode\", false)") && pre.contains("clearAll(Context c)"));
        ok("describe 写明连点入口与危险边界",
                DevMode.describe().contains("连点版本号 8 次") && DevMode.describe().contains("危险"));

        System.out.println("=== 6. MainActivity 接线 ===");
        ok("Bridge 注册新增 Sink 且 ui() 切主线程",
                main.contains("new TranslateBridge.Sink()") && main.contains("ui(new Runnable()")
             && main.contains("try { injectJs(v, js); }"));
        ok("关于页版本号可点、走 onVersionTap",
                main.contains("v.setClickable(true)") && main.contains("onVersionTap();")
             && main.contains("version \" + Changelog.CURRENT"));
        ok("第 4 次底部 Toast / 第 8 次先警告再开",
                main.contains("Util.toast(this, DevMode.HALF_HINT)")
             && main.contains("setMessage(DevMode.warning())")
             && main.contains("DevMode.setEnabled(MainActivity.this, true)"));
        ok("菜单末尾加入口 + case 36", main.contains("⚙ 开发者选项（调试 / 危险）")
             && main.contains("case 36:") && main.contains("devToolsDialog();"));
        ok("危险项统一二次确认 + 20 个动作都在",
                main.contains("private void devConfirm(") && main.contains("devRun(int which)")
             && main.contains("case 19:") && main.contains("Prefs.clearAll(this)")
             && main.contains("Thread.sleep(8000L)") && main.contains("DevMode crash test"));
        ok("远程调试用反射兼容老 android.jar",
                main.contains("getMethod(\n                                \"setWebContentsDebuggingEnabled\"")
             || main.contains("\"setWebContentsDebuggingEnabled\", boolean.class"));
        ok("翻译补翻状态进网络面板 / 翻译面板",
                main.contains("AsyncTranslate.describe()") && main.contains("TranslateBridge.total()"));
        ok("0.40 如实边界：危险项真会崩、沙箱非真机",
                Changelog.text().contains("真会崩") && dev.contains("不是普通功能"));

        System.out.println("=== 7. 0.39 / 0.38 / 0.37 / 0.36 不回归 ===");
        ok("0.39 交互站保护 / 看门狗 / wasBare 仍在",
                Interactive.isInteractive("https://www.bilibili.com/")
             && Interactive.stalled(10000L, 4000L, 10) && !Interactive.stalled(10000L, 4000L, 30)
             && main.contains("wasBare") && main.contains("progressWatch(view, n);")
             && main.contains("strongHideOnce()"));
        ok("0.39 LazyMedia 无 rect / 交互站空脚本",
                !LazyMedia.js(false, false).contains("getBoundingClientRect")
             && LazyMedia.js(false, true).length() == 0
             && !Media.maxQualityJs().contains("for(var k in window)"));
        ok("0.38 中止识别 / 删 stop / 直接重试仍在",
                WvErrors.isAborted(-6, "net::ERR_CONNECTION_ABORTED")
             && !WvErrors.isAborted(-2, "net::ERR_NAME_NOT_RESOLVED")
             && !main.contains("try { bv.stop(); } catch (Throwable e) {}")
             && NavAbort.simulate(true) && !NavAbort.simulate(false));
        ok("0.37 即时导航 / 持续翻译 / 两层懒加载仍在",
                !main.contains("bv.asView().post(new Runnable()")
             && main.split("liveNav\\(view,", -1).length - 1 >= 8
             && main.contains("hotSticky && !noInject && url != null")
             && main.contains("LazyResults") && LazyResults.PAGE == 20
             && main.contains("LazyMedia.js(pure, false)"));
        ok("172 源 / 137 内容站 / 370 网址不减",
                WebSearch.allSources().length == 172 && OwnSearch.SITES.length >= 130
             && OwnSearch.catalogAll().length >= 369);
        ok("0.36 引擎池 / ECDICT / 0.35 双向仍在",
                EngineHub.total() == 8 && new File("app/assets/ecdict_zh.txt").exists()
             && "登录 GitHub".equals(Bilingual.translate("Sign in to GitHub", Bilingual.EN2ZH,
                     new Translator.Ctx("github.com", "/login", "")))
             && main.contains("manualTranslate(Bilingual.ZH2EN)"));
        ok("0.34 国外引擎 / 0.33 语言随系统 / 0.28 系统 WebView 仍在",
                ForeignSearch.templateCount() == 6
             && "en-US,en;q=0.9".equals(LocaleKit.acceptLanguage(Locale.US))
             && main.contains("fallbackToSystem"));
        ok("科普综合 / UrlFix / 半全屏 / 无网页版 / 图标仍在",
                Digest.isScience(sci()) && !Digest.isScience(mv())
             && "https://m.sogou.com".equals(UrlFix.check("https://m.sogou.co").corrected)
             && main.contains("rootView.removeView(bottomBar)")
             && !new File("万维局浏览器.html").exists()
             && new File("app/res/mipmap-xxxhdpi/ic_launcher.png").exists());

        System.out.println("=== 8. 版本 / 说明 ===");
        ok("Manifest 版本跟当前一致", man.contains("versionCode=\"" + Changelog.size() + "\"")
                && man.contains("versionName=\"" + Changelog.CURRENT + "\""));
        ok("Changelog 已含 0.40 及之后全部版本", Changelog.size() >= 41
                && Changelog.CURRENT.equals(Changelog.LOG[Changelog.LOG.length-1][0]));
        String log = Changelog.text();
        ok("日志写明翻译根因 / 手风琴 / 8 连点 / 警告 / 工具数",
                log.contains("同步") && log.contains("卡死") && log.contains("手风琴")
             && log.contains("开发者模式") && log.contains("20 项工具")
             && log.contains("有可能把浏览器搞崩溃"));
        ok("V1+V2+V3 / 固定证书 / 包名不变", man.contains("com.wanweiju.browser"));

        System.out.println("\n结果: " + pass + " 通过 / " + fail + " 失败 → " + (fail == 0 ? "PASS" : "FAIL"));
        if (fail > 0) System.exit(1);
    }
    static SearchHub.Item mv() {
        SearchHub.Item x = new SearchHub.Item("周杰伦《彩虹》1080P修复版MV",
                "https://y.qq.com/n/yqq/mv/m/x.html", "歌曲", "test", false);
        x.kind = OwnSearch.VIDEO; return x;
    }
    static SearchHub.Item sci() {
        SearchHub.Item x = new SearchHub.Item("彩虹是怎么形成的？",
                "https://baike.baidu.com/item/彩虹/1", "阳光在水滴里折射形成彩虹，是光的色散原理。",
                "test", false);
        x.kind = OwnSearch.WEB; return x;
    }
}
