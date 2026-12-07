
package com.wanweiju.browser;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.CompoundButton;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

/**
 * 0.92：Pro 版设置。**只有开启 Pro 版才进得来**。
 * 关掉总闸后本页立刻 finish，入口也会从设置页 / 主菜单消失。
 *
 * 每项的「小警告」只在确实可能让其他正常功能变慢时才渲染，字号 10、一行、灰色；
 * 纯缓存 / 纯本机复用 / 只调源权重的项不挂警告。
 */
public class ProSettingsActivity extends Activity {

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        long t0 = MicroLog.begin();
        ProConfig.sync(this);
        ProConfig.markSynced();
        PlusConfig.sync(this);
        // 守门：没开 Pro 就不该看见这一页，更不该被外部直接调起
        if (!ProConfig.enabled(this)) {
            Util.toast(this, "请先在「设置」或主菜单里开启 Pro 版");
            finish();
            return;
        }
        OpLog.add("进入了 Pro 版设置");
        Theme.apply(this);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Theme.isDark() ? 0xFF0F1420 : 0xFFF5F7FA);
        int p = Util.dp(this, 12);
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(p, p, p, p);
        ScrollView sv = new ScrollView(this);
        sv.addView(box);
        root.addView(sv, new LinearLayout.LayoutParams(-1, -2, 1));
        setContentView(root);

        TextView h = Util.tv(this, "⚙ Pro 版设置", 19, Util.TEXT);
        h.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        box.addView(h);
        TextView lead = Util.tv(this,
                "总开关在普通「设置」顶部和主菜单里，不在这一页 —— 没开 Pro 的人在那里点一下就能开，"
              + "开了才会看见本页入口。关掉总闸，下面全部立即停用、入口也会消失。", 11, Util.SUB);
        lead.setPadding(0, Util.dp(this, 6), 0, Util.dp(this, 10));
        box.addView(lead);
        TextView state = Util.tv(this, ProConfig.label(), 12, Util.ACCENT);
        box.addView(state);
        box.addView(Util.tv(this, "本版目标：" + PlusConfig.planText(PlusConfig.REF_SIZE), 11, Util.TEXT));
        box.addView(Util.tv(this,
                "1.25 GiB / 1h = " + PlusConfig.targetBps(PlusConfig.REF_SIZE) + " B/s 目标；"
              + " / 1h45m = " + PlusConfig.hardFloorBps(PlusConfig.REF_SIZE) + " B/s 硬保底。"
              + "达标判定只是实测反馈，不承诺突破服务端限速或物理带宽。", 10, Util.SUB));

        // 0.95：Plus 总闸放在本页顶部（只有开了 Pro 才进得来，不死锁）
        box.addView(Util.section(this, "✨ Plus 档"));
        box.addView(Util.tv(this,
                "Plus 是 Pro 之内的更高一档，不是付费墙。总开关在这一页，"
              + "开启后下面才长出 8 项；每项仍需 Pro + Plus 双判定。未开启时入口不渲染。", 10, Util.SUB));
        final TextView plusState = Util.tv(this, PlusConfig.label(), 12, Util.ACCENT);
        box.addView(plusState);
        final CheckBox plusBox = new CheckBox(this);
        plusBox.setText("开启 Plus 版（开启后出现 Plus 加速项）");
        plusBox.setTextSize(11);
        plusBox.setTextColor(Util.TEXT);
        plusBox.setChecked(PlusConfig.enabled(this));
        box.addView(plusBox);
        final LinearLayout plusEntry = new LinearLayout(this);
        plusEntry.setOrientation(LinearLayout.VERTICAL);
        box.addView(plusEntry);
        final Runnable refreshPlus = new Runnable() { public void run() {
            plusEntry.removeAllViews();
            plusState.setText(PlusConfig.label());
            if (!plusBox.isChecked()) return;              // 未开启：不渲染，不是置灰
            for (final PlusConfig.Item it : PlusConfig.ITEMS) {
                plusEntry.addView(Util.section(ProSettingsActivity.this, it.title));
                final CheckBox cb = new CheckBox(ProSettingsActivity.this);
                cb.setText("启用这一项"); cb.setTextSize(11);
                cb.setTextColor(Util.TEXT);
                cb.setChecked(PlusConfig.on(ProSettingsActivity.this, it.key));
                cb.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
                    public void onCheckedChanged(CompoundButton v, boolean on) {
                        PlusConfig.set(ProSettingsActivity.this, it.key, on);
                        plusState.setText(PlusConfig.label());
                        OpLog.add((on ? "开启" : "关闭") + " Plus 项 " + it.key);
                    }
                });
                plusEntry.addView(cb);
                TextView note = Util.tv(ProSettingsActivity.this, it.note, 10, Util.SUB);
                note.setPadding(0, 0, 0, Util.dp(ProSettingsActivity.this, 2));
                plusEntry.addView(note);
                if (it.hasWarn()) {
                    TextView w = Util.tv(ProSettingsActivity.this, "⚠ " + it.warn, 9, Util.SUB);
                    w.setPadding(0, 0, 0, Util.dp(ProSettingsActivity.this, 4));
                    plusEntry.addView(w);
                }
            }
            TextView ka = Util.tv(ProSettingsActivity.this, DownloadKeepAlive.note(), 9, Util.SUB);
            ka.setPadding(0, Util.dp(ProSettingsActivity.this, 6), 0, Util.dp(ProSettingsActivity.this, 6));
            plusEntry.addView(ka);
        }};

        // 0.96：Plus 开启后 Pro 全部设置自动应用，这里的勾选框变成只读（避免用户以为还要手动开）
        final java.util.List<CheckBox> proBoxes = new java.util.ArrayList<CheckBox>();
        final Runnable applyPlusToPro = new Runnable() { public void run() {
            boolean plus = plusBox.isChecked();
            state.setText(plus ? "Plus 已开启 · Pro 全部 " + ProConfig.KEYS.length + " 项自动应用"
                               : ProConfig.label());
            for (CheckBox c : proBoxes) {
                c.setChecked(plus ? true : ProConfig.on(ProSettingsActivity.this,
                        (String) c.getTag()));
                c.setEnabled(!plus);
                c.setText(plus ? "由 Plus 自动应用（只读）" : "启用这一项");
            }
        }};
        for (final ProConfig.Item it : ProConfig.ITEMS) {
            box.addView(Util.section(this, it.title));
            final CheckBox cb = new CheckBox(this);
            cb.setText("启用这一项");
            cb.setTag(it.key);
            cb.setTextSize(11);
            cb.setTextColor(Util.TEXT);
            cb.setChecked(ProConfig.on(this, it.key));
            cb.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
                public void onCheckedChanged(CompoundButton v, boolean on) {
                    ProConfig.set(ProSettingsActivity.this, it.key, on);
                    state.setText(ProConfig.label());
                    OpLog.add((on ? "开启" : "关闭") + " Pro 项 " + it.key);
                }
            });
            proBoxes.add(cb);
            box.addView(cb);
            TextView note = Util.tv(this, it.note, 10, Util.SUB);
            note.setPadding(0, 0, 0, Util.dp(this, 2));
            box.addView(note);
            // 只有确实可能拖慢其他功能的项才挂小警告：字号 10、一行、不加标题、不加色块
            if (it.hasWarn()) {
                TextView w = Util.tv(this, "⚠ " + it.warn, 9, Util.SUB);
                w.setPadding(0, 0, 0, Util.dp(this, 4));
                box.addView(w);
            }
        }

        // 0.96：监听放在 applyPlusToPro 定义之后，Plus 一开就把 Pro 全部设置自动应用
        plusBox.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
            public void onCheckedChanged(CompoundButton v, boolean on) {
                PlusConfig.setEnabled(ProSettingsActivity.this, on);
                OpLog.add(on ? "开启了 Plus 版（Pro 全部设置自动应用）" : "关闭了 Plus 版");
                refreshPlus.run();
                applyPlusToPro.run();
            }
        });
        refreshPlus.run();
        applyPlusToPro.run();

        box.addView(Util.section(this, "下载入口"));
        Button dl = Util.ghost(this, "⚡ 打开多源极速下载（按上面开关生效）");
        dl.setTextSize(11);
        dl.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
            startActivity(new Intent(ProSettingsActivity.this, FastDownloadActivity.class));
        }});
        box.addView(dl);

        TextView cache = Util.tv(this,
                "当前档位：DNS " + (ProConfig.dnsTtlBoost() / 60000) + " 分钟 · Windy 30 分钟 · "
              + "GitHub 10 分钟 · 其他网站自适应合理使用 · 预取 "
              + ProConfig.prefetchMax() + " 条", 11, Util.TEXT);
        cache.setPadding(0, Util.dp(this, 8), 0, 0);
        box.addView(cache);

        Button off = Util.ghost(this, "关闭 Pro 版（回到普通模式）");
        off.setTextSize(11);
        off.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
            ProConfig.setEnabled(ProSettingsActivity.this, false);
            OpLog.add("关闭了 Pro 版");
            Util.toast(ProSettingsActivity.this, "已关闭，Pro 版设置入口已隐藏");
            finish();
        }});
        box.addView(off);
        Button close = Util.ghost(this, "返回");
        close.setTextSize(11);
        close.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { finish(); }});
        box.addView(close);
        MicroLog.end(t0, "进入了 Pro 版设置");
    }
}

