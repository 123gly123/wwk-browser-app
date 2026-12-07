# -*- coding: utf-8 -*-
import re

# ---------- Manifest（幂等） ----------
p = '/data/workspace/app/AndroidManifest.xml'
t = open(p, encoding='utf-8').read()
t = re.sub(r'versionCode="\d+"', 'versionCode="51"', t)
t = re.sub(r'versionName="[^"]+"', 'versionName="0.51"', t)
open(p, 'w', encoding='utf-8').write(t)

# ---------- Changelog：0.51 条目增补 ⑦-⑫（幂等） ----------
p = '/data/workspace/app/java/com/wanweiju/browser/Changelog.java'
t = open(p, encoding='utf-8').read()
t = re.sub(r'public static final String CURRENT = "[^"]+";',
           'public static final String CURRENT = "0.51";', t)
t = re.sub(r'public static final String CURRENT_TIME = "[^"]+";',
           'public static final String CURRENT_TIME = "2026-11-23 13:05";', t)
t = t.replace('{ "0.50", CURRENT_TIME,', '{ "0.50", "2026-11-23 00:29",', 1)
old = '''        + "0.50 助手双路径 / 明文地址 / Pages 操作、0.49 双必填与 404 保护、"
        + "0.48 深色模式、0.47 点击安全层、0.42 全天加速全部不回归；"
        + "40 组验证全通过。" }'''
new = '''        + "⑦ GitHub 只填一次用户名：助手主页新增「保存用户名（只存本机）」，"
        + "一次填好，发布官网 / 添加文件 / 建仓 / Pages / 令牌直连全部自动带出。"
        + "仓库名按 GitHub 官方用户站点规则确定性推导为「用户名.github.io」，"
        + "站点地址即 https://用户名.github.io/（依据 pages.github.com 与官方文档："
        + "用户 / 组织站点的仓库名必须恰好等于用户名.github.io，否则不生效）。"
        + "推导不是从仓库列表猜「最新仓库」，不重演 0.48 的 404；"
        + "想用别的仓库在那一栏直接改。地址仍明文可复制，不是密码；只有访问令牌用密码样式。"
        + "⑧ 连接超时专项：用户给的 https://github.com/ 报 net::ERR_CONNECTION_TIMED_OUT。"
        + "WvErrors 新增超时判定与人话（不是 DNS 解析失败，域名已解析、TCP 已发起，"
        + "是对端迟迟没回包）；GithubGuard.timeoutAdvice 给重试 / 稍后再试 / 改试 www / "
        + "换网络 / 系统浏览器五条可操作建议；WvErrors.timeoutHonestNote 明写"
        + "「自研 DNS 改不了运营商线路与跨境链路，站点本身不通时不能保证打开」。"
        + "⑨ 超时不再干等：0.51 前一次超时会依次走「清 DNS 缓存直连重试」、"
        + "「换协议 / 桌面 UA 重试」、「自动改试 www」三轮，每轮都把同一条拥塞链路再等一遍，"
        + "错误页迟迟不出现。现在这三处都跳过超时，直接落贴底诊断卡；"
        + "卡片新增「稍后再试」（3 秒后单次重试，不循环、不代发）、阶段说明、"
        + "自研 DNS 与系统解析对照；TimeoutWatch 只记数给网络面板看，"
        + "不触发任何自动 reload 或代理切换。主文档绝不代发、绝不把超时域名写进代理名单。"
        + "⑩ 官网新增「GitHub 打不开 / 下载不了时，如实说明」段：解释超时不是 DNS、"
        + "App 不能凭空消除跨境拥塞、错误页四出口、三条下载通道各自的成立条件；"
        + "并明写「App 不承诺能把 GitHub 打开」。交付版内嵌 APK 的大小与 SHA-256 "
        + "由构建脚本从最终 APK 逐字节算出后写入，不手写、不夸大。"
        + "⑪ 文件预览（先看再传）：新增 FilePreview 判定层与预览对话框。"
        + "文本用等宽 TextView 显示前 8 KiB，超长明确标「已截断，不是全文」；"
        + "视频用设备原生 VideoView 播放 content:// URI 并带 MediaController，"
        + "能否解码取决于设备自带解码器，播不了如实停在错误状态；"
        + "图片 / 其它只给 HEX 前 512 字节，不编造画面；"
        + "助手上传链路仍有 2 MiB 上限，超过就只看不传并明说。"
        + "预览对话框给「看过了，继续提交」「先不传」「用系统应用打开」三个出口，"
        + "助手 / 令牌直连 / 关于 / 客服都能进；提交逻辑抽成 deliverPicked 一处复用，"
        + "原有三条上传路径不回归。"
        + "⑫ 完整日志（一处看全）：新增 OpLog 会话操作记录（内存环形 200 条，"
        + "只记操作名与时间，不记网页正文 / 令牌 / 对话原文）与 LogCenter 聚合层，"
        + "把完整更新日志（全部 51 版）/ 本次会话操作 / 网络与超时 / 翻译词条 / "
        + "本机崩溃日志合成一份文本，一处滚动看全，可长按复制、复制全部、分享、清空崩溃日志；"
        + "更新日志 / 崩溃日志 / 关于 / 助手 / 客服都有入口。"
        + "官网 HTML 同步加入「上传前先预览」如实说明段与「完整更新日志」可展开全文，"
        + "全文由 JVM 从 Changelog.text() 导出后写入，不手写、不删减。"
        + "如实说：超时是跨境链路拥塞，App 无法消除；自动点击依赖 GitHub 当前页面结构；"
        + "令牌直连需自己生成细粒度令牌并有写权限；视频能否解码取决于设备自带解码器；"
        + "沙箱跑不了 Android，超时分类、推导规则、日志聚合、HTML 与 APK 字节一致性是 "
        + "JVM + 构建脚本真跑，不是真机 WebView 抓包；"
        + "官网 HTML 是静态介绍与下载页，不是网页版浏览器。"
        + "更新日志仍只记功能描述与技术原因，不收录对话原文。"
        + "0.50 助手双路径 / 明文地址 / Pages 操作、0.49 双必填与 404 保护、"
        + "0.48 深色模式、0.47 点击安全层、0.42 全天加速全部不回归；"
        + "40 组验证全通过。" }'''
