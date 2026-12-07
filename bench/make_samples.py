# -*- coding: utf-8 -*-
"""用用户在对话里给的四份页面文本，真生成 TXT / PDF / DOCX 各一份。

如实说明：这是**页面文本快照的导出效果样例**，不是 App 实时抓的 HTML。
App 内由 WebPageExporter.java 从当前 WebView 的 DOM 现取现导；
这里 PDF 用 reportlab 出等效排版预览（App 内走系统 PdfDocument + Canvas），
DOCX 由 python-docx 出（App 内由纯 Java 手写 OOXML），三者口径一致。
"""
import os, zipfile, textwrap
from datetime import datetime
from docx import Document
from docx.shared import Pt
from docx.oxml.ns import qn
from reportlab.lib.pagesizes import A4
from reportlab.pdfgen import canvas
from reportlab.pdfbase import pdfmetrics
from reportlab.pdfbase.ttfonts import TTFont

OUT = '/data/workspace/_t74/整页导出样例'
ZIP = '/data/workspace/整页导出_样例.zip'
os.makedirs(OUT, exist_ok=True)

FONT = '/usr/share/fonts/truetype/wqy/wqy-microhei.ttc'
pdfmetrics.registerFont(TTFont('WQY', FONT, subfontIndex=0))

FOOT = ("【导出说明】本文件由浏览器在本机从当前页面 DOM 生成，不是截图、不是服务器抓取。"
        "内容为当前可见文字与链接清单；图片画面、canvas、跨域 iframe、blob 视频不在其中。"
        "若页面是脚本占位页（如 disk-vue without JavaScript enabled），此处就是该占位文字，"
        "不代表拿到了完整应用。已翻译的页面导出的是当前显示文字。")

