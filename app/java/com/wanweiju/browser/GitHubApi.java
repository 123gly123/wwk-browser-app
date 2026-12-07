
package com.wanweiju.browser;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;

/**
 * 0.50：可选的「令牌直连」主路径。
 *
 * 按版本需求调整（注释已中性化，不收录对话原文）
 * GitHub 改版 / SPA 渲染慢时确实容易失效。这里提供不依赖网页按钮的
 * 官方 REST API 直连：创建仓库、创建或更新文件、开启 Pages 都由 App
 * 在后台线程发请求完成。
 *
 * 依据 GitHub 官方 REST 文档：
 *   · POST /user/repos                         Create a repository for the authenticated user
 *   · GET  /repos/{o}/{r}/contents/{path}     取 sha（覆盖已有文件用）
 *   · PUT  /repos/{o}/{r}/contents/{path}     Create or update file contents
 *   · POST /repos/{o}/{r}/pages               Create a GitHub Pages site
 *   · PUT  /repos/{o}/{r}/pages               Update information about a GitHub Pages site
 *
 * 令牌只由调用方传入、只存本机（Prefs），本类不落盘、不打印、不上报。
 * 无令牌时调用方应退回网页全自动模式，不强行索要令牌。
 * 全程最小权限说明：细粒度令牌只需目标仓库的 Contents(读写) 与 Pages(读写)，
 * 创建仓库还需「创建仓库」权限；绝不需要删除仓库等权限。
 */
public final class GitHubApi {
    private GitHubApi() {}

    public static final String API = "https://api.github.com";
    public static final String VERSION = "2022-11-28";
    /** 0.143：默认仍是官方 API；本地 mock 回归时可覆盖，真机一行不改。
     *  注意：这只用于「上传 / 建仓 / Pages」写操作，0.139 起的爬虫零 API 不读这里。 */
    public static String apiBase = API;

    public interface Cb {
        void ok(String title, String body);
        void err(String title, String body);
    }

    /* ---------- 纯函数：URL / body 构造，JVM 可真跑，不发请求 ---------- */

    public static String createRepoBody(String name, String desc, boolean priv) {
        return "{\"name\":" + j(name)
             + ",\"description\":" + j(desc == null ? "" : desc)
             + ",\"private\":" + (priv ? "true" : "false")
             + ",\"auto_init\":true}";
    }

    /** auto_init=true 会自动建 README 与默认分支，后面才能直接传文件 */
    public static String createRepoUrl() { return apiBase + "/user/repos"; }

    public static String contentsPath(String owner, String repo, String path, String branch) {
        String p = path == null ? "index.html" : path.trim();
        StringBuilder b = new StringBuilder(apiBase + "/repos/")
                .append(seg(owner)).append("/").append(seg(repo))
                .append("/contents/");
        String[] parts = p.split("/");
        for (int i = 0; i < parts.length; i++) {
            if (i > 0) b.append("/");
            b.append(enc(parts[i]));
        }
        b.append("?ref=").append(enc(branch == null || branch.trim().length() == 0 ? "main" : branch.trim()));
        return b.toString();
    }

    public static String putFilePath(String owner, String repo, String path) {
        String p = path == null ? "index.html" : path.trim();
        StringBuilder b = new StringBuilder(apiBase + "/repos/")
                .append(seg(owner)).append("/").append(seg(repo)).append("/contents/");
        String[] parts = p.split("/");
        for (int i = 0; i < parts.length; i++) {
            if (i > 0) b.append("/");
            b.append(enc(parts[i]));
        }
        return b.toString();
    }

    public static String putFileBody(String message, String base64, String branch, String sha) {
        StringBuilder b = new StringBuilder("{\"message\":").append(j(message))
                .append(",\"content\":").append(j(base64))
                .append(",\"branch\":").append(j(branch == null || branch.trim().length() == 0 ? "main" : branch.trim()));
        if (sha != null && sha.trim().length() > 0) b.append(",\"sha\":").append(j(sha.trim()));
        return b.append("}").toString();
    }

    public static String pagesUrl(String owner, String repo) {
        return apiBase + "/repos/" + seg(owner) + "/" + seg(repo) + "/pages";
    }

    /** 从分支 main 的 /(root) 发布，依据「配置发布源」官方文档 */
    public static String pagesBody(String branch, String folder) {
        String br = branch == null || branch.trim().length() == 0 ? "main" : branch.trim();
        String fo = folder == null || folder.trim().length() == 0 ? "/" : folder.trim();
        return "{\"source\":{\"branch\":" + j(br) + ",\"path\":" + j(fo) + "}}";
    }

    /** 项目站点 https://OWNER.github.io/REPO/；用户站点仓库名 OWNER.github.io 时无子路径 */
    public static String siteUrl(String owner, String repo) {
        String o = seg(owner), r = seg(repo);
        if (o.length() == 0 || r.length() == 0) return "";
        if (r.equalsIgnoreCase(o + ".github.io")) return "https://" + o + ".github.io/";
        return "https://" + o + ".github.io/" + r + "/";
    }

