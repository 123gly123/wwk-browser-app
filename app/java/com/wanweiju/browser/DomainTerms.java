
package com.wanweiju.browser;

import java.util.Arrays;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * 0.41：按版本需求调整（注释已中性化，不收录对话原文）
 *
 * 词典里 model 有「模型; 模特儿; 模式; 典型」、cookie 有「家常小甜饼…」、
 * copilot 是「副驾驶员」、2FA 被拆成 2 + FA 查出一串「足球协会 / 战地救护车」。
 * 通用词库不知道当前是代码站，就会挑错义项。本类按域名定类型，
 * 代码/技术站一律用技术术语表覆写，多义项也按技术关键词挑选。
 *
 * 整句表覆盖用户六张截图里出现过的每一条（标准译文，不再逐词拼接）。
 * 纯 Java，JVM 可单测。
 */
public final class DomainTerms {
    private DomainTerms() {}

    public static final int GENERAL = 0, CODE = 1, DOCS = 2, SHOP = 3, SOCIAL = 4;

    private static final String[] CODE_HOSTS = {
        "github.com", "github.io", "gitlab.com", "bitbucket.org", "gitee.com",
        "stackoverflow.com", "stackexchange.com", "developer.mozilla.org", "mdn.io",
        "npmjs.com", "pypi.org", "readthedocs.io", "docs.python.org", "docs.oracle.com",
        "juejin.cn", "csdn.net", "cnblogs.com", "infoq.cn", "segmentfault.com",
        "apache.org", "w3.org", "react.dev", "vuejs.org", "nodejs.org", "go.dev",
        "rust-lang.org", "kotlinlang.org", "docker.com", "kubernetes.io",
        "huggingface.co", "vercel.com", "cloudflare.com", "sourceforge.net"
    };

    public static int kind(String host, String path) {
        String h = (host == null ? "" : host.toLowerCase(Locale.US));
        String p = (path == null ? "" : path.toLowerCase(Locale.US));
        for (String x : CODE_HOSTS)
            if (h.equals(x) || h.endsWith("." + x)) {
                if (h.startsWith("docs.") || p.startsWith("/zh") || p.startsWith("/en/docs")
                        || p.contains("/docs/") || p.contains("/documentation")) return DOCS;
                return CODE;
            }
        if (h.contains("taobao") || h.contains("jd.com") || h.contains("amazon")) return SHOP;
        if (h.contains("weibo") || h.contains("zhihu") || h.contains("douyin")
                || h.contains("xiaohongshu") || h.contains("bilibili")) return SOCIAL;
        return GENERAL;
    }
    public static boolean isTechnical(String host, String path) {
        int k = kind(host, path);
        return k == CODE || k == DOCS;
    }
    public static String kindName(int k) {
        switch (k) {
            case CODE: return "代码站";
            case DOCS: return "技术文档";
            case SHOP: return "购物站";
            case SOCIAL: return "社区站";
            default: return "通用网页";
        }
    }

