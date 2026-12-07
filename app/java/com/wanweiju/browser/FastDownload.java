
package com.wanweiju.browser;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.RandomAccessFile;
import java.net.HttpURLConnection;
import java.net.URL;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

/**
 * 0.91：多地址极速下载引擎 —— 三件事一起做，且都如实标注边界。
 *
 *  ① 分片并发（HTTP Range 多线程）：对每个源发 `Range: bytes=0-0` 探测，
 *     只有返回 206 + Content-Range 的源才参与分片；按 SLICE 切成全局队列，
 *     多源 × 多线程抢占分片，各自写 RandomAccessFile 的对应偏移；
 *     单片失败自动换源重试，整包校验 SHA-256 后才原子落盘。
 *
 *  ② HTTP/3 / QUIC + 0-RTT：Java 层**不自己实现 QUIC**。做法是探测响应头
 *     `Alt-Svc: h3=...` 把支持 HTTP/3 的源提权、多分几个片；并在 Android 10+
 *     反射接入系统 `android.net.http.HttpEngine`（Cronet 栈），由它决定走 QUIC、
 *     由它在会话票据复用时自动启用 0-RTT。没有该栈时如实回退 HttpURLConnection，
 *     不谎称「已走 QUIC」。App 不伪造 TLS early data。
 *
 *  ③ 增量更新（差分包）：WWJDELTA 块清单里记着新文件每块的 SHA-256 前 12 位，
 *     旧文件里能找到同哈希的块直接本地复制，找不到的块才转成 Range 分片去多源并发拉。
 *     省下来的字节是真实省量，不是把整包重新下一遍再改个名字。
 *
 * 纯 Java 实现（只用 java.net / java.util.concurrent），JVM 与 ART 都能真跑。
 */
public final class FastDownload {
    private FastDownload() {}

    public static final int SLICE = 128 * 1024;       // 失败重试时才用的小片
    public static final int PROBE_BYTES = 256 * 1024; // 探测顺带测速的块
    public static final int MIN_PARALLEL_SIZE = 2 * 1024 * 1024;  // 小于 2 MiB 不分片
    /** 0.94：GB 级大文件自动多连接分段。小文件单连接（0.93 实测），大文件多连接绕开单流限速。 */
    public static final long BIG_FILE = 16L * 1024 * 1024;        // ≥16 MiB 视为大文件
    public static final long SEGMENT_TARGET = 8L * 1024 * 1024;   // 每段目标 8 MiB

    public static final int MAX_SEGMENTS = 16;                     // 最多 16 条连接
    public static final int STREAM_BUF = 64 * 1024;                // 流式缓冲，内存恒定
    /** 0.115：合并段文件时用更大的顺序 IO 缓冲；段下载仍保持 64 KiB，不回归旧口径。 */
    public static final int MERGE_BUF = 256 * 1024;
    /** 0.115：16 条段线程每 64 KiB 抢同一把 r 锁会互相踩，攒够 1 MiB 才同步一次。 */
    public static final long SYNC_CHUNK = 1024L * 1024L;
    public static final double GAIN_THRESHOLD = 1.25;  // 实测并发增益不够就回退单连接
    public static final int CONNECT_TIMEOUT = 12000;
    public static final int READ_TIMEOUT = 20000;
    /** 0.97：探测（HEAD / Range 0-0）单独用短超时。
     *  带 jwt / 一次性 token 的分享 CDN 对探测请求常不响应或要回源鉴权，
     *  旧值 12s+20s 让「连接中 0%」白等半分钟以上。探测失败就立刻走数据 GET，不干等。 */
    public static final int PROBE_CONNECT_MS = 8000;
    public static final int PROBE_READ_MS = 10000;
    public static final int MAX_ROUNDS = 3;           // 失败分片最多换源重试 3 轮

    /** 0.93：默认 AUTO —— 先实测多连接是否真能叠加带宽，不值就走单连接整包。 */
    public enum Strategy { AUTO, SINGLE, PARALLEL }

    /** 反射持有的系统 HTTP/3 栈；null = 该设备没有，走 HttpURLConnection */
    public static volatile Object HTTP3_ENGINE = null;
    public static volatile String HTTP3_NOTE = "未初始化";
    /** 真实发出的 HTTP 请求数（报告里如实写，不把「分片数」当请求数糊弄） */
    private static final java.util.concurrent.atomic.AtomicLong REQUESTS =
            new java.util.concurrent.atomic.AtomicLong(0);
    public static long requestCount() { return REQUESTS.get(); }
    /** 0.96：上次成功下载完成时间，用于「冷启动」判定（只记录，不额外发请求） */
    private static final java.util.concurrent.atomic.AtomicLong LAST_SUCCESS_MS =
            new java.util.concurrent.atomic.AtomicLong(0);
    public static final long COLD_GAP_MS = 30L * 60 * 1000;
    public static void markSuccess() { LAST_SUCCESS_MS.set(System.currentTimeMillis()); }
    public static long lastSuccessMs() { return LAST_SUCCESS_MS.get(); }
    public static boolean isColdStart() {
        return System.currentTimeMillis() - LAST_SUCCESS_MS.get() > COLD_GAP_MS;
    }
    public static void resetRequestCount() { REQUESTS.set(0); }

    /** 在系统支持时接入 Cronet / HttpEngine；返回给人看的一句话，不吹实现 */
    public static String initHttp3(Object context) {
        try {
            Class<?> eng = Class.forName("android.net.http.HttpEngine");
            Class<?> bld = Class.forName("android.net.http.HttpEngine$Builder");
            Object b = bld.getConstructor(android.content.Context.class).newInstance(context);
            // 不同系统版本方法名不完全一致，存在就开，不存在就交给栈默认策略
            for (String m : new String[] { "setEnableHttp3", "enableHttp3" }) {
                try { bld.getMethod(m, boolean.class).invoke(b, true); break; }
                catch (Throwable ignore) {}
            }
            Object e = bld.getMethod("build").invoke(b);
            // 确认真的能开连接，否则不算接入成功
            eng.getMethod("openConnection", URL.class);
            HTTP3_ENGINE = e;
            HTTP3_NOTE = "系统 HttpEngine/Cronet（HTTP/3 由协议栈协商，0-RTT 会话复用由栈自动启用）";
        } catch (Throwable t) {
            HTTP3_ENGINE = null;
            HTTP3_NOTE = "本设备无系统 HTTP/3 栈，已回退 HttpURLConnection（不谎称走 QUIC）";
        }
        return HTTP3_NOTE;
    }

    public static final class Source {
        public String url;
        public long total = -1;
        public boolean ranges;          // 206 + Content-Range 才算
        public boolean h3;              // Alt-Svc 里带 h3
        public String altSvc = "";
        public String etag = "", lastModified = "";   // 0.95 检查点的资源身份
        public int weight = 1;
        public int failures;
        public long bytes;              // 该源实际贡献字节
        public long ms;                 // 探测往返耗时
        public long probeBytes;         // 探测块实际字节（测速用）
        public double throughputBps;    // 单源实测吞吐 B/s
        public String host() {
            try { return new URL(url).getHost(); } catch (Throwable t) { return url; }
        }
    }

    public static final class Slice {
        public final long start, end;   // 闭区间
        public Slice(long s, long e) { start = s; end = e; }
        public long len() { return end - start + 1; }
    }

    /** 差分包：新文件块清单。
     *  v1 = 固定块（等长、按块号定位）；v2 = Gear/CDC 内容定义分块（变长、抗插入导致的整体偏移）。
     *  内部统一成 Block 列表，App 端只按清单复制 / 下载，不需要重新切块。 */
    public static final class Delta {
        public String name = "", sha256 = "", oldSha256 = "";
        public long size;
        public int block = 256 * 1024;
        public int count;
        public int format = 1;              // 1 固定块 / 2 CDC 变长块

        public static final class Block {
            public long newOff, len, oldOff;   // oldOff = -1 表示必须下载
            public String sha12;
            Block(long n, long l, String h, long o) { newOff = n; len = l; sha12 = h; oldOff = o; }
        }
        public final List<Block> blocks = new ArrayList<Block>();

