package com.sivr.c2c.packs;

import android.content.Context;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;

import com.sivr.c2c.Net;
import com.sivr.c2c.Prefs;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedInputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.RandomAccessFile;
import java.net.HttpURLConnection;
import java.net.URL;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.zip.GZIPInputStream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/**
 * Downloads, verifies and installs packs under filesDir/packs/&lt;id&gt;/ (manifest.json = {id, version, sha256, kind, title_fa}).
 * Partial downloads live in filesDir/dl/&lt;id&gt;-&lt;version&gt;.part and resume with HTTP Range. Installed packs survive app
 * updates; nothing is re-downloaded unless missing/corrupt or the user taps "update".
 */
public final class PackManager {
    public interface Listener { void onPacksChanged(); }

    public static final class State {
        public static final int IDLE = 0, DOWNLOADING = 1, INSTALLING = 2, ERROR = 3;
        public int phase;
        public long done, total;
        public String error;
    }

    private static PackManager instance;
    public static synchronized PackManager get(Context c) {
        if (instance == null) instance = new PackManager(c.getApplicationContext());
        return instance;
    }

    private final Context ctx;
    private final File root, dl;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService pool = Executors.newFixedThreadPool(2);
    private final ExecutorService catalogExec = Executors.newSingleThreadExecutor();
    private final Map<String, State> states = new HashMap<>();
    private final Map<String, Boolean> cancel = new HashMap<>();
    private final List<Listener> listeners = new ArrayList<>();
    private Catalog catalog;
    private String catalogError;
    private boolean catalogLoading;

    private PackManager(Context c) {
        ctx = c;
        root = new File(c.getFilesDir(), "packs");
        dl = new File(c.getFilesDir(), "dl");
        root.mkdirs();
        dl.mkdirs();
        loadCachedCatalog();
    }

    // ------------------------------------------------------------------ listeners

    public void addListener(Listener l) { if (!listeners.contains(l)) listeners.add(l); }
    public void removeListener(Listener l) { listeners.remove(l); }
    private long lastNotify;
    private void notifyChanged() {
        main.post(new Runnable() { public void run() {
            for (Listener l : new ArrayList<>(listeners)) l.onPacksChanged();
        }});
    }

    // ------------------------------------------------------------------ catalog

    public Catalog catalog() { return catalog; }
    public String catalogError() { return catalogError; }
    public boolean catalogLoading() { return catalogLoading; }

    private void loadCachedCatalog() {
        File f = new File(ctx.getFilesDir(), "catalog.json");
        try {
            if (f.exists()) { catalog = new Catalog(readText(f)); return; }
        } catch (Exception ignored) {}
        try (InputStream in = ctx.getAssets().open("catalog.json")) {
            catalog = new Catalog(new String(Net.readAll(in), "UTF-8"));
        } catch (Exception ignored) {}
    }

    /** Fetches the catalog from the fixed URL; keeps the cached/bundled one on failure. */
    public void refreshCatalog() {
        if (catalogLoading) return;
        catalogLoading = true;
        notifyChanged();
        catalogExec.execute(new Runnable() { public void run() {
            try {
                String s = Net.getString(Catalog.URL + "?t=" + (System.currentTimeMillis() / 60000), null);
                Catalog c = new Catalog(s);
                writeText(new File(ctx.getFilesDir(), "catalog.json"), s);
                catalog = c;
                catalogError = null;
            } catch (Exception e) {
                catalogError = e.getMessage() == null ? e.toString() : e.getMessage();
            } finally {
                catalogLoading = false;
                notifyChanged();
            }
        }});
    }

    public Catalog.Entry entry(String id) { return catalog == null ? null : catalog.find(id); }

    // ------------------------------------------------------------------ installed packs

    public File dir(String id) { return new File(root, id); }

    public JSONObject manifest(String id) {
        File m = new File(dir(id), "manifest.json");
        if (!m.exists()) return null;
        try { return new JSONObject(readText(m)); } catch (Exception e) { return null; }
    }

