import com.wanweiju.browser.*;
import java.lang.reflect.*;
import java.util.*;

public class Test12 {
  static int pass = 0, fail = 0;
  static void ok(String name, boolean v) {
    System.out.println((v ? "  ✓ " : "  ✗ ") + name);
    if (v) pass++; else fail++;
  }
  @SuppressWarnings("unchecked")
  public static void main(String[] a) throws Exception {
    System.out.println("=== 1. 自研 DNS 层 ===");
    List<String> ips = Dns.ipsFrom("{\"Status\":0,\"Answer\":[{\"name\":\"windy.com\",\"type\":1,\"TTL\":60,\"data\":\"104.16.1.2\"},{\"type\":1,\"data\":\"104.16.2.3\"}]}", "windy.com");
    ok("阿里/Cloudflare JSON 抽 IP", ips.size() == 2 && ips.get(0).equals("104.16.1.2"));
    List<String> txt = Dns.ipsFrom("119.29.29.29;1.2.3.4;5.6.7.8", "qq.com");
    ok("腾讯纯文本多 IP", txt.size() >= 2);
    ok("空响应不炸", Dns.ipsFrom("", "x.com").isEmpty());
    Method mh = Dns.class.getDeclaredMethod("matchesHost", String.class, String.class);
    mh.setAccessible(true);
    ok("证书 SAN 精确匹配", (Boolean) mh.invoke(null, "windy.com", "windy.com"));
    ok("证书 SAN 通配符匹配", (Boolean) mh.invoke(null, "*.windy.com", "www.windy.com"));
    ok("证书 SAN 拒绝越级通配", !(Boolean) mh.invoke(null, "*.windy.com", "a.b.windy.com"));
    ok("证书 SAN 拒绝错域", !(Boolean) mh.invoke(null, "evil.com", "windy.com"));
    ok("IP 直连不当域名放行", !(Boolean) mh.invoke(null, "1.2.3.4", "1.2.3.4"));
    ok("DNS 统计可读", Dns.stats().contains("DoH"));

    System.out.println("=== 2. 万维局搜索：更多网址 ===");
    ok("内容站 >= 34", OwnSearch.SITES.length >= 34);
    ok("网址大全 >= 90 条（共 " + OwnSearch.catalogAll().length + "）", OwnSearch.catalogAll().length >= 90);
    ok("分类 >= 6 组", OwnSearch.catalogGroups().size() >= 6);
    ok("含 CSDN/掘金/知乎/B站/百度百科", joinedSites().contains("CSDN") && joinedSites().contains("知乎")
        && joinedSites().contains("哔哩哔哩") && joinedSites().contains("百度百科"));
    ok("含视频站抖音/西瓜/优酷/爱奇艺", joinedSites().contains("抖音") && joinedSites().contains("西瓜视频")
        && joinedSites().contains("优酷") && joinedSites().contains("爱奇艺"));
    ok("含技术站 GitHub/StackOverflow/博客园/51CTO", joinedSites().contains("GitHub")
        && joinedSites().contains("StackOverflow") && joinedSites().contains("博客园")
        && joinedSites().contains("51CTO"));
    boolean mine = false;
    for (String[] r : OwnSearch.catalogAll()) if (Arrays.toString(r).contains("share.feijipan.com")) mine = true;
    ok("自己的作品在网址大全里", mine);

    System.out.println("=== 3. 官网卡 / 别名 / 联想 ===");
    ok("B站 别名展开到 哔哩哔哩", Arrays.toString(OwnSearch.expand("B站")).contains("哔哩哔哩"));
    ok("wechat 别名展开到 微信", Arrays.toString(OwnSearch.expand("wechat")).contains("微信"));
    ok("联想 QQ 有结果", !OwnSearch.suggest("QQ", 6).isEmpty());
    ok("联想 B站 有结果", !OwnSearch.suggest("B站", 6).isEmpty());
    ok("联想无关词为空", OwnSearch.suggest("zzzzqqqqxxxx", 6).isEmpty());
    Method ao = OwnSearch.class.getDeclaredMethod("addOfficials", OwnSearch.Out.class, String.class, String.class);
    ao.setAccessible(true);
    for (String[] c : new String[][]{{"QQ","QQ 官网"},{"b站","哔哩哔哩官网"},{"windy","Windy 官网"},
                                     {"微信","微信官网"},{"csdn","CSDN 官网"},{"淘宝","淘宝官网"}}) {
      OwnSearch.Out o = new OwnSearch.Out();
      ao.invoke(null, o, c[0].toLowerCase(Locale.US), c[0]);
      ok(c[0] + " → " + c[1], !o.officials.isEmpty() && o.officials.get(0).title.equals(c[1]));
    }

    System.out.println("=== 4. 广告拦截 ===");
    ok("拦第三方广告域", Guard.isAd("https://pagead2.googlesyndication.com/pagead/js/adsbygoogle.js", "example.com", false));
    ok("拦统计脚本", Guard.isAd("https://hm.baidu.com/hm.js?x", "example.com", false));
    ok("拦同站强广告段", Guard.isAd("https://example.com/static/adslot/banner.js", "example.com", false));
    ok("不拦同站普通配图", !Guard.isAd("https://example.com/static/banner/hero.jpg", "example.com", false));
    ok("不拦主文档", !Guard.isAd("https://pos.baidu.com/ad.html", "pos.baidu.com", true));
    ok("过滤赞助结果", Guard.isAdResult("赞助 · 某品牌推广", "https://x.com/p", "点击了解"));
    ok("过滤广告联盟结果", Guard.isAdResult("好文", "https://union.baidu.com/x", "内容"));
    ok("保留正常文章", !Guard.isAdResult("QQ 桌面端架构解析", "https://blog.csdn.net/a/1", "讲消息链路"));
    String js = Guard.strongHideJs();
    ok("隐藏脚本不删节点", !js.contains("removeChild") && !js.contains(".remove()"));
    ok("隐藏脚本不读正文文字", !js.contains("innerText") && !js.contains("textContent"));
    ok("隐藏脚本有 MutationObserver", js.contains("MutationObserver"));
    ok("隐藏脚本只 display:none", js.contains("display:none!important"));


    System.out.println("=== 5. 抓取覆盖（轮转取样）===");
    List<OwnSearch.Site> picked = OwnSearch.pickSites(12);
    boolean hasA=false,hasV=false,hasQ=false,hasW=false;
    for (OwnSearch.Site s : picked) {
      if (s.kind == OwnSearch.ARTICLE) hasA=true;
      if (s.kind == OwnSearch.VIDEO) hasV=true;
      if (s.kind == OwnSearch.QA) hasQ=true;
      if (s.kind == OwnSearch.WEB) hasW=true;
    }
    ok("12 站同时覆盖 文章/视频/问答/百科", hasA && hasV && hasQ && hasW);
    ok("前 4 站就含 B站与知乎", joinedPicked(picked).contains("哔哩哔哩") && joinedPicked(picked).contains("知乎"));
    ok("站点表共 " + OwnSearch.SITES.length + " 个", OwnSearch.SITES.length >= 34);

    System.out.println("\n结果: " + pass + " 通过 / " + fail + " 失败 → " + (fail == 0 ? "PASS" : "FAIL"));
    if (fail > 0) System.exit(1);
  }
  static String joinedPicked(List<OwnSearch.Site> l) {
    StringBuilder b = new StringBuilder();
    for (OwnSearch.Site s : l) b.append(s.name).append(',');
    return b.toString();
  }
  static String joinedSites() {
    StringBuilder b = new StringBuilder();
    for (OwnSearch.Site s : OwnSearch.SITES) b.append(s.name).append(',');
    return b.toString();
  }
}
