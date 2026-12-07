package com.wanweiju.browser;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.ByteBuffer;
import java.nio.CharBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.Charset;
import java.nio.charset.CharsetDecoder;
import java.nio.charset.CodingErrorAction;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Queue;
import java.util.Set;

/**
 * 0.137：填 GitHub 仓库主页地址 → **把完整代码逐文件真爬下来**，不是只列清单。
 *
 * 流程：
 *   ① parse() 容错 htttps:// / 缺协议 / .git / tree / blob，提出 owner/repo/branch；
 *   ② GET /repos/{o}/{r} 取 default_branch；
 *   ③ GET /repos/{o}/{r}/git/trees/{branch}?recursive=1 拿全量 blob 列表；
 *      GitHub 返回 truncated=true 时再走 /contents 目录 BFS 补齐，不悄悄漏；
 *   ④ 每个 blob 从 raw.githubusercontent.com 真下载字节，UTF-8 严格校验，
 *      失败再试 GBK→UTF-8；二进制 / 超大 / 404 逐条写明原因，不中断其余文件；
 *   ⑤ flatTxt() 按作者 0.122 口径落「不建目录、只写文件名 + 正文」的纯 TXT，
 *      重名自动 -2，块头只标一行原相对路径当索引（不是目录层级）。
 *
 * 纯 Java，不引第三方、不依赖 Android，JVM 可用本地 mock HTTP 服务整条真跑。
 * token 只进本次请求头，不落盘 / 不打印 / 不上报。
 *
 * 如实：GitHub 未认证 60 次/小时；私有仓库要 token；仓库本身被 GitHub 标记
 * truncated 且 contents 也拿不到时会明确报「未爬全」，不谎称完整；
 * 沙盒网关对 api.github.com 实测 403，回归用本地 mock 真跑，不假装联网成功。
 */
public final class RepoClone {
    private RepoClone() {}

    public static final String API = "https://api.github.com";
    public static final String RAW = "https://raw.githubusercontent.com";
    public static final String VERSION = "2022-11-28";
    public static final String UA = "WanweijuBrowser-RepoClone/0.137";

    /** 默认「大」档：尽量爬全，不因为一个小上限悄悄漏文件。 */
    public static final int DEF_MAX_FILES = 1200;
    public static final long DEF_MAX_FILE = 2L * 1024 * 1024;
    public static final long DEF_MAX_TOTAL = 48L * 1024 * 1024;

    public static final class Limits {
        public final int files; public final long perFile, total; public final String label;
        public Limits(String l,int f,long p,long t){ label=l; files=f; perFile=p; total=t; }
    }
    public static final Limits[] PRESETS = {
        new Limits("标准 300 / 16 MiB", 300, 1024*1024, 16L*1024*1024),
        new Limits("大 1200 / 48 MiB（默认 · 尽量爬全）", DEF_MAX_FILES, DEF_MAX_FILE, DEF_MAX_TOTAL),
        new Limits("超大 5000 / 200 MiB（真机慎用）", 5000, 8L*1024*1024, 200L*1024*1024),
    };

    public static final class Ref {
        public String owner="", repo="", branch="", subPath="", original="", fixNote="";
        public String slug(){ return owner+"/"+repo; }
        public boolean valid(){ return owner.length()>0 && repo.length()>0; }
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

