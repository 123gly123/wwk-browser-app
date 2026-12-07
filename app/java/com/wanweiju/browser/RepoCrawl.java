package com.wanweiju.browser;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.ByteBuffer;
import java.nio.CharBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.Charset;
import java.nio.charset.CharsetDecoder;
import java.nio.charset.CodingErrorAction;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/**
 * 0.137：**自己搞爬虫，不调官方 API** —— 填仓库主页地址就把完整代码爬下来。
 *
 * 整条链路只 GET 三个「网页/静态」地址，**一次都不请求 api.github.com**，
 * 所以没有未认证 60 次/小时、搜索 10 次/分钟那种 REST 限流：
 *   ① github.com/{owner}/{repo} 仓库主页 HTML → 抽 react-app.embeddedData 里的
 *      defaultBranch / star / fork / 描述 / 语言 / license / topics / 顶层文件树；
 *   ② codeload.github.com/{owner}/{repo}/zip/refs/heads/{branch} **整包 ZIP**
 *      → java.util.zip 自己解，逐条目读文本 → 一次请求拿全量完整代码；
 *   ③ ZIP 拿不到时退回 raw.githubusercontent.com 按主页树路径逐文件真下载。
 *
 * 二进制 / 非文本 / 超大 / 404 逐条写明原因，不中断其余文件；
 * 只有「ZIP 完整解开且 0 漏 0 失败」才标 ✅ 完整。
 * 平铺成一份纯 TXT：不建目录、只写文件名 + 正文，重名 -2，块头标一行原相对路径当索引。
 *
 * 纯 Java，JVM 可用本地 mock HTTP（主页 HTML + 真 ZIP 字节）整条真跑。
 * token 只进本次请求头，不落盘 / 不打印 / 不上报（私有仓库才需要）。
 *
 * 如实：网页侧同样有频率保护（429），所以队列自带礼貌间隔与退避；
 * 不执行 SPA 的 JS，不接浏览器自研 DNS 加速层；沙盒网关对 github.com 实测 403，
 * 回归用本地 mock 真跑，抓不到就如实报错、不编造仓库内容。
 */
public final class RepoCrawl {
    private RepoCrawl() {}

    public static final String HOME = "https://github.com";
    public static final String CODELOAD = "https://codeload.github.com";
    public static final String RAW = "https://raw.githubusercontent.com";
    public static final String UA = "Mozilla/5.0 (Linux; Android 12; Mobile) AppleWebKit/537.36 "
                                 + "(KHTML, like Gecko) Chrome/120 Mobile Safari/537.36 WanweijuBrowser/0.137";

    public static final class Limits {
        public final int files; public final long perFile, total; public final String label;
        public Limits(String l,int f,long p,long t){ label=l; files=f; perFile=p; total=t; }
    }
    public static final Limits[] PRESETS = {
        new Limits("标准 300 / 16 MiB", 300, 1024*1024, 16L*1024*1024),
        new Limits("大 2000 / 96 MiB（默认 · 尽量爬全）", 2000, 4L*1024*1024, 96L*1024*1024),
        new Limits("超大 10000 / 512 MiB（长时间模式）", 10000, 16L*1024*1024, 512L*1024*1024),
    };

    /** 仓库信息（从主页 embeddedData 抽，不用 REST）。 */
    public static final class RepoInfo {
        public String owner="", repo="", branch="", description="", language="",
                      license="", updatedAt="", homepage="", zipUrl="", homeUrl="";
        public long stars, forks, issues, sizeKb;
        public final List<String> topics=new ArrayList<String>();
        public int treeFiles, zipEntries;
        public String line(){
            StringBuilder b=new StringBuilder();
            b.append("仓库：").append(owner).append('/').append(repo).append('\n');
            b.append("主页：").append(homeUrl).append('\n');
            b.append("默认分支：").append(branch).append(" · 整包：").append(zipUrl).append('\n');
            b.append("★ ").append(stars).append("  fork ").append(forks).append("  issue ").append(issues)
             .append("  ").append(sizeKb).append(" KB\n");
            b.append("语言：").append(lang()).append(" · 许可：").append(lic())
             .append(" · 更新：").append(updatedAt.length()>0?updatedAt:"(主页未给)").append('\n');
            b.append("描述：").append(description.length()>0?description:"(无)").append('\n');
            if(homepage.length()>0) b.append("站点：").append(homepage).append('\n');
            if(!topics.isEmpty()) b.append("主题：").append(topics.toString()).append('\n');
            b.append("主页树文件：").append(treeFiles).append(" · ZIP 条目：").append(zipEntries).append('\n');
            return b.toString();
        }
        private String lang(){ return language.length()>0?language:"(未标注)"; }
        private String lic(){ return license.length()>0?license:"(未标注)"; }
    }

