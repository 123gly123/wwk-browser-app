# -*- coding: utf-8 -*-
import re

p = '/data/workspace/app/AndroidManifest.xml'
t = open(p, encoding='utf-8').read()
t = t.replace('versionCode="47"', 'versionCode="48"').replace('versionName="0.47"', 'versionName="0.48"')
open(p, 'w', encoding='utf-8').write(t)

p = '/data/workspace/app/java/com/wanweiju/browser/Changelog.java'
t = open(p, encoding='utf-8').read()
t = t.replace('public static final String CURRENT = "0.47";', 'public static final String CURRENT = "0.48";')
t = re.sub(r'public static final String CURRENT_TIME = "[^"]+";',
           'public static final String CURRENT_TIME = "2026-11-22 21:45";', t)
t = t.replace('{ "0.47", CURRENT_TIME,', '{ "0.47", "2026-11-22 20:07",', 1)
old = '''        + "0.44 按站点规则、0.42 全天加速与主文档绝不代发全部不回归；36 组 1894 项验证全通过。" }
    };'''
new = '''        + "全部不回归；36 组 1894 项验证全通过。" },
        { "0.48", CURRENT_TIME,
          "UI 优化 / 深色模式 / 开发者模式 GitHub 小白助手（一键打开最新仓库加文件、一键创建仓库）。"
        + "① UI 优化：主按钮与幽灵按钮统一 44dp 触摸目标、12dp 圆角、左右 12dp 内边距；"
        + "搜索结果卡片圆角 10→12、间距 7→9、摘要颜色从硬编码灰改为跟随主题的 Util.SUB；"
        + "设置页新增「外观」「浏览 / 广告」等**视觉分组标题** —— 只分组不折叠"
        + "（0.40 的手风琴已撤掉，本版不恢复任何折叠控件）。"
        + "② 深色模式：App 全部 UI 由代码构建，600+ 处颜色都读 Util 的六个静态字段。"
        + "把 Util 的颜色从 final 改为可写静态，新增 Theme 一次性重设浅色 / 深色调色板，"
        + "Activity.onCreate 最前面 apply，切换后 recreate() 重建界面，所有控件自动跟随。"
        + "三态：跟随系统（默认）/ 始终浅色 / 始终深色；深色下蓝提亮、正文与卡片按对比度拉开。"
        + "网页深色是**独立可选开关**：反射 API 29+ WebSettings.setForceDark，"
        + "设备不支持或开关关闭时只改 App 界面，不硬改网页配色（避免 GitHub / Windy 错版）。"
        + "入口：菜单「外观」、设置页「外观」、开发者模式「浅色 / 深色 快速切换」。"
        + "如实说：切换会重建界面，当前网页会刷新一次。"
        + "③ GitHub 小白助手（依据官方文档与 2026 年社区实测，不编造接口）："
        + "docs.github.com「Creating a new repository」明确 /new 支持 "
        + "name / description / visibility / owner 四个 URL 查询参数预填，owner 可用 @me；"
        + "「Adding a file to a repository」明确入口是 Add file → Create new file / Upload files；"
        + "用户页 ?tab=repositories&sort=updated 按最近更新排，第一项即最新仓库；"
        + "GitHub Community #196219（2026-05）记录 Create new file 偶发刷新无响应，"
        + "并给出 /OWNER/REPO/new/main 直链兜底（默认分支非 main 时替换）。"
        + "④ 一键打开最新仓库 → 添加文件：填一次用户名（只存本机）→ 自动打开按最近更新的仓库列表 →"
        + "一次性脚本取第一个仓库链接 → 直达新建文件编辑页 → 可选从本机选文件，"
        + "App 读取文本后自动填文件名与编辑器内容（CodeMirror / textarea / contenteditable 三路尝试并派发 input 事件）。"
        + "**最后一步 Commit changes 由用户自己点**，App 不代提交。"
        + "⑤ 一键创建仓库：仓库名 / 描述 / 公开或私有 / 所有者由用户填，"
        + "用官方四个 URL 参数预填创建表单；README 没有官方参数，脚本只尝试勾选并给 Create repository 按钮描边、滚动到眼前。"
        + "**最后一步 Create repository 由用户自己点**，避免误创建；仓库名按官方规则校验（≤100 字符、仅 ASCII 字母数字点横下划线）。"
        + "⑥ 选择文件可用：当前编译目标 minSdk16 / targetSdk27 的 android.jar 没有 "
        + "WebChromeClient.onShowFileChooser 与 FileChooserParams，网页自带 choose your files 点了不会弹选择器 —— "
        + "这也是 0.47「点击某些按钮没反应」剩下的一类。"
        + "新增 FileBridge：注入脚本监听真人点击 input[type=file]，App 用 ACTION_GET_CONTENT 选文件，"
        + "字节 Base64 回灌，JS 用 DataTransfer 构造真正的 File 塞回 input.files 并派发 change。"
        + "只在助手模式注入，不拦其它点击、不改按钮可点性、不常驻。"
        + "⑦ 开发者模式工具 20→23 项：新增「一键打开最新仓库 → 添加文件」「一键创建 GitHub 仓库」"
        + "「浅色 / 深色 快速切换」；原有 20 项、7 项危险项与二次确认全部保留，"
        + "面板仍是自定义 View + ScrollView 的真实 Button（不重演 setMessage+setItems 只渲染 message 的 0.42 问题）。"
        + "菜单也加「外观」「GitHub 小白助手」两个入口，普通用户不必开开发者模式。"
        + "如实说：助手全部动作发生在**已登录的 WebView 页面内**，不调 GitHub API、不存 token、不代提交；"
        + "需要已登录且对该仓库有写权限；GitHub 改版会让按钮文案 / 选择器 / README 勾选失效，"
        + "面板里列了依据文档并给可点的手动入口。沙箱跑不了 Android：URL 构造 / 仓库名校验 / "
        + "五段注入脚本语法是 JVM + node 真跑，不是真机 WebView 抓包。"
        + "更新日志仍只记功能描述与技术原因，不收录对话原文。"
        + "0.47 点击安全层、0.46 自研 DNS 池 / GitHub 贴底卡 / 抽屉翻译、0.45 日志去原文、"
        + "0.44 按站点规则、0.42 全天加速与主文档绝不代发全部不回归；37 组验证全通过。" }
    };'''
