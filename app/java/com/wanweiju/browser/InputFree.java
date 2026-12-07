
package com.wanweiju.browser;

/**
 * 0.108：网站「使用系统安全键盘」→ 让系统当前默认输入法接管，并允许粘贴密码。
 *
 * 真因（不是 WebView 坏了）：银行 / 支付 / 部分登录页为了防粘贴，会在密码框上做四件事：
 *   ① onpaste="return false" 或捕获阶段 addEventListener('paste', e=>e.preventDefault())
 *   ② 给 input 加 readonly，让系统输入法压根不弹，改用网页自绘数字键盘
 *   ③ inputmode="none"/"numeric" 限制键盘类型
 *   ④ 自绘键盘浮层盖住原生键盘
 * 输入法是 ROM/IME 的行为：WebView 检测到 type=password 会切「安全键盘」。
 * App 不能静默替换系统默认输入法（Android 不允许），但能：
 *   · 移除 readonly / 内联 paste 拦截 / 限制性 inputmode，隐藏自绘键盘浮层
 *   · 把 type=password 临时改成 text + -webkit-text-security:disc 保持圆点遮蔽，
 *     IME 便不再判为密码框，直接弹出**用户自己选的默认输入法**
 *   · 0.109 再加两层：解锁后 blur+focus 重建 InputConnection；SafeWebView 在
 *     onCreateInputConnection 里把 password 变体清成普通文本，压住 ROM 的安全键盘
 *   · 提供菜单「粘贴到密码框」：读一次剪贴板，用原生 value setter 填进去并派发
 *     input/change 事件（React / Vue 能收到），完全不依赖网站的 paste 事件
 *
 * 如实边界：不读、不存、不上传密码；剪贴板内容只在用户点「粘贴」时读一次，
 * 不落盘、不进日志、不进备份；canvas 自绘输入框（没有 input 元素）代理够不着；
 * 临时改 type 可能让少数站的表单校验 / 密码管理器不认，可一键关。
 */
public final class InputFree {
    private InputFree() {}

    public static final String FIELD_SELECTORS =
        "input[type=password],input[autocomplete*=password],input[data-secure-keyboard],"
      + "input[data-safe-keyboard],input[name*=password],input[id*=password],"
      + "input[readonly][inputmode],input[data-wwj-pw]";
    public static final String KEYBOARD_SELECTORS =
        "[class*=secure-keyboard],[class*=safe-keyboard],[class*=virtual-keyboard],"
      + "[class*=pwd-keyboard],[class*=password-keyboard],[class*=keyboard-popup],"
      + "[id*=secure-keyboard],[id*=safe-keyboard],[id*=virtual-keyboard],"
      + "[id*=pwd-keyboard],[id*=password-keyboard]";

