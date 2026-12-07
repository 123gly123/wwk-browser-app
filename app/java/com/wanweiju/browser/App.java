
package com.wanweiju.browser;

import android.app.Application;

public class App extends Application {
    @Override public void onCreate() {
        super.onCreate();
        CrashLog.init(this);
        CrashLog.install(this);   // 覆盖 UI 线程与所有后台线程
        // 0.26：WwkScript 子集引擎首次类加载约 6s（JVM 冷启动，ART 上同样是明显卡顿）。
        // 启动期在后台预热一次空脚本，把这笔成本摊到打开 App 的时候，
        // 而不是让用户点开 B站第一页时干等。
        new Thread(new Runnable() {
            public void run() {
                try {
                    new WwkScript.Env(WwkViewRenderer.emptyDom(), "", 80).run("var __warm=1;");
                } catch (Throwable ignore) {}
                // 0.27：自研 DNS 默认主路径，启动期预热常用域名 + 上游测速，
                // 点开网页时直接命中缓存，不再等四路 DoH 现场赛跑。
                try {
                    Dns.warm(new String[] {
                        "www.bilibili.com", "m.bilibili.com", "www.windy.com",
                        "www.baidu.com", "cn.bing.com", "www.sogou.com",
                        "www.zhihu.com", "juejin.cn", "blog.csdn.net",
                        "share.feijipan.com", "dns.alidns.com", "doh.pub"
                    });
                } catch (Throwable ignore) {}
            }
        }, "wwk-warm").start();
    }
}

