# -*- coding: utf-8 -*-
p = '/data/workspace/app/java/com/wanweiju/browser/MainActivity.java'
t = open(p, encoding='utf-8').read()

# ---------- 1. onActivityResult 追加 API 直传分支 ----------
old = '''        if (req == REQ_WEB_FILE || req == REQ_GH_FILE) {'''
new = '''        if (req == REQ_API_FILE) {
            byte[] bs = readPicked(data.getData());
            if (bs == null) { Util.toast(this, "文件读取失败或超过 2 MiB"); return; }
            apiUpload(ghAssistOwner, ghAssistRepo, fileNameOf(data.getData()), bs);
            return;
        }
        if (req == REQ_WEB_FILE || req == REQ_GH_FILE) {'''
assert old in t, 'onActivityResult anchor'
t = t.replace(old, new, 1)

# ---------- 2. 替换 maybeInjectGhAssist 整段 + 插入新方法块 ----------
idx = t.index('    private void devRun(int which) {')
start = t.rfind('    /**', 0, idx)
assert start > 0, 'method start'

block = '''    /* ==================== 0.50：助手双路径 / Pages 操作 ==================== */

    private byte[] readAssetBytes(String name) {
        java.io.InputStream in = null;
        try {
            in = getAssets().open(name);
            java.io.ByteArrayOutputStream bo = new java.io.ByteArrayOutputStream();
            byte[] b = new byte[8192]; int n;
            while ((n = in.read(b)) > 0) bo.write(b, 0, n);
            return bo.toByteArray();
        } catch (Throwable e) { return new byte[0]; }
        finally { Util.close(in); }
    }

    private String token() { return Prefs.raw(this, "githubToken", "").trim(); }
    private boolean hasToken() { return GitHubApi.looksToken(token()); }

    /** API 回调统一切回主线程展示，网络全在 daemon 线程（GitHubApi 内部） */
    private GitHubApi.Cb apiCb() {
        return new GitHubApi.Cb() {
            public void ok(final String title, final String body) {
                ui(new Runnable() { public void run() { devInfo(title, body); }});
            }
            public void err(final String title, final String body) {
                ui(new Runnable() { public void run() { devInfo(title, body); }});
            }
        };
    }

    /** 令牌直连：选一次文件，App 直接 PUT 到仓库，完全不点网页按钮 */
    private void apiUpload(String owner, String repo, String path, byte[] bs) {
        if (!hasToken()) { Util.toast(this, "没填令牌：已用网页全自动模式，不用管令牌"); return; }
        GitHubApi.putFile(owner, repo, path, bs,
                "Add " + path + " via WanWeiJu Browser", token(), apiCb());
    }

    /** 令牌直连：创建仓库 → 可选自动发布内置官网 */
    private void apiCreateThenPublish(final String name, final String desc,
                                      final boolean priv, final boolean site) {
        final String tk = token();
        GitHubApi.createRepo(name, desc, priv, tk, new GitHubApi.Cb() {
            public void ok(String t1, String b1) {
                if (site) {
                    final String o = ghAssistOwner.length() > 0 ? ghAssistOwner : "";
                    byte[] bs = readAssetBytes("wwj_site_index.html");
                    GitHubApi.putFile(o.length() > 0 ? o : name, name, GitHubPages.INDEX, bs,
                            "Add index.html via WanWeiJu Browser", tk, apiCb());
                    GitHubApi.enablePages(o.length() > 0 ? o : name, name, tk, apiCb());
                }
                final String body = b1;
                ui(new Runnable() { public void run() { devInfo("仓库已创建", body); }});
            }
            public void err(final String t1, final String b1) {
                ui(new Runnable() { public void run() { devInfo(t1, b1); }});
            }
        });
    }

    /**
     * 0.50：一键发布内置官网 / 404 页面。
     * 有令牌 → 官方 REST API 直接提交，连网页都不打开；
     * 无令牌 → 网页全自动：自动进新建文件页、自动填内容、自动点提交、自动开 Pages。
     */
    private void startSiteFlow(final String u, final String r, final String file,
                               final String asset, final boolean thenPages) {
        byte[] bs = readAssetBytes(asset);
        String content = Util.decode(bs);
        if (content.length() == 0) { Util.toast(this, "内置页面读取失败"); return; }
        ghAssistOwner = u; ghAssistRepo = r;
        ghSiteFile = file; ghSiteContent = content;
        ghAutoCommit = true; ghCreatePending = false; ghAfterCreate = false;
        if (hasToken()) {
            GitHubApi.putFile(u, r, file, bs,
                    "Add " + file + " via WanWeiJu Browser", token(), apiCb());
            if (thenPages) GitHubApi.enablePages(u, r, token(), apiCb());
            showSiteResult(u, r, true);
            return;
        }
        ghFlow = thenPages ? FLOW_PUBLISH : FLOW_SITEFILE;
        ghStage = STAGE_GO_NEW;
        ghAssistMode = GitHubHelper.MODE_NEW_FILE;
        ghFillName = ""; ghFillContent = "";
        openUrl(GitHubHelper.repoUrl(u, r));
        Util.toast(this, "正在打开 " + u + "/" + r + "，随后自动发布 " + file);
    }

    private void showSiteResult(String u, String r, boolean api) {
        String url = GitHubPages.siteUrl(u, r);
        devInfo("官网发布流程已启动",
                (api ? "已用官方 REST API 直接提交文件" : "已启动网页全自动流程")
              + "\\n仓库：" + u + "/" + r
              + "\\n站点地址：" + url
              + "\\n\\n首次部署可能要等 1–10 分钟；项目站点入口必须是根目录 index.html。"
              + "\\n把 万维局浏览器.apk 放在同一仓库根目录，官网的「直接下载 APK」按钮就能用。");
    }

    /** 0.50：官网 / 404 一键发布表单，仓库地址明文可复制 */
    private void publishSiteDialog() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        int p = Util.dp(this, 18); box.setPadding(p, p, p, p);
        box.addView(Util.tv(this, "一键发布官网到 GitHub Pages", 18, Util.TEXT));
        TextView lead = Util.tv(this, "不用选文件、不用点 Add file、不用点 Commit changes；"
                + "填完两个必填项，剩下 App 全做完。", 12, Util.SUB);
        lead.setPadding(0, Util.dp(this, 6), 0, Util.dp(this, 14));
        box.addView(lead);

        final EditText user = Util.plainEdit(this, "GitHub 用户名 *（例如 123gly123）");
        user.setText(Prefs.raw(this, "githubUser", ""));
        box.addView(user, new LinearLayout.LayoutParams(-1, -2));
        final EditText repo = Util.plainEdit(this, "仓库名称 *（例如 wanwei）");
        repo.setText(Prefs.raw(this, "githubRepo", ""));
        box.addView(repo, new LinearLayout.LayoutParams(-1, -2));
        final TextView card = Util.addressCard(this,
                GitHubHelper.repoUrl(user.getText().toString(), repo.getText().toString()));
        box.addView(card);
        box.addView(Util.tv(this, "↑ 仓库地址是明文、可长按复制；只有访问令牌才用密码样式。", 11, Util.SUB));
        android.text.TextWatcher watch = new android.text.TextWatcher() {
            public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
            public void onTextChanged(CharSequence s, int a, int b, int c) {
                card.setText(GitHubHelper.repoUrl(user.getText().toString(), repo.getText().toString()));
            }
            public void afterTextChanged(android.text.Editable s) {}
        };
        user.addTextChangedListener(watch); repo.addTextChangedListener(watch);

        box.addView(Util.section(this, "会自动做这些事"));
        box.addView(stepCard(GitHubHelper.webSteps(GitHubHelper.MODE_NEW_FILE)
                + "\\n\\n" + GitHubPages.guide()));
        box.addView(Util.tv(this, GitHubHelper.note(), 11, Util.SUB));

        Button go = Util.btn(this, "🚀 发布内置官网 index.html（免选文件）");
        go.setTextSize(15);
        go.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
            String u = user.getText().toString().trim(), r = repo.getText().toString().trim();
            if (!GitHubHelper.validOwner(u)) { Util.toast(MainActivity.this, "请填 GitHub 用户名"); return; }
            if (!GitHubHelper.validRepoName(r)) { Util.toast(MainActivity.this, "请填仓库名称"); return; }
            Prefs.setRaw(MainActivity.this, "githubUser", u);
            Prefs.setRaw(MainActivity.this, "githubRepo", r);
            startSiteFlow(u, r, GitHubPages.INDEX, "wwj_site_index.html", true);
        }});
        box.addView(go, new LinearLayout.LayoutParams(-1, -2));
        Button f404 = Util.ghost(this, "顺手加一个自定义 404 页面（根目录 404.html）");
        f404.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
            String u = user.getText().toString().trim(), r = repo.getText().toString().trim();
            if (!GitHubHelper.validOwner(u) || !GitHubHelper.validRepoName(r)) {
                Util.toast(MainActivity.this, "先填对用户名和仓库名称"); return;
            }
            startSiteFlow(u, r, GitHubPages.NOT_FOUND, "wwj_site_404.html", false);
        }});
        box.addView(f404, new LinearLayout.LayoutParams(-1, -2));
        ScrollView sv = new ScrollView(this); sv.addView(box);
        new AlertDialog.Builder(this).setTitle("一键发布官网").setView(sv)
                .setNegativeButton("取消", null).show();
    }

    /** 0.50：Pages 操作面板，依据 pages.github.com 文档目录 */
    private void pagesDialog() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        int p = Util.dp(this, 18); box.setPadding(p, p, p, p);
        box.addView(Util.tv(this, "GitHub Pages 操作", 18, Util.TEXT));
        final EditText user = Util.plainEdit(this, "GitHub 用户名");
        user.setText(Prefs.raw(this, "githubUser", ""));
        box.addView(user, new LinearLayout.LayoutParams(-1, -2));
        final EditText repo = Util.plainEdit(this, "仓库名称");
        repo.setText(Prefs.raw(this, "githubRepo", ""));
        box.addView(repo, new LinearLayout.LayoutParams(-1, -2));
        final TextView card = Util.addressCard(this,
                GitHubHelper.repoUrl(user.getText().toString(), repo.getText().toString()));
        box.addView(card);

        final String[] pair = new String[] { user.getText().toString().trim(), repo.getText().toString().trim() };
        android.text.TextWatcher watch = new android.text.TextWatcher() {
            public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
            public void onTextChanged(CharSequence s, int a, int b, int c) {
                pair[0] = user.getText().toString().trim();
                pair[1] = repo.getText().toString().trim();
                card.setText(GitHubHelper.repoUrl(pair[0], pair[1]));
            }
            public void afterTextChanged(android.text.Editable s) {}
        };
        user.addTextChangedListener(watch); repo.addTextChangedListener(watch);

        box.addView(Util.section(this, "可自动做的操作"));
        box.addView(stepCard(GitHubPages.guide()));

        Button enable = Util.ghost(this, "① 配置发布源：main / (root) → Save");
        enable.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
            if (!ready(pair)) return;
            if (hasToken()) { GitHubApi.enablePages(pair[0], pair[1], token(), apiCb()); showSiteResult(pair[0], pair[1], true); return; }
            ghAssistOwner = pair[0]; ghAssistRepo = pair[1];
            ghPagesAction = "enable"; ghFlow = FLOW_SITEFILE; ghStage = STAGE_PAGES;
            openUrl(GitHubPages.settingsPagesUrl(pair[0], pair[1]));
        }});
        box.addView(enable, new LinearLayout.LayoutParams(-1, -2));

        final EditText domain = Util.plainEdit(this, "自定义域（例如 www.example.com）");
        box.addView(domain, new LinearLayout.LayoutParams(-1, -2));
        Button d = Util.ghost(this, "② 填自定义域并 Save（DNS 记录要你自己配）");
        d.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
            String dm = domain.getText().toString().trim();
            if (!ready(pair) || dm.length() == 0) { Util.toast(MainActivity.this, "先填仓库与域名"); return; }
            ghAssistOwner = pair[0]; ghAssistRepo = pair[1];
            ghPagesAction = "domain"; ghPagesDomain = dm; ghFlow = FLOW_SITEFILE; ghStage = STAGE_PAGES;
            openUrl(GitHubPages.settingsPagesUrl(pair[0], pair[1]));
            devInfo("自定义域 · DNS 还要自己配", GitHubPages.dnsNote());
        }});
        box.addView(d, new LinearLayout.LayoutParams(-1, -2));

        Button https = Util.ghost(this, "③ 勾选 Enforce HTTPS");
        https.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
            if (!ready(pair)) return;
            ghAssistOwner = pair[0]; ghAssistRepo = pair[1];
            ghPagesAction = "https"; ghFlow = FLOW_SITEFILE; ghStage = STAGE_PAGES;
            openUrl(GitHubPages.settingsPagesUrl(pair[0], pair[1]));
        }});
        box.addView(https, new LinearLayout.LayoutParams(-1, -2));

        Button unpub = Util.ghost(this, "④ 取消发布站点（会删除当前部署，需二次确认）");
        unpub.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
            if (!ready(pair)) return;
            new AlertDialog.Builder(MainActivity.this).setTitle("取消发布 Pages 站点")
                .setMessage("官方说明：取消发布会删除当前部署，站点会下线。确定继续？")
                .setPositiveButton("继续", new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface dlg, int w) {
                        ghAssistOwner = pair[0]; ghAssistRepo = pair[1];
                        ghPagesAction = "unpublish"; ghFlow = FLOW_SITEFILE; ghStage = STAGE_PAGES;
                        openUrl(GitHubPages.settingsPagesUrl(pair[0], pair[1]));
                    }}).setNegativeButton("取消", null).show();
        }});
        box.addView(unpub, new LinearLayout.LayoutParams(-1, -2));

        Button docs = Util.ghost(this, "📚 pages.github.com 文档依据 / DNS 说明");
        docs.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
            devInfo("GitHub Pages · 文档依据",
                    GitHubPages.sources() + "\\n\\n" + GitHubPages.dnsNote()
                  + "\\n\\n" + GitHubPages.note());
        }});
        box.addView(docs, new LinearLayout.LayoutParams(-1, -2));
        ScrollView sv = new ScrollView(this); sv.addView(box);
        new AlertDialog.Builder(this).setTitle("GitHub Pages 操作").setView(sv)
                .setNegativeButton("关闭", null).show();
    }

    private boolean ready(String[] pair) {
        if (!GitHubHelper.validOwner(pair[0]) || !GitHubHelper.validRepoName(pair[1])) {
            Util.toast(this, "请填对 GitHub 用户名与仓库名称"); return false;
        }
        return true;
    }

    /** 0.50：令牌直连设置。密码样式**只用于令牌**，仓库地址一律明文 */
    private void tokenDialog() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        int p = Util.dp(this, 18); box.setPadding(p, p, p, p);
        box.addView(Util.tv(this, "令牌直连（进阶 · 可选）", 18, Util.TEXT));
        TextView n = Util.tv(this, GitHubApi.note(), 11, Util.SUB);
        n.setPadding(0, Util.dp(this, 8), 0, Util.dp(this, 12));
        box.addView(n);
        final EditText ed = Util.tokenEdit(this, "GitHub 访问令牌（ghp_ / github_pat_）");
        ed.setText(token());
        box.addView(ed, new LinearLayout.LayoutParams(-1, -2));
        final CheckBox show = check("显示令牌", false);
        box.addView(show);
        show.setOnCheckedChangeListener(new android.widget.CompoundButton.OnCheckedChangeListener() {
            public void onCheckedChanged(android.widget.CompoundButton b, boolean v) {
                Util.showToken(ed, v);
            }
        });
        Button save = Util.btn(this, "保存（只存本机）");
        save.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
            Prefs.setRaw(MainActivity.this, "githubToken", ed.getText().toString().trim());
            Util.toast(MainActivity.this, hasToken() ? "已保存，助手将走 API 直连" : "已保存（格式不像令牌，仍走网页全自动）");
        }});
        box.addView(save, new LinearLayout.LayoutParams(-1, -2));
        Button clear = Util.ghost(this, "一键清除令牌（退回免令牌网页全自动）");
        clear.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
            Prefs.setRaw(MainActivity.this, "githubToken", "");
            ed.setText("");
            Util.toast(MainActivity.this, "令牌已清除");
        }});
        box.addView(clear, new LinearLayout.LayoutParams(-1, -2));
        Button pick = Util.ghost(this, "🔑 用令牌直传一个文件到仓库（选一次即可）");
        pick.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
            if (!hasToken()) { Util.toast(MainActivity.this, "先填并保存令牌"); return; }
            String u = Prefs.raw(MainActivity.this, "githubUser", "");
            String r = Prefs.raw(MainActivity.this, "githubRepo", "");
            if (!GitHubHelper.validOwner(u) || !GitHubHelper.validRepoName(r)) {
                Util.toast(MainActivity.this, "先在助手里填对用户名与仓库名称"); return;
            }
            ghAssistOwner = u; ghAssistRepo = r;
            pickFile(REQ_API_FILE);
        }});
        box.addView(pick, new LinearLayout.LayoutParams(-1, -2));
        box.addView(Util.tv(this, "最小权限：细粒度令牌给目标仓库 Contents(读写) + Pages(读写)；"
                + "创建仓库还需「创建仓库」权限。不需要删除仓库等权限。", 11, Util.SUB));
        ScrollView sv = new ScrollView(this); sv.addView(box);
        new AlertDialog.Builder(this).setTitle("令牌直连").setView(sv)
                .setNegativeButton("关闭", null).show();
    }

    private void injectPages(WebView view) {
        String a = ghPagesAction;
        if ("domain".equals(a)) injectJs(view, GitHubPages.domainJs(ghPagesDomain));
        else if ("https".equals(a)) injectJs(view, GitHubPages.httpsJs());
        else if ("unpublish".equals(a)) injectJs(view, GitHubPages.unpublishJs());
        else if ("siteok".equals(a)) injectJs(view, GitHubPages.siteOkJs(ghAssistOwner, ghAssistRepo));
        else injectJs(view, GitHubPages.enableJs());
        if (ghFlow == FLOW_PUBLISH && "enable".equals(a))
            injectJs(view, GitHubPages.siteOkJs(ghAssistOwner, ghAssistRepo));
        ghPagesAction = "";
        ghFlow = FLOW_NONE; ghStage = STAGE_DONE;
    }

    /**
     * 0.50：助手只在助手激活且当前是 GitHub 页时注入。
     * 顺序：官网仓库页 → 自动进添加文件页 → 自动填内容 → 自动点 Commit changes
     *       → 自动进 Settings/Pages 配置发布源。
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
            // 0.50：Pages 设置页，独立操作也要能注入（放在 flow 判空之前）
            if (url.contains("/settings/pages")) {
                injectPages(view);
                return;
            }
            if (ghCreatePending && url.startsWith("https://github.com/new")) {
                injectJs(view, GitHubHelper.createAssistJs(ghCreateReadme));
                injectJs(view, GitHubHelper.autoCreateRepoJs(ghWebAutoCreate));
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
            if (ghAssistMode < 0 && ghFlow == FLOW_NONE) return;
            if (url.contains("/upload/") || url.contains("/new/")) {
                injectJs(view, GitHubHelper.fileBridgeJs());
                if (ghSiteContent.length() > 0)
                    injectJs(view, GitHubHelper.fillNewFileJs(ghSiteFile, ghSiteContent));
                else if (ghFillName.length() > 0)
                    injectJs(view, GitHubHelper.fillNewFileJs(ghFillName, ghFillContent));
                // 0.50：用户明确要求「它也不会点击」—— 自动点提交
                if (ghAutoCommit)
                    injectJs(view, GitHubHelper.autoClickJs(ghAssistMode,
                            "Add " + (ghSiteFile.length() > 0 ? ghSiteFile : ghFillName)
                                    + " via WanWeiJu Browser"));
                // 内置官网 / 404 免选文件；普通上传仍弹一次选择器
                if (ghAssistMode == GitHubHelper.MODE_UPLOAD && ghSiteContent.length() == 0)
                    pickFile(ghAssistMode == GitHubHelper.MODE_UPLOAD ? REQ_WEB_FILE : REQ_GH_FILE);
                ghStage = (ghFlow == FLOW_PUBLISH) ? STAGE_GO_PAGES : STAGE_DONE;
                ghAssistMode = -1;
            } else if (repoPage) {
                if (ghStage == STAGE_GO_PAGES) {
                    ghStage = STAGE_PAGES; ghPagesAction = "enable";
                    view.loadUrl(GitHubPages.settingsPagesUrl(ghAssistOwner, ghAssistRepo));
                } else {
                    injectJs(view, GitHubHelper.goAddFileJs(ghAssistMode, "main"));
                }
            }
        } catch (Throwable e) { CrashLog.appendStatic(e); }
    }

'''
t = t[:start] + block + t[idx:]

open(p, 'w', encoding='utf-8').write(t)
print('patch50_flow 完成')
