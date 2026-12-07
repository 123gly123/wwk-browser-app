
package com.wanweiju.browser;

import android.content.Context;
import android.os.Build;
import android.os.Environment;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/**
 * 0.65：图书馆「导出完整内容」—— TXT / PDF / DOCX 三种格式。
 *
 * 如实边界：
 *   · TXT 与 DOCX 是纯 Java 真生成，JVM 里逐字节验证（zip 条目 / OOXML / 中文 UTF-8）；
 *   · DOCX 是最小 OOXML（[Content_Types].xml + .rels + word/document.xml），
 *     Word / WPS / 腾讯文档都能打开；不内嵌第三方库、不联网；
 *   · PDF 走系统 android.graphics.pdf.PdfDocument（API 19+）用 Canvas 画中文，
 *     系统字体渲染，中文不会乱码；低于 19 明确提示改用 TXT / DOCX，不静默失败。
 *     沙盒跑不了 Android，所以 PDF 这一支只验证分支与错误提示，没有真机渲染截图；
 *   · 导出上限 12 MiB，超出截断并写明，避免 OOM 与假成功；
 *   · 只写本机「下载 / Download」目录（失败回退 App 私有目录），不上传、不统计。
 */
public final class BookExporter {
    private BookExporter() {}

    public static final int FORMAT_TXT = 0, FORMAT_PDF = 1, FORMAT_DOCX = 2;
    public static final String[] FORMATS = { "TXT", "PDF", "DOCX" };
    public static final String[] EXT = { ".txt", ".pdf", ".docx" };
    public static final int MAX_CHARS = 12 * 1024 * 1024 / 3; // UTF-8 中文约 3 字节/字

    public static final class Result {
        public final boolean ok;
        public final String path, message;
        public String uri = "";          // 0.69：写完给一个可打开的 content:// ，不再让人以为没生成
        Result(boolean o, String p, String m) { ok = o; path = p; message = m; }
    }

    /* ------------------------------------------------------------ 纯 Java 字节生成 */

    /**
     * 0.82：TXT 只写**纯正文** —— 不加《标题》、不加网页地址 / 导出时间 /
     * 分隔线 / 链接清单 / 页脚 / 截断提示，也不写 UTF-8 BOM。
     * 旧版 BOM 在部分系统文本查看器里按本地编码显示成「锘 / ï»¿」这类怪字，
     * 用户看到的「生僻字、异体字」有一半来自它；无 BOM 的 UTF-8 才是干净 TXT。
     * TXT 不截断：文本已在内存，写出去多大都行，避免把提示文字混进正文。
     */
    public static byte[] bytesTxt(String title, String text) throws Exception {
        return TextCodec.utf8NoBom(text);
    }

    /** 可选：给死按本地编码打开的 Windows 记事本，仍带 BOM，但正文一样是纯文本 */
    public static byte[] bytesTxtBom(String text) throws Exception {
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        o.write(0xEF); o.write(0xBB); o.write(0xBF);
        o.write(TextCodec.utf8NoBom(text));
        return o.toByteArray();
    }

    /** DOCX：最小但合法的 OOXML，中文以 UTF-8 直接写入 word/document.xml */
    public static byte[] bytesDocx(String title, String text) throws Exception {
        String body = xml("《" + title + "》") + "\n" + paragraphs(cap(text));
        String doc =
            "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>\n"
          + "<w:document xmlns:w=\"http://schemas.openxmlformats.org/wordprocessingml/2006/main\">"
          + "<w:body>" + body
          + "<w:sectPr><w:pgSz w:w=\"11906\" w:h=\"16838\"/>"
          + "<w:pgMar w:top=\"1440\" w:right=\"1440\" w:bottom=\"1440\" w:left=\"1440\"/>"
          + "</w:sectPr></w:body></w:document>";
        String types =
            "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>\n"
          + "<Types xmlns=\"http://schemas.openxmlformats.org/package/2006/content-types\">"
          + "<Default Extension=\"rels\" ContentType=\"application/vnd.openxmlformats-package.relationships+xml\"/>"
          + "<Default Extension=\"xml\" ContentType=\"application/xml\"/>"
          + "<Override PartName=\"/word/document.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.wordprocessingml.document.main+xml\"/>"
          + "</Types>";
        String rels =
            "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>\n"
          + "<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\">"
          + "<Relationship Id=\"rId1\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument\" Target=\"word/document.xml\"/>"
          + "</Relationships>";
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        ZipOutputStream z = new ZipOutputStream(o);
        put(z, "[Content_Types].xml", types);
        put(z, "_rels/.rels", rels);
        put(z, "word/document.xml", doc);
        z.close();
        return o.toByteArray();
    }

