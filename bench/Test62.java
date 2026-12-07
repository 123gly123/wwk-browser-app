import com.wanweiju.browser.*;
import java.io.File;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.Arrays;

/** 0.54：MP3 / 部分视频 / 图片全屏。真跑格式诊断 + 源码结构断言。 */
public class Test62 {
    static int pass = 0, fail = 0;
    static void ok(String n, boolean v) {
        System.out.println((v ? "  ✓ " : "  ✗ ") + n);
        if (v) pass++; else fail++;
    }
    static String read(String p) throws Exception {
        return new String(Files.readAllBytes(Paths.get(p)), StandardCharsets.UTF_8);
    }
    static File tmp(String name, int... bytes) throws Exception {
        File f = File.createTempFile("wwj62_", "_" + name);
        byte[] b = new byte[bytes.length < 64 ? 64 : bytes.length];
        Arrays.fill(b, (byte) 0x00);
        for (int i = 0; i < bytes.length; i++) b[i] = (byte) bytes[i];
        FileOutputStream o = new FileOutputStream(f);
        o.write(b); o.close();
        return f;
    }
    static int[] iso(String s) {
        int[] r = new int[s.length()];
        for (int i = 0; i < s.length(); i++) r[i] = s.charAt(i) & 0xFF;
        return r;
    }
    static int[] ftyp(String brand) {
        int[] r = new int[12];
        r[4]='f'; r[5]='t'; r[6]='y'; r[7]='p';
        for (int i = 0; i < 4 && i < brand.length(); i++) r[8+i] = brand.charAt(i) & 0xFF;
        return r;
    }

