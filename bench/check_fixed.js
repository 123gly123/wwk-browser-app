
(function(){
  var NAME='PhoneGuard-v2.72.0-release.apk';
  var ua=navigator.userAgent||'';
  var RESTRICTED=/(micromessenger|mqqbrowser|qq\/|\bqqbrows|weibo|dingtalk|alipay|yuanbao|ucbrowser|quark|baiduboxapp|sogoumobilebrowser|liebao|360browser|miuibrowser|vivobrowser|huaweibrowser|oppobrowser)/i;
  var embedded=RESTRICTED.test(ua);
  var gate=document.getElementById('envGate');
  var cm=document.getElementById('customMsg'), dm=document.getElementById('directMsg'), gm=document.getElementById('gateMsg');
  function say(el,t){ if(el) el.textContent=t; }
  function joinUrl(v){
    if(!v) return '';
    if(v.charAt(v.length-1)==='/') return v+encodeURIComponent(NAME);
    if(/\.apk(\?|#|$)/i.test(v)) return v;
    return v.replace(/\/?$/,'/')+encodeURIComponent(NAME);
  }
  function directUrl(){
    var i=document.getElementById('baseUrl'), v=i?i.value.trim():'';
    if(v) return joinUrl(v);
    try{ return new URL(NAME, location.href).href; }catch(e){}
    var h=location.href||'', k=h.lastIndexOf('/');
    return k>=0 ? h.substring(0,k+1)+NAME : NAME;
  }
  function copy(text,label,where){
    try{
      if(navigator.clipboard&&navigator.clipboard.writeText){
        navigator.clipboard.writeText(text);
        say(where==='gate'?gm:where==='direct'?dm:cm,'已复制'+label); return;
      }
    }catch(e){}
    var ta=document.createElement('textarea'); ta.value=text;
    ta.style.position='fixed'; ta.style.opacity='0'; document.body.appendChild(ta);
    ta.select();
    try{ document.execCommand('copy'); say(where==='gate'?gm:where==='direct'?dm:cm,'已复制'+label); }
    catch(e){ say(where==='gate'?gm:cm,'复制失败，请长按地址手动复制'); }
    document.body.removeChild(ta);
  }
  function bind(id,fn){ var b=document.getElementById(id); if(b) b.addEventListener('click',fn); }

  if(embedded && gate){
    gate.style.display='block';
    say(document.getElementById('envGateMsg'),
      '检测到当前网页在 App 内置容器里打开（UA：'+ua.slice(0,90)+'）。这类环境通常没有实现网页下载能力，会直接吞掉页面发起的 APK 下载；这不是链接写错，也不是安装包坏了。请用系统浏览器打开，或复制直链。');
    var bd=document.getElementById('btnDirect');
    if(bd) bd.textContent='⚠️ 当前环境不能直下 · 复制直链';
  }
  bind('btnCopyDirect', function(){ copy(directUrl(),' APK 直链','gate'); });
  bind('btnCopyDirect2', function(){ copy(directUrl(),' APK 直链','direct'); });
  bind('btnCopyPage', function(){ copy(location.href,' 本页地址','gate'); });
  bind('btnCopyName', function(){ copy(NAME,' 文件名'); });
  bind('btnCopySha', function(){ copy(document.getElementById('shaText').textContent.trim(),' 文件 SHA-256'); });
  bind('btnDirect', function(e){
    if(embedded){ e.preventDefault(); copy(directUrl(),' APK 直链','direct');
      say(dm,'当前环境会拦掉直链，已复制地址；请粘到系统浏览器打开。'); }
  });
  bind('btnCustom', function(){
    var v=document.getElementById('baseUrl').value.trim();
    if(!v){ say(cm,'请先填一个地址。'); return; }
    var u=joinUrl(v);
    if(embedded){ say(cm,'当前环境会拦掉跳转，地址如下，请复制到系统浏览器打开：'+u); copy(u,' 直链'); return; }
    say(cm,'将打开：'+u+'（页面无法确认浏览器是否真的保存了文件，不会假装下载成功）');
    window.location.href=u;
  });
})();