    /* ============ 标准整句（截图六张逐条 + GitHub 常见页） ============ */
    private static final LinkedHashMap<String, String> SENT = new LinkedHashMap<String, String>();
    private static void s(String en, String zh) { SENT.put(key(en), zh); }
    static {
        // 设备验证 / session
        s("Device Verification code", "设备验证码");
        s("Verification code", "验证码");
        s("Verify", "验证");
        s("Having trouble verifying via email?", "无法通过邮箱验证？");
        s("Re-send the authentication code", "重新发送验证码");
        s("Re-send authentication code", "重新发送验证码");
        s("Try GitHub Mobile for simplified device verification",
                "使用 GitHub 移动版进行更简便的设备验证");
        s("If you'd like to require verification on every sign in,",
                "如果你希望每次登录都要求验证，");
        s("Check your email for a link to reset your password.",
                "查看邮件中的链接以重置密码。");
        s("If it doesn't appear within a few minutes, check your spam folder.",
                "如果几分钟内没有收到，请检查垃圾邮件文件夹。");
        s("Return to sign in", "返回登录");
        s("Contact GitHub Support", "联系 GitHub 支持");
        s("Manage cookies", "管理 Cookie");
        s("Do not share my personal information", "不共享我的个人信息");
        s("Terms", "条款"); s("Privacy", "隐私"); s("Docs", "文档");
        s("Password reset", "重置密码");
        // GitHub 首页 / Copilot
        s("Let Copilot handle the models", "让 Copilot 来处理模型选择");
        s("Copilot Fusion selects or combines models to balance quality, speed, and cost for the task.",
                "Copilot Fusion 会为任务选择或组合模型，在质量、速度与成本之间取得平衡。");
        // 通知页
        s("Notifications", "通知");
        s("Manage notifications", "管理通知");
        s("Inbox", "收件箱");
        s("Filter", "筛选");
        s("All", "全部"); s("Unread", "未读");
        s("Search notifications", "搜索通知");
        s("Sort by:", "排序方式："); s("Group by:", "分组方式：");
        s("Newest to oldest", "从新到旧"); s("Oldest to newest", "从旧到新");
        s("Date", "日期");
        s("Clear out the clutter.", "清理收件箱。");
        s("Get the most out of your new inbox by quickly and easily marking all of your previously read notifications as done.",
                "快速将之前已读的通知标记为完成，充分利用新收件箱。");
        s("Dismiss", "忽略"); s("Get started", "开始使用");
        // 2FA 文档（中文页不翻，但英文页这几句要标准）
        s("Securing your account with two-factor authentication (2FA)",
                "使用双重身份验证（2FA）保护你的账户");
        s("Configuring two-factor authentication", "配置双重身份验证");
        s("Use a TOTP app or configure 2FA via SMS.", "使用 TOTP 应用或通过短信配置双重身份验证。");
        s("After configuring 2FA with a TOTP app or via SMS, you can also add a security key as a backup 2FA method.",
                "使用 TOTP 应用或短信配置双重身份验证后，还可以添加安全密钥作为备用验证方式。");
        s("You can configure two-factor authentication on mobile or desktop.",
                "可以在移动版或桌面版上配置双重身份验证。");
        // 仓库通用
        s("There are no open issues in this repository.", "此仓库中没有待处理议题。");
        s("You can clone this repository to your local machine.", "你可以克隆此仓库到本地机器。");
        s("Click New pull request to compare changes across branches.",
                "点击「新建拉取请求」比较跨分支变更。");
        s("Sign in to GitHub", "登录 GitHub");
        s("Sign in", "登录");
        s("Forgot password?", "忘记密码？");
        s("Create an account", "创建账户");
        s("Username or email address", "用户名或邮箱地址");
    }

