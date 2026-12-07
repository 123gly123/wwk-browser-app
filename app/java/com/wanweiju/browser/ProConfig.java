
package com.wanweiju.browser;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 0.92：Pro 版总闸与加速项。
 *
 * 死结怎么解：**「开启 Pro 版」这个总开关不在 Pro 版设置里**。
 * 它在普通「设置」顶部和主菜单里各放一个（公共区），没开 Pro 的人点它就能开；
 * 开启之后，设置页和菜单才「长出来」Pro 版设置入口。未开启时入口不渲染、不可见，
 * 直接调起 ProSettingsActivity 也会被守门拦回去。
 *
 * 所有加速项都是「总闸 + 本项开关」双判定：没开 Pro，任何一项都不生效。
 * 纯 Java 状态 + Prefs 持久化，JVM 无 Context 也能真跑。
 */
public final class ProConfig {
    private ProConfig() {}

    public static final String PREF_PRO = "proEnabled";
    private static final String P = "pro_";

    private static volatile boolean enabled = false;
    private static final Map<String, Boolean> STATE = new ConcurrentHashMap<String, Boolean>();

    /** 六项：三项下载加速 + 三项网页/网络加速，全部有实际接入点，没有摆设开关 */
    public static final String WEB_CACHE  = "webCache";    // 网页分级缓存
    public static final String DNS_CACHE  = "dnsCache";    // DNS 缓存 20 分钟
    public static final String PREFETCH   = "prefetch";    // 同域预取更积极
    public static final String RANGE_DL   = "rangeDownload"; // 多连接分段下载
    public static final String H3_BOOST   = "h3Boost";     // HTTP/3 源提权 + 系统栈 0-RTT
    public static final String DELTA_UPD  = "deltaUpdate"; // 差分包增量更新
    /** 0.95 新增两项：下载域名预解析复用 / 网页停滞看门狗更灵敏 */
    public static final String DNS_PRE    = "dnsPre";      // 下载域名 DNS 结果复用 60 分钟
    public static final String WATCHDOG   = "watchdog";    // 进度停滞看门狗 1.6s → 1.2s

    public static final String[] KEYS = { WEB_CACHE, DNS_CACHE, PREFETCH, RANGE_DL,
            H3_BOOST, DELTA_UPD, DNS_PRE, WATCHDOG };

    /** 每项：标题 / 说明 / 是否可能让其他正常功能变慢 / 只有变慢才给的小警告 */
    public static final class Item {
        public final String key, title, note, warn;
        Item(String k, String t, String n, String w) { key = k; title = t; note = n; warn = w; }
        public boolean hasWarn() { return warn != null && warn.length() > 0; }
    }

    public static final List<Item> ITEMS = new ArrayList<Item>();
    static {
        // 以下四项不抢并发、不拖慢别的页面，按约定**不加警告**，说明里如实写清副作用即可
        ITEMS.add(new Item(WEB_CACHE, "⚡ 网页加速 · 分级缓存",
            "页面缓存从原来的几分钟提高：Windy / 气象类 30 分钟、GitHub 10 分钟、其他网站按现有自适应策略「合理使用」。"
          + "长缓存只省重复下载；站点内容更新后可能短暂看到旧结果，手动刷新即可。", ""));
        ITEMS.add(new Item(DNS_CACHE, "🌐 DNS 缓存提高到 20 分钟",
            "解析结果缓存从 10 分钟提到 20 分钟，且不低于现有晚高峰自适应值。"
          + "站点换 IP 后可能短暂沿用旧 IP，刷新或等过期即可。", ""));
        ITEMS.add(new Item(H3_BOOST, "🛰 HTTP/3 源提权 + 0-RTT",
            "下载时给通告 Alt-Svc h3 的源多分几片；系统有 HttpEngine/Cronet 时由协议栈走 QUIC，"
          + "0-RTT 会话复用由栈自动启用。没有该栈就如实回退，不谎称走 QUIC。", ""));
        ITEMS.add(new Item(DELTA_UPD, "🧩 差分包增量更新",
            "旧文件里哈希相同的块本地复用，只下变化块；旧包不匹配自动退回全量。"
          + "压缩容器实测复用率 0%，生成脚本低于 5% 直接拒发。", ""));

        // 这两项会多占连接 / 带宽，确实可能让同一时间的普通网页稍慢 → 只给这两项挂**小**警告
        ITEMS.add(new Item(RANGE_DL, "⚡ 多连接分段下载（0.94 起）",
            "≥16 MiB 自动按 8 MiB 切连续大段、最多 16 条连接，流式写盘不占内存、段级断点续传、整包 SHA-256 校验。"
          + "已弃用 0.91 的 128 KiB 小片（实测触发服务端 503 且慢 5–16 倍）。16 MiB 以下仍单连接。",
            "多连接会多占几条连接，同一时间还在开别的网页时可能稍慢。"));
        ITEMS.add(new Item(DNS_PRE, "🧭 下载域名预解析复用",
            "大文件下载前先解析并记住下载域名 60 分钟，闲置 50 分钟后回来不再重新解析、不再等 DNS 冷启动。", ""));
        ITEMS.add(new Item(WATCHDOG, "⏱ 进度停滞看门狗",
            "网页 / 下载进度停滞判定从 1.6 秒收紧到 1.2 秒；进度在涨就不打断，只有真停滞才清 DNS 直连重载。", ""));
        ITEMS.add(new Item(PREFETCH, "🔗 同域预取更积极",
            "可预取的同域链接从 8 条放宽到 16 条，重复访问少等一次首包。",
            "后台预取会多开一点连接；页面正在加载时会自动让路，网络很差时可能稍慢。"));
    }

