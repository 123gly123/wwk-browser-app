# -*- coding: utf-8 -*-
"""
0.52 下载链路修复（不升 versionCode，仍是 0.51 修订版）

用户举证：单文件内嵌版官网（18 MB base64 内嵌 APK）在 App 内置预览里下载失败，
「其他的也会」——包括本会话交付的万维局浏览器官网（同样是内嵌 + Blob 方案）。

真因不是链接写错，是平台策略：
  · App 内置 WebView 通常没有实现网页下载能力，会吞掉 a.download / Blob URL /
    data: 链接 / 隐藏 iframe 触发的 APK 下载；
  · 十几 MB 的 base64 单页在手机预览器里容易白屏、解码吃内存；
  · 真正能下的只有「真实 HTTPS 直链 + 系统浏览器」或「对话里的 APK 附件卡片」。

改法：
  ① 自动检测受限 UA，顶部弹引导卡，主按钮改「复制直链」而不是白等一个必失败的请求；
  ② 内嵌从「推荐」降级为「仅系统浏览器可用的离线兜底」，状态只写「已发起」，不假装成功；
  ③ 主推真实直链，给复制直链 / 复制本页地址 / 系统浏览器打开三个出口；
  ④ 文案逐条写明平台拦截与 18 MB 单页白屏，不写「解决一切」；
  ⑤ 同步内置轻量版（不含内嵌数据，正好主推直链）。
"""
import re, sys

FILES = ['/data/workspace/万维局浏览器官网.html',
         '/data/workspace/app/assets/wwj_site_index.html']

# ---------- CSS：引导卡样式 ----------
CSS_ANCHOR = '''  .tag{display:inline-block;font-size:11px;padding:2px 8px;border-radius:999px;background:var(--bg);border:1px solid var(--line);color:var(--sub);margin-left:6px}
'''
CSS_ADD = '''  .gate{display:none;border:1px solid var(--warn);background:var(--warnbg);border-radius:16px;padding:16px;margin-top:14px}
  .gate h3{margin:0 0 8px;color:var(--warn);font-size:16px}
  .gate .tag{background:transparent}
'''

# ---------- 下载区整块替换 ----------
OLD_BLOCK_START = '''  <div class="card">
    <h2 style="margin-top:4px">先说清楚：为什么之前「这里面下载不了」</h2>'''
OLD_BLOCK_END = '''       页面不会假装下载成功，按钮状态会如实提示。
    </div>
  </div>
'''

