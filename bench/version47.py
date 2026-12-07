# -*- coding: utf-8 -*-
import re

p = '/data/workspace/app/AndroidManifest.xml'
t = open(p, encoding='utf-8').read()
t = t.replace('versionCode="46"', 'versionCode="47"').replace('versionName="0.46"', 'versionName="0.47"')
open(p, 'w', encoding='utf-8').write(t)

p = '/data/workspace/app/java/com/wanweiju/browser/Changelog.java'
t = open(p, encoding='utf-8').read()
t = t.replace('public static final String CURRENT = "0.46";', 'public static final String CURRENT = "0.47";')
t = re.sub(r'public static final String CURRENT_TIME = "[^"]+";',
           'public static final String CURRENT_TIME = "2026-11-22 20:07";', t)
t = t.replace('{ "0.46", CURRENT_TIME,', '{ "0.46", "2026-11-22 18:18",', 1)
old = '''        + "0.42 全天加速与主文档绝不代发全部不回归；35 组 1857 项验证全通过。" }
    };'''
new = '''        + "0.42 全天加速与主文档绝不代发全部不回归；35 组 1857 项验证全通过。" },
        { "0.47", CURRENT_TIME,
          "修「点击某些按钮没反应」：查到五处默认注入层真的在禁用交互，逐处收窄。"
        + "① 主因：默认开启的 Guard.strongHideJs() 选择器含 18 组会误伤正常按钮的宽泛子串 —— "
        + "[class*=open-app] / app-download / download-tip / app-banner / openapp / appbanner "
        + "正是「打开 App / 下载」这类按钮的类名，被 display:none 直接隐藏；"
        + "ad-container / ad-wrapper / ad-box / ad-mask / fixed-ad / side-ad / top-ad / bottom-ad "
        + "等则容易命中站点自己的布局容器。"
        + "② 更狠的是同一条 CSS 带 pointer-events:none!important —— 该属性可继承，"
        + "一旦命中外层容器，里面整片正常按钮都点不动；height:0 / max-height:0 / overflow:hidden "
        + "又把容器压扁，布局错位同样让按钮点不到。"
        + "③ Guard.adCleanJs() 还真的 removeChild 删节点，会直接破坏 React 的 DOM 引用；"
        + "常驻 MutationObserver 观察 attributes 且 350ms 重跑，抢 SPA 主线程（0.39 老毛病）。"
        + "新增 ClickSafe：唯一一套安全白名单，只认明确广告平台 iframe / ins.adsbygoogle / "
        + "data-ad-slot 等，不含任何 [class*=] 宽泛子串；CSS 只做 display:none + visibility:hidden，"
        + "**彻底去掉 pointer-events / height:0 / overflow**，绝不删节点、不读页面文字；"
        + "guard 脚本保留 Observer 但只观察 childList、debounce 1200ms，不再 disconnect 重挂。"
        + "三个隐藏入口（strongHideJs / strongHideOnce / adCleanJs）统一委托；"
        + "交互站一次性版连 Observer 都不装。少拦一点懒加载广告，换所有按钮一定点得动。"
        + "④ 删掉 WebView 创建时的无条件 strongHideJs 注入 —— 那时页面还是 about:blank，"
        + "且绕过交互站判定，与 onPageFinished 重复；统一交给受控分支。"
        + "⑤ native 层：半全屏的 dispatchTouchEvent 旧版每次 ACTION_DOWN 都 removeView(bottomBar)，"
        + "在触摸派发期间改视图树会让 Android 重算 touch target、丢掉本次 DOWN→UP 序列。"
        + "改为只在 UP / CANCEL 之后 rootView.post 一个 Runnable 再处理，本次点击完整派发完才动树。"
        + "⑥ SiteRuleJs 的 window.open 全吞：只对勾选了禁弹规则的域名注入，但真人点击发起的"
        + "登录 / 分享 / 支付窗口也被挡。现在记录最近真人点击时间，900ms 内交回原始 open，"
        + "脚本自动弹窗仍拒；合成点击的 target=_blank 拦截不变。"
        + "⑦ 翻译点击补翻降级：0.46 每次真人点击 800ms 后全文档 TreeWalker + 同步桥改文本节点，"
        + "既抢主线程又可能与 React 更新撞车。现在点击后挂**一次性** MutationObserver"
        + "（1.6s 超时自 disconnect），只有真出现新增文本节点才补翻；"
        + "补翻延后到 1400ms 并走 requestIdleCallback；applyOne 加 1200ms 静默期，"
        + "页面自己的事件处理跑完前不改 DOM；常驻 Observer 不再 disconnect 重挂、debounce 1200ms。"
        + "保留 isTrusted 判定、不 preventDefault、不 hook history（LIGHT 模式）。"
        + "⑧ GitHub 贴底错误卡 box.setClickable(false)，空白区域触摸穿透到下层网页，"
        + "底部按钮仍可点；卡片本身的子按钮照常可用。"
        + "⑨ 网络面板新增「点击安全」诊断：列出移走的 18 组选择器、pointer-events 状态、"
        + "本会话禁弹规则站点数、翻译状态、半全屏与错误卡状态，可对照排查；"
        + "设置项与用户已勾选的站点规则一个不改。"
        + "如实说：这是把 App 自己加的那层交互拦截撤掉，不改网站自身 JS；"
        + "沙箱跑不了 Android，脚本语法用 node 真跑、Gate / 闸门 / 诊断是 JVM 真跑，"
        + "不是真机 WebView 抓包；广告与正文混在同一容器时本地规则仍做不到 100%。"
        + "更新日志仍只记功能描述与技术原因，不收录对话原文。"
        + "0.46 自研 DNS 池 / GitHub 贴底卡 / 抽屉翻译、0.45 日志去原文 / 520 条词条、"
        + "0.44 按站点规则、0.42 全天加速与主文档绝不代发全部不回归；36 组验证全通过。" }
    };'''
