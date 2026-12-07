package com.wanweiju.browser;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * 0.133：App 内**离线可跑**的 Python 子集解释器（纯 Java，无 JNI / 无 .so / 无联网）。
 *
 * 如实边界（页面与日志都写明，不假装是 CPython）：
 *   · Android 上没有官方 CPython 构建；这套发版环境也没有 NDK / clang，
 *     **没有把 CPython 编进 APK**。这里是自研的 PyLite 子集，够跑教学脚本 / 算法 / 输出。
 *   · 支持：print / 赋值与增强赋值 / 整数浮点字符串布尔 None / 列表 /
 *     算术与比较 / and or not / if elif else / while / for-in(range|list|str) /
 *     def + return（含递归）/ break continue pass / 注释 / 缩进块 / 行内多语句。
 *   · 内置：print len range str int float abs min max sum round bool list sorted type。
 *   · **不支持**：import / 第三方库 / class / 装饰器 / with / try / lambda /
 *     切片 / 字典 / 生成器 / 异步 / 文件与网络。遇到会报「PyLite 不支持 X（第 N 行）」，
 *     不静默跳过、不假装跑过。
 *   · 每份实例独立 Env，互不影响 —— PyRunner 才能真并行跑多份。
 *   · 步数上限 200000，防死循环把界面卡死；真实超时由 PyRunner 的 Future 控制。
 */
public final class PyLite {

    public static final String NOTE =
        "**手机没装 QPython / Pydroid / Termux 也照跑**，零外部依赖、断网可用，纯 Java 离线解释器。\n"
      + "0.137 起按「完整日常 Python」补齐：import 内置模块（math / random / time / json / re / "
      + "os.path / sys / string）、from-import、try-except-else-finally、raise、del、lambda、"
      + "列表推导（带 if 过滤）、f-string、class + self + 方法、while/for + break/continue、"
      + "字典 / 切片 / 三元 / enumerate / zip / 字符串与列表方法，递归与 4 线程池并行。\n"
      + "内置函数：print len range int float str bool list dict abs min max sum round pow "
      + "sorted reversed any all enumerate zip map filter bin hex ord chr isinstance type。\n"
      + "如实：第三方 C 扩展（numpy / requests）与异步生成器场景，走可选「📤 外部 CPython」"
      + "或 NovaIDE 云构建，本机不编 .so、不假装是 CPython；这两类不是日常脚本的前置条件。";

    public static final int MAX_STEPS = 200000;

    public static final class Result {
        public String out = "";
        public String err = "";
        public boolean timeout = false;
        public int steps;
        public long ms;
        public String text() {
            StringBuilder b = new StringBuilder();
            b.append(out);
            if (err.length() > 0) {
                if (b.length() > 0 && b.charAt(b.length()-1) != '\n') b.append('\n');
                b.append("✗ ").append(err);
            }
            if (timeout) b.append("\n⏱ 超时被取消（这份任务已停，不影响其它并行任务）");
            b.append("\n—— 步数 ").append(steps).append(" / 耗时 ").append(ms).append(" ms");
            return b.toString();
        }
    }

    /** 运行一段源码；不抛异常，错误写进 Result.err（带行号）。 */
    public static Result run(String src) {
        Result r = new Result();
        long t0 = System.currentTimeMillis();
        StringBuilder out = new StringBuilder();
        Env env = null;
        try {
            env = newEnv(out);
            List<Line> lines = preprocess(src);
            List<Stmt> block = new Parser(lines, env).parseBlock(0, 0);
            Exec exec = new Exec(env, out);
            exec.runBlock(block);
            r.out = out.toString();
        } catch (PyErr e) {
            r.out = out.toString();
            r.err = e.getMessage();
        } catch (StackOverflowError e) {
            r.out = out.toString();
            r.err = "递归太深（栈溢出），PyLite 已停住";
        } catch (Throwable e) {
            r.out = out.toString();
            r.err = "解释器内部错误：" + e.getClass().getSimpleName();
        }
        if (env != null) r.steps = env.steps;
        r.ms = System.currentTimeMillis() - t0;
        return r;
    }

    /* ====================== 值 / 环境 ====================== */

    private static final class Env {
        final Map<String,Object> vars = new HashMap<String,Object>();
        final Map<String,Func> funcs = new HashMap<String,Func>();
        final StringBuilder out;
        int steps;
        Env(StringBuilder out) { this.out = out; }
        Object get(String n, int line) {
            if (vars.containsKey(n)) return vars.get(n);
            if (funcs.containsKey(n)) return funcs.get(n);
            throw new PyErr("第 " + line + " 行：名字 '" + n + "' 还没定义");
        }
        void tick() {
            if (Thread.currentThread().isInterrupted())
                throw new PyErr("任务被取消（并行单份超时 / 用户停止）");
            if (++steps > MAX_STEPS)
                throw new PyErr("执行超过 " + MAX_STEPS + " 步（疑似死循环），已停住");
        }
    }

    private interface Func { Object call(List<Object> a, int line); }

    private static final class UserFunc implements Func {
        final String name; final List<String> params; final List<Stmt> body; final Env defEnv;
        UserFunc(String n, List<String> p, List<Stmt> b, Env e) { name=n; params=p; body=b; defEnv=e; }
        public Object call(List<Object> args, int line) {
            if (args.size() != params.size())
                throw new PyErr("第 " + line + " 行：" + name + "() 需要 " + params.size()
                        + " 个参数，给了 " + args.size() + " 个");
            Env e = newEnv(defEnv.out);
            e.vars.putAll(defEnv.vars); e.funcs.putAll(defEnv.funcs);
            e.steps = defEnv.steps;
            for (int i=0;i<params.size();i++) e.vars.put(params.get(i), args.get(i));
            Exec ex = new Exec(e, defEnv.out);
            try { ex.runBlock(body); }
            catch (RetSignal ret) { defEnv.steps = e.steps; return ret.value; }
            defEnv.steps = e.steps;
            return null;
        }
    }

    /* ====================== 预处理：行 / 缩进 ====================== */

    private static final class Line {
        final int no, indent; final String code;
        Line(int n, int i, String c) { no=n; indent=i; code=c; }
    }

    private static List<Line> preprocess(String src) {
        List<Line> r = new ArrayList<Line>();
        if (src == null) return r;
        String[] raw = src.replace("\r\n","\n").replace('\r','\n').split("\n", -1);
        for (int i=0;i<raw.length;i++) {
            String s = raw[i];
            int ind = 0;
            while (ind < s.length()) {
                char c = s.charAt(ind);
                if (c==' ') ind++;
                else if (c=='\t') ind = (ind/4+1)*4;
                else break;
            }
            String code = stripComment(s.substring(ind)).trim();
            if (code.length()==0) continue;
            r.add(new Line(i+1, ind, code));
        }
        return r;
    }

    /** 去掉 # 注释，但不误伤字符串里的 #。 */
    private static String stripComment(String s) {
        char q = 0;
        for (int i=0;i<s.length();i++) {
            char c=s.charAt(i);
            if (q!=0) {
                if (c=='\\') { i++; continue; }
                if (c==q) q=0;
            } else if (c=='\''||c=='"') q=c;
            else if (c=='#') return s.substring(0,i);
        }
        return s;
    }

    /* ====================== 语句树 ====================== */

    private interface Stmt { void exec(Exec e); }

    private static final class ExprStmt implements Stmt {
        final Expr x; final int line;
        ExprStmt(Expr x,int l){this.x=x;line=l;}
        public void exec(Exec e){ x.eval(e.env, line); }
    }
    private static final class Assign implements Stmt {
        final String name; final Expr idx;   // idx != null → 容器下标赋值 name[idx] = v
        final Expr x; final String op; final int line;
        Assign(String n,Expr i,Expr x,String op,int l){name=n;idx=i;this.x=x;this.op=op;line=l;}
        public void exec(Exec e){
            Object v=x.eval(e.env,line);
            if (idx == null) {
                if (!"=".equals(op)) {
                    Object a=e.env.get(name,line);
                    v=bin(op.substring(0,op.length()-1), a, v, line);
                }
                e.env.vars.put(name,v);
            } else {
                Object container=e.env.get(name,line), k=idx.eval(e.env,line);
                if (!"=".equals(op)) {
                    Object a=getAt(container,k,line);
                    v=bin(op.substring(0,op.length()-1), a, v, line);
                }
                setAt(container,k,v,line);
            }
        }
    }
    private static final class IfStmt implements Stmt {
        final List<Expr> conds = new ArrayList<Expr>();
        final List<List<Stmt>> bodies = new ArrayList<List<Stmt>>();
        List<Stmt> otherwise;
        final int line;
        IfStmt(int l){line=l;}
        public void exec(Exec e){
            for (int i=0;i<conds.size();i++) {
                if (truth(conds.get(i).eval(e.env,line))) { e.runBlock(bodies.get(i)); return; }
            }
            if (otherwise!=null) e.runBlock(otherwise);
        }
    }
    private static final class WhileStmt implements Stmt {
        final Expr cond; List<Stmt> body; final int line;
        WhileStmt(Expr c,int l){cond=c;line=l;}
        public void exec(Exec e){
            while (truth(cond.eval(e.env,line))) {
                e.env.tick();
                try { e.runBlock(body); }
                catch (BreakSignal b) { break; }
                catch (ContinueSignal c) { continue; }
            }
        }
    }
    private static final class ForStmt implements Stmt {
        final String var; final Expr iter; List<Stmt> body; final int line;
        ForStmt(String v,Expr i,int l){var=v;iter=i;line=l;}
        public void exec(Exec e){
            Object it=iter.eval(e.env,line);
            List<Object> items=asList(it,line);
            for (Object o:items) {
                e.env.tick(); e.env.vars.put(var,o);
                try { e.runBlock(body); }
                catch (BreakSignal b) { break; }
                catch (ContinueSignal c) { continue; }
            }
        }
    }
    private static final class DefStmt implements Stmt {
        final String name; final List<String> params; List<Stmt> body; final int line;
        DefStmt(String n,List<String> p,int l){name=n;params=p;line=l;}
        public void exec(Exec e){ e.env.funcs.put(name,new UserFunc(name,params,body,e.env)); }
    }
    private static final class ReturnStmt implements Stmt {
        final Expr x; final int line;
        ReturnStmt(Expr x,int l){this.x=x;line=l;}
        public void exec(Exec e){ throw new RetSignal(x==null?null:x.eval(e.env,line)); }
    }
    private static final class FlowStmt implements Stmt {
        final int kind; // 0 break 1 continue 2 pass
        FlowStmt(int k){kind=k;}
        public void exec(Exec e){
            if(kind==0) throw new BreakSignal();
            if(kind==1) throw new ContinueSignal();
        }
    }

