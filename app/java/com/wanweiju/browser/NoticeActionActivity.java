
package com.wanweiju.browser;

import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.os.Bundle;

/** 0.99：通知上的「复制路径 / 再下载一次」按钮落点，透明、不进最近任务。 */
public final class NoticeActionActivity extends Activity {
    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        try {
            String act = getIntent().getStringExtra("act");
            String path = getIntent().getStringExtra("path");
            String url = getIntent().getStringExtra("url");
            String name = getIntent().getStringExtra("name");
            if ("copy".equals(act) && path != null) {
                ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
                if (cm != null) cm.setPrimaryClip(ClipData.newPlainText("下载路径", path));
                Util.toast(this, "已复制完整路径：" + path);
            } else if ("redl".equals(act) && url != null && url.startsWith("http")) {
                Util.toast(this, "已重新发起下载");
                AppDownload.run(this, url, name, null, true);
            }
        } catch (Throwable ignore) {}
        finish();
    }
}

