# -*- coding: utf-8 -*-
p = '/data/workspace/app/java/com/wanweiju/browser/MainActivity.java'
t = open(p, encoding='utf-8').read()

def rep(o, n, tag, cnt=1):
    global t
    assert o in t, '未命中: ' + tag
    t = t.replace(o, n, cnt)

# ---------- 1. 字段 ----------
rep('''    private volatile int ghAssistMode = -1;
    private volatile boolean ghCreatePending = false, ghCreateReadme = true;
    private volatile String ghFillName = "", ghFillContent = "";''',
'''    private volatile int ghAssistMode = -1;
    private volatile boolean ghCreatePending = false, ghCreateReadme = true;
    private volatile boolean ghAfterCreate = false;
    private volatile String ghFillName = "", ghFillContent = "";
    /* 0.49：用户名与仓库名都必填，不再猜「最新仓库」 */
    private volatile String ghAssistOwner = "", ghAssistRepo = "";
    private Runnable statusHide = null;''', 'fields')

# ---------- 2. 顶栏 UI ----------
rep('''        top.setPadding(p, Util.dp(this, 6), p, Util.dp(this, 6));
        top.setGravity(Gravity.CENTER_VERTICAL);
        addr = Util.edit(this, "输入关键词或网址");
        addr.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
        addr.setTextSize(14);
        top.addView(addr, new LinearLayout.LayoutParams(0, Util.dp(this, 36), 1));''',
'''        top.setPadding(Util.dp(this, 10), Util.dp(this, 8), Util.dp(this, 10), Util.dp(this, 8));
        top.setGravity(Gravity.CENTER_VERTICAL);
        addr = Util.edit(this, "输入网址或关键词");
        addr.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
        addr.setTextSize(13);
        top.addView(addr, new LinearLayout.LayoutParams(0, Util.dp(this, 40), 1));''', 'topbar addr')
rep('''        LinearLayout.LayoutParams gl = new LinearLayout.LayoutParams(Util.dp(this, 60), Util.dp(this, 36));''',
'''        LinearLayout.LayoutParams gl = new LinearLayout.LayoutParams(Util.dp(this, 64), Util.dp(this, 40));''', 'go size')
rep('''        LinearLayout.LayoutParams ml = new LinearLayout.LayoutParams(Util.dp(this, 36), Util.dp(this, 36));''',
'''        LinearLayout.LayoutParams ml = new LinearLayout.LayoutParams(Util.dp(this, 40), Util.dp(this, 40));''', 'menu size')
rep('''        root.addView(top, new LinearLayout.LayoutParams(-1, -2));

        // 0.12 本地输入联想''',
'''        root.addView(top, new LinearLayout.LayoutParams(-1, -2));
        // 0.49：顶栏与内容之间一条细分隔线，层次更清楚
        View hair = new View(this); hair.setBackgroundColor(Util.LINE);
        root.addView(hair, new LinearLayout.LayoutParams(-1, Math.max(1, Util.dp(this, 1))));

        // 0.12 本地输入联想''', 'hair line')
rep('''        status = Util.tv(this, "", 11, Util.SUB);
        status.setPadding(Util.dp(this, 10), 0, Util.dp(this, 10), 0);''',
'''        status = Util.tv(this, "", 10, Util.SUB);
        status.setPadding(Util.dp(this, 12), Util.dp(this, 2), Util.dp(this, 12), Util.dp(this, 2));''', 'status style')

# ---------- 3. 进度条 4 秒兜底隐藏（截图里「加载 89%」一直挂着） ----------
rep('''                    if (n < 100) { status.setVisibility(View.VISIBLE); status.setText("加载 " + n + "%"); }
                    else status.setVisibility(View.GONE);''',
'''                    if (n < 100) {
                        status.setVisibility(View.VISIBLE); status.setText("加载 " + n + "%");
                        // 0.49：子资源卡住时别让这行字一直挂屏幕上，4 秒后自动收起
                        if (statusHide != null) status.removeCallbacks(statusHide);
                        statusHide = new Runnable() { public void run() {
                            try { status.setVisibility(View.GONE); } catch (Throwable ignore) {}
                        }};
                        status.postDelayed(statusHide, 4000L);
                    } else {
                        if (statusHide != null) status.removeCallbacks(statusHide);
                        status.setVisibility(View.GONE);
                    }''', 'status fade')

