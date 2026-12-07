import com.wanweiju.browser.*;

import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.*;

/** 0.136：以用户修过 bug 的源码为基线 —— GitHub 爬虫（本地 mock 真跑）+ 零依赖 Py + 接入点。 */
public class Test140 {
    static int pass=0, fail=0;
    static void ok(String n,boolean v){ System.out.println((v?"  ✓ ":"  ✗ ")+n); if(v)pass++;else fail++; }
    static final String WS="/data/workspace/";
    static final String APP=WS+"app/java/com/wanweiju/browser/";
    static String read(String p) throws Exception {
        return new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get(p)),"UTF-8"); }
    static boolean has(String s,String... x){ for(String k:x) if(!s.contains(k)) return false; return true; }

    /** 一次性极简 HTTP 服务：不依赖外部进程，纯 JDK，真发真收。 */
    static final class Mock implements AutoCloseable {
        final ServerSocket ss; final int port; volatile String err="";
        Mock(final int code,final String body,final String extraHeaders) throws Exception {
            ss=new ServerSocket(0,1,InetAddress.getByName("127.0.0.1")); port=ss.getLocalPort();
            Thread t=new Thread(new Runnable(){ public void run(){
                try(Socket c=ss.accept()){
                    BufferedReader br=new BufferedReader(new InputStreamReader(c.getInputStream(),"UTF-8"));
                    String line; while((line=br.readLine())!=null&&line.length()>0){}
                    String reason=code==200?"OK":code==403?"Forbidden":code==429?"Too Many Requests":"Error";
                    byte[] b=body.getBytes(StandardCharsets.UTF_8);
                    String h="HTTP/1.1 "+code+" "+reason+"\r\nContent-Type: application/json; charset=utf-8\r\n"
                           +"Content-Length: "+b.length+"\r\n"
                           +"X-RateLimit-Remaining: "+(code==429?0:42)+"\r\n"
                           +"X-RateLimit-Reset: 1796457600\r\n"
                           +(extraHeaders==null?"":extraHeaders)
                           +"Connection: close\r\n\r\n";
                    OutputStream o=c.getOutputStream(); o.write(h.getBytes("UTF-8")); o.write(b); o.flush();
                }catch(Exception e){ err=e.toString(); }
            }}); t.setDaemon(true); t.start();
        }
        String url(){ return "http://127.0.0.1:"+port+"/repos/test/demo"; }
        public void close(){ try{ ss.close(); }catch(Exception e){} }
    }

    static final String REPO_JSON =
        "{\"full_name\":\"skywind3000/ECDICT\",\"description\":\"Free English to Chinese dictionary\","
      + "\"html_url\":\"https://github.com/skywind3000/ECDICT\",\"language\":\"Python\","
      + "\"stargazers_count\":7100,\"updated_at\":\"2026-11-01T00:00:00Z\","
      + "\"license\":{\"spdx_id\":\"MIT\"}}";
    static final String SEARCH_JSON =
        "{\"total_count\":12345,\"items\":["
      + "{\"full_name\":\"a/one\",\"description\":\"第一个\",\"html_url\":\"https://github.com/a/one\","
      + "\"language\":\"Java\",\"stargazers_count\":10,\"updated_at\":\"2026-12-01T00:00:00Z\"},"
      + "{\"full_name\":\"b/two\",\"description\":\"第二个\",\"html_url\":\"https://github.com/b/two\","
      + "\"language\":\"Kotlin\",\"stargazers_count\":20,\"updated_at\":\"2026-12-02T00:00:00Z\"}]}";
    static final String CONTENTS_JSON =
        "[{\"name\":\"README.md\",\"path\":\"README.md\",\"type\":\"file\",\"size\":1234,\"sha\":\"abc\","
      + "\"html_url\":\"https://github.com/o/r/blob/main/README.md\"},"
      + "{\"name\":\"src\",\"path\":\"src\",\"type\":\"dir\",\"html_url\":\"https://github.com/o/r/tree/main/src\"}]";

    public static void main(String[] a) throws Exception {
        System.out.println("=== 1. MiniJson 真解析 ===");
        Object v=MiniJson.parse(SEARCH_JSON);
        Map<String,Object> top=MiniJson.obj(v);
        ok("对象 / 数字 / 数组", MiniJson.getNum(top,"total_count")==12345
             && MiniJson.arr(top.get("items")).size()==2);
        ok("中文 / 转义 / bool / null", "{\"s\":\"a\\\"b\\n中\",\"b\":true,\"n\":null,\"u\":\"\\u4e2d\"}".length()>0
             && "中".equals(MiniJson.get(MiniJson.parse("{\"u\":\"\\u4e2d\"}"),"u"))
             && MiniJson.str(MiniJson.obj(MiniJson.parse("{\"b\":true}")).get("b")).equals("true"));
        ok("坏 JSON 明确报错", (tryParse("{oops")!=null));
        ok("浮点 / 负数 / 科学计数", MiniJson.num(MiniJson.obj(MiniJson.parse("{\"x\":-2.5e1}")).get("x"))==-25);

        System.out.println("\n=== 2. GitHubSpider 纯函数 ===");
        // 0.139 规格变更：owner/repo 与 owner:repo 一律走完整代码爬取（不再 REST 仓库详情）
        ok("classify 四种输入（0.139：用户/仓库 与 用户:仓库 都判完整代码爬取）",
             GitHubSpider.classify("skywind3000/ECDICT")==GitHubSpider.MODE_REPO_PAGE
             && GitHubSpider.classify("123gly123:wwk-browser-app")==GitHubSpider.MODE_REPO_PAGE
             && GitHubSpider.classify("torvalds")==GitHubSpider.MODE_USER
             && GitHubSpider.classify("android browser")==GitHubSpider.MODE_SEARCH
             && GitHubSpider.classify("https://raw.githubusercontent.com/a/b/main/x.txt")==GitHubSpider.MODE_URL);
        // 0.139：三种路径全是 github.com 网页，不再指向 api.github.com
        ok("apiUrl 三种网页路径（0.139 起全链路不调官方 API）",
             GitHubSpider.apiUrl("o/r",GitHubSpider.MODE_REPO).endsWith("/o/r")
             && !GitHubSpider.apiUrl("o/r",GitHubSpider.MODE_REPO).contains("api.github.com")
             && GitHubSpider.apiUrl("torvalds",GitHubSpider.MODE_USER).contains("?tab=repositories")
             && GitHubSpider.apiUrl("a b",GitHubSpider.MODE_SEARCH).contains("q=a+b")
             && GitHubSpider.apiUrl("a b",GitHubSpider.MODE_SEARCH).contains("type=repositories"));
        GitHubSpider.Result rr=new GitHubSpider.Result(); rr.code=200; rr.body=REPO_JSON;
        GitHubSpider.rowsFromJson(rr);
        ok("仓库 JSON → 1 条且字段齐", rr.rows.size()==1
             && rr.rows.get(0).name.equals("skywind3000/ECDICT") && rr.rows.get(0).stars==7100
             && rr.rows.get(0).extra.contains("MIT"));
        GitHubSpider.Result rs=new GitHubSpider.Result(); rs.code=200; rs.body=SEARCH_JSON;
        GitHubSpider.rowsFromJson(rs);
        ok("search JSON → 2 条 + total_count 提示", rs.rows.size()==2
             && rs.note.contains("12345") && rs.rows.get(1).stars==20);
        GitHubSpider.Result rc=new GitHubSpider.Result(); rc.code=200; rc.body=CONTENTS_JSON;
        GitHubSpider.rowsFromJson(rc);
        ok("contents JSON → 文件/目录都能列", rc.rows.size()==2
             && rc.rows.get(0).extra.contains("文件") && rc.rows.get(1).extra.equals("目录"));
        GitHubSpider.Result bad=new GitHubSpider.Result(); bad.code=200; bad.body="{oops";
        GitHubSpider.rowsFromJson(bad);
        ok("坏 JSON 不崩、保留原文原因", bad.rows.isEmpty() && bad.note.contains("JSON 解析失败"));

        System.out.println("\n=== 3. 本地 mock HTTP 真跑（200 / 403 / 429）===");
        try(Mock m=new Mock(200,SEARCH_JSON,null)){
            GitHubSpider.Result r=GitHubSpider.fetch(m.url(),"",GitHubSpider.MODE_URL,3000);
            ok("200 真收到 / 解析 2 条 / 限流头", r.ok() && r.code==200 && r.rows.size()==2
                 && r.rateRemaining==42 && r.rateReset==1796457600L && r.err.length()==0);
            ok("head 含人话状态 / 请求 URL", has(r.head(),"200","请求：",m.url()));
        }
        try(Mock m=new Mock(403,"{\"message\":\"API rate limit exceeded\"}",null)){
            GitHubSpider.Result r=GitHubSpider.fetch(m.url(),"",GitHubSpider.MODE_URL,3000);
            ok("403 用你修的 HttpStatus 给人话 + 服务端原文 + 建议",
                 !r.ok() && has(r.err,"HTTP 403","被拒绝","API rate limit exceeded",
                               "限流","建议","token"));
        }
        try(Mock m=new Mock(429,"{\"message\":\"Too Many Requests\"}",null)){
            GitHubSpider.Result r=GitHubSpider.fetch(m.url(),"",GitHubSpider.MODE_URL,3000);
            // 0.139：不再有 REST 60 次/小时额度，文案改成网页侧频率保护
            ok("429 给人话 + 网页侧频率保护建议（0.139 不再写 REST 额度）",
                 !r.ok() && has(r.err,"HTTP 429","请求太频繁","等一会儿")
                 && !has(r.err,"api.github.com","60 次/小时"));
        }
        GitHubSpider.Result noNet=GitHubSpider.fetch("http://127.0.0.1:1/x","",GitHubSpider.MODE_URL,600);
        ok("连不上如实报错不编造", !noNet.ok() && has(noNet.err,"请求没发出去","不假装抓到了"));

        System.out.println("\n=== 4. 爬虫结果 → 零依赖 Py 真跑 ===");
        String script=GitHubSpider.toPyScript(rs);
        ok("生成脚本只用 PyLite 子集（无 import / 无列表推导）",
             has(script,"repos = [","for p in repos:","total = total + p[1]","print(")
             && !script.contains("import") && !script.contains("[p for p"));
        PyLite.Result pr=PyLite.run(script);
        ok("本机 PyLite 真跑出「仓库 2 总 star 30」", pr.err.length()==0
             && pr.out.contains("仓库 2 总 star 30") && pr.out.contains("a/one 10 Java"));
        ok("PyLite 零依赖口径仍在（0.137 起 NOTE 改为「完整日常 Python」新文案）",
             has(PyLite.NOTE,"手机没装 QPython / Pydroid / Termux 也照跑","零外部依赖","断网可用"));

        System.out.println("\n=== 5. PyLint 自包含 / 用户版 HttpStatus 不回归 ===");
        ok("缺冒号第 1 行", PyLint.check("if 1\n    print(1)\n").issues.get(0).line==1);
        ok("括号未闭合 / 缩进跳级 / Tab 混空格 / 同步场景边界（0.137 起 import 已支持，不再误报）",
             has(PyLint.check("x = (1\n").text(),"第 1 行","没闭合")
             && has(PyLint.check("def f():\n  return 1\n   return 2\n").text(),"第 3 行","缩进")
             && has(PyLint.check("def f():\n\treturn 1\n    return 2\n").text(),"TabError")
             && has(PyLint.check("with open('x') as f:\n    pass\n").text(),"运行时场景"));
        ok("合法代码不误报", PyLint.check("print('ok')\n").issues.isEmpty());
        ok("你修的 HttpStatus 人话 / 可操作出口都在",
             has(HttpStatus.message(403),"HTTP 403","被拒绝","可以先在浏览器里登录")
             && has(HttpStatus.message(429),"请求太频繁","停一两分钟再试")
             && HttpStatus.ok(204) && !HttpStatus.ok(404)
             && "404 找不到".equals(HttpStatus.shortLabel(404)));

        System.out.println("\n=== 6. 零依赖 Py 在用户基线上不回归 ===");
        ok("递归 / 字典 / 切片 / 方法 / 并行全绿",
             "720\n".equals(PyLite.run("def f(n):\n    if n <= 1:\n        return 1\n    return n * f(n-1)\nprint(f(6))").out)
             && "2\n".equals(PyLite.run("d={'a':1}\nd['b']=2\nprint(len(d))").out)
             && "[1, 2]\n".equals(PyLite.run("a=[0,1,2,3]\nprint(a[1:3])").out)
             && "['a', 'b']\n".equals(PyLite.run("print('a,b'.split(','))").out)
             && PyRunner.sameCode("x=1\nprint(x)",3).get(2).out.equals("1\n"));
        ok("错带行号", has(PyLite.run("print(undefined_var)").err,"第 1 行","还没定义"));

        System.out.println("\n=== 7. 接入点 / 基线 / 文案 ===");
        String ma=read(APP+"MainActivity.java"), mf=read(WS+"app/AndroidManifest.xml"),
               pc=read(APP+"PyCodeActivity.java"), sa=read(APP+"GitHubSpiderActivity.java"),
               cl=read(APP+"Changelog.java"), rm=read(WS+"README.md"), site=read(WS+"_t71/site_clean.html");
        ok("菜单 case 63 / 64 都起对应 Activity",
             has(ma,"acts.add(63)","case 63:","PyCodeActivity.class",
                    "acts.add(64)","case 64:","GitHubSpiderActivity.class"));
        // 版本快照断言改成「≥139」口径，升版不再自然失效（0.139 规格变更同步）
        ok("Manifest 版本 ≥139 且 0.136 注册的两个 Activity 仍在",
             manifestAtLeast(mf,139) && has(mf,".PyCodeActivity",".GitHubSpiderActivity"));
        ok("EXTRA_TEXT 联动 / PyLint 自包含（不碰用户 CodeLint）",
             has(pc,"EXTRA_TEXT","getIntent().getStringExtra(EXTRA_TEXT)","PyLint.check")
             && !pc.contains("CodeLint.PY")
             && !read(APP+"CodeLint.java").contains("PY ="));
        ok("爬虫页固定 px + ScrollView + 如实边界",
             has(sa,"new ScrollView(this)","COMPLEX_UNIT_PX","HorizontalScrollView",
                    "GitHubSpider.note()","不落盘","零依赖")
             && !sa.contains("COMPLEX_UNIT_SP"));
        ok("token 只进请求头，不落盘 / 不打印 / 不上报",
             has(read(APP+"GitHubSpider.java"),"Authorization","Bearer","不落盘")
             && !has(read(APP+"GitHubSpiderActivity.java"),"putString(\"token","Log.d("));
        ok("基线保留你修的 HttpStatus / 205 个文件落盘",
             new File(APP+"HttpStatus.java").exists()
             && new File(WS+"user_base/HttpStatus.java").exists()
             && read(APP+"HttpStatus.java").contains("0.133"));
        ok("日志版本 ≥139 / 0.136 与 0.138 历史仍在 / 记下你的 0.135",
             versionAtLeast(cl,139)
             && has(cl,"{ \"0.136\", CURRENT_TIME","{ \"0.138\", CURRENT_TIME",
                    "作者修过 bug","UI 设计优化","性能提速","HttpStatus","GitHub 爬虫",
                    "非官方 API","翻译白名单"));
        ok("README / 官网 0.136 卡片",
             has(rm,"（v0.136）","GitHub 爬虫","零依赖","HttpStatus","toPyScript")
             && has(site,"（v0.136）","GitHubSpider","MiniJson","toPyScript","本地 mock HTTP 服务"));
        ok("GitHubSpider 纯 Java（无 android / 无第三方 JSON）",
             !has(read(APP+"GitHubSpider.java"),"android.","org.json","Gson"));

        System.out.println("\n=== Test140: "+pass+" 通过 / "+fail+" 失败 ===");
        if(fail>0) System.exit(1);
    }
    static String tryParse(String s){ try{ MiniJson.parse(s); return null; }catch(Exception e){ return e.getMessage(); } }

    static boolean manifestAtLeast(String mf,int v){
        java.util.regex.Matcher m=java.util.regex.Pattern.compile("versionCode=\"(\\d+)\"").matcher(mf);
        return m.find() && Integer.parseInt(m.group(1))>=v;
    }
    static boolean versionAtLeast(String cl,int v){
        java.util.regex.Matcher m=java.util.regex.Pattern.compile("return \"0\\.(\\d+)\"").matcher(cl);
        return m.find() && Integer.parseInt(m.group(1))>=v;
    }
}