    /* ============ 技术术语：代码站优先于通用词典 ============ */
    private static final LinkedHashMap<String, String> TECH = new LinkedHashMap<String, String>();
    private static void t(String en, String zh) { TECH.put(en.toLowerCase(Locale.US), zh); }
    static {
        // 截图里翻坏的词
        t("2fa", "双重身份验证（2FA）");
        t("two-factor authentication", "双重身份验证");
        t("totp", "TOTP 应用");
        t("fa", "双重身份验证（2FA）");            // 不再拆成 2 + FA 查足球协会
        t("copilot", "Copilot");
        t("github copilot", "GitHub Copilot");
        t("copilot fusion", "Copilot Fusion");
        t("model", "模型"); t("models", "模型"); t("model's", "模型");
        t("cookie", "Cookie"); t("cookies", "Cookie");
        t("mobile", "移动版"); t("github mobile", "GitHub 移动版");
        t("verification", "验证"); t("verify", "验证"); t("verified", "已验证");
        t("authentication", "身份验证"); t("authentication code", "验证码");
        t("device verification", "设备验证");
        t("spam folder", "垃圾邮件文件夹"); t("spam", "垃圾邮件");
        t("code", "代码"); t("code review", "代码审查");
        t("reset", "重置"); t("sign in", "登录"); t("sign out", "退出登录");
        // 代码站多义项：一律挑技术义项
        t("repository", "仓库"); t("repo", "仓库");
        t("issue", "议题"); t("issues", "议题");
        t("pull request", "拉取请求"); t("pull requests", "拉取请求");
        t("commit", "提交"); t("commits", "提交");
        t("branch", "分支"); t("branches", "分支");
        t("fork", "派生仓库"); t("forks", "派生仓库");
        t("star", "加星标"); t("stars", "加星标");
        t("release", "版本发布"); t("releases", "版本发布");
        t("deploy", "部署"); t("deployment", "部署");
        t("merge", "合并"); t("clone", "克隆");
        t("push", "推送"); t("pull", "拉取");
        t("build", "构建"); t("builds", "构建");
        t("run", "运行"); t("runtime", "运行时");
        t("host", "托管"); t("tag", "标签");
        t("key", "密钥"); t("token", "令牌");
        t("session", "会话"); t("device", "设备");
        t("account", "账户"); t("support", "支持");
        t("docs", "文档"); t("terms", "条款"); t("privacy", "隐私");
        t("inbox", "收件箱"); t("unread", "未读"); t("filter", "筛选");
        t("notifications", "通知"); t("dismiss", "忽略");
        t("quality", "质量"); t("speed", "速度"); t("cost", "成本");
        t("task", "任务"); t("combine", "组合"); t("select", "选择");
        t("balance", "平衡"); t("handle", "处理"); t("simplified", "简化的");
        t("link", "链接"); t("require", "要求"); t("appear", "出现");
        t("notification", "通知"); t("read", "已读"); t("done", "完成");
    }

    /** 这些词交给术语表，不进通用词典（否则又会挑错义项） */
    private static final Set<String> RESERVED = new HashSet<String>(Arrays.asList(
        "fa", "2fa", "totp", "copilot", "cookie", "cookies", "model", "models",
        "mobile", "verification", "verify", "verified", "authentication",
        "code", "spam", "terms", "docs", "privacy", "support", "date",
        "inbox", "unread", "filter", "dismiss", "repository", "repo",
        "issue", "issues", "commit", "commits", "branch", "branches",
        "fork", "star", "release", "deploy", "merge", "clone", "push",
        "pull", "build", "run", "runtime", "host", "tag", "key", "token",
        "session", "device", "account", "quality", "speed", "cost",
        "task", "combine", "select", "balance", "handle", "simplified"
    ));
    public static boolean reserved(String en) {
        return en != null && RESERVED.contains(en.trim().toLowerCase(Locale.US));
    }

    /* ============ 多义项按站点类型挑选 ============ */
    private static final String[] TECH_HINT = {
        "模型", "代码", "程序", "数据", "网络", "软件", "系统", "设备", "文件",
        "服务", "接口", "命令", "编译", "构建", "运行", "浏览器", "服务器",
        "验证", "提交", "分支", "仓库", "脚本", "配置", "密钥", "令牌"
    };

    /**
     * 词典给出一串义项时，代码站挑最与技术相关的那个。
     * 例：model = "模型; 模特儿; 模式; 典型" → 代码站取「模型」。
     */
    public static String pick(String rawMeaning, int kind) {
        String clean = TranslateQuality.cleanMeaning(rawMeaning);
        if (clean.length() == 0) return "";
        if (kind != CODE && kind != DOCS) return clean;
        for (String part : rawMeaning.replace("\\n", " ").split("[;；,，]")) {
            String p = TranslateQuality.cleanMeaning(part);
            if (p.length() == 0) continue;
            for (String hint : TECH_HINT) if (p.contains(hint)) return p;
        }
        return clean;
    }

