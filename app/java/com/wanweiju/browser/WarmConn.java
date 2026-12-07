
package com.wanweiju.browser;

import java.net.InetSocketAddress;
import java.net.Socket;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * 0.27「网页浏览更加快」：自研预连接池 + 同域预取。
 *
 * 自研 DNS 走 IP 直连时每次都要重新 TCP 三次握手（+ 常见 1 个 RTT），
 * 再 TLS 握手。这层在页面打开后，对同域链接**提前把 TCP 连好**放进池里，
 * 用户真点开时 Net.socketOnce 直接取用，省掉 connect 那一程。
 *
 * 有意只复用「已连接、未写过请求」的 plain Socket，不做 keep-alive 响应复用：
 * 响应体解析、chunked、gzip、服务端关连接的边界太多，复用错了会串页。
 * 池内 socket 15 秒过期，用完即弃，绝不把脏连接交出去。
 *
 * 全部自己写，不依赖任何 SDK；证书 SAN 校验仍在 Net 里照常做。
 */
public final class WarmConn {
    private WarmConn() {}

    private static final class E {
        Socket s; long at;
        E(Socket s) { this.s = s; at = System.currentTimeMillis(); }
    }
    private static final Map<String, E> POOL = new HashMap<String, E>();
    private static final long TTL = 15 * 1000L;
    private static final ExecutorService POOLER = Executors.newFixedThreadPool(2, new java.util.concurrent.ThreadFactory() {
        private int n = 1;
        public Thread newThread(Runnable r) {
            Thread t = new Thread(r, "wwk-warmconn-" + (n++)); t.setDaemon(true); return t;
        }
    });

    private static String key(String host, String ip, int port) { return host + "|" + ip + "|" + port; }

    /** 后台预连：拿到自研 DNS 的 IP 后调用 */
    public static void warm(final String host, final String ip, final int port) {
        if (host == null || ip == null) return;
        final String k = key(host, ip, port);
        synchronized (POOL) { if (POOL.containsKey(k)) return; }
        POOLER.submit(new Runnable() {
            public void run() {
                Socket s = null;
                try {
                    s = new Socket();
                    s.connect(new InetSocketAddress(ip, port), 2200);
                    s.setSoTimeout(6000);
                    synchronized (POOL) {
                        if (POOL.size() > 24) {
                            java.util.Iterator<Map.Entry<String, E>> it = POOL.entrySet().iterator();
                            if (it.hasNext()) { close(it.next().getValue().s); it.remove(); }
                        }
                        POOL.put(k, new E(s));
                    }
                } catch (Throwable e) { close(s); }
            }
        });
    }

    /** 取一条可用预连接；没有或过期返回 null（调用方自己新建） */
    public static Socket take(String host, String ip, int port) {
        String k = key(host, ip, port);
        synchronized (POOL) {
            E e = POOL.remove(k);
            if (e == null) return null;
            if (System.currentTimeMillis() - e.at > TTL || e.s == null
                    || e.s.isClosed() || !e.s.isConnected()) { close(e.s); return null; }
            return e.s;
        }
    }

    public static int size() { synchronized (POOL) { return POOL.size(); } }

    /**
     * 页面解析后调用：同域链接预取 HTML + 预连 + 自研 DNS 预热。
     * 0.135 提速修复：旧版硬编码只取 4 条，ProConfig「同域预取更积极」
     * （8/16 条）形同虚设；改为按配置取满，且先用 Dns.warm 批量预热同域
     * （同一域名只解析一次），再逐条预取，点下一条更少等首包。
     */
    public static void prefetch(final String html, final String base) {
        if (html == null || base == null) return;
        // 晚高峰：当前页面还在加载时，预取先让路，不跟主文档抢连接
        if (Peak.shouldYield()) return;
        POOLER.submit(new Runnable() {
            public void run() {
                try {
                    int max;
                    try { max = ProConfig.prefetchMax(); } catch (Throwable ignore) { max = 8; }
                    String[] us = Prefetch.sameHostLinks(html, base, max);
                    if (us.length == 0) return;

                    // ① 先把这批链接里的域名去重，一次性批量预热 DNS（同域名只解析一次）
                    Set<String> hosts = new LinkedHashSet<String>();
                    for (String u : us) {
                        try {
                            String h = new java.net.URL(u).getHost();
                            if (h != null && h.length() > 0) hosts.add(h.toLowerCase(java.util.Locale.US));
                        } catch (Throwable ignore) {}
                    }
                    if (!hosts.isEmpty())
                        try { Dns.warm(hosts.toArray(new String[hosts.size()])); } catch (Throwable ignore) {}

                    // ② 逐条预取 HTML；已有缓存就跳过，用自研 DNS 结果顺带预连
                    for (String u : us) {
                        try {
                            if (FastRender.bytesGet(u) != null) continue;
                            java.net.URL uu = new java.net.URL(u);
                            String host = uu.getHost();
                            Dns.Answer ans = Dns.lookup(host);
                            if (ans != null && !ans.ips.isEmpty())
                                warm(host, ans.ips.get(0),
                                        "https".equalsIgnoreCase(uu.getProtocol()) ? 443 : 80);
                            Net.Page pg = Net.fetch(u, 4500);
                            if (pg != null && pg.data != null) FastRender.bytesPut(u, pg.data);
                        } catch (Throwable ignore) {}
                    }
                } catch (Throwable ignore) {}
            }
        });
    }

    private static void close(Socket s) { try { if (s != null) s.close(); } catch (Throwable ignore) {} }
}