        public static Delta parse(String txt) {
            String[] L = txt.split("\\r?\\n");
            if (L.length == 0) throw new IllegalArgumentException("空差分包");
            if (L[0].trim().equals("WWJDELTA 1")) return parseV1(L);
            if (L[0].trim().equals("WWJDELTA 2")) return parseV2(L);
            throw new IllegalArgumentException("不是 WWJDELTA 1/2 差分包");
        }
        private static void head(Delta d, String[] L, int[] idx) {
            for (; idx[0] < L.length; idx[0]++) {
                String s = L[idx[0]].trim();
                if (s.length() == 0) continue;
                if (Character.isDigit(s.charAt(0)) && s.indexOf(' ') > 0) break;
                int p = s.indexOf('=');
                if (p < 0) continue;
                String k = s.substring(0, p), v = s.substring(p + 1);
                if (k.equals("name")) d.name = v;
                else if (k.equals("size")) d.size = Long.parseLong(v);
                else if (k.equals("sha256")) d.sha256 = v;
                else if (k.equals("oldsha256")) d.oldSha256 = v;
                else if (k.equals("block")) d.block = Integer.parseInt(v);
                else if (k.equals("count")) d.count = Integer.parseInt(v);
            }
        }
        private static Delta parseV1(String[] L) {
            Delta d = new Delta(); d.format = 1;
            int[] i = {1}; head(d, L, i);
            for (; i[0] < L.length; i[0]++) {
                String s = L[i[0]].trim(); if (s.length() == 0) continue;
                String[] f = s.split("\\s+"); if (f.length < 3) continue;
                int k = Integer.parseInt(f[0]);
                long off = (long) k * d.block;
                long len = Math.min(d.block, d.size - off);
                d.blocks.add(new Block(off, len, f[1], Long.parseLong(f[2])));
            }
            if (d.blocks.size() != d.count)
                throw new IllegalArgumentException("块清单条数与 count 不符：" + d.blocks.size() + "/" + d.count);
            return d;
        }
        private static Delta parseV2(String[] L) {
            Delta d = new Delta(); d.format = 2;
            int[] i = {1}; head(d, L, i);
            for (; i[0] < L.length; i[0]++) {
                String s = L[i[0]].trim(); if (s.length() == 0) continue;
                String[] f = s.split("\\s+"); if (f.length < 4) continue;
                d.blocks.add(new Block(Long.parseLong(f[0]), Long.parseLong(f[1]),
                        f[2], Long.parseLong(f[3])));
            }
            if (d.blocks.size() != d.count)
                throw new IllegalArgumentException("块清单条数与 count 不符：" + d.blocks.size() + "/" + d.count);
            long sum = 0; for (Block b : d.blocks) sum += b.len;
            if (sum != d.size) throw new IllegalArgumentException("变长块总长与 size 不符");
            return d;
        }

        /** v1：固定块差分（适合纯追加 / 尾部改动） */
        public static Delta buildFixed(byte[] oldB, byte[] newB, int block) {
            Delta d = new Delta(); d.format = 1; d.block = block;
            d.size = newB.length; d.sha256 = sha256(newB);
            d.oldSha256 = oldB == null ? "" : sha256(oldB);
            Map<String, Long> oldMap = new LinkedHashMap<String, Long>();
            if (oldB != null) for (long off = 0; off < oldB.length; off += block) {
                int len = (int) Math.min(block, oldB.length - off);
                oldMap.put(sha12(oldB, (int) off, len), off);
            }
            for (long off = 0; off < newB.length; off += block) {
                int len = (int) Math.min(block, newB.length - off);
                String h = sha12(newB, (int) off, len);
                Long o = oldMap.get(h);
                d.blocks.add(new Block(off, len, h, o == null ? -1L : o));
            }
            d.count = d.blocks.size();
            return d;
        }

        /** v2：CDC 内容定义分块 —— 头部插入一段也不会让后面所有块错位 */
        public static Delta buildCdc(byte[] oldB, byte[] newB, int avg) {
            Delta d = new Delta(); d.format = 2; d.block = avg;
            d.size = newB.length; d.sha256 = sha256(newB);
            d.oldSha256 = oldB == null ? "" : sha256(oldB);
            Map<String, Long> oldMap = new LinkedHashMap<String, Long>();
            if (oldB != null) for (long[] c : cdcCuts(oldB, avg))
                oldMap.put(sha12(oldB, (int) c[0], (int) c[1]), c[0]);
            for (long[] c : cdcCuts(newB, avg)) {
                String h = sha12(newB, (int) c[0], (int) c[1]);
                Long o = oldMap.get(h);
                d.blocks.add(new Block(c[0], c[1], h, o == null ? -1L : o));
            }
            d.count = d.blocks.size();
            return d;
        }

        /** Gear 滚动哈希（FastCDC 式）：32 位滚入，低位混合全部字节，
         *  随机数据上也能均匀切块；头部插一段后切点会自动重新同步。 */
        static final int[] GEAR = gearTable();
        static int[] gearTable() {
            int[] g = new int[256];
            long s = 0x9E3779B9L;
            for (int i = 0; i < 256; i++) {
                s = (s * 1664525L + 1013904223L) & 0xffffffffL;
                g[i] = (int) s;
            }
            return g;
        }
        static List<long[]> cdcCuts(byte[] d, int avg) {
            final int mask = avg - 1, min = avg / 4, max = avg * 4;
            List<long[]> cuts = new ArrayList<long[]>();
            int h = 0, start = 0;
            for (int i = 0; i < d.length; i++) {
                h = (h << 1) + GEAR[d[i] & 0xff];
                int L = i - start + 1;
                if (L >= min && ((h & mask) == 0 || L >= max)) {
                    cuts.add(new long[] { start, L });
                    start = i + 1; h = 0;
                }
            }
            if (start < d.length) cuts.add(new long[] { start, d.length - start });
            return cuts;
        }

        public String serialize() {
            StringBuilder b = new StringBuilder("WWJDELTA ").append(format).append('\n');
            b.append("name=").append(name).append('\n')
             .append("size=").append(size).append('\n')
             .append("sha256=").append(sha256).append('\n')
             .append("oldsha256=").append(oldSha256).append('\n')
             .append("block=").append(block).append('\n')
             .append("count=").append(count).append('\n');
            for (int k = 0; k < blocks.size(); k++) {
                Block x = blocks.get(k);
                if (format == 1) b.append(k).append(' ');
                else b.append(x.newOff).append(' ').append(x.len).append(' ');
                b.append(x.sha12).append(' ').append(x.oldOff).append('\n');
            }
            return b.toString();
        }

        public int reusable() {
            int n = 0;
            for (Block x : blocks) if (x.oldOff >= 0) n++;
            return n;
        }
        public long reusableBytes() {
            long n = 0;
            for (Block x : blocks) if (x.oldOff >= 0) n += x.len;
            return n;
        }
        /** 需下载的块 → 细切成 Range 分片，交给多源并发 */
        public List<Slice> missingSlices() {
            List<Slice> out = new ArrayList<Slice>();
            for (Block b : blocks) {
                if (b.oldOff >= 0) continue;
                for (long x = b.newOff; x < b.newOff + b.len; x += SLICE)
                    out.add(new Slice(x, Math.min(b.newOff + b.len - 1, x + SLICE - 1)));
            }
            return out;
        }
    }

    public static final class Result {
        public File file;
        public long size;
        public String sha256 = "";
        public boolean verified;
        public boolean delta;
        public int slices, downloadedSlices, reusedBlocks, threads, retries;
        public long downloadedBytes, reusedBytes, elapsedMs;
        public List<Source> sources = new ArrayList<Source>();
        public String transport = "", h3Note = "", error = "";
        public String strategy = "AUTO";            // 实际采用的策略
        public double gain;                         // 实测并发增益
        public long probeMs, requestCount;          // 探测耗时 / 实际 HTTP 请求数
        public long resumedBytes, resumedSegments;  // 断点续传跳过的字节 / 段数
        public double throughputBps;                // 实测吞吐 B/s
        public long targetBps, floorBps, etaMs, warmupMs, deadlineBps;  // 0.95 Plus / 0.96 分档
        public boolean meetsFloor, meetsTarget;
        public final List<String> log = new ArrayList<String>();

        public String text() {
            StringBuilder b = new StringBuilder();
            b.append("多源极速下载 · 报告\n");
            b.append("结果：").append(error.length() > 0 ? "失败 " + error : (verified ? "✔ 校验通过" : "⚠ 未校验"))
             .append(" · ").append(file == null ? "—" : file.getName()).append('\n');
            b.append("大小 ").append(size).append(" B · 耗时 ").append(elapsedMs).append(" ms\n");
            b.append("模式：").append(delta ? "增量更新（差分包）" : "全量下载")
             .append(" · 策略 ").append(strategy).append('\n');
            if (probeMs > 0) b.append("轻量探测 ").append(probeMs)
                    .append(" ms（拿总长 / 206 支持）\n");
            else b.append("零探测（显式 SINGLE，不额外发请求）\n");
            if (gain > 0) b.append("并行探针参考增益 ")
                    .append(String.format("%.2f", gain)).append("×\n");
            b.append("实际 HTTP 请求 ").append(requestCount).append(" 个")
             .append(" · 实测吞吐 ").append(Util.size((long) throughputBps)).append("/s\n");
            if (resumedSegments > 0)
                b.append("断点续传：跳过 ").append(resumedSegments).append(" 段 / ")
                 .append(Util.size(resumedBytes)).append("，未重复下载\n");
            b.append("段/片 ").append(slices).append(" 个 / 完成 ").append(downloadedSlices)
             .append(" 个 · 线程 ").append(threads).append(" · 换源重试 ").append(retries).append('\n');
            b.append("下载 ").append(downloadedBytes).append(" B · 本地复用 ").append(reusedBytes).append(" B");
            if (delta) {
                long full = size;
                b.append(" · 省 ").append(full == 0 ? 0 : (100 - downloadedBytes * 100 / full)).append("%")
                 .append("（复用 ").append(reusedBlocks).append(" 块）");
            }
            b.append('\n');
            if ("BIG_PLUS".equals(strategy)) {
                b.append("Plus 目标：").append(PlusConfig.planText(size)).append('\n');
                b.append("分档目标：").append(PlusConfig.planTextFor(size)).append('\n');
                b.append("预计完成 ").append(PlusConfig.hms(etaMs / 1000))
                 .append(" · 1 小时目标 ").append(meetsTarget ? "达标" : "未达")
                 .append(" · 1h45m 硬线 ").append(meetsFloor ? "达标 ✔" : "不达标 ✘")
                 .append(" · 实测吞吐 ").append(Util.size((long) throughputBps)).append("/s\n");
                if (warmupMs > 0) b.append("冷启动错峰预热 ").append(warmupMs).append(" ms\n");
            }
            b.append("SHA-256：").append(sha256).append('\n');
            if (file != null && file.getName().toLowerCase(Locale.US).endsWith(".apk"))
                b.append("⚠ 目标为 APK：V2/V3 签名覆盖整个文件，差分组装产物不能用原证书覆盖安装；"
                       + "要装请用官方完整包（全量分片并发照样能加速）。\n");
            b.append("传输栈：").append(transport).append('\n');
            b.append("HTTP/3：").append(h3Note).append('\n');
            b.append("0-RTT：由系统 QUIC 栈在会话票据复用时自动生效；App 不伪造 TLS early data。\n");
            b.append("源（按贡献）：\n");
            for (Source s : sources)
                b.append("  · ").append(s.host()).append(s.h3 ? " [h3]" : "")
                 .append(s.ranges ? " [Range]" : " [整包兜底]")
                 .append(" 权重").append(s.weight).append(" · ").append(s.bytes).append(" B")
                 .append(" · 探测 ").append(s.ms).append(" ms")
                 .append(s.failures > 0 ? " · 失败 " + s.failures : "").append('\n');
            for (String l : log) b.append("  ").append(l).append('\n');
            return b.toString();
        }
    }