assert old in t, 'changelog anchor'
t = t.replace(old, new, 1)
open(p, 'w', encoding='utf-8').write(t)

p = '/data/workspace/README.md'
t = open(p, encoding='utf-8').read().replace('versionCode 46', 'versionCode 47')
head = '''## 0.47：点击某些按钮没反应 —— 撤掉 App 自己加的交互拦截

### 查到五处真因

| 层 | 问题 |
|---|---|
| 广告隐藏选择器 | `[class*=open-app]` / `app-download` / `download-tip` / `app-banner` 是**正常按钮类名**，被 `display:none` 直接隐藏 |
| 同一条 CSS | `pointer-events:none!important` 可继承，命中外层容器 → 整片按钮点不动；`height:0` / `overflow:hidden` 压扁布局 |
| `adCleanJs` | 真的 `removeChild` 删节点，破坏 React 的 DOM 引用 |
| 常驻 Observer | 观察 `attributes` + 350ms 重跑，抢 SPA 主线程 |
| native `dispatchTouchEvent` | 每次 `ACTION_DOWN` 都 `removeView(bottomBar)`，在触摸派发期间改视图树 → 丢掉 `DOWN→UP` 序列 |

### ① ClickSafe：唯一一套安全白名单

只认明确广告平台容器：`ins.adsbygoogle`、广告联盟 iframe、`data-ad-slot` /
`data-ad-client`、`id^=google_ads_`、`id^=cpro`。

- **不含任何 `[class*=]` 宽泛子串**（移走 18 组会误伤按钮的选择器）
- CSS 只做 `display:none!important;visibility:hidden!important`
- **彻底去掉** `pointer-events:none` / `height:0` / `max-height:0` / `overflow:hidden`
- 绝不删节点、不读页面文字
- 保留 `data-wwj-hidden` 与 Observer，但只看 `childList`、debounce **1200ms**、不 disconnect 重挂
- 交互站一次性版连 Observer 都不装

`strongHideJs` / `strongHideOnce` / `adCleanJs` 三个入口统一委托。
少拦一点懒加载广告，换**所有按钮一定点得动**。

### ② 其余四处

- 删掉 WebView 创建时的无条件隐藏注入（那时还是 `about:blank`，且绕过交互站判定）
- `dispatchTouchEvent` 只在 `UP` / `CANCEL` 之后 `rootView.post` 再动视图树
- `SiteRuleJs` 的 `window.open` 不再全吞：真人点击后 900ms 交回原始实现，
  登录 / 分享 / 支付窗口放行，脚本自动弹窗仍拒
- 翻译点击补翻降级：一次性 Observer（1.6s 自断开）→ 只有新增文本才补翻 →
  延后 1400ms 走 `requestIdleCallback` → `applyOne` 加 1200ms 静默期不改 DOM
- GitHub 贴底错误卡 `setClickable(false)`，空白区域触摸穿透到网页

### ③ 可对照排查

网络面板新增「点击安全」诊断：移走的选择器组数、`pointer-events` 状态、
本会话禁弹规则站点数、翻译状态、半全屏与错误卡状态。
设置项与已勾选的站点规则一个不改。

### 边界

撤掉的是 **App 自己加的拦截层**，不改网站自身 JS。
沙箱跑不了 Android：注入脚本语法用 node 真跑，白名单 / 闸门 / 诊断是 JVM 真跑，
不是真机 WebView 抓包。广告与正文混在同一容器时本地规则仍做不到 100%。
更新日志仍只记功能描述与技术原因，不收录对话原文。

`bench/Test47.java` + 前三十五版共 **36 组** 全通过。
V1+V2+V3、包名和固定证书不变，直接覆盖安装。

---

'''
marker = '## 0.46：GitHub 加载与失败呈现 / 自研 DNS 池修复 / 翻译覆盖补齐'
assert marker in t, 'readme marker'
t = t.replace(marker, head + marker, 1)
t = t.replace('| **0.46** | **11-22 18:18** | **GitHub 加载与失败呈现 / DNS 池 / 抽屉翻译** |',
              '| 0.46 | 11-22 18:18 | GitHub 加载与失败呈现 / DNS 池 / 抽屉翻译 |\n'
              '| **0.47** | **11-22 20:07** | **点击按钮没反应：撤掉交互拦截层** |')
open(p, 'w', encoding='utf-8').write(t)
print('版本 0.47 / Changelog / README 完成')
