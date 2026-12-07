# -*- coding: utf-8 -*-
p = '/data/workspace/app/java/com/wanweiju/browser/MainActivity.java'
t = open(p, encoding='utf-8').read()

def rep(old, new, tag, cnt=1):
    global t
    assert old in t, '未命中: ' + tag
    t = t.replace(old, new, cnt)

# ---------- 1. onCreate 应用主题 ----------
rep('''        super.onCreate(b);
        Prefs.migrate(this);''',
'''        super.onCreate(b);
        Theme.apply(this);      // 0.48：深色/浅色/跟随系统，必须在任何 UI 构建之前
        Prefs.migrate(this);''', 'onCreate')

# ---------- 2. WebSettings 可选网页深色（反射 API29+） ----------
rep('''            try { s.setJavaScriptCanOpenWindowsAutomatically(false); } catch (Throwable e) {}''',
'''            try { s.setJavaScriptCanOpenWindowsAutomatically(false); } catch (Throwable e) {}
            // 0.48：网页深色是可选开关；设备不支持 setForceDark 就只改 App 界面
            try {
                if (Prefs.rawBool(MainActivity.this, "themeWebDark", false))
                    Theme.applyWeb(s, Theme.isDark());
            } catch (Throwable ignore) {}''', 'webDark')

# ---------- 3. 文件选择桥 ----------
rep('''                }), "WWJTranslate"); }
        catch (Throwable e) { CrashLog.appendStatic(e); }''',
'''                }), "WWJTranslate"); }
        // 0.48：网页 <input type=file> 的 App 原生接管（只在助手模式注入 JS）
        try { v.addJavascriptInterface(new FileBridge(new FileBridge.OnPick() {
                    public void pick() {
                        ui(new Runnable() { public void run() { pickFile(REQ_WEB_FILE); } });
                    }
                }), "WWJFile"); } catch (Throwable ignore) {}
        catch (Throwable e) { CrashLog.appendStatic(e); }''', 'fileBridge')

# ---------- 4. 字段 ----------
rep('''    private volatile boolean bareNav = false, hotInteractive = true;''',
'''    private volatile boolean bareNav = false, hotInteractive = true;
    /* 0.48：GitHub 小白助手的一次性状态；-1 = 未激活 */
    private static final int REQ_WEB_FILE = 7730, REQ_GH_FILE = 7731;
    private volatile int ghAssistMode = -1;
    private volatile boolean ghCreatePending = false, ghCreateReadme = true;
    private volatile String ghFillName = "", ghFillContent = "";''', 'fields')

# ---------- 5. onPageFinished 里注入助手脚本 ----------
rep('''                        status.setVisibility(View.GONE);
                    } catch (Throwable e) { CrashLog.appendStatic(e); }
                }});''',
'''                        status.setVisibility(View.GONE);
                        maybeInjectGhAssist(view, url);   // 0.48：GitHub 助手注入点
                    } catch (Throwable e) { CrashLog.appendStatic(e); }
                }});''', 'onPageFinished inject')