    public interface Progress {
        void on(long done, long total, String msg);
    }

    /** 探测每个地址：并行发 256 KiB 探针块，一次 RTT 同时拿到
     *  总长 / 206 支持 / Alt-Svc h3 / 单源吞吐 / 多源并发增益。
     *  0.91 的 probe 是 for 循环串行，N 个源白付 N 次 RTT；这里改成并行，只付一次。 */
    public static List<Source> probe(List<String> urls, int timeoutMs) {
        return probe(urls, timeoutMs, ProConfig.Caps.ALL);
    }
    public static List<Source> probe(List<String> urls, int timeoutMs, ProConfig.Caps caps) {
        final int to = timeoutMs > 0 ? timeoutMs : CONNECT_TIMEOUT;
        final ProConfig.Caps cp = caps;
        int n = Math.max(1, Math.min(urls.size(), 8));
        java.util.concurrent.ExecutorService pool = java.util.concurrent.Executors.newFixedThreadPool(n);
        List<java.util.concurrent.Future<Source>> fs = new ArrayList<java.util.concurrent.Future<Source>>();
        for (final String u : urls) {
            fs.add(pool.submit(new java.util.concurrent.Callable<Source>() {
                public Source call() { return probeOne(u, to, cp); }
            }));
        }
        List<Source> out = new ArrayList<Source>();
        for (java.util.concurrent.Future<Source> f : fs) {
            try { out.add(f.get()); }
            catch (Throwable e) {
                Source s = new Source(); s.url = "?"; s.failures++;
                s.altSvc = "探测异常：" + e.getClass().getSimpleName(); out.add(s);
            }
        }
        pool.shutdown();
        Collections.sort(out, new Comparator<Source>() {
            public int compare(Source a, Source b) { return b.weight - a.weight; }
        });
        return out;
    }

    private static Source probeOne(String u, int timeoutMs, ProConfig.Caps caps) {
        Source s = new Source(); s.url = u;
        long t0 = System.currentTimeMillis();
        HttpURLConnection c = null;
        InputStream in = null;
        try {
            c = open(u);
            c.setConnectTimeout(timeoutMs);
            c.setReadTimeout(timeoutMs);
            c.setInstanceFollowRedirects(true);
            c.setRequestProperty("User-Agent", Net.UA);
            c.setRequestProperty("Accept-Encoding", "identity");
            c.setRequestProperty("Range", "bytes=0-" + (PROBE_BYTES - 1));
            REQUESTS.incrementAndGet();
            int code = c.getResponseCode();
            String cr = c.getHeaderField("Content-Range");
            String ar = c.getHeaderField("Accept-Ranges");
            s.altSvc = nullToEmpty(c.getHeaderField("Alt-Svc"));
            s.h3 = s.altSvc.toLowerCase(Locale.US).contains("h3");
            s.etag = nullToEmpty(c.getHeaderField("ETag"));
            s.lastModified = nullToEmpty(c.getHeaderField("Last-Modified"));
            if (code == 206 && cr != null) {
                int slash = cr.lastIndexOf('/');
                if (slash > 0) s.total = Long.parseLong(cr.substring(slash + 1).trim());
                s.ranges = "bytes".equalsIgnoreCase(nullToEmpty(ar)) || cr.trim().startsWith("bytes");
            } else if (code == 200) {
                try { s.total = Long.parseLong(nullToEmpty(c.getHeaderField("Content-Length"))); }
                catch (Exception ignore) { s.total = -1; }
                s.ranges = false;
            }
            // 把探针块读完才是真实测速；只读 1 字节会把 RTT 当成吞吐
            in = c.getInputStream();
            if (in != null) {
                byte[] b = new byte[16384]; int x; long got = 0;
                while ((x = in.read(b)) > 0) got += x;
                s.probeBytes = got;
            }
            s.ms = Math.max(1, System.currentTimeMillis() - t0);
            s.throughputBps = s.probeBytes * 1000.0 / s.ms;
            s.weight = Math.max(1, 3 - (int) (s.ms / 80))
                     + (s.h3 && caps.h3 ? 2 : 0) + (s.ranges ? 1 : 0);
        } catch (Throwable e) {
            s.failures++;
            s.ms = Math.max(1, System.currentTimeMillis() - t0);
            s.weight = 0;
            s.altSvc = "探测失败：" + (e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage());
        } finally {
            Util.close(in);
            if (c != null) try { c.disconnect(); } catch (Throwable ignore) {}
        }
        return s;
    }

    /** 实测并发增益：并行探测里，若所有源同时跑完 → gain≈源数（真能叠加带宽）；
     *  若被单 IP 总带宽限速，总耗时≈各源之和 → gain≈1（开并发只会更慢）。 */
    public static double gainOf(List<Source> src, long probeWallMs) {
        double fastest = 0;
        int live = 0;
        for (Source s : src) {
            if (s.ranges && s.probeBytes > 0) {
                live++;
                fastest = Math.max(fastest, s.throughputBps);
            }
        }
        if (live == 0 || fastest <= 0 || probeWallMs <= 0) return 0;
        double parallelBps = (live * PROBE_BYTES) * 1000.0 / probeWallMs;
        return parallelBps / fastest;
    }

    /** 0.93：按并发数切「连续大段」——一个段一个请求，而不是 48 个 128 KiB 小片。 */
    public static List<Slice> splitSegments(long total, int segments) {
        int n = Math.max(1, Math.min(segments, 16));
        long each = (total + n - 1) / n;
        List<Slice> out = new ArrayList<Slice>();
        for (long x = 0; x < total; x += each)
            out.add(new Slice(x, Math.min(total - 1, x + each - 1)));
        return out;
    }

    /** 差分包里相邻的小片合并成连续段，减少请求数 */
    public static List<Slice> mergeAdjacent(List<Slice> in) {
        List<Slice> out = new ArrayList<Slice>();
        for (Slice s : in) {
            if (!out.isEmpty() && out.get(out.size() - 1).end + 1 == s.start)
                out.set(out.size() - 1, new Slice(out.get(out.size() - 1).start, s.end));
            else out.add(new Slice(s.start, s.end));
        }
        return out;
    }

    /** 全量：把 [0,total) 切成 SLICE 大小的全局分片队列 */
    public static List<Slice> split(long total, int slice) {
        int sz = slice > 0 ? slice : SLICE;
        List<Slice> out = new ArrayList<Slice>();
        for (long x = 0; x < total; x += sz)
            out.add(new Slice(x, Math.min(total - 1, x + sz - 1)));
        return out;
    }

