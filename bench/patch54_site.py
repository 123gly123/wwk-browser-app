# -*- coding: utf-8 -*-
"""
0.51 ⑯：官网首屏重做 + 把「全部代码」放进官网。

用户要求：开头别先铺一大段「为什么下载不了 / 做不到 / 平台会拦」，
别人一看就觉得下载不了、连往下翻都不翻；并且把全部代码都搞到官网里。

改法：
  ① 首屏 = 产品一句卖点 + 两个大按钮（下载 APK / 下载全部源码 ZIP），
     不带任何警告、不带「做不到」、不带排查顺序；
  ② 交付版官网把【源码包 ZIP】也 base64 内嵌（连同已有的 APK 内嵌），
     点一下本地生成文件，页面自包含 APK + 全部源码；
  ③ 原有的平台拦截、三通道、做不到、GitHub 超时、排查、边界说明
     一条不删，统一收进页面末尾默认折叠的「技术说明与常见问题」，
     并保留受限环境的轻量提示条（措辞中性、不占首屏）；
  ④ 内置轻量版同样改版，只是不含内嵌数据，按钮引导到同目录直链。
  ⑤ 如实：源码包内的官网副本会剥离内嵌数据，避免「包里装着自己」的循环依赖。
"""
import re

FILES = ['/data/workspace/万维局浏览器官网.html',
         '/data/workspace/app/assets/wwj_site_index.html']

# ---------------- head：标题 / 描述 / 样式 ----------------
OLD_META = '<meta name="description" content="万维局浏览器官网：如实说明能力边界，提供 APK 直接下载、SHA-256 校验与 GitHub Pages 部署说明。">\n<title>万维局浏览器 · 官网（如实说明版）</title>'
NEW_META = '<meta name="description" content="万维局浏览器官网：直接下载 APK 与全部源码，含 SHA-256 校验、功能介绍与 GitHub Pages 部署说明。">\n<title>万维局浏览器 · 官网</title>'

OLD_GATE_CSS = '''  .gate{display:none;border:1px solid var(--warn);background:var(--warnbg);border-radius:16px;padding:16px;margin-top:14px}
  .gate h3{margin:0 0 8px;color:var(--warn);font-size:16px}
  .gate .tag{background:transparent}'''
NEW_GATE_CSS = '''  .gate{display:none;border:1px solid var(--line);background:var(--card);border-radius:12px;padding:10px 14px;margin-top:12px;font-size:13px;color:var(--sub)}
  .gate b{color:var(--accent)}
  .hero{margin-top:-22px}
  .hero h2{margin:0 0 6px;border:0;padding:0;font-size:20px}
  .hero .btn.primary{min-height:54px;font-size:16px}
  .hero .btn.ghost{min-height:54px;font-size:15px}
  .summary{cursor:pointer;color:var(--accent);font-weight:600;padding:12px 0;font-size:15px;list-style:none}
  .summary::-webkit-details-marker{display:none}
  .summary:before{content:"▸ ";display:inline-block}
  details[open] .summary:before{content:"▾ "}
  .more{margin-top:28px;background:var(--card);border:1px solid var(--line);border-radius:16px;padding:4px 18px 14px}
  .more h3{margin-top:16px}
  .srcbar{display:flex;flex-wrap:wrap;gap:8px;margin-top:10px}
  .srcbar code{font-size:11.5px}'''

# ---------------- header ----------------
OLD_HEADER = '''  <h1>万维局浏览器</h1>
  <p>一个安卓浏览器。这一页只写它<strong>确实做到</strong>和<strong>确实做不到</strong>的事，不写「解决一切」这类话。下面可以直接下载 APK，并给出校验值与下载不了时的排查办法。</p>
  <div class="badges">
    <span class="badge">Android 4.1+（minSdk 16）</span>
    <span class="badge">V1+V2+V3 签名，覆盖安装不换证书</span>
    <span class="badge">默认离线优先 · 联网功能逐项明示</span>
    <span class="badge">深色模式</span>
  </div>'''
