import com.wanweiju.browser.*;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.zip.*;

/** 0.145：网页上传从根上修 —— 原生 onShowFileChooser / 撤菜单 / 桥下线 / 上传页不翻译。 */
public class Test148 {
    static int pass=0, fail=0;
    static void ok(String n,boolean v){ System.out.println((v?"  ✓ ":"  ✗ ")+n); if(v)pass++;else fail++; }
    static final String APP="/data/workspace/app/java/com/wanweiju/browser/";
    static final String WS="/data/workspace/";
    static String read(String p)throws Exception{return new String(Files.readAllBytes(Paths.get(p)),"UTF-8");}
    static boolean has(String s,String... x){ for(String k:x) if(!s.contains(k)) return false; return true; }

    public static void main(String[] a) throws Exception {
        String ma=read(APP+"MainActivity.java"), gh=read(APP+"GitHubHelper.java"),
               tg=read(APP+"TranslateGate.java"), sp=read(APP+"SitePerms.java"),
               cl=read(APP+"Changelog.java"), mf=read(WS+"app/AndroidManifest.xml"),
               rb=read(WS+"_t77/rebuild_fast.py");

        System.out.println("=== 1. 编译期桩 + 真回调描述符 ===");
        ok("桩源码/桩 class 都在、且不在 app 源码目录",
             Files.exists(Paths.get(WS+"_t145/stubsrc/android/webkit/WebChromeClient$FileChooserParams.java"))
          && Files.exists(Paths.get(WS+"_t145/stubcls/android/webkit/WebChromeClient$FileChooserParams.class"))
          && !Files.exists(Paths.get(APP+"WebChromeClient$FileChooserParams.java")));
        // 找到含 onShowFileChooser 的匿名类并核对描述符
        String desc=""; boolean found=false;
        for(File f:new File(WS+"_t77/classes/com/wanweiju/browser").listFiles()){
            if(!f.getName().startsWith("MainActivity$")||!f.getName().endsWith(".class")) continue;
            byte[] b=Files.readAllBytes(f.toPath());
            if(new String(b,StandardCharsets.ISO_8859_1).contains("onShowFileChooser")){
                found=true;
                desc=new String(b,StandardCharsets.ISO_8859_1);
            }
        }
        ok("编译产物里有 onShowFileChooser", found);
        ok("方法描述符与 framework 完全一致",
             has(desc,"(Landroid/webkit/WebView;Landroid/webkit/ValueCallback;Landroid/webkit/WebChromeClient$FileChooserParams;)Z"));
        ok("MainActivity 里不加 @Override（编译期父类没有该方法）",
             has(ma,"public boolean onShowFileChooser(WebView view,","android.webkit.WebChromeClient$FileChooserParams params")
          && !ma.contains("@Override public boolean onShowFileChooser"));
        ok("D8 --lib 指向含桩副本、桩不进 dex 源码目录",
             has(rb,"_t145/android_full.jar","桩只进 --lib，绝不打进 dex"));
        try(ZipFile z=new ZipFile(WS+"_t145/android_full.jar")){
            ok("D8 lib 副本确实含桩", z.getEntry("android/webkit/WebChromeClient$FileChooserParams.class")!=null);
        }

        System.out.println("\n=== 2. 回调链路（弹选择器 → 回传 Uri[] → 取消收尾）===");
        ok("字段 + 请求码齐", has(ma,"REQ_WEB_FILE_NATIVE = 7746","android.webkit.ValueCallback<android.net.Uri[]> webFileCb"));
        ok("站点权限 FILE 仍守门、默认 ON",
             has(ma,"SitePerms.FILE) == SitePerms.OFF") && SitePerms.defaultOf(SitePerms.FILE)==SitePerms.ON);
        ok("ACTION_GET_CONTENT / CATEGORY_OPENABLE / 多选 / accept 类型",
             has(ma,"ACTION_GET_CONTENT","CATEGORY_OPENABLE","android.intent.extra.ALLOW_MULTIPLE",
                    "params.getAcceptTypes()","Intent.createChooser"));
        ok("onActivityResult 用 ClipData 收集 Uri[] 交还 WebView",
             has(ma,"if (req == REQ_WEB_FILE_NATIVE)","data.getClipData()","cd.getItemAt(i).getUri()",
                    "webFileCb.onReceiveValue(out)"));
        ok("取消 / 异常一律 onReceiveValue(null)，不会卡死 file input",
             has(ma,"webFileCb.onReceiveValue(null)") && ma.indexOf("onReceiveValue(null)",ma.indexOf("if (req == REQ_WEB_FILE_NATIVE)"))>0);
        ok("原生回调不走 onPageFinished，不受 hotSafe / pure / noInject 影响",
             ma.indexOf("public boolean onShowFileChooser")<ma.indexOf("public void onPageFinished(final WebView view"));

        System.out.println("\n=== 3. 0.144 桥下线 + 菜单新增项撤掉 ===");
        ok("webUploadBridgeJs 从 GitHubHelper 整段删除",
             !gh.contains("webUploadBridgeJs") && !ma.contains("GitHubHelper.webUploadBridgeJs()"));
        ok("0.48 助手专用 fileBridgeJs 保留（不误删历史链路）", has(gh,"public static String fileBridgeJs()"));
        ok("菜单无 67 / 68 两个新增项",
             !has(ma,"acts.add(67)","acts.add(68)","case 67:","case 68:","🌐 GitHub 网页上传","⬆ GitHub 令牌直连"));
        ok("轻加载页直达按钮也撤了", !ma.contains("⬆ 上传文件到 GitHub（令牌直连 / 免令牌网页）"));
        ok("菜单仍是 0.142 的既有结构（黑白名单 65/66、爬虫 64 都在）",
             has(ma,"acts.add(64)","acts.add(65)","acts.add(66)","case 64:","case 65:","case 66:"));
        ok("hotSafe early return 仍在（但已与上传解耦）",
             has(ma,"if (hotSafe) {","status.setVisibility(View.GONE);\n                            return;"));
        ok("令牌直连代码保留但不从菜单暴露", has(ma,"private void tokenDialog()") && !ma.contains("acts.add(67)"));

        System.out.println("\n=== 4. 上传页保留原文（翻译不改写 file input / label）===");
        ok("uploadPage 真跑：github.com 上传/新建页命中",
             TranslateGate.uploadPage("https://github.com/123gly123/wwk-browser-app/upload/main")
          && TranslateGate.uploadPage("https://www.github.com/o/r/new/main")
          && TranslateGate.uploadPage("https://github.com/o/r/upload"));
        ok("uploadPage 真跑：普通 GitHub 页 / 别的站不误伤",
             !TranslateGate.uploadPage("https://github.com/123gly123/wwk-browser-app")
          && !TranslateGate.uploadPage("https://gitlab.com/o/r/upload/main")
          && !TranslateGate.uploadPage("https://pages.github.com/upload/x")
          && !TranslateGate.uploadPage(null));
        TranslateGate.master=true;
        ok("allow() 对上传页返回 false、对普通页仍按总闸",
             !TranslateGate.allow("https://github.com/o/r/upload/main")
          && TranslateGate.allow("https://example.com/a"));
        TranslateGate.master=false;
        ok("总闸关时全局不翻（0.138 不回归）", !TranslateGate.allow("https://example.com/a"));
        TranslateGate.master=true;
        TranslateGate.add("github.com");
        ok("作者自填白名单仍生效、内置规则不落盘",
             !TranslateGate.allow("https://github.com/")
          && !TranslateGate.serialize().contains("uploadPage")
          && has(TranslateGate.note(),"不写进作者自填的白名单"));
        TranslateGate.clear();
        ok("reason 写明上传页原因", has(TranslateGate.reason("https://github.com/o/r/upload/main"),"内置保留原文"));

        System.out.println("\n=== 5. 不回归 / 口径 ===");
        ok("Manifest 145、Changelog 0.145 唯一", has(mf,"versionCode=\"145\"","versionName=\"0.145\"")
             && cl.indexOf("{ \"0.145\", CURRENT_TIME")>0
             && cl.indexOf("{ \"0.145\", CURRENT_TIME")==cl.lastIndexOf("{ \"0.145\", CURRENT_TIME"));
        ok("0.143 令牌直连 / 0.142 合并 / 0.141 ZIP / 0.139 爬虫不回归",
             has(cl,"{ \"0.143\", CURRENT_TIME","{ \"0.142\", CURRENT_TIME","{ \"0.141\", CURRENT_TIME")
          && GitHubUpload.validate("","o","r","index.html",10)!=null
          && GitHubSpider.classify("123gly123:wwk-browser-app")==GitHubSpider.MODE_REPO_PAGE
          && has(ZipToTxt.note(),"一个条目都不丢") && WebBlack.blocked("https://a.xxx/x"));
        ok("0.144 的分段回灌常量仍在（助手链路用）",
             GitHubUpload.WEB_MAX_BYTES==25L*1024*1024 && GitHubUpload.CHUNK==256*1024
          && GitHubUpload.MAX_BYTES==2L*1024*1024 && has(ma,"readPickedLarge("));
        ok("交付物写「作者」口径、不出现对话式指代",
             !has(read(APP+"GitHubUpload.java"),"你修过","我这边") && has(cl,"按作者给的标准"));
        ok("如实边界写进日志：API 21+ / 不进 dex / 沙盒 403 / 没真机",
             has(cl,"API 21+","不进 dex","403","没假装联网上传成功"));

        System.out.println("\n=== Test148: "+pass+" 通过 / "+fail+" 失败 ===");
        if(fail>0) System.exit(1);
    }
}
