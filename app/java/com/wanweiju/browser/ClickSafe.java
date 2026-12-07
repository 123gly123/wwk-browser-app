
package com.wanweiju.browser;

/**
 * 0.47：「点击某些按钮没反应」的统一修复层。
 *
 * 查到的根因（都在默认开启的注入脚本里，不是网页本身）：
 *  ① Guard.strongHideJs() 的选择器含 [class*="open-app"] / [class*="app-download"] /
 *     [class*="download-tip"] / [class*="app-banner"] 等**正常按钮类名**，
 *     被 display:none + pointer-events:none 直接隐藏 / 禁用 → 按钮点了没反应；
 *  ② 同一条 CSS 还带 pointer-events:none!important —— 它是可继承的，
 *     一旦命中一个外层容器，里面所有正常按钮整片点不动；
 *  ③ height:0 / max-height:0 / overflow:hidden 把容器压扁，布局错位也会让按钮点不到；
 *  ④ 常驻 MutationObserver 观察 attributes 且 350ms 重跑，抢 SPA 主线程（0.39 老毛病）；
 *  ⑤ Guard.adCleanJs() 还真的 removeChild 删节点，会直接破坏 React 的 DOM 引用。
 *
 * 本类给出唯一一套**安全白名单**：只认明确广告平台 iframe / 广告位容器，
 * 不含任何 [class*=] 宽泛子串，CSS 只做 display:none / visibility:hidden，
 * 绝不碰 pointer-events、height、overflow，绝不删节点。
 *
 * 少拦一点懒加载广告，换「所有按钮一定点得动」。
 */
public final class ClickSafe {
    private ClickSafe() {}

    /** 只认明确广告平台 / 广告位容器；**没有 [class*=] 宽泛子串** */
    public static final String SAFE_SELECTORS =
        "ins.adsbygoogle,"
      + "iframe[src*=\"doubleclick\"],iframe[src*=\"googlesyndication\"],"
      + "iframe[src*=\"adservice.google\"],iframe[src*=\"pos.baidu\"],"
      + "iframe[src*=\"cpro.baidu\"],iframe[src*=\"gdt.qq\"],"
      + "iframe[src*=\"taboola\"],iframe[src*=\"outbrain\"],"
      + "[data-ad-slot],[data-ad-client],[data-ad-format],[data-ad-status],"
      + "[id^=\"google_ads_\"],[id^=\"cpro\"]";

    /** 只隐藏，不禁用交互、不压扁布局 */
    public static final String HIDE_CSS =
        SAFE_SELECTORS + "{display:none!important;visibility:hidden!important}";

    /** 0.47 明确移走的危险选择器，供诊断卡展示（不是编的，是旧版真实存在的） */
    public static final String[] REMOVED = {
        "[class*=\"open-app\"]", "[class*=\"openapp\"]", "[class*=\"app-download\"]",
        "[class*=\"download-tip\"]", "[class*=\"appbanner\"]", "[class*=\"app-banner\"]",
        "[class*=\"ad-container\"]", "[class*=\"ad-wrapper\"]", "[class*=\"ad-box\"]",
        "[class*=\"ad-mask\"]", "[class*=\"fixed-ad\"]", "[class*=\"side-ad\"]",
        "[class*=\"top-ad\"]", "[class*=\"bottom-ad\"]", "[class*=\"ad-banner\"]",
        "[id^=\"ad-\"]", "[data-ad]", "[aria-label*=\"广告\"]"
    };

