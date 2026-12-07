import com.wanweiju.browser.*;
import java.io.File;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.Arrays;

/** 0.52：下载文件里直接看图 / 播视频。真跑格式判定 + 源码结构断言。 */
public class Test60 {
    static int pass = 0, fail = 0;
    static void ok(String n, boolean v) {
        System.out.println((v ? "  ✓ " : "  ✗ ") + n);
        if (v) pass++; else fail++;
    }
    static String read(String p) throws Exception {
        return new String(Files.readAllBytes(Paths.get(p)), "UTF-8");
    }
    static File tmp(String name, int... bytes) throws Exception {
        File f = File.createTempFile("wwj60_", "_" + name);
        byte[] b = new byte[bytes.length < 64 ? 64 : bytes.length];
        Arrays.fill(b, (byte) 0x00);
        for (int i = 0; i < bytes.length; i++) b[i] = (byte) bytes[i];
        FileOutputStream o = new FileOutputStream(f);
        o.write(b); o.close();
        return f;
    }
    static File txt(String name, String s) throws Exception {
        File f = File.createTempFile("wwj60_", "_" + name);
        Files.write(f.toPath(), s.getBytes(StandardCharsets.UTF_8));
        return f;
    }
    static File named(File f, String name) throws Exception {
        File d = f.getParentFile();
        File n = new File(d, name);
        if (n.exists()) n.delete();
        Files.move(f.toPath(), n.toPath());
        return n;
    }
    static int[] iso(String s) {
        int[] r = new int[s.length()];
        for (int i = 0; i < s.length(); i++) r[i] = s.charAt(i) & 0xFF;
        return r;
    }
    static int[] head(String brand) {
        int[] r = new int[12];
        r[4]='f'; r[5]='t'; r[6]='y'; r[7]='p';
        for (int i = 0; i < 4 && i < brand.length(); i++) r[8+i] = brand.charAt(i) & 0xFF;
        return r;
    }

