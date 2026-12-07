
package com.wanweiju.browser;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/**
 * 0.56 音乐仓库：歌单数据模型。纯 Java，不引 Android，JVM 可直接真跑。
 *
 * 三层结构，专门满足「同一首歌可以进多个仓库」：
 *   Repo  仓库 / 歌单
 *   Track 一首歌（本地文件路径唯一，仓库之间共享，不复制字节）
 *   Link  (repoId, trackId, order, addedAt) —— 同一 Track 可有多条 Link
 *
 * order 是每个仓库内部独立的升序序号；「导入顺序播放」= 按 order 升序。
 * deleteRepo / clearRepo 只删 Link，不动 Track 与本地文件，
 * 所以一首歌从某个仓库移除后，在别的仓库里仍然能播。
 */
public final class MusicRepo {
    public static final String WEB = "web", LOCAL = "local";

    public static class Repo {
        public long id;
        public String name = "";
        public long createdAt;
    }
    public static class Track {
        public long id;
        public String title = "", path = "", origin = LOCAL, sourceUrl = "";
        public long addedAt;
    }
    public static class Link {
        public long repoId, trackId;
        public int order;
        public long addedAt;
    }
    /** 列表行视图模型 */
    public static class Row {
        public long trackId;
        public String title = "", origin = LOCAL, sourceUrl = "", path = "";
        public int order;
        public long addedAt;
    }

    public final List<Repo> repos = new ArrayList<Repo>();
    public final List<Track> tracks = new ArrayList<Track>();
    public final List<Link> links = new ArrayList<Link>();
    private long nextId = 1;
    /* 0.56：批量本地导入 / 同一毫秒连续嗅探时 currentTimeMillis 会撞值，
       那样「按加入时间倒序看」就没有稳定顺序。用实例内单调时钟兜住。 */
    private long lastStamp = 0;
    private long stamp() {
        long n = System.currentTimeMillis();
        if (n <= lastStamp) n = lastStamp + 1;
        lastStamp = n;
        return n;
    }

    /** 首次启动给 4 个示例仓库，只是举例，随时可改名 / 删除 / 再建 */
    public static MusicRepo fresh() {
        MusicRepo d = new MusicRepo();
        String[] demo = { "好听的音乐", "学习资料", "英语听力", "跑步BGM" };
        for (int i = 0; i < demo.length; i++) d.addRepo(demo[i]);
        return d;
    }

    private long id() { return nextId++; }

    /* ------------------------------ 仓库 ------------------------------ */
    public long addRepo(String name) {
        String n = name == null ? "" : name.trim();
        if (n.length() == 0) return -1;
        Repo r = new Repo();
        r.id = id(); r.name = n; r.createdAt = stamp();
        repos.add(r);
        return r.id;
    }

    public boolean renameRepo(long repoId, String name) {
        String n = name == null ? "" : name.trim();
        Repo r = repoById(repoId);
        if (r == null || n.length() == 0) return false;
        r.name = n;
        return true;
    }

    /** 只删仓库与其 Link；Track 与本地文件保留，其它仓库不受影响 */
    public boolean deleteRepo(long repoId) {
        Repo r = repoById(repoId);
        if (r == null) return false;
        repos.remove(r);
        List<Link> kill = new ArrayList<Link>();
        for (Link l : links) if (l.repoId == repoId) kill.add(l);
        links.removeAll(kill);
        return true;
    }

    public boolean clearRepo(long repoId) {
        if (repoById(repoId) == null) return false;
        List<Link> kill = new ArrayList<Link>();
        for (Link l : links) if (l.repoId == repoId) kill.add(l);
        links.removeAll(kill);
        return true;
    }

    public Repo repoById(long id) {
        for (Repo r : repos) if (r.id == id) return r;
        return null;
    }
    public Track trackById(long id) {
        for (Track t : tracks) if (t.id == id) return t;
        return null;
    }

    /* ------------------------------ 曲目 ------------------------------ */
    private Track trackByPath(String path) {
        if (path == null) return null;
        for (Track t : tracks) if (path.equals(t.path)) return t;
        return null;
    }

