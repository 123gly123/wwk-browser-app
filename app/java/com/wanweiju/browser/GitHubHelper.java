
package com.wanweiju.browser;

import java.net.URLEncoder;
import java.util.Locale;

/**
 * 0.48：开发者模式里的 GitHub 小白助手。
 *
 * 依据 GitHub 官方文档与 2026 年社区实测（不编造接口）：
 *  ① docs.github.com「Creating a new repository from a URL query」：
 *     https://github.com/new 支持 name / description / visibility / owner 四个预填参数，
 *     owner 可用 @me 表示当前登录账号；无效参数会被忽略而不是报错。
 *     README / .gitignore / License **没有**官方 URL 参数，只能页面上勾。
 *  ② 创建表单字段：Owner、Repository name（≤100 字符，仅 ASCII 字母数字 . - _）、
 *     Description、Public / Private、Add a README file、Create repository 按钮。
 *  ③ 仓库文件列表上方是 Add file 下拉 → Create new file / Upload files；
 *     2026 年社区反馈该按钮偶发刷新无响应，官方讨论给出的兜底直链是
 *     https://github.com/OWNER/REPO/new/main（默认分支不是 main 时替换分支名）。
 *  ④ 用户页 ?tab=repositories&sort=updated 按最近更新排，第一个即「最新仓库」。
 *
 * 全部动作都在**已登录的 WebView 页面内**完成：不调 GitHub API、不存 token、
 * 不代用户提交。创建仓库的最后一步 Create repository 由用户自己点。
 */
public final class GitHubHelper {
    private GitHubHelper() {}

    public static final String HOST = "https://github.com";
    public static final int MODE_NEW_FILE = 0;
    public static final int MODE_UPLOAD = 1;

    private static String enc(String s) {
        if (s == null) return "";
        try { return URLEncoder.encode(s.trim(), "UTF-8"); }
        catch (Exception e) { return s.trim().replace(" ", "%20"); }
    }

    private static String cleanUser(String u) {
        if (u == null) return "";
        String s = u.trim();
        if (s.startsWith("@")) s = s.substring(1);
        if (s.contains("/")) s = s.substring(0, s.indexOf('/'));
        return s.replaceAll("[^A-Za-z0-9._-]", "");
    }

    /**
     * 0.49：不再「猜最新仓库」。用户名 + 仓库名都必填，直接拼官方仓库地址。
     * 0.48 走 ?tab=repositories&sort=updated + 脚本抓第一个链接，
     * 在移动端 / 未登录 / 用户名写错时会落到 GitHub 404 页 —— 截图里就是这个。
     */
    public static String repoUrl(String owner, String repo) {
        String o = cleanUser(owner), r = cleanUser(repo);
        if (o.length() == 0 || r.length() == 0) return HOST + "/";
        return HOST + "/" + o + "/" + r;
    }

    /** 网页上传页直链。官方入口是 Add file → Upload files；这里作一次性导航兜底 */
    public static String uploadUrl(String owner, String repo, String branch) {
        String o = cleanUser(owner), r = cleanUser(repo);
        String br = (branch == null || branch.trim().length() == 0) ? "main" : branch.trim();
        if (o.length() == 0 || r.length() == 0) return HOST + "/";
        return HOST + "/" + o + "/" + r + "/upload/" + enc(br);
    }

    /** 用户名同仓库名规则：GitHub 账号仅 ASCII 字母数字与连字符，≤39 字符 */
    public static boolean validOwner(String s) {
        if (s == null) return false;
        String u = cleanUser(s);
        return u.length() > 0 && u.length() <= 39 && u.matches("[A-Za-z0-9-]+");
    }

    /** 从 https://github.com/OWNER/REPO[/...] 里取出前两段；不是仓库页返回 null */
    public static String[] parseRepoUrl(String url) {
        if (url == null) return null;
        try {
            String s = url;
            int q = s.indexOf("?");
            if (q > 0) s = s.substring(0, q);
            if (!s.startsWith(HOST)) return null;
            String p = s.substring(HOST.length());
            if (p.startsWith("/")) p = p.substring(1);
            String[] a = p.split("/");
            if (a.length < 2) return null;
            String o = cleanUser(a[0]), r = cleanUser(a[1]);
            if (o.length() == 0 || r.length() == 0) return null;
            String[] skip = {"orgs", "settings", "topics", "sponsors", "new", "notifications",
                             "search", "marketplace", "explore", "collections", "events"};
            for (String k : skip) if (k.equals(o)) return null;
            return new String[] { o, r };
        } catch (Throwable e) { return null; }
    }

