
package com.wanweiju.browser;

import java.io.UnsupportedEncodingException;
import java.util.ArrayList;
import java.util.List;

/**
 * 0.121：App 内生成二维码 —— 纯 Java 自研编码器，不引 ZXing / 不联网。
 *
 * 为什么做它：用户说「作者把那个放到了二维码上扫不出来呀」。以前只能拿外部工具生成
 * 二维码再回来扫，出问题分不清是「图不对」还是「解码器不对」。现在 App 里能把一段
 * 文本 / URL / 新建文件的内容**直接生成二维码**，并当场用 {@link QrDecode} 回解，
 * 形成「编码 → 解码」闭环自测；生成的图也能保存到相册，用「🖼 从相册选图」扫。
 *
 * 支持：字节模式（UTF-8）、自动选版本 1..10、L/M/Q/H 四档纠错、8 种掩码按惩罚分选优、
 * Reed–Solomon 生成、BCH 格式信息（v≥7 另写版本信息）。矩阵约定与解码器一致：m[x][y]。
 *
 * 如实边界：不做汉字模式 / 结构化追加 / Micro QR / 徽标叠加；超过 v10 容量会明确报
 * 「内容太长」，不截断、不假装生成成功。
 */
public final class QrEncode {
    private QrEncode() {}

    public static final int ECL_L = 0, ECL_M = 1, ECL_Q = 2, ECL_H = 3;
    private static final int MAX_VERSION = 10;
    /** 与 QrDecode 的 EC_BITS 一致：L=01 M=00 Q=11 H=10 */
    private static final int[] EC_BITS = { 1, 0, 3, 2 };

    /** 每版本 4 档的 "组数,总码字,数据码字;..."（与解码器 EC_TABLE 同源，只用到 v10） */
    private static final String[] EC_TABLE = {
        "1,26,19;1,26,16;1,26,13;1,26,9",                       // v1
        "1,44,34;1,44,28;1,44,22;1,44,16",                       // v2
        "1,70,55;1,70,44;2,35,17;2,35,13",                       // v3
        "1,100,80;2,50,32;2,50,24;4,25,9",                       // v4
        "1,134,108;2,67,43;2,33,15|2,34,16;2,33,11|2,34,12",     // v5
        "2,86,68;4,43,27;4,43,19;4,43,15",                       // v6
        "2,98,78;4,49,31;2,32,14|4,33,15;4,39,13|1,40,14",       // v7
        "2,121,97;2,60,38|2,61,39;4,40,18|2,41,19;4,40,14|2,41,15", // v8
        "2,146,116;3,58,36|2,59,37;4,36,16|4,37,17;4,36,12|4,37,13", // v9
        "2,86,68|2,87,69;4,69,43|1,70,44;6,43,19|2,44,20;6,43,15|2,44,16", // v10
    };
    private static final int[][] ALIGN = {
        {}, {6,18}, {6,22}, {6,26}, {6,30}, {6,34}, {6,22,38},
        {6,24,42}, {6,26,46}, {6,28,50}, {6,30,54},
    };

    private static final int[] EXP = new int[512], LOG = new int[256];
    static {
        int x = 1;
        for (int i = 0; i < 255; i++) {
            EXP[i] = x; LOG[x] = i;
            x <<= 1;
            if ((x & 0x100) != 0) x ^= 0x11d;
        }
        for (int i = 255; i < 512; i++) EXP[i] = EXP[i - 255];
    }
    private static int mul(int a, int b) { return (a == 0 || b == 0) ? 0 : EXP[LOG[a] + LOG[b]]; }

