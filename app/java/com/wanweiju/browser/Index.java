
package com.wanweiju.browser;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;
import android.database.sqlite.SQLiteStatement;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * 自研检索引擎内核 —— 分词、倒排索引、BM25 排序、摘要，全部自己算。
 *
 * 0.6 修掉了「点搜索就卡退」的两个根因：
 *  1) 旧版 JOIN 里把 d.body（最大 120KB 的正文）带进游标，每个命中词行都取一遍大字符串，
 *     常用词动辄上万行 -> 内存爆炸被系统杀掉。现在游标只返回 5 个小整数/短词，
 *     正文长度用 SQL 的 LENGTH() 算，只有最终 Top20 才单独取正文生成摘要。
 *  2) 旧版 put/search/count 全挂在同一个类锁上，后台建索引连续写库会把 UI 线程
 *     的 count() 卡住 -> ANR。现在去掉粗粒度锁，改用 SQLite 短事务，重活移到事务外。
 */
public final class Index {
    private static final String DB = "yb_index";
    private static final int VER = 1;
    private static final double K1 = 1.5, B = 0.75;
    private static final int F_BODY = 0, F_TITLE = 1, F_URL = 2, F_META = 3;
    private static final double[] FW = { 1.0, 4.0, 1.6, 2.2 };
    /** 手机端正文入库上限，控制倒排表规模 */
    private static final int BODY_CAP = 20000;

    private static final Set<String> STOP = new HashSet<String>();
    static {
        String[] cn = {"的","了","和","是","在","作者","有","就","不","也","要","与","及","或","把","被","这","那","作者","他","它","们","个","中","上","下","为","以","对","从","到","吗","呢","啊","吧","很","都","还","而","并","且","其","之","于","一个","这个","那个","什么","怎么","如何","可以","没有","作者们","作者们","他们","以及","但是","因为","所以","如果","虽然","然后","一些","这些","那些"};
        for (String s : cn) STOP.add(s);
        String[] en = {"the","a","an","and","or","of","to","in","on","for","is","are","was","be","with","as","at","by","it","this","that","from","how","what","why","can","do","does","not","no","you","your","we","our","com","www","http","https","html","htm"};
        for (String s : en) STOP.add(s);
    }

    private static class Helper extends SQLiteOpenHelper {
        Helper(Context c) { super(c, DB, null, VER); }
        public void onCreate(SQLiteDatabase d) {
            d.execSQL("CREATE TABLE docs(id INTEGER PRIMARY KEY AUTOINCREMENT, url TEXT UNIQUE NOT NULL, title TEXT, body TEXT, host TEXT, ts INTEGER)");
            d.execSQL("CREATE TABLE terms(term TEXT NOT NULL, docid INTEGER NOT NULL, field INTEGER NOT NULL, tf INTEGER NOT NULL)");
            d.execSQL("CREATE INDEX ix_term ON terms(term)");
            d.execSQL("CREATE INDEX ix_docid ON terms(docid)");
            d.execSQL("CREATE TABLE meta(k TEXT PRIMARY KEY, v TEXT)");
        }
        public void onUpgrade(SQLiteDatabase d, int a, int b) {}
    }

    private static volatile Helper h;
    private static SQLiteDatabase db(Context c) {
        if (h == null) {
            synchronized (Index.class) {
                if (h == null) h = new Helper(c.getApplicationContext());
            }
        }
        return h.getWritableDatabase();
    }

    /* ------------------------------ 分词 ------------------------------ */
    public static List<String> tokenize(String s) {
        List<String> out = new ArrayList<String>();
        if (s == null) return out;
        String t = s.toLowerCase(Locale.US);
        StringBuilder en = new StringBuilder();
        StringBuilder cn = new StringBuilder();
        for (int i = 0; i <= t.length(); i++) {
            char ch = i < t.length() ? t.charAt(i) : ' ';
            boolean isEn = (ch >= 'a' && ch <= 'z') || (ch >= '0' && ch <= '9');
            boolean isCn = ch >= '\u4e00' && ch <= '\u9fff';
            if (isEn) { en.append(ch); }
            else { if (en.length() >= 2 && !STOP.contains(en.toString())) out.add(en.toString()); en.setLength(0); }
            if (isCn) cn.append(ch);
            else { emitCn(out, cn.toString()); cn.setLength(0); }
        }
        return out;
    }
    private static void emitCn(List<String> out, String seg) {
        if (seg.length() == 0) return;
        if (seg.length() >= 2 && seg.length() <= 8 && !STOP.contains(seg)) out.add(seg);
        for (int i = 0; i < seg.length() - 1; i++) {
            String bg = seg.substring(i, i + 2);
            if (!STOP.contains(bg)) out.add(bg);
        }
        if (seg.length() == 1 && !STOP.contains(seg)) out.add(seg);
    }

