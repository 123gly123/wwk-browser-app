# -*- coding: utf-8 -*-
import re

p = '/data/workspace/app/AndroidManifest.xml'
t = open(p, encoding='utf-8').read()
t = t.replace('versionCode="45"', 'versionCode="46"').replace('versionName="0.45"', 'versionName="0.46"')
open(p, 'w', encoding='utf-8').write(t)

p = '/data/workspace/app/java/com/wanweiju/browser/Changelog.java'
t = open(p, encoding='utf-8').read()
t = t.replace('public static final String CURRENT = "0.45";', 'public static final String CURRENT = "0.46";')
t = re.sub(r'public static final String CURRENT_TIME = "[^"]+";',
           'public static final String CURRENT_TIME = "2026-11-22 18:18";', t)
t = t.replace('{ "0.45", CURRENT_TIME,', '{ "0.45", "2026-11-22 17:06",', 1)
old = '''        + "0.44 按站点规则、0.43 Windy 快车道、0.42 全天加速全部不回归；34 组 1825 项验证全通过。" }
    };'''
new = '''        + "0.44 按站点规则、0.43 Windy 快车道、0.42 全天加速全部不回归；34 组 1825 项验证全通过。" },
        { "0.46", CURRENT_TIME,
          "GitHub 加载与失败呈现修复、自研 DNS 保持默认并修掉解析池争抢、翻译覆盖补齐。"
        + "① 自研 DNS 保持默认开（Prefs.selfDns / Dns.SELF_PRIMARY 均为 true），"
        + "但修掉两处让解析反而拖慢加载的结构问题："
        + "启动时 13 个常用域 + 导航时 GitHub 17 个子域都会调 Dns.preheat → lookup → selfRace，"
        + "每个域名提交 4 个 DoH + 1 个系统解析到同一个 6 线程池，"
        + "预热任务把主解析池占满、真解析排队；更糟的是 selfRace 把**空结果也写进缓存**，"
        + "TTL_FAIL=30s 的负缓存会把域名判死半分钟。"
        + "改法：主解析池 6→**10** 线程；新增**独立 2 线程预热池**；"
        + "preheatLite 只发一个国内可达上游（阿里 223.5.5.5，2.2s 超时封顶），"
        + "成功才写缓存、**失败绝不写负缓存**；selfRace 同样只在有 IP 时写缓存。"
        + "网络面板新增自研 DNS 主路径状态、池状态、预热次数，设置项口径不变。"
        + "如实说：自研 DNS 负责解析 / 缓存 / 诊断，主文档从 0.42 起始终 WebView 直连，"
        + "不代发、不抢切 —— 之前为修「卡在 10%」掐掉代发，本版不恢复它，"
        + "只让解析层不再添乱；跨境链路本身不通仍打不开，不是 DNS 能救的。"
        + "② GitHub 失败不再全屏遮盖：旧版 showError 用 MATCH_PARENT + 不透明背景的整块 View "
        + "盖住 WebView，主域一失败页面一点都看不见。改为**贴底轻量诊断卡**"
        + "（WRAP_CONTENT + Gravity.BOTTOM），页面仍可见可滑，按钮：重试 / 改试 www / "
        + "系统浏览器打开 / 撤掉提示。卡片在后台线程算诊断，不卡 UI。"
        + "③ 新增 GithubGuard 真诊断：并排显示系统解析器拿到的 IPv4、自研 DoH 缓存的 IP，"
        + "并把失败按阶段分类 —— 解析阶段（ERR_NAME_NOT_RESOLVED / -2）、"
        + "TCP 连接阶段（CONNECTION_ABORTED / RESET / REFUSED、超时 -8）、"
        + "TLS 握手阶段。**不把连接被掐断甩锅给 DNS**。"
        + "裸域失败自动改试真实的 www.github.com 一次（不编造镜像、不 reload、不带 stop、"
        + "不写代发名单），ghAltTried 卡死预算防循环，换 URL 时重置。"
        + "④ 翻译覆盖补齐：实测导航抽屉 16 个条目里 3 个完全没译、1 个逐词直译不准。"
        + "UiCoverage 词条 520→**548 条**（反向 487→513），补 All issues / All pull requests / "
        + "All repositories / Codespaces / MCP registry / Top repositories（改为「常用仓库」）"
        + "及通知页、账号抽屉一批短标签；Copilot 译「编程助手 Copilot」。"
        + "真因还包括 DomainTerms 里一条「产品名保留原文」的术语把 UiCoverage 新词条挡住 —— "
        + "现在术语表返回值等于原文时视为未命中，继续往下查词条表。"
        + "⑤ 动态抽屉整片英文：抽屉是点击后才由 portal 插入，"
        + "LIGHT 模式不装 Observer、Observer 重挂的空窗期也会漏。"
        + "新增**真人点击触发一次补翻**（capture、passive、isTrusted 才排 800ms debounce），"
        + "无常驻轮询、不 hook history、不 preventDefault，平时零开销；"
        + "并把 SKIP 里会误伤侧栏的宽泛 [class*=token] / [class*=sha] 选择器收窄。"
        + "用户名 / 仓库名（如 123gly123/wanwei）仍按保护规则保留原文，这是对的。"
        + "⑥ 不乱翻底线不松：词典 dump / 逐词拼接 / 半翻仍全拒，中文页英→中不翻，"
        + "未收录长句保留原文。更新日志仍只记功能描述与技术原因，不收录对话原文。"
        + "如实说：沙箱跑不了 Android，DNS 池 / 阶段分类 / 词条 / 注入 JS 语法是 "
        + "JVM + node 真跑，不是真机抓包；公共 DoH 出口在沙箱不可达，"
        + "失败不写缓存这一点正好被真跑验证。"
        + "0.45 日志去原文 / 520 条词条、0.44 按站点规则、0.43 Windy 快车道、"
        + "0.42 全天加速与主文档绝不代发全部不回归；35 组验证全通过。" }
    };'''
