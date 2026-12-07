
package com.wanweiju.browser;

import android.content.Context;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * 0.69：开发者模式里的 DNS 调试。
 *
 * 两件事：
 *  ① DNS 缓存清除时间（缓存 TTL）：最少 1 毫秒，没有最长上限（long 顶到
 *     Long.MAX_VALUE，约 2.9 亿年）。填 0 / 留空 = 恢复默认（10 分钟，
 *     晚高峰 30 分钟）。这个数只影响「缓存条目多久算过期」，不是定时器，
 *     不会起后台线程周期性清缓存。
 *  ② 切换 DNS 上游：默认仍是四路 DoH + 系统解析并发；可单独切到
 *     Google 8.8.8.8 / 阿里 223.5.5.5 / 腾讯 119.29.29.29 / Cloudflare
 *     1.1.1.1 / 仅系统解析器 / 自定义 IPv4（按 Google DoH 模板）。
 *
 * 纯逻辑与持久化分离：JVM 单测直接调 parseTtl / validIpv4 / selectedIps，
 * 不用 Android Context；App 里 load / save 走 Prefs，跨进程重启不丢。
 *
 * 如实边界：切换上游只改自研 DNS 的解析来源，不改 WebView 主文档的直连、
 * 不改系统 DNS 设置、不装 VPN、不改证书校验；单上游失败时仍回退系统解析器。
 */
public final class DevDns {
    private DevDns() {}

    /** 最小 1 毫秒，没有最长上限（long 上限即上限） */
    public static final long MIN_TTL_MS = 1L;
    public static final long NO_MAX_TTL_MS = Long.MAX_VALUE;
    /** 0 = 不覆盖，走 Peak.dnsTtl() 的默认策略 */
    public static final long DEFAULT_SENTINEL = 0L;

    private static final String K_TTL = "devDnsTtlMs";
    private static final String K_PROV = "devDnsProvider";
    private static final String K_CUSTOM = "devDnsCustomIp";

    /** 上游选项：索引与 selectedIps() 一一对应 */
    public static final String[] PROVIDERS = {
        "默认：四路 DoH + 系统解析并发",
        "仅 Google 8.8.8.8（DoH）",
        "仅 阿里 223.5.5.5（DoH）",
        "仅 腾讯 119.29.29.29（DoH）",
        "仅 Cloudflare 1.1.1.1（DoH）",
        "仅系统解析器（不用 DoH）",
        "自定义 IPv4（按 Google DoH 模板）"
    };
    public static final int P_DEFAULT = 0, P_GOOGLE = 1, P_ALI = 2, P_TENCENT = 3,
            P_CLOUDFLARE = 4, P_SYSTEM_ONLY = 5, P_CUSTOM = 6;

    private static final String[] IPS = {
        "8.8.8.8", "223.5.5.5", "119.29.29.29", "1.1.1.1"
    };

    private static volatile long ttlMs = DEFAULT_SENTINEL;
    private static volatile int provider = P_DEFAULT;
    private static volatile String customIp = "";

    /* ------------------------------------------------------------ 纯逻辑 */

    /** 返回 >=1 的毫秒数；非法返回 -1。没有最长上限，Long.MAX_VALUE 也收。 */
    public static long parseTtl(String s) {
        if (s == null) return -1;
        String t = s.trim();
        if (t.length() == 0) return -1;
        try {
            long v = Long.parseLong(t);
            return v >= MIN_TTL_MS ? v : -1;
        } catch (Throwable e) { return -1; }
    }

    public static String ttlError() {
        return "请输入 ≥ 1 的毫秒数（纯数字）。没有最长上限；"
             + "填 0 或留空点「恢复默认」不使用调试值。";
    }

    public static boolean validIpv4(String s) {
        if (s == null) return false;
        String t = s.trim();
        String[] p = t.split("\\.", -1);
        if (p.length != 4) return false;
        for (String x : p) {
            if (x.length() == 0 || x.length() > 3) return false;
            for (int i = 0; i < x.length(); i++) if (x.charAt(i) < '0' || x.charAt(i) > '9') return false;
            try { if (Integer.parseInt(x) > 255) return false; } catch (Throwable e) { return false; }
        }
        return true;
    }