NEW_BLOCK = '''  <div class="gate" id="envGate">
    <h3>⚠️ 当前在 App 内置浏览器里，网页下载会被拦</h3>
    <p class="sub" id="envGateMsg"></p>
    <p class="sub">最稳的三步：① 点右上角「···」→「在浏览器中打开」；② 或复制下面的直链，粘到系统浏览器地址栏；
      ③ 或<strong>直接点对话里那张 APK 文件卡片</strong>（最轻，不经过网页下载）。</p>
    <div class="btns">
      <button class="btn ghost small" id="btnCopyPage" type="button">复制本页地址</button>
      <button class="btn ghost small" id="btnCopyDirect" type="button">复制 APK 直链</button>
    </div>
    <div id="gateMsg" class="sub"></div>
  </div>

  <div class="card">
    <h2 style="margin-top:4px">先说清楚：为什么「这里面下载不了」</h2>
    <div class="callout warn">
      两个坑叠在一起，<strong>主因不是链接写错，也不是文件坏了</strong>：<br>
      ① <strong>平台拦截</strong>：微信 / QQ / 元宝 / 钉钉 / 支付宝等 App 的内置网页容器，
      通常<strong>没有实现网页下载能力</strong>，会直接吞掉 <code>a.download</code>、
      Blob URL、<code>data:</code> 链接和隐藏 iframe 触发的 APK 下载。
      这类环境里点一百次「立即下载」都一样没反应。<br>
      ② <strong>路径与体积</strong>：只写相对路径 <code>href="xxx.apk"</code> 时，
      APK 必须和 HTML 同目录；另外把十几 MB 安装包整段 base64 塞进单个 HTML，
      在手机预览器里容易白屏、解码吃内存。
    </div>
    <p class="sub">所以这一版<strong>不再把「内嵌直下」标成推荐</strong>：它只在实现了下载能力的系统浏览器里可用，
    作为离线兜底。真正稳的是「真实 HTTPS 直链 + 系统浏览器」和「对话里的 APK 文件卡片」。
    页面不会假装下载成功。</p>
  </div>

  <h2>⬇️ 下载 APK（按当前环境选通道）</h2>
  <div class="card" style="margin-top:0">
    <h3 style="margin-top:0">通道 A · 真实 HTTPS 直链 <span class="tag">系统浏览器里最稳</span></h3>
    <p class="sub">APK 必须由静态服务器<strong>直接返回文件字节</strong>，响应头为
      <code>Content-Type: application/vnd.android.package-archive</code>，不要用会渲染成 HTML 的中间页。
      把 APK 与本页放同一仓库根目录后，下面这个按钮就是真实直链；也可在通道 C 填自己的 Pages / 对象存储地址。</p>
    <div class="btns">
      <a class="btn primary" id="btnDirect" href="万维局浏览器.apk" download>⬇️ 用系统浏览器打开直链下载</a>
      <button class="btn ghost small" id="btnCopyDirect2" type="button">复制直链</button>
    </div>
    <div id="directMsg" class="sub"></div>

    <h3>通道 B · 页面内嵌离线兜底 <span class="tag">仅系统浏览器可用</span></h3>
    <p class="sub">APK 字节内嵌在本页，点按钮由浏览器本地生成文件。<strong>App 内置预览里这一步大概率被吞</strong>，
      此时请回到通道 A / 通道 C，或点对话里的附件。当前这一份与交付的 APK 逐字节一致，校验值见下。</p>
    <div class="btns">
      <button class="btn ghost" id="btnEmbed" type="button">⬇️ 本地生成 万维局浏览器.apk</button>
      <button class="btn ghost small" id="btnSha" type="button">复制 SHA-256</button>
    </div>
    <div id="embedMsg" class="sub"></div>

    <h3>通道 C · 自定义下载地址 <span class="tag">APK 放在别处时用</span></h3>
    <p class="sub">填一个 URL 前缀或完整地址（例如 <code>https://你的名字.github.io/仓库名/</code>），再点拼接下载。</p>
    <input type="url" id="baseUrl" placeholder="https://用户名.github.io/仓库名/  或  https://…/万维局浏览器.apk">
    <div class="btns">
      <button class="btn ghost small" id="btnCustom" type="button">用这个地址下载</button>
      <button class="btn ghost small" id="btnCopyName" type="button">复制文件名</button>
      <button class="btn ghost small" id="btnCopyPage2" type="button">复制本页地址</button>
    </div>
    <div id="customMsg" class="sub"></div>

    <h3>这一份文件的信息</h3>
    <dl class="kv">
      <dt>版本</dt><dd>__KEEP_VERSION__</dd>
      <dt>文件名</dt><dd>万维局浏览器.apk</dd>
      <dt>大小</dt><dd>__KEEP_SIZE__</dd>
      <dt>SHA-256</dt><dd><code id="shaText">__KEEP_SHA__</code></dd>
      <dt>签名</dt><dd>V1 + V2 + V3，包名 <code>com.wanweiju.browser</code>，与旧版同一证书，可直接覆盖安装</dd>
    </dl>
    <div class="callout ok" id="embedOk" style="display:none">已向浏览器发起下载请求。
      <strong>浏览器是否真的保存了文件，页面无法确认</strong>；若没看到下载提示，请按下面备用方式操作，不会假装成功。</div>
    <div class="note">
      点了没反应，按顺序看：① 是不是在 App 内置预览里（顶部会出现红色提示）→ 右上角「在浏览器中打开」；
      ② 换 Chrome / 系统浏览器打开本页再点通道 A；③ 用通道 C 填能直连 APK 的地址；
      ④ <strong>直接点对话里的「万维局浏览器.apk」附件卡片</strong>，这条最轻最可靠。
      页面不会假装下载成功，按钮状态只写「已发起」。
    </div>
  </div>
'''

# ---------- 执行脚本整段替换 ----------
OLD_JS = '''  if(!data){
    embedBtn.disabled=true;
    say('这是轻量版（用于发布到 Pages），不含内嵌 APK。请用通道 B 或通道 C，并把 APK 放到同目录。');
  }else{'''