    public static boolean looksToken(String s) {
        if (s == null) return false;
        String t = s.trim();
        return t.length() >= 20 && (t.startsWith("ghp_") || t.startsWith("github_pat_")
                || t.startsWith("gho_") || t.startsWith("ghs_"));
    }

    /* ---------- 网络层：后台线程调用，回调自行切主线程 ---------- */

    private static String req(String method, String url, String body, String token) throws Exception {
        HttpURLConnection c = null;
        InputStream in = null;
        try {
            c = (HttpURLConnection) new URL(url).openConnection();
            c.setRequestMethod(method);
            c.setConnectTimeout(12000);
            c.setReadTimeout(15000);
            c.setInstanceFollowRedirects(true);
            c.setRequestProperty("Accept", "application/vnd.github+json");
            c.setRequestProperty("X-GitHub-Api-Version", VERSION);
            c.setRequestProperty("User-Agent", "WanWeiJuBrowser/0.50");
            String tk = token == null ? "" : token.trim();
            if (tk.length() == 0)
                throw new Exception("HTTP 401 · 没带访问令牌（Bearer 为空），已提前拦下，不发空请求");
            c.setRequestProperty("Authorization", "Bearer " + tk);
            if (body != null) {
                c.setDoOutput(true);
                c.setRequestProperty("Content-Type", "application/json; charset=UTF-8");
                byte[] bs = body.getBytes("UTF-8");
                c.setFixedLengthStreamingMode(bs.length);
                OutputStream os = c.getOutputStream();
                os.write(bs); os.flush(); os.close();
            }
            int code = c.getResponseCode();
            in = (code >= 200 && code < 400) ? c.getInputStream() : c.getErrorStream();
            ByteArrayOutputStream bo = new ByteArrayOutputStream();
            if (in != null) {
                byte[] buf = new byte[4096]; int n;
                while ((n = in.read(buf)) > 0) bo.write(buf, 0, n);
            }
            String text = Util.decode(bo.toByteArray());
            if (code < 200 || code >= 400) {
                String msg = field(text, "message");
                throw new Exception("HTTP " + code + " · " + GitHubUpload.friendly(code, msg));
            }
            return text;
        } finally {
            if (in != null) try { in.close(); } catch (Throwable ignore) {}
            if (c != null) try { c.disconnect(); } catch (Throwable ignore) {}
        }
    }

    /** 创建仓库：POST /user/repos，auto_init 自动建 README 与 main */
    public static void createRepo(final String name, final String desc, final boolean priv,
                                  final String token, final Cb cb) {
        run(new Runnable() { public void run() {
            try {
                String r = req("POST", createRepoUrl(), createRepoBody(name, desc, priv), token);
                String full = field(r, "full_name"), url = field(r, "html_url");
                cb.ok("仓库已创建", "仓库：" + (full.length() > 0 ? full : name)
                        + "\n地址：" + (url.length() > 0 ? url : "https://github.com/" + name)
                        + "\n已自动建好 README 与默认分支，可以直接传文件。");
            } catch (Throwable e) { cb.err("创建仓库失败", friendly(e)); }
        }});
    }

    /**
     * 创建或更新文件：先取 sha（404 = 新建），再 PUT。
     * content 为原始字节，由本类 Base64，调用方不用懂编码。
     */
    public static void putFile(final String owner, final String repo, final String path,
                               final byte[] content, final String message, final String token,
                               final Cb cb) {
        run(new Runnable() { public void run() {
            try {
                byte[] bytes = content == null ? new byte[0] : content;
                String why = GitHubUpload.validate(token, owner, repo, path, bytes.length);
                if (why != null) { cb.err("不能上传", why); return; }
                String br = "main";
                String sha = "";
                try {
                    String g = req("GET", contentsPath(owner, repo, path, br), null, token);
                    sha = field(g, "sha");
                } catch (Throwable e) {
                    // 0.143：只把「文件不存在」当新建；401/403/网络异常一律透传真因，
                    // 旧版全吞掉，作者只看到一句「提交文件失败」却不知道是令牌没权限。
                    int c = HttpStatus.codeOf(e.getMessage() == null ? "" : e.getMessage());
                    if (c != 404) throw e;
                }
                String b64 = GitHubUpload.b64(bytes);
                String body = putFileBody(message == null || message.trim().length() == 0
                        ? "Add " + path + " via WanWeiJu Browser" : message.trim(), b64, br, sha);
                String r = req("PUT", putFilePath(owner, repo, path), body, token);
                String url = field(r, "html_url");
                cb.ok("文件已提交", (sha.length() > 0 ? "已覆盖更新：" : "已新建：") + path
                        + (url.length() > 0 ? "\n" + url : "")
                        + "\n不用点 Add file / Commit changes，仓库里已经有了。");
            } catch (Throwable e) { cb.err("提交文件失败", friendly(e)); }
        }});
    }

