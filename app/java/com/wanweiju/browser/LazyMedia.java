
package com.wanweiju.browser;

/**
 * 0.37 懒加载；0.39 重写（修「B 站能打开但点不动」）。
 *
 * 0.37 版的致命处：MutationObserver 每 220ms 对**全文档** querySelectorAll('img,iframe')，
 * 再对每个节点调 getBoundingClientRect()（强制同步布局），改 src 又触发 mutation
 * → B 站这类几百张图的 SPA 上无限循环 → 主线程被打满，点击/滚动排不上队。
 *
 * 0.39：
 *   - 完全删掉 getBoundingClientRect()：首屏/屏外交给 IntersectionObserver 判断，
 *     首屏内 IO 会立刻回调 isIntersecting=true → **保持原 src 不动**，绝不白屏；
 *     屏外才搬到 data-src + 1×1 占位，滑到 rootMargin 400px 才还原。
 *   - MutationObserver 只处理 MutationRecord.addedNodes（及其子树），
 *     不再全文档扫描；每个节点打 data-wwj-seen，绝不重复处理。
 *   - 交互站（Interactive.isInteractive）直接返回空脚本 —— 一个观察者都不装，
 *     点得动优先于省那点流量。
 *   - light 模式：只扫一次、不装常驻 Observer。
 *
 * 故意不碰：canvas / video / audio / svg（Windy 瓦片是 WebGL 画布不是 img；
 * 视频要秒开）、data: / blob:、已有 data-src、data-nolazy。
 */
public final class LazyMedia {
    private LazyMedia() {}

    /** 1×1 透明 SVG，保留原 width/height 属性 / CSS，不塌布局 */
    public static final String PLACEHOLDER =
        "data:image/svg+xml,%3Csvg xmlns='http://www.w3.org/2000/svg' width='1' height='1'%3E%3C/svg%3E";

    public static boolean lazyTag(String tag) {
        return "img".equalsIgnoreCase(tag) || "iframe".equalsIgnoreCase(tag);
    }
    public static boolean movable(String src) {
        if (src == null) return false;
        String s = src.trim();
        if (s.length() < 8) return false;
        String l = s.toLowerCase(java.util.Locale.US);
        return (l.startsWith("http://") || l.startsWith("https://") || l.startsWith("//"))
            && !l.startsWith("data:") && !l.startsWith("blob:");
    }

    public static String js() { return js(false); }
    public static String js(boolean light) { return js(light, false); }

    /** @param interactive true = SPA 交互站，返回空脚本，不注入任何观察者 */
    public static String js(boolean light, boolean interactive) {
        if (interactive) return "";      // 0.39：点得动优先
        return "(function(){"
          + "if(window.__wwjLazy){return;}"
          + "var LIGHT=" + (light ? "1" : "0") + ",PH='" + PLACEHOLDER + "';"
          + "var seen=0,loaded=0,io=null;"
          + "function movable(s){return !!s&&/^(https?:)?\\/\\//i.test(s)&&!/^data:|^blob:/i.test(s);}"
          /* 0.39：不再 getBoundingClientRect。首屏内 IO 立刻回调 → 原 src 保持不动；
             屏外才搬 src，滑到视口再还原。没有强制同步布局，就没有死循环。 */
          + "function restore(e){var u=e.getAttribute('data-src');"
          + "if(!u)return;e.removeAttribute('data-src');e.setAttribute('src',u);"
          + "loaded++;try{e.loading='eager'}catch(x){}"
          + "try{e.removeAttribute('data-wwj-lazy')}catch(x){}}"
          + "function defer(e){if(e.getAttribute('data-src'))return;"
          + "var s=e.getAttribute('src');if(!movable(s))return;"
          + "e.setAttribute('data-src',s);e.setAttribute('data-wwj-lazy','1');"
          + "e.setAttribute('src',PH);try{e.decoding='async'}catch(x){}seen++;}"
          /* 只打标记 + observe，不动 src：首屏图从始至终原样加载，零闪烁。 */
          + "function hold(e){if(e.hasAttribute('data-wwj-seen'))return;"
          + "e.setAttribute('data-wwj-seen','1');"
          + "if(e.hasAttribute('data-nolazy'))return;"
          + "var s=e.getAttribute('src');if(!movable(s))return;"
          + "if(!io)return;"                        // 无 IO：原样放行，绝不让图丢
          + "io.observe(e);}"
          + "function one(root){try{var ns=(root||document).querySelectorAll('img,iframe');"
          + "for(var i=0;i<ns.length;i++){var e=ns[i];"
          + "if(e.tagName==='IMG'||e.tagName==='IFRAME')hold(e);}}catch(x){}}"
          + "try{if(window.IntersectionObserver){io=new IntersectionObserver(function(es){"
          + "for(var i=0;i<es.length;i++){var t=es[i].target;"
          + "if(es[i].isIntersecting){"
          + "  if(t.getAttribute('data-src'))restore(t);"   // 之前屏外、现在滑进来了
          + "  try{io.unobserve(t)}catch(x){}"
          + "}else{defer(t);}"                             // 屏外才搬到 data-src
          + "}},{rootMargin:'400px 0px',threshold:0});}}catch(e){}"
          + "one(document);"
          /* 0.39：只处理新增节点，不全文档重扫；debounce 提到 400ms */
          + "var dt=null,mo=null;"
          + "function added(root){if(!root)return;"
          + "if(root.nodeType===1&&(root.tagName==='IMG'||root.tagName==='IFRAME'))hold(root);"
          + "if(root.querySelectorAll){try{var ns=root.querySelectorAll('img,iframe');"
          + "for(var i=0;i<ns.length;i++)hold(ns[i]);}catch(x){}}}"
          + "function obs(){try{mo=new MutationObserver(function(ms){"
          + "if(dt)return;dt=setTimeout(function(){dt=null;"
          + "for(var i=0;i<ms.length;i++){var an=ms[i].addedNodes;"
          + "for(var j=0;j<an.length;j++)added(an[j]);}},400);});"
          + "mo.observe(document.body||document.documentElement,"
          + "{childList:true,subtree:true});}catch(x){}}"
          + "if(!LIGHT)obs();"
          + "window.__wwjLazy={seen:function(){return seen},loaded:function(){return loaded},"
          + "off:function(){try{mo&&mo.disconnect()}catch(x){}"
          + "try{io&&io.disconnect()}catch(x){}"
          + "try{var ns=document.querySelectorAll('[data-src]');"
          + "for(var i=0;i<ns.length;i++)restore(ns[i])}catch(x){}"
          + "window.__wwjLazy=null;}};"
          + "})();";
    }

    public static String offJs() {
        return "(function(){try{window.__wwjLazy&&window.__wwjLazy.off()}catch(e){}})();";
    }

    public static String note(int seen) {
        return seen > 0 ? "懒加载已接管 " + seen + " 个屏外图片 / iframe" : "懒加载已开（本页首屏无屏外媒体）";
    }
}

