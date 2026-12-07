
package com.wanweiju.browser;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.os.Build;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;
import android.webkit.WebView;
import java.io.File;

/**
 * 0.54：全屏看图。
 * 之前图片永远被塞在「提示文字 + 按钮行 + 剩余空间」的卡片里，没有真正的全屏。
 * 这个页面：沉浸式隐藏状态栏与导航栏，图片铺满整屏，fit-center 完整显示不裁剪，
 * 双指缩放 / 双击还原 / 放大后拖动都在，解码失败自动降到系统 WebView 的 img。
 */
public class ImageFullActivity extends Activity {
    private File f;

    public static void open(Context c, File file) {
        Intent i = new Intent(c, ImageFullActivity.class);
        i.putExtra("path", file.getAbsolutePath());
        c.startActivity(i);
    }

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        String p = getIntent().getStringExtra("path");
        if (p == null || !new File(p).exists()) { finish(); return; }
        f = new File(p);
        hideBars();

        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(0xFF000000);

        ZoomImageView iv = new ZoomImageView(this);
        Bitmap bm = decodeFit();
        if (bm != null) {
            iv.setImageBitmap(bm);
            root.addView(iv, new FrameLayout.LayoutParams(-1, -1));
        } else {
            // HEIC / AVIF / 损坏图：交给系统 WebView，content:// 比 file:// 稳
            try {
                WebView w = new WebView(this);
                w.setBackgroundColor(0xFF000000);
                w.getSettings().setAllowContentAccess(true);
                w.getSettings().setBuiltInZoomControls(true);
                w.getSettings().setDisplayZoomControls(false);
                w.getSettings().setJavaScriptEnabled(false);
                String u = Store.uriFor(this, f).toString();
                w.loadDataWithBaseURL(null,
                    "<html><head><meta name='viewport' content='width=device-width,initial-scale=1'></head>"
                    + "<body style='margin:0;background:#000;display:flex;align-items:center;"
                    + "justify-content:center;height:100vh'>"
                    + "<img src='" + u + "' style='max-width:100%;max-height:100%;object-fit:contain'>"
                    + "</body></html>", "text/html", "utf-8", null);
                root.addView(w, new FrameLayout.LayoutParams(-1, -1));
            } catch (Throwable e) {
                TextView t = Util.tv(this, "设备解不出这张图（" + e.getClass().getSimpleName()
                        + "）。退出后点「系统打开」交给相册。", 14, Color.WHITE);
                t.setGravity(Gravity.CENTER);
                root.addView(t, new FrameLayout.LayoutParams(-1, -1));
            }
        }

        // 顶部细浮动条：只占一小条，不挡完整图；给了明确出口，不会出不去
        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setBackgroundColor(0x99000000);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        int pad = Util.dp(this, 8);
        bar.setPadding(pad, pad, pad, pad);
        TextView name = Util.tv(this, "⛶ 全屏 · " + f.getName(), 12, Color.WHITE);
        name.setSingleLine(true);
        bar.addView(name, new LinearLayout.LayoutParams(0, -2, 1));

        Button more = tiny("查看器", new View.OnClickListener() {
            public void onClick(View v) {
                Intent i = new Intent(ImageFullActivity.this, ViewerActivity.class);
                i.putExtra("path", f.getAbsolutePath());
                i.putExtra("media", true);
                startActivity(i);
                finish();
            }
        });
        bar.addView(more);
        Button exit = tiny("✕ 退出", new View.OnClickListener() {
            public void onClick(View v) { finish(); }
        });
        bar.addView(exit);
        FrameLayout.LayoutParams blp = new FrameLayout.LayoutParams(-1, -2, Gravity.TOP);
        root.addView(bar, blp);

        root.setOnSystemUiVisibilityChangeListener(new View.OnSystemUiVisibilityChangeListener() {
            public void onSystemUiVisibilityChange(int v) {
                if ((v & View.SYSTEM_UI_FLAG_FULLSCREEN) == 0) hideBars();
            }
        });
        setContentView(root);
    }

    private Button tiny(String s, View.OnClickListener c) {
        Button b = new Button(this);
        b.setText(s);
        b.setTextColor(Color.WHITE);
        b.setAllCaps(false);
        b.setTextSize(11);
        b.setBackgroundColor(0x00000000);
        b.setPadding(Util.dp(this, 10), Util.dp(this, 4), Util.dp(this, 10), Util.dp(this, 4));
        b.setMinHeight(Util.dp(this, 36));
        b.setMinimumWidth(0);
        b.setOnClickListener(c);
        return b;
    }

    /** 按屏幕尺寸降采样，尽量清晰又防 OOM；失败逐步加大 sample 重试 */
    private Bitmap decodeFit() {
        int max = 4096;
        for (int attempt = 0; attempt < 4; attempt++) {
            try {
                BitmapFactory.Options o = new BitmapFactory.Options();
                o.inJustDecodeBounds = true;
                BitmapFactory.decodeFile(f.getAbsolutePath(), o);
                if (o.outWidth <= 0 || o.outHeight <= 0) return null;
                int sample = 1;
                while (Math.max(o.outWidth, o.outHeight) / sample > max) sample *= 2;
                o.inJustDecodeBounds = false;
                o.inSampleSize = sample;
                return BitmapFactory.decodeFile(f.getAbsolutePath(), o);
            } catch (OutOfMemoryError e) {
                max /= 2;
            } catch (Throwable ignore) { return null; }
        }
        return null;
    }

    private void hideBars() {
        try {
            View d = getWindow().getDecorView();
            int fl = View.SYSTEM_UI_FLAG_FULLSCREEN | View.SYSTEM_UI_FLAG_LOW_PROFILE;
            if (Build.VERSION.SDK_INT >= 19)
                fl |= View.SYSTEM_UI_FLAG_HIDE_NAVIGATION | 0x1000; // IMMERSIVE_STICKY
            d.setSystemUiVisibility(fl);
        } catch (Throwable ignore) {}
    }

    @Override public void onWindowFocusChanged(boolean has) {
        super.onWindowFocusChanged(has);
        if (has) hideBars();
    }
}

