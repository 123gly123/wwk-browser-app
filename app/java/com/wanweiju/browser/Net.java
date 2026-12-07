
package com.wanweiju.browser;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import javax.net.ssl.HttpsURLConnection;

/**
 * 网络层：取回具体 URL 的字节、正文抽取、翻译端点适配。
 * 搜索不调用任何搜索引擎结果页；翻译也不再硬编码那个连不上的公开端点。
 */
public final class Net {
    private Net() {}
    public static final String UA_MOBILE = "Mozilla/5.0 (Linux; Android 10; Mobile) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0 Mobile Safari/537.36";
    public static final String UA_DESKTOP = "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0 Safari/537.36";
    public static final String UA = UA_MOBILE;

    /**
     * 0.33：自研 HTTP 的 Accept-Language 一律由 LocaleKit 按系统 locale 生成。
     * 调用方显式传了就用调用方的（例如用户关掉「语言随系统」时由 App 层传固定值）。
     * 以前写死 zh-CN，国外站一走 DNS/IP 直连就被要求返回中文，兼容性差。
     */
    private static String acceptLang(java.util.Map<String, String> headers) {
        if (headers != null) for (java.util.Map.Entry<String, String> e : headers.entrySet()) {
            if (e.getKey() != null && "accept-language".equals(e.getKey().toLowerCase(Locale.US))
                    && e.getValue() != null && e.getValue().length() > 0) return e.getValue();
        }
        return LocaleKit.acceptLanguage(LocaleKit.followSystem());
    }

    public static boolean isUrl(String s) {
        String t = s.trim().toLowerCase(Locale.US);
        return t.startsWith("http://") || t.startsWith("https://") || t.startsWith("file://")
            || t.startsWith("about:") || t.startsWith("data:") || t.startsWith("content://");
    }
    /**
     * 完整网址 / 裸域名 -> 可打开的 URL。
     *
     * 0.58 修真 bug：旧正则 ^(www\.|\S+\.[a-z]{2,})(/\S*)?$ 只认「域名 + /路径」，
     * 裸域名一旦带 :端口、?查询、#锚，或长域名后面挂长查询串，就匹配失败 →
     * submit 把它当搜索词丢给搜索引擎 → 搜索页回「URL 不合法」。
     * 这就是「部分域名长的，打开之后显示 URL 不合法」的根因，不是 DNS、不是网络。
     *
     * 改成结构化判定：先切出 authority，逐段校验 host / port，
     * 尾部（/ ? # 及其后任意内容）原样保留。支持多段子域、长域名、端口、
     * 长查询串、锚点、IPv4、localhost、中文 IDN；含空格的一律仍按搜索词处理。
     */
    public static String normalize(String s) {
        if (s == null) return null;
        String t = s.trim();
        if (t.length() == 0 || t.length() > 8192) return null;
        if (isUrl(t)) return t;
        // 协议相对 URL：//host/path —— 先切出 authority，别把 /path 也当 host 校验
        if (t.startsWith("//") && t.length() > 2) {
            String rest = t.substring(2);
            int c2 = -1;
            for (int i = 0; i < rest.length(); i++) {
                char ch = rest.charAt(i);
                if (ch == '/' || ch == '?' || ch == '#') { c2 = i; break; }
            }
            String auth2 = c2 < 0 ? rest : rest.substring(0, c2);
            if (validAuthority(auth2)) return "https:" + t;
            return null;
        }
        // 中间有空白 = 自然语言查询，不当网址
        for (int i = 0; i < t.length(); i++)
            if (Character.isWhitespace(t.charAt(i))) return null;
        int cut = -1;
        for (int i = 0; i < t.length(); i++) {
            char c = t.charAt(i);
            if (c == '/' || c == '?' || c == '#') { cut = i; break; }
        }
        String authority = cut < 0 ? t : t.substring(0, cut);
        if (!validAuthority(authority)) return null;
        return "https://" + t;
    }

