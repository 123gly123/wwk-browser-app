
package com.wanweiju.browser;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 0.95：Plus 档 —— Pro 之内的更高一档，不是付费墙，是「更激进的下载策略集合」。
 *
 * 层级（本版定稿）：
 *   普通模式   → 0.94 的流式写盘 + ≥16 MiB 自动多连接，不受任何总闸限制
 *   Pro        → 总闸（在普通设置 / 主菜单公共区），开后才出现 Pro 版设置
 *   Plus       → 总闸放在 **Pro 版设置页顶部**（只有开了 Pro 才进得来，不死锁），
 *                开 Plus 后本页才渲染下面 8 项；每项仍需 Pro + Plus 双判定。
 *
 * 目标口径：1.25 GiB = 1280 MiB = 1342177280 B。
 *   1 小时    = 3600 s → 372827 B/s（目标）
 *   1 小时 45 = 6300 s → 213044 B/s（硬保底线，低于它就会超过 1h45m）
 * 之前 2~4 小时对应 93~186 KiB/s，都在保底线以下。
 *
 * 纯 JVM 可测：所有数学与守门都不依赖 Context。
 */
public final class PlusConfig {
    private PlusConfig() {}

    public static final String PREF_PLUS = "plusEnabled";
    private static final String P = "plus_";

    private static volatile boolean enabled = false;
    private static final Map<String, Boolean> STATE = new ConcurrentHashMap<String, Boolean>();

    public static final String WARMUP     = "warmup";      // 冷启动错峰预热
    public static final String KEEPALIVE  = "keepalive";   // 下载期 WakeLock + WifiLock
    public static final String FLOOR      = "floor";       // 带宽保底看门狗
    public static final String CHECKPOINT = "checkpoint";  // 持久化检查点 + 资源身份校验
    public static final String MIRROR     = "mirror";      // 最快源优选 / 坏源摘除
    public static final String SESSION    = "session";     // 0-RTT 会话票据复用（由系统栈）
    public static final String ADAPTIVE   = "adaptive";    // 自适应段数 2→4→8→16
    public static final String STALL      = "stall";       // 慢段断开后从已写字节续传

    public static final String[] KEYS = { WARMUP, KEEPALIVE, FLOOR, CHECKPOINT,
            MIRROR, SESSION, ADAPTIVE, STALL };

    public static final long TARGET_SECONDS = 3600L;   // 1 小时
    public static final long MAX_SECONDS    = 6300L;   // 1 小时 45 分，硬线
    public static final long REF_SIZE       = 1280L * 1024 * 1024;  // 1.25 GiB = 1342177280 B
    public static final long STALL_MS      = 5000L;    // 单段 5 秒无数据判停滞
    public static final int  MAX_SEGMENTS  = 16;       // 与 aria2 每服务器 16 连接上限一致

    public static final class Item {
        public final String key, title, note, warn;
        Item(String k, String t, String n, String w) { key = k; title = t; note = n; warn = w; }
        public boolean hasWarn() { return warn != null && warn.length() > 0; }
    }