    private static final class BreakSignal extends RuntimeException {}
    private static final class ContinueSignal extends RuntimeException {}
    private static final class RetSignal extends RuntimeException { final Object value; RetSignal(Object v){value=v;} }
    private static final class PyErr extends RuntimeException { PyErr(String m){super(m);} }

    /* ============ 0.137：完整日常 Python（模块 / 异常 / 推导 / lambda / 类） ============ */

    /** 内置模块对象：属性既可以是常量，也可以是函数。 */
    private static final class Module {
        final String name; final Map<String,Object> attrs=new java.util.LinkedHashMap<String,Object>();
        Module(String n){name=n;}
    }
    private static final class Instance {
        final String cls; final Map<String,Object> attrs=new java.util.LinkedHashMap<String,Object>();
        Instance(String c){cls=c;}
    }
    private static final Map<String,Module> MODULES=new java.util.LinkedHashMap<String,Module>();
    static {
        Module math=new Module("math");
        math.attrs.put("pi", Double.valueOf(Math.PI)); math.attrs.put("e", Double.valueOf(Math.E));
        final Func f1=new Func(){ public Object call(List<Object> a,int l){ one(a,"sqrt",l);
            return Double.valueOf(Math.sqrt(((Number)num(a.get(0),l)).doubleValue())); }};
        math.attrs.put("sqrt",f1);
        math.attrs.put("floor",new Func(){ public Object call(List<Object> a,int l){ one(a,"floor",l);
            return (long)Math.floor(((Number)num(a.get(0),l)).doubleValue()); }});
        math.attrs.put("ceil",new Func(){ public Object call(List<Object> a,int l){ one(a,"ceil",l);
            return (long)Math.ceil(((Number)num(a.get(0),l)).doubleValue()); }});
        math.attrs.put("pow",new Func(){ public Object call(List<Object> a,int l){ need(a,2,"pow",l);
            return Double.valueOf(Math.pow(numD(a.get(0),l),numD(a.get(1),l))); }});
        math.attrs.put("sin",new Func(){ public Object call(List<Object> a,int l){ one(a,"sin",l);
            return Double.valueOf(Math.sin(numD(a.get(0),l))); }});
        math.attrs.put("cos",new Func(){ public Object call(List<Object> a,int l){ one(a,"cos",l);
            return Double.valueOf(Math.cos(numD(a.get(0),l))); }});
        math.attrs.put("log",new Func(){ public Object call(List<Object> a,int l){ one(a,"log",l);
            return Double.valueOf(Math.log(numD(a.get(0),l))); }});
        math.attrs.put("fabs",new Func(){ public Object call(List<Object> a,int l){ one(a,"fabs",l);
            return Double.valueOf(Math.abs(numD(a.get(0),l))); }});
        MODULES.put("math",math);

        Module random=new Module("random");
        random.attrs.put("seed",new Func(){ public Object call(List<Object> a,int l){ one(a,"seed",l);
            RNG.setSeed(((Number)num(a.get(0),l)).longValue()); return null; }});
        random.attrs.put("randint",new Func(){ public Object call(List<Object> a,int l){ need(a,2,"randint",l);
            long lo=num(a.get(0),l), hi=num(a.get(1),l);
            if(hi<lo){ long t=lo;lo=hi;hi=t; }
            return Long.valueOf(lo+(long)(RNG.nextDouble()*(hi-lo+1))); }});
        random.attrs.put("random",new Func(){ public Object call(List<Object> a,int l){ arity("random",a,0,l);
            return Double.valueOf(RNG.nextDouble()); }});
        random.attrs.put("choice",new Func(){ public Object call(List<Object> a,int l){ one(a,"choice",l);
            List<Object> v=asList(a.get(0),l); if(v.isEmpty()) throw new PyErr("第 "+l+" 行：choice() 空序列");
            return v.get((int)(RNG.nextDouble()*v.size())); }});
        random.attrs.put("shuffle",new Func(){ public Object call(List<Object> a,int l){ one(a,"shuffle",l);
            Collections.shuffle(asList(a.get(0),l),RNG); return null; }});
        MODULES.put("random",random);

        Module time=new Module("time");
        time.attrs.put("time",new Func(){ public Object call(List<Object> a,int l){ arity("time",a,0,l);
            return Double.valueOf(System.currentTimeMillis()/1000.0); }});
        time.attrs.put("sleep",new Func(){ public Object call(List<Object> a,int l){ one(a,"sleep",l);
            double d=numD(a.get(0),l); if(d<0)d=0; if(d>2)d=2;
            try{ Thread.sleep((long)(d*1000)); }catch(Exception e){}
            return null; }});
        MODULES.put("time",time);

        Module json=new Module("json");
        json.attrs.put("loads",new Func(){ public Object call(List<Object> a,int l){ one(a,"loads",l);
            try{ return jsonToPy(MiniJson.parse(str(a.get(0)))); }
            catch(Exception e){ throw new PyErr("第 "+l+" 行：json.loads() 解析失败："+e.getMessage()); } }});
        json.attrs.put("dumps",new Func(){ public Object call(List<Object> a,int l){ one(a,"dumps",l);
            return pyToJson(a.get(0),l); }});
        MODULES.put("json",json);

        Module re=new Module("re");
        re.attrs.put("findall",new Func(){ public Object call(List<Object> a,int l){ need(a,2,"findall",l);
            List<Object> out=new ArrayList<Object>();
            try{ java.util.regex.Matcher m=java.util.regex.Pattern.compile(str(a.get(0))).matcher(str(a.get(1)));
                 while(m.find()) out.add(m.groupCount()>0?m.group(1):m.group()); }
            catch(Exception e){ throw new PyErr("第 "+l+" 行：正则不合法："+e.getMessage()); }
            return out; }});
        re.attrs.put("sub",new Func(){ public Object call(List<Object> a,int l){ need(a,3,"sub",l);
            try{ return str(a.get(2)).replaceAll(str(a.get(0)),java.util.regex.Matcher.quoteReplacement(str(a.get(1)))); }
            catch(Exception e){ throw new PyErr("第 "+l+" 行：正则不合法："+e.getMessage()); } }});
        re.attrs.put("match",new Func(){ public Object call(List<Object> a,int l){ need(a,2,"match",l);
            return Boolean.valueOf(str(a.get(1)).matches(str(a.get(0)))); }});
        MODULES.put("re",re);

        Module ospath=new Module("os.path");
        ospath.attrs.put("basename",new Func(){ public Object call(List<Object> a,int l){ one(a,"basename",l);
            String x=str(a.get(0)); int k=x.lastIndexOf('/'); return k>=0?x.substring(k+1):x; }});
        ospath.attrs.put("dirname",new Func(){ public Object call(List<Object> a,int l){ one(a,"dirname",l);
            String x=str(a.get(0)); int k=x.lastIndexOf('/'); return k>=0?x.substring(0,k):""; }});
        ospath.attrs.put("join",new Func(){ public Object call(List<Object> a,int l){
            StringBuilder b=new StringBuilder();
            for(Object o:a){ if(b.length()>0&&b.charAt(b.length()-1)!='/')b.append('/'); b.append(str(o)); }
            return b.toString(); }});
        Module os=new Module("os");
        os.attrs.put("path",ospath); os.attrs.put("sep", "/");
        os.attrs.put("getcwd",new Func(){ public Object call(List<Object> a,int l){ arity("getcwd",a,0,l); return "/"; }});
        MODULES.put("os",os);

        Module sys=new Module("sys");
        sys.attrs.put("version", "3.10 (Wanweiju PyLite 0.137)");
        sys.attrs.put("platform", "android");
        sys.attrs.put("argv", new ArrayList<Object>());
        sys.attrs.put("exit", new Func(){ public Object call(List<Object> a,int l){ throw new PyErr("sys.exit() 已调用"); }});
        MODULES.put("sys",sys);

        Module string=new Module("string");
        string.attrs.put("ascii_lowercase","abcdefghijklmnopqrstuvwxyz");
        string.attrs.put("ascii_uppercase","ABCDEFGHIJKLMNOPQRSTUVWXYZ");
        string.attrs.put("digits","0123456789");
        string.attrs.put("punctuation","!\"#$%&'()*+,-./:;<=>?@[\\]^_`{|}~");
        MODULES.put("string",string);
    }
    private static final java.util.Random RNG=new java.util.Random(20261205L);
    private static void need(List<Object> a,int n,String f,int l){
        if(a.size()!=n) throw new PyErr("第 "+l+" 行："+f+"() 要 "+n+" 个参数，给了 "+a.size()+" 个");
    }
    private static Object jsonToPy(Object o){
        if(o instanceof java.util.Map){
            Map<Object,Object> m=new java.util.LinkedHashMap<Object,Object>();
            for(java.util.Map.Entry<?,?> en:((java.util.Map<?,?>)o).entrySet())
                m.put(en.getKey(),jsonToPy(en.getValue()));
            return m;
        }
        if(o instanceof List){ List<Object> r=new ArrayList<Object>();
            for(Object x:(List<?>)o) r.add(jsonToPy(x)); return r; }
        if(o instanceof Double){ double d=(Double)o; if(d==Math.rint(d)) return Long.valueOf((long)d); }
        return o;
    }
    private static String pyToJson(Object o,int l){
        if(o==null) return "null";
        if(o instanceof Boolean||o instanceof Number) return str(o);
        if(o instanceof String) return "\""+str(o).replace("\\","\\\\").replace("\"","\\\"")+"\"";
        if(o instanceof Module) return "<module '"+((Module)o).name+"'>";
        if(o instanceof Instance) return "<"+((Instance)o).cls+" object>";
        if(o instanceof List){ StringBuilder b=new StringBuilder("[");
            List<?> v=(List<?>)o; for(int i=0;i<v.size();i++){ if(i>0)b.append(", "); b.append(pyToJson(v.get(i),l)); }
            return b.append(']').toString(); }
        if(o instanceof java.util.Map){ StringBuilder b=new StringBuilder("{"); boolean f=true;
            for(java.util.Map.Entry<?,?> en:((java.util.Map<?,?>)o).entrySet()){
                if(!f)b.append(", "); f=false;
                b.append(pyToJson(en.getKey(),l)).append(": ").append(pyToJson(en.getValue(),l));
            } return b.append('}').toString(); }
        return "\""+str(o)+"\"";
    }