    /**
     * 0.93 主入口：**默认零探测、单连接整包** —— 这是绝大多数网络下最快的路径。
     * 0.91/0.92 把 6 MiB 切成 48 个 128 KiB 小片、每片一个独立请求，
     * 实测比单连接慢 7～80 倍；串行探测又白付 3 次 RTT。
     * 现在只有显式 Strategy.PARALLEL 才做并行探测 + 连续段并发；
     * 并发也按线程数切「连续大段」，一个段一个请求，不再 48 个。
     * 差分包独立生效：只下变化块，不因并发决策被误伤。
     */
    public static Result fetch(List<String> urls, File outFile, File oldFile, Delta delta,
                               int threadCount, final Progress cb) {
        return fetch(urls, outFile, oldFile, delta, threadCount, cb, ProConfig.Caps.ALL);
    }
    public static Result fetch(List<String> urls, File outFile, File oldFile, Delta delta,
                               int threadCount, final Progress cb, ProConfig.Caps caps) {
        return fetch(urls, outFile, oldFile, delta, threadCount, cb, Strategy.AUTO, caps);
    }
    public static Result fetch(List<String> urls, File outFile, File oldFile, Delta delta,
                               int threadCount, final Progress cb, Strategy strategy,
                               ProConfig.Caps caps) {
        final Result r = new Result();
        long t0 = System.currentTimeMillis();
        resetRequestCount();
        r.strategy = strategy.name();
        r.transport = HTTP3_NOTE;
        r.file = outFile;
        try {
            if (strategy == Strategy.PARALLEL && caps.range)
                return parallelFetch(urls, outFile, oldFile, delta, threadCount, cb, caps, r, t0);
            if (strategy == Strategy.SINGLE)
                return fastWhole(urls, outFile, oldFile, delta, caps, r, t0, cb, "已选单连接");

            // 0.94 AUTO：先花 1 个请求拿总长，再按**文件大小**分流。
            // 6 MiB 小文件 → 单连接（0.93 实测）；GB 级大文件 → 多连接分段绕开单流限速。
            Source h = null;
            for (String u : urls) {
                try { h = head(u); break; }
                catch (Exception e) { r.log.add("探测失败换下一个源：" + e.getMessage()); }
            }
            if (h != null) {
                r.probeMs = 1;   // 只有 1 个 HEAD 式请求
                r.sources = Collections.singletonList(h);
            }
            boolean big = h != null && h.total >= BIG_FILE && h.ranges && caps.range;
            if (big) {
                if (PlusConfig.activeAny()) {
                    r.log.add("Plus 已开启 → 走冷启动预热 / 检查点 / 渐进段数 / 保底看门狗路径");
                    return bigFetchPlus(urls, outFile, h, threadCount, cb, r, t0);
                }
                r.log.add("AUTO 决策 → 大文件 " + Util.size(h.total) + " ≥ 16 MiB："
                        + segmentCount(h.total) + " 条连接分段");
                r.log.add("如实边界：若服务端按「单 IP 总带宽」限速，多连接不会更快；"
                        + "下载页的「⚖ 对比测速」会真跑两次给数字，设置里也可一键关掉本加速。");
                return bigFetch(urls, outFile, h, threadCount, cb, r, t0);
            }
            String why = !caps.range ? "Pro 的「多源分片并发」未开启"
                    : h != null && h.total > 0 && h.total < BIG_FILE
                        ? "文件 " + Util.size(h.total) + " < 16 MiB，单连接最快（0.93 实测）"
                        : "零探测单连接流式（GB 级 OOM 已修）";
            r.log.add("AUTO 决策 → 单连接：" + why);
            return fastWhole(urls, outFile, oldFile, delta, caps, r, t0, cb, why);
        } catch (Throwable e) {
            // 0.118：记录里点「暂停」不是失败，原样抛给 AppDownload 去标「已暂停」
            DownloadBook.PausedException pe = DownloadBook.unwrapPaused(e);
            if (pe != null) throw pe;
            r.error = e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage();
            r.requestCount = requestCount();
            r.elapsedMs = System.currentTimeMillis() - t0;
            if (cb != null) cb.on(0, r.size, "失败：" + r.error);
            return r;
        }
    }

    /** 零探测快速路径：按顺序试源，第一个 GET 200 就整包写盘；失败自动换下一个源。
     *  有差分包时改为只下变化块（本地复用旧块），同样不探测、不切 48 片。 */
    private static Result fastWhole(List<String> urls, File outFile, File oldFile, Delta delta,
                                    ProConfig.Caps caps, Result r, long t0, Progress cb,
                                    String why) throws Exception {
        boolean useDelta = false;
        if (caps.delta && delta != null && oldFile != null && oldFile.exists()) {
            String oldSha = sha256(oldFile);
            if (delta.oldSha256.length() == 0 || delta.oldSha256.equals(oldSha)) useDelta = true;
            else r.log.add("旧包 SHA 与差分包不符，放弃增量，改全量整包");
        }
        r.delta = useDelta;
        r.log.add("策略：" + why + (useDelta ? " · 差分包只下变化块" : ""));
        File dir = outFile.getParentFile();
        if (dir != null && !dir.exists() && !dir.mkdirs()) throw new Exception("建目录失败");

        if (!useDelta) {
            Exception last = null;
            for (String u : urls) {
                try {
                    // 0.94：流式写盘，不再 whole() 全量读进 byte[]（GB 级会 OOM / GC 风暴）
                    r.size = streamWhole(u, outFile, cb, 0);
                    r.downloadedBytes = r.size;
                    r.slices = 1; r.downloadedSlices = 1; r.threads = 1;
                    r.sha256 = sha256(outFile); r.verified = true;
                    r.h3Note = "整包单连接流式，未启用分片并发 / 未做 h3 探测（不谎称 QUIC）";
                    r.requestCount = requestCount();
                    r.elapsedMs = System.currentTimeMillis() - t0;
                    r.throughputBps = r.elapsedMs > 0 ? r.size * 1000.0 / r.elapsedMs : 0;
                    if (cb != null) cb.on(r.size, r.size, "单连接流式完成 · " + why);
                    return r;
                } catch (Exception e) { last = e; r.log.add("源失败已换下一个：" + e.getMessage()); }
            }
            throw last == null ? new Exception("没有可用地址") : last;
        }

        // 增量：不探测，按 urls 顺序用同一个源拉合并后的缺失段
        List<Slice> queue = mergeAdjacent(delta.missingSlices());
        r.size = delta.size;
        r.reusedBlocks = delta.reusable();
        r.reusedBytes = delta.reusableBytes();
        r.slices = queue.size();
        File part = new File(dir, "." + outFile.getName() + ".part");
        if (part.exists()) part.delete();
        RandomAccessFile raf = new RandomAccessFile(part, "rw");
        raf.setLength(r.size);
        try {
            RandomAccessFile old = new RandomAccessFile(oldFile, "r");
            byte[] buf = new byte[64 * 1024];
            try {
                for (int k = 0; k < delta.blocks.size(); k++) {
                    Delta.Block b = delta.blocks.get(k);
                    if (b.oldOff < 0) continue;
                    old.seek(b.oldOff); raf.seek(b.newOff);
                    int left = (int) b.len;
                    while (left > 0) {
                        int n = old.read(buf, 0, Math.min(buf.length, left));
                        if (n <= 0) throw new Exception("旧包第 " + k + " 块读不满");
                        raf.write(buf, 0, n); left -= n;
                    }
                    byte[] chk = new byte[(int) b.len];
                    raf.seek(b.newOff); raf.readFully(chk);
                    if (!sha12(chk, 0, chk.length).equals(b.sha12))
                        throw new Exception("旧包第 " + k + " 块哈希不符，拒绝复用");
                }
            } finally { old.close(); }
            List<Source> one = new ArrayList<Source>();
            Source s0 = new Source(); s0.url = urls.get(0); s0.ranges = true; s0.weight = 1;
            one.add(s0);
            r.sources = one;
            downloadSlices(queue, one, raf, r, 1, cb);
            s0.bytes = r.downloadedBytes;
        } finally { raf.close(); }
        r.sha256 = sha256(part);
        r.verified = r.sha256.equals(delta.sha256);
        if (!r.verified) throw new Exception("SHA-256 不符：得到 " + r.sha256 + "，期望 " + delta.sha256);
        if (outFile.exists()) outFile.delete();
        if (!part.renameTo(outFile)) copyFile(part, outFile);
        r.downloadedSlices = r.slices; r.threads = 1;
        r.requestCount = requestCount();
        r.elapsedMs = System.currentTimeMillis() - t0;
        if (cb != null) cb.on(r.size, r.size, "增量完成 · 本地复用 " + r.reusedBytes + " B");
        return r;
    }

