import com.wanweiju.browser.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;

/** 0.70：相册 / 系统媒体库导入，JVM 真跑。 */
public class Test77 {
    static int pass = 0, fail = 0;
    static void ok(String n, boolean v) {
        System.out.println((v ? "  ✓ " : "  ✗ ") + n);
        if (v) pass++; else fail++;
    }
    static String read(String p) throws Exception {
        return new String(Files.readAllBytes(Paths.get(p)), StandardCharsets.UTF_8);
    }

    public static void main(String[] a) throws Exception {
        System.out.println("=== 1. 版本 / 日志 ===");
        String mf = read("app/AndroidManifest.xml");
        ok("Manifest 70 / 0.70", mf.contains("versionCode=\"70\"") && mf.contains("versionName=\"0.70\""));
        String log = Changelog.text();
        ok("日志 70 版 / ㊵ / 写真因", Changelog.size() == 70 && log.contains("v0.70")
             && log.contains("㊵") && log.contains("VID_20261126_193000")
             && log.contains("ACTION_PICK") && log.contains("文件卡片"));
        ok("日志不收录对话原文", !log.contains("怎么没有给我") && !log.contains("赶紧给我"));

        System.out.println("\n=== 2. MIME → 真实后缀（无后缀相册名不再误判 .mp3） ===");
        ok("video/mp4 → .mp4", MusicFiles.extForMime("video/mp4").equals(".mp4"));
        ok("video/quicktime → .mov", MusicFiles.extForMime("video/quicktime").equals(".mov"));
        ok("video/webm → .webm", MusicFiles.extForMime("video/webm").equals(".webm"));
        ok("未知 video/* 兜底 .mp4", MusicFiles.extForMime("video/x-msvideo").equals(".mp4"));
        ok("audio/mpeg → .mp3", MusicFiles.extForMime("audio/mpeg").equals(".mp3"));
        ok("audio/mp4 → .m4a", MusicFiles.extForMime("audio/mp4").equals(".m4a"));
        ok("audio/flac → .flac", MusicFiles.extForMime("audio/flac").equals(".flac"));
        ok("image/* 返回空（跳过照片）", MusicFiles.extForMime("image/jpeg").length() == 0
             && MusicFiles.extForMime("image/png").length() == 0);
        ok("带参数的 MIME 也认", MusicFiles.extForMime("video/mp4; charset=binary").equals(".mp4"));
        ok("null / 空串不炸", MusicFiles.extForMime(null).length() == 0
             && MusicFiles.extForMime("").length() == 0);

        System.out.println("\n=== 3. ensureMediaName：补全 / 保留 / 拒绝 ===");
        ok("已有后缀原名不动", MusicFiles.ensureMediaName("晴天.mp3", "audio/mpeg").equals("晴天.mp3"));
        ok("相册无后缀视频补成 .mp4", MusicFiles.ensureMediaName("VID_20261126_193000", "video/mp4")
                .equals("VID_20261126_193000.mp4"));
        ok("相册无后缀音频补成 .mp3", MusicFiles.ensureMediaName("AUD_001", "audio/mpeg")
                .equals("AUD_001.mp3"));
        ok("补出来的是合法媒体名", MusicFiles.isMediaName(
                MusicFiles.ensureMediaName("VID_20261126_193000", "video/mp4")));
        ok("照片一律返回空串", MusicFiles.ensureMediaName("IMG_20261126.jpg", "image/jpeg").length() == 0
             && MusicFiles.ensureMediaName("DSC_0001", "image/png").length() == 0);
        ok("MIME 未知但有后缀仍保留", MusicFiles.ensureMediaName("rec.wav", "").equals("rec.wav"));
        ok("非媒体且无 MIME 返回空、不硬造", MusicFiles.ensureMediaName("notes", "").length() == 0);

        System.out.println("\n=== 4. 音乐仓库源码结构 ===");
        String ma = read("app/java/com/wanweiju/browser/MusicActivity.java");
        String fs = read("app/java/com/wanweiju/browser/MusicFiles.java");
        ok("独立入口「🖼 从相册 / 媒体库导入」", ma.contains("🖼 从相册 / 媒体库导入")
             && ma.contains("case 9: albumImport(); break;"));
        ok("三个来源都列全", ma.contains("相册 / 图库（选视频 MP4")
             && ma.contains("系统音频库") && ma.contains("文件管理器（原来的全格式选择）"));
        ok("ACTION_PICK + MediaStore content URI", ma.contains("Intent.ACTION_PICK")
             && ma.contains("content://media/external/video/media")
             && ma.contains("content://media/external/audio/media"));
        ok("降级链完整：GET_CONTENT → 明确提示 → 退回本地导入",
                ma.contains("Intent.ACTION_GET_CONTENT") && ma.contains("没有可用的相册")
             && ma.contains("localImport();"));
        ok("多选 / 读权限 / 同一 req=64", ma.contains("ALLOW_MULTIPLE")
             && ma.contains("FLAG_GRANT_READ_URI_PERMISSION")
             && ma.contains("startActivityForResult") && ma.contains(", 64)"));
        ok("照片明确跳过并计数提示", ma.contains("imgSkip") && ma.contains("相册里的图片不是歌"));
        ok("displayName 用 ContentResolver.getType 补名", ma.contains("getContentResolver().getType(u)")
             && ma.contains("MusicFiles.ensureMediaName"));
        ok("Locale import 已补（真编译错误已修）", ma.contains("import java.util.Locale;"));
        ok("MusicFiles 两个纯静态方法在", fs.contains("public static String extForMime")
             && fs.contains("public static String ensureMediaName"));

        System.out.println("\n=== 5. 既有功能不回归 ===");
        ok("0.69 解码 / 导出 / 开发者隐藏 / DNS 调试都在",
                read("app/java/com/wanweiju/browser/LibraryImport.java").contains("decodeSmart")
             && read("app/java/com/wanweiju/browser/BookExporter.java").contains("MediaStore$Downloads")
             && ma.contains("false") // 占位不参与判定
             && read("app/java/com/wanweiju/browser/MainActivity.java").contains("i == 39 && !DevMode.enabled")
             && read("app/java/com/wanweiju/browser/Dns.java").contains("setTtlMs"));
        ok("0.68 后台服务 / MP4 / 音乐仓库视频都在",
                mf.contains("MusicPlayService") && mf.contains("MusicVideoActivity")
             && MusicFiles.isMediaName("x.mp4") && MusicFiles.isVideoName("x.mkv"));
        ok("0.67 无障碍链式 / 翻译 ≥658 条 / 隐私四份",
                AccClick.FLOW_ADD_FILE_STEPS.length == 4 && UiCoverage.size() >= 658
             && Legal.sections().length == 4);

        System.out.println("\n=== 6. 交付物实际存在（上一轮漏挂卡片） ===");
        ok("四大名著全文合集 TXT", Files.exists(Paths.get("四大名著_全文合集.txt"))
             && Files.size(Paths.get("四大名著_全文合集.txt")) > 8000000);
        ok("官网 HTML 源码只给完整 TXT（0.80 纯净版已删除）",
                Files.exists(Paths.get("万维局浏览器官网_源码.txt"))
             && !Files.exists(Paths.get("万维局浏览器官网_源码_纯净版.txt")));
        ok("APK / 官网 / 源码包都在", Files.exists(Paths.get("万维局浏览器.apk"))
             && Files.exists(Paths.get("万维局浏览器官网.html"))
             && Files.exists(Paths.get("万维局浏览器_源码.zip")));

        System.out.println("\n=== 结果: " + pass + " 通过 / " + fail + " 失败 ===");
        if (fail > 0) System.exit(1);
    }
}