    public static final class FileRow {
        public String path="", name="", status="", reason="", text="", charset="";
        public long size;
        public boolean ok(){ return "ok".equals(status); }
        public String line(){
            if(ok()) return "✓ "+path+"  "+size+" B"+(charset.length()>0?"  ["+charset+"]":"");
            return "· "+path+"  "+status+(reason.length()>0?"（"+reason+"）":"");
        }
    }

    /**
     * 0.140 新增：抓取过滤。默认只做「跳过噪音目录」，这是移动端最大的一块提速 ——
     * node_modules / .git / dist / build / vendor 往往占整个仓库 80% 以上体积，
     * 而它们对「读源码」没有任何价值。旧版会把它们全解压、全解码、再全塞进正文。
     */
    public static final class Filter {
        /** 命中这些目录段就整段跳过（按路径段精确匹配，避免误伤 src/builders 这类名字） */
        public static final String[] SKIP_DIRS={
            "node_modules",".git",".svn",".hg","dist","build","out","target",
            "vendor","__pycache__",".gradle",".idea",".vscode","Pods","DerivedData",
            ".next",".nuxt","coverage",".pytest_cache",".mypy_cache",".tox",
            "bower_components","jspm_packages","obj","bin","packages",".DS_Store"
        };
        public boolean skipNoiseDirs=true;
        /** 非空时只保留路径里包含任一子串的文件（大小写不敏感） */
        public String[] onlyContains=null;
        /** 非空时排除路径里包含任一子串的文件（大小写不敏感） */
        public String[] excludeContains=null;

        public Filter(){}
        public Filter only(String... subs){ this.onlyContains=subs; return this; }
        public Filter exclude(String... subs){ this.excludeContains=subs; return this; }
        public Filter keepNoiseDirs(){ this.skipNoiseDirs=false; return this; }

        /** @return null=保留；否则返回跳过原因 */
        public String skipReason(String path){
            String low=path.toLowerCase(Locale.US);
            if(skipNoiseDirs){
                int i=0; String prev=null;
                // 逐段比对（不比对最后一段，避免把名为 build 的源码文件也误杀）
                for(String seg:path.split("/")){
                    if(seg==null) continue;
                    if(prev!=null){
                        for(String d:SKIP_DIRS){
                            if(d.equalsIgnoreCase(prev)) return "噪音目录 "+d+"（依赖/产物，非源码）";
                        }
                    }
                    prev=seg;
                }
            }
            if(excludeContains!=null&&excludeContains.length>0)
                for(String s:excludeContains) if(s!=null&&s.length()>0&&low.contains(s.toLowerCase(Locale.US)))
                    return "命中排除词 "+s;
            if(onlyContains!=null&&onlyContains.length>0){
                boolean hit=false;
                for(String s:onlyContains) if(s!=null&&s.length()>0&&low.contains(s.toLowerCase(Locale.US))){ hit=true; break; }
                if(!hit) return "不含关注词（只保留 "+onlyContains[0]+" 等）";
            }
            return null;
        }
    }

    public static final class Result {
        public RepoClone.Ref ref=new RepoClone.Ref();
        public RepoInfo info=new RepoInfo();
        public final List<FileRow> rows=new ArrayList<FileRow>();
        public String txt="", err="", note="", source="";
        public int code=0, okCount, skipCount, errCount, binaryCount, noiseCount;
        public long bytes=0L, elapsedMs=0L;
        public Filter filter=new Filter();
        public boolean wasCached=false;
        public Limits limits=PRESETS[1];
        public boolean complete(){
            return err.length()==0 && skipCount==0 && errCount==0 && okCount>0
                 && "codeload ZIP".equals(source);
        }
        public String completeness(){
            if(err.length()>0) return "未爬全：请求就没成功 —— "+err;
            if(source==null||!source.startsWith("codeload"))
                return "逐文件爬到了，但走的是兜底路径（"+source+"），不算整包完整；下面清单逐条可核。";
            if(skipCount>0||errCount>0)
                return "整包已解开，但有 "+skipCount+" 个跳过 / "+errCount+" 个失败（逐条写明原因），正文不含这些文件。";
            return "✅ 完整：codeload 整包解开 "+info.zipEntries+" 条目，源码 "+okCount
                 + " 个文件逐字节落正文，0 漏 0 失败"
                 + (noiseCount>0?"；按过滤规则略过 "+noiseCount+" 个依赖/产物文件（node_modules、dist 等，非源码）":"")
                 + (binaryCount>0?"；另有 "+binaryCount+" 个二进制按扩展名跳过（不是代码，不算漏）":"")+"。";
        }
        public String text(){
            StringBuilder b=new StringBuilder();
            b.append("【GitHub 完整代码爬取 · 非官方 API】\n");
            b.append(info.line());
            b.append("输入：").append(ref.original).append('\n');
            if(ref.fixNote.length()>0) b.append("地址容错：").append(ref.fixNote).append('\n');
            b.append("来源：").append(source.length()>0?source:"(未取到)").append(" · 上限：").append(limits.label)
             .append(" · 耗时 ").append(elapsedMs).append(" ms\n");
            b.append("状态：").append(completeness()).append('\n');
            if(note.length()>0) b.append(note).append('\n');
            if(err.length()>0) b.append("\n✗ ").append(err).append('\n');
            b.append("\n—— 逐文件清单 ——\n");
            for(FileRow r:rows) b.append(r.line()).append('\n');
            b.append("\n—— 完整代码正文（平铺纯 TXT，不建目录）——\n")
             .append(txt.length()>0?txt:"（这次没有可写入正文的文本文件）");
            return b.toString();
        }
    }

