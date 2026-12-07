
package com.wanweiju.browser;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 0.136：自研极简 JSON 解析器（纯 Java，不引 org.json / Gson / 第三方）。
 * 给 GitHub 爬虫解析 REST 响应用：object / array / string / number / bool / null，
 * 支持 \" \\ \/ \b \f \n \r \t 与 \\uXXXX 转义。JVM 可逐条真跑。
 * 如实：不做 JSON Schema 校验、不处理超大数字精度、不流式解析（响应已限 4 MiB）。
 */
public final class MiniJson {
    private MiniJson() {}

    public static Object parse(String s){
        if(s==null) throw new RuntimeException("JSON 是空的");
        P p=new P(s); Object v=p.value(); p.ws();
        if(p.i<s.length()) throw new RuntimeException("JSON 末尾多了内容（位置 "+p.i+"）");
        return v;
    }
    @SuppressWarnings("unchecked")
    public static Map<String,Object> obj(Object o){
        return o instanceof Map ? (Map<String,Object>)o : new LinkedHashMap<String,Object>();
    }
    @SuppressWarnings("unchecked")
    public static List<Object> arr(Object o){
        return o instanceof List ? (List<Object>)o : new ArrayList<Object>();
    }
    public static String str(Object o){
        if(o==null) return "";
        if(o instanceof String) return (String)o;
        if(o instanceof Boolean) return ((Boolean)o)?"true":"false";
        if(o instanceof Double){ double d=(Double)o; if(d==Math.rint(d)&&Math.abs(d)<1e15) return String.valueOf((long)d); }
        return String.valueOf(o);
    }
    public static long num(Object o){
        if(o instanceof Number) return ((Number)o).longValue();
        if(o instanceof String) try{ return Long.parseLong(((String)o).trim()); }catch(Exception e){ return 0L; }
        return 0L;
    }
    public static String get(Object o,String key){ return str(obj(o).get(key)); }
    public static long getNum(Object o,String key){ return num(obj(o).get(key)); }

    /** 0.140 修复：嵌套深度上限。旧版对 2 万层 '[' 直接 StackOverflowError（Error 不是 Exception，
     *  调用方 catch(Exception) 接不住，会整进程崩溃）。GitHub 页面 embeddedData 是外部输入，必须设上限。 */
    public static final int MAX_DEPTH = 200;

    private static final class P {
        final String s; int i=0; int depth=0;
        P(String s){this.s=s;}
        void ws(){ while(i<s.length()&&Character.isWhitespace(s.charAt(i))) i++; }
        char cur(){ ws(); return i<s.length()?s.charAt(i):'\0'; }
        Object value(){
            char c=cur();
            if(c=='{'||c=='['){
                if(++depth>MAX_DEPTH)
                    throw new RuntimeException("JSON 嵌套超过 "+MAX_DEPTH+" 层，已拒绝解析（位置 "+i+"）");
                try{ return c=='{'?object():array(); }
                finally{ depth--; }
            }
            if(c=='"') return string();
            if(c=='t'){ expect("true"); return Boolean.TRUE; }
            if(c=='f'){ expect("false"); return Boolean.FALSE; }
            if(c=='n'){ expect("null"); return null; }
            if(c=='-'||(c>='0'&&c<='9')) return number();
            throw new RuntimeException("JSON 不认识的字符 '"+c+"'（位置 "+i+"）");
        }
        void expect(String w){
            if(!s.startsWith(w,i)) throw new RuntimeException("JSON 期望 "+w+"（位置 "+i+"）");
            i+=w.length();
        }
        Map<String,Object> object(){
            i++; Map<String,Object> m=new LinkedHashMap<String,Object>();
            if(cur()=='}'){ i++; return m; }
            while(true){
                String k=string(); ws();
                if(cur()!=':') throw new RuntimeException("JSON 对象缺 :（位置 "+i+"）");
                i++; m.put(k,value());
                char c=cur();
                if(c=='}'){ i++; return m; }
                if(c!=',') throw new RuntimeException("JSON 对象缺 ,（位置 "+i+"）");
                i++;
            }
        }
        List<Object> array(){
            i++; List<Object> a=new ArrayList<Object>();
            if(cur()==']'){ i++; return a; }
            while(true){
                a.add(value());
                char c=cur();
                if(c==']'){ i++; return a; }
                if(c!=',') throw new RuntimeException("JSON 数组缺 ,（位置 "+i+"）");
                i++;
            }
        }
        String string(){
            if(cur()!='"') throw new RuntimeException("JSON 期望字符串（位置 "+i+"）");
            i++; StringBuilder b=new StringBuilder();
            while(i<s.length()){
                char c=s.charAt(i++);
                if(c=='"') return b.toString();
                if(c=='\\'){
                    if(i>=s.length()) break;
                    char e=s.charAt(i++);
                    switch(e){
                        case '"': b.append('"'); break; case '\\': b.append('\\'); break;
                        case '/': b.append('/'); break; case 'b': b.append('\b'); break;
                        case 'f': b.append('\f'); break; case 'n': b.append('\n'); break;
                        case 'r': b.append('\r'); break; case 't': b.append('\t'); break;
                        case 'u':
                            if(i+4<=s.length()){
                                try{ b.append((char)Integer.parseInt(s.substring(i,i+4),16)); }
                                catch(Exception ex){ b.append("\\u").append(s.substring(i,i+4)); }
                                i+=4;
                            } break;
                        default: b.append('\\').append(e);
                    }
                } else b.append(c);
            }
            throw new RuntimeException("JSON 字符串没闭合");
        }
        Object number(){
            int st=i;
            if(s.charAt(i)=='-') i++;
            boolean dot=false, exp=false;
            while(i<s.length()){
                char c=s.charAt(i);
                if(Character.isDigit(c)) i++;
                else if(c=='.'&&!dot&&!exp){ dot=true; i++; }
                else if((c=='e'||c=='E')&&!exp){ exp=true; i++; }
                else if((c=='+'||c=='-')&&exp&&i>st
                        &&(s.charAt(i-1)=='e'||s.charAt(i-1)=='E')) i++;
                else break;
            }
            String n=s.substring(st,i);
            try{ return n.indexOf('.')>=0||n.indexOf('e')>=0||n.indexOf('E')>=0
                    ? (Object)Double.valueOf(n) : (Object)Long.valueOf(n); }
            catch(Exception e){ throw new RuntimeException("JSON 数字不合法 '"+n+"'"); }
        }
    }
}

