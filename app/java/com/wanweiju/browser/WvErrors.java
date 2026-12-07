
package com.wanweiju.browser;

import java.util.Locale;

/**
 * Android WebViewClient 错误码 → 人话（0.14 修正版）。
 *
 * 上一版 MainActivity 里那张 switch 几乎全错位：-10 实际是
 * ERROR_UNSUPPORTED_SCHEME（不支持的协议），却被写成「请求太频繁被限流」；
 * 限流其实是 -15。抽成独立类，既能被 App 用，也能 JVM 单测逐条校验。
 * 依据 AOSP WebViewClient 常量，不依赖任何第三方。
 */
public final class WvErrors {
    private WvErrors() {}

    public static String reason(int code) { return reason(code, ""); }

    /**
     * 0.38：net::ERR_CONNECTION_ABORTED 的判定委托给 NavAbort（唯一实现）。
     * 不能只看 -6：ERROR_CONNECT 也可能是真的连不上；只有 desc 明确写了
     * CONNECTION_ABORTED 才认，避免把真故障当中止放过。
     */
    public static boolean isAborted(int code, String desc) {
        return NavAbort.isAborted(code, desc);
    }

    /** 0.51：net::ERR_CONNECTION_TIMED_OUT 专项判定，不靠 -8 一个码 */
    public static boolean isTimeout(int code, String desc) {
        String d = (desc == null ? "" : desc).toUpperCase(Locale.US);
        return d.contains("ERR_CONNECTION_TIMED_OUT") || d.contains("TIMED_OUT")
            || d.contains("TIMED OUT") || code == -8;
    }

    public static String reason(int code, String desc) {
        // 0.38：截图里 GitHub 卡在 10% 报 net::ERR_CONNECTION_ABORTED。
        // 先给专项人话，明确「不是 DNS 解析失败」——用户怀疑 DNS 错，这里直接纠正。
        if (isTimeout(code, desc)) {
            return "连接超时（net::ERR_CONNECTION_TIMED_OUT）——不是 DNS 解析失败。\n"
                 + "域名已经解析到 IP、TCP 也发起过，是对端迟迟没回包；"
                 + "跨境链路拥塞或站点限流都会这样，换 DNS 不能凭空接通。\n"
                 + "错误页给了重试 / 改试 www / 系统浏览器 / 稍后再试四个出口；"
                 + "App 不会假装已经修好，也不会把该域名误标进代理名单。"
                 + "\n错误码 " + code;
        }
        if (isAborted(code, desc)) {
            return "连接被主动中止（net::ERR_CONNECTION_ABORTED）——不是 DNS 解析失败。\n"
                 + "DNS 失败会显示 ERR_NAME_NOT_RESOLVED；这个是连接刚发起就被掐断，"
                 + "多半是浏览器在开新页前调了 stopLoading。\n"
                 + "已改为直接加载、不再掐断，也不再把该域名误标进自研 DNS 代理名单。"
                 + "\n错误码 " + code;
        }
        String r;
        switch (code) {
            case -1:  r = "未知错误"; break;                                   // ERROR_UNKNOWN
            case -2:  r = "找不到这个网站的服务器（DNS 解析失败）"; break;        // ERROR_HOST_LOOKUP
            case -3:  r = "不支持的登录认证方式"; break;                         // ERROR_UNSUPPORTED_AUTH_SCHEME
            case -4:  r = "需要登录 / 用户名密码认证失败"; break;                // ERROR_AUTHENTICATION
            case -5:  r = "代理服务器认证失败"; break;                           // ERROR_PROXY_AUTHENTICATION
            case -6:  r = "连不上服务器（连接被拒绝 / 网络不通）"; break;         // ERROR_CONNECT
            case -7:  r = "网络读写失败（连接中断）"; break;                     // ERROR_IO
            case -8:  r = "连接超时，站点响应太慢"; break;                       // ERROR_TIMEOUT
            case -9:  r = "重定向循环，站点配置有问题"; break;                    // ERROR_REDIRECT_LOOP
            case -10: r = "这不是网页链接（不支持的协议，如 intent:// / 唤起 App）"; break; // ERROR_UNSUPPORTED_SCHEME
            case -11: r = "HTTPS 证书或握手校验失败"; break;                     // ERROR_FAILED_SSL_HANDSHAKE
            case -12: r = "网址格式不对（BAD_URL）"; break;                      // ERROR_BAD_URL
            case -13: r = "本地文件读取失败"; break;                             // ERROR_FILE
            case -14: r = "本地文件不存在"; break;                               // ERROR_FILE_NOT_FOUND
            case -15: r = "请求太频繁，被站点限流了"; break;                     // ERROR_TOO_MANY_REQUESTS
            case -16: r = "被判定为不安全资源，已阻止"; break;                   // ERROR_UNSAFE_RESOURCE
            default:  r = (desc == null || desc.length() == 0) ? "未知错误" : desc;
        }
        return r + "\n错误码 " + code;
    }

    /** 0.51：超时是网络层问题，错误页要如实说明「不能凭空修好」 */
    public static String timeoutHonestNote() {
        return "如实说明：ERR_CONNECTION_TIMED_OUT 是连接阶段超时，不是 DNS 解析失败；"
             + "自研 DNS 只负责解析与诊断，改不了运营商线路与跨境链路，"
             + "站点本身不通时 App 不能保证打开。";
    }

    /** 这个码是不是「非网页协议」——错误页可以针对性给解析/外部打开按钮 */
    public static boolean isUnsupportedScheme(int code) { return code == -10; }
}