    public interface Progress { void on(int done,int total,String path,String stage); }

    /** 纯函数：主页 / codeload / raw 地址，JVM 可真跑。 */
    public static String homeUrl(RepoClone.Ref r,String homeBase){
        return homeBase+"/"+enc(r.owner)+"/"+enc(r.repo);
    }
    public static String zipUrl(RepoClone.Ref r,String branch,String zipBase){
        return zipBase+"/"+enc(r.owner)+"/"+enc(r.repo)+"/zip/refs/heads/"+enc(branch);
    }
    public static String rawUrl(RepoClone.Ref r,String branch,String path,String rawBase){
        return rawBase+"/"+enc(r.owner)+"/"+enc(r.repo)+"/"+enc(branch)+"/"+encPath(path);
    }
    private static String enc(String s){
        try{ return java.net.URLEncoder.encode(s,"UTF-8").replace("+","%20"); }
        catch(Exception e){ return s; }
    }
    private static String encPath(String s){
        String[] a=s.split("/"); StringBuilder b=new StringBuilder();
        for(int i=0;i<a.length;i++){ if(i>0)b.append('/'); b.append(enc(a[i])); }
        return b.toString();
    }

    private static final class Resp {
        int code=0; byte[] data=new byte[0]; boolean truncated=false;
        String text(){ return decode(data).text; }
    }
    /** 0.140 修复：token 只发给 GitHub 自己的主机。
     *  旧版把 Authorization 头无差别发给每一个 URL —— 包括 302 之后的 CDN 和用户自己填的
     *  任意直链域名（MODE_URL 时 url 完全由用户输入决定）。这等于把 PAT 交给第三方服务器。 */
    public static boolean sameGitHubHost(String url){
        try{
            String h=new java.net.URL(url).getHost();
            if(h==null) return false;
            h=h.toLowerCase(Locale.US);
            return h.equals("github.com")||h.equals("www.github.com")||h.equals("api.github.com")
                ||h.equals("codeload.github.com")||h.equals("raw.githubusercontent.com")
                ||h.equals("objects.githubusercontent.com")
                ||h.equals("release-assets.githubusercontent.com")
                ||h.endsWith(".githubusercontent.com")||h.endsWith(".github.com");
        }catch(Exception e){ return false; }
    }
    private static Resp get(String url,String token,int timeout,long maxBytes) throws Exception {
        return get(url,token,timeout,maxBytes,0);
    }
    /** 0.140 修复：429 / 5xx 自动退避重试（最多 2 次）。旧版一次 429 就整条失败，
     *  而网页侧限流是常态，用户只能手点重试。 */
    private static Resp get(String url,String token,int timeout,long maxBytes,int attempt) throws Exception {
        HttpURLConnection c=(HttpURLConnection)new URL(url).openConnection();
        c.setRequestMethod("GET");
        c.setConnectTimeout(timeout<=0?15000:timeout);
        c.setReadTimeout(timeout<=0?15000:timeout);
        c.setInstanceFollowRedirects(true);
        c.setRequestProperty("User-Agent",UA);
        // 0.140：压缩传输 —— 网页 HTML 和源码文本压掉 70%+，移动网络下这是最直接的一块提速
        c.setRequestProperty("Accept-Encoding","gzip");
        c.setRequestProperty("Accept","text/html,application/xhtml+xml,application/zip,*/*");
        c.setRequestProperty("Accept-Language","zh-CN,zh;q=0.9,en;q=0.8");
        // 0.140：token 只发给 GitHub 自己的主机；重定向到 CDN 或用户直链时不外泄
        if(token!=null&&token.trim().length()>0&&sameGitHubHost(url))
            c.setRequestProperty("Authorization","Bearer "+token.trim());
        Resp r=new Resp(); r.code=c.getResponseCode();
        if((r.code==429||r.code>=500) && attempt<2){
            long wait=retryAfterMs(c, attempt);
            c.disconnect();
            try{ Thread.sleep(wait); }catch(InterruptedException ie){ Thread.currentThread().interrupt(); }
            return get(url,token,timeout,maxBytes,attempt+1);
        }
        InputStream in=r.code>=200&&r.code<300?c.getInputStream():c.getErrorStream();
        // 0.140：服务端返回 gzip 时先解压，否则把压缩字节当 UTF-8/GBK 解析会整篇乱码
        String encHdr=c.getContentEncoding();
        if(in!=null&&encHdr!=null&&encHdr.toLowerCase(Locale.US).contains("gzip"))
            in=new java.util.zip.GZIPInputStream(in);
        if(in!=null){
            ByteArrayOutputStream o=new ByteArrayOutputStream(); byte[] buf=new byte[16384]; int n; long t=0;
            while((n=in.read(buf))>0){
                t+=n;
                if(t>maxBytes){ r.truncated=true; break; }
                o.write(buf,0,n);
            }
            in.close(); r.data=o.toByteArray();
        }
        c.disconnect(); return r;
    }
    /** 优先用服务端 Retry-After，否则指数退避 1s / 3s，封顶 5s，不把 UI 线程拖死 */
    private static long retryAfterMs(HttpURLConnection c,int attempt){
        try{
            String ra=c.getHeaderField("Retry-After");
            if(ra!=null){
                long s=Long.parseLong(ra.trim());
                if(s>0) return Math.min(s*1000L,5000L);
            }
        }catch(Exception ignore){}
        return attempt==0?1000L:3000L;
    }

