import com.wanweiju.browser.*;

import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.zip.*;

/** 0.139：按「123gly123:wwk-browser-app」标准 —— 冒号串判成仓库，全链路不碰官方 API。 */
public class Test143 {
    static int pass=0, fail=0;
    static void ok(String n,boolean v){ System.out.println((v?"  ✓ ":"  ✗ ")+n); if(v)pass++;else fail++; }
    static final String WS="/data/workspace/";
    static final String APP=WS+"app/java/com/wanweiju/browser/";
    static String read(String p)throws Exception{return new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get(p)),"UTF-8");}
    static boolean has(String s,String... x){ for(String k:x) if(!s.contains(k)) return false; return true; }

    static String repoJson(String branch){
      return "{\"payload\":{\"defaultBranch\":\""+branch+"\",\"repo\":{\"description\":\"wwk browser app\","
        +"\"stargazerCount\":12,\"forkCount\":2,\"issueCount\":1,\"diskUsage\":88,"
        +"\"primaryLanguage\":{\"name\":\"Java\"},\"licenseInfo\":{\"spdxId\":\"MIT\"}},"
        +"\"tree\":{\"items\":[{\"path\":\"README.md\",\"contentType\":\"file\"}]}}}";
    }
    static String page(String json){
      return "<html><head><script type=\"application/json\" data-target=\"react-app.embeddedData\">"
           + json + "</script></head><body>github</body></html>";
    }
    static final String SEARCH_JSON =
      "{\"payload\":{\"q\":\"android browser\",\"results\":["
     +"{\"repo\":{\"full_name\":\"a/one\",\"description\":\"one desc\",\"stargazerCount\":9,\"language\":\"Java\","
     +"\"html_url\":\"https://github.com/a/one\",\"updated_at\":\"2026-12-01\"}},"
     +"{\"repo\":{\"full_name\":\"b/two\",\"description\":\"two desc\",\"stargazerCount\":21,\"language\":\"Kotlin\","
     +"\"html_url\":\"https://github.com/b/two\",\"updated_at\":\"2026-12-02\"}}]}}";
    static final String USER_JSON =
      "{\"payload\":{\"user\":\"torvalds\",\"repos\":["
     +"{\"full_name\":\"torvalds/linux\",\"description\":\"kernel\",\"stargazerCount\":190000,"
     +"\"language\":\"C\",\"html_url\":\"https://github.com/torvalds/linux\"}]}}";

    static byte[] zip() throws Exception {
        ByteArrayOutputStream bo=new ByteArrayOutputStream(); ZipOutputStream z=new ZipOutputStream(bo);
        String[][] f={{"README.md","# wwk-browser-app\nprint('ok')\n"},
                      {"src/Main.java","public class Main {}\n"},
                      {"assets/icon.png","\u0089PNG"}};
        for(String[] e:f){ z.putNextEntry(new ZipEntry("wwk-browser-app-main/"+e[0]));
            z.write(e[1].getBytes(StandardCharsets.UTF_8)); z.closeEntry(); }
        z.close(); return bo.toByteArray();
    }

    static final class Mock implements AutoCloseable {
        final ServerSocket ss; final int port; final List<String> hits=new ArrayList<String>();
        volatile int forceCode=0;
        Mock() throws Exception {
            ss=new ServerSocket(0,1,InetAddress.getByName("127.0.0.1")); port=ss.getLocalPort();
            Thread t=new Thread(new Runnable(){ public void run(){
                while(!ss.isClosed()){
                    try(Socket c=ss.accept()){
                        BufferedReader br=new BufferedReader(new InputStreamReader(c.getInputStream(),"UTF-8"));
                        String line=br.readLine(); String path=line==null?"":line.split(" ")[1];
                        while((line=br.readLine())!=null&&line.length()>0){}
                        synchronized(hits){ hits.add(path); }
                        int code=forceCode>0?forceCode:200; byte[] b;
                        if(path.equals("/123gly123/wwk-browser-app")) b=page(repoJson("main")).getBytes(StandardCharsets.UTF_8);
                        else if(path.startsWith("/codeload/")) b=zip();
                        else if(path.startsWith("/search?")) b=page(SEARCH_JSON).getBytes(StandardCharsets.UTF_8);
                        else if(path.startsWith("/torvalds?tab=repositories")) b=page(USER_JSON).getBytes(StandardCharsets.UTF_8);
                        else if(path.startsWith("/raw/")) b="x = 1\n".getBytes(StandardCharsets.UTF_8);
                        else { code=404; b="{\"message\":\"not found\"}".getBytes(StandardCharsets.UTF_8); }
                        if(code>=400) b="{\"message\":\"网页侧被拒\"}".getBytes(StandardCharsets.UTF_8);
                        OutputStream o=c.getOutputStream();
                        o.write(("HTTP/1.1 "+code+" OK\r\nContent-Type: text/html; charset=utf-8\r\nContent-Length: "
                                +b.length+"\r\nConnection: close\r\n\r\n").getBytes("UTF-8"));
                        o.write(b); o.flush();
                    }catch(Exception e){}
                }
            }}); t.setDaemon(true); t.start();
        }
        String base(){ return "http://127.0.0.1:"+port; }
        public void close(){ try{ ss.close(); }catch(Exception e){} }
    }

    public static void main(String[] a) throws Exception {
        final String IN="123gly123:wwk-browser-app";
        System.out.println("=== 1. 按你给的标准识别「用户:仓库」===");
        RepoClone.Ref r=RepoClone.parse(IN);
        ok("冒号归一成 owner/repo 且写明是按你的标准",
             r.valid() && r.owner.equals("123gly123") && r.repo.equals("wwk-browser-app")
             && r.fixNote.contains("用户:仓库") && r.fixNote.contains("标准"));
        ok("123gly123:wwk-browser-app → 完整代码爬取，不再是搜索",
             GitHubSpider.classify(IN)==GitHubSpider.MODE_REPO_PAGE);
        ok("用户/仓库、主页 URL、笔误 URL 全部同一档",
             GitHubSpider.classify("123gly123/wwk-browser-app")==GitHubSpider.MODE_REPO_PAGE
             && GitHubSpider.classify("https://github.com/jingyaogong/minimind")==GitHubSpider.MODE_REPO_PAGE
             && GitHubSpider.classify("htttps://github.com/jingyaogong/minimind")==GitHubSpider.MODE_REPO_PAGE);
        ok("纯用户名 / 搜索词 / 别的直链仍分流",
             GitHubSpider.classify("torvalds")==GitHubSpider.MODE_USER
             && GitHubSpider.classify("android browser")==GitHubSpider.MODE_SEARCH
             && GitHubSpider.classify("https://example.com/a.txt")==GitHubSpider.MODE_URL);
        String su=GitHubSpider.apiUrl("android browser",GitHubSpider.MODE_SEARCH),
               uu=GitHubSpider.apiUrl("torvalds",GitHubSpider.MODE_USER),
               ru=GitHubSpider.apiUrl(IN,GitHubSpider.MODE_REPO_PAGE);
        ok("三种地址全是 github.com 网页，不含 api.github.com / /repos/ / /search/repositories",
             !has(su+uu+ru,"api.github.com","/repos/","/search/repositories")
             && su.contains("/search?q=") && su.contains("type=repositories")
             && uu.contains("?tab=repositories") && ru.endsWith("/123gly123/wwk-browser-app"));
        ok("webBase 真机 api.github.com→github.com，mock 原样",
             GitHubSpider.webBase("https://api.github.com").equals("https://github.com")
             && GitHubSpider.webBase("http://127.0.0.1:9").equals("http://127.0.0.1:9"));

        System.out.println("\n=== 2. mock 真跑：填 123gly123:wwk-browser-app 拿到完整代码 ===");
        try(Mock m=new Mock()){
            GitHubSpider.Result res=GitHubSpider.fetchWithEndpoints(IN,"",GitHubSpider.classify(IN),
                    5000,m.base(),m.base()+"/raw",RepoClone.PRESETS[1],null);
            String all=m.hits.toString();
            ok("第一跳是仓库主页，不是 /search/repositories、不是 /repos/",
                 m.hits.size()>=2 && m.hits.get(0).equals("/123gly123/wwk-browser-app")
                 && m.hits.get(1).startsWith("/codeload/")
                 && !has(all,"api.github.com","/search/repositories","/repos/","/users/"));
            ok("完整代码真爬到（★/语言/许可/源码正文）",
                 res.ok() && res.crawl!=null && res.crawl.complete()
                 && res.crawl.okCount==2 && res.crawl.binaryCount==1
                 && has(res.text(),"【GitHub 完整代码爬取","★ 12","Java","MIT",
                        "##### WWJ_SRC_FILE","public class Main"));
            ok("结果里不再出现 401 / Bad credentials / api.github.com",
                 !has(res.text(),"api.github.com","Bad credentials","401"));
        }

        System.out.println("\n=== 3. 搜索 / 用户也改走网页 embeddedData ===");
        try(Mock m=new Mock()){
            GitHubSpider.Result s=GitHubSpider.fetchWithEndpoints("android browser","",
                    GitHubSpider.MODE_SEARCH,5000,m.base(),m.base()+"/raw",RepoClone.PRESETS[1],null);
            ok("搜索页 HTML → 2 个仓库逐条列出，请求是 /search?q=",
                 s.ok() && s.rows.size()==2 && m.hits.get(0).startsWith("/search?")
                 && has(s.text(),"a/one","b/two","抓到 2 条")
                 && !has(s.url,"api.github.com"));
            ok("搜索结果交给内置 Py 零依赖真跑",
                 PyLite.run(GitHubSpider.toPyScript(s)).err.length()==0);
        }
        try(Mock m=new Mock()){
            GitHubSpider.Result s=GitHubSpider.fetchWithEndpoints("torvalds","",
                    GitHubSpider.MODE_USER,5000,m.base(),m.base()+"/raw",RepoClone.PRESETS[1],null);
            ok("用户页 HTML → 仓库列表，请求是 ?tab=repositories",
                 s.ok() && s.rows.size()==1 && m.hits.get(0).startsWith("/torvalds?tab=repositories")
                 && has(s.text(),"torvalds/linux","190000"));
        }
        try(Mock m=new Mock()){
            m.forceCode=429;
            GitHubSpider.Result s=GitHubSpider.fetchWithEndpoints("android browser","",
                    GitHubSpider.MODE_SEARCH,3000,m.base(),m.base()+"/raw",RepoClone.PRESETS[1],null);
            ok("网页侧 429 仍给人话建议，不再说 REST 60 次额度 / 不指向 api.github.com",
                 !s.ok() && has(s.err,"HTTP 429","请求太频繁","等一会儿")
                 && !has(s.err,"api.github.com","60 次/小时","search/repositories"));
        }
        try(Mock m=new Mock()){
            GitHubSpider.Result s=GitHubSpider.fetchWithEndpoints("https://example.com/a.json","",
                    GitHubSpider.MODE_URL,3000,m.base(),m.base()+"/raw",RepoClone.PRESETS[1],null);
            ok("任意直链仍原样 GET（不擅自改写成 github.com）",
                 s.url.equals("https://example.com/a.json"));
        }

        System.out.println("\n=== 4. 接入点 / 版本 / 文案 ===");
        String gs=read(APP+"GitHubSpider.java"), sa=read(APP+"GitHubSpiderActivity.java"),
               mf=read(WS+"app/AndroidManifest.xml"), cl=read(APP+"Changelog.java"),
               rm=read(WS+"README.md"), site=read(WS+"_t71/site_clean.html");
        ok("GitHubSpider 全链路去 API：webBase / rowsFromHtml / HTML Accept / 无 VERSION 头",
             has(gs,"webBase(","rowsFromHtml","Accept\",\"text/html","全链路不请求 api.github.com")
             && !has(gs,"X-GitHub-Api-Version","application/vnd.github+json"));
        ok("MODE_REPO_PAGE 用 homeBase/zipBase，不再把 apiBase 当主页",
             has(gs,"String homeBase=webBase(apiBase)","String zipBase=real?CODELOAD","r.crawl=RepoCrawl.crawl"));
        // 0.142：作者 UI 大改版后 hint 文案不同，按实际文案核对「按作者给的标准 + 零 API」
        ok("爬虫页 hint 与说明写清「123gly123:wwk-browser-app」标准（作者 UI 版）",
             has(sa,"123gly123:wwk-browser-app","用户:仓库","全链路不调官方 API",
                    "仓库 / 用户 / 搜索 / 直链"));
        // 版本快照改成「≥139」口径，升版不再自然失效
        ok("Manifest 版本 ≥139（0.139 规格持续成立）", manifestAtLeast(mf,139));
        ok("日志版本 ≥139 / 0.139 条目唯一且记下 401 真因",
             versionAtLeast(cl,139)
             && cl.indexOf("{ \"0.139\", CURRENT_TIME")==cl.lastIndexOf("{ \"0.139\", CURRENT_TIME")
             && has(cl,"401","Bad credentials","123gly123:wwk-browser-app","api.github.com"));
        ok("README / 官网 0.139 卡片",
             has(rm,"（v0.139）","123gly123:wwk-browser-app","不调官方 API")
             && has(site,"（v0.139）","123gly123:wwk-browser-app","webBase","rowsFromHtml"));
        ok("0.138 不回归：黑白名单 / 翻译总闸 / RepoCrawl",
             TranslateGate.allow("https://a.cn/x") && WebBlack.blocked("https://a.xxx/x")
             && !WebBlack.blocked("https://github.com/")
             && has(gs,"RepoCrawl","MODE_REPO_PAGE"));

        System.out.println("\n=== Test143: "+pass+" 通过 / "+fail+" 失败 ===");
        if(fail>0) System.exit(1);
    }

    static boolean manifestAtLeast(String mf,int v){
        java.util.regex.Matcher m=java.util.regex.Pattern.compile("versionCode=\"(\\d+)\"").matcher(mf);
        return m.find() && Integer.parseInt(m.group(1))>=v;
    }
    static boolean versionAtLeast(String cl,int v){
        java.util.regex.Matcher m=java.util.regex.Pattern.compile("return \"0\\.(\\d+)\"").matcher(cl);
        return m.find() && Integer.parseInt(m.group(1))>=v;
    }
}
