
package com.wanweiju.browser;

/**
 * HTTP 状态码 → 精细人话 + 具体建议（0.133）。
 *
 * 旧版网络层一律只抛 "HTTP 403" 这种干巴巴的四个字符，用户看不懂、
 * 也不知道下一步怎么办。这里把常见的 2xx / 3xx / 4xx / 5xx 都翻成人话，
 * 并给出「能做什么」的明确出口。纯 Java，JVM 可逐条单测，不依赖 Android。
 *
 * 复用点：
 *   · Net.fetch / postJson / raw：抛错前套一层 message()；
 *   · GitHubApi.friendly()：识别 message 里的状态码给出令牌/权限建议；
 *   · 页面/下载错误展示：shortLabel() 用于一行摘要。
 */
public final class HttpStatus {
    private HttpStatus() {}

    /** 是否成功状态码（2xx） */
    public static boolean ok(int code) { return code >= 200 && code < 300; }

    /** 一行短标签，用于日志 / 单行摘要，如「404 找不到」 */
    public static String shortLabel(int code) {
        return code + " " + title(code);
    }

    private static String title(int code) {
        switch (code) {
            case 200: return "成功";
            case 201: return "已创建";
            case 202: return "已受理";
            case 204: return "无内容";
            case 206: return "部分内容";
            case 301: return "永久跳转";
            case 302: return "临时跳转";
            case 304: return "未修改";
            case 307: return "临时跳转";
            case 308: return "永久跳转";
            case 400: return "请求有误";
            case 401: return "需要登录";
            case 403: return "被拒绝";
            case 404: return "找不到";
            case 405: return "方法不允许";
            case 408: return "请求超时";
            case 409: return "冲突";
            case 410: return "已删除";
            case 413: return "内容过大";
            case 415: return "类型不支持";
            case 418: return "被站点拒绝";
            case 422: return "参数有误";
            case 429: return "请求太频繁";
            case 451: return "法律原因屏蔽";
            case 500: return "服务器出错";
            case 501: return "功能未实现";
            case 502: return "网关出错";
            case 503: return "服务不可用";
            case 504: return "网关超时";
            case 507: return "空间不足";
            default:
                if (code >= 200 && code < 300) return "成功";
                if (code >= 300 && code < 400) return "跳转";
                if (code >= 400 && code < 500) return "客户端错误";
                if (code >= 500 && code < 600) return "服务器错误";
                return "未知状态";
        }
    }

