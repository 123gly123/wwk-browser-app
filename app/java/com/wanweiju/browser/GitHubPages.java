
package com.wanweiju.browser;

/**
 * 0.50：GitHub Pages 操作层。
 *
 * 依据用户给的 pages.github.com 文档目录，以及 GitHub 官方文档：
 *   · 配置发布源：Settings → Pages → Build and deployment → 从分支部署 →
 *     main / (root) → Save（docs.github.com「配置 GitHub Pages 站点的发布源」）
 *   · 自定义 404：仓库根目录放 404.html / 404.md
 *   · 自定义域：Settings → Pages → Custom domain → 输入域名 → Save；
 *     再到 DNS 服务商加 A 记录 185.199.108.153 等
 *   · HTTPS：Settings → Pages → 勾选 Enforce HTTPS
 *   · 取消发布：在「作者的网站已上线于」旁的菜单 → 取消发布站点（会删除当前部署）
 *   · Jekyll / 自定义工作流 / 排查 404 / 限制：文档入口，只给链接不自动改构建
 *
 * 脚本一律「尽力而为」：找到控件就自动点，找不到就给一张写有官方步骤的
 * 提示卡，**绝不假装成功**；无常驻轮询、不 preventDefault、不改按钮可点性。
 * 破坏性操作（取消发布）由 native 层二次确认后才注入。
 */
public final class GitHubPages {
    private GitHubPages() {}

    public static String settingsPagesUrl(String owner, String repo) {
        return GitHubHelper.repoUrl(owner, repo) + "/settings/pages";
    }

    public static String siteUrl(String owner, String repo) {
        return GitHubApi.siteUrl(owner, repo);
    }

    /** 站点入口文件与可选 404 文件（Pages 根目录） */
    public static final String INDEX = "index.html";
    public static final String NOT_FOUND = "404.html";

    public static String dnsNote() {
        return "DNS 需要作者自己在域名服务商处配置（App 改不了别人的 DNS）：\n"
             + "· 根域名 A 记录：185.199.108.153 / 185.199.109.153 /\n"
             + "  185.199.110.153 / 185.199.111.153\n"
             + "· www 子域 CNAME：用户名.github.io\n"
             + "· 生效可能要 24 小时；Enforce HTTPS 需等证书签发完成。";
    }

    public static String guide() {
        return "pages.github.com · 文档目录里的可办事项：\n"
             + "· 创建 GitHub Pages 网站 / 配置发布源 / 使用自定义工作流\n"
             + "· 创建自定义 404 页面 / 使用 HTTPS 保护站点 / 子模块\n"
             + "· 自定义域（管理 / 验证 / 故障排查）/ Jekyll 主题\n"
             + "· 删除 Pages 站点 / 取消发布 Pages 站点 / 排查 404 错误\n\n"
             + "App 能自动做的：发布内置官网 index.html、配置 main/(root) 发布源、\n"
             + "建 404.html、填自定义域、勾 Enforce HTTPS、取消发布（需二次确认）。\n"
             + "Jekyll / 自定义工作流涉及构建配置，只给文档入口，不自动改。";
    }

    public static String sources() {
        return "pages.github.com · GitHub Pages 文档（用户提供的目录）\n"
             + "docs.github.com · 配置 GitHub Pages 站点的发布源（从分支部署 / main / (root) / 保存）\n"
             + "docs.github.com · 创建自定义 404 页面（404.html 放根目录）\n"
             + "docs.github.com · 管理 GitHub Pages 站点的自定义域（Custom domain / DNS A 记录）\n"
             + "docs.github.com · 使用 HTTPS 保护 GitHub Pages 站点（Enforce HTTPS）\n"
             + "docs.github.com · 取消发布 GitHub Pages 站点（会删除当前部署）\n"
             + "docs.github.com · REST API：Create / Update a GitHub Pages site";
    }

    /* ==================== 注入脚本 ==================== */

    private static String banner(String text) {
        return "function B(t){try{"
             + "var d=document.createElement('div');d.id='__wwj_pages_tip';"
             + "d.setAttribute('style','position:fixed;left:12px;right:12px;bottom:12px;z-index:2147483000;"
             + "padding:14px;background:#0d1117;color:#e6edf3;border-radius:12px;font:14px/1.6 sans-serif;"
             + "white-space:pre-wrap;box-shadow:0 6px 24px rgba(0,0,0,.28)');"
             + "d.textContent=t;"
             + "var o=document.getElementById('__wwj_pages_tip');if(o)o.parentNode.removeChild(o);"
             + "document.body.appendChild(d);}catch(e){}}"
             + "var MSG=" + GitHubHelper.jsq(text) + ";";
    }

    private static String clickText(String re) {
        return "function CT(r){var ns=document.querySelectorAll('button,a,[role=button],summary,input[type=submit],label');"
             + "for(var i=0;i<ns.length;i++){var t=((ns[i].textContent||ns[i].value||ns[i].getAttribute('aria-label')||'')+'').trim();"
             + "if(r.test(t)){try{ns[i].click();return true}catch(x){}}}return false}";
    }