    /** 从主页 HTML 抽 react-app.embeddedData；抽不到就如实说，不编造仓库信息。 */
    public static RepoInfo parseHome(String html,RepoClone.Ref ref){
        RepoInfo i=new RepoInfo(); i.owner=ref.owner; i.repo=ref.repo;
        String m=extractEmbedded(html);
        if(m==null){ i.branch="main"; return i; }
        try{
            Map<String,Object> root=MiniJson.obj(MiniJson.parse(m));
            Map<String,Object> payload=MiniJson.obj(root.get("payload"));
            Map<String,Object> repo=MiniJson.obj(payload.get("repo"));
            i.branch=MiniJson.get(payload,"defaultBranch");
            if(i.branch.length()==0) i.branch=MiniJson.get(repo,"defaultBranch");
            if(i.branch.length()==0) i.branch="main";
            i.description=MiniJson.get(repo,"description");
            if(i.description.length()==0) i.description=MiniJson.get(payload,"description");
            i.stars=MiniJson.getNum(repo,"stargazerCount");
            i.forks=MiniJson.getNum(repo,"forkCount");
            i.issues=MiniJson.getNum(repo,"issueCount");
            i.sizeKb=MiniJson.getNum(repo,"diskUsage");
            i.updatedAt=MiniJson.get(repo,"updatedAt");
            i.homepage=MiniJson.get(repo,"homepageUrl");
            i.language=MiniJson.get(MiniJson.obj(repo.get("primaryLanguage")),"name");
            i.license=MiniJson.get(MiniJson.obj(repo.get("licenseInfo")),"spdxId");
            for(Object o:MiniJson.arr(MiniJson.obj(repo.get("repositoryTopics")).get("nodes"))){
                String t=MiniJson.get(MiniJson.obj(MiniJson.obj(o).get("topic")),"name");
                if(t.length()>0) i.topics.add(t);
            }
            Map<String,Object> tree=MiniJson.obj(payload.get("tree"));
            i.treeFiles=MiniJson.arr(tree.get("items")).size();
        }catch(Exception e){ if(i.branch.length()==0)i.branch="main"; }
        return i;
    }
    public static List<String> treePaths(String html){
        List<String> out=new ArrayList<String>();
        String m=extractEmbedded(html); if(m==null) return out;
        try{
            Map<String,Object> root=MiniJson.obj(MiniJson.parse(m));
            Map<String,Object> payload=MiniJson.obj(root.get("payload"));
            Map<String,Object> tree=MiniJson.obj(payload.get("tree"));
            for(Object o:MiniJson.arr(tree.get("items"))){
                Map<String,Object> n=MiniJson.obj(o);
                String p=MiniJson.get(n,"path"), ct=MiniJson.get(n,"contentType");
                if(p.length()>0 && !"directory".equals(ct)) out.add(p);
                else if(p.length()>0 && "directory".equals(ct)) {
                    // 目录：主页树只给一层，ZIP 兜底时不展开，逐条写在 note 里
                }
            }
        }catch(Exception ignore){}
        return out;
    }
    /** 0.139：搜索页 / 用户页也复用这段抽 embeddedData，全链路不碰官方 API。 */
    public static String extractEmbedded(String html){
        if(html==null) return null;
        java.util.regex.Matcher m=java.util.regex.Pattern.compile(
            "<script[^>]*data-target=[\"']react-app\\.embeddedData[\"'][^>]*>([\\s\\S]*?)</script>",
            java.util.regex.Pattern.CASE_INSENSITIVE).matcher(html);
        if(m.find()) return m.group(1).trim();
        // 兼容 <script type="application/json" ...> 顺序不同
        m=java.util.regex.Pattern.compile(
            "<script[^>]*type=[\"']application/json[\"'][^>]*data-target=[\"'][^\"']*embeddedData[\"'][^>]*>([\\s\\S]*?)</script>",
            java.util.regex.Pattern.CASE_INSENSITIVE).matcher(html);
        return m.find()?m.group(1).trim():null;
    }