    public static final List<Item> ITEMS = new ArrayList<Item>();
    static {
        // 按约定：不会让其他正常功能变慢的项，一律不挂警告
        ITEMS.add(new Item(WARMUP, "🔥 冷启动错峰预热",
            "闲置 50 分钟后重开，不再让 16 条连接同时从 cwnd=10 慢启动。先错峰发 2 个 64 KiB 轻量 Range 把窗口拉起，再渐进放行分段。", ""));
        ITEMS.add(new Item(KEEPALIVE, "🔒 下载期防休眠",
            "下载期间持有 PARTIAL_WAKE_LOCK（带超时）与 WifiLock，防止息屏后系统 Doze 冻结后台线程。国产 ROM 仍需用户自行加电池白名单，界面给跳转引导。",
            "持续持锁会略微增加耗电，只在下载期间生效。"));
        ITEMS.add(new Item(FLOOR, "📉 带宽保底看门狗",
            "按 1.25 GiB / 1h45m 算出硬保底 213044 B/s，每 5 秒采样实测吞吐；低于线就加段 / 换源 / 断慢段，报告直接写「预计完成 · 是否达标」。", ""));
        ITEMS.add(new Item(CHECKPOINT, "💾 持久化检查点",
            "把每段进度与资源身份（ETag / Last-Modified / 总长）写进 .part.json。50 分钟后回来直接读清单续传，不重新探测、不从头下；身份不符宁可拒绝续传也不带病拼包。", ""));
        ITEMS.add(new Item(MIRROR, "🛰 最快源优选 / 坏源摘除",
            "多地址先小片探速，慢源降权，连续失败摘除；单源时自动跳过本项，不假装多源。",
            "多源探测会多开几条连接，同一时间开别的网页时可能稍慢。"));
        ITEMS.add(new Item(SESSION, "🎫 0-RTT 会话票据复用",
            "系统有 HttpEngine / Cronet 时复用 QUIC 会话票据；票据过期、节点切换或 UDP 被拦会静默回退 1-RTT，报告如实写明，不谎称走 QUIC。", ""));
        ITEMS.add(new Item(ADAPTIVE, "🧭 自适应段数",
            "起始 2 段，按实测吞吐渐进到 4 / 8 / 最多 16 段；段目标 8 MiB，不再用 128 KiB 小片（小片会触发服务端 503 Slow Down）。", ""));
        ITEMS.add(new Item(STALL, "✂ 慢段断开续传",
            "单段 5 秒无数据即断开，从该段已写字节发新 Range 续传，不整段重下；专治 99% 处一个慢段拖全场。", ""));
    }

    public static Item item(String key) {
        for (Item i : ITEMS) if (i.key.equals(key)) return i;
        return null;
    }
    public static List<Item> warnings() {
        List<Item> out = new ArrayList<Item>();
        for (Item i : ITEMS) if (i.hasWarn()) out.add(i);
        return out;
    }

    // ------------------------------ 数学 ------------------------------

    /** 完成 size 字节、不超过 seconds 秒所需的平均吞吐（向上取整，B/s） */
    public static long floorBps(long size, long seconds) {
        if (seconds <= 0) return 0;
        return (size + seconds - 1) / seconds;
    }
    public static long targetBps(long size) { return floorBps(size, TARGET_SECONDS); }
    public static long hardFloorBps(long size) { return floorBps(size, MAX_SECONDS); }

