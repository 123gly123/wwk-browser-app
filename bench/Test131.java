import com.wanweiju.browser.*;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.Arrays;

/** 0.126：本地 HTML 预览换真内核（JS 全开）+ JS 自检闭环，JVM 真跑 + 静态接入点核查。 */
public class Test131 {
    static int pass=0, fail=0;
    static void ok(String n, boolean v){ System.out.println((v?"  ✓ ":"  ✗ ")+n); if(v)pass++;else fail++; }
    static String read(String p) throws Exception {
        return new String(Files.readAllBytes(Paths.get(p)), StandardCharsets.UTF_8);
    }
    static boolean has(String s,String... x){ for(String k:x) if(!s.contains(k)) return false; return true; }
    static final String WS="/data/workspace/";
    static final String APP=WS+"app/java/com/wanweiju/browser/";

    public static void main(String[] a) throws Exception {
        System.out.println("=== 1. 真因物证：旧预览确实剥掉 script ===");
        String demo="<html><body><button id='b' onclick='go()'>点我</button>"
                  + "<script>function go(){alert(1)}</script><style>p{color:red}</style></body></html>";
        String stripped=HtmlPreview.preStrip(demo);
        ok("preStrip 把 <script> 及其内容整段剥掉",
                !stripped.contains("<script") && !stripped.contains("function go"));
        ok("按钮标签还在，但只剩静态属性（没有执行环境）",
                stripped.contains("<button") && stripped.contains("onclick"));
        ok("style 保留（旧渲染器只做静态 CSS 级联）", stripped.contains("color:red"));
        String wwk=read(APP+"WwkViewRenderer.java");
        ok("旧渲染器 inflate 的是 Android 原生 View，不是 WebView",
                has(wwk,"inflate","WwkScript.Env") && !wwk.contains("setJavaScriptEnabled(true)"));

        System.out.println("\n=== 2. 默认预览换成真 WebView ===");
        String vw=read(APP+"ViewerActivity.java");
        ok("renderHtml 默认分支调 realPreview，WWK 只留给 forceWwk",
                has(vw,"if (!forceWwk && mode == HtmlPreview.MODE_WWK)","realPreview(html, base);",
                        "final String safe = HtmlPreview.preStrip(html)")
             && vw.indexOf("realPreview(html, base);") < vw.indexOf("HtmlPreview.preStrip"));
        ok("realPreview 里 JS / DOM / file / 新窗口全开（逐条 trySet）",
                has(vw,"setJavaScriptEnabled(true)","setDomStorageEnabled(true)",
                        "setAllowFileAccess(true)","setAllowFileAccessFromFileURLs(true)",
                        "setJavaScriptCanOpenWindowsAutomatically(true)"));
        ok("整份原文件 loadUrl(Uri.fromFile)，不再 preStrip / 不再只读 160KB 截断",
                has(vw,"w.loadUrl(Uri.fromFile(f).toString())","loadDataWithBaseURL(base, html")
             && vw.indexOf("realPreview(html, base); return;") < vw.indexOf("HtmlPreview.preStrip"));
        ok("WebView 在 clear / onDestroy 销毁，不泄漏",
                vw.contains("htmlWv.destroy()") && vw.contains("htmlWv = null"));
        ok("预览页顶部常驻说明写明旧版会剥 script",
                has(vw,"浏览器内核预览 · JS 全开","会剥掉 <script>","按钮全点不动"));
        ok("文本兜底如实写明「不执行 script、点不动是正常的」",
                has(vw,"当前是静态 / 文本预览：不执行 <script>","按钮点不动是正常的","▶ 运行 JS"));
        ok("「仍要试真 UI」改名为「试轻量静态 UI（不跑 JS）」",
                vw.contains("试轻量静态 UI（不跑 JS）") && !vw.contains("仍要试真 UI"));

        System.out.println("\n=== 3. 真内核诊断页：JS 全开 + 错误回传 ===");
        String hr=read(APP+"HtmlRuntimeActivity.java");
        ok("HtmlRuntimeActivity 逐条放开 JS / DOM / file / 新窗口",
                has(hr,"setJavaScriptEnabled(true)","setDomStorageEnabled(true)",
                        "setAllowUniversalAccessFromFileURLs(true)","setJavaScriptCanOpenWindowsAutomatically(true)"));
        ok("错误钩子装在 onPageStarted（尽量抓到加载期异常）",
                has(hr,"onPageStarted(WebView view, String url","inject(view, hookJs())"));
        ok("钩子覆盖 window.onerror / console.error → WWJDiag.report",
                has(HtmlRuntimeActivity.hookJs(),"window.onerror","console.error","WWJDiag.report"));
        ok("桥把错误显示成清单、可复制、有上限",
                has(hr,"class Diag","report(String msg)","MAX_LOGS","copyLogs()"));
        ok("加载整份原文件（Uri.fromFile），不截断",
                hr.contains("wv.loadUrl(Uri.fromFile(new File(path)).toString())"));
        ok("如实写明极早脚本异常可能漏捕、不接管 blob 下载",
                has(hr,"onPageStarted","不接管 blob","ROM"));

        System.out.println("\n=== 4. 钩子 / 自检脚本语法真验（node --check）===");
        String hook=HtmlRuntimeActivity.hookJs();
        String html=HtmlRuntimeActivity.selfTestHtml();
        int i=html.indexOf("<script>"), j=html.indexOf("</script>", i);
        String body=html.substring(i+8,j);
        ok("钩子 JS node --check 通过", nodeCheck("/tmp/wwj126_hook.js",hook));
        ok("自检页内联 JS node --check 通过", nodeCheck("/tmp/wwj126_selftest.js",body));
        ok("自检页四种事件路径齐全",
                has(html,"id='a'","id='b'","id='c'","id='e'",
                        "addEventListener('click'","onclick=\"hit('onclick')\"",
                        "setTimeout(function","throw new Error"));
        ok("自检页顶部「JS 已执行」由脚本自己写入（没跑就不变）",
                has(html,"id='v'","⏳ 这行一直不变 = JS 没执行","✅ JS 已执行"));
        ok("自检页写成本地文件再 file:// 加载，与真实文件同一条路径",
                has(hr,"js_selftest.html","Uri.fromFile(f).toString()"));

        System.out.println("\n=== 5. 四处入口 + Manifest ===");
        String ma=read(APP+"MainActivity.java"), fa=read(APP+"FileActivity.java");
        String mf=read(WS+"app/AndroidManifest.xml");
        ok("文件预览工具行两个入口都在",
                has(vw,"▶ 运行 JS（真内核 · 带错误清单）","🔍 JS 自检（按钮点不点得动）",
                        "HtmlRuntimeActivity.EXTRA_PATH","HtmlRuntimeActivity.EXTRA_SELFTEST"));
        ok("打开文件页有 JS 自检按钮", has(fa,"🧪 JS 自检 / 真内核诊断","EXTRA_SELFTEST"));
        ok("主菜单 case 61 独立 add（不动 rawItems 映射）",
                has(ma,"acts.add(61)","case 61:","真内核 JS 诊断独立 add"));
        ok("Manifest 126 且注册 HtmlRuntimeActivity",
                mf.contains("versionCode=\"126\"") && mf.contains("versionName=\"0.126\"")
             && mf.contains("android:name=\".HtmlRuntimeActivity\""));

        System.out.println("\n=== 6. 相邻版本没被误伤 ===");
        ok("0.125 代码搜索 / 语法检查三个类仍在本版交付",
                new File(APP+"CodeLint.java").exists()
             && new File(APP+"CodeSearch.java").exists()
             && new File(APP+"CodeSearchActivity.java").exists()
             && new File(WS+"_t134/Test130.java").exists());
        ok("0.124 已下线的 0.123 三个类仍不存在",
                !new File(APP+"ColorGrid.java").exists()
             && !new File(APP+"FrameSeq.java").exists()
             && !new File(APP+"PixelActivity.java").exists());
        String sf=read(APP+"SourceFlat.java");
        ok("SourceFlat 仍是 0.124 口径、无图片色号分支",
                has(sf,"0.124 已撤回","如实跳过") && !sf.contains("ImageDecoder"));

        System.out.println("\n=== 7. 文案与日志口径 ===");
        String rd=read(WS+"README.md"), site=read(WS+"_t71/site_clean.html");
        String cl=read(APP+"Changelog.java");
        ok("README 有 0.126 章节、保留 0.125 代码搜索章节",
                has(rd,"versionCode 126","## 0.126 · 本地 HTML 预览换成真 WebView","## 0.125 · 打开文件里贴代码"));
        ok("官网有 0.126 卡片、保留 0.125 卡片",
                has(site,"（v0.126）","（v0.125）","真内核","node --check","真 WebView"));
        ok("日志 126 版、版本唯一（只有一个 0.126 条目）",
                cl.contains("return \"0.126\"") && cl.contains("{ \"0.126\", CURRENT_TIME")
             && cl.contains("{ \"0.125\", CURRENT_TIME")
             && cl.indexOf("{ \"0.126\", CURRENT_TIME")==cl.lastIndexOf("{ \"0.126\", CURRENT_TIME"));
        ok("日志写明真因是预览链路选错、不是用户 JS 写错",
                has(cl,"不是 JS 写错","preStrip","压根点不动任何按钮","共 126 版"));

        System.out.println("\n=== Test131: "+pass+" 通过 / "+fail+" 失败 ===");
        if(fail>0) System.exit(1);
    }

    /** 把 JS 写临时文件，用 node --check 真验语法（0.110 少一个 } 静默失效的教训）。 */
    static boolean nodeCheck(String path, String js) {
        try {
            Files.write(Paths.get(path), js.getBytes(StandardCharsets.UTF_8));
            Process p = new ProcessBuilder("node","--check",path)
                    .redirectErrorStream(true).start();
            java.io.ByteArrayOutputStream bo=new java.io.ByteArrayOutputStream();
            byte[] b=new byte[4096]; int n;
            while((n=p.getInputStream().read(b))>0) bo.write(b,0,n);
            int rc=p.waitFor();
            if(rc!=0) System.out.println("    node 说："+new String(bo.toByteArray(),StandardCharsets.UTF_8).trim());
            return rc==0;
        } catch (Throwable e) { return false; }
    }
}
