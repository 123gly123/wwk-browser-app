# -*- coding: utf-8 -*-
p = '/data/workspace/app/java/com/wanweiju/browser/GitHubHelper.java'
t = open(p, encoding='utf-8').read()

def rep(o, n, tag):
    global t
    assert o in t, tag
    t = t.replace(o, n, 1)

# ① 自动点击兜底脚本（网页模式）：按文本找按钮，有限次数短重试，不常驻
anchor = '''    /** 给小白看的步骤，界面直接展示 */'''
add = '''    /**
     * 0.50：网页模式的「自动点击」兜底。
     * 用户反馈助手「不会点击」，这里按可见文本找 Add file → Upload files / Create new file，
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
             + "  }else if(UP==='1'?clickText(/^upload files$/i):clickText(/^create new file$/i)){return}"
             + "  setTimeout(step,700);"
             + "}"
             + "setTimeout(step,900);"
             + "}catch(e){}})();";
    }

'''
assert anchor in t, 'anchor'
t = t.replace(anchor, add + anchor, 1)

# ② steps 改成 API 主路径：用户只需选文件，其余全由 App 完成
old = t[t.index('    /** 给小白看的步骤，界面直接展示 */'):t.index('    /** 创建仓库后接着走添加文件，界面展示的后续步骤 */')]
new = '''    /** 给小白看的步骤，界面直接展示（0.50：API 主路径） */
    public static String steps(int mode) {
        return "① 一次性填好 GitHub 访问令牌（只存本机，可一键清除）\\n"
             + "② 填用户名 + 仓库名称 → 完整地址明文显示，不是密码\\n"
             + "③ 点「选择文件」，在手机里挑一个文件\\n"
             + "④ **App 直接调用官方接口把文件提交进仓库**："
             + "自动判断是新建还是覆盖、自动取 sha、自动写提交信息、自动提交\\n"
             + "⑤ 不用打开网页、不用点 Add file、不用点 Commit changes；"
             + "成功后给仓库链接，点一下就能看";
    }

'''
t = t.replace(old, new, 1)

# ③ afterCreateSteps 改成 API 版
old2 = t[t.index('    /** 创建仓库后接着走添加文件，界面展示的后续步骤 */'):t.index('    public static String note()')]
new2 = '''    /** 创建仓库后接着走添加文件，界面展示的后续步骤 */
    public static String afterCreateSteps() {
        return "③ App 直接调官方接口创建仓库（默认带 README，自动建好 main 分支）\\n"
             + "④ 创建成功立即给仓库地址，可接着「选择文件」一键传进去\\n"
             + "⑤ 全程不用点网页上的 Create repository / Add file / Commit changes";
    }

'''
t = t.replace(old2, new2, 1)

# ④ note / sources / createNote 改成 API 主路径
rep('''             + "0.49 起不再猜「最新仓库」：用户名与仓库名都必填，直达 /OWNER/REPO；"
             + "404 页不注入助手、不翻译，避免拼错地址后脚本在错误页上乱跑。";''',
'''             + "0.49 起不再猜「最新仓库」：用户名与仓库名都必填，直达 /OWNER/REPO；"
             + "404 页不注入助手、不翻译，避免拼错地址后脚本在错误页上乱跑。"
             + "0.50 起主路径改为官方 REST API：创建仓库与上传文件由 App 直接发请求完成，"
             + "不再依赖网页按钮点击；网页自动点击只作无令牌时的兜底。";''', 'note')

rep('''        return "docs.github.com · Creating a new repository（含 URL query 预填）\\n"
             + "docs.github.com · Managing files / Adding a file to a repository（Add file / 铅笔 / Commit changes）\\n"''',
'''        return "docs.github.com · REST API：Create a repository for the authenticated user（POST /user/repos）\\n"
             + "docs.github.com · REST API：Create or update file contents（PUT /repos/.../contents/...）\\n"
             + "docs.github.com · Managing your personal access tokens（最小权限）\\n"
             + "docs.github.com · Creating a new repository（含 URL query 预填）\\n"
             + "docs.github.com · Adding a file to a repository（Add file / 铅笔 / Commit changes）\\n"''', 'sources')

rep('''        return "官方 URL 参数已预填：仓库名 / 描述 / 公开或私有 / owner=@me。\\n"
             + "README 由脚本尝试勾选（无官方参数）。\\n"
             + "**最后一步 Create repository 由你自己点**，App 不会替你创建仓库。";''',
'''        return "0.50 主路径：App 直接 POST /user/repos 创建仓库，"
             + "name / description / private / auto_init 按你填的组装；"
             + "auto_init 自动建 README 与默认分支，后面才能直接传文件。\\n"
             + "**不用点网页上的 Create repository**，成功后直接给仓库地址。\\n"
             + "无令牌时退回网页预填模式（官方四参数），那时仍需你自己点创建按钮。";''', 'createNote')

open(p, 'w', encoding='utf-8').write(t)
print('GitHubHelper 0.50 完成')