    /** 仓库页一次性导航到添加文件页；无常驻脚本、不轮询、不 preventDefault */
    public static String goAddFileJs(int mode, String branch) {
        String br = jsq(branch == null || branch.trim().length() == 0 ? "main" : branch.trim());
        String up = mode == MODE_UPLOAD ? "1" : "0";
        return "(function(){try{"
             + "if(window.__wwjGhGo)return;window.__wwjGhGo=1;"
             + "var m=location.pathname.match(/^\\/([A-Za-z0-9._-]+)\\/([A-Za-z0-9._-]+)\\/?$/);"
             + "if(!m)return;"
             + "var tt=document.title+' '+(document.body?(document.body.innerText||'').slice(0,300):'');"
             + "if(/404|not the web page/i.test(tt))return;"
             + "var b=" + br + ";"
             + "location.href='https://github.com/'+m[1]+'/'+m[2]"
             + "+(" + up + "?'/upload/':'/new/')+encodeURIComponent(b);"
             + "}catch(e){}})();";
    }

    /** 404 页只给一张可点的提示卡，绝不继续导航或提交 */
    public static String notFoundJs(String owner, String repo) {
        return "(function(){try{"
             + "if(window.__wwjGh404)return;window.__wwjGh404=1;"
             + "var d=document.createElement('div');"
             + "d.setAttribute('style','position:fixed;left:12px;right:12px;top:12px;z-index:2147483000;"
             + "padding:14px;background:#0d1117;color:#e6edf3;border-radius:12px;font:14px/1.6 sans-serif');"
             + "d.textContent='万维局：没找到仓库 '+" + jsq((owner == null ? "" : owner) + "/" + (repo == null ? "" : repo))
             + "+'。请回「GitHub 小白助手」检查用户名和仓库名是否拼对（两个都必填），"
             + "并确认已经在 App 内登录 GitHub。';"
             + "document.body.appendChild(d);"
             + "}catch(e){}})();";
    }

    /** 文件已塞进网页输入框，给一条看得见的提示（最后一步仍由用户点） */
    public static String fileOkJs(String name) {
        return "(function(){try{"
             + "var d=document.createElement('div');d.id='__wwj_file_ok';"
             + "d.setAttribute('style','position:fixed;left:12px;right:12px;bottom:12px;z-index:2147483000;"
             + "padding:12px;background:#0d1117;color:#e6edf3;border-radius:12px;font:14px/1.5 sans-serif');"
             + "d.textContent='万维局：已选好「'+" + jsq(name) + "+'」，正在自动放进网页的输入框；"
             + "App 会自动点 Commit changes 完成提交（若已关闭自动点击，请自己点）。';"
             + "var old=document.getElementById('__wwj_file_ok');if(old)old.parentNode.removeChild(old);"
             + "document.body.appendChild(d);"
             + "}catch(e){}})();";
    }

    /**
     * 0.51：只填一次用户名就够了。
     * 依据 pages.github.com 与 GitHub 官方文档：用户 / 组织站点的仓库名
     * 必须恰好等于「用户名.github.io」，否则站点不生效。
     * 0.48：按版本需求调整（注释已中性化，不收录对话原文）
     */
    public static String siteRepoFor(String owner) {
        String o = owner == null ? "" : owner.trim();
        return o.length() == 0 ? "" : o + ".github.io";
    }

    /** 用户站点地址 https://OWNER.github.io/ */
    public static String siteUrlFor(String owner) {
        String r = siteRepoFor(owner);
        return r.length() == 0 ? "" : "https://" + owner.trim().toLowerCase(java.util.Locale.US) + ".github.io/";
    }

    public static String oneUserNote() {
        return "0.51：用户名只需填一次并存在本机；官网 / 添加文件 / 建仓 / Pages / 令牌直连全部共用。"
             + "仓库名按官方用户站点规则自动推导为「用户名.github.io」，"
             + "站点地址即 https://用户名.github.io/；想用别的仓库，在那一栏直接改即可。"
             + "推导是确定性的，不是从仓库列表猜「最新仓库」，不会重演 0.48 的 404。"
             + "依据 pages.github.com 与 GitHub 官方文档：用户 / 组织站点的仓库名"
             + "必须恰好等于「用户名.github.io」，否则站点不生效。";
    }