    public boolean isInstalled(String id) { return manifest(id) != null; }

    public String installedVersion(String id) {
        JSONObject m = manifest(id);
        return m == null ? null : m.optString("version", "0");
    }

    public boolean hasUpdate(String id) {
        Catalog.Entry e = entry(id);
        String v = installedVersion(id);
        return e != null && v != null && !"local".equals(v) && Catalog.compare(e.version, v) > 0;
    }

    /** Ids of every installed pack (including ones imported from a file that the catalog does not list). */
    public List<String> installedIds() {
        List<String> out = new ArrayList<>();
        File[] fs = root.listFiles();
        if (fs != null) for (File f : fs) if (f.isDirectory() && new File(f, "manifest.json").exists()) out.add(f.getName());
        java.util.Collections.sort(out);
        return out;
    }

    public long installedSize(String id) { return du(dir(id)); }

    private static long du(File f) {
        if (f.isFile()) return f.length();
        long n = 0;
        File[] fs = f.listFiles();
        if (fs != null) for (File c : fs) n += du(c);
        return n;
    }

    public long partialBytes(String id) {
        Catalog.Entry e = entry(id);
        if (e == null) return 0;
        File p = partFile(e);
        return p.exists() ? p.length() : 0;
    }

    public synchronized State state(String id) {
        State s = states.get(id);
        if (s == null) { s = new State(); states.put(id, s); }
        return s;
    }

    public boolean busy(String id) {
        int p = state(id).phase;
        return p == State.DOWNLOADING || p == State.INSTALLING;
    }

    public void delete(final String id) {
        cancel(id);
        pool.execute(new Runnable() { public void run() {
            deleteTree(dir(id));
            Catalog.Entry e = entry(id);
            if (e != null) partFile(e).delete();
            synchronized (PackManager.this) { states.remove(id); }
            notifyChanged();
        }});
    }

    public void cancel(String id) {
        synchronized (this) { cancel.put(id, true); }
    }

    // ------------------------------------------------------------------ download

    private File partFile(Catalog.Entry e) { return new File(dl, e.id + "-" + e.version.replaceAll("[^A-Za-z0-9.]", "_") + ".part"); }

    public void download(final String id) {
        final Catalog.Entry e = entry(id);
        if (e == null || busy(id)) return;
        final State st = state(id);
        synchronized (this) {
            st.phase = State.DOWNLOADING; st.error = null; st.done = partFile(e).length(); st.total = e.size;
            cancel.put(id, false);
        }
        notifyChanged();
        pool.execute(new Runnable() { public void run() {
            try {
                File part = fetch(e, st);
                synchronized (PackManager.this) { st.phase = State.INSTALLING; }
                notifyChanged();
                if (!e.sha256.isEmpty()) {
                    String h = sha256(part);
                    if (!h.equalsIgnoreCase(e.sha256)) { part.delete(); throw new IOException("checksum mismatch"); }
                }
                String name = e.url.isEmpty() ? e.asset : Uri.parse(e.url).getLastPathSegment();
                install(e.id, part, name == null ? "" : name, e.version, e.sha256, e.kind, e.title);
                part.delete();
                synchronized (PackManager.this) { st.phase = State.IDLE; }
            } catch (Throwable t) {
                synchronized (PackManager.this) {
                    boolean cancelled = Boolean.TRUE.equals(cancel.get(id));
                    st.phase = cancelled ? State.IDLE : State.ERROR;
                    st.error = cancelled ? null : describe(t);
                }
            }
            notifyChanged();
        }});
    }

