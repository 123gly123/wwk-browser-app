
package com.wanweiju.browser;

import java.util.Arrays;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 0.43：「翻译词多一些，因为有一些就没有翻译，实现完整覆盖」。
 *
 * 和 0.41 的边界要分清：0.41 修的是「别翻译得乱七八糟」——
 * 词典 dump / 逐词拼接一律拒绝，宁可保留原文。
 * 这版要补的是**覆盖率**：GitHub 上大量 1~4 词的 UI 标签
 * （Explore / Repositories / Followers / Pull requests / Mark all as read…）
 * 之前既不在整句表、也不在术语表，长句又过不了闸门 → 一片原文。
 *
 * 做法（不重演逐词拼接）：
 *   ① 一张**人工校对**的干净词条表：每条都是完整中文，无词性 / 无多义项 /
 *      无括号注释 / 无字面 \n，天然过 TranslateQuality 闸门。
 *   ② 短文本（<=4 实词 / <=44 字符）走 fullReplace：**所有实词都命中才整句翻**，
 *      有一个不认识就整句保留原文 —— 绝不会出现「设备 Verification 代码」那种半翻。
 *   ③ 长句仍只走整句表 / 后台补翻；未收录就保留原文（用户已认可「有些翻译不了」）。
 *   ④ Coverage 统计本会话覆盖率，面板可见，不空口说「完整覆盖」。
 *
 * 纯 Java，JVM 可单测，不联网。
 */
public final class UiCoverage {
    private UiCoverage() {}

    /** 归一化：小写、并空白、去尾部标点 */
    public static String key(String s) {
        if (s == null) return "";
        return s.trim().toLowerCase(Locale.US)
                .replaceAll("\\s+", " ")
                .replaceAll("[.。!！?？,，;；:：'\"()（）]+$", "").trim();
    }

    private static final LinkedHashMap<String, String> EN2ZH = new LinkedHashMap<String, String>();
    private static final LinkedHashMap<String, String> ZH2EN = new LinkedHashMap<String, String>();
    private static void w(String en, String zh) {
        String k = key(en);
        if (k.length() == 0 || EN2ZH.containsKey(k)) return;
        EN2ZH.put(k, zh);
        String rk = key(zh);
        if (rk.length() > 0 && !ZH2EN.containsKey(rk)) ZH2EN.put(rk, en.trim());
    }

