# -*- coding: utf-8 -*-
import re
p = '/data/workspace/app/AndroidManifest.xml'
t = open(p, encoding='utf-8').read()
t = t.replace('versionCode="41"', 'versionCode="42"').replace('versionName="0.41"', 'versionName="0.42"')
open(p, 'w', encoding='utf-8').write(t)

p = '/data/workspace/app/java/com/wanweiju/browser/Changelog.java'
t = open(p, encoding='utf-8').read()
t = t.replace('public static final String CURRENT = "0.41";', 'public static final String CURRENT = "0.42";')
t = re.sub(r'public static final String CURRENT_TIME = "[^"]+";',
           'public static final String CURRENT_TIME = "2026-11-22 13:58";', t)
t = t.replace('{ "0.41", CURRENT_TIME,', '{ "0.41", "2026-11-22 12:55",', 1)
old = '''        + "30 组 1680 项验证全通过。" }
    };'''
new = '''        + "30 组 1680 项验证全通过。" },
        { "0.42", CURRENT_TIME,
          "撤手风琴、修开发者面板「没有调试按钮」、GitHub 卡 10% 复发、清 DNS 缓存、全天加速。"
        + "用户四句：「为什么要搞一个设置手风琴？你就不要在设置旁边搞一个口风琴那个按钮」"
        + "「开发者模式这怎么进不去啊？一显示这个就没有调试按钮」"
        + "「GitHub 又进不去了，DNS 缓存你清一清千万不要返回之前的」"
        + "「一定要加速，就连白天也必须要加速，不加速就没法用」。"
        + "① 手风琴是 0.40 我自作主张加的，用户现在明确不要：撤掉 Accordion.wrap 调用，"
        + "恢复原来的平铺长列表，设置里也不留任何手风琴开关 / 说明按钮。"
        + "② 开发者面板截图实证：AlertDialog 同时 setMessage(长说明) + setItems(20 项) 时，"
        + "部分 Android 主题只渲染 message 和底部「关闭面板」，**20 个工具一个都不画**。"
        + "这就是「一显示这个就没有调试按钮」。改成自定义 View：一行说明 + ScrollView 里"
        + "20 个真实 Button（Util.ghost），完全不碰 setItems，按钮一定画得出来；"
        + "panelNote 压成一行，避免又把列表挤没；panelTitle 统一标题。"
        + "③ GitHub 又卡 10% 是三条复发路径叠在一起："
        + "(a) 0.39 的交互站 gate 写成 `hotInteractive && Interactive.isInteractive(url)`，"
        + "用户一旦关掉「交互站保护」，gate 与看门狗（旧版 `if (!hotInteractive) return`）"
        + "**同时失效**；(b) onReceivedError 里仍会 `forceProxyHosts.add(h) + reload()`，"
        + "域名被永久标进代发名单，之后每次导航主文档都走自写 socket；"
        + "(c) peakSlowWatch 在全天加速后白天也会跑，原来会 `add(host) + reload()` 抢切线路。"
        + "再叠 0.39 看门狗两个 bug：onPageStarted 每次都清零 progressSince"
        + "（卡住时 WebView 重复回调同一 URL → 计时永远归零，永不触发）、"
        + "`stallRescued > 0` 只允许救一次。"
        + "修法：**主文档代发全局默认关**（Prefs.mainProxyEnabled 默认 false，"
        + "proxyViaOwnDns 开头直接 return null，交还 WebView 直连拿系统 DNS / 连接复用 / HTTP2，"
        + "这本身就是最快的路）；onReceivedError 与 peakSlowWatch 两处 `forceProxyHosts.add`"
        + "**代码里彻底删除**，改成只清缓存 + 裸通道直接 load / 只做无损 DNS 预热，"
        + "绝不 reload 抢切；onCreate 启动即 `Dns.clear() + forceProxyHosts.clear()`"
        + "（用户「DNS 缓存你清一清」），并记时间戳在网络面板显示；"
        + "交互站 gate 不再依赖开关；看门狗 6→4 秒、不再被 hotInteractive 关掉、"
        + "只在**换 URL** 时重置计时、去重复 post、带 8 秒冷却最多 3 次救援、"
        + "救援时清全部 DNS 缓存与名单、裸通道 6.5 秒定时自复位（防第二次卡住没人管）。"
        + "「千万不要返回之前的」= 没有回退版本，是把会卡住的那条代发老路**彻底掐掉**，"
        + "且不再提供普通设置入口打开它。"
        + "④ 全天加速：Peak 新增 alwaysFast（默认 true），active() 不再只看 19–24 点时钟，"
        + "白天也跑全套**无损**加速 —— DNS 缓存 30 分钟、页面缓存 20 分钟、"
        + "App 层超时自适应、后台任务加载期让路、onPageStarted 全天 WarmConnect 关键子域预解析、"
        + "GitHub 轻加载。加速里**不含**任何主文档代发 / 抢切 reload，"
        + "所以「白天更快」不会把 10% 老毛病带回来。状态栏文案改「全天加速中」。"
        + "如实说：加速是少绕路、少重复解析、少后台抢连接，不是凭空提带宽；"
        + "沙箱跑不了 Android，Peak.active()/stalled() 是 JVM 真跑，不是真机抓包。"
        + "0.41 标准翻译与质量闸门、0.40 异步补翻 / 手风琴类（仅保留类，不再启用）、"
        + "0.39 交互站保护与进度看门狗、0.38 中止修复全部不回归。" }
    };'''