    /**
     * 两条导入链路的共同终点：网页嗅探与本地选文件都只调这一个方法。
     * 同路径不重复建 Track，只在新仓库里补一条 Link（order 自动排到末尾）。
     */
    public long addTrack(long repoId, String title, String path, String origin, String sourceUrl) {
        if (repoById(repoId) == null || path == null || path.length() == 0) return -1;
        Track t = trackByPath(path);
        if (t == null) {
            t = new Track();
            t.id = id();
            t.title = (title == null || title.trim().length() == 0) ? basename(path) : title.trim();
            t.path = path;
            t.origin = WEB.equals(origin) ? WEB : LOCAL;
            t.sourceUrl = sourceUrl == null ? "" : sourceUrl;
            t.addedAt = stamp();
            tracks.add(t);
        }
        return linkTrack(repoId, t.id);
    }

    /** 把已有曲目再挂进另一个仓库（同一首歌进多个仓库） */
    public long linkTrack(long repoId, long trackId) {
        if (repoById(repoId) == null || trackById(trackId) == null) return -1;
        for (Link l : links) if (l.repoId == repoId && l.trackId == trackId) return trackId;
        Link l = new Link();
        l.repoId = repoId; l.trackId = trackId;
        l.order = maxOrder(repoId) + 1;
        l.addedAt = stamp();
        links.add(l);
        return trackId;
    }

    public boolean unlink(long repoId, long trackId) {
        for (int i = 0; i < links.size(); i++) {
            Link l = links.get(i);
            if (l.repoId == repoId && l.trackId == trackId) {
                links.remove(i);
                compact(repoId);
                return true;
            }
        }
        return false;
    }

    private int maxOrder(long repoId) {
        int m = -1;
        for (Link l : links) if (l.repoId == repoId && l.order > m) m = l.order;
        return m;
    }

    /** 长按拖动后把 order 重排成 0..n-1，不留空洞 */
    public boolean reorder(long repoId, long trackId, int newPos) {
        List<Link> ls = orderedLinks(repoId);
        int from = -1;
        for (int i = 0; i < ls.size(); i++) if (ls.get(i).trackId == trackId) { from = i; break; }
        if (from < 0 || ls.isEmpty()) return false;
        int to = Math.max(0, Math.min(newPos, ls.size() - 1));
        if (to == from) return false;
        Link moved = ls.remove(from);
        ls.add(to, moved);
        for (int i = 0; i < ls.size(); i++) ls.get(i).order = i;
        return true;
    }

    private void compact(long repoId) {
        List<Link> ls = orderedLinks(repoId);
        for (int i = 0; i < ls.size(); i++) ls.get(i).order = i;
    }

    private List<Link> orderedLinks(long repoId) {
        List<Link> ls = new ArrayList<Link>();
        for (Link l : links) if (l.repoId == repoId) ls.add(l);
        Collections.sort(ls, new Comparator<Link>() {
            public int compare(Link a, Link b) {
                if (a.order != b.order) return a.order < b.order ? -1 : 1;
                return a.addedAt < b.addedAt ? -1 : (a.addedAt == b.addedAt ? 0 : 1);
            }
        });
        return ls;
    }

    /** byAddedDesc=false → 导入顺序（order 升序）；true → 加入时间倒序 */
    public List<Row> rows(long repoId, String query, boolean byAddedDesc) {
        List<Row> out = new ArrayList<Row>();
        String q = query == null ? "" : query.trim().toLowerCase(Locale.US);
        for (Link l : links) {
            if (l.repoId != repoId) continue;
            Track t = trackById(l.trackId);
            if (t == null) continue;
            if (q.length() > 0 && !t.title.toLowerCase(Locale.US).contains(q)) continue;
            Row r = new Row();
            r.trackId = t.id; r.title = t.title; r.origin = t.origin;
            r.sourceUrl = t.sourceUrl; r.path = t.path;
            r.order = l.order; r.addedAt = l.addedAt;
            out.add(r);
        }
        final boolean desc = byAddedDesc;
        Collections.sort(out, new Comparator<Row>() {
            public int compare(Row a, Row b) {
                if (desc) return a.addedAt > b.addedAt ? -1 : (a.addedAt == b.addedAt ? 0 : 1);
                if (a.order != b.order) return a.order < b.order ? -1 : 1;
                return a.addedAt < b.addedAt ? -1 : (a.addedAt == b.addedAt ? 0 : 1);
            }
        });
        return out;
    }