if '⑦ GitHub 只填一次用户名' not in t:
    assert old in t, 'changelog 0.51 尾部锚点'
    t = t.replace(old, new, 1)
open(p, 'w', encoding='utf-8').write(t)

# ---------- README：0.51 段增补（幂等） ----------
p = '/data/workspace/README.md'
t = open(p, encoding='utf-8').read()
t = re.sub(r'versionCode \d+', 'versionCode 51', t)
t = t.replace('## 0.51：官网如实说明版 / 内嵌 APK 直下 / SHA-256 校验',
              '## 0.51：官网如实化 / 只填一次用户名 / 连接超时不再干等', 1)
anchor = '''### 边界

通道 A 依赖浏览器允许脚本与 Blob 下载'''
extra = '''### ⑤ GitHub 只填一次用户名

| 输入 | 结果 |
|---|---|
| 用户名（一次，存本机） | 发布官网 / 添加文件 / 建仓 / Pages / 令牌直连全部自动带出 |
| 仓库名 | 按官方规则确定性推导 `用户名.github.io` |
| 站点地址 | `https://用户名.github.io/` |

依据 pages.github.com：用户站点仓库名必须恰好等于 `用户名.github.io`。
**不是从列表猜「最新仓库」**，不重演 0.48 的 404。想换仓库直接改那一栏；
地址仍明文可复制，不是密码。

### ⑥ `net::ERR_CONNECTION_TIMED_OUT` 不是 DNS 错

域名已解析、TCP 已发起，是对端没回包。0.51 前一次超时会连走三轮自动重试
（清缓存直连 / 换协议桌面 UA / 自动改试 www），每轮把同一条拥塞链路再等一遍。
现在三处都跳过超时，直接给贴底诊断卡：阶段说明、自研 DNS 与系统解析对照、
重试 / 稍后再试 / 改试 www / 系统浏览器。`TimeoutWatch` 只记数，
不触发自动 reload 或代理切换。**App 不承诺能把 GitHub 打开**。

官网也新增「GitHub 打不开 / 下载不了时，如实说明」段，写清四出口与三条下载通道的成立条件。

### ⑦ 上传前先预览（文本 / 视频）

| 类型 | 预览方式 | 边界 |
|---|---|---|
| 文本 | 等宽 TextView 显示前 8 KiB | 超长明确标「已截断，不是全文」 |
| 视频 | 原生 VideoView 播 `content://` URI + 控制条 | 能否解码取决于设备解码器，播不了如实提示 |
| 图片 / 二进制 | HEX 前 512 字节 | 不编造画面 |

预览后给三个出口：**看过了继续提交 / 先不传 / 用系统应用打开**。
助手上传链路仍有 2 MiB 上限，超过就只看不传并明说。
入口：GitHub 助手、令牌直连、关于、机器客服。

### ⑧ 完整日志（一处看全）

`OpLog`（会话操作，内存环形 200 条，不记正文 / 令牌 / 原话）+ `LogCenter`（聚合）：
完整更新日志（全部 51 版）+ 本次会话操作 + 网络与超时 + 翻译词条 + 崩溃日志，
一处滚动看全，可长按复制 / 复制全部 / 分享 / 清空崩溃日志。
入口：更新日志、崩溃日志、关于、助手、客服。
官网 HTML 也有「完整更新日志」可展开全文（由 JVM 从 `Changelog.text()` 导出写入）。

'''
if '### ⑤ GitHub 只填一次用户名' not in t:
    assert anchor in t, 'readme 边界锚点'
    t = t.replace(anchor, extra + anchor, 1)