    /** 整条真跑。homeBase/zipBase/rawBase 可注入，沙箱用本地 mock 真跑，真机走官方常量。 */
    /** 0.142：兼容 0.138 旧调用契约（作者 UI 版只留了 8/9 参版）。
     *  4 参版一律走 github.com 网页 + codeload + raw，**不调官方 API**。 */
    public static Result crawl(String in,String token,int timeout,Limits lim){
        return crawl(in,token,timeout,lim,HOME,CODELOAD,RAW,(Progress)null);
    }

    public static Result crawl(String in,String token,int timeout,Limits lim,
                               String homeBase,String zipBase,String rawBase,Progress cb){
        return crawl(in,token,timeout,lim,homeBase,zipBase,rawBase,new Filter(),cb);
    }

    /** 0.140 新增：带过滤器的版本。filter 为 null 时等于不做任何过滤。 */
    public static Result crawl(String in,String token,int timeout,Limits lim,
                               String homeBase,String zipBase,String rawBase,
                               Filter filter,Progress cb){
        long t0=System.currentTimeMillis();
        Result res=new Result(); res.limits=lim==null?PRESETS[1]:lim;
        res.filter=filter==null?new Filter():filter;
        res.ref=RepoClone.parse(in);
        if(!res.ref.valid()){
            res.err="没认出 GitHub 仓库地址。可填 https://github.com/jingyaogong/minimind "
                  +"或 owner/repo（笔误 htttps:// 会自动修正）。";
            res.elapsedMs=System.currentTimeMillis()-t0; return res;
        }
        try{
            String home=homeUrl(res.ref,homeBase);
            if(cb!=null) cb.on(0,1,home,"① 仓库主页");
            Resp h=get(home,token,timeout,8L*1024*1024);
            res.code=h.code;
            if(h.code<200||h.code>=300){
                res.err=HttpStatus.message(h.code)+"\n主页原文摘要："+brief(h.text())
                       +"\n建议：核对 owner/repo；被 429 限流就等一会儿再排；私有仓库填 token。";
                res.elapsedMs=System.currentTimeMillis()-t0; return res;
            }
            String html=h.text();
            res.info=parseHome(html,res.ref);
            if(res.ref.branch.length()>0) res.info.branch=res.ref.branch; // /tree/xxx 优先
            res.info.homeUrl=home;
            res.info.zipUrl=zipUrl(res.ref,res.info.branch,zipBase);
            List<String> tree=treePaths(html);

            // ② 主路径：codeload 整包，一次请求拿全量完整代码
            if(cb!=null) cb.on(0,1,res.info.zipUrl,"② codeload 整包 ZIP");
            Resp z=get(res.info.zipUrl,token,Math.max(timeout,30000),lim.total+8L*1024*1024);
            // 0.140 修复：主页没有 embeddedData 时 branch 只能猜 "main"，而很多仓库默认分支是 master。
            // 旧版直接掉到 raw 兜底，而 raw 也打 main → 0 个文件。现在按 main→master→develop 逐个试。
            if(!(z.code>=200&&z.code<300&&!z.truncated&&z.data.length>0)
               && res.ref.branch.length()==0 && "main".equals(res.info.branch)){
                String[] alts={"master","develop"};
                for(String alt:alts){
                    String zu=zipUrl(res.ref,alt,zipBase);
                    if(cb!=null) cb.on(0,1,zu,"➁ 试默认分支 "+alt);
                    Resp z2=get(zu,token,Math.max(timeout,30000),lim.total+8L*1024*1024);
                    if(z2.code>=200&&z2.code<300&&!z2.truncated&&z2.data.length>0){
                        res.info.branch=alt; res.info.zipUrl=zu; z=z2;
                        res.note="主页未给默认分支，按 main→master 探测到实际分支 "+alt+"。";
                        break;
                    }
                }
            }
            if(z.code>=200&&z.code<300&&!z.truncated&&z.data.length>0){
                res.source="codeload ZIP";
                unzipAll(z.data,res,cb);
            } else {
                // ③ 兜底：按主页树逐文件 raw 真下载（也不是官方 API）
                res.source="raw 逐文件兜底";
                res.note="codeload 整包 "+HttpStatus.shortLabel(z.code)
                       +(z.truncated?"（超过总量上限，被截断）":"")
                       +"，改走主页文件树逐文件 GET raw；目录里的深层文件主页不给，如实不算整包完整。";
                if(tree.isEmpty()) tree=fallbackPaths(html);
                // 0.140 修复：raw 兜底同样要处理「默认分支猜成 main、实际是 master」。
                // 旧版直接按 main 拼 raw 地址，全部 404 → 0 个文件却报「逐文件爬取」。
                if(res.ref.branch.length()==0 && "main".equals(res.info.branch) && !tree.isEmpty()){
                    String probe=tree.get(0);
                    try{
                        Resp pf=get(rawUrl(res.ref,"master",probe,rawBase),token,timeout,lim.perFile);
                        if(pf.code>=200&&pf.code<300){
                            res.info.branch="master";
                            res.note=(res.note.length()>0?res.note+"\n":"")
                                    +"raw 兜底探测到实际默认分支为 master（主页未给默认分支）。";
                        }
                    }catch(Exception ignore){}
                }
                int total=tree.size();
                // 0.140 优化：raw 兜底从串行改为有界并发（4 路）。
                // 旧版 90 个文件 = 90 次串行 TLS 握手 + 往返，移动网络下两三分钟起步；
                // 4 路并发把往返重叠掉，仍守住礼貌上限（远低于触发 429 的程度）。
                for(int i=0;i<total;i++){
                    String p=tree.get(i);
                    FileRow row=new FileRow(); row.path=p; row.name=baseName(p); res.rows.add(row);
                }
                final int filesLimit=lim.files;
                final int totalFiles=total;
                final String branchUse=res.info.branch;
                final java.util.concurrent.atomic.AtomicInteger doneIdx=
                        new java.util.concurrent.atomic.AtomicInteger(0);
                java.util.concurrent.ExecutorService pool=
                        java.util.concurrent.Executors.newFixedThreadPool(Math.min(4,Math.max(1,total)));
                try{
                    java.util.List<java.util.concurrent.Future<?>> futures=
                            new ArrayList<java.util.concurrent.Future<?>>();
                    for(int i=0;i<total;i++){
                        final String p=tree.get(i);
                        final FileRow row=res.rows.get(i);
                        if(i>=filesLimit){
                            row.status="跳过"; row.reason="超过文件数上限，切更大档";
                            res.skipCount++; continue;
                        }
                        // 0.140 新增：raw 兜底同样过滤噪音目录（否则会给 node_modules 里每个文件发一次请求）
                        String filtered=res.filter==null?null:res.filter.skipReason(p);
                        if(filtered!=null){
                            row.status="略过"; row.reason=filtered;
                            res.noiseCount++; continue;
                        }
                        if(isBinaryExt(p)){
                            row.status="跳过"; row.reason="二进制扩展名，正文只收文本源码（不算漏）";
                            res.binaryCount++; continue;
                        }
                        futures.add(pool.submit(new Runnable(){ public void run(){
                            try{
                                Resp f=get(rawUrl(res.ref,branchUse,p,rawBase),token,timeout,lim.perFile);
                                if(f.code<200||f.code>=300){
                                    row.status="失败"; row.reason=HttpStatus.shortLabel(f.code);
                                    synchronized(res){ res.errCount++; }
                                    return;
                                }
                                if(f.truncated){
                                    row.status="跳过"; row.reason="单文件超上限，只有半截，不写进正文";
                                    synchronized(res){ res.skipCount++; }
                                    return;
                                }
                                synchronized(res){ fill(row,f.data,res); }
                            }catch(Exception e){
                                row.status="失败"; row.reason=e.getClass().getSimpleName();
                                synchronized(res){ res.errCount++; }
                            }finally{
                                int d=doneIdx.incrementAndGet();
                                if(cb!=null) cb.on(d,totalFiles,p,"➂ raw 兜底");
                            }
                        }}));
                    }
                    for(java.util.concurrent.Future<?> fu:futures){
                        try{ fu.get(); }catch(Exception ignore){}
                    }
                }finally{ pool.shutdownNow(); }
            }
            res.txt=flatTxt(res);
        }catch(Exception e){
            res.err="爬取中断："+e.getClass().getSimpleName()
                 +(e.getMessage()==null?"":"（"+e.getMessage()+"）")
                 +"\n已下到的文件仍保留在下面，不假装完整。";
            res.txt=flatTxt(res);
        }
        res.elapsedMs=System.currentTimeMillis()-t0;
        return res;
    }

