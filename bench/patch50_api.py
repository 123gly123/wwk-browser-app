# -*- coding: utf-8 -*-
p = '/data/workspace/app/java/com/wanweiju/browser/MainActivity.java'
t = open(p, encoding='utf-8').read()

def rep(o, n, tag):
    global t
    assert o in t, tag
    t = t.replace(o, n, 1)

# ① 添加文件：有令牌则选一次文件直接 API 提交，不打开网页
rep('''            ghFillName = ""; ghFillContent = "";
            // 先弹到 GitHub 官网里的那个仓库；到仓库页后自动进添加文件页并弹选择文件界面
            openUrl(GitHubHelper.repoUrl(u, r));
            Util.toast(MainActivity.this, "正在打开 " + u + "/" + r + "，到仓库页后自动继续");''',
'''            ghFillName = ""; ghFillContent = "";
            // 0.50：填了令牌就完全不用打开网页，选一次文件直接由官方 API 提交
            if (hasToken()) {
                ghStage = STAGE_DONE;
                pickFile(REQ_API_FILE);
                Util.toast(MainActivity.this, "选一个文件即可，App 会直接提交到 " + u + "/" + r);
                return;
            }
            // 免令牌：先弹到 GitHub 官网里的那个仓库；到仓库页后自动进添加文件页并弹选择文件界面
            openUrl(GitHubHelper.repoUrl(u, r));
            Util.toast(MainActivity.this, "正在打开 " + u + "/" + r + "，到仓库页后自动继续");''', 'repo api')

# ② 创建仓库：有令牌则 API 直接创建；按钮文案不再说「自己点」
rep('''        Button go = Util.btn(this, "打开创建页 → 自己点 Create repository");''',
'''        Button go = Util.btn(this, "创建仓库（填完资料即自动创建）");''', 'create btn')
rep('''            ghAssistOwner = owner.getText().toString().trim();
            ghAssistRepo = n;
            openUrl(GitHubHelper.createRepoUrl(n, desc.getText().toString(),
                    priv.isChecked(), owner.getText().toString()));
            Util.toast(MainActivity.this, "已预填表单，滚动到绿色按钮后由你自己点创建");''',
'''            ghAssistOwner = owner.getText().toString().trim();
            ghAssistRepo = n;
            // 0.50：填了令牌就 POST /user/repos 直接创建，连网页都不用打开
            if (hasToken()) {
                apiCreateThenPublish(n, desc.getText().toString(), priv.isChecked(),
                        autoSite.isChecked());
                Util.toast(MainActivity.this, "正在用官方 API 创建仓库 …");
                return;
            }
            openUrl(GitHubHelper.createRepoUrl(n, desc.getText().toString(),
                    priv.isChecked(), owner.getText().toString()));
            Util.toast(MainActivity.this, "已预填表单，App 会自动点 Create repository");''', 'create api')

# ③ 创建表单说明改成网页自动点 + API 双路径
rep('''        box.addView(stepCard(GitHubHelper.createNote()
                + "\\n\\n" + GitHubHelper.afterCreateSteps()));''',
'''        box.addView(stepCard(GitHubHelper.webCreateNote()
                + "\\n\\n" + GitHubHelper.createNote()
                + "\\n\\n" + GitHubHelper.afterCreateSteps()));''', 'create steps')

# ④ 添加文件表单的步骤说明改成网页全自动（默认路径）
rep('''        box.addView(stepCard(GitHubHelper.steps(GitHubHelper.MODE_UPLOAD)));''',
'''        box.addView(stepCard(GitHubHelper.webSteps(GitHubHelper.MODE_UPLOAD)
                + "\\n\\n【进阶 · 填了令牌】" + GitHubHelper.steps(GitHubHelper.MODE_UPLOAD)));''', 'repo steps')

open(p, 'w', encoding='utf-8').write(t)
print('patch50_api 完成')

# ⑤ BotGuide 指引补 Pages / 令牌 / 官网
p2 = '/data/workspace/app/java/com/wanweiju/browser/BotGuide.java'
b = open(p2, encoding='utf-8').read()
b = b.replace('''             + "⑥ GitHub 助手：菜单 →「GitHub 小白助手」，一键建仓 / 打开仓库加文件；要填用户名和仓库名，最后一步由你自己点提交。\\n"''',
'''             + "⑥ GitHub 助手：菜单 →「GitHub 小白助手」→「一键发布官网到 GitHub Pages」；"
             + "只填用户名和仓库名，App 自动建 index.html、自动提交、自动开 Pages，连文件都不用选。\\n"
             + "⑦ 上传 / 建仓：选一次文件后自动点 Commit changes；创建仓库填完资料自动点 Create repository；"
             + "不想用网页按钮可在「令牌直连」里填自己的访问令牌，App 直接调官方 API。\\n"
             + "⑧ GitHub Pages 操作：助手里可配置发布源 main/(root)、自定义 404、自定义域、Enforce HTTPS、取消发布（二次确认）。\\n"''', 1)
b = b.replace('''             + "⑦ 按站点规则：菜单 →「当前网页规则」，可只对这个网页禁止下载 APK / 禁止弹到别的网页。\\n"
             + "⑧ 看每版改了什么：菜单 →「更新日志（每版改了什么 + 时间）」。\\n"
             + "⑨ 打不开 / 卡住：菜单 →「网络状态 / 晚高峰优化」看自研 DNS 与诊断；GitHub 失败只给底部小卡片，页面不会被遮住。\\n"
             + "⑩ 开发者选项：关于里连点版本号 8 次开启；里面有 23 项工具，危险项会二次确认。\\n\\n"''',
'''             + "⑨ 按站点规则：菜单 →「当前网页规则」，可只对这个网页禁止下载 APK / 禁止弹到别的网页。\\n"
             + "⑩ 看每版改了什么：菜单 →「更新日志（每版改了什么 + 时间）」。\\n"
             + "⑪ 打不开 / 卡住：菜单 →「网络状态 / 晚高峰优化」看自研 DNS 与诊断；GitHub 失败只给底部小卡片。\\n"
             + "⑫ 仓库地址一律明文可复制，不是密码；只有访问令牌才用密码样式。\\n"
             + "⑬ 官网 HTML：交付的「万维局浏览器官网.html」有介绍与直接下载 APK 按钮，可由助手一键发布到 Pages。\\n"
             + "⑭ 开发者选项：关于里连点版本号 8 次开启；里面有 23 项工具，危险项会二次确认。\\n\\n"''', 1)
b = b.replace('''        { "GitHub 小白助手", "github" },''',
'''        { "GitHub 小白助手", "github" },
        { "一键发布官网到 Pages", "github" },''', 1)
open(p2, 'w', encoding='utf-8').write(b)
print('BotGuide 更新完成')
