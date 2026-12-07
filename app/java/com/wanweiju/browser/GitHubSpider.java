
package com.wanweiju.browser;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * 0.139：GitHub 爬虫**全链路不请求 api.github.com**（纯 Java，可 JVM 真跑）。
 *
 * 输入自动识别（按作者给的 `123gly123:wwk-browser-app` 标准）：
 *   · `用户:仓库` / `用户/仓库` / 仓库主页 URL（含 htttps 笔误）
 *        → **仓库完整代码爬取**：主页 HTML + codeload 整包 ZIP + raw 兜底
 *   · 单个用户名 → `github.com/用户?tab=repositories` 网页 HTML（非 REST）
 *   · 搜索词     → `github.com/search?q=...&type=repositories` 网页 HTML（非 REST）
 *   · 别的 https 直链 → 原样 GET 正文
 *
 * 0.138 的问题：自动识别把 `用户:仓库` 当搜索词，落到 `api.github.com/search/repositories`
 * 拿到 401 Bad credentials，所以作者看到「怎么还有 API 限制」。0.139 把搜索 / 用户也从 REST
 * 搬到网页 embeddedData，并把「用户:仓库」按作者的标准直接判成仓库完整代码爬取。
 * 复用作者修过 bug 的 HttpStatus 给 403/429 人话建议；token 只进本次请求头，不落盘不上报。
 *
 * 如实：网页侧同样有频率保护（429），但没有 REST 的 60 次/小时 / 搜索 10 次/分钟额度；
 * 私有仓库要 token；不执行 SPA 的 JS；沙盒网关对 github.com / api.github.com 实测 403，
 * 回归用本地 mock HTTP 服务真跑 200 / 403 / 429，不假装联网成功；没接浏览器自研 DNS 加速层。
 */
public final class GitHubSpider {
    private GitHubSpider() {}

    /** 保留常量只为兼容旧调用；0.139 起它只用来推导网页基址，不再被真发请求。 */
    public static final String API = "https://api.github.com";
    public static final String HOME = "https://github.com";
    public static final String CODELOAD = "https://codeload.github.com";
    public static final String RAW = "https://raw.githubusercontent.com";
    public static final String UA = "Mozilla/5.0 (Linux; Android 12; Mobile) AppleWebKit/537.36 "
                                 + "(KHTML, like Gecko) Chrome/120 Mobile Safari/537.36 WanweijuBrowser/0.139";
    public static final long MAX_BYTES = 4L * 1024 * 1024;

    public static final int MODE_REPO = 0, MODE_USER = 1, MODE_SEARCH = 2, MODE_URL = 3,
                           MODE_REPO_PAGE = 4;   // 0.137：仓库主页 → 完整代码逐文件爬
    public static String modeLabel(int m){
        switch(m){ case MODE_REPO:return "仓库详情"; case MODE_USER:return "用户仓库列表";
                   case MODE_SEARCH:return "搜索"; case MODE_REPO_PAGE:return "完整代码爬取";
                   default:return "直链"; }
    }