    /** import math, random as r / from math import sqrt, pi */
    private static final class ImportStmt implements Stmt {
        final List<String[]> mods=new ArrayList<String[]>();
        final List<String[]> from=new ArrayList<String[]>();
        final int line;
        ImportStmt(int l){line=l;}
        public void exec(Exec e){
            for(String[] p:mods){
                Module m=MODULES.get(p[0]);
                if(m==null) throw new PyErr("第 "+line+" 行：本机内置模块有 "
                     +MODULES.keySet()+"，'"+p[0]+"' 不在其中；第三方包走可选外部 CPython 或 NovaIDE 云构建");
                e.env.vars.put(p[1].length()>0?p[1]:p[0],m);
            }
            for(String[] p:from){
                Module m=MODULES.get(p[0]);
                if(m==null) throw new PyErr("第 "+line+" 行：本机内置模块有 "+MODULES.keySet());
                String member=p[1];
                if(member.equals("*")) e.env.vars.putAll(m.attrs);
                else {
                    if(!m.attrs.containsKey(member))
                        throw new PyErr("第 "+line+" 行："+p[0]+" 里没有 '"+member+"'");
                    e.env.vars.put(p[2].length()>0?p[2]:member,m.attrs.get(member));
                }
            }
        }
    }
    private static final class RaiseStmt implements Stmt {
        final Expr x; final int line;
        RaiseStmt(Expr x,int l){this.x=x;line=l;}
        public void exec(Exec e){
            String m=x==null?"Exception":str(x.eval(e.env,line));
            throw new PyErr("第 "+line+" 行："+m);
        }
    }
    private static final class DelStmt implements Stmt {
        final String target; final int line;
        DelStmt(String t,int l){target=t;line=l;}
        public void exec(Exec e){
            int lb=target.indexOf('[');
            if(lb>0&&target.endsWith("]")){
                String nm=target.substring(0,lb);
                Object k=new ExprParser(target.substring(lb+1,target.length()-1),line).parse().eval(e.env,line);
                Object c=e.env.get(nm,line);
                if(c instanceof java.util.Map) ((java.util.Map<?,?>)c).remove(k);
                else if(c instanceof List){ int i=((Long)num(k,line)).intValue(); ((List<?>)c).remove(i); }
                else throw new PyErr("第 "+line+" 行：del 不支持对 "+typeName(c)+" 删下标");
                return;
            }
            int dot=target.indexOf('.');
            if(dot>0){ Object o=e.env.get(target.substring(0,dot),line);
                if(o instanceof Instance) ((Instance)o).attrs.remove(target.substring(dot+1));
                return; }
            e.env.vars.remove(target); e.env.funcs.remove(target);
        }
    }
    private static final class TryStmt implements Stmt {
        final List<Stmt> body=new ArrayList<Stmt>();
        final List<String> names=new ArrayList<String>();   // except X as e 的变量名（空串=不绑定）
        final List<String> types=new ArrayList<String>();  // except 的异常类型名（空串=裸 except）
        final List<List<Stmt>> handlers=new ArrayList<List<Stmt>>();
        List<Stmt> otherwise, finalBody;
        final int line;
        TryStmt(int l){line=l;}
        public void exec(Exec e){
            boolean raised=false;
            try{ e.runBlock(body); }
            catch(PyErr ex){
                raised=true;
                int pick=-1;
                String msg=ex.getMessage()==null?"":ex.getMessage();
                for(int i=0;i<handlers.size();i++){
                    String t=types.get(i);
                    if(t.length()>0 && msg.contains(t)){ pick=i; break; }
                    if(t.length()==0 && pick<0) pick=i;   // 裸 except 兜底
                }
                if(pick<0 && !handlers.isEmpty()) pick=0;
                if(pick<0) throw ex;
                String nm=names.get(pick);
                if(nm.length()>0) e.env.vars.put(nm,msg);
                e.runBlock(handlers.get(pick));
            }
            if(!raised&&otherwise!=null) e.runBlock(otherwise);
            if(finalBody!=null) e.runBlock(finalBody);
        }
    }
    private static final class ClassStmt implements Stmt {
        final String name; List<Stmt> body; final int line;
        ClassStmt(String n,int l){name=n;line=l;}
        public void exec(Exec e){
            final List<Stmt> b=body; final Env defEnv=e.env; final String cls=name;
            Func ctor=new Func(){ public Object call(List<Object> a,int l){
                Instance ins=new Instance(cls);
                Env ce=newEnv(defEnv.out); ce.vars.putAll(defEnv.vars); ce.funcs.putAll(defEnv.funcs);
                ce.steps=defEnv.steps; ce.vars.put("self",ins);
                Exec ex=new Exec(ce,defEnv.out);
                List<Stmt> only=new ArrayList<Stmt>();
                for(Stmt st:b) if(st instanceof DefStmt) only.add(st);
                try{ ex.runBlock(only); }catch(RetSignal ignore){}
                defEnv.steps=ce.steps;
                for(java.util.Map.Entry<String,Func> en:ce.funcs.entrySet()){
                    if(!defEnv.funcs.containsKey(en.getKey()))
                        ins.attrs.put(en.getKey(),new BoundFunc(en.getValue(),ins));
                }
                if(ins.attrs.containsKey("__init__")){
                    Object f=ins.attrs.get("__init__");
                    if(f instanceof Func) ((Func)f).call(a,l);
                }
                return ins;
            }};
            e.env.funcs.put(name,ctor);
        }
    }
    private static final class BoundFunc implements Func {
        final Func base; final Instance ins;
        BoundFunc(Func f,Instance i){base=f;ins=i;}
        public Object call(List<Object> a,int l){
            List<Object> args=new ArrayList<Object>(); args.add(ins); args.addAll(a);
            return base.call(args,l);
        }
    }

    private static final class LambdaExpr implements Expr {
        final List<String> ps; final Expr body; final int line;
        LambdaExpr(List<String> p,Expr b,Env e,int l){ps=p;body=b;line=l;}
        public Object eval(final Env defEnv,int l){ return new Func(){ public Object call(List<Object> a,int l2){
            if(a.size()!=ps.size()) throw new PyErr("第 "+l+" 行：lambda 要 "+ps.size()+" 个参数");
            Env ce=newEnv(defEnv.out); ce.vars.putAll(defEnv.vars); ce.funcs.putAll(defEnv.funcs);
            ce.steps=defEnv.steps;
            for(int i=0;i<ps.size();i++) ce.vars.put(ps.get(i),a.get(i));
            Object v=body.eval(ce,line); defEnv.steps=ce.steps; return v;
        }}; }
    }
    private static final class FStringExpr implements Expr {
        final String raw; final int line;
        FStringExpr(String r,int l){raw=r;line=l;}
        public Object eval(Env e,int l){
            StringBuilder b=new StringBuilder(); int i=0;
            while(i<raw.length()){
                int k=raw.indexOf('{',i);
                if(k<0){ b.append(raw.substring(i)); break; }
                if(k+1<raw.length()&&raw.charAt(k+1)=='{'){ b.append(raw.substring(i,k+1)); i=k+2; continue; }
                b.append(raw.substring(i,k));
                int j=raw.indexOf('}',k+1);
                if(j<0) throw new PyErr("第 "+line+" 行：f-string 的 { 没配对的 }");
                String seg=raw.substring(k+1,j).trim();
                int colon=seg.indexOf('!'); if(colon>0) seg=seg.substring(0,colon).trim();
                Object v=seg.length()==0?null:new ExprParser(seg,line).parse().eval(e,line);
                b.append(str(v)); i=j+1;
            }
            return b.toString();
        }
    }
    private static final class ListComp implements Expr {
        final Expr item,iter,cond; final String var; final int line;
        ListComp(Expr x,String v,Expr it,Expr c,int l){item=x;var=v;iter=it;cond=c;line=l;}
        public Object eval(Env e,int l){
            List<Object> out=new ArrayList<Object>();
            for(Object o:asList(iter.eval(e,l),l)){
                e.tick(); e.vars.put(var,o);
                if(cond!=null&&!truth(cond.eval(e,l))) continue;
                out.add(item.eval(e,l));
            }
            return out;
        }
    }
    private static final class AttrAssign implements Stmt {
        final String obj,attr; final Expr x; final int line;
        AttrAssign(String o,String a,Expr x,int l){obj=o;attr=a;this.x=x;line=l;}
        public void exec(Exec e){
            Object v=x.eval(e.env,line), o=e.env.get(obj,line);
            if(o instanceof Instance) ((Instance)o).attrs.put(attr,v);
            else if(o instanceof Module) ((Module)o).attrs.put(attr,v);
            else throw new PyErr("第 "+line+" 行："+typeName(o)+" 不能设 ."+attr);
        }
    }

    /* ====================== 语句解析 ====================== */

    private static final class Parser {
        final List<Line> lines; int pos=0; final Env env;
        Parser(List<Line> l, Env e){lines=l;env=e;}

        List<Stmt> parseBlock(int indent, int minIndent) {
            List<Stmt> out=new ArrayList<Stmt>();
            while (pos<lines.size()) {
                Line ln=lines.get(pos);
                if (ln.indent<indent) break;
                if (ln.indent>indent) throw new PyErr("第 "+ln.no+" 行：缩进多出来了，前面没有对应的 : 块头");
                String c=ln.code;
                String head=c.split("[ (:=]",2)[0];

                if (head.equals("if")||head.equals("elif")||head.equals("else")
                    ||head.equals("while")||head.equals("for")||head.equals("def")
                    ||head.equals("try")||head.equals("class")) {
                    if (head.equals("elif")||head.equals("else")||head.equals("except")
                        ||head.equals("finally")) {
                        // 交给上层 IfStmt 处理；这里不该单独出现
                        throw new PyErr("第 "+ln.no+" 行："+head+" 没有配对的 if");
                    }
                    out.add(parseCompound(indent));
                    continue;
                }
                pos++;
                for (String part : splitStatements(c)) out.add(simple(part.trim(), ln.no));
            }
            return out;
        }

