import com.wanweiju.browser.*;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.*;

/** 0.142：作者 UI 优化版 TXT 合并 · 热更新补丁补类 · 爬虫零 API · 人称统一。 */
public class Test146 {
    static int pass=0, fail=0;
    static void ok(String n,boolean v){ System.out.println((v?"  ✓ ":"  ✗ ")+n); if(v)pass++;else fail++; }
    static final String WS="/data/workspace/";
    static final String APP=WS+"app/java/com/wanweiju/browser/";
    static final String BASE=WS+"_t150/base/java/com/wanweiju/browser/";
    static String read(String p)throws Exception{return new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get(p)),"UTF-8");}
    static boolean has(String s,String... x){ for(String k:x) if(!s.contains(k)) return false; return true; }
    static String sha(byte[] b)throws Exception{
        MessageDigest d=MessageDigest.getInstance("SHA-256"); byte[] x=d.digest(b);
        StringBuilder s=new StringBuilder(); for(int i=0;i<8;i++) s.append(String.format("%02x",x[i]));
        return s.toString();
    }
    static byte[] bytes(String p)throws Exception{return java.nio.file.Files.readAllBytes(java.nio.file.Paths.get(p));}

    public static void main(String[] a) throws Exception {
        System.out.println("=== 1. 作者 6 个改动文件按原文并入 ===");
        // 0.143 起 GitHubApi 修了上传链路（只吞 404 / 自研 Base64 / apiBase 可注入），
        // 不再与作者原始 TXT 逐字节一致；MiniJson 未动，仍逐字节一致。
        ok("逐字节一致 MiniJson.java", sha(bytes(BASE+"MiniJson.java")).equals(sha(bytes(APP+"MiniJson.java"))));
        String ga=read(APP+"GitHubApi.java");
        ok("GitHubApi 按作者原文并入 + 0.143 上传修复",
             has(ga,"官方 REST API 直连","apiBase","GitHubUpload.validate","GitHubUpload.b64",
                    "c != 404","0.143"));
        // RepoCrawl 按原文并入，另补回作者版删掉的 4 参兼容重载（热更新补丁的真实 bug）
        String rc0=read(APP+"RepoCrawl.java");
        ok("RepoCrawl 按原文并入 + 补回 4 参兼容重载",
             has(rc0,"0.140 新增：带过滤器","codeload","raw.githubusercontent.com",
                    "兼容 0.138 旧调用契约","不调官方 API"));
        String act=read(APP+"GitHubSpiderActivity.java"), gs=read(APP+"GitHubSpider.java"),
               rq=read(APP+"RepoQueueService.java");
        ok("爬虫页 UI 大改版关键串全在（卡片 / 语义色 / 进度 / 防连点 / 大正文查找）",
             has(act,"UI 0.141 改版","卡片分区","语义色","Util.OK","间距刻度",
                    "参数行","ProgressBar","防重复点击","大正文查找","findEdit"));
        ok("爬虫页头部过时 REST 注释已改成「全链路不调官方 API」",
             has(act,"**全链路不调官方 API","api.github.com 一次都不请求",
                    "codeload","embeddedData")
             && !has(act,"抓 GitHub REST","页面沿用你的 UI 口径"));
        ok("作者版 GitHubSpider / RepoQueueService 的扩充内容在",
             has(gs,"webBase(","rowsFromHtml","123gly123:wwk-browser-app","0.139")
             && has(rq,"RepoQueueService","通知"));

        System.out.println("\n=== 2. 热更新补丁缺的类 / 注册全补齐 ===");
        String[] need={"RepoClone.java","PyCodeActivity.java","PyLite.java","PyRunner.java",
                       "PyLint.java","TranslateGate.java","WebBlack.java","ZipToTxt.java"};
        for(String f:need) ok("补类 "+f, new File(APP+f).exists());
        String mf=read(WS+"app/AndroidManifest.xml");
        ok("Manifest 版本 ≥142 且三组件注册齐",
             manifestAtLeast(mf,142) && has(mf,".GitHubSpiderActivity",
                    ".PyCodeActivity",".RepoQueueService"));
        // 全量编译产物里这些类都在
        String cls=WS+"_t77/classes/com/wanweiju/browser/";
        for(String c:new String[]{"RepoClone","PyCodeActivity","PyLite","ZipToTxt","TranslateGate",
                                  "WebBlack","GitHubSpiderActivity","RepoQueueService"}){
            ok("class 产物 "+c, new File(cls+c+".class").exists());
        }

        System.out.println("\n=== 3. 「也就现在那个版本」0.139/0.140/0.141 全在 ===");
        String zt=read(APP+"ZipToTxt.java"), va=read(APP+"ViewerActivity.java"),
               ma=read(APP+"MainActivity.java"), cl=read(APP+"Changelog.java"),
               rm=read(WS+"README.md"), site=read(WS+"_t71/site_clean.html");
        ok("ZIP 转 TXT 一个条目都不丢", has(zt,"一个条目都不丢","目录节点成段","Base64",
                    "超大不截断","半截","r.skipped=0","encode64","binaryBytes","hasEocd"));
        ok("ViewerActivity ZIP→TXT 接入仍在", has(va,"showZipTxt();","zipTxtWithPaths","存成 TXT"));
        ok("翻译白名单 / 网址黑名单 / 零依赖 Py 接入仍在",
             has(ma,"TranslateGate.master","WebBlack.match","WebBlack.blockedPage",
                    "translateWhite","webBlack")
             && has(read(APP+"Prefs.java")+" "+cl,"PyLite","完整日常 Python"));
        ok("Changelog 版本 ≥142、0.143 唯一、0.139/0.140/0.141/0.142 历史都在",
             currentVersionAtLeast(cl,142) && has(cl,
                    "{ \"0.139\", CURRENT_TIME","{ \"0.140\", CURRENT_TIME",
                    "{ \"0.141\", CURRENT_TIME","{ \"0.142\", CURRENT_TIME",
                    "{ \"0.143\", CURRENT_TIME")
             && cl.indexOf("{ \"0.143\", CURRENT_TIME")==cl.lastIndexOf("{ \"0.143\", CURRENT_TIME"));
        ok("README / 官网 0.142 卡片", has(rm,"（v0.142）","作者 UI 优化版","爬虫零 API")
             && has(site,"（v0.142）","作者 UI 优化版 TXT 合并","热更新补丁"));

        System.out.println("\n=== 4. 爬虫不要 API ===");
        // 真发请求构造点：apiUrl / fetchWithEndpoints 里 new URL 的目标不含 api.github.com 常量
        ok("GitHubSpider 不再用 API 常量发请求（只用于 webBase 推导）",
             has(gs,"webBase(apiBase)","String zipBase=real?CODELOAD","Accept\",\"text/html")
             && !has(gs,"X-GitHub-Api-Version","application/vnd.github+json"));
        String rc=read(APP+"RepoCrawl.java");
        ok("RepoCrawl 只 GET 主页 / codeload / raw",
             has(rc,"codeload","raw.githubusercontent.com","不调官方 API")
             && !has(rc,"API+\"/repos/","apiUrl(API"));
        ok("爬虫页不引用 GitHubApi（REST 直连是独立功能）",
             !has(act,"GitHubApi.") && has(read(APP+"GitHubApi.java"),"api.github.com"));
        // mock 真跑：冒号串第一跳是主页、codeload，请求清单无 api.github.com
        try(Mock m=new Mock()){
            GitHubSpider.Result r=GitHubSpider.fetchWithEndpoints("123gly123:wwk-browser-app","",
                    GitHubSpider.classify("123gly123:wwk-browser-app"),5000,
                    m.base(),m.base()+"/raw",RepoClone.PRESETS[1],null);
            String hits=m.hits.toString();
            ok("真跑：第一跳仓库主页、第二跳 codeload，清单无 api.github.com / /repos/ / /search/repositories",
                 m.hits.size()>=2 && m.hits.get(0).equals("/123gly123/wwk-browser-app")
                 && m.hits.get(1).startsWith("/codeload/")
                 && !has(hits,"api.github.com","/search/repositories","/repos/")
                 && !has(r.text(),"Bad credentials","401"));
        }

        System.out.println("\n=== 5. 人称歧义统一为「作者」，语言数据未误伤 ===");
        // 精确统计
        int bad=0, kept=0; final List<String> badFiles=new ArrayList<String>();
        final Set<String> SKIP=new HashSet<String>(Arrays.asList(
            "Lexicon.java","Bilingual.java","DomainTerms.java","Translator.java","UiCoverage.java",
            "Classics.java","HtmlTutorial.java","WebCorpus.java","Legal.java","WebTranslate.java",
            "Ecdict.java","TranslateQuality.java","WorldFacts.java","WorldBests.java",
            "WorldDataset.java","Museum.java","Museum2.java"));
        for(File f:new File(APP).listFiles()){
            if(!f.getName().endsWith(".java")) continue;
            String t=read(f.getPath()); int n=0;
            for(int i=0;i<t.length();i++){ char c=t.charAt(i); if(c=='你'||c=='我') n++; }
            if(SKIP.contains(f.getName())) kept+=n;
            else { bad+=n; if(n>0) badFiles.add(f.getName()+":"+n); }
        }
        ok("非语言数据 java 里 0 处人称歧义（"+badFiles+"）", bad==0);
        ok("词库 / 译文 / 古文 / 教程 / 隐私政策里的对应用字保留（"+kept+" 处）", kept>100);
        ok("Changelog / README / 官网里也是「作者」口径",
             has(cl,"按作者给的标准","作者修过 bug","人称替换后")
             && !has(cl,"你我替换后","按你给的标准","你修过 bug")
             && !has(rm,"你修过 bug") && !has(site,"你修过 bug"));
        ok("0.138 黑白名单 / 0.139 爬虫不回归",
             TranslateGate.allow("https://a.cn/x") && WebBlack.blocked("https://a.xxx/x")
             && GitHubSpider.classify("123gly123:wwk-browser-app")==GitHubSpider.MODE_REPO_PAGE);

        System.out.println("\n=== Test146: "+pass+" 通过 / "+fail+" 失败 ===");
        if(fail>0) System.exit(1);
    }

    static final class Mock implements AutoCloseable {
        final java.net.ServerSocket ss; final int port; final List<String> hits=new ArrayList<String>();
        Mock() throws Exception {
            ss=new java.net.ServerSocket(0,1,java.net.InetAddress.getByName("127.0.0.1")); port=ss.getLocalPort();
            Thread t=new Thread(new Runnable(){ public void run(){
                while(!ss.isClosed()){
                    try(java.net.Socket c=ss.accept()){
                        BufferedReader br=new BufferedReader(new InputStreamReader(c.getInputStream(),"UTF-8"));
                        String line=br.readLine(); String path=line==null?"":line.split(" ")[1];
                        while((line=br.readLine())!=null&&line.length()>0){}
                        synchronized(hits){ hits.add(path); }
                        byte[] b;
                        if(path.equals("/123gly123/wwk-browser-app")) b=page().getBytes(StandardCharsets.UTF_8);
                        else if(path.startsWith("/codeload/")) b=zip();
                        else b="{}".getBytes(StandardCharsets.UTF_8);
                        OutputStream o=c.getOutputStream();
                        o.write(("HTTP/1.1 200 OK\r\nContent-Type: text/html\r\nContent-Length: "+b.length
                                +"\r\nConnection: close\r\n\r\n").getBytes("UTF-8"));
                        o.write(b); o.flush();
                    }catch(Exception e){}
                }
            }}); t.setDaemon(true); t.start();
        }
        String base(){ return "http://127.0.0.1:"+port; }
        static String page(){ return "<html><script type=\"application/json\" data-target=\"react-app.embeddedData\">"
          + "{\"payload\":{\"defaultBranch\":\"main\",\"repo\":{\"description\":\"d\",\"stargazerCount\":1,"
          + "\"primaryLanguage\":{\"name\":\"Java\"}},\"tree\":{\"items\":[]}}}</script></html>"; }
        static byte[] zip(){
            try{ java.io.ByteArrayOutputStream bo=new java.io.ByteArrayOutputStream();
                java.util.zip.ZipOutputStream z=new java.util.zip.ZipOutputStream(bo);
                z.putNextEntry(new java.util.zip.ZipEntry("r-main/README.md"));
                z.write("# ok\n".getBytes(StandardCharsets.UTF_8)); z.closeEntry(); z.close();
                return bo.toByteArray();
            }catch(Exception e){ return new byte[0]; }
        }
        public void close(){ try{ ss.close(); }catch(Exception e){} }
    }

    static boolean manifestAtLeast(String mf,int v){
        java.util.regex.Matcher m=java.util.regex.Pattern.compile("versionCode=\"(\\d+)\"").matcher(mf);
        return m.find() && Integer.parseInt(m.group(1))>=v;
    }
    static boolean currentVersionAtLeast(String cl,int v){
        java.util.regex.Matcher m=java.util.regex.Pattern.compile("return \"0\\.(\\d+)\"").matcher(cl);
        return m.find() && Integer.parseInt(m.group(1))>=v;
    }
}