    /** authority = [userinfo@]host[:port]；只校验结构，不改写内容 */
    private static boolean validAuthority(String a) {
        if (a == null || a.length() == 0 || a.length() > 512) return false;
        int at = a.lastIndexOf('@');
        String hp = at >= 0 ? a.substring(at + 1) : a;
        if (hp.length() == 0) return false;
        int colon = hp.lastIndexOf(':');
        String host = colon > 0 ? hp.substring(0, colon) : hp;
        String port = colon > 0 ? hp.substring(colon + 1) : "";
        if (port.length() > 0 && !port.matches("\\d+")) return false;
        String hl = host.toLowerCase(Locale.US);
        while (hl.endsWith(".")) hl = hl.substring(0, hl.length() - 1);
        if (hl.equals("localhost")) return true;
        // IPv4 / IPv6 字面量
        if (hl.matches("\\d+\\.\\d+\\.\\d+\\.\\d+")) return true;
        if (hl.startsWith("[") && hl.endsWith("]")) return true;
        if (hl.indexOf('.') < 0) return false;   // 单英文词交给 wordToUrl，不在这儿猜
        String[] segs = hl.split("\\.", -1);
        if (segs.length < 2) return false;
        String tld = segs[segs.length - 1];
        if (!tld.matches("[a-z]{2,24}") && !tld.matches("[\\p{L}]{2,}")) return false;
        for (String seg : segs) {
            if (seg.length() == 0 || seg.length() > 63) return false;
            if (seg.startsWith("-") || seg.endsWith("-")) return false;
            if (!seg.matches("[a-z0-9\\-_\\p{L}\\p{N}]+")) return false;
        }
        return true;
    }
    /** 纯 ASCII 单词（Windy / github / md n）按浏览器地址栏习惯直达域名，而不是丢去搜本地索引 */
    public static String wordToUrl(String s) {
        String t = s.trim();
        if (!t.matches("[A-Za-z0-9][A-Za-z0-9\\-]{0,30}")) return null;
        String low = t.toLowerCase(Locale.US);
        if (low.startsWith("www.")) low = low.substring(4);
        if (low.indexOf('.') >= 0) return "https://" + low;
        return "https://www." + low + ".com";
    }

    public static class Page {
        public byte[] data;
        public String type, charset, finalUrl;
    }

    /**
     * 0.36：给翻译引擎池用的带超时 GET（不走自研 DNS 线路，系统直连即可）。
     * 与 getText 同为取文本，只是超时可指定，避免公共端点慢时拖住整页翻译。
     */
    public static String fetchText(String url, int timeout) throws Exception {
        Page p = fetch(url, timeout);
        return Util.decode(p.data);
    }

    /**
     * 0.36：POST JSON。LibreTranslate / SimplyTranslate 这类开源翻译端点是
     * POST /translate + application/json，旧的 Net 只有 GET，得补一个。
     * 自写请求头（UA / Accept-Language 跟 LocaleKit），默认证书校验不关闭。
     */
    public static String postJson(String url, String json, int timeout) throws Exception {
        java.net.HttpURLConnection c = null;
        java.io.InputStream in = null;
        try {
            c = (java.net.HttpURLConnection) new URL(url).openConnection();
            c.setRequestMethod("POST");
            c.setConnectTimeout(timeout);
            c.setReadTimeout(timeout);
            c.setInstanceFollowRedirects(true);
            c.setDoOutput(true);
            c.setRequestProperty("Content-Type", "application/json; charset=UTF-8");
            c.setRequestProperty("Accept", "application/json,text/plain,*/*");
            c.setRequestProperty("User-Agent", Foreign.ua(url, Foreign.mode()));
            c.setRequestProperty("Accept-Language", LocaleKit.acceptLanguage(LocaleKit.followSystem()));
            c.setRequestProperty("Accept-Encoding", "identity");
            byte[] body = json.getBytes("UTF-8");
            c.setFixedLengthStreamingMode(body.length);
            c.getOutputStream().write(body);
            c.getOutputStream().flush();
            int code = c.getResponseCode();
            in = (code >= 200 && code < 400) ? c.getInputStream() : c.getErrorStream();
            java.io.ByteArrayOutputStream bo = new java.io.ByteArrayOutputStream();
            if (in != null) {
                byte[] buf = new byte[4096]; int n;
                while ((n = in.read(buf)) > 0) bo.write(buf, 0, n);
            }
            if (code < 200 || code >= 400) throw new Exception(HttpStatus.message(code));
            return Util.decode(bo.toByteArray());
        } finally {
            if (in != null) try { in.close(); } catch (Throwable ignore) {}
            if (c != null) try { c.disconnect(); } catch (Throwable ignore) {}
        }
    }