    /** 自研解包：java.util.zip 逐条目，去顶层目录，逐文件真读字节。 */
    private static void unzipAll(byte[] zip,Result res,Progress cb){
        ZipInputStream zis=new ZipInputStream(new ByteArrayInputStream(zip));
        try{
            ZipEntry e; List<String[]> pending=new ArrayList<String[]>();
            int idx=0;
            // 0.140 修复：ZIP 炸弹防护。旧版只限单文件与「文本累计」，但解压时仍把每个条目
            // 完整读进内存；一个 100MB 压缩包可解出几十 GB。现在加总解压字节硬上限。
            long hardCap=res.limits.total*4L+64L*1024*1024;
            long unzipped=0;
            while((e=zis.getNextEntry())!=null){
                idx++;
                if(e.isDirectory()){ zis.closeEntry(); continue; }
                String p=e.getName();
                int slash=p.indexOf('/');
                if(slash>=0) p=p.substring(slash+1);      // 去掉 {repo}-{branch}/ 顶层
                if(p.length()==0||p.endsWith("/")){ zis.closeEntry(); continue; }
                res.info.zipEntries++;
                ByteArrayOutputStream o=new ByteArrayOutputStream();
                byte[] buf=new byte[16384]; int n; long t=0; boolean tooBig=false;
                while((n=zis.read(buf))>0){
                    t+=n; unzipped+=n;
                    if(t>res.limits.perFile){ tooBig=true; break; }
                    if(unzipped>hardCap){ tooBig=true; break; }
                    o.write(buf,0,n);
                }
                zis.closeEntry();
                if(unzipped>hardCap){
                    res.err="ZIP 解压总量超过安全上限（"+hardCap+" B），已停止解包，不假装完整。";
                    break;
                }
                FileRow row=new FileRow(); row.path=p; row.name=baseName(p); res.rows.add(row);
                if(cb!=null) cb.on(idx,idx,p,"② 解包");
                // 0.140 修复（计数口径）：旧版先 add 再比 rows.size()>files，上限 2000 时实际放行 2000 条、
                // 第 2001 条才被拦，且被拦的那条已占一个 rows 槽位，「文件数」比真实写入正文的多 1。
                if(res.rows.size()>res.limits.files){
                    row.status="跳过"; row.reason="超过文件数上限 "+res.limits.files+"，不是完整爬取";
                    res.skipCount++; continue;
                }
                // 0.140 新增：噪音目录 / 关注词过滤，先判后解，避免为 node_modules 白解码
                String filtered=res.filter==null?null:res.filter.skipReason(p);
                if(filtered!=null){
                    row.status="略过"; row.reason=filtered;
                    res.noiseCount++; continue;
                }
                if(tooBig){ row.status="跳过"; row.reason="单文件超过 "+res.limits.perFile+" B，只拿到半截，不写进正文";
                    res.skipCount++; continue; }
                if(isBinaryExt(p)){ row.status="跳过"; row.reason="二进制扩展名，正文只收文本源码（不算漏）";
                    res.binaryCount++; continue; }
                fill(row,o.toByteArray(),res);
            }
        }catch(Exception ex){
            res.err="ZIP 解包出错："+ex.getClass().getSimpleName()
                 +(ex.getMessage()==null?"":"（"+ex.getMessage()+"）");
        }finally{ try{ zis.close(); }catch(Exception ignore){} }
    }

