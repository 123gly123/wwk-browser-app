package com.wanweiju.browser;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * 0.138：翻译总闸 + **翻译白名单**。
 *
 * 真因（「一直点翻译关闭却关不了」）：旧版菜单开关只写了 webTranslate / autoTranslateZh，
 * 没清 translateSticky；onPageFinished 里 `!autoZhNow && hotSticky` 那条分支每页重新注入，
 * 于是关了总闸、sticky 又把它翻回来。restoreOriginal() 也只清 sticky、没清 autoZh，换页又翻。
 * 现在所有注入分支在开头统一过 `allow(url)`：master 关、或命中白名单，一律**一行 JS 都不注入**，
 * 页面保持原文；toggleWebTranslate / restoreOriginal 同时清三个开关，不再互相打架。
 *
 * 白名单规则（纯文本，可序列化进 Prefs）：
 *   · 网址 / 域名   https://github.com/jingyaogong/minimind 或 github.com → 该 host 及其子域
 *   · 后缀          .com / com / *.com / suffix:com → 所有以该后缀结尾的 host（如实：范围很广）
 *   · 前缀          prefix:xxx 或 xxx* → URL 或 host 以 xxx 开头
 * 命中白名单 = **保留原文、不翻译**，优先级高于所有自动/手动/sticky 翻译。
 *
 * 纯 Java，JVM 可逐条真跑，不依赖 Android。
 */
public final class TranslateGate {
    private TranslateGate() {}

    /** 进程内总闸：由 Prefs.webTranslate 在启动时灌进来；关 = 全局不翻。 */
    public static volatile boolean master = true;
    private static final Set<String> WHITE = new LinkedHashSet<String>();
    private static final String DEFAULT_RULES = "";   // 白名单默认空，不擅自替用户加站

    public static synchronized void clear(){ WHITE.clear(); }
    public static synchronized int load(String saved){
        WHITE.clear();
        if(saved==null||saved.trim().length()==0) return 0;
        for(String s:saved.split("[\n,，;；]+")){
            String r=normalize(s); if(r.length()>0) WHITE.add(r);
        }
        return WHITE.size();
    }
    public static synchronized String serialize(){
        StringBuilder b=new StringBuilder();
        for(String r:WHITE){ if(b.length()>0)b.append('\n'); b.append(r); }
        return b.toString();
    }
    public static synchronized List<String> list(){ return new ArrayList<String>(WHITE); }
    public static synchronized int size(){ return WHITE.size(); }
    public static synchronized void add(String raw){ String r=normalize(raw); if(r.length()>0) WHITE.add(r); }
    public static synchronized void remove(String raw){ WHITE.remove(normalize(raw)); }

    /** 把用户输入归一成规则串；空 / 纯协议 / javascript: 不当规则。 */
    public static String normalize(String raw){
        String s=raw==null?"":raw.trim();
        if(s.length()==0) return "";
        if(s.startsWith("javascript:")||s.startsWith("data:")) return "";
        // serialize()→load() 幂等：已经是归一规则就原样返回，别再包一层 host:/suffix:
        if(s.startsWith("host:")||s.startsWith("suffix:")||s.startsWith("prefix:")) return s;
        if(s.startsWith("prefix:")) return "prefix:"+s.substring(7).trim().toLowerCase(Locale.US);
        if(s.startsWith("suffix:")||s.startsWith("*.")){
            String t=s.startsWith("*.")?s.substring(2):s.substring(7);
            return "suffix:"+trimDots(t);
        }
        if(s.endsWith("*")) return "prefix:"+trimDots(s.substring(0,s.length()-1));
        if(s.startsWith(".")) return "suffix:"+trimDots(s);
        // 带协议 → 取 host + 路径前缀都记：白名单按 host 生效更符合「这个站都不翻」
        if(s.startsWith("http://")||s.startsWith("https://")){
            try{ return "host:"+new java.net.URL(s).getHost().toLowerCase(Locale.US); }
            catch(Exception e){ return "host:"+s.replaceFirst("^https?://","").split("/")[0].toLowerCase(Locale.US); }
        }
        // 裸串：含点且像域名后缀（com / cn / org / xxx）→ 后缀规则；否则按 host
        String low=trimDots(s), bare=low.split("/")[0];
        if(bare.matches("[a-z0-9]{2,12}") && !bare.contains(".")) {
            // 单词：可能是域名（github）也可能是后缀（com）。用户加「com」时按后缀，
            // 其它按 host；提供 suffix:com 显式写法，判定如实写进 note。
            if(isTldLike(bare)) return "suffix:"+bare;
            return "host:"+bare;
        }
        return "host:"+bare;
    }
    private static boolean isTldLike(String s){
        return s.equals("com")||s.equals("cn")||s.equals("net")||s.equals("org")
             ||s.equals("io")||s.equals("dev")||s.equals("xxx")||s.equals("top")
             ||s.equals("xyz")||s.equals("cc")||s.equals("tv");
    }
    private static String trimDots(String s){
        s=s==null?"":s.trim().toLowerCase(Locale.US);
        while(s.startsWith(".")) s=s.substring(1);
        return s;
    }

