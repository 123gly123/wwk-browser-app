
package com.wanweiju.browser;

import java.io.File;
import java.util.ArrayList;
import java.util.Enumeration;
import java.util.Locale;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/** 完全按「文件内容 / 魔数」判断格式，不看扩展名 —— 把后缀改成 WCT、WWK 也照样认得 */
public final class Fmt {
    private Fmt() {}
    private static final int MAX_TEXT = 200000;

    private static boolean m(byte[] b, int off, String s) {
        byte[] t;
        try { t = s.getBytes("ISO-8859-1"); } catch (Exception e) { return false; }
        if (off + t.length > b.length) return false;
        for (int i = 0; i < t.length; i++) if (b[off + i] != t[i]) return false;
        return true;
    }
    private static boolean m(byte[] b, int off, int... bs) {
        if (off + bs.length > b.length) return false;
        for (int i = 0; i < bs.length; i++) if ((b[off + i] & 0xFF) != bs[i]) return false;
        return true;
    }

    public static String kind(File f) {
        byte[] b = Util.head(f, 64);
        if (b.length == 0) return "空文件";
        if (m(b, 0, 0x50, 0x4B, 0x03, 0x04) || m(b, 0, 0x50, 0x4B, 0x05, 0x06) || m(b, 0, 0x50, 0x4B, 0x07, 0x08)) return "ZIP 容器";
        if (m(b, 0, "%PDF")) return "PDF 文档";
        if (m(b, 0, 0xFF, 0xD8, 0xFF)) return "JPEG 图片";
        if (m(b, 0, 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A)) return "PNG 图片";
        if (m(b, 0, "GIF87a") || m(b, 0, "GIF89a")) return "GIF 图片";
        if (m(b, 0, "RIFF") && m(b, 8, "WEBP")) return "WebP 图片";
        if (m(b, 4, "ftyp")) return "MP4 视频";
        if (m(b, 0, "ID3") || (b[0] == (byte) 0xFF && (b[1] & 0xE0) == 0xE0)) return "MP3 音频";
        if (m(b, 0, "OggS")) return "OGG 音频";
        if (m(b, 0, 0x7F, 0x45, 0x4C, 0x46)) return "ELF 二进制";
        if (m(b, 0, "dex\n")) return "DEX 二进制";
        if (m(b, 0, 0xCA, 0xFE, 0xBA, 0xBE)) return "CLASS 字节码";
        if (m(b, 0, 0x1F, 0x8B)) return "GZIP 压缩流";
        if (m(b, 0, 0x37, 0x7A, 0xBC, 0xAF, 0x27, 0x1C)) return "7z 压缩包";
        if (m(b, 0, "Rar!")) return "RAR 压缩包";
        if (m(b, 0, "SQLite format 3")) return "SQLite 数据库";
        if (m(b, 0, 0xFF, 0xFE) || m(b, 0, 0xFE, 0xFF)) return "UTF-16 文本";
        if (m(b, 0, "<?xml") || m(b, 0, "<html") || m(b, 0, "<HTML") || m(b, 0, "<!DOCTYPE")) return "HTML/XML 标记文本";
        if (m(b, 0, 0x03, 0x00, 0x08, 0x00)) return "AXML 二进制";   // Android 二进制清单，不当文档看
        if (m(b, 0, "{") || m(b, 0, "[")) return "JSON 文本";
        if (isHtmlContent(f)) return "HTML/XML 标记文本";   // 内容 sniff，开头有注释/BOM/空行也认得
        if (Util.looksText(b)) return "纯文本";
        return "未知二进制";
    }

    /** 不看后缀，直接看内容是不是 HTML/XML：用于「真的预览」而不是显示源码 */
    public static boolean isHtmlContent(File f) {
        byte[] b = Util.head(f, 8192);
        if (b.length < 8 || !Util.looksText(b)) return false;
        String s = new String(b).toLowerCase(Locale.US);
        if (s.contains("<!doctype html") || s.contains("<html") || s.contains("<head")
                || s.contains("<body") || s.contains("<?xml")) return true;
        return s.contains("<") && s.contains("</")
                && (s.contains("<div") || s.contains("<p") || s.contains("<script")
                    || s.contains("<style") || s.contains("<title") || s.contains("<meta"));
    }