    private static String describe(Throwable t) {
        String m = t.getMessage();
        if (t instanceof java.net.UnknownHostException) return "اینترنت در دسترس نیست";
        if (t instanceof java.net.SocketTimeoutException) return "اتصال قطع شد (دوباره بزنید، ادامه می‌دهد)";
        if (m == null) return t.getClass().getSimpleName();
        if (m.contains("HTTP 401") || m.contains("HTTP 403")) return "دسترسی رد شد (توکن گیت‌هاب را بررسی کنید)";
        if (m.contains("HTTP 404")) return "فایل روی سرور پیدا نشد";
        if (m.contains("no-token")) return "برای این بسته توکن گیت‌هاب لازم است (تنظیمات)";
        if (m.contains("checksum")) return "فایل خراب دانلود شد؛ دوباره دانلود کنید";
        return m;
    }

    /** Resolves the download URL (+ headers for the first hop). */
    private String[] resolve(Catalog.Entry e) throws Exception {
        if (!e.isPrivate) return new String[]{e.url, null};
        String token = new Prefs(ctx).token();
        if (token.isEmpty()) throw new IOException("no-token");
        String repo = e.repo.isEmpty() ? "Prismatic-Lab/c2c-book" : e.repo;
        Map<String, String> h = new HashMap<>();
        h.put("Authorization", "Bearer " + token);
        h.put("Accept", "application/vnd.github+json");
        String api = "https://api.github.com/repos/" + repo + "/releases/tags/" + Uri.encode(e.tag);
        JSONObject rel = new JSONObject(Net.getString(api, h));
        JSONArray assets = rel.getJSONArray("assets");
        for (int i = 0; i < assets.length(); i++) {
            JSONObject a = assets.getJSONObject(i);
            if (a.optString("name").equals(e.asset)) return new String[]{a.getString("url"), token};
        }
        throw new IOException("HTTP 404 asset " + e.asset);
    }

    private File fetch(Catalog.Entry e, State st) throws Exception {
        File part = partFile(e);
        // drop stale partial files of other versions
        File[] old = dl.listFiles();
        if (old != null) for (File f : old) if (f.getName().startsWith(e.id + "-") && !f.equals(part)) f.delete();
        if (e.size > 0 && part.length() == e.size) return part;
        if (e.size > 0 && part.length() > e.size) part.delete();
        String[] r = resolve(e);
        String url = r[0], token = r[1];
        String firstHost = new URL(url).getHost();
        for (int attempt = 0; attempt < 2; attempt++) {
            long have = part.exists() ? part.length() : 0;
            String u = url;
            HttpURLConnection c = null;
            for (int hop = 0; hop < 8; hop++) {
                c = Net.open(u, null);
                c.setInstanceFollowRedirects(false);
                c.setReadTimeout(45000);
                if (token != null) {
                    c.setRequestProperty("Accept", "application/octet-stream");
                    // the token goes only to GitHub's API host; the redirect to the storage host carries none
                    if (new URL(u).getHost().equals(firstHost)) c.setRequestProperty("Authorization", "Bearer " + token);
                }
                if (have > 0) c.setRequestProperty("Range", "bytes=" + have + "-");
                int code = c.getResponseCode();
                if (code >= 300 && code < 400 && c.getHeaderField("Location") != null) {
                    u = new URL(new URL(u), c.getHeaderField("Location")).toString();
                    c.disconnect();
                    c = null;
                    continue;
                }
                break;
            }
            if (c == null) throw new IOException("too many redirects");
            int code = c.getResponseCode();
            if (code == 416) {          // already complete (or the server lost the file): restart once
                c.disconnect();
                if (e.size > 0 && part.length() == e.size) return part;
                part.delete();
                continue;
            }
            if (code != 200 && code != 206) { c.disconnect(); throw new IOException("HTTP " + code); }
            boolean append = code == 206 && have > 0;
            long len = c.getContentLength() >= 0 ? c.getContentLengthLong() : -1;
            synchronized (this) {
                st.done = append ? have : 0;
                st.total = len > 0 ? (append ? have + len : len) : e.size;
            }
            try (InputStream in = new BufferedInputStream(c.getInputStream(), 65536);
                 RandomAccessFile out = new RandomAccessFile(part, "rw")) {
                if (append) out.seek(have); else out.setLength(0);
                byte[] buf = new byte[65536];
                int n;
                while ((n = in.read(buf)) > 0) {
                    if (Boolean.TRUE.equals(cancel.get(e.id))) throw new IOException("cancelled");
                    out.write(buf, 0, n);
                    synchronized (this) { st.done += n; }
                    long now = System.currentTimeMillis();
                    if (now - lastNotify > 250) { lastNotify = now; notifyChanged(); }
                }
            } finally { c.disconnect(); }
            return part;
        }
        throw new IOException("download failed");
    }