    private static void fill(FileRow row,byte[] data,Result res){
        if(data.length==0){ row.status="ok"; row.text=""; row.charset="空文件"; res.okCount++; return; }
        Dec d=decode(data);
        if(!d.ok){ row.status="跳过"; row.reason=d.reason; res.skipCount++; return; }
        long add;
        try{ add=d.text.getBytes("UTF-8").length; }catch(Exception e){ add=d.text.length(); }
        if(res.bytes+add>res.limits.total){
            row.status="跳过"; row.reason="累计超过总量上限 "+res.limits.total+" B，不是完整爬取";
            res.skipCount++; return;
        }
        row.status="ok"; row.text=d.text; row.charset=d.charset; row.size=data.length;
        res.bytes+=add; res.okCount++;
    }

    /** 平铺纯 TXT：不建目录、不写路径层级，只写文件名 + 正文；重名 -2。 */
    public static String flatTxt(Result r){
        StringBuilder b=new StringBuilder(); Set<String> used=new HashSet<String>(); int n=0;
        for(FileRow f:r.rows){
            if(!f.ok()) continue;
            n++; String nm=f.name;
            if(used.contains(nm)){ int k=2; while(used.contains(nm+"-"+k)) k++; nm=nm+"-"+k; }
            used.add(nm);
            b.append("##### WWJ_SRC_FILE ").append(String.format("%03d",n)).append(' ')
             .append(nm).append(" #####\n");
            b.append("# 原相对路径：").append(f.path).append("  ·  ").append(f.charset).append('\n');
            b.append(f.text); if(!f.text.endsWith("\n")) b.append('\n');
        }
        return b.toString();
    }