    /** 名称 → 生成结果。JVM 可真跑：{@link #roundTrip} 用 QrDecode 回解验证。 */
    public static boolean[][] encode(String text, int ecl) throws Exception {
        if (text == null) text = "";
        if (ecl < 0 || ecl > 3) ecl = ECL_M;
        byte[] data;
        try { data = text.getBytes("UTF-8"); }
        catch (UnsupportedEncodingException e) { throw new Exception("UTF-8 不可用"); }

        int version = -1, cap = 0;
        for (int v = 1; v <= MAX_VERSION; v++) {
            int c = dataCodewords(v, ecl) * 8;
            int need = 4 + (v <= 9 ? 8 : 16) + data.length * 8;
            if (need <= c) { version = v; cap = dataCodewords(v, ecl); break; }
        }
        if (version < 0) throw new Exception("内容太长（UTF-8 " + data.length
                + " 字节），超过 v10 容量；请缩短文本或改用网址");

        BitBuf bb = new BitBuf();
        bb.put(4, 4);                                    // 字节模式
        bb.put(data.length, version <= 9 ? 8 : 16);      // 字符计数
        for (byte b : data) bb.put(b & 255, 8);
        int term = Math.min(4, cap * 8 - bb.size());
        bb.put(0, term);
        while (bb.size() % 8 != 0) bb.put(0, 1);
        List<Integer> cw = new ArrayList<Integer>();
        for (int i = 0; i < bb.size(); i += 8) cw.add(bb.byteAt(i / 8));
        boolean padHigh = true;
        while (cw.size() < cap) { cw.add(padHigh ? 0xEC : 0x11); padHigh = !padHigh; }

        byte[] interleaved = interleave(cw, version, ecl);
        return buildMatrix(interleaved, version, ecl);
    }

    private static int dataCodewords(int v, int ecl) {
        String[] g = EC_TABLE[v - 1].split(";")[ecl].split("\\|");
        int n = 0;
        for (String one : g) n += Integer.parseInt(one.split(",")[0])
                             * Integer.parseInt(one.split(",")[2]);
        return n;
    }

    private static byte[] interleave(List<Integer> cw, int v, int ecl) {
        String[] g = EC_TABLE[v - 1].split(";")[ecl].split("\\|");
        List<int[]> blocks = new ArrayList<int[]>();   // {总长, 数据长}
        int ecLen = 0;
        for (String one : g) {
            String[] p = one.split(",");
            int num = Integer.parseInt(p[0]), total = Integer.parseInt(p[1]), d = Integer.parseInt(p[2]);
            ecLen = total - d;
            for (int i = 0; i < num; i++) blocks.add(new int[]{ total, d });
        }
        int idx = 0, maxData = 0;
        for (int[] b : blocks) maxData = Math.max(maxData, b[1]);
        int[][] datas = new int[blocks.size()][];
        int[][] eccs = new int[blocks.size()][];
        for (int i = 0; i < blocks.size(); i++) {
            datas[i] = new int[blocks.get(i)[1]];
            for (int j = 0; j < datas[i].length; j++) datas[i][j] = cw.get(idx++);
            eccs[i] = rsRemainder(datas[i], ecLen);
        }
        List<Integer> out = new ArrayList<Integer>();
        for (int i = 0; i < maxData; i++)
            for (int b = 0; b < blocks.size(); b++)
                if (i < datas[b].length) out.add(datas[b][i]);
        for (int i = 0; i < ecLen; i++)
            for (int b = 0; b < blocks.size(); b++) out.add(eccs[b][i]);
        byte[] r = new byte[out.size()];
        for (int i = 0; i < r.length; i++) r[i] = (byte) (int) out.get(i);
        return r;
    }

    /** RS 生成多项式降幂系数 g[0]=1，长除法取 ecLen 个余数字节。 */
    private static int[] rsRemainder(int[] data, int ecLen) {
        int[] g = { 1 };
        for (int i = 0; i < ecLen; i++) {
            int[] ng = new int[g.length + 1];
            for (int j = 0; j < g.length; j++) {
                ng[j] ^= g[j];
                ng[j + 1] ^= mul(g[j], EXP[i]);
            }
            g = ng;
        }
        // 标准多项式长除法：msg = data || ecLen 个 0，逐项用 g[0]=1 消最高次
        int[] msg = new int[data.length + ecLen];
        System.arraycopy(data, 0, msg, 0, data.length);
        for (int i = 0; i < data.length; i++) {
            int factor = msg[i] & 255;
            if (factor == 0) continue;
            for (int j = 0; j <= ecLen; j++) msg[i + j] ^= mul(g[j], factor);
        }
        int[] rem = new int[ecLen];
        System.arraycopy(msg, data.length, rem, 0, ecLen);
        return rem;
    }