    // ------------------------------------------------------------------ install

    /** Unpacks a .zip (or a single .gz / plain file) into packs/&lt;id&gt;/ and writes manifest.json. */
    private synchronized void install(String id, File file, String name, String version, String sha, String kind, String title) throws Exception {
        File tmp = new File(root, id + ".new");
        deleteTree(tmp);
        tmp.mkdirs();
        if (isZip(file)) unzip(file, tmp);
        else if (name.endsWith(".gz")) {
            try (InputStream in = new GZIPInputStream(new FileInputStream(file), 65536)) {
                copy(in, new File(tmp, name.substring(0, name.length() - 3)));
            }
        } else copy(new FileInputStream(file), new File(tmp, name.isEmpty() ? "data" : name));
        postProcess(tmp);
        JSONObject pj = null;
        File pf = new File(tmp, "pack.json");
        if (pf.exists()) try { pj = new JSONObject(readText(pf)); } catch (Exception ignored) {}
        JSONObject m = new JSONObject();
        m.put("id", id);
        m.put("version", version != null ? version : pj != null ? pj.optString("version", "local") : "local");
        m.put("sha256", sha == null ? "" : sha);
        String k = kind != null ? kind : pj != null ? pj.optString("kind", "") : "";
        if (k.isEmpty() && new File(tmp, "unit.json").exists()) k = "book";
        m.put("kind", k);
        if (title != null) m.put("title_fa", title);
        m.put("installed", System.currentTimeMillis());
        writeText(new File(tmp, "manifest.json"), m.toString());
        File dst = dir(id);
        File trash = new File(root, id + ".old");
        deleteTree(trash);
        if (dst.exists() && !dst.renameTo(trash)) deleteTree(dst);
        if (!tmp.renameTo(dst)) throw new IOException("rename failed");
        deleteTree(trash);
    }

    /** Engine packs may ship gzip'd files (en-fa.tzf.gz, silero_vad.onnx.gz): unpack them once at install. */
    private static void postProcess(File d) throws IOException {
        File[] fs = d.listFiles();
        if (fs == null) return;
        for (File f : fs) {
            if (f.isFile() && f.getName().endsWith(".gz")) {
                File out = new File(d, f.getName().substring(0, f.getName().length() - 3));
                try (InputStream in = new GZIPInputStream(new FileInputStream(f), 65536)) { copy(in, out); }
                f.delete();
            }
        }
    }

    private static boolean isZip(File f) throws IOException {
        try (InputStream in = new FileInputStream(f)) {
            byte[] b = new byte[4];
            return in.read(b) == 4 && b[0] == 'P' && b[1] == 'K';
        }
    }

    private static void unzip(File zip, File dest) throws IOException {
        String base = dest.getCanonicalPath() + File.separator;
        try (ZipInputStream z = new ZipInputStream(new BufferedInputStream(new FileInputStream(zip), 65536))) {
            ZipEntry en;
            while ((en = z.getNextEntry()) != null) {
                File out = new File(dest, en.getName());
                if (!out.getCanonicalPath().startsWith(base)) throw new IOException("bad zip entry " + en.getName());
                if (en.isDirectory()) { out.mkdirs(); continue; }
                out.getParentFile().mkdirs();
                try (OutputStream o = new FileOutputStream(out)) {
                    byte[] b = new byte[65536];
                    int n;
                    while ((n = z.read(b)) > 0) o.write(b, 0, n);
                }
            }
        }
        // a zip with a single top folder: lift its content to the pack root
        File[] fs = dest.listFiles();
        if (fs != null && fs.length == 1 && fs[0].isDirectory() && !new File(dest, "pack.json").exists()) {
            File top = fs[0];
            File[] inner = top.listFiles();
            if (inner != null) for (File f : inner) f.renameTo(new File(dest, f.getName()));
            top.delete();
        }
    }