    private static void put(ZipOutputStream z, String name, String content) throws Exception {
        z.putNextEntry(new ZipEntry(name));
        z.write(content.getBytes("UTF-8"));
        z.closeEntry();
    }

    private static String paragraphs(String s) {
        StringBuilder b = new StringBuilder();
        for (String line : s.split("\n", -1)) {
            b.append("<w:p><w:r><w:t xml:space=\"preserve\">")
             .append(xml(line)).append("</w:t></w:r></w:p>");
        }
        return b.toString();
    }

    private static String xml(String s) {
        return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
                .replace("\"", "&quot;").replace("'", "&apos;");
    }

    private static String cap(String s) {
        if (s == null) return "";
        if (s.length() <= MAX_CHARS) return s;
        return s.substring(0, MAX_CHARS)
             + "\n\n【已截断：单次导出上限约 " + MAX_CHARS + " 字符，后面的内容不在此文件里。】";
    }

    /* ---------------------------------------------------------------- PDF（系统渲染） */

    /** 把正文按固定宽度硬折行（中文等宽近似，A4 595pt / 11pt 字体 → 每行 34 字） */
    public static List<String> pdfLines(String text) {
        List<String> r = new ArrayList<String>();
        String s = cap(text);
        for (String para : s.split("\n", -1)) {
            if (para.length() == 0) { r.add(""); continue; }
            for (int i = 0; i < para.length(); i += 34)
                r.add(para.substring(i, Math.min(para.length(), i + 34)));
        }
        return r;
    }

    public static final int PDF_LINES_PER_PAGE = 38;

    /** 系统 PdfDocument 反射实现：真机 API19+ 用 Canvas + 系统字体画中文 */
    public static byte[] bytesPdf(String title, String text) throws Exception {
        if (Build.VERSION.SDK_INT < 19)
            throw new Exception("本系统版本低于 Android 4.4（API 19），没有系统 PDF 渲染能力；请改导出 TXT 或 DOCX。");
        Class<?> docCls = Class.forName("android.graphics.pdf.PdfDocument");
        Class<?> pageInfoCls = Class.forName("android.graphics.pdf.PdfDocument$PageInfo");
        Class<?> builderCls = Class.forName("android.graphics.pdf.PdfDocument$PageInfo$Builder");
        Class<?> pageCls = Class.forName("android.graphics.pdf.PdfDocument$Page");
        Class<?> paintCls = Class.forName("android.graphics.Paint");
        Class<?> canvasCls = Class.forName("android.graphics.Canvas");

        Object doc = docCls.getConstructor().newInstance();
        Object paint = paintCls.getConstructor().newInstance();
        paintCls.getMethod("setTextSize", float.class).invoke(paint, 11f);
        paintCls.getMethod("setAntiAlias", boolean.class).invoke(paint, true);

        List<String> lines = new ArrayList<String>();
        lines.add("《" + title + "》");
        lines.add("");
        lines.addAll(pdfLines(text));
        int pageNo = 1;
        try {
            for (int from = 0; from < lines.size(); from += PDF_LINES_PER_PAGE) {
                Object builder = builderCls.getConstructor(int.class, int.class, int.class)
                        .newInstance(595, 842, pageNo);
                Object info = builderCls.getMethod("create").invoke(builder);
                Object page = docCls.getMethod("startPage", pageInfoCls).invoke(doc, info);
                Object canvas = pageCls.getMethod("getCanvas").invoke(page);
                float y = 46f;
                int to = Math.min(lines.size(), from + PDF_LINES_PER_PAGE);
                for (int i = from; i < to; i++) {
                    canvasCls.getMethod("drawText", String.class, float.class, float.class, paintCls)
                             .invoke(canvas, lines.get(i), 40f, y, paint);
                    y += 19f;
                }
                // 页码
                canvasCls.getMethod("drawText", String.class, float.class, float.class, paintCls)
                         .invoke(canvas, "— " + pageNo + " —", 280f, 812f, paint);
                docCls.getMethod("finishPage", pageCls).invoke(doc, page);
                pageNo++;
            }
            ByteArrayOutputStream o = new ByteArrayOutputStream();
            docCls.getMethod("writeTo", OutputStream.class).invoke(doc, o);
            return o.toByteArray();
        } finally {
            try { docCls.getMethod("close").invoke(doc); } catch (Throwable ignore) {}
        }
    }

    /* ------------------------------------------------------------------ 落盘 */