    /* ------------------------------ 矩阵 ------------------------------ */

    private static boolean[][] buildMatrix(byte[] cw, int v, int ecl) {
        int size = 17 + 4 * v;
        boolean[][] fx = new boolean[size][size];   // 功能图案（含格式/版本预留）
        // 先摆固定图案
        boolean[][] base = new boolean[size][size];
        // 参数是 7x7 定位符的**左上角**，函数内部再向外扩 1 格白色分隔
        finder(base, fx, 0, 0, size);
        finder(base, fx, size - 7, 0, size);
        finder(base, fx, 0, size - 7, size);
        for (int i = 8; i < size - 8; i++) {
            boolean d = (i % 2) == 0;
            cell(base, fx, 6, i, d);
            cell(base, fx, i, 6, d);
        }
        align(base, fx, v, size);
        // 格式信息区预留
        for (int i = 0; i <= 8; i++) { res(fx, 8, i, size); res(fx, i, 8, size); }
        for (int i = 0; i < 8; i++) { res(fx, 8, size - 1 - i, size); res(fx, size - 1 - i, 8, size); }
        // 版本信息区预留（v>=7）
        if (v >= 7) {
            for (int x = 0; x < 6; x++) for (int y = size - 11; y <= size - 9; y++) res(fx, x, y, size);
            for (int y = 0; y < 6; y++) for (int x = size - 11; x <= size - 9; x++) res(fx, x, y, size);
        }
        cell(base, fx, 8, size - 8, true);           // 暗模块

        int bestMask = 0; long bestPenalty = Long.MAX_VALUE;
        for (int mask = 0; mask < 8; mask++) {
            boolean[][] m = clone(base);
            placeData(m, fx, cw, mask, size);
            writeFormat(m, v, ecl, mask, size);
            if (v >= 7) writeVersion(m, v, size);
            long p = penalty(m, size);
            if (p < bestPenalty) { bestPenalty = p; bestMask = mask; }
        }
        boolean[][] out = clone(base);
        placeData(out, fx, cw, bestMask, size);
        writeFormat(out, v, ecl, bestMask, size);
        if (v >= 7) writeVersion(out, v, size);
        return out;
    }