NEW_JS_HEAD = '''  /* 0.52：受限环境检测。App 内置 WebView 通常没有 DownloadListener，
     会吞掉 a.download / Blob / data: / iframe 发起的 APK 下载。 */
  var ua=navigator.userAgent||'';
  var RESTRICTED=/(micromessenger|mqqbrowser|qq\\/|\\bqqbrows|weibo|dingtalk|alipay|yuanbao|ucbrowser|quark|baiduboxapp|sogoumobilebrowser|liebao|360browser|miuibrowser|vivobrowser|huaweibrowser|oppobrowser)/i;
  var embedded=RESTRICTED.test(ua);
  var gate=document.getElementById('envGate'), gateMsg=document.getElementById('gateMsg');
  var directInput=document.getElementById('baseUrl');

  function gsay(t){ if(gateMsg) gateMsg.textContent=t; }
  function dmsg(t){ var d=document.getElementById('directMsg'); if(d) d.textContent=t; }
  function joinUrl(v){
    if(!v) return '';
    if(v.charAt(v.length-1)==='/') return v+encodeURIComponent(NAME);
    if(/\\.apk(\\?|#|$)/i.test(v)) return v;
    return v.replace(/\\/?$/,'/')+encodeURIComponent(NAME);
  }
  function directUrl(){
    var v=directInput?directInput.value.trim():'';
    if(v) return joinUrl(v);
    try{ return new URL(NAME, location.href).href; }catch(e){}
    var h=location.href||'', i=h.lastIndexOf('/');
    return i>=0 ? h.substring(0,i+1)+NAME : NAME;
  }
  function copy2(text,label,where){
    try{
      if(navigator.clipboard&&navigator.clipboard.writeText){
        navigator.clipboard.writeText(text);
        if(where==='gate') gsay('已复制'+label); else if(where==='direct') dmsg('已复制'+label); else say('已复制'+label);
        return;
      }
    }catch(e){}
    var ta=document.createElement('textarea'); ta.value=text;
    ta.style.position='fixed'; ta.style.opacity='0'; document.body.appendChild(ta);
    ta.select();
    try{ document.execCommand('copy');
      if(where==='gate') gsay('已复制'+label); else if(where==='direct') dmsg('已复制'+label); else say('已复制'+label);
    }catch(e){
      if(where==='gate') gsay('复制失败，请长按地址手动复制'); else say('复制失败，请长按下方文字手动复制');
    }
    document.body.removeChild(ta);
  }

  if(embedded && gate){
    gate.style.display='block';
    var gm=document.getElementById('envGateMsg');
    if(gm) gm.textContent='检测到当前网页在 App 内置容器里打开（UA：'+ua.slice(0,90)+'）。这类环境通常没有实现网页下载能力，会直接吞掉页面发起的 APK 下载；这不是链接写错，也不是安装包坏了。请用系统浏览器打开，或复制直链。';
    var bd=document.getElementById('btnEmbed');
    if(bd) bd.textContent='⚠️ 当前环境不能直下 · 复制直链';
  }

  /* 四个复制 / 直链出口 */
  function bind(id,fn){ var b=document.getElementById(id); if(b) b.addEventListener('click',fn); }
  bind('btnCopyDirect', function(){ copy2(directUrl(),' APK 直链','gate'); });
  bind('btnCopyDirect2', function(){ copy2(directUrl(),' APK 直链','direct'); });
  bind('btnCopyPage', function(){ copy2(location.href,' 本页地址','gate'); });
  bind('btnCopyPage2', function(){ copy2(location.href,' 本页地址'); });
  bind('btnDirect', function(e){
    if(embedded){ e.preventDefault(); copy2(directUrl(),' APK 直链','direct');
      dmsg('当前环境会拦掉直链，已复制地址；请粘到系统浏览器打开。'); }
  });

  if(!data){
    embedBtn.disabled=true;
    say('这是轻量版（用于发布到 Pages），不含内嵌 APK。请用通道 A（真实直链）或通道 C，并把 APK 放到同目录。');
  }else{'''

OLD_EMBED_CLICK = '''      embedBtn.addEventListener('click',function(){
        try{'''
NEW_EMBED_CLICK = '''      embedBtn.addEventListener('click',function(){
        if(embedded){
          copy2(directUrl(),' APK 直链','gate');
          gsay('当前环境会吞掉本地生成的文件，已复制直链；请粘到系统浏览器打开。没有让你白等一次必失败的请求。');
          return;
        }
        try{'''

OLD_EMBED_SAY = '''          say('已向浏览器发起下载（'+NAME+'）。若没看到下载提示，请看下方排查顺序。');'''
NEW_EMBED_SAY = '''          say('已向浏览器发起下载请求（'+NAME+'）。页面无法确认浏览器是否真的保存了文件；若没看到下载提示，请用通道 A/C 或对话里的附件。');'''

OLD_CUSTOM = '''    cm.textContent='将打开：'+url;
    window.location.href=url;
  });'''