    /** 「从曲库添加」：列出还没进当前仓库的曲目 */
    public List<Track> otherTracks(long repoId) {
        List<Track> out = new ArrayList<Track>();
        for (Track t : tracks) {
            boolean in = false;
            for (Link l : links) if (l.repoId == repoId && l.trackId == t.id) { in = true; break; }
            if (!in) out.add(t);
        }
        return out;
    }

    public static String badge(String origin) { return WEB.equals(origin) ? "网页" : "本地"; }
    public static String basename(String path) {
        if (path == null) return "";
        int i = Math.max(path.lastIndexOf('/'), path.lastIndexOf('\\'));
        return i < 0 ? path : path.substring(i + 1);
    }

    /* ------------------------------ 持久化 ------------------------------ */
    /** 简单行格式，字段用 TAB，内容转义；不用第三方 JSON 库，JVM 可真跑 */
    public String serialize() {
        StringBuilder b = new StringBuilder();
        b.append("MWJ_MUSIC_1\n");
        b.append("N\t").append(nextId).append('\n');
        for (Repo r : repos)
            b.append("R\t").append(r.id).append('\t').append(esc(r.name)).append('\t').append(r.createdAt).append('\n');
        for (Track t : tracks)
            b.append("T\t").append(t.id).append('\t').append(esc(t.title)).append('\t')
             .append(esc(t.path)).append('\t').append(esc(t.origin)).append('\t')
             .append(esc(t.sourceUrl)).append('\t').append(t.addedAt).append('\n');
        for (Link l : links)
            b.append("L\t").append(l.repoId).append('\t').append(l.trackId).append('\t')
             .append(l.order).append('\t').append(l.addedAt).append('\n');
        return b.toString();
    }

    public static MusicRepo parse(String s) {
        MusicRepo d = new MusicRepo();
        if (s == null || !s.startsWith("MWJ_MUSIC_1")) return freshOrEmpty(s, d);
        String[] lines = s.split("\n");
        for (String line : lines) {
            String[] f = line.split("\t", -1);
            if (f.length == 0) continue;
            try {
                if (f[0].equals("N") && f.length > 1) { d.nextId = Long.parseLong(f[1]); }
                else if (f[0].equals("R") && f.length >= 4) {
                    Repo r = new Repo(); r.id = Long.parseLong(f[1]);
                    r.name = unesc(f[2]); r.createdAt = Long.parseLong(f[3]); d.repos.add(r);
                } else if (f[0].equals("T") && f.length >= 7) {
                    Track t = new Track(); t.id = Long.parseLong(f[1]);
                    t.title = unesc(f[2]); t.path = unesc(f[3]); t.origin = unesc(f[4]);
                    t.sourceUrl = unesc(f[5]); t.addedAt = Long.parseLong(f[6]); d.tracks.add(t);
                } else if (f[0].equals("L") && f.length >= 5) {
                    Link l = new Link(); l.repoId = Long.parseLong(f[1]);
                    l.trackId = Long.parseLong(f[2]); l.order = Integer.parseInt(f[3]);
                    l.addedAt = Long.parseLong(f[4]); d.links.add(l);
                }
            } catch (Throwable ignore) { /* 坏行跳过，不让整份库打不开 */ }
        }
        if (d.nextId < 1) d.nextId = 1;
        // 丢弃指向已不存在对象的 Link，避免列表出空行
        List<Link> bad = new ArrayList<Link>();
        for (Link l : d.links)
            if (d.repoById(l.repoId) == null || d.trackById(l.trackId) == null) bad.add(l);
        d.links.removeAll(bad);
        return d;
    }

    private static MusicRepo freshOrEmpty(String s, MusicRepo d) {
        if (s == null || s.trim().length() == 0) return fresh();
        return d;   // 老格式：不猜、不硬解，给空库由调用方重建
    }

    private static String esc(String s) {
        if (s == null) return "";
        return s.replace("\\", "\\\\").replace("\t", "\\t")
                .replace("\n", "\\n").replace("\r", "\\r");
    }
    private static String unesc(String s) {
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '\\' && i + 1 < s.length()) {
                char n = s.charAt(++i);
                if (n == 't') b.append('\t');
                else if (n == 'n') b.append('\n');
                else if (n == 'r') b.append('\r');
                else b.append(n);
            } else b.append(c);
        }
        return b.toString();
    }
}