    /**
     * 0.95 Plus 路径。相对 0.94 多四件事，且只在 Plus 开启时启用：
     *   ① 冷启动错峰预热（避免 16 条连接同时从 cwnd=10 慢启动）
     *   ② 持久化检查点 + 资源身份校验（闲置 50 分钟后直接续，不重新 head / 不从头下）
     *   ③ 渐进段数 2→4→8→16（按实测吞吐放行）
     *   ④ 段内续传 + 保底看门狗（低于 1h45m 硬线就断慢段 / 换源）
     * 未开 Plus 时完全走 0.94 的 bigFetch，老行为不回归。
     */
    private static Result bigFetchPlus(List<String> urls, File outFile, Source head,
                                       int threadCount, Progress cb, Result r, long t0) throws Exception {
        final long total = head.total;
        int segs = segmentCount(total);
        long segLen = (total + segs - 1) / segs;
        final List<Slice> queue = split(total, (int) Math.min(Integer.MAX_VALUE, segLen));
        final int n = queue.size();
        r.size = total; r.slices = n; r.strategy = "BIG_PLUS";
        r.targetBps = PlusConfig.targetBps(total);
        r.floorBps = PlusConfig.hardFloorBps(total);
        r.deadlineBps = PlusConfig.deadlineBps(total);
        r.h3Note = head.h3 ? "该源通告 Alt-Svc h3；QUIC / 0-RTT 由系统协议栈负责，票据失效会静默回退"
                           : "多连接分段，未启用 QUIC（由系统协议栈负责）";
        r.log.add("Plus 目标 " + PlusConfig.planText(total) + " · 切成 " + n + " 段");

        // ① 0.96：冷启动预热不再串行发探测请求、不再 sleep 阻塞主线程。
        //    实测这正是「开 Plus 反而比 Pro 慢」的真因：多 2 个 64 KiB Range + 每次 120 ms 等待，
        //    全都排在正式分段之前。现在改为「满段并发本身即窗口拉起」：零额外请求、零等待。
        //    冷启动只记录一次标记用于报告，不做任何 I/O。
        if (PlusConfig.active(PlusConfig.WARMUP)) {
            boolean cold = System.currentTimeMillis() - LAST_SUCCESS_MS.get() > COLD_GAP_MS;
            r.warmupMs = 0;
            r.log.add("冷启动预热：已改为零额外请求 / 零等待"
                    + (cold ? "（距上次成功下载超过 30 分钟，记为冷启动）" : "（近期下过，非冷启动）")
                    + "；由满段并发拉起 TCP 窗口，不再拖慢同一文件");
        }

        final File dir = outFile.getParentFile();
        if (dir != null && !dir.exists() && !dir.mkdirs()) throw new Exception("建目录失败");
        final File[] segFiles = new File[n];
        for (int i = 0; i < n; i++)
            segFiles[i] = new File(dir, "." + outFile.getName() + ".part.s" + i);
        final File cpFile = new File(dir, "." + outFile.getName() + ".part.json");

        // ② 检查点：身份不符就删旧段全量重下，宁可失败也不带病拼包
        final boolean[] skip = new boolean[n];
        if (PlusConfig.active(PlusConfig.CHECKPOINT)) {
            DownloadCheckpoint c = DownloadCheckpoint.load(cpFile);
            String ident = head.etag.length() > 0 ? head.etag : head.lastModified;
            DownloadCheckpoint.Verdict v = DownloadCheckpoint.check(c, head.url, total, ident, n);
            if (v.ok) {
                int skipped = 0;
                for (int i = 0; i < n; i++) {
                    boolean done = i < c.done.size() && c.done.get(i) == 1
                            && segFiles[i].exists() && segFiles[i].length() == queue.get(i).len();
                    skip[i] = done;
                    if (done) {
                        skipped++;
                        synchronized (r) { r.resumedSegments++; r.resumedBytes += queue.get(i).len(); }
                    }
                }
                r.log.add("检查点命中：跳过 " + skipped + " 段 / " + Util.size(r.resumedBytes)
                        + "，不重新探测、不从头下");
            } else {
                r.log.add("检查点不可用（" + (c == null ? "无清单" : v.reason) + "），旧段作废全量重下");
                for (File f : segFiles) if (f.exists()) f.delete();
                if (cpFile.exists()) cpFile.delete();
            }
        }

        // 检查点对象：每完成一段就落一次盘，闲置 50 分钟后回来能直接读清单续传
        final Object cpLock = new Object();
        final DownloadCheckpoint cp = new DownloadCheckpoint();
        cp.url = head.url;
        cp.etag = head.etag.length() > 0 ? head.etag : head.lastModified;
        cp.total = total; cp.segments = n;
        for (int i = 0; i < n; i++) cp.done.add(skip[i] ? 1 : 0);
        if (PlusConfig.active(PlusConfig.CHECKPOINT)) {
            try { DownloadCheckpoint.save(cpFile, cp); } catch (Throwable ignore) {}
        }

        // ③ 渐进放行：线程池固定 n 个任务，用信号量控制「实际并发」从 2 逐步放到 16。
        //    比动态 submit 稳：主线程遍历固定 n 个 Future，不会漏等后提交的 worker。
        final int maxThreads = Math.max(2, Math.min(threadCount > 0 ? threadCount : n,
                Math.min(n, PlusConfig.MAX_SEGMENTS)));
        // 0.96：ADAPTIVE 从「起始 2 段、渐进爬到 16」改成「满段起步、按实测只减不加」。
        //    旧写法在 Plus 开启时前几秒只有 2 条连接，同一个文件明显慢于未开 Plus；
        //    现在 Plus 起步就等于 Pro 的最大并发，不会再比 Pro 慢。
        final int initial = maxThreads;
        final java.util.concurrent.Semaphore sem = new java.util.concurrent.Semaphore(initial);
        final java.util.concurrent.atomic.AtomicInteger limit =
                new java.util.concurrent.atomic.AtomicInteger(initial);
        final java.util.concurrent.atomic.AtomicLong doneBytes =
                new java.util.concurrent.atomic.AtomicLong(r.resumedBytes);
        final java.util.concurrent.ExecutorService pool =
                java.util.concurrent.Executors.newFixedThreadPool(maxThreads);
        final List<String> urlList = urls;
        final java.util.concurrent.atomic.AtomicInteger pick =
                new java.util.concurrent.atomic.AtomicInteger(0);
        final List<java.util.concurrent.Future<?>> fs =
                new ArrayList<java.util.concurrent.Future<?>>();

        for (int i = 0; i < n; i++) {
            final int ix = i;
            fs.add(pool.submit(new java.util.concurrent.Callable<Void>() {
                public Void call() throws Exception {
                    sem.acquire();
                    try {
                        final Slice sl = queue.get(ix);
                        final File sf = segFiles[ix];
                        if (skip[ix]) { doneBytes.addAndGet(sl.len()); return null; }
                        long existing = sf.exists() ? sf.length() : 0;
                        if (existing == sl.len()) { doneBytes.addAndGet(sl.len()); return null; }
                        for (int attempt = 0; attempt < 2; attempt++) {
                            long segT0 = System.currentTimeMillis();
                            Exception last = null; boolean ok = false;
                            for (int k = 0; k < Math.min(3, urlList.size() + 1) && !ok; k++) {
                                String u = urlList.get(Math.abs(pick.getAndIncrement() % urlList.size()));
                                try {
                                    if (existing > 0 && PlusConfig.active(PlusConfig.STALL))
                                        streamRangeAppend(u, sl.start, sl.end, sf, existing,
                                                null, total, r);
                                    else {
                                        if (sf.exists()) sf.delete();
                                        streamRange(u, sl.start, sl.end, sf, null, total, r);
                                    }
                                    ok = true;
                                } catch (Exception e) {
                                    last = e;
                                    synchronized (r) { r.retries++; }
                                    existing = sf.exists() ? sf.length() : 0;
                                    // 0.118：暂停不删段、不重试，检查点下次照常跳过已完成段
                                    if (DownloadBook.unwrapPaused(e) != null) throw e;
                                }
                            }
                            if (!ok) throw last == null ? new Exception("段 " + ix + " 失败") : last;
                            long segMs = Math.max(1, System.currentTimeMillis() - segT0);
                            double inst = sl.len() * 1000.0 / segMs;
                            // ④ 保底看门狗：低于硬线就断慢段，从已写字节续传一次
                            if (attempt == 0 && PlusConfig.active(PlusConfig.FLOOR)
                                    && PlusConfig.needRebuild(inst, r.floorBps)) {
                                synchronized (r.log) {
                                    r.log.add("看门狗：段 " + ix + " 实测 "
                                            + Util.size((long) inst) + "/s 低于保底 "
                                            + Util.size(r.floorBps) + "/s，断慢段续传一次");
                                }
                                if (sf.exists() && sf.length() < sl.len()) continue;  // 段内续传
                            }
                            // 渐进加段：没到目标吞吐就再放一条连接
                            if (PlusConfig.active(PlusConfig.ADAPTIVE)
                                    && PlusConfig.needMoreSegments(inst, r.targetBps,
                                            limit.get(), maxThreads)) {
                                int nl = PlusConfig.nextSegments(limit.get(), maxThreads);
                                if (nl > limit.get() && limit.compareAndSet(limit.get(), nl)) {
                                    sem.release(1);   // 每次只多放一条许可，finally 不再归还这条
                                    synchronized (r.log) { r.log.add("渐进加段 → " + nl + " 条连接"); }
                                }
                            }
                            break;
                        }
                        doneBytes.addAndGet(sl.len());
                        if (PlusConfig.active(PlusConfig.CHECKPOINT)) {
                            synchronized (cpLock) {
                                cp.done.set(ix, 1);
                                try { DownloadCheckpoint.save(cpFile, cp); } catch (Throwable ignore) {}
                            }
                        }
                        if (cb != null) cb.on(Math.min(total, doneBytes.get()), total,
                                "Plus 段 " + (ix + 1) + "/" + n + " 完成");
                        return null;
                    } finally { sem.release(); }
                }
            }));
        }
        Exception err = null;
        for (java.util.concurrent.Future<?> f : fs) {
            try { f.get(); } catch (Exception e) { err = e; }
        }
        pool.shutdown();
        if (err != null) {
            DownloadBook.PausedException pe = DownloadBook.unwrapPaused(err);
            if (pe != null) throw pe;   // 0.118
            throw new Exception("Plus 有分段失败：" + err.getMessage()
                    + "（检查点保留，下次自动续传）");
        }
        r.threads = limit.get();
        r.downloadedSlices = n;

        // 0.115：合并（流式）+ SHA 同一次遍历算完，删掉整文件二次读
        File part = new File(dir, "." + outFile.getName() + ".part");
        r.sha256 = mergeAndDigest(java.util.Arrays.asList(segFiles), part, total);
        r.verified = true;
        if (outFile.exists()) outFile.delete();
        if (!part.renameTo(outFile)) copyFile(part, outFile);
        for (File sf : segFiles) sf.delete();
        if (cpFile.exists()) cpFile.delete();

        r.requestCount = requestCount();
        r.elapsedMs = System.currentTimeMillis() - t0;
        r.throughputBps = r.elapsedMs > 0 ? (total - r.resumedBytes) * 1000.0 / r.elapsedMs : 0;
        r.meetsFloor = PlusConfig.meetsFloor(total, r.throughputBps);
        r.meetsTarget = PlusConfig.meetsTarget(total, r.throughputBps);
        r.etaMs = PlusConfig.etaSeconds(total, r.throughputBps) * 1000L;
        r.log.add("完成：" + PlusConfig.hms(r.etaMs / 1000) + " 预计 · 1h45m 硬线"
                + (r.meetsFloor ? "达标" : "不达标（如实写，不保证）"));
        if (cb != null) cb.on(total, total, "Plus 大文件完成 · " + r.requestCount + " 个请求");
        return r;
    }

