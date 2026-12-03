package com.sivr.c2c.exam;

import android.content.Context;
import android.content.SharedPreferences;
import android.net.Uri;

import com.sivr.c2c.Net;
import com.sivr.c2c.packs.PackManager;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedInputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/**
 * Imported HTML exams: filesDir/exams/&lt;id&gt;/ holds the site (index.html + assets) and meta.json {id,title,imported};
 * results in filesDir/exam-results/&lt;id&gt;.json (array of {time,score,max,answers}); saved state in prefs "exams".
 */
public final class ExamStore {
    public static final class Exam {
        public String id, title;
        public long imported;
        public File dir;
    }

    private final Context ctx;
    private final File root, results;
    private final SharedPreferences state;

    public ExamStore(Context c) {
        ctx = c.getApplicationContext();
        root = new File(ctx.getFilesDir(), "exams");
        results = new File(ctx.getFilesDir(), "exam-results");
        root.mkdirs();
        results.mkdirs();
        state = ctx.getSharedPreferences("exams", Context.MODE_PRIVATE);
    }

    public List<Exam> list() {
        List<Exam> out = new ArrayList<>();
        File[] fs = root.listFiles();
        if (fs != null) for (File d : fs) {
            Exam e = get(d.getName());
            if (e != null) out.add(e);
        }
        java.util.Collections.sort(out, (a, b) -> Long.compare(b.imported, a.imported));
        return out;
    }

    public Exam get(String id) {
        File d = new File(root, id);
        File m = new File(d, ".c2c-meta.json");
        if (!m.exists()) return null;
        try {
            JSONObject o = new JSONObject(PackManager.readText(m));
            Exam e = new Exam();
            e.id = id;
            e.title = o.optString("title", id);
            e.imported = o.optLong("imported");
            e.dir = d;
            return e;
        } catch (Exception ex) { return null; }
    }

    public void delete(String id) {
        deleteTree(new File(root, id));
        new File(results, id + ".json").delete();
        state.edit().remove(id).apply();
    }

    public String importUri(Uri uri, String name) throws Exception {
        try (InputStream in = ctx.getContentResolver().openInputStream(uri)) {
            if (in == null) throw new IOException("cannot open");
            return importStream(in, name);
        }
    }

    /** Imports a single .html or a .zip containing index.html (+ assets). Returns the new exam id. */
    public String importStream(InputStream in, String name) throws Exception {
        String id = "x" + Long.toString(System.currentTimeMillis(), 36);
        File d = new File(root, id);
        File tmp = new File(root, id + ".tmp");
        d.mkdirs();
        try {
            try (OutputStream o = new FileOutputStream(tmp)) {
                byte[] b = new byte[65536];
                int n;
                while ((n = in.read(b)) > 0) o.write(b, 0, n);
            }
            boolean zip;
            try (InputStream i = new FileInputStream(tmp)) { byte[] h = new byte[2]; zip = i.read(h) == 2 && h[0] == 'P' && h[1] == 'K'; }
            if (zip) unzip(tmp, d);
            else if (!tmp.renameTo(new File(d, "index.html"))) throw new IOException("rename");
            File index = findIndex(d);
            if (index == null) throw new IOException("index.html پیدا نشد");
            if (!index.getParentFile().equals(d)) {  // lift a single top folder
                File top = index.getParentFile();
                File[] fs = top.listFiles();
                if (fs != null) for (File f : fs) f.renameTo(new File(d, f.getName()));
                top.delete();
            }
            String html = PackManager.readText(new File(d, "index.html"));
            String title = null;
            Matcher m = Pattern.compile("<title>([^<]{1,120})</title>", Pattern.CASE_INSENSITIVE).matcher(html);
            if (m.find()) title = m.group(1).trim();
            if (title == null || title.isEmpty()) title = name == null ? "آزمون" : name.replaceAll("\\.(html?|zip)$", "");
            JSONObject meta = new JSONObject();
            meta.put("id", id);
            meta.put("title", title);
            meta.put("imported", System.currentTimeMillis());
            PackManager.writeText(new File(d, ".c2c-meta.json"), meta.toString());
            return id;
        } catch (Exception e) {
            deleteTree(d);
            throw e;
        } finally {
            tmp.delete();
        }
    }

    private static File findIndex(File d) {
        File f = new File(d, "index.html");
        if (f.exists()) return f;
        File[] fs = d.listFiles();
        if (fs != null) {
            for (File c : fs) if (c.isDirectory() && new File(c, "index.html").exists()) return new File(c, "index.html");
            List<File> htmls = new ArrayList<>();
            for (File c : fs) if (c.isFile() && c.getName().toLowerCase().matches(".*\\.html?$")) htmls.add(c);
            if (htmls.size() == 1) { File t = new File(d, "index.html"); htmls.get(0).renameTo(t); return t; }
        }
        return null;
    }

    private static void unzip(File zip, File dest) throws IOException {
        String base = dest.getCanonicalPath() + File.separator;
        try (ZipInputStream z = new ZipInputStream(new BufferedInputStream(new FileInputStream(zip)))) {
            ZipEntry en;
            while ((en = z.getNextEntry()) != null) {
                File out = new File(dest, en.getName());
                if (!out.getCanonicalPath().startsWith(base)) throw new IOException("bad zip entry");
                if (en.isDirectory()) { out.mkdirs(); continue; }
                out.getParentFile().mkdirs();
                try (OutputStream o = new FileOutputStream(out)) {
                    byte[] b = new byte[65536];
                    int n;
                    while ((n = z.read(b)) > 0) o.write(b, 0, n);
                }
            }
        }
    }

    // ------------------------------------------------------------------ results / state

    public JSONArray results(String id) {
        File f = new File(results, id + ".json");
        try { return f.exists() ? new JSONArray(PackManager.readText(f)) : new JSONArray(); } catch (Exception e) { return new JSONArray(); }
    }

    public void addResult(String id, JSONObject r) throws Exception {
        JSONArray a = results(id);
        a.put(r);
        PackManager.writeText(new File(results, id + ".json"), a.toString());
    }

    public String loadState(String id) { return state.getString(id, null); }
    public void saveState(String id, String s) { state.edit().putString(id, s).apply(); }

    static void deleteTree(File f) {
        File[] fs = f.listFiles();
        if (fs != null) for (File c : fs) deleteTree(c);
        f.delete();
    }

    static byte[] read(File f) throws IOException {
        try (InputStream in = new FileInputStream(f)) { return Net.readAll(in); }
    }
}