    /* 0.97：全量翻译补的短标签 / 缩写 / 状态词（人工校对，干净中文） */
    static {
        w("OK", "确定"); w("Yes", "是"); w("No", "否"); w("On", "开"); w("Off", "关");
        w("New", "新建"); w("Hot", "热门"); w("Top", "置顶"); w("All", "全部");
        w("Done", "完成"); w("Go", "前往"); w("Me", "我"); w("You", "你");
        w("My", "我的"); w("Our", "我们的"); w("Their", "他们的"); w("Its", "它的");
        w("Free", "免费"); w("Pro", "专业版"); w("Plus", "加强版"); w("Beta", "测试版");
        w("Live", "实时"); w("Public", "公开"); w("Private", "私有"); w("Internal", "内部");
        w("Draft", "草稿"); w("Archived", "已归档"); w("Pinned", "已置顶"); w("Verified", "已验证");
        w("Active", "活跃"); w("Inactive", "未活跃"); w("Online", "在线"); w("Offline", "离线");
        w("Pending", "待处理"); w("Approved", "已批准"); w("Rejected", "已拒绝");
        w("Merged", "已合并"); w("Closed", "已关闭"); w("Opened", "已打开");
        w("Passed", "通过"); w("Failed", "失败"); w("Running", "运行中"); w("Queued", "排队中");
        w("Enabled", "已启用"); w("Disabled", "已停用"); w("Installed", "已安装");
        w("Updated", "已更新"); w("Deleted", "已删除"); w("Created", "已创建");
        w("Required", "必填"); w("Optional", "可选"); w("Readonly", "只读");
        w("Default", "默认"); w("Custom", "自定义"); w("Advanced", "高级"); w("Basic", "基础");
        w("General", "通用"); w("Overview", "概览"); w("Details", "详情"); w("Summary", "摘要");
        w("Activity", "动态"); w("History", "历史"); w("Timeline", "时间线"); w("Feed", "信息流");
        w("Inbox", "收件箱"); w("Notifications", "通知"); w("Messages", "消息");
        w("Profile", "个人资料"); w("Account", "账户"); w("Security", "安全");
        w("Privacy", "隐私"); w("Billing", "账单"); w("Plans", "套餐"); w("Upgrade", "升级");
        w("Support", "支持"); w("Docs", "文档"); w("API", "接口"); w("FAQ", "常见问题");
        w("Changelog", "更新日志"); w("Releases", "版本发布"); w("Tags", "标签");
        w("Branches", "分支"); w("Commits", "提交"); w("Issues", "问题"); w("Pull requests", "拉取请求");
        w("Actions", "操作"); w("Projects", "项目"); w("Wiki", "维基"); w("Insights", "洞察");
        w("Settings", "设置"); w("Marketplace", "应用市场"); w("Explore", "探索");
        w("Star", "星标"); w("Fork", "派生"); w("Watch", "关注"); w("Clone", "克隆");
        w("Code", "代码"); w("Files", "文件"); w("Folders", "文件夹"); w("Search", "搜索");
        w("Filter", "筛选"); w("Sort", "排序"); w("Ascending", "升序"); w("Descending", "降序");
        w("Today", "今天"); w("Yesterday", "昨天"); w("Tomorrow", "明天");
        w("Now", "现在"); w("Soon", "即将"); w("Never", "从不"); w("Always", "总是");
        w("Before", "之前"); w("After", "之后"); w("Since", "自从"); w("Until", "直到");
        w("Total", "总计"); w("Count", "数量"); w("Size", "大小"); w("Length", "长度");
        w("Name", "名称"); w("Title", "标题"); w("Description", "描述"); w("Content", "内容");
        w("Author", "作者"); w("Owner", "所有者"); w("Assignee", "负责人"); w("Reviewer", "审核人");
        w("Status", "状态"); w("Result", "结果"); w("Output", "输出"); w("Input", "输入");
        w("Start", "开始"); w("Stop", "停止"); w("Pause", "暂停"); w("Resume", "继续");
        w("Refresh", "刷新"); w("Reload", "重新加载"); w("Retry", "重试"); w("Undo", "撤销");
        w("Redo", "重做"); w("Expand", "展开"); w("Collapse", "收起"); w("Toggle", "切换");
        w("Enable", "启用"); w("Disable", "停用"); w("Install", "安装"); w("Uninstall", "卸载");
        w("Import", "导入"); w("Export", "导出"); w("Backup", "备份"); w("Restore", "还原");
        w("Submit", "提交"); w("Send", "发送"); w("Receive", "接收"); w("Publish", "发布");
        w("Preview", "预览"); w("Print", "打印"); w("Zoom", "缩放"); w("Fullscreen", "全屏");
        w("Previous page", "上一页"); w("Next page", "下一页"); w("Load more", "加载更多");
        w("Show more", "显示更多"); w("Show less", "收起"); w("View details", "查看详情");
        w("Sign in", "登录"); w("Sign up free", "免费注册"); w("Forgot password", "忘记密码");
        w("Remember me", "记住我"); w("Two-factor authentication", "两步验证");
        w("Terms of service", "服务条款"); w("Privacy policy", "隐私政策");
        w("Cookie settings", "Cookie 设置"); w("Contact us", "联系我们");
        w("Get started", "开始使用"); w("Learn more", "了解更多"); w("Read the docs", "阅读文档");
        w("No data", "暂无数据"); w("No items", "没有条目"); w("Empty", "空");
        w("Unknown", "未知"); w("Other", "其他"); w("Others", "其他"); w("Misc", "杂项");
        w("Warning", "警告"); w("Notice", "提示"); w("Info", "信息"); w("Tip", "小贴士");
        w("Deprecated", "已弃用"); w("Experimental", "实验性"); w("Coming soon", "即将推出");
        w("Copy link", "复制链接"); w("Copy code", "复制代码"); w("Open in new tab", "在新标签页打开");
        w("Download ZIP", "下载 ZIP"); w("Raw", "原始文件"); w("Blame", "逐行追溯");
        w("Latest", "最新"); w("Oldest", "最早"); w("Popular", "热门"); w("Trending", "趋势");
        w("Recommended", "推荐"); w("Featured", "精选"); w("Sponsored", "赞助");
        w("ID", "编号"); w("URL", "网址"); w("IP", "IP 地址"); w("DNS", "域名解析");
        w("HTTP", "超文本传输协议"); w("HTTPS", "安全超文本传输协议"); w("ZIP", "压缩包");
        w("TXT", "文本文件"); w("PDF", "PDF 文档"); w("APK", "安卓安装包");
        w("CPU", "处理器"); w("GPU", "显卡"); w("RAM", "内存"); w("ROM", "只读存储");
        w("AI", "人工智能"); w("UI", "界面"); w("UX", "用户体验"); w("SDK", "开发工具包");
        w("DNS cache", "DNS 缓存"); w("Cookie", "Cookie"); w("Cache", "缓存");
        w("Version", "版本"); w("Build", "构建"); w("Release", "发布"); w("Update", "更新");
        w("Source", "源码"); w("License", "许可"); w("MIT", "MIT 许可");
        w("Minutes ago", "几分钟前"); w("Hours ago", "几小时前"); w("Days ago", "几天前");
        w("Just now", "刚刚"); w("Never", "从不"); w("Always", "总是");
        w("Read", "已读"); w("Unread", "未读"); w("Seen", "已查看"); w("New message", "新消息");
    }