    public static final class Row {
        public String name="", desc="", url="", lang="", updated="", extra="";
        public long stars;
        public String line(){
            return "• "+name+"  ★"+stars+(lang.length()>0?"  ["+lang+"]":"")
                 +(updated.length()>0?"  "+updated:"")+"\n"
                 +(desc.length()>0?"  "+desc+"\n":"")
                 +(extra.length()>0?"  "+extra+"\n":"")
                 +"  "+url+"\n";
        }
    }
    public static final class Result {
        public int mode=MODE_SEARCH, code=0;
        public long rateRemaining=-1, rateReset=-1;
        public String url="", body="", err="", note="";
        /** 0.137：MODE_REPO_PAGE 时装的完整代码爬取结果（非官方 API 主路径） */
        public RepoCrawl.Result crawl;
        /** 旧的 REST 树兜底结果，默认不再产出；保留字段只为兼容 0.136 展示逻辑 */
        public RepoClone.Result clone;
        public final List<Row> rows=new ArrayList<Row>();
        public boolean ok(){ return err.length()==0 && code>=200 && code<300; }
        public String head(){
            StringBuilder b=new StringBuilder();
            b.append("【GitHub 爬虫】模式：").append(modeLabel(mode)).append(" · ");
            if(crawl!=null||clone!=null) return b.toString();
            if(code>0) b.append(HttpStatus.shortLabel(code));
            else b.append("未发出请求");
            if(rateRemaining>=0) b.append(" · 本小时剩余 ").append(rateRemaining).append(" 次");
            b.append('\n').append("请求：").append(url).append('\n');
            if(note.length()>0) b.append(note).append('\n');
            if(err.length()>0) b.append("\n✗ ").append(err).append('\n');
            return b.toString();
        }
        public String text(){
            if(crawl!=null) return crawl.text();      // 0.137：非 API 完整代码 + 仓库信息
            if(clone!=null) return clone.text();      // 旧 REST 兜底
            StringBuilder b=new StringBuilder(head());
            if(rows.isEmpty()){ if(ok()) b.append("（这次没解析出条目，原始响应在下面，可复制 / 交给 Py）\n"); }
            else { b.append("抓到 ").append(rows.size()).append(" 条：\n\n");
                   for(Row r:rows) b.append(r.line()).append('\n'); }
            b.append("\n—— 原始响应（前 12000 字）——\n")
             .append(body.length()>12000?body.substring(0,12000)+"\n…（已截断）":body);
            return b.toString();
        }
    }

    /** 纯函数：输入分类 + URL 构造，JVM 可真跑，不发请求。 */
    public static int classify(String in){
        String s=in==null?"":in.trim();
        // 0.139：按作者给的 `123gly123:wwk-browser-app` 标准 —— 冒号分隔就是仓库，
        // 和 `owner/repo`、仓库主页 URL 一样一律走「完整代码爬取」，绝不再当搜索词。
        RepoClone.Ref rf=RepoClone.parse(s);
        if(rf.valid()) return MODE_REPO_PAGE;
        if(s.startsWith("http://")||s.startsWith("https://")) return MODE_URL;
        if(s.matches("[A-Za-z0-9-]+") && !s.contains(" ")) return MODE_USER;
        return MODE_SEARCH;
    }
    /** 0.139：网页地址，不是 REST。真机 base=HOME，mock 可注入本地服务。 */
    public static String apiUrl(String in,int mode) throws Exception {
        return apiUrl(in,mode,HOME);
    }
    public static String apiUrl(String in,int mode,String webBase) throws Exception {
        String s=in==null?"":in.trim();
        switch(mode){
            case MODE_REPO:
            case MODE_REPO_PAGE: {
                RepoClone.Ref r=RepoClone.parse(s);
                if(r.valid()) return webBase+"/"+seg(r.owner)+"/"+seg(r.repo);
                int k=s.indexOf('/');
                if(k>0) return webBase+"/"+seg(s.substring(0,k))+"/"+seg(s.substring(k+1));
                return webBase+"/"+seg(s);
            }
            case MODE_USER:  return webBase+"/"+seg(s)+"?tab=repositories";
            case MODE_SEARCH:return webBase+"/search?q="+URLEncoder.encode(s,"UTF-8")+"&type=repositories";
            default:         return s;
        }
    }
    /** 从 apiBase 推导网页基址：真机 api.github.com→github.com；mock 原样用。 */
    public static String webBase(String apiBase){
        if(apiBase==null) return HOME;
        if(apiBase.contains("api.github.com")) return apiBase.replace("api.github.com","github.com");
        if(apiBase.contains("github.com")) return apiBase;
        return apiBase;   // 本地 mock
    }
    private static String seg(String s) throws Exception {
        return URLEncoder.encode(s,"UTF-8").replace("+","%20");
    }

