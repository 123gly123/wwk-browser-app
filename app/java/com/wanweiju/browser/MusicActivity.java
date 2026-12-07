
package com.wanweiju.browser;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.DialogInterface;
import android.content.Intent;
import android.graphics.Color;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * 0.56 音乐仓库：无数个歌单 + 一个全局播放器 + 两条导入链路。
 *
 * 仓库：新建 / 重命名 / 删除 / 清空；同一首歌可挂进多个仓库。
 * 列表：网页 / 本地角标、按歌名搜、按加入时间倒序看、长按拖动改 order。
 * 播放：顺序（order 升序，到尾停）/ 单曲循环 / 随机避己，共用 MusicPlayer 单例。
 *
 * 触摸期间绝不改视图树（0.46 的教训）：拖动只高亮目标行，
 * ACTION_UP 才真正 reorder 并重建列表。
 */
public class MusicActivity extends Activity implements MusicPlayer.Listener {

    private MusicRepo db;
    private long curRepo = -1;
    private String pickKind = "";   // 0.70：相册/音频库/文件管理器，给无后缀的 content:// 补扩展名
    private String query = "";
    private boolean byAddedDesc = false;
    private String pageUrl = "";

    private LinearLayout repoStrip, listBox, playerBox;
    private HorizontalScrollView repoScroll;
    private TextView playerTitle, playerTime, headInfo;
    private Button playBtn, modeBtn, sortBtn;
    private SeekBar seek;
    private EditText search;

    private final List<Long> rowIds = new ArrayList<Long>();
    private final List<View> rowViews = new ArrayList<View>();
    private final Handler ui = new Handler();
    private Runnable longPress;
    private boolean dragging = false;
    private int dragFrom = -1, dragTo = -1;
    private float downY = 0f;
    private long downTrack = -1;