    /* ==================== 通用 UI ==================== */
    static {
        w("About", "关于"); w("Home", "首页"); w("Search", "搜索"); w("Settings", "设置");
        w("Help", "帮助"); w("Cancel", "取消"); w("Save", "保存"); w("Save changes", "保存更改");
        w("Delete", "删除"); w("Edit", "编辑"); w("Close", "关闭"); w("Open", "打开");
        w("Back", "返回"); w("Next", "下一步"); w("Previous", "上一步"); w("More", "更多");
        w("Less", "收起"); w("Show", "显示"); w("Hide", "隐藏"); w("Add", "添加");
        w("Remove", "移除"); w("Create", "创建"); w("Update", "更新"); w("Upload", "上传");
        w("Download", "下载"); w("Copy", "复制"); w("Share", "分享"); w("Follow", "关注");
        w("Unfollow", "取消关注"); w("Subscribe", "订阅"); w("Unsubscribe", "取消订阅");
        w("Learn more", "了解更多"); w("Read more", "阅读更多"); w("View all", "查看全部");
        w("See all", "查看全部"); w("Sign up", "注册"); w("Log in", "登录");
        w("Log out", "退出登录"); w("Sign out", "退出登录"); w("Welcome", "欢迎");
        w("Loading", "加载中"); w("Please wait", "请稍候"); w("No results", "没有结果");
        w("No results found", "未找到结果"); w("Not found", "未找到"); w("Page not found", "页面未找到");
        w("Error", "错误"); w("Success", "成功"); w("Failed", "失败"); w("Retry", "重试");
        w("Continue", "继续"); w("Confirm", "确认"); w("Skip", "跳过"); w("Apply", "应用");
        w("Reset", "重置"); w("Clear", "清除"); w("Select", "选择"); w("All", "全部");
        w("None", "无"); w("Yes", "是"); w("No", "否"); w("OK", "确定");
        w("Submit", "提交"); w("Send", "发送"); w("Refresh", "刷新"); w("Reload", "重新加载");
        w("Preview", "预览"); w("Print", "打印"); w("Export", "导出"); w("Import", "导入");
        w("Enable", "启用"); w("Disable", "禁用"); w("Turn on", "开启"); w("Turn off", "关闭");
        w("Never", "从不"); w("Always", "始终"); w("Default", "默认"); w("Custom", "自定义");
        w("Advanced", "高级"); w("Basic", "基础"); w("General", "常规"); w("Overview", "概览");
        w("Details", "详情"); w("Summary", "摘要"); w("Description", "描述");
        w("Name", "名称"); w("Title", "标题"); w("Type", "类型"); w("Status", "状态");
        w("Date", "日期"); w("Time", "时间"); w("Size", "大小"); w("Language", "语言");
        w("Version", "版本"); w("Latest", "最新"); w("Popular", "热门"); w("Recent", "最近");
        w("New", "新建"); w("Old", "旧"); w("Public", "公开"); w("Private", "私有");
        w("Required", "必填"); w("Optional", "可选"); w("Read only", "只读");
        w("Write", "写入"); w("Admin", "管理员"); w("Owner", "所有者");
        w("Terms", "条款"); w("Privacy", "隐私"); w("Cookies", "Cookie");
        w("Manage cookies", "管理 Cookie"); w("Contact", "联系"); w("Support", "支持");
        w("Feedback", "反馈"); w("Report", "举报"); w("Block", "屏蔽"); w("Unblock", "解除屏蔽");
        w("Verify", "验证"); w("Verified", "已验证"); w("Unverified", "未验证");

        /* ---- GitHub 导航 / 仓库 ---- */
        w("Explore", "探索"); w("Marketplace", "应用市场"); w("Repositories", "仓库");
        w("Repository", "仓库"); w("Stars", "星标"); w("Starred", "已加星标");
        w("Followers", "关注者"); w("Following", "正在关注"); w("README", "README");
        w("Code", "代码"); w("Issues", "议题"); w("Pull requests", "拉取请求");
        w("Actions", "操作"); w("Projects", "项目"); w("Wiki", "维基");
        w("Security", "安全"); w("Insights", "洞察"); w("Discussions", "讨论");
        w("Packages", "包"); w("Sponsors", "赞助"); w("Gists", "代码片段");
        w("Organizations", "组织"); w("Teams", "团队"); w("People", "成员");
        w("Profile", "个人资料"); w("Your profile", "你的个人资料");
        w("Dashboard", "仪表盘"); w("Notifications", "通知"); w("Inbox", "收件箱");
        w("Activity", "动态"); w("Feed", "动态"); w("Timeline", "时间线");
        w("Trending", "趋势"); w("Topics", "主题"); w("Collections", "合集");
        w("Events", "事件"); w("Watch", "关注"); w("Unwatch", "取消关注");
        w("Fork", "派生"); w("Forks", "派生仓库"); w("Clone", "克隆");
        w("Branch", "分支"); w("Branches", "分支"); w("Tag", "标签");
        w("Tags", "标签"); w("Release", "版本发布"); w("Releases", "版本发布");
        w("Commit", "提交"); w("Commits", "提交"); w("Compare", "比较");
        w("Diff", "差异"); w("Files", "文件"); w("Blame", "逐行追溯");
        w("History", "历史"); w("Contributors", "贡献者"); w("License", "许可证");
        w("Contributing", "贡献指南"); w("Code of conduct", "行为准则");
        w("New repository", "新建仓库"); w("New issue", "新建议题");
        w("Open", "待处理"); w("Closed", "已关闭"); w("Merged", "已合并");
        w("Draft", "草稿"); w("Label", "标签"); w("Labels", "标签");
        w("Milestone", "里程碑"); w("Assignee", "负责人"); w("Assignees", "负责人");
        w("Reviewers", "审阅者"); w("Request a review", "请求审阅");
        w("Approve", "批准"); w("Comment", "评论"); w("Comments", "评论");
        w("Reaction", "表情回应"); w("Pin", "置顶"); w("Unpin", "取消置顶");
        w("Lock conversation", "锁定对话"); w("Unlock conversation", "解锁对话");
        w("Transfer issue", "转移议题"); w("Delete issue", "删除议题");
        w("Reopen issue", "重新打开议题"); w("Close issue", "关闭议题");
        w("New pull request", "新建拉取请求"); w("Checks", "检查");
        w("Files changed", "变更文件"); w("Conversation", "对话");
        w("Review changes", "审阅变更"); w("Merge pull request", "合并拉取请求");
        w("Squash and merge", "压缩并合并"); w("Rebase and merge", "变基并合并");
        w("Create merge commit", "创建合并提交"); w("Ready for review", "可供审阅");
        w("Resolve conversation", "解决对话"); w("Milestone", "里程碑");
        w("Linked pull request", "关联的拉取请求"); w("Participants", "参与者");
        w("Not planned", "不计划处理"); w("Duplicate", "重复"); w("Won't fix", "不修复");

        /* ---- 账号 / 登录 / 2FA（用户六张截图那一带） ---- */
        w("Username", "用户名"); w("Email", "邮箱"); w("Email address", "邮箱地址");
        w("Password", "密码"); w("Confirm password", "确认密码");
        w("Forgot password?", "忘记密码？"); w("Reset password", "重置密码");
        w("Change password", "修改密码"); w("Password reset", "重置密码");
        w("Sign in", "登录"); w("Sign in to GitHub", "登录 GitHub");
        w("Create an account", "创建账户"); w("Already have an account?", "已有账户？");
        w("New to GitHub?", "刚接触 GitHub？"); w("Remember me", "记住我");
        w("Trust this device", "信任此设备"); w("Two-factor authentication", "双重身份验证");
        w("2FA", "双重身份验证（2FA）"); w("TOTP", "TOTP 应用");
        w("Authentication code", "验证码"); w("Verification code", "验证码");
        w("Device Verification code", "设备验证码"); w("Recovery codes", "恢复码");
        w("Security key", "安全密钥"); w("Sessions", "会话");
        w("Active sessions", "活动会话"); w("Revoke", "撤销");
        w("Revoke all", "全部撤销"); w("Authorized applications", "已授权应用");
        w("Personal access tokens", "个人访问令牌"); w("SSH keys", "SSH 密钥");
        w("GPG keys", "GPG 密钥"); w("Sign out everywhere", "在所有设备退出登录");
        w("Having trouble verifying via email?", "无法通过邮箱验证？");
        w("Re-send the authentication code", "重新发送验证码");
        w("Re-send authentication code", "重新发送验证码");
        w("Check your email for a link to reset your password.", "查看邮件中的链接以重置密码。");
        w("If it doesn't appear within a few minutes, check your spam folder.",
                "如果几分钟内没有收到，请检查垃圾邮件文件夹。");
        w("Return to sign in", "返回登录"); w("Contact GitHub Support", "联系 GitHub 支持");
        w("Do not share my personal information", "不共享我的个人信息");
        w("If you'd like to require verification on every sign in,",
                "如果你希望每次登录都要求验证，");
        w("Try GitHub Mobile for simplified device verification",
                "使用 GitHub 移动版进行更简便的设备验证");
        w("Verify your account", "验证你的账户"); w("Verify your email", "验证邮箱");
        w("Resend code", "重新发送验证码"); w("Enter the code", "输入验证码");
        w("Enter your password", "输入密码"); w("Incorrect code", "验证码不正确");
        w("Too many attempts", "尝试次数过多"); w("Try again later", "请稍后再试");

        /* ---- 通知页（截图 18） ---- */
        w("Manage notifications", "管理通知"); w("Filter", "筛选");
        w("Unread", "未读"); w("Read", "已读"); w("Done", "完成");
        w("Search notifications", "搜索通知"); w("Sort by:", "排序方式：");
        w("Group by:", "分组方式："); w("Newest to oldest", "从新到旧");
        w("Oldest to newest", "从旧到新"); w("Clear out the clutter.", "清理收件箱。");
        w("Dismiss", "忽略"); w("Get started", "开始使用");
        w("Mark as read", "标为已读"); w("Mark as unread", "标为未读");
        w("Mark all as read", "全部标为已读"); w("Mark as done", "标为完成");
        w("Mute", "静音"); w("Unmute", "取消静音");
        w("Participating", "参与的"); w("Mentioned", "提及我的");
        w("Team mention", "团队提及"); w("Review requested", "请求我审阅");
        w("Security alert", "安全警报"); w("All notifications", "全部通知");
        w("You're all caught up", "已全部处理完毕");
        w("Get the most out of your new inbox by quickly and easily marking all of your previously read notifications as done.",
                "快速将之前已读的通知标记为完成，充分利用新收件箱。");

        /* ---- 文档 / Docs 站 ---- */
        w("Getting started", "快速开始"); w("Prerequisites", "前提条件");
        w("Installation", "安装"); w("Usage", "用法"); w("Examples", "示例");
        w("Troubleshooting", "问题排查"); w("FAQ", "常见问题");
        w("Reference", "参考"); w("API reference", "API 参考");
        w("Changelog", "更新日志"); w("Migration guide", "迁移指南");
        w("Best practices", "最佳实践"); w("Known issues", "已知问题");
        w("See also", "另请参阅"); w("Next steps", "后续步骤");
        w("On this page", "本页内容"); w("In this article", "本文内容");
        w("Note", "注意"); w("Warning", "警告"); w("Tip", "提示");
        w("Important", "重要"); w("Caution", "注意"); w("Docs", "文档");
        w("Documentation", "文档"); w("GitHub Docs", "GitHub 文档");
        w("Securing your account with two-factor authentication (2FA)",
                "使用双重身份验证（2FA）保护你的账户");
        w("Configuring two-factor authentication", "配置双重身份验证");
        w("About two-factor authentication", "关于双重身份验证");
        w("Supported browsers", "支持的浏览器"); w("Keyboard shortcuts", "键盘快捷键");
        w("Was this helpful?", "这有帮助吗？"); w("Edit this page", "编辑本页");
        w("Contribute", "参与贡献"); w("Table of contents", "目录");

        /* ---- Copilot / 首页（截图 17） ---- */
        w("Copilot", "编程助手 Copilot"); w("GitHub Copilot", "GitHub Copilot");
        w("Copilot Chat", "Copilot Chat"); w("Copilot Fusion", "Copilot Fusion");
        w("Let Copilot handle the models", "让 Copilot 来处理模型选择");
        w("Copilot Fusion selects or combines models to balance quality, speed, and cost for the task.",
                "Copilot Fusion 会为任务选择或组合模型，在质量、速度与成本之间取得平衡。");
        w("Models", "模型"); w("Model", "模型"); w("Model selection", "模型选择");
        w("Quality", "质量"); w("Speed", "速度"); w("Cost", "成本");
        w("Balance", "平衡"); w("Task", "任务"); w("Combine", "组合");
        w("Handle", "处理"); w("Try it free", "免费试用");
        w("See plans", "查看方案"); w("Compare plans", "比较方案");
        w("Enterprise", "企业版"); w("Free", "免费版"); w("Pro", "专业版");
        w("Team", "团队版"); w("Why GitHub?", "为什么选择 GitHub？");
        w("Let's build", "开始构建"); w("Start building", "开始构建");
        w("Where the world builds software", "全球开发者构建软件的地方");
        w("The complete developer platform", "完整的开发者平台");

        /* ---- 通用站点词（提高非 GitHub 页覆盖） ---- */
        w("Log in to continue", "登录后继续"); w("Create a free account", "创建免费账户");
        w("Already signed in", "已登录"); w("Session expired", "会话已过期");
        w("Something went wrong", "出了点问题"); w("Try refreshing the page", "请刷新页面重试");
        w("This page is unavailable", "此页面不可用"); w("Access denied", "访问被拒绝");
        w("Permission denied", "权限不足"); w("You don't have permission", "你没有权限");
        w("Sign in required", "需要登录"); w("Please sign in", "请先登录");
        w("No items", "暂无内容"); w("Nothing here", "这里什么都没有");
        w("Empty", "空"); w("Show more", "显示更多"); w("Show less", "收起");
        w("Load more", "加载更多"); w("View details", "查看详情");
        w("See documentation", "查看文档"); w("Go to top", "回到顶部");
        w("Copy link", "复制链接"); w("Link copied", "链接已复制");
        w("Saved", "已保存"); w("Changes saved", "更改已保存");
        w("Unsaved changes", "有未保存的更改"); w("Discard changes", "放弃更改");
        w("Are you sure?", "确定吗？"); w("This cannot be undone", "此操作无法撤销");
        w("Delete permanently", "永久删除"); w("Confirm deletion", "确认删除");
        w("Choose a file", "选择文件"); w("Drag and drop", "拖放上传");
        w("Browse files", "浏览文件"); w("Upload files", "上传文件");
        w("Search or jump to", "搜索或跳转到"); w("Type / to search", "输入 / 搜索");
        w("Skip to content", "跳到正文"); w("Toggle navigation", "切换导航");
        w("Light mode", "浅色模式"); w("Dark mode", "深色模式");
        w("Appearance", "外观"); w("Language", "语言"); w("Region", "地区");
        w("Notifications settings", "通知设置"); w("Email notifications", "邮件通知");
        w("Push notifications", "推送通知"); w("Weekly digest", "每周摘要");
    }