# ---------- 6. onActivityResult 分流 ----------
old_act = t[t.index('    @Override protected void onActivityResult'):t.index('    /* ============================ 菜单 / 关于 ============================ */')]
new_act = '''    @Override protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (res != RESULT_OK || data == null || data.getData() == null) return;
        if (req == REQ_WEB_FILE || req == REQ_GH_FILE) {
            byte[] bs = readPicked(data.getData());
            if (bs == null) { Util.toast(this, "文件读取失败或超过 2 MiB"); return; }
            String name = fileNameOf(data.getData());
            if (req == REQ_GH_FILE) {
                ghFillName = name;
                ghFillContent = Util.decode(bs);
                if (ghFillContent.length() > 60000) ghFillContent = ghFillContent.substring(0, 60000);
                // 若已经停在新建文件编辑器页，立刻回填；否则等自动跳转后再填
                String u = curUrl();
                WebView wv = curWebView();
                if (wv != null && u != null && (u.contains("/new/") || u.contains("/upload/"))) {
                    injectJs(wv, GitHubHelper.fillNewFileJs(ghFillName, ghFillContent));
                    injectJs(wv, GitHubHelper.fileBridgeJs());
                }
                Util.toast(this, "已读取「" + name + "」，跳转编辑器后自动填入");
            } else {
                String b64 = android.util.Base64.encodeToString(bs, android.util.Base64.NO_WRAP);
                WebView wv = curWebView();
                if (wv != null) injectJs(wv,
                        "window.__wwjFileRecv&&window.__wwjFileRecv("
                      + GitHubHelper.jsq(name) + "," + GitHubHelper.jsq(b64) + ")");
                else Util.toast(this, "当前没有网页可接收文件");
                Util.toast(this, "已把「" + name + "」送进网页的文件输入框");
            }
            return;
        }
        if (req != 7729) return;
        java.io.InputStream in = null;
        try {
            in = getContentResolver().openInputStream(data.getData());
            java.io.ByteArrayOutputStream bo = new java.io.ByteArrayOutputStream();
            byte[] buf = new byte[8192]; int n;
            while ((n = in.read(buf)) > 0) bo.write(buf, 0, n);
            String txt = Util.decode(bo.toByteArray());
            int k = Lexicon.importTxt(txt);
            if (k > 0) {
                String all = Prefs.userDict(this);
                Prefs.setUserDict(this, (all.length() > 0 ? all + "\\n" : "") + txt);
                Util.toast(this, "已从文件导入 " + k + " 条词条");
            } else Util.toast(this, "文件里没解析到 en=zh 词条");
        } catch (Throwable e) {
            Util.toast(this, "词库读取失败");
        } finally { try { if (in != null) in.close(); } catch (Throwable ignore) {} }
    }

'''
t = t.replace(old_act, new_act, 1)

# ---------- 7. 菜单加两项 + case ----------
rep('''                "当前网页规则（禁 APK 下载 / 禁弹跳转）",
                "⚙ 开发者选项（调试 / 危险）" };''',
'''                "当前网页规则（禁 APK 下载 / 禁弹跳转）",
                "外观（浅色 / 深色 / 跟随系统）", "GitHub 小白助手（一键建仓 / 加文件）",
                "⚙ 开发者选项（调试 / 危险）" };''', 'menu items')
rep('''                    case 37:
                        if (DevMode.enabled(MainActivity.this)) devToolsDialog();
                        else Util.toast(MainActivity.this, "开发者模式未开启：关于里连点版本号 8 次");
                        break;''',
'''                    case 37:
                        if (DevMode.enabled(MainActivity.this)) devToolsDialog();
                        else Util.toast(MainActivity.this, "开发者模式未开启：关于里连点版本号 8 次");
                        break;
                    case 38: themeDialog(); break;
                    case 39: githubHubDialog(); break;''', 'menu cases')

# ---------- 8. 设置页外观入口 + 分组标题 ----------
rep('''    private void settingsDialog() {
        LinearLayout box = padBox();
        box.addView(Util.tv(this, "设置", 18, Util.TEXT));''',
'''    private void settingsDialog() {
        LinearLayout box = padBox();
        box.addView(Util.tv(this, "设置", 18, Util.TEXT));
        // 0.48：只做视觉分组，不折叠（0.40 的手风琴已按用户要求撤掉）
        box.addView(Util.section(this, "外观"));
        Button th = Util.ghost(this, "外观：" + Theme.label(this) + "  ▸");
        th.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { themeDialog(); } });
        box.addView(th);
        box.addView(Util.tv(this, Theme.note(), 11, Util.SUB));
        box.addView(Util.section(this, "浏览 / 广告"));''', 'settings theme')

# ---------- 9. UI 优化：结果行配色与卡片 ----------
rep('''        c.setBackgroundDrawable(Util.box(Util.CARD, Util.LINE, Util.dp(this, 10)));
        int p = Util.dp(this, 10);
        c.setPadding(p, p, p, p);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.bottomMargin = Util.dp(this, 7);''',
'''        c.setBackgroundDrawable(Util.box(Util.CARD, Util.LINE, Util.dp(this, 12)));
        int p = Util.dp(this, 12);
        c.setPadding(p, p, p, p);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.bottomMargin = Util.dp(this, 9);''', 'resultRow card')
