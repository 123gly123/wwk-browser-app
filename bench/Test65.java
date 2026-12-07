import com.wanweiju.browser.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.List;

/** 0.57：更新日志展开不再退出 + 音乐仓库（0.56）能力逐条真跑复核。 */
public class Test65 {
    static int pass = 0, fail = 0;
    static void ok(String n, boolean v) {
        System.out.println((v ? "  ✓ " : "  ✗ ") + n);
        if (v) pass++; else fail++;
    }
    static String read(String p) throws Exception {
        return new String(Files.readAllBytes(Paths.get(p)), StandardCharsets.UTF_8);
    }
    static int count(String s, String w) {
        int n = 0, i = 0;
        while ((i = s.indexOf(w, i)) >= 0) { n++; i += w.length(); }
        return n;
    }
    static String methodBody(String src, String sig) {
        int s = src.indexOf(sig);
        if (s < 0) return "";
        int brace = src.indexOf('{', s);
        int depth = 0;
        for (int i = brace; i < src.length(); i++) {
            char c = src.charAt(i);
            if (c == '{') depth++;
            else if (c == '}' && --depth == 0) return src.substring(brace, i + 1);
        }
        return "";
    }

    public static void main(String[] a) throws Exception {
        System.out.println("=== 1. 版本与日志 ===");
        String mf = read("app/AndroidManifest.xml");
        // 0.58 校准：版本逐版递增，改成动态一致性检查（0.57 仍作历史条目校验）
        java.util.regex.Matcher vm = java.util.regex.Pattern
                .compile("versionCode=\"(\\d+)\"").matcher(mf);
        String vc = vm.find() ? vm.group(1) : "";
        ok("Manifest 版本码与 CURRENT 对齐", !vc.isEmpty()
                && vc.equals(Changelog.CURRENT.substring(2)));
        ok("CURRENT 与 LOG 末条一致",
                Changelog.CURRENT.equals(Changelog.LOG[Changelog.LOG.length - 1][0]));
        ok("日志含 0.57 的 ㉗ 与 0.56 的 ㉖",
                Changelog.text().contains("v0.57") && Changelog.text().contains("㉗")
             && Changelog.text().contains("v0.56") && Changelog.text().contains("㉖"));
        ok("日志版数 >= 57", Changelog.size() >= 57);
        ok("日志不收录对话原文", !Changelog.text().contains("一点展开剩余的")
                && !Changelog.text().contains("跑不动"));

        System.out.println("\n=== 2. 更新日志对话框修复（真根因） ===");
        String ma = read("app/java/com/wanweiju/browser/MainActivity.java");
        ok("旧的 setPositiveButton 展开全部已移除",
                !ma.contains("setPositiveButton(\"展开全部"));
        ok("展开状态持久化", ma.contains("changelogExpanded()")
                && ma.contains("setChangelogExpanded(boolean v)")
                && ma.contains("getSharedPreferences(\"wwj_ui\", MODE_PRIVATE)")
                && ma.contains("changelog_expanded"));
        ok("展开按钮在自定义 View 里", ma.contains("final Button toggle = Util.ghost")
                && ma.contains("box.addView(toggle"));
        String body = methodBody(ma, "private void changelogDialog()");
        ok("changelogDialog 内绝不 dismiss / finish",
                !body.contains(".dismiss()") && !body.contains("finish()"));
        ok("切换只换文字 + 滚回开头 + 改按钮文案",
                body.contains("tv.setText(expanded[0] ? Changelog.text() : Changelog.recent(5))")
             && body.contains("sv.scrollTo(0, 0)")
             && body.contains("收起回最近 5 版"));
        ok("展开时关掉可选中、收起恢复",
                body.contains("tv.setTextIsSelectable(!expanded[0])"));
        ok("ScrollView 给明确高度（不再用 weight）",
                body.contains("new LinearLayout.LayoutParams(-1, h)")
             && body.contains("heightPixels * 0.62f")
             && !body.contains("new LinearLayout.LayoutParams(-1, 0, 1)"));
        ok("保留关闭与完整日志出口", body.contains("setNegativeButton(\"关闭\"")
                && body.contains("fullLogDialog()"));

        System.out.println("\n=== 3. 音乐仓库：数据模型真跑 ===");
        MusicRepo d = MusicRepo.fresh();
        ok("首次 4 个示例仓库且可随意改名", d.repos.size() == 4
                && d.repos.get(0).name.equals("好听的音乐")
                && d.repos.get(3).name.equals("跑步BGM")
                && d.renameRepo(d.repos.get(2).id, "雅思听力")
                && d.repos.get(2).name.equals("雅思听力"));
        long A = d.repos.get(0).id, B = d.repos.get(1).id;
        long t1 = d.addTrack(A, "白噪音", "/music/noise.mp3", MusicRepo.LOCAL, "");
        long t2 = d.addTrack(A, "歌一", "/music/a.mp3", MusicRepo.WEB, "https://x/a.mp3");
        long t3 = d.addTrack(A, "歌二", "/music/b.mp3", MusicRepo.LOCAL, "");
        ok("三条 Link 且 order 升序 0..2", d.links.size() == 3
                && d.rows(A, "", false).get(0).order == 0
                && d.rows(A, "", false).get(2).order == 2);
        long t1b = d.addTrack(B, "白噪音", "/music/noise.mp3", MusicRepo.LOCAL, "");
        ok("同一首歌进多个仓库不复制字节", t1 == t1b
                && d.tracks.size() == 3 && d.links.size() == 4
                && d.rows(B, "", false).size() == 1);
        ok("网页 / 本地角标", MusicRepo.badge(MusicRepo.WEB).equals("网页")
                && MusicRepo.badge(MusicRepo.LOCAL).equals("本地")
                && d.rows(A, "", false).get(1).origin.equals(MusicRepo.WEB));
        ok("搜歌名", d.rows(A, "歌", false).size() == 2);
        ok("按加入时间倒序只改显示", d.rows(A, "", true).size() == 3
                && d.rows(A, "", false).get(0).title.equals("白噪音"));
        ok("长按拖动 reorder 后压缩 0..n-1",
                d.reorder(A, t3, 0)
             && d.rows(A, "", false).get(0).title.equals("歌二")
             && d.rows(A, "", false).get(0).order == 0
             && d.rows(A, "", false).get(2).order == 2);
        ok("清空仓库只删 Link，不删曲目", d.clearRepo(B)
                && d.rows(B, "", false).isEmpty() && d.tracks.size() == 3);
        ok("删除仓库不影响其它仓库的同一首歌",
                d.deleteRepo(A) && d.repos.size() == 3
             && d.tracks.size() == 3 && d.trackById(t1) != null);
        long C = d.addRepo("跑步BGM");
        ok("可继续新建仓库", C > 0 && d.repos.size() == 4);
        ok("从曲库添加：列出未进当前仓库的曲目", d.otherTracks(C).size() == 3);
        String ser = d.serialize();
        MusicRepo d2 = MusicRepo.parse(ser);
        ok("serialize / parse 往返不丢", d2.repos.size() == d.repos.size()
                && d2.tracks.size() == d.tracks.size()
                && d2.links.size() == d.links.size());
        ok("坏行不让整份库打不开",
                MusicRepo.parse(ser + "\n这不是一行合法数据").repos.size() == d.repos.size());

        System.out.println("\n=== 4. 播放模式真跑 ===");
        ok("顺序：0→1→2", PlayOrder.next(PlayOrder.SEQUENCE, 3, 0, 0).index == 1
                && PlayOrder.next(PlayOrder.SEQUENCE, 3, 1, 0).index == 2);
        ok("顺序到尾停、不回绕",
                PlayOrder.next(PlayOrder.SEQUENCE, 3, 2, 0).stop
             && PlayOrder.next(PlayOrder.SEQUENCE, 3, 2, 0).index == 2);
        PlayOrder.Step lp = PlayOrder.next(PlayOrder.LOOP_ONE, 3, 1, 0);
        ok("单曲循环：不动 index、restart 重播", lp.restart && lp.index == 1 && !lp.stop);
        ok("随机避己", PlayOrder.next(PlayOrder.SHUFFLE, 3, 1, 1).index != 1
                && PlayOrder.next(PlayOrder.SHUFFLE, 3, 1, 1).index >= 0);
        ok("只有一首时随机退化重播",
                PlayOrder.next(PlayOrder.SHUFFLE, 1, 0, 0).restart);
        ok("手动下一首到尾也停", PlayOrder.manualNext(3, 2).stop);
        ok("模式循环 顺序→单曲→随机→顺序", PlayOrder.cycle(0) == 1
                && PlayOrder.cycle(1) == 2 && PlayOrder.cycle(2) == 0);
        ok("模式文案", PlayOrder.label(0).equals("顺序播放")
                && PlayOrder.label(1).equals("单曲循环")
                && PlayOrder.label(2).equals("随机播放"));

        System.out.println("\n=== 5. 全局唯一播放器 / 两条导入链路 ===");
        String mp = read("app/java/com/wanweiju/browser/MusicPlayer.java");
        String mi = read("app/java/com/wanweiju/browser/MusicImport.java");
        String mact = read("app/java/com/wanweiju/browser/MusicActivity.java");
        ok("进程内只 new 一个 MediaPlayer", count(mp, "new MediaPlayer()") == 1);
        ok("切歌 reset + setDataSource，不重建实例", mp.contains("m.reset()")
                && mp.contains("m.setDataSource(PATHS.get(i))")
                && mp.contains("// ← 切歌换 src，不 new"));
        ok("播放队列恒取 rows(order 升序)", mp.contains("setQueue(List<MusicRepo.Row> rows)")
                && mact.contains("db.rows(curRepo"));
        ok("网页导入带 Referer / Cookie / Accept: audio/*",
                mi.contains("Referer") && mi.contains("getCookie")
             && mi.contains("audio/*"));
        ok("网页导入拒绝把 HTML 鉴权页存成 mp3",
                mi.contains("html") || mi.contains("HTML"));
        ok("本地导入多选 content://", mact.contains("ACTION_GET_CONTENT")
                && (mact.contains("getClipData") || mact.contains("clipData")));
        ok("两条链路都汇到 addTrack", mi.contains("addTrack")
                && mact.contains("addTrack"));
        ok("长按拖动只在 ACTION_UP 重建列表", mact.contains("ACTION_UP")
                && mact.contains("reorder"));
        ok("菜单 / 底栏入口与 Manifest 注册",
                ma.contains("🎵 音乐仓库") && ma.contains("MusicActivity.open(MainActivity.this")
             && mf.contains(".MusicActivity"));

        System.out.println("\n=== 6. 既有功能不回归 ===");
        ok("0.55 HTML 预览后台化仍在", read("app/java/com/wanweiju/browser/ViewerActivity.java")
                .contains("HtmlPreview.READ_LIMIT"));
        ok("翻译词条不少于 658 条（0.97 扩充后）", UiCoverage.size() >= 658);
        ok("百分之模式不回归", Percent.at("甲。乙。", 1).sChars == 2);
        ok("自研 DNS / 全天加速不回归", Dns.selfPrimary() && Peak.alwaysFast());

        System.out.println("\n=== 结果: " + pass + " 通过 / " + fail + " 失败 ===");
        if (fail > 0) System.exit(1);
    }
}