    /* ==================== 0.45：继续补「翻译不全」 ====================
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

    /* ==================== 0.46：截图导航菜单补齐 + 译法修正 ==================== */
    static {
        /* 抽屉主菜单：精确整句优先于 fullReplace，避免逐词直译 */
        w("All issues", "全部议题"); w("All pull requests", "全部拉取请求");
        w("All repositories", "全部仓库"); w("Top repositories", "常用仓库");
        w("My repositories", "我的仓库"); w("Your repositories", "你的仓库");
        w("Recent repositories", "最近访问的仓库");
        w("Starred repositories", "已加星标的仓库");
        w("MCP registry", "MCP 注册中心");
        w("Codespaces", "云端代码空间");
        w("Explore", "探索"); w("Marketplace", "应用市场");
        w("Discussions", "讨论"); w("Projects", "项目");
        w("Feed", "动态"); w("Home", "首页");
        w("Inbox", "收件箱"); w("Saved", "已保存"); w("Starred", "已加星标");

        /* 通知页 / 侧栏常见短句 */
        w("All notifications", "全部通知"); w("Unread", "未读");
        w("Mark all as read", "全部标为已读"); w("Mark as read", "标为已读");
        w("Mark as unread", "标为未读"); w("Done", "完成");
        w("Notifications", "通知"); w("You're all caught up", "已全部处理完毕");
        w("No new notifications", "没有新通知");
        w("Participating", "参与的"); w("All activity", "全部动态");
        w("Mentioned", "被提及"); w("Review requested", "请求审阅");
        w("Security alerts", "安全警报"); w("Dependencies", "依赖项");
        w("Watching", "正在关注"); w("Unwatch", "取消关注");

        /* 抽屉 / 账号区 */
        w("Your profile", "你的个人资料"); w("Your stars", "你的星标");
        w("Your organizations", "你的组织"); w("Your projects", "你的项目");
        w("Your sponsors", "你的赞助"); w("Upgrade", "升级");
        w("Set status", "设置状态"); w("Sign out", "退出登录");
        w("Switch account", "切换账号"); w("Add account", "添加账号");
        w("Appearance", "外观"); w("Settings", "设置");
        w("Help", "帮助"); w("Keyboard shortcuts", "键盘快捷键");
        w("Give feedback", "提供反馈"); w("New repository", "新建仓库");
        w("New gist", "新建 Gist"); w("New organization", "新建组织");
        w("Import repository", "导入仓库");
        w("Create a repository", "创建仓库");
        w("Search or jump to...", "搜索或跳转到…");
        w("Type / to search", "输入 / 进行搜索");
    }