rep('''            TextView s = Util.tv(this, x.snippet, 12, 0xFF5B616B);''',
'''            TextView s = Util.tv(this, x.snippet, 12, Util.SUB);''', 'resultRow sub')

# ---------- 10. DevMode 三项 + 分发 ----------
rep('''                case 19:
                    DevMode.setEnabled(this, false); DevMode.reset();
                    Util.toast(this, DevMode.toastOff()); break;''',
'''                case 19: githubRepoDialog(); break;
                case 20: githubCreateDialog(); break;
                case 21: {
                    int m = Theme.mode(this);
                    Theme.setMode(this, m == Theme.FOLLOW ? Theme.LIGHT : m == Theme.LIGHT ? Theme.DARK : Theme.FOLLOW);
                    Util.toast(this, "外观 → " + Theme.label(this) + "（界面重建）");
                    recreate(); break;
                }
                case 22:
                    DevMode.setEnabled(this, false); DevMode.reset();
                    Util.toast(this, DevMode.toastOff()); break;''', 'devRun cases')

# ---------- 11. 新增方法块 ----------
anchor = '''    private void devRun(int which) {'''
block = '''    /* ==================== 0.48 外观 / GitHub 小白助手 ==================== */

    private WebView curWebView() {
        try { return curTab < tabs.size() && tabs.get(curTab).bv != null
                ? tabs.get(curTab).bv.webView() : null; }
        catch (Throwable e) { return null; }
    }

    private void pickFile(int req) {
        try {
            Intent i = new Intent(Intent.ACTION_GET_CONTENT);
            i.setType("*/*"); i.addCategory(Intent.CATEGORY_OPENABLE);
            startActivityForResult(Intent.createChooser(i, "选择要添加的文件"), req);
        } catch (Throwable e) { Util.toast(this, "这台设备没有可用的文件选择器"); }
    }

    private byte[] readPicked(android.net.Uri u) {
        java.io.InputStream in = null;
        try {
            in = getContentResolver().openInputStream(u);
            java.io.ByteArrayOutputStream bo = new java.io.ByteArrayOutputStream();
            byte[] b = new byte[8192]; int n;
            while ((n = in.read(b)) > 0) {
                bo.write(b, 0, n);
                if (bo.size() > 2 * 1024 * 1024) return null;   // 网页文件接口上限，别把内存打爆
            }
            return bo.toByteArray();
        } catch (Throwable e) { return null; }
        finally { try { if (in != null) in.close(); } catch (Throwable ignore) {} }
    }

    private String fileNameOf(android.net.Uri u) {
        try {
            String s = u.getLastPathSegment();
            if (s == null) return "file.txt";
            if (s.contains("/")) s = s.substring(s.lastIndexOf('/') + 1);
            s = java.net.URLDecoder.decode(s, "UTF-8");
            return s.length() > 0 ? s : "file.txt";
        } catch (Throwable e) { return "file.txt"; }
    }

    /** 外观三态 + 网页深色可选开关。用自定义 View，不用 setItems+setMessage（0.42 渲染 bug） */
    private void themeDialog() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        int p = Util.dp(this, 16); box.setPadding(p, p, p, p);
        box.addView(Util.tv(this, "当前：" + Theme.label(this), 14, Util.TEXT));
        TextView note = Util.tv(this, Theme.note(), 11, Util.SUB);
        note.setPadding(0, Util.dp(this, 8), 0, Util.dp(this, 10));
        box.addView(note);
        String[] ch = Theme.choices();
        for (int i = 0; i < ch.length; i++) {
            final int m = i;
            Button b = Util.ghost(this, ch[i]);
            b.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
                Theme.setMode(MainActivity.this, m);
                try { Util.toast(MainActivity.this, "已切到「" + ch[m] + "」，界面重建中"); }
                catch (Throwable ignore) {}
                recreate();
            }});
            box.addView(b, new LinearLayout.LayoutParams(-1, -2));
        }
        final CheckBox web = check("网页也跟随深色（API 29+ 反射，不支持则只改 App 界面）",
                Prefs.rawBool(this, "themeWebDark", false));
        box.addView(web);
        Button ok = Util.btn(this, "保存并关闭");
        ok.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
            Prefs.setRawBool(MainActivity.this, "themeWebDark", web.isChecked());
            WebView wv = curWebView();
            if (wv != null) {
                boolean okWeb = Theme.applyWeb(wv.getSettings(), web.isChecked() && Theme.isDark());
                Util.toast(MainActivity.this, okWeb ? "网页深色设置已应用" : "当前系统 WebView 不支持网页深色，仅 App 界面生效");
            }
        }});
        box.addView(ok, new LinearLayout.LayoutParams(-1, -2));
        ScrollView sv = new ScrollView(this); sv.addView(box);
        new AlertDialog.Builder(this).setTitle("外观").setView(sv)
                .setNegativeButton("关闭", null).show();
    }

    /** 开发者模式 / 菜单共用的 GitHub 助手入口 */
    private void githubHubDialog() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        int p = Util.dp(this, 16); box.setPadding(p, p, p, p);
        box.addView(Util.tv(this, "GitHub 小白助手", 16, Util.TEXT));
        TextView n = Util.tv(this, GitHubHelper.note(), 11, Util.SUB);
        n.setPadding(0, Util.dp(this, 8), 0, Util.dp(this, 12));
        box.addView(n);
        Button a = Util.ghost(this, "一键打开最新仓库 → 添加文件");
        a.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { githubRepoDialog(); }});
        box.addView(a, new LinearLayout.LayoutParams(-1, -2));
        Button b = Util.ghost(this, "一键创建仓库（资料自己填）");
        b.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { githubCreateDialog(); }});
        box.addView(b, new LinearLayout.LayoutParams(-1, -2));
        Button s = Util.ghost(this, "依据的官方文档 / 资料");
        s.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
            devInfo("GitHub 助手 · 依据", GitHubHelper.sources() + "\\n\\n" + GitHubHelper.note());
        }});
        box.addView(s, new LinearLayout.LayoutParams(-1, -2));
        ScrollView sv = new ScrollView(this); sv.addView(box);
        new AlertDialog.Builder(this).setTitle("GitHub 小白助手").setView(sv)
                .setNegativeButton("关闭", null).show();
    }

    private void githubRepoDialog() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        int p = Util.dp(this, 16); box.setPadding(p, p, p, p);
        box.addView(Util.tv(this, "打开最新仓库并添加文件", 16, Util.TEXT));
        final EditText user = Util.edit(this, "GitHub 用户名（例如 123gly123）");
        user.setText(Prefs.raw(this, "githubUser", ""));
        box.addView(user, new LinearLayout.LayoutParams(-1, -2));
        final CheckBox upload = check("走「上传文件」页而不是「新建文件」页", false);
        box.addView(upload);
        final CheckBox fromFile = check("从本机选一个文件，自动把内容填进编辑器", false);
        box.addView(fromFile);
        TextView st = Util.tv(this, GitHubHelper.steps(GitHubHelper.MODE_NEW_FILE), 11, Util.SUB);
        st.setPadding(0, Util.dp(this, 10), 0, Util.dp(this, 6));
        box.addView(st);
        TextView nt = Util.tv(this, "需要已在 App 内登录 GitHub、且对该仓库有写权限；"
                + "App 不代你提交，最后一步 Commit changes 由你自己点。", 11, Util.SUB);
        box.addView(nt);
        Button go = Util.btn(this, "开始（自动导航）");
        go.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
            String u = user.getText().toString().trim();
            Prefs.setRaw(MainActivity.this, "githubUser", u);
            ghAssistMode = upload.isChecked() ? GitHubHelper.MODE_UPLOAD : GitHubHelper.MODE_NEW_FILE;
            ghFillName = ""; ghFillContent = "";
            if (fromFile.isChecked()) pickFile(REQ_GH_FILE);
            openUrl(GitHubHelper.repoListUrl(u));
            Util.toast(MainActivity.this, "正在打开 " + (u.length() > 0 ? u : "GitHub")
                    + " 的仓库列表（按最近更新排序）");
        }});
        box.addView(go, new LinearLayout.LayoutParams(-1, -2));
        ScrollView sv = new ScrollView(this); sv.addView(box);
        new AlertDialog.Builder(this).setTitle("一键添加文件").setView(sv)
                .setNegativeButton("取消", null).show();
    }

    private void githubCreateDialog() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        int p = Util.dp(this, 16); box.setPadding(p, p, p, p);
        box.addView(Util.tv(this, "一键创建 GitHub 仓库", 16, Util.TEXT));
        final EditText name = Util.edit(this, "仓库名（必填，仅字母数字 . - _，≤100 字符）");
        box.addView(name, new LinearLayout.LayoutParams(-1, -2));
        final EditText desc = Util.edit(this, "描述（可选）");
        box.addView(desc, new LinearLayout.LayoutParams(-1, -2));
        final EditText owner = Util.edit(this, "所有者（留空 = @me 当前登录账号）");
        box.addView(owner, new LinearLayout.LayoutParams(-1, -2));
        final CheckBox priv = check("私有仓库（不勾 = Public）", false);
        box.addView(priv);
        final CheckBox readme = check("尝试自动勾选 Add a README file（无官方 URL 参数）", true);
        box.addView(readme);
        TextView nt = Util.tv(this, GitHubHelper.createNote(), 11, Util.SUB);
        nt.setPadding(0, Util.dp(this, 10), 0, Util.dp(this, 6));
        box.addView(nt);
        Button go = Util.btn(this, "打开创建页（自己点 Create repository）");
        go.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
            String n = name.getText().toString().trim();
            if (!GitHubHelper.validRepoName(n)) {
                Util.toast(MainActivity.this, "仓库名不合法：仅 ASCII 字母数字 . - _，且不超过 100 字符");
                return;
            }
            ghCreatePending = true; ghCreateReadme = readme.isChecked();
            openUrl(GitHubHelper.createRepoUrl(n, desc.getText().toString(),
                    priv.isChecked(), owner.getText().toString()));
            Util.toast(MainActivity.this, "已预填表单，滚动到绿色按钮后由你自己点创建");
        }});
        box.addView(go, new LinearLayout.LayoutParams(-1, -2));
        ScrollView sv = new ScrollView(this); sv.addView(box);
        new AlertDialog.Builder(this).setTitle("一键创建仓库").setView(sv)
                .setNegativeButton("取消", null).show();
    }

    /** 只在助手激活且当前是 GitHub 页时注入；无常驻脚本、不轮询 */
    private void maybeInjectGhAssist(WebView view, String url) {
        if (view == null || url == null || !GitHub.isGithub(url)) return;
        try {
            if (ghCreatePending && url.startsWith("https://github.com/new")) {
                injectJs(view, GitHubHelper.createAssistJs(ghCreateReadme));
                ghCreatePending = false;
                return;
            }
            if (ghAssistMode < 0) return;
            if (url.contains("/new/") || url.contains("/upload/")) {
                injectJs(view, GitHubHelper.fileBridgeJs());
                if (ghFillName.length() > 0)
                    injectJs(view, GitHubHelper.fillNewFileJs(ghFillName, ghFillContent));
                ghAssistMode = -1;
            } else {
                injectJs(view, GitHubHelper.pickLatestJs(ghAssistMode, "main"));
            }
        } catch (Throwable e) { CrashLog.appendStatic(e); }
    }

'''
assert anchor in t, 'devRun anchor'
t = t.replace(anchor, block + anchor, 1)

open(p, 'w', encoding='utf-8').write(t)
print('patch48_main 完成')