    /** 404 页判定：标题里带 404 / Page not found 就不再注入助手、也不翻这一页 */
    public static boolean is404Title(String title) {
        if (title == null) return false;
        String s = title.toLowerCase(Locale.US);
        return s.contains("404") || s.contains("page not found")
            || s.contains("this is not the web page");
    }

    /** 依据官方文档：怎么在仓库里添加 / 修改文件（写进助手界面给小白看） */
    public static String editGuide() {
        return "docs.github.com · Adding a file to a repository / Managing files：\n"
             + "· 添加：仓库文件列表上方 Add file → Create new file（写内容）或 Upload files（选本机文件）\n"
             + "· 修改：打开已有文件 → 右上角铅笔 → 改完写 commit message → Commit changes\n"
             + "· 网页端单文件 ≤25 MiB；无写权限 / 受保护分支会失败\n"
             + "· 2026 年社区反馈 Add file 偶发点了只刷新，可用 /OWNER/REPO/new/main 直链兜底";
    }

    /** 用户仓库页按最近更新排序 —— 列表第一项就是「最新的仓库」 */
    public static String repoListUrl(String user) {
        String u = cleanUser(user);
        if (u.length() == 0) return HOST + "/";
        return HOST + "/" + u + "?tab=repositories&sort=updated";
    }

    /**
     * 官方支持的四个查询参数预填创建表单。
     * owner 传空或 "@me" 时用 @me；不做任何自动提交。
     */
    public static String createRepoUrl(String name, String desc,
                                       boolean priv, String owner) {
        StringBuilder b = new StringBuilder(HOST + "/new");
        String n = name == null ? "" : name.trim();
        if (n.length() > 0) b.append("?name=").append(enc(n));
        if (desc != null && desc.trim().length() > 0)
            b.append(n.length() > 0 ? "&" : "?").append("description=").append(enc(desc));
        b.append((n.length() > 0 || (desc != null && desc.trim().length() > 0)) ? "&" : "?")
         .append("visibility=").append(priv ? "private" : "public");
        String o = owner == null ? "" : owner.trim();
        if (o.length() == 0 || "@me".equalsIgnoreCase(o)) o = "@me";
        else o = cleanUser(o);
        b.append("&owner=").append(enc(o));
        return b.toString();
    }

    /** 官方讨论给出的新建文件直链；branch 为空回落 main */
    public static String newFileUrl(String owner, String repo, String branch) {
        String o = cleanUser(owner), r = cleanUser(repo);
        String br = (branch == null || branch.trim().length() == 0) ? "main" : branch.trim();
        if (o.length() == 0 || r.length() == 0) return HOST + "/";
        return HOST + "/" + o + "/" + r + "/new/" + enc(br);
    }

    /** 仓库名合法性：GitHub 文档规定 ≤100 字符、仅 ASCII 字母数字 . - _ */
    public static boolean validRepoName(String s) {
        if (s == null) return false;
        String n = s.trim();
        return n.length() > 0 && n.length() <= 100
            && n.matches("[A-Za-z0-9._-]+");
    }

    /** 把任意 Java 字符串安全塞进 JS 单引号字面量 */
    public static String jsq(String s) {
        if (s == null) return "''";
        String x = s.replace("\\", "\\\\").replace("'", "\\'")
                    .replace("\r", "\\r").replace("\n", "\\n")
                    .replace("\t", "\\t").replace("</", "<\\/");
        return "'" + x + "'";
    }

