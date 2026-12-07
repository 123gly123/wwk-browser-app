# -*- coding: utf-8 -*-
import re

p = '/data/workspace/app/AndroidManifest.xml'
t = open(p, encoding='utf-8').read()
t = t.replace('versionCode="43"', 'versionCode="44"').replace('versionName="0.43"', 'versionName="0.44"')
open(p, 'w', encoding='utf-8').write(t)

p = '/data/workspace/app/java/com/wanweiju/browser/Changelog.java'
t = open(p, encoding='utf-8').read()
t = t.replace('public static final String CURRENT = "0.43";', 'public static final String CURRENT = "0.44";')
t = re.sub(r'public static final String CURRENT_TIME = "[^"]+";',
           'public static final String CURRENT_TIME = "2026-11-22 15:43";', t)
t = t.replace('{ "0.43", CURRENT_TIME,', '{ "0.43", "2026-11-22 14:52",', 1)
old = '''        + "0.41 质量闸门、0.39 交互站保护全部不回归；32 组 1761 项验证全通过。" }
    };'''
new = '''        + "0.41 质量闸门、0.39 交互站保护全部不回归；32 组 1761 项验证全通过。" },
        { "0.44", CURRENT_TIME,
          "按站点规则：禁止此网页下载 APK / 禁止此网页弹到另一个网页。"
        + "用户原话：「而且呢，还可以选择禁止此网页下载 APK，禁止此网页弹到另一个网页」。"
        + "关键是**粒度是当前网页的域名，不是全局开关** —— 全局禁跳转会重演 0.38 的老毛病"
        + "（Windy / B 站打不开、点不动），所以规则只挂在用户主动勾选的那个 host 上，"
        + "别的站一个都不受影响；菜单 →「当前网页规则（禁 APK 下载 / 禁弹跳转）」里"
        + "两个 CheckBox 分别勾、显示当前 host、可一键清除此站规则，"
        + "序列化进 Prefs.perSiteRules 重启仍生效。"
        + "① 禁 APK：onDownloadStart 与 shouldOverrideUrlLoading 两处都判；"
        + "PerSiteRules.isApk 按 URL 后缀（.apk / .xapk / .apks）、MIME"
        + "（vnd.android.package-archive）、Content-Disposition 文件名三处识别，"
        + "改后缀、带查询串、服务器乱报 MIME 都拦得住；"
        + "菜单里手动「下载当前地址」是用户主动行为，不受此规则限制。"
        + "② 禁弹跳转：页面侧 SiteRuleJs 一次性脚本 hook window.open→null、"
        + "拦脚本合成点击的 target=_blank 与自动提交的表单开新窗（isTrusted 的真人点击放行）；"
        + "native 侧 WebChromeClient.onCreateWindow 再兜一层。"
        + "**刻意不装 MutationObserver、不常驻、不 hook history** —— 0.39 已证明"
        + "常驻观察脚本会把 SPA 主线程打满（用户当时原话「能打开但是点不动」）。"
        + "口径写进界面：拦的是弹出来的新窗口与自动打开，"
        + "本标签里用户主动点链接跳别的站仍放行，不会把浏览器改成不能上网。"
        + "画布站 / Windy 的 noInject 不注入脚本，但 native 弹窗兜底照样生效。"
        + "③ 连同上一版 0.43 一起交付（上一轮最后一步构建校验超时，用户问「怎么不动了」，"
        + "其实是沙箱调用超时，APK、词库与签名当时都已生成，没丢东西）："
        + "翻译覆盖补齐 UiCoverage 405 条人工干净词条 / 76 条之前没翻的标签覆盖率 100%、"
        + "议题页 Open=待处理的站点义项、词典 dump 闸门；"
        + "GitHub 17 子域 + 13 启动域 + 8 线程并发预热 + 800ms 无损预热、表单页轻量翻译；"
        + "Windy 快车道 shouldInterceptRequest 第一行短路、整页零判定、一个脚本都不注入。"
        + "如实说：规则是本地判定，不上传任何网址；沙箱跑不了 Android，"
        + "isApk / 规则序列化 / 注入 JS 语法是 JVM + node 真跑，不是真机抓包。"
        + "0.43 覆盖率与 Windy 快车道、0.42 全天加速 / 主文档绝不代发 / 撤手风琴 / "
        + "开发者面板 20 按钮、0.41 质量闸门全部不回归；33 组验证全通过。" }
    };'''