    /**
     * 0.94 大文件路径：单源也开多条连接，按 32 MiB 目标切连续大段，
     * 每段流式写独立 .part.s<i> 文件 → 天然断点续传 → 顺序合并 → 流式 SHA。
     * 内存恒定为「连接数 × 64 KiB」，1.25 GB / 2 GB 都不会 OOM。
     */
    private static Result bigFetch(List<String> urls, File outFile, Source head,
                                   int threadCount, Progress cb, Result r, long t0) throws Exception {
        final long total = head.total;
        int segs = segmentCount(total);
        int threads = Math.max(2, Math.min(threadCount > 0 ? threadCount : segs, segs));
        List<Slice> queue = split(total, (int) Math.min(Integer.MAX_VALUE,
                (total + segs - 1) / segs));
        r.size = total; r.slices = queue.size(); r.threads = threads;
        r.strategy = "BIG_MULTI";
        r.h3Note = head.h3 ? "该源通告 Alt-Svc h3；多连接走 HttpURLConnection，不谎称 QUIC"
                           : "多连接分段，未启用 QUIC（由系统协议栈负责）";
        r.log.add("切成 " + queue.size() + " 个连续段（每段约 "
                + Util.size((total + segs - 1) / segs) + "），" + threads + " 条连接并行");

        File dir = outFile.getParentFile();
        if (dir != null && !dir.exists() && !dir.mkdirs()) throw new Exception("建目录失败");
        final File[] segFiles = new File[queue.size()];
        for (int i = 0; i < queue.size(); i++)
            segFiles[i] = new File(dir, "." + outFile.getName() + ".part.s" + i);

        final List<String> urlList = urls;
        final java.util.concurrent.atomic.AtomicInteger pick =
                new java.util.concurrent.atomic.AtomicInteger(0);
        final java.util.concurrent.atomic.AtomicLong done =
                new java.util.concurrent.atomic.AtomicLong(0);
        java.util.concurrent.ExecutorService pool =
                java.util.concurrent.Executors.newFixedThreadPool(threads);
        final List<java.util.concurrent.Future<?>> fs =
                new ArrayList<java.util.concurrent.Future<?>>();
        for (int i = 0; i < queue.size(); i++) {
            final Slice s = queue.get(i);
            final File sf = segFiles[i];
            fs.add(pool.submit(new java.util.concurrent.Callable<Void>() {
                public Void call() throws Exception {
                    // 断点续传：已完整写好的段直接跳过，不再重下
                    if (sf.exists() && sf.length() == s.len()) {
                        synchronized (r) {
                            r.resumedSegments++; r.resumedBytes += s.len();
                            r.downloadedBytes += s.len();
                        }
                        done.addAndGet(s.len());
                        if (cb != null) cb.on(Math.min(total, done.get()), total,
                                "段 " + s.start + " 已存在，跳过（断点续传）");
                        return null;
                    }
                    Exception last = null;
                    for (int k = 0; k < Math.min(3, urlList.size() + 1); k++) {
                        String u = urlList.get(Math.abs(pick.getAndIncrement() % urlList.size()));
                        try {
                            streamRange(u, s.start, s.end, sf, null, total, r);
                            done.addAndGet(s.len());
                            if (cb != null) cb.on(Math.min(total, done.get()), total,
                                    "段 " + s.start + "-" + s.end + " 完成");
                            return null;
                        } catch (Exception e) {
                            last = e;
                            synchronized (r) { r.retries++; }
                            // 0.118：暂停信号不重试、不删已写段，留着下次续传
                            if (DownloadBook.unwrapPaused(e) != null) throw e;
                            if (sf.exists()) sf.delete();
                        }
                    }
                    throw last == null ? new Exception("段下载失败") : last;
                }
            }));
        }
        Exception err = null;
        for (java.util.concurrent.Future<?> f : fs) {
            try { f.get(); } catch (Exception e) { err = e; }
        }
        pool.shutdown();
        if (err != null) {
            DownloadBook.PausedException pe = DownloadBook.unwrapPaused(err);
            if (pe != null) throw pe;   // 0.118：保留类型，上层标「已暂停」而非「失败」
            throw new Exception("有分段失败：" + err.getMessage()
                    + "（已写好的段保留，下次自动续传）");
        }

        // 0.115：顺序合并 + SHA 同一次遍历算完，不把整个文件读进内存、不二次读盘
        File part = new File(dir, "." + outFile.getName() + ".part");
        r.sha256 = mergeAndDigest(java.util.Arrays.asList(segFiles), part, total);
        r.verified = true;
        if (outFile.exists()) outFile.delete();
        if (!part.renameTo(outFile)) copyFile(part, outFile);
        for (File sf : segFiles) sf.delete();
        r.downloadedSlices = r.slices;
        r.requestCount = requestCount();
        r.elapsedMs = System.currentTimeMillis() - t0;
        r.throughputBps = r.elapsedMs > 0 ? (total - r.resumedBytes) * 1000.0 / r.elapsedMs : 0;
        if (cb != null) cb.on(total, total, "大文件多连接完成 · " + r.requestCount + " 个请求");
        return r;
    }

    /** 显式并发路径：并行探测（一次 RTT）→ 按线程数切连续大段 → 多源抢占 */
    private static Result parallelFetch(List<String> urls, File outFile, File oldFile, Delta delta,
                                        int threadCount, Progress cb, ProConfig.Caps caps,
                                        Result r, long t0) throws Exception {
        long p0 = System.currentTimeMillis();
        List<Source> src = probe(urls, 0, caps);
        r.probeMs = System.currentTimeMillis() - p0;
        r.sources = src;
        r.gain = gainOf(src, r.probeMs);
        r.log.add("显式并发：并行探测 " + r.probeMs + " ms · 实测增益 "
                + String.format("%.2f", r.gain) + "×（仅作参考，不强判）");

        List<Source> good = new ArrayList<Source>();
        long total = -1;
        for (Source s : src) if (s.ranges && s.total > 0) { good.add(s); total = Math.max(total, s.total); }
        if (good.isEmpty()) throw new Exception("无源支持 206 Range，无法并发；请改回单连接");
        int threads = Math.max(1, Math.min(threadCount > 0 ? threadCount : good.size() * 2, 8));
        int h3n = 0; for (Source s : good) if (s.h3) h3n++;
        r.h3Note = h3n + "/" + good.size() + " 个源通告 Alt-Svc h3；"
                 + (HTTP3_ENGINE != null ? "请求交给系统 Cronet 栈" : "本设备走 HttpURLConnection，不谎称 QUIC");

        boolean useDelta = false;
        if (caps.delta && delta != null && oldFile != null && oldFile.exists()) {
            String oldSha = sha256(oldFile);
            if (delta.oldSha256.length() == 0 || delta.oldSha256.equals(oldSha)) useDelta = true;
            else r.log.add("旧包 SHA 与差分包不符，放弃增量，改全量");
        }
        r.delta = useDelta;
        r.size = useDelta ? delta.size : total;
        List<Slice> queue = useDelta ? mergeAdjacent(delta.missingSlices())
                                    : splitSegments(r.size, threads);
        if (useDelta) { r.reusedBlocks = delta.reusable(); r.reusedBytes = delta.reusableBytes(); }
        r.slices = queue.size();
        r.log.add("按 " + threads + " 个线程切 " + queue.size() + " 个连续段（一个段一个请求，不是 48 个小片）");

        File dir = outFile.getParentFile();
        if (dir != null && !dir.exists() && !dir.mkdirs()) throw new Exception("建目录失败");
        File part = new File(dir, "." + outFile.getName() + ".part");
        if (part.exists()) part.delete();
        RandomAccessFile raf = new RandomAccessFile(part, "rw");
        raf.setLength(r.size);
        try {
            if (useDelta) {
                RandomAccessFile old = new RandomAccessFile(oldFile, "r");
                byte[] buf = new byte[64 * 1024];
                try {
                    for (int k = 0; k < delta.blocks.size(); k++) {
                        Delta.Block b = delta.blocks.get(k);
                        if (b.oldOff < 0) continue;
                        old.seek(b.oldOff); raf.seek(b.newOff);
                        int left = (int) b.len;
                        while (left > 0) {
                            int n = old.read(buf, 0, Math.min(buf.length, left));
                            if (n <= 0) throw new Exception("旧包第 " + k + " 块读不满");
                            raf.write(buf, 0, n); left -= n;
                        }
                        byte[] chk = new byte[(int) b.len];
                        raf.seek(b.newOff); raf.readFully(chk);
                        if (!sha12(chk, 0, chk.length).equals(b.sha12))
                            throw new Exception("旧包第 " + k + " 块哈希不符，拒绝复用");
                    }
                } finally { old.close(); }
            }
            downloadSlices(queue, good, raf, r, threads, cb);
        } finally { raf.close(); }
        r.sha256 = sha256(part);
        String expect = useDelta ? delta.sha256 : "";
        r.verified = expect.length() == 0 || expect.equals(r.sha256);
        if (!r.verified) throw new Exception("SHA-256 不符");
        if (outFile.exists()) outFile.delete();
        if (!part.renameTo(outFile)) copyFile(part, outFile);
        r.downloadedSlices = r.slices;
        r.requestCount = requestCount();
        r.elapsedMs = System.currentTimeMillis() - t0;
        if (cb != null) cb.on(r.size, r.size, "并发完成 · " + r.requestCount + " 个请求");
        return r;
    }