    /** 取 host（容错 htttps 笔误 / 缺协议）。 */
    public static String host(String url){
        String s=url==null?"":url.trim();
        if(s.length()==0) return "";
        for(String t:new String[]{"htttps","hhttps","htpps","htpp"}){
            if(s.startsWith(t+"://")){ s="https://"+s.substring(t.length()+3); break; }
        }
        if(!s.startsWith("http://")&&!s.startsWith("https://")) s="http://"+s;
        try{ String h=new java.net.URL(s).getHost(); return h==null?"":h.toLowerCase(Locale.US); }
        catch(Exception e){ return ""; }
    }

    /** 是否命中翻译白名单（命中 = 不翻、保留原文）。 */
    public static synchronized boolean whiteMatch(String url){
        String h=host(url); String u=url==null?"":url.toLowerCase(Locale.US);
        if(h.length()==0&&u.length()==0) return false;
        for(String r:WHITE){
            if(r.startsWith("suffix:")){
                String t=r.substring(7);
                if(t.length()>0 && (h.equals(t)||h.endsWith("."+t))) return true;
            } else if(r.startsWith("prefix:")){
                String t=r.substring(7);
                if(t.length()>0 && (u.startsWith(t)||h.startsWith(t))) return true;
            } else if(r.startsWith("host:")){
                String t=r.substring(5);
                if(t.length()>0 && (h.equals(t)||h.endsWith("."+t))) return true;
            }
        }
        return false;
    }
    /** 所有翻译注入分支的唯一入口：总闸关 / 白名单命中 → 一行不注入。 */
    public static boolean allow(String url){
        if(!master) return false;
        if(whiteMatch(url)) return false;
        /* 0.145：GitHub 的 Add file / Upload files / Create new file 页一律保留原文。
         * 翻译改写 DOM 会动到隐藏的 <input type=file> 与它的 label[for]，
         * 截图里上传区的「or choose your files」就被逐词替换过，控件可能跟着失效。
         * 这是内置规则，不写进作者的白名单、不落盘、不改作者自填规则。 */
        if(uploadPage(url)) return false;
        return true;
    }
    /** github.com 主域的上传 / 新建文件页（含分支名路径），纯字符串判断、可 JVM 真跑。 */
    public static boolean uploadPage(String url){
        if(url==null) return false;
        String u=url.toLowerCase(Locale.US);
        if(!(u.startsWith("https://github.com/")||u.startsWith("https://www.github.com/")
           ||u.startsWith("http://github.com/")||u.startsWith("http://www.github.com/"))) return false;
        return u.contains("/upload/")||u.contains("/upload?")||u.endsWith("/upload")
            ||u.contains("/new/")||u.contains("/new?")||u.endsWith("/new");
    }
    public static String reason(String url){
        if(!master) return "网页翻译总闸已关（0.138 起关一次就真关，sticky 不再抢跑）";
        if(whiteMatch(url)) return "命中翻译白名单：该网址保留原文、不翻译";
        if(uploadPage(url)) return "GitHub 上传 / 新建文件页：内置保留原文，避免翻译改写文件控件";
        return "允许翻译";
    }
    public static String note(){
        return "翻译白名单：加进去的网址 / 域名 / 后缀（.com、cn）/ 前缀一律**保留原文、不翻译**，"
             + "优先级高于默认自动翻译、手动翻译、持续翻译。"
             + "总闸 `master` 关掉后所有注入分支统一跳过，修掉「点了关闭下一页又翻回来」——"
             + "旧版关总闸没清 translateSticky，onPageFinished 的 sticky 分支每页重新注入。"
             + "规则纯文本可存可删；白名单默认空，不擅自替作者加站。"
             + "0.145 内置一条：github.com 的 /upload/ 与 /new/ 页保留原文，"
             + "因为翻译改写 DOM 会动到隐藏的 <input type=file> 与 label[for]，"
             + "这条只在内存里判定，不写进作者自填的白名单。";
    }
}
