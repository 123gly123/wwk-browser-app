# -*- coding: utf-8 -*-
"""
0.61：用户要的是「那个 HTML（官网本体）」系统打开就能看到源码，
不是另给一份纯源码页。refresh_src.py 已把源码区从 <details> 折叠改成平铺，
这里同步官网与轻量版里依赖旧结构的地方，全部幂等：

  ① JS 过滤选择器 details.srcfile → .srcfile（div 也能被选中）
  ② 过滤提示「点开任意一项看全文」→「全部默认展开，往下滚即可」
  ③ 注入 .srcfile / .srcname / .srccode 样式（不支持 CSS 的查看器仍能看到 pre 纯文本）
  ④ 在源码区前加一句「这一页本身就含全部源码」的提示（不依赖脚本）

刻意不动：内嵌 base64 数据块的位置（本来就在所有可见内容之后、主 JS 之前，
是系统查看器最友好的排布），不动下载按钮逻辑，不动任何交付物数量。
"""
import os, re

WS = '/data/workspace'
FILES = [WS + '/万维局浏览器官网.html', WS + '/app/assets/wwj_site_index.html']

CSS_S, CSS_E = '/* WWJ_SRC_CSS_START */', '/* WWJ_SRC_CSS_END */'
CSS = CSS_S + '''
.srcfile{border:1px solid var(--line,#2a3d5e);border-radius:10px;padding:12px;margin:0 0 14px}
.srcname{color:var(--accent,#7cf9ff);font-size:13px;line-height:1.5;word-break:break-all;margin:0 0 8px}
.srcact{margin-bottom:6px}
.srccode{white-space:pre-wrap;word-break:break-word;max-height:none}
''' + CSS_E

HINT_S, HINT_E = '<!-- WWJ_SRC_HINT_START -->', '<!-- WWJ_SRC_HINT_END -->'
HINT = HINT_S + '''
  <div class="note">
    <p><strong>📄 这一页本身就含全部源码</strong>：往下滚就是逐文件明文，
      <strong>默认展开、不用点开、不用执行任何脚本</strong>；
      用系统自带 HTML 查看器、文件管理器预览打开这一份 HTML 也直接读得到。</p>
    <p class="sub">页面后半段几 MB 是内嵌安装包与源码包的 base64，只给「立即下载」按钮用，
      排在全部可见内容之后，不影响前面读源码。源码区在页面很靠前的位置，
      系统查看器即使只读开头，也能先看到介绍与源码。</p>
  </div>
''' + HINT_E


def apply(path):
    t = open(path, encoding='utf-8').read()
    before = t

    # ① / ② JS：选择器与提示
    t = t.replace("querySelectorAll('details.srcfile')", "querySelectorAll('.srcfile')")
    t = t.replace('点开任意一项看全文', '全部默认展开，往下滚即可')

    # ③ CSS：幂等替换或插入
    css_pat = re.compile(re.escape(CSS_S) + r'.*?' + re.escape(CSS_E), re.S)
    if css_pat.search(t):
        t = css_pat.sub(lambda m: CSS, t, count=1)
    else:
        assert '</style>' in t, '找不到 </style>: ' + path
        t = t.replace('</style>', CSS + '\n</style>', 1)

    # ④ 提示：幂等替换或插在源码区 h2 之前
    hint_pat = re.compile(re.escape(HINT_S) + r'.*?' + re.escape(HINT_E), re.S)
    if hint_pat.search(t):
        t = hint_pat.sub(lambda m: HINT, t, count=1)
    else:
        anchor = '<h2 id="srcCode">'
        assert anchor in t, '找不到源码区锚点: ' + path
        t = t.replace(anchor, HINT + '\n  ' + anchor, 1)

    open(path, 'w', encoding='utf-8').write(t)
    print('修复', os.path.basename(path), len(before), '→', len(t), '字符',
          '| 平铺 srcfile:', t.count('<div class="srcfile"'),
          '| 残留 details.srcfile:', t.count('<details class="srcfile"'),
          '| JS 选择器:', "querySelectorAll('.srcfile')" in t)
    assert '<details class="srcfile"' not in t, '仍有折叠源码块'
    assert "querySelectorAll('.srcfile')" in t, 'JS 选择器没改'


for p in FILES:
    apply(p)
