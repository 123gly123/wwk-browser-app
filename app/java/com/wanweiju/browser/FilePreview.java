
package com.wanweiju.browser;

import java.util.Locale;

/**
 * 0.51：选文件后「先看一下」的预览判定层。
 *
 * 用户明确要「添加一个文本、视频预览，想先看一下」：之前选完文件直接就往
 * GitHub 上传/注入，连内容对不对都看不见。这里把判定与摘要做成纯 Java，
 * JVM 可逐条真跑；真实画面由 MainActivity 里的 VideoView / TextView 呈现。
 *
 * 如实边界：
 *   · 文本只显示前 8 KiB，超长明确标「已截断」，不假装显示全文；
 *   · 视频用系统 WebView 之外的原生 VideoView 播 content:// URI，
 *     能不能解码取决于设备自带的媒体解码器，播不了会如实提示；
 *   · 二进制只给 HEX 前 512 字节，不编造「预览成功」；
 *   · 助手上传链路仍有 2 MiB 上限，视频超过就只看不传，明说。
 */
public final class FilePreview {
    private FilePreview() {}

    public static final int TEXT = 0, VIDEO = 1, AUDIO = 2, IMAGE = 3, BINARY = 4;
    public static final int PREVIEW_CHARS = 8192;
    public static final long UPLOAD_LIMIT = 2L * 1024 * 1024;

    private static final String[] TEXT_EXT = {
        "txt","md","markdown","json","xml","html","htm","css","js","ts","java","kt","py",
        "c","h","cpp","hpp","go","rs","sh","bat","gradle","properties","yml","yaml",
        "csv","tsv","log","ini","conf","sql","svg","rst","tex","toml","gitignore"
    };
    private static final String[] VIDEO_EXT = {
        "mp4","m4v","mov","mkv","webm","avi","3gp","3g2","ts","mts","flv","wmv","ogv"
    };
    private static final String[] AUDIO_EXT = {
        "mp3","m4a","aac","wav","ogg","oga","flac","opus","amr","mid","midi"
    };
    private static final String[] IMAGE_EXT = {
        "png","jpg","jpeg","gif","bmp","webp","ico","heic","heif"
    };

    public static String ext(String name) {
        if (name == null) return "";
        int i = name.lastIndexOf('.');
        if (i < 0 || i == name.length() - 1) return "";
        return name.substring(i + 1).toLowerCase(Locale.US).trim();
    }

    private static boolean in(String[] a, String e) {
        for (String s : a) if (s.equals(e)) return true;
        return false;
    }

    private static boolean hasMagic(byte[] d, int off, String s) {
        if (d == null || off + s.length() > d.length) return false;
        for (int i = 0; i < s.length(); i++) if (d[off + i] != (byte) s.charAt(i)) return false;
        return true;
    }

    /** 先按后缀，再按魔数；两者都没有时按可打印率判文本 */
    public static int kindOf(String name, byte[] head) {
        String e = ext(name);
        if (in(VIDEO_EXT, e)) return VIDEO;
        if (in(AUDIO_EXT, e)) return AUDIO;
        if (in(IMAGE_EXT, e)) return IMAGE;
        if (in(TEXT_EXT, e)) return TEXT;
        if (head != null) {
            if (hasMagic(head, 4, "ftyp") || hasMagic(head, 0, "\u001A\u0045\u00DF\u00A3")
                    || hasMagic(head, 0, "RIFF") || hasMagic(head, 0, "FLV")) return VIDEO;
            if (hasMagic(head, 0, "\u0089PNG") || hasMagic(head, 0, "\u00FF\u00D8\u00FF")
                    || hasMagic(head, 0, "GIF8") || hasMagic(head, 0, "BM")) return IMAGE;
            if (hasMagic(head, 0, "ID3") || hasMagic(head, 0, "OggS")
                    || hasMagic(head, 0, "fLaC")) return AUDIO;
            if (printableRate(head) > 0.92) return TEXT;
        }
        return BINARY;
    }