    public static String getText(String url) throws Exception {
        Page p = fetch(url, 15000);
        return Util.decode(p.data);
    }

    /**
     * 0.12：取回字节的完整结果，供 WebView 主文档代理用。
     * headers 可传入 Cookie / Range 等；响应头原样带回，方便回灌 CookieManager。
     */
    public static class Raw {
        public byte[] data = new byte[0];
        public String type = "", charset = "", finalUrl = "", contentType = "";
        public int code = 200;
        public Map<String, List<String>> headers = new HashMap<String, List<String>>();
        public boolean viaIp = false;
    }

    public static Page fetch(String url, int timeout) throws Exception {
        timeout = Peak.fetchTimeout(timeout);   // 0.30 晚高峰放宽，避免丢包被误判失败再重试
        Raw r = fetchRaw(url, timeout, null, 8 * 1024 * 1024);
        Page p = new Page();
        p.data = r.data; p.finalUrl = r.finalUrl; p.type = r.type; p.charset = r.charset;
        return p;
    }

    /** 走自研 DNS 层的 GET：正常连原域名，DNS/连接失败时自动换 IP 直连救回来 */
    public static Raw fetchRaw(String url, int timeout, Map<String, String> headers, long maxBytes) throws Exception {
        timeout = Peak.fetchTimeout(timeout);   // 0.30
        // 0.13：先把 m.sogou.com.web 这类「DNS 搜索域污染」剥掉再连，
        // 否则系统 resolver 会拿带后缀的域名去查，永远 ERR_NAME_NOT_RESOLVED。
        String cleaned = Dns.cleanUrl(url);
        String u = cleaned == null ? url : cleaned;
        boolean everViaIp = false;
        for (int hop = 0; hop < 8; hop++) {
            URL base = new URL(u);
            String host = base.getHost();
            // ① 并发预热：系统 + 4 路 DoH 赛跑，系统缓存热了正常路径就快；
            //    系统挂了也提前拿到备用 IP，下面失败时可立刻换。
            long dns0 = System.currentTimeMillis();
            Dns.Answer ans = (host == null || host.length() == 0) ? null : Dns.lookup(host);
            Timing.mark("dns", System.currentTimeMillis() - dns0);
            One one = null;
            // ① 系统 DNS 没解析出来、但 DoH 给了 IP：直接走自写 HTTP/1.1。
            //    连 IP、Host 头与 SNI 都用原域名、证书按 SAN 校验，
            //    整个过程完全不触发系统 getaddrinfo —— 这才是「DNS 太烂」的根治。
            if (ans != null && !ans.system && !ans.ips.isEmpty()) {
                try { one = socketViaIp(u, ans, timeout, headers, maxBytes); }
                catch (Throwable ignore) { one = null; }
            }
            // ② 系统解析正常：走 HttpURLConnection（支持 HTTP/2，证书零削弱）
            if (one == null) {
                try {
                    one = once(u, timeout, headers, maxBytes);
                } catch (Exception first) {
                    if (ans == null || ans.ips.isEmpty() || !isDnsish(first)) throw first;
                    one = socketViaIp(u, ans, timeout, headers, maxBytes);
                    if (one == null) throw first;
                }
            }
            everViaIp |= one.viaIp;
            int code = one.code;
            if (code >= 300 && code < 400) {
                String loc = firstHeader(one.headers, "Location");
                if (loc == null) throw new Exception("重定向无 Location");
                String orig = u;
                if (loc.startsWith("//")) loc = base.getProtocol() + ":" + loc;
                else if (loc.startsWith("/")) loc = base.getProtocol() + "://" + host
                        + (base.getPort() > 0 ? ":" + base.getPort() : "") + loc;
                else if (!loc.startsWith("http")) loc = new URL(new URL(orig), loc).toString();
                u = loc;
                continue;
            }
            if (code >= 400) throw new Exception(HttpStatus.message(code));
            Raw r = new Raw();
            r.data = one.data; r.code = code; r.finalUrl = u;
            r.contentType = one.contentType == null ? "" : one.contentType;
            r.type = r.contentType; r.charset = charsetOf(r.contentType);
            r.headers = one.headers; r.viaIp = everViaIp;
            return r;
        }
        throw new Exception("重定向次数过多");
    }

    private static final class One {
        int code; byte[] data; String contentType;
        Map<String, List<String>> headers = new HashMap<String, List<String>>();
        boolean viaIp;
    }