    /** 选中的上游 IP；空列表 = 用全部四路。系统解析器选项返回特殊标记。 */
    public static List<String> selectedIps() {
        List<String> out = new ArrayList<String>();
        switch (provider) {
            case P_GOOGLE:     out.add("8.8.8.8"); break;
            case P_ALI:        out.add("223.5.5.5"); break;
            case P_TENCENT:    out.add("119.29.29.29"); break;
            case P_CLOUDFLARE: out.add("1.1.1.1"); break;
            case P_CUSTOM:
                if (validIpv4(customIp)) out.add(customIp.trim());
                break;
            default: break;   // P_DEFAULT / P_SYSTEM_ONLY 由 Dns 自己决定
        }
        return out;
    }

    public static boolean systemOnly() { return provider == P_SYSTEM_ONLY; }
    public static boolean customMode() { return provider == P_CUSTOM; }
    public static String customIp() { return customIp; }
    public static int provider() { return provider; }
    public static long ttlMs() { return ttlMs; }
    public static boolean overridden() { return ttlMs >= MIN_TTL_MS; }

    /** 给 Dns.ttlOk() 用：0 表示不覆盖，交给默认策略 */
    public static long ttlOr(long fallback) { return overridden() ? ttlMs : fallback; }

    public static String describe() {
        String p = provider >= 0 && provider < PROVIDERS.length ? PROVIDERS[provider] : PROVIDERS[0];
        if (provider == P_CUSTOM) p += " · " + (validIpv4(customIp) ? customIp.trim() : "（未填合法 IP，仍走系统兜底）");
        return "DNS 调试：缓存清除时间 " + (overridden() ? ttlMs + " ms（调试值）" : "默认（10 分钟 / 晚高峰 30 分钟）")
             + "\n上游：" + p
             + "\n下限 1 ms，无最长上限；只改解析来源与缓存有效期，不改主文档直连与证书校验。";
    }

    /* ------------------------------------------------------------ 持久化 */

    public static void load(Context c) {
        if (c == null) return;
        try {
            String t = Prefs.raw(c, K_TTL, "0");
            long v = Long.parseLong(t.trim());
            ttlMs = v >= MIN_TTL_MS ? v : DEFAULT_SENTINEL;
        } catch (Throwable ignore) { ttlMs = DEFAULT_SENTINEL; }
        try { provider = Integer.parseInt(Prefs.raw(c, K_PROV, "0").trim()); }
        catch (Throwable ignore) { provider = P_DEFAULT; }
        if (provider < 0 || provider >= PROVIDERS.length) provider = P_DEFAULT;
        try { customIp = Prefs.raw(c, K_CUSTOM, ""); }
        catch (Throwable ignore) { customIp = ""; }
    }

    private static void save(Context c) {
        if (c == null) return;
        try {
            Prefs.setRaw(c, K_TTL, String.valueOf(ttlMs));
            Prefs.setRaw(c, K_PROV, String.valueOf(provider));
            Prefs.setRaw(c, K_CUSTOM, customIp == null ? "" : customIp);
        } catch (Throwable ignore) {}
    }

    public static void setTtl(Context c, long ms) {
        if (ms < MIN_TTL_MS) return;      // 不收 0 / 负数，恢复默认走 resetTtl
        ttlMs = ms; save(c);
    }
    public static void resetTtl(Context c) {
        ttlMs = DEFAULT_SENTINEL; save(c);
    }
    public static void setProvider(Context c, int p) {
        if (p < 0 || p >= PROVIDERS.length) return;
        provider = p; save(c);
    }
    public static void setCustomIp(Context c, String ip) {
        if (!validIpv4(ip)) return;
        customIp = ip.trim(); provider = P_CUSTOM; save(c);
    }

    /** JVM 单测用：直接摆状态，不碰 Prefs */
    public static void testState(long ttl, int p, String ip) {
        ttlMs = ttl >= MIN_TTL_MS ? ttl : DEFAULT_SENTINEL;
        provider = p >= 0 && p < PROVIDERS.length ? p : P_DEFAULT;
        customIp = ip == null ? "" : ip;
    }

    public static String allIpsLabel() {
        StringBuilder b = new StringBuilder();
        for (String s : IPS) { if (b.length() > 0) b.append(" / "); b.append(s); }
        return b.toString();   // 不用 String.join：Android 旧版没有这个 API
    }
}