    /** 编辑模式：0=不可编辑 1=文本编辑 2=HEX 字节编辑 3=容器条目编辑 */
    public static int editMode(File f, String k) {
        String s = isZip(k) ? zipSubtype(f) : k;
        if (s.startsWith("APK")) return 0;                       // APK 按作者的要求不改
        if (isImage(s) || isVideo(s) || isAudio(s)) return 0;    // 图片 / 视频 / 音频不改
        if (isContainer(k)) return 3;   // ZIP / RAR 都走「容器条目」
        if (isText(k) || isHtml(k) || isHtmlContent(f) || k.equals("UTF-16 文本")) return 1;
        if (Util.looksText(Util.head(f, 4096))) return 1;   // 改了后缀的文本也认得
        return 2;   // 其余二进制走 HEX 字节编辑
    }

    public static boolean isImage(String k) { return k.contains("图片"); }
    public static boolean isVideo(String k) { return k.contains("视频"); }
    public static boolean isAudio(String k) { return k.contains("音频"); }

    /* ---------------- 0.52：下载文件里直接看图 / 播视频 / 听音频 ---------------- */

    /** ftyp 主品牌：HEIC / AVIF 是图片，M4A 是音频，其余（mp4/isom/3gp/qt…）是视频 */
    private static String ftypBrand(byte[] b) {
        if (b.length < 12) return "";
        StringBuilder s = new StringBuilder();
        for (int i = 8; i < 12; i++) {
            int c = b[i] & 0xFF;
            s.append(c >= 32 && c < 127 ? (char) c : ' ');
        }
        return s.toString().toLowerCase(Locale.US);
    }
    private static boolean stillBrand(String s) {
        return s.startsWith("heic") || s.startsWith("heix") || s.startsWith("hevc")
            || s.startsWith("hevx") || s.startsWith("mif1") || s.startsWith("msf1")
            || s.startsWith("avif") || s.startsWith("avis");
    }
    private static boolean audioBrand(String s) {
        return s.startsWith("m4a") || s.startsWith("m4b") || s.startsWith("f4a");
    }

    /**
     * 媒体大类：魔数优先、扩展名兜底，返回 image / video / audio / ""。
     * 用户把后缀改成 .WCT / .WWK 也照样认得；只用于「能不能直接查看」，不改 kind 的原有语义。
     */
    public static String mediaKind(File f) {
        byte[] b = Util.head(f, 64);
        if (b.length == 0) return "";

        // ① ftyp 容器先细分，避免把 HEIC / AVIF 图片误判成 MP4 视频
        if (m(b, 4, "ftyp")) {
            String br = ftypBrand(b);
            if (stillBrand(br)) return "image";
            if (audioBrand(br)) return "audio";
            return "video";
        }
        String k = kind(f);
        if (k.contains("图片")) return "image";
        if (k.contains("音频")) return "audio";
        if (k.contains("视频")) return "video";

        // ② 补充魔数
        if (m(b, 0, 'B', 'M')) return "image";                                   // BMP
        if (m(b, 0, 0x49, 0x49, 0x2A, 0x00) || m(b, 0, 0x4D, 0x4D, 0x00, 0x2A)) return "image"; // TIFF
        if (m(b, 0, 0x1A, 0x45, 0xDF, 0xA3)) return "video";                   // WebM / MKV (EBML)
        if (m(b, 0, "RIFF") && m(b, 8, "AVI ")) return "video";                 // AVI
        if (m(b, 0, "RIFF") && m(b, 8, "WAVE")) return "audio";                 // WAV
        if (m(b, 0, "FLV")) return "video";                                     // FLV
        if (m(b, 0, "fLaC")) return "audio";                                    // FLAC
        if (b.length >= 189 && (b[0] & 0xFF) == 0x47 && (b[188] & 0xFF) == 0x47) return "video"; // TS
        if (m(b, 0, 0x00, 0x00, 0x01, 0xBA) || m(b, 0, 0x00, 0x00, 0x01, 0xB3)) return "video"; // MPEG

        // ③ 后缀兜底：内容已认出是文本 / HTML / ZIP / PDF 时不覆盖，
        //    否则下载失败存下来的错误页也会被当成视频去播
        if (!k.equals("未知二进制")) return "";
        String e = Util.ext(f.getName()).toLowerCase(Locale.US);
        if (e.equals("jpg") || e.equals("jpeg") || e.equals("png") || e.equals("gif")
            || e.equals("webp") || e.equals("bmp") || e.equals("tif") || e.equals("tiff")
            || e.equals("heic") || e.equals("heif") || e.equals("avif") || e.equals("jfif")) return "image";
        if (e.equals("mp4") || e.equals("m4v") || e.equals("mov") || e.equals("3gp")
            || e.equals("3g2") || e.equals("webm") || e.equals("mkv") || e.equals("avi")
            || e.equals("flv") || e.equals("ts") || e.equals("mts") || e.equals("mpg")
            || e.equals("mpeg") || e.equals("wmv")) return "video";
        if (e.equals("mp3") || e.equals("m4a") || e.equals("aac") || e.equals("wav")
            || e.equals("ogg") || e.equals("oga") || e.equals("flac") || e.equals("opus")
            || e.equals("wma") || e.equals("amr") || e.equals("mid")) return "audio";
        return "";
    }

