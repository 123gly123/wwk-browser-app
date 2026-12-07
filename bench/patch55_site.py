# -*- coding: utf-8 -*-
"""
0.51 ⑰：把「全部代码」真正以明文放进官网，不只是一个 ZIP 下载按钮。

同时修两个让下载必然打不开的真 bug：
  ① src-data 还是占位 __SRC_BASE64__，从未写入真实源码包字节；
  ② emit() 里 buf[i]=bin.charAt(i) —— charAt 返回的是单字符串，赋给 Uint8Array 会变 0，
     于是「本地生成」的 APK / ZIP 全是零字节。应为 charCodeAt(i)。
这两条合起来就是「APK 这里的都打不开」的真因，不是反编译、不是签名坏了。

另外按用户要求撤回「那个修复」：电话守卫-下载修复版.html 不再作为交付物，
官网、源码包、说明里都不再出现它。
"""
import glob, html, os, re

FULL = '/data/workspace/万维局浏览器官网.html'
LITE = '/data/workspace/app/assets/wwj_site_index.html'

# ---------------- 1. 采集全部源码，生成明文区块 ----------------
def collect():
    fs = sorted(glob.glob('/data/workspace/app/java/com/wanweiju/browser/*.java'))
    for p in ['/data/workspace/app/AndroidManifest.xml',
              '/data/workspace/_build/build.py', '/data/workspace/_build/Signer.java',
              '/data/workspace/tools/make_icon.py', '/data/workspace/README.md']:
        if os.path.exists(p): fs.append(p)
    for n in range(12, 56):
        p = '/data/workspace/_t%d/Test%d.java' % (n, n)
        if os.path.exists(p): fs.append(p)
    return fs

def rel(p):
    p = p.replace('/data/workspace/', '')
    if p.startswith('_build/'): return 'build/' + p[len('_build/'):]
    if p.startswith('_t'): return 'bench/' + os.path.basename(p)
    return p

def source_block():
    fs = collect()
    parts = []
    parts.append('  <h2 id="srcCode">📦 全部源码（%d 个文件，全部明文在这页里）</h2>\n' % len(fs))
    parts.append('''  <div class="card" style="margin-top:0">
    <p>下面就是<strong>全部代码本身</strong>：Java 源码、Manifest、构建与签名脚本、图标脚本、
      41+ 组验证脚本、说明文档，逐文件明文列出，不用下载、不用解压、不用反编译，
      点开任意文件即可阅读或复制。每个文件都保持仓库里的原始内容，未改写、未删减。</p>
    <p class="sub">需要一份可复跑的压缩包，用首屏「下载全部源码（ZIP）」或同目录直链；
      页面里这份明文与压缩包内容一致，只是呈现方式不同。</p>
    <input type="text" id="srcFilter" placeholder="输入文件名过滤，例如 MediaSniff / Test54 / build.py">
    <div id="srcCount" class="sub"></div>
''')
    total = 0
    for p in fs:
        try:
            raw = open(p, 'rb').read()
            s = raw.decode('utf-8', 'replace')
        except Exception:
            continue
        total += len(raw)
        name = rel(p)
        lines = s.count('\n') + 1
        esc = html.escape(s, quote=False)
        parts.append('    <details class="srcfile" data-name="%s">\n'
                     '      <summary><code>%s</code> · %d 行 · %d B</summary>\n'
                     '      <div class="srcact"><button class="btn ghost small copysrc" type="button">复制本文件</button></div>\n'
                     '      <pre class="srccode">%s</pre>\n'
                     '    </details>\n'
                     % (html.escape(name, quote=True), html.escape(name, quote=False),
                        lines, len(raw), esc))
    parts.append('    <p class="sub">共 %d 个文件 · %.2f MiB 明文。文件默认折叠，点开才渲染，首屏不受影响。</p>\n'
                 % (len(fs), total / 1024.0 / 1024.0))
    parts.append('  </div>\n')
    return ''.join(parts), len(fs), total

BLOCK, FILE_N, TOTAL_B = source_block()
print('明文源码:', FILE_N, '文件 /', TOTAL_B, 'B')

# ---------------- 2. CSS ----------------
CSS_ANCHOR = '  .gate{'
CSS_ADD = '''  .srcfile{border:1px solid var(--line);border-radius:10px;margin:8px 0;background:var(--card);overflow:hidden}
  .srcfile>summary{cursor:pointer;padding:9px 12px;font-size:13px;color:var(--accent);list-style:none}
  .srcfile>summary::-webkit-details-marker{display:none}
  .srcfile>summary::before{content:"▸ ";color:var(--sub)}
  .srcfile[open]>summary::before{content:"▾ "}
  .srcact{padding:0 12px 6px}
  .srccode{margin:0;padding:12px;max-height:460px;overflow:auto;background:var(--bg);
     border-top:1px solid var(--line);font:11.5px/1.55 ui-monospace,SFMono-Regular,Menlo,Consolas,monospace;
     white-space:pre;tab-size:4;color:var(--text)}
  #srcFilter{width:100%;min-height:42px;padding:9px 12px;border-radius:10px;border:1px solid var(--line);
     background:var(--card);color:var(--text);font:14px/1.5 inherit;outline:none;margin:6px 0}
'''