    /* ------------------------------ 入库 ------------------------------ */
    public static class Doc {
        public String url, title, body, meta, host;
        public Doc(String u, String t, String b, String m) {
            url = u; title = t == null ? "" : t; body = b == null ? "" : b; meta = m == null ? "" : m;
            host = hostOf(u);
        }
    }
    private static String hostOf(String u) { return hostOfCompat(u); }
    public static String hostOfCompat(String u) {
        if (u == null) return "";
        try { String x = java.net.URI.create(u).getHost(); return x == null ? "" : x; }
        catch (Exception e) { return ""; }
    }

    /** 分词在事务外做，事务里只做删除 + 预编译批量插入，持锁时间压到毫秒级 */
    public static void put(Context c, Doc d) {
        try {
            String body = cap(d.body, BODY_CAP);
            String[] fields = { body, cap(d.title, 400), cap(d.url, 500), cap(d.meta, 1000) };
            List<Map.Entry<String, Integer>>[] tfs = new List[fields.length];
            String[] args = new String[4];
            for (int f = 0; f < fields.length; f++) {
                Map<String, Integer> tf = new HashMap<String, Integer>();
                for (String t : tokenize(fields[f])) {
                    Integer n = tf.get(t);
                    tf.put(t, n == null ? 1 : n + 1);
                }
                tfs[f] = new ArrayList<Map.Entry<String, Integer>>(tf.entrySet());
                args[f] = String.valueOf(f);
            }

            SQLiteDatabase s = db(c);
            s.beginTransaction();
            try {
                Cursor cur = s.rawQuery("SELECT id FROM docs WHERE url=?", new String[] { d.url });
                if (cur.moveToFirst()) {
                    long old = cur.getLong(0);
                    s.execSQL("DELETE FROM terms WHERE docid=" + old);
                    s.execSQL("DELETE FROM docs WHERE id=" + old);
                }
                cur.close();

                ContentValues v = new ContentValues();
                v.put("url", d.url);
                v.put("title", cap(d.title, 400));
                v.put("body", body);
                v.put("host", d.host == null ? "" : d.host);
                v.put("ts", System.currentTimeMillis());
                long id = s.insert("docs", null, v);
                if (id >= 0) {
                    SQLiteStatement ins = s.compileStatement(
                        "INSERT INTO terms(term,docid,field,tf) VALUES(?,?,?,?)");
                    try {
                        for (int f = 0; f < fields.length; f++) {
                            for (Map.Entry<String, Integer> e : tfs[f]) {
                                ins.bindString(1, e.getKey());
                                ins.bindLong(2, id);
                                ins.bindLong(3, f);
                                ins.bindLong(4, e.getValue());
                                ins.executeInsert();
                                ins.clearBindings();
                            }
                        }
                    } finally { ins.close(); }
                }
                s.setTransactionSuccessful();
            } finally { s.endTransaction(); }
        } catch (Throwable e) {
            // 入库失败绝不影响浏览和搜索
        }
    }
    private static String cap(String s, int n) { return s == null ? "" : (s.length() > n ? s.substring(0, n) : s); }

    /* ------------------------------ 检索 ------------------------------ */
    public static class Hit {
        public String title, url, snippet, host;
        public double score;
        public int ts;
    }
    public static class Result {
        public List<Hit> hits = new ArrayList<Hit>();
        public long ms;
        public int docs;
        public String note = "";
    }