    /** 0.96 分档：< 1 GiB 要在 1 小时内下完；≥ 1 GiB 按 1 小时 45 分。 */
    public static final long GIB = 1024L * 1024 * 1024;   // 1 GiB = 1073741824 B
    public static long deadlineSeconds(long size) { return size < GIB ? 3600L : 6300L; }
    public static long deadlineBps(long size) { return floorBps(size, deadlineSeconds(size)); }
    public static boolean meetsDeadline(long size, double bps) { return bps >= (double) deadlineBps(size); }
    public static String planTextFor(long size) {
        return Util.size(size) + (size < GIB ? "（< 1 GiB）目标 1 小时（"
                    : "（≥ 1 GiB）目标 1 小时 45 分（")
             + Util.size(deadlineBps(size)) + "/s）";
    }
    /** 10 MB / 1 ms 的物理下限，用来如实说明做不到 */
    public static String instantNote(long size) {
        return size + " B / 1 ms = " + Util.size(size * 1000L) + "/s；"
             + "10 MiB 在 1 ms 内传完需要约 10 GiB/s，公网、Wi-Fi 与手机闪存都达不到。"
             + "本地缓存命中可以做到毫秒级「返回」，但那是复用已下过的文件，不是联网下载。";
    }
    public static long etaSeconds(long size, double bps) {
        return bps <= 0 ? -1 : (long) Math.ceil(size / bps);
    }
    public static boolean meetsFloor(long size, double bps) {
        return bps >= (double) hardFloorBps(size);
    }
    public static boolean meetsTarget(long size, double bps) {
        return bps >= (double) targetBps(size);
    }
    public static String hms(long sec) {
        if (sec < 0) return "无法估算";
        long h = sec / 3600, m = (sec % 3600) / 60, s = sec % 60;
        return h > 0 ? h + " 小时 " + m + " 分" : (m > 0 ? m + " 分 " + s + " 秒" : s + " 秒");
    }
    /** 一行目标口径，设置页 / 报告共用 */
    public static String planText(long size) {
        return Util.size(size) + " · 目标 " + hms(TARGET_SECONDS) + "（"
             + Util.size(targetBps(size)) + "/s） · 硬线 " + hms(MAX_SECONDS)
             + "（保底 " + Util.size(hardFloorBps(size)) + "/s）";
    }
    /** 该不该加段：实测没到目标且还有余量 */
    public static boolean needMoreSegments(double measured, long target, int cur, int max) {
        return measured > 0 && measured < (double) target && cur < Math.min(max, MAX_SEGMENTS);
    }
    /** 该不该断慢段重建 */
    public static boolean needRebuild(double measured, long floor) {
        return measured > 0 && measured < (double) floor;
    }
    /** 渐进序列：2 → 4 → 8 → 16 封顶 */
    public static int nextSegments(int cur, int max) {
        int n = cur <= 2 ? 4 : (cur <= 4 ? 8 : MAX_SEGMENTS);
        return Math.max(cur, Math.min(n, Math.min(max, MAX_SEGMENTS)));
    }
    /** 冷启动错峰：先只放 2 条，避免重连风暴 */
    public static int warmupSegments(int totalSegs) {
        return Math.max(1, Math.min(2, totalSegs));
    }

    // ------------------------------ 状态与守门 ------------------------------

    public static boolean enabled() { return enabled; }
    public static boolean enabled(android.content.Context c) {
        try { return Prefs.rawBool(c, PREF_PLUS, false); } catch (Throwable e) { return enabled; }
    }
    public static void setEnabled(android.content.Context c, boolean v) {
        enabled = v;
        try { Prefs.setRawBool(c, PREF_PLUS, v); } catch (Throwable ignore) {}
        if (!v) { for (String k : KEYS) STATE.put(k, false); return; }
        // 0.96：开启 Plus → Pro 总闸 + Pro 全部设置自动应用并持久化，不用用户再逐项勾。
        ProConfig.setEnabled(c, true);
        for (String k : ProConfig.KEYS) ProConfig.set(c, k, true);
        for (String k : KEYS) STATE.put(k, true);   // Plus 自身 8 项也默认全开
    }
    public static void setTestEnabled(boolean v) { enabled = v; }
    public static void setTest(String key, boolean v) { STATE.put(key, v); }
    public static boolean on(String key) { Boolean v = STATE.get(key); return v != null && v; }
    public static boolean on(android.content.Context c, String key) {
        try { return Prefs.rawBool(c, P + key, true); } catch (Throwable e) { return on(key); }
    }
    /** 双判定：没开 Pro，Plus 一律不生效 */
    public static boolean active(String key) { return enabled && on(key); }
    public static boolean activeAny() {
        if (!enabled) return false;
        for (String k : KEYS) if (on(k)) return true;
        return false;
    }
    public static void set(android.content.Context c, String key, boolean v) {
        STATE.put(key, v);
        try { Prefs.setRawBool(c, P + key, v); } catch (Throwable ignore) {}
    }
    public static void sync(android.content.Context c) {
        try {
            enabled = Prefs.rawBool(c, PREF_PLUS, false);
            for (String k : KEYS) STATE.put(k, Prefs.rawBool(c, P + k, true));
        } catch (Throwable ignore) {}
    }
    public static int activeCount() {
        int n = 0;
        for (String k : KEYS) if (active(k)) n++;
        return n;
    }
    public static String label() {
        return !enabled ? "Plus 版未开启"
             : "Plus 版已开启 · " + activeCount() + "/" + KEYS.length + " 项生效";
    }
}

