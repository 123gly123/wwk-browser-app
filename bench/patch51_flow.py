# -*- coding: utf-8 -*-
p = '/data/workspace/app/java/com/wanweiju/browser/MainActivity.java'
t = open(p, encoding='utf-8').read()

def rep(o, n, tag, cnt=1):
    global t
    assert o in t, '未命中: ' + tag
    t = t.replace(o, n, cnt)

# ---------- 1. deliverPicked：内容就绪后才自动点提交 ----------
rep('''    /** 0.51：三种提交目标共用一份逻辑，预览确认后也调它，不重复代码 */
    private void deliverPicked(int target, android.net.Uri u, byte[] bs, String name) {''',
'''    /**
     * 0.51：文件字节已回灌 / 内容已填入之后，才注入「自动点 Commit changes」。
     * 0.50 在刚进编辑页就注入自动点击，用户还在挑文件（或 0.51 的预览对话框里）
     * 时脚本已经点了提交 —— 这是「文件明明选了却没传上去」的隐性根因。
     * 现在自动提交只在 deliverPicked 末尾触发，文件一定已经就绪。
     */
    private void autoCommitAfterReady(String name) {
        if (!ghAutoCommit) return;
        try {
            String cu = curUrl(); WebView wv = curWebView();
            if (wv != null && cu != null && (cu.contains("/upload/") || cu.contains("/new/"))) {
                injectJs(wv, "window.__wwjFileReady=1;");
                injectJs(wv, GitHubHelper.autoClickJs(GitHubHelper.MODE_UPLOAD,
                        "Add " + name + " via WanWeiJu Browser"));
                OpLog.add("文件就绪后自动点提交 " + name);
            }
        } catch (Throwable e) { CrashLog.appendStatic(e); }
    }

    /** 0.51：三种提交目标共用一份逻辑，预览确认后也调它，不重复代码 */
    private void deliverPicked(int target, android.net.Uri u, byte[] bs, String name) {''', 'deliver header')

rep('''            OpLog.add("新建文件模式读取 " + name);
            Util.toast(this, "已读取「" + name + "」，跳转编辑器后自动填入");
            return;''',
'''            OpLog.add("新建文件模式读取 " + name);
            Util.toast(this, "已读取「" + name + "」，跳转编辑器后自动填入");
            autoCommitAfterReady(name);
            return;''', 'deliver new')

rep('''        OpLog.add("上传模式读取 " + name);
        Util.toast(this, "已选好「" + name + "」，App 会自动点 Commit changes");''',
'''        OpLog.add("上传模式读取 " + name);
        Util.toast(this, "已选好「" + name + "」，App 会自动点 Commit changes");
        autoCommitAfterReady(name);''', 'deliver upload')

# ---------- 2. maybeInjectGhAssist 编辑页：默认先预览 ----------
old = '''            if (url.contains("/upload/") || url.contains("/new/")) {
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
                ghAssistMode = -1;'''
new = '''            if (url.contains("/upload/") || url.contains("/new/")) {
                injectJs(view, GitHubHelper.fileBridgeJs());
                if (ghSiteContent.length() > 0) {
                    // 内置官网 / 404：内容由 App 直接填好，已就绪 → 可以自动点提交
                    injectJs(view, GitHubHelper.fillNewFileJs(ghSiteFile, ghSiteContent));
                    injectJs(view, "window.__wwjFileReady=1;");
                    if (ghAutoCommit)
                        injectJs(view, GitHubHelper.autoClickJs(ghAssistMode,
                                "Add " + ghSiteFile + " via WanWeiJu Browser"));
                } else if (ghFillName.length() > 0) {
                    injectJs(view, GitHubHelper.fillNewFileJs(ghFillName, ghFillContent));
                    injectJs(view, "window.__wwjFileReady=1;");
                    if (ghAutoCommit)
                        injectJs(view, GitHubHelper.autoClickJs(ghAssistMode,
                                "Add " + ghFillName + " via WanWeiJu Browser"));
                } else if (ghAssistMode == GitHubHelper.MODE_UPLOAD) {
                    // 0.51：默认「选完先看一下」—— 文本看字、视频先播，确认后才提交。
                    // 表单里可关掉预览，回到 0.50 的选完直达（兼容旧路径）。
                    if (Prefs.raw(MainActivity.this, "previewFirst", "1").equals("1"))
                        pickFileForPreview(ghAssistMode == GitHubHelper.MODE_UPLOAD ? 0 : 1);
                    else
                        pickFile(ghAssistMode == GitHubHelper.MODE_UPLOAD ? REQ_WEB_FILE : REQ_GH_FILE);
                }
                ghStage = (ghFlow == FLOW_PUBLISH) ? STAGE_GO_PAGES : STAGE_DONE;
                ghAssistMode = -1;'''
