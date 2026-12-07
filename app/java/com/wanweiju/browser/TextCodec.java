
package com.wanweiju.browser;

import java.nio.ByteBuffer;
import java.nio.charset.Charset;
import java.nio.charset.CharsetDecoder;
import java.nio.charset.CharsetEncoder;
import java.nio.charset.CodingErrorAction;

/**
 * 0.82：统一文本编码探测与回写 —— 修「用浏览器保存之后变成生僻字 / 异体字」。
 *
 * 真因有三条，全在旧链路里：
 *   ① Util.decode 只试 UTF-8，失败就直接 `new String(b,"GBK")`。GBK 的合法字节串
 *      常常也是「看起来合法」的 UTF-8 片段，或反过来；错解出来的字符大量落在
 *      CJK 基本区里的生僻字、异体字、兼容表意文字，用户看到的就是「一屏怪字」。
 *   ② ViewerActivity 编辑保存写死 `getBytes("UTF-8")`：GBK / UTF-16 / Big5 原文件
 *      读进来已经被错解，再写成 UTF-8 等于把乱码**固化**进文件，原文件彻底坏掉。
 *   ③ 导出 TXT 写 UTF-8 BOM，部分系统文本查看器把 EF BB BF 按本地编码显示成
 *      「锘 / ï»¿」这类怪字，看着也像生僻字。
 *
 * 本类做两件事：
 *   · decode：BOM → 严格 UTF-8 → UTF-16 特征 → GB18030/GBK/Big5/UTF-16 打分，
 *     打分里**惩罚生僻字 / 异体字 / 兼容表意文字 / 私用区 / 典型乱码串**，
 *     让「正确解码出的常用汉字」明显压过「错解出的一屏生僻字」；
 *   · encode：按探测到的**原字符集**写回，并保留原文件有没有 BOM，
 *     不乱改编码、不偷偷加 BOM。
 *
 * 纯 Java、无 Android 依赖，JVM 可逐字节真跑（Test89）。
 */
public final class TextCodec {
    private TextCodec() {}

    /** 探测结果：文本 / 实际字符集 / 原文件是否带 BOM / BOM 字节 */
    public static final class Decoded {
        public final String text, charset;
        public final boolean hadBom;
        public final byte[] bom;
        Decoded(String t, String c, boolean h, byte[] b) {
            text = t; charset = c; hadBom = h; bom = b;
        }
        public String label() { return charset + (hadBom ? "（带 BOM）" : ""); }
    }

    /** 常用汉字：正确中文里密度极高，错解出的生僻字串里几乎没有 */
    private static final String COMMON =
        "的一是在不了有人作者他这为之大来以个中上们到说国和地也子时道出而要于就下得可作者"
      + "年生自会那后能对着事其里所去行过家十用发天如然作方成者多日都三二一同么当起与"
      + "好看学进种将还分此心面又定见只主没公从问前关开第回章目话说文本网页地址时间"
      + "保存导出下载文件大小字数版更新日志功能设置使用可以不能没有请输入选择打开关闭"
      + "中文英文翻译词典音乐视频图片文件仓库图书馆博物馆世界名著诗词古文全文节选"
      + "年月日时分秒万千百第条款项录号名称标题作者内容数据本机系统应用服务记录"
      + "和安装软件包签名证书校验值直接覆盖不会丢已有联网上传账号隐私权限"
      + "来电号码拦截放行白名单黑名单统计趋势评估效果规则判定库内置本地"
      + "山石水火风雨云天地人父子君臣王侯将相兵马牛羊花鸟虫鱼东西南北"
      + "看见听闻知行学问思读写记传留改动加删清空续查搜复制粘贴另存为"
      + "是是非非此彼其之乎者也矣焉哉因为所以但而且则乃若虽然后前左右内外"
      /* 0.83：繁体常用字。旧打分只认简体，Big5 正解的「這為說國」全被当生僻字扣分，
         反而让 GB18030 错解的一屏怪字胜出；补上后无 meta 的 Big5 也能判对。 */
      + "這為說國來個們時於後裡過還將對開關見從問進種發會學書寫聽讀記傳動"
      + "導選複製貼另存檔頁軟體網路資料訊息處理教學課程專案程式設計測試"
      + "萬千百年月日分秒東西南北風雲山水火天地人父子君臣王侯將相兵馬牛羊"
      + "華夏古今中外文明藝術歷史博物館圖書館展覽藏品文物書畫詩詞";

    /** 典型乱码串：GBK 被当 UTF-8 / UTF-8 被当 GBK 时的高频产物 */
    private static final String[] GIBBERISH = {
        "锟斤拷", "烫烫烫", "屯屯屯", "綐顎嫗", "绔捞锟", "锘", "ï»¿",
        "浣犲ソ", "涓枃", "鏉ユ簮", "缈昏瘧", "鎻掍欢", "涓婁紶"
    };

