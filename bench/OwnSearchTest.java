import com.wanweiju.browser.OwnSearch;
import java.lang.reflect.*;
import java.util.*;

public class OwnSearchTest {
  @SuppressWarnings("unchecked")
  static List<OwnSearch.Item> officials(String q) throws Exception {
    OwnSearch.Out out = new OwnSearch.Out();
    Method m = OwnSearch.class.getDeclaredMethod("addOfficials", OwnSearch.Out.class, String.class, String.class);
    m.setAccessible(true);
    m.invoke(null, out, q.toLowerCase(Locale.US), q);
    return out.officials;
  }
  public static void main(String[] a) throws Exception {
    String[][] cases = { {"QQ","QQ 官网"}, {"qq","QQ 官网"}, {"Windy","Windy 官网"},
                         {"微信","微信官网"}, {"哔哩哔哩","哔哩哔哩官网"}, {"随便一个词",null} };
    System.out.println("=== 官网卡（本地权威表 + 自算匹配）===");
    boolean allOk = true;
    for (String[] c : cases) {
      List<OwnSearch.Item> r = officials(c[0]);
      String got = r.isEmpty() ? null : r.get(0).title;
      boolean ok = c[1] == null ? r.isEmpty() : (got != null && got.equals(c[1]));
      allOk &= ok;
      System.out.println("  " + c[0] + " -> " + got + (ok ? "  ✓" : "  ✗"));
    }

    System.out.println("=== 站内 HTML 抽取器 ===");
    String html = "<html><body>"
      + "<a href='/login'>登录</a><a href='https://www.baidu.com/s?wd=x'>广告</a>"
      + "<a href='https://blog.csdn.net/abc/article/details/123456'>QQ 桌面端架构解析与优化实践</a>"
      + "<p>这篇文章讲 QQ 客户端的消息链路、渲染优化与内存占用，共 3000 字。</p>"
      + "<a href='https://blog.csdn.net/def/article/details/789'>深入理解 QQ 的 IM 长连接保活机制</a>"
      + "<p>从心跳包、重连策略到弱网优化，系统梳理移动端 IM 的保活方案。</p>"
      + "<a href='/article/999'>掘金：QQ 内核改造踩坑记录与性能对比</a>"
      + "<a href='https://juejin.cn/post/7123'>QQ 浏览器内核适配完整指南</a>"
      + "</body></html>";
    OwnSearch.Site st = OwnSearch.SITES[0];  // CSDN
    Method pm = OwnSearch.class.getDeclaredMethod("parse", String.class, String.class, OwnSearch.Site.class, String.class);
    pm.setAccessible(true);
    List<OwnSearch.Raw> got = (List<OwnSearch.Raw>) pm.invoke(null, html, "https://so.csdn.net/so/search?q=QQ", st, "QQ");
    for (OwnSearch.Raw r : got) System.out.println("  [" + OwnSearch.kindName(r.kind) + "/" + r.source + "] " + r.title + " -> " + r.url);
    System.out.println("  抽取条数=" + got.size() + (got.size() >= 2 ? "  ✓" : "  ✗"));
    System.out.println("  站点识别 blog.csdn.net -> " + (OwnSearch.siteOf("blog.csdn.net") == null ? "无" : OwnSearch.siteOf("blog.csdn.net").name));
    System.out.println("  canon 去重 " + OwnSearch.canon("https://a.com/p?utm_source=x&id=1").equals(OwnSearch.canon("https://a.com/p?id=1")));
    System.out.println("总判定: " + (allOk && got.size() >= 2 ? "PASS" : "FAIL"));
  }
}