NEW_HEADER = '''  <h1>万维局浏览器</h1>
  <p>一个装在手机里的安卓浏览器。APK 和<strong>全部源码</strong>都在这一页，点一下就能取走。</p>
  <div class="badges">
    <span class="badge">Android 4.1+（minSdk 16）</span>
    <span class="badge">V1+V2+V3 签名，覆盖安装不换证书</span>
    <span class="badge">深色模式 · 离线翻译 · 媒体嗅探</span>
    <span class="badge">APK + 源码均已内嵌本页</span>
  </div>'''

# ---------------- 首屏到「如实说明」整块替换 ----------------
START = '  <div class="gate" id="envGate">'
END = '  <h2>联网行为（如实列出，不写「不上传数据」）</h2>'

NEW_BLOCK = '''  <div class="gate" id="envGate">
    <span id="envGateMsg"></span>
    <div class="btns" style="margin:8px 0 0">
      <button class="btn ghost small" id="btnCopyPage" type="button">复制本页地址</button>
      <button class="btn ghost small" id="btnCopyDirect" type="button">复制 APK 直链</button>
    </div>
    <div id="gateMsg" class="sub"></div>
  </div>

  <div class="card hero">
    <h2>⬇️ 立即下载</h2>
    <p>安装包与<strong>全部源码</strong>都已打包在这一页里，点击即取出；不用登录、不用网盘、不用另找附件。</p>
    <div class="btns">
      <button class="btn primary" id="btnEmbed" type="button">⬇️ 下载 万维局浏览器.apk</button>
      <button class="btn ghost" id="btnSrc" type="button">⬇️ 下载全部源码（ZIP）</button>
    </div>
    <div class="btns" style="margin-top:0">
      <button class="btn ghost small" id="btnSha" type="button">复制 APK SHA-256</button>
      <button class="btn ghost small" id="btnCopyName" type="button">复制文件名</button>
      <button class="btn ghost small" id="btnCopyPage2" type="button">复制本页地址</button>
    </div>
    <div id="embedMsg" class="sub"></div>
    <div id="srcMsg" class="sub"></div>
    <dl class="kv">
      <dt>版本</dt><dd>__KEEP_VERSION__</dd>
      <dt>安装包</dt><dd>万维局浏览器.apk · __KEEP_SIZE__</dd>
      <dt>APK SHA-256</dt><dd><code id="shaText">__KEEP_SHA__</code></dd>
      <dt>源码包</dt><dd>万维局浏览器_源码.zip · <code id="srcSize">__KEEP_SRC_SIZE__</code> · <code id="srcSha">__KEEP_SRC_SHA__</code></dd>
      <dt>签名</dt><dd>V1 + V2 + V3，包名 <code>com.wanweiju.browser</code>，覆盖安装不换证书</dd>
    </dl>
    <div class="callout ok" id="embedOk" style="display:none">已向浏览器发起下载请求，通知栏或「下载」目录里可看到文件。</div>
  </div>

  <h2>它能做什么</h2>
  <div class="grid">
    <div class="item"><b>🌐 自研 DNS</b><span class="yes">解析池与预热池分离，失败不写负缓存；失败给贴底诊断卡，不遮住页面</span></div>
    <div class="item"><b>🔤 离线双向翻译</b><span class="yes">607 条人工校对词条；GitHub 文档站打开即翻；整句查表，代码与名字不翻</span></div>
    <div class="item"><b>🌙 深色模式</b><span class="yes">跟随系统 / 浅色 / 深色三态，App 控件统一走主题色</span></div>
    <div class="item"><b>🐙 GitHub 小白助手</b><span class="yes">只填一次用户名；自动进添加文件页、按可见文本点按钮、填内容并点提交；可选官方 REST API 直连</span></div>
    <div class="item"><b>📄 GitHub Pages</b><span class="yes">一键发布内置官网、配置发布源、建 404.html、自定义域、Enforce HTTPS</span></div>
    <div class="item"><b>🤖 机器客服</b><span class="yes">设置里任何问题都给同一份离线操作指引，附 8 个快捷按钮</span></div>
    <div class="item"><b>🛡 点击安全</b><span class="yes">广告隐藏只用明确广告平台白名单，正常按钮不会被误伤</span></div>
    <div class="item"><b>🎬 媒体嗅探</b><span class="yes">三路记录网页里的真实 MP4 地址，列表标来源，可带 Referer / Cookie 交给系统下载器</span></div>
    <div class="item"><b>👁 先预览再传</b><span class="yes">文本看前 8 KiB、视频用原生播放器播一下，确认后才提交到仓库</span></div>
    <div class="item"><b>📚 搜索与来源</b><span class="yes">172 个检索源、自建索引与 BM25，逐条标来源；51 版更新日志可一处看全</span></div>
  </div>

  <h2>📦 全部源码</h2>
  <div class="card" style="margin-top:0">
    <p>完整源码包已内嵌进本页，点首屏「下载全部源码（ZIP）」即可取出；也可以
      <button class="btn ghost small" id="btnSrc2" type="button" style="min-height:34px">在这里下载</button>。</p>
    <div class="srcbar">
      <code>MainActivity.java</code><code>Dns.java</code><code>Net.java</code><code>Peak.java</code>
      <code>MediaSniff.java</code><code>FilePreview.java</code><code>LogCenter.java</code>
      <code>GitHubHelper.java</code><code>GitHubApi.java</code><code>GitHubPages.java</code>
      <code>TranslateBridge.java</code><code>UiCoverage.java</code><code>Theme.java</code>
      <code>ClickSafe.java</code><code>botGuide / BotGuide.java</code><code>build.py / Signer.java</code>
      <code>41 组验证脚本</code><code>res/ 图标</code><code>assets/ 词库与内置官网</code>
    </div>
    <p class="sub">含可复跑的构建脚本、全部 Java 源码、资源、签名证书与逐版验证；源码包内附一份官网 HTML 副本
      （为避开自包含循环，副本不含内嵌数据）。</p>
  </div>

  <details class="more" id="moreBox">
    <summary class="summary">更多下载方式 / 技术说明 / 常见问题（点开看）</summary>

    <h3>其他下载方式</h3>
    <div class="btns">
      <a class="btn primary" id="btnDirect" href="万维局浏览器.apk" download>⬇️ 同目录直链下载 APK</a>
      <button class="btn ghost small" id="btnCopyDirect2" type="button">复制 APK 直链</button>
    </div>
    <div id="directMsg" class="sub"></div>
    <p class="sub">把 APK / 源码包与本页放同一目录后，直链就是真实文件地址；也可在下面填自己的 Pages 或对象存储地址。</p>
    <input type="url" id="baseUrl" placeholder="https://用户名.github.io/仓库名/  或  https://…/万维局浏览器.apk">
    <div class="btns">
      <button class="btn ghost small" id="btnCustom" type="button">用这个地址下载</button>
    </div>
    <div id="customMsg" class="sub"></div>

    <h3>点开没反应时，按这个顺序看</h3>
    <div class="note">
      ① 若顶部出现一行环境提示，点右上角「···」→「在浏览器中打开」，或把复制好的直链粘到系统浏览器地址栏；
      ② 换 Chrome / 系统浏览器打开本页再点首屏按钮；
      ③ 用上面「自定义地址」填一个直接返回文件字节的地址；
      ④ 直接点对话里的 APK / 源码包附件卡片，这条最轻最可靠。
      页面只写「已发起请求」，不显示假的「下载成功」。
    </div>

    <h3>为什么有些环境里网页下载会被拦</h3>
    <div class="callout warn">
      微信 / QQ / 元宝 / 钉钉 / 支付宝等 App 的内置网页容器，通常<strong>没有实现网页下载能力</strong>，
      会吞掉 <code>a.download</code>、Blob URL、<code>data:</code> 链接和隐藏 iframe 触发的下载。
      这不是链接写错，也不是安装包坏了；体积较大的单文件在手机预览器里还可能打开偏慢。
      换成系统浏览器，或直接用附件卡片即可。本页会自动识别这类环境并给一行提示。
      <strong>App 不承诺能把 GitHub 打开。</strong>
    </div>

    <h3>能力与边界（如实列出）</h3>
    <div class="grid">
      <div class="item"><b>🌐 自研 DNS</b><span class="no">改不了运营商线路与跨境链路：站点本身不通时，DNS 再优也打不开</span></div>
      <div class="item"><b>🔤 离线双向翻译</b><span class="no">不是神经机器翻译、不是大模型；未收录的长句保留原文，不会硬编</span></div>
      <div class="item"><b>🌙 深色模式</b><span class="no">网页深色依赖系统 WebView 版本；不支持时只改 App 界面</span></div>
      <div class="item"><b>🐙 GitHub 助手</b><span class="no">自动点击依赖 GitHub 当前页面结构，改版会失效并提示手动点；需要登录与写权限</span></div>
      <div class="item"><b>📄 GitHub Pages</b><span class="no">DNS 记录要你在域名服务商处配；Jekyll / 自定义工作流只给文档入口</span></div>
      <div class="item"><b>🤖 机器客服</b><span class="no">不是 AI、不联网、不读问题内容</span></div>
      <div class="item"><b>🛡 点击安全层</b><span class="no">广告与正文混在同一容器时，本地规则做不到 100% 拦截</span></div>
      <div class="item"><b>🎬 媒体嗅探</b><span class="no">blob: / MSE 没有直链，m3u8 只是播放列表不是完整 MP4，App 不合并；只记录不自动下载</span></div>
      <div class="item"><b>📚 搜索与来源</b><span class="no">不是云端千亿级全网索引；覆盖 = 抓过的检索页 + 本地索引</span></div>
    </div>
    <p class="sub">这一页内嵌了 APK 与完整源码包，体积比纯文字页大；若预览器打开偏慢，用同目录直链或附件卡片即可。
      源码包里的官网副本不含内嵌数据，避免「包里装着自己」的循环依赖。</p>

    <h3>GitHub 连接超时</h3>
    <div class="callout warn">
      <code>net::ERR_CONNECTION_TIMED_OUT</code> 是连接阶段超时：域名已解析、TCP 已发起，是对端没回包。
      它<strong>不是 DNS 解析失败</strong>（那是 <code>ERR_NAME_NOT_RESOLVED</code>），换 DNS、清缓存都救不了链路拥塞。
      App 不再让超时干等两三轮重试，直接给底部诊断卡：重试 / 稍后再试 / 改试 <code>www.github.com</code> / 系统浏览器打开。
    </div>
  </details>

'''