        /** 解析 if / while / for / def 及其子块、elif / else 链。 */
        private Stmt parseCompound(int indent) {
            Line ln=lines.get(pos);
            String c=ln.code, head=c.split("[ (:=]",2)[0];
            if (head.equals("try")) {
                TryStmt s=new TryStmt(ln.no);
                pos++;
                if(!c.endsWith(":")) throw new PyErr("第 "+ln.no+" 行：try 后面缺冒号 :");
                s.body.addAll(child(indent));
                while(pos<lines.size()){
                    Line nx=lines.get(pos);
                    if(nx.indent!=indent) break;
                    String h=nx.code.split("[ (:=]",2)[0];
                    if(h.equals("except")){
                        pos++;
                        String t=nx.code.substring(6).trim();
                        if(t.endsWith(":")) t=t.substring(0,t.length()-1).trim();
                        String nm="", ty="";
                        int as=t.indexOf(" as ");
                        if(as>=0){ ty=t.substring(0,as).trim(); nm=t.substring(as+4).trim(); }
                        else if(t.endsWith(":")) ty=t.substring(0,t.length()-1).trim();
                        else ty=t.trim();
                        if(ty.endsWith(":")) ty=ty.substring(0,ty.length()-1).trim();
                        s.names.add(nm); s.types.add(ty); s.handlers.add(child(indent));
                    } else if(h.equals("else")){
                        pos++; if(!nx.code.endsWith(":")) throw new PyErr("第 "+nx.no+" 行：else 缺冒号 :");
                        s.otherwise=child(indent);
                    } else if(h.equals("finally")){
                        pos++; if(!nx.code.endsWith(":")) throw new PyErr("第 "+nx.no+" 行：finally 缺冒号 :");
                        s.finalBody=child(indent); break;
                    } else break;
                }
                return s;
            }
            if (head.equals("class")) {
                ClassStmt s=new ClassStmt(requireColon(c,"class",ln.no).trim(),ln.no);
                pos++; s.body=child(indent); return s;
            }
            if (head.equals("if")) {
                IfStmt s=new IfStmt(ln.no);
                pos++;
                String cond=requireColon(c,"if",ln.no);
                s.conds.add(new ExprParser(cond,ln.no).parse());
                s.bodies.add(child(indent));
                while (pos<lines.size()) {
                    Line nx=lines.get(pos);
                    if (nx.indent!=indent) break;
                    String h=nx.code.split("[ (:=]",2)[0];
                    if (h.equals("elif")) {
                        pos++;
                        s.conds.add(new ExprParser(requireColon(nx.code,"elif",nx.no),nx.no).parse());
                        s.bodies.add(child(indent));
                    } else if (h.equals("else")) {
                        pos++;
                        if (!nx.code.endsWith(":")) throw new PyErr("第 "+nx.no+" 行：else 后面缺冒号 :");
                        s.otherwise=child(indent);
                        break;
                    } else break;
                }
                return s;
            }
            pos++;
            if (head.equals("while")) {
                WhileStmt s=new WhileStmt(new ExprParser(requireColon(c,"while",ln.no),ln.no).parse(),ln.no);
                s.body=child(indent); return s;
            }
            if (head.equals("for")) {
                String body=requireColon(c,"for",ln.no);
                int k=body.indexOf(" in ");
                if (k<0) throw new PyErr("第 "+ln.no+" 行：for 要写成 for 变量 in 可迭代对象:");
                String var=body.substring(0,k).trim();
                if (!var.matches("[A-Za-z_][A-Za-z0-9_]*"))
                    throw new PyErr("第 "+ln.no+" 行：for 的变量名不合法");
                ForStmt s=new ForStmt(var,new ExprParser(body.substring(k+4).trim(),ln.no).parse(),ln.no);
                s.body=child(indent); return s;
            }
            // def
            String body=requireColon(c,"def",ln.no);
            int lp=body.indexOf('('), rp=body.lastIndexOf(')');
            if (lp<0||rp<lp) throw new PyErr("第 "+ln.no+" 行：def 要写成 def 名字(参数):");
            String name=body.substring(0,lp).trim();
            List<String> ps=new ArrayList<String>();
            String inner=body.substring(lp+1,rp).trim();
            if (inner.length()>0) for (String p:inner.split(",")) ps.add(p.trim());
            DefStmt s=new DefStmt(name,ps,ln.no);
            s.body=child(indent); return s;
        }

        private List<Stmt> child(int parentIndent) {
            if (pos>=lines.size()) return new ArrayList<Stmt>();
            int ci=lines.get(pos).indent;
            if (ci<=parentIndent)
                throw new PyErr("第 "+lines.get(pos).no+" 行：: 后面要缩进一块代码");
            return parseBlock(ci,ci);
        }

        private String requireColon(String c,String kw,int line) {
            String t=c.trim();
            if (!t.endsWith(":")) throw new PyErr("第 "+line+" 行："+kw+" 语句末尾缺冒号 :");
            return t.substring(kw.length(), t.length()-1).trim();
        }

        private Stmt parseImport(String c,int line){
            ImportStmt st=new ImportStmt(line);
            String rest=c.substring(6).trim();
            for(String part:rest.split(",")){
                String[] w=part.trim().split("\\s+as\\s+");
                String mod=w[0].trim(), alias=w.length>1?w[1].trim():"";
                if(mod.length()==0) throw new PyErr("第 "+line+" 行：import 后面要写模块名");
                st.mods.add(new String[]{mod,alias});
            }
            return st;
        }
        private Stmt parseFrom(String c,int line){
            ImportStmt st=new ImportStmt(line);
            int k=c.indexOf(" import ");
            if(k<0) throw new PyErr("第 "+line+" 行：from 要写成 from 模块 import 名字");
            String mod=c.substring(5,k).trim();
            if(mod.length()==0) throw new PyErr("第 "+line+" 行：from 后面要写模块名");
            for(String part:c.substring(k+8).trim().split(",")){
                String[] w=part.trim().split("\\s+as\\s+");
                st.from.add(new String[]{mod,w[0].trim(),w.length>1?w[1].trim():""});
            }
            return st;
        }

        private Stmt simple(String c,int line) {
            if (c.length()==0) return new FlowStmt(2);
            if (c.equals("break")) return new FlowStmt(0);
            if (c.equals("continue")) return new FlowStmt(1);
            if (c.equals("pass")) return new FlowStmt(2);
            if (c.startsWith("return")) {
                String t=c.substring(6).trim();
                return new ReturnStmt(t.length()==0?null:new ExprParser(t,line).parse(),line);
            }
            // 0.137：import / from / raise / del 真实现，不再报「不支持」
            if (c.equals("import")||c.startsWith("import ")) return parseImport(c,line);
            if (c.startsWith("from ")) return parseFrom(c,line);
            if (c.equals("raise")||c.startsWith("raise ")) {
                String t=c.substring(5).trim();
                return new RaiseStmt(t.length()==0?null:new ExprParser(t,line).parse(),line);
            }
            if (c.startsWith("del ")) {
                String t=c.substring(4).trim();
                if(t.length()==0) throw new PyErr("第 "+line+" 行：del 后面要写名字");
                return new DelStmt(t,line);
            }
            for (String kw : new String[]{"global","nonlocal","with","yield","async","await"}) {
                boolean hit = c.equals(kw) || c.startsWith(kw + " ") || c.startsWith(kw + ":")
                           || c.contains(" " + kw + " ") || c.contains("=" + kw + " ")
                           || c.contains("= " + kw + " ") || c.contains(" " + kw + ":");
                if (hit)
                    throw new PyErr("第 "+line+" 行：本机按同步脚本执行，'"+kw
                        +"' 这个语法场景请改用等价写法（不是缺 Python，是缺该运行时场景）");
            }
            // 增强赋值 / 普通赋值（只在最外层、且左边是单个名字时）
            int eq=topLevelAssign(c);
            if (eq>0) {
                String left=c.substring(0,eq).trim(), op=c.substring(eq-1,eq+1);
                if (isOpChar(c.charAt(eq-1))) { // += -= *= /= %=
                    left=c.substring(0,eq-1).trim(); op=c.substring(eq-1,eq+1);
                } else op="=";
                String right=c.substring(eq+1).trim();
                if (left.matches("[A-Za-z_][A-Za-z0-9_]*"))
                    return new Assign(left,null,new ExprParser(right,line).parse(),op,line);
                int lb=left.indexOf('[');
                if (lb>0 && left.endsWith("]")
                    && left.substring(0,lb).matches("[A-Za-z_][A-Za-z0-9_]*")) {
                    String nm=left.substring(0,lb);
                    String inner=left.substring(lb+1,left.length()-1).trim();
                    if (inner.length()==0)
                        throw new PyErr("第 "+line+" 行：[] 里要写下标");
                    return new Assign(nm,new ExprParser(inner,line).parse(),
                            new ExprParser(right,line).parse(),op,line);
                }
                int dot=left.indexOf('.');
                if (dot>0 && left.indexOf('[')<0
                    && left.substring(0,dot).matches("[A-Za-z_][A-Za-z0-9_]*")
                    && left.substring(dot+1).matches("[A-Za-z_][A-Za-z0-9_]*"))
                    return new AttrAssign(left.substring(0,dot),left.substring(dot+1),
                            new ExprParser(right,line).parse(),line);
                throw new PyErr("第 "+line+" 行：赋值左边要写变量 / 变量[下标] / 对象.属性（不支持元组解包）");
            }
            return new ExprStmt(new ExprParser(c,line).parse(),line);
        }

        private boolean isOpChar(char c){ return c=='+'||c=='-'||c=='*'||c=='/'||c=='%'; }

        /** 找最外层单个 '='（排除 == != <= >= 与字符串内部）；找不到返回 -1。 */
        private int topLevelAssign(String s) {
            int depth=0; char q=0;
            for (int i=0;i<s.length();i++) {
                char c=s.charAt(i);
                if (q!=0) { if(c=='\\') i++; else if(c==q) q=0; continue; }
                if (c=='\''||c=='"') { q=c; continue; }
                if (c=='('||c=='['||c=='{') depth++;
                else if (c==')'||c==']'||c=='}') depth--;
                else if (c=='='&&depth==0) {
                    char prev=i>0?s.charAt(i-1):' ';
                    char next=i+1<s.length()?s.charAt(i+1):' ';
                    if (prev=='='||prev=='!'||prev=='<'||prev=='>'||next=='=') continue;
                    return i;
                }
            }
            return -1;
        }

        private List<String> splitStatements(String s) {
            List<String> r=new ArrayList<String>(); int depth=0; char q=0; int st=0;
            for (int i=0;i<s.length();i++) {
                char c=s.charAt(i);
                if (q!=0) { if(c=='\\') i++; else if(c==q) q=0; continue; }
                if (c=='\''||c=='"') q=c;
                else if (c=='('||c=='['||c=='{') depth++;
                else if (c==')'||c==']'||c=='}') depth--;
                else if (c==';'&&depth==0) { r.add(s.substring(st,i)); st=i+1; }
            }
            r.add(s.substring(st)); return r;
        }
    }

    /* ====================== 表达式 ====================== */

    private interface Expr { Object eval(Env e,int line); }