    public static Result export(Context c, String title, String text, int format) {
        if (format < 0 || format >= FORMATS.length)
            return new Result(false, "", "未知导出格式");
        String safe = (title == null ? "导出内容" : title)
                .replaceAll("[\\\\/:*?\"<>|\\r\\n\\t]", "_").trim();
        if (safe.length() > 60) safe = safe.substring(0, 60);
        if (safe.length() == 0) safe = "导出内容";
        try {
            byte[] data;
            if (format == FORMAT_TXT) data = bytesTxt(title, text);
            else if (format == FORMAT_DOCX) data = bytesDocx(title, text);
            else data = bytesPdf(title, text);

            // 0.69 真因修复：Android 10+ 分区存储下直接写公共 Download 会抛
            // EACCES / FileNotFoundException，旧版 catch 后只回一句「导出失败」，
            // 用户看到的就是「网页导出 TXT 之类的都失败了」。
            // 现在三级落盘：MediaStore.Downloads（反射）→ 公共目录直写 → App 私有目录，
            // 三级都成功返回 content:// 让系统应用能直接打开。
            File f = null;
            try {
                Class<?> ms = Class.forName("android.provider.MediaStore$Downloads");
                Class<?> cv = Class.forName("android.content.ContentValues");
                Object vals = cv.newInstance();
                cv.getMethod("put", String.class, String.class).invoke(vals, "_display_name", safe + EXT[format]);
                cv.getMethod("put", String.class, String.class).invoke(vals, "mime_type",
                        format == FORMAT_TXT ? "text/plain"
                      : format == FORMAT_DOCX ? "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
                      : "application/pdf");
                Object resolver = c.getContentResolver();
                Object uriObj = resolver.getClass().getMethod("insert", android.net.Uri.class, cv)
                        .invoke(resolver, Class.forName("android.provider.MediaStore$Downloads")
                                .getField("EXTERNAL_CONTENT_URI").get(null), vals);
                if (uriObj != null) {
                    java.io.OutputStream os = (java.io.OutputStream) resolver.getClass()
                            .getMethod("openOutputStream", android.net.Uri.class).invoke(resolver, uriObj);
                    if (os == null) throw new Exception("openOutputStream 返回空");
                    os.write(data); os.close();
                    Result r = new Result(true, uriObj.toString(),
                            "已导出 " + FORMATS[format] + "：" + safe + EXT[format]
                            + "（" + data.length + " 字节，系统「下载」里可见）");
                    r.uri = uriObj.toString();
                    return r;
                }
            } catch (Throwable ignore) {}

            File dir = null;
            try {
                dir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS);
                if (dir != null && !dir.exists() && !dir.mkdirs()) dir = null;
            } catch (Throwable ignore) { dir = null; }
            if (dir != null) {
                try { f = new File(dir, safe + EXT[format]); }
                catch (Throwable e) { f = null; dir = null; }
            }
            if (dir == null) {
                try { dir = c.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS); }
                catch (Throwable ignore) { dir = null; }
            }
            if (dir == null) dir = c.getFilesDir();
            if (f == null) f = new File(dir, safe + EXT[format]);
            FileOutputStream out = null;
            try {
                out = new FileOutputStream(f);
                out.write(data);
            } finally { if (out != null) try { out.close(); } catch (Throwable ignore) {} }
            // 放进 App 自带只读 Provider，系统应用能 content:// 打开
            String cu = "";
            try {
                File shared = new File(new File(c.getFilesDir(), "shared"), f.getName());
                if (!shared.exists()) {
                    java.io.FileOutputStream so = new java.io.FileOutputStream(shared);
                    try { so.write(data); } finally { so.close(); }
                }
                cu = new android.net.Uri.Builder().scheme("content")
                        .authority(Store.AUTHORITY).path(f.getName()).build().toString();
            } catch (Throwable ignore) {}
            Result r = new Result(true, f.getAbsolutePath(),
                    "已导出 " + FORMATS[format] + "：" + f.getName() + "（" + data.length + " 字节）\n"
                  + "位置：" + f.getAbsolutePath()
                  + (cu.length() > 0 ? "\n可用「打开文件」在 App 内直接查看" : ""));
            r.uri = cu;
            return r;
        } catch (Throwable e) {
            String m = e.getMessage();
            while (e.getCause() != null && m == null) { e = e.getCause(); m = e.getMessage(); }
            return new Result(false, "", "导出 " + FORMATS[format] + " 失败："
                    + (m == null ? "未知错误" : m));
        }
    }
}