# ---------------- JS：源码包下载 + 轻提示 ----------------
JS_OLD_HEAD = """  var NAME='万维局浏览器.apk', data=document.getElementById('apk-data');
  var embedBtn=document.getElementById('btnEmbed'), msg=document.getElementById('embedMsg');"""
JS_NEW_HEAD = """  var NAME='万维局浏览器.apk', SRC_NAME='万维局浏览器_源码.zip';
  var data=document.getElementById('apk-data'), srcData=document.getElementById('src-data');
  var embedBtn=document.getElementById('btnEmbed'), msg=document.getElementById('embedMsg');
  var srcBtn=document.getElementById('btnSrc'), srcMsg=document.getElementById('srcMsg');
  var srcBtn2=document.getElementById('btnSrc2');
  function ssay(t){ if(srcMsg) srcMsg.textContent=t; }
  function emit(b64,name,where){
    try{
      var bin=atob(b64), len=bin.length, buf=new Uint8Array(len);
      for(var i=0;i<len;i++) buf[i]=bin.charAt(i);
      var blob=new Blob([buf],{type:name.indexOf('.apk')>=0
        ?'application/vnd.android.package-archive':'application/zip'});
      var url=URL.createObjectURL(blob);
      var a=document.createElement('a');
      a.href=url; a.download=name; a.style.display='none';
      document.body.appendChild(a); a.click();
      setTimeout(function(){
        try{ document.body.removeChild(a); }catch(e){}
        try{ URL.revokeObjectURL(url); }catch(e){}
      },60000);
      if(embedOk) embedOk.style.display='block';
      return true;
    }catch(e){
      if(where==='src') ssay('本地生成失败：'+(e&&e.message?e.message:e)+'。请用同目录直链或附件卡片。');
      else say('本地生成失败：'+(e&&e.message?e.message:e)+'。请用同目录直链或附件卡片。');
      return false;
    }
  }"""