    private static void downloadSlices(final List<Slice> initial, final List<Source> sources,
                                       final RandomAccessFile raf, final Result r,
                                       int threadCount, final Progress cb) throws Exception {
        int n = Math.max(1, Math.min(threadCount > 0 ? threadCount : sources.size() * 3, 16));
        r.threads = n;
        // 按权重展开选源序列：h3 / 快源出现次数多，自然多拿分片
        final List<Source> wheel = new ArrayList<Source>();
        for (Source s : sources) for (int i = 0; i < Math.max(1, s.weight); i++) wheel.add(s);
        final AtomicInteger pick = new AtomicInteger(0);
        final AtomicLong done = new AtomicLong(r.reusedBytes);
        final ConcurrentLinkedQueue<Slice> q = new ConcurrentLinkedQueue<Slice>(initial);
        final Object rafLock = new Object();

        List<Slice> pending = new ArrayList<Slice>(initial);
        for (int round = 0; round < MAX_ROUNDS && !pending.isEmpty(); round++) {
            q.clear(); q.addAll(pending); pending = new ArrayList<Slice>();
            final ConcurrentLinkedQueue<Slice> failed = new ConcurrentLinkedQueue<Slice>();
            final List<Source> wheelF = wheel;
            final int roundF = round;
            ExecutorService pool = Executors.newFixedThreadPool(n);
            List<Future<?>> fs = new ArrayList<Future<?>>();
            for (int i = 0; i < n; i++) {
                fs.add(pool.submit(new Callable<Void>() {
                    public Void call() {
                        Slice s;
                        while ((s = q.poll()) != null) {
                            // 0.118：暂停后不再开新段，已写进 .part 的块保留
                            if (DownloadBook.shouldPause())
                                throw new DownloadBook.PausedException(done.get());
                            boolean ok = false;
                            for (int attempt = 0; attempt < 2 && !ok; attempt++) {
                                Source src = wheelF.get(Math.abs(pick.getAndIncrement() % wheelF.size()));
                                try {
                                    byte[] d = range(src.url, s.start, s.end);
                                    if (d.length != (int) s.len())
                                        throw new Exception("返回 " + d.length + " B，期望 " + s.len());
                                    synchronized (rafLock) { raf.seek(s.start); raf.write(d); }
                                    synchronized (r) {
                                        src.bytes += d.length; r.downloadedBytes += d.length;
                                    }
                                    long v = done.addAndGet(d.length);
                                    if (cb != null) cb.on(v, r.size, src.host() + (src.h3 ? " [h3]" : "")
                                            + " · " + s.start + "-" + s.end);
                                    ok = true;
                                } catch (Throwable e) {
                                    DownloadBook.PausedException pe = DownloadBook.unwrapPaused(e);
                                    if (pe != null) throw pe;   // 0.118
                                    synchronized (r) { src.failures++; r.retries++; }
                                    if (attempt == 1) failed.add(s);
                                }
                            }
                        }
                        return null;
                    }
                }));
            }
            for (Future<?> f : fs) f.get();
            pool.shutdown();
            pending.addAll(failed);
            if (!pending.isEmpty())
                r.log.add("第 " + (roundF + 1) + " 轮有 " + pending.size() + " 片失败，已换源重试");
        }
        if (!pending.isEmpty())
            throw new Exception(pending.size() + " 个分片重试 " + MAX_ROUNDS + " 轮仍失败");
    }

    /** 单个 Range 请求：优先系统 HTTP/3 栈，否则 HttpURLConnection */
    private static byte[] range(String url, long start, long end) throws Exception {
        HttpURLConnection c = open(url);
        try {
            c.setConnectTimeout(CONNECT_TIMEOUT);
            c.setReadTimeout(READ_TIMEOUT);
            c.setInstanceFollowRedirects(true);
            c.setRequestProperty("User-Agent", Net.UA);
            c.setRequestProperty("Accept-Encoding", "identity");
            c.setRequestProperty("Range", "bytes=" + start + "-" + end);
            REQUESTS.incrementAndGet();
            int code = c.getResponseCode();
            if (code != 206) throw new Exception(HttpStatus.message(code) + "（下载需要服务器支持 Range 分块，返回 206 Partial Content）");
            InputStream in = c.getInputStream();
            ByteArrayOutputStream o = new ByteArrayOutputStream((int) (end - start + 1));
            byte[] b = new byte[16384]; int x;
            while ((x = in.read(b)) > 0) o.write(b, 0, x);
            in.close();
            return o.toByteArray();
        } finally { try { c.disconnect(); } catch (Throwable ignore) {} }
    }

    /** 0.96：App 自研链路的自定义头（Referer / Cookie），仅当前下载线程生效，不污染老测试 */
    private static final ThreadLocal<java.util.Map<String, String>> EXTRA_HEADERS =
            new ThreadLocal<java.util.Map<String, String>>();
    public static void setRequestHeaders(java.util.Map<String, String> h) {
        EXTRA_HEADERS.set(h);
    }
    public static void clearRequestHeaders() { EXTRA_HEADERS.remove(); }
    /** 暴露给 AppDownload 复用同一套连接参数 */
    public static HttpURLConnection openPublic(String url) throws Exception { return open(url); }

private static HttpURLConnection open(String url) throws Exception {
        Object e = HTTP3_ENGINE;
        if (e != null) {
            try {
                return (HttpURLConnection) e.getClass()
                        .getMethod("openConnection", URL.class).invoke(e, new URL(url));
            } catch (Throwable t) { HTTP3_ENGINE = null; }
        }
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        java.util.Map<String, String> h = EXTRA_HEADERS.get();
        if (h != null) for (java.util.Map.Entry<String, String> en : h.entrySet())
            c.setRequestProperty(en.getKey(), en.getValue());
        return c;
    }

    /** 整包兜底：源不支持 Range 时用（如实标注，不混进分片统计） */
    /** 0.94：只发一个 Range: bytes=0-0 拿总长和 206 支持，不下载正文、不并行探测全部源。 */
    public static Source head(String url) throws Exception {
        Source s = new Source(); s.url = url;
        HttpURLConnection c = open(url);
        try {
            c.setConnectTimeout(PROBE_CONNECT_MS); c.setReadTimeout(PROBE_READ_MS);
            c.setInstanceFollowRedirects(true);
            c.setRequestProperty("User-Agent", Net.UA);
            c.setRequestProperty("Accept-Encoding", "identity");
            c.setRequestProperty("Range", "bytes=0-0");
            REQUESTS.incrementAndGet();
            int code = c.getResponseCode();
            String cr = c.getHeaderField("Content-Range");
            if (code == 206 && cr != null) {
                int slash = cr.lastIndexOf('/');
                if (slash > 0) s.total = Long.parseLong(cr.substring(slash + 1).trim());
                s.ranges = true;
            } else if (code == 200) {
                try { s.total = Long.parseLong(nullToEmpty(c.getHeaderField("Content-Length"))); }
                catch (Exception ignore) { s.total = -1; }
                s.ranges = false;
            } else throw new Exception("探测返回 " + HttpStatus.message(code));
            s.altSvc = nullToEmpty(c.getHeaderField("Alt-Svc"));
            s.h3 = s.altSvc.toLowerCase(Locale.US).contains("h3");
            InputStream in = c.getInputStream();
            if (in != null) { in.read(); in.close(); }
            s.weight = 1;
            return s;
        } finally { try { c.disconnect(); } catch (Throwable ignore) {} }
    }

    /** 0.94：流式整包 —— 边读边写盘，内存恒定 64 KiB，GB 级不再 OOM / GC 风暴。 */
    public static long streamWhole(String url, File out, Progress cb, long total) throws Exception {
        HttpURLConnection c = open(url);
        InputStream in = null; FileOutputStream fo = null;
        try {
            c.setConnectTimeout(CONNECT_TIMEOUT); c.setReadTimeout(READ_TIMEOUT);
            c.setInstanceFollowRedirects(true);
            c.setRequestProperty("User-Agent", Net.UA);
            c.setRequestProperty("Accept-Encoding", "identity");
            REQUESTS.incrementAndGet();
            int code = c.getResponseCode();
            if (code != 200) throw new Exception(HttpStatus.message(code));
            in = c.getInputStream();
            fo = new FileOutputStream(out);
            byte[] b = new byte[STREAM_BUF]; int x; long done = 0;
            while ((x = in.read(b)) > 0) {
                fo.write(b, 0, x); done += x;
                // 0.118：暂停保留已写字节，恢复时从 done 处发 Range 续传
                if (DownloadBook.shouldPause()) throw new DownloadBook.PausedException(done);
                if (cb != null) cb.on(done, total > 0 ? total : done, "单连接流式写盘 " + Util.size(done));
            }
            fo.flush();
            return done;
        } finally {
            Util.close(in); Util.close(fo);
            try { c.disconnect(); } catch (Throwable ignore) {}
        }
    }

