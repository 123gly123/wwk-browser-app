import com.wanweiju.browser.*;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;

/** 0.127：保护开关作用域拨正 + 自研加速落系统下载，JVM 真跑 + 静态接入点核查。 */
public class Test132 {
    static int pass=0, fail=0;
    static void ok(String n, boolean v){ System.out.println((v?"  ✓ ":"  ✗ ")+n); if(v)pass++;else fail++; }
    static String read(String p) throws Exception {
        return new String(Files.readAllBytes(Paths.get(p)), StandardCharsets.UTF_8);
    }
    static boolean has(String s,String... x){ for(String k:x) if(!s.contains(k)) return false; return true; }
    static final String WS="/data/workspace/";
    static final String APP=WS+"app/java/com/wanweiju/browser/";

    public static void main(String[] a) throws Exception {
        System.out.println("=== 1. ExportGuard 四种组合（纯逻辑 JVM 真跑）===");
        ok("保护开 + 本 App 自己发起 → 放行（用户改完 ZIP 存得了）",
                ExportGuard.decide(true, true).allowed);
        ok("放行理由写明「不是第三方改写 / 私有原件不动」",
                has(ExportGuard.decide(true, true).reason,"本 App 自己发起","副本","私有原件"));
        ok("保护开 + 非本 App 发起 → 仍拦下",
                !ExportGuard.decide(true, false).allowed
             && ExportGuard.decide(true, false).reason.contains("禁止第三方修改文件"));
        ok("保护关时两路都放行",
                ExportGuard.decide(false, true).allowed && ExportGuard.decide(false, false).allowed);
        ok("boundary 写明公共副本不再受只读保护、不想出去就别点",
                has(ExportGuard.boundary(),"只挡第三方","不影响本 App","不再受","别点"));

        System.out.println("\n=== 2. 旧的一刀切确实删了 ===");
        String st=read(APP+"Store.java");
        ok("exportPublic 里不再有 if (protectFiles) throw",
                !st.contains("if (Prefs.protectFiles(c))\n            throw"));
        ok("改成按 appInitiated 判定、内部调用点默认 true",
                has(st,"ExportGuard.decide(Prefs.protectFiles(c), appInitiated)",
                        "exportPublic(c, f, name, true)"));
        ok("读原件不设 writable、写的是副本",
                has(st,"new FileInputStream(f)","公共目录写的是副本") || has(st,"只读原件","写的是副本"));

        System.out.println("\n=== 3. 三级落盘 + 诚实文案 ===");
        ok("公共直写 / MediaStore.Downloads 反射 / 私有回退三层都在",
                has(st,"File out = new File(dir, safe)","MediaStore$Downloads",
                        "EXTERNAL_CONTENT_URI","c.getExternalFilesDir","lastExportKind = 2"));
        ok("MediaStore 写失败会删空记录，不留 0 字节残影",
                st.contains("getContentResolver().delete((Uri) uriObj"));
        Store.lastExportKind=0;
        ok("直写文案说系统「下载」里可见", Store.exportNote(new java.io.File("/sdcard/Download/a.zip")).contains("系统「下载」里可见"));
        Store.lastExportKind=1;
        ok("MediaStore 文案明写路径只用于显示文件名",
                Store.exportNote(new java.io.File("/sdcard/Download/a.zip")).contains("路径只用于显示文件名"));
        Store.lastExportKind=2;
        ok("私有回退文案明写公共下载写不了",
                Store.exportNote(new java.io.File("/data/a.zip")).contains("公共下载写不了"));
        ok("copy() 只读原件、写副本，不碰私有目录权限",
                has(st,"private static void copy(File src, File dst)","new FileOutputStream(dst)"));
        String vw=read(APP+"ViewerActivity.java"), fa=read(APP+"FileActivity.java");
        String hv=read(APP+"HtmlViewActivity.java");
        ok("三个调用方都改用 exportNote，不再拼「已另存到」",
                vw.contains("Store.exportNote(o)") && fa.contains("Store.exportNote(o)")
             && hv.contains("Store.exportNote(pub)"));

        System.out.println("\n=== 4. 设置口径 ===");
        String ma=read(APP+"MainActivity.java");
        ok("设置 label 写明不影响本 App 自己改名 / 编辑 / 另存副本",
                has(ma,"禁止第三方修改文件（不影响本 App 自己改名 / 编辑 / 另存副本）"));
        ok("设置页常驻 ExportGuard.boundary() 作用域说明",
                ma.contains("ExportGuard.boundary()"));
        ok("成功提示写明副本 / 私有原件仍受保护",
                vw.contains("副本；私有原件仍受保护") && fa.contains("副本；私有原件仍受保护"));

        System.out.println("\n=== 5. 表面系统下载 / 后台万维局加速 ===");
        String pr=read(APP+"Prefs.java"), ad=read(APP+"AppDownload.java");
        String dg=read(APP+"DownloadGate.java"), db=read(APP+"DownloadBackend.java");
        ok("新开关默认开、可写", has(pr,"selfDlPublish","\"selfDlPublish\", true","setSelfDlPublish"));
        ok("自研完成后才发布成品副本，传输仍归自研引擎",
                has(ad,"publishNote(a, f, name, size, cache)","Store.exportPublic(a, f, name)",
                        "万维局加速（App 自研引擎）","私有原件仍是任务簿 / 续传主本"));
        ok("如实写明系统下载器任务列表不会有这条",
                ad.contains("系统下载器的任务列表不会有这条记录"));
        ok("超过 512 MiB / 本地秒回 / 开关关掉都不发布且写明原因",
                has(ad,"MAX_PUBLISH = 512L * 1024 * 1024","本地复用，未重复同步",
                        "已关","未自动同步"));
        ok("失败不假装成功，写明文件仍在私有目录",
                ad.contains("文件仍完整保存在 App 私有目录"));
        ok("完成报告把落点说明拼进 extra",
                has(ad,"final String fullExtra","report(a, url, name, f, size, us, requests, cache, mode, fullExtra)"));
        ok("设置里有开关与如实说明",
                has(ma,"自研下载完成后，同步一份到系统「下载」","Prefs.setSelfDlPublish",
                        "系统下载器的任务列表里不会有这条"));
        ok("下载前确认按真实后端档位写引擎 / 落点",
                has(dg,"DownloadBackend.choose(DownloadBackend.mode(a), url)",
                        "系统 DownloadManager（独立进程）","万维局加速 · 自研"));
        ok("三档后端本身没被改坏",
                has(db,"SYSTEM = \"system\"","AUTO = \"auto\"","SELF = \"self\"","DEFAULT = SYSTEM"));

        System.out.println("\n=== 6. 版本与相邻版本 ===");
        String mf=read(WS+"app/AndroidManifest.xml"), cl=read(APP+"Changelog.java");
        String rd=read(WS+"README.md"), site=read(WS+"_t71/site_clean.html");
        ok("Manifest 127 / 0.127", mf.contains("versionCode=\"127\"") && mf.contains("versionName=\"0.127\""));
        ok("日志 127 版且版本唯一", cl.contains("return \"0.127\"")
             && cl.indexOf("{ \"0.127\", CURRENT_TIME")==cl.lastIndexOf("{ \"0.127\", CURRENT_TIME"));
        ok("日志写明真因不是浏览器成第三方 + 系统记录边界",
                has(cl,"不是浏览器成了第三方","实现不一致","系统 DownloadManager 的**任务列表**里不会有这条"));
        ok("README / 官网都有 0.127 卡片且保留 0.126",
                has(rd,"versionCode 127","## 0.127","## 0.126")
             && has(site,"（v0.127）","（v0.126）","ExportGuard","MediaStore"));
        ok("0.126 真内核 / 0.125 代码搜索仍在本版",
                new java.io.File(APP+"HtmlRuntimeActivity.java").exists()
             && new java.io.File(APP+"CodeLint.java").exists()
             && new java.io.File(WS+"_t135/Test131.java").exists());
        ok("0.123 下线的三个类仍不存在",
                !new java.io.File(APP+"ColorGrid.java").exists()
             && !new java.io.File(APP+"FrameSeq.java").exists()
             && !new java.io.File(APP+"PixelActivity.java").exists());

        System.out.println("\n=== Test132: "+pass+" 通过 / "+fail+" 失败 ===");
        if(fail>0) System.exit(1);
    }
}