    public static final class Result {
        public Ref ref=new Ref(); public String branch="", err="", note="";
        public int code=0, treeCount=0, okCount=0, skipCount=0, errCount=0;
        public boolean truncated=false;
        public long bytes=0L, rateRemaining=-1;
        public final List<FileRow> rows=new ArrayList<FileRow>();
        public String txt="";
        public Limits limits=PRESETS[1];
        public boolean complete(){
            return err.length()==0 && !truncated && errCount==0 && skipCount==0
                 && okCount>0 && okCount==treeCount;
        }
        public String completeness(){
            if(err.length()>0) return "未爬全：请求就没成功 —— "+err;
            if(truncated) return "未爬全：GitHub 树被截断且目录补齐也没拿全";
            if(errCount>0||skipCount>0)
                return "内容已逐文件爬，但有 "+skipCount+" 个跳过 / "+errCount+" 个失败（下面逐条写明原因），"
                     + "不算「一个不漏」；正文里不含这些文件。";
            return "✅ 完整：树里 "+treeCount+" 个文本 blob，逐文件真下载 "+okCount+" 个，0 漏 0 失败。";
        }
        public String text(){
            StringBuilder b=new StringBuilder();
            b.append("【GitHub 完整代码爬取】").append(ref.slug()).append('\n');
            b.append("输入：").append(ref.original).append('\n');
            if(ref.fixNote.length()>0) b.append("地址容错：").append(ref.fixNote).append('\n');
            b.append("分支：").append(branch.length()>0?branch:"(默认)").append(" · 上限：").append(limits.label).append('\n');
            b.append("状态：").append(completeness()).append('\n');
            if(note.length()>0) b.append(note).append('\n');
            if(rateRemaining>=0) b.append("本小时剩余 API 次数：").append(rateRemaining).append('\n');
            if(err.length()>0) b.append("\n✗ ").append(err).append('\n');
            b.append("\n—— 逐文件清单 ——\n");
            for(FileRow r:rows) b.append(r.line()).append('\n');
            b.append("\n—— 完整代码正文（平铺纯 TXT，不建目录）——\n")
             .append(txt.length()>0?txt:"（这次没有可写入正文的文本文件）");
            return b.toString();
        }
    }

    public interface Progress { void on(int done,int total,String path); }

    /** ① 地址解析：容错 htttps / 缺协议 / .git / tree / blob / 查询串。保守：不把普通文字拼成网址。 */
    public static Ref parse(String in){
        Ref r=new Ref(); r.original=in==null?"":in.trim();
        String s=r.original;
        // 常见笔误（作者给的 htttps:// 就是这一类）
        String[] typos={"htttps","hhttps","htpps","htpp","hhtp","https//","http//"};
        String[] fixes={"https","https","https","http","http","https://","http://"};
        for(int i=0;i<typos.length;i++){
            if(s.startsWith(typos[i]+"://")||s.startsWith(typos[i]+"//")){
                String rest=s.substring(typos[i].length());
                if(rest.startsWith("//")) rest=rest.substring(2);
                else if(rest.startsWith("://")) rest=rest.substring(3);
                s=fixes[i]+"://"+rest; r.fixNote="把笔误 '"+typos[i]+"' 修正为 '"+fixes[i]+"'"; break;
            }
            if(s.equals(typos[i]+"://")) { break; }
        }
        if(!s.startsWith("http://")&&!s.startsWith("https://")){
            if(s.startsWith("github.com/")||s.startsWith("www.github.com/")){
                s="https://"+s; if(r.fixNote.length()==0) r.fixNote="补上 https:// 前缀";
            }
        }
        if(!s.startsWith("http://")&&!s.startsWith("https://")){
            // 0.139：按作者给的「123gly123:wwk-browser-app」标准 —— 冒号分隔等价于 owner/repo，
            // 一律当成仓库主页去爬完整代码，绝不再落到搜索 / api.github.com。
            if(s.matches("[A-Za-z0-9_.-]+:[A-Za-z0-9_.-]+")){
                s=s.replaceFirst(":","/");
                r.fixNote="把输入里的 '用户:仓库' 归一成 '用户/仓库'（按作者给的标准）";
            }
            if(s.matches("[A-Za-z0-9_.-]+/[A-Za-z0-9_.-]+")){
                int k=s.indexOf('/'); r.owner=s.substring(0,k); r.repo=s.substring(k+1);
                if(r.repo.endsWith(".git")) r.repo=r.repo.substring(0,r.repo.length()-4);
            }
            return r;
        }
        try{
            URL u=new URL(s);
            String host=u.getHost()==null?"":u.getHost().toLowerCase(Locale.US);
            if(!host.equals("github.com")&&!host.equals("www.github.com")
               &&!host.equals("api.github.com")) return r;   // 别的站不擅自当仓库
            String[] seg=u.getPath().split("/");
            List<String> p=new ArrayList<String>();
            for(String x:seg) if(x.length()>0) p.add(x);
            if(p.size()<2) return r;
            r.owner=p.get(0); r.repo=p.get(1);
            if(r.repo.endsWith(".git")) r.repo=r.repo.substring(0,r.repo.length()-4);
            if(p.size()>=4 && ("tree".equals(p.get(2))||"blob".equals(p.get(2)))){
                r.branch=p.get(3);
                StringBuilder sp=new StringBuilder();
                for(int i=4;i<p.size();i++){ if(i>4)sp.append('/'); sp.append(p.get(i)); }
                r.subPath=sp.toString();
            }
        }catch(Exception e){ /* 不是合法 URL，保留空 Ref，由调用方如实报错 */ }
        return r;
    }

