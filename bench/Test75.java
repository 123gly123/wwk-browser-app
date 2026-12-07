import com.wanweiju.browser.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.zip.*;

/** 0.68：后台播放 / MP4 视频 / 四大名著全文 TXT，JVM 真跑。 */
public class Test75 {
    static int pass = 0, fail = 0;
    static void ok(String n, boolean v) {
        System.out.println((v ? "  ✓ " : "  ✗ ") + n);
        if (v) pass++; else fail++;
    }
    static String read(String p) throws Exception {
        return new String(Files.readAllBytes(Paths.get(p)), StandardCharsets.UTF_8);
    }

    public static void main(String[] a) throws Exception {
        System.out.println("=== 1. 版本与日志 ===");
        String mf = read("app/AndroidManifest.xml");
        ok("Manifest 68 / 0.68", mf.contains("versionCode=\"68\"") && mf.contains("versionName=\"0.68\""));
        ok("日志 68 版、含 ㊳、写清后台服务与如实边界",
                Changelog.size() == 68 && Changelog.text().contains("v0.68")
             && Changelog.text().contains("㊳") && Changelog.text().contains("MusicPlayService")
             && Changelog.text().contains("不 new 第二个") && Changelog.text().contains("非出版社点校本"));
        ok("日志不收录对话原文", !Changelog.text().contains("赶紧给我") && !Changelog.text().contains("哎呀"));

        System.out.println("\n=== 2. 后台播放：前台服务 ===");
        String svc = read("app/java/com/wanweiju/browser/MusicPlayService.java");
        String mp = read("app/java/com/wanweiju/browser/MusicPlayer.java");
        ok("服务注册、前台通知、四个按钮",
                mf.contains("<service android:name=\".MusicPlayService\"")
             && svc.contains("startForeground(") && svc.contains("b.addAction(")
             && svc.contains("ACTION_TOGGLE") && svc.contains("ACTION_STOP")
             && svc.contains("MusicPlayer.toggle()"));
        ok("WakeLock + 音频焦点 + 拔耳机暂停",
                svc.contains("PARTIAL_WAKE_LOCK") && svc.contains("requestAudioFocus")
             && svc.contains("AUDIOFOCUS_LOSS") && svc.contains("ACTION_AUDIO_BECOMING_NOISY"));
        ok("Android 8+ 通知渠道用反射（精简 jar 无此类）",
                svc.contains("Class.forName(\"android.app.NotificationChannel\")")
             && svc.contains("setChannelId"));
        ok("不常驻、进程被杀不假装续播、只有一个播放器",
                svc.contains("START_NOT_STICKY") && svc.contains("stopSelf()")
             && svc.contains("不新建第二个 MediaPlayer"));
        ok("MusicPlayer 仍只有唯一 MediaPlayer 实例",
                mp.contains("private static MediaPlayer MP") && mp.contains("if (MP == null) MP = new MediaPlayer()")
             && mp.contains("m.reset();"));
        ok("服务刷新钩子 + 状态变化通知",
                mp.contains("setServiceHook") && mp.contains("serviceHook.run()")
             && svc.contains("MusicPlayer.setServiceHook"));
        ok("Activity 主动播放才起服务、停止就停服务",
                read("app/java/com/wanweiju/browser/MusicActivity.java").contains("MusicPlayService.ensure(MusicActivity.this)")
             && read("app/java/com/wanweiju/browser/MusicActivity.java").contains("MusicPlayService.shutdown(MusicActivity.this)"));

        System.out.println("\n=== 3. MP4 视频：同一个播放器挂画面 ===");
        String mf2 = read("app/java/com/wanweiju/browser/MusicFiles.java");
        String va = read("app/java/com/wanweiju/browser/MusicVideoActivity.java");
        String fp = read("app/java/com/wanweiju/browser/FilesProvider.java");
        ok("视频扩展 / 判定 / 角标",
                mf2.contains("VIDEO_EXT") && mf2.contains("\".mp4\"")
             && mf2.contains("isVideoName") && mf2.contains("isMediaName")
             && mf2.contains("isVideoUrl") && mf2.contains("mediaBadge"));
        ok("判定真跑：音频 / 视频 / 其它 / URL",
                MusicFiles.isAudioName("a.mp3") && MusicFiles.isVideoName("b.MP4")
             && MusicFiles.isMediaName("c.mkv") && !MusicFiles.isMediaName("d.txt")
             && MusicFiles.isVideoUrl("https://x/v.mp4?token=1")
             && MusicFiles.isMediaUrl("https://x/a.mp3") && !MusicFiles.isMediaUrl("https://x/index.html")
             && MusicFiles.mediaBadge("x.mp4").contains("视频"));
        ok("titleFromUrl 给视频正确后缀",
                MusicFiles.titleFromUrl("https://x/movie.mp4").endsWith(".mp4"));
        ok("视频页复用单例 setDisplay，reset 后重新挂 Surface",
                va.contains("SurfaceHolder.Callback") && va.contains("MusicPlayer.setDisplay(h)")
             && va.contains("MusicPlayer.setDisplay(null)")
             && mp.contains("m.setDisplay(display)") && mp.contains("rebindDisplay"));
        ok("退出视频页只解绑画面、不停止声音",
                va.contains("只解绑画面，不停止声音") && va.contains("MusicPlayer.setListener(null)")
             && !va.contains("MusicPlayer.stop(); MusicVideoActivity"));
        ok("两个解码兜底：HTML5 video + 系统播放器",
                va.contains("<video src=") && va.contains("setAllowContentAccess(true)")
             && va.contains("ACTION_VIEW"));
        ok("FilesProvider 只放行 music/ 与 shared/ 白名单，仍只读",
                fp.contains("p.startsWith(\"/music/\")") && fp.contains("n.contains(\"..\")")
             && fp.contains("MODE_READ_ONLY"));
        ok("列表导入 / 嗅探都收视频、看画面按钮在",
                read("app/java/com/wanweiju/browser/MusicActivity.java").contains("MusicFiles.isVideoName(r.title)")
             && read("app/java/com/wanweiju/browser/MusicActivity.java").contains("🎬 看画面")
             && read("app/java/com/wanweiju/browser/MusicActivity.java").contains("h.kind == MediaSniff.VIDEO")
             && read("app/java/com/wanweiju/browser/MainActivity.java").contains("MusicFiles.isMediaUrl"));
        ok("视频页已注册、音乐页退出不泄漏界面引用",
                mf.contains("MusicVideoActivity") && mf.contains("WAKE_LOCK")
             && read("app/java/com/wanweiju/browser/MusicActivity.java").contains("protected void onDestroy()"));

        System.out.println("\n=== 4. 四大名著全文 TXT（真文件逐份验） ===");
        String[] names = { "三国演义", "水浒传", "西游记", "红楼梦" };
        String[] last = { "第一百二十回", "第一百二十回", "第一百回", "第一二零回" };
        ZipFile z = new ZipFile("四大名著_全文TXT.zip");
        List<String> entries = new ArrayList<String>();
        Enumeration<? extends ZipEntry> en = z.entries();
        while (en.hasMoreElements()) entries.add(en.nextElement().getName());
        ok("zip 含四份 TXT + 来源与校验说明", entries.size() == 5
             && entries.contains("来源与校验.txt")
             && entries.contains("三国演义.txt") && entries.contains("红楼梦.txt"));
        long total = 0;
        for (int i = 0; i < names.length; i++) {
            ZipEntry e = z.getEntry(names[i] + ".txt");
            ok("《" + names[i] + "》存在且 >1.5 MiB", e != null && e.getSize() > 1500000);
            byte[] b = z.getInputStream(e).readAllBytes();
            String s = new String(b, StandardCharsets.UTF_8);
            total += s.length();
            ok("《" + names[i] + "》UTF-8 全文 / 书名开头 / 末回「" + last[i] + "」/ >40 万字",
                    s.startsWith("《" + names[i]) && s.contains(last[i]) && s.length() > 400000);
        }
        ok("四份合计约 305 万字符（" + total + "）", total > 2900000 && total < 3300000);
        String note = new String(z.getInputStream(z.getEntry("来源与校验.txt")).readAllBytes(), StandardCharsets.UTF_8);
        ok("来源与校验如实：GitHub / jsDelivr / SHA-256 / 非权威全本",
                note.contains("xishansnow/corpus") && note.contains("jsDelivr")
             && note.contains("SHA-256") && note.contains("不声称") && note.contains("公有领域"));
        z.close();

        System.out.println("\n=== 5. 官网 TXT 源码与交付物 ===");
        byte[] site = Files.readAllBytes(Paths.get("万维局浏览器官网.html"));
        byte[] full = Files.readAllBytes(Paths.get("万维局浏览器官网_源码.txt"));
        ok("完整版 TXT 逐字节等于官网 HTML", Arrays.equals(site, full));
        ok("0.80：纯净版已删除，完整 TXT 含内嵌 base64 与真实校验值",
                !Files.exists(Paths.get("万维局浏览器官网_源码_纯净版.txt"))
             && new String(full, StandardCharsets.UTF_8).contains("UEsDB")
             && new String(full, StandardCharsets.UTF_8).contains("id=\"apk-data\""));
        ok("官网 0.68 功能卡与 68 版日志",
                new String(site, StandardCharsets.UTF_8).contains("后台播放音乐")
             && new String(site, StandardCharsets.UTF_8).contains("共 68 版"));

        System.out.println("\n=== 6. 既有功能不回归 ===");
        ok("0.67 链式 / 0.66 整页导出 / 图书馆 / 翻译 / DNS / 隐私",
                AccClick.FLOW_ADD_FILE_STEPS.length == 4
             && WebPageExporter.JS.contains("1800000") && Library.size() >= 40
             && Classics.SUNZI.length == 13 && UiCoverage.size() >= 658
             && Dns.selfPrimary() && Legal.sections().length == 4);
        ok("音乐仓库 4 个仓库 / 单曲循环到尾停 / 全局队列",
                MusicRepo.fresh().repos.size() == 4
             && PlayOrder.next(PlayOrder.SEQUENCE, 3, 2, 0).stop
             && MusicPlayer.size() == 0);

        System.out.println("\n=== 结果: " + pass + " 通过 / " + fail + " 失败 ===");
        if (fail > 0) System.exit(1);
    }
}