# ---------- 4. 翻译跳过 GitHub 404 页 ----------
rep('''                        if (hotSticky && !noInject && url != null && url.startsWith("http")) {''',
'''                        // 0.49：404 页不翻译。截图里「查找代码，项目，和人们 GitHub:」
                        // 就是硬翻 404 页出来的半吊子句子，看着像 UI 坏了。
                        final boolean notFound = GitHubHelper.is404Title(
                                view.getTitle() == null ? "" : view.getTitle());
                        if (hotSticky && !noInject && url != null && url.startsWith("http") && !notFound) {''', 'skip 404 translate')

# ---------- 5. 设置页加机器客服分组 ----------
rep('''        box.addView(Util.section(this, "浏览 / 广告"));''',
'''        box.addView(Util.section(this, "帮助"));
        Button bot = Util.ghost(this, "🤖 机器客服（问任何问题都给操作指引）  ▸");
        bot.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { botDialog(); }});
        box.addView(bot);
        box.addView(Util.tv(this, BotGuide.note(), 11, Util.SUB));
        box.addView(Util.section(this, "浏览 / 广告"));''', 'settings bot')

# ---------- 6. 助手表单整体重写 ----------
start = t.index('    private void githubRepoDialog() {')
end = t.index('    /** 只在助手激活且当前是 GitHub 页时注入；无常驻脚本、不轮询 */')
new_forms = '''    /** 0.49：带背景的步骤卡，只做展示，不折叠 */
    private View stepCard(String s) {
        TextView v = Util.tv(this, s, 12, Util.TEXT);
        v.setBackgroundDrawable(Util.box(Util.CARD, Util.LINE, Util.dp(this, 12)));
        int p = Util.dp(this, 12);
        v.setPadding(p, p, p, p);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.bottomMargin = Util.dp(this, 8);
        v.setLayoutParams(lp);
        return v;
    }

    private void githubRepoDialog() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        int p = Util.dp(this, 18); box.setPadding(p, p, p, p);
        box.addView(Util.tv(this, "打开仓库 → 添加文件", 18, Util.TEXT));
        TextView lead = Util.tv(this, "按 GitHub 官方文档的步骤自动走，最后一步由你自己点。", 12, Util.SUB);
        lead.setPadding(0, Util.dp(this, 6), 0, Util.dp(this, 14));
        box.addView(lead);

        box.addView(Util.section(this, "① 必填：仓库在哪"));
        final EditText user = Util.edit(this, "GitHub 用户名 *（例如 123gly123）");
        user.setText(Prefs.raw(this, "githubUser", ""));
        box.addView(user, new LinearLayout.LayoutParams(-1, -2));
        final EditText repo = Util.edit(this, "仓库名称 *（例如 wanwei）");
        repo.setText(Prefs.raw(this, "githubRepo", ""));
        box.addView(repo, new LinearLayout.LayoutParams(-1, -2));
        TextView req = Util.tv(this, "* 两个都必填：不再猜「最新仓库」，拼错就直接 404。", 11, 0xFFD1242F);
        req.setPadding(0, Util.dp(this, 6), 0, Util.dp(this, 8));
        box.addView(req);

        box.addView(Util.section(this, "② 选一种添加方式"));
        final CheckBox upload = check("上传本机文件（推荐：直接弹到选择文件界面）", true);
        box.addView(upload);
        TextView modeHint = Util.tv(this, "不勾 = 新建文件：选本机文件后把内容填进编辑器。", 11, Util.SUB);
        box.addView(modeHint);

        box.addView(Util.section(this, "③ 会按这个顺序自动走"));
        box.addView(stepCard(GitHubHelper.steps(GitHubHelper.MODE_UPLOAD)));
        box.addView(Util.section(this, "④ 网上资料：仓库里怎么加 / 怎么改文件"));
        box.addView(stepCard(GitHubHelper.editGuide()));
        TextView nt = Util.tv(this, "需要已在 App 内登录 GitHub、且对该仓库有写权限；"
                + "App 不调 API、不存 token、不代提交。", 11, Util.SUB);
        nt.setPadding(0, Util.dp(this, 4), 0, Util.dp(this, 12));
        box.addView(nt);

        Button go = Util.btn(this, "开始 → 打开 GitHub 上的这个仓库");
        go.setTextSize(15);
        go.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
            String u = user.getText().toString().trim();
            String r = repo.getText().toString().trim();
            if (!GitHubHelper.validOwner(u)) {
                Util.toast(MainActivity.this, "请填 GitHub 用户名（仅字母数字 / 连字符，≤39 字符）");
                return;
            }
            if (!GitHubHelper.validRepoName(r)) {
                Util.toast(MainActivity.this, "请填仓库名称（仅字母数字 . - _，≤100 字符）");
                return;
            }
            Prefs.setRaw(MainActivity.this, "githubUser", u);
            Prefs.setRaw(MainActivity.this, "githubRepo", r);
            ghAssistOwner = u; ghAssistRepo = r;
            ghAssistMode = upload.isChecked() ? GitHubHelper.MODE_UPLOAD : GitHubHelper.MODE_NEW_FILE;
            ghAfterCreate = false; ghCreatePending = false;
            ghFillName = ""; ghFillContent = "";
            // 先弹到 GitHub 官网里的那个仓库；到仓库页后自动进添加文件页并弹选择文件界面
            openUrl(GitHubHelper.repoUrl(u, r));
            Util.toast(MainActivity.this, "正在打开 " + u + "/" + r + "，到仓库页后自动继续");
        }});
        box.addView(go, new LinearLayout.LayoutParams(-1, -2));
        ScrollView sv = new ScrollView(this); sv.addView(box);
        new AlertDialog.Builder(this).setTitle("一键添加文件").setView(sv)
                .setNegativeButton("取消", null).show();
    }

    private void githubCreateDialog() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        int p = Util.dp(this, 18); box.setPadding(p, p, p, p);
        box.addView(Util.tv(this, "创建 GitHub 仓库", 18, Util.TEXT));
        TextView lead = Util.tv(this, "资料自己填；官方参数预填表单；创建完自动接添加文件。", 12, Util.SUB);
        lead.setPadding(0, Util.dp(this, 6), 0, Util.dp(this, 14));
        box.addView(lead);

        box.addView(Util.section(this, "① 必填：仓库资料"));
        final EditText name = Util.edit(this, "仓库名称 *（仅字母数字 . - _，≤100 字符）");
        box.addView(name, new LinearLayout.LayoutParams(-1, -2));
        final EditText desc = Util.edit(this, "描述（可选）");
        box.addView(desc, new LinearLayout.LayoutParams(-1, -2));
        final EditText owner = Util.edit(this, "所有者（留空 = @me 当前登录账号）");
        box.addView(owner, new LinearLayout.LayoutParams(-1, -2));
        final CheckBox priv = check("私有仓库（不勾 = Public）", false);
        box.addView(priv);
        final CheckBox readme = check("尝试自动勾选 Add a README file（无官方 URL 参数）", true);
        box.addView(readme);
        final CheckBox thenAdd = check("创建成功后自动接「添加文件」（同样弹选择文件界面）", true);
        box.addView(thenAdd);

        box.addView(Util.section(this, "② 会按这个顺序走"));
        box.addView(stepCard(GitHubHelper.createNote()
                + "\\n\\n" + GitHubHelper.afterCreateSteps()));
        TextView nt = Util.tv(this, "App 不调 API、不存 token、不代提交；"
                + "GitHub 改版可能让 README 勾选失效。", 11, Util.SUB);
        nt.setPadding(0, Util.dp(this, 4), 0, Util.dp(this, 12));
        box.addView(nt);

        Button go = Util.btn(this, "打开创建页 → 自己点 Create repository");
        go.setTextSize(15);
        go.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
            String n = name.getText().toString().trim();
            if (!GitHubHelper.validRepoName(n)) {
                Util.toast(MainActivity.this, "仓库名称不合法：仅 ASCII 字母数字 . - _，且不超过 100 字符");
                return;
            }
            ghCreatePending = true; ghCreateReadme = readme.isChecked();
            ghAfterCreate = thenAdd.isChecked();
            ghAssistOwner = owner.getText().toString().trim();
            ghAssistRepo = n;
            openUrl(GitHubHelper.createRepoUrl(n, desc.getText().toString(),
                    priv.isChecked(), owner.getText().toString()));
            Util.toast(MainActivity.this, "已预填表单，滚动到绿色按钮后由你自己点创建");
        }});
        box.addView(go, new LinearLayout.LayoutParams(-1, -2));
        ScrollView sv = new ScrollView(this); sv.addView(box);
        new AlertDialog.Builder(this).setTitle("一键创建仓库").setView(sv)
                .setNegativeButton("取消", null).show();
    }

    /** 0.49：机器客服。任何问题都给同一份离线操作指引，不联网、不是 AI */
    private void botDialog() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        int p = Util.dp(this, 16); box.setPadding(p, p, p, p);
        box.addView(Util.tv(this, BotGuide.TITLE, 17, Util.TEXT));
        TextView note = Util.tv(this, BotGuide.note(), 11, Util.SUB);
        note.setPadding(0, Util.dp(this, 8), 0, Util.dp(this, 10));
        box.addView(note);

        final EditText ask = Util.edit(this, "随便问一句（例如：怎么翻译网页？）");
        box.addView(ask, new LinearLayout.LayoutParams(-1, -2));
        final TextView answer = Util.tv(this, BotGuide.welcome(), 13, Util.TEXT);
        answer.setBackgroundDrawable(Util.box(Util.CARD, Util.LINE, Util.dp(this, 12)));
        int ap = Util.dp(this, 12);
        answer.setPadding(ap, ap, ap, ap);
        answer.setTextIsSelectable(true);
        answer.setLineSpacing(1f, 1.25f);
        LinearLayout.LayoutParams alp = new LinearLayout.LayoutParams(-1, -2);
        alp.topMargin = Util.dp(this, 10); alp.bottomMargin = Util.dp(this, 10);
        box.addView(answer, alp);

        Button send = Util.btn(this, "问它（给同一份操作指引）");
        send.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
            answer.setText(BotGuide.answer());       // 不看输入内容，永远同一份
            ask.setText("");
            try { Util.toast(MainActivity.this, "已给出完整操作指引"); } catch (Throwable ignore) {}
        }});
        box.addView(send, new LinearLayout.LayoutParams(-1, -2));

        box.addView(Util.section(this, "快捷打开"));
        for (final String[] s : BotGuide.SHORTCUTS) {
            Button b = Util.ghost(this, s[0] + "  ▸");
            b.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
                botShortcut(s[1]);
            }});
            box.addView(b, new LinearLayout.LayoutParams(-1, -2));
        }
        ScrollView sv = new ScrollView(this); sv.addView(box);
        new AlertDialog.Builder(this).setTitle(BotGuide.TITLE).setView(sv)
                .setNegativeButton("关闭", null).show();
    }

    private void botShortcut(String id) {
        try {
            if ("menu".equals(id)) menuDialog();
            else if ("settings".equals(id)) settingsDialog();
            else if ("theme".equals(id)) themeDialog();
            else if ("github".equals(id)) githubHubDialog();
            else if ("translate".equals(id)) translatePageDialog();
            else if ("changelog".equals(id)) changelogDialog();
            else if ("network".equals(id)) networkDialog();
        } catch (Throwable e) { CrashLog.appendStatic(e); }
    }

'''
t = t[:start] + new_forms + t[end:]