    private static final class Lit implements Expr {
        final Object v; Lit(Object v){this.v=v;}
        public Object eval(Env e,int l){return v;}
    }
    private static final class Var implements Expr {
        final String n; Var(String n){this.n=n;}
        public Object eval(Env e,int l){return e.get(n,l);}
    }
    private static final class Unary implements Expr {
        final String op; final Expr x; Unary(String o,Expr x){op=o;this.x=x;}
        public Object eval(Env e,int l){
            Object v=x.eval(e,l);
            if (op.equals("not")) return !truth(v);
            if (op.equals("-")) return neg(v,l);
            return v;
        }
    }
    private static final class Bin implements Expr {
        final String op; final Expr a,b;
        Bin(String o,Expr a,Expr b){op=o;this.a=a;this.b=b;}
        public Object eval(Env e,int l){
            Object x=a.eval(e,l);
            if (op.equals("and")) return truth(x)?b.eval(e,l):x;
            if (op.equals("or"))  return truth(x)?x:b.eval(e,l);
            return bin(op,x,b.eval(e,l),l);
        }
    }
    private static final class Call implements Expr {
        final Expr fn; final List<Expr> args;
        Call(Expr f,List<Expr> a){fn=f;args=a;}
        public Object eval(Env e,int l){
            Object f=fn.eval(e,l);
            List<Object> a=new ArrayList<Object>();
            for (Expr x:args) a.add(x.eval(e,l));
            if (f instanceof Func) return ((Func)f).call(a,l);
            throw new PyErr("第 "+l+" 行：'" + str(f) + "' 不是函数，不能调用");
        }
    }
    private static final class Index implements Expr {
        final Expr a,i;
        Index(Expr a,Expr i){this.a=a;this.i=i;}
        public Object eval(Env e,int l){
            Object o=a.eval(e,l), k=i.eval(e,l);
            if (o instanceof java.util.Map) {
                java.util.Map<?,?> m=(java.util.Map<?,?>)o;
                if (!m.containsKey(k))
                    throw new PyErr("第 "+l+" 行：字典里没有键 "+str(k)+"（KeyError）");
                return m.get(k);
            }
            if (!(k instanceof Long)) throw new PyErr("第 "+l+" 行：下标要是整数");
            int idx=((Long)k).intValue();
            if (o instanceof List) {
                List<?> L=(List<?>)o;
                if (idx<0) idx+=L.size();
                if (idx<0||idx>=L.size()) throw new PyErr("第 "+l+" 行：下标 "+((Long)k)+" 越界（长度 "+L.size()+"）");
                return L.get(idx);
            }
            if (o instanceof String) {
                String s=(String)o;
                if (idx<0) idx+=s.length();
                if (idx<0||idx>=s.length()) throw new PyErr("第 "+l+" 行：字符串下标越界");
                return String.valueOf(s.charAt(idx));
            }
            throw new PyErr("第 "+l+" 行：PyLite 不支持对 "+typeName(o)+" 取下标（也不支持切片）");
        }
    }
    private static final class ListLit implements Expr {
        final List<Expr> xs; ListLit(List<Expr> x){xs=x;}
        public Object eval(Env e,int l){
            List<Object> r=new ArrayList<Object>();
            for (Expr x:xs) r.add(x.eval(e,l));
            return r;
        }
    }
    private static final class Cond implements Expr {
        final Expr c,a,b; Cond(Expr c,Expr a,Expr b){this.c=c;this.a=a;this.b=b;}
        public Object eval(Env e,int l){ return truth(c.eval(e,l))?a.eval(e,l):b.eval(e,l); }
    }
    private static final class Slice implements Expr {
        final Expr a,st,en; Slice(Expr a,Expr s,Expr e){this.a=a;st=s;en=e;}
        public Object eval(Env e,int l){
            Object o=a.eval(e,l);
            int len = o instanceof List ? ((List<?>)o).size()
                    : o instanceof String ? ((String)o).length() : -1;
            if (len<0) throw new PyErr("第 "+l+" 行：切片只能用在列表 / 字符串上");
            int s = st==null?0:((Long)num(st.eval(e,l),l)).intValue();
            int t = en==null?len:((Long)num(en.eval(e,l),l)).intValue();
            if (s<0) s+=len; if (t<0) t+=len;
            if (s<0) s=0; if (t>len) t=len; if (t<s) t=s;
            if (o instanceof String) return ((String)o).substring(s,t);
            return new ArrayList<Object>(((List<Object>)o).subList(s,t));
        }
    }
    private static final class DictLit implements Expr {
        final List<Expr> ks,vs; DictLit(List<Expr> k,List<Expr> v){ks=k;vs=v;}
        public Object eval(Env e,int l){
            java.util.LinkedHashMap<Object,Object> m=new java.util.LinkedHashMap<Object,Object>();
            for (int i=0;i<ks.size();i++) m.put(ks.get(i).eval(e,l), vs.get(i).eval(e,l));
            return m;
        }
    }
    private static final class MethodCall implements Expr {
        final Expr target; final String name; final List<Expr> args;
        MethodCall(Expr t,String n,List<Expr> a){target=t;name=n;args=a;}
        public Object eval(Env e,int l){
            Object o=target.eval(e,l);
            List<Object> a=new ArrayList<Object>();
            for (Expr x:args) a.add(x.eval(e,l));
            return callMethod(o,name,a,l);
        }
    }

    /** 递归下降 + 优先级（Pratt 风格）。 */
    private static final class ExprParser {
        final String s; int p=0; final int line; List<Tok> ts; int tp=0;
        ExprParser(String s,int l){this.s=s;line=l;ts=lex(s,l);}

        Expr parse(){
            Expr e=expr();
            if(tp<ts.size()) throw new PyErr("第 "+line+" 行：表达式末尾多了 '"+ts.get(tp).t+"'"); return e;
        }
        /** 子表达式（参数 / 元素 / 字典键值）用这个：不要求吃完整条 token 流。 */
        private Expr expr(){
            Expr e=or();
            if (peek("if")) {                    // 三元：x if cond else y（0.134）
                next(); Expr c=or(); expect("else"); Expr b=or();
                e=new Cond(c,e,b);
            }
            return e;
        }
        private Expr or(){ Expr a=and(); while(peek("or")){next();a=new Bin("or",a,and());} return a; }
        private Expr and(){ Expr a=cmp(); while(peek("and")){next();a=new Bin("and",a,cmp());} return a; }
        private Expr cmp(){
            Expr a=add();
            while (true) {
                String o=peekAny("==","!=","<=",">=","<",">","in","not in");
                if(o==null) break; next(o.split(" ").length);
                a=new Bin(o,a,add());
            }
            return a;
        }
        private Expr add(){ Expr a=mul(); while(peek("+")||peek("-")){String o=next();a=new Bin(o,a,mul());} return a; }
        private Expr mul(){ Expr a=unary(); while(peek("*")||peek("/")||peek("//")||peek("%")){String o=next();a=new Bin(o,a,unary());} return a; }
        private Expr unary(){
            if (peek("not")) { next(); return new Unary("not",unary()); }
            if (peek("-")) { next(); return new Unary("-",unary()); }
            if (peek("+")) { next(); return unary(); }
            return power();
        }
        private Expr power(){ Expr a=postfix(); if(peek("**")){next();a=new Bin("**",a,unary());} return a; }
        private Expr postfix(){
            Expr a=atom();
            while (true) {
                if (peek("(")) {
                    next(); List<Expr> args=new ArrayList<Expr>();
                    if (!peek(")")) { do { args.add(expr()); } while (peek(",") && next()!=null); }
                    expect(")"); a=new Call(a,args);
                } else if (peek(".")) {              // 0.134：字符串 / 列表 / 字典方法
                    next(); Tok n=cur();
                    if (n==null || n.k!=T_NAME)
                        throw new PyErr("第 "+line+" 行：. 后面要写方法名");
                    next(); String name=n.t;
                    List<Expr> args=new ArrayList<Expr>();
                    if (peek("(")) {
                        next();
                        if (!peek(")")) { do { args.add(expr()); } while (peek(",") && next()!=null); }
                        expect(")");
                    }
                    a=new MethodCall(a,name,args);
                } else if (peek("[")) {              // 0.134：切片 a[i:j]
                    next();
                    Expr i = peek(":") ? null : or();
                    boolean colon=false;
                    Expr j=null;
                    if (peek(":")) { colon=true; next(); if (!peek("]")) j=or(); }
                    expect("]");
                    a = colon ? (Expr)new Slice(a,i,j) : (Expr)new Index(a,i);
                } else break;
            }
            return a;
        }
        private Expr atom(){
            Tok t=cur(); if(t==null) throw new PyErr("第 "+line+" 行：表达式不完整");
            next();
            if (t.k==T_NUM) return new Lit(t.v);
            if (t.k==T_STR) return new Lit(t.v);
            if (t.k==T_NAME) {
                if (t.t.equals("f")||t.t.equals("F")) {
                    Tok nx=cur();
                    if(nx!=null&&nx.k==T_STR){ next(); return new FStringExpr((String)nx.v,line); }
                }
                if (t.t.equals("lambda")) {
                    List<String> ps=new ArrayList<String>();
                    while(!peek(":")){
                        Tok q=cur();
                        if(q==null||q.k!=T_NAME) throw new PyErr("第 "+line+" 行：lambda 参数写法不对");
                        next(); ps.add(q.t);
                        if(peek(",")){ next(); continue; }
                        break;
                    }
                    expect(":");
                    return new LambdaExpr(ps,expr(),null,line);
                }
                if (t.t.equals("True")) return new Lit(Boolean.TRUE);
                if (t.t.equals("False")) return new Lit(Boolean.FALSE);
                if (t.t.equals("None")) return new Lit(null);
                return new Var(t.t);
            }
            if (t.t.equals("(")) {
                Expr e=or(); expect(")"); return e;
            }
            if (t.t.equals("[")) {
                if (peek("]")) { next(); return new ListLit(new ArrayList<Expr>()); }
                Expr first=expr();
                if (peek("for")) {
                    next(); Tok vn=cur();
                    if(vn==null||vn.k!=T_NAME) throw new PyErr("第 "+line+" 行：推导式 for 后面要写变量名");
                    next(); expect("in");
                    Expr it=or(); Expr cond=null;
                    if(peek("if")){ next(); cond=or(); }
                    expect("]");
                    return new ListComp(first,vn.t,it,cond,line);
                }
                List<Expr> xs=new ArrayList<Expr>(); xs.add(first);
                while (peek(",") && next()!=null) xs.add(expr());
                expect("]"); return new ListLit(xs);
            }
            if (t.t.equals("{")) {                  // 0.134：字典 {k: v, ...}
                List<Expr> ks=new ArrayList<Expr>(), vs=new ArrayList<Expr>();
                if (!peek("}")) {
                    do {
                        ks.add(expr()); expect(":"); vs.add(expr());
                    } while (peek(",") && next()!=null);
                }
                expect("}"); return new DictLit(ks,vs);
            }
            throw new PyErr("第 "+line+" 行：不认识的符号 '"+t.t+"'");
        }

