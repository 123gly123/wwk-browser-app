
package com.wanweiju.browser;

/**
 * 0.58：HTML 仓库里的「下载文件」与「选文件」两条桥。
 *
 * 为什么必须接管：单文件 HTML 常用
 *   URL.createObjectURL(new Blob([...])) → a.download = 'x.docx' → a.click()
 * 或 data: URL 直接下载。WebView 的 DownloadListener 只接 http(s) 的 GET，
 * blob: / data: / 合成 a.click() 一律被吞 —— 这就是「里面下载不了文件」的根因。
 *
 * 做法（一次性注册，无常驻 MutationObserver，0.39 的教训）：
 *   ① hook URL.createObjectURL 存住 Blob 本体（blob: URL 只是内存书签）
 *   ② hook HTMLAnchorElement.prototype.click 接住合成点击的 a[download]
 *   ③ document 捕获阶段接住真人点击的 a[download]
 *      blob: / data: → FileReader 读成 base64 → WWJHtml.save 落盘
 *      http(s)      → WWJHtml.downloadUrl 交给 native 的 DownloadManager（带 Cookie）
 *   ④ input[type=file]（真人或被 label/button 合成点击）→ WWJHtml.pick，
 *      native 选完文件回灌 __wwjFill，用 DataTransfer 构造真 File + change 事件
 *
 * 规则（禁止 APK / 禁止弹跳 / 禁止外链 / 禁止联网）**不在这里判定**：
 * 全部由 native 的 shouldOverrideUrlLoading / onCreateWindow / save / downloadUrl
 * 按本仓库自己的 flags 判定，主网页规则一个字节都不读。
 */
public final class HtmlRepoJs {
    private HtmlRepoJs() {}

    public static String bridgeJs() {
        return "(function(){try{"
             + "if(window.__wwjHtmlBridge)return;window.__wwjHtmlBridge=1;"
             /* ① 存住 Blob 本体：blob: URL 本身不可下载、离开页面就失效 */
             + "var B={};"
             + "var _co=URL.createObjectURL;"
             + "URL.createObjectURL=function(o){var u=_co.apply(URL,arguments);"
             + "try{if(o instanceof Blob)B[u]=o;}catch(x){}return u;};"
             /* ② 把 href + download 名交给 native，三路分别处理 */
             + "function handle(a){"
             + "if(!a)return false;"
             + "var dl=a.getAttribute('download');"
             + "if(dl===null&&!a.hasAttribute('download'))return false;"
             + "if(!dl)dl=a.getAttribute('download')||'';"
             + "var h=a.href||'';"
             + "if(h.indexOf('blob:')===0){"
             + "var b=B[h];"
             + "if(b){var fr=new FileReader();fr.onload=function(){"
             + "try{WWJHtml.save(dl||'download.bin',String(fr.result).split(',')[1],b.type||'');}"
             + "catch(x){}};fr.readAsDataURL(b);return true;}"
             + "try{fetch(h).then(function(r){return r.blob();}).then(function(bb){"
             + "var f2=new FileReader();f2.onload=function(){"
             + "try{WWJHtml.save(dl||'download.bin',String(f2.result).split(',')[1],bb.type||'');}"
             + "catch(x){}};f2.readAsDataURL(bb);});}catch(x){}"
             + "return true;}"
             + "if(h.indexOf('data:')===0){"
             + "var c=h.indexOf(',');if(c>0){"
             + "var meta=h.substring(5,c),body=h.substring(c+1);"
             + "var mime=meta.split(';')[0]||'';"
             + "if(meta.indexOf(';base64')>=0){try{WWJHtml.save(dl||'download.bin',body,mime);}catch(x){}}"
             + "else{try{WWJHtml.save(dl||'download.bin',"
             + "btoa(unescape(encodeURIComponent(decodeURIComponent(body)))),mime);}catch(x){}}}"
             + "return true;}"
             + "if(h.indexOf('http:')===0||h.indexOf('https:')===0){"
             + "try{WWJHtml.downloadUrl(h,dl||'');}catch(x){}return true;}"
             + "return false;}"
             /* ③ 合成 a.click()（云办公这类页面就是这么触发下载的） */
             + "var _ac=HTMLAnchorElement.prototype.click;"
             + "HTMLAnchorElement.prototype.click=function(){"
             + "try{if(this.hasAttribute('download')&&handle(this))return;}catch(x){}"
             + "return _ac.apply(this,arguments);};"
             /* 真人点击 */
             + "document.addEventListener('click',function(e){"
             + "var a=e.target&&e.target.closest?e.target.closest('a[download]'):null;"
             + "if(!a)return;try{if(handle(a)){e.preventDefault();e.stopPropagation();}}catch(x){}"
             + "},true);"
             /* ④ 文件选择：真人点 input[type=file] 与 label/button 合成点 input */
             + "function ask(inp){try{window.__wwjInput=inp;WWJHtml.pick();}catch(x){}return true;}"
             + "var _ic=HTMLInputElement.prototype.click;"
             + "HTMLInputElement.prototype.click=function(){"
             + "try{if(this.type==='file'&&ask(this))return;}catch(x){}"
             + "return _ic.apply(this,arguments);};"
             + "document.addEventListener('click',function(e){"
             + "var t=e.target;if(t&&t.tagName==='INPUT'&&t.type==='file'){"
             + "try{if(ask(t)){e.preventDefault();}}catch(x){}}},true);"
             /* native 选完文件后回灌：构造真 File 塞回 input.files 并派发 change */
             + "window.__wwjFill=function(name,b64,mime){"
             + "var i=window.__wwjInput;if(!i)return;"
             + "try{var bin=atob(b64),n=bin.length,u=new Uint8Array(n);"
             + "while(n--)u[n]=bin.charCodeAt(n);"
             + "var f=new File([u],name,{type:mime||'application/octet-stream'});"
             + "var dt=new DataTransfer();dt.items.add(f);i.files=dt.files;"
             + "i.dispatchEvent(new Event('change',{bubbles:true}));"
             + "i.dispatchEvent(new Event('input',{bubbles:true}));"
             + "}catch(x){try{WWJHtml.log('fill: '+x);}catch(y){}}};"
             + "}catch(e){try{WWJHtml.log('bridge: '+e);}catch(x){}}})();";
    }

    /** 禁止弹窗时的一次性兜底：真人点击后 900ms 放行（登录/分享按钮不能点不动） */
    public static String popupJs() {
        return "(function(){try{"
             + "if(window.__wwjHtmlPopup)return;window.__wwjHtmlPopup=1;"
             + "var _o=window.open,_t=0;"
             + "document.addEventListener('click',function(e){if(e.isTrusted)_t=Date.now();},true);"
             + "window.open=function(){try{if(Date.now()-_t<900&&_o)"
             + "return _o.apply(window,arguments);}catch(x){}return null;};"
             + "document.addEventListener('click',function(e){"
             + "if(e.isTrusted)return;"
             + "var a=e.target&&e.target.closest?e.target.closest('a'):null;"
             + "if(!a)return;var t=(a.getAttribute('target')||'').toLowerCase();"
             + "if(t==='_blank'||t==='_new'){e.preventDefault();e.stopPropagation();}"
             + "},true);"
             + "}catch(e){}})();";
    }

    public static String note() {
        return "一次性脚本：接管 Blob / data: / a[download] 下载与 input[type=file] 选文件；"
             + "无常驻 Observer、不改页面自身逻辑；规则判定全在 native 按本仓库独立 flags 走。";
    }
}