    public static void open(Activity a, String pageUrl) {
        Intent i = new Intent(a, MusicActivity.class);
        i.putExtra("pageUrl", pageUrl == null ? "" : pageUrl);
        a.startActivity(i);
    }

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        pageUrl = getIntent().getStringExtra("pageUrl");
        if (pageUrl == null) pageUrl = "";
        db = MusicFiles.load(this);
        if (!db.repos.isEmpty()) curRepo = db.repos.get(0).id;
        buildUi();
        MusicPlayer.setRate(PlaybackRate.read(this));   // 0.74：启动恢复上次倍速
        MusicPlayer.setListener(this);
        refreshQueue();
        render();
        // 从底部嗅探条直接带地址进来时，先问导入哪个仓库
        final String pending = getIntent().getStringExtra("pendingUrl");
        if (pending != null && pending.length() > 0)
            ui.postDelayed(new Runnable() {
                public void run() { chooseRepoAndImport(pending); }
            }, 300);
    }

    private void buildUi() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Util.BG);
        int p = Util.dp(this, 10);

        LinearLayout head = new LinearLayout(this);
        head.setOrientation(LinearLayout.VERTICAL);
        head.setBackgroundColor(Util.CARD);
        head.setPadding(p, p, p, p);
        head.addView(Util.tv(this, "🎵 音乐仓库", 18, Util.TEXT));
        headInfo = Util.tv(this, "", 11, Util.SUB);
        headInfo.setPadding(0, Util.dp(this, 4), 0, Util.dp(this, 6));
        head.addView(headInfo);

        head.addView(toolRow(new String[] { "＋ 新建仓库", "✎ 重命名", "🗑 删除", "🧹 清空" },
            new int[] { 1, 2, 3, 4 }));
        head.addView(toolRow(new String[] { "＋ 本地导入", "＋ 从曲库添加", "📡 导入本页音频", "⇅ 排序" },
            new int[] { 5, 6, 7, 8 }));
        // 0.70：相册 / 系统媒体库导入，和文件管理器分开一个明确入口
        head.addView(toolRow(new String[] { "⏩ 倍速", "🖼 从相册 / 媒体库导入", "📁 只从文件管理器选" },
            new int[] { 10, 9, 5 }));

        search = Util.edit(this, "🔍 搜歌名");
        search.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
            public void onTextChanged(CharSequence s, int a, int b, int c) {}
            public void afterTextChanged(Editable s) {
                query = s == null ? "" : s.toString();
                renderList();
            }
        });
        head.addView(search, new LinearLayout.LayoutParams(-1, -2));
        root.addView(head, new LinearLayout.LayoutParams(-1, -2));

        repoScroll = new HorizontalScrollView(this);
        repoStrip = new LinearLayout(this);
        repoStrip.setOrientation(LinearLayout.HORIZONTAL);
        repoStrip.setPadding(p, Util.dp(this, 6), p, Util.dp(this, 6));
        repoScroll.addView(repoStrip);
        root.addView(repoScroll, new LinearLayout.LayoutParams(-1, -2));

        playerBox = new LinearLayout(this);
        playerBox.setOrientation(LinearLayout.VERTICAL);
        playerBox.setBackgroundColor(Util.CARD);
        playerBox.setPadding(p, Util.dp(this, 8), p, Util.dp(this, 8));
        playerTitle = Util.tv(this, "（未选择曲目）", 14, Util.TEXT);
        playerTitle.setSingleLine(true);
        playerBox.addView(playerTitle);
        playerTime = Util.tv(this, "00:00 / 00:00 · 顺序播放 · 全局唯一播放器", 11, Util.SUB);
        playerBox.addView(playerTime);

        LinearLayout ctrl = new LinearLayout(this);
        ctrl.setOrientation(LinearLayout.HORIZONTAL);
        ctrl.setPadding(0, Util.dp(this, 6), 0, 0);
        modeBtn = small("⇄ 顺序播放", new View.OnClickListener() {
            public void onClick(View v) {
                MusicPlayer.setMode(PlayOrder.cycle(MusicPlayer.mode()));
                refreshPlayer();
            }
        });
        ctrl.addView(modeBtn);
        ctrl.addView(small("⏮", new View.OnClickListener() {
            public void onClick(View v) { MusicPlayService.ensure(MusicActivity.this); MusicPlayer.prev(); }
        }));
        playBtn = small("▶", new View.OnClickListener() {
            public void onClick(View v) {
                MusicPlayService.ensure(MusicActivity.this);
                MusicPlayer.toggle();
            }
        });
        ctrl.addView(playBtn);
        ctrl.addView(small("⏭", new View.OnClickListener() {
            public void onClick(View v) { MusicPlayService.ensure(MusicActivity.this); MusicPlayer.next(); }
        }));
        ctrl.addView(small("⏹", new View.OnClickListener() {
            public void onClick(View v) {
                MusicPlayer.stop();
                MusicPlayService.shutdown(MusicActivity.this);
            }
        }));
        ctrl.addView(small("🎬 看画面", new View.OnClickListener() {
            public void onClick(View v) {
                int i = MusicPlayer.index();
                if (i < 0 || !MusicFiles.isVideoName(MusicPlayer.title())) {
                    Util.toast(MusicActivity.this, "当前不是视频曲目；先点一首 MP4 / 视频");
                    return;
                }
                MusicVideoActivity.open(MusicActivity.this, i);
            }
        }));
        playerBox.addView(ctrl, new LinearLayout.LayoutParams(-1, -2));

        seek = new SeekBar(this);
        seek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            public void onProgressChanged(SeekBar s, int progress, boolean fromUser) {
                if (fromUser) MusicPlayer.seek(progress);
            }
            public void onStartTrackingTouch(SeekBar s) {}
            public void onStopTrackingTouch(SeekBar s) {}
        });
        playerBox.addView(seek, new LinearLayout.LayoutParams(-1, -2));
        playerBox.addView(Util.tv(this,
            "切歌只做 reset + setDataSource，不新建第二个播放器；后台播放由前台服务保活（通知栏可控制），MP4 点「🎬 看画面」。",
            10, Util.SUB));
        root.addView(playerBox, new LinearLayout.LayoutParams(-1, -2));

        LinearLayout listHead = new LinearLayout(this);
        listHead.setOrientation(LinearLayout.HORIZONTAL);
        listHead.setPadding(p, Util.dp(this, 8), p, 0);
        sortBtn = small("⇅ 导入顺序 ↑", new View.OnClickListener() {
            public void onClick(View v) {
                byAddedDesc = !byAddedDesc;
                renderList();
            }
        });
        listHead.addView(sortBtn);
        root.addView(listHead, new LinearLayout.LayoutParams(-1, -2));

        listBox = new LinearLayout(this);
        listBox.setOrientation(LinearLayout.VERTICAL);
        listBox.setPadding(p, Util.dp(this, 4), p, p);
        attachDrag();
        ScrollView sv = new ScrollView(this);
        sv.addView(listBox);
        root.addView(sv, new LinearLayout.LayoutParams(-1, 0, 1));
        setContentView(root);
    }

    private LinearLayout toolRow(String[] labels, final int[] acts) {
        LinearLayout r = new LinearLayout(this);
        r.setOrientation(LinearLayout.HORIZONTAL);
        r.setPadding(0, Util.dp(this, 3), 0, Util.dp(this, 3));
        for (int i = 0; i < labels.length; i++) {
            final int a = acts[i];
            Button b = small(labels[i], new View.OnClickListener() {
                public void onClick(View v) { action(a); }
            });
            r.addView(b);
        }
        return r;
    }

    private Button small(String s, View.OnClickListener c) {
        Button b = Util.ghost(this, s);
        b.setTextSize(11);
        b.setMinHeight(Util.dp(this, 36));
        b.setMinimumWidth(0);
        b.setPadding(Util.dp(this, 8), Util.dp(this, 4), Util.dp(this, 8), Util.dp(this, 4));
        b.setLayoutParams(new LinearLayout.LayoutParams(0, Util.dp(this, 36), 1));
        b.setOnClickListener(c);
        return b;
    }

    /* ------------------------------ 动作 ------------------------------ */
    private void action(int a) {
        switch (a) {
            case 1: newRepo(); break;
            case 2: renameRepo(); break;
            case 3: deleteRepo(); break;
            case 4: clearRepo(); break;
            case 5: localImport(); break;
            case 6: fromLibrary(); break;
            case 7: sniffImport(); break;
            case 8:
                byAddedDesc = !byAddedDesc; renderList(); break;
            case 9: albumImport(); break;
            case 10:
                PlaybackRate.showDialog(this, new Runnable() { public void run() {
                    MusicPlayer.setRate(PlaybackRate.read(MusicActivity.this));
                    Util.toast(MusicActivity.this, MusicPlayer.rateNote());
                }});
                break;
        }
    }

    private void newRepo() {
        final EditText e = Util.edit(this, "仓库名（可建无数个）");
        new AlertDialog.Builder(this).setTitle("新建仓库").setView(e)
            .setPositiveButton("创建", new DialogInterface.OnClickListener() {
                public void onClick(DialogInterface d, int w) {
                    long id = db.addRepo(e.getText().toString());
                    if (id < 0) { Util.toast(MusicActivity.this, "名字不能为空"); return; }
                    curRepo = id; save(); render();
                }
            }).setNegativeButton("取消", null).show();
    }

    private void renameRepo() {
        final MusicRepo.Repo r = db.repoById(curRepo);
        if (r == null) { Util.toast(this, "先建一个仓库"); return; }
        final EditText e = Util.edit(this, "新名字");
        e.setText(r.name);
        new AlertDialog.Builder(this).setTitle("重命名仓库").setView(e)
            .setPositiveButton("保存", new DialogInterface.OnClickListener() {
                public void onClick(DialogInterface d, int w) {
                    if (!db.renameRepo(curRepo, e.getText().toString())) {
                        Util.toast(MusicActivity.this, "名字不能为空"); return;
                    }
                    save(); render();
                }
            }).setNegativeButton("取消", null).show();
    }

    private void deleteRepo() {
        final MusicRepo.Repo r = db.repoById(curRepo);
        if (r == null) { Util.toast(this, "没有仓库可删"); return; }
        new AlertDialog.Builder(this).setTitle("删除仓库「" + r.name + "」")
            .setMessage("只删这个仓库和它的排序，曲目文件与其它仓库里的同一首歌都保留。")
            .setPositiveButton("删除", new DialogInterface.OnClickListener() {
                public void onClick(DialogInterface d, int w) {
                    db.deleteRepo(curRepo);
                    curRepo = db.repos.isEmpty() ? -1 : db.repos.get(0).id;
                    save(); refreshQueue(); render();
                }
            }).setNegativeButton("取消", null).show();
    }

    private void clearRepo() {
        final MusicRepo.Repo r = db.repoById(curRepo);
        if (r == null) { Util.toast(this, "没有仓库可清空"); return; }
        new AlertDialog.Builder(this).setTitle("清空「" + r.name + "」")
            .setMessage("移除这个仓库里所有曲目，但文件和其它仓库不受影响。")
            .setPositiveButton("清空", new DialogInterface.OnClickListener() {
                public void onClick(DialogInterface d, int w) {
                    db.clearRepo(curRepo); save(); refreshQueue(); render();
                }
            }).setNegativeButton("取消", null).show();
    }

    /** 0.70：从相册 / 系统媒体库导入。三个来源都走 req=64，结果处理完全复用 */
    private void albumImport() {
        if (curRepo < 0) { Util.toast(this, "先建一个仓库"); return; }
        final String[] names = {
            "📷 相册 / 图库（选视频 MP4，进仓库后能后台播）",
            "🎵 系统音频库（媒体扫描到的 mp3 / m4a / flac）",
            "📁 文件管理器（原来的全格式选择）"
        };
        new AlertDialog.Builder(this).setTitle("从相册 / 媒体库导入到〔" + repoName() + "〕")
            .setItems(names, new DialogInterface.OnClickListener() {
                public void onClick(DialogInterface d, int w) {
                    if (w == 0) pickFrom("video");
                    else if (w == 1) pickFrom("audio");
                    else localImport();
                }
            }).setNegativeButton("取消", null).show();
    }

    /** MediaStore 的 content URI 用字符串拼，不依赖精简 android.jar 里可能缺的常量 */
    private void pickFrom(final String kind) {
        pickKind = kind;
        boolean video = "video".equals(kind);
        String dataUri = video ? "content://media/external/video/media"
                              : "content://media/external/audio/media";
        try {
            // ACTION_PICK + MediaStore URI：国产 ROM 的相册 / 图库一般直接响应
            Intent i = new Intent(Intent.ACTION_PICK);
            i.setDataAndType(android.net.Uri.parse(dataUri), video ? "video/*" : "audio/*");
            i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            try { i.putExtra("android.intent.extra.ALLOW_MULTIPLE", true); } catch (Throwable ignore) {}
            startActivityForResult(Intent.createChooser(i,
                    video ? "从相册 / 图库选视频" : "从系统音频库选音乐"), 64);
        } catch (Throwable e) {
            try {
                Intent i = new Intent(Intent.ACTION_GET_CONTENT);
                i.setType(video ? "video/*" : "audio/*");
                i.addCategory(Intent.CATEGORY_OPENABLE);
                i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                try { i.putExtra("android.intent.extra.ALLOW_MULTIPLE", true); } catch (Throwable ignore) {}
                startActivityForResult(Intent.createChooser(i, "选择" + (video ? "视频" : "音频")), 64);
            } catch (Throwable e2) {
                Util.toast(this, "这台设备没有可用的相册 / 媒体库入口，请改用「＋ 本地导入」");
                localImport();
            }
        }
    }

    private void localImport() {
        if (curRepo < 0) { Util.toast(this, "先建一个仓库"); return; }
        try {
            Intent i = new Intent(Intent.ACTION_GET_CONTENT);
            i.setType("*/*");   // 0.68：音频 + MP4 视频都收，按后缀过滤
            i.addCategory(Intent.CATEGORY_OPENABLE);
            try { i.putExtra("android.intent.extra.MIME_TYPES",
                    new String[] { "audio/*", "video/*" }); } catch (Throwable ignore) {}
            // 精简 android.jar 没有 EXTRA_ALLOW_MULTIPLE 常量，写官方字面量（API18+）
            try { i.putExtra("android.intent.extra.ALLOW_MULTIPLE", true); } catch (Throwable ignore) {}
            startActivityForResult(Intent.createChooser(i, "选 mp3 / wav / m4a / mp4 等音频或视频"), 64);
        } catch (Throwable e) {
            Intent i = new Intent(Intent.ACTION_GET_CONTENT);
            i.setType("*/*"); i.addCategory(Intent.CATEGORY_OPENABLE);
            startActivityForResult(Intent.createChooser(i, "选择音频文件"), 64);
        }
    }

    @Override protected void onActivityResult(int req, int res, Intent data) {
        if (req != 64 || res != RESULT_OK || data == null) return;
        final List<Uri> uris = new ArrayList<Uri>();
        try {
            if (data.getClipData() != null) {
                for (int i = 0; i < data.getClipData().getItemCount(); i++) {
                    Uri u = data.getClipData().getItemAt(i).getUri();
                    if (u != null) uris.add(u);
                }
            }
        } catch (Throwable ignore) {}
        if (uris.isEmpty() && data.getData() != null) uris.add(data.getData());
        if (uris.isEmpty()) { Util.toast(this, "没有选到文件"); return; }

        final long repo = curRepo;
        new Thread(new Runnable() {
            public void run() {
                int ok = 0, skip = 0, imgSkip = 0;
                StringBuilder err = new StringBuilder();
                for (Uri u : uris) {
                    try {
                        String n = displayName(u);
                        String mime = "";
                        try { mime = MusicActivity.this.getContentResolver().getType(u); }
                        catch (Throwable ignore) {}
                        if (mime != null && mime.toLowerCase(Locale.US).startsWith("image/")) {
                            imgSkip++; continue;     // 相册里的照片不是歌，明确计数
                        }
                        if (n.length() == 0 || !MusicFiles.isMediaName(n)) { skip++; continue; }
                        java.io.File f = MusicFiles.copyLocal(MusicActivity.this, u, n);
                        MusicRepo d = MusicFiles.load(MusicActivity.this);
                        if (d.addTrack(repo, n, f.getAbsolutePath(), MusicRepo.LOCAL, "") < 0) {
                            skip++; continue;
                        }
                        MusicFiles.save(MusicActivity.this, d);
                        ok++;
                    } catch (Throwable e) { err.append(e.getMessage()).append("；"); }
                }
                final int fok = ok, fskip = skip, fimg = imgSkip;
                final String why = err.toString();
                ui.post(new Runnable() {
                    public void run() {
                        db = MusicFiles.load(MusicActivity.this);
                        refreshQueue(); render();
                        Util.toast(MusicActivity.this, "导入 " + fok + " 首"
                            + (fskip > 0 ? "，跳过 " + fskip + " 个非音频/视频" : "")
                            + (fimg > 0 ? "，跳过 " + fimg + " 张照片（相册里的图片不是歌）" : "")
                            + (why.length() > 0 ? "；失败：" + why : ""));
                    }
                });
            }
        }, "wwj-music-local").start();
    }

    /** 0.70：相册里常只有 VID_20261126_193000 这种无后缀名，按 MIME 补；
     *  图片返回空串，调用方明确跳过（不假装把照片当歌导入）。 */
    private String displayName(Uri u) {
        String raw = null;
        android.database.Cursor c = null;
        try {
            c = getContentResolver().query(u, null, null, null, null);
            if (c != null && c.moveToFirst()) {
                int i = c.getColumnIndex("_display_name");
                if (i >= 0) { String s = c.getString(i); if (s != null) raw = s; }
            }
        } catch (Throwable ignore) {}
        finally { if (c != null) try { c.close(); } catch (Throwable ignore) {} }
        String mime = "";
        try { mime = getContentResolver().getType(u); } catch (Throwable ignore) {}
        if (mime == null) mime = "";
        String n = MusicFiles.ensureMediaName(raw, mime);
        if (n.length() > 0) return n;
        // MediaStore 不给 _display_name 也不给 MIME 时，按来源给一个可用名字
        if (raw != null && MusicFiles.isMediaName(raw)) return MusicFiles.safeName(raw);
        String fallback = "video".equals(pickKind) ? "album_video.mp4" : "album_audio.mp3";
        return MusicFiles.ensureMediaName(fallback, "video".equals(pickKind) ? "video/mp4" : "audio/mpeg");
    }

    private void fromLibrary() {
        if (curRepo < 0) { Util.toast(this, "先建一个仓库"); return; }
        final List<MusicRepo.Track> others = db.otherTracks(curRepo);
        if (others.isEmpty()) { Util.toast(this, "曲库里没有还没进这个仓库的歌"); return; }
        String[] names = new String[others.size()];
        for (int i = 0; i < others.size(); i++)
            names[i] = others.get(i).title + "  〔" + MusicRepo.badge(others.get(i).origin) + "〕";
        new AlertDialog.Builder(this).setTitle("从曲库添加（同一首歌可进多个仓库）")
            .setItems(names, new DialogInterface.OnClickListener() {
                public void onClick(DialogInterface d, int w) {
                    db.linkTrack(curRepo, others.get(w).id);
                    save(); refreshQueue(); render();
                }
            }).setNegativeButton("取消", null).show();
    }

    private void sniffImport() {
        if (curRepo < 0) { Util.toast(this, "先建一个仓库"); return; }
        final List<MediaSniff.Hit> hits = new ArrayList<MediaSniff.Hit>();
        for (MediaSniff.Hit h : MediaSniff.get(pageUrl))
            if ((h.kind == MediaSniff.AUDIO || h.kind == MediaSniff.VIDEO) && h.direct) hits.add(h);
        if (hits.isEmpty()) {
            new AlertDialog.Builder(this).setTitle("本页还没嗅探到音频")
                .setMessage("回到网页播放一下音频，或先在菜单「🎬 嗅探本页媒体」重新扫一次。\n\n"
                    + "内核在资源请求回调里只记录地址、不改响应；blob: / MSE 没有直链的会明确跳过。")
                .setPositiveButton("知道了", null).show();
            return;
        }
        String[] names = new String[hits.size()];
        for (int i = 0; i < hits.size(); i++) names[i] = hits.get(i).name;
        new AlertDialog.Builder(this).setTitle("📡 导入本页音频到〔" + repoName() + "〕")
            .setItems(names, new DialogInterface.OnClickListener() {
                public void onClick(DialogInterface d, int w) {
                    doWebImport(hits.get(w).url, curRepo);
                }
            }).setNegativeButton("取消", null).show();
    }

    /** 底部嗅探条点进来：先选仓库，再带 Referer / Cookie 下载 */
    private void chooseRepoAndImport(final String url) {
        if (db.repos.isEmpty()) { Util.toast(this, "先建一个仓库再导入"); return; }
        String[] names = new String[db.repos.size()];
        for (int i = 0; i < db.repos.size(); i++) names[i] = db.repos.get(i).name;
        new AlertDialog.Builder(this).setTitle("导入到哪个仓库？")
            .setItems(names, new DialogInterface.OnClickListener() {
                public void onClick(DialogInterface d, int w) {
                    doWebImport(url, db.repos.get(w).id);
                }
            }).setNegativeButton("取消", null).show();
    }

    private void doWebImport(String url, final long repoId) {
        Util.toast(this, "正在带 Referer / Cookie 取回音频…");
        MusicImport.asyncImport(getApplicationContext(), url, pageUrl, repoId,
            new MusicImport.Callback() {
                public void done(final boolean ok, final String msg) {
                    ui.post(new Runnable() {
                        public void run() {
                            db = MusicFiles.load(MusicActivity.this);
                            curRepo = repoId;
                            refreshQueue(); render();
                            Util.toast(MusicActivity.this, msg);
                        }
                    });
                }
            });
    }

    /* ------------------------------ 渲染 ------------------------------ */
    private void save() { MusicFiles.save(this, db); }

    private void render() {
        renderRepos();
        renderList();
        refreshPlayer();
    }

    private String repoName() {
        MusicRepo.Repo r = db.repoById(curRepo);
        return r == null ? "（无仓库）" : r.name;
    }

    private void renderRepos() {
        repoStrip.removeAllViews();
        if (db.repos.isEmpty()) {
            repoStrip.addView(Util.tv(this, "还没有仓库，点「＋ 新建仓库」建一个", 12, Util.SUB));
            return;
        }
        for (final MusicRepo.Repo r : db.repos) {
            Button b = new Button(this);
            b.setText((r.id == curRepo ? "● " : "○ ") + r.name);
            b.setAllCaps(false);
            b.setTextSize(12);
            b.setTextColor(r.id == curRepo ? Color.WHITE : Util.ACCENT);
            b.setBackgroundColor(r.id == curRepo ? Util.ACCENT : Util.CARD);
            b.setPadding(Util.dp(this, 10), Util.dp(this, 4), Util.dp(this, 10), Util.dp(this, 4));
            b.setMinHeight(Util.dp(this, 36)); b.setMinimumWidth(0);
            b.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) { curRepo = r.id; render(); }
            });
            repoStrip.addView(b);
        }
    }

    private void renderList() {
        listBox.removeAllViews(); rowIds.clear(); rowViews.clear();
        sortBtn.setText(byAddedDesc ? "⇅ 加入时间 ↓" : "⇅ 导入顺序 ↑");
        headInfo.setText("仓库 " + db.repos.size() + " 个 · 曲库 " + db.tracks.size()
            + " 首 · 当前〔" + repoName() + "〕显示 " + db.rows(curRepo, query, byAddedDesc).size()
            + " 首 · 长按可拖动排序");
        if (curRepo < 0) {
            listBox.addView(Util.tv(this, "先建一个仓库，再用「＋ 本地导入」或网页嗅探加歌。", 13, Util.TEXT));
            return;
        }
        List<MusicRepo.Row> rows = db.rows(curRepo, query, byAddedDesc);
        if (rows.isEmpty()) {
            listBox.addView(Util.tv(this, query.length() > 0 ? "没有匹配「" + query + "」的歌" :
                "这个仓库还是空的。网页里播放音频时底部会弹导入条，或点「＋ 本地导入」。",
                13, Util.TEXT));
            return;
        }
        int qp = 0;
        List<MusicRepo.Row> queueRows = db.rows(curRepo, "", false);
        for (final MusicRepo.Row r : rows) {
            int posInQueue = -1;
            for (int k = 0; k < queueRows.size(); k++)
                if (queueRows.get(k).trackId == r.trackId) { posInQueue = k; break; }
            final int pos = posInQueue;
            final int shownNo = ++qp;

            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setBackgroundColor(Util.CARD);
            row.setPadding(Util.dp(this, 8), Util.dp(this, 8), Util.dp(this, 8), Util.dp(this, 8));
            row.setGravity(Gravity.CENTER_VERTICAL);

            LinearLayout info = new LinearLayout(this);
            info.setOrientation(LinearLayout.VERTICAL);
            TextView t = Util.tv(this, "#" + r.order + "  " + r.title, 13, Util.TEXT);
            t.setSingleLine(true);
            info.addView(t);
            String meta = "〔" + MusicRepo.badge(r.origin) + "〕 · "
                    + MusicFiles.mediaBadge(r.title) + " · " + shortTime(r.addedAt)
                    + (MusicFiles.exists(r.path) ? "" : " · ⚠ 文件已不在");
            info.addView(Util.tv(this, meta, 10, Util.SUB));
            row.addView(info, new LinearLayout.LayoutParams(0, -2, 1));

            row.addView(tiny("▶", new View.OnClickListener() {
                public void onClick(View v) {
                    if (pos >= 0) {
                        MusicPlayService.ensure(MusicActivity.this);
                        if (MusicFiles.isVideoName(r.title)) MusicVideoActivity.open(MusicActivity.this, pos);
                        else MusicPlayer.playAt(pos);
                    } else Util.toast(MusicActivity.this, "这首的文件已不在，不能播放");
                }
            }));
            row.addView(tiny("↑", new View.OnClickListener() {
                public void onClick(View v) {
                    if (db.reorder(curRepo, r.trackId, r.order - 1)) { save(); refreshQueue(); renderList(); }
                }
            }));
            row.addView(tiny("↓", new View.OnClickListener() {
                public void onClick(View v) {
                    if (db.reorder(curRepo, r.trackId, r.order + 1)) { save(); refreshQueue(); renderList(); }
                }
            }));
            row.addView(tiny("⋯", new View.OnClickListener() {
                public void onClick(View v) { rowMenu(r); }
            }));

            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
            lp.bottomMargin = Util.dp(this, 4);
            listBox.addView(row, lp);
            rowIds.add(r.trackId);
            rowViews.add(row);
        }
    }

    private Button tiny(String s, View.OnClickListener c) {
        Button b = new Button(this);
        b.setText(s); b.setAllCaps(false); b.setTextSize(12);
        b.setTextColor(Util.ACCENT); b.setBackgroundColor(0x00000000);
        b.setMinWidth(Util.dp(this, 34)); b.setMinimumWidth(0);
        b.setMinHeight(Util.dp(this, 34));
        b.setPadding(0, 0, 0, 0);
        b.setOnClickListener(c);
        return b;
    }

    private void rowMenu(final MusicRepo.Row r) {
        String[] it = { "从本仓库移除", "添加到另一个仓库…", "用系统播放器打开", "看来源地址" };
        new AlertDialog.Builder(this).setTitle(r.title).setItems(it,
            new DialogInterface.OnClickListener() {
                public void onClick(DialogInterface d, int w) {
                    if (w == 0) {
                        db.unlink(curRepo, r.trackId); save(); refreshQueue(); renderList();
                    } else if (w == 1) {
                        final List<MusicRepo.Repo> rs = new ArrayList<MusicRepo.Repo>();
                        for (MusicRepo.Repo x : db.repos) if (x.id != curRepo) rs.add(x);
                        if (rs.isEmpty()) { Util.toast(MusicActivity.this, "先再建一个仓库"); return; }
                        String[] ns = new String[rs.size()];
                        for (int i = 0; i < rs.size(); i++) ns[i] = rs.get(i).name;
                        new AlertDialog.Builder(MusicActivity.this).setTitle("添加到")
                            .setItems(ns, new DialogInterface.OnClickListener() {
                                public void onClick(DialogInterface dd, int ww) {
                                    db.linkTrack(rs.get(ww).id, r.trackId);
                                    save(); render();
                                }
                            }).setNegativeButton("取消", null).show();
                    } else if (w == 2) {
                        try { Store.systemOpen(MusicActivity.this, new java.io.File(r.path)); }
                        catch (Throwable e) { Util.toast(MusicActivity.this, "打不开：" + e.getMessage()); }
                    } else {
                        new AlertDialog.Builder(MusicActivity.this).setTitle("来源")
                            .setMessage(MusicRepo.WEB.equals(r.origin)
                                ? "网页嗅探导入：\n" + (r.sourceUrl.length() > 0 ? r.sourceUrl : "（无地址）")
                                : "本地文件导入：\n" + r.path)
                            .setPositiveButton("知道了", null).show();
                    }
                }
            }).setNegativeButton("取消", null).show();
    }

    private static String shortTime(long ms) {
        try { return new java.text.SimpleDateFormat("MM-dd HH:mm")
                .format(new java.util.Date(ms)); } catch (Throwable e) { return ""; }
    }

    /* ------------------------------ 长按拖动 ------------------------------ */
    /** 触摸期间只高亮，不改视图树；UP 才 reorder + 重建（避免丢掉本次 DOWN→UP） */
    private void attachDrag() {
        listBox.setOnTouchListener(new View.OnTouchListener() {
            public boolean onTouch(View v, MotionEvent e) {
                switch (e.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN:
                        downY = e.getY();
                        cancelLongPress();
                        longPress = new Runnable() {
                            public void run() {
                                int from = rowAt(downY);
                                if (from >= 0 && from < rowIds.size()) {
                                    dragging = true; dragFrom = from; dragTo = from;
                                    downTrack = rowIds.get(from);
                                    highlight(dragTo);
                                    Util.toast(MusicActivity.this, "拖动中：移到目标位置松手即可改顺序");
                                }
                            }
                        };
                        ui.postDelayed(longPress, 450);
                        return dragging;
                    case MotionEvent.ACTION_MOVE:
                        if (!dragging) {
                            if (Math.abs(e.getY() - downY) > Util.dp(MusicActivity.this, 12))
                                cancelLongPress();
                            return false;
                        }
                        int to = rowAt(e.getY());
                        if (to >= 0 && to != dragTo) { dragTo = to; highlight(dragTo); }
                        return true;
                    case MotionEvent.ACTION_UP:
                    case MotionEvent.ACTION_CANCEL:
                        cancelLongPress();
                        if (dragging) {
                            dragging = false;
                            if (dragTo != dragFrom && downTrack >= 0) {
                                if (db.reorder(curRepo, downTrack, dragTo)) {
                                    save(); refreshQueue(); renderList();
                                }
                            } else renderList();
                            dragFrom = dragTo = -1; downTrack = -1;
                            return true;
                        }
                        return false;
                }
                return false;
            }
        });
    }

    private void cancelLongPress() {
        if (longPress != null) { ui.removeCallbacks(longPress); longPress = null; }
    }
    private int rowAt(float y) {
        for (int i = 0; i < rowViews.size(); i++) {
            View v = rowViews.get(i);
            if (y >= v.getTop() && y <= v.getBottom()) return i;
        }
        return -1;
    }
    private void highlight(int at) {
        for (int i = 0; i < rowViews.size(); i++)
            rowViews.get(i).setBackgroundColor(i == at ? 0x33406AD8 : Util.CARD);
    }

    /* ------------------------------ 播放器 ------------------------------ */
    private void refreshQueue() {
        MusicPlayer.setQueue(db.rows(curRepo, "", false));   // 播放队列恒为 order 升序
    }

    private void refreshPlayer() {
        if (playerTitle == null) return;
        // 0.79：曲名与倍速档位都摊开写，不再只给一个光秃秃的标题
        playerTitle.setText((MusicPlayer.isPlaying() ? "▶ " : "⏸ ")
                + MusicPlayer.title() + "\n"
                + PlaybackRate.fullLabel(MusicPlayer.rate()) + " · " + MusicPlayer.rateNote());
        playerTitle.setTextSize(14);
        playBtn.setText(MusicPlayer.isPlaying() ? "⏸" : "▶");
        modeBtn.setText(PlayOrder.label(MusicPlayer.mode()));
        int d = MusicPlayer.duration(), p = MusicPlayer.position();
        seek.setMax(Math.max(d, 1));
        seek.setProgress(Math.min(p, Math.max(1, seek.getMax())));
        playerTime.setText(mmss(p) + " / " + mmss(d) + " · "
            + PlayOrder.label(MusicPlayer.mode()) + " · " + PlaybackRate.fullLabel(MusicPlayer.rate())
            + " · 全局唯一播放器");
    }

    private static String mmss(int ms) {
        if (ms < 0) return "--:--";
        int s = ms / 1000;
        return String.format(java.util.Locale.US, "%02d:%02d", s / 60, s % 60);
    }

    public void onChange() { refreshPlayer(); }
    public void onTick() { refreshPlayer(); }
    public void onError(final String why) {
        new AlertDialog.Builder(this).setTitle("播放不了").setMessage(why)
            .setPositiveButton("知道了", null).show();
    }

    /** 0.68：Activity 退出不停止播放，但解绑监听避免持有已销毁的界面 */
    @Override protected void onDestroy() {
        cancelLongPress();
        MusicPlayer.setListener(null);   // 解绑界面引用；播放本身继续，由前台服务保活
        super.onDestroy();
    }
}