    /** 0.139：搜索页 / 用户页的 HTML embeddedData → 逐条仓库，宽容解析不编造。 */
    public static void rowsFromHtml(Result r){
        r.rows.clear();
        String emb=RepoCrawl.extractEmbedded(r.body);
        if(emb==null){
            r.note="这个网页里没有 react-app.embeddedData（GitHub 页面结构可能变了 / 被要求登录），"
                 +"原文保留在下面；抓不到就如实说，不编造条目。";
            return;
        }
        try{
            List<Map<String,Object>> found=new ArrayList<Map<String,Object>>();
            java.util.Set<String> seen=new java.util.HashSet<String>();
            collectRepos(MiniJson.parse(emb),found,seen,0);
            for(Map<String,Object> m:found){
                Row row=new Row();
                row.name=MiniJson.get(m,"full_name");
                if(row.name.length()==0) row.name=MiniJson.get(m,"name");
                row.desc=MiniJson.get(m,"description");
                row.url=MiniJson.get(m,"html_url");
                if(row.url.length()==0 && row.name.length()>0)
                    row.url=HOME+"/"+row.name;
                row.lang=MiniJson.get(m,"language");
                if(row.lang.length()==0) row.lang=MiniJson.get(MiniJson.obj(m.get("primaryLanguage")),"name");
                row.updated=MiniJson.get(m,"updated_at");
                if(row.updated.length()==0) row.updated=MiniJson.get(m,"updatedAt");
                row.stars=MiniJson.getNum(m,"stargazers_count");
                if(row.stars==0) row.stars=MiniJson.getNum(m,"stargazerCount");
                if(row.name.length()>0) r.rows.add(row);
            }
            r.note="从网页 embeddedData 解析出 "+r.rows.size()+" 个仓库（非官方 API，无 REST 限流额度）";
        }catch(Exception e){
            r.note="网页 embeddedData 解析失败（原文保留在下面）："+e.getMessage();
        }
    }
    private static void collectRepos(Object v,List<Map<String,Object>> out,
                                     java.util.Set<String> seen,int depth){
        if(v==null||depth>8) return;
        if(v instanceof List){
            for(Object o:(List<?>)v) collectRepos(o,out,seen,depth+1);
            return;
        }
        if(!(v instanceof Map)) return;
        Map<String,Object> m=MiniJson.obj(v);
        String fn=MiniJson.get(m,"full_name");
        boolean looksRepo = fn.length()>0
             || (MiniJson.get(m,"name").length()>0
                 && (m.containsKey("stargazers_count")||m.containsKey("stargazerCount")
                     ||m.containsKey("description")));
        if(looksRepo){
            String key=fn.length()>0?fn:MiniJson.get(m,"name");
            if(seen.add(key)) out.add(m);
            return;   // 已当仓库收下，不再往里钻，避免重复
        }
        for(Object o:m.values()) collectRepos(o,out,seen,depth+1);
    }

    /** 纯函数：把 REST JSON 解析成逐条结果，不联网。 */
    public static void rowsFromJson(Result r){
        r.rows.clear();
        if(r.body==null||r.body.length()==0) return;
        Object v;
        try{ v=MiniJson.parse(r.body); }
        catch(Exception e){ r.note="JSON 解析失败（已保留原文）："+e.getMessage(); return; }
        Map<String,Object> top=MiniJson.obj(v);
        List<Object> items=new ArrayList<Object>();
        if(top.containsKey("items")) items=MiniJson.arr(top.get("items"));   // /search
        else if(v instanceof List) items=MiniJson.arr(v);                    // /users/.../repos、/contents
        else if(top.containsKey("full_name")||top.containsKey("name")) items.add(v);
        if(top.containsKey("total_count"))
            r.note="搜索命中 "+MiniJson.getNum(top,"total_count")+" 个，本页取 "+items.size()+" 条";
        for(Object o:items){
            Map<String,Object> m=MiniJson.obj(o);
            Row row=new Row();
            row.name=MiniJson.get(m,"full_name");
            if(row.name.length()==0) row.name=MiniJson.get(m,"name");
            if(row.name.length()==0) row.name=MiniJson.get(m,"path");
            row.desc=MiniJson.get(m,"description");
            row.url=MiniJson.get(m,"html_url");
            if(row.url.length()==0) row.url=MiniJson.get(m,"url");
            row.lang=MiniJson.get(m,"language");
            row.updated=MiniJson.get(m,"updated_at");
            row.stars=MiniJson.getNum(m,"stargazers_count");
            String type=MiniJson.get(m,"type");
            if("file".equals(type)) row.extra="文件 · "+MiniJson.getNum(m,"size")+" B · sha "+MiniJson.get(m,"sha");
            else if("dir".equals(type)) row.extra="目录";
            Object lic=m.get("license");
            if(lic!=null){ String l=MiniJson.get(lic,"spdx_id"); if(l.length()>0&&!"NOASSERTION".equals(l)) row.extra+=" · "+l; }
            if(row.name.length()>0||row.desc.length()>0) r.rows.add(row);
        }
    }

