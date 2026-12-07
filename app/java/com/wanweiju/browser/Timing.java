
package com.wanweiju.browser;

/**
 * 0.24：「挖出请求时间」—— 不再只给一个总 ms，把一次加载拆成可核对的分段。
 *
 * 实现方式：ThreadLocal 打点，Net.fetchRaw 在关键节点 mark()，渲染层结束时 take()。
 * 不改 Net 的公开签名，所有老调用方零感知。
 *
 * 分段：dns（并发 DoH / 系统解析）→ conn（TCP）→ tls（握手）→ ttfb（首字节）
 *      → dl（收完响应体）→ parse（HTML 解码 / 站点预处理）→ render（内核出帧）
 * 未发生的段记 0；UI 只显示真实发生的段，不编造数字。
 */
public final class Timing {
    private Timing() {}

    public static final class T {
        public long dns, conn, tls, ttfb, dl, parse, render;
        public long total;
        public String host = "";
        public boolean viaIp, cached;
        long _start;

        /** 一行分段耗时，给状态栏 / 关于页看 */
        public String line() {
            if (cached) return "帧缓存命中 · 0 ms（未发请求）";
            StringBuilder b = new StringBuilder();
            b.append("总 ").append(total).append(" ms");
            if (dns > 0) b.append(" · DNS ").append(dns);
            if (conn > 0) b.append(" · 连接 ").append(conn);
            if (tls > 0) b.append(" · TLS ").append(tls);
            if (ttfb > 0) b.append(" · 首字节 ").append(ttfb);
            if (dl > 0) b.append(" · 下载 ").append(dl);
            if (parse > 0) b.append(" · 解析 ").append(parse);
            if (render > 0) b.append(" · 渲染 ").append(render);
            b.append(" ms");
            if (viaIp) b.append(" · IP 直连");
            return b.toString();
        }
    }

    private static final ThreadLocal<T> CUR = new ThreadLocal<T>() {
        @Override protected T initialValue() { return null; }
    };

    /** 渲染层在发起加载前调用，开一段新计时 */
    public static T begin(String host) {
        T t = new T();
        t.host = host == null ? "" : host;
        t._start = System.currentTimeMillis();
        CUR.set(t);
        return t;
    }
    /** Net 内部拿到当前计时器（可能为 null，表示调用方不需要计时） */
    public static T cur() { return CUR.get(); }

    /** 打点：累计一段耗时（同名段只记第一次，避免重定向/重试重复累加） */
    public static void mark(String seg, long ms) {
        T t = CUR.get();
        if (t == null || ms < 0) return;
        if ("dns".equals(seg))     { if (t.dns == 0)   t.dns = ms; }
        else if ("conn".equals(seg))  { if (t.conn == 0)  t.conn = ms; }
        else if ("tls".equals(seg))   { if (t.tls == 0)   t.tls = ms; }
        else if ("ttfb".equals(seg))  { if (t.ttfb == 0)  t.ttfb = ms; }
        else if ("dl".equals(seg))    { if (t.dl == 0)    t.dl = ms; }
        else if ("parse".equals(seg)) { if (t.parse == 0) t.parse = ms; }
        else if ("render".equals(seg)){ if (t.render == 0)t.render = ms; }
    }

    /** 结束：算总耗时、清 ThreadLocal */
    public static T end() {
        T t = CUR.get();
        if (t == null) return null;
        t.total = System.currentTimeMillis() - t._start;
        CUR.remove();
        return t;
    }

    /** 缓存命中时也要给 UI 一条记录 */
    public static T cached(String host) {
        T t = new T(); t.cached = true; t.host = host == null ? "" : host; return t;
    }

}

