
package com.wanweiju.browser;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.DialogInterface;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.provider.MediaStore;
import android.widget.EditText;
import android.widget.ImageView;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.hardware.Camera;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.SurfaceHolder;
import android.view.SurfaceView;
import android.view.View;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.io.InputStream;
import java.lang.reflect.Method;

/**
 * 0.120：扫二维码。URL 就回传给浏览器打开网页，文本之类就原样显示。
 *
 * 解码走 App 自研 {@link QrDecode}（纯 Java，不引 ZXing / ML Kit / 不联网），
 * 相机预览帧是横屏 NV21 → 转灰度 + 降采样 + 四方向旋转试解；
 * 不想给相机权限也能「从相册选图」扫。
 *
 * 权限口径沿用作者之前定的：只反射申请一次 CAMERA，不弹解释框、不引导去设置页，
 * 被拒就明确提示「可用相册选图」；不实现回调，用户授完权回到前台 onResume 自动重开相机。
 *
 * 如实边界：沙盒没有真机，相机的预览尺寸 / 对焦 / 旋转只做了静态与 JVM 解码验证；
 * 透视按三点平行四边形采样，要求二维码基本正对镜头，大角度倾斜 / 反光 / 曲面 /
 * 半遮挡 / 微二维码 / 汉字模式不支持，会返回可读原因而不是乱码。
 */