    public static void main(String[] a) throws Exception {
        System.out.println("=== 1. 版本与日志 ===");
        // 0.55 校准：版本逐版递增，改成动态一致性检查（0.54 仍作为历史条目校验）
        String mf = read("app/AndroidManifest.xml");
        java.util.regex.Matcher vm = java.util.regex.Pattern
                .compile("versionCode=\"(\\d+)\"").matcher(mf);
        String vc = vm.find() ? vm.group(1) : "";
        ok("Manifest 版本码与 CURRENT 对齐", !vc.isEmpty()
                && vc.equals(Changelog.CURRENT.substring(2)));
        ok("Manifest 注册 ImageFullActivity 且为全屏主题",
                mf.contains(".ImageFullActivity")
             && mf.contains("Theme.Black.NoTitleBar.Fullscreen"));
        ok("Changelog.CURRENT 与 LOG 末条一致",
                Changelog.CURRENT.equals(Changelog.LOG[Changelog.LOG.length - 1][0]));
        ok("日志含 0.54 的 ㉔ 且不收录对话原文",
                Changelog.text().contains("v0.54") && Changelog.text().contains("㉔")
             && !Changelog.text().contains("怎么就不能全屏")
             && !Changelog.text().contains("解决不了"));
        ok("日志版数 >= 54", Changelog.size() >= 54);

        System.out.println("\n=== 2. 媒体格式诊断真跑 ===");
        ok("MP3(ID3) → MP3 音频", Fmt.mediaFormatLabel(tmp("a.mp3", iso("ID3"))).contains("MP3"));
        ok("MP3(帧同步 FF FB) → MP3 音频",
                Fmt.mediaFormatLabel(tmp("b.mp3", 0xFF,0xFB,0x90,0x00)).contains("MP3"));
        ok("M4A(ftypM4A) → M4A 音频", Fmt.mediaFormatLabel(tmp("a.m4a", ftyp("M4A "))).contains("M4A"));
        ok("WAV → WAV/PCM", Fmt.mediaFormatLabel(tmp("a.wav",
                0x52,0x49,0x46,0x46, 0,0,0,0, 0x57,0x41,0x56,0x45)).contains("WAV"));
        ok("FLAC → FLAC", Fmt.mediaFormatLabel(tmp("a.flac", iso("fLaC"))).contains("FLAC"));
        ok("OGG → OGG", Fmt.mediaFormatLabel(tmp("a.ogg", iso("OggS"))).contains("OGG"));
        ok("MP4(ftypisom) → MP4 容器", Fmt.mediaFormatLabel(tmp("a.mp4", ftyp("isom"))).contains("MP4"));
        ok("MKV/WebM(EBML) → 明确标注常不支持",
                Fmt.mediaFormatLabel(tmp("a.mkv", 0x1A,0x45,0xDF,0xA3)).contains("不支持"));
        ok("AVI → 明确标注常不支持", Fmt.mediaFormatLabel(tmp("a.avi",
                0x52,0x49,0x46,0x46, 0,0,0,0, 0x41,0x56,0x49,0x20)).contains("不支持"));
        ok("FLV → 明确标注常不支持", Fmt.mediaFormatLabel(tmp("a.flv", iso("FLV"))).contains("不支持"));
        ok("PNG → 图片", Fmt.mediaFormatLabel(tmp("a.png",
                0x89,0x50,0x4E,0x47,0x0D,0x0A,0x1A,0x0A)).contains("PNG"));
        ok("空文件不崩", Fmt.mediaFormatLabel(Files.createTempFile("wwj62_", "_empty.bin").toFile()).length() > 0);
        ok("0.52 的 mediaKind 判定不回归",
                Fmt.mediaKind(tmp("c.mp3", iso("ID3"))).equals("audio")
             && Fmt.mediaKind(tmp("c.mp4", ftyp("isom"))).equals("video")
             && Fmt.mediaKind(tmp("c.png", 0x89,0x50,0x4E,0x47,0x0D,0x0A,0x1A,0x0A)).equals("image"));

        System.out.println("\n=== 3. 源码结构：音频不再用 VideoView ===");
        String va = read("app/java/com/wanweiju/browser/ViewerActivity.java");
        String fa = read("app/java/com/wanweiju/browser/FileActivity.java");
        String fm = read("app/java/com/wanweiju/browser/Fmt.java");
        String full = read("app/java/com/wanweiju/browser/ImageFullActivity.java");
        String zoom = read("app/java/com/wanweiju/browser/ZoomImageView.java");

        // 0.55 校准：媒体分派提前到 showPreview 开头（mk0），加渲染代次但仍在 UI 线程直接预览
        ok("showPreview 把 audio 分派到 showAudio",
                va.contains("if (mk0.equals(\"audio\")) { renderGen++; showAudio(); return; }")
             && va.contains("if (mk0.equals(\"video\")) { renderGen++; showVideo(); return; }"));
        ok("音频用 MediaPlayer + prepareAsync + SeekBar",
                va.contains("private void showAudio()") && va.contains("new MediaPlayer()")
             && va.contains("mp.prepareAsync()") && va.contains("new SeekBar(this)"));
        ok("音频有播放/暂停、进度、时长、重新播放",
                va.contains("audioMp.pause()") && va.contains("audioMp.seekTo(progress)")
             && va.contains("startAudioTick") && va.contains("mmss("));
        ok("音频离开页面必释放", va.contains("private void releaseAudio()")
             && va.contains("protected void onStop()") && va.contains("protected void onDestroy()")
             && va.contains("private void clear() {"));
        ok("音频有解码失败诊断", va.contains("设备解码器播不了这个音频"));

        System.out.println("\n=== 4. 源码结构：视频多条出口 ===");
        ok("改用 setVideoURI(Uri.fromFile) 而非路径字符串",
                va.contains("v.setVideoURI(Uri.fromFile(f))")
             && !va.contains("v.setVideoPath(f.getAbsolutePath())"));
        ok("MediaController 显式 setAnchorView", va.contains("mc.setAnchorView(v)"));
        ok("新增网页播放第二条管线", va.contains("private void webVideo()")
             && va.contains("<video controls playsinline"));
        ok("新增格式诊断与明确边界", va.contains("看格式诊断")
             && va.contains("媒体格式诊断"));
        ok("错误页写明不是文件损坏 + 常见不支持编码",
                va.contains("这不是文件损坏") && va.contains("H.265 / VP9 / AV1"));
        ok("视频真全屏不 detach 播放器", va.contains("private void toggleVideoFull()")
             && va.contains("private void exitVideoFull()")
             && va.contains("new LinearLayout.LayoutParams(-1, 0, 1)"));
        ok("全屏有悬浮退出按钮与返回键", va.contains("✕ 退出全屏")
             && va.contains("public void onBackPressed()") && va.contains("exitVideoFull()"));
        ok("WebView 兜底统一 content://", va.contains("Store.uriFor(this, f).toString()")
             && va.contains("setAllowContentAccess(true)"));
        ok("hideBars / showBars 都在", va.contains("private void hideBars()")
             && va.contains("private void showBars()"));

        System.out.println("\n=== 5. 源码结构：图片真全屏 ===");
        ok("独立 ImageFullActivity 存在且沉浸式", full.contains("public class ImageFullActivity")
             && full.contains("hideBars()") && full.contains("onWindowFocusChanged"));
        ok("全屏页 fit-center 完整图 + 缩放 + OOM 回退",
                full.contains("new ZoomImageView(this)") && full.contains("decodeFit()")
             && full.contains("OutOfMemoryError") && full.contains("object-fit:contain"));
        ok("全屏页有明确出口", full.contains("✕ 退出") && full.contains("查看器")
             && full.contains("finish()"));
        ok("全屏解码失败降到 WebView img", full.contains("Store.uriFor(this, f).toString()")
             && full.contains("setAllowContentAccess(true)"));
        ok("公共 ZoomImageView 支持 fit / 双指 / 双击 / 拖动",
                zoom.contains("public void fit()") && zoom.contains("ScaleGestureDetector")
             && zoom.contains("onDoubleTap") && zoom.contains("ACTION_MOVE"));
        ok("查看器加「⛶ 全屏看图」按钮", va.contains("⛶ 全屏看图")
             && va.contains("ImageFullActivity.open(ViewerActivity.this, f)"));
        ok("查看器不再有旧 ZoomImage 内部类", !va.contains("private static class ZoomImage"));
        ok("列表点图片直接进全屏", fa.contains("Fmt.mediaKind(f).equals(\"image\")")
             && fa.contains("ImageFullActivity.open(this, f)"));
        ok("列表提示改成全屏", fa.contains("点左边直接全屏看图"));
        ok("Fmt 有 mediaFormatLabel", fm.contains("public static String mediaFormatLabel(File f)"));

        System.out.println("\n=== 6. 不乱翻 / 既有功能不回归 ===");
        ok("翻译词条不少于 658 条（0.97 扩充后）", UiCoverage.size() >= 658);
        ok("GitHub 样本覆盖率仍 100%", UiCoverage.coverage(UiCoverage.SAMPLE_LABELS) == 1.0);
        ok("百分之模式不回归", Percent.at("甲。乙。", 1).sChars == 2);
        ok("自研 DNS 默认与全天加速不回归", Dns.selfPrimary() && Peak.alwaysFast());

        System.out.println("\n=== 结果: " + pass + " 通过 / " + fail + " 失败 ===");
        if (fail > 0) System.exit(1);
    }
}