    /** 列表卡片上给人看的短标签 */
    public static String mediaLabel(File f) {
        String k = mediaKind(f);
        if (k.equals("image")) return "🖼 图片 · 可直接查看";
        if (k.equals("video")) return "▶ 视频 · 可直接播放";
        if (k.equals("audio")) return "♫ 音频 · 可直接播放";
        return "";
    }

    /**
     * 0.54：给播放器错误页看的「到底什么格式」。
     * 之前「某些视频解决不了」只能回一句「解码器播不了」，用户没法判断是容器、
     * 编码还是文件真坏了；这里按魔数说出容器名，边界写在界面上。
     */
    public static String mediaFormatLabel(File f) {
        byte[] b = Util.head(f, 64);
        if (b.length == 0) return "未知格式 / 空文件";
        if (m(b, 4, "ftyp")) {
            String br = ftypBrand(b);
            if (stillBrand(br)) return "HEIC / AVIF 图片（MP4 容器）";
            if (audioBrand(br)) return "M4A 音频（MP4 容器）";
            return "MP4 / MOV / 3GP（ISO BMFF 容器）";
        }
        if (m(b, 0, 0x1A, 0x45, 0xDF, 0xA3)) return "WebM / MKV（Matroska 容器，内建播放器常不支持）";
        if (m(b, 0, "RIFF") && m(b, 8, "AVI ")) return "AVI 容器（内建播放器常不支持）";
        if (m(b, 0, "RIFF") && m(b, 8, "WAVE")) return "WAV / PCM 音频";
        if (m(b, 0, "FLV")) return "FLV 容器（内建播放器常不支持）";
        if (m(b, 0, "fLaC")) return "FLAC 无损音频";
        if (m(b, 0, "ID3") || (b.length > 1 && (b[0] & 0xFF) == 0xFF
                && (b[1] & 0xE0) == 0xE0)) return "MP3 音频";
        if (m(b, 0, "OggS")) return "OGG / Vorbis / Opus 音频";
        if (m(b, 0, 0xFF, 0xD8, 0xFF)) return "JPEG 图片";
        if (m(b, 0, 0x89, 0x50, 0x4E, 0x47)) return "PNG 图片";
        if (m(b, 0, "GIF87a") || m(b, 0, "GIF89a")) return "GIF 动图";
        if (m(b, 0, "RIFF") && m(b, 8, "WEBP")) return "WebP 图片";
        if (m(b, 0, 0x00, 0x00, 0x01, 0xBA) || m(b, 0, 0x00, 0x00, 0x01, 0xB3))
            return "MPEG-PS 视频（内建播放器常不支持）";
        String k = kind(f);
        return k.equals("未知二进制") ? "未知容器（按扩展名归类）" : k;
    }
    public static boolean isZip(String k)   { return k.equals("ZIP 容器"); }
    /** 0.104：RAR 也是「能列条目的容器」，不再当纯二进制甩一屏 HEX */
    public static boolean isContainer(String k) { return isZip(k) || k.equals("RAR 压缩包"); }
    public static boolean isHtml(String k)  { return k.contains("HTML/XML"); }
    public static boolean isText(String k)  { return k.contains("文本") || k.contains("JSON"); }
    public static boolean isBinary(String k) {
        return k.contains("二进制") || k.contains("字节码") || k.contains("压缩流")
            || k.contains("压缩包") || k.contains("数据库") || k.equals("PDF 文档") || k.equals("ZIP 容器");
    }