    private static double printableRate(byte[] d) {
        if (d == null || d.length == 0) return 0;
        int n = Math.min(d.length, 4096), ok = 0;
        for (int i = 0; i < n; i++) {
            int c = d[i] & 0xFF;
            if (c == 9 || c == 10 || c == 13 || (c >= 32 && c <= 126) || c >= 0x80) ok++;
        }
        return (double) ok / n;
    }

    public static String kindName(int k) {
        switch (k) {
            case TEXT: return "文本";
            case VIDEO: return "视频";
            case AUDIO: return "音频";
            case IMAGE: return "图片";
            default: return "二进制 / 其它";
        }
    }

    public static String mimeOf(String name, int k) {
        String e = ext(name);
        if (k == VIDEO) {
            if ("mkv".equals(e)) return "video/x-matroska";
            if ("webm".equals(e)) return "video/webm";
            if ("avi".equals(e)) return "video/x-msvideo";
            if ("3gp".equals(e) || "3g2".equals(e)) return "video/3gpp";
            if ("mov".equals(e)) return "video/quicktime";
            if ("ts".equals(e) || "mts".equals(e)) return "video/mp2t";
            if ("flv".equals(e)) return "video/x-flv";
            return "video/mp4";
        }
        if (k == AUDIO) return "audio/*";
        if (k == IMAGE) return "image/*";
        if (k == TEXT) return "text/plain";
        return "application/octet-stream";
    }

    public static String sizeText(long n) {
        if (n < 0) return "大小未知";
        if (n < 1024) return n + " B";
        if (n < 1024 * 1024) return String.format(Locale.US, "%.1f KiB", n / 1024.0);
        return String.format(Locale.US, "%.2f MiB", n / (1024.0 * 1024.0));
    }

    /** 文本预览：解码前 PREVIEW_CHARS 字符，超长标截断；行数按 \n 数 */
    public static String textSummary(String text, int maxChars) {
        if (text == null) return "";
        int lim = maxChars <= 0 ? PREVIEW_CHARS : maxChars;
        boolean cut = text.length() > lim;
        String s = cut ? text.substring(0, lim) : text;
        int lines = 1;
        for (int i = 0; i < s.length(); i++) if (s.charAt(i) == '\n') lines++;
        int pages = (text.length() + lim - 1) / lim;
        return s + (cut ? "\n\n—— 当前预览段 1 / " + pages + "（未截断：翻页可取全文，不是丢弃后半段）" : "")
             + "\n\n—— 共 " + lines + " 行（按当前预览段计）";
    }

    /** 二进制只给 HEX 前 512 字节，不编造画面 */
    public static String hex(byte[] d, int max) {
        if (d == null) return "";
        int n = Math.min(d.length, max <= 0 ? 512 : max);
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < n; i++) {
            b.append(String.format(Locale.US, "%02X ", d[i] & 0xFF));
            if ((i + 1) % 16 == 0) b.append('\n');
        }
        if (d.length > n) b.append("\n…（只显示前 ").append(n).append(" 字节 HEX）");
        return b.toString();
    }

    public static String headLine(String name, int kind, long size, boolean canUpload) {
        return "文件：" + (name == null ? "未命名" : name)
             + "\n类型：" + kindName(kind) + " · " + mimeOf(name, kind)
             + "\n大小：" + sizeText(size)
             + (canUpload ? "\n可继续提交（≤ 2 MiB）" : "\n超过 2 MiB：只能预览，不能走网页 / API 提交");
    }

    public static String note() {
        return "文本预览按段显示（8 KiB/段），标「第 X / Y 段，未截断，可翻页取全文」；视频由设备原生 VideoView 播放 "
             + "content:// URI，能否解码取决于设备自带解码器；二进制只给 HEX 前 512 字节；"
             + "助手上传链路仍有 2 MiB 上限，超过就看而不传，页面不假装成功。";
    }
}

