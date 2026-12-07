# -*- coding: utf-8 -*-
import re

p = '/data/workspace/app/AndroidManifest.xml'
t = open(p, encoding='utf-8').read()
t = t.replace('versionCode="49"', 'versionCode="50"').replace('versionName="0.49"', 'versionName="0.50"')
open(p, 'w', encoding='utf-8').write(t)

p = '/data/workspace/app/java/com/wanweiju/browser/Changelog.java'
t = open(p, encoding='utf-8').read()
t = t.replace('public static final String CURRENT = "0.49";', 'public static final String CURRENT = "0.50";')
t = re.sub(r'public static final String CURRENT_TIME = "[^"]+";',
           'public static final String CURRENT_TIME = "2026-11-23 00:29";', t)
t = t.replace('{ "0.49", CURRENT_TIME,', '{ "0.49", "2026-11-22 22:44",', 1)
old = '''        + "0.44 按站点规则、0.42 全天加速与主文档绝不代发全部不回归；38 组 1961 项验证全通过。" }
    };'''
new = '''        + "0.44 按站点规则、0.42 全天加速与主文档绝不代发全部不回归；38 组 1961 项验证全通过。" },
        { "0.50", CURRENT_TIME,
          "助手不再只导航：自动点按钮 / 自动提交 / 令牌直连；仓库地址明文；"
        + "pages.github.com 整页翻译；内置官网 HTML 一键发布到 GitHub Pages。"
        + "① 先修一条隐性根因：goAddFileJs / autoClickJs 里 var UP=1 是数字，"
        + "却用 UP==='1' 字符串比较，永远为假 —— 上传模式被错当成新建模式，"
        + "这正是「上传文件也上传不了」的一条代码级原因。统一改 UP===1，JVM 真跑确认 "
        + "/upload/main 与 /new/main 两条直链分别正确。"
        + "② 网页全自动（默认 · 免令牌）：到仓库页自动进添加文件页，"
        + "按可见文本自动点 Add file / Upload files / Create new file，填完内容后"
        + "**自动点 Commit changes**；创建仓库页按可见文本**自动点 Create repository**。"
        + "脚本最多 8 次短重试、不是常驻轮询、不 preventDefault、不改按钮可点性；"
        + "找不到按钮就给写有官方手动步骤的提示卡，绝不假装成功。"
        + "每一步都能取消自动点击，改回「最后一步自己点」。"
        + "③ 令牌直连（进阶 · 可选）：新增 GitHubApi，依据官方 REST API —— "
        + "POST /user/repos 创建仓库（auto_init 自动建 README 与默认分支）、"
        + "GET /repos/.../contents/... 取 sha、PUT 同路径创建或更新文件、"
        + "POST/PUT /repos/.../pages 开启 Pages。创建仓库与上传文件由 App 在后台线程"
        + "直接发请求完成，完全不依赖网页按钮。令牌只存本机、可一键清除、密码样式只用于令牌；"
        + "最小权限为目标仓库 Contents(读写) + Pages(读写)，不索要删除仓库等权限。"
        + "无令牌不索要，自动退回第 ② 条网页全自动路径。"
        + "④ 仓库地址不再是密码：地址栏与助手所有用户名 / 仓库名 / 域名输入框统一走 "
        + "Util.plainEdit（显式 URI 明文 + 清 TransformationMethod）；"
        + "完整仓库地址用 Util.addressCard 明文展示、可长按复制；"
        + "TYPE_TEXT_VARIATION_PASSWORD 只出现在 Util.tokenEdit（访问令牌），两者不再混用。"
        + "⑤ 内置官网 HTML：交付「万维局浏览器官网.html」，含中文介绍、功能卡片、"
        + "**直接下载 APK** 与源码包按钮、Pages 部署说明、深色模式与移动端适配；"
        + "同一份作为 assets/wwj_site_index.html 内置，另附 assets/wwj_site_404.html。"
        + "助手「一键发布官网」只填用户名 + 仓库名称，App 自动建 index.html 写入内容、"
        + "自动提交、自动进 Settings → Pages 配置发布源 —— **连文件都不用选**。"
        + "把 APK 放同一仓库根目录，官网的下载按钮就能直接下载。"
        + "⑥ GitHub Pages 操作（依据 pages.github.com 文档目录与官方文档）："
        + "配置发布源 main / (root) → Save、创建根目录 404.html 自定义 404、"
        + "填 Custom domain 并 Save、勾 Enforce HTTPS、取消发布站点（native 二次确认，"
        + "官方说明会删除当前部署）、Jekyll / 自定义工作流 / 排查 404 的文档入口。"
        + "站点地址按官方规则：项目站 https://OWNER.github.io/REPO/，"
        + "OWNER.github.io 仓库则 https://OWNER.github.io/。"
        + "DNS 侧 A 记录 185.199.108.153 等只在界面里给出，App 不改别人的 DNS。"
        + "⑦ pages.github.com 与 docs.github.com 打开即整页翻译，不用先点「翻译网页」；"
        + "补 59 条人工校对的 Pages / Docs 词条（548 → 607 条），覆盖文档目录、"
        + "侧栏导航、构建与部署、自定义域、Enforce HTTPS、404 提示等；"
        + "长句精确命中即可翻，逐词拼接 / 半翻闸门不松，404 页仍不翻译，中文页不返翻。"
        + "⑧ 机器客服指引同步补上 Pages 操作、令牌直连、官网 HTML 与「地址是明文」说明，"
        + "快捷按钮 7 → 8 个。设置里的「外观」等视觉分组只分组不折叠，0.40 撤掉的手风琴不回归。"
        + "如实说：令牌直连需要你自己生成细粒度访问令牌并对仓库有写权限；"
        + "网页自动点击依赖 GitHub 当前页面结构，改版会失效，脚本会明确提示手动点哪一步；"
        + "取消发布会删除当前部署，已做二次确认且 GitHub 自己的确认弹窗仍由你确认。"
        + "沙箱跑不了 Android：REST URL / JSON 构造、站点地址与令牌格式校验、"
        + "词条翻译、十段注入脚本语法是 JVM + node 真跑，不是真机 WebView 抓包；"
        + "官网 HTML 是静态介绍与下载页，不是网页版浏览器，浏览器本体只有 APK。"
        + "更新日志仍只记功能描述与技术原因，不收录对话原文。"
        + "0.49 双必填直达 / 404 保护 / 机器客服、0.48 深色模式 / 文件桥、"
        + "0.47 点击安全层、0.46 自研 DNS 池与贴底卡、0.42 全天加速与主文档绝不代发全部不回归；"
        + "39 组验证全通过。" }
    };'''