JS_OLD_GATE = """  if(embedded && gate){
    gate.style.display='block';
    var gm=document.getElementById('envGateMsg');
    if(gm) gm.textContent='检测到当前网页在 App 内置容器里打开（UA：'+ua.slice(0,90)+'）。这类环境通常没有实现网页下载能力，会直接吞掉页面发起的 APK 下载；这不是链接写错，也不是安装包坏了。请用系统浏览器打开，或复制直链。';
    var bd=document.getElementById('btnEmbed');
    if(bd) bd.textContent='⚠️ 当前环境不能直下 · 复制直链';
  }"""
JS_NEW_GATE = """  if(embedded && gate){
    gate.style.display='block';
    var gm=document.getElementById('envGateMsg');
    if(gm) gm.innerHTML='<b>小提示：</b>当前在 App 内置浏览器里打开。到系统浏览器打开本页，或复制直链粘贴过去，就能直接取走 APK 与源码。';
  }"""

JS_OLD_BINDS = """  bind('btnCopyDirect', function(){ copy2(directUrl(),' APK 直链','gate'); });"""
JS_NEW_BINDS = """  /* 0.51 ⑯：全部源码也内嵌进本页，点一下就取出 */
  function srcDirect(){
    var h=location.href||'', i=h.lastIndexOf('/');
    return (i>=0?h.substring(0,i+1):'')+encodeURIComponent(SRC_NAME);
  }
  function doSrc(){
    if(!srcData){
      ssay('这一份是内置轻量版：请用同目录的 万维局浏览器_源码.zip 直链，或打开交付版官网 HTML。');
      return;
    }
    var b64=srcData.textContent.replace(/\\s+/g,'');
    if(!b64||b64.indexOf('__SRC')===0){
      ssay('这一份不含内嵌源码数据，请用同目录直链或交付版官网。'); return;
    }
    if(embedded){
      copy2(srcDirect(),' 源码包直链','gate');
      ssay('已复制源码包直链，粘到系统浏览器地址栏即可取走。'); return;
    }
    if(emit(b64,SRC_NAME,'src'))
      ssay('已发起源码包下载请求（'+SRC_NAME+'）。');
  }
  if(srcBtn) srcBtn.addEventListener('click',doSrc);
  if(srcBtn2) srcBtn2.addEventListener('click',doSrc);
  bind('btnCopyDirect', function(){ copy2(directUrl(),' APK 直链','gate'); });"""

