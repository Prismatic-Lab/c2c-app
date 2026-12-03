package com.sivr.c2c.engine;

import android.content.Context;
import android.media.AudioFormat;
import android.media.AudioRecord;
import android.media.MediaRecorder;
import android.os.Handler;
import android.os.Looper;
import android.os.Process;

import com.sivr.c2c.packs.PackManager;
import com.sivr.goya.engine.Native;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Pronunciation-test recognizer: tinyasr (Goya's libgoya.so in the APK) with the en-fa model + Silero VAD from the
 * engine-tinyasr-enfa pack, restricted to English. Every native call runs on one thread; the mic is read on its own
 * thread (16 kHz mono PCM16, 100 ms chunks). Recording stops on stop(), after 2 s of silence once speech was heard,
 * or after 15 s.
 */
public final class Asr {
    public interface Callback {
        void onLevel(float level);
        void onPartial(String text);
        /** Final text (may be empty); error null when it went fine ("mic-permission", "mic", "model-missing", "model-corrupt"). */
        void onResult(String text, String error);
    }

    private static Asr instance;
    public static synchronized Asr get(Context c) {
        if (instance == null) instance = new Asr(c.getApplicationContext());
        return instance;
    }

    private final Context ctx;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService asr = Executors.newSingleThreadExecutor();
    private long models;
    private String loadedVer;
    private volatile boolean recording;
    private volatile int generation;
    private final Object lock = new Object();
    private final List<short[]> pending = new ArrayList<>();
    private volatile long session;
    private final StringBuilder committed = new StringBuilder();
    private String partial = "";

    private Asr(Context c) { ctx = c; }

    public boolean available() {
        if (!Native.available()) return false;
        PackManager pm = PackManager.get(ctx);
        if (!pm.isInstalled(Packs.TINYASR)) return false;
        return modelFile() != null && new File(pm.dir(Packs.TINYASR), "silero_vad.onnx").exists();
    }

    private File modelFile() {
        File[] fs = PackManager.get(ctx).dir(Packs.TINYASR).listFiles();
        if (fs != null) for (File f : fs) if (f.getName().endsWith(".tzf")) return f;
        return null;
    }

    public boolean isRecording() { return recording; }

    private String loadOnAsr() {
        String v = PackManager.get(ctx).installedVersion(Packs.TINYASR);
        if (v == null || !available()) return "model-missing";
        if (models != 0 && v.equals(loadedVer)) return null;
        if (models != 0) { Native.free(models); models = 0; }
        try {
            int big = 0;
            try { big = Native.pinBigCores(); } catch (Throwable ignored) {}
            int threads = big > 0 ? Math.min(big, 4) : 2;
            models = Native.load(modelFile().getPath(), new File(PackManager.get(ctx).dir(Packs.TINYASR), "silero_vad.onnx").getPath(), threads);
            loadedVer = v;
            return null;
        } catch (Throwable t) {
            return "model-corrupt";
        }
    }

    /** Loads the model in the background so the first test starts quickly. */
    public void prepare() {
        if (!available()) return;
        asr.execute(new Runnable() { public void run() { loadOnAsr(); } });
    }

    public void start(final Callback cb) {
        if (recording) return;
        recording = true;
        final int gen = ++generation;
        synchronized (lock) { pending.clear(); }
        committed.setLength(0);
        partial = "";
        asr.execute(new Runnable() { public void run() {
            String err = loadOnAsr();
            if (err != null) { recording = false; post(cb, gen, null, err); return; }
            session = Native.sessionNew(models, "en", 0, false);
        }});
        new Thread(new Runnable() { public void run() { recordLoop(gen, cb); } }, "c2c-mic").start();
    }

    public void stop() { recording = false; }

    public void cancel() { generation++; recording = false; }

    private void recordLoop(final int gen, final Callback cb) {
        try { Process.setThreadPriority(Process.THREAD_PRIORITY_URGENT_AUDIO); } catch (Throwable ignored) {}
        int min = AudioRecord.getMinBufferSize(16000, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT);
        AudioRecord rec = null;
        String error = null;
        long startMs = System.currentTimeMillis(), lastVoice = 0;
        boolean heard = false;
        try {
            rec = new AudioRecord(MediaRecorder.AudioSource.VOICE_RECOGNITION, 16000, AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT, Math.max(min, 16000 * 2 * 2));
            if (rec.getState() != AudioRecord.STATE_INITIALIZED) throw new IllegalStateException("mic");
            rec.startRecording();
            while (recording && gen == generation) {
                short[] buf = new short[1600];
                int n = 0;
                while (n < buf.length && recording) {
                    int r = rec.read(buf, n, buf.length - n);
                    if (r < 0) throw new IllegalStateException("mic read " + r);
                    n += r;
                }
                if (n == 0) continue;
                double sum = 0;
                for (int i = 0; i < n; i++) sum += (double) buf[i] * buf[i];
                final float level = (float) Math.min(1.0, Math.sqrt(sum / n) / 6000.0);
                long now = System.currentTimeMillis();
                if (level > 0.08f) { heard = true; lastVoice = now; }
                main.post(new Runnable() { public void run() { if (gen == generation) cb.onLevel(level); } });
                if (n < buf.length) { short[] b2 = new short[n]; System.arraycopy(buf, 0, b2, 0, n); buf = b2; }
                synchronized (lock) { pending.add(buf); }
                asr.execute(new Runnable() { public void run() { drain(gen, cb); } });
                if (heard && now - lastVoice > 2000) break;
                if (now - startMs > 15000) break;
            }
        } catch (Throwable t) {
            error = (t instanceof SecurityException) ? "mic-permission" : "mic";
        } finally {
            if (rec != null) { try { rec.stop(); } catch (Throwable ignored) {} rec.release(); }
            recording = false;
        }
        final String err = error;
        asr.execute(new Runnable() { public void run() {
            long s = session;
            session = 0;
            if (s != 0) {
                drain(gen, cb, s);
                String fin = Native.finish(s);
                if (fin != null) parse(fin);
                Native.sessionFree(s);
            }
            String text = (committed.toString() + " " + partial).trim();
            post(cb, gen, text, err);
        }});
    }

    private void drain(int gen, Callback cb) { long s = session; if (s != 0) drain(gen, cb, s); }

    private void drain(final int gen, final Callback cb, long s) {
        short[] all;
        synchronized (lock) {
            if (pending.isEmpty()) return;
            int n = 0;
            for (short[] b : pending) n += b.length;
            all = new short[n];
            int o = 0;
            for (short[] b : pending) { System.arraycopy(b, 0, all, o, b.length); o += b.length; }
            pending.clear();
        }
        String ev = Native.push(s, all, all.length);
        if (ev != null && parse(ev)) {
            final String live = (committed.toString() + " " + partial).trim();
            main.post(new Runnable() { public void run() { if (gen == generation) cb.onPartial(live); } });
        }
    }

    /** Applies tinyasr events; returns true when the visible text changed. */
    private boolean parse(String json) {
        boolean changed = false;
        try {
            JSONArray arr = new JSONArray(json);
            for (int i = 0; i < arr.length(); i++) {
                JSONObject ev = arr.getJSONObject(i);
                String type = ev.optString("type");
                if (type.equals("commit")) {
                    String t = words(ev.optJSONArray("words"));
                    if (!t.isEmpty()) { if (committed.length() > 0) committed.append(' '); committed.append(t); }
                    partial = "";
                    changed = true;
                } else if (type.equals("partial")) {
                    String open = words(ev.optJSONArray("open")), tail = words(ev.optJSONArray("tail"));
                    partial = open.isEmpty() ? tail : tail.isEmpty() ? open : open + " " + tail;
                    changed = true;
                }
            }
        } catch (Exception ignored) {}
        return changed;
    }

    private static String words(JSONArray w) {
        if (w == null) return "";
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < w.length(); i++) {
            JSONObject o = w.optJSONObject(i);
            if (o == null) continue;
            String t = o.optString("text").trim();
            if (t.isEmpty()) continue;
            if (sb.length() > 0) sb.append(' ');
            sb.append(t);
        }
        return sb.toString();
    }

    private void post(final Callback cb, final int gen, final String text, final String err) {
        main.post(new Runnable() { public void run() { if (gen == generation) cb.onResult(text == null ? "" : text, err); } });
    }
}