    /** Settings → Pages：自动选「从分支部署」→ main → /(root) → Save */
    public static String enableJs() {
        return "(function(){try{"
             + "if(window.__wwjPagesEnable)return;window.__wwjPagesEnable=1;"
             + banner("万维局：正在自动配置 Pages 发布源（main / (root)）。\n"
                    + "若页面结构已变，请手动：Settings → Pages → 从分支部署 → main / (root) → Save。")
             + clickText("")
             + "var k=0;function step(){k++;if(k>8)return;"
             + "if(CT(/deploy from a branch|从分支部署/i)){B('万维局：已选「从分支部署」，正在选 main 与 /(root) …');setTimeout(step,700);return}"
             + "if(CT(/^main$/i)){B('万维局：已选分支 main …');setTimeout(step,700);return}"
             + "if(CT(/\\/\\s*\\(root\\)|\\/ \\(root\\)|^\\/$/i)){B('万维局：已选 /(root) …');setTimeout(step,700);return}"
             + "if(CT(/^save$/i)){B('万维局：已点 Save。站点地址见 App 提示，首次部署可能要等 1–10 分钟。');return}"
             + "B(MSG);setTimeout(step,700);}"
             + "setTimeout(step,900);"
             + "}catch(e){}})();";
    }

    /** Custom domain：填域名 + Save，并提示 DNS 由用户自己配 */
    public static String domainJs(String domain) {
        return "(function(){try{"
             + "if(window.__wwjPagesDomain)return;window.__wwjPagesDomain=1;"
             + "var D=" + GitHubHelper.jsq(domain) + ";"
             + clickText("")
             + banner("万维局：正在填自定义域 " + domain + "。\n"
                    + "Save 之后还要去域名服务商加 DNS 记录（App 改不了别人的 DNS）：\n"
                    + "A 记录 185.199.108.153 / .109.153 / .110.153 / .111.153，或 www 用 CNAME 指到 用户名.github.io。")
             + "var k=0;function step(){k++;if(k>6)return;"
             + "var ins=document.querySelectorAll('input[type=text],input:not([type])');"
             + "var hit=false;for(var i=0;i<ins.length;i++){var e=ins[i];"
             + "  var tag=(e.name||e.id||e.getAttribute('aria-label')||e.getAttribute('placeholder')||'');"
             + "  if(/custom domain|自定义域/i.test(tag)){"
             + "    var s=Object.getOwnPropertyDescriptor(e.__proto__,'value');"
             + "    try{if(s&&s.set)s.set.call(e,D);else e.value=D}catch(x){e.value=D}"
             + "    try{e.dispatchEvent(new Event('input',{bubbles:true}))}catch(x){}hit=true;break}}"
             + "if(hit){B('万维局：域名已填，正在点 Save …');setTimeout(function(){CT(/^save$/i);B(MSG)},700);return}"
             + "B(MSG);setTimeout(step,700);}"
             + "setTimeout(step,900);"
             + "}catch(e){}})();";
    }

    /** Enforce HTTPS：勾上复选框 */
    public static String httpsJs() {
        return "(function(){try{"
             + "if(window.__wwjPagesHttps)return;window.__wwjPagesHttps=1;"
             + banner("万维局：正在勾选 Enforce HTTPS。\n若按钮不可用，通常是证书还没签发完，等最多 24 小时再来。")
             + "var cs=document.querySelectorAll('input[type=checkbox]'),hit=false;"
             + "for(var i=0;i<cs.length;i++){var c=cs[i];"
             + "var tx=((c.getAttribute('aria-label')||'')+(c.name||'')+(c.id||''));"
             + "var lb=c.id?document.querySelector('label[for=\\\"'+c.id+'\\\"]'):null;"
             + "tx+=(lb?lb.textContent:'');"
             + "if(/enforce https|强制.*https/i.test(tx)){if(!c.checked){try{c.click()}catch(x){}}hit=true;break}}"
             + "B(hit?'万维局：已勾选 Enforce HTTPS。证书签发可能要等最多 24 小时。':MSG);"
             + "}catch(e){}})();";
    }

    /** 取消发布：破坏性，native 已二次确认；这里只尝试点开菜单并给出官方路径 */
    public static String unpublishJs() {
        return "(function(){try{"
             + "if(window.__wwjPagesUnpub)return;window.__wwjPagesUnpub=1;"
             + clickText("")
             + banner("万维局：取消发布会删除当前部署（官方说明：取消发布 Pages 站点会删除当前部署）。\n"
                    + "手动路径：在「作者的网站已上线于 / Your site is live at」消息旁点 … 菜单 → 取消发布站点。\n"
                    + "GitHub 自己的确认弹窗仍由作者自己确认，App 不会绕过。")
             + "CT(/unpublish site|取消发布站点/i);B(MSG);"
             + "}catch(e){}})();";
    }

    /** 站点地址提示卡，在所有流程结束时给 */
    public static String siteOkJs(String owner, String repo) {
        String url = siteUrl(owner, repo);
        return "(function(){try{"
             + "if(window.__wwjPagesOk)return;window.__wwjPagesOk=1;"
             + banner("万维局：官网已发布到 GitHub Pages 🎉\n"
                    + "站点地址：" + url + "\n"
                    + "首次部署可能要等 1–10 分钟；项目站点入口必须是根目录 index.html。")
             + "B(MSG);}catch(e){}})();";
    }

    public static String note() {
        return "Pages 脚本按可见文本找控件、最多 8 次短重试，不是常驻轮询；"
             + "找不到时给写有官方步骤的提示卡，绝不假装成功；"
             + "取消发布会删除当前部署，native 层二次确认后才注入。";
    }
}