    private static boolean[][] clone(boolean[][] a) {
        boolean[][] b = new boolean[a.length][];
        for (int i = 0; i < a.length; i++) b[i] = a[i].clone();
        return b;
    }
    private static void res(boolean[][] fx, int x, int y, int size) {
        if (x >= 0 && y >= 0 && x < size && y < size) fx[x][y] = true;
    }
    private static void cell(boolean[][] m, boolean[][] fx, int x, int y, boolean d) {
        if (x >= 0 && y >= 0 && x < m.length && y < m.length) { m[x][y] = d; fx[x][y] = true; }
    }
    private static void finder(boolean[][] m, boolean[][] fx, int cx, int cy, int size) {
        for (int dy = -1; dy <= 7; dy++) for (int dx = -1; dx <= 7; dx++) {
            int x = cx + dx, y = cy + dy;
            if (x < 0 || y < 0 || x >= size || y >= size) continue;
            boolean d = dx >= 0 && dx <= 6 && dy >= 0 && dy <= 6
                    && (dx == 0 || dx == 6 || dy == 0 || dy == 6
                        || (dx >= 2 && dx <= 4 && dy >= 2 && dy <= 4));
            cell(m, fx, x, y, d);
        }
    }
    private static void align(boolean[][] m, boolean[][] fx, int v, int size) {
        int[] p = ALIGN[v - 1];
        for (int r : p) for (int c : p) {
            if ((r == 6 && c == 6) || (r == 6 && c == size - 7) || (r == size - 7 && c == 6)) continue;
            for (int dy = -2; dy <= 2; dy++) for (int dx = -2; dx <= 2; dx++) {
                boolean d = Math.abs(dx) == 2 || Math.abs(dy) == 2 || (dx == 0 && dy == 0);
                cell(m, fx, c + dx, r + dy, d);
            }
        }
    }
    private static void placeData(boolean[][] m, boolean[][] fx, byte[] cw, int mask, int size) {
        int bitIdx = 0;
        int col = size - 1;
        boolean up = true;
        while (col > 0) {
            if (col == 6) col--;
            for (int i = 0; i < size; i++) {
                int y = up ? size - 1 - i : i;
                for (int k = 0; k < 2; k++) {
                    int x = col - k;
                    if (fx[x][y]) continue;
                    boolean bit = bitIdx < cw.length * 8
                            && ((cw[bitIdx >> 3] >> (7 - (bitIdx & 7))) & 1) != 0;
                    m[x][y] = bit ^ maskBit(mask, x, y);
                    bitIdx++;
                }
            }
            up = !up;
            col -= 2;
        }
    }
    private static boolean maskBit(int mask, int x, int y) {
        switch (mask) {
            case 0: return ((x + y) & 1) == 0;
            case 1: return (y & 1) == 0;
            case 2: return x % 3 == 0;
            case 3: return (x + y) % 3 == 0;
            case 4: return ((y / 2) + (x / 3)) % 2 == 0;
            case 5: return (x * y) % 2 + (x * y) % 3 == 0;
            case 6: return (((x * y) % 2 + (x * y) % 3) & 1) == 0;
            default: return (((x + y) & 1) + (x * y) % 3) % 2 == 0;
        }
    }
    private static long penalty(boolean[][] m, int size) {
        long p = 0;
        for (int y = 0; y < size; y++) {
            int run = 1;
            for (int x = 1; x <= size; x++) {
                boolean cur = x < size ? m[x][y] : !m[size - 1][y];
                if (cur == (x < size ? m[x - 1][y] : false) && x < size) run++;
                else { if (run >= 5) p += 3 + (run - 5); run = 1; }
            }
        }
        for (int x = 0; x < size; x++) {
            int run = 1;
            for (int y = 1; y <= size; y++) {
                boolean cur = y < size ? m[x][y] : !m[x][size - 1];
                if (cur == (y < size ? m[x][y - 1] : false) && y < size) run++;
                else { if (run >= 5) p += 3 + (run - 5); run = 1; }
            }
        }
        for (int y = 0; y < size - 1; y++) for (int x = 0; x < size - 1; x++) {
            boolean a = m[x][y];
            if (m[x + 1][y] == a && m[x][y + 1] == a && m[x + 1][y + 1] == a) p += 3;
            if (x + 3 < size && m[x + 1][y] != a && m[x + 2][y] == a
                    && m[x + 3][y] == a && (x + 4 >= size || !m[x + 4][y])) p += 40;
            if (y + 3 < size && m[x][y + 1] != a && m[x][y + 2] == a
                    && m[x][y + 3] == a && (y + 4 >= size || !m[x][y + 4])) p += 40;
        }
        int dark = 0;
        for (int y = 0; y < size; y++) for (int x = 0; x < size; x++) if (m[x][y]) dark++;
        p += Math.abs(dark * 20 - size * size * 10) / (size * size) * 10L;
        return p;
    }