    /** ZIP 子类型：APK / DOCX / XLSX / PPTX / EPUB / JAR / ODT … 也按内部条目认，不按后缀 */
    public static String zipSubtype(File f) {
        List<String> n = zipNames(f);
        for (String s : n) {
            if (s.equals("AndroidManifest.xml")) return "APK 安装包";
            if (s.equals("word/document.xml")) return "DOCX 文档";
            if (s.equals("xl/workbook.xml")) return "XLSX 表格";
            if (s.equals("ppt/presentation.xml")) return "PPTX 演示";
            if (s.equals("content.xml")) return "ODT/ODS 开放文档";
            if (s.equals("META-INF/container.xml")) return "EPUB 电子书";
        }
        return "ZIP 压缩包";
    }

    public static List<String> zipNames(File f) {
        List<String> r = new ArrayList<String>();
        ZipFile z = null;
        try {
            z = new ZipFile(f);
            Enumeration<? extends ZipEntry> e = z.entries();
            while (e.hasMoreElements() && r.size() < 600) r.add(e.nextElement().getName());
        } catch (Exception ex) {
            // 0.104：GBK 文件名会让默认 ZipFile 整包抛错，改用兜底解析器按 GB18030 读名
            try {
                ZipCompat.Result c = ZipCompat.list(f);
                for (ZipCompat.Item it : c.items) if (r.size() < 600) r.add(it.name);
            } catch (Exception ignore) {}
        }
        finally { try { if (z != null) z.close(); } catch (Exception e) {} }
        return r;
    }

    /** 0.104：容器清单统一入口，ZIP / RAR 都能列，失败给可读原因不甩异常栈 */
    public static String containerListing(File f, String k) {
        if (k.equals("RAR 压缩包")) return RarOpen.listing(f);
        if (!isZip(k)) return "（不是容器文件，没有条目清单；请用 HEX 查看字节）";
        String s = zipListing(f);
        if (s.startsWith("无法解析 ZIP 结构") || s.contains("invalid CEN")) {
            try {
                ZipCompat.Result c = ZipCompat.list(f);
                StringBuilder b = new StringBuilder("共 " + c.items.size() + " 个条目（兜底解析）\n\n");
                int i = 0;
                for (ZipCompat.Item it : c.items) {
                    i++;
                    b.append(String.format("%-7s %s\n", Util.size(it.usize), it.name));
                    if (it.skip.length() > 0) b.append("        ⚠ ").append(it.skip).append('\n');
                }
                for (String n : c.notes) b.append("⚠ ").append(n).append('\n');
                b.append("\n").append(ZipCompat.report(c)).append("\n")
                 .append("—— 完整清单，未截断\n").append(ZipCompat.note());
                return b.toString();
            } catch (Exception ex) {
                return s + "\n兜底解析也失败：" + ex.getMessage();
            }
        }
        return s;
    }

    public static String zipListing(File f) {
        StringBuilder s = new StringBuilder();
        ZipFile z = null;
        int i = 0;
        try {
            z = new ZipFile(f);
            Enumeration<? extends ZipEntry> e = z.entries();
            while (e.hasMoreElements()) {
                ZipEntry en = e.nextElement();
                i++;
                if (i <= 20000) {
                    s.append(String.format("%-7s %s\n", en.isDirectory() ? "[目录]" : Util.size(en.getSize()), en.getName()));
                }
            }
            if (i > 20000) s.append("\n… 其余 ").append(i - 20000).append(" 条（防超长，可切 HEX 查原始字节）\n");
            else s.append("\n—— 完整清单，共 ").append(i).append(" 条，未截断\n");
        } catch (Exception ex) { s.append("无法解析 ZIP 结构: ").append(ex.getMessage()).append("\n"); }
        finally { try { if (z != null) z.close(); } catch (Exception e) {} }
        return "共 " + i + " 个条目\n\n" + s;
    }