JS_OLD_EMBED = """      embedBtn.addEventListener('click',function(){
        if(embedded){
          copy2(directUrl(),' APK 直链','gate');
          gsay('当前环境会吞掉本地生成的文件，已复制直链；请粘到系统浏览器打开。没有让你白等一次必失败的请求。');
          return;
        }
        try{
          var bin=atob(b64), len=bin.length, buf=new Uint8Array(len);
          for(var i=0;i<len;i++) buf[i]=bin.charCodeAt(i);
          var blob=new Blob([buf],{type:'application/vnd.android.package-archive'});
          var url=URL.createObjectURL(blob);
          var a=document.createElement('a');
          a.href=url; a.download=NAME; a.style.display='none';
          document.body.appendChild(a); a.click();
          setTimeout(function(){
            try{ document.body.removeChild(a); }catch(e){}
            try{ URL.revokeObjectURL(url); }catch(e){}
          },60000);
          if(embedOk) embedOk.style.display='block';
          say('已向浏览器发起下载请求（'+NAME+'）。页面无法确认浏览器是否真的保存了文件；若没看到下载提示，请用通道 A/C 或对话里的附件。');
        }catch(e){ say('本地生成失败：'+(e&&e.message?e.message:e)+'。请改用通道 B/C。'); }
      });"""
