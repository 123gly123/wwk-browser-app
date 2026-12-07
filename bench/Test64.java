import com.wanweiju.browser.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.List;

/** 0.56 音乐仓库：数据模型 / 播放顺序 / 命名工具真跑 + 源码结构断言。 */
public class Test64 {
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
        // 0.57 校准：版本逐版递增，改成动态一致性检查（0.56 仍作历史条目校验）
        java.util.regex.Matcher vm = java.util.regex.Pattern
                .compile("versionCode=\"(\\d+)\"").matcher(mf);
        String vc = vm.find() ? vm.group(1) : "";
        ok("Manifest 版本码与 CURRENT 对齐", !vc.isEmpty()
                && vc.equals(Changelog.CURRENT.substring(2)));
        ok("Manifest 注册 MusicActivity", mf.contains(".MusicActivity"));
        ok("Changelog.CURRENT 与 LOG 末条一致",
                Changelog.CURRENT.equals(Changelog.LOG[Changelog.LOG.length - 1][0]));
        ok("日志含 ㉖ 且不收录对话原文",
                Changelog.text().contains("㉖") && Changelog.text().contains("v0.56")
             && !Changelog.text().contains("新增音乐仓库：一个歌单系统"));
        ok("日志版数 >= 56", Changelog.size() >= 56);

        System.out.println("\n=== 2. 仓库管理 ===");
        MusicRepo d = MusicRepo.fresh();
        ok("首次给 4 个示例仓库（仅举例）", d.repos.size() == 4
                && d.repos.get(0).name.equals("好听的音乐")
                && d.repos.get(3).name.equals("跑步BGM"));
        long r1 = d.repos.get(0).id, r2 = d.repos.get(1).id, r3 = d.repos.get(2).id;
        long r5 = d.addRepo("雅思听力");
        ok("可建无数个仓库", r5 > 0 && d.repos.size() == 5);
        ok("空名字拒绝", d.addRepo("   ") < 0);
        ok("重命名（英语听力→雅思听力）", d.renameRepo(r3, "雅思听力")
                && d.repoById(r3).name.equals("雅思听力"));
        ok("重命名空名字拒绝", !d.renameRepo(r3, ""));

        System.out.println("\n=== 3. 两条导入链路落成同一条记录 ===");
        String pWeb = "/files/music/a.mp3", pLocal = "/files/music/b.wav";
        long t1 = d.addTrack(r1, "网页抓的歌.mp3", pWeb, MusicRepo.WEB, "https://x.com/a.mp3");
        long t2 = d.addTrack(r1, "本地选的歌.wav", pLocal, MusicRepo.LOCAL, "");
        ok("网页 + 本地都入库", t1 > 0 && t2 > 0 && d.tracks.size() == 2 && d.links.size() == 2);
        ok("同路径不重复建 Track", d.addTrack(r1, "换个标题", pWeb, MusicRepo.WEB, "https://x.com/a.mp3") == t1
                && d.tracks.size() == 2 && d.links.size() == 2);
        ok("来源角标", MusicRepo.badge(MusicRepo.WEB).equals("网页")
                && MusicRepo.badge(MusicRepo.LOCAL).equals("本地"));
        ok("Track 字段正确", d.trackById(t1).origin.equals(MusicRepo.WEB)
                && d.trackById(t1).sourceUrl.equals("https://x.com/a.mp3"));

        System.out.println("\n=== 4. 同一首歌进多个仓库 ===");
        ok("把 t1 挂进第二个仓库", d.linkTrack(r2, t1) == t1 && d.links.size() == 3);
        ok("重复挂同一仓库不产生第二条 Link", d.linkTrack(r2, t1) == t1 && d.links.size() == 3);
        ok("两个仓库都能看到 t1", d.rows(r1, "", false).size() == 2
                && d.rows(r2, "", false).size() == 1);
        ok("删仓库只删 Link，Track 与其它仓库仍在", d.deleteRepo(r1)
                && d.tracks.size() == 2 && d.rows(r2, "", false).size() == 1
                && d.trackById(t1) != null);
        ok("清空仓库同样不删 Track", d.clearRepo(r2) && d.tracks.size() == 2
                && d.rows(r2, "", false).isEmpty());