    /** 注入脚本：allowPaste / forceIme 由站点权限决定，关掉就只做还原、不碰页面 */
    public static String js(boolean allowPaste, boolean forceIme) {
        String s = "(function(){\nif(window.__wwjInput){try{window.__wwjInputReapply&&window.__wwjInputReapply()}catch(e){};return;}\nvar PASTE=__PASTE__,IME=__IME__;\nvar SEL='input[type=password],input[autocomplete*=password],input[data-secure-keyboard],'+\n        'input[data-safe-keyboard],input[name*=password],input[id*=password],'+\n        'input[readonly][inputmode],input[data-wwj-pw]';\nvar KB='[class*=secure-keyboard],[class*=safe-keyboard],[class*=virtual-keyboard],'+\n       '[class*=pwd-keyboard],[class*=password-keyboard],[class*=keyboard-popup],'+\n       '[id*=secure-keyboard],[id*=safe-keyboard],[id*=virtual-keyboard],'+\n       '[id*=pwd-keyboard],[id*=password-keyboard]';\nvar hidden=[],changed=[];\nfunction fields(){var out=[];try{var l=document.querySelectorAll(SEL);\nfor(var i=0;i<l.length;i++)out.push(l[i]);}catch(e){}return out;}\nfunction hideKb(){try{var l=document.querySelectorAll(KB);\nfor(var i=0;i<l.length;i++){var e=l[i];if(e.__wwjHid)continue;\nvar d=e.style.display;if(d==='none')continue;\ne.__wwjHid=1;e.__wwjDisp=d;e.style.display='none';hidden.push(e);}}catch(e){}}\nfunction unlock(){var l=fields();\nfor(var i=0;i<l.length;i++){var e=l[i];\ntry{\n  if(e.hasAttribute('readonly')){e.__wwjRo=1;e.removeAttribute('readonly');}\n  var attrs=['onpaste','oncopy','oncut','onkeydown','onkeypress','onkeyup'];\n  for(var j=0;j<attrs.length;j++){var a=attrs[j];var v=e.getAttribute(a);\n    if(v){e.setAttribute('data-wwj-'+a,v);e.removeAttribute(a);}}\n  if(e.getAttribute('inputmode')&&e.getAttribute('inputmode')!=='text'){\n    e.__wwjIm=e.getAttribute('inputmode');e.setAttribute('inputmode','text');}\n  if(IME&&(e.type==='password')){\n    if(!e.__wwjType){e.__wwjType='password';e.setAttribute('data-wwj-orig-type','password');}\n    try{e.type='text';}catch(x){}\n    try{e.style.webkitTextSecurity='disc';e.style.setProperty('-webkit-text-security','disc');}catch(x){}\n    e.setAttribute('data-wwj-ime','1');\n  }\n  if(!e.__wwjBind){e.__wwjBind=1;\n    e.addEventListener('focus',function(){setTimeout(hideKb,60);},false);}\n  changed.push(e);\n}catch(x){}}\nhideKb();\n/* 0.109：焦点已建立时 InputConnection 早建好，IME 不会重选键盘；主动 blur+focus 重建一次，不动已输入的值。 */\nif(IME&&changed.length&&document.activeElement){\n try{var ae=document.activeElement;\n  for(var k=0;k<changed.length;k++)if(changed[k]===ae){\n   ae.blur();setTimeout(function(){try{ae.focus()}catch(e){}},60);break;}\n }catch(x){}}\n}\nfunction restore(){try{for(var i=0;i<changed.length;i++){var e=changed[i];\n  if(e.__wwjRo){e.setAttribute('readonly','readonly');}\n  var attrs=['onpaste','oncopy','oncut','onkeydown','onkeypress','onkeyup'];\n  for(var j=0;j<attrs.length;j++){var a=attrs[j],v=e.getAttribute('data-wwj-'+a);\n    if(v){e.setAttribute(a,v);e.removeAttribute('data-wwj-'+a);}}\n  if(e.__wwjIm){e.setAttribute('inputmode',e.__wwjIm);}\n  if(e.__wwjType){e.type='password';e.style.webkitTextSecurity='';\n    e.style.removeProperty('-webkit-text-security');e.removeAttribute('data-wwj-ime');}\n  e.removeAttribute('data-wwj-orig-type');\n}for(var k=0;k<hidden.length;k++){var h=hidden[k];\n  if(h&&h.style){h.style.display=h.__wwjDisp||'';h.__wwjHid=0;}}\n}catch(x){}\nchanged=[];hidden=[];window.__wwjInput=0;}\nwindow.__wwjInput={reapply:unlock,restore:restore,fields:fields};\nwindow.__wwjInputReapply=unlock;\nif(PASTE||IME){unlock();setTimeout(unlock,600);setTimeout(hideKb,900);}\n/* 不读输入框里的值、不回传、不改表单提交；网站若用 addEventListener('paste',...,true)\n   在捕获阶段 preventDefault，本脚本移除不了未知 handler —— 那种情况由 App 菜单\n   「粘贴到密码框」走 native 剪贴板 + 原生 value setter 直接填入，不依赖 paste 事件。 */\n})();";
        return s.replace("__PASTE__", allowPaste ? "1" : "0")
                .replace("__IME__", forceIme ? "1" : "0");
    }

    /** 关闭开关时还原：type / readonly / 内联事件 / 键盘浮层 */
    public static String restoreJs() {
        return "(function(){try{window.__wwjInput&&window.__wwjInput.restore&&window.__wwjInput.restore();}catch(e){}})();";
    }

    /** 菜单「粘贴到密码框」：剪贴板文本 JSON 转义后注入，用原生 setter 填值 */
    public static String pasteJs(String text) {
        String s = "(function(){\nvar t=__TEXT__,ok=false,why='';\ntry{\n var l=document.querySelectorAll(\n  'input[type=password],input[data-wwj-ime],input[data-wwj-orig-type],'+\n  'input[autocomplete*=password],input[name*=password],input[id*=password]');\n var e=document.activeElement;\n if(!e||e.tagName!=='INPUT'||!/password|text|tel|number/i.test(e.type||'')){\n   e=null;for(var i=0;i<l.length;i++){if(l[i].offsetParent!==null){e=l[i];break;}}\n }\n if(!e&&l.length)e=l[0];\n if(!e){why='没找到密码框';}\n else{\n   var proto=e.tagName==='TEXTAREA'?HTMLTextAreaElement.prototype:HTMLInputElement.prototype;\n   var set=Object.getOwnPropertyDescriptor(proto,'value');\n   if(set&&set.set)set.set.call(e,t);else e.value=t;\n   try{e.dispatchEvent(new Event('input',{bubbles:true}));}catch(x){}\n   try{e.dispatchEvent(new Event('change',{bubbles:true}));}catch(x){}\n   try{e.focus();}catch(x){}\n   ok=true;\n }\n}catch(x){why=String(x);}\ntry{WWJInput.done(ok?1:0,why);}catch(x){}\n})();";
        return s.replace("__TEXT__", json(text == null ? "" : text));
    }

    /** 单测用：JSON 字符串字面量，防引号 / 换行 / 反斜杠把注入脚本打断 */
    public static String json(String s) {
        StringBuilder b = new StringBuilder();
        b.append('"');
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            switch (c) {
                case '"':  b.append("\\\""); break;
                case '\\': b.append("\\\\"); break;
                case '\n': b.append("\\n"); break;
                case '\r': b.append("\\r"); break;
                case '\t': b.append("\\t"); break;
                case '\b': b.append("\\b"); break;
                case '\f': b.append("\\f"); break;
                default:
                    if (c < 0x20) b.append(String.format("\\u%04x", (int) c));
                    else b.append(c);
            }
        }
        return b.append('"').toString();
    }
}

