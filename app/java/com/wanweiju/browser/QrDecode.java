
package com.wanweiju.browser;

import java.io.ByteArrayOutputStream;
import java.io.UnsupportedEncodingException;
import java.util.ArrayList;
import java.util.List;

/**
 * 0.119：自研二维码解码器（纯 Java，不引 ZXing / ML Kit / 任何第三方库）。
 *
 * 为什么自研：这个 App 一直不交系统下载器、不依赖 ROM 的扫码 App，
 * 而 ML Kit / ZXing 需要 Gradle 依赖，本工程是 ecj + aapt2 + d8 的轻量链，
 * 装不进 dex。所以直接把 QR 解码写进 App 里：装了就能扫，断网也能扫。
 *
 * 流程：Otsu + 局部自适应二值化 → 行扫描 1:1:3:1:1 找三个定位符 →
 * 叉积定三角色 → 枚举 version 1..20 做平行四边形采样 + 3x3 投票 →
 * 格式信息 BCH(15,5) 与 32 个合法码字比汉明距离（自带 ≤3 bit 纠错）→
 * 功能图案掩码 → zigzag 读码字并去掩码 → 按 RS 块表去交织 →
 * GF(256) Reed–Solomon 纠错 → 位流解析（数字 / 字母数字 / 字节 / ECI）。
 *
 * 块表与对齐图案中心由 QR 规范常量导出（构建时从标准表生成，不手抄），
 * 覆盖 V1..V20、L/M/Q/H 全等级；超过 V20 明确报「版本过高」，不假装能解。
 *
 * 如实边界：透视按三点平行四边形做，**要求二维码基本正对镜头**；
 * 大角度倾斜、反光、曲面、半遮挡、汉字模式 / 结构化追加 / 微二维码不支持，
 * 会返回可读原因而不是乱码。沙盒没有真机，标准图样在 JVM 用 ImageIO 真跑过。
 */
public final class QrDecode {
    private QrDecode() {}

    public static final int MAX_VERSION = 20;

    public static final class QrException extends Exception {
        public QrException(String m) { super(m); }
    }
    public static final class Result {
        public String text = "";
        public int version, mask, corrected;
        public char ecl;
        public String toString() { return text; }
    }

    /* ---------------- RS 块表：L,M,Q,H；组内 "块数,总码字,数据码字"，多组用 | ---------------- */
    private static final String[] EC_TABLE = {
        "1,26,19;1,26,16;1,26,13;1,26,9",  // v1
        "1,44,34;1,44,28;1,44,22;1,44,16",  // v2
        "1,70,55;1,70,44;2,35,17;2,35,13",  // v3
        "1,100,80;2,50,32;2,50,24;4,25,9",  // v4
        "1,134,108;2,67,43;2,33,15|2,34,16;2,33,11|2,34,12",  // v5
        "2,86,68;4,43,27;4,43,19;4,43,15",  // v6
        "2,98,78;4,49,31;2,32,14|4,33,15;4,39,13|1,40,14",  // v7
        "2,121,97;2,60,38|2,61,39;4,40,18|2,41,19;4,40,14|2,41,15",  // v8
        "2,146,116;3,58,36|2,59,37;4,36,16|4,37,17;4,36,12|4,37,13",  // v9
        "2,86,68|2,87,69;4,69,43|1,70,44;6,43,19|2,44,20;6,43,15|2,44,16",  // v10
        "4,101,81;1,80,50|4,81,51;4,50,22|4,51,23;3,36,12|8,37,13",  // v11
        "2,116,92|2,117,93;6,58,36|2,59,37;4,46,20|6,47,21;7,42,14|4,43,15",  // v12
        "4,133,107;8,59,37|1,60,38;8,44,20|4,45,21;12,33,11|4,34,12",  // v13
        "3,145,115|1,146,116;4,64,40|5,65,41;11,36,16|5,37,17;11,36,12|5,37,13",  // v14
        "5,109,87|1,110,88;5,65,41|5,66,42;5,54,24|7,55,25;11,36,12|7,37,13",  // v15
        "5,122,98|1,123,99;7,73,45|3,74,46;15,43,19|2,44,20;3,45,15|13,46,16",  // v16
        "1,135,107|5,136,108;10,74,46|1,75,47;1,50,22|15,51,23;2,42,14|17,43,15",  // v17
        "5,150,120|1,151,121;9,69,43|4,70,44;17,50,22|1,51,23;2,42,14|19,43,15",  // v18
        "3,141,113|4,142,114;3,70,44|11,71,45;17,47,21|4,48,22;9,39,13|16,40,14",  // v19
        "3,135,107|5,136,108;3,67,41|13,68,42;15,54,24|5,55,25;15,43,15|10,44,16",  // v20
    };
    /* ---------------- 对齐图案中心坐标，索引 = version ---------------- */
    private static final int[][] ALIGN = {
        { },  // v1 无对齐图案
        { 6, 18 },  // v2
        { 6, 22 },  // v3
        { 6, 26 },  // v4
        { 6, 30 },  // v5
        { 6, 34 },  // v6
        { 6, 22, 38 },  // v7
        { 6, 24, 42 },  // v8
        { 6, 26, 46 },  // v9
        { 6, 28, 50 },  // v10
        { 6, 30, 54 },  // v11
        { 6, 32, 58 },  // v12
        { 6, 34, 62 },  // v13
        { 6, 26, 46, 66 },  // v14
        { 6, 26, 48, 70 },  // v15
        { 6, 26, 50, 74 },  // v16
        { 6, 30, 54, 78 },  // v17
        { 6, 30, 56, 82 },  // v18
        { 6, 30, 58, 86 },  // v19
        { 6, 34, 62, 90 },  // v20
    };

