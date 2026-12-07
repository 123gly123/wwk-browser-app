import com.wanweiju.browser.*;

import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.regex.*;

/** 0.143：GitHub 上传文件入口恢复 + 错误透传 + 准入检查，本地 mock HTTP 真跑。 */
public class Test147 {
    static int pass=0, fail=0;
    static void ok(String n,boolean v){ System.out.println((v?"  ✓ ":"  ✗ ")+n); if(v)pass++;else fail++; }
    static boolean has(String s,String... x){ for(String k:x) if(!s.contains(k)) return false; return true; }
    static final String APP="/data/workspace/app/java/com/wanweiju/browser/";
    static final String WS="/data/workspace/";
    static final String TK="ghp_abcdefghijklmnopqrstuvwxyz1234567890";
    static String read(String p)throws Exception{return new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get(p)),"UTF-8");}

    public static void main(String[] a) throws Exception {
        System.out.println("=== 1. 入口从死代码恢复 ===");
        String ma=read(APP+"MainActivity.java");
        // 0.145：菜单里 0.143/0.144 的两个 GitHub 新增项按作者要求撤掉，
        // 网页上传改走 WebView 原生回调，不再需要 App 入口。
        ok("菜单无 67/68 新增项、令牌直连代码保留但不暴露",
             !has(ma,"acts.add(67)","acts.add(68)","case 67:","case 68:")
          && has(ma,"private void tokenDialog()","public boolean onShowFileChooser"));
        // 0.145：菜单新增项按作者要求撤掉，令牌直连保留代码但不再从菜单暴露，
        // 零调用是预期状态；网页上传改走 WebView 原生回调，不再依赖任何入口。
        int calls=ma.split("tokenDialog\\(\\)",-1).length-1;
        ok("令牌直连代码保留、菜单无新增入口（调用点 "+calls+" 处=仅定义）",
             calls==1 && has(ma,"private void tokenDialog()") && !ma.contains("acts.add(67)"));
        ok("网页上传改走原生回调、轻加载页不再塞直达按钮",
             has(ma,"public boolean onShowFileChooser")
          && !ma.contains("⬆ 上传文件到 GitHub"));
        ok("上传面板自包含用户名 / 仓库名 / 令牌", has(ma,
            "private void tokenDialog()","GitHub 用户名（例如 123gly123）","仓库名（例如 wwk-browser-app）",
            "githubUser","githubRepo","githubToken","GitHubUpload.validate"));
        ok("文件选择回传分支仍在（链路没断）", has(ma,"if (req == REQ_API_FILE)","apiUpload("));

        System.out.println("\n=== 2. 准入检查（发请求之前就讲清原因）===");
        ok("空令牌明确拦下且说明「写必须带令牌」",
             has(GitHubUpload.validate("","o","r","index.html",10),"没填访问令牌","纯爬虫只能读"));
        ok("乱码令牌提示重填", has(GitHubUpload.validate("abc","o","r","index.html",10),"不像 GitHub 访问令牌"));
        ok("owner / repo 非法", GitHubUpload.validate(TK,"bad owner","r","index.html",10)!=null
             && GitHubUpload.validate(TK,"o","../r","index.html",10)!=null);
        ok("路径 .. / 绝对路径 / 反斜杠 都拒",
             GitHubUpload.validate(TK,"o","r","../x",1)!=null
          && GitHubUpload.validate(TK,"o","r","/x",1)!=null
          && GitHubUpload.validate(TK,"o","r","a\\b",1)!=null);
        ok("超过 2 MiB 拒、刚好 2 MiB 放行",
             GitHubUpload.validate(TK,"o","r","x.bin",2L*1024*1024+1)!=null
          && GitHubUpload.validate(TK,"o","r","x.bin",2L*1024*1024)==null);
        ok("合法输入放行", GitHubUpload.validate(TK,"123gly123","wwk-browser-app","docs/a.txt",123)==null);
        ok("Base64 与 JDK 一致（3 组长度）", b64Match(new byte[]{1,2,3})
             && b64Match("hello 中文".getBytes(StandardCharsets.UTF_8))
             && b64Match(new byte[0]));

        System.out.println("\n=== 3. 错误人话（不再只甩「提交文件失败」）===");
        ok("401 / 403 / 404 / 409 / 422 / 429 各有可动手建议",
             has(GitHubUpload.friendly(401,"Bad credentials"),"令牌","重新粘贴")
          && has(GitHubUpload.friendly(403,"Resource not accessible"),"Contents(读写)")
          && has(GitHubUpload.friendly(404,"Not Found"),"仓库不存在","新建文件时 GET 取 sha 返回 404 是正常的")
          && has(GitHubUpload.friendly(409,"Conflict"),"重试")
          && has(GitHubUpload.friendly(422,"Invalid request"),"分支名","main")
          && has(GitHubUpload.friendly(429,"rate limit"),"等一会儿"));
        ok("0 码 / 5xx 也不谎称是令牌问题",
             has(GitHubUpload.friendly(0,""),"连不上 GitHub","网络")
          && has(GitHubUpload.friendly(502,""),"GitHub 服务端"));

        System.out.println("\n=== 4. 本地 mock HTTP 真跑整条上传链路 ===");
        // 4a. GET 404（新文件）→ PUT 201，逐项核对请求
        try(Mock m=new Mock(new int[]{404,201})){
            GitHubApi.apiBase=m.base();
            final byte[] payload="# hello 中文\n".getBytes(StandardCharsets.UTF_8);
            final Res r=new Res();
            GitHubApi.putFile("123gly123","wwk-browser-app","index.html",payload,
                    "Add index.html",TK,r.cb);
            ok("回调在 5 秒内完成", r.done.await(5, TimeUnit.SECONDS) && r.title.length()>0);
            ok("GET 取 sha 404 被当新文件，继续真的发了 PUT（不是只报失败）",
                 r.ok && m.hits.size()==2 && m.hits.get(0).startsWith("GET /repos/123gly123/wwk-browser-app/contents/index.html?ref=main")
                 && m.hits.get(1).equals("PUT /repos/123gly123/wwk-browser-app/contents/index.html")
                 && has(r.body,"已新建","index.html"));
            ok("PUT 带 Bearer 令牌 / JSON 头 / X-GitHub-Api-Version",
                 m.headers.size()>=2 && has(m.headers.get(1),"Bearer "+TK,"application/json","2022-11-28"));
            String b64=m.bodies.size()>=2?field(m.bodies.get(1),"content"):"";
            ok("PUT body 的 Base64 解码 == 原字节（逐字节）",
                 b64.length()>0 && Arrays.equals(java.util.Base64.getDecoder().decode(b64),payload));
            ok("PUT body 带 message / branch / 无 sha（新文件）",
                 m.bodies.size()>=2 && has(m.bodies.get(1),"\"message\"","\"branch\":\"main\"") && !has(m.bodies.get(1),"\"sha\":"));
        }
        // 4b. 覆盖已有文件：GET 200 带 sha → PUT 带 sha
        try(Mock m=new Mock(new int[]{200,200})){
            GitHubApi.apiBase=m.base();
            final Res r=new Res();
            GitHubApi.putFile("o","r","a.txt","x".getBytes("UTF-8"),"", TK,r.cb);
            ok("GET 返回 sha 时 PUT 带上 sha、结果写「已覆盖更新」",
                 r.done.await(5,TimeUnit.SECONDS) && r.ok
                 && m.bodies.size()>=2 && has(m.bodies.get(1),"\"sha\":\"deadbeef\"") && has(r.body,"已覆盖更新"));
        }
        // 4c. 401 不再被吞：只发一次 GET，直接 err 且给出令牌建议
        try(Mock m=new Mock(new int[]{401,201})){
            GitHubApi.apiBase=m.base();
            final Res r=new Res();
            GitHubApi.putFile("o","r","a.txt","x".getBytes("UTF-8"),"", TK,r.cb);
            ok("401 真因透传：不再吞掉再盲目 PUT，请求清单只有 1 条",
                 r.done.await(5,TimeUnit.SECONDS) && !r.ok && m.hits.size()==1
                 && has(r.title+r.body,"401","令牌","重新粘贴"));
        }
        // 4d. 网络失败也不吞：必须报「连不上」而不是「提交文件失败」
        try(Mock m=new Mock(new int[]{403,201})){
            GitHubApi.apiBase=m.base();
            final Res r=new Res();
            GitHubApi.putFile("o","r","a.txt","x".getBytes("UTF-8"),"", TK,r.cb);
            ok("403 给出写权限 / 限流建议，不谎称成功",
                 r.done.await(5,TimeUnit.SECONDS) && !r.ok && has(r.body,"403","Contents(读写)"));
        }
        // 4e. 空令牌：Validate 在发请求之前就拦，一个请求都不发
        try(Mock m=new Mock(new int[]{200,201})){
            GitHubApi.apiBase=m.base();
            final Res r=new Res();
            GitHubApi.putFile("o","r","a.txt","x".getBytes("UTF-8"),"", "",r.cb);
            ok("空令牌 0 请求、明确写「不能上传」",
                 r.done.await(5,TimeUnit.SECONDS) && !r.ok && m.hits.size()==0
                 && has(r.title,"不能上传") && has(r.body,"没填访问令牌"));
        }
        GitHubApi.apiBase=GitHubApi.API;   // 还原，不污染后续测试
        ok("apiBase 还原为官方默认", GitHubApi.apiBase.equals("https://api.github.com"));

        System.out.println("\n=== 5. 爬虫零 API 不回归 / 文案口径 ===");
        String gh=read(APP+"GitHubApi.java"), up=read(APP+"GitHubUpload.java"), cl=read(APP+"Changelog.java");
        ok("GitHubApi 只用于写操作，爬虫类不引用 apiBase",
             !has(read(APP+"GitHubSpider.java"),"GitHubApi.apiBase")
          && !has(read(APP+"RepoCrawl.java"),"GitHubApi.apiBase"));
        ok("GitHubUpload.note 写明「写必须 REST+令牌，爬虫只读零 API」",
             has(GitHubUpload.note(),"写文件必须走 REST API","纯 GET 爬虫","0.139","互不冲突"));
        ok("GitHubApi.note 记下 0.143 入口恢复", has(GitHubApi.note(),"0.143","菜单","恢复"));
        ok("0.143 日志条目唯一", cl.indexOf("{ \"0.143\", CURRENT_TIME")>0
             && cl.indexOf("{ \"0.143\", CURRENT_TIME")==cl.lastIndexOf("{ \"0.143\", CURRENT_TIME"));
        ok("交付物写「作者」口径、不出现对话式指代",
             !has(up,"你修过","我这边","按你给的") && has(cl,"按作者给的标准"));
        ok("0.138 黑白名单 / 0.139 爬虫分类 / 0.141 ZIP 不回归",
             TranslateGate.allow("https://a.cn/x") && WebBlack.blocked("https://a.xxx/x")
          && GitHubSpider.classify("123gly123:wwk-browser-app")==GitHubSpider.MODE_REPO_PAGE
          && has(ZipToTxt.note(),"一个条目都不丢"));

        System.out.println("\n=== Test147: "+pass+" 通过 / "+fail+" 失败 ===");
        if(fail>0) System.exit(1);
    }

    static boolean b64Match(byte[] b){
        return GitHubUpload.b64(b).equals(java.util.Base64.getEncoder().encodeToString(b));
    }
    static String field(String json,String key){
        Matcher m=Pattern.compile("\""+key+"\"\\s*:\\s*\"([^\"]*)\"").matcher(json);
        return m.find()?m.group(1):"";
    }

    static final class Res {
        final CountDownLatch done=new CountDownLatch(1);
        volatile boolean ok; volatile String title="", body="";
        final GitHubApi.Cb cb=new GitHubApi.Cb(){
            public void ok(String t,String b){ title=t; body=b; ok=true; done.countDown(); }
            public void err(String t,String b){ title=t; body=b; ok=false; done.countDown(); }
        };
    }

    /** 单线程 mock：按 codes[] 顺序响应；记录 method+path、请求头、body。 */
    static final class Mock implements AutoCloseable {
        final ServerSocket ss; final int port; final int[] codes;
        final List<String> hits=new ArrayList<String>(), headers=new ArrayList<String>(), bodies=new ArrayList<String>();
        volatile int n=0;
        Mock(int[] c)throws Exception{
            codes=c; ss=new ServerSocket(0,1,InetAddress.getByName("127.0.0.1")); port=ss.getLocalPort();
            Thread t=new Thread(new Runnable(){ public void run(){
                while(!ss.isClosed()){
                    try(Socket s=ss.accept()){
                        BufferedReader br=new BufferedReader(new InputStreamReader(s.getInputStream(),"UTF-8"));
                        String line=br.readLine(); if(line==null) continue;
                        String[] parts=line.split(" ");
                        String meth=parts[0], path=parts.length>1?parts[1]:"";
                        StringBuilder hd=new StringBuilder(); int len=0;
                        while((line=br.readLine())!=null && line.length()>0){
                            hd.append(line).append('\n');
                            if(line.toLowerCase(Locale.US).startsWith("content-length:")){
                                try{ len=Integer.parseInt(line.substring(15).trim()); }catch(Exception ignore){}
                            }
                        }
                        char[] cb=new char[len]; int got=0;
                        while(got<len){ int k=br.read(cb,got,len-got); if(k<0) break; got+=k; }
                        String body=new String(cb,0,got);
                        synchronized(hits){
                            hits.add(meth+" "+path); headers.add(hd.toString()); bodies.add(body);
                        }
                        int code; synchronized(Mock.this){ code = n<codes.length?codes[n]:200; n++; }
                        String resp;
                        if(code==200 && meth.equals("GET")) resp="{\"sha\":\"deadbeef\",\"type\":\"file\"}";
                        else if(code==201||code==200) resp="{\"html_url\":\"https://github.com/o/r/blob/main/a.txt\"}";
                        else resp="{\"message\":\"Bad credentials\"}";
                        byte[] rb=resp.getBytes(StandardCharsets.UTF_8);
                        OutputStream o=s.getOutputStream();
                        o.write(("HTTP/1.1 "+code+" X\r\nContent-Type: application/json\r\nContent-Length: "
                                +rb.length+"\r\nConnection: close\r\n\r\n").getBytes("UTF-8"));
                        o.write(rb); o.flush();
                    }catch(Exception e){}
                }
            }}); t.setDaemon(true); t.start();
        }
        String base(){ return "http://127.0.0.1:"+port; }
        public void close(){ try{ ss.close(); }catch(Exception e){} }
    }
}
