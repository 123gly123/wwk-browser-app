
package com.wanweiju.browser;

import android.view.View;
import android.widget.LinearLayout;
import java.util.ArrayList;
import java.util.List;

/**
 * 0.37：结果页懒加载 —— 「千万不要在一开始都全部加载了」。
 *
 * 旧版 renderResults 在「显示全部」模式下一次性 addView 最多 600 个条目，
 * 分区模式也把每组 cap 条全画出来（默认 300 条），首屏前要建几百个 View，
 * 主线程直接卡一下，看起来就是「搜索慢 / 加载慢」。
 *
 * 现在把整页渲染拆成一个**有序操作序列**：
 *   addView(View)   —— sectionTitle / 按钮这类小 View，按顺序立即画
 *   add(Item)       —— 结果行，按预算延迟画（首屏 20 行，滚到底再追加 20 行）
 *
 * 因为保留顺序，分区标题、官网卡、综合卡、底部按钮都还在原来的位置；
 * 只是结果行「滑到那才渲染」。条目数据一条没少（out.items 原样），
 * 「显示全部 600 条」也还是 600 条，只是分批建 View。
 *
 * ScrollView 滚到底（离底 240px）自动追加；新查询 / 离开结果页 detach()，
 * 旧回调不会往新页面里加。纯 Java + 接口回调，分页推进可 JVM 单测。
 */
public final class LazyResults {
    public interface RowMaker { View make(SearchHub.Item item); }
    public interface TextViewHolder {
        void update(int shown, int total);
        View view();
    }

    public static final int PAGE = 20;

    private static final class Op {
        final View view;
        final SearchHub.Item item;
        Op(View v) { view = v; item = null; }
        Op(SearchHub.Item x) { view = null; item = x; }
        boolean isRow() { return item != null; }
    }

    private final LinearLayout box;
    private final RowMaker maker;
    private final TextViewHolder holder;
    private final List<Op> ops = new ArrayList<Op>();
    private int pos = 0;          // 已消费的操作序号
    private int rows = 0;         // 已画出的结果行数
    private int budget = PAGE;    // 当前允许画到的行数
    private int totalRows = 0;
    private boolean attached = true;
    private boolean mounted = false;
    private boolean holderAdded = false;

    public LazyResults(LinearLayout box, RowMaker maker, TextViewHolder holder) {
        this.box = box; this.maker = maker; this.holder = holder;
    }

    /** 立即项：标题 / 按钮 / 卡片，保持原顺序 */
    public void addView(View v) { if (v != null) ops.add(new Op(v)); }
    /** 延迟项：结果行 */
    public void add(SearchHub.Item x) { if (x != null) { ops.add(new Op(x)); totalRows++; } }
    public void addAll(List<SearchHub.Item> xs) { for (SearchHub.Item x : xs) add(x); }

    public int total() { return totalRows; }
    public int shown() { return rows; }
    public boolean hasMore() { return pos < ops.size() || rows < totalRows; }

    /** 首屏：按顺序画，结果行最多 PAGE 条 */
    public void mount() {
        mounted = true;
        drain();
        placeHolder();
        refresh();
    }

    /** 滚到底时调用；返回本次新渲染的行数 */
    public int maybeMore(int scrollY, int viewportH, int contentH) {
        if (!attached || !mounted || !hasMore()) return 0;
        if (scrollY + viewportH < contentH - 240) return 0;
        int before = rows;
        budget += PAGE;
        drain();
        placeHolder();
        refresh();
        return rows - before;
    }

    private void drain() {
        while (attached && pos < ops.size()) {
            Op op = ops.get(pos);
            if (!op.isRow()) {
                try { box.addView(op.view); } catch (Throwable ignore) {}
                pos++;
                continue;
            }
            if (rows >= budget) break;         // 预算用完，停在这里，等滚动
            try {
                View v = maker.make(op.item);
                if (v != null) box.addView(v);
            } catch (Throwable ignore) {}
            rows++; pos++;
        }
    }

    /** 占位提示始终保持在容器末尾 */
    private void placeHolder() {
        if (holder == null || holder.view() == null) return;
        try {
            if (holderAdded) box.removeView(holder.view());
            box.addView(holder.view(), new LinearLayout.LayoutParams(-1, -2));
            holderAdded = true;
        } catch (Throwable ignore) {}
    }

    private void refresh() {
        if (holder == null) return;
        try { holder.update(rows, totalRows); } catch (Throwable ignore) {}
    }

    /** 新查询 / 离开结果页：解绑，旧 ScrollView 回调不再往旧容器里加 */
    public void detach() {
        attached = false; ops.clear(); pos = 0; rows = 0; totalRows = 0;
    }

    /** 单测用：不依赖 Android，纯分页推进 */
    public static int pagesFor(int total, int page) {
        if (total <= 0 || page <= 0) return 0;
        return (total + page - 1) / page;
    }
}

