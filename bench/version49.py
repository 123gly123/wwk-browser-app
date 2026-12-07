# -*- coding: utf-8 -*-
import re

p = '/data/workspace/app/AndroidManifest.xml'
t = open(p, encoding='utf-8').read()
t = t.replace('versionCode="48"', 'versionCode="49"').replace('versionName="0.48"', 'versionName="0.49"')
open(p, 'w', encoding='utf-8').write(t)

p = '/data/workspace/app/java/com/wanweiju/browser/Changelog.java'
t = open(p, encoding='utf-8').read()
t = t.replace('public static final String CURRENT = "0.48";', 'public static final String CURRENT = "0.49";')
t = re.sub(r'public static final String CURRENT_TIME = "[^"]+";',
           'public static final String CURRENT_TIME = "2026-11-22 22:44";', t)
t = t.replace('{ "0.48", CURRENT_TIME,', '{ "0.48", "2026-11-22 21:45",', 1)
old = '''        + "0.44 按站点规则、0.42 全天加速与主文档绝不代发全部不回归；37 组 1931 项验证全通过。" }
    };'''
new = '''        + "全部不回归；37 组 1931 项验证全通过。" },
        { "0.49", CURRENT_TIME,
          "修 GitHub 助手 404：改成用户名 + 仓库名双必填直达；自动弹选择文件界面；"
        + "创建仓库同样接后续流程；404 页不注入不翻译；UI 继续优化；设置里新增机器客服。"
        + "① 404 的根因：0.48 用 ?tab=repositories&sort=updated 用户页 + 脚本抓第一个链接来「猜最新仓库」。"
        + "移动端 / 未登录 / 用户名写错 / 参数被 GitHub 改版时，这一页直接落到 404；"
        + "脚本还会在 404 页上继续拼 /upload/ 路径再跳一次，越跳越错。"
        + "截图里地址是用户页、页面是 GitHub 404、加载停在 89%，就是这个链路。"
        + "② 改成**双必填直达**：用户名 + 仓库名称都必填（分别按 GitHub 账号与仓库名规则校验，"
        + "只存本机），直接打开 https://github.com/OWNER/REPO —— 不再猜「最新」。"
        + "新增 repoUrl / uploadUrl / parseRepoUrl / validOwner / is404Title。"
        + "③ 按网上资料把「怎么改 / 怎么加文件」写进界面："
        + "docs.github.com · Adding a file to a repository / Managing files —— "
        + "Add file → Create new file 或 Upload files；改已有文件点铅笔 → Commit changes；"
        + "网页端单文件 ≤25 MiB、需要写权限；/OWNER/REPO/new/main 直链作兜底。"
        + "④ 自动走到选择文件界面：到仓库页后一次性脚本导航到 /upload/main（上传）或 /new/main（新建）；"
        + "到该页时注入文件桥并**由 App 主动弹出系统选择文件界面**，用户只要选文件、点确认。"
        + "上传模式把字节 Base64 回灌成 File 塞回 input.files；新建模式读文本填文件名与编辑器；"
        + "两种都给一条可见提示，最后一步 Commit changes 由用户自己点。"
        + "回灌找不到 input 时改成最多 5 次的 setTimeout 短重试，不是常驻轮询。"
        + "⑤ 创建仓库同样接后续流程：填仓库资料 → 官方四参数预填 /new → 用户自己点 Create repository → "
        + "跳回仓库页后自动进添加文件页并弹选择文件界面（可勾选关闭）。"
        + "⑥ 404 保护：标题带 404 / Page not found 时只给一张提示卡，"
        + "不继续导航、不弹选择器；goAddFileJs 内再查一次页面文本里的 404 才允许跳转。"
        + "**404 页也不注入网页翻译** —— 截图里「查找代码，项目，和人们 GitHub:」"
        + "就是硬翻 404 页的半吊子句子，看着像 UI 坏了。"
        + "⑦ UI 继续优化：顶栏地址栏 36→40dp、搜索按钮 60→64、⚙ 36→40、"
        + "内边距加大并补一条细分隔线；「加载 N%」状态行字号缩到 10 并加 4 秒兜底收起，"
        + "不再一直挂在屏幕上；助手与创建表单改成「必填 / 方式 / 步骤 / 资料」四段式，"
        + "带背景的步骤卡、分组标题、15sp 主按钮、红色必填提示。**只分组不折叠**，"
        + "0.40 撤掉的手风琴不回来。"
        + "⑧ 设置里新增「机器客服」：任何问题都返回**同一份离线操作指引**"
        + "（地址栏 / 菜单 / 设置 / 深色 / 翻译 / GitHub 助手 / 站点规则 / 更新日志 / 网络诊断 / 开发者模式），"
        + "并给 7 个可点快捷按钮直接打开对应功能。不联网、不读问题内容、不是 AI、零权限。"
        + "如实说：助手全部动作仍在已登录的 WebView 页面内，不调 GitHub API、不存 token、不代提交；"
        + "需要登录 + 写权限；GitHub 改版会让按钮文案 / 选择器 / README 勾选失效。"
        + "沙箱跑不了 Android：URL 构造 / 404 判定 / 双字段校验 / 七段注入脚本语法是 "
        + "JVM + node 真跑，不是真机 WebView 抓包。更新日志仍只记功能描述与技术原因，不收录对话原文。"
        + "0.48 深色模式 / GitHub 助手 / 文件桥、0.47 点击安全层、0.46 自研 DNS 池与贴底卡、"
        + "0.44 按站点规则、0.42 全天加速与主文档绝不代发全部不回归；38 组验证全通过。" }
    };'''