public final class QrScanActivity extends Activity
        implements SurfaceHolder.Callback, Camera.PreviewCallback {

    private static final int REQ_PICK = 7743;
    private static final long DECODE_GAP_MS = 350L;
    private static final int MAX_FRAME_W = 720;
    private static final int MAX_IMAGE_EDGE = 1400;

    public static final String EXTRA_URL = "qrUrl";
    public static final String EXTRA_TEXT = "qrText";
    /** 0.121：从「新建文件」带内容过来，直接在扫码页生成二维码自测 */
    public static final String EXTRA_GEN_TEXT = "qrGenText";

    private SurfaceView preview;
    private SurfaceHolder holder;
    private Camera camera;
    private TextView status;
    private volatile boolean decoding = false, finished = false, surfaceReady = false;
    private final java.util.concurrent.atomic.AtomicInteger failStreak =
            new java.util.concurrent.atomic.AtomicInteger(0);
    private volatile long lastDecodeAt = 0L;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        Theme.apply(this);
        setTitle("扫二维码");

        FrameLayout root = new FrameLayout(this);
        preview = new SurfaceView(this);
        holder = preview.getHolder();
        holder.addCallback(this);
        root.addView(preview, new FrameLayout.LayoutParams(-1, -1));

        // 自绘取景框：居中正方形，只作视觉引导，实际解码取整帧（更稳、四方向兜底）
        View box = new View(this);
        GradientDrawable gd = new GradientDrawable();
        gd.setColor(0x00000000);
        gd.setStroke(Util.dp(this, 2), 0xFF4CAF50);
        gd.setCornerRadius(Util.dp(this, 12));
        box.setBackgroundDrawable(gd);
        FrameLayout.LayoutParams blp = new FrameLayout.LayoutParams(
                Util.dp(this, 240), Util.dp(this, 240), Gravity.CENTER);
        root.addView(box, blp);

        LinearLayout top = new LinearLayout(this);
        top.setOrientation(LinearLayout.VERTICAL);
        top.setBackgroundColor(0xAA101010);
        int p = Util.dp(this, 12);
        top.setPadding(p, p, p, p);
        TextView t = Util.tv(this, "📷 扫二维码", 16, Color.WHITE);
        t.setTextSize(TypedValue.COMPLEX_UNIT_PX, Util.dp(this, 16));
        top.addView(t);
        TextView tip = Util.tv(this, "把二维码完整放进框里、正对镜头；URL 会打开网页，文本直接显示。", 10, 0xFFDDDDDD);
        tip.setTextSize(TypedValue.COMPLEX_UNIT_PX, Util.dp(this, 10));
        top.addView(tip);
        status = Util.tv(this, "准备相机…", 11, 0xFF9CCC65);
        status.setTextSize(TypedValue.COMPLEX_UNIT_PX, Util.dp(this, 11));
        status.setPadding(0, Util.dp(this, 4), 0, 0);
        top.addView(status);
        root.addView(top, new FrameLayout.LayoutParams(-1, -2, Gravity.TOP));

        LinearLayout bottom = new LinearLayout(this);
        bottom.setOrientation(LinearLayout.HORIZONTAL);
        bottom.setBackgroundColor(0xAA101010);
        bottom.setPadding(p, p, p, p);
        bottom.addView(btn("🖼 从相册选图", new View.OnClickListener() { public void onClick(View v) {
            pickImage();
        }}));
        bottom.addView(btn("🔳 生成二维码 / 自测", new View.OnClickListener() { public void onClick(View v) {
            generateDialog(null);
        }}));
        bottom.addView(btn("🔄 重试相机", new View.OnClickListener() { public void onClick(View v) {
            releaseCamera();
            tryOpenCamera();
        }}));
        bottom.addView(btn("✕ 关闭", new View.OnClickListener() { public void onClick(View v) {
            finish();
        }}));
        root.addView(bottom, new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM));

        setContentView(root);
        final String gen = getIntent().getStringExtra(EXTRA_GEN_TEXT);
        if (gen != null && gen.length() > 0)
            root.post(new Runnable() { public void run() { generateDialog(gen); } });
    }

    private Button btn(String s, View.OnClickListener l) {
        Button b = new Button(this);
        b.setText(s);
        b.setAllCaps(false);
        b.setTextColor(Util.ACCENT);
        b.setTextSize(TypedValue.COMPLEX_UNIT_PX, Util.dp(this, 11));
        b.setBackgroundDrawable(Util.box(Util.CARD, Util.ACCENT, Util.dp(this, 10)));
        b.setMinHeight(Util.dp(this, 40));
        b.setOnClickListener(l);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -2, 1);
        lp.setMargins(Util.dp(this, 3), 0, Util.dp(this, 3), 0);
        b.setLayoutParams(lp);
        return b;
    }

    /* ------------------------------ 相机 ------------------------------ */

    private boolean hasCameraPerm() {
        if (Build.VERSION.SDK_INT < 23) return true;
        try {
            Method m = Activity.class.getMethod("checkSelfPermission", String.class);
            Object r = m.invoke(this, "android.permission.CAMERA");
            return r != null && ((Integer) r) == 0;
        } catch (Throwable e) { return true; }   // 拿不到就按老系统走，open() 自己会报错
    }

    private void askCameraPermOnce() {
        if (Build.VERSION.SDK_INT < 23) return;
        try {
            Method m = Activity.class.getMethod("requestPermissions", String[].class, int.class);
            m.invoke(this, new Object[]{ new String[]{ "android.permission.CAMERA" }, 1 });
        } catch (Throwable ignore) {}
    }

    private void tryOpenCamera() {
        if (camera != null || !surfaceReady || finished) return;
        if (!hasCameraPerm()) {
            setStatus("相机权限没开 → 可点「🖼 从相册选图」扫，或授权后回来自动重开");
            askCameraPermOnce();
            return;
        }
        try {
            camera = Camera.open();
            Camera.Parameters pm = camera.getParameters();
            try { pm.setPreviewFormat(android.graphics.ImageFormat.NV21); } catch (Throwable ignore) {}
            Camera.Size best = null;
            try {
                for (Camera.Size s : pm.getSupportedPreviewSizes()) {
                    if (s.width > 1280) continue;
                    if (best == null || s.width * s.height > best.width * best.height) best = s;
                }
            } catch (Throwable ignore) {}
            if (best != null) pm.setPreviewSize(best.width, best.height);
            try {
                java.util.List<String> fm = pm.getSupportedFocusModes();
                if (fm != null && fm.contains(Camera.Parameters.FOCUS_MODE_CONTINUOUS_PICTURE))
                    pm.setFocusMode(Camera.Parameters.FOCUS_MODE_CONTINUOUS_PICTURE);
            } catch (Throwable ignore) {}
            camera.setParameters(pm);
            try { camera.setDisplayOrientation(90); } catch (Throwable ignore) {}
            camera.setPreviewDisplay(holder);
            camera.setPreviewCallback(this);
            camera.startPreview();
            setStatus("对准二维码，保持稳一点…");
        } catch (Throwable e) {
            setStatus("相机打不开（" + (e.getMessage() == null ? "被占用 / 无权限" : e.getMessage())
                    + "）→ 可用「🖼 从相册选图」");
            releaseCamera();
        }
    }

    private void releaseCamera() {
        Camera c = camera;
        camera = null;
        if (c == null) return;
        try { c.setPreviewCallback(null); c.stopPreview(); } catch (Throwable ignore) {}
        try { c.release(); } catch (Throwable ignore) {}
    }

    private void setStatus(final String s) {
        runOnUiThread(new Runnable() { public void run() {
            if (status != null) status.setText(s);
        }});
    }

    @Override public void surfaceCreated(SurfaceHolder h) { surfaceReady = true; tryOpenCamera(); }
    @Override public void surfaceChanged(SurfaceHolder h, int f, int w, int hh) {
        if (camera != null) {
            try { camera.stopPreview(); camera.setPreviewDisplay(h); camera.startPreview(); }
            catch (Throwable ignore) {}
        }
    }
    @Override public void surfaceDestroyed(SurfaceHolder h) { surfaceReady = false; releaseCamera(); }

    /** 授权对话框关掉后系统回调；编译 SDK 较旧，不写 @Override，真机上签名一致照样回调。 */
    public void onRequestPermissionsResult(int req, String[] perms, int[] grants) {
        if (grants != null && grants.length > 0 && grants[0] == 0) {
            setStatus("相机权限已开，正在重开预览…");
            tryOpenCamera();
        } else {
            setStatus("相机权限没开 → 点「🖼 从相册选图」也能扫，或点「🔄 重试相机」再授权一次");
        }
    }

    @Override protected void onResume() {
        super.onResume();
        // 授权对话框关掉 / 从相册回来都会走到这里：已授权就自动重开相机
        tryOpenCamera();
    }
    @Override protected void onPause() { releaseCamera(); super.onPause(); }
    @Override protected void onDestroy() { finished = true; releaseCamera(); super.onDestroy(); }

    /* ------------------------------ 预览帧解码 ------------------------------ */

    @Override public void onPreviewFrame(byte[] data, Camera cam) {
        if (decoding || finished) return;
        long now = System.currentTimeMillis();
        if (now - lastDecodeAt < DECODE_GAP_MS) return;
        Camera.Size sz;
        try { sz = cam.getParameters().getPreviewSize(); } catch (Throwable e) { return; }
        if (sz == null || data == null) return;
        final int w = sz.width, h = sz.height;
        if (data.length < w * h) return;
        lastDecodeAt = now;
        decoding = true;

        // 只取 NV21 的 Y 平面（灰度），每 step 个像素取 1 个，降采样加快解码
        final int step = Math.max(1, w / MAX_FRAME_W);
        final int ww = (w + step - 1) / step, hh = (h + step - 1) / step;
        final int[] argb = new int[ww * hh];
        for (int y = 0; y < h; y += step) {
            int row = y * w, oy = (y / step) * ww;
            for (int x = 0; x < w; x += step) {
                int lum = data[row + x] & 255;
                argb[oy + x / step] = 0xFF000000 | (lum << 16) | (lum << 8) | lum;
            }
        }
        new Thread(new Runnable() { public void run() {
            String res;
            try { res = QrDecode.decodeAnyRotationOrReason(argb, ww, hh); }
            catch (Throwable e) { res = "!解码异常：" + e.getMessage(); }
            final String r = res;
            decoding = false;
            if (finished) return;
            if (r != null && r.length() > 0 && r.charAt(0) != '!') {
                failStreak.set(0);
                runOnUiThread(new Runnable() { public void run() { handle(r); } });
            } else {
                // 0.121：不再截断成 40 字、也不再只写「识别中…」——用户实测「压根没作用」
                // 多半就是看不到任何明确反馈，这里把真实原因整句显示出来
                final String why = r != null && r.length() > 1 ? r.substring(1) : "未识别";
                setStatus("还没解出来：" + why);
                int n = failStreak.incrementAndGet();
                if (n == 8) runOnUiThread(new Runnable() { public void run() {
                    if (finished) return;
                    new AlertDialog.Builder(QrScanActivity.this)
                        .setTitle("一直没扫出来")
                        .setMessage("最近一次原因：" + why + "\n\n"
                            + "常见原因：二维码太小 / 拍的是屏幕有摩尔纹 / 镜头没对上焦 / 反光 / 倾斜太大。\n"
                            + "建议：把二维码放大、正对、靠近一点；或点「🔳 生成二维码 / 自测」"
                            + "在 App 里生成一张，保存后用「🖼 从相册选图」扫，先确认解码链路是好的。")
                        .setPositiveButton("知道了", null).show();
                }});
            }
        }}, "wwj-qr").start();
    }

    /* ------------------------------ 相册选图 ------------------------------ */

    private void pickImage() {
        try {
            Intent i = new Intent(Intent.ACTION_GET_CONTENT);
            i.setType("image/*");
            i.addCategory(Intent.CATEGORY_OPENABLE);
            startActivityForResult(Intent.createChooser(i, "选一张带二维码的图片"), REQ_PICK);
        } catch (Throwable e) {
            Util.toast(this, "打不开图片选择器：" + e.getMessage());
        }
    }

    @Override protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req != REQ_PICK || res != RESULT_OK || data == null || data.getData() == null) return;
        final Uri uri = data.getData();
        setStatus("正在识别这张图片…");
        new Thread(new Runnable() { public void run() {
            int[] px = null; int w = 0, h = 0; String err = "";
            InputStream in = null;
            try {
                BitmapFactory.Options bo = new BitmapFactory.Options();
                bo.inJustDecodeBounds = true;
                in = getContentResolver().openInputStream(uri);
                BitmapFactory.decodeStream(in, null, bo);
                Util.close(in); in = null;
                int edge = Math.max(bo.outWidth, bo.outHeight);
                int sample = 1;
                while (edge / sample > MAX_IMAGE_EDGE) sample *= 2;
                BitmapFactory.Options bo2 = new BitmapFactory.Options();
                bo2.inSampleSize = sample;
                bo2.inPreferredConfig = Bitmap.Config.ARGB_8888;
                in = getContentResolver().openInputStream(uri);
                Bitmap bm = BitmapFactory.decodeStream(in, null, bo2);
                Util.close(in); in = null;
                if (bm == null) throw new Exception("图片解码失败 / 格式不支持");
                w = bm.getWidth(); h = bm.getHeight();
                px = new int[w * h];
                bm.getPixels(px, 0, w, 0, 0, w, h);
                bm.recycle();
            } catch (Throwable e) {
                err = e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage();
            } finally { Util.close(in); }
            final int[] fpx = px; final int fw = w, fh = h; final String ferr = err;
            runOnUiThread(new Runnable() { public void run() {
                if (fpx == null) {
                    setStatus("这张图读不出来：" + ferr + "（可换一张）");
                    Util.toast(QrScanActivity.this, "图片读取失败：" + ferr);
                    return;
                }
                String r = QrDecode.decodeAnyRotationOrReason(fpx, fw, fh);
                if (r.length() > 0 && r.charAt(0) != '!') handle(r);
                else {
                    setStatus("这张图里没解出二维码：" + r.substring(1));
                    new AlertDialog.Builder(QrScanActivity.this)
                        .setTitle("没识别出二维码")
                        .setMessage(r.substring(1) + "\n\n可以换一张更清晰、正对镜头的图，或直接用相机扫。")
                        .setPositiveButton("好", null).show();
                }
            }});
        }}, "wwj-qr-pick").start();
    }

    /* ------------------------------ 结果分发 ------------------------------ */

    /**
     * 0.121：App 内生成二维码 + 当场回解自测。
     * 这是「作者把那个放到了二维码上扫不出来」的最短闭环：内容在 App 里 → 生成图 →
     * 解码器回解 → 一致就说明解码链路没坏，剩下的只可能是取景 / 权限 / 拍摄条件；
     * 生成的图还能存进相册，用「🖼 从相册选图」再扫一次，把相机路径也排掉。
     */
    private void generateDialog(String preset) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        int p = Util.dp(this, 14);
        box.setPadding(p, p, p, p);
        box.addView(Util.tv(this, "🔳 生成二维码 / 自测", 16, Util.TEXT));
        box.addView(Util.tv(this, QrEncode.note(), 10, Util.SUB));

        final EditText in = new EditText(this);
        in.setHint("要放进二维码的网址或文本");
        in.setTextSize(TypedValue.COMPLEX_UNIT_PX, Util.dp(this, 13));
        in.setTextColor(Util.TEXT);
        in.setGravity(Gravity.TOP);
        in.setSingleLine(false);
        in.setMinLines(3);
        in.setBackgroundDrawable(Util.box(Util.CARD, Util.LINE, Util.dp(this, 12)));
        in.setPadding(p, p, p, p);
        if (preset != null) in.setText(preset);
        else {
            try {
                ClipboardManager cm = (ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
                ClipData cd = cm.getPrimaryClip();
                if (cd != null && cd.getItemCount() > 0 && cd.getItemAt(0).getText() != null)
                    in.setText(cd.getItemAt(0).getText().toString());
            } catch (Throwable ignore) {}
        }
        box.addView(in);

        final TextView result = Util.tv(this, "点「生成并自测」后，这里会显示编码 → 解码是否一致。", 11, Util.SUB);
        result.setTextSize(TypedValue.COMPLEX_UNIT_PX, Util.dp(this, 11));
        box.addView(result);
        final ImageView[] pic = { null };
        final Bitmap[] lastBm = { null };
        final LinearLayout picBox = new LinearLayout(this);
        picBox.setOrientation(LinearLayout.VERTICAL);
        box.addView(picBox);

        Button go = Util.btn(this, "✅ 生成并当场回解自测");
        go.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
            String text = in.getText().toString();
            if (text.length() == 0) { Util.toast(QrScanActivity.this, "先填一点内容"); return; }
            try {
                boolean[][] m = QrEncode.encode(text, QrEncode.ECL_M);
                int scale = 10;
                int[] px = QrEncode.toArgb(m, scale, 4);
                int w = QrEncode.argbWidth(m, scale, 4);
                Bitmap bm = Bitmap.createBitmap(px, 0, w, w, w, Bitmap.Config.ARGB_8888);
                lastBm[0] = bm;
                picBox.removeAllViews();
                ImageView iv = new ImageView(QrScanActivity.this);
                iv.setImageBitmap(bm);
                iv.setBackgroundColor(Color.WHITE);
                int side = Util.dp(QrScanActivity.this, 200);
                picBox.addView(iv, new LinearLayout.LayoutParams(side, side, Gravity.CENTER_HORIZONTAL));
                String back = QrDecode.decodeAnyRotationOrReason(px, w, w);
                boolean ok = text.equals(back);
                result.setText(ok
                        ? "✅ 编码 → 解码闭环一致（v" + m.length / 4 + " 左右）：这张图能被本 App 解出「" + QrResult.summary(text) + "」"
                        : "❌ 闭环不一致：" + back);
                result.setTextColor(ok ? Util.OK : Color.RED);
                setStatus(ok ? "自测通过：解码链路正常，扫不出来请检查取景 / 权限 / 拍摄条件"
                             : "自测未通过：" + back);
            } catch (Throwable e) {
                result.setText("❌ 生成失败：" + (e.getMessage() == null ? e.toString() : e.getMessage()));
                result.setTextColor(Color.RED);
            }
        }});
        box.addView(go, new LinearLayout.LayoutParams(-1, -2));

        Button save = Util.ghost(this, "💾 存到相册（再用「从相册选图」扫）");
        save.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
            if (lastBm[0] == null) { Util.toast(QrScanActivity.this, "先点「生成并自测」"); return; }
            try {
                String url = MediaStore.Images.Media.insertImage(getContentResolver(), lastBm[0],
                        "万维局二维码_" + System.currentTimeMillis(), QrEncode.note());
                Util.toast(QrScanActivity.this, url == null
                        ? "这台设备没能写入相册，可直接对着屏幕上的二维码拍"
                        : "已存到相册，点「🖼 从相册选图」选中它就能扫");
            } catch (Throwable e) { Util.toast(QrScanActivity.this, "存相册失败：" + e.getMessage()); }
        }});
        box.addView(save, new LinearLayout.LayoutParams(-1, -2));

        Button use = Util.ghost(this, "➡️ 把这段内容当扫码结果处理（URL 打开 / 文本显示）");
        use.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
            String t = in.getText().toString();
            if (t.length() > 0) handle(t);
        }});
        box.addView(use, new LinearLayout.LayoutParams(-1, -2));

        ScrollView sv = new ScrollView(this);
        sv.addView(box);
        new AlertDialog.Builder(this).setTitle("🔳 生成二维码 / 自测").setView(sv)
                .setNegativeButton("关闭", null).show();
    }

    /** URL → 回传给 MainActivity 打开网页；文本 → 原地弹出来显示，可复制、可继续扫。 */
    private void handle(final String text) {
        if (finished) return;
        if (QrResult.kind(text) == QrResult.URL) {
            finished = true;
            releaseCamera();
            final String url = QrResult.normalize(text);
            Intent i = new Intent();
            i.putExtra(EXTRA_URL, url);
            i.putExtra(EXTRA_TEXT, text);
            setResult(RESULT_OK, i);
            Util.toast(this, "是网址 → 打开网页：" + url);
            finish();
            return;
        }
        // 文本：直接整份显示，不截断、不改写、不执行
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        int p = Util.dp(this, 16);
        box.setPadding(p, p, p, p);
        TextView tv = Util.tv(this, text, 13, Util.TEXT);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_PX, Util.dp(this, 13));
        tv.setTextIsSelectable(true);
        ScrollView inner = new ScrollView(this);
        inner.addView(tv);
        box.addView(inner, new LinearLayout.LayoutParams(-1, Util.dp(this, 260)));
        TextView kind = Util.tv(this, "判定：不是网址，按纯文本原样显示（" + text.length() + " 字）",
                10, Util.SUB);
        kind.setTextSize(TypedValue.COMPLEX_UNIT_PX, Util.dp(this, 10));
        box.addView(kind);
        AlertDialog.Builder b = new AlertDialog.Builder(this)
            .setTitle("📄 扫码结果 · 文本")
            .setView(box)
            .setPositiveButton("继续扫", null)
            .setNeutralButton("复制全文", new DialogInterface.OnClickListener() {
                public void onClick(DialogInterface d, int w) {
                    try {
                        ClipboardManager cm = (ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
                        cm.setPrimaryClip(ClipData.newPlainText("扫码文本", text));
                        Util.toast(QrScanActivity.this, "已复制全文");
                    } catch (Throwable e) { Util.toast(QrScanActivity.this, "复制失败"); }
                }});
        b.show();
        setStatus("解出一段文本，已显示（" + QrResult.summary(text) + "）");
    }
}