    private static int bchFormat(int data) {
        int v = data << 10;
        for (int i = 14; i >= 10; i--)
            if (((v >> i) & 1) != 0) v ^= 0x537 << (i - 10);
        return ((data << 10) | v) ^ 0x5412;
    }
    private static void writeFormat(boolean[][] m, int v, int ecl, int mask, int size) {
        int bits = bchFormat((EC_BITS[ecl] << 3) | mask);
        // 第一组：与 QrDecode.formatBits(false) 完全反着写
        for (int i = 0; i < 6; i++) setBit(m, i, 8, bits, 14 - i);
        setBit(m, 7, 8, bits, 8);
        setBit(m, 8, 8, bits, 7);
        setBit(m, 8, 7, bits, 6);
        for (int j = 0; j < 6; j++) setBit(m, 8, 5 - j, bits, 5 - j);
        // 第二组：col 8 自下而上 8 位 + row 8 右侧 7 位
        for (int i = 0; i < 8; i++) setBit(m, 8, size - 1 - i, bits, 14 - i);
        for (int i = 0; i < 7; i++) setBit(m, size - 8 + i, 8, bits, 6 - i);
        // 左上、右下固定暗模块之外，格式区角上那颗定时位保持
        cellRaw(m, 8, size - 8, true);
    }
    private static void setBit(boolean[][] m, int x, int y, int bits, int pos) {
        if (x >= 0 && y >= 0 && x < m.length && y < m.length)
            m[x][y] = ((bits >> pos) & 1) != 0;
    }
    private static void cellRaw(boolean[][] m, int x, int y, boolean d) {
        if (x >= 0 && y >= 0 && x < m.length && y < m.length) m[x][y] = d;
    }
    private static int bchVersion(int v) {
        int r = v << 12;
        for (int i = 17; i >= 12; i--)
            if (((r >> i) & 1) != 0) r ^= 0x1f25 << (i - 12);
        return (v << 12) | r;
    }
    private static void writeVersion(boolean[][] m, int v, int size) {
        int bits = bchVersion(v);
        for (int i = 0; i < 18; i++) {
            boolean b = ((bits >> i) & 1) != 0;
            int a = i / 3, c = i % 3;
            cellRaw(m, size - 11 + c, a, b);
            cellRaw(m, a, size - 11 + c, b);
        }
    }

    /* ------------------------------ 输出 ------------------------------ */

    /** 生成 ARGB 像素：scale = 每模块像素，border = 静区模块数（默认 4）。 */
    public static int[] toArgb(boolean[][] m, int scale, int border) {
        if (scale < 1) scale = 1;
        if (border < 0) border = 0;
        int n = m.length + border * 2, w = n * scale;
        int[] out = new int[w * w];
        for (int y = 0; y < w; y++) for (int x = 0; x < w; x++) {
            int mx = x / scale - border, my = y / scale - border;
            boolean dark = mx >= 0 && my >= 0 && mx < m.length && my < m.length && m[mx][my];
            out[y * w + x] = dark ? 0xFF000000 : 0xFFFFFFFF;
        }
        return out;
    }
    public static int argbWidth(boolean[][] m, int scale, int border) {
        return (m.length + border * 2) * Math.max(1, scale);
    }

    /** 编码 → 解码闭环自测（JVM 真跑），返回 null 表示一致，否则返回差异说明。 */
    public static String roundTrip(String text, int ecl) {
        try {
            boolean[][] m = encode(text, ecl);
            int sc = 10;
            int[] px = toArgb(m, sc, 4);
            int w = argbWidth(m, sc, 4);
            String got = QrDecode.decodeOrReason(px, w, w);
            if (text.equals(got)) return null;
            return "回解不一致：期望「" + text + "」，实得「" + got + "」";
        } catch (Throwable e) {
            return "闭环异常：" + (e.getMessage() == null ? e.toString() : e.getMessage());
        }
    }

    public static String note() {
        return "0.121：App 内生成二维码（纯 Java 自研编码器），字节模式 UTF-8、自动选 v1..v10、"
             + "L/M/Q/H 四档、8 掩码选优、RS 与 BCH；生成后可当场回解自测，也能存进相册给扫码页扫。"
             + "如实：不做汉字模式 / 结构化追加 / Micro QR / 徽标，超过 v10 容量明确拒绝不截断。";
    }

    /** 简易位缓冲 */
    private static final class BitBuf {
        private final List<Integer> bytes = new ArrayList<Integer>();
        private int bits = 0;
        void put(int val, int n) {
            for (int i = n - 1; i >= 0; i--) {
                int b = (val >> i) & 1;
                if ((bits & 7) == 0) bytes.add(0);
                int last = bytes.size() - 1;
                bytes.set(last, bytes.get(last) | (b << (7 - (bits & 7))));
                bits++;
            }
        }
        int size() { return bits; }
        int byteAt(int i) { return i < bytes.size() ? bytes.get(i) : 0; }
    }
}