    private static final int[] EC_BITS = { 1, 0, 3, 2 };  // L,M,Q,H 的格式信息位
    private static final char[] EC_CHARS = { 'L', 'M', 'Q', 'H' };

    /* ============================ 对外入口 ============================ */

    /** argb 为 ARGB_8888 像素，行优先；返回解码文本，失败抛可读原因。 */
    public static Result decode(int[] argb, int w, int h) throws QrException {
        if (argb == null || w < 21 || h < 21) throw new QrException("图片太小或为空");
        if (argb.length < w * h) throw new QrException("像素数据不完整");
        boolean[] dark = binarize(argb, w, h);
        FP[] tri = pickTriangle(findFinders(dark, w, h));
        if (tri == null) throw new QrException("没找到三个定位角，请把二维码完整放进框里、对准一点");
        FP tl = tri[0], tr = tri[1], bl = tri[2];
        // 斜边两端谁在右上 / 左下：屏幕 y 向下，cross(右, 下) > 0
        double ux = tr.x - tl.x, uy = tr.y - tl.y;
        double vx = bl.x - tl.x, vy = bl.y - tl.y;
        if (ux * vy - uy * vx < 0) { FP t = tr; tr = bl; bl = t; }

        // 0.120 真因：只拿 15 位格式信息在 1..20 里海选版本会误判 ——
        // v7 被选成 v4、v10 被选成 v9（错误版本的采样恰好也凑出一个近似合法格式码字），
        // 码字数/块表全跟着错，RS 必然纠不动。改用三个定位符实测的 1 模块像素宽反推版本：
        //   D = 10 + 4*version（定位符中心间距，单位=模块）
        double unitPx = (tl.unit + tr.unit + bl.unit) / 3.0;
        double dCenter = (dist(tl, tr) + dist(tl, bl)) / 2.0;
        if (unitPx < 1.0) unitPx = dCenter / 18.0;   // 兜底：按最小可用版本粗估
        if (unitPx < 1.0) unitPx = 1.0;
        int estV = (int) Math.round((dCenter / unitPx - 10.0) / 4.0);
        if (estV < 1) estV = 1;
        if (estV > MAX_VERSION) estV = MAX_VERSION;

        int bestV = -1, bestMask = -1, bestEcl = -1, bestDist = 99;
        boolean[][] bestMat = null;
        // 只在 estV±1 里挑（容忍采样 ±1 版本误差），避免大海捞针误命中
        int[] cand = { estV, estV - 1, estV + 1 };
        for (int v : cand) {
            if (v < 1 || v > MAX_VERSION) continue;
            int size = 17 + 4 * v;
            double D = 10.0 + 4.0 * v;
            boolean[][] m = sample(dark, w, h, tl, tr, bl, D, size,
                    Math.max(0.6, unitPx * 0.22));
            int[] f = readFormat(m, size);
            if (f[0] < bestDist) {
                bestDist = f[0]; bestV = v; bestMask = f[1]; bestEcl = f[2]; bestMat = m;
            }
        }
        // 候选全不合格再全版本兜底（倾斜/模糊时 estV 可能偏得多）
        if (bestV < 0 || bestDist > 3) {
            for (int v = 1; v <= MAX_VERSION; v++) {
                int size = 17 + 4 * v;
                double D = 10.0 + 4.0 * v;
                boolean[][] m = sample(dark, w, h, tl, tr, bl, D, size,
                        Math.max(0.6, unitPx * 0.22));
                int[] f = readFormat(m, size);
                if (f[0] < bestDist) {
                    bestDist = f[0]; bestV = v; bestMask = f[1]; bestEcl = f[2]; bestMat = m;
                }
            }
        }
        if (bestV < 0 || bestDist > 3 || bestMat == null)
            throw new QrException("格式信息读不出（二维码可能倾斜太大 / 太糊 / 被反光挡住），请正对镜头重试");
        Result r = readData(bestMat, bestV, bestEcl, bestMask);
        r.version = bestV; r.mask = bestMask; r.ecl = EC_CHARS[bestEcl];
        return r;
    }

    /* ============================ 二值化 ============================ */