    /** 单次请求（连原域名） */
    private static One once(String url, int timeout, Map<String, String> headers, long maxBytes) throws Exception {
        return request(url, null, false, timeout, headers, maxBytes);
    }

    /**
     * 用 DoH 给的 IP 直连，自己发 HTTP/1.1 请求。
     * HttpURLConnection 不允许覆盖 Host 头（受限头），连 IP 时服务器会收到 Host: 1.2.3.4
     * 从而返回错误页 / 403；这里手写请求头，Host 和 TLS SNI 都是原域名。
     */
    private static One socketViaIp(String url, Dns.Answer ans, int timeout,
                                   Map<String, String> headers, long maxBytes) {
        for (int i = 0; i < ans.ips.size() && i < 3; i++) {
            String ip = ans.ips.get(i);
            try { return socketOnce(url, ip, timeout, headers, maxBytes); }
            catch (Exception e) { Dns.noteIp(ip, false); /* 换下一个 IP */ }
        }
        return null;
    }

    private static One socketOnce(String url, String ip, int timeout,
                                  Map<String, String> headers, long maxBytes) throws Exception {
        URL u = new URL(url);
        boolean https = "https".equalsIgnoreCase(u.getProtocol());
        int port = u.getPort() > 0 ? u.getPort() : (https ? 443 : 80);
        final String host = u.getHost();
        String path = u.getFile();
        if (path == null || path.length() == 0) path = "/";
        String hostHeader = host + (u.getPort() > 0 ? ":" + u.getPort() : "");

        // 0.27：优先取预连接（已 TCP 连好），省掉一次 connect RTT
        java.net.Socket plain = WarmConn.take(host, ip, port);
        boolean reused = plain != null;
        if (plain == null) plain = new java.net.Socket();
        try {
            if (!reused) {
                long conn0 = System.currentTimeMillis();
                plain.connect(new java.net.InetSocketAddress(java.net.InetAddress.getByName(ip), port), timeout);
                Timing.mark("conn", System.currentTimeMillis() - conn0);
            } else {
                Timing.mark("conn", 0);      // 预连接命中：这一段是 0
            }
            Dns.noteIp(ip, true);
            plain.setSoTimeout(timeout);
            java.net.Socket sock = plain;
            if (https) {
                javax.net.ssl.SSLSocketFactory f =
                    (javax.net.ssl.SSLSocketFactory) javax.net.ssl.SSLSocketFactory.getDefault();
                // createSocket(已连接 socket, 原域名, port, true)：底层不再查 DNS，
                // 第二个参数只用于 TLS SNI，正是作者们要的。
                javax.net.ssl.SSLSocket ssl =
                    (javax.net.ssl.SSLSocket) f.createSocket(plain, host, port, true);
                ssl.setSoTimeout(timeout);
                long tls0 = System.currentTimeMillis();
                ssl.startHandshake();
                Timing.mark("tls", System.currentTimeMillis() - tls0);
                // 绝不无条件放行：证书 SAN/CN 必须属于原域名
                if (!Dns.sanVerifier(host).verify(ip, ssl.getSession()))
                    throw new Exception("证书 SAN 不属于 " + host);
                sock = ssl;
            }

            StringBuilder rq = new StringBuilder();
            rq.append("GET ").append(path).append(" HTTP/1.1\r\n");
            rq.append("Host: ").append(hostHeader).append("\r\n");
            rq.append("User-Agent: ").append(Foreign.ua(url, Foreign.mode())).append("\r\n");
            rq.append("Accept: text/html,application/xhtml+xml,application/xml,text/plain,application/json,*/*\r\n");
            rq.append("Accept-Language: ").append(acceptLang(headers)).append("\r\n");
            rq.append("Accept-Encoding: identity\r\n");
            rq.append("Connection: close\r\n");
            if (headers != null) for (Map.Entry<String, String> e : headers.entrySet()) {
                String k = e.getKey();
                if (k == null || e.getValue() == null) continue;
                String kl = k.toLowerCase(Locale.US);
                if (kl.equals("host") || kl.equals("connection") || kl.equals("accept-encoding")
                    || kl.equals("content-length") || kl.equals("accept-language")) continue;
                rq.append(k).append(": ").append(e.getValue()).append("\r\n");
            }
            rq.append("\r\n");
            sock.getOutputStream().write(rq.toString().getBytes("UTF-8"));
            sock.getOutputStream().flush();

            long ttfb0 = System.currentTimeMillis();
            java.io.BufferedInputStream bin = new java.io.BufferedInputStream(sock.getInputStream(), 8192);
            String status = line(bin);
            Timing.mark("ttfb", System.currentTimeMillis() - ttfb0);
            if (status == null) throw new Exception("空响应");
            // HTTP/1.1 200 OK
            int sp = status.indexOf(' ');
            int code = 200;
            if (sp > 0) {
                int sp2 = status.indexOf(' ', sp + 1);
                String num = sp2 > 0 ? status.substring(sp + 1, sp2) : status.substring(sp + 1);
                try { code = Integer.parseInt(num.trim()); } catch (Exception ignore) {}
            }
            Map<String, List<String>> hs = new HashMap<String, List<String>>();
            String l;
            while ((l = line(bin)) != null && l.length() > 0) {
                int c = l.indexOf(':');
                if (c <= 0) continue;
                String k = l.substring(0, c).trim().toLowerCase(Locale.US);
                String v = l.substring(c + 1).trim();
                List<String> vs = hs.get(k);
                if (vs == null) { vs = new ArrayList<String>(); hs.put(k, vs); }
                vs.add(v);
            }
            String ct = firstHeader(hs, "Content-Type");
            boolean chunked = "chunked".equalsIgnoreCase(
                    firstHeader(hs, "Transfer-Encoding") == null ? "" : firstHeader(hs, "Transfer-Encoding"));
            boolean gzip = "gzip".equalsIgnoreCase(
                    firstHeader(hs, "Content-Encoding") == null ? "" : firstHeader(hs, "Content-Encoding"));
            long len = -1;
            try { String s = firstHeader(hs, "Content-Length"); if (s != null) len = Long.parseLong(s); }
            catch (Exception ignore) {}

            long sdl0 = System.currentTimeMillis();
            java.io.ByteArrayOutputStream bo = new java.io.ByteArrayOutputStream();
            if (chunked) {
                while (true) {
                    String sizeLine = line(bin);
                    if (sizeLine == null) break;
                    int semi = sizeLine.indexOf(';');
                    if (semi > 0) sizeLine = sizeLine.substring(0, semi);
                    int sz;
                    try { sz = Integer.parseInt(sizeLine.trim(), 16); }
                    catch (Exception e) { break; }
                    if (sz == 0) { line(bin); break; }   // 末尾 \r\n
                    long left = sz;
                    byte[] b = new byte[8192];
                    while (left > 0 && bo.size() < maxBytes) {
                        int n = bin.read(b, 0, (int) Math.min(b.length, left));
                        if (n < 0) break;
                        bo.write(b, 0, n); left -= n;
                    }
                    line(bin);   // chunk 后的 \r\n
                    if (bo.size() >= maxBytes) break;
                }
            } else if (len > 0) {
                long left = Math.min(len, maxBytes);
                byte[] b = new byte[8192];
                while (left > 0) {
                    int n = bin.read(b, 0, (int) Math.min(b.length, left));
                    if (n < 0) break;
                    bo.write(b, 0, n); left -= n;
                }
            } else {
                byte[] b = new byte[8192]; int n;
                while ((n = bin.read(b)) >= 0 && bo.size() < maxBytes) bo.write(b, 0, n);
            }
            byte[] data = bo.toByteArray();
            Timing.mark("dl", System.currentTimeMillis() - sdl0);
            if (gzip && data.length > 0) {
                try {
                    java.util.zip.GZIPInputStream gz =
                        new java.util.zip.GZIPInputStream(new java.io.ByteArrayInputStream(data));
                    java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
                    byte[] b = new byte[8192]; int n;
                    while ((n = gz.read(b)) > 0) out.write(b, 0, n);
                    data = out.toByteArray();
                } catch (Exception ignore) {}
            }
            One o = new One();
            o.code = code; o.viaIp = true; o.data = data;
            o.contentType = ct == null ? "" : ct;
            o.headers = hs;
            return o;
        } finally {
            try { plain.close(); } catch (Exception ignore) {}
        }
    }