        private Tok cur(){ return tp<ts.size()?ts.get(tp):null; }
        /** 0.134：字符串内容恰好是 ',' / ':' / '(' 时，不能把它当成运算符 token。 */
        private boolean isSym(String x){
            if (x.length()==1) return "()[]{},:.+-*/%=<>!".indexOf(x.charAt(0))>=0;
            return x.equals("**")||x.equals("//")||x.equals("==")||x.equals("!=")
                 ||x.equals("<=")||x.equals(">=");
        }
        private boolean match(Tok t,String x){
            if (t==null || !t.t.equals(x)) return false;
            boolean sym=isSym(x);
            if (sym && t.k!=T_OP) return false;
            if (!sym && Character.isLetter(x.charAt(0)) && t.k!=T_NAME) return false;
            return true;
        }
        private boolean peek(String x){ return match(cur(),x); }
        private String peekAny(String... xs){
            for (String x:xs) {
                String[] parts=x.split(" "); boolean ok=true;
                for (int i=0;i<parts.length;i++) {
                    Tok t=tp+i<ts.size()?ts.get(tp+i):null;
                    if (!match(t,parts[i])) { ok=false; break; }
                }
                if (ok) return x;
            }
            return null;
        }
        private String next(){ Tok t=cur(); if(t!=null) tp++; return t==null?null:t.t; }
        private void next(int n){ tp+=n; }
        private void expect(String x){ if(!peek(x)) throw new PyErr("第 "+line+" 行：这里应该有个 '"+x+"'"); next(); }
    }

    private static final int T_NUM=1,T_STR=2,T_NAME=3,T_OP=4;
    private static final class Tok { final int k; final String t; final Object v; Tok(int k,String t,Object v){this.k=k;this.t=t;this.v=v;} }

    private static List<Tok> lex(String s,int line){
        List<Tok> r=new ArrayList<Tok>(); int i=0;
        String[] ops={"**","//","==","!=","<=",">=","+","-","*","/","%","<",">","=","(",")","[","]","{","}",",",":","."};
        while (i<s.length()) {
            char c=s.charAt(i);
            if (Character.isWhitespace(c)) { i++; continue; }
            if (c=='\''||c=='"') {
                char q=c; i++; StringBuilder b=new StringBuilder(); boolean closed=false;
                while (i<s.length()) {
                    char d=s.charAt(i++);
                    if (d=='\\'&&i<s.length()) {
                        char e=s.charAt(i++);
                        switch(e){case 'n':b.append('\n');break;case 't':b.append('\t');break;
                                  case '\\':b.append('\\');break;case '\'':b.append('\'');break;
                                  case '"':b.append('"');break;default:b.append('\\').append(e);}
                    } else if (d==q) { closed=true; break; }
                    else b.append(d);
                }
                if (!closed) throw new PyErr("第 "+line+" 行：字符串引号没闭合");
                r.add(new Tok(T_STR,b.toString(),b.toString())); continue;
            }
            if (Character.isDigit(c)||(c=='.'&&i+1<s.length()&&Character.isDigit(s.charAt(i+1)))) {
                int st=i; boolean dot=false;
                while (i<s.length()&&(Character.isDigit(s.charAt(i))||(s.charAt(i)=='.'&&!dot))) {
                    if (s.charAt(i)=='.') dot=true; i++;
                }
                String n=s.substring(st,i);
                Object v = dot ? (Object)Double.valueOf(n) : (Object)Long.valueOf(n);
                r.add(new Tok(T_NUM,n,v)); continue;
            }
            if (Character.isLetter(c)||c=='_') {
                int st=i; while(i<s.length()&&(Character.isLetterOrDigit(s.charAt(i))||s.charAt(i)=='_')) i++;
                r.add(new Tok(T_NAME,s.substring(st,i),null)); continue;
            }
            boolean hit=false;
            for (String o:ops) if (s.startsWith(o,i)) { r.add(new Tok(T_OP,o,null)); i+=o.length(); hit=true; break; }
            if (!hit) throw new PyErr("第 "+line+" 行：不认识的字符 '"+c+"'");
        }
        // 把 "not" "in" 合成 "not in" 不必要：cmp() 用 peekAny 多 token 匹配
        return r;
    }

    /* ====================== 执行 / 运算 ====================== */

    private static Object getAt(Object o,Object k,int l){
        if (o instanceof java.util.Map) {
            java.util.Map<?,?> m=(java.util.Map<?,?>)o;
            if(!m.containsKey(k)) throw new PyErr("第 "+l+" 行：字典里没有键 "+str(k));
            return m.get(k);
        }
        if (o instanceof List) {
            int i=((Long)num(k,l)).intValue(); List<?> L=(List<?>)o;
            if(i<0)i+=L.size();
            if(i<0||i>=L.size()) throw new PyErr("第 "+l+" 行：下标越界");
            return L.get(i);
        }
        throw new PyErr("第 "+l+" 行：PyLite 不支持对 "+typeName(o)+" 取下标");
    }
    @SuppressWarnings("unchecked")
    private static void setAt(Object o,Object k,Object v,int l){
        if (o instanceof java.util.Map) { ((java.util.Map<Object,Object>)o).put(k,v); return; }
        if (o instanceof List) {
            int i=((Long)num(k,l)).intValue(); List<Object> L=(List<Object>)o;
            if(i<0)i+=L.size();
            if(i<0||i>=L.size()) throw new PyErr("第 "+l+" 行：下标越界");
            L.set(i,v); return;
        }
        throw new PyErr("第 "+l+" 行：字符串不可改，PyLite 不支持对它赋值");
    }

    private static final class Exec {
        final Env env; final StringBuilder out;
        Exec(Env e,StringBuilder o){env=e;out=o;}
        void runBlock(List<Stmt> b){ for (Stmt s:b) { env.tick(); s.exec(this); } }
    }

    static {
        // 内置函数表在 Env 里按需装载，见 installBuiltins
    }

    private static Object callMethod(Object o,String n,List<Object> a,int l){
        if (o instanceof Module) {
            Module m=(Module)o;
            if(!m.attrs.containsKey(n))
                throw new PyErr("第 "+l+" 行："+m.name+" 里没有 '"+n+"'");
            Object v=m.attrs.get(n);
            if(v instanceof Func && (a.size()>0 || n.indexOf('.')<0))
                return ((Func)v).call(a,l);
            return v;
        }
        if (o instanceof Instance) {
            Instance ins=(Instance)o;
            if(ins.attrs.containsKey(n)){
                Object v=ins.attrs.get(n);
                if(v instanceof Func) return ((Func)v).call(a,l);
                return v;
            }
            throw new PyErr("第 "+l+" 行："+ins.cls+" 实例没有属性 '"+n+"'");
        }
        // 字符串方法（不可变，返回新值）
        if (o instanceof String) {
            String x=(String)o;
            if (n.equals("upper")) { arity(n,a,0,l); return x.toUpperCase(Locale.US); }
            if (n.equals("lower")) { arity(n,a,0,l); return x.toLowerCase(Locale.US); }
            if (n.equals("strip")) { arity(n,a,0,l); return x.trim(); }
            if (n.equals("lstrip")){ arity(n,a,0,l); return x.replaceAll("^\\s+",""); }
            if (n.equals("rstrip")){ arity(n,a,0,l); return x.replaceAll("\\s+$",""); }
            if (n.equals("split")) {
                String sep = a.isEmpty() ? " " : str(a.get(0));
                if (sep.length()==0) throw new PyErr("第 "+l+" 行：split() 的分隔符不能为空");
                List<Object> r=new ArrayList<Object>();
                if (a.isEmpty()) { for(String q:x.trim().split("\\s+")) r.add(q); }
                else { int st=0,p; while((p=x.indexOf(sep,st))>=0){ r.add(x.substring(st,p)); st=p+sep.length(); } r.add(x.substring(st)); }
                return r;
            }
            if (n.equals("join")) { arity(n,a,1,l);
                StringBuilder b=new StringBuilder(); List<Object> v=asList(a.get(0),l);
                for (int i=0;i<v.size();i++){ if(i>0)b.append(x); b.append(str(v.get(i))); }
                return b.toString(); }
            if (n.equals("replace")) { arity(n,a,2,l); return x.replace(str(a.get(0)),str(a.get(1))); }
            if (n.equals("startswith")||n.equals("endswith")) { arity(n,a,1,l);
                return n.equals("startswith") ? x.startsWith(str(a.get(0))) : x.endsWith(str(a.get(0))); }
            if (n.equals("find")) { arity(n,a,1,l); return (long)x.indexOf(str(a.get(0))); }
            if (n.equals("count")) { arity(n,a,1,l);
                String q=str(a.get(0)); int c=0,i=0;
                if(q.length()==0) return (long)(x.length()+1);
                while((i=x.indexOf(q,i))>=0){ c++; i+=q.length(); }
                return (long)c; }
            if (n.equals("isdigit")) { arity(n,a,0,l);
                if (x.length()==0) return false;
                for (char c:x.toCharArray()) if(!Character.isDigit(c)) return false;
                return true; }
            throw new PyErr("第 "+l+" 行：str 没有 ."+n+"() 方法（PyLite 子集）");
        }
        // 列表方法（原地改，真副作用）
        if (o instanceof List) {
            @SuppressWarnings("unchecked") List<Object> v=(List<Object>)o;
            if (n.equals("append")) { arity(n,a,1,l); v.add(a.get(0)); return null; }
            if (n.equals("extend")) { arity(n,a,1,l); v.addAll(asList(a.get(0),l)); return null; }
            if (n.equals("insert")) { arity(n,a,2,l);
                int i=((Long)num(a.get(0),l)).intValue();
                if(i<0)i=0; if(i>v.size())i=v.size(); v.add(i,a.get(1)); return null; }
            if (n.equals("pop")) { if(v.isEmpty()) throw new PyErr("第 "+l+" 行：pop() 空列表");
                int i=a.isEmpty()?v.size()-1:((Long)num(a.get(0),l)).intValue();
                if(i<0)i+=v.size();
                if(i<0||i>=v.size()) throw new PyErr("第 "+l+" 行：pop() 下标越界");
                return v.remove(i); }
            if (n.equals("remove")) { arity(n,a,1,l);
                for(int i=0;i<v.size();i++) if(eq(v.get(i),a.get(0))){ v.remove(i); return null; }
                throw new PyErr("第 "+l+" 行：remove() 列表里没有这个值"); }
            if (n.equals("clear")) { arity(n,a,0,l); v.clear(); return null; }
            if (n.equals("reverse")) { arity(n,a,0,l); Collections.reverse(v); return null; }
            if (n.equals("sort")) { arity(n,a,0,l);
                Collections.sort(v,new java.util.Comparator<Object>(){
                    public int compare(Object x,Object y){
                        if(x instanceof Number&&y instanceof Number)
                            return Double.compare(((Number)x).doubleValue(),((Number)y).doubleValue());
                        return str(x).compareTo(str(y)); }}); return null; }
            if (n.equals("count")) { arity(n,a,1,l); int c=0;
                for(Object q:v) if(eq(q,a.get(0))) c++; return (long)c; }
            if (n.equals("index")) { arity(n,a,1,l);
                for(int i=0;i<v.size();i++) if(eq(v.get(i),a.get(0))) return (long)i;
                throw new PyErr("第 "+l+" 行：index() 列表里没有这个值"); }
            throw new PyErr("第 "+l+" 行：list 没有 ."+n+"() 方法（PyLite 子集）");
        }
        // 字典方法
        if (o instanceof java.util.Map) {
            @SuppressWarnings("unchecked") java.util.Map<Object,Object> m=(java.util.Map<Object,Object>)o;
            if (n.equals("keys")) { arity(n,a,0,l); return new ArrayList<Object>(m.keySet()); }
            if (n.equals("values")){ arity(n,a,0,l); return new ArrayList<Object>(m.values()); }
            if (n.equals("items")) { arity(n,a,0,l);
                List<Object> r=new ArrayList<Object>();
                for (java.util.Map.Entry<Object,Object> en:m.entrySet()){
                    List<Object> pair=new ArrayList<Object>(); pair.add(en.getKey()); pair.add(en.getValue()); r.add(pair);
                } return r; }
            if (n.equals("get")) { if(a.size()<1||a.size()>2) throw new PyErr("第 "+l+" 行：get() 要 1~2 个参数");
                return m.containsKey(a.get(0)) ? m.get(a.get(0)) : (a.size()==2?a.get(1):null); }
            if (n.equals("pop")) { arity(n,a,1,l);
                if(!m.containsKey(a.get(0))) throw new PyErr("第 "+l+" 行：pop() 字典里没有这个键");
                return m.remove(a.get(0)); }
            throw new PyErr("第 "+l+" 行：dict 没有 ."+n+"() 方法（PyLite 子集）");
        }
        throw new PyErr("第 "+l+" 行："+typeName(o)+" 没有 ."+n+"()（PyLite 子集）");
    }
    private static void arity(String n,List<Object> a,int k,int l){
        if (a.size()!=k) throw new PyErr("第 "+l+" 行：."+n+"() 要 "+k+" 个参数，给了 "+a.size()+" 个");
    }