    public static Item item(String key) {
        for (Item i : ITEMS) if (i.key.equals(key)) return i;
        return null;
    }
    /** 只返回真正可能拖慢其他功能的项 —— 没有就不加警告 */
    public static List<Item> warnings() {
        List<Item> out = new ArrayList<Item>();
        for (Item i : ITEMS) if (i.hasWarn()) out.add(i);
        return out;
    }
    public static String warnOf(String key) {
        Item i = item(key);
        return i == null ? "" : i.warn;
    }

    // ------------------------------ 状态 ------------------------------

    /** 0.96：Plus 是更高一档，开启 Plus 即视为 Pro 全开（用户不用再逐项勾）。 */
    public static boolean enabled() { return enabled || PlusConfig.enabled(); }
    public static boolean enabled(android.content.Context c) {
        try { return Prefs.rawBool(c, PREF_PRO, false); } catch (Throwable e) { return enabled; }
    }
    public static void setEnabled(android.content.Context c, boolean v) {
        enabled = v;
        try { Prefs.setRawBool(c, PREF_PRO, v); } catch (Throwable ignore) {}
        if (!v) for (String k : KEYS) STATE.put(k, false);   // 关总闸，效果立即全停
    }
    /** 供 JVM 与启动同步：直接设内存态 */
    public static void setTestEnabled(boolean v) { enabled = v; }
    public static void setTest(String key, boolean v) { STATE.put(key, v); }

    public static boolean on(String key) {
        Boolean v = STATE.get(key);
        return v != null && v;
    }
    public static boolean on(android.content.Context c, String key) {
        try { return Prefs.rawBool(c, P + key, true); } catch (Throwable e) { return on(key); }
    }
    /** 双判定：没开 Pro，一律不生效 */
    /** 0.96：Plus 开启后，Pro 的每一项都强制生效。 */
    public static boolean active(String key) {
        if (PlusConfig.enabled()) return true;
        return enabled && on(key);
    }
    public static void set(android.content.Context c, String key, boolean v) {
        STATE.put(key, v);
        try { Prefs.setRawBool(c, P + key, v); } catch (Throwable ignore) {}
    }
    /** 启动时把 Prefs 灌进内存态，供无 Context 的静态层（Dns / FastRender）读 */
    public static void sync(android.content.Context c) {
        try {
            enabled = Prefs.rawBool(c, PREF_PRO, false);
            for (String k : KEYS) STATE.put(k, Prefs.rawBool(c, P + k, true));
        } catch (Throwable ignore) {}
    }

    // ------------------------------ 实际生效点 ------------------------------

    /** DNS：20 分钟，但不低于现有自适应值（不退化）。未开返回 0 = 走原逻辑 */
    public static long dnsTtlBoost() {
        if (!active(DNS_CACHE)) return 0L;
        long base = 20 * 60 * 1000L;
        try { return Math.max(base, Peak.dnsTtl()); } catch (Throwable e) { return base; }
    }

    /** 页面缓存分级：Windy 30 / GitHub 10 / 其他走自适应「合理使用」。未开返回 0 */
    public static long pageTtlMs(String url) {
        if (!active(WEB_CACHE)) return 0L;
        String u = url == null ? "" : url.toLowerCase(Locale.US);
        if (u.contains("windy") || u.contains("ventusky") || u.contains("zoom.earth")
                || u.contains("earth.google") || u.contains("meteologix"))
            return 30 * 60 * 1000L;
        if (u.contains("github") || u.contains("gitee") || u.contains("gitlab"))
            return 10 * 60 * 1000L;
        try { return Peak.pageCacheTtl(); } catch (Throwable e) { return 5 * 60 * 1000L; }
    }

    /** 预取条数：Pro 开且该项开 → 16，否则保持 8 */
    public static int prefetchMax() { return active(PREFETCH) ? 16 : 8; }

    /** 0.95：下载域名 DNS 结果复用时长（毫秒），未开返回 0 = 走原逻辑 */
    public static long dnsPreTtlMs() { return active(DNS_PRE) ? 60 * 60 * 1000L : 0L; }

    /** 0.95：进度停滞看门狗毫秒，未开保持 0.94 的 1600 ms */
    public static long watchdogMs() { return active(WATCHDOG) ? 1200L : 1600L; }

    /** 下载引擎的三项能力帽。JVM 未 sync 时全开，保证引擎本身可独立测试 */
    public static final class Caps {
        public final boolean range, h3, delta;
        Caps(boolean r, boolean h, boolean d) { range = r; h3 = h; delta = d; }
        public static final Caps ALL = new Caps(true, true, true);
    }
    private static volatile boolean synced = false;
    public static void markSynced() { synced = true; }
    public static Caps caps() {
        if (!synced) return Caps.ALL;
        return new Caps(active(RANGE_DL), active(H3_BOOST), active(DELTA_UPD));
    }

    /** 一句话给设置页 / 菜单显示状态 */
    public static String label() {
        return enabled ? "Pro 版已开启 · " + activeCount() + "/" + KEYS.length + " 项加速生效"
                       : "Pro 版未开启";
    }
    public static int activeCount() {
        int n = 0;
        for (String k : KEYS) if (active(k)) n++;
        return n;
    }
}