    /** 读一行 HTTP 头（不含 \r\n），ISO-8859-1 保真 */
    private static String line(java.io.InputStream in) throws java.io.IOException {
        java.io.ByteArrayOutputStream b = new java.io.ByteArrayOutputStream();
        int c;
        while ((c = in.read()) >= 0) {
            if (c == '\n') break;
            if (c != '\r') b.write(c);
            if (b.size() > 8192) break;
        }
        if (c < 0 && b.size() == 0) return null;
        return new String(b.toByteArray(), "ISO-8859-1");
    }

    private static One request(String url, String originalHost, boolean viaIp, int timeout,
                               Map<String, String> headers, long maxBytes) throws Exception {
        HttpURLConnection c = null;
        InputStream in = null;
        try {
            URL u = new URL(url);
            c = (HttpURLConnection) u.openConnection();
            c.setRequestMethod("GET");
            c.setConnectTimeout(timeout);
            c.setReadTimeout(timeout);
            c.setInstanceFollowRedirects(false);
            c.setRequestProperty("User-Agent", Foreign.ua(url, Foreign.mode()));
            c.setRequestProperty("Accept", "text/html,application/xhtml+xml,application/xml,text/plain,application/json,*/*");
            c.setRequestProperty("Accept-Language", acceptLang(headers));
            c.setRequestProperty("Accept-Encoding", "identity");
            if (originalHost != null && originalHost.length() > 0) {
                try { c.setRequestProperty("Host", originalHost); } catch (Throwable ignore) {}
            }
            if (headers != null) for (Map.Entry<String, String> e : headers.entrySet())
                if (e.getKey() != null && e.getValue() != null)
                    try { c.setRequestProperty(e.getKey(), e.getValue()); } catch (Throwable ignore) {}
            if (viaIp && c instanceof HttpsURLConnection) {
                // 不无条件放行：校验证书 SAN / CN 是否属于原 host
                ((HttpsURLConnection) c).setHostnameVerifier(Dns.sanVerifier(originalHost));
            }
            long req0 = System.currentTimeMillis();
            int code = c.getResponseCode();
            Timing.mark("ttfb", System.currentTimeMillis() - req0);
            One o = new One(); o.code = code; o.viaIp = viaIp;
            o.contentType = c.getHeaderField("Content-Type");
            Map<String, List<String>> hs = c.getHeaderFields();
            if (hs != null) for (Map.Entry<String, List<String>> e : hs.entrySet()) {
                if (e.getKey() == null) continue;
                o.headers.put(e.getKey().toLowerCase(Locale.US), new ArrayList<String>(e.getValue()));
            }
            in = code >= 400 ? c.getErrorStream() : c.getInputStream();
            if (in == null) return o;
            long dl0 = System.currentTimeMillis();
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] b = new byte[8192]; int n;
            while ((n = in.read(b)) > 0 && out.size() < maxBytes) out.write(b, 0, n);
            o.data = out.toByteArray();
            Timing.mark("dl", System.currentTimeMillis() - dl0);
            return o;
        } finally {
            Util.close(in);
            if (c != null) try { c.disconnect(); } catch (Exception ignore) {}
        }
    }

    private static boolean isDnsish(Exception e) {
        if (e == null) return false;
        String n = e.getClass().getSimpleName().toLowerCase(Locale.US);
        String m = (e.getMessage() == null ? "" : e.getMessage().toLowerCase(Locale.US));
        return n.contains("unknownhost") || n.contains("sockettimeout") || n.contains("connectexception")
            || n.contains("socketexception") || m.contains("unable to resolve host")
            || m.contains("failed to connect") || m.contains("timed out") || m.contains("enotfound")
            || m.contains("no address associated");
    }
    private static String firstHeader(Map<String, List<String>> h, String key) {
        List<String> v = h == null ? null : h.get(key.toLowerCase(Locale.US));
        return (v == null || v.isEmpty()) ? null : v.get(0);
    }

    private static String charsetOf(String ct) {
        if (ct == null) return null;
        Matcher m = Pattern.compile("(?i)charset=[\"']?([a-z0-9\\-_]+)").matcher(ct);
        return m.find() ? m.group(1) : null;
    }

    /* ---------------------------- 第三方正文抓取 ---------------------------- */
    public static String article(String url) throws Exception {
        String html = getText(url);
        String body = html;
        Matcher m = Pattern.compile("(?is)<(?:article|main)[^>]*>(.*?)</(?:article|main)>").matcher(html);
        if (m.find()) body = m.group(1);
        String text = Util.strip(body);
        if (text.length() < 40) text = Util.strip(html);
        if (text.length() > 30000) text = text.substring(0, 30000) + "\n\n…（正文过长已截断）";
        return text;
    }

    /* ------------------------------ 翻译 ------------------------------ */
    /**
     * 0.29：整句翻译，不再是 the→这 / a→一个 的逐词拼接。
     * endpoint 空   -> Translator 离线整句规则（句型 + 短语整块 + 领域上下文）
     * endpoint 填了 -> Translator.viaService 把**整段**原文和网页上下文一起交给自己的服务
     * 服务失败会回退离线并标注，不空白、不假装成功。
     */
    public static String translate(String text, String to, String endpoint) throws Exception {
        return translateWithCtx(text, to, endpoint, new Translator.Ctx("", "", ""));
    }
    public static String translateWithCtx(String text, String to, String endpoint,
                                          Translator.Ctx ctx) throws Exception {
        String[] parts = split(text, 700);
        StringBuilder out = new StringBuilder();
        boolean offline = endpoint == null || endpoint.trim().length() == 0;
        boolean serviced = false, fell = false;
        for (String p : parts) {
            if (p.trim().length() == 0) { out.append(p); continue; }
            if (offline) { out.append(Translator.translate(p, ctx)); continue; }
            try {
                out.append(Translator.viaService(p, ctx, endpoint));
                serviced = true;
            } catch (Exception e) {
                fell = true;
                out.append(Translator.translate(p, ctx));   // 服务挂了也出整句，不退回逐词
            }
        }
        String head;
        if (offline) head = "【离线整句规则 · 非 AI；要按上下文智能的译文，请在翻译设置里填整句服务】\n\n";
        else if (fell) head = "【整句服务部分失败 · 失败段已用离线规则补齐】\n\n";
        else head = serviced ? "【自定义整句服务 · 已带网页上下文】\n\n" : "";
        return head + out.toString();
    }

    private static String[] split(String s, int n) {
        if (s.length() <= n) return new String[] { s };
        List<String> r = new ArrayList<String>();
        for (int i = 0; i < s.length(); i += n) {
            int end = Math.min(i + n, s.length());
            if (end < s.length()) {
                for (int k = end; k > end - 80 && k > i; k--) {
                    char c = s.charAt(k - 1);
                    if (c == '\n' || c == '。' || c == '.' || c == '！' || c == '？' || c == ' ') { end = k; break; }
                }
            }
            r.add(s.substring(i, end));
            i = end - 1;
        }
        return r.toArray(new String[0]);
    }

    /** 兼容旧调用：委托整句引擎 */
    public static String offlineTranslate(String text, String to) {
        return Translator.translate(text, new Translator.Ctx("", "", ""));
    }

    /* -------------------------------- 词典 -------------------------------- */
    /** 0.29：查内置 8600+ 词库（含用户导入 / GitHub 领域义），不再只有百来条小表 */
    public static String dict(String word, String endpoint) throws Exception {
        String w = word.trim().toLowerCase(Locale.US);
        StringBuilder out = new StringBuilder();
        if (endpoint != null && endpoint.trim().length() > 0) {
            String u = endpoint.replace("{w}", URLEncoder.encode(w, "UTF-8"));
            try { String r = Util.decode(fetch(u, 5000).data); out.append(r.length() > 4000 ? r.substring(0, 4000) : r).append("\n\n"); }
            catch (Exception ignore) {}
        }
        String zh = Lexicon.lookup(w, "");
        String git = Lexicon.GIT.get(w);
        if (zh != null) out.append(w).append("  →  ").append(zh).append("\n");
        if (git != null && !git.equals(zh)) out.append("GitHub 语境  →  ").append(git).append("\n");
        String ph = Lexicon.PHRASES.get(w);
        if (ph != null) out.append("短语  →  ").append(ph).append("\n");
        if (zh == null && git == null && ph == null)
            out.append("内置词库未收录「").append(word.trim()).append("」\n");
        out.append("\n（内置 ").append(Lexicon.size()).append("+ 条；用户词 ").append(Lexicon.userSize())
           .append(" 条；牛津/朗文等版权释义不内置。翻译设置里可导入 en=zh 词条扩充。）");
        return out.toString();
    }

}