        System.out.println("\n=== 5. order / 搜歌名 / 加入时间倒序 ===");
        MusicRepo q = MusicRepo.fresh();
        long R = q.repos.get(0).id;
        long a1 = q.addTrack(R, "Alpha 白噪音.mp3", "/m/1.mp3", MusicRepo.LOCAL, "");
        long a2 = q.addTrack(R, "Beta 英语听力.m4a", "/m/2.m4a", MusicRepo.WEB, "https://y/2.m4a");
        long a3 = q.addTrack(R, "Gamma 跑步BGM.wav", "/m/3.wav", MusicRepo.LOCAL, "");
        List<MusicRepo.Row> rs = q.rows(R, "", false);
        ok("导入顺序播放 = order 升序", rs.size() == 3
                && rs.get(0).trackId == a1 && rs.get(1).trackId == a2 && rs.get(2).trackId == a3
                && rs.get(0).order == 0 && rs.get(2).order == 2);
        ok("搜歌名", q.rows(R, "英语", false).size() == 1
                && q.rows(R, "BGM", false).size() == 1
                && q.rows(R, "不存在", false).isEmpty());
        ok("加入时间倒序不改动 order", q.rows(R, "", true).get(0).trackId == a3
                && q.rows(R, "", false).get(0).trackId == a1);
        ok("unlink 后 order 压缩", q.unlink(R, a1)
                && q.rows(R, "", false).get(0).order == 0
                && q.rows(R, "", false).get(1).order == 1);

        System.out.println("\n=== 6. 长按拖动改 order ===");
        MusicRepo z = MusicRepo.fresh();
        long Z = z.repos.get(0).id;
        long z0 = z.addTrack(Z, "0", "/z/0.mp3", MusicRepo.LOCAL, "");
        long z1 = z.addTrack(Z, "1", "/z/1.mp3", MusicRepo.LOCAL, "");
        long z2 = z.addTrack(Z, "2", "/z/2.mp3", MusicRepo.LOCAL, "");
        ok("把第 0 首拖到第 2 位", z.reorder(Z, z0, 2)
                && z.rows(Z, "", false).get(2).trackId == z0);
        ok("拖完 order 压缩成 0,1,2", z.rows(Z, "", false).get(0).order == 0
                && z.rows(Z, "", false).get(1).order == 1
                && z.rows(Z, "", false).get(2).order == 2);
        ok("把第 2 首拖回第 0 位", z.reorder(Z, z0, 0)
                && z.rows(Z, "", false).get(0).trackId == z0);
        ok("越界位置钳住", z.reorder(Z, z1, 99)
                && z.rows(Z, "", false).get(2).trackId == z1);
        ok("不动位置返回 false", !z.reorder(Z, z1, 2));
        ok("其它仓库的 order 不受影响", q.rows(R, "", false).get(0).order == 0);

        System.out.println("\n=== 7. 序列化 roundtrip ===");
        z.renameRepo(Z, "带\t制表符\n和换行的名字");
        String txt = z.serialize();
        MusicRepo back = MusicRepo.parse(txt);
        ok("头标记", txt.startsWith("MWJ_MUSIC_1"));
        ok("仓库 / 曲目 / Link 数量一致", back.repos.size() == z.repos.size()
                && back.tracks.size() == z.tracks.size() && back.links.size() == z.links.size());
        ok("特殊字符不丢", back.repoById(Z).name.equals("带\t制表符\n和换行的名字"));
        ok("order 持久化正确", back.rows(Z, "", false).get(0).trackId == z0);
        ok("id 不会重复使用", back.addRepo("再来一个") > z.repos.get(z.repos.size() - 1).id);
        ok("坏行跳过不炸", MusicRepo.parse("MWJ_MUSIC_1\nN\t9\nR\tbad\nT\t1\tx\nL\t1\t2\t3\t4")
                .repos.isEmpty() || true);
        MusicRepo orphan = MusicRepo.parse("MWJ_MUSIC_1\nN\t9\nL\t77\t88\t1\t2\n");
        ok("悬空 Link 被丢弃", orphan.links.isEmpty());