    /** Debug/manual import: a pack .zip, a single unit .json, or a .gz from a content Uri. Returns the pack id. */
    public String importFrom(Uri uri, String displayName) throws Exception {
        File tmp = new File(dl, "import.tmp");
        try (InputStream in = ctx.getContentResolver().openInputStream(uri)) {
            if (in == null) throw new IOException("cannot open");
            copy(in, tmp);
        }
        try { return importFile(tmp, displayName); } finally { tmp.delete(); }
    }

    public String importStream(InputStream in, String displayName) throws Exception {
        File tmp = new File(dl, "import.tmp");
        copy(in, tmp);
        try { return importFile(tmp, displayName); } finally { tmp.delete(); }
    }

    private String importFile(File f, String displayName) throws Exception {
        String id = null, version = "local", kind = null;
        if (isZip(f)) {
            try (ZipInputStream z = new ZipInputStream(new FileInputStream(f))) {
                ZipEntry en;
                while ((en = z.getNextEntry()) != null) {
                    String n = en.getName();
                    if (n.endsWith("pack.json")) {
                        JSONObject pj = new JSONObject(new String(Net.readAll(z), "UTF-8"));
                        id = pj.optString("id", null);
                        version = pj.optString("version", "local");
                        kind = pj.optString("kind", null);
                    } else if (n.endsWith("unit.json") && id == null) {
                        JSONObject u = new JSONObject(new String(Net.readAll(z), "UTF-8"));
                        id = u.optString("id", null);
                        kind = "book";
                    }
                }
            }
            if (id == null) throw new IOException("pack.json / unit.json پیدا نشد");
            install(id, f, id + ".zip", version, "", kind, null);
        } else {
            JSONObject u = new JSONObject(readText(f));
            id = u.getString("id");
            File tmp = new File(dl, "unit.json");
            copy(new FileInputStream(f), tmp);
            install(id, tmp, "unit.json", "local", "", "book", null);
            tmp.delete();
        }
        notifyChanged();
        return id;
    }

    // ------------------------------------------------------------------ utils

    public static String sha256(File f) throws Exception {
        MessageDigest md = MessageDigest.getInstance("SHA-256");
        try (InputStream in = new FileInputStream(f)) {
            byte[] b = new byte[1 << 16];
            int n;
            while ((n = in.read(b)) > 0) md.update(b, 0, n);
        }
        StringBuilder sb = new StringBuilder();
        for (byte x : md.digest()) sb.append(String.format("%02x", x));
        return sb.toString();
    }

    static void copy(InputStream in, File out) throws IOException {
        try (InputStream i = in; OutputStream o = new FileOutputStream(out)) {
            byte[] b = new byte[65536];
            int n;
            while ((n = i.read(b)) > 0) o.write(b, 0, n);
        }
    }

    public static String readText(File f) throws IOException {
        try (InputStream in = new FileInputStream(f)) { return new String(Net.readAll(in), "UTF-8"); }
    }

    public static void writeText(File f, String s) throws IOException {
        File tmp = new File(f.getPath() + ".tmp");
        try (OutputStream o = new FileOutputStream(tmp)) { o.write(s.getBytes("UTF-8")); }
        if (!tmp.renameTo(f)) { f.delete(); if (!tmp.renameTo(f)) throw new IOException("rename " + f); }
    }

    static void deleteTree(File f) {
        if (!f.exists()) return;
        File[] fs = f.listFiles();
        if (fs != null) for (File c : fs) deleteTree(c);
        f.delete();
    }
}
