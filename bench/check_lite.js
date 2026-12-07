
(function(){
  var NAME='万维局浏览器.apk', data=document.getElementById('apk-data');
  var embedBtn=document.getElementById('btnEmbed'), msg=document.getElementById('embedMsg');
  var embedOk=document.getElementById('embedOk');
  function say(t){ if(msg) msg.textContent=t; }
  function copy(text,label){
    try{
      if(navigator.clipboard&&navigator.clipboard.writeText){
        navigator.clipboard.writeText(text); say('已复制'+label); return;
      }
    }catch(e){}
    var ta=document.createElement('textarea'); ta.value=text;
    ta.style.position='fixed'; ta.style.opacity='0'; document.body.appendChild(ta);
    ta.select(); try{ document.execCommand('copy'); say('已复制'+label); }
    catch(e){ say('复制失败，请长按下方文字手动复制'); }
    document.body.removeChild(ta);
  }
  /* 0.52：受限环境检测。App 内置 WebView 通常没有 DownloadListener，
     会吞掉 a.download / Blob / data: / iframe 发起的 APK 下载。 */
  var ua=navigator.userAgent||'';
  var RESTRICTED=/(micromessenger|mqqbrowser|qq\/|\bqqbrows|weibo|dingtalk|alipay|yuanbao|ucbrowser|quark|baiduboxapp|sogoumobilebrowser|liebao|360browser|miuibrowser|vivobrowser|huaweibrowser|oppobrowser)/i;
  var embedded=RESTRICTED.test(ua);
  var gate=document.getElementById('envGate'), gateMsg=document.getElementById('gateMsg');
  var directInput=document.getElementById('baseUrl');

  function gsay(t){ if(gateMsg) gateMsg.textContent=t; }
  function dmsg(t){ var d=document.getElementById('directMsg'); if(d) d.textContent=t; }
  function joinUrl(v){
    if(!v) return '';
    if(v.charAt(v.length-1)==='/') return v+encodeURIComponent(NAME);
    if(/\.apk(\?|#|$)/i.test(v)) return v;
    return v.replace(/\/?$/,'/')+encodeURIComponent(NAME);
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
  }else{
    var b64=data.textContent.replace(/\s+/g,'');
    if(!b64||b64.indexOf('__APK')===0){
      embedBtn.disabled=true; say('内嵌数据为空，请用通道 B/C 或聊天里的 APK 附件。');
    }else{
      say('已就绪：'+Math.round(b64.length*3/4/1024)+' KB 内嵌数据，点击即本地生成文件。');
      embedBtn.addEventListener('click',function(){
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
      });
    }
  }
  document.getElementById('btnSha').addEventListener('click',function(){
    copy(document.getElementById('shaText').textContent.trim(),' SHA-256');
  });
  document.getElementById('btnCopyName').addEventListener('click',function(){ copy(NAME,'文件名'); });
  document.getElementById('btnCustom').addEventListener('click',function(){
    var v=document.getElementById('baseUrl').value.trim();
    var cm=document.getElementById('customMsg');
    if(!v){ cm.textContent='请先填一个地址。'; return; }
    var url=v;
    if(v.charAt(v.length-1)==='/') url=v+encodeURIComponent(NAME);
    else if(!/\.apk(\?|#|$)/i.test(v)) url=v.replace(/\/?$/,'/')+encodeURIComponent(NAME);
    if(embedded){
      cm.textContent='当前环境会拦掉直链跳转，地址如下，请复制到系统浏览器打开：'+url;
      copy2(url,' 直链');
      return;
    }
    cm.textContent='将打开：'+url;
    window.location.href=url;
  });
})();
