# -*- coding: utf-8 -*-
p = '/data/workspace/app/java/com/wanweiju/browser/MainActivity.java'
t = open(p, encoding='utf-8').read()

def rep(o, n, tag, cnt=1):
    global t
    assert o in t, '未命中: ' + tag
    t = t.replace(o, n, cnt)

# ---------- 1. 地址栏明文 ----------
rep('''        addr = Util.edit(this, "输入网址或关键词");''',
'''        // 0.50：地址栏永远是明文 URI，不是密码（仓库地址同理，见助手表单）
        addr = Util.plainEdit(this, "输入网址或关键词");''', 'addr')

# ---------- 2. 文档站自动翻译（保留原 hotSticky 条件串与 maybeProbeEnglish） ----------
rep('''                        } else if (hotAutoProbe && hotHint && !pure && !pageTranslated
                                && url != null && url.startsWith("http")) {''',
'''                        } else if (GitHub.mustTranslate(url) && !noInject && !notFound
                                && !pageTranslated && url != null && url.startsWith("http")) {
                            // 0.50：pages.github.com / docs.github.com 打开就整页翻，
                            // 不用先点「翻译网页」；404 页与纯净站仍不翻。
                            TranslateBridge.setConfig(hotDir, hotStrict);
                            injectJs(view, WebTranslate.js(Prefs.translateMode(MainActivity.this),
                                    true, false));
                            pageTranslated = true;
                        } else if (hotAutoProbe && hotHint && !pure && !pageTranslated
                                && url != null && url.startsWith("http")) {''', 'docs translate')

# ---------- 3. 字段 ----------
rep('''    private volatile String ghAssistOwner = "", ghAssistRepo = "";
    private Runnable statusHide = null;''',
'''    private volatile String ghAssistOwner = "", ghAssistRepo = "";
    private Runnable statusHide = null;
    /* 0.50：助手流程状态机 + Pages 操作 + 令牌直连 */
    private static final int REQ_API_FILE = 7732;
    private static final int FLOW_NONE = 0, FLOW_PUBLISH = 1, FLOW_SITEFILE = 2;
    private static final int STAGE_NONE = 0, STAGE_GO_NEW = 1, STAGE_FILL = 2,
            STAGE_GO_PAGES = 3, STAGE_PAGES = 4, STAGE_DONE = 5;
    private volatile int ghFlow = FLOW_NONE, ghStage = STAGE_NONE;
    private volatile String ghPagesAction = "", ghPagesDomain = "";
    private volatile String ghSiteFile = "", ghSiteContent = "";
    private volatile boolean ghAutoCommit = true, ghWebAutoCreate = true;''', 'fields')

# ---------- 4. githubRepoDialog 增量：明文 + 地址卡 + 自动提交 + 内置官网 ----------
rep('''        final EditText user = Util.edit(this, "GitHub 用户名 *（例如 123gly123）");''',
'''        final EditText user = Util.plainEdit(this, "GitHub 用户名 *（例如 123gly123）");''', 'user plain')
rep('''        final EditText repo = Util.edit(this, "仓库名称 *（例如 wanwei）");''',
'''        final EditText repo = Util.plainEdit(this, "仓库名称 *（例如 wanwei）");''', 'repo plain')
rep('''        TextView req = Util.tv(this, "* 两个都必填：不再猜「最新仓库」，拼错就直接 404。", 11, 0xFFD1242F);
        req.setPadding(0, Util.dp(this, 6), 0, Util.dp(this, 8));
        box.addView(req);''',
'''        TextView req = Util.tv(this, "* 两个都必填：不再猜「最新仓库」，拼错就直接 404。", 11, 0xFFD1242F);
        req.setPadding(0, Util.dp(this, 6), 0, Util.dp(this, 8));
        box.addView(req);
        // 0.50：完整仓库地址明文可选中复制，绝不是密码 / 不是圆点
        final TextView addrCard = Util.addressCard(this,
                GitHubHelper.repoUrl(user.getText().toString(), repo.getText().toString()));
        box.addView(addrCard);
        android.text.TextWatcher watch = new android.text.TextWatcher() {
            public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
            public void onTextChanged(CharSequence s, int a, int b, int c) {
                addrCard.setText(GitHubHelper.repoUrl(
                        user.getText().toString(), repo.getText().toString()));
            }
            public void afterTextChanged(android.text.Editable s) {}
        };
        user.addTextChangedListener(watch); repo.addTextChangedListener(watch);
        box.addView(Util.tv(this, "地址一栏是明文、可长按复制；只有访问令牌才用密码样式。", 11, Util.SUB));''', 'addr card')
rep('''        final CheckBox upload = check("上传本机文件（推荐：直接弹到选择文件界面）", true);
        box.addView(upload);''',
'''        final CheckBox upload = check("上传本机文件（推荐：直接弹到选择文件界面）", true);
        box.addView(upload);
        final CheckBox auto = check("自动点 Commit changes 提交（取消则最后一步自己点）", true);
        box.addView(auto);''', 'auto commit')