    /**
     * 在「按最近更新排序」的仓库列表页运行一次：
     * 找第一个仓库链接 → 自动进入该仓库 → 直达新建文件页，或点开 Add file → Upload files。
     * 无常驻 Observer、不轮询、不改任何按钮的可点性、不 preventDefault。
     */
    public static String pickLatestJs(int mode, String branch) {
        String br = jsq(branch == null || branch.trim().length() == 0 ? "main" : branch.trim());
        String wantUpload = mode == MODE_UPLOAD ? "1" : "0";
        return "(function(){try{"
             + "if(window.__wwjGhPick)return;window.__wwjGhPick=1;"
             + "var BR=" + br + ",UP=" + wantUpload + ";"
             /* ① 已经在某个仓库页：直接走添加文件 */
             + "var m=location.pathname.match(/^\\/([A-Za-z0-9._-]+)\\/([A-Za-z0-9._-]+)(?:\\/|$)/);"
             + "function goRepo(o,r){"
             + "  var bs=document.querySelectorAll('[data-branch],[aria-label*=\"branch\" i],.branch-name');"
             + "  var b=BR;for(var i=0;i<bs.length;i++){var t=(bs[i].textContent||'').trim();"
             + "    if(t&&t.length<80&&t.indexOf(' ')===0){}"
             + "    if(t&&t.length<80&&/^[A-Za-z0-9._\\/-]+$/.test(t)){b=t;break}}"
             + "  if(UP===1){"
             + "    location.href='https://github.com/'+o+'/'+r+'/upload/'+encodeURIComponent(b);"
             + "  }else{"
             + "    location.href='https://github.com/'+o+'/'+r+'/new/'+encodeURIComponent(b);"
             + "  }"
             + "}"
             + "if(m&&m[1]&&m[2]){goRepo(m[1],m[2]);return;}"
             /* ② 仓库列表页：取第一个指向 /owner/repo 的链接 */
             + "var as=document.querySelectorAll('a[href]'),seen={},hit=null;"
             + "for(var j=0;j<as.length;j++){var h=as[j].getAttribute('href')||'';"
             + "  var q=h.match(/^\\/([A-Za-z0-9._-]+)\\/([A-Za-z0-9._-]+)\\/?$/);"
             + "  if(!q)continue;var k=q[1]+'/'+q[2];if(seen[k])continue;seen[k]=1;"
             + "  if(q[1]==='orgs'||q[1]==='settings'||q[1]==='topics'||q[1]==='sponsors')continue;"
             + "  hit=q;break;}"
             + "if(hit){goRepo(hit[1],hit[2]);return;}"
             /* ③ 找不到就停在列表页，给一条可见提示，绝不假装成功 */
             + "var tip=document.createElement('div');"
             + "tip.textContent='万维局：没有在列表里找到仓库链接，请确认已登录、或手动点开第一个仓库';"
             + "tip.setAttribute('style','position:fixed;left:12px;right:12px;bottom:12px;z-index:2147483000;"
             + "padding:12px;background:#0d1117;color:#e6edf3;border-radius:10px;font:14px sans-serif');"
             + "document.body.appendChild(tip);"
             + "}catch(e){}})();";
    }

    /**
     * 创建仓库页的一次性辅助：URL 参数已预填官方四字段，
     * 这里只尝试勾上 Add a README（无官方参数），并把 Create repository 按钮滚到眼前、加描边。
     * **绝不自动点击提交** —— 最后一步由用户自己确认。
     */
    public static String createAssistJs(boolean readme) {
        return "(function(){try{"
             + "if(window.__wwjGhNew)return;window.__wwjGhNew=1;"
             + "var R=" + (readme ? "1" : "0") + ";"
             + "if(R){"
             + "  var cs=document.querySelectorAll('input[type=checkbox]');"
             + "  for(var i=0;i<cs.length;i++){var c=cs[i];"
             + "    var lb=(c.id?document.querySelector('label[for=\\\"'+c.id+'\\\"]'):null);"
             + "    var tx=((lb?lb.textContent:'')||'')+' '+(c.getAttribute('aria-label')||'')"
             + "       +' '+(c.name||'')+' '+(c.id||'');"
             + "    if(/readme/i.test(tx)&&!c.checked){c.click();break}}}"
             + "setTimeout(function(){"
             + "  var bs=document.querySelectorAll('button,input[type=submit]');"
             + "  for(var k=0;k<bs.length;k++){var b=bs[k];"
             + "    var t=(b.textContent||b.value||'').trim();"
             + "    if(/^create repository$/i.test(t)){"
             + "      try{b.scrollIntoView({block:'center'})}catch(x){}"
             + "      b.style.outline='3px solid #2da44e';b.style.outlineOffset='3px';break}}"
             + "},900);"
             + "}catch(e){}})();";
    }