assert old in t, 'changelog anchor'
t = t.replace(old, new, 1)
open(p, 'w', encoding='utf-8').write(t)

p = '/data/workspace/README.md'
t = open(p, encoding='utf-8').read().replace('versionCode 41', 'versionCode 42')
head = '''## 0.42：撤手风琴 / 开发者按钮修好 / 全天加速 / 永不卡 10%

> 用户：「为什么要搞一个设置手风琴？你就不要在设置旁边搞一个口风琴那个按钮」
> 「开发者模式这怎么进不去啊？一显示这个就没有调试按钮」
> 「GitHub 又进不去了，DNS 缓存你清一清千万不要返回之前的」
> 「一定要加速，就连白天也必须要加速，不加速就没法用」。

### ① 撤手风琴

0.40 我自作主张加的，用户现在明确不要：去掉 `Accordion.wrap()` 调用，
恢复原来的平铺长列表，设置里**不留**任何手风琴开关、说明或按钮。
（`Accordion.java` 类保留，不再启用。）

### ② 开发者面板「没有调试按钮」

截图实证：`AlertDialog` 同时 `setMessage(长说明) + setItems(20 项)`，
部分 Android 主题只渲染 message 和底部「关闭面板」，**20 个工具一个都不画**。
改成自定义 View：一行说明 + `ScrollView` 里 20 个真实 `Button`，
完全不碰 `setItems`；`panelNote()` 压成一行，标题统一 `panelTitle()`。

### ③ GitHub 又卡 10%：三条复发路径

| 路径 | 问题 |
|---|---|
| 交互站 gate | 写成 `hotInteractive && ...`，关掉保护时 gate **和**看门狗一起失效 |
| `onReceivedError` | 仍 `forceProxyHosts.add(h) + reload()`，域名永久进代发名单 |
| `peakSlowWatch` | 全天加速后白天也跑，原来会 `add(host) + reload()` 抢切线路 |

再叠 0.39 看门狗两个 bug：`onPageStarted` 每次清零计时（重复回调 → 永不触发）、
`stallRescued > 0` 只准救一次。

**修法**：主文档代发**全局默认关**（`proxyViaOwnDns` 开头直接 `return null`，
交还 WebView 直连拿系统 DNS / 连接复用 / HTTP2 —— 这本就是最快的路）；
两处 `forceProxyHosts.add` **从代码里删除**；`onCreate` 启动即
`Dns.clear() + forceProxyHosts.clear()`；交互站 gate 不再依赖开关；
看门狗 6→4 秒、只在**换 URL** 时重置、带冷却最多 3 次救援、
裸通道 6.5 秒定时自复位。

> 「千万不要返回之前的」= **没有回退版本**，是把会卡住的那条代发老路彻底掐掉，
> 且不再提供普通设置入口打开它。

### ④ 全天加速

`Peak.alwaysFast` 默认 `true`，`active()` 不再只看 19–24 点。
白天也跑全套**无损**加速：DNS 缓存 30 分钟、页面缓存 20 分钟、
App 层超时自适应、加载期后台任务让路、`onPageStarted` 全天
`WarmConnect` 关键子域预解析、GitHub 轻加载。
加速里**不含**任何主文档代发 / 抢切 reload，所以「白天更快」不会把 10% 带回来。

**如实说**：加速是少绕路、少重复解析、少后台抢连接，不是凭空提带宽；
沙箱跑不了 Android，`Peak.active()` / `stalled()` 是 JVM 真跑，不是真机抓包。

### 验证

`bench/Test42.java` + 前三十版共 **31 组** 全通过。
V1+V2+V3、包名和固定证书不变，直接覆盖安装。

---

'''
marker = '## 0.41：标准翻译 / 直接替换原文 / 站点术语'
assert marker in t, 'readme marker'
t = t.replace(marker, head + marker, 1)
t = t.replace('| **0.41** | **11-22 12:55** | **标准翻译 / 直接替换原文 / 站点术语 / 开发者面板修确认** |',
              '| 0.41 | 11-22 12:55 | 标准翻译 / 直接替换原文 / 站点术语 |\n'
              '| **0.42** | **11-22 13:58** | **撤手风琴 / 开发者按钮修好 / 全天加速 / 永不卡 10%** |')
open(p, 'w', encoding='utf-8').write(t)
print('版本 0.42 / Changelog / README 完成')