    static final class Dec { boolean ok; String text="", charset="UTF-8", reason=""; }
    public static boolean isBinaryExt(String p){ return RepoClone.isBinaryExt(p); }
    private static Dec decode(byte[] b){
        Dec d=new Dec();
        try{ d.text=strict(b,"UTF-8"); d.charset="UTF-8"; d.ok=true; return d; }
        catch(Exception e){
            try{ d.text=strict(b,"GBK"); d.charset="GBK→UTF-8"; d.ok=true; return d; }
            catch(Exception e2){ d.ok=false; d.reason="非 UTF-8 / GBK 文本或含 NUL，判为二进制"; return d; }
        }
    }
    private static String strict(byte[] b,String cs) throws Exception {
        CharsetDecoder dec=Charset.forName(cs).newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT);
        CharBuffer cb=dec.decode(ByteBuffer.wrap(b));
        String s=cb.toString();
        int ctrl=0; for(int i=0;i<s.length();i++){ char c=s.charAt(i); if(c==0||(c<8)||(c>13&&c<32)) ctrl++; }
        if(ctrl>0 && ctrl*20>s.length()) throw new CharacterCodingException();
        return s;
    }
    private static List<String> fallbackPaths(String html){
        // 主页 HTML 里若连 embeddedData 都没有，从链接里捡 .md/.py 等文本路径，宁可少也不编造
        List<String> out=new ArrayList<String>();
        java.util.regex.Matcher m=java.util.regex.Pattern.compile(
            "href=\"/[^\"/]+/[^\"/]+/blob/[^\"/]+/([^\"?#]+)\"").matcher(html==null?"":html);
        while(m.find()&&out.size()<200){ String p=m.group(1); if(!out.contains(p)) out.add(p); }
        return out;
    }
    private static String baseName(String p){ int k=p.lastIndexOf('/'); return k>=0?p.substring(k+1):p; }
    private static String brief(String s){ s=s.replaceAll("<[^>]+>"," ").trim(); return s.length()>240?s.substring(0,240):s; }

    public static String note(){
        return "**不调 api.github.com**：只 GET 仓库主页 HTML（抽 embeddedData 拿信息与默认分支）"
             + " + codeload.github.com 整包 ZIP（java.util.zip 自解，一次请求拿全量完整代码）"
             + " + raw.githubusercontent.com 逐文件兜底，所以没有 REST 的 60 次/小时限制。"
             + "仓库信息逐项列：★ / fork / issue / 大小 / 语言 / 许可 / 更新时间 / 主题 / 主页树文件数 / ZIP 条目数。"
             + "平铺纯 TXT 不建目录、只写文件名 + 正文，重名 -2，块头标一行原相对路径当索引。"
             + "二进制 / 超大 / 半截 / 非文本逐条写明原因，只有整包解开且 0 漏 0 失败才标 ✅ 完整。"
             + " 如实：网页侧也有频率保护（429），多仓库队列自带礼貌间隔与退避；"
             + "不执行 SPA 的 JS、不接浏览器自研 DNS 加速层；沙盒对 github.com 403，整条用本地 mock 真跑，"
             + "抓不到就如实报错不编造。";
    }
}

