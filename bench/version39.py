# -*- coding: utf-8 -*-
import re
p = '/data/workspace/app/AndroidManifest.xml'
t = open(p, encoding='utf-8').read()
t = t.replace('versionCode="38"', 'versionCode="39"').replace('versionName="0.38"', 'versionName="0.39"')
open(p, 'w', encoding='utf-8').write(t)

p = '/data/workspace/app/java/com/wanweiju/browser/Changelog.java'
t = open(p, encoding='utf-8').read()
t = t.replace('public static final String CURRENT = "0.38";', 'public static final String CURRENT = "0.39";')
t = re.sub(r'public static final String CURRENT_TIME = "[^"]+";',
           'public static final String CURRENT_TIME = "2026-11-22 01:05";', t)
t = t.replace('{ "0.38", CURRENT_TIME,', '{ "0.38", "2026-11-22 00:30",', 1)
old = '''        + "0.37 持续翻译 / 两层懒加载 / Windy·GitHub 子域预热 / 网址 370 条、"
        + "0.36 引擎池与 ECDICT 全部不回归。" }
    };'''
new = '''        + "0.37 持续翻译 / 两层懒加载 / Windy·GitHub 子域预热 / 网址 370 条、"
        + "0.36 引擎池与 ECDICT 全部不回归。" },
        { "0.39", CURRENT_TIME,
          "修「卡在 10%」与「B 站之类能打开但点不动」。"
        + "用户原话「卡在 10%，而且呢，我发现 B 站之类的也打不开虽然能打开，但是呢，点不动」。"
        + "先认 0.38 没修全：0.38 只处理了 ERR_CONNECTION_ABORTED 有 error 回调的情况；"
        + "截图那种「进度永远停在 10%、WebView 压根不报错」是另一条路径 —— 主文档被"
        + "shouldInterceptRequest 里的 proxyViaOwnDns 自写 socket 代发挂住，连 GitHub 不通就"
        + "一直不返回，NavAbort 根本没机会触发。域名是 0.30 晚高峰抢切 / 0.17 失败兜底"
        + "加进 forceProxyHosts 的，只要不报 error 就永远清不掉。"
        + "「点不动」根因也不是网络，是我自己 0.37 加的注入脚本在 SPA 上把主线程打满："
        + "① LazyMedia 的 MutationObserver 每 220ms 对全文档 querySelectorAll('img,iframe')，"
        + "再对每个节点 getBoundingClientRect() 强制同步布局，改 src 又触发 mutation → "
        + "B 站首页几百张图无限循环，点击/滚动事件排不上队；"
        + "② Guard.strongHideJs 也常驻 Observer(attributes:true)，RUN() 里"
        + "style.setProperty('display','none') 又触发 attribute mutation，350ms 一轮不停，"
        + "而且 [class*=\\"ad-container\\"] 这类宽泛子串容易误伤大容器并加 pointer-events:none；"
        + "③ Media.maxQualityJs 用 for(var k in window) 遍历 window 全部属性并试探调用，"
        + "SPA 上成千上万属性还会触发 getter 副作用；"
        + "④ 开了持续翻译时 WebTranslate 的常驻 Observer + history hook 也会叠一层。"
        + "修法：新增 Interactive —— 25 个 SPA / 信息流站点（B站 / 知乎 / 微博 / 抖音 / "
        + "小红书 / 贴吧 / 淘宝 / 京东 / GitHub / Gitee / 掘金 / CSDN…）一律"
        + "零常驻 Observer、主文档绝不代发，广告只用 Guard.strongHideOnce 一次性安全 CSS"
        + "（不含宽泛 class 子串），只留 viewport；翻译在这些站强制 light 模式。"
        + "LazyMedia 整段重写：删掉 getBoundingClientRect()，首屏图从始至终保持原 src 不动"
        + "（零闪烁），屏外由 IntersectionObserver 回调才搬到 data-src；"
        + "MutationObserver 只处理 addedNodes 子树、节点打 data-wwj-seen 绝不重复、"
        + "debounce 220→400ms；交互站直接返回空脚本。"
        + "strongHideJs 加 data-wwj-hidden 标记防重复 setProperty 触发 mutation 循环；"
        + "maxQualityJs 去掉 window 全遍历，只认 5 个已知播放器全局名。"
        + "另加进度看门狗：卡在 <30% 超过 6 秒且期间没加载完 → rescueNavigation()"
        + "清掉 forceProxyHosts 误标、临时置 bareNav 短路一切代发与注入、直接 loadUrl 一次，"
        + "带预算不循环；onPageFinished 用 wasBare 快照立刻复位裸通道"
        + "（放方法结尾会被 hotSafe / pure 的 early return 跳过，bareNav 会永远 true）。"
        + "网络面板显示本会话救援次数与通道状态，设置里可关交互站保护。"
        + "如实说：不改网站自身 JS，只撤掉 App 自己加的那层观察者；"
        + "沙箱跑不了 Android，stalled()/导航时序是 JVM 逻辑真跑，不是真机 WebView 抓包。"
        + "0.38 中止修复、0.37 持续翻译与结果页懒加载、0.36 引擎池与 ECDICT 全部不回归。" }
    };'''