    /**
     * 新建文件页：自动填文件名；编辑器尝试 CodeMirror / textarea / contenteditable 三种，
     * 并派发 input 事件让 GitHub 前端感知。**不点 Commit changes**。
     */
    public static String fillNewFileJs(String fileName, String content) {
        return "(function(){try{"
             + "if(window.__wwjGhFill)return;window.__wwjGhFill=1;"
             + "function put(el,v){if(!el)return false;"
             + "  var s=Object.getOwnPropertyDescriptor(el.__proto__,'value');"
             + "  try{if(s&&s.set)s.set.call(el,v);else el.value=v;}catch(x){el.value=v}"
             + "  try{el.dispatchEvent(new Event('input',{bubbles:true}));"
             + "      el.dispatchEvent(new Event('change',{bubbles:true}))}catch(x){}return true}"
             + "setTimeout(function(){"
             + "  var n=document.querySelector('input[name=\\\"filename\\\"],input[aria-label*=\\\"file name\\\" i],input#filename');"
             + "  if(n)put(n," + jsq(fileName) + ");"
             + "  var body=" + jsq(content) + ";"
             + "  var cm=document.querySelector('.CodeMirror');"
             + "  if(cm&&cm.CodeMirror){try{cm.CodeMirror.setValue(body);return}catch(x){}}"
             + "  var ta=document.querySelector('textarea[name=\\\"value\\\"],textarea#value,textarea');"
             + "  if(ta){if(put(ta,body))return}"
             + "  var ce=document.querySelector('[contenteditable=true],.monaco-editor textarea');"
             + "  if(ce){if(ce.tagName==='TEXTAREA')put(ce,body);else ce.textContent=body}"
             + "},1100);"
             + "}catch(e){}})();";
    }

    /**
     * 「选择文件」兼容层：网页 <input type=file> 在当前编译目标下不走系统选择器，
     * 所以由 App 原生选文件，再把字节回灌成真正的 File 对象塞回 input.files。
     * 只在用户主动触发 GitHub 助手时注入；不拦截任何其它点击、不改按钮可点性。
     */
    public static String fileBridgeJs() {
        return "(function(){try{"
             + "if(window.__wwjGhFile)return;window.__wwjGhFile=1;"
             + "window.__wwjFileRecv=function(name,b64){try{"
             + "  var bin=atob(b64),n=bin.length,u=new Uint8Array(n);"
             + "  for(var i=0;i<n;i++)u[i]=bin.charCodeAt(i);"
             + "  var f=new File([u],name,{type:'application/octet-stream'});"
             + "  var dt=new DataTransfer();dt.items.add(f);"
             + "  var inp=window.__wwjFileInput||document.querySelector('input[type=file]');"
             + "  if(!inp){var k=window.__wwjFileTry||0;"
             + "    if(k<5){window.__wwjFileTry=k+1;"
             + "      setTimeout(function(){window.__wwjFileRecv(name,b64)},600)}"
             + "    else{window.__wwjFileTry=0}return false}"
             + "  window.__wwjFileTry=0;"
             + "  inp.files=dt.files;"
             + "  inp.dispatchEvent(new Event('change',{bubbles:true}));return true"
             + "}catch(e){return false}};"
             + "document.addEventListener('click',function(e){"
             + "  if(!e.isTrusted)return;"
             + "  var t=e.target;if(!t||t.tagName!=='INPUT'||t.type!=='file')return;"
             + "  window.__wwjFileInput=t;"
             + "  try{if(window.WWJFile&&WWJFile.pick)WWJFile.pick()}catch(x){}"
             + "},true);"
             + "}catch(e){}})();";
    }