    /** 功能词：fullReplace 时不必命中，其余实词必须全部命中 */
    private static final Set<String> STOP = new HashSet<String>(Arrays.asList(
        "a", "an", "the", "of", "to", "in", "on", "for", "and", "or", "your", "my",
        "is", "are", "was", "were", "be", "with", "from", "this", "that", "it",
        "not", "no", "do", "does", "did", "you", "we", "they", "i", "as", "at",
        "by", "if", "so", "up", "out", "all", "any", "can", "will", "would"
    ));
    private static final Pattern WORD = Pattern.compile("[A-Za-z][A-Za-z0-9'_-]*");

    public static int size() { return EN2ZH.size(); }
    public static int reverseSize() { return ZH2EN.size(); }
    public static boolean contains(String en) { return EN2ZH.containsKey(key(en)); }

    /** 精确整句 / 短语命中（英→中） */
    public static String lookup(String text, int dir) {
        String k = key(text);
        if (k.length() == 0) return null;
        return dir == Bilingual.ZH2EN ? ZH2EN.get(k) : EN2ZH.get(k);
    }

    /**
     * 短文本全词替换：**所有实词都认识才整句翻**，有一个不认识就返回 null。
     * 这是「完整覆盖」与「别翻得乱七八糟」之间的关键界线 ——
     * 绝不产生「设备 Verification 代码」那种半英半中。
     */
    public static String fullReplace(String text, int dir) {
        if (text == null) return null;
        String s = text.trim();
        if (s.length() == 0 || s.length() > 100) return null;
        // 0.45：含逗号 / 分号 / 冒号的是**多个短语**，不该由单个短语替换硬拼，
        // 交给 Bilingual 的分段翻译逐段查表并统一中文标点，避免
        // 「探索, 应用市场, 仓库.」这种中英标点混排。
        if (s.indexOf(',') >= 0 || s.indexOf(';') >= 0 || s.indexOf(':') >= 0
                || s.indexOf('，') >= 0 || s.indexOf('；') >= 0 || s.indexOf('：') >= 0)
            return null;
        Matcher m = WORD.matcher(s);
        int words = 0, content = 0, hits = 0;
        StringBuilder b = new StringBuilder();
        int last = 0;
        boolean any = false;
        while (m.find()) {
            words++;
            String w = m.group();
            String low = w.toLowerCase(Locale.US);
            if (STOP.contains(low)) continue;      // 功能词不要求命中，也保留原文
            content++;
            String zh = dir == Bilingual.ZH2EN ? null : EN2ZH.get(low);
            if (zh == null) return null;           // 有一个实词不认识 → 整句不翻
            hits++;
            b.append(s, last, m.start()).append(zh);
            last = m.end();
            any = true;
        }
        if (!any || content == 0 || words > 12 || content > 8) return null;
        b.append(s, last, s.length());
        String out = b.toString().trim().replaceAll("\\s{2,}", " ").trim();
        // 全词替换后仍可能残留大段英文（功能词），再过一次闸门
        if (dir == Bilingual.EN2ZH && TranslateQuality.hanRatio(out) < 0.5) return null;
        // 纯中文译文里单词之间残留的空格去掉（「未读 通知」→「未读通知」），
        // 但中英混排（GitHub 文档 / TOTP 应用）保留空格，别把专名粘连。
        if (dir == Bilingual.EN2ZH && TranslateQuality.hanRatio(out) > 0.72)
            out = out.replace(" ", "");
        return out;
    }