    /** 开启 Pages：POST 新建，已存在则 PUT 更新为 main / (root) */
    public static void enablePages(final String owner, final String repo, final String token, final Cb cb) {
        run(new Runnable() { public void run() {
            try {
                String body = pagesBody("main", "/");
                try {
                    req("POST", pagesUrl(owner, repo), body, token);
                } catch (Throwable first) {
                    req("PUT", pagesUrl(owner, repo), body, token);
                }
                cb.ok("Pages 已开启", "发布源：main / (root)\n站点地址："
                        + siteUrl(owner, repo)
                        + "\n首次部署可能要等 1–10 分钟；项目站点入口是根目录 index.html。");
            } catch (Throwable e) { cb.err("开启 Pages 失败", friendly(e)); }
        }});
    }

    private static void run(Runnable r) {
        Thread t = new Thread(r, "wwj-github-api");
        t.setDaemon(true); t.start();
    }

    private static String friendly(Throwable e) {
        String m = e == null ? "" : (e.getMessage() == null ? e.toString() : e.getMessage());
        int code = HttpStatus.codeOf(m);
        if (code > 0) {
            // 0.133：统一走 HttpStatus 精细人话，再补一句 GitHub 场景专属建议
            String s = HttpStatus.message(code);
            // 0.143：先给 GitHub 写文件场景的精准建议，再补旧口径的一句提示，不互相覆盖
            String extra = "\n" + GitHubUpload.friendly(code, "");
            if (code == 401) extra += "\n【GitHub 专属】令牌无效或已过期，请在设置里重新填。";
            else if (code == 403) extra += "\n【GitHub 专属】确认令牌有 Contents / Pages 写权限，或触发了 API 限流，稍后再试。";
            else if (code == 404) extra += "\n【GitHub 专属】检查用户名与仓库名，且令牌能访问该仓库。";
            else if (code == 422) extra += "\n【GitHub 专属】仓库名可能已存在或含非法字符。";
            return s + extra + "\n\n可退回「免令牌 · 网页全自动」模式。";
        }
        if (m.contains("401")) return "令牌无效或已过期（HTTP 401），请在设置里重新填。";
        if (m.contains("403")) return "没有权限或触发限流（HTTP 403）：确认令牌有 Contents / Pages 写权限，或稍后再试。";
        if (m.contains("404")) return "找不到仓库（HTTP 404）：检查用户名与仓库名，且令牌能访问该仓库。";
        if (m.contains("422")) return "参数被拒（HTTP 422）：仓库名可能已存在或含非法字符。";
        return m + "\n\n可退回「免令牌 · 网页全自动」模式，或在设置里检查令牌。";
    }

    /* ---------- 极简 JSON 助手（android.jar 无 org.json，避免依赖） ---------- */

    public static String field(String json, String key) {
        if (json == null) return "";
        String k = "\"" + key + "\"";
        int i = json.indexOf(k);
        if (i < 0) return "";
        int c = json.indexOf(':', i + k.length());
        if (c < 0) return "";
        int q = json.indexOf('"', c + 1);
        if (q < 0) return "";
        StringBuilder b = new StringBuilder();
        for (int p = q + 1; p < json.length(); p++) {
            char ch = json.charAt(p);
            if (ch == '"') break;
            if (ch == '\\' && p + 1 < json.length()) {
                char n = json.charAt(++p);
                if (n == 'n') b.append('\n'); else if (n == 't') b.append('\t');
                else if (n == 'r') b.append('\r'); else b.append(n);
            } else b.append(ch);
        }
        return b.toString();
    }

    public static String j(String s) {
        if (s == null) return "\"\"";
        StringBuilder b = new StringBuilder("\"");
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            switch (c) {
                case '"': b.append("\\\""); break;
                case '\\': b.append("\\\\"); break;
                case '\n': b.append("\\n"); break;
                case '\r': b.append("\\r"); break;
                case '\t': b.append("\\t"); break;
                default:
                    if (c < 0x20) b.append(String.format("\\u%04x", (int) c));
                    else b.append(c);
            }
        }
        return b.append("\"").toString();
    }

    private static String seg(String s) {
        if (s == null) return "";
        return s.trim().replaceAll("[^A-Za-z0-9._-]", "");
    }

    /** 0.140 修复：路径段编码。旧版用 URLEncoder，空格变 '+'，而 '+' 在 URL 路径里是字面加号，
     *  不是空格 —— 带空格的文件名（如 "my notes.md"）会 404。路径段必须用 %20。 */
    private static String enc(String s) {
        if (s == null) return "";
        try { return URLEncoder.encode(s, "UTF-8").replace("+", "%20"); }
        catch (Exception e) { return s.replace(" ", "%20"); }
    }

    public static String note() {
        return "令牌直连依据 GitHub 官方 REST API：POST /user/repos、"
             + "PUT /repos/{owner}/{repo}/contents/{path}、POST /repos/{owner}/{repo}/pages。"
             + "令牌只存本机、可一键清除；最小权限为 Contents(读写) + Pages(读写)。"
             + "0.143：菜单「⬆ GitHub 上传文件 / 令牌直连」是独立入口，"
             + "0.120 换成 HTML 小白教程时曾把上传入口一起下线，现已恢复。"
             + "无令牌时自动退回网页全自动模式，不强行索要。";
    }
}