# ---------- 7. maybeInjectGhAssist 重写 ----------
start2 = t.index('    /** 只在助手激活且当前是 GitHub 页时注入；无常驻脚本、不轮询 */')
end2 = t.index('    private void devRun(int which) {')
new_inject = '''    /**
     * 0.49：助手只在助手激活且当前是 GitHub 页时注入。
     * 顺序：官网仓库页 → 自动进添加文件页 → 直接弹选择文件界面 → 用户选完点确认。
     * 404 页只给提示卡，绝不继续导航、绝不弹选择器、绝不翻译。
     */
    private void maybeInjectGhAssist(WebView view, String url) {
        if (view == null || url == null || !GitHub.isGithub(url)) return;
        try {
            String title = "";
            try { title = view.getTitle(); } catch (Throwable ignore) {}
            String[] repo = GitHubHelper.parseRepoUrl(url);
            boolean repoPage = repo != null && !url.contains("/new/")
                    && !url.contains("/upload/")
                    && !url.startsWith("https://github.com/new");

            if (GitHubHelper.is404Title(title)) {
                injectJs(view, GitHubHelper.notFoundJs(ghAssistOwner, ghAssistRepo));
                return;
            }
            if (ghCreatePending && url.startsWith("https://github.com/new")) {
                injectJs(view, GitHubHelper.createAssistJs(ghCreateReadme));
                ghCreatePending = false;
                return;   // ghAfterCreate 保留，等创建成功后跳回仓库页
            }
            if (ghAfterCreate && repoPage) {
                ghAfterCreate = false;
                ghAssistOwner = repo[0]; ghAssistRepo = repo[1];
                ghAssistMode = GitHubHelper.MODE_UPLOAD;
                injectJs(view, GitHubHelper.goAddFileJs(ghAssistMode, "main"));
                return;
            }
            if (ghAssistMode < 0) return;
            if (url.contains("/upload/") || url.contains("/new/")) {
                injectJs(view, GitHubHelper.fileBridgeJs());
                // 直接弹到选择文件界面：用户只要选文件、点确认
                pickFile(ghAssistMode == GitHubHelper.MODE_UPLOAD ? REQ_WEB_FILE : REQ_GH_FILE);
                ghAssistMode = -1;
            } else if (repoPage) {
                injectJs(view, GitHubHelper.goAddFileJs(ghAssistMode, "main"));
            }
        } catch (Throwable e) { CrashLog.appendStatic(e); }
    }

'''
t = t[:start2] + new_inject + t[end2:]

