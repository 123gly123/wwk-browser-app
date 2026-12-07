/* 0.62：按钮无响应修复版主脚本。
   真因：官网 16 MB，126 个平铺 <pre>（2.3 MiB 明文）要一次性布局，
   内嵌 APK/源码 base64 约 12 MB 又排在最后；原主脚本标签在文件最末尾，
   文档没解析完就不执行，用户打开页面头几秒点任何按钮都没反应。
   修法：① 整段脚本前移到首屏之后、源码区之前（约 10 KB 处）；
        ② 全部改成 document 事件委托，元素/数据在点击时才取；
        ③ 数据块尚未解析到时用有限等待 + 明确提示，不静默失效；
        ④ 「先预览」不再找 details.srcfile（0.61 已平铺），改成滚到源码区。
   零外部依赖、不联网、不改下载逻辑本身。*/
(function(){
  var NAME='万维局浏览器.apk', SRC_NAME='万维局浏览器_源码.zip';
  var ua=navigator.userAgent||'';
  var RESTRICTED=/(micromessenger|mqqbrowser|qq\/|\bqqbrows|weibo|dingtalk|alipay|yuanbao|ucbrowser|quark|baiduboxapp|sogoumobilebrowser|liebao|360browser|miuibrowser|vivobrowser|huaweibrowser|oppobrowser)/i;
  var embedded=RESTRICTED.test(ua);

  function $(id){ return document.getElementById(id); }
  function say(t){ var m=$('embedMsg'); if(m) m.textContent=t; }
  function ssay(t){ var m=$('srcMsg'); if(m) m.textContent=t; }
  function dmsg(t){ var m=$('directMsg'); if(m) m.textContent=t; }
  function gsay(t){ var m=$('gateMsg'); if(m) m.textContent=t; }
  function cm(t){ var m=$('customMsg'); if(m) m.textContent=t; }

  function copy(text,label,where){
    try{
      if(navigator.clipboard&&navigator.clipboard.writeText){
        navigator.clipboard.writeText(text);
        if(where==='gate')gsay('已复制'+label); else if(where==='direct')dmsg('已复制'+label);
        else if(where==='src')ssay('已复制'+label); else say('已复制'+label);
        return;
      }
    }catch(e){}
    var ta=document.createElement('textarea'); ta.value=text;
    ta.style.position='fixed'; ta.style.opacity='0'; document.body.appendChild(ta);
    ta.select();
    try{ document.execCommand('copy');
      if(where==='gate')gsay('已复制'+label); else if(where==='direct')dmsg('已复制'+label);
      else if(where==='src')ssay('已复制'+label); else say('已复制'+label);
    }catch(e){ say('复制失败，请长按下方文字手动复制'); }
    try{ document.body.removeChild(ta); }catch(e){}
  }

  function joinUrl(v,name){
    if(!v) return '';
    if(v.charAt(v.length-1)==='/') return v+encodeURIComponent(name);
    if(/\.(apk|zip)(\?|#|$)/i.test(v)) return v;
    return v.replace(/\/?$/,'/')+encodeURIComponent(name);
  }
  function directUrl(name){
    var inp=$('baseUrl'), v=inp?inp.value.trim():'';
    if(v) return joinUrl(v,name);
    try{ return new URL(name, location.href).href; }catch(e){}
    var h=location.href||'', i=h.lastIndexOf('/');
    return i>=0 ? h.substring(0,i+1)+encodeURIComponent(name) : name;
  }
  function srcDirect(){ return directUrl(SRC_NAME); }

  function emit(b64,name,where){
    try{
      var bin=atob(b64), len=bin.length, buf=new Uint8Array(len);
      for(var i=0;i<len;i++) buf[i]=bin.charCodeAt(i);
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
      var ok=$('embedOk'); if(ok) ok.style.display='block';
      return true;
    }catch(e){
      var t='本地生成失败：'+(e&&e.message?e.message:e)+'。请用同目录直链或对话里的文件卡片。';
      if(where==='src') ssay(t); else say(t);
      return false;
    }
  }

  /* 0.62：大文件里数据块排在后面，点击时可能还没解析到 → 有限等待，不静默失效 */
  function waitEl(id,cb,tag){
    var tries=0;
    (function poll(){
      var el=$(id);
      if(el){ cb(el); return; }
      if(tries++ > 40){                       // 约 10 秒
        (tag==='src'?ssay:say)('页面还在加载内嵌数据（本页约 16 MB），稍等两秒再点一次；'
          + '或直接用同目录直链 / 对话里的文件卡片。');
        return;
      }
      (tag==='src'?ssay:say)('正在准备内嵌数据…（页面较大，首次打开需几秒）');
      setTimeout(poll,250);
    })();
  }

  function doApkNow(){
    waitEl('apk-data',function(d){
      var b64=d.textContent.replace(/\s+/g,'');
      if(!b64||b64.indexOf('__APK')===0){ say('内嵌数据为空，请用同目录直链或对话里的 APK 卡片。'); return; }
      if(emit(b64,NAME,'apk')) say('已发起 APK 下载请求（'+NAME+'）。');
    },'apk');
  }
  function doSrc(){
    waitEl('src-data',function(d){
      var b64=d.textContent.replace(/\s+/g,'');
      if(!b64||b64.indexOf('__SRC')===0){ ssay('这一份不含内嵌源码数据，请用同目录直链或交付版官网。'); return; }
      if(embedded){ copy(srcDirect(),' 源码包直链','gate'); ssay('已复制源码包直链，粘到系统浏览器地址栏即可取走。'); return; }
      if(emit(b64,SRC_NAME,'src')) ssay('已发起源码包下载请求（'+SRC_NAME+'）。');
    },'src');
  }
  function doApkDirect(){
    if(embedded){ copy(directUrl(NAME),' APK 直链','direct');
      dmsg('当前环境会拦掉直链，已复制地址；请粘到系统浏览器打开。'); return; }
    window.location.href=directUrl(NAME);
  }

  /* 下载前确认弹窗（0.51 保留，0.62 全部纳入统一委托，不依赖 onclick 属性） */
  var modalAction = null;
  function requestDl(kind){
    var m=$('dlModal');
    if(!m){ if(kind==='src') doSrc(); else doApkNow(); return; }
    var title=$('dlTitle'), desc=$('dlDesc'), meta=$('dlMeta'), hint=$('dlHint');
    if(title) title.textContent=kind==='src'?'下载前确认 · 全部源码':'下载前确认 · 安装包';
    if(desc) desc.textContent=kind==='src'
      ? '将取出 万维局浏览器_源码.zip（全部源码 + 资源 + 验证脚本）。'
      : '将取出 万维局浏览器.apk（Android 安装包）。';
    if(meta) meta.innerHTML=kind==='src'
      ? '<dt>文件</dt><dd>'+SRC_NAME+'</dd><dt>类型</dt><dd>ZIP 源码包</dd><dt>保存</dt><dd>浏览器下载目录</dd>'
      : '<dt>文件</dt><dd>'+NAME+'</dd><dt>类型</dt><dd>APK 安装包</dd><dt>校验</dt><dd>见下方 SHA-256</dd>';
    if(hint) hint.textContent='';
    m.style.display='flex';
    modalAction = {
      preview: function(){
        m.style.display='none';
        var h=$('srcCode'); if(h&&h.scrollIntoView) h.scrollIntoView();
        if(hint) hint.textContent='全部源码已在本页默认展开，往下滚即可逐文件阅读 / 过滤 / 复制。';
        say(kind==='src'
          ? '源码已在本页展开，不用下载也能看全部代码；想拿 ZIP 再点一次「下载全部源码」。'
          : 'APK 是二进制安装包，不能当文本预览；已展开全部源码明文并给出校验值，确认无误再下载。');
      },
      go: function(){ m.style.display='none'; if(kind==='src') doSrc(); else doApkNow(); },
      cancel: function(){ m.style.display='none'; say('已取消，文件没有开始下载。'); }
    };
  }

  /* ---- 统一事件委托：脚本在 10 KB 处就生效，不等 16 MB 文档解析完 ---- */
  document.addEventListener('click',function(e){
    var t=e.target; if(!t) return;
    var id=t.id||'';
    if(id.indexOf('btn')!==0 && id.indexOf('dl')!==0 && String(t.className||'').indexOf('copysrc')<0) return;
    switch(id){
      case 'btnEmbed': requestDl('apk'); break;
      case 'btnSrc': case 'btnSrc2': requestDl('src'); break;
      case 'btnSha': { var s=$('shaText'); copy(s?s.textContent.trim():'',' SHA-256'); break; }
      case 'btnCopyName': copy(NAME,'文件名'); break;
      case 'btnCopyDirect': copy(directUrl(NAME),' APK 直链','gate'); break;
      case 'btnCopyDirect2': copy(directUrl(NAME),' APK 直链','direct'); break;
      case 'btnCopyPage': copy(location.href,' 本页地址','gate'); break;
      case 'btnCopyPage2': copy(location.href,' 本页地址'); break;
      case 'btnDirect':
        if(embedded){ e.preventDefault(); copy(directUrl(NAME),' APK 直链','direct');
          dmsg('当前环境会拦掉直链跳转，地址已复制；请粘到系统浏览器打开。'); }
        break;
      case 'dlPreview': if(modalAction) modalAction.preview(); break;
      case 'dlGo': if(modalAction) modalAction.go(); break;
      case 'dlCancel': if(modalAction) modalAction.cancel(); break;
      case 'btnCustom': {
        var inp=$('baseUrl'), v=inp?inp.value.trim():'';
        if(!v){ cm('请先填一个地址。'); return; }
        var url=joinUrl(v,NAME);
        if(embedded){ cm('当前环境会拦掉直链跳转，地址如下，请复制到系统浏览器打开：'+url);
          copy(url,' 直链'); return; }
        cm('将打开：'+url); window.location.href=url; break;
      }
    }
    /* 复制单个源码文件（0.61 平铺后 .srcact 的父级仍是 .srcfile） */
    if(String(t.className||'').indexOf('copysrc')>=0){
      var box=t.parentNode&&t.parentNode.parentNode;
      var pre=box&&box.querySelector?box.querySelector('pre.srccode'):null;
      if(!pre) return;
      var txt=pre.textContent||'';
      try{ if(navigator.clipboard&&navigator.clipboard.writeText){
        navigator.clipboard.writeText(txt); t.textContent='已复制';
        setTimeout(function(){t.textContent='复制本文件';},1600); return; } }catch(x){}
      copy(txt,' 本文件源码','src');
    }
  });

  /* 源码过滤：同样委托，输入框还没解析到也不报错 */
  document.addEventListener('input',function(e){
    if(!e.target||e.target.id!=='srcFilter') return;
    var q=(e.target.value||'').trim().toLowerCase(), n=0;
    var ds=document.querySelectorAll('.srcfile');
    for(var i=0;i<ds.length;i++){
      var d=ds[i], nm=(d.getAttribute('data-name')||'').toLowerCase();
      var show=!q||nm.indexOf(q)>=0;
      d.style.display=show?'':'none'; if(show)n++;
    }
    var cnt=$('srcCount');
    if(cnt) cnt.textContent=q?('匹配 '+n+' / '+ds.length+' 个文件')
      :('共 '+ds.length+' 个文件，全部默认展开，往下滚即可');
  });

  /* 环境提示：等 gate 元素出现再写，不阻塞绑定 */
  if(embedded){
    var g=$('envGate'); if(g) g.style.display='block';
    var gm=$('envGateMsg');
    if(gm) gm.innerHTML='<b>小提示：</b>当前在 App 内置浏览器里打开。到系统浏览器打开本页，或复制直链粘贴过去，就能直接取走 APK 与源码。';
  }
  /* 首屏就绪提示：只写一次，不再因为数据块未解析而禁用按钮 */
  say('已就绪：点「立即下载」会先弹确认；内嵌数据在页面后半段，首次打开可能要等几秒，按钮现在就能点。');
})();