    /** 真发一次 GET。token 可空；失败不抛，全部写进 Result.err（人话 + 建议）。 */
    public static Result fetch(String in,String token,int mode,int timeoutMs){
        return fetchWithEndpoints(in,token,mode,timeoutMs,API,RAW,RepoClone.PRESETS[1],null);
    }
    /** 0.140：保留旧签名（无过滤），内部转调带过滤的版本。 */
    public static Result fetchWithEndpoints(String in,String token,int mode,int timeoutMs,
                                            String apiBase,String rawBase,
                                            RepoClone.Limits lim,final RepoClone.Progress cb){
        return fetchWithEndpoints(in,token,mode,timeoutMs,apiBase,rawBase,lim,new RepoCrawl.Filter(),cb);
    }
    /** 0.137：可注入 api/raw 基址与上限，供本地 mock HTTP 整条真跑；真机走官方常量。
     *  0.140：新增 filter 参数，把「跳过依赖/产物目录」一路传到 RepoCrawl。 */
    public static Result fetchWithEndpoints(String in,String token,int mode,int timeoutMs,
                                            String apiBase,String rawBase,
                                            RepoClone.Limits lim,RepoCrawl.Filter filter,
                                            final RepoClone.Progress cb){
        if(mode==MODE_REPO_PAGE){
            Result r=new Result(); r.mode=mode;
            r.url=in;
            // 0.137：整条链路只请求主页 HTML + codeload ZIP + raw 兜底，**不碰 api.github.com**
            final RepoClone.Progress pc = cb==null?null:new RepoClone.Progress(){
                public void on(int d,int t,String p){ }
            };
            RepoCrawl.Progress pr = new RepoCrawl.Progress(){
                public void on(int done,int total,String path,String stage){
                    if(pc!=null) pc.on(done,total,path);
                }
            };
            RepoCrawl.Limits cl=new RepoCrawl.Limits("外部档 "+lim.label,lim.files,lim.perFile,lim.total);
            // 0.139 真因之二：旧版把 apiBase（真机 = api.github.com）直接当主页基址，
            // 会去 GET https://api.github.com/owner/repo —— 那还是官方 API 域名，必 401/404。
            // 现在统一推导网页基址；mock 保持本地服务布局不变。
            boolean real=apiBase!=null&&apiBase.contains("github.com");
            String homeBase=webBase(apiBase);
            String zipBase=real?CODELOAD:apiBase+"/codeload";
            String rawUse=real?rawBase:(rawBase!=null&&rawBase.contains("github.com")?apiBase+"/raw":rawBase);
            r.crawl=RepoCrawl.crawl(in,token,Math.max(timeoutMs,30000),cl,
                    homeBase, zipBase, rawUse, filter, pr);
            r.code=r.crawl.code;
            r.body=r.crawl.txt;
            r.note=r.crawl.completeness();
            for(RepoCrawl.FileRow f:r.crawl.rows){
                if(!f.ok()) continue;
                Row row=new Row(); row.name=f.name; row.url=f.path;
                row.desc=f.path; row.stars=f.size; row.extra=f.charset;
                r.rows.add(row);
            }
            if(r.crawl.err.length()>0) r.err=r.crawl.err;
            return r;
        }
        Result r=new Result(); r.mode=mode;
        try{
            // 0.139：搜索 / 用户 / 仓库详情全部走 github.com 网页，不再请求 api.github.com
            String homeBase=webBase(apiBase);
            r.url=apiUrl(in,mode,homeBase);
            HttpURLConnection c=(HttpURLConnection)new URL(r.url).openConnection();
            c.setRequestMethod("GET");
            c.setConnectTimeout(timeoutMs<=0?10000:timeoutMs);
            c.setReadTimeout(timeoutMs<=0?10000:timeoutMs);
            c.setInstanceFollowRedirects(true);
            c.setRequestProperty("User-Agent",UA);
            c.setRequestProperty("Accept","text/html,application/xhtml+xml,*/*");
            c.setRequestProperty("Accept-Language","zh-CN,zh;q=0.9,en;q=0.8");
            // 0.140：压缩传输，HTML 压掉 70%+
            c.setRequestProperty("Accept-Encoding","gzip");
            // 0.140 修复：token 只发给 GitHub 自己的主机。MODE_URL 时 r.url 完全由用户输入决定，
            // 旧版会把 PAT 无差别发给任意域名（含 302 之后的第三方 CDN）。
            if(token!=null&&token.trim().length()>0&&RepoCrawl.sameGitHubHost(r.url))
                c.setRequestProperty("Authorization","Bearer "+token.trim());
            r.code=c.getResponseCode();
            r.rateRemaining=headerLong(c,"X-RateLimit-Remaining");
            r.rateReset=headerLong(c,"X-RateLimit-Reset");
            if(r.code>=200&&r.code<300){
                // 0.140：服务端 gzip 时先解压，否则压缩字节当 UTF-8 解析整篇乱码
                java.io.InputStream bodyIn=c.getInputStream();
                String encHdr=c.getContentEncoding();
                if(encHdr!=null&&encHdr.toLowerCase(java.util.Locale.US).contains("gzip"))
                    bodyIn=new java.util.zip.GZIPInputStream(bodyIn);
                r.body=read(bodyIn);
                if(r.body.trim().startsWith("<")) rowsFromHtml(r);
                else rowsFromJson(r);   // 用户自己给的 JSON 直链仍按 JSON 解析
            } else {
                String server=read(c.getErrorStream());
                String msg=server.length()>0?firstMessage(server):"";
                r.err=HttpStatus.message(r.code)
                     +(msg.length()>0?"\n服务端说："+msg:"")
                     +rateNote(r)
                     +(r.code==403||r.code==429?"\n建议：网页侧也有频率保护，等一会儿再试；"
                          +"填 `用户:仓库`（如 123gly123:wwk-browser-app）会直接走完整代码爬取，"
                          +"不经过搜索页；私有仓库必须带 token。":"\n建议：核对 owner/repo 拼写，或换个输入。");
                r.body=server;
            }
            c.disconnect();
        }catch(Exception e){
            r.err="请求没发出去："+e.getClass().getSimpleName()
                 +(e.getMessage()==null?"":"（"+e.getMessage()+"）")
                 +"\n建议：检查网络 / 换 Wi-Fi；本沙盒网关对 GitHub 域名实测会 403，"
                 +"真机上按系统网络为准，不假装抓到了。";
        }
        return r;
    }
    public static Result fetch(String in,String token,int timeoutMs){
        return fetch(in,token,classify(in),timeoutMs);
    }