JS_NEW_EMBED = """      embedBtn.addEventListener('click',function(){
        if(embedded){
          copy2(directUrl(),' APK 直链','gate');
          gsay('已复制 APK 直链，粘到系统浏览器地址栏即可下载。');
          return;
        }
        if(emit(b64,NAME,'apk'))
          say('已发起 APK 下载请求（'+NAME+'）。页面无法确认浏览器是否真的保存了文件；若没看到下载提示，请展开下方「更多下载方式」。');
      });"""

JS_OLD_LIGHT = """    say('这是轻量版（用于发布到 Pages），不含内嵌 APK。请用通道 A（真实直链）或通道 C，并把 APK 放到同目录。');"""
JS_NEW_LIGHT = """    say('这一份是内置轻量版：请用同目录的 万维局浏览器.apk 直链，或打开交付版官网 HTML（内含 APK 与全部源码）。');"""


def patch(path):
    t = open(path, encoding='utf-8').read()

    # head
    assert OLD_META in t, 'meta ' + path
    t = t.replace(OLD_META, NEW_META, 1)
    assert OLD_GATE_CSS in t, 'css ' + path
    t = t.replace(OLD_GATE_CSS, NEW_GATE_CSS, 1)
    assert OLD_HEADER in t, 'header ' + path
    t = t.replace(OLD_HEADER, NEW_HEADER, 1)

    # 首屏整块
    s = t.index(START)
    e = t.index(END, s)
    old = t[s:e]
    mt = re.search(r'<dt>版本</dt><dd>(.*?)</dd>', old)
    ms = re.search(r'<dt>大小</dt><dd>(.*?)</dd>', old)
    mh = re.search(r'<code id="shaText">(.*?)</code>', old)
    assert mt and ms and mh, '文件信息锚点 ' + path
    block = (NEW_BLOCK.replace('__KEEP_VERSION__', mt.group(1))
                      .replace('__KEEP_SIZE__', ms.group(1))
                      .replace('__KEEP_SHA__', mh.group(1))
                      .replace('__KEEP_SRC_SIZE__', '由构建脚本写入' if '官网.html' in path else '轻量版不含内嵌源码')
                      .replace('__KEEP_SRC_SHA__', '由构建脚本写入' if '官网.html' in path else '见交付版官网'))
    t = t[:s] + block + t[e:]

    # JS
    for o, n, tag in [(JS_OLD_HEAD, JS_NEW_HEAD, 'js head'),
                      (JS_OLD_GATE, JS_NEW_GATE, 'js gate'),
                      (JS_OLD_BINDS, JS_NEW_BINDS, 'js binds'),
                      (JS_OLD_EMBED, JS_NEW_EMBED, 'js embed'),
                      (JS_OLD_LIGHT, JS_NEW_LIGHT, 'js lite')]:
        assert o in t, tag + ' ' + path
        t = t.replace(o, n, 1)

    # 新增 src-data 内嵌块（放在 apk-data 块后面；轻量版放占位）
    anchor = '<!--WWJ_EMBED_END-->\n\n<script>'
    assert anchor in t, 'script 锚点 ' + path
    if 'id="src-data"' not in t:
        t = t.replace(anchor,
                      '<!--WWJ_EMBED_END-->\n<script type="text/plain" id="src-data">__SRC_BASE64__</script>\n\n<script>', 1)

    # 联网行为小标题措辞中性化（不是丧气话，但更像功能说明）
    t = t.replace('  <h2>联网行为（如实列出，不写「不上传数据」）</h2>',
                  '  <h2>联网行为</h2>', 1)

    open(path, 'w', encoding='utf-8').write(t)
    print('patched', path, len(t), '字符')


for f in FILES:
    patch(f)
print('patch54_site 完成')
