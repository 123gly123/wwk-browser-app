
package com.wanweiju.browser;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ClipData;
import android.content.DialogInterface;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.text.InputType;
import android.text.SpannableString;
import android.text.style.BackgroundColorSpan;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.util.List;
import java.util.Locale;

/**
 * 0.63：图书馆 —— 公版古文 / 诗词 / 四大名著开篇，外加「导入本地 TXT 全文」。
 *
 * 导入的全文按回 / 章切分，列表给章节目录，阅读时只渲染当前章：
 * 不把百万字一次塞进 TextView（沿用 0.55 的大文件防卡死经验）。
 * 复用 Util 控件与主题配色，跟随深色 / 浅色；不新建浏览器内核、不注入脚本、不联网。
 */
public class LibraryActivity extends Activity {

    private static final int REQ_IMPORT = 77, REQ_PLUGIN = 78;
    /** 0.66：插件页 —— 四大名著不写进 APK，用户下载 TXT 安装。
        0.64 的「国内源」分类已撤：当时只是让实查国内站点，
        不是把 12 站清单做成图书馆里的一栏；实查记录只留在源码与测试里。 */
    private static final int CAT_PLUGINS = 4;
    private String curTitle = "", curText = "";
    private static final int V_LIST = 0, V_CHAPTERS = 1, V_READ = 2;
    private static final int CHAPTER_PAGE = 60;

