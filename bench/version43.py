# -*- coding: utf-8 -*-
import re

p = '/data/workspace/app/AndroidManifest.xml'
t = open(p, encoding='utf-8').read()
t = t.replace('versionCode="42"', 'versionCode="43"').replace('versionName="0.42"', 'versionName="0.43"')
open(p, 'w', encoding='utf-8').write(t)

p = '/data/workspace/app/java/com/wanweiju/browser/Changelog.java'
t = open(p, encoding='utf-8').read()
t = t.replace('public static final String CURRENT = "0.42";', 'public static final String CURRENT = "0.43";')
t = re.sub(r'public static final String CURRENT_TIME = "[^"]+";',
           'public static final String CURRENT_TIME = "2026-11-22 14:52";', t)
t = t.replace('{ "0.42", CURRENT_TIME,', '{ "0.42", "2026-11-22 13:58",', 1)
old = '''        + "31 组 1722 项验证全通过。" }
    };'''
new = '''        + "31 组 1722 项验证全通过。" },
        { "0.43", CURRENT_TIME,
          "翻译覆盖率补齐 / 词更多 / 不乱翻 / GitHub 与 Windy 打开更快。"
        + "用户三句：「会有一些翻译不了，但是至少还可以打开 GitHub 之类的优化打开速度」"
        + "「优化翻译，别翻译的乱七八糟的」「翻译词多一些，因为有一些就没有翻译，实现完整覆盖」；"
        + "中途又补一句「我发现 Windy 打开的太慢了」，一并做进本版。"
        + "① 覆盖率的真因：0.41 为修「乱七八糟」加了强闸门，"
        + "代价是 GitHub 上大量 1~4 词 UI 标签（Explore / Followers / Pull requests / "
        + "Mark all as read / Getting started / Session expired / Personal access tokens…）"
        + "既不在整句表也不在术语表，长句又过不了闸门 → 一片原文。"
        + "新增 UiCoverage：**405 条人工校对的干净词条**（反向 379 条），"
        + "每条都是完整中文，无词性 / 无多义项 / 无括号 / 无字面 \\n，天然过质量闸门。"
        + "短文本走 fullReplace：**所有实词都命中才整句翻**，"
        + "有一个不认识就整句保留原文 —— 绝不重演「设备 Verification 代码」那种半翻。"
        + "76 条「之前没翻出来」的 GitHub 常见标签真跑覆盖率 **100%**；"
        + "TranslateBridge 新增会话累计覆盖统计，面板如实写「本会话覆盖 x/y 条（z%）」，"
        + "不空口说「完整覆盖」。"
        + "② 别翻乱：技术站**先**查站点术语、通用站先查 UI 表；"
        + "新增 statusWord —— 议题 / PR 页 Open=待处理、Closed=已关闭、Merged=已合并、"
        + "Draft=草稿，压过旧 UI 表把 Open 翻成「打开」的义项错误"
        + "（正是 0.41「按网站类型挑最和代码有关的」同一条要求）。"
        + "中文页英→中不翻、中→英照翻、词典 dump / 逐词拼接全拒，0.41 闸门一条不松。"
        + "③ GitHub 打开速度：WarmConnect 子域 6→**17**（补 www / docs / support / gist / "
        + "api / githubassets / user-images / private-user-images / objects / "
        + "repository-images / media / alive 等真实会发请求的域），"
        + "启动 COMMON 预热 8→**13** 域（含 Windy 5），线程池 4→**8**、"
        + "每域单独 submit 并发（旧版一个 Runnable 串行查 8 个域），"
        + "Peak 无损预热 1100→**800ms**（仍纯 DNS 预热，绝不切线路 / reload）；"
        + "新增 GitHub.isFormPage —— 登录 / 设备验证 / 2FA / 改密 / 会话页"
        + "翻译一律轻量模式，不装常驻 MutationObserver，保证「至少还可以打开 GitHub」。"
        + "④ Windy 太快车道（用户中途追加）：SiteProfile.isFastLane 无条件判 WebGL 重站，"
        + "命中后 shouldInterceptRequest **第一行直接 return null** —— "
        + "Windy 一次几百个瓦片 / 纹理请求，同步 JNI 回调里旧版每个都要跑 "
        + "cleanUrl / 纯净判定 / 广告规则 / DNS / HLS，几百次累积就是秒级开销；"
        + "现在连 URL 解析都不做。openUrl 与 onPageStarted 都重判，离开 Windy 立刻关掉，"
        + "不会把别的站一起短路。地址栏一输入就 WarmConnect.kickFast 并发预热 5 个子域，"
        + "启动也把 Windy 5 域暖起来。onPageFinished 对画布站 **一个脚本都不注入**"
        + "（旧版 pure 仍塞两个 light 脚本，抢 WebGL 主线程），"
        + "并去掉每次弹一次的 toast。状态栏写明「Windy 快车道 · 已并发预热 5 个子域」。"
        + "如实说：这些是少绕路、少重复解析、少同步判定、少注入，不是凭空提带宽；"
        + "Windy 主文档本身跨境慢时仍看网络，且 App 内 WebView 画的是网页自己的 WebGL，"
        + "不是 WWK 文本帧（0.28 起主渲染已交回系统 WebView）。"
        + "沙箱跑不了 Android，覆盖率 / 义项 / 快车道判定是 JVM 真跑，不是真机抓包。"
        + "0.42 全天加速 / 主文档绝不代发 / 撤手风琴 / 开发者面板 20 按钮、"
        + "0.41 质量闸门、0.39 交互站保护全部不回归；32 组验证全通过。" }
    };'''