assert old in t, 'changelog anchor'
t = t.replace(old, new, 1)
open(p, 'w', encoding='utf-8').write(t)

p = '/data/workspace/README.md'
t = open(p, encoding='utf-8').read().replace('versionCode 48', 'versionCode 49')
head = '''## 0.49：404 修掉 / 双必填直达 / 自动弹选择文件 / 机器客服

### ① 404 是怎么来的

0.48 用 `?tab=repositories&sort=updated` + 脚本抓第一个链接来「猜最新仓库」。
移动端 / 未登录 / 用户名写错 / 参数改版时会落到 GitHub 404 页，
脚本还在 404 页上继续拼 `/upload/` 再跳一次。截图里地址是用户页、
页面是 404、加载停在 89%，就是这个链路。

**改法**：用户名 + 仓库名称**两个都必填**，直接打开 `https://github.com/OWNER/REPO`，
不再猜最新。分别按 GitHub 账号（≤39 字符字母数字连字符）与仓库名规则校验，
只存本机。

### ② 按网上资料写清「怎么改 / 怎么加文件」

| 依据 | 要点 |
|---|---|
| docs.github.com · Adding a file to a repository | `Add file → Create new file / Upload files` |
| docs.github.com · Managing files | 改已有文件：打开 → 铅笔 → `Commit changes` |
| 官方限制 | 网页端单文件 ≤25 MiB、需要写权限 |
| 社区直链兜底 | `/OWNER/REPO/new/main` |

到仓库页 → 一次性脚本导航到 `/upload/main` 或 `/new/main` →
**App 主动弹出系统选择文件界面** → 你选文件、点确认：

- 上传：字节回灌成 `File` 塞回 `input.files`（找不到输入框最多短重试 5 次）
- 新建：读文本自动填文件名与编辑器
- 两种都给可见提示，最后一步 `Commit changes` 自己点

**创建仓库同样**：填资料 → 官方四参数预填 `/new` → 自己点 `Create repository` →
跳回仓库页后自动接添加文件并弹选择文件界面（可勾选关闭）。

### ③ 404 保护 + 翻译不再乱翻错误页

标题带 `404 / Page not found` 只给一张提示卡，不导航、不弹选择器；
跳转脚本内再查一次页面文本才放行。**404 页不注入网页翻译** ——
截图里「查找代码，项目，和人们 GitHub:」就是硬翻 404 的半吊子句子。

### ④ UI 继续优化

- 顶栏：地址栏 36→40dp、搜索 60→64、⚙ 36→40，内边距加大 + 细分隔线
- 「加载 N%」缩到 10sp，**4 秒兜底收起**，不再一直挂屏幕上
- 助手 / 创建表单改成「必填 / 方式 / 步骤 / 资料」四段式：带背景步骤卡、
  分组标题、15sp 主按钮、红色必填提示。**只分组不折叠**

### ⑤ 设置里的机器客服

任何问题都返回**同一份离线操作指引**（地址栏 / 菜单 / 设置 / 深色 / 翻译 /
GitHub 助手 / 站点规则 / 更新日志 / 网络诊断 / 开发者模式），
外加 7 个可点快捷按钮直接打开对应功能。
不联网、不读问题内容、不是 AI、零权限。

### 边界

助手全部动作在已登录的 WebView 页面内，不调 GitHub API、不存 token、不代提交；
需要登录 + 写权限；GitHub 改版会让选择器 / README 勾选失效。
沙箱跑不了 Android：URL 构造 / 404 判定 / 双字段校验 / 七段注入脚本语法是
JVM + node 真跑，不是真机 WebView 抓包。更新日志仍只记功能描述与技术原因。

`bench/Test49.java` + 前三十七版共 **38 组** 全通过。
V1+V2+V3、包名和固定证书不变，直接覆盖安装。

---

'''
marker = '## 0.48：UI 优化 / 深色模式 / GitHub 小白助手'
assert marker in t, 'readme marker'
t = t.replace(marker, head + marker, 1)
t = t.replace('| **0.48** | **11-22 21:45** | **UI 优化 / 深色模式 / GitHub 小白助手** |',
              '| 0.48 | 11-22 21:45 | UI 优化 / 深色模式 / GitHub 小白助手 |\n'
              '| **0.49** | **11-22 22:44** | **404 修掉 / 双必填直达 / 机器客服** |')
open(p, 'w', encoding='utf-8').write(t)
print('版本 0.49 / Changelog / README 完成')