rep(old, new, 'edit page')

# ---------- 3. 助手表单：可关掉「先预览」 ----------
rep('''        final CheckBox auto = check("自动点 Commit changes 提交（取消则最后一步自己点）", true);
        box.addView(auto);''',
'''        final CheckBox auto = check("自动点 Commit changes 提交（取消则最后一步自己点）", true);
        box.addView(auto);
        final CheckBox pvFirst = check("选完文件先预览再传（文本看字 / 视频先播，推荐）", true);
        box.addView(pvFirst);''', 'preview checkbox')

rep('''            ghAutoCommit = auto.isChecked();
            ghFlow = FLOW_NONE; ghStage = STAGE_NONE;''',
'''            ghAutoCommit = auto.isChecked();
            Prefs.setRaw(MainActivity.this, "previewFirst", pvFirst.isChecked() ? "1" : "0");
            ghFlow = FLOW_NONE; ghStage = STAGE_NONE;''', 'save preview pref')

# ---------- 4. 令牌直连：同样默认先预览 ----------
rep('''            if (hasToken()) {
                ghStage = STAGE_DONE;
                pickFile(REQ_API_FILE);
                Util.toast(MainActivity.this, "选一个文件即可，App 会直接提交到 " + u + "/" + r);
                return;
            }''',
'''            if (hasToken()) {
                ghStage = STAGE_DONE;
                if (Prefs.raw(MainActivity.this, "previewFirst", "1").equals("1"))
                    pickFileForPreview(2);
                else pickFile(REQ_API_FILE);
                Util.toast(MainActivity.this, "选一个文件先看一眼，确认后 App 直接提交到 " + u + "/" + r);
                return;
            }''', 'token preview')

open(p, 'w', encoding='utf-8').write(t)
print('patch51_flow 完成')

# ---------- 5. 0.51 条目补一句（说明默认先预览与提交时序修复） ----------
p = '/data/workspace/app/java/com/wanweiju/browser/Changelog.java'
t = open(p, encoding='utf-8').read()
old = '''        + "⑫ 完整日志（一处看全）：'''
new = '''        + "⑬ 预览默认化与提交时序修复：助手上传链路把「选完文件先预览」设为默认"
        + "（表单里可一键关掉回到选完直达），令牌直连同样先预览再提交。"
        + "同时把 0.50 在刚进编辑页就注入的「自动点 Commit changes」挪到 "
        + "deliverPicked 的文件字节已回灌 / 内容已填入之后 —— 之前用户还在挑文件、"
        + "或正在预览对话框里看文本和视频时，脚本已经点了提交，"
        + "这是「文件明明选了却没传上去」的隐性根因。现在提交一定发生在文件就绪之后，"
        + "内置官网 / 404 这种由 App 直接填内容的路径则在填入后立即提交，两条都不空提交。"
        + "⑫ 完整日志（一处看全）：'''
assert old in t, 'changelog ⑫'
t = t.replace(old, new, 1)
open(p, 'w', encoding='utf-8').write(t)
print('Changelog 0.51 补 ⑬ 完成')

# ---------- 6. README ⑦ 节补默认说明 ----------
p = '/data/workspace/README.md'
t = open(p, encoding='utf-8').read()
anchor = '### ⑦ 上传前先预览（文本 / 视频）\n'
add = '''### ⑦ 上传前先预览（文本 / 视频）

**默认就是先预览**：助手 / 令牌直连选完文件，先弹预览框（文本看前 8 KiB、视频用设备原生
`VideoView` 播一下），点「看过了，继续提交」才真的传；表单里可关掉预览回到选完直达。
自动点 `Commit changes` 也改成**文件就绪之后**才注入，不再出现「还在挑文件就已提交」的空提交。

'''
assert anchor in t, 'readme ⑦'
t = t.replace(anchor, add, 1)
open(p, 'w', encoding='utf-8').write(t)
print('README ⑦ 补充完成')