assert old in t, 'changelog anchor'
t = t.replace(old, new, 1)
open(p, 'w', encoding='utf-8').write(t)

p = '/data/workspace/README.md'
t = open(p, encoding='utf-8').read().replace('versionCode 47', 'versionCode 48')
head = '''## 0.48：UI 优化 / 深色模式 / GitHub 小白助手

### ① UI 优化

- 主按钮 / 幽灵按钮统一 **44dp 触摸目标**、12dp 圆角、12dp 内边距
- 结果卡片圆角 10→12、间距 7→9，摘要色从硬编码灰改为跟随主题的 `Util.SUB`
- 设置页加「外观」「浏览 / 广告」等**视觉分组标题** —— 只分组、不折叠
  （0.40 手风琴已撤，本版不恢复）

### ② 深色模式

App 全部 UI 由代码构建，600+ 处颜色都读 `Util` 六个静态字段。
把字段从 `final` 改为可写，新增 `Theme` 一次性重设调色板，`onCreate` 最前面
`apply`，切换后 `recreate()` 重建界面 —— 所有控件自动跟随。

| 模式 | 行为 |
|---|---|
| 跟随系统（默认） | 按 `uiMode` 夜间位判 |
| 始终浅色 / 始终深色 | 强制，不随系统 |

网页深色是**独立可选开关**：反射 API 29+ `setForceDark`，设备不支持就只改
App 界面，不硬改网页配色。入口：菜单 / 设置 / 开发者模式。
切换会重建界面，当前页会刷新一次。

### ③ GitHub 小白助手（依据）

| 依据 | 要点 |
|---|---|
| docs.github.com · Creating a new repository | `/new` 支持 `name` / `description` / `visibility` / `owner` 四个 URL 参数预填，`owner=@me` |
| docs.github.com · Adding a file to a repository | 入口 `Add file → Create new file / Upload files` |
| 用户页 `?tab=repositories&sort=updated` | 第一项即最新仓库 |
| GitHub Community #196219（2026-05） | `Create new file` 偶发无响应，`/OWNER/REPO/new/main` 直链兜底 |

**一键打开最新仓库 → 添加文件**：填一次用户名（只存本机）→ 自动打开按最近更新的
仓库列表 → 一次性脚本取第一个仓库链接 → 直达新建文件编辑页 → 可选从本机选文件，
App 读文本后自动填文件名与内容（CodeMirror / textarea / contenteditable 三路尝试）。
最后一步 `Commit changes` 由用户自己点。

**一键创建仓库**：仓库名 / 描述 / 公开或私有 / 所有者由用户填，官方四个参数预填表单；
README 没有官方参数，脚本只尝试勾选并给 `Create repository` 按钮描边滚动。
最后一步 `Create repository` 由用户自己点，避免误创建。

**选择文件可用**：老 `android.jar` 没有 `onShowFileChooser` / `FileChooserParams`，
网页 `choose your files` 点了不会弹选择器 —— 这是 0.47 剩下的一类。
新增 `FileBridge`：真人点击 `input[type=file]` → App 原生选文件 → Base64 回灌 →
`DataTransfer` 构造 `File` 塞回 `input.files` + `change` 事件。只在助手模式注入。

**开发者模式 20 → 23 项**：新增一键加文件、一键建仓、浅色/深色快速切换。
菜单也加「外观」「GitHub 小白助手」，普通用户不必开开发者模式。

### 边界

助手全部动作在**已登录的 WebView 页面内**完成，不调 GitHub API、不存 token、
不代提交；需要登录 + 写权限；GitHub 改版会让选择器 / README 勾选失效，
面板里列了依据文档并给可点入口。
沙箱跑不了 Android：URL 构造 / 仓库名校验 / 五段注入脚本语法是 JVM + node 真跑，
不是真机 WebView 抓包。更新日志仍只记功能描述与技术原因。

`bench/Test48.java` + 前三十六版共 **37 组** 全通过。
V1+V2+V3、包名和固定证书不变，直接覆盖安装。

---

'''
marker = '## 0.47：点击某些按钮没反应 —— 撤掉 App 自己加的交互拦截'
assert marker in t, 'readme marker'
t = t.replace(marker, head + marker, 1)
t = t.replace('| **0.47** | **11-22 20:07** | **点击按钮没反应：撤掉交互拦截层** |',
              '| 0.47 | 11-22 20:07 | 点击按钮没反应：撤掉交互拦截层 |\n'
              '| **0.48** | **11-22 21:45** | **UI 优化 / 深色模式 / GitHub 小白助手** |')
open(p, 'w', encoding='utf-8').write(t)
print('版本 0.48 / Changelog / README 完成')
