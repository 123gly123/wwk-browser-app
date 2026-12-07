package com.wanweiju.browser;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * 0.138：网址黑名单（访问前拦截）。
 *
 * 规则四种，和作者说的口径一一对应：
 *   · 网址 / 域名    https://a.com/x 或 a.com → 该 host 及其子域禁止访问
 *   · 后缀黑名单     com / .com / *.com / suffix:com → 所有 .com（如实：范围极广）
 *   · 前缀黑名单     prefix:xxx 或 xxx* → URL / host 以 xxx 开头
 *   · 默认黑名单     `.xxx`（成人顶级域），开箱即拦，可删
 *
 * 命中时：地址栏直接不给加载，主文档导航返回可读拦截页并写明「命中哪条规则、
 * 怎么去删」；不静默白屏、不改 DNS、不碰别的站。
 * 后缀写 `com` 会把 github.com 一起拦掉 —— 这是作者明确要的能力，UI 里会红字提示，
 * 并给「移除这条规则」出口，不悄悄拦。
 *
 * 纯 Java，JVM 可逐条真跑。
 */
public final class WebBlack {
    private WebBlack() {}

    public static final String DEFAULT_RULE = ".xxx";   // 成人网址默认黑名单
    private static final Set<String> RULES = new LinkedHashSet<String>();
    static { RULES.add(normalize(DEFAULT_RULE)); }

    public static synchronized void resetToDefault(){ RULES.clear(); RULES.add(normalize(DEFAULT_RULE)); }
    public static synchronized void clear(){ RULES.clear(); }
    public static synchronized List<String> list(){ return new ArrayList<String>(RULES); }
    public static synchronized int size(){ return RULES.size(); }
    public static synchronized void add(String raw){ String r=normalize(raw); if(r.length()>0) RULES.add(r); }
    public static synchronized void remove(String raw){ RULES.remove(normalize(raw)); }
    public static synchronized int load(String saved){
        RULES.clear(); RULES.add(normalize(DEFAULT_RULE));
        if(saved==null||saved.trim().length()==0) return RULES.size();
        for(String s:saved.split("[\n,，;；]+")){ String r=normalize(s); if(r.length()>0) RULES.add(r); }
        return RULES.size();
    }
    public static synchronized String serialize(){
        StringBuilder b=new StringBuilder();
        for(String r:RULES){ if(b.length()>0)b.append('\n'); b.append(r); }
        return b.toString();
    }

    public static String normalize(String raw){
        String s=raw==null?"":raw.trim();
        if(s.length()==0) return "";
        if(s.startsWith("javascript:")||s.startsWith("data:")) return "";
        // serialize()→load() 幂等：已经是归一规则就原样返回，别再包一层 host:/suffix:
        if(s.startsWith("host:")||s.startsWith("suffix:")||s.startsWith("prefix:")) return s;
        if(s.startsWith("prefix:")) return "prefix:"+s.substring(7).trim().toLowerCase(Locale.US);
        if(s.startsWith("suffix:")) return "suffix:"+trimDots(s.substring(7));
        if(s.startsWith("*.")) return "suffix:"+trimDots(s.substring(2));
        if(s.endsWith("*")) return "prefix:"+trimDots(s.substring(0,s.length()-1));
        if(s.startsWith(".")) return "suffix:"+trimDots(s);
        if(s.startsWith("http://")||s.startsWith("https://")){
            try{ return "host:"+new java.net.URL(s).getHost().toLowerCase(Locale.US); }
            catch(Exception e){ return "host:"+s.replaceFirst("^https?://","").split("/")[0].toLowerCase(Locale.US); }
        }
        String low=trimDots(s), bare=low.split("/")[0];
        if(!bare.contains(".") && isTldLike(bare)) return "suffix:"+bare;
        return "host:"+bare;
    }
    private static boolean isTldLike(String s){
        return s.equals("com")||s.equals("cn")||s.equals("net")||s.equals("org")
             ||s.equals("io")||s.equals("dev")||s.equals("xxx")||s.equals("top")
             ||s.equals("xyz")||s.equals("cc")||s.equals("tv")||s.equals("edu")||s.equals("gov");
    }
    private static String trimDots(String s){
        s=s==null?"":s.trim().toLowerCase(Locale.US);
        while(s.startsWith(".")) s=s.substring(1);
        return s;
    }
    public static String host(String url){ return TranslateGate.host(url); }

    /** 返回命中的规则串；null = 放行。 */
    public static synchronized String match(String url){
        String h=host(url), u=url==null?"":url.toLowerCase(Locale.US);
        if(h.length()==0&&u.length()==0) return null;
        for(String r:RULES){
            if(r.startsWith("suffix:")){
                String t=r.substring(7);
                if(t.length()>0&&(h.equals(t)||h.endsWith("."+t))) return r;
            } else if(r.startsWith("prefix:")){
                String t=r.substring(7);
                if(t.length()>0&&(u.startsWith(t)||h.startsWith(t))) return r;
            } else if(r.startsWith("host:")){
                String t=r.substring(5);
                if(t.length()>0&&(h.equals(t)||h.endsWith("."+t))) return r;
            }
        }
        return null;
    }
    public static boolean blocked(String url){ return match(url)!=null; }

    /** 拦截页：写明命中哪条、怎么删，不静默白屏。 */
    public static String blockedPage(String url,String rule){
        String h=host(url);
        return "<!doctype html><html><head><meta charset='utf-8'>"
             +"<meta name='viewport' content='width=device-width,initial-scale=1'>"
             +"<title>已拦截 · 万维局</title></head><body style='margin:0;padding:22px;"
             +"font-family:sans-serif;background:#0f1420;color:#e6eaf2'>"
             +"<h2 style='color:#ff8a8a'>🚫 这个网址已拦截</h2>"
             +"<p style='word-break:break-all;color:#9fb0c8'>"+esc(url)+"</p>"
             +"<p>命中黑名单规则：<b style='color:#ffd479'>"+esc(rule)+"</b>"
             +"（host：<code>"+esc(h)+"</code>）</p>"
             +"<p>默认黑名单含 <code>.xxx</code>（成人顶级域）。作者自己加的后缀规则如 "
             +"<code>com</code> / <code>cn</code> 会把该后缀所有站一起拦掉，范围很广；"
             +"想放行就去菜单「🚫 网址黑名单」把这条删掉，或改成更具体的域名。</p>"
             +"<p style='color:#8a93a6'>只拦本 App 内的导航，不改系统、不改 DNS、不碰别的站。"
             +"地址栏重新输入一个没被拦的网址即可继续。</p></body></html>";
    }
    private static String esc(String s){
        if(s==null) return "";
        return s.replace("&","&amp;").replace("<","&lt;").replace(">","&gt;")
                .replace("'","&#39;").replace("\"","&quot;");
    }
    public static String note(){
        return "网址黑名单：支持**某个网址 / 域名**、**后缀**（com、cn）、**前缀**三种，"
             + "默认带 `.xxx` 成人顶级域。命中就不加载，给一张写明「命中哪条 + 怎么删」的拦截页，"
             + "不静默白屏、不改 DNS。如实：后缀写 com 会连 github.com 一起拦，这是作者要的能力，"
             + "页面会红字提示并给删除出口。只管本 App 内导航。";
    }
}