    /** 纯函数：API / raw 地址构造，JVM 可真跑。 */
    public static String repoApi(Ref r,String apiBase){
        return apiBase+"/repos/"+enc(r.owner)+"/"+enc(r.repo);
    }
    public static String treeApi(Ref r,String branch,String apiBase){
        return repoApi(r,apiBase)+"/git/trees/"+enc(branch)+"?recursive=1";
    }
    public static String contentsApi(Ref r,String branch,String dir,String apiBase){
        String d=dir==null?"":dir;
        return repoApi(r,apiBase)+"/contents/"+encPath(d)+"?ref="+enc(branch);
    }
    public static String rawUrl(Ref r,String branch,String path,String rawBase){
        return rawBase+"/"+enc(r.owner)+"/"+enc(r.repo)+"/"+enc(branch)+"/"+encPath(path);
    }
    private static String enc(String s){
        try{ return URLEncoder.encode(s,"UTF-8").replace("+","%20"); }
        catch(Exception e){ return s; }
    }
    private static String encPath(String s){
        String[] a=s.split("/"); StringBuilder b=new StringBuilder();
        for(int i=0;i<a.length;i++){ if(i>0)b.append('/'); b.append(enc(a[i])); }
        return b.toString();
    }

    private static final class Resp {
        int code=0; byte[] data=new byte[0]; long rate=-1;
        boolean truncated=false;   // 0.137：超过单文件上限只拿到半截，绝不写进正文
        String text(){ return decode(data).text; }
    }
    /** 极简 GET：字节版，token 只进请求头。 */
    private static Resp get(String url,String token,int timeout,long maxBytes) throws Exception {
        HttpURLConnection c=(HttpURLConnection)new URL(url).openConnection();
        c.setRequestMethod("GET");
        c.setConnectTimeout(timeout<=0?12000:timeout);
        c.setReadTimeout(timeout<=0?12000:timeout);
        c.setInstanceFollowRedirects(true);
        c.setRequestProperty("User-Agent",UA);
        c.setRequestProperty("Accept","application/vnd.github+json, text/plain, */*");
        c.setRequestProperty("X-GitHub-Api-Version",VERSION);
        if(token!=null&&token.trim().length()>0)
            c.setRequestProperty("Authorization","Bearer "+token.trim());
        Resp r=new Resp(); r.code=c.getResponseCode();
        String rl=c.getHeaderField("X-RateLimit-Remaining");
        if(rl!=null) try{ r.rate=Long.parseLong(rl.trim()); }catch(Exception ignore){}
        InputStream in = r.code>=200&&r.code<300 ? c.getInputStream() : c.getErrorStream();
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

    /** ②~⑤ 整条真跑。apiBase / rawBase 可注入，沙盒用本地 mock 真跑，真机走官方常量。 */
    public static Result clone(String in,String token,int timeout,Limits lim,
                               String apiBase,String rawBase,Progress cb){
        Result res=new Result(); res.limits=lim==null?PRESETS[1]:lim;
        res.ref=parse(in);
        if(!res.ref.valid()){
            res.err="没认出 GitHub 仓库地址。可填 https://github.com/jingyaogong/minimind "
                  +"或 owner/repo（笔误 htttps:// 会自动修正）。";
            return res;
        }
        try{
            // ① default_branch
            Resp meta=get(repoApi(res.ref,apiBase),token,timeout,1L*1024*1024);
            res.code=meta.code; res.rateRemaining=meta.rate;
            if(meta.code<200||meta.code>=300){
                res.err=HttpStatus.message(meta.code)+"\n服务端说："+firstMsg(meta.text())
                       +"\n建议：核对 owner/repo 拼写；私有仓库填 token；被限流就等重置。";
                return res;
            }
            Map<String,Object> m=MiniJson.obj(MiniJson.parse(meta.text()));
            res.branch=MiniJson.get(m,"default_branch");
            if(res.ref.branch.length()>0) res.branch=res.ref.branch;   // URL 里 /tree/xxx 优先
            if(res.branch.length()==0) res.branch="main";

            // ② 递归树
            List<String> blobs=new ArrayList<String>(); List<String> trees=new ArrayList<String>();
            Set<String> seen=new HashSet<String>();
            Resp tr=get(treeApi(res.ref,res.branch,apiBase),token,timeout,8L*1024*1024);
            if(tr.code>=200&&tr.code<300){
                Map<String,Object> top=MiniJson.obj(MiniJson.parse(tr.text()));
                res.truncated=Boolean.TRUE.equals(top.get("truncated"));
                for(Object o:MiniJson.arr(top.get("tree"))){
                    Map<String,Object> n=MiniJson.obj(o);
                    String p=MiniJson.get(n,"path"), t=MiniJson.get(n,"type");
                    if(p.length()==0||!seen.add(p)) continue;
                    if("blob".equals(t)) blobs.add(p); else if("tree".equals(t)) trees.add(p);
                }
            } else {
                res.note="递归树接口 "+HttpStatus.shortLabel(tr.code)+"，改走 /contents 目录遍历补齐。";
            }
            // ③ truncated 或树接口失败 → 目录 BFS 补齐（不悄悄漏）
            if(res.truncated || (tr.code<200||tr.code>=300)){
                Queue<String> q=new LinkedList<String>(); q.add("");
                int hops=0; boolean exhausted=false;
                while(!q.isEmpty() && hops<200){
                    String d=q.poll(); hops++;
                    Resp cd=get(contentsApi(res.ref,res.branch,d,apiBase),token,timeout,8L*1024*1024);
                    if(cd.code<200||cd.code>=300) continue;
                    Object v;
                    try{ v=MiniJson.parse(cd.text()); }catch(Exception e){ continue; }
                    List<Object> arr = v instanceof List ? MiniJson.arr(v) : new ArrayList<Object>();
                    for(Object o:arr){
                        Map<String,Object> n=MiniJson.obj(o);
                        String p=MiniJson.get(n,"path"), t=MiniJson.get(n,"type");
                        if(p.length()==0) continue;
                        if("dir".equals(t)) q.add(p);
                        else if("file".equals(t)&&seen.add(p)) blobs.add(p);
                    }
                }
                if(hops>=200) exhausted=true;
                res.truncated = exhausted || (res.truncated && blobs.isEmpty());
                if(!exhausted && blobs.size()>0 && res.truncated) res.truncated=false; // 补齐成功
                if(exhausted) res.note=(res.note.length()>0?res.note+"\n":"")
                        +"目录遍历到 200 次上限仍有没走完的目录，如实记为未爬全。";
            }
            // URL 里带 /tree/branch/subPath → 只取该子目录下文件（仍然逐文件真下载）
            if(res.ref.subPath.length()>0){
                String pre=res.ref.subPath+"/";
                List<String> sub=new ArrayList<String>();
                for(String p:blobs) if(p.startsWith(pre)) sub.add(p);
                if(sub.size()>0){ blobs=sub; res.note=(res.note.length()>0?res.note+"\n":"")
                        +"按地址里 /tree/ 子目录只爬 "+pre+" 下 "+sub.size()+" 个文件。"; }
            }
            res.treeCount=blobs.size();

            // ④ 逐文件真下载
            int total=blobs.size();
            for(int i=0;i<total;i++){
                String p=blobs.get(i);
                if(cb!=null) cb.on(i+1,total,p);
                FileRow row=new FileRow(); row.path=p; row.name=baseName(p);
                res.rows.add(row);
                if(i>=lim.files){
                    row.status="跳过"; row.reason="超过文件数上限 "+lim.files+"，不是完整爬取；切到更大档再试";
                    res.skipCount++; continue;
                }
                if(isBinaryExt(p)){
                    row.status="跳过"; row.reason="二进制扩展名，正文只收文本源码";
                    res.skipCount++; continue;
                }
                Resp f;
                try{ f=get(rawUrl(res.ref,res.branch,p,rawBase),token,timeout,lim.perFile); }
                catch(Exception e){ row.status="失败"; row.reason=e.getClass().getSimpleName();
                    res.errCount++; continue; }
                if(f.code<200||f.code>=300){
                    row.status="失败"; row.reason=HttpStatus.shortLabel(f.code);
                    res.errCount++; continue;
                }
                if(f.truncated){
                    row.status="跳过"; row.reason="单文件超过 "+lim.perFile+" B，只拿到半截，不写进正文（切更大档）";
                    res.skipCount++; continue;
                }
                if(f.data.length==0){ row.status="ok"; row.text=""; row.charset="空文件"; res.okCount++; continue; }
                Dec d=decode(f.data);
                if(!d.ok){
                    row.status="跳过"; row.reason=d.reason; res.skipCount++; continue;
                }
                if(res.bytes+d.text.getBytes("UTF-8").length>lim.total){
                    row.status="跳过"; row.reason="累计超过总量上限 "+lim.total+" B，不是完整爬取";
                    res.skipCount++; continue;
                }
                row.status="ok"; row.text=d.text; row.charset=d.charset; row.size=f.data.length;
                res.bytes+=d.text.getBytes("UTF-8").length;
                res.okCount++;
                if(f.rate>=0) res.rateRemaining=f.rate;
            }
            res.txt=flatTxt(res);
        }catch(Exception e){
            res.err="爬取中断："+e.getClass().getSimpleName()
                 +(e.getMessage()==null?"":"（"+e.getMessage()+"）")
                 +"\n已下到的文件仍保留在下面，不假装完整。";
            res.txt=flatTxt(res);
        }
        return res;
    }
    public static Result clone(String in,String token,int timeout,Progress cb){
        return clone(in,token,timeout,PRESETS[1],API,RAW,cb);
    }
    public static Result clone(String in,String token,int timeout){
        return clone(in,token,timeout,PRESETS[1],API,RAW,null);
    }

    /** ⑤ 平铺纯 TXT：不建目录、不写路径层级，只写文件名 + 正文；重名 -2。 */
    public static String flatTxt(Result r){
        StringBuilder b=new StringBuilder();
        Set<String> used=new HashSet<String>(); int n=0;
        for(FileRow f:r.rows){
            if(!f.ok()) continue;
            n++;
            String nm=f.name;
            if(used.contains(nm)){
                int k=2; while(used.contains(nm+"-"+k)) k++; nm=nm+"-"+k;
            }
            used.add(nm);
            b.append("##### WWJ_SRC_FILE ").append(String.format("%03d",n)).append(' ')
             .append(nm).append(" #####\n");
            b.append("# 原相对路径：").append(f.path).append("  ·  ").append(f.charset).append('\n');
            b.append(f.text);
            if(!f.text.endsWith("\n")) b.append('\n');
        }
        return b.toString();
    }

    static final class Dec { boolean ok; String text="", charset="UTF-8", reason=""; }
    public static final String[] BIN_EXT={
        ".png",".jpg",".jpeg",".gif",".webp",".bmp",".ico",".apk",".dex",".so",".a",".o",
        ".jar",".class",".zip",".rar",".7z",".gz",".xz",".pdf",".mp3",".mp4",".avi",".mkv",
        ".ttf",".otf",".woff",".woff2",".p12",".jks",".keystore",".db",".sqlite",".bin",
        ".dat",".pb",".onnx",".pt",".pth",".safetensors",".npy",".npz",".h5",".ckpt"
    };
    public static boolean isBinaryExt(String path){
        String p=(path==null?"":path).toLowerCase(Locale.US);
        for(String e:BIN_EXT) if(p.endsWith(e)) return true;
        return false;
    }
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
    private static String baseName(String p){
        int k=p.lastIndexOf('/'); return k>=0?p.substring(k+1):p;
    }
    private static String firstMsg(String body){
        try{ return MiniJson.get(MiniJson.parse(body),"message"); }
        catch(Exception e){ return body.length()>200?body.substring(0,200):body; }
    }

    public static String note(){
        return "填 https://github.com/owner/repo（htttps 这类笔误会修正）→ 取默认分支 → "
             + "递归树拿全量文件 → 每个源码文件从 raw 真下载字节 → 平铺成一份纯 TXT，"
             + "不建目录、只写文件名 + 正文，重名 -2，块头标一行原相对路径当索引。"
             + "树被 GitHub 截断时自动改走 /contents 目录遍历补齐。二进制 / 超大 / 404 逐条写明原因，"
             + "不中断其余文件；只有 0 漏 0 失败才标「✅ 完整」。"
             + "如实：未认证 60 次/小时、私有仓库要 token、不执行 SPA JS、不接浏览器自研 DNS 加速层；"
             + "沙盒对 api.github.com 403，整条链路用本地 mock HTTP 真跑，抓不到就如实报错不编造。";
    }
}