    /** 整句 / 整词查找；只在技术站生效，返回 null 表示交给常规引擎 */
    public static String lookup(String text, String host, String path) {
        if (text == null || !isTechnical(host, path)) return null;
        String k = key(text);
        String hit = SENT.get(k);
        if (hit != null) return hit;
        String plain = text.trim().toLowerCase(Locale.US);
        String w = TECH.get(plain);
        if (w != null) return w;
        // 单个缩写（2FA / TOTP）在句子里也要被术语表接管，不许逐词拆
        if (plain.equals("2fa") || plain.equals("fa")) return "双重身份验证（2FA）";
        // session 路径下 code 是验证码，不是代码
        if (plain.equals("code") && path != null && path.toLowerCase(Locale.US).contains("session"))
            return "验证码";
        // 0.43：议题 / PR 路径下 Open 是「待处理」不是「打开」。
        // 通用 UI 表给「打开」，代码站必须挑最和代码有关的那个义项
        // （用户 0.41 的明确要求），否则就是「翻译得乱七八糟」。
        String pp = path == null ? "" : path.toLowerCase(Locale.US);
        boolean issuePath = pp.contains("/issue") || pp.contains("/pull")
                || pp.contains("/notifications");
        if (issuePath) {
            if (plain.equals("open")) return "待处理";
            if (plain.equals("closed")) return "已关闭";
            if (plain.equals("merged")) return "已合并";
            if (plain.equals("draft")) return "草稿";
        }
        return null;
    }

    /**
     * 0.43：议题 / PR 页的状态词优先级**高于**人工整句表。
     * 0.29 的 UI 表里 "Open" 是「打开」，但 GitHub 议题页必须是「待处理」——
     * 用户 0.41 明确要「按网站类型挑最和代码有关的」，这属于同一条要求。
     */
    public static String statusWord(String text, String host, String path) {
        if (text == null || !isTechnical(host, path)) return null;
        String k = key(text);
        String pp = path == null ? "" : path.toLowerCase(Locale.US);
        if (!(pp.contains("/issue") || pp.contains("/pull") || pp.contains("/notifications")))
            return null;
        if (k.equals("open")) return "待处理";
        if (k.equals("closed")) return "已关闭";
        if (k.equals("merged")) return "已合并";
        if (k.equals("draft")) return "草稿";
        if (k.equals("reopened")) return "已重新打开";
        return null;
    }

    /** 逐词替换：全词命中术语表才换，避免把 models 拆成 model+s */
    public static String replaceWords(String text, String host, String path) {
        if (text == null || !isTechnical(host, path)) return text;
        StringBuilder b = new StringBuilder();
        java.util.regex.Matcher m = java.util.regex.Pattern
                .compile("[A-Za-z][A-Za-z0-9'_-]*").matcher(text);
        int last = 0;
        boolean changed = false;
        while (m.find()) {
            b.append(text, last, m.start());
            String w = m.group();
            String zh = TECH.get(w.toLowerCase(Locale.US));
            if (zh != null) { b.append(zh); changed = true; } else b.append(w);
            last = m.end();
        }
        b.append(text, last, text.length());
        return changed ? b.toString() : text;
    }

    private static String key(String s) {
        if (s == null) return "";
        return s.trim().toLowerCase(Locale.US)
                .replaceAll("\\s+", " ")
                .replaceAll("[.。!！?？,，;；:：]+$", "").trim();
    }

    public static int sentenceCount() { return SENT.size(); }
    public static int termCount() { return TECH.size(); }

    public static String note() {
        return "站点术语：" + kindName(CODE) + " / " + kindName(DOCS)
             + " 用技术义项（模型 / Cookie / 双重身份验证 / 验证码…），"
             + "整句表 " + SENT.size() + " 条、术语 " + TECH.size() + " 条；"
             + "通用站不套用，避免把普通网页也翻成代码腔。";
    }
}