assert old in t, 'changelog anchor'
t = t.replace(old, new, 1)
open(p, 'w', encoding='utf-8').write(t)

p = '/data/workspace/README.md'
t = open(p, encoding='utf-8').read().replace('versionCode 38', 'versionCode 39')
head = '''## 0.39：卡在 10% + B 站点不动

> 用户：「卡在 10%，而且呢，我发现 B 站之类的也打不开虽然能打开，但是呢，点不动。」

**0.38 没修全**：它只处理「有 `ERR_CONNECTION_ABORTED` 错误回调」的情况。
截图那种**进度永远停在 10%、WebView 压根不报错**是另一条：主文档被
`shouldInterceptRequest` 里的 `proxyViaOwnDns` 自写 socket 代发挂住，
连 GitHub 不通就一直不返回，`NavAbort` 根本没机会触发。域名是 0.30 晚高峰抢切 /
0.17 失败兜底加进 `forceProxyHosts` 的，不报 error 就永远清不掉。

**「点不动」也不是网络**，是 0.37 的注入脚本在 SPA 上把主线程打满：

| 来源 | 问题 |
|---|---|
| `LazyMedia` | 220ms 一轮全文档 `querySelectorAll` + 每图 `getBoundingClientRect()` 强制同步布局，改 `src` 又触发 mutation → 无限循环 |
| `Guard.strongHideJs` | 常驻 `attributes` Observer，`setProperty('display','none')` 又触发 mutation；`[class*="ad-container"]` 宽泛子串误伤大容器 + `pointer-events:none` |
| `Media.maxQualityJs` | `for(var k in window)` 遍历 window 全部属性并试探调用 |
| `WebTranslate` | 开持续翻译时常驻 Observer + history hook 再叠一层 |

### 修法

- **`Interactive`**：25 个 SPA / 信息流站点（B站 / 知乎 / 微博 / 抖音 / 小红书 /
  贴吧 / 淘宝 / 京东 / GitHub / Gitee / 掘金 / CSDN…）**零常驻 Observer**、
  **主文档绝不代发**；广告只用 `Guard.strongHideOnce()` 一次性安全 CSS
  （不含宽泛 class 子串），只留 viewport；翻译强制 light。
- **`LazyMedia` 重写**：删掉 `getBoundingClientRect()`；首屏图从始至终保持原 `src`
  不动（零闪烁），屏外由 IntersectionObserver 回调才搬 `data-src`；
  MutationObserver 只处理 `addedNodes` 子树、`data-wwj-seen` 去重、debounce 400ms；
  交互站直接返回空脚本。
- `strongHideJs` 加 `data-wwj-hidden` 防 mutation 循环；`maxQualityJs` 去掉 window 全遍历。
- **进度看门狗**：卡在 `<30%` 超过 6 秒且期间没加载完 → 清 `forceProxyHosts` 误标、
  临时 `bareNav` 短路一切代发与注入、直接 `loadUrl` 一次，带预算不循环；
  `onPageFinished` 用 `wasBare` 快照**立刻**复位（放结尾会被 early return 跳过）。

**如实说**：不改网站自身 JS，只撤掉 App 自己加的观察者；沙箱跑不了 Android，
`Interactive.stalled()` 与时序是 JVM 逻辑真跑，不是真机 WebView 抓包。

### 验证

`bench/Test39.java` + 前二十七版共 **28 组** 全通过。
V1+V2+V3、包名和固定证书不变，直接覆盖安装。

---

'''
marker = '## 0.38：修 GitHub「卡在 10% / ERR_CONNECTION_ABORTED」'
assert marker in t, 'readme marker'
t = t.replace(marker, head + marker, 1)
t = t.replace('| **0.38** | **11-22 00:30** | **修 GitHub 连接中止 / 停止误标自研 DNS** |',
              '| 0.38 | 11-22 00:30 | 修 GitHub 连接中止 / 停止误标自研 DNS |\n'
              '| **0.39** | **11-22 01:05** | **SPA 交互站点得动 / 进度看门狗修卡 10%** |')
open(p, 'w', encoding='utf-8').write(t)
print('版本 0.39 / Changelog / README 完成')
