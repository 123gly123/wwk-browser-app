package com.wanweiju.browser;

/**
 * 0.143：GitHub **上传文件**的准入检查与错误人话（纯 Java，JVM 可真跑）。
 *
 * 0.120 把菜单里的「GitHub 小白助手」换成「HTML 小白教程」时，
 * `tokenDialog()` / `pagesDialog()` / `publishSiteDialog()` 三个对话框
 * 全成了零调用的死代码 —— 底层 `GitHubApi.putFile()` 链路完好，
 * 但作者从菜单根本进不去，表现就是「GitHub 无法上传文件」。
 * 0.143 在菜单追加独立入口恢复它们，本类负责把「为什么传不上去」讲清楚。
 *
 * 如实边界：写操作（PUT /repos/.../contents/...）必须走 REST API 且带令牌，
 * 纯 GET 爬虫（0.139 起全链路不请求 api.github.com）做不到写，两者互不冲突。
 * 本类不发请求、不落盘、不打印令牌。
 */
public final class GitHubUpload {
    private GitHubUpload() {}

    public static final long MAX_BYTES = 2L * 1024 * 1024;   // 令牌直连 / 助手口径
    /** 0.144：GitHub 网页端官方单文件上限 25 MiB，网页上传回灌按这个走。 */
    public static final long WEB_MAX_BYTES = 25L * 1024 * 1024;
    /** Base64 分段回灌：单块 256 KiB，超过 512 KiB 的 Base64 就分块，避免一次巨串注入。 */
    public static final int CHUNK = 256 * 1024;
    public static final int CHUNK_THRESHOLD = 512 * 1024;

    /** 上传前检查；返回 null 表示可以发，否则是给作者看的第一句人话。 */
    public static String validate(String token, String owner, String repo, String path, long len) {
        String t = token == null ? "" : token.trim();
        if (t.length() == 0)
            return "没填访问令牌。GitHub 写文件必须带令牌；纯爬虫只能读（GET），不能写。"
                 + "\n去「⬆ GitHub 上传文件 / 令牌直连」填 ghp_ / github_pat_ 开头的令牌。";
        if (!GitHubApi.looksToken(t))
            return "这串不像 GitHub 访问令牌（通常是 ghp_ / github_pat_ 开头）。"
                 + "\n已保存也会走免令牌网页模式；请在令牌框重新填一次。";
        if (!ownerOk(owner)) return "用户名不对：只允许字母 / 数字 / 连字符，且 ≤39 字符。";
        if (!repoOk(repo))  return "仓库名不对：只允许字母 / 数字 / . / _ / -，不能为空。";
        String p = path == null ? "" : path.trim();
        if (p.length() == 0) return "文件路径为空。填 index.html 或 docs/a.txt 这样的相对路径。";
        if (p.startsWith("/") || p.contains("..") || p.contains("\\") || p.endsWith("/"))
            return "文件路径不合法：" + p + "\n只能是仓库内的相对路径，不能 .. 回上一级、不能反斜杠、不能以 / 开头。";
        if (len < 0) return "读不到文件大小，换一个文件再试。";
        if (len > MAX_BYTES)
            return "文件超过 2 MiB（" + len + " B）。助手这条链路不收大文件；"
                 + "\n可以先转成 TXT / 拆小，或用网页版 GitHub 上传。";
        return null;
    }

    public static boolean ownerOk(String s) {
        return s != null && s.length() > 0 && s.length() <= 39
            && s.matches("[A-Za-z0-9](?:[A-Za-z0-9-]{0,37}[A-Za-z0-9])?");
    }
    public static boolean repoOk(String s) {
        return s != null && s.length() > 0 && s.length() <= 100 && s.matches("[A-Za-z0-9._-]+");
    }

    /** 按 GitHub 写文件场景把 HTTP 码翻成能动手的建议，不再只甩「提交文件失败」。 */
    public static String friendly(int code, String serverMsg) {
        String extra = serverMsg == null ? "" : serverMsg.trim();
        String tail = extra.length() > 0 ? "\n服务器原话：" + extra : "";
        switch (code) {
            case 401:
                return "HTTP 401 · 令牌没被接受。" + tail
                    + "\n【GitHub 上传】令牌过期、复制少了字符、或压根没填。"
                    + "去令牌框重新粘贴一次（不要带空格），保存后再传。";
            case 403:
                return "HTTP 403 · 没有写权限，或触发了频率保护。" + tail
                    + "\n【GitHub 上传】细粒度令牌要把「目标仓库」选对并给 Contents(读写)；"
                    + "classic 令牌要勾 repo。组织仓库可能还要管理员放行 SSO。";
            case 404:
                return "HTTP 404 · 仓库不存在，或这个令牌看不到它。" + tail
                    + "\n【GitHub 上传】核对用户名 / 仓库名；私有仓库要令牌有权限。"
                    + "注意：新建文件时 GET 取 sha 返回 404 是正常的，App 会自动当新文件继续。";
            case 409:
                return "HTTP 409 · 提交冲突。" + tail
                    + "\n【GitHub 上传】仓库刚被别处改过，等几秒重试一次即可。";
            case 422:
                return "HTTP 422 · 参数不被接受。" + tail
                    + "\n【GitHub 上传】多半是分支名不对（App 固定用 main）或 sha 已过期；"
                    + "仓库默认分支是 master 时先改成 main，或重新取一次文件再传。";
            case 429:
                return "HTTP 429 · 请求太频繁。" + tail
                    + "\n【GitHub 上传】等一会儿再传，不要连点。";
            case 0:
                return "连不上 GitHub（网络 / DNS / 超时），不是令牌问题。"
                    + "\n换个网络再试；沙盒环境对 GitHub 域名本来就是 403。";
            default:
                if (code >= 500) return "HTTP " + code + " · GitHub 服务端暂时故障，晚点重试。" + tail;
                return "HTTP " + code + " · 提交被拒。" + tail;
        }
    }

    public static String note() {
        return "**写文件必须走 REST API + 令牌**：PUT /repos/{owner}/{repo}/contents/{path} 是写操作，"
             + "纯 GET 爬虫（0.139 起全链路不请求 api.github.com）只能读、不能写，两者互不冲突。\n"
             + "免令牌网页全自动需要作者已在 App 内登录 GitHub 且对仓库有写权限；"
             + "令牌直连把文件 Base64 后直接提交，不打开网页。\n"
             + "令牌只存本机、可一键清除；最小权限 Contents(读写)，建仓另需「创建仓库」权限。";
    }

    /** 自研 Base64（去掉 android.util.Base64 依赖，让整条上传链路 JVM 可真跑）。 */
    public static String b64(byte[] in) {
        final String T = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/";
        StringBuilder sb = new StringBuilder((in.length + 2) / 3 * 4);
        for (int i = 0; i < in.length; i += 3) {
            int a = in[i] & 255;
            int b = (i + 1 < in.length) ? (in[i + 1] & 255) : 0;
            int c = (i + 2 < in.length) ? (in[i + 2] & 255) : 0;
            int n = (a << 16) | (b << 8) | c;
            sb.append(T.charAt((n >>> 18) & 63)).append(T.charAt((n >>> 12) & 63));
            sb.append(i + 1 < in.length ? T.charAt((n >>> 6) & 63) : '=');
            sb.append(i + 2 < in.length ? T.charAt(n & 63) : '=');
        }
        return sb.toString();
    }
}