# ---------- 8. onActivityResult 回灌后给可见提示 ----------
rep('''                if (wv != null) injectJs(wv,
                        "window.__wwjFileRecv&&window.__wwjFileRecv("
                      + GitHubHelper.jsq(name) + "," + GitHubHelper.jsq(b64) + ")");
                else Util.toast(this, "当前没有网页可接收文件");
                Util.toast(this, "已把「" + name + "」送进网页的文件输入框");''',
'''                if (wv != null) {
                    injectJs(wv, "window.__wwjFileRecv&&window.__wwjFileRecv("
                      + GitHubHelper.jsq(name) + "," + GitHubHelper.jsq(b64) + ")");
                    injectJs(wv, GitHubHelper.fileOkJs(name));
                } else Util.toast(this, "当前没有网页可接收文件");
                Util.toast(this, "已选好「" + name + "」，放好后请自己点 Commit changes");''', 'recv ok')
rep('''                    injectJs(wv, GitHubHelper.fillNewFileJs(ghFillName, ghFillContent));
                    injectJs(wv, GitHubHelper.fileBridgeJs());''',
'''                    injectJs(wv, GitHubHelper.fillNewFileJs(ghFillName, ghFillContent));
                    injectJs(wv, GitHubHelper.fileBridgeJs());
                    injectJs(wv, GitHubHelper.fileOkJs(ghFillName));''', 'gh fill ok')

open(p, 'w', encoding='utf-8').write(t)
print('patch49_main 完成')
