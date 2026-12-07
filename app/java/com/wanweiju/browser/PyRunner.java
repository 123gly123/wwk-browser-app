package com.wanweiju.browser;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.TimeUnit;

/**
 * 0.133：Python 任务的**真并行**调度（顺带把用户先说的「并行 Python」也吃掉）。
 *
 * 每份源码一个全新 PyLite 实例 + 独立 Env，互不共享变量 / 输出 / 步数，
 * 所以「同一段代码并行跑 3 份」和「三份不同代码一起跑」都不会串状态。
 * 固定 4 线程池，单份超时只 cancel 那一份，不影响其它 Future。
 *
 * 如实：并行的是**任务**，不是把单段脚本内部改成多线程；PyLite 本身单线程执行，
 * 没有 GIL 也没有真线程并行。超时靠 Future.cancel(true)，解释循环里 env.tick()
 * 检查步数上限；被中断的线程若正卡在原生调用上可能要等一小会儿才收住。
 */
public final class PyRunner {
    private PyRunner() {}

    public static final int MAX_PARALLEL = 4;
    // daemon：JVM 回归跑完不会被常驻池线程吊住；Android 上 App 进程退出也不拦。
    private static final ExecutorService POOL = Executors.newFixedThreadPool(MAX_PARALLEL,
        new ThreadFactory() {
            public Thread newThread(Runnable r) {
                Thread t = new Thread(r, "wwj-pylite");
                t.setDaemon(true);
                return t;
            }
        });
    private static final long DEFAULT_TIMEOUT_MS = 3000;

    public static PyLite.Result runOne(String src) { return PyLite.run(src); }

    /** 并行跑多份；返回顺序与输入一致。 */
    public static List<PyLite.Result> runParallel(List<String> input, long timeoutMs) {
        final List<String> sources = input == null ? new ArrayList<String>() : input;
        if (timeoutMs <= 0) timeoutMs = DEFAULT_TIMEOUT_MS;
        List<Callable<PyLite.Result>> jobs = new ArrayList<Callable<PyLite.Result>>();
        for (final String s : sources) {
            jobs.add(new Callable<PyLite.Result>() {
                public PyLite.Result call() { return PyLite.run(s); }
            });
        }
        List<Future<PyLite.Result>> fs = new ArrayList<Future<PyLite.Result>>();
        for (Callable<PyLite.Result> j : jobs) fs.add(POOL.submit(j));
        List<PyLite.Result> out = new ArrayList<PyLite.Result>();
        for (int i = 0; i < fs.size(); i++) {
            Future<PyLite.Result> f = fs.get(i);
            try {
                out.add(f.get(timeoutMs, TimeUnit.MILLISECONDS));
            } catch (java.util.concurrent.TimeoutException te) {
                f.cancel(true);
                PyLite.Result r = new PyLite.Result();
                r.timeout = true;
                r.err = "第 " + (i + 1) + " 份任务超过 " + timeoutMs + "ms 被取消";
                out.add(r);
            } catch (Exception e) {
                f.cancel(true);
                PyLite.Result r = new PyLite.Result();
                r.err = "第 " + (i + 1) + " 份任务中断：" + e.getClass().getSimpleName();
                out.add(r);
            }
        }
        return out;
    }

    public static List<PyLite.Result> runParallel(List<String> sources) {
        return runParallel(sources, DEFAULT_TIMEOUT_MS);
    }

    /** 给「⏗ 并行自测」用：同一段跑 n 份，结果应逐字一致（证明不串状态）。 */
    public static List<PyLite.Result> sameCode(String src, int n) {
        List<String> s = new ArrayList<String>();
        for (int i = 0; i < n; i++) s.add(src);
        return runParallel(s);
    }

    public static String note() {
        return "并行 = " + MAX_PARALLEL + " 线程池里每份独立 PyLite 实例，单份超时 "
             + DEFAULT_TIMEOUT_MS + "ms 只停自己；不是把单段脚本改成多线程，PyLite 无 GIL 也无线程并行。";
    }
}