PAGES = [
("01_电话守卫官网", "电话守卫 · 来电之前，先替你看一眼",
 "https://userassets.yuanbao.tencent.com/artifacts/1590/.../电话守卫-官网-内嵌版.html",
"""电话守卫 · 来电之前，先替你看一眼
官方下载 · v2.72.0 · 单文件内嵌版

电话守卫
来电之前，先替你看一眼
内置百万级号段库，本地完成判定。不联网、不上传号码、没有账号，装好就能用。
↓ 立即下载
安装包已内嵌在本页 · 12.7 MB · 不依赖同目录
Android 10 及以上 · 单版本 · 无需注册登录
安装包已内嵌并校验通过 · 12.7 MB · 点「立即下载」直接取出

下载方式
↓ 再次取出安装包　用 data 链接另存　复制文件校验值
如果你更想用公网直链（可不填）：用这个直链下载

下载信息
文件 PhoneGuard-v2.72.0-release.apk
版本 2.72.0（27200）　大小 13,331,272 B　包名 com.wanwei.phoneguard
签名 SHA-256 c028d142…cc2
文件 SHA-256 53110b45ff9f1c0e153a11713399fb30eabc5ad79bd6466c5c52459ece857771
装之前对一下校验值，能确认文件没在传输中被改动。覆盖安装不会丢已有记录。

它能做什么
1 来电实时判定：来电瞬间用内置号段库、黑白名单、时段规则和虚商评分综合判断，命中即拒接，并写一条本地记录。
2 百万号段库：100.2 万条号段按 157 / 137 / 177 / 其他聚簇连续存放，索引记住每一类在哪，来电直接按位置取，不用全库搜索。
3 按需预热：只记前 3 位近 7 天的查询次数，常查的块在空闲时提前驻留；不记号码、不进备份，可一键清空。
4 下载前骚扰电话：读本机已有通话记录，把装 App 之前就存在的骚扰号标出来，长按可加白或加黑。可一键关闭。
5 效果评估：拦截与放行的统计、近 7 天与 30 天趋势，一眼看清拦了多少、放了多少，记录都留在本机。
6 文件工具：把文件转成带目录的可读 TXT（ZIP 自动展开、中文名正常），也能把 ZIP 原样解压到下载目录。

怎么工作
1 内置数据：号段库、区号、企业号、风险号随安装包自带，开机即可用，不需要联网补齐。
2 按位置直取：索引里记着每个前缀的起点和长度，来电时按偏移取那一块，没有范围查询，也没有第一次搜索。
3 规则出结论：多类独立证据一起算分，白名单、通讯录、回拨过的号一票放行，结论只留在本机。

隐私
不联网　不上传号码　无账号体系　不写系统通话记录　数据只在本机　通话记录读取可一键关闭
权限一共 5 行（4 项实际使用 + 1 项系统组件自动声明），没有新增后台常驻、没有推送、没有第三方统计。
关于备份：导出一份完整备份文件，导入后整份还原，跟原来一模一样。文件里含来电记录与黑白名单，请自己保管好，别传到公开地方。

常见问题
安装包真的在这个网页里？真的。整个 APK 以 base64 写在本页源码里，页面本身就是那个文件。点「立即下载」时在浏览器里还原成 12.7 MB 的安装包再触发下载，不需要同目录、不需要网盘、也不需要 content:// 路径。所以这个 HTML 会比较大，约 18 MB，第一次打开可能慢几秒。
字看不见 / 被颜色盖住？已改成纯色兜底。
点了还是没弹系统下载窗口？少数 App 内置预览会直接拦掉网页发起的文件下载。页面会展开备用方式。
页面打开很慢 / 白屏？18 MB 的单文件在部分预览器里加载会吃力，直接点对话里的安装包卡片就行。
覆盖安装会丢记录吗？不会。签名与上一版一致。
提示「应用未安装」怎么办？先确认系统是 Android 10 及以上，并允许安装来自该来源的文件。
需要登录吗？不需要。
部署提示：这一个 HTML 就是完整官网，不用数据库、不用后端、不加载外部资源。

电话守卫 · v2.72.0 · 单文件内嵌版
本地运行，不收集任何数据"""),

("02_GitHub首页", "GitHub · Change is constant. GitHub keeps you ahead.",
 "https://github.com/",
"""Copilot Fusion selects or combines models to balance quality, speed, and cost for the task.
Repository hosting, code review, and collaboration
AI coding agent for tasks, projects, and automated work
CI/CD and automation
Quality analysis, fixes, and enforcement
Vulnerability detection and response
Secret scanning and leak prevention
Cloud development environments

800M public and open source repositories
90% of the Fortune 100 uses GitHub

facebookresearch / faiss
A library for efficient similarity search and clustering of dense vectors.
175 new stars this week

sveltejs / svelte
web development for the rest of us
1795 new stars this week

PostHog / posthog
PostHog is the leading platform for building self-driving products. Our developer tools – AI observability, analytics, session replay, flags, experiments, error tracking, logs, and more – capture all the context agents need to diagnose problems, uncover opportunities, and ship fixes.
249 new stars this week

openai / whisper
Robust Speech Recognition via Large-Scale Weak Supervision
927 new stars this week

skypilot-org / skypilot
The AI Compute Platform for frontier teams.
37 new stars this week

windmill-labs / windmill
Code-first platform for workflows, apps and AI agents.
96 new stars this week

saadeghi / daisyui
The most popular, free and open-source Tailwind CSS component library
102 new stars this week

cli / cli
GitHub's official command line tool
158 new stars this week

rust-unofficial / awesome-rust
A curated list of Rust code and resources.
202 new stars this week

Devolutions / UniGetUI
UniGetUI: The Graphical Interface for your package managers
184 new stars this week

kubescape / kubescape
Kubescape is an open-source Kubernetes security platform for your IDE, CI/CD pipelines, and clusters.
72 new stars this week

docker / compose
Define and run multi-container applications with Docker
752 new stars this week

Every project adds something new to the community. Explore what developers are building across GitHub, then create an account and contribute your own."""),

("03_GitHubPages文档", "GitHub Pages 文档 - GitHub 文档",
 "https://pages.github.com/",
"""GitHub Pages turns any GitHub repository into a live website—no separate hosting required.
GitHub Pages supports using custom domains, or changing the root of your site's URL from the default, like octocat.github.io, to any domain you own.
Jekyll is a static site generator with built-in support for GitHub Pages.
If Jekyll encounters an error building your GitHub Pages site locally or on GitHub, you'll receive an error message with more information.
You can personalize your Jekyll site by adding and customizing a theme.
You can add a new page or post to your Jekyll site on GitHub Pages.
You can configure your GitHub Pages site to publish when changes are pushed to a specific branch, or you can write a GitHub Actions workflow to publish your site.
You can display a custom 404 error page when people try to access nonexistent pages on your site.
You can create a GitHub Pages site in a new or existing repository.
You can use Jekyll to create a GitHub Pages site in a new or existing repository.
All Docs are open source. See something's wrong or unclear? Submit a pull request.
GitHub Inc. © 2026 Terms Privacy Status Pricing"""),

("04_小飞机网盘", "小飞机网盘",
 "https://share.feijipan.com/s/XcyGO4fr",
"""分享文件
We're sorry but disk-vue doesn't work properly without JavaScript enabled. Please enable it to continue.

【如实标注】这是 Vue SPA 的 JS 占位文本，不是完整网盘页面。
整页导出拿到的是当前 DOM 里真实存在的文字；App 内 WebView 的 JS 是开着的，
实际浏览时能看到完整页面，但「导出当前 DOM」在脚本未渲染的快照里只会得到这一句。"""),
]