    /** 打分：常用汉字加权，生僻字 / 异体字 / 兼容区 / 私用区 / 乱码串重罚 */
    private static int score(String s) {
        int ok = 0, bad = 0, n = Math.min(s.length(), 30000);
        for (int i = 0; i < n; i++) {
            char c = s.charAt(i);
            if (c == '\uFFFD' || c == 0) { bad += 4; continue; }
            if (c == '\n' || c == '\r' || c == '\t') { ok++; continue; }
            if (COMMON.indexOf(c) >= 0) { ok += 3; continue; }
            if (c >= 0x4E00 && c <= 0x9FFF) { bad++; continue; }          // 生僻 / 异体字
            if (c >= 0x3400 && c <= 0x4DBF) { bad += 4; continue; }        // CJK 扩展 A
            if (c >= 0xF900 && c <= 0xFAFF) { bad += 4; continue; }        // 兼容表意文字
            if (c >= 0xE000 && c <= 0xF8FF) { bad += 4; continue; }        // 私用区
            if (c >= 0x3000 && c <= 0x303F) { ok += 2; continue; }         // CJK 标点
            if (c >= 0xFF00 && c <= 0xFFEF) { ok++; continue; }             // 全角
            if (c >= 0x20 && c < 0x7F) { ok++; continue; }
            if (c < 0x20) { bad += 4; continue; }
            bad++;
        }
        for (String g : GIBBERISH) {
            int from = 0, hit;
            while ((hit = s.indexOf(g, from)) >= 0 && hit < n) { bad += 8; from = hit + g.length(); }
        }
        return ok - bad;
    }