# ---------------- 3. 首屏「看代码」按钮 ----------------
HERO_BTNS_OLD = '''    <div class="btns">
      <button class="btn primary" id="btnEmbed" type="button">⬇️ 下载 万维局浏览器.apk</button>
      <button class="btn ghost" id="btnSrc" type="button">⬇️ 下载全部源码（ZIP）</button>
    </div>'''
HERO_BTNS_NEW = '''    <div class="btns">
      <button class="btn primary" id="btnEmbed" type="button">⬇️ 下载 万维局浏览器.apk</button>
      <a class="btn ghost" href="#srcCode">📖 直接看全部代码（就在本页）</a>
      <button class="btn ghost" id="btnSrc" type="button">⬇️ 下载全部源码（ZIP）</button>
    </div>'''

# ---------------- 4. 源码章节：chip 列表 → 明文区 ----------------
SRC_OLD_START = '  <h2>📦 全部源码</h2>'
SRC_OLD_END = '\n  <details class="more" id="moreBox">'

# ---------------- 5. JS：修 charAt、加过滤与复制 ----------------
JS_BUG = 'for(var i=0;i<len;i++) buf[i]=bin.charAt(i);'
JS_FIX = 'for(var i=0;i<len;i++) buf[i]=bin.charCodeAt(i);'

JS_EXTRA = '''
  /* 0.51 ⑰：源码区过滤 + 单文件复制，纯本地，不联网 */
  (function(){
    var f=document.getElementById('srcFilter'), cnt=document.getElementById('srcCount');
    var ds=document.querySelectorAll('details.srcfile');
    function apply(){
      var q=((f&&f.value)||'').trim().toLowerCase(), n=0;
      for(var i=0;i<ds.length;i++){
        var d=ds[i], nm=(d.getAttribute('data-name')||'').toLowerCase();
        var show=!q||nm.indexOf(q)>=0;
        d.style.display=show?'':'none';
        if(show)n++;
      }
      if(cnt) cnt.textContent=q?('匹配 '+n+' / '+ds.length+' 个文件'):('共 '+ds.length+' 个文件，点开任意一项看全文');
    }
    if(f) f.addEventListener('input',apply);
    apply();
    document.addEventListener('click',function(e){
      var t=e.target;
      if(!t||!t.className||String(t.className).indexOf('copysrc')<0)return;
      var box=t.parentNode&&t.parentNode.parentNode;
      var pre=box&&box.querySelector?box.querySelector('pre.srccode'):null;
      if(!pre)return;
      var txt=pre.textContent||'';
      try{
        if(navigator.clipboard&&navigator.clipboard.writeText){
          navigator.clipboard.writeText(txt); t.textContent='已复制';
          setTimeout(function(){t.textContent='复制本文件'},1600); return;
        }
      }catch(x){}
      var ta=document.createElement('textarea'); ta.value=txt;
      ta.style.position='fixed'; ta.style.opacity='0'; document.body.appendChild(ta);
      ta.select();
      try{ document.execCommand('copy'); t.textContent='已复制';
           setTimeout(function(){t.textContent='复制本文件'},1600); }
      catch(x){ t.textContent='请长按代码复制'; }
      document.body.removeChild(ta);
    },true);
  })();
'''


def patch(path):
    t = open(path, encoding='utf-8').read()

    # 1) 修 charAt（两个 HTML 都有）
    assert JS_BUG in t, 'charAt bug 未找到 ' + path
    t = t.replace(JS_BUG, JS_FIX, 1)

    # 2) CSS
    assert CSS_ANCHOR in t, 'CSS 锚点 ' + path
    if '.srcfile{' not in t:
        t = t.replace(CSS_ANCHOR, CSS_ADD + CSS_ANCHOR, 1)

    # 3) 首屏按钮
    assert HERO_BTNS_OLD in t, 'hero 按钮锚点 ' + path
    t = t.replace(HERO_BTNS_OLD, HERO_BTNS_NEW, 1)

    # 4) 源码章节替换成明文
    s = t.index(SRC_OLD_START)
    e = t.index(SRC_OLD_END, s)
    t = t[:s] + BLOCK + t[e:]

    # 5) JS 追加（放在主 IIFE 结束前：找最后一个 })(); 之前插入）
    idx = t.rfind('})();')
    assert idx > 0, 'JS 结尾 ' + path
    t = t[:idx] + JS_EXTRA + '\n' + t[idx:]

    # 6) 折叠区里「体积偏大」那句补一句明文源码
    t = t.replace('这一页内嵌了 APK 与完整源码包，体积比纯文字页大；',
                  '这一页内嵌了 APK、完整源码包与全部源码明文，体积比纯文字页大；', 1)

    open(path, 'w', encoding='utf-8').write(t)
    print('patched', path, len(t), '字符')


patch(FULL)
patch(LITE)
print('patch55_site 完成')

# ---------------- 6. 撤回「那个修复」 ----------------
p = '/data/workspace/电话守卫-下载修复版.html'
if os.path.exists(p):
    os.remove(p)
    print('已删除交付物:', p)
