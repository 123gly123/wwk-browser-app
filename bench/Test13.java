import com.wanweiju.browser.*;
import java.io.*;
import java.lang.reflect.*;
import java.net.*;
import java.util.*;

public class Test13 {
    static int pass = 0, fail = 0;
    static void ok(String name, boolean v) {
        System.out.println((v ? "  ✓ " : "  ✗ ") + name);
        if (v) pass++; else fail++;
    }
    static volatile String lastRequest = "";

    public static void main(String[] args) throws Exception {
        System.out.println("=== 1. DNS 搜索域污染（截图里的 m.sogou.com.web）===");
        String shot = "http://m.sogou.com.web/searchList.jsp?keyword=%E5%A4%AA%E9%98%B3";
        ok("截图 URL 净化 → m.sogou.com",
                "http://m.sogou.com/searchList.jsp?keyword=%E5%A4%AA%E9%98%B3".equals(Dns.cleanUrl(shot)));
        ok("host 净化", "m.sogou.com".equals(Dns.cleanHost("m.sogou.com.web")));
        ok("www.baidu.com.lan → www.baidu.com",
                "www.baidu.com".equals(Dns.cleanHost("www.baidu.com.lan")));
        ok("www.windy.com.local → www.windy.com",
                "www.windy.com".equals(Dns.cleanHost("www.windy.com.local")));
        ok("https 也净化", "https://www.zhihu.com/hot".equals(Dns.cleanUrl("https://www.zhihu.com.wlan/hot")));
        ok("端口与查询保留", "http://a.com:8080/p?x=1".equals(Dns.cleanUrl("http://a.com:8080.web/p?x=1")));
        ok("真实域名 example.com 不动", Dns.cleanUrl("https://example.com/a") == null
                || "https://example.com/a".equals(Dns.cleanUrl("https://example.com/a")));
        ok("两段域名 site.web 不动", Dns.cleanUrl("http://site.web/") == null
                || "http://site.web/".equals(Dns.cleanUrl("http://site.web/")));
        ok("非 TLD 前段 foo.bar.web 不误剥", Dns.cleanUrl("http://foo.bar.web/") == null
                || "http://foo.bar.web/".equals(Dns.cleanUrl("http://foo.bar.web/")));
        ok("纯 IP 不动", Dns.cleanUrl("http://127.0.0.1:8080/x") == null
                || "http://127.0.0.1:8080/x".equals(Dns.cleanUrl("http://127.0.0.1:8080/x")));

        System.out.println("=== 2. 自写 HTTP/1.1：连 IP，Host/SNI 仍是原域名 ===");
        final int port = 18741;
        final ServerSocket ss = new ServerSocket(port, 5, InetAddress.getByName("127.0.0.1"));
        Thread srv = new Thread(new Runnable() {
            public void run() {
                try {
                    for (int i = 0; i < 2; i++) {
                        Socket c = ss.accept();
                        ByteArrayOutputStream b = new ByteArrayOutputStream();
                        InputStream in = c.getInputStream();
                        int n;
                        while ((n = in.read()) >= 0) {
                            b.write(n);
                            byte[] a = b.toByteArray();
                            if (a.length >= 4 && a[a.length-4]=='\r' && a[a.length-3]=='\n'
                                && a[a.length-2]=='\r' && a[a.length-1]=='\n') break;
                        }
                        lastRequest = new String(b.toByteArray(), "ISO-8859-1");
                        byte[] body = "{\"ok\":true,\"from\":\"wwj-socket\"}".getBytes("UTF-8");
                        int half = 12;
                        ByteArrayOutputStream r = new ByteArrayOutputStream();
                        r.write(("HTTP/1.1 200 OK\r\nContent-Type: application/json\r\n"
                               + "Transfer-Encoding: chunked\r\nConnection: close\r\n\r\n").getBytes("UTF-8"));
                        r.write((Integer.toHexString(half) + "\r\n").getBytes());
                        r.write(body, 0, half); r.write("\r\n".getBytes());
                        r.write((Integer.toHexString(body.length-half) + "\r\n").getBytes());
                        r.write(body, half, body.length-half); r.write("\r\n".getBytes());
                        r.write("0\r\n\r\n".getBytes());
                        c.getOutputStream().write(r.toByteArray());
                        c.getOutputStream().flush();
                        c.close();
                    }
                    ss.close();
                } catch (Exception e) {}
            }
        });
        srv.setDaemon(true); srv.start();

        // 反射调私有的 socketOnce：URL 用「假域名」，IP 用本机 → 证明 Host 头不被改成 IP
        Method so = Net.class.getDeclaredMethod("socketOnce", String.class, String.class,
                int.class, Map.class, long.class);
        so.setAccessible(true);
        Map<String,String> h = new HashMap<String,String>();
        h.put("Cookie", "sid=abc; uid=7");
        Object one = so.invoke(null, "http://fake.example.com:" + port + "/p?q=1",
                "127.0.0.1", 3000, h, 1024 * 1024L);
        Class<?> oc = one.getClass();
        Field fc = oc.getDeclaredField("code"); fc.setAccessible(true);
        Field fd = oc.getDeclaredField("data"); fd.setAccessible(true);
        Field fv = oc.getDeclaredField("viaIp"); fv.setAccessible(true);
        int code = fc.getInt(one);
        byte[] data = (byte[]) fd.get(one);
        String body = new String(data, "UTF-8");
        ok("HTTP 状态 200", code == 200);
        ok("chunked 解码完整", body.equals("{\"ok\":true,\"from\":\"wwj-socket\"}"));
        ok("标记为 IP 直连", fv.getBoolean(one));
        ok("Host 头是原域名而不是 IP", lastRequest.contains("Host: fake.example.com:" + port));
        ok("Cookie 透传", lastRequest.contains("Cookie: sid=abc; uid=7"));
        ok("请求行含路径与查询", lastRequest.contains("GET /p?q=1 HTTP/1.1"));
        ok("不发送 Accept-Encoding: gzip", !lastRequest.toLowerCase().contains("accept-encoding: gzip"));

        // 端到端：正常路径（HttpURLConnection）也没被改坏
        Net.Raw raw = Net.fetchRaw("http://127.0.0.1:" + port + "/again", 3000, null, 1024*1024L);
        ok("fetchRaw 正常路径仍可用", raw.code == 200 && new String(raw.data,"UTF-8").contains("wwj-socket"));

        System.out.println("=== 3. 开放 URL 清单解析（自研发现层）===");
        String cc = "{\"urlkey\":\"com,example)/a\",\"timestamp\":\"20250101\",\"url\":\"https://www.example.com/a\",\"status\":\"200\"}\n"
                  + "{\"url\":\"https://blog.csdn.net/x/1\",\"status\":\"200\"}\n"
                  + "{\"url\":\"https://juejin.cn/post/9\",\"status\":\"200\"}\n";
        List<String> urls = Discover.urlsFrom(cc, 50);
        ok("CC JSON 抽出 3 条", urls.size() == 3);
        ok("含 CSDN / 掘金", urls.toString().contains("blog.csdn.net") && urls.toString().contains("juejin.cn"));
        String cdx = "[[\"original\"],[\"https://www.zhihu.com/question/1\"],[\"https://www.bilibili.com/video/2\"]]";
        List<String> u2 = Discover.urlsFrom(cdx, 50);
        ok("Wayback CDX 纯文本也能吃", u2.size() >= 2);
        ok("排除清单服务自身链接",
                Discover.urlsFrom("{\"url\":\"https://index.commoncrawl.org/x\"}", 10).isEmpty());
        ok("排除图片 / APK",
                Discover.urlsFrom("{\"url\":\"https://a.com/x.jpg\"}\n{\"url\":\"https://a.com/y.apk\"}", 10).isEmpty());
        ok("空响应不炸", Discover.urlsFrom("", 10).isEmpty());

        System.out.println("=== 4. 覆盖边界（诚实口径）===");
        ok("自研站点表 >= 90 个（共 " + OwnSearch.SITES.length + "）", OwnSearch.SITES.length >= 90);
        ok("网址大全 >= 240 条（共 " + OwnSearch.catalogAll().length + "）", OwnSearch.catalogAll().length >= 240);
        ok("内置开放清单源 2 个", Discover.DEFAULT_SOURCES.length == 2);
        ok("清单源都带 {q} 占位",
                Discover.DEFAULT_SOURCES[0].contains("{q}") && Discover.DEFAULT_SOURCES[1].contains("{q}"));
        ok("清单源不是搜索引擎结果页",
                !Discover.DEFAULT_SOURCES[0].contains("/search?")
                && !Discover.DEFAULT_SOURCES[1].contains("/search?"));

        System.out.println("\n结果: " + pass + " 通过 / " + fail + " 失败 → " + (fail == 0 ? "PASS" : "FAIL"));
        if (fail > 0) System.exit(1);
    }
}