    private static void installBuiltins(Env e) {
        e.funcs.put("print", new Func(){ public Object call(List<Object> a,int l){
            StringBuilder b=new StringBuilder();
            for (int i=0;i<a.size();i++){ if(i>0)b.append(' '); b.append(str(a.get(i))); }
            e.out.append(b).append('\n'); return null; }});
        e.funcs.put("len", new Func(){ public Object call(List<Object> a,int l){
            one(a,"len",l); Object o=a.get(0);
            if(o instanceof List) return (long)((List<?>)o).size();
            if(o instanceof String) return (long)((String)o).length();
            if(o instanceof java.util.Map) return (long)((java.util.Map<?,?>)o).size();
            throw new PyErr("第 "+l+" 行：len() 不支持 "+typeName(o)); }});
        e.funcs.put("range", new Func(){ public Object call(List<Object> a,int l){
            long s=0,e2,v;
            if(a.size()==1){e2=num(a.get(0),l);}
            else if(a.size()==2){s=num(a.get(0),l);e2=num(a.get(1),l);}
            else if(a.size()==3){s=num(a.get(0),l);e2=num(a.get(1),l);long st=num(a.get(2),l);
                if(st==0) throw new PyErr("第 "+l+" 行：range() 步长不能是 0");
                List<Object> r=new ArrayList<Object>();
                for(long x=s; st>0?x<e2:x>e2; x+=st) { r.add(x); if(r.size()>100000) throw new PyErr("第 "+l+" 行：range 太大"); }
                return r;
            } else throw new PyErr("第 "+l+" 行：range() 要 1~3 个参数");
            List<Object> r=new ArrayList<Object>();
            for(long x=s;x<e2;x++){ r.add(x); if(r.size()>100000) throw new PyErr("第 "+l+" 行：range 太大"); }
            return r; }});
        e.funcs.put("str", new Func(){ public Object call(List<Object> a,int l){ one(a,"str",l); return str(a.get(0)); }});
        e.funcs.put("int", new Func(){ public Object call(List<Object> a,int l){ one(a,"int",l); return num(a.get(0),l); }});
        e.funcs.put("float",new Func(){ public Object call(List<Object> a,int l){ one(a,"float",l); return numD(a.get(0),l); }});
        e.funcs.put("abs", new Func(){ public Object call(List<Object> a,int l){ one(a,"abs",l); Object o=a.get(0);
            if(o instanceof Long) return Math.abs((Long)o);
            if(o instanceof Double) return Math.abs((Double)o);
            throw new PyErr("第 "+l+" 行：abs() 要数字"); }});
        e.funcs.put("bool",new Func(){ public Object call(List<Object> a,int l){ one(a,"bool",l); return truth(a.get(0)); }});
        e.funcs.put("type",new Func(){ public Object call(List<Object> a,int l){ one(a,"type",l); return typeName(a.get(0)); }});
        e.funcs.put("round",new Func(){ public Object call(List<Object> a,int l){ one(a,"round",l); return Math.round(numD(a.get(0),l)); }});
        e.funcs.put("min", new Func(){ public Object call(List<Object> a,int l){ return minmax(a,l,true); }});
        e.funcs.put("max", new Func(){ public Object call(List<Object> a,int l){ return minmax(a,l,false); }});
        e.funcs.put("sum", new Func(){ public Object call(List<Object> a,int l){
            one(a,"sum",l); List<Object> v=asList(a.get(0),l);
            double d=0; boolean f=false;
            for(Object o:v){ if(o instanceof Double){f=true;d+=((Double)o);} else d+=num(o,l); }
            return f?(Object)Double.valueOf(d):(Object)Long.valueOf((long)d); }});
        e.funcs.put("list",new Func(){ public Object call(List<Object> a,int l){ one(a,"list",l); return new ArrayList<Object>(asList(a.get(0),l)); }});
        for(final String ex : new String[]{"Exception","ValueError","TypeError","KeyError",
                "IndexError","ZeroDivisionError","RuntimeError","StopIteration","NameError",
                "OSError","AssertionError","AttributeError","FileNotFoundError"}) {
            e.vars.put(ex, new Func(){ public Object call(List<Object> a,int l){
                return a.isEmpty()?ex:(ex+": "+str(a.get(0)));
            }});
        }
        e.funcs.put("abs",new Func(){ public Object call(List<Object> a,int l){ one(a,"abs",l);
            Object o=a.get(0); return o instanceof Double?Double.valueOf(Math.abs(numD(o,l)))
                 :Long.valueOf(Math.abs(num(o,l))); }});
        e.funcs.put("round",new Func(){ public Object call(List<Object> a,int l){ need(a,1,"round",l);
            return Long.valueOf(Math.round(numD(a.get(0),l))); }});
        e.funcs.put("pow",new Func(){ public Object call(List<Object> a,int l){ need(a,2,"pow",l);
            return Double.valueOf(Math.pow(numD(a.get(0),l),numD(a.get(1),l))); }});
        e.funcs.put("bin",new Func(){ public Object call(List<Object> a,int l){ one(a,"bin",l);
            return "0b"+Long.toBinaryString(num(a.get(0),l)); }});
        e.funcs.put("hex",new Func(){ public Object call(List<Object> a,int l){ one(a,"hex",l);
            return "0x"+Long.toHexString(num(a.get(0),l)); }});
        e.funcs.put("ord",new Func(){ public Object call(List<Object> a,int l){ one(a,"ord",l);
            String x=str(a.get(0)); if(x.length()==0) throw new PyErr("第 "+l+" 行：ord() 空字符串");
            return (long)x.charAt(0); }});
        e.funcs.put("chr",new Func(){ public Object call(List<Object> a,int l){ one(a,"chr",l);
            return String.valueOf((char)num(a.get(0),l)); }});
        e.funcs.put("isinstance",new Func(){ public Object call(List<Object> a,int l){ need(a,2,"isinstance",l);
            return Boolean.valueOf(typeName(a.get(0)).equals(str(a.get(1)))); }});
        e.funcs.put("type",new Func(){ public Object call(List<Object> a,int l){ one(a,"type",l);
            return typeName(a.get(0)); }});
        e.funcs.put("map",new Func(){ public Object call(List<Object> a,int l){ need(a,2,"map",l);
            Object f=a.get(0); List<Object> out=new ArrayList<Object>();
            for(Object o:asList(a.get(1),l)){
                if(!(f instanceof Func)) throw new PyErr("第 "+l+" 行：map() 第一个参数要函数");
                List<Object> one=new ArrayList<Object>(); one.add(o);
                out.add(((Func)f).call(one,l));
            } return out; }});
        e.funcs.put("filter",new Func(){ public Object call(List<Object> a,int l){ need(a,2,"filter",l);
            Object f=a.get(0); List<Object> out=new ArrayList<Object>();
            for(Object o:asList(a.get(1),l)){
                if(!(f instanceof Func)) throw new PyErr("第 "+l+" 行：filter() 第一个参数要函数");
                List<Object> one=new ArrayList<Object>(); one.add(o);
                if(truth(((Func)f).call(one,l))) out.add(o);
            } return out; }});
        e.funcs.put("enumerate",new Func(){ public Object call(List<Object> a,int l){
            one(a,"enumerate",l); List<Object> v=asList(a.get(0),l);
            List<Object> r=new ArrayList<Object>();
            for(int i=0;i<v.size();i++){ List<Object> p=new ArrayList<Object>();
                p.add((long)i); p.add(v.get(i)); r.add(p); }
            return r; }});
        e.funcs.put("zip",new Func(){ public Object call(List<Object> a,int l){
            if(a.size()<2) throw new PyErr("第 "+l+" 行：zip() 至少要 2 个序列");
            List<List<Object>> vs=new ArrayList<List<Object>>(); int n=Integer.MAX_VALUE;
            for(Object o:a){ List<Object> v=asList(o,l); vs.add(v); n=Math.min(n,v.size()); }
            List<Object> r=new ArrayList<Object>();
            for(int i=0;i<n;i++){ List<Object> p=new ArrayList<Object>();
                for(List<Object> v:vs) p.add(v.get(i)); r.add(p); }
            return r; }});
        e.funcs.put("any",new Func(){ public Object call(List<Object> a,int l){ one(a,"any",l);
            for(Object o:asList(a.get(0),l)) if(truth(o)) return true; return false; }});
        e.funcs.put("all",new Func(){ public Object call(List<Object> a,int l){ one(a,"all",l);
            for(Object o:asList(a.get(0),l)) if(!truth(o)) return false; return true; }});
        e.funcs.put("reversed",new Func(){ public Object call(List<Object> a,int l){ one(a,"reversed",l);
            List<Object> v=new ArrayList<Object>(asList(a.get(0),l)); Collections.reverse(v); return v; }});
        e.funcs.put("dict",new Func(){ public Object call(List<Object> a,int l){
            if(a.size()>1) throw new PyErr("第 "+l+" 行：dict() 最多 1 个参数");
            java.util.LinkedHashMap<Object,Object> m=new java.util.LinkedHashMap<Object,Object>();
            if(a.size()==1) for(Object o:asList(a.get(0),l)){
                List<Object> p=asList(o,l);
                if(p.size()!=2) throw new PyErr("第 "+l+" 行：dict() 要 [键, 值] 对");
                m.put(p.get(0),p.get(1)); }
            return m; }});
        e.funcs.put("sorted",new Func(){ public Object call(List<Object> a,int l){ one(a,"sorted",l);
            List<Object> v=new ArrayList<Object>(asList(a.get(0),l));
            Collections.sort(v, new java.util.Comparator<Object>(){
                public int compare(Object x,Object y){
                    if(x instanceof Number&&y instanceof Number)
                        return Double.compare(((Number)x).doubleValue(),((Number)y).doubleValue());
                    return str(x).compareTo(str(y));
                }});
            return v; }});
    }

