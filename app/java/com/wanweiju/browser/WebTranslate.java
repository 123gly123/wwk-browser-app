
package com.wanweiju.browser;

/**
 * 0.29 网页翻译注入脚本；0.35 按「有的没翻译」重做；0.37 持续翻译；
 * **0.40 重做同步 / 异步边界，修「压根没翻译还会卡死」**。
 *
 * 0.40 根因（两个症状同源）：0.36 把 OpenTranslate / EngineHub 的**网络调用**
 * 塞进了 @JavascriptInterface 的同步 translate()，而脚本里
 * `String(WWJTranslate.translate(...))` 会一直等返回值。页面几百句分十几批，
 * 每批同步等 4~5 秒网络 → JS 线程钉死 = 「卡死」；公共端点国内常不可达返回原文，
 * 脚本 `zh===原文` 就 continue，一句译文都不插 = 「压根没翻译」。
 *
 * 现在：
 *   ① 同步桥只跑纯内存离线引擎（毫秒级），有译文的**立刻**插进页面；
 *   ② 离线没翻出的句子只调 queueMiss() 入队（立即返回，JS 从不等待网络），
 *      AsyncTranslate 后台补翻后 evaluateJavascript 回灌 window.__wwjApply()；
 *   ③ 关掉公共引擎就是零联网，离线译文照样在，不会空白。
 *
 * 其余规矩不变：
 * 0.35：按版本需求调整（注释已中性化，不收录对话原文）
 *   - sticky 每页重注入 + hook pushState/popstate/hashchange（0.37 SPA 不丢译文）
 *   - light 模式（纯净站 / 交互站）：不常驻 Observer、不 hook history
 *   - 跳过代码块 / 输入框 / 作者名 / 凭据值；代码、名字、密码两方向都不翻
 */
public final class WebTranslate {
    private WebTranslate() {}

    /** 单测用：跳过选择器覆盖代码块、密码框、名字与凭据容器。
     *  0.35 去掉 `label` —— 它把 GitHub 登录页「Username or email address」整片跳过。 */
    public static final String SKIP_SELECTORS =
        "pre,code,kbd,samp,tt,textarea,input,script,style,select,option,"
      + "[contenteditable=true],.blob-code,.highlight,.js-file-line,.cm-editor,"
      + ".monaco-editor,.hljs,.react-code-text,.diff-line,.cm-line,.commit-sha,.sha,"
      + ".user-mention,[itemprop=author],.author,.repo-name,[data-testid*=code],"
      + "[data-testid*=filename],input[type=password],"
      + ".wwj-zh";

    /** 0.97 全量翻译：只把 script / style 留在跳过表（改它们会破坏页面本身），
     *  其余 input / textarea / option / pre / code / 短标签 / 凭据容器一律不跳过。 */
    public static final String FULL_SKIP_SELECTORS = "script,style,.wwj-zh";

    /** 0.97：全量模式要翻的元素属性文本（不改运行时输入值，避免破坏表单提交）。 */
    public static final String FULL_ATTRS =
        "title,alt,placeholder,aria-label,value";

    public static String js(String mode) { return js(mode, false); }
    public static String js(String mode, boolean github) { return js(mode, github, false); }

    /**
     * @param github true 把 Observer debounce 放宽到 800ms，避免 SPA 反复重批
     * @param light  true = 纯净站 / 交互站轻量模式：只翻一次 + 一次延迟补，不常驻 Observer
     */
    public static String js(String mode, boolean github, boolean light) {
        return js(mode, github, light, false);
    }

    /** 0.97：full = 全量翻译（所有文本节点 + 属性文本，全部送引擎，不再主动跳过）。 */
    public static String js(String mode, boolean github, boolean light, boolean full) {
        return js(mode, github, light, full, false);
    }