    /** 覆盖率统计：给一批文本，返回命中率（真跑，面板与单测用） */
    public static double coverage(String[] samples) {
        if (samples == null || samples.length == 0) return 0;
        int hit = 0;
        for (String s : samples) {
            if (s == null) continue;
            if (lookup(s, Bilingual.EN2ZH) != null || fullReplace(s, Bilingual.EN2ZH) != null
                    || DomainTerms.lookup(s, "github.com", "/") != null) hit++;
        }
        return (double) hit / samples.length;
    }

    /** 一批「之前没翻出来」的 GitHub 常见标签，供单测做覆盖率回归 */
    public static final String[] SAMPLE_LABELS = {
        "Explore", "Marketplace", "Repositories", "Stars", "Followers", "Following",
        "Overview", "Code", "Issues", "Pull requests", "Actions", "Projects", "Wiki",
        "Security", "Insights", "Discussions", "Packages", "Sponsors", "Gists",
        "Dashboard", "Trending", "Topics", "Watch", "Unwatch", "Fork", "Clone",
        "Branch", "Branches", "Tag", "Tags", "Release", "Releases", "Commit",
        "Commits", "Compare", "Blame", "History", "Contributors", "License",
        "New issue", "Open", "Closed", "Merged", "Draft", "Milestone", "Assignee",
        "Reviewers", "Comments", "Mark all as read", "Mute", "Unmute",
        "Participating", "Mentioned", "Security alert", "Getting started",
        "Prerequisites", "Installation", "Troubleshooting", "API reference",
        "Changelog", "Best practices", "On this page", "Table of contents",
        "Session expired", "Something went wrong", "Access denied",
        "Load more", "Show more", "Copy link", "Dark mode", "Appearance",
        "Email notifications", "Push notifications", "Personal access tokens",
        "SSH keys", "GPG keys", "Recovery codes", "Trust this device"
    };