    private static void one(List<Object> a,String n,int l){
        if(a.size()!=1) throw new PyErr("第 "+l+" 行："+n+"() 要 1 个参数，给了 "+a.size()+" 个");
    }
    private static Object minmax(List<Object> a,int l,boolean min){
        List<Object> v = a.size()==1 ? asList(a.get(0),l) : a;
        if(v.isEmpty()) throw new PyErr("第 "+l+" 行："+(min?"min":"max")+"() 序列是空的");
        Object best=v.get(0);
        for(Object o:v){
            int c = (o instanceof Number&&best instanceof Number)
                  ? Double.compare(((Number)o).doubleValue(),((Number)best).doubleValue())
                  : str(o).compareTo(str(best));
            if (min?c<0:c>0) best=o;
        }
        return best;
    }

    @SuppressWarnings("unchecked")
    private static List<Object> asList(Object o,int l){
        if(o instanceof List) return (List<Object>)o;
        if(o instanceof String){ List<Object> r=new ArrayList<Object>();
            for(char c:((String)o).toCharArray()) r.add(String.valueOf(c)); return r; }
        if(o instanceof java.util.Map)
            return new ArrayList<Object>(((java.util.Map<?,?>)o).keySet());
        throw new PyErr("第 "+l+" 行：这里要可迭代对象，拿到的是 "+typeName(o));
    }

    private static Object bin(String op,Object a,Object b,int l){
        switch(op){
            case "+": {
                if(a instanceof String&&b instanceof String) return ((String)a)+((String)b);
                if(a instanceof List&&b instanceof List){ List<Object> r=new ArrayList<Object>((List<Object>)a); r.addAll((List<Object>)b); return r; }
                return num2(op,a,b,l);
            }
            case "-": case "*": if(op.equals("*")&&(a instanceof String||a instanceof List)&&b instanceof Long){
                int n=((Long)b).intValue(); if(n<0||n>10000) throw new PyErr("第 "+l+" 行：重复次数要 0~10000");
                if(a instanceof String){ StringBuilder x=new StringBuilder(); for(int i=0;i<n;i++)x.append((String)a); return x.toString(); }
                List<Object> r=new ArrayList<Object>(); for(int i=0;i<n;i++)r.addAll((List<Object>)a); return r;
            }
            case "/": case "//": case "%": case "**": return num2(op,a,b,l);
            case "==": return eq(a,b);
            case "!=": return !eq(a,b);
            case "<": case "<=": case ">": case ">=": {
                int c = (a instanceof Number&&b instanceof Number)
                      ? Double.compare(((Number)a).doubleValue(),((Number)b).doubleValue())
                      : str(a).compareTo(str(b));
                switch(op){case "<":return c<0;case "<=":return c<=0;case ">":return c>0;default:return c>=0;}
            }
            case "in": {
                if(b instanceof List){ for(Object o:(List<?>)b) if(eq(o,a)) return true; return false; }
                if(b instanceof String) return ((String)b).contains(str(a));
                if(b instanceof java.util.Map) return ((java.util.Map<?,?>)b).containsKey(a);
                throw new PyErr("第 "+l+" 行：in 右边要列表 / 字符串 / 字典");
            }
            case "not in": { Object v=bin("in",a,b,l); return !truth(v); }
        }
        throw new PyErr("第 "+l+" 行：PyLite 不支持运算符 '"+op+"'");
    }

    private static Object num2(String op,Object a,Object b,int l){
        boolean f = a instanceof Double||b instanceof Double||op.equals("/");
        double x=numD(a,l), y=numD(b,l);
        switch(op){
            case "+": return f?(Object)Double.valueOf(x+y):(Object)Long.valueOf((long)(x+y));
            case "-": return f?(Object)Double.valueOf(x-y):(Object)Long.valueOf((long)(x-y));
            case "*": return f?(Object)Double.valueOf(x*y):(Object)Long.valueOf((long)(x*y));
            case "/": if(y==0) throw new PyErr("第 "+l+" 行：除以 0"); return Double.valueOf(x/y);
            case "//": if(y==0) throw new PyErr("第 "+l+" 行：整除除以 0"); return Long.valueOf((long)Math.floor(x/y));
            case "%": if(y==0) throw new PyErr("第 "+l+" 行：取模除以 0");
                      return f?(Object)Double.valueOf(x%y):(Object)Long.valueOf((long)(x%y));
            case "**": return Math.pow(x,y);
        }
        throw new PyErr("第 "+l+" 行：不支持的算术 '"+op+"'");
    }
    private static Object neg(Object v,int l){
        if(v instanceof Long) return -((Long)v);
        if(v instanceof Double) return -((Double)v);
        throw new PyErr("第 "+l+" 行：负号只能用在数字上");
    }
    private static long num(Object o,int l){
        if(o instanceof Long) return (Long)o;
        if(o instanceof Double) return ((Double)o).longValue();
        if(o instanceof Boolean) return ((Boolean)o)?1L:0L;
        if(o instanceof String) try { return Long.valueOf(((String)o).trim()); }
            catch(Exception e){ throw new PyErr("第 "+l+" 行：'"+o+"' 不是整数"); }
        throw new PyErr("第 "+l+" 行：这里要数字，拿到 "+typeName(o));
    }
    private static double numD(Object o,int l){
        if(o instanceof Number) return ((Number)o).doubleValue();
        if(o instanceof Boolean) return ((Boolean)o)?1:0;
        if(o instanceof String) try { return Double.valueOf(((String)o).trim()); }
            catch(Exception e){ throw new PyErr("第 "+l+" 行：'"+o+"' 不是数字"); }
        throw new PyErr("第 "+l+" 行：这里要数字，拿到 "+typeName(o));
    }
    private static boolean eq(Object a,Object b){
        if(a==null||b==null) return a==b;
        if(a instanceof Number&&b instanceof Number)
            return Double.compare(((Number)a).doubleValue(),((Number)b).doubleValue())==0;
        return a.equals(b);
    }
    private static boolean truth(Object o){
        if(o==null) return false;
        if(o instanceof Boolean) return (Boolean)o;
        if(o instanceof Number) return ((Number)o).doubleValue()!=0;
        if(o instanceof String) return ((String)o).length()>0;
        if(o instanceof List) return !((List<?>)o).isEmpty();
        if(o instanceof java.util.Map) return !((java.util.Map<?,?>)o).isEmpty();
        return true;
    }
    private static String str(Object o){
        if(o==null) return "None";
        if(o instanceof Boolean) return ((Boolean)o)?"True":"False";
        if(o instanceof Double){ double d=(Double)o; if(d==Math.rint(d)&&Math.abs(d)<1e15) return String.valueOf((long)d); }
        if(o instanceof List){ StringBuilder b=new StringBuilder("[");
            List<?> L=(List<?>)o;
            for(int i=0;i<L.size();i++){ if(i>0)b.append(", "); Object x=L.get(i);
                b.append(x instanceof String?"'"+x+"'":str(x)); }
            return b.append(']').toString(); }
        if(o instanceof java.util.Map){ StringBuilder b=new StringBuilder("{");
            boolean first=true;
            for(java.util.Map.Entry<?,?> en:((java.util.Map<?,?>)o).entrySet()){
                if(!first)b.append(", "); first=false;
                Object k=en.getKey(); b.append(k instanceof String?"'"+k+"'":str(k)).append(": ");
                Object v=en.getValue(); b.append(v instanceof String?"'"+v+"'":str(v));
            }
            return b.append('}').toString(); }
        return String.valueOf(o);
    }
    private static String typeName(Object o){
        if(o==null) return "NoneType";
        if(o instanceof Boolean) return "bool";
        if(o instanceof Long) return "int";
        if(o instanceof Double) return "float";
        if(o instanceof String) return "str";
        if(o instanceof List) return "list";
        if(o instanceof Module) return "module";
        if(o instanceof Instance) return "instance";
        if(o instanceof java.util.Map) return "dict";
        if(o instanceof Func) return "function";
        return o.getClass().getSimpleName().toLowerCase(Locale.US);
    }

    /** 让 Env 在构造时自动装内置（改构造点即可，避免静态块互相引用）。 */
    private static Env newEnv(StringBuilder out){
        Env e=new Env(out); installBuiltins(e); return e;
    }
}