rep('''            ghAssistMode = upload.isChecked() ? GitHubHelper.MODE_UPLOAD : GitHubHelper.MODE_NEW_FILE;
            ghAfterCreate = false; ghCreatePending = false;
            ghFillName = ""; ghFillContent = "";''',
'''            ghAssistMode = upload.isChecked() ? GitHubHelper.MODE_UPLOAD : GitHubHelper.MODE_NEW_FILE;
            ghAfterCreate = false; ghCreatePending = false;
            ghAutoCommit = auto.isChecked();
            ghFlow = FLOW_NONE; ghStage = STAGE_NONE;
            ghSiteFile = ""; ghSiteContent = "";
            ghFillName = ""; ghFillContent = "";''', 'repo flow init')
rep('''        box.addView(go, new LinearLayout.LayoutParams(-1, -2));
        ScrollView sv = new ScrollView(this); sv.addView(box);
        new AlertDialog.Builder(this).setTitle("一键添加文件").setView(sv)''',
'''        box.addView(go, new LinearLayout.LayoutParams(-1, -2));
        Button builtin = Util.ghost(this, "🚀 不用选文件：直接发布内置官网到这个仓库");
        builtin.setTextSize(14);
        builtin.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
            String bu = user.getText().toString().trim(), br = repo.getText().toString().trim();
            if (!GitHubHelper.validOwner(bu) || !GitHubHelper.validRepoName(br)) {
                Util.toast(MainActivity.this, "先把用户名和仓库名称都填对"); return;
            }
            Prefs.setRaw(MainActivity.this, "githubUser", bu);
            Prefs.setRaw(MainActivity.this, "githubRepo", br);
            startSiteFlow(bu, br, GitHubPages.INDEX, "wwj_site_index.html", true);
        }});
        box.addView(builtin, new LinearLayout.LayoutParams(-1, -2));
        ScrollView sv = new ScrollView(this); sv.addView(box);
        new AlertDialog.Builder(this).setTitle("一键添加文件").setView(sv)''', 'builtin btn')

# ---------- 5. githubCreateDialog 增量：明文 + 自动点创建 + 令牌 API ----------
rep('''        final EditText name = Util.edit(this, "仓库名称 *（仅字母数字 . - _，≤100 字符）");''',
'''        final EditText name = Util.plainEdit(this, "仓库名称 *（仅字母数字 . - _，≤100 字符）");''', 'create name')
rep('''        final EditText desc = Util.edit(this, "描述（可选）");''',
'''        final EditText desc = Util.plainEdit(this, "描述（可选）");''', 'create desc')
rep('''        final EditText owner = Util.edit(this, "所有者（留空 = @me 当前登录账号）");''',
'''        final EditText owner = Util.plainEdit(this, "所有者（留空 = @me 当前登录账号）");''', 'create owner')
rep('''        final CheckBox thenAdd = check("创建成功后自动接「添加文件」（同样弹选择文件界面）", true);
        box.addView(thenAdd);''',
'''        final CheckBox thenAdd = check("创建成功后自动接「添加文件」（同样弹选择文件界面）", true);
        box.addView(thenAdd);
        final CheckBox autoCreate = check("自动点 Create repository 创建（取消则自己点）", true);
        box.addView(autoCreate);
        final CheckBox autoSite = check("创建成功后直接发布内置官网（免选文件，推荐）", true);
        box.addView(autoSite);''', 'create auto')
rep('''            ghCreatePending = true; ghCreateReadme = readme.isChecked();
            ghAfterCreate = thenAdd.isChecked();''',
'''            ghCreatePending = true; ghCreateReadme = readme.isChecked();
            ghWebAutoCreate = autoCreate.isChecked();
            ghAfterCreate = thenAdd.isChecked();
            ghAutoCommit = true;''', 'create flags')

# ---------- 6. githubHubDialog 增量：新按钮 ----------
rep('''        Button a = Util.ghost(this, "一键打开最新仓库 → 添加文件");''',
'''        Button site = Util.btn(this, "🚀 一键发布官网到 GitHub Pages（免选文件）");
        site.setTextSize(15);
        site.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { publishSiteDialog(); }});
        box.addView(site, new LinearLayout.LayoutParams(-1, -2));
        Button pg = Util.ghost(this, "⚙ GitHub Pages 操作（发布源 / 404 / 域名 / HTTPS / 取消发布）");
        pg.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { pagesDialog(); }});
        box.addView(pg, new LinearLayout.LayoutParams(-1, -2));
        Button tk = Util.ghost(this, "🔑 令牌直连（进阶 · 可选，不用点网页按钮）");
        tk.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { tokenDialog(); }});
        box.addView(tk, new LinearLayout.LayoutParams(-1, -2));
        Button a = Util.ghost(this, "一键打开仓库 → 添加文件（可自动提交）");''', 'hub buttons')
rep('''        Button s = Util.ghost(this, "依据的官方文档 / 资料");''',
'''        Button s2 = Util.ghost(this, "pages.github.com · Pages 文档依据");
        s2.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
            devInfo("GitHub Pages · 依据", GitHubPages.sources() + "\\n\\n" + GitHubPages.note());
        }});
        box.addView(s2, new LinearLayout.LayoutParams(-1, -2));
        Button s = Util.ghost(this, "依据的官方文档 / 资料");''', 'hub sources')

open(p, 'w', encoding='utf-8').write(t)
print('patch50_main 第一步完成')