    private LinearLayout root;
    private int cat = -1, view = V_LIST, chapterPage = 0;
    private String query = "";
    private float sp = 16;
    private boolean immersive = false;
    private String impName = "", impText = "";
    private List<LibraryImport.Chapter> impChapters;
    private boolean impFromPlugin = false;
    /** 0.71 沉浸式阅读：章节定位 / 翻译注释 / 行距 / 书签 / 朗读 */
    private int readChapterIdx = -1, readChapterCount = 0, lineStep = 1;
    private boolean translateOn = false;
    private String readSource = "";
    private android.speech.tts.TextToSpeech tts;
    private String curMeta = "", highlightQuery = "";
    private boolean speaking = false;
    /** 0.75：内置资料书（CAT_WORLD）的章节页状态，与导入 TXT / 插件书互斥 */
    private String inlineBookMeta = "", inlineBookId = "";
    /** 0.73：朗读倍速。默认限制 0.3~2.0；设置里可解除 → 最小 0.01、无硬上限 */
    private float ttsRate = 1.0f;
    private boolean rateUnlimited = false;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        final long tOpen = MicroLog.begin();
        OpLog.add("打开了 图书馆");
        try { sp = Float.parseFloat(Prefs.raw(this, "libSp", "16")); } catch (Throwable ignore) { sp = 16; }
        try { lineStep = Integer.parseInt(Prefs.raw(this, "libLine", "1")); } catch (Throwable ignore) { lineStep = 1; }
        ttsRate = PlaybackRate.read(this);
        rateUnlimited = PlaybackRate.noLimit(this);
        root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Theme.isDark() ? 0xFF0F1420 : 0xFFF7F9FC);
        setContentView(root);
        String op = getIntent().getStringExtra("openPlugin");
        if (op != null && op.length() > 0) { showPluginChapters(op, 0); }
        else showList();
        MicroLog.end(tOpen, "打开了 图书馆");
    }

    private LinearLayout padBox() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        int p = Util.dp(this, 14);
        box.setPadding(p, p, p, p);
        return box;
    }

    private void mount(LinearLayout box) {
        root.removeAllViews();
        ScrollView sv = new ScrollView(this); sv.addView(box);
        root.addView(sv, new LinearLayout.LayoutParams(-1, -2, 1));
    }

    private void clearImmersive() {
        if (immersive) { getWindow().clearFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN); immersive = false; }
    }

    /* ------------------------------------------------------------------ 目录 */

    private void showList() {
        inlineBookMeta = ""; inlineBookId = "";
        view = V_LIST; impName = ""; impText = ""; impChapters = null; impFromPlugin = false;
        clearImmersive();
        LinearLayout box = padBox();
        TextView h = Util.tv(this, "📚 图书馆 · 公有领域作品", 19, Util.TEXT);
        h.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        box.addView(h);
        TextView sub = Util.tv(this, Library.size() + " 部内置 · 古文 / 诗词全文 + 四大名著开篇节选 · 可导入本地 TXT 全文 · 离线不联网", 11, Util.SUB);
        sub.setPadding(0, Util.dp(this, 5), 0, Util.dp(this, 10));
        box.addView(sub);

        final EditText search = Util.edit(this, "搜书名 / 作者 / 正文，例如「明月」「苏轼」");
        search.setInputType(InputType.TYPE_CLASS_TEXT);
        search.setText(query);
        box.addView(search, new LinearLayout.LayoutParams(-1, -2));

        LinearLayout tabs = new LinearLayout(this);
        tabs.setOrientation(LinearLayout.HORIZONTAL);
        // 0.73：插件管理整块搬到独立「🧩 插件」入口，图书馆只管读书
        // 0.88：世界之最移出图书馆，分类只剩 4 类
        String[] names = { "全部", "古文", "诗词", "四大名著", "导入全文" };
        final int[] cats = { -1, Library.CAT_PROSE, Library.CAT_POEM, Library.CAT_FOUR,
                             Library.CAT_IMPORTED };
        for (int i = 0; i < names.length; i++) {
            final int c = cats[i];
            Button t = Util.ghost(this, (cat == c ? "● " : "") + names[i]);
            t.setTextSize(11);
            t.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
                cat = c; query = search.getText().toString(); showList();
            }});
            tabs.addView(t, new LinearLayout.LayoutParams(0, -2, 1));
        }
        box.addView(tabs, new LinearLayout.LayoutParams(-1, -2));
        Button doSearch = Util.btn(this, "搜索");
        doSearch.setTextSize(13);
        doSearch.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
            query = search.getText().toString(); showList();
        }});
        box.addView(doSearch, new LinearLayout.LayoutParams(-1, -2));
        String bm = Prefs.raw(this, "libBookmark", "");
        if (bm.length() > 0) {
            Button resume = Util.ghost(this, "▶ 继续上次阅读 · " + bm);
            resume.setTextSize(12);
            resume.setGravity(Gravity.LEFT | Gravity.CENTER_VERTICAL);
            resume.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { resumeBookmark(); }});
            box.addView(resume, new LinearLayout.LayoutParams(-1, -2));
        }

        TextView note = Util.tv(this, Library.note(), 11, Util.SUB);
        note.setPadding(0, Util.dp(this, 8), 0, Util.dp(this, 10));
        box.addView(note);

        // 0.74：导入的书直接进图书馆首屏，点开即读，不用再回「🧩 插件」或文件选择器
        addMyShelf(box);

        if (cat == Library.CAT_IMPORTED) {
            box.addView(Util.section(this, Library.IMPORTED_LABEL));
            Button imp = Util.btn(this, "＋ 导入本地 TXT 全文（自动按回 / 章分章）");
            imp.setTextSize(13);
            imp.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { pickTxt(); }});
            box.addView(imp, new LinearLayout.LayoutParams(-1, -2));
            TextView inote = Util.tv(this, LibraryImport.note(), 11, Util.SUB);
            inote.setPadding(0, Util.dp(this, 6), 0, Util.dp(this, 8));
            box.addView(inote);
            String[] ns = LibraryImport.names(this);
            TextView cnt = Util.tv(this, "已导入 " + ns.length + " 份（只存本机，可删除）", 12, Util.ACCENT);
            cnt.setPadding(0, 0, 0, Util.dp(this, 8));
            box.addView(cnt);
            for (final String n : ns) {
                LinearLayout row = new LinearLayout(this);
                row.setOrientation(LinearLayout.HORIZONTAL);
                Button open = Util.ghost(this, "📖 " + n);
                open.setTextSize(12);
                open.setGravity(Gravity.LEFT | Gravity.CENTER_VERTICAL);
                open.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { showChapters(n, 0); }});
                row.addView(open, new LinearLayout.LayoutParams(0, -2, 1));
                Button del = Util.ghost(this, "删除");
                del.setTextSize(11);
                del.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
                    LibraryImport.delete(LibraryActivity.this, n);
                    Util.toast(LibraryActivity.this, "已删除 " + n); showList();
                }});
                row.addView(del, new LinearLayout.LayoutParams(-2, -2));
                box.addView(row, new LinearLayout.LayoutParams(-1, -2));
            }
            if (ns.length == 0) box.addView(Util.tv(this, "还没有导入。点上面的按钮选一份公版 TXT 即可离线读全书。", 12, Util.SUB));
        } else {
            List<Library.Book> list = cat < 0 ? Library.search(query) : filter(Library.search(query), cat);
            TextView cnt = Util.tv(this, (list.size() == Library.size() && cat < 0 && query.trim().length() == 0
                    ? "共 " + list.size() + " 部 · " + Library.fullCount() + " 部原文全文 / "
                      + Library.fourCount() + " 部节选"
                    : "匹配 " + list.size() + " 部"), 12, Util.ACCENT);
            cnt.setPadding(0, 0, 0, Util.dp(this, 8));
            box.addView(cnt);
            int lastCat = -2;
            for (final Library.Book bk : list) {
                if (cat < 0 && bk.cat != lastCat) {
                    lastCat = bk.cat;
                    box.addView(Util.section(this, Library.CATS[bk.cat]));
                }
                Button b = Util.ghost(this, "📖 " + bk.label() + " · " + bk.chars() + " 字");
                b.setTextSize(13);
                b.setGravity(Gravity.LEFT | Gravity.CENTER_VERTICAL);
                b.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
                    readChapterIdx = -1; readChapterCount = 0; readSource = "";
                    renderText(bk.title, bk.meta(), bk.text, false);
                }});
                box.addView(b, new LinearLayout.LayoutParams(-1, -2));
            }
            if (list.size() == 0) box.addView(Util.tv(this, "没有匹配的作品，换个词试试。", 13, Util.SUB));
        }

        Button close = Util.ghost(this, "关闭");
        close.setTextSize(13);
        close.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { finish(); }});
        box.addView(close, new LinearLayout.LayoutParams(-1, -2));
        mount(box);
    }

    /**
     * 0.74「作者的书架」：把「导入本地 TXT」与「插件安装的书籍」合并成图书馆首屏区块。
     * 不复制字节，只登记入口；插件页新装的书下次进图书馆自动出现；
     * 点书名直接进章节页 / 正文，一步到位。
     */
    private void addMyShelf(LinearLayout box) {
        final String[] local = LibraryImport.names(this);
        final java.util.List<BookPlugin.Meta> plugs = BookPlugin.list(this);
        int n = local.length + plugs.size();
        box.addView(Util.section(this, "📥 作者的书架 · " + n + " 本（点开直接读）"));
        Button imp = Util.ghost(this, "＋ 导入本地 TXT 到图书馆（自动分章）");
        imp.setTextSize(11);
        imp.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { pickTxt(); }});
        box.addView(imp, new LinearLayout.LayoutParams(-1, -2));
        TextView hint = Util.tv(this, "在「🧩 插件」装好的书会自动出现在这里，不用再回插件页；"
                + "「▶ 继续上次阅读」也能直接跳回上次章节。", 10, Util.SUB);
        hint.setPadding(0, Util.dp(this, 4), 0, Util.dp(this, 6));
        box.addView(hint);
        for (final String s : local) {
            Button b = Util.ghost(this, "📖 " + s + " · 本地 TXT");
            b.setTextSize(12);
            b.setGravity(Gravity.LEFT | Gravity.CENTER_VERTICAL);
            b.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
                showChapters(s, 0);
            }});
            box.addView(b, new LinearLayout.LayoutParams(-1, -2));
        }
        for (final BookPlugin.Meta m : plugs) {
            Button b = Util.ghost(this, "📖 《" + m.title + "》· 插件 · " + m.chars + " 字");
            b.setTextSize(12);
            b.setGravity(Gravity.LEFT | Gravity.CENTER_VERTICAL);
            b.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
                showPluginChapters(m.id, 0);
            }});
            box.addView(b, new LinearLayout.LayoutParams(-1, -2));
        }
        if (n == 0)
            box.addView(Util.tv(this, "还没有导入的书。点上面的按钮选一份 TXT，或去「🧩 插件」装一份，"
                    + "回来这里就会列出。", 11, Util.SUB));
    }

    private static List<Library.Book> filter(List<Library.Book> in, int c) {
        List<Library.Book> r = new java.util.ArrayList<Library.Book>();
        for (Library.Book b : in) if (b.cat == c) r.add(b);
        return r;
    }

    /* ------------------------------------------------------- 导入与章节目录 */

    private void pickTxt() {
        try {
            Intent i = new Intent(Intent.ACTION_GET_CONTENT);
            i.addCategory(Intent.CATEGORY_OPENABLE);
            i.setType("*/*");
            startActivityForResult(Intent.createChooser(i, "选一份公版 TXT 全文"), REQ_IMPORT);
        } catch (Throwable e) { Util.toast(this, "打不开文件选择器：" + e.getMessage()); }
    }

    @Override protected void onActivityResult(int req, int res, Intent data) {
        if (req == REQ_IMPORT && res == RESULT_OK && data != null && data.getData() != null) {
            InputStream in = null;
            try {
                Uri u = data.getData();
                in = getContentResolver().openInputStream(u);
                if (in == null) throw new Exception("拿不到文件内容");
                LibraryImport.Loaded ld = LibraryImport.readDecoded(in);
                String n = LibraryImport.save(this, LibraryImport.displayName(this, u), ld);
                Util.toast(this, "已导入 " + n + " · 按 " + ld.charset + " 解码 · "
                        + LibraryImport.sizeNote(ld.bytes)
                        + (ld.truncated ? "（超过 64 MiB，已标截断）" : ""));
                cat = Library.CAT_IMPORTED; query = ""; showList();
            } catch (Throwable e) {
                Util.toast(this, "导入失败：" + (e.getMessage() == null ? "未知错误" : e.getMessage()));
            } finally { if (in != null) try { in.close(); } catch (Throwable ignore) {} }
            return;
        }
        super.onActivityResult(req, res, data);
    }

    private void pickPlugin() {
        try {
            Intent i = new Intent(Intent.ACTION_GET_CONTENT);
            i.addCategory(Intent.CATEGORY_OPENABLE);
            i.setType("*/*");
            startActivityForResult(Intent.createChooser(i, "选一个 TXT 全文（公版古籍）"), REQ_PLUGIN);
        } catch (Throwable e) { Util.toast(this, "打不开文件选择器：" + e.getMessage()); }
    }

    /** 把任意字节存到下载目录（导出插件包用），失败回退私有目录 */
    private BookExporter.Result saveBytes(String name, byte[] data) {
        try {
            String safe = name.replaceAll("[\\\\/:*?\"<>|\\r\\n\\t]", "_");
            File dir = android.os.Environment.getExternalStoragePublicDirectory(
                    android.os.Environment.DIRECTORY_DOWNLOADS);
            if (dir != null && !dir.exists() && !dir.mkdirs()) dir = null;
            if (dir == null) dir = getExternalFilesDir(null);
            if (dir == null) dir = getFilesDir();
            File f = new File(dir, safe);
            FileOutputStream o = new FileOutputStream(f);
            try { o.write(data); } finally { o.close(); }
            return new BookExporter.Result(true, f.getAbsolutePath(),
                    "已保存 " + f.getName() + "（" + data.length + " 字节）");
        } catch (Throwable e) {
            return new BookExporter.Result(false, "", "保存失败：" + e.getMessage());
        }
    }

    /** 插件正文按回 / 章分章；与导入 TXT 一样只渲染当前章，百万字不卡 */
    private void showPluginChapters(final String id, int page) {
        view = V_CHAPTERS; chapterPage = page; clearImmersive(); impFromPlugin = true;
        inlineBookMeta = ""; inlineBookId = "";
        try {
            impText = BookPlugin.load(this, id);
            BookPlugin.Meta m = null;
            for (BookPlugin.Meta x : BookPlugin.list(this)) if (x.id.equals(id)) m = x;
            impName = id;
            curTitle = m == null ? id : m.title;
        } catch (Throwable e) { Util.toast(this, "读取插件失败：" + e.getMessage()); showList(); return; }
        impChapters = LibraryImport.split(impText);
        LinearLayout box = padBox();
        box.addView(Util.section(this, "📖 " + curTitle + "（插件）"));
        TextView meta = Util.tv(this, "共 " + impText.length() + " 字 · " + impChapters.size() + " 章"
                + (LibraryImport.hasRealChapters(impText) ? " · 已识别回目" : " · 按长度自动分段")
                + " · 只渲染当前章，不卡", 11, Util.SUB);
        meta.setPadding(0, 0, 0, Util.dp(this, 8));
        box.addView(meta);

        int from = page * CHAPTER_PAGE, to = Math.min(impChapters.size(), from + CHAPTER_PAGE);
        for (int i = from; i < to; i++) {
            final int idx = i;
            LibraryImport.Chapter c = impChapters.get(i);
            Button b = Util.ghost(this, (i + 1) + ". " + c.title + " · " + c.chars() + " 字");
            b.setTextSize(12);
            b.setGravity(Gravity.LEFT | Gravity.CENTER_VERTICAL);
            b.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
                readChapterIdx = idx; readChapterCount = impChapters.size(); readSource = impName;
                renderText(cTitle(idx), chapterMeta(idx), LibraryImport.slice(impText, impChapters, idx), true);
            }});
            box.addView(b, new LinearLayout.LayoutParams(-1, -2));
        }
        if (impChapters.size() > CHAPTER_PAGE) {
            LinearLayout nav = new LinearLayout(this);
            nav.setOrientation(LinearLayout.HORIZONTAL);
            Button prev = Util.ghost(this, "← 上一页");
            prev.setTextSize(11); prev.setEnabled(page > 0);
            prev.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { showPluginChapters(id, chapterPage - 1); }});
            nav.addView(prev, new LinearLayout.LayoutParams(0, -2, 1));
            TextView pg = Util.tv(this, (page + 1) + " / " + ((impChapters.size() + CHAPTER_PAGE - 1) / CHAPTER_PAGE), 12, Util.SUB);
            nav.addView(pg, new LinearLayout.LayoutParams(-2, -2));
            Button next = Util.ghost(this, "下一页 →");
            next.setTextSize(11); next.setEnabled(to < impChapters.size());
            next.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { showPluginChapters(id, chapterPage + 1); }});
            nav.addView(next, new LinearLayout.LayoutParams(0, -2, 1));
            box.addView(nav, new LinearLayout.LayoutParams(-1, -2));
        }
        Button exAll = Util.btn(this, "⬇ 导出这本书的完整内容（TXT / PDF / DOCX）");
        exAll.setTextSize(12);
        exAll.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
            showExportDialog(curTitle, impText);
        }});
        box.addView(exAll, new LinearLayout.LayoutParams(-1, -2));
        Button back = Util.ghost(this, "← 返回插件页");
        back.setTextSize(12);
        back.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { cat = -1; showList(); }});
        box.addView(back, new LinearLayout.LayoutParams(-1, -2));
        mount(box);
    }

    /** 三格式导出确认：只列真能生成的格式，点哪个导哪个，不弹空壳 */
    private void showExportDialog(final String title, final String text) {
        LinearLayout box = padBox();
        box.addView(Util.section(this, "⬇ 导出《" + title + "》完整内容"));
        TextView sub = Util.tv(this, "共 " + text.length() + " 字 · TXT 只写纯正文（UTF-8 无 BOM，不加标题 / 页脚）· 写到本机「下载 / Download」目录，"
                + "不联网、不上传。PDF 需要 Android 4.4（API 19）及以上；"
                + "低于 19 会明确提示改用 TXT / DOCX，不会静默给一个坏文件。", 11, Util.SUB);
        sub.setPadding(0, 0, 0, Util.dp(this, 10));
        box.addView(sub);
        for (int f = 0; f < BookExporter.FORMATS.length; f++) {
            final int fmt = f;
            Button b = Util.btn(this, "⬇ 导出 " + BookExporter.FORMATS[f]);
            b.setTextSize(13);
            b.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
                BookExporter.Result r = BookExporter.export(LibraryActivity.this, title, text, fmt);
                Util.toast(LibraryActivity.this, r.ok ? r.message : ("导出失败：" + r.message));
                copyRaw(title + " 导出路径", r.ok ? r.path : r.message);
            }});
            box.addView(b, new LinearLayout.LayoutParams(-1, -2));
        }
        Button close = Util.ghost(this, "关闭");
        close.setTextSize(12);
        close.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
            if (impFromPlugin && impChapters != null) showPluginChapters(impName, chapterPage);
            else if (impName.length() > 0 && impChapters != null) showChapters(impName, chapterPage);
            else showList();
        }});
        box.addView(close, new LinearLayout.LayoutParams(-1, -2));
        root.removeAllViews();
        ScrollView sv = new ScrollView(this); sv.addView(box);
        root.addView(sv, new LinearLayout.LayoutParams(-1, -2, 1));
    }

    /**
     * 0.75：内置资料书章节页。2020 条 / 64753 字符走 88 章（前言 + 87 部分），
     * 只渲染当前章，不把全文一次塞进界面；旧版两本小资料按回目 / 长度自动分段。
     * 复用 impText / impChapters / 跳章 / 书签 / 三格式导出整套阅读机制。
     */
    private void showBookChapters(final Library.Book bk, final int page) {
        view = V_CHAPTERS; chapterPage = page; clearImmersive();
        impFromPlugin = false;
        impText = bk.text;
        impName = bk.id;
        curTitle = bk.title;
        inlineBookMeta = bk.meta();
        inlineBookId = bk.id;
        impChapters = LibraryImport.split(bk.text);
        if (impChapters.isEmpty()) impChapters = LibraryImport.split(bk.text);

        LinearLayout box = padBox();
        box.addView(Util.section(this, "🌍 " + bk.title));
        TextView meta = Util.tv(this, "共 " + impText.length() + " 字符 · " + impChapters.size()
                + " 章 · 按标题自动分段 · 只渲染当前章，不卡", 10, Util.SUB);
        meta.setPadding(0, Util.dp(this, 4), 0, Util.dp(this, 10));
        box.addView(meta);
        int from = page * CHAPTER_PAGE, to = Math.min(impChapters.size(), from + CHAPTER_PAGE);
        for (int i = from; i < to; i++) {
            final int idx = i;
            LibraryImport.Chapter c = impChapters.get(i);
            Button b = Util.ghost(this, (i + 1) + ". " + c.title + " · " + c.chars() + " 字");
            b.setTextSize(12);
            b.setGravity(Gravity.LEFT | Gravity.CENTER_VERTICAL);
            b.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
                readChapterIdx = idx; readChapterCount = impChapters.size(); readSource = impName;
                renderText(cTitle(idx), chapterMeta(idx),
                        LibraryImport.slice(impText, impChapters, idx), true);
            }});
            box.addView(b, new LinearLayout.LayoutParams(-1, -2));
        }
        if (impChapters.size() > CHAPTER_PAGE) {
            LinearLayout nav = new LinearLayout(this);
            nav.setOrientation(LinearLayout.HORIZONTAL);
            Button prev = Util.ghost(this, "← 上一页");
            prev.setTextSize(11); prev.setEnabled(page > 0);
            prev.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
                showBookChapters(bk, chapterPage - 1);
            }});
            nav.addView(prev, new LinearLayout.LayoutParams(0, -2, 1));
            nav.addView(Util.tv(this, (page + 1) + " / "
                    + ((impChapters.size() + CHAPTER_PAGE - 1) / CHAPTER_PAGE), 12, Util.SUB),
                    new LinearLayout.LayoutParams(-2, -2));
            Button next = Util.ghost(this, "下一页 →");
            next.setTextSize(11); next.setEnabled(to < impChapters.size());
            next.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
                showBookChapters(bk, chapterPage + 1);
            }});
            nav.addView(next, new LinearLayout.LayoutParams(0, -2, 1));
            box.addView(nav, new LinearLayout.LayoutParams(-1, -2));
        }
        Button back = Util.ghost(this, "← 返回目录");
        back.setTextSize(12);
        back.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
            inlineBookMeta = ""; inlineBookId = ""; showList();
        }});
        box.addView(back, new LinearLayout.LayoutParams(-1, -2));
        mount(box);
    }

    private void showChapters(final String name, int page) {
        view = V_CHAPTERS; chapterPage = page; clearImmersive();
        inlineBookMeta = ""; inlineBookId = "";
        try { impText = LibraryImport.load(this, name); impName = name; }
        catch (Throwable e) { Util.toast(this, "读取失败：" + e.getMessage()); showList(); return; }
        impChapters = LibraryImport.split(impText);
        LinearLayout box = padBox();
        box.addView(Util.section(this, "📖 " + name));
        TextView meta = Util.tv(this, "共 " + impText.length() + " 字 · " + impChapters.size() + " 章"
                + (LibraryImport.hasRealChapters(impText) ? " · 已识别回目" : " · 按长度自动分段")
                + " · 只渲染当前章，不卡", 11, Util.SUB);
        meta.setPadding(0, 0, 0, Util.dp(this, 8));
        box.addView(meta);

        int from = page * CHAPTER_PAGE, to = Math.min(impChapters.size(), from + CHAPTER_PAGE);
        for (int i = from; i < to; i++) {
            final int idx = i;
            LibraryImport.Chapter c = impChapters.get(i);
            Button b = Util.ghost(this, (i + 1) + ". " + c.title + " · " + c.chars() + " 字");
            b.setTextSize(12);
            b.setGravity(Gravity.LEFT | Gravity.CENTER_VERTICAL);
            b.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
                readChapterIdx = idx; readChapterCount = impChapters.size(); readSource = impName;
                renderText(cTitle(idx), chapterMeta(idx), LibraryImport.slice(impText, impChapters, idx), true);
            }});
            box.addView(b, new LinearLayout.LayoutParams(-1, -2));
        }
        if (impChapters.size() > CHAPTER_PAGE) {
            LinearLayout nav = new LinearLayout(this);
            nav.setOrientation(LinearLayout.HORIZONTAL);
            Button prev = Util.ghost(this, "← 上一页");
            prev.setTextSize(11);
            prev.setEnabled(page > 0);
            prev.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { showChapters(name, chapterPage - 1); }});
            nav.addView(prev, new LinearLayout.LayoutParams(0, -2, 1));
            TextView pg = Util.tv(this, (page + 1) + " / " + ((impChapters.size() + CHAPTER_PAGE - 1) / CHAPTER_PAGE), 12, Util.SUB);
            nav.addView(pg, new LinearLayout.LayoutParams(-2, -2));
            Button next = Util.ghost(this, "下一页 →");
            next.setTextSize(11);
            next.setEnabled(to < impChapters.size());
            next.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { showChapters(name, chapterPage + 1); }});
            nav.addView(next, new LinearLayout.LayoutParams(0, -2, 1));
            box.addView(nav, new LinearLayout.LayoutParams(-1, -2));
        }
        Button back = Util.ghost(this, "← 返回目录");
        back.setTextSize(12);
        back.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { showList(); }});
        box.addView(back, new LinearLayout.LayoutParams(-1, -2));
        mount(box);
    }

    private String cTitle(int i) {
        return (impChapters != null && i >= 0 && i < impChapters.size()) ? impChapters.get(i).title : "导入文本";
    }
    private String chapterMeta(int i) {
        if (inlineBookMeta.length() > 0)
            return "来源：" + curTitle + "（App 内置汇编资料，离线）\n章节：" + cTitle(i)
                 + "\n\n" + inlineBookMeta
                 + "\n\n只渲染当前章，不把 " + (impText == null ? 0 : impText.length())
                 + " 字符一次塞进界面。";
        return "来源：" + impName + "\n章节：" + cTitle(i)
             + "\n收录：由作者导入的本地 TXT，离线存本机\n"
             + "说明：App 不校验版权，请自行确认是公有领域原文；只渲染当前章，不把百万字一次塞进界面。";
    }

    /* --------------------------------------------------------------- 阅读页 */

    private void renderText(String title, String metaText, String text, boolean imported) {
        view = V_READ;
        curTitle = title; curText = text == null ? "" : text; curMeta = metaText;
        root.removeAllViews();
        LinearLayout box = padBox();

        // 0.73：全部按钮一个不少，改成紧凑小按钮，三行排完，不再把正文挤到屏幕外
        final View.OnClickListener tool = new View.OnClickListener() {
            public void onClick(View v) {
                String s = ((Button) v).getText().toString();
                if (s.startsWith("←")) {
                    if (inlineBookId.length() > 0) {
                        Library.Book wb = Library.byId(inlineBookId);
                        if (wb != null) showBookChapters(wb, chapterPage);
                        else { inlineBookId = ""; showList(); }
                    }
                    else if (impFromPlugin && impChapters != null) showPluginChapters(impName, chapterPage);
                    else if (impName.length() > 0 && impChapters != null) showChapters(impName, chapterPage);
                    else showList();
                }
                else if (s.equals("A−")) zoom(-1);
                else if (s.equals("A+")) zoom(1);
                else if (s.contains("全屏")) toggleFull();
                else if (s.equals("复制")) copyTextOut(curTitle, curText);
                else if (s.contains("注释")) toggleTranslate();
                else if (s.contains("书签")) addBookmark();
                else if (s.contains("跳章")) jumpChapter();
                else if (s.contains("统计")) percentDialog();
                else if (s.contains("倍速")) rateDialog();
                else if (s.contains("查找")) findDialog();
                else if (s.contains("朗读")) toggleSpeak();
                else if (s.contains("行距")) cycleLine();
                else if (s.contains("上/下章")) chapterNavDialog();
                else if (s.startsWith("⬇")) {
                    for (int f = 0; f < BookExporter.FORMATS.length; f++)
                        if (s.endsWith(BookExporter.FORMATS[f])) {
                            BookExporter.Result r = BookExporter.export(LibraryActivity.this, curTitle, curText, f);
                            Util.toast(LibraryActivity.this, r.message);
                            if (r.ok) copyRaw(curTitle + " 导出路径", r.path);
                            break;
                        }
                }
            }
        };
        tinyRow(box, new String[] { readChapterCount > 0 ? "← 章节" : "← 目录",
                "A−", "A+", "⛶ 全屏", "复制", "🌐 注释" }, tool);
        tinyRow(box, new String[] { "🔖 书签", "📑 跳章", "％ 统计", "⏩ 倍速",
                "🔍 查找", speaking ? "⏹ 停朗读" : "🔊 朗读" }, tool);
        tinyRow(box, new String[] { "≡ 行距", "⇄ 上/下章",
                "⬇ TXT", "⬇ PDF", "⬇ DOCX" }, tool);
        TextView toolsNote = Util.tv(this, "倍速 " + String.format(Locale.US, "%.2f", ttsRate)
                + "× · " + (rateUnlimited ? "已解除限制（0.01 起，无硬上限）" : "限制 0.3 ~ 2.0（设置里可解除）"), 10, Util.SUB);
        toolsNote.setPadding(0, Util.dp(this, 3), 0, 0);
        box.addView(toolsNote);

        StringBuilder mb = new StringBuilder(metaText == null ? "" : metaText);
        int chars = curText.length();
        mb.append("\n本章 ").append(chars).append(" 字符 · 约 ")
          .append(Math.max(1, chars / 300)).append(" 分钟（按 300 字/分估算，不是计时）");
        if (readChapterCount > 0 && readChapterIdx >= 0) {
            long before = 0;
            for (int k = 0; k < readChapterIdx && impChapters != null && k < impChapters.size(); k++)
                before += impChapters.get(k).chars();
            long total = impText == null ? 0 : impText.length();
            double p = total > 0 ? (before * 100.0 / total) : 0;
            mb.append("\n第 ").append(readChapterIdx + 1).append(" / ").append(readChapterCount)
              .append(" 章 · 前面累计 ").append(before).append(" 字符 · 占全书 ")
              .append(String.format(Locale.US, "%.2f", Math.min(100.0, p))).append("%");
        }
        int dictN = ReadPlugin.active(this).size();
        mb.append("\n翻译词库：").append(dictN > 0 ? dictN + " 条离线词条（词典注释，不是整句机器翻译）"
                : "未安装，去主菜单「🧩 插件」导入或 GitHub 拉取");
        if (translateOn) mb.append("\n【词典注释模式已开】逐词标释义；中文段落保持原文，不伪造译文。");
        TextView meta = Util.tv(this, mb.toString(), 11, Util.SUB);
        meta.setPadding(0, Util.dp(this, 8), 0, Util.dp(this, 6));
        box.addView(meta);

        String shown = translateOn ? translateText(curText) : curText;
        boolean cut = shown.length() > 120000;
        if (cut) shown = shown.substring(0, 120000) + "\n\n【本页只显示前 12 万字符，完整内容请在原文文件中查看。】";
        final TextView body = Util.tv(this, shown, (int) sp, Util.TEXT);
        body.setTextIsSelectable(true);
        body.setLineSpacing(Util.dp(this, 2 + lineStep * 3), 1.0f);
        body.setPadding(0, Util.dp(this, 6), 0, Util.dp(this, 24));
        if (highlightQuery.length() > 0) {
            SpannableString ss = new SpannableString(shown);
            int from = 0, hits = 0;
            while (hits < 300) {
                int at = shown.indexOf(highlightQuery, from);
                if (at < 0) break;
                ss.setSpan(new BackgroundColorSpan(0x66FFD54F), at, at + highlightQuery.length(), 0);
                from = at + highlightQuery.length(); hits++;
            }
            body.setText(ss);
        }
        box.addView(body);
        if (cut) box.addView(Util.tv(this, "已截断：这一章超过 12 万字符，只渲染开头，避免卡死。", 11, Util.SUB));

        ScrollView sv = new ScrollView(this); sv.addView(box);
        root.addView(sv, new LinearLayout.LayoutParams(-1, -2, 1));
        root.setTag(body);
    }

    /* ------------------------ 0.71 沉浸式阅读工具 ------------------------ */

    /** 0.73：一行紧凑小按钮；字号 10、高 28dp，保留全部功能入口 */
    private void tinyRow(LinearLayout box, String[] labels, View.OnClickListener c) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        for (String s : labels) {
            Button b = Util.ghost(this, s);
            b.setTextSize(10);
            b.setSingleLine(true);
            b.setMinHeight(Util.dp(this, 28));
            b.setMinimumHeight(Util.dp(this, 28));
            b.setPadding(Util.dp(this, 2), Util.dp(this, 1), Util.dp(this, 2), Util.dp(this, 1));
            b.setOnClickListener(c);
            row.addView(b, new LinearLayout.LayoutParams(0, -2, 1));
        }
        box.addView(row, new LinearLayout.LayoutParams(-1, -2));
    }

    /** 0.74：改用三处共用的 PlaybackRate.showDialog，值同步给音乐 / 网页视频 */
    private void rateDialog() {
        PlaybackRate.showDialog(this, new Runnable() { public void run() {
            ttsRate = PlaybackRate.read(LibraryActivity.this);
            rateUnlimited = PlaybackRate.noLimit(LibraryActivity.this);
            if (tts != null) try { tts.setSpeechRate(ttsRate); } catch (Throwable ignore) {}
            renderText(curTitle, curMeta, curText, readChapterCount > 0);
        }});
    }

    private void applyRate(float v) {
        rateUnlimited = PlaybackRate.noLimit(this);
        ttsRate = PlaybackRate.clamp(v, rateUnlimited);
        PlaybackRate.save(this, ttsRate, rateUnlimited);   // 与音乐 / 网页视频共用同一个值
        if (tts != null) try { tts.setSpeechRate(ttsRate); } catch (Throwable ignore) {}
    }

    private String translateText(String s) {
        ReadPlugin.Dict d = ReadPlugin.active(this);
        if (d.size() == 0) return s;
        StringBuilder b = new StringBuilder("【词典注释模式】逐词释义，不是整句机器翻译；"
                + "中文段落保持原文，不伪造译文。\n\n");
        String[] ps = s.split("\n", -1);
        for (String p : ps) b.append(d.annotate(p, 8)).append('\n');
        return b.toString();
    }

    private void toggleTranslate() {
        ReadPlugin.Dict d = ReadPlugin.active(this);
        if (d.size() == 0) {
            new AlertDialog.Builder(this).setTitle("还没装翻译插件")
                .setMessage("词库不在 APK 里。去主菜单「🧩 插件」：\n"
                    + "· 导入对话里的《翻译插件_英汉词典.txt》（13,633 词）\n"
                    + "· 或点「⬇ 从 GitHub 拉取词库」运行时下载\n\n"
                    + "装好后阅读页会多「🌐 翻译注释」：逐词标中文释义，不是整句机器翻译。")
                .setPositiveButton("去插件页", new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface x, int w) {
                        startActivity(new Intent(LibraryActivity.this, PluginActivity.class));
                    }
                }).setNegativeButton("稍后", null).show();
            return;
        }
        translateOn = !translateOn;
        renderText(curTitle, curMeta, curText, readChapterCount > 0);
        Util.toast(this, translateOn ? "词典注释已开（逐词释义）" : "已回到原文");
    }

    private void addBookmark() {
        String key = readSource.length() > 0 ? readSource : curTitle;
        String val = key + "|" + (readChapterIdx >= 0 ? readChapterIdx : 0) + " 章";
        Prefs.setRaw(this, "libBookmark", val);
        Util.toast(this, "已存书签：" + val + "（目录页有「继续上次阅读」）");
    }

    private void resumeBookmark() {
        String s = Prefs.raw(this, "libBookmark", "");
        int bar = s.lastIndexOf('|');
        if (bar <= 0) { Util.toast(this, "书签格式不对，重新存一次"); return; }
        String name = s.substring(0, bar);
        int idx = 0;
        String tail = s.substring(bar + 1).replaceAll("[^0-9]", "");
        try { idx = Integer.parseInt(tail); } catch (Throwable ignore) {}
        try {
            try { impText = LibraryImport.load(this, name); impFromPlugin = false; }
            catch (Throwable e1) { impText = BookPlugin.load(this, name); impFromPlugin = true; }
            inlineBookMeta = ""; inlineBookId = "";
            impName = name; impChapters = LibraryImport.split(impText);
            if (idx < 0 || idx >= impChapters.size()) idx = 0;
            readChapterIdx = idx; readChapterCount = impChapters.size(); readSource = name;
            chapterPage = idx / CHAPTER_PAGE;
            renderText(cTitle(idx), chapterMeta(idx), LibraryImport.slice(impText, impChapters, idx), true);
        } catch (Throwable e) {
            Util.toast(this, "这份书签对应的文本已不在本机（可能被删了），请重新导入：" + e.getMessage());
        }
    }

    private void jumpChapter() {
        if (readChapterCount <= 0 || impChapters == null) {
            Util.toast(this, "内置单篇没有分章，导入的全文才能跳章"); return;
        }
        final EditText e = Util.edit(this, "章号 1 ~ " + readChapterCount);
        e.setInputType(InputType.TYPE_CLASS_NUMBER);
        new AlertDialog.Builder(this).setTitle("跳到第几章")
            .setView(e).setPositiveButton("跳转", new DialogInterface.OnClickListener() {
                public void onClick(DialogInterface d, int w) {
                    int n;
                    try { n = Integer.parseInt(e.getText().toString().trim()); }
                    catch (Throwable x) { Util.toast(LibraryActivity.this, "请输入数字"); return; }
                    if (n < 1 || n > impChapters.size()) { Util.toast(LibraryActivity.this, "超出范围"); return; }
                    int idx = n - 1;
                    readChapterIdx = idx; chapterPage = idx / CHAPTER_PAGE;
                    renderText(cTitle(idx), chapterMeta(idx), LibraryImport.slice(impText, impChapters, idx), true);
                }
            }).setNegativeButton("取消", null).show();
    }

    private void chapterNavDialog() {
        if (readChapterCount <= 0 || impChapters == null) return;
        final int cur = readChapterIdx;
        String[] ops = { "← 上一章", "→ 下一章" };
        new AlertDialog.Builder(this).setTitle("第 " + (cur + 1) + " / " + readChapterCount + " 章")
            .setItems(ops, new DialogInterface.OnClickListener() {
                public void onClick(DialogInterface d, int w) {
                    int idx = cur + (w == 0 ? -1 : 1);
                    if (idx < 0 || idx >= impChapters.size()) { Util.toast(LibraryActivity.this, "已经到头了"); return; }
                    readChapterIdx = idx; chapterPage = idx / CHAPTER_PAGE;
                    renderText(cTitle(idx), chapterMeta(idx), LibraryImport.slice(impText, impChapters, idx), true);
                }
            }).setNegativeButton("取消", null).show();
    }

    private void percentDialog() {
        StringBuilder b = new StringBuilder();
        b.append("口径：按字符计（含标点空格换行），不是词数，也不把字符数冒充字数。\n\n");
        b.append("本章：").append(curText.length()).append(" 字符\n");
        if (readChapterCount > 0 && impChapters != null) {
            long before = 0;
            for (int k = 0; k < readChapterIdx && k < impChapters.size(); k++) before += impChapters.get(k).chars();
            long total = impText == null ? 0 : impText.length();
            b.append("这一章之前累计：").append(before).append(" 字符\n");
            b.append("本章占全书：").append(String.format(Locale.US, "%.2f",
                    total > 0 ? Math.min(100.0, curText.length() * 100.0 / total) : 0)).append("%\n");
            b.append("此前进度：").append(String.format(Locale.US, "%.2f",
                    total > 0 ? Math.min(100.0, before * 100.0 / total) : 0)).append("%\n");
            b.append("章节：第 ").append(readChapterIdx + 1).append(" / ").append(readChapterCount).append(" 章\n");
            b.append("全书：").append(total).append(" 字符\n");
        } else {
            b.append("单篇全文：").append(curText.length()).append(" 字符 · 占本文 100.00%\n");
        }
        new AlertDialog.Builder(this).setTitle("％ 字数与占比").setMessage(b.toString())
            .setPositiveButton("好", null).show();
    }

    private void findDialog() {
        final EditText e = Util.edit(this, "在本章里找（留空清除高亮）");
        e.setText(highlightQuery);
        new AlertDialog.Builder(this).setTitle("🔍 查找本章")
            .setView(e).setPositiveButton("查找", new DialogInterface.OnClickListener() {
                public void onClick(DialogInterface d, int w) {
                    highlightQuery = e.getText().toString().trim();
                    int n = 0;
                    if (highlightQuery.length() > 0) {
                        int from = 0;
                        while (n < 999) {
                            int at = curText.indexOf(highlightQuery, from);
                            if (at < 0) break;
                            n++; from = at + highlightQuery.length();
                        }
                    }
                    renderText(curTitle, curMeta, curText, readChapterCount > 0);
                    Util.toast(LibraryActivity.this, highlightQuery.length() == 0
                            ? "已清除高亮" : "找到 " + n + " 处，已在正文标黄");
                }
            }).setNegativeButton("取消", null).show();
    }

    private void cycleLine() {
        lineStep = (lineStep + 1) % 3;
        Prefs.setRaw(this, "libLine", String.valueOf(lineStep));
        renderText(curTitle, curMeta, curText, readChapterCount > 0);
        Util.toast(this, "行距：" + new String[] { "紧凑", "标准", "宽松" }[lineStep]);
    }

    private void toggleSpeak() {
        if (speaking) { stopSpeak(); return; }
        try {
            if (tts == null) tts = new android.speech.tts.TextToSpeech(this,
                    new android.speech.tts.TextToSpeech.OnInitListener() {
                        public void onInit(int status) {
                            if (status == android.speech.tts.TextToSpeech.SUCCESS) {
                                try { tts.setLanguage(Locale.CHINA); } catch (Throwable ignore) {}
                                try { tts.setSpeechRate(ttsRate); } catch (Throwable ignore) {}
                                speakNow();
                            } else Util.toast(LibraryActivity.this, "这台设备没有可用的中文朗读引擎");
                        }
                    });
            else speakNow();
        } catch (Throwable e) { Util.toast(this, "朗读不可用：" + e.getMessage()); }
    }

    /**
     * 0.73：全文朗读，不再截前 3000 字。
     * Android 的 TextToSpeech.speak 单次有实现上限（常见约 4000 字符，各 ROM 不同），
     * 所以按 1200 字符切块：第一块 QUEUE_FLUSH，其余 QUEUE_ADD 进同一个队列，
     * 系统按顺序播完就是全文，一个字都不丢。停止时 stop() 会清掉整个队列。
     */
    private void speakNow() {
        if (tts == null) return;
        final String s = curText == null ? "" : curText;
        if (s.length() == 0) { Util.toast(this, "这一页没有可朗读的文字"); return; }
        final int CHUNK = 1200;
        try {
            tts.setSpeechRate(ttsRate);
            int n = 0;
            for (int i = 0; i < s.length(); i += CHUNK) {
                String piece = s.substring(i, Math.min(s.length(), i + CHUNK));
                tts.speak(piece,
                        i == 0 ? android.speech.tts.TextToSpeech.QUEUE_FLUSH
                               : android.speech.tts.TextToSpeech.QUEUE_ADD, null);
                n++;
            }
            speaking = true;
            renderText(curTitle, curMeta, curText, readChapterCount > 0);
            Util.toast(this, "全文 " + s.length() + " 字符，分 " + n + " 块进朗读队列（不截断）· "
                    + String.format(Locale.US, "%.2f", ttsRate) + "×");
            OpLog.add("朗读全文 " + s.length() + " 字符 / " + n + " 块 / " + ttsRate + "×");
        } catch (Throwable e) { Util.toast(this, "朗读失败：" + e.getMessage()); }
    }

    private void stopSpeak() {
        try { if (tts != null) tts.stop(); } catch (Throwable ignore) {}
        speaking = false;
        renderText(curTitle, curMeta, curText, readChapterCount > 0);
        Util.toast(this, "已停止朗读");
    }

    @Override protected void onDestroy() {
        try { if (tts != null) { tts.stop(); tts.shutdown(); } } catch (Throwable ignore) {}
        tts = null;
        super.onDestroy();
    }

    private void zoom(int d) {
        sp = Math.max(12, Math.min(32, sp + d * 2));
        Prefs.setRaw(this, "libSp", String.valueOf((int) sp));
        Object tag = root.getTag();
        if (tag instanceof TextView) ((TextView) tag).setTextSize(sp);
    }

    private void toggleFull() {
        if (immersive) { getWindow().clearFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN); immersive = false; }
        else { getWindow().addFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN); immersive = true; }
    }

    private void copyRaw(String title, String txt) {
        try {
            ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
            cm.setPrimaryClip(ClipData.newPlainText(title, txt));
            Util.toast(this, "已复制「" + title + "」，可粘到主浏览器或发给别人");
        } catch (Throwable e) { Util.toast(this, "复制失败，可长按文字选择"); }
    }

    private void copyTextOut(String title, String txt) {
        try {
            ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
            cm.setPrimaryClip(ClipData.newPlainText(title, txt));
            Util.toast(this, "已复制《" + title + "》");
        } catch (Throwable e) { Util.toast(this, "复制失败，可长按正文选择"); }
    }

    @Override public void onBackPressed() {
        if (view == V_READ && impFromPlugin && impChapters != null) showPluginChapters(impName, chapterPage);
        else if (view == V_READ && impName.length() > 0 && impChapters != null) showChapters(impName, chapterPage);
        else if (view == V_CHAPTERS) { if (impFromPlugin) { cat = -1; } showList(); }
        else super.onBackPressed();
    }
}

