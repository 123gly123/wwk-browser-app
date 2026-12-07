package com.wanweiju.browser;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.DialogInterface;
import android.os.Bundle;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.util.HashSet;
import java.util.Set;

/**
 * 电话守卫源码包 —— 随 APK 内置，可直接取出到下载目录转发。
 *
 * 不做网络请求、不解压执行其中代码，只做一件事：把 assets/phone_guard_src.zip
 * 原样取出到公共 Download 目录（三级落盘 + 重名不覆盖），别人装了浏览器就能拿到源码。
 *
 * 源码包内容：PhoneGuard（Android 来电识别 / 骚扰拦截应用，纯本地判定），
 * 167 个文件 / 约 3.8 MB（ZIP），versionName 2.72.0。
 */
public class PhoneGuardActivity extends Activity {

    public static final String ASSET_ZIP = "phone_guard_src.zip";

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        setTitle("电话守卫 · 源码包");

        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        int pad = (int) (16 * getResources().getDisplayMetrics().density);
        box.setPadding(pad, pad, pad, pad);

        box.addView(Util.tv(this, "📱 电话守卫 · 源码包", 20, Util.TEXT));
        box.addView(Util.tv(this,
                "Android 来电识别与骚扰拦截应用（CallScreeningService）。"
                        + "纯本地判定，不联网、不上传号码、无账号体系。", 14, Util.SUB));
        box.addView(Util.tv(this,
                "内置：号段库 + 黑白名单 + 时段规则 + 虚商评分；前缀位置索引按需预热；"
                        + "本地通话记录标注装机前骚扰号；效果评估混淆矩阵；备份恢复 SHA-256。", 14, Util.TEXT));
        box.addView(Util.tv(this,
                "版本 2.72.0 · 167 个文件 · ZIP 约 3.8 MB", 13, Util.SUB));

        // 内置包状态
        int kb = 0;
        try { kb = bytes(ASSET_ZIP).length / 1024; } catch (Throwable t) { }
        TextView stat = Util.tv(this,
                kb > 0 ? ("✅ 已内置源码包 " + kb + " KB · 随 APK 交付 · 不用导入")
                       : ("⚠ 未读到内置源码包：" + tmsg()), 13, Util.SUB);
        box.addView(stat);

        Button take = Util.btn(this, "⬇ 取出源码包 ZIP（存到下载目录，可直接转发）");
        take.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                try {
                    saveOut("PhoneGuard-src-v2.72.0.zip", bytes(ASSET_ZIP));
                    OpLog.add("取出 电话守卫 源码包 ZIP");
                } catch (Throwable t) {
                    Util.toast(PhoneGuardActivity.this, "取出失败：" + t.getMessage());
                }
            }
        });
        box.addView(take);

        Button zipList = Util.btn(this, "📋 查看源码包文件清单");
        zipList.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                try {
                    String list = SourceFlat.flatten(bytes(ASSET_ZIP), "清单").body;
                    new AlertDialog.Builder(PhoneGuardActivity.this)
                            .setTitle("电话守卫源码包 · 文件清单")
                            .setMessage(list.length() > 6000 ? list.substring(0, 6000) + "\n…（略）" : list)
                            .setPositiveButton("关闭", null)
                            .show();
                } catch (Throwable t) {
                    Util.toast(PhoneGuardActivity.this, "读取失败：" + t.getMessage());
                }
            }
        });
        box.addView(zipList);

        box.addView(Util.tv(this,
                "说明：源码包随浏览器内置，只在本地取出，不联网、不执行其中代码；"
                        + "取出走三级落盘 + 重名不覆盖，不会盖掉你之前取出的文件。", 12, Util.SUB));

        ScrollView sv = new ScrollView(this);
        sv.addView(box);
        setContentView(sv);
        MicroLog.event("打开 电话守卫 源码包");
    }

    /** 把 byte[] 先写私有 cache，再经 Store 三级落盘导出到公共 Download，重名不覆盖。 */
    private void saveOut(String name, byte[] d) throws Exception {
        File cache = new File(getCacheDir(), "phoneguard_src_take.zip");
        FileOutputStream co = new FileOutputStream(cache);
        try { co.write(d); co.flush(); } finally { co.close(); }
        Set<String> existing = new HashSet<String>();
        File pd = Store.publicDir();
        if (pd != null && pd.list() != null)
            for (String n : pd.list()) existing.add(n);
        String outName = NovaShare.uniqueName(name, existing);
        File o = Store.exportPublic(this, cache, outName, true);
        Util.toast(this, Store.exportNote(o) + "（未覆盖旧文件）");
    }

    /** 从 assets 读原始字节。 */
    private byte[] bytes(String asset) throws Exception {
        InputStream in = getAssets().open(asset);
        try {
            java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
            out.flush();
            return out.toByteArray();
        } finally { in.close(); }
    }

    private String tmsg() {
        return "assets 中无 " + ASSET_ZIP;
    }
}