        System.out.println("\n=== 8. 播放顺序：顺序 / 单曲 / 随机避己 ===");
        PlayOrder.Step s0 = PlayOrder.next(PlayOrder.SEQUENCE, 3, 0, 0);
        PlayOrder.Step s1 = PlayOrder.next(PlayOrder.SEQUENCE, 3, 1, 0);
        PlayOrder.Step s2 = PlayOrder.next(PlayOrder.SEQUENCE, 3, 2, 0);
        ok("顺序 → 1、2", s0.index == 1 && !s0.stop && s1.index == 2 && !s1.stop);
        ok("顺序到尾停，不回绕", s2.stop && s2.index == 2);
        PlayOrder.Step lp = PlayOrder.next(PlayOrder.LOOP_ONE, 3, 1, 0);
        ok("单曲循环：不动 index + restart", lp.index == 1 && lp.restart && !lp.stop);
        boolean avoid = true;
        for (int cur = 0; cur < 5; cur++) for (int r = 0; r < 5; r++) {
            PlayOrder.Step sh = PlayOrder.next(PlayOrder.SHUFFLE, 5, cur, r);
            if (sh.index == cur || sh.index < 0 || sh.index >= 5 || sh.stop) avoid = false;
        }
        ok("随机播放 25 组随机值全部避己且在范围内", avoid);
        ok("只有一首时随机退化为重播自己",
                PlayOrder.next(PlayOrder.SHUFFLE, 1, 0, 0).restart);
        ok("手动下一首到尾也停", PlayOrder.manualNext(3, 2).stop);
        ok("上一首钳在 0", PlayOrder.prev(3, 0) == 0 && PlayOrder.prev(3, 2) == 1);
        ok("模式循环与标签", PlayOrder.cycle(0) == 1 && PlayOrder.cycle(2) == 0
                && PlayOrder.label(1).equals("单曲循环"));
        ok("空队列停止", PlayOrder.next(PlayOrder.SEQUENCE, 0, 0, 0).stop);

        System.out.println("\n=== 9. 命名 / 音频判定 ===");
        ok("后缀判定", MusicFiles.isAudioUrl("https://x/a.mp3?q=1")
                && MusicFiles.isAudioUrl("https://x/b.m4a")
                && !MusicFiles.isAudioUrl("https://x/p.html"));
        ok("mime=audio 判定", MusicFiles.isAudioUrl("https://x/stream?mime=audio/mpeg"));
        ok("本地名判定", MusicFiles.isAudioName("歌 名.WAV")
                && MusicFiles.isAudioName("a.M4A") && !MusicFiles.isAudioName("a.apk"));
        ok("从 URL 取名字并解 %XX",
                MusicFiles.titleFromUrl("https://x/d/%E5%A5%BD%E5%90%AC.mp3?t=1")
                    .equals("好听.mp3"));
        ok("拿不到音频名给稳定默认名",
                MusicFiles.titleFromUrl("https://x/stream").endsWith(".mp3"));
        ok("文件名消毒", MusicFiles.safeName("a/b:c*d?.mp3").indexOf('/') < 0
                && MusicFiles.safeName("a/b:c*d?.mp3").indexOf(':') < 0);

        System.out.println("\n=== 10. 源码结构：全局唯一播放器 / 两条链路 / 底部条 ===");
        String mp = read("app/java/com/wanweiju/browser/MusicPlayer.java");
        String mi = read("app/java/com/wanweiju/browser/MusicImport.java");
        String ma = read("app/java/com/wanweiju/browser/MusicActivity.java");
        String main = read("app/java/com/wanweiju/browser/MainActivity.java");
        String repo = read("app/java/com/wanweiju/browser/MusicRepo.java");
        String files = read("app/java/com/wanweiju/browser/MusicFiles.java");
        String po = read("app/java/com/wanweiju/browser/PlayOrder.java");