def header(title, url, body):
    return (f"《{title}》· 整页导出\n"
            f"网页地址：{url}\n"
            f"导出时间：{datetime.now().strftime('%Y-%m-%d %H:%M')}（Asia/Shanghai）\n"
            f"正文字符：{len(body)} · 页面链接 0 条\n"
            f"────────────────────────\n\n{body}\n\n"
            f"────────────────────────\n{FOOT}\n")


def make_txt(path, text):
    with open(path, 'wb') as f:
        f.write(b'\xef\xbb\xbf')
        f.write(text.encode('utf-8'))


def make_pdf(path, text):
    c = canvas.Canvas(path, pagesize=A4)
    w, h = A4
    c.setFont('WQY', 10)
    lines = []
    for para in text.split('\n'):
        if not para:
            lines.append('')
        else:
            for i in range(0, len(para), 42):
                lines.append(para[i:i + 42])
    per, page = 44, 1
    for s in range(0, len(lines), per):
        y = h - 44
        for ln in lines[s:s + per]:
            c.drawString(38, y, ln)
            y -= 18
        c.drawCentredString(w / 2, 26, f"— {page} —")
        c.showPage()
        page += 1
    c.save()


def make_docx(path, text):
    d = Document()
    st = d.styles['Normal']
    st.font.name = 'WenQuanYi Micro Hei'
    st.font.size = Pt(10.5)
    st.element.rPr.rFonts.set(qn('w:eastAsia'), 'WenQuanYi Micro Hei')
    for ln in text.split('\n'):
        d.add_paragraph(ln)
    d.save(path)


files = []
for slug, title, url, body in PAGES:
    text = header(title, url, body)
    for ext, fn in [('txt', make_txt), ('pdf', make_pdf), ('docx', make_docx)]:
        p = os.path.join(OUT, f'{slug}_整页.{ext}')
        fn(p, text)
        files.append(p)
        print(' ', os.path.basename(p), os.path.getsize(p), 'B')

note = os.path.join(OUT, '说明.txt')
with open(note, 'w', encoding='utf-8') as f:
    f.write("整页导出 · 效果样例（12 份 = 4 个页面 × 3 种格式）\n\n")
    f.write("页面来自本轮对话里用户提供的四份文档：\n"
            "01 电话守卫官网（单文件内嵌版说明文本）\n"
            "02 GitHub 首页\n"
            "03 pages.github.com 文档\n"
            "04 小飞机网盘（Vue 占位页）\n\n")
    f.write("如实说明：\n"
            "· 这些是**页面文本快照的导出效果**，不是 App 实时抓取的 HTML；\n"
            "· App 内由 WebPageExporter.java 从当前 WebView 的 DOM 现取现导；\n"
            "· PDF 这里用 reportlab + 文泉驿微米黑出等效排版预览，"
            "App 内走系统 PdfDocument + Canvas，中文都不乱码；\n"
            "· DOCX 这里用 python-docx，App 内由纯 Java 手写最小 OOXML；\n"
            "· 导的是可见文字与链接清单，不是截图；图片画面 / canvas / 跨域 iframe 不在其中；\n"
            "· 04 那份只会得到 Vue 的 JS 占位句，不假装拿到了完整网盘页面。\n")
files.insert(0, note)

with zipfile.ZipFile(ZIP, 'w', zipfile.ZIP_DEFLATED) as z:
    for p in files:
        z.write(p, os.path.basename(p))
print('ZIP', ZIP, os.path.getsize(ZIP), 'B |', len(files), '个文件')