    /** 从任意文件里尽量挖出「可读文章 / 文字内容」 */
    public static String content(File f, String k) {
        // 0.97：不再「超过 40 MB 就跳过全文」。容器按条目全量列（不省略），
        // 文本按页读取当前段；两者都标「未截断，可翻页 / 切条目取全文」。
        if (k.equals("RAR 压缩包")) return RarOpen.listing(f);
        if (isZip(k)) return zipText(f);
        if (f.length() > 40L * 1024 * 1024) return textPage(f, k, 0);
        if (k.equals("PDF 文档")) return pdfText(f);
        if (k.contains("二进制") || k.contains("字节码") || k.contains("数据库") || k.contains("压缩流")) {
            // 二进制不做「文档」处理，但顺带捞一下里面嵌的可打印字符串
            return stringsFromBinary(f);
        }
        return Util.decode(Util.all(f, MAX_TEXT));
    }

    /** 0.97：按字节范围读一页，大文件不再整份进内存、也不再「跳过全文抽取」。 */
    public static final long PAGE_BYTES = 256L * 1024;
    public static int pageCount(File f) {
        if (f == null) return 1;
        return (int) Math.max(1, (f.length() + PAGE_BYTES - 1) / PAGE_BYTES);
    }
    public static String textPage(File f, String k, int page) {
        int pages = pageCount(f);
        if (page < 0) page = 0;
        if (page >= pages) page = pages - 1;
        long off = page * PAGE_BYTES;
        long len = Math.min(PAGE_BYTES, f.length() - off);
        if (len <= 0) return "（本页无数据）";
        byte[] buf = new byte[(int) len];
        java.io.RandomAccessFile raf = null;
        try {
            raf = new java.io.RandomAccessFile(f, "r");
            raf.seek(off); raf.readFully(buf);
        } catch (Throwable e) {
            return "按页读取失败：" + e.getClass().getSimpleName();
        } finally { try { if (raf != null) raf.close(); } catch (Throwable ignore) {} }
        String body = TextCodec.decode(buf).text;
        return "【大文件按页读取 · 未截断】第 " + (page + 1) + " / " + pages + " 页"
             + "（" + Util.size(off) + " ~ " + Util.size(off + len) + "，共 " + Util.size(f.length()) + "）\n"
             + "可切 HEX 或「容器条目」看任意位置；本页不是全文，但全文没有被丢弃。\n\n"
             + body;
    }

    private static String zipText(File f) {
        StringBuilder out = new StringBuilder();
        ZipFile z = null;
        int total = 0;
        try {
            z = new ZipFile(f);
            // 0.103：APK 是安装包不是文档。之前把二进制 AndroidManifest.xml 当成
            // 普通 .xml 用 Util.decode 硬解，又主动扫 AXML 里的 UTF-16 字符串，
            // 结果满屏怪字、看着像「反编译」。其实一行 Java/dex 都没还原。
            // 这版只列条目名与大小，明确不反编译、不解 dex、不解二进制 AXML。
            if (z.getEntry("classes.dex") != null) {
                return "【APK 安装包】按文件内容识别（ZIP 容器）\n"
                     + "这里没有反编译：没有还原 Java / Kotlin 代码、没有解 classes.dex、"
                     + "也没有解析二进制 AndroidManifest.xml。\n"
                     + "下面只把包内条目名与大小原样列出；结构请切「容器条目」，原始字节请切 HEX。\n\n"
                     + zipListing(f);
            }
            Enumeration<? extends ZipEntry> e = z.entries();
            while (e.hasMoreElements() && total < MAX_TEXT) {
                ZipEntry en = e.nextElement();
                if (en.isDirectory() || en.getSize() > 4L * 1024 * 1024) continue;
                String n = en.getName().toLowerCase();
                boolean want = n.endsWith("word/document.xml") || n.startsWith("word/header") || n.startsWith("word/footer")
                    || n.endsWith("sharedstrings.xml") || n.startsWith("xl/worksheets/")
                    || n.startsWith("ppt/slides/slide") || n.startsWith("ppt/notesslides/")
                    || n.endsWith("content.xml") || n.endsWith("container.xml")
                    || n.endsWith(".txt") || n.endsWith(".md") || n.endsWith(".json") || n.endsWith(".csv")
                    || n.endsWith(".xml") || n.endsWith(".html") || n.endsWith(".htm") || n.endsWith(".opf")
                    || n.endsWith("manifest.mf") || n.endsWith("meta-inf/manifest.mf");
                if (!want) continue;
                java.io.InputStream in = null;
                try {
                    in = z.getInputStream(en);
                    java.io.ByteArrayOutputStream o = new java.io.ByteArrayOutputStream();
                    byte[] buf = new byte[8192]; int r;
                    while ((r = in.read(buf)) > 0 && o.size() < 300000) o.write(buf, 0, r);
                    byte[] rawXml = o.toByteArray();
                    // 二进制 AXML 以 0x03 0x00 开头，不是文本 XML；硬解只会得到一屏乱码
                    if (rawXml.length >= 2 && (rawXml[0] & 0xff) == 0x03 && (rawXml[1] & 0xff) == 0x00)
                        continue;
                    String txt = Util.strip(Util.decode(rawXml));
                    if (txt.length() > 0) {
                        out.append("\n──── ").append(en.getName()).append(" ────\n").append(txt).append("\n");
                        total += txt.length();
                    }
                } catch (Exception ex) {}
                finally { Util.close(in); }
            }
        } catch (Exception ex) { out.append("ZIP 解析失败: ").append(ex.getMessage()); }
        finally { try { if (z != null) z.close(); } catch (Exception e) {} }
        if (out.length() == 0) return "该容器内没有可直接抽取的文本条目（多为纯二进制资源）。\n可切到「ZIP 条目」看清单，或「HEX」看原始字节。";
        return out.toString();
    }