    private static boolean[] binarize(int[] p, int w, int h) {
        int n = w * h;
        byte[] lum = new byte[n];
        int[] bins = new int[256];
        long sum = 0;
        for (int i = 0; i < n; i++) {
            int c = p[i];
            int y = (((c >> 16) & 255) * 77 + ((c >> 8) & 255) * 150 + (c & 255) * 29) >> 8;
            if (y > 255) y = 255;
            lum[i] = (byte) y;
            bins[y]++; sum += y;
        }
        // Otsu 全局阈值
        int total = n, wB = 0, global = 127;
        long sumB = 0; double best = -1;
        for (int t = 0; t < 256; t++) {
            wB += bins[t]; if (wB == 0) continue;
            int wF = total - wB; if (wF == 0) break;
            sumB += (long) t * bins[t];
            double d = sumB / (double) wB - (sum - sumB) / (double) wF;
            double between = (double) wB * wF * d * d;
            if (between > best) { best = between; global = t; }
        }
        // 16x16 局部均值 + 全局混合：渐变光照下也不糊
        int bs = 16;
        int bw = (w + bs - 1) / bs, bh = (h + bs - 1) / bs;
        int[] local = new int[bw * bh];
        for (int by = 0; by < bh; by++) for (int bx = 0; bx < bw; bx++) {
            long s = 0; int cnt = 0;
            for (int y = by * bs; y < Math.min(h, (by + 1) * bs); y += 2)
                for (int x = bx * bs; x < Math.min(w, (bx + 1) * bs); x += 2) {
                    s += lum[y * w + x] & 255; cnt++;
                }
            local[by * bw + bx] = cnt == 0 ? global : (int) (s / cnt);
        }
        boolean[] out = new boolean[n];
        for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) {
            int th = (local[(y / bs) * bw + x / bs] * 70 + global * 30) / 100;
            if (th < 20) th = 20; if (th > 235) th = 235;
            out[y * w + x] = (lum[y * w + x] & 255) < th;   // true = 黑
        }
        return out;
    }

    /* ============================ 定位符 ============================ */

    private static final class FP {
        double x, y, unit; int votes;
        FP(double x, double y, double u) { this.x = x; this.y = y; this.unit = u; votes = 1; }
    }
    private static double dist(FP a, FP b) { return Math.hypot(a.x - b.x, a.y - b.y); }

    private static boolean ratioOk(int[] s, int k, double unit) {
        int[] want = { 1, 1, 3, 1, 1 };
        for (int i = 0; i < 5; i++)
            if (Math.abs(s[k + i] - want[i] * unit) > unit * 0.65) return false;
        return true;
    }

    private static List<FP> findFinders(boolean[] d, int w, int h) {
        List<FP> cand = new ArrayList<FP>();
        int step = Math.max(1, h / 600);
        for (int y = step; y < h - step; y += step) {
            int[] seg = new int[64]; int sn = 0;
            int x = 0;
            while (x < w && sn < seg.length - 6) {
                boolean c = d[y * w + x]; int st = x;
                while (x < w && d[y * w + x] == c) x++;
                seg[sn++] = x - st;
            }
            int acc = 0;
            for (int i = 0; i + 4 < sn; i++) {
                if (i == 0) acc = 0; else acc += seg[i - 1];
                if (!d[y * w + Math.min(w - 1, acc)]) continue;   // 第一段必须是黑
                double unit = (seg[i] + seg[i+1] + seg[i+2] + seg[i+3] + seg[i+4]) / 7.0;
                if (unit < 1.2 || !ratioOk(seg, i, unit)) continue;
                double cx = acc + seg[i] + seg[i+1] + seg[i+2] / 2.0;
                // 0.119：垂直复核在真实图样上误杀太多（finder 落在扫描窗口边缘时
                // 段序列被截断），改为靠「同一位置跨多行命中」的聚类票数过滤噪声。
                cand.add(new FP(cx, y, unit));
            }
        }
        // 聚类：距离小于 2 倍模块宽合并
        List<FP> cl = new ArrayList<FP>();
        for (FP c : cand) {
            FP hit = null;
            for (FP g : cl) if (Math.hypot(g.x - c.x, g.y - c.y) < Math.max(6, g.unit * 2.5)) { hit = g; break; }
            if (hit == null) cl.add(new FP(c.x, c.y, c.unit));
            else {
                double n = hit.votes + 1;
                hit.x = (hit.x * hit.votes + c.x) / n;
                hit.y = (hit.y * hit.votes + c.y) / n;
                hit.unit = (hit.unit * hit.votes + c.unit) / n;
                hit.votes++;
            }
        }
        List<FP> out = new ArrayList<FP>();
        for (FP g : cl) if (g.votes >= 3) out.add(g);
        // 0.120：不在这一步截断到 3 个 —— 数据区里的 1:1:3:1:1 条纹也会高票误报，
        // 按票数取前 3 会把真正的左下定位角挤掉（v7 / v10 实测就是这样坏的）。
        // 交给 pickTriangle 用「等腰直角 + 模块宽一致」挑，最多留 16 个控制组合数。
        java.util.Collections.sort(out, new java.util.Comparator<FP>() {
            public int compare(FP a, FP b) { return b.votes - a.votes; }
        });
        while (out.size() > 16) out.remove(out.size() - 1);
        return out;
    }

    /** 从候选里挑出最接近「等腰直角三角形」的三点；返回 {直角顶点, 端点1, 端点2}。 */
    private static FP[] pickTriangle(List<FP> c) {
        int n = c.size();
        if (n < 3) return null;
        double best = -1;
        FP[] out = null;
        for (int i = 0; i < n; i++) for (int j = i + 1; j < n; j++) for (int k = j + 1; k < n; k++) {
            FP a = c.get(i), b = c.get(j), d = c.get(k);
            double ab = dist(a, b), ad = dist(a, d), bd = dist(b, d);
            double hyp, l1, l2; FP right, p1, p2;
            if (ab >= ad && ab >= bd)      { hyp = ab; l1 = ad; l2 = bd; right = d; p1 = a; p2 = b; }
            else if (ad >= bd)             { hyp = ad; l1 = ab; l2 = bd; right = b; p1 = a; p2 = d; }
            else                           { hyp = bd; l1 = ab; l2 = ad; right = a; p1 = b; p2 = d; }
            if (l1 < 1 || l2 < 1 || hyp < 1) continue;
            double legDiff = Math.abs(l1 - l2) / Math.max(l1, l2);
            if (legDiff > 0.18) continue;                       // 两直角边要等长
            double ratio = hyp / ((l1 + l2) / 2.0);
            if (ratio < 1.15 || ratio > 1.65) continue;          // 斜边 ≈ √2 × 直角边
            double uAvg = (a.unit + b.unit + d.unit) / 3.0;
            if (uAvg <= 0) continue;
            double uDev = (Math.abs(a.unit - uAvg) + Math.abs(b.unit - uAvg)
                         + Math.abs(d.unit - uAvg)) / (3.0 * uAvg);
            if (uDev > 0.25) continue;                           // 三个定位符模块宽必须一致
            double score = (a.votes + b.votes + d.votes) * (l1 + l2) / (1.0 + legDiff + uDev);
            if (score > best) { best = score; out = new FP[]{ right, p1, p2 }; }
        }
        return out;
    }

    private static boolean verticalOk(boolean[] d, int w, int h, int cx, int cy, double unit) {
        if (cx < 0 || cx >= w) return false;
        int[] seg = new int[16]; int sn = 0;
        int y = Math.max(0, cy - (int) (unit * 5));
        int end = Math.min(h, cy + (int) (unit * 5));
        while (y < end && sn < seg.length) {
            boolean c = d[y * w + cx]; int st = y;
            while (y < end && d[y * w + cx] == c) y++;
            seg[sn++] = y - st;
        }
        for (int i = 0; i + 3 < sn; i++) {
            double u = (seg[i] + seg[i+1] + seg[i+2] + seg[i+3]) / 5.0;
            if (u < 1) continue;
            if (Math.abs(seg[i] - u) < u * 0.8 && Math.abs(seg[i+1] - 3 * u) < u * 1.2
             && Math.abs(seg[i+2] - u) < u * 0.8) return true;
        }
        return false;
    }

    /* ============================ 采样 ============================ */

    /** 三点平行四边形采样；每个模块取 3x3 多数投票。 */
    private static boolean[][] sample(boolean[] d, int w, int h, FP tl, FP tr, FP bl,
                                      double D, int size, double probe) {
        boolean[][] m = new boolean[size][size];   // [col][row]
        double ax = tr.x - tl.x, ay = tr.y - tl.y;
        double bx = bl.x - tl.x, by = bl.y - tl.y;
        int[] off = { -(int) Math.max(1, probe), 0, (int) Math.max(1, probe) };
        for (int row = 0; row < size; row++) for (int col = 0; col < size; col++) {
            double u = (col - 3.0) / D, v = (row - 3.0) / D;
            double px = tl.x + u * ax + v * bx;
            double py = tl.y + u * ay + v * by;
            int black = 0, cnt = 0;
            for (int dy : off) for (int dx : off) {
                int xx = (int) Math.round(px + dx), yy = (int) Math.round(py + dy);
                if (xx < 0 || yy < 0 || xx >= w || yy >= h) continue;
                cnt++; if (d[yy * w + xx]) black++;
            }
            m[col][row] = cnt > 0 && black * 2 > cnt;
        }
        return m;
    }

    /* ============================ 格式信息 ============================ */

    private static int bchFormat(int data) {
        int d = data << 10;
        for (int i = 14; i >= 10; i--) if (((d >>> i) & 1) != 0) d ^= 0x537 << (i - 10);
        return ((data << 10) | d) ^ 0x5412;
    }
    private static int popcount(int x) { return Integer.bitCount(x & 0x7fff); }

    /** 返回 {最小汉明距离, mask, eclIndex}；两处格式信息都试，取全局最小。 */
    private static int[] readFormat(boolean[][] m, int size) {
        int best = 99, bestMask = 0, bestEcl = 0;
        int[][] legal = new int[32][];
        int k = 0;
        for (int e = 0; e < 4; e++) for (int mk = 0; mk < 8; mk++) {
            int bits = bchFormat((EC_BITS[e] << 3) | mk);
            legal[k++] = new int[]{ bits, mk, e };
        }
        int[] v1 = formatBits(m, size, false), v2 = formatBits(m, size, true);
        for (int[] L : legal) {
            int dd = Math.min(popcount(v1[0] ^ L[0]), popcount(v2[0] ^ L[0]));
            if (dd < best) { best = dd; bestMask = L[1]; bestEcl = L[2]; }
        }
        return new int[]{ best, bestMask, bestEcl };
    }

    /** 按 QR 规范顺序取 15 个格式位；second=true 用第二组的顺序。 */
    private static int[] formatBits(boolean[][] m, int size, boolean second) {
        int bits = 0;
        if (!second) {
            for (int i = 0; i < 6; i++) bits = (bits << 1) | (m[i][8] ? 1 : 0);
            bits = (bits << 1) | (m[7][8] ? 1 : 0);
            bits = (bits << 1) | (m[8][8] ? 1 : 0);
            bits = (bits << 1) | (m[8][7] ? 1 : 0);
            for (int j = 0; j < 6; j++) bits = (bits << 1) | (m[8][5 - j] ? 1 : 0);
        } else {
            // 第二组（ZXing BitMatrixParser 口径）：先读 col 8 从下往上 8 位，
            // 再读 row 8 从左往右 7 位；两处格式信息互为备份
            for (int i = 0; i < 8; i++) bits = (bits << 1) | (m[8][size - 1 - i] ? 1 : 0);
            for (int i = 0; i < 7; i++) bits = (bits << 1) | (m[size - 8 + i][8] ? 1 : 0);
        }
        return new int[]{ bits & 0x7fff };
    }

    /* ============================ 功能图案 / 掩码 ============================ */

    private static boolean maskBit(int mask, int x, int y) {
        switch (mask) {
            case 0: return ((x + y) & 1) == 0;
            case 1: return (y & 1) == 0;
            case 2: return x % 3 == 0;
            case 3: return (x + y) % 3 == 0;
            case 4: return ((y / 2 + x / 3) & 1) == 0;
            case 5: return ((x * y) & 1) + (x * y) % 3 == 0;
            case 6: return ((((x * y) & 1) + (x * y) % 3) & 1) == 0;
            default: return ((((x + y) & 1) + (x * y) % 3) & 1) == 0;
        }
    }

    private static void rect(boolean[][] f, int x0, int y0, int x1, int y1) {
        int s = f.length;
        for (int x = Math.max(0, x0); x <= Math.min(s - 1, x1); x++)
            for (int y = Math.max(0, y0); y <= Math.min(s - 1, y1); y++) f[x][y] = true;
    }

    private static boolean[][] functionMask(int size, int version) {
        boolean[][] f = new boolean[size][size];
        rect(f, 0, 0, 8, 8);                       // 左上 finder + separator + 格式区
        rect(f, size - 8, 0, size - 1, 8);         // 右上
        rect(f, 0, size - 8, 8, size - 1);         // 左下
        for (int i = 0; i < size; i++) { f[6][i] = true; f[i][6] = true; }   // timing
        if (version >= 2) {
            int[] pos = ALIGN[version - 1];
            for (int ax : pos) for (int ay : pos) {
                boolean near = (ax <= 8 && ay <= 8) || (ax >= size - 9 && ay <= 8)
                            || (ax <= 8 && ay >= size - 9);
                if (near) continue;
                rect(f, ax - 2, ay - 2, ax + 2, ay + 2);
            }
        }
        if (version >= 7) {                         // version info 6x3 两块
            for (int y = 0; y < 6; y++) for (int j = 0; j < 3; j++) f[size - 11 + j][y] = true;
            for (int x = 0; x < 6; x++) for (int j = 0; j < 3; j++) f[x][size - 11 + j] = true;
        }
        return f;
    }

    /* ============================ 读码字 + 去交织 + RS ============================ */

    private static Result readData(boolean[][] m, int version, int eclIdx, int mask) throws QrException {
        int size = m.length;
        boolean[][] fn = functionMask(size, version);
        BitBuf bb = new BitBuf();
        int col = size - 1; boolean up = true;
        while (col > 0) {
            if (col == 6) col--;
            for (int i = 0; i < size; i++) {
                int row = up ? size - 1 - i : i;
                for (int c = 0; c < 2; c++) {
                    int x = col - c;
                    if (x < 0 || fn[x][row]) continue;
                    bb.add((m[x][row] ^ maskBit(mask, x, row)) ? 1 : 0);
                }
            }
            up = !up; col -= 2;
        }
        byte[] cw = bb.bytes();
        Block[] blocks = parseBlocks(version, eclIdx);
        int total = 0, maxData = 0, ecLen = 0;
        for (Block b : blocks) { total += b.total; maxData = Math.max(maxData, b.dataLen); ecLen = b.total - b.dataLen; }
        if (cw.length < total) throw new QrException("码字不足（二维码不完整或被挡住），请重试");

        int idx = 0;
        for (int i = 0; i < maxData; i++)
            for (Block b : blocks) if (i < b.dataLen) b.data[i] = cw[idx++];
        for (int i = 0; i < ecLen; i++)
            for (Block b : blocks) b.ec[i] = cw[idx++];

        int corrected = 0;
        for (Block b : blocks) {
            int n = rsCorrect(b.all(), ecLen);
            if (n < 0) throw new QrException("纠错失败（污点太多或码太糊），请擦干净镜头、正对重试");
            corrected += n;
        }
        ByteArrayOutputStream data = new ByteArrayOutputStream();
        for (Block b : blocks) data.write(b.data, 0, b.dataLen);
        String text = parseBits(data.toByteArray(), version);
        Result r = new Result();
        r.text = text; r.corrected = corrected;
        return r;
    }

    private static final class Block {
        int dataLen, total; byte[] data, ec;
        Block(int d, int t) { dataLen = d; total = t; data = new byte[d]; ec = new byte[t - d]; }
        byte[] all() { byte[] a = new byte[total];
            System.arraycopy(data, 0, a, 0, dataLen);
            System.arraycopy(ec, 0, a, dataLen, total - dataLen); return a; }
    }

    /** "1,26,19;..." 中取对应 ecl 的组描述。 */
    private static Block[] parseBlocks(int version, int eclIdx) throws QrException {
        String[] byEcl = EC_TABLE[version - 1].split(";");
        String[] groups = byEcl[eclIdx].split("\\|");
        List<Block> out = new ArrayList<Block>();
        for (String g : groups) {
            String[] p = g.split(",");
            int n = Integer.parseInt(p[0]), total = Integer.parseInt(p[1]), d = Integer.parseInt(p[2]);
            for (int i = 0; i < n; i++) out.add(new Block(d, total));
        }
        return out.toArray(new Block[0]);
    }

    /* ---------------- GF(256) RS 纠错：BM 求位置 + Vandermonde 解幅度 ---------------- */

    private static final int[] EXP = new int[512], LOG = new int[256];
    static {
        int x = 1;
        for (int i = 0; i < 255; i++) { EXP[i] = x; LOG[x] = i; x <<= 1; if ((x & 0x100) != 0) x ^= 0x11d; }
        for (int i = 255; i < 512; i++) EXP[i] = EXP[i - 255];
    }
    private static int mul(int a, int b) { return (a == 0 || b == 0) ? 0 : EXP[LOG[a] + LOG[b]]; }
    private static int div(int a, int b) { return b == 0 ? 0 : EXP[(LOG[a] - LOG[b] + 255) % 255]; }
    private static int pow(int a, int n) { return a == 0 ? 0 : EXP[(LOG[a] * n) % 255]; }

    /** 就地纠正；返回纠正符号数，-1 表示纠不动。 */
    private static int rsCorrect(byte[] msg, int ecLen) {
        int[] s = new int[ecLen]; boolean clean = true;
        for (int i = 0; i < ecLen; i++) {
            int ev = 0;
            for (int j = 0; j < msg.length; j++) ev = mul(ev, EXP[i]) ^ (msg[j] & 255);
            s[i] = ev; if (ev != 0) clean = false;
        }
        if (clean) return 0;
        // Berlekamp–Massey
        int[] C = { 1 }, B = { 1 };
        int L = 0, m = 1, b = 1;
        for (int n = 0; n < ecLen; n++) {
            int disc = s[n];
            for (int i = 1; i <= L && i < C.length; i++) disc ^= mul(C[i], s[n - i]);
            if (disc != 0) {
                int[] T = C.clone();
                int coef = div(disc, b);
                int need = m + B.length;
                if (C.length < need) { int[] g = new int[need]; System.arraycopy(C, 0, g, 0, C.length); C = g; }
                for (int i = 0; i < B.length; i++) C[m + i] ^= mul(coef, B[i]);
                if (2 * L <= n) { L = n + 1 - L; B = T; b = disc; m = 1; }
                else m++;
            } else m++;
        }
        if (L <= 0 || L > ecLen / 2) return -1;
        // Chien：找 sigma 的根，得到错误位置
        List<Integer> pos = new ArrayList<Integer>(), xs = new ArrayList<Integer>();
        for (int i = 0; i < msg.length; i++) {
            int x = EXP[(255 - i % 255) % 255];
            int v = 0;
            for (int j = C.length - 1; j >= 0; j--) v = mul(v, x) ^ C[j];
            if (v == 0) { pos.add(msg.length - 1 - i); xs.add(EXP[i % 255]); }
        }
        if (pos.size() != L) return -1;
        // Vandermonde 解错误幅度：S_j = Σ e_k X_k^j
        int t = L;
        int[][] A = new int[t][t + 1];
        for (int row = 0; row < t; row++) {
            for (int c = 0; c < t; c++) A[row][c] = pow(xs.get(c), row);
            A[row][t] = s[row];
        }
        for (int c = 0; c < t; c++) {
            int piv = -1;
            for (int r = c; r < t; r++) if (A[r][c] != 0) { piv = r; break; }
            if (piv < 0) return -1;
            if (piv != c) { int[] tmp = A[piv]; A[piv] = A[c]; A[c] = tmp; }
            int inv = div(1, A[c][c]);
            for (int j = c; j <= t; j++) A[c][j] = mul(A[c][j], inv);
            for (int r = 0; r < t; r++) if (r != c && A[r][c] != 0) {
                int f = A[r][c];
                for (int j = c; j <= t; j++) A[r][j] ^= mul(f, A[c][j]);
            }
        }
        for (int k = 0; k < t; k++) {
            int p = pos.get(k);
            if (p < 0 || p >= msg.length) return -1;
            msg[p] = (byte) ((msg[p] & 255) ^ A[k][t]);
        }
        return t;
    }

    /* ============================ 位流解析 ============================ */

    private static final class BitBuf {
        private final ByteArrayOutputStream out = new ByteArrayOutputStream();
        private int cur, n;
        void add(int bit) { cur = (cur << 1) | bit; if (++n == 8) { out.write(cur); cur = 0; n = 0; } }
        byte[] bytes() { return out.toByteArray(); }
    }
    private static final class Bits {
        final byte[] d; int p;
        Bits(byte[] d) { this.d = d; }
        int read(int n) { int v = 0; for (int i = 0; i < n; i++) {
            int by = p >> 3, bi = 7 - (p & 7);
            v = (v << 1) | (by < d.length ? ((d[by] >> bi) & 1) : 0); p++;
        } return v; }
        boolean left(int n) { return p + n <= d.length * 8; }
    }

    private static final String ALNUM = "0123456789ABCDEFGHIJKLMNOPQRSTUVWXYZ $%*+-./:";

    /** 字符计数指示符位数：V1-9 / V10-26 / V27-40 三档。 */
    private static int countBits(int version, int small, int mid, int large) {
        return version <= 9 ? small : version <= 26 ? mid : large;
    }

    private static String parseBits(byte[] d, int version) throws QrException {
        Bits b = new Bits(d);
        StringBuilder out = new StringBuilder();
        String enc = null;     // ECI 指定编码；null 时启发式
        for (int guard = 0; guard < 256 && b.left(4); guard++) {
            int mode = b.read(4);
            if (mode == 0) break;
            if (mode == 1) {                                   // 数字
                int cnt = b.read(countBits(version, 10, 12, 14));
                int i = 0;
                while (i < cnt) {
                    int take = Math.min(3, cnt - i), bits = take == 3 ? 10 : take == 2 ? 7 : 4;
                    int v = b.read(bits);
                    String s = Integer.toString(v);
                    while (s.length() < take) s = "0" + s;
                    out.append(s); i += take;
                }
            } else if (mode == 2) {                           // 字母数字
                int cnt = b.read(countBits(version, 9, 11, 13));
                int i = 0;
                while (i < cnt) {
                    if (cnt - i >= 2) {
                        int v = b.read(11);
                        out.append(ALNUM.charAt(v / 45)).append(ALNUM.charAt(v % 45)); i += 2;
                    } else { out.append(ALNUM.charAt(b.read(6))); i++; }
                }
            } else if (mode == 4) {                           // 字节
                int cnt = b.read(countBits(version, 8, 16, 16));
                byte[] buf = new byte[cnt];
                for (int i = 0; i < cnt; i++) buf[i] = (byte) b.read(8);
                out.append(decodeBytes(buf, enc));
            } else if (mode == 7) {                           // ECI
                int first = b.read(8);
                int val;
                if ((first & 0x80) == 0) val = first;
                else if ((first & 0xc0) == 0x80) val = ((first & 0x3f) << 8) | b.read(8);
                else if ((first & 0xe0) == 0xc0) val = ((first & 0x1f) << 16) | b.read(16);
                else throw new QrException("不支持的 ECI 编码标识");
                if (val == 26) enc = "UTF-8";
                else if (val == 3 || val == 1) enc = "ISO-8859-1";
                else enc = null;                               // 其余按启发式，不谎称支持
            } else if (mode == 3) {                           // 结构化追加：跳过头，继续读本段
                b.read(16);
            } else if (mode == 8) {
                throw new QrException("这个码用了汉字模式（Kanji），当前解码器不支持");
            } else {
                throw new QrException("不认识的模式 " + mode + "，可能是微二维码或非 QR 码");
            }
        }
        if (out.length() == 0) throw new QrException("码里没有可读内容");
        return out.toString();
    }

    /** 无 ECI 时先按严格 UTF-8 试，失败退 ISO-8859-1；中文码多数就是裸 UTF-8 字节。 */
    private static String decodeBytes(byte[] b, String enc) {
        if (enc != null) try { return new String(b, enc); } catch (UnsupportedEncodingException ignore) {}
        try {
            java.nio.charset.CharsetDecoder cd = java.nio.charset.StandardCharsets.UTF_8
                    .newDecoder().onMalformedInput(java.nio.charset.CodingErrorAction.REPORT)
                    .onUnmappableCharacter(java.nio.charset.CodingErrorAction.REPORT);
            return cd.decode(java.nio.ByteBuffer.wrap(b)).toString();
        } catch (Throwable ignore) {}
        try { return new String(b, "ISO-8859-1"); } catch (Throwable e) { return new String(b); }
    }

    /** 给测试用的纯函数版本：从像素直接取文本；失败返回可读原因字符串（以「!」开头）。 */
    public static String decodeOrReason(int[] argb, int w, int h) {
        try { return decode(argb, w, h).text; }
        catch (QrException e) { return "!" + e.getMessage(); }
    }

    /**
     * 0.120：相机预览帧是横屏 NV21，二维码相对屏幕转了 90°；相册图也可能带旋转。
     * 0.121 加固：先四方向原图快解；有分歧或全失败，再走「灰度 3x3 中值去摩尔纹」
     * 与「2x 最近邻放大」两条路径。**所有成功结果必须一致才返回** —— 小图 / 模糊图上
     * RS 偶尔会把错码纠成另一个「合法」字符串（实测 100x100 图把 https 解成 hp&lt;xs），
     * 宁可报「识别不稳定，请靠近一点」也不吐一个错的网址。
     */
    public static String decodeAnyRotationOrReason(int[] argb, int w, int h) {
        if (argb == null || w < 21 || h < 21) return "!图片太小或为空";
        String last = "没有找到二维码";
        java.util.Set<String> hits = new java.util.LinkedHashSet<String>();

        collect(hits, argb, w, h);
        if (hits.size() == 1) return hits.iterator().next();

        // 慢路径：只在快路径有分歧 / 全失败时才跑，正常图不额外耗时
        int[][] alt = { median3(argb, w, h), up2(argb, w, h) };
        int[] aw = { w, w * 2 }, ah = { h, h * 2 };
        for (int k = 0; k < alt.length; k++) {
            if (alt[k] == null) continue;
            String[] got = collect(hits, alt[k], aw[k], ah[k]);
            if (got[0] != null) last = got[0];
        }
        if (hits.size() == 1) return hits.iterator().next();
        if (hits.size() > 1)
            return "!识别不稳定：不同处理得到不同结果，图太糊或有屏幕条纹，请靠近一点、正对重试";
        return "!" + last;
    }

    /** 四方向试解，成功文本收进 hits；返回 {最后一条失败原因}。 */
    private static String[] collect(java.util.Set<String> hits, int[] src, int w, int h) {
        String last = null;
        int[] px = src; int ww = w, hh = h;
        for (int r = 0; r < 4; r++) {
            try { hits.add(decode(px, ww, hh).text); }
            catch (QrException e) { last = e.getMessage(); }
            Object[] rot = rotate90(px, ww, hh);
            px = (int[]) rot[0]; ww = (Integer) rot[1]; hh = (Integer) rot[2];
        }
        return new String[]{ last };
    }

    /** 灰度 3x3 中值滤波：拍屏幕 / 翻拍时的细密摩尔纹是细亮线，中值能抹掉而不糊掉模块边缘。 */
    private static int[] median3(int[] in, int w, int h) {
        if (w < 3 || h < 3) return null;
        int[] gray = new int[w * h];
        for (int i = 0; i < gray.length; i++) {
            int c = in[i];
            gray[i] = (((c >> 16) & 255) * 77 + ((c >> 8) & 255) * 150 + (c & 255) * 29) >> 8;
        }
        int[] out = new int[w * h];
        int[] nb = new int[9];
        for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) {
            int n = 0;
            for (int dy = -1; dy <= 1; dy++) for (int dx = -1; dx <= 1; dx++) {
                int xx = x + dx, yy = y + dy;
                if (xx < 0 || yy < 0 || xx >= w || yy >= h) continue;
                nb[n++] = gray[yy * w + xx];
            }
            // 冒泡取中位（n≤9，比 Arrays.sort 省对象）
            for (int i = 1; i < n; i++) {
                int v = nb[i], j = i - 1;
                while (j >= 0 && nb[j] > v) { nb[j + 1] = nb[j]; j--; }
                nb[j + 1] = v;
            }
            int g = nb[n / 2];
            out[y * w + x] = 0xFF000000 | (g << 16) | (g << 8) | g;
        }
        return out;
    }

    /** 2x 最近邻放大：小图里模块只有 2~3 px 时，放大后采样投票更稳；不用插值，避免糊边。 */
    private static int[] up2(int[] in, int w, int h) {
        long total = (long) w * h * 4;
        if (total > 16L * 1024 * 1024) return null;   // 别把内存撑爆
        int ww = w * 2, hh = h * 2;
        int[] out = new int[ww * hh];
        for (int y = 0; y < h; y++) {
            int row = y * w, o1 = (2 * y) * ww, o2 = o1 + ww;
            for (int x = 0; x < w; x++) {
                int c = in[row + x], a = 2 * x;
                out[o1 + a] = c; out[o1 + a + 1] = c;
                out[o2 + a] = c; out[o2 + a + 1] = c;
            }
        }
        return out;
    }

    /** 顺时针旋转 90°；返回 {新像素, 新宽, 新高}。 */
    private static Object[] rotate90(int[] in, int w, int h) {
        int[] out = new int[w * h];
        for (int y = 0; y < h; y++)
            for (int x = 0; x < w; x++)
                out[x * h + (h - 1 - y)] = in[y * w + x];
        return new Object[]{ out, h, w };
    }
}

