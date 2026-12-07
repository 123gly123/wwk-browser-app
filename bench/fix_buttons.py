# -*- coding: utf-8 -*-
"""
0.62：官网按钮无响应修复 + 版本号对齐，幂等注入两个 HTML。

  ① 把主 <script> 从文件最末尾剪下来，前移到源码区之前（约 10 KB 处）。
     原位置在 16 MB 文件的最后，文档没解析完脚本不执行，用户点按钮全无反应。
  ② 新版主 JS（_t70/site_main.js）全部改成 document 事件委托 + 点击时才取元素，
     数据块没解析到时有限等待并给明确提示；「先预览」改成滚到源码区。
  ③ 首屏「版本」写死 0.51 → 从 AndroidManifest.xml 读 versionName +
     Changelog.CURRENT_TIME，生成 <dd id="verLine">，以后每版由本脚本同步。
  ④ .srcfile 加 content-visibility:auto，离屏 pre 不参与布局，主线程不再被 2.3 MiB 明文压满。
"""
import os, re

WS = '/data/workspace'
FILES = [WS + '/万维局浏览器官网.html', WS + '/app/assets/wwj_site_index.html']
JS = WS + '/_t70/site_main.js'
S, E = '<!-- WWJ_MAINJS_START -->', '<!-- WWJ_MAINJS_END -->'

mf = open(WS + '/app/AndroidManifest.xml', encoding='utf-8').read()
ver = re.search(r'versionName="([^"]+)"', mf).group(1)
cl = open(WS + '/app/java/com/wanweiju/browser/Changelog.java', encoding='utf-8').read()
stamp = re.search(r'CURRENT_TIME = "([^"]+)"', cl).group(1)

js = open(JS, encoding='utf-8').read()
block = S + '\n<script>\n' + js + '</script>\n' + E


def apply(path):
    t = open(path, encoding='utf-8').read()

    # ① 移除旧主 script（最后一个 <script>...</script>，不含 text/plain 数据块）
    j = t.rfind('<script>')
    k = t.find('</script>', j)
    assert j > 0 and k > j, '找不到主 script: ' + path
    t = t[:j] + t[k + len('</script>'):]

    # ② 幂等插入新主 script：放在 HINT 之前（没有 HINT 就放源码区 h2 之前）
    pat = re.compile(re.escape(S) + r'.*?' + re.escape(E), re.S)
    if pat.search(t):
        t = pat.sub(lambda m: block, t, count=1)
    else:
        anchor = '<!-- WWJ_SRC_HINT_START -->'
        if anchor not in t:
            anchor = '<h2 id="srcCode">'
        assert anchor in t, '找不到插入锚点: ' + path
        t = t.replace(anchor, block + '\n  ' + anchor, 1)

    # ③ 版本行对齐（写死的 0.5x / 0.6x 全替换成动态行）
    t = re.sub(r'(<dt>版本</dt><dd)[^>]*>[^<]*(</dd>)',
               lambda m: m.group(1) + ' id="verLine">' + ver + '（' + stamp
                         + '，Asia/Shanghai）' + m.group(2), t, count=1)
    assert 'id="verLine"' in t, '版本行替换失败: ' + path

    # ④ 离屏源码块不参与布局（不支持该属性的查看器仍直接读 pre 文本）
    css_extra = '/* WWJ_CV_START */\n.srcfile{content-visibility:auto;contain-intrinsic-size:auto 600px}\n/* WWJ_CV_END */'
    cv = re.compile(r'/\* WWJ_CV_START \*/.*?/\* WWJ_CV_END \*/', re.S)
    if cv.search(t):
        t = cv.sub(lambda m: css_extra, t, count=1)
    else:
        assert '</style>' in t
        t = t.replace('</style>', css_extra + '\n</style>', 1)

    open(path, 'w', encoding='utf-8').write(t)
    # 结构自检
    assert t.count('<script>') == 1, '主 script 数量不对'
    assert t.index(S) < t.index('id="srcCode"'), '主 script 没前移到源码区之前'
    assert t.index(S) < t.index('id="apk-data"'), '主 script 仍在内嵌数据之后'
    print('修复', os.path.basename(path), len(t), '字符 | 版本', ver, stamp,
          '| 主 JS 在', t.index(S), '| srcCode 在', t.index('id="srcCode"'),
          '| apk-data 在', t.index('id="apk-data"'))


for p in FILES:
    apply(p)
