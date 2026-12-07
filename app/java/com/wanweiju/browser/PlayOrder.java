
package com.wanweiju.browser;

/**
 * 0.56：播放顺序的纯逻辑，Android 的 MediaPlayer 回调只负责执行这个结果。
 *
 * 顺序播放：按 order 走，到尾停（不回绕）。
 * 单曲循环：不动 index，currentTime=0 重播。
 * 随机播放：random 避己（只有一首时退化成重播自己）。
 * 「导入顺序播放」不是第四个模式，就是顺序模式配合 rows(order 升序) 的队列。
 */
public final class PlayOrder {
    private PlayOrder() {}

    public static final int SEQUENCE = 0, LOOP_ONE = 1, SHUFFLE = 2;

    public static class Step {
        public int index;
        public boolean restart;   // 单曲循环：seekTo(0) 后 start
        public boolean stop;      // 顺序到尾：停，不回绕
    }

    /** rnd 由调用方传入 [0,size) 的随机值，方便 JVM 注入真跑，不藏 Random */
    public static Step next(int mode, int size, int cur, int rnd) {
        Step s = new Step();
        s.index = cur;
        if (size <= 0) { s.stop = true; return s; }
        if (cur < 0 || cur >= size) cur = 0;
        s.index = cur;
        switch (mode) {
            case LOOP_ONE:
                s.restart = true;
                return s;
            case SHUFFLE:
                if (size <= 1) { s.restart = true; return s; }
                int r = Math.abs(rnd) % size;
                if (r == cur) r = (r + 1) % size;   // 避己
                s.index = r;
                return s;
            case SEQUENCE:
            default:
                if (cur + 1 >= size) { s.stop = true; return s; }
                s.index = cur + 1;
                return s;
        }
    }

    /** 手动点「下一首」：顺序到尾也停；单曲循环手动切仍走下一首（用户主动操作） */
    public static Step manualNext(int size, int cur) {
        Step s = new Step();
        s.index = cur;
        if (size <= 0) { s.stop = true; return s; }
        if (cur < 0 || cur >= size) cur = 0;
        s.index = cur;
        if (cur + 1 >= size) { s.stop = true; return s; }
        s.index = cur + 1;
        return s;
    }

    public static int prev(int size, int cur) {
        if (size <= 0) return 0;
        if (cur <= 0) return 0;
        return Math.min(cur - 1, size - 1);
    }

    public static String label(int mode) {
        switch (mode) {
            case LOOP_ONE: return "单曲循环";
            case SHUFFLE: return "随机播放";
            default: return "顺序播放";
        }
    }
    public static int cycle(int mode) { return (mode + 1) % 3; }
}