    /**
     * 0.107 formSafe：登录 / 2FA / 改密这类表单页，仍然全量翻译可见文本节点，
     * 但**不碰 input / textarea / select / option，也不翻 value 属性** —— 改 value 会破坏
     * 表单提交（尤其密码与一次性验证码）。title / alt / placeholder / aria-label 照翻。
     * 这是「全量翻译在表单页的安全子集」，不是退回 0.97 之前跳过一大片的常规模式。
     */
    public static String js(String mode, boolean github, boolean light, boolean full,
                            boolean formSafe) {
        boolean replace = "replace".equals(mode);
        return "(function(){"
          /* 0.37：同文档重注入只 rescan，不撤译文、不闪、不重复计数。 */
          + "if(window.__wwjTr){try{window.__wwjRescan&&window.__wwjRescan()}catch(e){};return;}"
          + "var SEP=String.fromCharCode(1),RSEP=String.fromCharCode(2);"
          + "var MODE='" + (replace ? "replace" : "bilingual") + "';"
          + "var GH=" + (github ? "1" : "0") + ",DB=GH?800:400;"
          + "var LIGHT=" + (light ? "1" : "0") + ";"
          + "var FULL=" + (full ? "1" : "0") + ";"
          + "var FORMSAFE=" + (formSafe ? "1" : "0") + ";"
          + "var SKIP=" + q(full
                ? (formSafe ? FULL_SKIP_SELECTORS
                        + ",input,textarea,select,option,[contenteditable=true]"
                            : FULL_SKIP_SELECTORS)
                : SKIP_SELECTORS) + ";"
          + "var ATTRS=" + q(full && formSafe
                ? "title,alt,placeholder,aria-label" : FULL_ATTRS) + ".split(',');"
          + "var done=[],orig=[],nodes={},attrOrig=[],seq=0;"
          + TranslateQuality.jsGuard()
          /* 0.97：全量模式放宽译文闸门 —— 允许词典注释式长译文与短词，
             只拒空 / 原文 / 字面换行 / 无中文，不再因「逗号多 / 汉字占比低」整句丢弃。 */
          + "if(FULL){quality=function(zh,o){if(!zh||zh===o)return false;"
          + "if(zh.indexOf(String.fromCharCode(10))>=0)return false;"
          + "var han=(zh.match(/[\\u3400-\\u9fff]/g)||[]).length;"
          + "if(han===0)return false;return true;};}"
          + "var NP=[/^@[A-Za-z0-9_-]{1,39}$/,/^[0-9a-f]{7,40}$/i,"
          + "/^(sk-|gh[pousr]_|github_pat_|AKIA|Bearer |xox[baprs]-)[A-Za-z0-9_-]{6,}={0,2}$/i,"
          + "/^[A-Za-z0-9+=]{32,}$/,/^[.*xX]{4,}$/,"
          + "/^[A-Za-z0-9_./-]+[.][A-Za-z0-9]{1,10}$/,"
          + "/^v?[0-9]+([.][0-9]+){1,3}([.-][A-Za-z0-9]+)?$/];"
          + "function safeText(v){var t=(v||'').trim();"
          + "if(FULL){if(t.length<1)return false;"
          + "if(!/[A-Za-z]/.test(t)&&!/[\\u3400-\\u9fff]/.test(t))return false;return true;}"
          + "if(t.length<3)return false;"
          + "if(!/[A-Za-z]/.test(t)&&!/[\\u3400-\\u9fff]/.test(t))return false;"
          + "for(var i=0;i<NP.length;i++){if(NP[i].test(t))return false;}"
          + "if(t.indexOf(' ')<0&&(t.indexOf('_')>=0||/[a-z][A-Z]/.test(t)))return false;"
          + "return true;}"
          + "function blocked(n){var e=n.parentNode;var d=0;"
          + "while(e&&d<8){if(e.nodeType===1){"
          + "try{if(e.matches&&e.matches(SKIP))return true}catch(x){}"
          + "if(e.classList&&e.classList.contains('wwj-zh'))return true;}"
          + "e=e.parentNode;d++;}return false;}"
          /* 0.40：pending 节点已入队等后台补翻，不再重复收集（避免每轮 rescan 反复入队） */
          + "function collect(root){var out=[];try{"
          + "var w=document.createTreeWalker(root,NodeFilter.SHOW_TEXT,null,false);"
          + "var n;while(n=w.nextNode()){var v=n.nodeValue||'';"
          + "if(!safeText(v))continue;"
          + "if(n.__wwjDone||n.__wwjPending||blocked(n))continue;out.push(n);}}catch(e){}return out;}"
          /* 0.40：插入译文统一走这里，离线与后台回灌共用，方向 / 模式一致 */
          + "function applyOne(n,zh){if(!n||!zh)return;"
          + "try{"
          /* 0.97：属性包装是 [element, attr, orig]，与文本节点共用同一批回灌通道 */
          + "if(n.length===3&&n[0]&&n[0].setAttribute){"
          + "var e=n[0],a=n[1],o=n[2];var k='__wwjA_'+a;"
          + "if(e[k]&&e[k]!=='__pending')return;"
          + "if(!quality(zh,o))return;"
          + "e.setAttribute(a,zh);e[k]=o;attrOrig.push(n);return;}"
          + "if(n.__wwjDone)return;"
          + "if(Date.now()-lastClick<1200)return;"   // 0.47 点击静默期：不撞页面自己的事件处理
          + "if(!quality(zh,n.nodeValue||''))return;"   // 0.41 垃圾译文直接丢弃，保留原文
          + "n.__wwjOrig=n.nodeValue;n.__wwjDone=1;done.push(n);orig.push(n.nodeValue);"
          + "if(MODE==='replace'){n.nodeValue=zh;}"
          + "else{var sp=document.createElement('span');sp.className='wwj-zh';"
          + "sp.setAttribute('style','display:block!important;position:static!important;"
          + "float:none!important;clear:both!important;max-width:100%!important;white-space:normal!important;"
          + "color:#5b6572;font-size:.92em;"
          + "margin:2px 0 6px;padding-left:8px;border-left:2px solid #9db7ff;line-height:1.5');"
          + "sp.textContent=zh;if(n.parentNode)n.parentNode.insertBefore(sp,n.nextSibling);}"
          + "}catch(e){}}"
          /* 0.40：同步桥只跑离线，毫秒级返回；没翻出的只入队，绝不等网络。 */
          + "function batch(root){var ns=collect(root);"
          + "__wwjStat[0]+=ns.length;"
          + "var misI=[],misT=[];"
          + "for(var s=0;s<ns.length;s+=20){var part=ns.slice(s,s+20),arr=[];"
          + "for(var i=0;i<part.length;i++){var v=part[i].nodeValue||'';"
          + "arr.push(v.split(SEP).join(' ').split(RSEP).join(' '));}"
          + "var res='';try{res=String(WWJTranslate.translate(arr.join(SEP),"
          + "location.host,location.pathname,document.title));}catch(e){continue;}"
          + "var out=res.split(RSEP);"
          + "for(var i=0;i<part.length&&i<out.length;i++){var n=part[i],zh=(out[i]||'').trim();"
          + "if(zh&&zh!==(n.nodeValue||'').trim()){"
          + "var _o=String(n.nodeValue||'');applyOne(n,zh);"
          + "if(MODE==='replace'&&String(n.nodeValue||'')!==_o)__wwjStat[1]++;"
          + "else if(MODE!=='replace')__wwjStat[1]++;continue;}"
          + "if(!safeText(n.nodeValue||''))continue;"
          + "if(misI.length>=12)continue;"            // 单批最多 12 句后台补，别堆积
          + "var id='w'+(++seq);nodes[id]=n;n.__wwjPending=1;"
          + "misI.push(id);misT.push((n.nodeValue||'').trim().split(SEP).join(' ').split(RSEP).join(' '));}"
          + "}"
          + "__wwjStat[2]+=misI.length;"
          + "if(misI.length){try{WWJTranslate.queueMiss(misI.join(SEP),misT.join(SEP),"
          + "location.host,location.pathname,document.title);}catch(e){}}}"
          /* 0.40：后台补翻结果回灌。只处理还挂在文档里的 pending 节点。 */
          + "window.__wwjApply=function(enc){try{var rec=String(enc||'').split(RSEP);"
          + "for(var r=0;r<rec.length;r++){if(!rec[r])continue;"
          + "var p=rec[r].indexOf(SEP);if(p<=0)continue;"
          + "var id=rec[r].substring(0,p),zh=rec[r].substring(p+1).trim(),n=nodes[id];"
          + "if(!n||!zh)continue;"
          + "var isAttr=(n.length===3&&n[0]&&n[0].setAttribute);"
          + "if(!isAttr&&!n.__wwjPending)continue;"
          + "var host=isAttr?n[0]:n;"
          + "var alive=false;try{alive=host.isConnected===undefined?document.contains(host):host.isConnected}catch(x){}"
          + "if(!alive){delete nodes[id];continue;}"
          + "if(!isAttr)n.__wwjPending=0;"
          + "if(zh!==(n.nodeValue||'').trim())applyOne(n,zh);"
          + "delete nodes[id];}}catch(e){}};"
          + "var timer=null,mo=null,lastClick=0,newText=false,clickObs=null;"
          + "var __wwjStat=[0,0,0];"
          + "function armOnce(){if(clickObs||!window.MutationObserver)return;"
          + "try{clickObs=new MutationObserver(function(ms){"
          + "var add=false;for(var i=0;i<ms.length;i++){var r=ms[i];"
          + "if(r.addedNodes&&r.addedNodes.length){add=true;break}}"
          + "if(add){newText=true;try{clickObs.disconnect()}catch(e){}clickObs=null;}"
          + "});clickObs.observe(document.body||document.documentElement,"
          + "{childList:true,subtree:true,characterData:false});"
          + "setTimeout(function(){try{clickObs&&clickObs.disconnect()}catch(e){}clickObs=null;},1600);"
          + "}catch(e){}}"
          + "function prune(){var d=[],o=[];for(var i=0;i<done.length;i++){"
          + "var alive=false;try{alive=done[i].isConnected===undefined"
          + "?document.contains(done[i]):done[i].isConnected}catch(e){}"
          + "if(alive){d.push(done[i]);o.push(orig[i]);}}done=d;orig=o;}"
          /* 0.97：属性文本批量翻译。title / alt / placeholder / aria-label / 按钮 value
             全部送同一离线桥；没命中的也入队后台补翻；不改 input 运行时输入值。 */
          + "function attrBatch(){if(!FULL)return;var list=[];try{"
          + "var els=document.querySelectorAll('*');"
          + "for(var i=0;i<els.length;i++){var e=els[i];"
          + "for(var j=0;j<ATTRS.length;j++){var a=ATTRS[j];"
          + "if(a==='value'){var tg=(e.tagName||'').toLowerCase();"
          + "if(tg!=='input'&&tg!=='button')continue;"
          + "if(tg==='input'&&!/^(submit|reset|button)$/i.test(e.type||''))continue;}"
          + "var v=e.getAttribute(a);if(!v||!safeText(v))continue;"
          + "if(e['__wwjA_'+a])continue;list.push([e,a,v]);}}}catch(x){}"
          + "for(var s=0;s<list.length;s+=20){var part=list.slice(s,s+20),arr=[];"
          + "for(var i=0;i<part.length;i++)arr.push(part[i][2].split(SEP).join(' ').split(RSEP).join(' '));"
          + "var res='';try{res=String(WWJTranslate.translate(arr.join(SEP),"
          + "location.host,location.pathname,document.title));}catch(x){continue;}"
          + "var out=res.split(RSEP);"
          + "for(var i=0;i<part.length&&i<out.length;i++){var it=part[i],zh=(out[i]||'').trim();"
          + "if(zh&&zh!==it[2].trim()){applyOne(it,zh);continue;}"
          + "var id='a'+(++seq);nodes[id]=it;it[0]['__wwjA_'+it[1]]='__pending';"
          + "misPush(id,it[2].trim());}}}"
          /* misPush：把未命中项交给全局待补队列（与文本节点共用 WWJTranslate.queueMiss） */
          + "function misPush(id,txt){window.__wwjMis=window.__wwjMis||[];window.__wwjMis.push([id,txt]);"
          + "if(window.__wwjMis.length>=12)flushMis();}"
          + "function flushMis(){var q=window.__wwjMis||[];if(!q.length)return;"
          + "var ii=[],tt=[];for(var i=0;i<q.length;i++){ii.push(q[i][0]);tt.push(q[i][1]);}"
          + "window.__wwjMis=[];"
          + "try{WWJTranslate.queueMiss(ii.join(SEP),tt.join(SEP),"
          + "location.host,location.pathname,document.title);}catch(x){}}"
          + "function rescan(){if(Date.now()-lastClick<1200)return;prune();"
          + "batch(document.body);if(FULL)attrBatch();flushMis();}"
          + "function rescanSoon(){clearTimeout(timer);"
          + "timer=setTimeout(function(){"
          + "if(Date.now()-lastClick<1400)return;"
          + "var run=function(){try{newText=false;rescan()}catch(e){}};"
          + "if(window.requestIdleCallback)requestIdleCallback(run,{timeout:600});else run();"
          + "},Math.max(DB,1400));}"
          + "window.__wwjRescan=rescanSoon;"
          + "batch(document.body);if(FULL){attrBatch();flushMis();}"
          + "function observe(){try{mo=new MutationObserver(function(ms){"
          + "if(timer)return;timer=setTimeout(function(){timer=null;"
          + "try{rescan()}catch(e){}},1200);});"
          + "mo.observe(document.body||document.documentElement,"
          + "{childList:true,subtree:true,characterData:false});"
          + "}catch(e){}}"
          + "// 0.46: rescan once after a real click, for portals inserted on demand.\n"
          + "// no polling, no history hook, no event cancellation; zero cost at rest.\n"
          + "try{document.addEventListener('click',function(e){"
          + "lastClick=Date.now();armOnce();"
          + "if(e.isTrusted)rescanSoon();},true);}catch(e){}"
          + "if(!LIGHT){"
          + "try{var _ps=history.pushState,_rs=history.replaceState;"
          + "history.pushState=function(){var r=_ps.apply(history,arguments);rescanSoon();return r;};"
          + "history.replaceState=function(){var r=_rs.apply(history,arguments);rescanSoon();return r;};"
          + "window.addEventListener('popstate',rescanSoon,false);"
          + "window.addEventListener('hashchange',rescanSoon,false);}catch(e){}"
          + "observe();"
          + "}else{"
          + "timer=setTimeout(function(){try{rescan()}catch(e){}},1400);"
          + "}"
          + "window.__wwjOff=function(){try{mo&&mo.disconnect()}catch(e){}"
          + "clearTimeout(timer);"
          + "try{var z=document.querySelectorAll('.wwj-zh');"
          + "for(var i=0;i<z.length;i++)z[i].parentNode&&z[i].parentNode.removeChild(z[i]);}catch(e){}"
          + "for(var i=0;i<done.length;i++){try{done[i].nodeValue=orig[i];done[i].__wwjDone=0;}catch(e){}}"
          + "for(var k=0;k<attrOrig.length;k++){try{var q=attrOrig[k];"
          + "q[0].setAttribute(q[1],q[2]);delete q[0]['__wwjA_'+q[1]];}catch(x){}}"
          + "try{var ae=document.querySelectorAll('*');for(var z=0;z<ae.length;z++){"
          + "for(var ai=0;ai<ATTRS.length;ai++){var kk='__wwjA_'+ATTRS[ai];"
          + "if(ae[z][kk])delete ae[z][kk];}}}catch(x){}"
          + "attrOrig=[];nodes={};window.__wwjMis=[];done=[];orig=[];window.__wwjTr=0;window.__wwjRescan=null;"
          + "window.__wwjApply=null;};"
          + "window.__wwjTr=1;"
          /* 0.110：首轮真实回报。桥没挂上 / 脚本没跑起来时 Java 侧 2.5s 后自动重注入，
             不再让用户盯着一行都没翻的页面猜「是不是没词库」。 */
          + "try{WWJTranslate.diag(__wwjStat[0],__wwjStat[1],__wwjStat[2],location.host);}catch(e){}"
          + "})();";
    }

    /** Java 字符串 → JS 单引号字符串字面量（选择器里没有单引号） */
    private static String q(String s) { return "'" + s.replace("'", "\\'") + "'"; }

    public static String offJs() {
        return "(function(){try{window.__wwjOff&&window.__wwjOff()}catch(e){}})();";
    }
}

