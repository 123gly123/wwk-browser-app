# -*- coding: utf-8 -*-
p = '/data/workspace/app/java/com/wanweiju/browser/GitHubHelper.java'
t = open(p, encoding='utf-8').read()

def rep(o, n, tag):
    global t
    assert o in t, tag
    t = t.replace(o, n, 1)

# ① 从最终 URL 解析 OWNER/REPO（创建仓库成功后 GitHub 会跳回真实地址）
anchor = '''    /** 404 页判定：标题里带 404 / Page not found 就不再注入助手、也不翻这一页 */'''
add = '''    /** 从 https://github.com/OWNER/REPO[/...] 里取出前两段；不是仓库页返回 null */
    public static String[] parseRepoUrl(String url) {
        if (url == null) return null;
        try {
            String s = url;
            int q = s.indexOf("?");
            if (q > 0) s = s.substring(0, q);
            if (!s.startsWith(HOST)) return null;
            String p = s.substring(HOST.length());
            if (p.startsWith("/")) p = p.substring(1);
            String[] a = p.split("/");
            if (a.length < 2) return null;
            String o = cleanUser(a[0]), r = cleanUser(a[1]);
            if (o.length() == 0 || r.length() == 0) return null;
            String[] skip = {"orgs", "settings", "topics", "sponsors", "new", "notifications",
                             "search", "marketplace", "explore", "collections", "events"};
            for (String k : skip) if (k.equals(o)) return null;
            return new String[] { o, r };
        } catch (Throwable e) { return null; }
    }

    /** 仓库页一次性导航到添加文件页；无常驻脚本、不轮询、不 preventDefault */
    public static String goAddFileJs(int mode, String branch) {
        String br = jsq(branch == null || branch.trim().length() == 0 ? "main" : branch.trim());
        String up = mode == MODE_UPLOAD ? "1" : "0";
        return "(function(){try{"
             + "if(window.__wwjGhGo)return;window.__wwjGhGo=1;"
             + "var m=location.pathname.match(/^\\/([A-Za-z0-9._-]+)\\/([A-Za-z0-9._-]+)\\/?$/);"
             + "if(!m)return;"
             + "var b=" + br + ";"
             + "location.href='https://github.com/'+m[1]+'/'+m[2]"
             + "+(" + up + "?'/upload/':'/new/')+encodeURIComponent(b);"
             + "}catch(e){}})();";
    }

    /** 404 页只给一张可点的提示卡，绝不继续导航或提交 */
    public static String notFoundJs(String owner, String repo) {
        return "(function(){try{"
             + "if(window.__wwjGh404)return;window.__wwjGh404=1;"
             + "var d=document.createElement('div');"
             + "d.setAttribute('style','position:fixed;left:12px;right:12px;top:12px;z-index:2147483000;"
             + "padding:14px;background:#0d1117;color:#e6edf3;border-radius:12px;font:14px/1.6 sans-serif');"
             + "d.textContent='万维局：没找到仓库 '+" + jsq((owner == null ? "" : owner) + "/" + (repo == null ? "" : repo))
             + "+'。请回「GitHub 小白助手」检查用户名和仓库名是否拼对（两个都必填），"
             + "并确认已经在 App 内登录 GitHub。';"
             + "document.body.appendChild(d);"
             + "}catch(e){}})();";
    }

    /** 文件已塞进网页输入框，给一条看得见的提示（最后一步仍由用户点） */
    public static String fileOkJs(String name) {
        return "(function(){try{"
             + "var d=document.createElement('div');d.id='__wwj_file_ok';"
             + "d.setAttribute('style','position:fixed;left:12px;right:12px;bottom:12px;z-index:2147483000;"
             + "padding:12px;background:#0d1117;color:#e6edf3;border-radius:12px;font:14px/1.5 sans-serif');"
             + "d.textContent='万维局：已放入「'+" + jsq(name) + "+'」。现在请自己点页面上的 Commit changes 完成提交。';"
             + "var old=document.getElementById('__wwj_file_ok');if(old)old.parentNode.removeChild(old);"
             + "document.body.appendChild(d);"
             + "}catch(e){}})();";
    }

'''
assert anchor in t, 'anchor'
t = t.replace(anchor, add + anchor, 1)

# ② fileBridge 回灌：找不到 input 时短重试（GitHub SPA 上传区可能晚渲染），最多 5 次
old = '''             + "  var inp=window.__wwjFileInput||document.querySelector('input[type=file]');"
             + "  if(!inp)return false;inp.files=dt.files;"
             + "  inp.dispatchEvent(new Event('change',{bubbles:true}));return true"'''
new = '''             + "  var inp=window.__wwjFileInput||document.querySelector('input[type=file]');"
             + "  if(!inp){var k=0;var tm=setInterval(function(){k++;"
             + "    var x=document.querySelector('input[type=file]');"
             + "    if(x||k>5){clearInterval(tm);if(x){window.__wwjFileRecv(name,b64)}}"
             + "  },600);return false}"
             + "  inp.files=dt.files;"
             + "  inp.dispatchEvent(new Event('change',{bubbles:true}));return true"'''
assert old in t, 'filebridge'
t = t.replace(old, new, 1)

open(p, 'w', encoding='utf-8').write(t)
print('GitHubHelper 0.49 追加完成')
