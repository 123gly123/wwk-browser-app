# -*- coding: utf-8 -*-
p = '/data/workspace/app/java/com/wanweiju/browser/GitHubHelper.java'
t = open(p, encoding='utf-8').read()

# ① 修 UP 数字/字符串比较 bug：0.49 起 var UP=1（数字），却用 UP==='1'（字符串），
#    永远为 false → 上传模式被错当成新建模式，这正是「上传不了」的一条隐性根因。
n = t.count("UP==='1'")
t = t.replace("UP==='1'", "UP===1")
print('修 UP===1 共', n, '处')

# ② note() 里的旧边界与 0.50 API 主路径自相矛盾，改成双路径一致表述
start = t.index('    public static String note() {')
end = t.index('    public static String sources() {')
t = t[:start] + '''    public static String note() {
        return "依据：GitHub 官方文档「Creating a new repository / Adding a file to a repository」"
             + "（/new 支持 name / description / visibility / owner=@me 四个预填参数；"
             + "Add file → Create new file / Upload files）与 2026 年社区实测的 "
             + "/OWNER/REPO/new/main 直链兜底；pages.github.com 文档用于 Pages 操作。"
             + "0.49 起不再猜「最新仓库」：用户名与仓库名都必填，直达 /OWNER/REPO；"
             + "404 页不注入助手、不翻译。\\n"
             + "0.50 双路径：① 默认「免令牌 · 网页全自动」—— App 在已登录的 WebView 里"
             + "自动点 Add file / Commit changes / Create repository，内置官网可免选文件；"
             + "② 可选「令牌直连 · 官方 REST API」—— 用你自己的令牌直接 "
             + "POST /user/repos、PUT /repos/.../contents/...，完全不依赖网页按钮。"
             + "令牌只存本机、可一键清除；不填令牌不索要。"
             + "README / .gitignore / License 没有官方 URL 参数，脚本只尝试勾选；"
             + "GitHub 改版会让按钮文案 / 选择器失效，脚本会明确提示手动点哪一步，绝不假装成功。";
    }

''' + t[end:]

# ③ sources() 追加 Pages 文档来源
t = t.replace('''             + "GitHub 用户页 sort=updated 排序说明";''',
'''             + "GitHub 用户页 sort=updated 排序说明\\n"
             + "pages.github.com · GitHub Pages 文档（配置发布源 / 自定义 404 / HTTPS / 自定义域 / 取消发布）\\n"
             + "docs.github.com · 配置 GitHub Pages 站点的发布源（从分支部署 main /(root) 保存）";''', 1)

# ④ steps 注释标明是「令牌直连」模式；新增网页模式与自动点创建脚本
t = t.replace('''    /** 给小白看的步骤，界面直接展示（0.50：API 主路径） */''',
'''    /** 令牌直连模式的步骤（0.50：官方 REST API，不用点任何网页按钮） */''', 1)

anchor = '''    /** 创建仓库后接着走添加文件，界面展示的后续步骤 */'''
add = '''    /** 免令牌 · 网页全自动模式的步骤（默认，小白友好） */
    public static String webSteps(int mode) {
        return "① 只填用户名 + 仓库名称（两个都必填，地址明文可复制，不是密码）\\n"
             + "② App 自动打开 GitHub 上的这个仓库 → 自动进添加文件页\\n"
             + "③ 自动点 Add file / Upload files 或 Create new file（按文本找按钮）\\n"
             + "④ 选一次文件（或直接用内置官网，连文件都不用选）→ 自动填内容 → 自动点 Commit changes\\n"
             + "⑤ 全程给可见提示；页面结构变了就明确告诉你手动点哪一步，不假装成功";
    }

    /** 免令牌创建仓库说明：填完资料后由 App 自动点创建按钮 */
    public static String webCreateNote() {
        return "免令牌模式：官方四参数预填 /new（仓库名 / 描述 / 公开或私有 / owner=@me），"
             + "README 由脚本尝试勾选（无官方参数）。\\n"
             + "**Create repository 由 App 自动点**，不用你找按钮；"
             + "可勾选「最后一步我自己点」关掉自动点击。\\n"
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

'''
assert anchor in t, 'anchor'
t = t.replace(anchor, add + anchor, 1)

open(p, 'w', encoding='utf-8').write(t)
print('GitHubHelper 0.50 双路径完成')