    private static String rateNote(Result r){
        if(r.rateRemaining<0) return "";
        String s="\n限流：本小时剩余 "+r.rateRemaining+" 次";
        if(r.rateReset>0) s+=" · 重置时间（epoch 秒）"+r.rateReset;
        if(r.rateRemaining==0) s+=" · 网页侧频率保护已触发（不是 REST 60 次额度）";
        return s;
    }
    private static long headerLong(HttpURLConnection c,String k){
        String v=c.getHeaderField(k);
        if(v==null) return -1;
        try{ return Long.parseLong(v.trim()); }catch(Exception e){ return -1; }
    }
    private static String firstMessage(String body){
        try{ return MiniJson.get(MiniJson.parse(body),"message"); }
        catch(Exception e){ return body.length()>200?body.substring(0,200):body; }
    }
    private static String read(InputStream in) throws Exception {
        if(in==null) return "";
        ByteArrayOutputStream o=new ByteArrayOutputStream();
        byte[] buf=new byte[16384]; int n; long total=0;
        while((n=in.read(buf))>0){
            total+=n;
            if(total>MAX_BYTES){ o.write("…（响应超过 4 MiB，已截断）".getBytes("UTF-8")); break; }
            o.write(buf,0,n);
        }
        in.close();
        return new String(o.toByteArray(),"UTF-8");
    }

