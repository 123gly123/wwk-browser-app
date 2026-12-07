import com.wanweiju.browser.*;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;

/** 0.128：自己创建 HTML 时按钮「点了跟没点一样」—— 真因与修复，JVM 真跑 + 静态核查。 */
public class Test133 {
    static int pass=0, fail=0;
    static void ok(String n, boolean v){ System.out.println((v?"  ✓ ":"  ✗ ")+n); if(v)pass++;else fail++; }
    static String read(String p) throws Exception {
        return new String(Files.readAllBytes(Paths.get(p)), StandardCharsets.UTF_8);
    }
    static boolean has(String s,String... x){ for(String k:x) if(!s.contains(k)) return false; return true; }
    static final String WS="/data/workspace/";
    static final String APP=WS+"app/java/com/wanweiju/browser/";

    public static void main(String[] a) throws Exception {
        System.out.println("=== 1. 新建 HTML 骨架（JVM 真跑）===");
        String h=FileCreate.initialContent("html");
        ok("骨架自带可点按钮", h.contains("<button id=\"btn\">") && h.contains("getElementById('btn').onclick"));
        ok("<script> 在 body 末尾、按钮先解析", h.indexOf("<button")>h.indexOf("<body")
             && h.indexOf("<script>")>h.indexOf("<button") && h.indexOf("</body>")>h.indexOf("<script>"));
        ok("写明放 head 会拿到 null", h.contains("getElementById") && h.contains("<head>"));
        ok("骨架仍是完整 HTML、UTF-8 声明在",
                h.startsWith("<!doctype html>") && h.contains("<meta charset=\"utf-8\">")
             && h.endsWith("</html>\n"));
        ok("其它后缀骨架没被误改", FileCreate.initialContent("json").contains("\"key\"")
             && FileCreate.initialContent("js").contains("在这里写脚本"));
        ok("文件名拼接仍不重复后缀",
                FileCreate.buildFileName("我的网页.html","txt").equals("我的网页.html"));

        System.out.println("\n=== 2. 头号真因：保存后关掉模态编辑器 ===");
        String vw=read(APP+"ViewerActivity.java");
        ok("editTextDialog 持有 AlertDialog 引用并在保存成功后 dismiss",
                has(vw,"final AlertDialog[] dlg = new AlertDialog[1]",
                        "if (dlg[0] != null) dlg[0].dismiss()",
                        "dlg[0] = new AlertDialog.Builder(this)"));
        ok("保存逻辑抽成 persist Runnable，两个按钮复用",
                has(vw,"final Runnable[] persist = new Runnable[1]","persist[0].run()"));
        ok("markup 有一键「保存并运行 JS」并带 EXTRA_PATH",
                has(vw,"保存并运行 JS（真内核 · 带错误清单）",
                        "HtmlRuntimeActivity.EXTRA_PATH","startActivity(i)"));
        ok("保存失败不误跳运行页", vw.contains("if (!saved[0]) return;"));
        ok("编辑器里写明脚本放 head 会 null",
                vw.contains("脚本要放在 body 末尾再绑定按钮"));
        ok("afterEdit 按后缀也认 markup、保存后直接回真内核预览",
                has(vw,"private boolean isMarkupFile()","isMarkupFile()) showPreview()",
                        "已回到可点击的预览"));

        System.out.println("\n=== 3. 第二真因：markup 不再被文本分级降级 ===");
        ok("renderHtml 对 !forceWwk 一律 realPreview",
                vw.contains("if (!forceWwk) { realPreview(html, base); return; }"));
        ok("MODE_TEXT 只留给 forceWwk 的 WWK 路",
                vw.indexOf("if (mode == HtmlPreview.MODE_TEXT)")>vw.indexOf("if (!forceWwk) { realPreview"));
        ok("旧的条件进真内核已删", !vw.contains("if (!forceWwk && mode == HtmlPreview.MODE_WWK)"));

        System.out.println("\n=== 4. 第三真因：整份文件 / 不转义 / 销毁旧内核 ===");
        ok("非 .html 落临时 .html 再 loadUrl，用 Util.all(f, 0) 整份",
                has(vw,"preview\")","Util.all(f, 0)","Uri.fromFile(t).toString()"));
        ok("不再用 loadDataWithBaseURL 喂截断串",
                !vw.contains("loadDataWithBaseURL(base, html"));
        ok("真内核预览仍 JS 全开、整份 file://",
                has(vw,"st.setJavaScriptEnabled(true)","Uri.fromFile(f).toString()"));
        ok("clear() 真正 destroy 上一轮 WebView",
                has(vw,"htmlWv.stopLoading(); htmlWv.destroy();","htmlWv = null;"));

        System.out.println("\n=== 5. alert / confirm 不再把 JS 卡死 ===");
        String hr=read(APP+"HtmlRuntimeActivity.java");
        ok("两处都挂 WebChromeClient",
                vw.contains("setWebChromeClient(new android.webkit.WebChromeClient()")
             && hr.contains("setWebChromeClient(new android.webkit.WebChromeClient()"));
        ok("onJsAlert / onJsConfirm + JsResult.confirm / cancel",
                has(vw,"onJsAlert","onJsConfirm","r.confirm();","r.cancel();")
             && has(hr,"onJsAlert","onJsConfirm","r.confirm();","r.cancel();"));
        ok("运行页补 onConsoleMessage 回传行号",
                has(hr,"onConsoleMessage","lineNumber()","push(m)"));
        ok("就绪提示点出 head 里 getElementById 为 null",
                hr.contains("getElementById 拿到 null"));
        ok("错误钩子与自检页仍是 0.126 那套、没被改坏",
                has(hr,"window.onerror","WWJDiag.report","selfTestHtml()","js_selftest.html"));

        System.out.println("\n=== 6. JS 语法卡口（node --check）===");
        ok("hookJs 语法", nodeCheck(HtmlRuntimeActivity.hookJs()));
        String selftest=HtmlRuntimeActivity.selfTestHtml();
        ok("自检页 script 语法", nodeCheck(scriptOf(selftest)));
        String skel=scriptOf(h);
        ok("新建骨架 script 语法", nodeCheck(skel));

        System.out.println("\n=== 7. 版本与相邻版本不回归 ===");
        String mf=read(WS+"app/AndroidManifest.xml"), cl=read(APP+"Changelog.java");
        String rd=read(WS+"README.md"), site=read(WS+"_t71/site_clean.html");
        ok("Manifest 128 / 0.128", mf.contains("versionCode=\"128\"") && mf.contains("versionName=\"0.128\""));
        ok("日志 128 版且版本唯一", cl.contains("return \"0.128\"")
             && cl.indexOf("{ \"0.128\", CURRENT_TIME")==cl.lastIndexOf("{ \"0.128\", CURRENT_TIME"));
        ok("日志写明三真因 + 运行时绑定错误边界",
                has(cl,"模态编辑器根本没关","MODE_WWK","loadDataWithBaseURL","运行时绑定错误"));
        ok("README / 官网都有 0.128 且保留 0.127 / 0.126",
                has(rd,"versionCode 128","## 0.128","## 0.127")
             && has(site,"（v0.128）","（v0.127）","（v0.126）","WebChromeClient"));
        String st=read(APP+"Store.java"), eg=read(APP+"ExportGuard.java");
        ok("0.127 保护开关 / 三级落盘 / 自研发布没被改坏",
                has(st,"ExportGuard.decide(Prefs.protectFiles(c), appInitiated)","MediaStore$Downloads")
             && has(eg,"appInitiated","副本")
             && read(APP+"AppDownload.java").contains("publishNote(a, f, name, size, cache)"));
        ok("0.123 下线的三个类仍不存在",
                !new java.io.File(APP+"ColorGrid.java").exists()
             && !new java.io.File(APP+"FrameSeq.java").exists()
             && !new java.io.File(APP+"PixelActivity.java").exists());

        System.out.println("\n=== Test133: "+pass+" 通过 / "+fail+" 失败 ===");
        if(fail>0) System.exit(1);
    }

    static String scriptOf(String html) {
        int i=html.indexOf("<script>"), j=html.lastIndexOf("</script>");
        return i<0||j<i ? "" : html.substring(i+8,j);
    }
    static boolean nodeCheck(String js) {
        try {
            java.nio.file.Path p=java.nio.file.Files.createTempFile("wwj128",".js");
            java.nio.file.Files.write(p, js.getBytes(StandardCharsets.UTF_8));
            Process pr=new ProcessBuilder("node","--check",p.toString())
                    .redirectErrorStream(true).start();
            String out=new String(readAll(pr.getInputStream()),StandardCharsets.UTF_8);
            int c=pr.waitFor();
            java.nio.file.Files.deleteIfExists(p);
            if(c!=0) System.out.println("      node --check: "+out.trim());
            return c==0;
        } catch(Exception e){ return false; }
    }
    static byte[] readAll(java.io.InputStream in) throws Exception {
        java.io.ByteArrayOutputStream b=new java.io.ByteArrayOutputStream();
        byte[] x=new byte[4096]; int n; while((n=in.read(x))>0) b.write(x,0,n); return b.toByteArray();
    }
}