    public static String note() {
        return "UI 词条 " + EN2ZH.size() + " 条（人工校对 · 全部干净中文）· 反向 "
             + ZH2EN.size() + " 条 · 动态数字模板 4 组；短文本要求所有实词都命中才整句翻，"
             + "不认识就保留原文，绝不半英半中。";
    }
    /* ==================== 0.50：GitHub Pages / Docs 文档页 ====================
       依据 pages.github.com 文档目录与 GitHub 官方文档页；
       人工校对的整句，天然过质量闸门，长句精确命中即可翻，不逐词拼接。 */
    static {
        w("GitHub Pages", "GitHub Pages");
        w("What is GitHub Pages?", "什么是 GitHub Pages？");
        w("Create a GitHub Pages site", "创建 GitHub Pages 站点");
        w("Set up a GitHub Pages site", "设置 GitHub Pages 站点");
        w("Learn about GitHub Pages", "了解 GitHub Pages");
        w("GitHub Pages limits", "GitHub Pages 限制");
        w("Using custom workflows", "使用自定义工作流");
        w("Configuring a publishing source", "配置发布源");
        w("Deleting a GitHub Pages site", "删除 GitHub Pages 站点");
        w("Unpublishing a Pages site", "取消发布 Pages 站点");
        w("Unpublish site", "取消发布站点");
        w("Creating a custom 404 page", "创建自定义 404 页面");
        w("Securing your site with HTTPS", "使用 HTTPS 保护站点");
        w("Using submodules with Pages", "将子模块与 Pages 一起使用");
        w("Troubleshooting 404 errors", "排查 404 错误");
        w("GitHub Pages and Jekyll", "GitHub Pages 和 Jekyll");
        w("Using Jekyll to create a site", "使用 Jekyll 创建站点");
        w("Testing your Jekyll site locally", "本地测试 Jekyll 站点");
        w("Adding content to your Pages site", "向 Pages 站点添加内容");
        w("Setting a Markdown processor", "设置 Markdown 处理器");
        w("Adding a theme to your Pages site", "为 Pages 站点添加主题");
        w("Jekyll build errors", "Jekyll 构建错误");
        w("Troubleshooting Jekyll errors", "排查 Jekyll 错误");
        w("About custom domains and GitHub Pages", "关于自定义域与 GitHub Pages");
        w("Managing a custom domain", "管理自定义域");
        w("Verifying your custom domain", "验证自定义域");
        w("Troubleshooting custom domains", "自定义域故障排查");
        w("GitHub Pages documentation", "GitHub Pages 文档");
        w("Quickstart", "快速入门");
        w("Articles", "文章");
        w("Category: All categories", "类别：所有类别");
        w("Skip to content", "跳到正文");
        w("Skip to main content", "跳到主要内容");
        w("Collapse sidebar", "折叠边栏");
        w("Expand sidebar", "展开侧边栏");
        w("Search or ask Copilot", "搜索或询问 Copilot");
        w("Back to top", "返回页首");
        w("Help and support", "帮助和支持");
        w("Was this doc helpful?", "此文档是否有帮助？");
        w("Still need help?", "仍需帮助？");
        w("Ask the GitHub community", "询问 GitHub 社区");
        w("Contact support", "联系支持人员");
        w("Expert services", "专家服务");
        w("Terms", "条款");
        w("Privacy", "隐私");
        w("Status", "状态");
        w("Pricing", "定价");
        w("Showing 1-9 of 24", "显示 24 项中的 1-9 项");
        w("Some content on this page may be machine translated or AI translated.",
                "此页面部分内容可能是机器翻译或 AI 翻译的内容。");
        w("GitHub Pages turns any GitHub repository into a live website - no separate hosting needed.",
                "GitHub Pages 将任何 GitHub 仓库转换为实时网站，无需单独托管。");
        w("Build and deployment", "构建与部署");
        w("Deploy from a branch", "从分支部署");
        w("Publishing source", "发布源");
        w("Custom domain", "自定义域");
        w("Enforce HTTPS", "强制使用 HTTPS");
        w("Your site is live at", "你的站点已上线于");
        w("Create a repository", "创建仓库");
        w("Create an index file", "创建 index.html 文件");
        w("Commit the file", "提交文件");
        w("Repository Settings", "仓库设置");
        w("Choose a theme", "选择主题");
        w("Start from scratch", "从零开始");
        w("Use a theme", "使用主题");
        w("This is not the web page you are looking for.", "这不是你要找的网页。");
    }