NEW_CUSTOM = '''    if(embedded){
      cm.textContent='当前环境会拦掉直链跳转，地址如下，请复制到系统浏览器打开：'+url;
      copy2(url,' 直链');
      return;
    }
    cm.textContent='将打开：'+url;
    window.location.href=url;
  });'''


def patch(path):
    t = open(path, encoding='utf-8').read()

    # 1) CSS
    assert CSS_ANCHOR in t, 'CSS 锚点 ' + path
    if '.gate{' not in t:
        t = t.replace(CSS_ANCHOR, CSS_ANCHOR + CSS_ADD, 1)

    # 2) 下载区整块：保留版本 / 大小 / SHA 的真实值
    s = t.index(OLD_BLOCK_START)
    e = t.index('\n  <h2>做到了什么 / 做不到什么</h2>', s)
    old = t[s:e]
    mt = re.search(r'<dt>版本</dt><dd>(.*?)</dd>', old)
    ms = re.search(r'<dt>大小</dt><dd>(.*?)</dd>', old)
    mh = re.search(r'<code id="shaText">(.*?)</code>', old)
    assert mt and ms and mh, '文件信息锚点 ' + path
    block = (NEW_BLOCK.replace('__KEEP_VERSION__', mt.group(1))
                      .replace('__KEEP_SIZE__', ms.group(1))
                      .replace('__KEEP_SHA__', mh.group(1)))
    t = t[:s] + block + t[e:]

    # 3) JS
    assert OLD_JS in t, 'JS 头锚点 ' + path
    t = t.replace(OLD_JS, NEW_JS_HEAD, 1)
    assert OLD_EMBED_CLICK in t, 'embed click 锚点 ' + path
    t = t.replace(OLD_EMBED_CLICK, NEW_EMBED_CLICK, 1)
    assert OLD_EMBED_SAY in t, 'embed say 锚点 ' + path
    t = t.replace(OLD_EMBED_SAY, NEW_EMBED_SAY, 1)
    assert OLD_CUSTOM in t, 'custom 锚点 ' + path
    t = t.replace(OLD_CUSTOM, NEW_CUSTOM, 1)

    # 4) 功能卡片补一条「做不到」
    anchor = '''    <div class="item"><b>📚 搜索与来源</b>'''
    add = '''    <div class="item"><b>⬇️ APK 网页下载</b>
      <span class="yes">系统浏览器里可用真实 HTTPS 直链；内嵌数据作离线兜底；大小与 SHA-256 可复制核对</span>
      <span class="no">App 内置预览会拦掉网页发起的 APK 下载，必须跳系统浏览器或点附件卡片 —— 这不是页面能修好的</span></div>
'''
    assert anchor in t, '卡片锚点 ' + path
    if '<b>⬇️ APK 网页下载</b>' not in t:
        t = t.replace(anchor, add + anchor, 1)

    # 5) 「GitHub 打不开 / 下载不了时」段补平台拦截
    anchor2 = '''    <p>下载方面：这一页给了三条通道。<strong>通道 A</strong> 把安装包内嵌在页面里，点按钮由浏览器本地生成文件，'''
    add2 = '''    <div class="callout warn">
      还有一层更常见的下载失败原因：<strong>App 内置浏览器（微信 / QQ / 元宝 / 钉钉等）通常没有实现网页下载能力</strong>，
      会直接吞掉 <code>a.download</code>、Blob URL、<code>data:</code> 链接和隐藏 iframe 触发的 APK 下载。
      这不是链接写错，也不是安装包坏了；十几 MB 的 base64 单文件在手机预览器里还容易白屏。
      所以本页会自动识别这类环境并弹引导卡，主推「真实直链 + 系统浏览器」与「对话里的 APK 附件卡片」，
      内嵌只作系统浏览器里的离线兜底。<strong>页面不会假装下载成功。</strong>
    </div>
'''
    if anchor2 in t and 'App 内置浏览器（微信 / QQ / 元宝 / 钉钉等）通常没有实现网页下载能力' not in t:
        t = t.replace(anchor2, add2 + anchor2, 1)

    # 6) FAQ 保留但改掉「通道 A」指代（现在是 B）
    t = t.replace('''② 换系统浏览器或 Chrome 打开本页再点通道 A；''',
                  '''② 换系统浏览器或 Chrome 打开本页再点通道 A（真实直链）或通道 B（内嵌兜底）；''', 1)

    open(path, 'w', encoding='utf-8').write(t)
    print('patched', path, len(t), '字符')


for f in FILES:
    patch(f)
print('patch52_site 完成')