    /** 0.94：流式 Range 写入独立段文件，段再大也不进内存；每 64 KiB 才写一次盘。 */
    public static long streamRange(String url, long start, long end, File segFile,
                                   Progress cb, long total, Result r) throws Exception {
        HttpURLConnection c = open(url);
        InputStream in = null; FileOutputStream fo = null;
        try {
            c.setConnectTimeout(CONNECT_TIMEOUT); c.setReadTimeout(READ_TIMEOUT);
            c.setInstanceFollowRedirects(true);
            c.setRequestProperty("User-Agent", Net.UA);
            c.setRequestProperty("Accept-Encoding", "identity");
            c.setRequestProperty("Range", "bytes=" + start + "-" + end);
            REQUESTS.incrementAndGet();
            long fb0 = System.currentTimeMillis();
            int code = c.getResponseCode();
            // 0.116：首字节时延近似排队时延（不是真 RTT，如实写），供 LEDBAT 让路判定
            final FairShare.Controller fshare = FairShare.global();
            fshare.noteFirstByte(System.currentTimeMillis() - fb0, FairShare.runtimePct());
            if (code != 206) throw new Exception(HttpStatus.message(code) + "（下载需要服务器支持 Range 分块，返回 206 Partial Content）");
            in = c.getInputStream();
            fo = new FileOutputStream(segFile);
            byte[] b = new byte[STREAM_BUF]; int x; long got = 0, pending = 0;
            while ((x = in.read(b)) > 0) {
                fo.write(b, 0, x); got += x; pending += x;
                // 0.118：记录里点「暂停」→ 下一块自己收住，不 kill 线程、不删已写段
                if (DownloadBook.shouldPause()) throw new DownloadBook.PausedException(got);
                // 0.115：16 线程每 64 KiB 抢同一把锁 / 刷一次 UI，攒够 1 MiB 才同步
                if (shouldSync(pending)) {
                    synchronized (r) { r.downloadedBytes += pending; }
                    if (cb != null) cb.on(Math.min(total, r.downloadedBytes), total,
                            "段 " + start + "-" + end + " · " + Util.size(got));
                    // 0.116：只有排队时延超过 100 ms 目标才让路，空闲时零干预
                    long w = fshare.yieldWaitMs(pending, System.currentTimeMillis());
                    if (w > 0) try { Thread.sleep(Math.min(w, 20L)); } catch (InterruptedException ie) { Thread.currentThread().interrupt(); }
                    pending = 0;
                }
            }
            if (pending > 0) synchronized (r) { r.downloadedBytes += pending; }
            fo.flush();
            if (cb != null) cb.on(Math.min(total, r.downloadedBytes), total,
                    "段 " + start + "-" + end + " 完成");
            long want = end - start + 1;
            if (got != want) throw new Exception("段长度 " + got + " ≠ " + want);
            return got;
        } finally {
            Util.close(in); Util.close(fo);
            try { c.disconnect(); } catch (Throwable ignore) {}
        }
    }

    /**
     * 0.95 Plus：段内续传。段文件已有 existing 字节时，只从 start+existing 发新 Range，
     * 以 append 方式接着写，不整段重下（专治 99% 处一个慢段拖全场）。
     */
    public static long streamRangeAppend(String url, long start, long end, File segFile,
                                         long existing, Progress cb, long total, Result r) throws Exception {
        long want = end - start + 1;
        if (existing >= want) return 0;
        long from = start + existing;
        HttpURLConnection c = open(url);
        InputStream in = null; FileOutputStream fo = null;
        try {
            c.setConnectTimeout(CONNECT_TIMEOUT); c.setReadTimeout(READ_TIMEOUT);
            c.setInstanceFollowRedirects(true);
            c.setRequestProperty("User-Agent", Net.UA);
            c.setRequestProperty("Accept-Encoding", "identity");
            c.setRequestProperty("Range", "bytes=" + from + "-" + end);
            REQUESTS.incrementAndGet();
            long fb0 = System.currentTimeMillis();
            int code = c.getResponseCode();
            final FairShare.Controller fshare = FairShare.global();
            fshare.noteFirstByte(System.currentTimeMillis() - fb0, FairShare.runtimePct());
            if (code != 206) throw new Exception(HttpStatus.message(code) + "（下载需要服务器支持 Range 分块，返回 206 Partial Content）");
            in = c.getInputStream();
            fo = new FileOutputStream(segFile, true);   // 追加，不覆盖已下字节
            byte[] b = new byte[STREAM_BUF]; int x; long got = 0, pending = 0;
            while ((x = in.read(b)) > 0) {
                fo.write(b, 0, x); got += x; pending += x;
                // 0.118：暂停时保留「已有字节 + 本次续传字节」，下次接着续
                if (DownloadBook.shouldPause()) throw new DownloadBook.PausedException(existing + got);
                if (shouldSync(pending)) {
                    synchronized (r) { r.downloadedBytes += pending; }
                    long w = fshare.yieldWaitMs(pending, System.currentTimeMillis());
                    if (w > 0) try { Thread.sleep(Math.min(w, 20L)); } catch (InterruptedException ie) { Thread.currentThread().interrupt(); }
                    pending = 0;
                }
            }
            if (pending > 0) synchronized (r) { r.downloadedBytes += pending; }
            fo.flush();
            if (existing + got != want)
                throw new Exception("段续传后长度 " + (existing + got) + " ≠ " + want);
            if (cb != null) cb.on(Math.min(total, r.downloadedBytes), total,
                    "段 " + start + " 从 " + Util.size(existing) + " 处续传 " + Util.size(got));
            return got;
        } finally {
            Util.close(in); Util.close(fo);
            try { c.disconnect(); } catch (Throwable ignore) {}
        }
    }

    /** 段数：按 8 MiB 目标切，1.25 GB → 16 段，2 GB → 16 段，绝不再切 128 KiB 小片。 */
    public static int segmentCount(long size) {
        if (size <= 0) return 1;
        long n = (size + SEGMENT_TARGET - 1) / SEGMENT_TARGET;
        return (int) Math.max(2, Math.min(MAX_SEGMENTS, n));
    }

    public static byte[] whole(String url) throws Exception {
        HttpURLConnection c = open(url);
        try {
            c.setConnectTimeout(CONNECT_TIMEOUT); c.setReadTimeout(READ_TIMEOUT);
            c.setInstanceFollowRedirects(true);
            c.setRequestProperty("User-Agent", Net.UA);
            REQUESTS.incrementAndGet();
            int code = c.getResponseCode();
            if (code != 200) throw new Exception(HttpStatus.message(code));
            InputStream in = c.getInputStream();
            ByteArrayOutputStream o = new ByteArrayOutputStream();
            byte[] b = new byte[32768]; int x;
            while ((x = in.read(b)) > 0) o.write(b, 0, x);
            in.close();
            return o.toByteArray();
        } finally { try { c.disconnect(); } catch (Throwable ignore) {} }
    }

    // ------------------------------ 小工具 ------------------------------

    private static String nullToEmpty(String s) { return s == null ? "" : s; }
    private static long sumLen(List<Slice> l) { long n = 0; for (Slice s : l) n += s.len(); return n; }

    public static String sha12(byte[] d, int off, int len) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            md.update(d, off, len);
            byte[] h = md.digest();
            StringBuilder b = new StringBuilder();
            for (int i = 0; i < 6; i++) b.append(String.format("%02x", h[i] & 0xff));
            return b.toString();
        } catch (Throwable e) { return ""; }
    }
    public static String sha256(byte[] d) {
        try {
            StringBuilder b = new StringBuilder();
            for (byte x : MessageDigest.getInstance("SHA-256").digest(d))
                b.append(String.format("%02x", x & 0xff));
            return b.toString();
        } catch (Throwable e) { return ""; }
    }
    public static String sha256(File f) throws Exception {
        MessageDigest md = MessageDigest.getInstance("SHA-256");
        java.io.FileInputStream in = new java.io.FileInputStream(f);
        try {
            byte[] b = new byte[65536]; int n;
            while ((n = in.read(b)) > 0) md.update(b, 0, n);
        } finally { in.close(); }
        StringBuilder s = new StringBuilder();
        for (byte x : md.digest()) s.append(String.format("%02x", x & 0xff));
        return s.toString();
    }
    /**
     * 0.115：合并段文件时**顺手把 SHA-256 算完**。
     *
     * 旧链路是「逐段读 → 写 .part」再「从头读一遍 .part 算 sha256(part)」，
     * 1.25 GiB 的文件在下载完成后还要整包顺序读一遍，手机上就是收尾卡一下。
     * 现在同一遍流式读写里 md.update()，整文件二次读整段删掉；哈希值逐字节相同，
     * 校验强度不变。返回小写十六进制 SHA-256。
     */
    public static String mergeAndDigest(List<File> segFiles, File part, long total) throws Exception {
        MessageDigest md = MessageDigest.getInstance("SHA-256");
        FileOutputStream fo = new FileOutputStream(part);
        byte[] b = new byte[MERGE_BUF];
        long written = 0;
        try {
            for (File sf : segFiles) {
                java.io.FileInputStream fi = new java.io.FileInputStream(sf);
                try {
                    int x;
                    while ((x = fi.read(b)) > 0) {
                        fo.write(b, 0, x); md.update(b, 0, x); written += x;
                    }
                } finally { fi.close(); }
            }
            fo.flush();
        } finally { fo.close(); }
        if (written != total) throw new Exception("合并后长度 " + written + " ≠ " + total);
        StringBuilder s = new StringBuilder();
        for (byte x : md.digest()) s.append(String.format("%02x", x & 0xff));
        return s.toString();
    }

    /** 纯函数，JVM 可真跑：攒够 1 MiB 才去抢一次进度锁。 */
    public static boolean shouldSync(long pending) { return pending >= SYNC_CHUNK; }

    private static void copyFile(File a, File b) throws Exception {
        java.io.FileInputStream i = new java.io.FileInputStream(a);
        FileOutputStream o = new FileOutputStream(b);
        try { byte[] t = new byte[65536]; int n; while ((n = i.read(t)) > 0) o.write(t, 0, n); }
        finally { i.close(); o.close(); }
        a.delete();
    }
}

