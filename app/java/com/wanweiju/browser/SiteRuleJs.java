
package com.wanweiju.browser;

/**
 * 0.44：禁止此网页「弹到另一个网页」的页面侧轻量脚本。
 *
 * 刻意**不装 MutationObserver、不常驻、不 hook history**：
 * 0.39 已经证明常驻观察脚本会把 B 站 / GitHub 这类 SPA 的主线程打满，
 * 用户当时的原话是「能打开但是点不动」。这里只做三件一次性的事：
 *   ① window.open 直接返回 null（弹窗最主路径）
 *   ② 拦 <a target="_blank"> 的自动 click（isTrusted=false 才拦，真人点击放行）
 *   ③ 拦表单 target=_blank 的自动提交
 * native 侧 WebChromeClient.onCreateWindow 再兜一层，双保险。
 *
 * 只对用户勾选了 POPUP 的那个域名注入；Windy / 画布站 noInject 不注入，
 * 但 native 兜底照样生效 —— 这条边界在 UI 里也写明。
 */
public final class SiteRuleJs {
    private SiteRuleJs() {}

    public static String once(boolean blockPopup) {
        if (!blockPopup) return "";
        return "(function(){try{"
             + "if(window.__wwjRule)return;window.__wwjRule=1;"
             + "var H=location.host,_o=window.open,_t=0;"
             /* ① 弹窗主路径：脚本自动调用一律不返回窗口（口径保留） */
             + "window.open=function(){return null;};"
             /* ② 自动点击的 target=_blank：只拦脚本合成事件，真人点击放行 */
             + "document.addEventListener('click',function(e){"
             + "if(e.isTrusted){_t=Date.now();return;}"
             + "var a=e.target&&e.target.closest?e.target.closest('a'):null;"
             + "if(!a)return;"
             + "var t=(a.getAttribute('target')||'').toLowerCase();"
             + "if(t==='_blank'||t==='_new'||t==='_parent'||t==='_top'){e.preventDefault();e.stopPropagation();}"
             + "},true);"
             /* ③ 自动提交的表单开新窗口 */
             + "document.addEventListener('submit',function(e){"
             + "if(e.isTrusted)return;"
             + "var f=e.target;if(!f)return;"
             + "var t=(f.getAttribute('target')||'').toLowerCase();"
             + "if(t==='_blank'||t==='_new'){e.preventDefault();}"
             + "},true);"
             /* 0.47：真人点击后 900ms 内的 window.open 交回原始实现。
                旧版把它全吞，登录 / 分享 / 支付按钮点了没反应。 */
             + "window.open=function(){try{if(Date.now()-_t<900&&_o)"
             + "return _o.apply(window,arguments);}catch(x){}return null;};"
             + "}catch(e){}})();";
    }

    public static String note() {
        return "一次性脚本：window.open→null、合成点击的 target=_blank / 表单开新窗拦掉；"
             + "真人点击放行；无常驻 Observer、不 hook history。";
    }
}