    /** 严格 UTF-8：只要有一处非法字节就不算，避免半串乱码被当成合法 UTF-8 */
    private static boolean strictUtf8(byte[] b) {
        try {
            CharsetDecoder d = Charset.forName("UTF-8").newDecoder()
                    .onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT);
            d.decode(ByteBuffer.wrap(b));
            return true;
        } catch (Throwable e) { return false; }
    }

    public static Decoded decode(byte[] raw) {
        if (raw == null || raw.length == 0) return new Decoded("", "UTF-8", false, null);
        int n = raw.length;
        if (n >= 3 && (raw[0] & 0xFF) == 0xEF && (raw[1] & 0xFF) == 0xBB && (raw[2] & 0xFF) == 0xBF) {
            byte[] bom = new byte[] { (byte) 0xEF, (byte) 0xBB, (byte) 0xBF };
            return new Decoded(new String(raw, 3, n - 3, Charset.forName("UTF-8")),
                    "UTF-8", true, bom);
        }
        if (n >= 2 && (raw[0] & 0xFF) == 0xFF && (raw[1] & 0xFF) == 0xFE) {
            byte[] bom = new byte[] { (byte) 0xFF, (byte) 0xFE };
            return new Decoded(new String(raw, 2, n - 2, Charset.forName("UTF-16LE")),
                    "UTF-16LE", true, bom);
        }
        if (n >= 2 && (raw[0] & 0xFF) == 0xFE && (raw[1] & 0xFF) == 0xFF) {
            byte[] bom = new byte[] { (byte) 0xFE, (byte) 0xFF };
            return new Decoded(new String(raw, 2, n - 2, Charset.forName("UTF-16BE")),
                    "UTF-16BE", true, bom);
        }
        int zeros = 0, probe = Math.min(n, 4096);
        for (int i = 0; i < probe; i++) if (raw[i] == 0) zeros++;
        boolean utf16 = zeros > probe / 5;
        if (strictUtf8(raw) && !utf16)
            return new Decoded(new String(raw, Charset.forName("UTF-8")), "UTF-8", false, null);
        String[] cs = utf16
            ? new String[] { "UTF-16LE", "UTF-16BE", "GB18030", "UTF-8" }
            : new String[] { "GB18030", "GBK", "Big5", "UTF-16LE", "UTF-8" };
        String best = null, bestCs = cs[0];
        int bestScore = Integer.MIN_VALUE;
        for (String c : cs) {
            try {
                String s = new String(raw, Charset.forName(c));
                int sc = score(s);
                if (sc > bestScore) { bestScore = sc; best = s; bestCs = c; }
            } catch (Throwable ignore) {}
        }
        return new Decoded(best == null ? new String(raw, Charset.forName("UTF-8")) : best,
                bestCs, false, null);
    }

    /** 按原字符集写回，保留原 BOM 状态；不改编码、不偷加 BOM */
    public static byte[] encode(String text, Decoded src) {
        String cs = src == null ? "UTF-8" : src.charset;
        byte[] bom = src == null ? null : src.bom;
        try {
            CharsetEncoder e = Charset.forName(cs).newEncoder()
                    .onMalformedInput(CodingErrorAction.REPLACE)
                    .onUnmappableCharacter(CodingErrorAction.REPLACE);
            ByteBuffer bb = e.encode(java.nio.CharBuffer.wrap(text == null ? "" : text));
            byte[] body = new byte[bb.remaining()];
            bb.get(body);
            if (bom == null || bom.length == 0) return body;
            byte[] out = new byte[bom.length + body.length];
            System.arraycopy(bom, 0, out, 0, bom.length);
            System.arraycopy(body, 0, out, bom.length, body.length);
            return out;
        } catch (Throwable ignore) {
            return (text == null ? "" : text).getBytes(Charset.forName("UTF-8"));
        }
    }

    /** 0.83：给导入副本用 —— 按字符集名编码，BOM 按该字符集惯例保留 */
    public static byte[] encode(String text, String csName) {
        String cs = csName == null ? "UTF-8" : csName.replace("（带 BOM）", "").trim();
        try {
            byte[] body = (text == null ? "" : text).getBytes(Charset.forName(cs));
            if (csName == null || !csName.contains("BOM")) return body;
            byte[] bom = cs.startsWith("UTF-16LE") ? new byte[]{(byte)0xFF,(byte)0xFE}
                       : cs.startsWith("UTF-16BE") ? new byte[]{(byte)0xFE,(byte)0xFF}
                       : new byte[]{(byte)0xEF,(byte)0xBB,(byte)0xBF};
            byte[] out = new byte[bom.length + body.length];
            System.arraycopy(bom,0,out,0,bom.length);
            System.arraycopy(body,0,out,bom.length,body.length);
            return out;
        } catch (Throwable e) { return utf8NoBom(text); }
    }

    /** 纯 UTF-8 无 BOM：导出 TXT 用，不给系统查看器留怪字 */
    public static byte[] utf8NoBom(String text) {
        return (text == null ? "" : text).getBytes(Charset.forName("UTF-8"));
    }

    /**
     * 0.83：给 HTML 仓库用 —— 只看文件头就判出真实编码，不全文件读进内存。
     * 优先 BOM / UTF-16 零字节 / <meta charset> / <meta http-equiv content=...charset=>，
     * 再退回严格 UTF-8 + GB 系打分。返回的是 Android WebView 能直接用的字符集名。
     */
    public static String probeHtmlCharset(byte[] head) {
        if (head == null || head.length == 0) return "UTF-8";
        if (head.length >= 3 && (head[0]&0xFF)==0xEF && (head[1]&0xFF)==0xBB && (head[2]&0xFF)==0xBF)
            return "UTF-8";
        if (head.length >= 2 && (head[0]&0xFF)==0xFF && (head[1]&0xFF)==0xFE) return "UTF-16LE";
        if (head.length >= 2 && (head[0]&0xFF)==0xFE && (head[1]&0xFF)==0xFF) return "UTF-16BE";
        int zeros = 0, probe = Math.min(head.length, 4096);
        for (int i = 0; i < probe; i++) if (head[i] == 0) zeros++;
        if (zeros > probe / 5) return "UTF-16LE";
        String s = new String(head, Charset.forName("ISO-8859-1")).toLowerCase(java.util.Locale.US);
        java.util.regex.Matcher m = java.util.regex.Pattern
                .compile("charset\\s*=\\s*[\"']?([a-z0-9\\-_]+)").matcher(s);
        if (m.find()) {
            String cs = m.group(1);
            if (cs.contains("gb2312") || cs.equals("gbk") || cs.equals("gb18030")) return "GB18030";
            if (cs.contains("big5")) return "Big5";
            if (cs.contains("utf-8") || cs.equals("utf8")) return "UTF-8";
            if (cs.contains("utf-16")) return "UTF-16LE";
            if (cs.contains("shift_jis") || cs.contains("sjis")) return "Shift_JIS";
        }
        // 没写 meta：裁到 UTF-8 边界后严格判，剩下的按打分挑 GB 系
        int len = head.length;
        while (len > 0 && (head[len-1] & 0xC0) == 0x80) len--;
        byte[] cut = java.util.Arrays.copyOf(head, len);
        if (strictUtf8(cut)) return "UTF-8";
        String[] cs = { "GB18030", "GBK", "Big5" };
        String best = "GB18030"; int bestScore = Integer.MIN_VALUE;
        for (String c : cs) {
            try { int sc = score(new String(head, Charset.forName(c)));
                  if (sc > bestScore) { bestScore = sc; best = c; } } catch (Throwable ignore) {}
        }
        return best;
    }

    public static String label(byte[] raw) { return decode(raw).label(); }
}