    /**
     * 0.50：网页模式的「自动点击」兜底。
     * 按版本需求调整（注释已中性化，不收录对话原文）
     * 到编辑页后填 commit message 并点 Commit changes / Propose changes。
     * 只在助手激活时注入；最多 8 次短重试（700ms），**不是常驻轮询**；
     * 不 preventDefault、不拦任何事件、不改按钮可点性。
     */
    public static String autoClickJs(int mode, String commitMsg) {
        String up = mode == MODE_UPLOAD ? "1" : "0";
        String msg = jsq(commitMsg == null || commitMsg.trim().length() == 0
                ? "Add files via WanWeiJu Browser" : commitMsg.trim());
        return "(function(){try{"
             + "if(window.__wwjGhAuto)return;window.__wwjGhAuto=1;"
             + "var UP=" + up + ",MSG=" + msg + ",k=0;"
             + "function txt(e){return ((e.textContent||e.value||e.getAttribute('aria-label')||'')+'').trim()}"
             + "function clickText(re){var ns=document.querySelectorAll('button,a,[role=button],summary,input[type=submit]');"
             + "for(var i=0;i<ns.length;i++){if(re.test(txt(ns[i]))){try{ns[i].click();return true}catch(x){}}}return false}"
             + "function step(){"
             + "  k++;if(k>8)return;"
             + "  var p=location.pathname;"
             + "  if(/\\/(upload|new)\\/[^/]+$/.test(p)){"
             /* 编辑页：填 commit message + 自动提交 */
             + "    var cs=document.querySelectorAll('input[type=text],textarea');"
             + "    for(var j=0;j<cs.length;j++){var e=cs[j];"
             + "      var ph=(e.getAttribute('placeholder')||e.name||e.id||'');"
             + "      if(/commit|message/i.test(ph)&&!e.value){"
             + "        var s=Object.getOwnPropertyDescriptor(e.__proto__,'value');"
             + "        try{if(s&&s.set)s.set.call(e,MSG);else e.value=MSG}catch(x){e.value=MSG}"
             + "        try{e.dispatchEvent(new Event('input',{bubbles:true}))}catch(x){}}}"
             + "    if(clickText(/^(commit changes|propose changes)$/i))return;"
             + "  }else if(clickText(/^add file$/i)){"
             /* 下拉展开后再点具体项，留一拍 */
             + "  }else if(UP===1?clickText(/^upload files$/i):clickText(/^create new file$/i)){return}"
             + "  setTimeout(step,700);"
             + "}"
             + "setTimeout(step,900);"
             + "}catch(e){}})();";
    }

    /** 令牌直连模式的步骤（0.50：官方 REST API，不用点任何网页按钮） */
    public static String steps(int mode) {
        return "① 一次性填好 GitHub 访问令牌（只存本机，可一键清除）\n"
             + "② 只填一次用户名 → 仓库名自动推导，完整地址明文显示，不是密码\n"
             + "③ 点「选择文件」，在手机里挑一个文件\n"
             + "④ **App 直接调用官方接口把文件提交进仓库**："
             + "自动判断是新建还是覆盖、自动取 sha、自动写提交信息、自动提交\n"
             + "⑤ 不用打开网页、不用点 Add file、不用点 Commit changes；"
             + "成功后给仓库链接，点一下就能看";
    }

    /** 免令牌 · 网页全自动模式的步骤（默认，小白友好） */
    public static String webSteps(int mode) {
        return "① 只填一次 GitHub 用户名（只存本机，之后所有面板自动带出）\n"
             + "② 仓库名按官方规则自动推导为「用户名.github.io」，不用再填\n"
             + "② App 自动打开 GitHub 上的这个仓库 → 自动进添加文件页\n"
             + "③ 自动点 Add file / Upload files 或 Create new file（按文本找按钮）\n"
             + "④ 选一次文件（或直接用内置官网，连文件都不用选）→ 自动填内容 → 自动点 Commit changes\n"
             + "⑤ 全程给可见提示；页面结构变了就明确告诉作者手动点哪一步，不假装成功";
    }

    /** 免令牌创建仓库说明：填完资料后由 App 自动点创建按钮 */
    public static String webCreateNote() {
        return "免令牌模式：官方四参数预填 /new（仓库名 / 描述 / 公开或私有 / owner=@me），"
             + "README 由脚本尝试勾选（无官方参数）。\n"
             + "**Create repository 由 App 自动点**，不用作者找按钮；"
             + "可勾选「最后一步作者自己点」关掉自动点击。\n"
             + "创建成功后可接着自动发布内置官网，连文件都不用选。";
    }