    private static String placeholders(int n) {
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < n; i++) { if (i > 0) b.append(','); b.append('?'); }
        return b.toString();
    }

    /** 本地 BM25 检索，绝不向上抛异常；游标不携带正文，避免 OOM 卡退 */
    public static Result search(Context c, String q) {
        Result r = new Result();
        long t0 = System.currentTimeMillis();
        Cursor n = null, dfc = null, tc = null, dc = null;
        try {
            SQLiteDatabase s = db(c);
            Set<String> qs = new HashSet<String>(tokenize(q));
            List<String> terms = new ArrayList<String>(qs);
            if (terms.isEmpty()) { r.note = "没有可检索的词"; return r; }

            n = s.rawQuery("SELECT COUNT(*), COALESCE(AVG(LENGTH(body)),1) FROM docs", null);
            int N = 0; double avgdl = 1;
            if (n.moveToFirst()) { N = n.getInt(0); avgdl = Math.max(1, n.getDouble(1)); }
            n.close(); n = null;
            r.docs = N;
            if (N == 0) { r.note = "本地索引是空的"; return r; }

            String[] sel = terms.toArray(new String[0]);
            String ph = placeholders(sel.length);

            Map<String, Double> idf = new HashMap<String, Double>();
            dfc = s.rawQuery("SELECT term, COUNT(DISTINCT docid) FROM terms WHERE term IN (" + ph + ") GROUP BY term", sel);
            while (dfc.moveToNext()) {
                double df = dfc.getInt(1);
                idf.put(dfc.getString(0), Math.log(1 + (N - df + 0.5) / (df + 0.5)));
            }
            dfc.close(); dfc = null;

            // 关键：LENGTH(d.body) 由 SQL 算，游标不返回 120KB 正文
            tc = s.rawQuery(
                "SELECT t.docid, t.field, t.tf, t.term, LENGTH(d.body) "
              + "FROM terms t JOIN docs d ON d.id=t.docid "
              + "WHERE t.term IN (" + ph + ") LIMIT 20000", sel);
            Map<Long, Double> scores = new HashMap<Long, Double>();
            while (tc.moveToNext()) {
                Double idfv = idf.get(tc.getString(3));
                if (idfv == null) continue;
                int tf = tc.getInt(2), dl = Math.max(1, tc.getInt(4));
                int field = tc.getInt(1);
                if (field < 0 || field >= FW.length) continue;
                double norm = 1 - B + B * dl / avgdl;
                double part = idfv * (tf * (K1 + 1)) / (tf + K1 * norm) * FW[field];
                Long id = tc.getLong(0);
                Double old = scores.get(id);
                scores.put(id, old == null ? part : old + part);
            }
            tc.close(); tc = null;

            List<Object[]> ranked = new ArrayList<Object[]>();
            for (Map.Entry<Long, Double> e : scores.entrySet()) ranked.add(new Object[] { e.getKey(), e.getValue() });
            java.util.Collections.sort(ranked, new java.util.Comparator<Object[]>() {
                public int compare(Object[] a, Object[] b) { return Double.compare((Double) b[1], (Double) a[1]); }
            });

            String ql = q.toLowerCase(Locale.US).trim();
            int take = Math.min(20, ranked.size());
            for (int i = 0; i < take; i++) {
                long id = (Long) ranked.get(i)[0];
                double sc = (Double) ranked.get(i)[1];
                dc = s.rawQuery("SELECT url,title,body,host,ts FROM docs WHERE id=?",
                        new String[] { String.valueOf(id) });
                if (!dc.moveToFirst()) { dc.close(); dc = null; continue; }
                Hit hit = new Hit();
                hit.url = safeStr(dc, 0);
                String title = safeStr(dc, 1);
                hit.title = title.length() > 0 ? title : hit.url;
                String body = safeStr(dc, 2);
                hit.host = safeStr(dc, 3);
                hit.ts = dc.getInt(4);
                if (body.contains(ql) || hit.title.toLowerCase(Locale.US).contains(ql)) sc *= 1.45;
                hit.score = sc;
                hit.snippet = snippet(body, ql);
                r.hits.add(hit);
                dc.close(); dc = null;
            }
            java.util.Collections.sort(r.hits, new java.util.Comparator<Hit>() {
                public int compare(Hit a, Hit b) { return Double.compare(b.score, a.score); }
            });
            if (r.hits.isEmpty()) r.note = "本地索引里没有命中「" + q + "」";
        } catch (Throwable e) {
            r.hits.clear();
            r.note = "本地检索没跑通：" + shortMsg(e);
        } finally {
            if (n != null) try { n.close(); } catch (Throwable e) {}
            if (dfc != null) try { dfc.close(); } catch (Throwable e) {}
            if (tc != null) try { tc.close(); } catch (Throwable e) {}
            if (dc != null) try { dc.close(); } catch (Throwable e) {}
            r.ms = System.currentTimeMillis() - t0;
        }
        return r;
    }
    private static String safeStr(Cursor c, int i) {
        try { String s = c.getString(i); return s == null ? "" : s; }
        catch (Throwable e) { return ""; }
    }
    private static String shortMsg(Throwable e) {
        String m = e.getMessage();
        return m == null ? e.getClass().getSimpleName() : (m.length() > 60 ? m.substring(0, 60) : m);
    }

    /** 自己生成摘要：找首个命中位置开窗 */
    public static String snippet(String body, String q) {
        if (body == null || body.length() == 0) return "";
        String low = body.toLowerCase(Locale.US);
        int pos = -1;
        for (String t : tokenize(q)) {
            int p = low.indexOf(t);
            if (p >= 0 && (pos < 0 || p < pos)) pos = p;
        }
        if (pos < 0) pos = 0;
        int from = Math.max(0, pos - 60);
        int to = Math.min(body.length(), from + 220);
        if (from > to) return "";
        String s = body.substring(from, to).replaceAll("\\s+", " ").trim();
        if (from > 0) s = "…" + s;
        if (to < body.length()) s = s + "…";
        return s;
    }

    /* ---------------------- 给全网结果用的自研打分 ---------------------- */
    /** 不用任何外部排序服务：标题/URL/摘要命中加权 + 整串短语加成，自己算 */
    public static double rankWeb(String q, String title, String url, String snippet) {
        String ql = q == null ? "" : q.toLowerCase(Locale.US).trim();
        String t = (title == null ? "" : title).toLowerCase(Locale.US);
        String u = (url == null ? "" : url).toLowerCase(Locale.US);
        String s = (snippet == null ? "" : snippet).toLowerCase(Locale.US);
        double score = 0;
        int hits = 0;
        for (String w : new HashSet<String>(tokenize(q))) {
            if (t.contains(w)) { score += 4.0; hits++; }
            if (s.contains(w)) { score += 2.0; hits++; }
            if (u.contains(w)) { score += 1.2; hits++; }
        }
        if (ql.length() > 1) {
            if (t.contains(ql)) { score += 8; hits++; }
            if (s.contains(ql)) { score += 4; hits++; }
        }
        if (hits == 0) score = 0.5;
        // 首屏结果轻微加成，长 URL 轻微惩罚
        score += 1.0;
        if (u.length() > 160) score -= 1.5;
        if (score < 0) score = 0;
        return score;
    }

    /* ------------------------------ 管理 ------------------------------ */
    public static int count(Context c) {
        Cursor x = null;
        try {
            x = db(c).rawQuery("SELECT COUNT(*) FROM docs", null);
            int n = 0; if (x.moveToFirst()) n = x.getInt(0); return n;
        } catch (Throwable e) { return 0; }
        finally { if (x != null) try { x.close(); } catch (Throwable e) {} }
    }
    public static int termCount(Context c) {
        Cursor x = null;
        try {
            x = db(c).rawQuery("SELECT COUNT(*) FROM terms", null);
            int n = 0; if (x.moveToFirst()) n = x.getInt(0); return n;
        } catch (Throwable e) { return 0; }
        finally { if (x != null) try { x.close(); } catch (Throwable e) {} }
    }
    public static void clear(Context c) {
        try {
            SQLiteDatabase s = db(c);
            s.execSQL("DELETE FROM terms");
            s.execSQL("DELETE FROM docs");
        } catch (Throwable e) {}
    }
    public static List<String> hosts(Context c) {
        List<String> r = new ArrayList<String>();
        Cursor x = null;
        try {
            x = db(c).rawQuery("SELECT host, COUNT(*) FROM docs GROUP BY host ORDER BY COUNT(*) DESC LIMIT 20", null);
            while (x.moveToNext()) r.add(safeStr(x, 0) + "  ·  " + x.getInt(1) + " 页");
        } catch (Throwable e) {}
        finally { if (x != null) try { x.close(); } catch (Throwable e) {} }
        return r;
    }
}

