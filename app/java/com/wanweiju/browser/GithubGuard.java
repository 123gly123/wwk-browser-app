
package com.wanweiju.browser;

import java.net.InetAddress;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * 0.46：「优化 GitHub 打不开」「默认是自研 DNS，DNS 优化现在打开 GitHub 都属于黑灯瞎火」。
 *
 * 「黑灯瞎火」的字面根因是 showError 用 MATCH_PARENT + 不透明背景的整块 View
 * 盖住 WebView —— GitHub 一失败，页面一点都看不见，只剩一块纯色板。
 * 本类负责两件事：
 *   ① 给出**真诊断**（系统解析到什么 IP / 自研 DoH 缓存到什么 IP / 失败在哪个阶段），
 *      不再让用户对着一块空白猜；
 *   ② 提供轻量底部卡片（MainActivity 里画），不盖全屏、页面仍可见可滑。
 *
 * 不编造镜像域名、不假装「加速成功」、不改证书校验。
 */
public final class GithubGuard {
    private GithubGuard() {}

    public static boolean isGithub(String url) {
        if (url == null) return false;
        String u = url.toLowerCase(Locale.US);
        return u.contains("github.com") || u.contains("githubusercontent.com")
            || u.contains("githubassets.com") || u.contains("gist.github.com");
    }

    /** 裸域失败时给一次真实备选：github.com → www.github.com（不编造镜像） */
    public static String altUrl(String url) {
        if (url == null) return null;
        String u = url.trim();
        if (u.startsWith("https://github.com/"))
            return "https://www.github.com/" + u.substring("https://github.com/".length());
        if (u.equals("https://github.com") || u.equals("https://github.com/"))
            return "https://www.github.com/";
        if (u.startsWith("http://github.com/"))
            return "https://www.github.com/" + u.substring("http://github.com/".length());
        return null;
    }
    public static boolean hasAlt(String url) { return altUrl(url) != null; }

    /** 系统解析器实际给什么 IP（带 1.2s 上限，绝不卡 UI） */
    public static String systemIps(final String host) {
        if (host == null || host.length() == 0) return "—";
        final List<String> out = new ArrayList<String>();
        Thread th = new Thread(new Runnable() {
            public void run() {
                try {
                    InetAddress[] all = InetAddress.getAllByName(host);
                    for (InetAddress a : all) {
                        String ip = a.getHostAddress();
                        if (ip != null && ip.matches("\\d+\\.\\d+\\.\\d+\\.\\d+") && !out.contains(ip))
                            out.add(ip);
                    }
                } catch (Throwable ignore) {}
            }
        }, "wwj-gh-diag");
        th.setDaemon(true); th.start();
        try { th.join(1200); } catch (InterruptedException ignore) {}
        if (out.isEmpty()) return "未解析出 IPv4（或超时）";
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < Math.min(out.size(), 4); i++) {
            if (i > 0) b.append(" / ");
            b.append(out.get(i));
        }
        return b.toString();
    }

    /** 自研 DoH 缓存里有什么（只读，不触发解析、不联网） */
    public static String dohIps(String host) {
        if (host == null) return "—";
        Dns.Answer a = Dns.peek(host);
        if (a == null || a.ips.isEmpty()) return "本轮未拿到（失败结果不缓存，不判死域名）";
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < Math.min(a.ips.size(), 4); i++) {
            if (i > 0) b.append(" / ");
            b.append(a.ips.get(i));
        }
        return b.toString() + (a.system ? "（系统）" : "（自研 DoH）");
    }

    /** 失败在哪个阶段：按 Android WebView 错误码分类，不把连接问题甩给 DNS */
    public static String stage(int code, String desc) {
        String d = desc == null ? "" : desc.toLowerCase(Locale.US);
        if (code == -2 || d.contains("name_not_resolved") || d.contains("name not resolved"))
            return "解析阶段：域名没解析出来（这才是 DNS 问题）";
        if (d.contains("connection_aborted") || d.contains("connection_reset")
                || d.contains("connection_refused") || code == -6)
            return "连接阶段：TCP 已发起后被掐断/拒绝 —— 不是 DNS，换 DNS 也救不了";
        if (d.contains("timed_out") || d.contains("timed out") || code == -8)
            return "连接阶段：超时（跨境链路拥塞），不是解析失败";
        if (d.contains("ssl") || d.contains("certificate") || d.contains("handshake"))
            return "TLS 握手阶段：证书/协议被干扰，不是解析失败";
        return "加载阶段：错误码 " + code + "，解析到 IP 不等于连得上";
    }

    /** 0.51：超时时的可操作建议，全部如实，不承诺「已修复」 */
    public static boolean isTimeout(int code, String desc) {
        return WvErrors.isTimeout(code, desc);
    }

    public static String timeoutAdvice() {
        return "能做的：① 点「重试」或「稍后再试」；② 改试 www.github.com；"
             + "③ 换网络（WiFi / 移动数据）后再开；④ 用系统浏览器打开；"
             + "⑤ 菜单「网络状态」看自研 DNS 与系统解析结果。\n"
             + "做不到的：跨境链路本身的拥塞 / 阻断，App 无法消除；"
             + "自研 DNS 不再被误标成代理，也不会偷偷改走代发。";
    }

    public static String diagnose(String url, int code, String desc) {
        String host;
        try { host = Index.hostOfCompat(url); } catch (Throwable e) { host = ""; }
        return "系统解析：" + systemIps(host) + "\n"
             + "自研 DoH：" + dohIps(host) + "\n"
             + "判定：" + stage(code, desc) + "\n"
             + Dns.note();
    }

    public static String note() {
        return "GitHub 通道：失败只给底部轻量诊断卡，页面内容仍可见可滑；"
             + "自研 DNS 默认开但只做解析与诊断，主文档始终 WebView 直连；"
             + "裸域失败自动试 www.github.com 一次（真实域名，不编造镜像）。";
    }
}

