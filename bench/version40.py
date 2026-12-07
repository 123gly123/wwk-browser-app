# -*- coding: utf-8 -*-
import re
p = '/data/workspace/app/AndroidManifest.xml'
t = open(p, encoding='utf-8').read()
t = t.replace('versionCode="39"', 'versionCode="40"').replace('versionName="0.39"', 'versionName="0.40"')
open(p, 'w', encoding='utf-8').write(t)

p = '/data/workspace/app/java/com/wanweiju/browser/Changelog.java'
t = open(p, encoding='utf-8').read()
t = t.replace('public static final String CURRENT = "0.39";', 'public static final String CURRENT = "0.40";')
t = re.sub(r'public static final String CURRENT_TIME = "[^"]+";',
           'public static final String CURRENT_TIME = "2026-11-22 12:08";', t)
t = t.replace('{ "0.39", CURRENT_TIME,', '{ "0.39", "2026-11-22 01:05",', 1)
old = '''        + "28 组 1586 项验证全通过。" }
    };'''
new = '''        + "28 组 1586 项验证全通过。" },
        { "0.40", CURRENT_TIME,
          "修翻译「压根没翻译还会卡死」；设置改手风琴；新增开发者模式。"
        + "① 翻译两个症状同源，根因在 0.36：@JavascriptInterface 的 translate() 是**同步**方法，"
        + "JS 里 String(WWJTranslate.translate(...)) 会一直等返回值，而 0.36 把"
        + "OpenTranslate.viaEndpoint() / EngineHub.race() 这些网络调用塞了进去（单条 4.2s、"
        + "赛跑等 5s）。页面几百句分十几批，每批同步等网络 → JS 线程钉死 = 「卡死」；"
        + "公共端点国内常不可达返回原文 → 脚本 zh===原文 就 continue，一句都不插 = 「压根没翻译」。"
        + "修法：TranslateBridge.translate() 只跑纯内存离线（0.35 双向 UI 短句表 + 句型模板 + "
        + "Lexicon + 0.36 ECDICT 5.3 万词），毫秒级返回，离线译文**立刻**插进页面；"
        + "新增 AsyncTranslate —— 脚本把未覆盖句子调 queueMiss() 只入队（立即返回，JS 从不等待网络），"
        + "后台 daemon 线程补翻（用户自填端点整批一次 / 内置引擎赛跑整批一次 / LRU 缓存 10 分钟），"
        + "结果用 evaluateJavascript 回灌 window.__wwjApply()；带节点 id 映射、只处理还挂在文档里的"
        + "pending 节点、__wwjOff 时清映射。Bridge 注册新增 Sink，用 ui() 切主线程 + injectJs 兜底。"
        + "脚本同步加了 __wwjDone/__wwjPending 双标记防重复入队、applyOne() 让离线与回灌共用同一套"
        + "插入逻辑（方向 / 替换 / 双语一致）。关掉公共引擎就是零联网，离线译文照样在，不会空白。"
        + "② 设置改成手风琴：新增 Accordion，把 100 多项长列表按标题折成分组，一次只展开一组，"
        + "再点已展开标题可全收起。**不改任何一处 addView、不改保存逻辑** —— 控件只是换父容器，"
        + "checked / 输入都不丢，保存按钮仍读原来的局部变量，零回归风险。"
        + "③ 开发者模式：关于页连点版本号 8 次（8 秒窗口，停顿过久从头算），第 4 次按 Android 习惯"
        + "在底部 Toast「再点 4 次即可进入开发者模式」，之后每次显示剩余次数；第 8 次**不直接开**，"
        + "先弹 DevMode.warning() 明写「有可能把浏览器搞崩溃 / 卡死 / 白屏 / 丢设置」，确认才开。"
        + "面板 20 项工具（6 项只读 / 7 项一般 / 7 项危险），危险项二次确认："
        + "运行时总览、崩溃日志、版本记录、请求耗时、翻译桥状态、网络状态、清搜索/DNS/补翻缓存、"
        + "裸通道重载、GC、强制晚高峰、强制切内核、注入任意 JS、WebView 远程调试（反射兼容老 SDK）、"
        + "主线程阻塞 8 秒 ANR 演练、强制崩溃测日志、清空全部设置、关闭开发者模式。"
        + "菜单末尾加「⚙ 开发者选项」，未开启时点会提示怎么开。"
        + "如实说：开发者模式里的危险项是真会崩 / 真会 ANR / 真会清设置的实验开关，不是摆设；"
        + "沙箱跑不了 Android，逻辑与脚本内容是 JVM 真跑，不是真机 WebView 抓包。"
        + "0.39 交互站保护与进度看门狗、0.38 中止修复、0.37 持续翻译与两层懒加载、"
        + "0.36 引擎池与 ECDICT 全部不回归。" }
    };'''