assert old in t, 'changelog anchor'
t = t.replace(old, new, 1)
open(p, 'w', encoding='utf-8').write(t)

p = '/data/workspace/README.md'
t = open(p, encoding='utf-8').read().replace('versionCode 45', 'versionCode 46')
head = '''## 0.46：GitHub 加载与失败呈现 / 自研 DNS 池修复 / 翻译覆盖补齐

### ① 自研 DNS 默认开，但不再拖慢解析

`Prefs.selfDns` / `Dns.SELF_PRIMARY` 仍默认 `true`。查到两处结构问题：

| 问题 | 影响 |
|---|---|
| 13 启动域 + GitHub 17 子域预热都走 `lookup → selfRace`，每域 4 DoH + 1 系统解析挤在**同一个 6 线程池** | 预热占满主池，真解析排队 |
| `selfRace` 把**空结果**也写进缓存 | `TTL_FAIL=30s` 负缓存把域名判死半分钟 |

改法：主解析池 **6 → 10** 线程；新增**独立 2 线程预热池**；
`preheatLite` 只发单上游（阿里 `223.5.5.5`，2.2s 超时），成功才写缓存、
**失败绝不写负缓存**；`selfRace` 同样只在有 IP 时写缓存。
网络面板新增主路径状态、池状态、预热次数。

> 自研 DNS 负责**解析 / 缓存 / 诊断**；主文档从 0.42 起始终 WebView 直连，
> 不代发、不抢切。本版不恢复代发（那会重演「卡在 10%」），只让解析层不再添乱。
> 跨境链路本身不通仍打不开，不是 DNS 能救的。

### ② GitHub 失败不再全屏遮盖

旧 `showError` 用 `MATCH_PARENT` + 不透明背景整块盖住 WebView —— 主域一失败
页面一点都看不见。改为**贴底轻量诊断卡**（`WRAP_CONTENT + Gravity.BOTTOM`），
页面仍可见可滑：重试 / 改试 www / 系统浏览器打开 / 撤掉提示。
诊断在后台线程算，不卡 UI。

`GithubGuard` 给出真诊断：系统解析器拿到的 IPv4、自研 DoH 缓存的 IP，
以及失败阶段分类：

| 阶段 | 判定 |
|---|---|
| 解析阶段 | `ERR_NAME_NOT_RESOLVED` / `-2` —— 这才是 DNS 问题 |
| TCP 连接阶段 | `CONNECTION_ABORTED` / `RESET` / `REFUSED`、超时 `-8` |
| TLS 握手阶段 | 证书 / 协议被干扰 |

**不把连接被掐断甩锅给 DNS。** 裸域失败自动改试真实 `www.github.com` 一次
（不编造镜像、不 `reload`、不带 `stop`、不写代发名单），`ghAltTried` 卡死预算。

### ③ 导航抽屉翻译

实测 16 个条目里 3 个完全没译、1 个逐词直译不准：

| 原文 | 本版 |
|---|---|
| All pull requests | 全部拉取请求 |
| Codespaces | 云端代码空间 |
| Copilot | 编程助手 Copilot |
| MCP registry | MCP 注册中心 |
| Top repositories | 常用仓库（原「顶部仓库」是误译） |

`UiCoverage` **520 → 548 条**（反向 487 → 513），另补通知页 / 账号抽屉短标签。
真因还有一条：`DomainTerms` 里「产品名保留原文」的术语会挡住 `UiCoverage` 新词条
—— 现在术语表返回值等于原文时视为未命中，继续往下查词条表。

**动态抽屉为什么整片英文**：抽屉是点击后才由 portal 插入，LIGHT 模式不装
Observer，Observer 重挂的空窗期也会漏。新增**真人点击触发一次补翻**
（`isTrusted` 才排 800ms debounce），无常驻轮询、不 hook history、不
`preventDefault`，平时零开销；SKIP 里误伤侧栏的 `[class*=token]` /
`[class*=sha]` 选择器收窄。用户名 / 仓库名仍按保护规则保留原文。

### 边界

词典 dump / 逐词拼接 / 半翻仍全拒，中文页英→中不翻，未收录长句保留原文。
更新日志仍只记功能描述与技术原因，不收录对话原文。
沙箱跑不了 Android：DNS 池、阶段分类、词条、注入 JS 语法是 JVM + node 真跑，
不是真机抓包；公共 DoH 出口在沙箱不可达，「失败不写缓存」正好被真跑验证。

`bench/Test46.java` + 前三十四版共 **35 组** 全通过。
V1+V2+V3、包名和固定证书不变，直接覆盖安装。

---

'''
marker = '## 0.45：更新日志去掉对话原文 + 翻译覆盖继续补齐'
assert marker in t, 'readme marker'
t = t.replace(marker, head + marker, 1)
t = t.replace('| **0.45** | **11-22 17:06** | **日志去对话原文 / 翻译覆盖补齐** |',
              '| 0.45 | 11-22 17:06 | 日志去对话原文 / 翻译覆盖补齐 |\n'
              '| **0.46** | **11-22 18:18** | **GitHub 加载与失败呈现 / DNS 池 / 抽屉翻译** |')
open(p, 'w', encoding='utf-8').write(t)
print('版本 0.46 / Changelog / README 完成')
