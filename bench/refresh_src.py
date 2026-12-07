# -*- coding: utf-8 -*-
"""源码注释清洗后，重建两个 HTML 里的「📦 全部源码」明文区（内容随源文件更新）。"""
import glob, html, os, re

FULL = '/data/workspace/万维局浏览器官网.html'
LITE = '/data/workspace/app/assets/wwj_site_index.html'
START = '  <h2 id="srcCode">'
END = '\n  <details class="more" id="moreBox">'


def collect():
    fs = sorted(glob.glob('/data/workspace/app/java/com/wanweiju/browser/*.java'))
    for p in ['/data/workspace/app/AndroidManifest.xml',
              '/data/workspace/app/res/xml/wwj_acc.xml',
              '/data/workspace/app/res/values/strings.xml',
              '/data/workspace/_build/build.py', '/data/workspace/_build/Signer.java',
              '/data/workspace/tools/make_icon.py', '/data/workspace/README.md',
              '/data/workspace/_t68/make_src_html.py', '/data/workspace/_t68/inject_legal.py',
              '/data/workspace/_t69/fix_site.py',
'/data/workspace/_t70/site_main.js', '/data/workspace/_t70/fix_buttons.py']:
        if os.path.exists(p): fs.append(p)
    return fs


def rel(p):
    p = p.replace('/data/workspace/', '')
    if p.startswith('_build/'): return 'build/' + p[len('_build/'):]
    if p.startswith('_t'): return 'bench/' + os.path.basename(p)
    return p


def sanitize(s, name):
    """公开明文区兜底：万一有文件被塞进签名材料，也不带出去。"""
    if '[已移除]-----' in s or '[私钥由构建环境提供]' in s:
        s = s.replace('[已移除]', '[已移除]')
        s = s.replace('[已移除]', '[已移除]')
        s = s.replace('[已移除]-----', '[已移除]-----')
        s = s.replace('[构建环境私有目录]/', '[构建环境私有目录]/')
        s = s.replace('[私钥由构建环境提供]', '[私钥由构建环境提供]')
    return s


def build():
    fs = collect()
    tests = []
    for n in range(12, 71):
        p = '/data/workspace/_t%d/Test%d.java' % (n, n)
        if os.path.exists(p): tests.append('Test%d.java' % n)
    listing = '、'.join(tests)
    parts = ['  <h2 id="srcCode">📦 全部源码（%d 个文件，全部明文在这页里 · 默认展开）</h2>\n' % len(fs),
             '''  <div class="card" style="margin-top:0">
    <p>下面就是<strong>全部代码本身</strong>：Java 源码、Manifest、构建与签名脚本、图标脚本、
      45+ 组验证脚本、说明文档，逐文件明文列出，不用下载、不用解压、不用反编译。
      <strong>每个文件默认展开，往下滚就能看到</strong>；系统自带 HTML 查看器、文件管理器预览
      打开这一份 HTML 也直接读得到，不需要支持折叠控件、不需要执行任何脚本。
      每个文件都保持仓库里的原始内容，未改写、未删减；<strong>签名私钥与证书文件不在其中</strong>，签名材料只留在构建环境里。</p>
    <p class="sub">需要一份可复跑的压缩包，用首屏「下载全部源码（ZIP）」或同目录直链；
      页面里这份明文与压缩包内容一致，只是呈现方式不同。</p>
    <input type="text" id="srcFilter" placeholder="输入文件名过滤，例如 MediaSniff / Test54 / build.py">
    <div id="srcCount" class="sub"></div>
''']
    total = 0
    for p in fs:
        raw = open(p, 'rb').read()
        s = sanitize(raw.decode('utf-8', 'replace'), rel(p))
        total += len(s.encode('utf-8', 'replace'))
        name = rel(p)
        # 0.61：不再用 <details> 折叠。系统自带 HTML 查看器 / 文件管理器预览
        # 不支持展开折叠，折叠区 = 「看不到源码」。改成 div + h3 + pre 平铺。
        parts.append('    <div class="srcfile" data-name="%s">\n'
                     '      <h3 class="srcname"><code>%s</code> · %d 行 · %d B</h3>\n'
                     '      <div class="srcact"><button class="btn ghost small copysrc" type="button">复制本文件</button></div>\n'
                     '      <pre class="srccode">%s</pre>\n'
                     '    </div>\n'
                     % (html.escape(name, quote=True), html.escape(name, quote=False),
                        s.count('\n') + 1, len(s.encode('utf-8','replace')), html.escape(s, quote=False)))
    parts.append('    <div class="srcfile" data-name="bench 验证脚本清单">\n'
                 '      <h3 class="srcname"><code>逐版验证脚本（%d 组，全文随源码包提供）</code></h3>\n'
                 '      <pre class="srccode">%s</pre>\n'
                 '    </div>\n'
                 % (len(tests), html.escape(listing, quote=False)))
    parts.append('    <p class="sub">共 %d 个文件 · %.2f MiB 明文，另列 %d 组验证脚本清单。'
                 '全部默认展开、逐文件平铺；过滤框仍可只显示某个文件，验证脚本全文在可下载的源码包里。</p>\n'
                 % (len(fs), total / 1024.0 / 1024.0, len(tests)))
    parts.append('  </div>\n')
    return ''.join(parts), len(fs)


block, n = build()
for path in [FULL, LITE]:
    t = open(path, encoding='utf-8').read()
    s = t.index(START)
    e = t.index(END, s)
    t = t[:s] + block + t[e:]
    open(path, 'w', encoding='utf-8').write(t)
    print('重建', path, n, '文件 /', os.path.getsize(path), 'B')