    /**
     * 0.136：把抓到的结果变成**一段能直接被本机 PyLite 跑的 Python**（零外部依赖联动）。
     * 生成的脚本只用子集已支持的东西：列表字面量 / for-in / 下标 / len / print / 累加。
     * 爬虫结果不再只是「看」，能立刻在 App 内算总 star、按语言分组、排序。
     */
    public static String toPyScript(Result r){
        StringBuilder b=new StringBuilder();
        b.append("# GitHub 爬虫结果 · 本机 PyLite 零依赖直接跑\n");
        b.append("# 共 ").append(r.rows.size()).append(" 条，star 列在完整代码模式下是文件字节数\n");
        b.append("# 不装 QPython / Pydroid / Termux 也照跑\n");
        // PyLite 按行解析语句，不支持跨行列表字面量：逐行 append，每行都是完整一句话。
        b.append("repos = []\n");
        for(Row row:r.rows){
            b.append("repos.append([").append(q(row.name)).append(", ").append(row.stars)
             .append(", ").append(q(row.lang)).append("])\n");
        }
        b.append("total = 0\n");
        b.append("for p in repos:\n");
        b.append("    total = total + p[1]\n");
        b.append("print('仓库', len(repos), '总 star', total)\n");
        b.append("# 下面逐条打印：仓库名 / star / 语言\n");
        b.append("for p in repos:\n");
        b.append("    print(p[0], p[1], p[2])\n");
        return b.toString();
    }
    private static String q(String s){
        if(s==null) return "\"\"";
        return "\""+s.replace("\\","\\\\").replace("\"","\\\"")
                     .replace("\n"," ").replace("\r"," ")+"\"";
    }

    public static String note(){
        return "**0.139 起整条爬虫不请求 api.github.com**：`用户:仓库`（如 "
             + "`123gly123:wwk-browser-app`）、`用户/仓库`、仓库主页 URL 一律按作者的标准判成"
             + "**仓库完整代码爬取**（主页 HTML + codeload 整包 ZIP + raw 兜底）；"
             + "用户名走 `github.com/用户?tab=repositories` 网页，搜索词走 "
             + "`github.com/search?q=...&type=repositories` 网页，都从 react-app.embeddedData 抽条目。"
             + "0.138 的 401 Bad credentials 是自动识别把冒号串当搜索词、落到 "
             + "`api.github.com/search/repositories` 造成的，这版已连根去掉。"
             + "复用作者修过的 HttpStatus 给 403/429 人话建议；token 可选、只进本次请求头。"
             + "如实：网页侧仍有频率保护（429），但**没有 REST 的 60 次/小时、搜索 10 次/分钟额度**；"
             + "私有仓库要 token；不执行 SPA 的 JS、不接浏览器自研 DNS 加速层；"
             + "沙盒对 GitHub 域名实测 403，回归用本地 mock HTTP 真跑，抓不到就如实报错不编造。";
    }
}