    public static void main(String[] a) throws Exception {
        System.out.println("=== 0.52 媒体判定真跑 ===");

        ok("JPEG 魔数 → image", Fmt.mediaKind(tmp("a.jpg", 0xFF,0xD8,0xFF,0xE0)).equals("image"));
        ok("PNG 魔数 → image", Fmt.mediaKind(tmp("a.png", 0x89,0x50,0x4E,0x47,0x0D,0x0A,0x1A,0x0A)).equals("image"));
        ok("GIF89a → image", Fmt.mediaKind(tmp("a.gif", iso("GIF89a"))).equals("image"));
        ok("WebP(RIFF…WEBP) → image", Fmt.mediaKind(tmp("a.webp",
                0x52,0x49,0x46,0x46, 0,0,0,0, 0x57,0x45,0x42,0x50)).equals("image"));
        ok("BMP → image", Fmt.mediaKind(tmp("a.bmp", iso("BM"))
                ).equals("image"));
        ok("TIFF 小端 → image", Fmt.mediaKind(tmp("a.tif", 0x49,0x49,0x2A,0x00)).equals("image"));
        ok("HEIC(ftypheic) → image 不再误判视频", Fmt.mediaKind(tmp("a.heic", head("heic"))).equals("image"));
        ok("AVIF(ftypavif) → image", Fmt.mediaKind(tmp("a.avif", head("avif"))).equals("image"));

        ok("MP4(ftypisom) → video", Fmt.mediaKind(tmp("a.mp4", head("isom"))).equals("video"));
        ok("MOV(ftypqt  ) → video", Fmt.mediaKind(tmp("a.mov", head("qt  "))).equals("video"));
        ok("3GP(ftyp3gp4) → video", Fmt.mediaKind(tmp("a.3gp", head("3gp4"))).equals("video"));
        ok("M4A(ftypM4A ) → audio", Fmt.mediaKind(tmp("a.m4a", head("M4A "))).equals("audio"));
        ok("WebM/MKV(EBML) → video", Fmt.mediaKind(tmp("a.mkv", 0x1A,0x45,0xDF,0xA3)).equals("video"));
        ok("AVI(RIFF…AVI ) → video", Fmt.mediaKind(tmp("a.avi",
                0x52,0x49,0x46,0x46, 0,0,0,0, 0x41,0x56,0x49,0x20)).equals("video"));
        ok("FLV → video", Fmt.mediaKind(tmp("a.flv", iso("FLV"))).equals("video"));

        ok("MP3(ID3) → audio", Fmt.mediaKind(tmp("a.mp3", iso("ID3"))).equals("audio"));
        ok("OGG → audio", Fmt.mediaKind(tmp("a.ogg", iso("OggS"))).equals("audio"));
        ok("WAV(RIFF…WAVE) → audio", Fmt.mediaKind(tmp("a.wav",
                0x52,0x49,0x46,0x46, 0,0,0,0, 0x57,0x41,0x56,0x45)).equals("audio"));
        ok("FLAC → audio", Fmt.mediaKind(tmp("a.flac", iso("fLaC"))).equals("audio"));

        // 改后缀也认得：内容是 PNG，后缀随便改
        ok("PNG 内容改成 .WCT 仍认 image", Fmt.mediaKind(named(
                tmp("b.wct", 0x89,0x50,0x4E,0x47,0x0D,0x0A,0x1A,0x0A), "renamed.WCT")).equals("image"));
        // 未知二进制靠后缀兜底
        ok("未知二进制 + .mp4 → video", Fmt.mediaKind(tmp("c.mp4", 0x01,0x02,0x03,0x04)).equals("video"));
        // 下载失败存下的 HTML 错误页，即使叫 .mp4 也不能当视频
        File html = named(txt("d.html", "<html><body>404 Not Found</body></html>"), "broken.mp4");
        ok("错误页 HTML 叫 .mp4 也不当视频", Fmt.mediaKind(html).length() == 0);
        ok("普通文本不误判", Fmt.mediaKind(txt("e.txt", "hello world")).length() == 0);
        ok("空文件不判媒体", Fmt.mediaKind(txt("f.bin", "")).length() == 0);
        ok("标签正确", Fmt.mediaLabel(tmp("g.png", 0x89,0x50,0x4E,0x47,0x0D,0x0A,0x1A,0x0A)).contains("图片"));

        System.out.println("\n=== 源码结构断言 ===");
        String fmt = read("app/java/com/wanweiju/browser/Fmt.java");
        String fa  = read("app/java/com/wanweiju/browser/FileActivity.java");
        String va  = read("app/java/com/wanweiju/browser/ViewerActivity.java");

        ok("Fmt 有 mediaKind / mediaLabel", fmt.contains("public static String mediaKind(File f)")
                && fmt.contains("public static String mediaLabel(File f)"));
        ok("后缀兜底不覆盖已识别文本", fmt.contains("if (!k.equals(\"未知二进制\")) return \"\";"));
        ok("列表卡片挂了 mediaCard", fa.contains("mediaCard(c, f)") && fa.contains("mediaCard(c, local)"));
        ok("列表有看图/播放直达按钮", fa.contains("🖼 看图") && fa.contains("▶ 播放") && fa.contains("♫ 听音频"));
        ok("直达带 media extra", fa.contains("i.putExtra(\"media\", true)"));
        ok("缩略图异步且有预算上限", fa.contains("wwj-thumb") && fa.contains("++thumbBudget <= 8"));
        ok("打开媒体默认直接预览", va.contains("Fmt.mediaKind(f).length() > 0") && va.contains("showPreview();"));
        // 0.55 校准：媒体分派提前到 showPreview 开头（mk0），仍按内容魔数直接预览
        ok("预览分派改用 mediaKind", va.contains("String mk0 = Fmt.mediaKind(f);")
                && va.contains("if (mk0.equals(\"image\")) { renderGen++; showImage(); return; }"));
        // 0.54 校准：缩放视图抽成公共类 ZoomImageView，WebView 兜底改 content://，
        // 按钮文案收短，音频改走独立 MediaPlayer 播放器（功能都在，只是结构变了）
        ok("图片可缩放 + 动图/HEIC 提示", va.contains("new ZoomImageView(this)")
                && va.contains("网页看动图") && va.contains("HEIC / AVIF"));
        ok("解码失败有 WebView 兜底", va.contains("webImageInto")
                && va.contains("setAllowContentAccess(true)"));
        ok("视频有错误/就绪监听", va.contains("setOnErrorListener") && va.contains("setOnPreparedListener"));
        ok("播不了有系统播放器出口", va.contains("系统播放器")
                && va.contains("Store.systemOpen(ViewerActivity.this, f)"));
        ok("音频单独走 MediaPlayer 不再用 VideoView",
                va.contains("private void showAudio()") && va.contains("不再用 VideoView")
             && va.contains("new MediaPlayer()"));

        System.out.println("\n=== 结果: " + pass + " 通过 / " + fail + " 失败 ===");
        if (fail > 0) System.exit(1);
    }
}