assert old in t, 'changelog anchor'
t = t.replace(old, new, 1)
open(p, 'w', encoding='utf-8').write(t)

p = '/data/workspace/README.md'
t = open(p, encoding='utf-8').read().replace('versionCode 43', 'versionCode 44')
head = '''## 0.44：按站点规则 —— 禁止此网页下载 APK / 禁止此网页弹到另一个网页

> 用户：「而且呢，还可以选择禁止此网页下载 APK，禁止此网页弹到另一个网页」。
> 上一轮最后一步构建校验超时，用户问「怎么不动了」—— 其实是沙箱调用超时，
> APK、词库与签名当时都已生成，没丢东西。**0.43 与本版一起交付**。

### 为什么是「此网页」而不是全局开关

全局禁跳转会重演 0.38 的老毛病（Windy / B 站打不开、点不动）。
所以规则只挂在用户主动勾选的那个 **host** 上，别的站一个都不受影响。

菜单 →「当前网页规则（禁 APK 下载 / 禁弹跳转）」：两个 CheckBox 分别勾、
显示当前 host、可一键清除此站规则；序列化进 `Prefs.perSiteRules`，重启仍生效。

### ① 禁止此网页下载 APK

`onDownloadStart` 与 `shouldOverrideUrlLoading` 两处都判，
`PerSiteRules.isApk` 按三处识别：

| 判定处 | 覆盖 |
|---|---|
| URL 后缀 | `.apk` / `.xapk` / `.apks`，带查询串也认 |
| MIME | `vnd.android.package-archive` / `application/apk` |
| Content-Disposition | `filename=xxx.apk` 等 |

改后缀、服务器乱报 MIME 都拦得住。菜单里手动「下载当前地址」是用户主动行为，
**不受此规则限制**。

### ② 禁止此网页弹到另一个网页

- 页面侧 `SiteRuleJs` **一次性脚本**：`window.open → null`、拦脚本合成点击的
  `target=_blank` 与自动提交的表单开新窗（`isTrusted` 的真人点击放行）
- native 侧 `WebChromeClient.onCreateWindow` 再兜一层

**刻意不装 MutationObserver、不常驻、不 hook history** —— 0.39 已证明常驻观察脚本
会把 SPA 主线程打满（用户当时原话「能打开但是点不动」）。

口径写进界面：拦的是**弹出来的新窗口与自动打开**，本标签里用户主动点链接跳别的站
仍放行，不会把浏览器改成不能上网。画布站 / Windy 的 `noInject` 不注入脚本，
但 native 弹窗兜底照样生效。

### 连同交付的 0.43

- 翻译覆盖补齐：`UiCoverage` **405 条人工校对干净词条**，76 条之前没翻的
  GitHub 标签覆盖率 **100%**，议题页 `Open=待处理` 的站点义项，词典 dump 闸门不松
- GitHub 提速：17 子域 + 13 启动域 + 8 线程并发预热 + 800ms 无损预热、表单页轻量翻译
- Windy 快车道：`shouldInterceptRequest` 第一行短路、整页零判定、一个脚本都不注入

### 验证与边界

`bench/Test44.java` + 前三十二版共 **33 组** 全通过。
规则是本地判定，不上传任何网址；沙箱跑不了 Android，`isApk` / 规则序列化 /
注入 JS 语法是 JVM + node 真跑，不是真机抓包。
V1+V2+V3、包名和固定证书不变，直接覆盖安装。

---

'''
marker = '## 0.43：翻译覆盖补齐 / 不乱翻 / GitHub·Windy 提速'
assert marker in t, 'readme marker'
t = t.replace(marker, head + marker, 1)
t = t.replace('| **0.43** | **11-22 14:52** | **翻译覆盖补齐 / 不乱翻 / GitHub·Windy 提速** |',
              '| 0.43 | 11-22 14:52 | 翻译覆盖补齐 / 不乱翻 / GitHub·Windy 提速 |\n'
              '| **0.44** | **11-22 15:43** | **按站点规则：禁 APK 下载 / 禁弹跳转** |')
open(p, 'w', encoding='utf-8').write(t)
print('版本 0.44 / Changelog / README 完成')