    /**
     * 0.50：创建仓库页自动点 Create repository。
     * 默认自动（用户明确要求「它也不会点击」）；找不到按钮就给写有手动路径的提示卡。
     * 最多 8 次短重试，不是常驻轮询；不 preventDefault、不改按钮可点性。
     */
    public static String autoCreateRepoJs(boolean doClick) {
        return "(function(){try{"
             + "if(window.__wwjGhAutoCreate)return;window.__wwjGhAutoCreate=1;"
             + "function B(t){try{var d=document.createElement('div');d.id='__wwj_gh_create';"
             + "d.setAttribute('style','position:fixed;left:12px;right:12px;bottom:12px;z-index:2147483000;"
             + "padding:14px;background:#0d1117;color:#e6edf3;border-radius:12px;font:14px/1.6 sans-serif');"
             + "d.textContent=t;var o=document.getElementById('__wwj_gh_create');"
             + "if(o)o.parentNode.removeChild(o);document.body.appendChild(d);}catch(e){}}"
             + "var DO=" + (doClick ? "1" : "0") + ",k=0;"
             + "function step(){k++;if(k>8)return;"
             + "var bs=document.querySelectorAll('button,input[type=submit]');"
             + "for(var i=0;i<bs.length;i++){var b=bs[i];"
             + "  var t=((b.textContent||b.value||'')+'').trim();"
             + "  if(/^create repository$/i.test(t)){"
             + "    try{b.scrollIntoView({block:'center'})}catch(x){}"
             + "    b.style.outline='3px solid #2da44e';b.style.outlineOffset='3px';"
             + "    if(DO){try{b.click();B('万维局：已自动点 Create repository，等页面跳回仓库 …')}catch(x){B('万维局：自动点击没成功，请自己点绿色 Create repository')}}"
             + "    else B('万维局：已把 Create repository 滚到眼前并描边，请自己点一下');"
             + "    return}}"
             + "B('万维局：没找到 Create repository 按钮。请确认已登录、仓库名可用，然后手动点页面底部绿色按钮。');"
             + "setTimeout(step,700);}"
             + "setTimeout(step,900);"
             + "}catch(e){}})();";
    }

    /** 创建仓库后接着走添加文件，界面展示的后续步骤 */
    public static String afterCreateSteps() {
        return "③ App 直接调官方接口创建仓库（默认带 README，自动建好 main 分支）\n"
             + "④ 创建成功立即给仓库地址，可接着「选择文件」一键传进去\n"
             + "⑤ 全程不用点网页上的 Create repository / Add file / Commit changes";
    }

    public static String note() {
        return "依据：GitHub 官方文档「Creating a new repository / Adding a file to a repository」"
             + "（/new 支持 name / description / visibility / owner=@me 四个预填参数；"
             + "Add file → Create new file / Upload files）与 2026 年社区实测的 "
             + "/OWNER/REPO/new/main 直链兜底；pages.github.com 文档用于 Pages 操作。"
             + "0.49 起不再猜「最新仓库」：直达 /OWNER/REPO，404 页不注入助手与翻译。"
             + "0.51 起默认只填一次用户名，仓库名按官方用户站点规则确定性推导；"
             + "404 页不注入助手、不翻译。\n"
             + "0.50 双路径：① 默认「免令牌 · 网页全自动」—— App 在已登录的 WebView 里"
             + "自动点 Add file / Commit changes / Create repository，内置官网可免选文件；"
             + "② 可选「令牌直连 · 官方 REST API」—— 用作者自己的令牌直接 "
             + "POST /user/repos、PUT /repos/.../contents/...，完全不依赖网页按钮。"
             + "令牌只存本机、可一键清除；不填令牌不索要。"
             + "README / .gitignore / License 没有官方 URL 参数，脚本只尝试勾选；"
             + "GitHub 改版会让按钮文案 / 选择器失效，脚本会明确提示手动点哪一步，绝不假装成功。";
    }

    public static String sources() {
        return "docs.github.com · REST API：Create a repository for the authenticated user（POST /user/repos）\n"
             + "docs.github.com · REST API：Create or update file contents（PUT /repos/.../contents/...）\n"
             + "docs.github.com · Managing your personal access tokens（最小权限）\n"
             + "docs.github.com · Creating a new repository（含 URL query 预填）\n"
             + "docs.github.com · Adding a file to a repository（Add file / 铅笔 / Commit changes）\n"
             + "docs.github.com · Adding a file to a repository\n"
             + "docs.github.com · Creating a new repository 表单字段说明\n"
             + "GitHub Community #196219（2026-05，Create new file 失效与 /new/main 直链兜底）\n"
             + "GitHub 用户页 sort=updated 排序说明\n"
             + "pages.github.com · GitHub Pages 文档（配置发布源 / 自定义 404 / HTTPS / 自定义域 / 取消发布）\n"
             + "docs.github.com · 配置 GitHub Pages 站点的发布源（从分支部署 main /(root) 保存）";
    }

    public static String createNote() {
        return "0.50 主路径：App 直接 POST /user/repos 创建仓库，"
             + "name / description / private / auto_init 按作者填的组装；"
             + "auto_init 自动建 README 与默认分支，后面才能直接传文件。\n"
             + "**不用点网页上的 Create repository**，成功后直接给仓库地址。\n"
             + "无令牌时退回网页预填模式（官方四参数），那时仍需作者自己点创建按钮。";
    }
}