    /**
     * 完整人话 + 建议，可直接 throw new Exception(HttpStatus.message(code))。
     * 返回多行文本：第一行「HTTP xxx · 标题」，第二行起是原因与可操作建议。
     */
    public static String message(int code) {
        String head = "HTTP " + code + " · " + title(code);
        String tip;
        switch (code) {
            case 200:
            case 201:
            case 202:
            case 204:
            case 206:
                return head + "（请求已成功，无需处理）";
            case 301:
            case 302:
            case 307:
            case 308:
                tip = "站点把地址跳到了别处。App 已自动跟随；若反复跳转仍失败，"
                    + "把最终网址复制出来，用系统浏览器打开看看是不是要求登录。";
                break;
            case 304:
                tip = "内容没变化，用的是本机缓存，属正常情况，不是错误。";
                break;
            case 400:
                tip = "服务器没看懂这次请求，通常是网址带了非法参数或中文没转义。"
                    + "试着把网址里的特殊字符去掉，或重新复制一遍完整地址。";
                break;
            case 401:
                tip = "这个地址需要登录。若作者有令牌，去设置里确认令牌没填错、没过期；"
                    + "没有令牌就先在网页里登录，或换用系统浏览器。";
                break;
            case 403:
                tip = "服务器认识作者但拒绝访问。常见三种原因：① 没有权限（私有仓库/受保护文件）；"
                    + "② 请求太频繁被限流，等一两分钟再试；③ 站点不允许 App 这种访问方式。"
                    + "可以先在浏览器里登录同一个账号确认能否打开。";
                break;
            case 404:
                tip = "服务器上没有这个地址。检查网址有没有拼错、仓库名或文件名对不对、"
                    + "是不是已经被人删掉或改了名。也可能是链接本身过期了。";
                break;
            case 405:
                tip = "这个地址不允许用当前方式访问（比如只允许提交、不允许读取）。"
                    + "换个入口试试，或直接在浏览器里打开。";
                break;
            case 408:
                tip = "服务器等太久没收到完整请求，多半是网络太慢或链路中断。"
                    + "换个网络、靠近路由器一点，或稍后再试。";
                break;
            case 409:
                tip = "请求和服务器当前状态冲突，比如文件已存在、版本对不上。"
                    + "刷新一下页面拿到最新状态，再重试一次。";
                break;
            case 410:
                tip = "这个资源已经被永久删除，不会再回来了。别再重试，"
                    + "去站点里搜一下有没有搬去的新地址。";
                break;
            case 413:
                tip = "要传的内容太大，被服务器拒收。压缩文件或分批上传，"
                    + "视频这类大文件建议直接用系统下载器。";
                break;
            case 415:
                tip = "文件的格式服务器不支持。换一种格式（比如图片转 JPG、文档转 PDF）再试。";
                break;
            case 418:
                tip = "站点明确不欢迎这种自动化访问。App 不会伪装绕开，"
                    + "建议改用系统浏览器正常访问。";
                break;
            case 422:
                tip = "服务器看懂了，但参数不合法，比如名字重复、含特殊字符、"
                    + "或某项必填没填。检查表单里的每一项再提交。";
                break;
            case 429:
                tip = "请求太快，被站点限流了。这是平台的保护机制，不是 App 坏了。"
                    + "停一两分钟再试；频繁触发时建议减少刷新。";
                break;
            case 451:
                tip = "因法律或地区政策原因，这个内容在服务端被屏蔽。"
                    + "App 无法也不应绕过，换个可访问的地址吧。";
                break;
            case 500:
                tip = "服务器自己出错了，和作者无关。等几分钟再试；"
                    + "一直如此就是站点故障，去它的状态页或社交账号看看公告。";
                break;
            case 501:
                tip = "站点还没实现这个功能。这个地址目前用不了，换个入口或联系站点管理员。";
                break;
            case 502:
                tip = "网关拿不到上游服务器的正常回复，通常是站点临时抽风。"
                    + "稍后再试，往往过一会儿就好了。";
                break;
            case 503:
                tip = "服务暂时不可用，可能在维护或过载。等几分钟再试，"
                    + "或看看站点的维护公告。";
                break;
            case 504:
                tip = "网关等上游等超时了，站点后端太慢或链路拥塞。"
                    + "换个网络或稍后再试；换 DNS 通常帮不上忙。";
                break;
            case 507:
                tip = "服务器存储空间不足，暂时收不了数据。等站点扩容后再试。";
                break;
            default:
                if (code >= 400 && code < 500)
                    tip = "服务器认为这次请求有问题。检查网址和参数，或稍后再试。";
                else if (code >= 500 && code < 600)
                    tip = "服务端出了故障，与作者无关。稍后再试即可。";
                else
                    tip = "出现了不常见的响应状态。把完整地址和这个状态码发回来，方便定位。";
        }
        return head + "\n" + tip + "\n（HTTP 状态码 " + code + "）";
    }

    /** 从一段任意文本里抽出首个 HTTP 状态码，抽不到返回 0 */
    public static int codeOf(String text) {
        if (text == null) return 0;
        java.util.regex.Matcher m = java.util.regex.Pattern
                .compile("(?:HTTP\\s*|\\b)(\\d{3})\\b").matcher(text);
        if (m.find()) {
            try { return Integer.parseInt(m.group(1)); } catch (Throwable ignore) {}
        }
        return 0;
    }
}

