
package com.wanweiju.browser;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Matrix;
import android.graphics.drawable.Drawable;
import android.view.GestureDetector;
import android.view.MotionEvent;
import android.view.ScaleGestureDetector;
import android.view.View;
import android.widget.ImageView;

/**
 * 0.54：可双指缩放 / 双击还原 / 放大后拖动的图片视图，不引第三方库。
 * 从 ViewerActivity 的内部类抽成公共类：查看器与全屏看图页共用同一套手势，
 * 行为一致，也便于单测做结构断言。
 *
 * 默认 fit-center：整张图完整显示、不裁剪、居中，这正对应「把完整图片都给全屏」。
 */
public class ZoomImageView extends ImageView implements View.OnTouchListener {
    private final Matrix cur = new Matrix();
    private final Matrix base = new Matrix();
    private float scale = 1f, lastX = 0f, lastY = 0f;
    private ScaleGestureDetector sd;
    private GestureDetector gd;

    public ZoomImageView(Context c) {
        super(c);
        setScaleType(ScaleType.MATRIX);
        setBackgroundColor(0xFF000000);
        sd = new ScaleGestureDetector(c, new ScaleGestureDetector.SimpleOnScaleGestureListener() {
            @Override public boolean onScale(ScaleGestureDetector d) {
                scale *= d.getScaleFactor();
                if (scale < 1f) scale = 1f;
                if (scale > 12f) scale = 12f;
                apply();
                return true;
            }
        });
        gd = new GestureDetector(c, new GestureDetector.SimpleOnGestureListener() {
            @Override public boolean onDoubleTap(MotionEvent e) { scale = 1f; fit(); return true; }
        });
        setOnTouchListener(this);
        setClickable(true);
    }

    @Override public void setImageBitmap(Bitmap bm) {
        super.setImageBitmap(bm);
        post(new Runnable() { public void run() { fit(); } });
    }
    @Override protected void onSizeChanged(int w, int h, int ow, int oh) {
        super.onSizeChanged(w, h, ow, oh); fit();
    }

    /** 完整图 fit-center：不裁剪、不拉伸，整张都看得见 */
    public void fit() {
        Drawable d = getDrawable();
        if (d == null || getWidth() <= 0 || getHeight() <= 0) return;
        float dw = d.getIntrinsicWidth(), dh = d.getIntrinsicHeight();
        if (dw <= 0 || dh <= 0) return;
        float s = Math.min(getWidth() / dw, getHeight() / dh);
        base.reset();
        base.setScale(s, s);
        base.postTranslate((getWidth() - dw * s) / 2f, (getHeight() - dh * s) / 2f);
        scale = 1f;
        apply();
    }

    private void apply() {
        cur.set(base);
        cur.postScale(scale, scale, getWidth() / 2f, getHeight() / 2f);
        setImageMatrix(cur);
        invalidate();
    }

    @Override public boolean onTouch(View v, MotionEvent e) {
        sd.onTouchEvent(e);
        gd.onTouchEvent(e);
        if (e.getPointerCount() == 1) {
            if (e.getActionMasked() == MotionEvent.ACTION_DOWN) { lastX = e.getX(); lastY = e.getY(); }
            else if (e.getActionMasked() == MotionEvent.ACTION_MOVE && scale > 1f) {
                float dx = e.getX() - lastX, dy = e.getY() - lastY;
                lastX = e.getX(); lastY = e.getY();
                base.postTranslate(dx, dy);
                cur.postTranslate(dx, dy);
                setImageMatrix(cur);
                invalidate();
            }
        }
        return true;
    }
}