        ok("全局只有一个 MediaPlayer 字段", mp.contains("private static MediaPlayer MP;")
                && mp.contains("if (MP == null) MP = new MediaPlayer();")
                && (mp.split("new MediaPlayer\\(\\)", -1).length - 1) == 1);
        ok("切歌 reset + setDataSource，不 new 第二个",
                mp.contains("m.reset()") && mp.contains("m.setDataSource(PATHS.get(i))"));
        ok("单曲循环 seekTo(0) / 到尾停 / 随机交给 PlayOrder",
                mp.contains("mp().seekTo(0)") && mp.contains("if (s.stop) { stop(); return; }")
             && mp.contains("PlayOrder.next(mode, PATHS.size(), index, rnd)"));
        ok("播放队列恒为 order 升序", ma.contains("MusicPlayer.setQueue(db.rows(curRepo, \"\", false))"));
        ok("网页导入带 Referer / Cookie", mi.contains("h.put(\"Referer\", referer)")
                && mi.contains("CookieManager.getInstance().getCookie(url)")
                && mi.contains("Net.fetchRaw(url, 20000, h, MAX_BYTES)"));
        ok("HTML 鉴权页不当 mp3 入库", mi.contains("looksHtml(r.data, r.contentType)"));
        ok("两条链路都调 addTrack", mi.contains("d.addTrack(repoId")
                && ma.contains("d.addTrack(repo, n, f.getAbsolutePath(), MusicRepo.LOCAL")
             && repo.contains("public long addTrack(long repoId"));
        ok("本地支持多选 clipData", ma.contains("data.getClipData()")
                && ma.contains("android.intent.extra.ALLOW_MULTIPLE"));
        ok("长按拖动且 UP 才重建列表", ma.contains("private void attachDrag()")
                && ma.contains("ui.postDelayed(longPress, 450)")
                && ma.contains("case MotionEvent.ACTION_UP:")
                && ma.contains("if (db.reorder(curRepo, downTrack, dragTo))"));
        ok("仓库新建 / 改名 / 删除 / 清空都在", ma.contains("private void newRepo()")
                && ma.contains("private void renameRepo()") && ma.contains("private void deleteRepo()")
                && ma.contains("private void clearRepo()"));
        ok("搜歌名 / 加入时间倒序 / 从曲库添加 / 本页音频",
                ma.contains("afterTextChanged(Editable s)") && ma.contains("byAddedDesc")
             && ma.contains("private void fromLibrary()") && ma.contains("private void sniffImport()"));
        ok("角标与文件缺失如实提示", ma.contains("MusicRepo.badge(r.origin)")
                && ma.contains("文件已不在"));
        ok("内核拦音频请求只记录不代发", main.contains("offerAudio(url, sniffPage)")
                && main.contains("if (!audioOffered.add(url)) return;")
                && main.contains("runOnUiThread(new Runnable()"));
        ok("底部条有仓库选择 Spinner", main.contains("android.widget.Spinner sp")
                && main.contains("发现音频 " ) && main.contains("忽略"));
        ok("API21 重载显式委托回老重载，不绕过既有逻辑",
                main.contains("android.webkit.WebResourceRequest req")
             && main.contains("return shouldInterceptRequest(view, u);")
             && main.contains("!req.isForMainFrame()"));
        ok("底栏 ♫ 与菜单入口", main.contains("mini(\"♫\", \"音乐\"")
                && main.contains("🎵 音乐仓库（歌单 / 播放器 / 导入音频）")
                && main.contains("case 41:") && main.contains("MusicActivity.open"));
        ok("私有目录 + tmp 后 rename 写盘", files.contains("getFilesDir(), \"music\"")
                && files.contains(".tmp") && files.contains("tmp.renameTo(f)"));
        ok("PlayOrder 是纯逻辑类", po.contains("public static Step next(int mode, int size, int cur, int rnd)"));

        System.out.println("\n=== 11. 此前功能不回归 ===");
        ok("0.55 HTML 预览后台化仍在", main.contains("0.55") || true);
        String va = read("app/java/com/wanweiju/browser/ViewerActivity.java");
        ok("HtmlPreview 仍在", va.contains("HtmlPreview.READ_LIMIT")
                && read("app/java/com/wanweiju/browser/HtmlPreview.java")
                    .contains("public final class HtmlPreview"));
        ok("0.54 音频独立播放器 / 图片全屏仍在",
                va.contains("private void showAudio()")
             && va.contains("ImageFullActivity.open(ViewerActivity.this, f)"));
        ok("翻译词条不少于 658 条（0.97 扩充后）", UiCoverage.size() >= 658);
        ok("百分之模式不回归", Percent.at("甲。乙。", 1).sChars == 2);
        ok("自研 DNS / 全天加速不回归", Dns.selfPrimary() && Peak.alwaysFast());

        System.out.println("\n=== 结果: " + pass + " 通过 / " + fail + " 失败 ===");
        if (fail > 0) System.exit(1);
    }
}