    /* ==================== 0.53：把「实际打开网页看到的英文」收进来 ====================
       之前 608 条主要是 UI 标签与 Pages 文档目录，GitHub 首页 / 仓库卡片 / 通用站点
       首页的营销短句与描述句一条都没有，长句又过不了质量闸门 → 整片保留原文。
       这里补的是**人工校对整句**（精确命中即放行，天然过闸门），以及拆得开的短语，
       不逐词 dump、不启发式拼句、不把中文页翻乱。 */
    static {
        // GitHub 首页能力栏
        w("Change is constant. GitHub keeps you ahead.", "变化常在，GitHub 让你始终领先。");
        w("Repository hosting, code review, and collaboration", "仓库托管、代码审查与协作");
        w("AI coding agent for tasks, projects, and automated work", "面向任务、项目与自动化工作的 AI 编程助手");
        w("CI/CD and automation", "持续集成 / 持续交付与自动化");
        w("Quality analysis, fixes, and enforcement", "质量分析、修复与规范执行");
        w("Vulnerability detection and response", "漏洞检测与响应");
        w("Secret scanning and leak prevention", "密钥扫描与泄露防护");
        w("Cloud development environments", "云端开发环境");
        w("public and open source repositories", "公共与开源仓库");
        w("800M public and open source repositories", "8 亿个公共与开源仓库");
        w("of the Fortune 100 uses GitHub", "的《财富》100 强企业使用 GitHub");
        w("90% of the Fortune 100 uses GitHub", "90% 的《财富》100 强企业使用 GitHub");
        w("Every project adds something new to the community.", "每个项目都为社区带来新的东西。");
        w("Explore what developers are building across GitHub", "探索开发者在 GitHub 上构建的项目");
        w("then create an account and contribute your own", "然后创建账户并贡献自己的作品");
        w("Every project adds something new to the community. Explore what developers are building across GitHub, then create an account and contribute your own.",
                "每个项目都为社区带来新的东西。探索开发者在 GitHub 上构建的项目，然后创建账户并贡献自己的作品。");

        // 仓库卡片描述（GitHub 首页真实可见文本）
        w("A library for efficient similarity search and clustering of dense vectors.",
                "用于稠密向量高效相似度检索与聚类的库。");
        w("web development for the rest of us", "面向所有人的 Web 开发");
        w("Robust Speech Recognition via Large-Scale Weak Supervision", "基于大规模弱监督的鲁棒语音识别");
        w("The AI Compute Platform for frontier teams.", "面向前沿团队的 AI 算力平台。");
        w("SkyPilot turns fragmented AI compute into one AI supercomputer", "SkyPilot 把分散的 AI 算力整合为一台 AI 超级计算机");
        w("Code-first platform for workflows, apps and AI agents", "面向工作流、应用与 AI 智能体的代码优先平台");
        w("on the fastest self-hostable orchestrator", "基于最快的自托管编排器");
        w("Open-source alternative to Lovable, Retool and n8n.", "Lovable、Retool 与 n8n 的开源替代方案。");
        w("The most popular, free and open-source Tailwind CSS component library",
                "最受欢迎、免费开源的 Tailwind CSS 组件库");
        w("GitHub’s official command line tool", "GitHub 官方命令行工具");
        w("GitHub's official command line tool", "GitHub 官方命令行工具");
        w("A curated list of Rust code and resources.", "精选 Rust 代码与资源清单。");
        w("Define and run multi-container applications with Docker", "用 Docker 定义并运行多容器应用");
        w("The Graphical Interface for your package managers", "面向包管理器的图形界面");
        w("An open-source Kubernetes security platform for your IDE, CI/CD pipelines, and clusters",
                "面向 IDE、CI/CD 流水线与集群的开源 Kubernetes 安全平台");
        w("New stars this week", "本周新增星标");
        w("new stars this week", "本周新增星标");

        // 通用站点首页 / 页脚 / 空态（此前只有一小半）
        w("View on GitHub", "在 GitHub 上查看");
        w("Star on GitHub", "在 GitHub 上加星标");
        w("Fork on GitHub", "在 GitHub 上派生");
        w("Report issue", "报告问题");
        w("Edit this page", "编辑此页");
        w("All rights reserved", "保留所有权利");
        w("All rights reserved.", "保留所有权利。");
        w("Powered by", "技术支持来自");
        w("Privacy policy", "隐私政策");
        w("Terms of service", "服务条款");
        w("Cookie policy", "Cookie 政策");
        w("Was this helpful?", "这有帮助吗？");
        w("Search documentation", "搜索文档");
        w("Select language", "选择语言");
        w("Latest release", "最新版本发布");
        w("View all repositories", "查看全部仓库");
        w("See all", "查看全部");
        w("Show more", "显示更多");
        w("Try again", "重试");
        w("No results", "没有结果");
        w("Something went wrong", "出了点问题");
        w("Please try again later", "请稍后重试");
        w("Sign in to continue", "登录以继续");
        w("Create a free account", "创建免费账户");
        w("Already have an account?", "已有账户？");
        w("Don't have an account?", "还没有账户？");
        w("Forgot your password?", "忘记密码？");
        w("By continuing, you agree to our Terms of Service and Privacy Policy.",
                "继续使用即表示你同意我们的服务条款与隐私政策。");
        w("We're sorry but disk-vue doesn't work properly without JavaScript enabled. Please enable it to continue.",
                "很抱歉，未启用 JavaScript 时 disk-vue 无法正常工作。请启用后继续。");
        w("Please enable JavaScript to continue.", "请启用 JavaScript 后继续。");
    }

    /** 动态数字句：N 个星标 / 本周新增 N 个星标 / N% 的财富 100 强…（0.53） */
    private static final Pattern P_NEW_STARS = Pattern.compile(
            "^(\\d[\\d,]*)\\s+new stars (this|last) week$", Pattern.CASE_INSENSITIVE);
    private static final Pattern P_STARS = Pattern.compile(
            "^(\\d[\\d,]*)\\s+stars?$", Pattern.CASE_INSENSITIVE);
    private static final Pattern P_FORTUNE = Pattern.compile(
            "^(\\d+)%\\s+of the Fortune 100 uses GitHub$", Pattern.CASE_INSENSITIVE);
    private static final Pattern P_REPOS = Pattern.compile(
            "^(\\d[\\d,]*)\\s+public and open source repositories$", Pattern.CASE_INSENSITIVE);

    public static String patternLookup(String text, int dir) {
        if (dir != Bilingual.EN2ZH || text == null) return null;
        String s = text.trim();
        Matcher m = P_NEW_STARS.matcher(s);
        if (m.matches()) return ("this".equalsIgnoreCase(m.group(2)) ? "本周新增 " : "上周新增 ")
                + m.group(1) + " 个星标";
        m = P_FORTUNE.matcher(s);
        if (m.matches()) return "《财富》100 强中有 " + m.group(1) + "% 使用 GitHub";
        m = P_REPOS.matcher(s);
        if (m.matches()) return m.group(1) + " 个公共与开源仓库";
        m = P_STARS.matcher(s);
        if (m.matches()) return m.group(1) + " 个星标";
        return null;
    }

}