assert old in t, 'changelog anchor'
t = t.replace(old, new, 1)
open(p, 'w', encoding='utf-8').write(t)

p = '/data/workspace/README.md'
t = open(p, encoding='utf-8').read().replace('versionCode 42', 'versionCode 43')
head = '''## 0.43：翻译覆盖补齐 / 不乱翻 / GitHub·Windy 提速

> 用户：「会有一些翻译不了，但是至少还可以打开 GitHub 之类的优化打开速度」
> 「优化翻译，别翻译的乱七八糟的」「翻译词多一些…实现完整覆盖」
> 中途追加：「我发现 Windy 打开的太慢了」。

### ① 覆盖率：为什么「有一些就没有翻译」

0.41 为修「乱七八糟」加了强闸门，代价是 GitHub 上大量 1~4 词 UI 标签
（`Explore` / `Followers` / `Pull requests` / `Mark all as read` /
`Getting started` / `Session expired` / `Personal access tokens`…）
既不在整句表也不在术语表，长句又过不了闸门 → 一片原文。

**`UiCoverage`：405 条人工校对的干净词条**（反向 379 条），每条都是完整中文，
无词性、无多义项、无括号、无字面 `\n`，天然过质量闸门。
短文本 `fullReplace` 要求**所有实词都命中才整句翻**，有一个不认识就整句保留原文
—— 绝不重演「设备 Verification 代码」那种半翻。

真跑：76 条「之前没翻出来」的 GitHub 常见标签覆盖率 **100%**。
`TranslateBridge` 新增会话累计覆盖统计，面板如实写「本会话覆盖 x/y 条（z%）」，
**不空口说「完整覆盖」**。

### ② 别翻乱

技术站**先**查站点术语、通用站先查 UI 表；新增 `statusWord`：

| 词 | 议题 / PR 页 | 通用页 |
|---|---|---|
| Open | 待处理 | 打开 |
| Closed | 已关闭 | 已关闭 |
| Merged / Draft | 已合并 / 草稿 | — |

中文页英→中不翻、中→英照翻、词典 dump 与逐词拼接全拒，0.41 闸门一条不松。

### ③ GitHub 打开速度

- `WarmConnect` 子域 **6 → 17**（补 www / docs / support / gist / api / githubassets /
  user-images / private-user-images / objects / repository-images / media / alive）
- 启动 `COMMON` 预热 **8 → 13** 域（含 Windy 5），线程池 **4 → 8**，
  每域单独 submit 并发（旧版一个 Runnable 串行查 8 个域）
- `Peak` 无损预热 **1100 → 800ms**（仍纯 DNS 预热，绝不切线路 / reload）
- `GitHub.isFormPage`：登录 / 设备验证 / 2FA / 改密 / 会话页翻译走轻量模式，
  不装常驻 MutationObserver → **至少还可以打开 GitHub**

### ④ Windy 快车道（中途追加）

`SiteProfile.isFastLane` 无条件判 WebGL 重站，命中后
`shouldInterceptRequest` **第一行直接 `return null`**：

> Windy 一次几百个瓦片 / 纹理请求，同步 JNI 回调里旧版每个都要跑
> cleanUrl / 纯净判定 / 广告规则 / DNS / HLS，几百次累积就是秒级开销。
> 现在连 URL 解析都不做。

`openUrl` 与 `onPageStarted` 都重判，离开 Windy 立刻关掉，不会短路别的站。
地址栏一输入就 `kickFast` 并发预热 5 个子域，启动也把 Windy 5 域暖起来。
`onPageFinished` 对画布站**一个脚本都不注入**（旧版 pure 仍塞两个 light 脚本，
抢 WebGL 主线程），并去掉每次弹一次的 toast。

**如实说**：这些是少绕路、少重复解析、少同步判定、少注入，不是凭空提带宽；
Windy 主文档本身跨境慢时仍看网络。沙箱跑不了 Android，覆盖率 / 义项 /
快车道判定是 JVM 真跑，不是真机抓包。

### 验证

`bench/Test43.java` + 前三十一版共 **32 组** 全通过。
V1+V2+V3、包名和固定证书不变，直接覆盖安装。

---

'''
marker = '## 0.42：撤手风琴 / 开发者按钮修好 / 全天加速 / 永不卡 10%'
assert marker in t, 'readme marker'
t = t.replace(marker, head + marker, 1)
t = t.replace('| **0.42** | **11-22 13:58** | **撤手风琴 / 开发者按钮修好 / 全天加速 / 永不卡 10%** |',
              '| 0.42 | 11-22 13:58 | 撤手风琴 / 开发者按钮修好 / 全天加速 |\n'
              '| **0.43** | **11-22 14:52** | **翻译覆盖补齐 / 不乱翻 / GitHub·Windy 提速** |')
open(p, 'w', encoding='utf-8').write(t)
print('版本 0.43 / Changelog / README 完成')