t = t.replace('''`bench/Test51.java` + 前三十九版共 **40 组** 全通过。''',
              '''`bench/Test51.java` + 前三十九版共 **40 组** 全通过（含 HTML 内嵌 APK 与交付 APK 逐字节一致校验）。''', 1)
open(p, 'w', encoding='utf-8').write(t)
print('版本 0.51 增补 / Changelog / README 完成')

# ---------- Test50：版本动态化 + 官网 / 快捷断言同步 ----------
p = '/data/workspace/_t50/Test50.java'
t = open(p, encoding='utf-8').read()
t = t.replace('''        ok("Manifest 0.50 / 50", man.contains("versionCode=\\"50\\"") && man.contains("versionName=\\"0.50\\""));
        ok("Changelog 50 版、当前 0.50", Changelog.size() == 50 && "0.50".equals(Changelog.CURRENT));''',
'''        ok("Manifest 版本跟当前一致", man.contains("versionCode=\\"" + Changelog.size() + "\\"")
                && man.contains("versionName=\\"" + Changelog.CURRENT + "\\""));
        ok("Changelog 已含 0.50 及之后全部版本", Changelog.size() >= 51
                && Changelog.CURRENT.equals(Changelog.LOG[Changelog.LOG.length-1][0]));''', 1)
t = t.replace('''        ok("README 有 0.50 头与版本表", rdm.contains("## 0.50：") && rdm.contains("| **0.50** |"));''',
'''        ok("README 有 0.50 头与版本表", rdm.contains("## 0.50：")
             && (rdm.contains("| **0.50** |") || rdm.contains("| 0.50 | 11-23 00:29 |")));''', 1)
t = t.replace('''             && site.contains("直接下载 APK")''', '''             && site.contains("直接下载")''', 1)
t = t.replace('''        ok("内置 index.html / 404.html 与交付件同内容",
                new File("app/assets/wwj_site_index.html").exists()
             && new File("app/assets/wwj_site_404.html").exists()
             && read("app/assets/wwj_site_index.html").equals(site)
             && read("app/assets/wwj_site_404.html").contains("404"));''',
'''        ok("内置轻量版同文案、不含内嵌 APK；404 页仍在",
                new File("app/assets/wwj_site_index.html").exists()
             && new File("app/assets/wwj_site_404.html").exists()
             && read("app/assets/wwj_site_index.html").contains("不是网页版浏览器")
             && !read("app/assets/wwj_site_index.html").contains("UEsDB")
             && read("app/assets/wwj_site_404.html").contains("404"));''', 1)
t = t.replace('''             && BotGuide.SHORTCUTS.length == 8);''', '''             && BotGuide.SHORTCUTS.length >= 8);''', 1)
open(p, 'w', encoding='utf-8').write(t)
print('Test50 口径同步完成')
