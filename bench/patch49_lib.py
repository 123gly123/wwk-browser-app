# -*- coding: utf-8 -*-
p = '/data/workspace/app/java/com/wanweiju/browser/GitHubHelper.java'
t = open(p, encoding='utf-8').read()

def rep(o, n, tag):
    global t
    assert o in t, tag
    t = t.replace(o, n, 1)

# ① 新增：直达仓库 / 上传页 / 404 判定 / 修改指引，插在 repoListUrl 前
anchor = '''    /** 用户仓库页按最近更新排序 —— 列表第一项就是「最新的仓库」 */'''
add = '''    /**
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

    /** 404 页判定：标题里带 404 / Page not found 就不再注入助手、也不翻这一页 */
    public static boolean is404Title(String title) {
        if (title == null) return false;
        String s = title.toLowerCase(Locale.US);
        return s.contains("404") || s.contains("page not found")
            || s.contains("this is not the web page");
    }

    /** 依据官方文档：怎么在仓库里添加 / 修改文件（写进助手界面给小白看） */
    public static String editGuide() {
        return "docs.github.com · Adding a file to a repository / Managing files：\\n"
             + "· 添加：仓库文件列表上方 Add file → Create new file（写内容）或 Upload files（选本机文件）\\n"
             + "· 修改：打开已有文件 → 右上角铅笔 → 改完写 commit message → Commit changes\\n"
             + "· 网页端单文件 ≤25 MiB；无写权限 / 受保护分支会失败\\n"
             + "· 2026 年社区反馈 Add file 偶发点了只刷新，可用 /OWNER/REPO/new/main 直链兜底";
    }

'''
assert anchor in t, 'anchor'
t = t.replace(anchor, add + anchor, 1)

# ② steps 改成用户要的顺序：填名字 → 打开仓库 → 自动进添加文件 → 弹选择器 → 自己确认
old_steps = t[t.index('    /** 给小白看的步骤，界面直接展示 */'):t.index('    public static String note()')]
new_steps = '''    /** 给小白看的步骤，界面直接展示 */
    public static String steps(int mode) {
        return mode == MODE_UPLOAD
          ? "① 填 GitHub 用户名 + 仓库名（两个都必填）\\n"
            + "② 自动打开 GitHub 官网里的那个仓库\\n"
            + "③ 自动进「上传文件」页，并直接弹到选择文件界面\\n"
            + "④ 你选文件、点确认，文件就进网页的输入框\\n"
            + "⑤ 最后一步 Commit changes 由你自己点"
          : "① 填 GitHub 用户名 + 仓库名（两个都必填）\\n"
            + "② 自动打开 GitHub 官网里的那个仓库\\n"
            + "③ 自动进「新建文件」页，并直接弹到选择文件界面\\n"
            + "④ 你选文件、点确认，文件名与内容自动填好\\n"
            + "⑤ 最后一步 Commit changes 由你自己点";
    }

    /** 创建仓库后接着走添加文件，界面展示的后续步骤 */
    public static String afterCreateSteps() {
        return "④ 你自己在创建页点 Create repository（App 不代提交）\\n"
             + "⑤ 创建成功后自动跳回这个仓库，并直接弹到选择文件界面\\n"
             + "⑥ 你选文件、点确认 → 最后自己点 Commit changes";
    }

'''
t = t.replace(old_steps, new_steps, 1)

# ③ note 补一句 0.49 的修正原因
rep('''             + "全部动作发生在已登录的 WebView 页面内，不调 API、不存 token、不代提交；"
             + "README / .gitignore / License 没有官方 URL 参数，脚本只尝试勾选，GitHub 改版可能失效。";''',
'''             + "全部动作发生在已登录的 WebView 页面内，不调 API、不存 token、不代提交；"
             + "README / .gitignore / License 没有官方 URL 参数，脚本只尝试勾选，GitHub 改版可能失效。"
             + "0.49 起不再猜「最新仓库」：用户名与仓库名都必填，直达 /OWNER/REPO；"
             + "404 页不注入助手、不翻译，避免拼错地址后脚本在错误页上乱跑。";''', 'note')

rep('''        return "docs.github.com · Creating a new repository（含 URL query 预填）\\n"''',
'''        return "docs.github.com · Creating a new repository（含 URL query 预填）\\n"
             + "docs.github.com · Managing files / Adding a file to a repository（Add file / 铅笔 / Commit changes）\\n"''', 'sources')

open(p, 'w', encoding='utf-8').write(t)
print('GitHubHelper 0.49 完成')