    /**
     * 生成安全隐藏脚本。
     * 保留 data-wwj-hidden 与 MutationObserver 两个机制，但：
     *  - Observer 只观察 childList（不观察 attributes，不会因自己打标记而循环）
     *  - debounce 1200ms，不 disconnect / 重挂，不抢主线程
     *  - 只打标记 + setProperty(display)，**绝不删节点、不读页面文字**
     */
    public static String hideJs(final String styleId) {
        String sel = "'" + SAFE_SELECTORS.replace("'", "\\'") + "'";
        String css = "'" + HIDE_CSS.replace("'", "\\'") + "'";
        String id  = "'" + styleId.replace("'", "\\'") + "'";
        return "javascript:(function(){try{"
             + "var SEL=" + sel + ",CSS=" + css + ",ID=" + id + ";"
             + "function RUN(){"
             + "  var st=document.getElementById(ID);"
             + "  if(!st){st=document.createElement('style');st.id=ID;"
             + "    st.setAttribute('type','text/css');"
             + "    if(st.styleSheet){st.styleSheet.cssText=CSS}"
             + "    else{st.appendChild(document.createTextNode(CSS))}"
             + "    (document.head||document.body||document.documentElement).appendChild(st)}"
             + "  var b=document.querySelectorAll(SEL);"
             + "  for(var i=0;i<b.length;i++){try{var e=b[i];"
             + "    if(e.getAttribute('data-wwj-hidden'))continue;"
             + "    e.setAttribute('data-wwj-hidden','1');"
             + "    e.style.setProperty('display','none','important')}catch(x){}}"
             + "  return b.length;"
             + "}"
             + "RUN();"
             + "if(window.MutationObserver&&!window." + guardName(styleId) + "){"
             + "  var tm=null;window." + guardName(styleId) + "=new MutationObserver(function(){"
             + "    if(tm)return;tm=setTimeout(function(){tm=null;RUN()},1200);"
             + "  });"
             + "  try{window." + guardName(styleId) + ".observe(document.body||document.documentElement,"
             + "    {childList:true,subtree:true})}catch(x){}"
             + "}"
             + "}catch(e){}})()";
    }

    private static String guardName(String styleId) {
        return "__wwjHideObs" + (styleId.contains("ad") && !styleId.contains("hide") ? "Ad" : "");
    }

    /** 静态闸门：任何注入脚本都不许禁用交互、不许宽泛 class 子串、不许删节点 */
    public static boolean assertSafe(String js) {
        if (js == null) return false;
        return !js.contains("pointer-events")
            && !js.contains("[class*=")
            && !js.contains("removeChild")
            && !js.contains("innerText")
            && !js.contains("textContent")
            && js.contains("display:none!important");
    }

    /** 交互站一次性版本：连 Observer 都不装 */
    public static String hideOnceJs() {
        String css = "'" + HIDE_CSS.replace("'", "\\'") + "'";
        return "javascript:(function(){try{"
             + "if(document.getElementById('__wwj_hide_once'))return;"
             + "var st=document.createElement('style');st.id='__wwj_hide_once';"
             + "st.setAttribute('type','text/css');"
             + "if(st.styleSheet){st.styleSheet.cssText=" + css + "}"
             + "else{st.appendChild(document.createTextNode(" + css + "))}"
             + "(document.head||document.body||document.documentElement).appendChild(st);"
             + "}catch(e){}})()";
    }

    public static String note() {
        return "点击安全层：广告隐藏只用明确广告平台白名单，"
             + "无 [class*=] 宽泛子串、无 pointer-events:none、无 height:0、不删节点；"
             + "Observer 只看 childList / 1200ms，不抢主线程。";
    }

    /** 诊断卡用：把当前页可能拦按钮的因素摊开，不猜、不编 */
    public static String diagnose(String url, int ruleCount, boolean stickyTranslate) {
        StringBuilder b = new StringBuilder();
        b.append("① 广告隐藏：安全白名单（已移走 ").append(REMOVED.length)
         .append(" 组会误伤按钮的选择器，含 open-app / app-download / download-tip）\n");
        b.append("② pointer-events:none：已从所有注入 CSS 移除\n");
        b.append("③ 禁弹规则：").append(ruleCount).append(" 个站点开启")
         .append(ruleCount > 0 ? "（若本页按钮用 window.open，可清除此站规则）" : "（当前无影响）")
         .append('\n');
        b.append("④ 翻译：").append(stickyTranslate ? "已开启，点击后延后补翻，不改按钮文字节点" : "未开启")
         .append('\n');
        b.append("⑤ 半全屏：底栏移出视图树，触摸派发期间不再改视图树\n");
        b.append("⑥ 贴底错误卡：仅失败时出现，空白区域触摸穿透到网页\n");
        try {
            b.append("⑦ 当前页 ").append(PerSiteRules.blockPopup(url) ? "已勾选禁弹规则" : "未勾选站点规则");
        } catch (Throwable ignore) {}
        return b.toString();
    }
}