assert old in t, 'changelog anchor'
t = t.replace(old, new, 1)
open(p, 'w', encoding='utf-8').write(t)

p = '/data/workspace/README.md'
t = open(p, encoding='utf-8').read().replace('versionCode 49', 'versionCode 50')
head = '''## 0.50：助手真自动 / 明文地址 / Pages 一键发布 / 官网 HTML

### ① 为什么之前「啥也没用」

- 助手只导航到仓库，不点 **Add file / Upload files / Create new file / Commit changes**
- 一条代码级 bug：`var UP=1`（数字）却用 `UP==='1'`（字符串）比较 →
  上传模式永远被当成新建模式，上传链路根本没走
- 创建仓库还要求自己点 Create repository，谈不上自动

**现在**：到仓库页自动进添加文件页 → 自动点 Add file / Upload files →
自动填内容 → **自动点 Commit changes**；创建仓库页 **自动点 Create repository**。
每一步可勾选改为「最后一步自己点」；找不到按钮给写有官方步骤的提示卡，不假装成功。

### ② 两条路径，默认不用令牌

| 路径 | 做法 |
|---|---|
| 免令牌 · 网页全自动（默认） | 已登录 WebView 内按可见文本自动点按钮，最多 8 次短重试 |
| 令牌直连 · 官方 REST API（可选） | `POST /user/repos`、`PUT /repos/.../contents/...`、`POST /repos/.../pages`，后台线程直接发请求 |

令牌只存本机、可一键清除、密码样式**只用于令牌**；
最小权限 Contents(读写) + Pages(读写)。不填令牌不索要。

### ③ 仓库地址不再是密码

地址栏与所有用户名 / 仓库名 / 域名输入框走 `Util.plainEdit`（明文 URI），
完整地址用 `Util.addressCard` 明文展示、可长按复制。
`TYPE_TEXT_VARIATION_PASSWORD` 只出现在 `Util.tokenEdit`。

### ④ 官网 HTML（交付 + 内置）

`万维局浏览器官网.html`：中文介绍、功能卡片、**直接下载 APK / 源码包**按钮、
Pages 部署说明、深色模式、移动端适配。同一份内置为 `assets/wwj_site_index.html`，
另附 `assets/wwj_site_404.html`。

**一键发布官网**：只填用户名 + 仓库名称 → App 自动建 index.html、自动提交、
自动配置 Pages 发布源 → **连文件都不用选**。把 APK 放同仓库根目录，下载按钮即可用。

### ⑤ GitHub Pages 操作

依据 pages.github.com 文档目录与 GitHub 官方文档：

| 操作 | 依据 |
|---|---|
| 配置发布源 main / (root) → Save | 配置 GitHub Pages 站点的发布源 |
| 根目录 404.html | 创建自定义 404 页面 |
| Custom domain + DNS A 记录 | 管理自定义域（185.199.108.153 等） |
| Enforce HTTPS | 使用 HTTPS 保护站点 |
| 取消发布站点（二次确认） | 会删除当前部署 |

站点地址：项目站 `https://OWNER.github.io/REPO/`；`OWNER.github.io` 仓库为 `https://OWNER.github.io/`。

### ⑥ pages.github.com 整页翻译

Pages / Docs 文档站打开即翻，不用先点「翻译网页」；补 59 条人工校对词条
（548 → 607 条），覆盖文档目录、侧栏、构建与部署、自定义域、HTTPS、404 提示。
长句精确命中；404 页与中文页仍不翻。

### 边界

令牌需自己生成并有写权限；网页自动点击依赖 GitHub 当前页面结构，
改版失效会给手动步骤提示；取消发布会删除当前部署，已二次确认。
沙箱跑不了 Android：URL / JSON、站点地址、令牌格式、词条翻译、十段注入脚本语法是
JVM + node 真跑，不是真机抓包。**官网 HTML 是静态介绍与下载页，不是网页版浏览器**。

`bench/Test50.java` + 前三十八版共 **39 组** 全通过。
V1+V2+V3、包名和固定证书不变，直接覆盖安装。

---

'''
marker = '## 0.49：404 修掉 / 双必填直达 / 自动弹选择文件 / 机器客服'
assert marker in t, 'readme marker'
t = t.replace(marker, head + marker, 1)
t = t.replace('| **0.49** | **11-22 22:44** | **404 修掉 / 双必填直达 / 机器客服** |',
              '| 0.49 | 11-22 22:44 | 404 修掉 / 双必填直达 / 机器客服 |\n'
              '| **0.50** | **11-23 00:29** | **助手真自动 / 明文地址 / Pages 一键发布** |')
open(p, 'w', encoding='utf-8').write(t)
print('版本 0.50 / Changelog / README 完成')