assert old in t, 'changelog anchor'
t = t.replace(old, new, 1)
open(p, 'w', encoding='utf-8').write(t)

p = '/data/workspace/README.md'
t = open(p, encoding='utf-8').read().replace('versionCode 39', 'versionCode 40')
head = '''## 0.40：翻译不卡死 / 手风琴设置 / 开发者模式

> 用户：「翻译压根就没翻译还会卡死」「设置改为手风琴式」
> 「狂点八次现版本号开启开发者模式……再点到第 4 次的时候，像安卓一样在底部显示，
> 再点 4 次即可进入开发者模式」「开发者模式里面一大堆功能，但是呢，开了有可能会把浏览器搞崩溃要有警告」。

### ① 翻译：两个症状同源

`@JavascriptInterface` 的 `translate()` 是**同步**方法，JS 里
`String(WWJTranslate.translate(...))` 会一直等返回值；0.36 却把
`OpenTranslate.viaEndpoint()` / `EngineHub.race()` 这些**网络调用**塞了进去
（单条 4.2s、赛跑等 5s）。页面几百句分十几批 → 每批同步等网络 → JS 线程钉死 = **卡死**；
公共端点国内常不可达返回原文 → `zh===原文` 就 `continue` → 一句都不插 = **压根没翻译**。

| 层 | 0.40 |
|---|---|
| `TranslateBridge.translate()` | 只跑纯内存离线（UI 短句表 / 句型模板 / Lexicon / ECDICT 5.3 万词），毫秒级返回，译文**立刻**插入 |
| `WebTranslate.js` | 未覆盖句子 `queueMiss()` 只入队立即返回；`__wwjPending` 防重复；`__wwjApply()` 接收回灌 |
| `AsyncTranslate` | daemon 线程整批补翻（自填端点 / 内置引擎赛跑 / LRU 10 分钟），`evaluateJavascript` 回灌 |
| `MainActivity` | Bridge 注册新增 `Sink`，`ui()` 切主线程 + `injectJs` 兜底 |

关掉公共引擎 = 零联网，离线译文照样在，不会空白。

### ② 手风琴设置

`Accordion.wrap()` 把 100 多项长列表按标题折成分组，一次只展开一组。
**不改任何一处 `addView`，不改保存逻辑** —— 控件只是换父容器，
`checked` / 输入都不丢，保存按钮仍读原来的局部变量。

### ③ 开发者模式

关于页连点版本号 8 次（8 秒窗口）；第 4 次底部 Toast「再点 4 次即可进入开发者模式」，
之后显示剩余次数；第 8 次**先弹警告**（明写可能崩溃 / 卡死 / 白屏 / 丢设置）再确认开启。
面板 **20 项工具**，危险项二次确认：运行时总览、崩溃日志、请求耗时、翻译桥状态、
清缓存、裸通道重载、GC、强制晚高峰 / 切内核、注入任意 JS、WebView 远程调试、
ANR 演练、强制崩溃、清空全部设置、关闭开发者模式。菜单末尾也有入口。

**如实说**：危险项是**真会崩 / 真会 ANR / 真会清设置**的实验开关，不是摆设；
沙箱跑不了 Android，逻辑与脚本内容是 JVM 真跑，不是真机 WebView 抓包。

### 验证

`bench/Test40.java` + 前二十八版共 **29 组** 全通过。
V1+V2+V3、包名和固定证书不变，直接覆盖安装。

---

'''
marker = '## 0.39：卡在 10% + B 站点不动'
assert marker in t, 'readme marker'
t = t.replace(marker, head + marker, 1)
t = t.replace('| **0.39** | **11-22 01:05** | **SPA 交互站点得动 / 进度看门狗修卡 10%** |',
              '| 0.39 | 11-22 01:05 | SPA 交互站点得动 / 进度看门狗修卡 10% |\n'
              '| **0.40** | **11-22 12:08** | **翻译不卡死 / 手风琴设置 / 开发者模式** |')
open(p, 'w', encoding='utf-8').write(t)
print('版本 0.40 / Changelog / README 完成')
