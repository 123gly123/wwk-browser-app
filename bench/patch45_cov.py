# -*- coding: utf-8 -*-
p = '/data/workspace/app/java/com/wanweiju/browser/UiCoverage.java'
t = open(p, encoding='utf-8').read()

# ---------- ① 放宽 fullReplace 上限（仍要求所有实词命中） ----------
t = t.replace('if (s.length() == 0 || s.length() > 44) return null;',
              'if (s.length() == 0 || s.length() > 100) return null;', 1)
t = t.replace('if (!any || content == 0 || words > 5 || content > 4) return null;',
              'if (!any || content == 0 || words > 12 || content > 8) return null;', 1)

# ---------- ② 新增词条 + 长整句 ----------
anchor = '''    /** 功能词：fullReplace 时不必命中，其余实词必须全部命中 */'''
extra = '''    /* ==================== 0.45：继续补「翻译不全」 ====================
     * 0.43 把 1~4 词标签补齐了，但仍有一批**稍长的按钮 / 提示 / 文档句**
     * 既不在整句表也不在术语表：fullReplace 旧上限 44 字符 / 5 词把它们挡住，
     * 长句又过不了质量闸门，于是整片保留原文。
     * 这里再补一批人工校对的干净译文（含完整长句），精确命中天然过闸门；
     * 并按标点切分做「全段可信才拼回」的分段翻译，绝不半翻。
     */
    static {
        /* GitHub 仓库 / 文件操作 */
        w("Add file", "添加文件"); w("Create new file", "新建文件");
        w("Upload files", "上传文件"); w("Find file", "查找文件");
        w("Go to file", "跳转到文件"); w("Copy path", "复制路径");
        w("Copy permalink", "复制固定链接"); w("View file", "查看文件");
        w("Edit file", "编辑文件"); w("Delete file", "删除文件");
        w("Commit changes", "提交更改"); w("Commit directly", "直接提交");
        w("Sign off", "签署"); w("Download ZIP", "下载 ZIP");
        w("Clone with HTTPS", "使用 HTTPS 克隆"); w("Clone with SSH", "使用 SSH 克隆");
        w("Use Git or checkout with SVN", "使用 Git 或 SVN 检出");
        w("Open with GitHub Desktop", "用 GitHub Desktop 打开");
        w("Source code", "源代码"); w("Raw", "原始文件");
        w("Permalink", "固定链接"); w("Blame", "逐行追溯");
        w("Compare changes", "比较变更"); w("Create pull request", "创建拉取请求");
        w("Files changed", "变更文件"); w("Review changes", "审阅变更");
        w("Merge without waiting", "不等待检查直接合并"); w("Confirm merge", "确认合并");
        w("Delete branch", "删除分支"); w("Restore branch", "恢复分支");
        w("Revert", "还原"); w("Cherry-pick", "拣选提交");
        w("Squash", "压缩"); w("Rebase", "变基"); w("Force push", "强制推送");
        w("Protected branch", "受保护分支"); w("Branch protection rule", "分支保护规则");
        w("Require pull request reviews", "要求拉取请求审阅");
        w("Status checks", "状态检查"); w("Deploy keys", "部署密钥");
        w("Webhooks", "Webhook"); w("Secrets", "机密"); w("Variables", "变量");
        w("Environments", "环境"); w("Workflow runs", "工作流运行");
        w("Artifacts", "构建产物"); w("Job", "作业"); w("Step", "步骤");
        w("Runner", "运行器"); w("Matrix", "矩阵"); w("Cache", "缓存");
        w("Draft release", "草稿版本发布"); w("Pre-release", "预发布版本");
        w("Latest release", "最新版本发布"); w("Assets", "资源文件");

        /* 分支 / PR 状态提示 */
        w("This branch is up to date", "此分支已是最新");
        w("This branch is behind", "此分支落后于上游");
        w("Ahead", "领先"); w("Behind", "落后");
        w("Sync fork", "同步派生仓库"); w("Update branch", "更新分支");
        w("Discard changes", "放弃更改"); w("Resolve conflicts", "解决冲突");
        w("Mark as resolved", "标记为已解决");
        w("Enable editing by maintainers", "允许维护者编辑");
        w("Allow edits from maintainers", "允许维护者编辑");
        w("Subscribe to this thread", "订阅此讨论");
        w("Unsubscribe from this thread", "取消订阅此讨论");
        w("Mute this thread", "静音此讨论");
        w("No commits yet", "暂无提交"); w("Nothing to show", "暂无内容");
        w("There are no open issues", "没有待处理议题");
        w("There are no open pull requests", "没有待处理拉取请求");
        w("You don't have permission to do that", "你没有执行此操作的权限");
        w("You must be logged in to do that", "请先登录再执行此操作");

        /* 文档 / 引导句 */
        w("Before you begin", "开始之前"); w("To get started", "开始使用");
        w("For more information", "更多信息"); w("See the documentation", "查看文档");
        w("Learn how to", "了解如何"); w("Make sure you have", "请确保已具备");
        w("In this article", "本文内容"); w("On this page", "本页内容");
        w("By default", "默认情况下"); w("Keep in mind", "请注意");
        w("Note that", "请注意"); w("Next steps", "后续步骤");
        w("This guide shows you how to", "本指南介绍如何");
        w("You can also", "你也可以"); w("Alternatively", "或者");

        /* 错误 / 空状态 / 限流 */
        w("Unauthorized", "未授权"); w("Forbidden", "禁止访问");
        w("Service unavailable", "服务不可用");
        w("Maintenance in progress", "正在维护");
        w("Rate limit exceeded", "已超出速率限制");
        w("API rate limit exceeded", "已超出 API 速率限制");
        w("Too many requests", "请求过于频繁");
        w("Please wait a few minutes before trying again", "请等待几分钟后重试");
        w("We couldn't load this page", "无法加载此页面");
        w("Try again", "重试"); w("Reload the page", "重新加载页面");
        w("Check your connection", "请检查网络连接");
        w("This action cannot be undone", "此操作无法撤销");
        w("Are you sure you want to continue?", "确定要继续吗？");
        w("No items to display", "暂无可显示内容");
        w("You're all caught up", "已全部处理完毕");

        /* 完整长句（精确命中，标准译文，天然过质量闸门） */
        w("Sign in to GitHub to continue.", "登录 GitHub 以继续。");
        w("You don't have permission to push to this repository.", "你没有向此仓库推送的权限。");
        w("Create a new branch for this commit and start a pull request.",
                "为此提交新建一个分支并发起拉取请求。");
        w("Commit directly to the main branch.", "直接提交到主分支。");
        w("If it doesn't appear within a few minutes, check your spam folder.",
                "如果几分钟内没有收到，请检查垃圾邮件文件夹。");
        w("Check your email for a link to reset your password.",
                "查看邮件中的链接以重置密码。");
        w("Get the most out of your new inbox by quickly and easily marking all of your previously read notifications as done.",
                "快速将之前已读的通知标记为完成，充分利用新收件箱。");
        w("Copilot Fusion selects or combines models to balance quality, speed, and cost for the task.",
                "Copilot Fusion 会为任务选择或组合模型，在质量、速度与成本之间取得平衡。");
        w("Try GitHub Mobile for simplified device verification",
                "使用 GitHub 移动版进行更简便的设备验证");
        w("If you'd like to require verification on every sign in,",
                "如果你希望每次登录都要求验证，");
        w("Having trouble verifying via email?", "无法通过邮箱验证？");
        w("Re-send the authentication code", "重新发送验证码");
        w("Do not share my personal information", "不共享我的个人信息");
        w("Manage cookies", "管理 Cookie");
        w("Contact GitHub Support", "联系 GitHub 支持");
        w("Securing your account with two-factor authentication (2FA)",
                "使用双重身份验证（2FA）保护你的账户");
        w("You can configure two-factor authentication using a TOTP app or via SMS.",
                "可以使用 TOTP 应用或短信配置双重身份验证。");
        w("After you configure 2FA, you can also add a security key as a backup method.",
                "配置双重身份验证后，还可以添加安全密钥作为备用方式。");
        w("Make sure you have access to your recovery codes before you continue.",
                "继续之前请确认你能取用恢复码。");
        w("This page is not available in your region.", "此页面在你所在地区不可用。");
        w("We were unable to complete your request.", "无法完成你的请求。");
        w("Please try refreshing the page or come back later.", "请刷新页面重试或稍后再来。");
        w("Your session has expired. Please sign in again.", "会话已过期，请重新登录。");
        w("You are receiving this because you are subscribed to this thread.",
                "你收到此通知是因为订阅了该讨论。");
        w("There is nothing to compare between these two branches.", "这两个分支之间没有可比较的内容。");
        w("Choose a base branch to start a pull request.", "选择一个基础分支以发起拉取请求。");
        w("All checks have passed on this pull request.", "此拉取请求的所有检查均已通过。");
        w("Some checks were not successful on this pull request.", "此拉取请求有部分检查未通过。");
        w("This conversation has been locked and limited to collaborators.",
                "此对话已锁定，仅协作者可参与。");
        w("You can view this file in the mobile app.", "可以在移动应用中查看此文件。");
    }

    /**
     * 0.45：长句按标点切段，**保留分隔符**。
     * Bilingual 会逐段做「只读可信查表」，任一段翻不出就整句保留原文，
     * 绝不出现前半句中文后半句英文的半翻。
     */
    public static String[] splitKeep(String text) {
        if (text == null) return new String[0];
        String s = text.trim();
        if (s.length() < 12 || s.length() > 260) return new String[0];
        java.util.ArrayList<String> out = new java.util.ArrayList<String>();
        StringBuilder cur = new StringBuilder();
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            cur.append(c);
            if (c == ',' || c == ';' || c == ':' || c == '!' || c == '?'
                    || c == '，' || c == '；' || c == '：' || c == '！' || c == '？') {
                if (cur.toString().trim().length() > 0) out.add(cur.toString().trim());
                cur.setLength(0);
            }
        }
        if (cur.toString().trim().length() > 0) out.add(cur.toString().trim());
        if (out.size() < 2 || out.size() > 8) return new String[0];
        return out.toArray(new String[0]);
    }

'''
assert anchor in t, 'cov anchor'
t = t.replace(anchor, extra + anchor, 1)
open(p, 'w', encoding='utf-8').write(t)
print('UiCoverage 扩词条 + splitKeep 完成')
