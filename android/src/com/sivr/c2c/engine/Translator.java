package com.sivr.c2c.engine;

import android.content.Context;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;

import com.sivr.c2c.Net;
import com.sivr.c2c.packs.PackManager;
import com.sivr.pdftranslator.engine.Bergamot;

import org.json.JSONArray;

import java.io.File;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** English -> Persian sentence translation: offline Bergamot (pack) or online Google gtx. Results cached in memory. */
public final class Translator {
    public interface Callback { void done(String fa, String error); }

    private static Translator instance;
    public static synchronized Translator get(Context c) {
        if (instance == null) instance = new Translator(c.getApplicationContext());
        return instance;
    }

    private final Context ctx;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService offline = Executors.newSingleThreadExecutor();
    private final ExecutorService online = Executors.newFixedThreadPool(2);
    private Bergamot bergamot;
    private String bergamotVersion;
    private final Map<String, String> cache = Collections.synchronizedMap(new LinkedHashMap<String, String>(64, 0.75f, true) {
        @Override protected boolean removeEldestEntry(Map.Entry<String, String> e) { return size() > 300; }
    });

    private Translator(Context c) { ctx = c; }

    public boolean offlineAvailable() {
        PackManager pm = PackManager.get(ctx);
        return pm.isInstalled(Packs.BERGAMOT) && new File(pm.dir(Packs.BERGAMOT), "libbergamot_jni.so").exists();
    }

    public void translate(final String en, final boolean useOnline, final Callback cb) {
        final String key = (useOnline ? "on:" : "off:") + en;
        String hit = cache.get(key);
        if (hit != null) { cb.done(hit, null); return; }
        (useOnline ? online : offline).execute(new Runnable() { public void run() {
            String res = null, err = null;
            try {
                res = useOnline ? google(en) : local(en);
                if (res != null) cache.put(key, res);
            } catch (Throwable t) {
                err = useOnline ? "ترجمهٔ آنلاین ممکن نشد (اینترنت؟)" : t.getMessage() != null && t.getMessage().startsWith("pack")
                        ? "بستهٔ ترجمهٔ آفلاین نصب نیست (بسته‌ها)" : "ترجمهٔ آفلاین خطا داد: " + t;
            }
            final String r = res, e = err;
            main.post(new Runnable() { public void run() { cb.done(r, e); } });
        }});
    }

    private String local(String en) throws Exception {
        PackManager pm = PackManager.get(ctx);
        if (!offlineAvailable()) throw new IllegalStateException("pack");
        String v = pm.installedVersion(Packs.BERGAMOT);
        if (bergamot == null || !v.equals(bergamotVersion)) {
            if (bergamot != null) bergamot.close();
            File d = pm.dir(Packs.BERGAMOT);
            bergamot = new Bergamot(d, new File(d, "libbergamot_jni.so").getAbsolutePath(), 2);
            bergamotVersion = v;
        }
        String out = bergamot.translate(Collections.singletonList(en)).get(0);
        if (out == null) throw new IllegalStateException("empty");
        return out.trim();
    }

    /** Frees the offline model (e.g. when the pack is deleted or updated). */
    public void release() {
        offline.execute(new Runnable() { public void run() {
            if (bergamot != null) { bergamot.close(); bergamot = null; bergamotVersion = null; }
        }});
    }

    static String google(String en) throws Exception {
        String url = "https://translate.googleapis.com/translate_a/single?client=gtx&sl=en&tl=fa&dt=t&q=" + Uri.encode(en);
        JSONArray a = new JSONArray(Net.getString(url, null));
        JSONArray parts = a.getJSONArray(0);
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < parts.length(); i++) {
            JSONArray p = parts.optJSONArray(i);
            if (p != null && !p.isNull(0)) sb.append(p.optString(0));
        }
        return sb.toString().trim();
    }
}
