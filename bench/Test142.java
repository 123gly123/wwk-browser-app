import com.wanweiju.browser.*;

import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.zip.*;

/** 0.137/0.138：非官方 API 完整代码爬虫 + 完整 Py + 翻译白名单 / 网址黑名单。 */
public class Test142 {
    static int pass=0, fail=0;
    static void ok(String n,boolean v){ System.out.println((v?"  ✓ ":"  ✗ ")+n); if(v)pass++;else fail++; }
    static final String WS="/data/workspace/";
    static final String APP=WS+"app/java/com/wanweiju/browser/";
    static String read(String p) throws Exception {
        return new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get(p)),"UTF-8"); }
    static boolean has(String s,String... x){ for(String k:x) if(!s.contains(k)) return false; return true; }

    static final String HOME_JSON =
      "{\"payload\":{\"defaultBranch\":\"main\",\"repo\":{\"description\":\"Train a tiny LLM from scratch\","
    + "\"stargazerCount\":21000,\"forkCount\":3100,\"issueCount\":42,\"diskUsage\":5210,"
    + "\"updatedAt\":\"2026-12-01T08:00:00Z\",\"homepageUrl\":\"https://minimind.world\","
    + "\"primaryLanguage\":{\"name\":\"Python\"},\"licenseInfo\":{\"spdxId\":\"Apache-2.0\"},"
    + "\"repositoryTopics\":{\"nodes\":[{\"topic\":{\"name\":\"llm\"}},{\"topic\":{\"name\":\"pytorch\"}}]}},"
    + "\"tree\":{\"items\":[{\"path\":\"README.md\",\"contentType\":\"file\"},"
    + "{\"path\":\"src\",\"contentType\":\"directory\"}]}}}";
    static final String HOME_HTML =
      "<html><head><script type=\"application/json\" data-target=\"react-app.embeddedData\">"
    + HOME_JSON + "</script></head><body>minimind</body></html>";

    static byte[] zipBytes(Map<String,String> files) throws Exception {
        ByteArrayOutputStream bo=new ByteArrayOutputStream();
        ZipOutputStream z=new ZipOutputStream(bo);
        for(Map.Entry<String,String> e:files.entrySet()){
            z.putNextEntry(new ZipEntry("minimind-main/"+e.getKey()));
            z.write(e.getValue().getBytes(StandardCharsets.UTF_8)); z.closeEntry();
        }
        z.close(); return bo.toByteArray();
    }

    static final class Mock implements AutoCloseable {
        final ServerSocket ss; final int port; volatile boolean zipFail=false, home429=false;
        final Map<String,byte[]> bodies=new HashMap<String,byte[]>();
        final List<String> hits=new ArrayList<String>();
        Mock(Map<String,String> files) throws Exception {
            ss=new ServerSocket(0,1,InetAddress.getByName("127.0.0.1")); port=ss.getLocalPort();
            bodies.put("/jingyaogong/minimind",HOME_HTML.getBytes(StandardCharsets.UTF_8));
            bodies.put("/codeload/jingyaogong/minimind/zip/refs/heads/main",zipBytes(files));
            for(Map.Entry<String,String> e:files.entrySet())
                bodies.put("/raw/jingyaogong/minimind/main/"+enc(e.getKey()),
                           e.getValue().getBytes(StandardCharsets.UTF_8));
            Thread t=new Thread(new Runnable(){ public void run(){
                while(!ss.isClosed()){
                    try(Socket c=ss.accept()){
                        BufferedReader br=new BufferedReader(new InputStreamReader(c.getInputStream(),"UTF-8"));
                        String line=br.readLine(); String path=line==null?"":line.split(" ")[1];
                        while((line=br.readLine())!=null&&line.length()>0){}
                        synchronized(hits){ hits.add(path); }
                        int code=200; byte[] b=bodies.get(path);
                        if(home429&&path.equals("/jingyaogong/minimind")){ code=429; b="{\"message\":\"rate\"}".getBytes(StandardCharsets.UTF_8); }
                        if(zipFail&&path.startsWith("/codeload/")){ code=404; b="no".getBytes(StandardCharsets.UTF_8); }
                        if(b==null){ code=404; b="{\"message\":\"not found\"}".getBytes(StandardCharsets.UTF_8); }
                        String h="HTTP/1.1 "+code+" OK\r\nContent-Type: application/octet-stream\r\nContent-Length: "
                               +b.length+"\r\nConnection: close\r\n\r\n";
                        OutputStream o=c.getOutputStream(); o.write(h.getBytes("UTF-8")); o.write(b); o.flush();
                    }catch(Exception e){}
                }
            }}); t.setDaemon(true); t.start();
        }
        String base(){ return "http://127.0.0.1:"+port; }
        static String enc(String s){ try{ return URLEncoder.encode(s,"UTF-8").replace("+","%20"); }catch(Exception e){return s;} }
        public void close(){ try{ ss.close(); }catch(Exception e){} }
    }
    static final Map<String,String> FILES=new LinkedHashMap<String,String>();
    static { FILES.put("README.md","# minimind\nprint('hello')\n");
             FILES.put("src/model.py","class Model:\n    pass\n");
             FILES.put("src/train.py","def train():\n    return 1\n");
             FILES.put("docs/中文.md","# 中文文档\nUTF-8 正文\n");
             FILES.put("assets/logo.png","\u0089PNG\r\n"); }

    static Map<String,String> recover(String txt){
        Map<String,String> m=new HashMap<String,String>();
        java.util.regex.Pattern p=java.util.regex.Pattern.compile(
                "^##### WWJ_SRC_FILE \\d{3} (\\S+) #####$",java.util.regex.Pattern.MULTILINE);
        java.util.regex.Matcher mm=p.matcher(txt);
        List<int[]> pos=new ArrayList<int[]>(); List<String> names=new ArrayList<String>();
        while(mm.find()){ pos.add(new int[]{mm.end(),mm.start()}); names.add(mm.group(1)); }
        for(int i=0;i<pos.size();i++){
            int st=pos.get(i)[0], en=(i+1<pos.size())?pos.get(i+1)[1]:txt.length();
            String s=txt.substring(st,en);
            if(s.startsWith("\n")) s=s.substring(1);
            if(s.startsWith("# 原相对路径：")){ int k=s.indexOf('\n'); if(k>=0) s=s.substring(k+1); }
            m.put(names.get(i),s);
        }
        return m;
    }

    public static void main(String[] a) throws Exception {
        System.out.println("=== 1. 地址解析 / 非官方 API 地址构造 ===");
        RepoClone.Ref r=RepoClone.parse("htttps://github.com/jingyaogong/minimind");
        ok("htttps 笔误修正 + owner/repo", r.valid() && r.owner.equals("jingyaogong")
             && r.repo.equals("minimind") && r.fixNote.contains("笔误"));
        ok("主页 / codeload / raw 三地址，都不含 api.github.com",
             RepoCrawl.homeUrl(r,"http://x").endsWith("/jingyaogong/minimind")
             && RepoCrawl.zipUrl(r,"main","http://x").contains("/zip/refs/heads/main")
             && RepoCrawl.rawUrl(r,"main","docs/中文.md","http://x").contains("%E4%B8%AD%E6%96%87.md")
             && !has(RepoCrawl.homeUrl(r,"http://x")+RepoCrawl.zipUrl(r,"main","http://x"),"api.github.com","/api/"));
        RepoCrawl.RepoInfo info=RepoCrawl.parseHome(HOME_HTML,r);
        ok("仓库信息逐项抽出（★/fork/issue/大小/语言/许可/更新/主题/树）",
             info.branch.equals("main") && info.stars==21000 && info.forks==3100 && info.issues==42
             && info.sizeKb==5210 && info.language.equals("Python") && info.license.equals("Apache-2.0")
             && info.updatedAt.contains("2026-12-01") && info.homepage.contains("minimind")
             && info.topics.size()==2 && info.treeFiles==2
             && has(info.line(),"★ 21000","Apache-2.0","llm","默认分支"));

        System.out.println("\n=== 2. mock HTTP 真跑：codeload 整包 ZIP 自解出完整代码 ===");
        try(Mock m=new Mock(FILES)){
            final List<String> stages=new ArrayList<String>();
            RepoCrawl.Result res=RepoCrawl.crawl("htttps://github.com/jingyaogong/minimind","",5000,
                RepoCrawl.PRESETS[1],m.base(),m.base()+"/codeload",m.base()+"/raw",
                new RepoCrawl.Progress(){ public void on(int d,int t,String p,String st){ stages.add(st); } });
            ok("主页 + 整包两跳都真发了，一次都没请求 api.github.com",
                 m.hits.size()>=2 && m.hits.get(0).equals("/jingyaogong/minimind")
                 && m.hits.get(1).startsWith("/codeload/")
                 && !has(m.hits.toString(),"api.github.com","/repos/"));
            ok("仓库信息列出来 / 完整判定 / 逐文件真下载",
                 res.complete() && res.source.equals("codeload ZIP") && res.code==200
                 && res.okCount==4 && res.skipCount==0 && res.errCount==0 && res.binaryCount==1
                 && res.info.zipEntries==5 && has(res.text(),"★ 21000","Apache-2.0","✅ 完整"));
            ok("二进制逐条写明原因、不中断其余", has(res.text(),"assets/logo.png","二进制扩展名"));
            Map<String,String> got=recover(res.txt);
            ok("平铺 TXT 只写文件名+正文、逐字节可还原（含中文 / 子路径）",
                 got.containsKey("README.md") && got.get("README.md").equals("# minimind\nprint('hello')\n")
                 && got.containsKey("model.py") && got.get("model.py").equals("class Model:\n    pass\n")
                 && got.containsKey("train.py") && got.containsKey("中文.md")
                 && has(res.txt,"# 原相对路径：src/model.py"));
            ok("进度回调含主页 / 整包 / 解包三段", stages.size()>=3 && has(stages.toString(),"①","②"));
        }

        System.out.println("\n=== 3. 整包拿不到 → raw 兜底，如实不算完整 ===");
        try(Mock m=new Mock(FILES)){
            m.zipFail=true;
            RepoCrawl.Result res=RepoCrawl.crawl("https://github.com/jingyaogong/minimind","",5000,
                RepoCrawl.PRESETS[1],m.base(),m.base()+"/codeload",m.base()+"/raw",null);
            ok("兜底逐文件爬了、但明确写「不算整包完整」",
                 res.source.contains("raw") && !res.complete()
                 && has(res.completeness(),"兜底","不算整包完整")
                 && res.okCount>0 && has(res.txt,"print('hello')"));
        }
        try(Mock m=new Mock(FILES)){
            m.home429=true;
            RepoCrawl.Result res=RepoCrawl.crawl("https://github.com/jingyaogong/minimind","",3000,
                RepoCrawl.PRESETS[1],m.base(),m.base()+"/codeload",m.base()+"/raw",null);
            ok("429 用你修的 HttpStatus 给人话 + 建议", !res.complete()
                 && has(res.err,"HTTP 429","请求太频繁","建议"));
        }
        RepoCrawl.Result bad=RepoCrawl.crawl("随便一段文字","",1000,null);
        ok("不是仓库地址明确拒绝、不编造", has(bad.err,"没认出 GitHub 仓库地址","jingyaogong/minimind"));

        System.out.println("\n=== 4. Python 完整（不要不支持）===");
        Object[][] py={
          {"import 模块","import math\nfrom math import pow as p\nprint(math.sqrt(16), math.floor(3.7), p(2,8))", "4 3 256"},
          {"json / re","import json, re\nprint(json.loads('{\"a\":[1,2]}')['a'])\nprint(re.findall('[0-9]+','a12b3'))", "[1, 2]"},
          {"try/except/finally","try:\n    print(1/0)\nexcept ZeroDivisionError as e:\n    print('caught')\nfinally:\n    print('done')", "caught"},
          {"lambda + map","f = lambda x: x * 2\nprint(f(21))\nprint(list(map(lambda y: y+1, [1,2,3])))", "42"},
          {"列表推导带 if","a=[1,2,3,4]\nprint([x*x for x in a if x>1])", "[4, 9, 16]"},
          {"f-string","import math\nname='minimind'\nn=7\nprint(f'{name} has {n} sqrt={math.sqrt(9)}')", "minimind has 7"},
          {"class + self + 方法","class Dog:\n    def __init__(self, n):\n        self.name = n\n    def hi(self):\n        return 'hi ' + self.name\nd=Dog('wwj')\nprint(d.hi(), d.name)", "hi wwj wwj"},
          {"raise / del / 内置","try:\n    raise ValueError('bad')\nexcept Exception as e:\n    print('got', e)\nd={'a':1,'b':2}\ndel d['a']\nprint(len(d), sum([1,2,3]), abs(-5), round(3.6))", "ValueError: bad"},
          {"递归 + 并行不回归","def f(n):\n    if n <= 1:\n        return 1\n    return n*f(n-1)\nprint(f(6))", "720"},
        };
        for(Object[] t:py){
            PyLite.Result x=PyLite.run((String)t[1]);
            ok("Py 真跑："+t[0], x.err.length()==0 && x.out.contains((String)t[2]));
        }
        ok("PyLint 不再把 import/class/lambda 误报「不支持」",
             !has(PyLint.check("import math\nclass A:\n    pass\nf = lambda x: x\n").text(),"PyLite 边界","跑不了"));
        ok("PyLite.NOTE 写完整口径、不再写「不支持」",
             has(PyLite.NOTE,"完整日常 Python","import","class","lambda","f-string")
             && !PyLite.NOTE.contains("不内置 import"));
        ok("PyRunner 4 份并行独立", PyRunner.sameCode("x=1\nprint(x)",4).get(3).out.equals("1\n"));

        System.out.println("\n=== 5. 翻译总闸 + 白名单（修「关不了」）===");
        TranslateGate.clear(); TranslateGate.master=true;
        ok("默认全放行", TranslateGate.allow("https://github.com/jingyaogong/minimind"));
        TranslateGate.add("https://github.com/jingyaogong/minimind");
        ok("白名单 URL → 保留原文、不翻译", !TranslateGate.allow("https://github.com/a/b")
             && !TranslateGate.allow("https://www.github.com/x")
             && has(TranslateGate.reason("https://github.com/a/b"),"白名单","保留原文"));
        TranslateGate.clear(); TranslateGate.add("com");
        ok("后缀 com → 所有 .com 不翻", !TranslateGate.allow("https://a.com/x")
             && !TranslateGate.allow("https://sub.b.com/y") && TranslateGate.allow("https://a.cn/z"));
        TranslateGate.clear(); TranslateGate.add("prefix:https://raw.githubusercontent.com");
        ok("前缀规则命中", !TranslateGate.allow("https://raw.githubusercontent.com/a/b/main/x.py")
             && TranslateGate.allow("https://github.com/a"));
        TranslateGate.clear(); TranslateGate.master=false;
        ok("总闸关 → 所有注入分支统一跳过", !TranslateGate.allow("https://anything.com")
             && has(TranslateGate.reason("https://x.com"),"总闸已关","sticky 不再抢跑"));
        TranslateGate.master=true;
        TranslateGate.add("example.org");
        ok("序列化 / 反序列化 / 删除",
             TranslateGate.load(TranslateGate.serialize())==1
             && TranslateGate.whiteMatch("https://example.org/x"));
        TranslateGate.remove("example.org");

        System.out.println("\n=== 6. 网址黑名单（默认 .xxx / 后缀 / 前缀 / 拦截页）===");
        WebBlack.resetToDefault();
        ok("默认 .xxx 成人网址拦截", WebBlack.blocked("https://adult.xxx/x")
             && WebBlack.blocked("http://a.b.xxx/") && !WebBlack.blocked("https://github.com/"));
        WebBlack.add("com");
        ok("后缀 com → github.com 一起拦（如实范围很广）",
             WebBlack.blocked("https://github.com/jingyaogong/minimind")
             && WebBlack.match("https://github.com/").equals("suffix:com"));
        ok("拦截页写明命中规则 + 怎么删", has(WebBlack.blockedPage("https://a.com/x","suffix:com"),
                 "已拦截","suffix:com","删","范围很广"));
        WebBlack.remove("com");
        ok("删掉后缀即放行", !WebBlack.blocked("https://github.com/"));
        WebBlack.add("prefix:https://evil");
        ok("前缀黑名单", WebBlack.blocked("https://evil.example.com/x")
             && !WebBlack.blocked("https://good.example.com/x"));
        WebBlack.add("https://spam.cn/news");
        ok("某个网址/域名规则", WebBlack.blocked("https://spam.cn/other")
             && !WebBlack.blocked("https://ok.cn/"));
        ok("序列化含默认 .xxx", has(WebBlack.serialize(),"suffix:xxx")
             && WebBlack.load(WebBlack.serialize())>=1);
        WebBlack.resetToDefault();

        System.out.println("\n=== 7. 接入点 / 版本 / 文案 ===");
        String ma=read(APP+"MainActivity.java"), mf=read(WS+"app/AndroidManifest.xml"),
               sa=read(APP+"GitHubSpiderActivity.java"), cl=read(APP+"Changelog.java"),
               rm=read(WS+"README.md"), site=read(WS+"_t71/site_clean.html"),
               rc=read(APP+"RepoCrawl.java"), qs=read(APP+"RepoQueueService.java");
        ok("onPageFinished 唯一总闸 gateOk，sticky 分支也过闸",
             has(ma,"final boolean gateOk = TranslateGate.allow(url)","gateOk && hotAutoZh",
                    "gateOk && !autoZhNow && hotSticky"));
        ok("关总闸同时清 sticky / autoZh / master / 撤译文",
             has(ma,"hotSticky = on;","Prefs.setTranslateSticky(this, on)",
                    "TranslateGate.master = on;","restoreOriginal()"));
        ok("显示原文也关默认自动，换页不再翻回来",
             has(ma,"显示原文 = 明确不想再自动翻","setAutoTranslateZh(this, false); hotAutoZh = false"));
        ok("地址栏 + 主文档导航都过黑名单，给拦截页",
             has(ma,"WebBlack.match(q)","WebBlack.match(url)","WebBlack.blockedPage"));
        ok("菜单 65 / 66 与规则对话框",
             has(ma,"acts.add(65)","acts.add(66)","ruleListDialog(true)","ruleListDialog(false)",
                    "translateWhite","webBlack","🚫 网址黑名单","🈲 翻译白名单"));
        ok("Manifest 版本 ≥139 / 通知权限 / 前台服务注册",
             manifestAtLeast(mf,139) && has(mf,"POST_NOTIFICATIONS",
                    "FOREGROUND_SERVICE",".RepoQueueService"));
        ok("爬虫页多行 / 连续爬 / 通知权限 / 仓库信息口径",
             has(sa,"📚 多仓库连续（通知）","POST_NOTIFICATIONS","RepoQueueService.EXTRA_URLS",
                    "RepoCrawl.note()","setSingleLine(false)","多行"));
        ok("服务：逐个真爬 + 写 TXT + 通知 + 礼貌间隔 + 汇总",
             has(qs,"RepoCrawl.crawl","DownloadNotice.message","Thread.sleep(1200)","连续爬取汇总",
                    "startForeground","完整代码"));
        ok("RepoCrawl 纯 Java 且明写「不调官方 API」",
             has(rc,"不调 api.github.com","codeload","react-app.embeddedData","zip")
             && !has(rc,"https://api.github.com","android."));
        ok("日志版本 ≥139 / 137 与 138 各一条且唯一 / 记下真因",
             versionAtLeast(cl,139)
             && cl.indexOf("{ \"0.137\", CURRENT_TIME")==cl.lastIndexOf("{ \"0.137\", CURRENT_TIME")
             && cl.indexOf("{ \"0.138\", CURRENT_TIME")==cl.lastIndexOf("{ \"0.138\", CURRENT_TIME")
             && has(cl,"translateSticky","白名单",".xxx","非官方 API","完整日常 Python"));
        ok("README / 官网 0.138 卡片",
             has(rm,"（v0.138）","翻译白名单","网址黑名单",".xxx","jingyaogong/minimind")
             && has(site,"（v0.138）","RepoCrawl","TranslateGate","WebBlack",".xxx"));
        ok("0.136 不回归：MiniJson / HttpStatus / 菜单 64",
             MiniJson.getNum(MiniJson.parse("{\"a\":2}"),"a")==2
             && has(HttpStatus.message(403),"被拒绝")
             && has(ma,"acts.add(64)","GitHubSpiderActivity.class"));

        System.out.println("\n=== Test142: "+pass+" 通过 / "+fail+" 失败 ===");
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