    private static byte[] readStream(java.io.InputStream in, int limit) throws Exception {
        java.io.ByteArrayOutputStream o = new java.io.ByteArrayOutputStream();
        byte[] b = new byte[8192]; int n;
        while ((n = in.read(b)) > 0 && o.size() < limit) o.write(b, 0, n);
        return o.toByteArray();
    }

    /** 二进制 AXML 里含大量 UTF-16LE 字符串，扫出来给个可读概览 */
    private static String axmlStrings(byte[] b) {
        StringBuilder s = new StringBuilder();
        StringBuilder cur = new StringBuilder();
        for (int i = 0; i + 1 < b.length; i += 2) {
            int lo = b[i] & 0xFF, hi = b[i + 1] & 0xFF;
            int ch = lo | (hi << 8);
            if (ch >= 32 && ch < 127) cur.append((char) ch);
            else { if (cur.length() >= 4) s.append(cur).append("  "); cur.setLength(0); }
        }
        if (cur.length() >= 4) s.append(cur);
        return s.toString().trim();
    }

    private static String pdfText(File f) {
        byte[] b = Util.all(f, 2000000);
        StringBuilder s = new StringBuilder();
        s.append("PDF 版本: ").append(new String(b, 0, Math.min(8, b.length))).append("\n\n");
        String raw;
        try { raw = new String(b, "ISO-8859-1"); } catch (Exception e) { raw = new String(b); }
        String[] keys = {"/Title", "/Author", "/Subject", "/Producer", "/Creator", "/CreationDate"};
        for (String k : keys) {
            int i = raw.indexOf(k);
            if (i >= 0) s.append(k.substring(1)).append(": ")
                         .append(raw.substring(i, Math.min(i + 160, raw.length())).replaceAll("[()\\r\\n]", " ").trim()).append("\n");
        }
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("\\(([^)]{2,200})\\)\\s*Tj").matcher(raw);
        int c = 0;
        while (m.find() && c < 300) { s.append(m.group(1)).append("\n"); c++; }
        if (c == 0) s.append("\n（正文多为压缩流，内置抽取器读不出文字；请用 HEX 看结构，或交给系统 PDF 阅读器打开。）\n");
        return s.toString();
    }

    private static String stringsFromBinary(File f) {
        byte[] b = Util.all(f, 2000000);
        StringBuilder s = new StringBuilder("可打印字符串（从原始字节中扫描，非「文档」渲染）：\n\n");
        StringBuilder cur = new StringBuilder();
        int count = 0;
        for (int i = 0; i < b.length; i++) {
            int x = b[i] & 0xFF;
            if (x >= 32 && x < 127) cur.append((char) x);
            else {
                if (cur.length() >= 6) { s.append(cur).append('\n'); if (++count > 400) break; }
                cur.setLength(0);
            }
        }
        if (count == 0) s.append("（未发现可打印字符串，纯字节数据，请切 HEX 查看）\n");
        return s.toString();
    }
}

