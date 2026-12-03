package com.sivr.pdftranslator.engine;

import java.io.File;
import java.nio.charset.Charset;
import java.util.ArrayList;
import java.util.List;

/**
 * Bergamot (Marian int8) JNI wrapper. Same class/package as in PDF Translator, because libbergamot_jni.so exports
 * Java_com_sivr_pdftranslator_engine_Bergamot_*. In this app the .so is not inside the APK: it ships in the
 * engine-bergamot-enfa pack and is loaded with System.load from the pack folder.
 */
public final class Bergamot {
    private static final Charset UTF8 = Charset.forName("UTF-8");
    private static String loadedPath;

    public static synchronized void loadLibrary(String path) {
        if (loadedPath != null) return;
        System.load(path);
        loadedPath = path;
    }

    private static native long nativeCreate(byte[] yamlConfig, int threads);
    private static native byte[][] nativeTranslate(long handle, byte[][] texts);
    private static native void nativeDestroy(long handle);

    private long handle;

    /** modelDir holds model.&lt;pair&gt;.intgemm.alphas.bin, lex.50.50.&lt;pair&gt;.s2t.bin, vocab.&lt;pair&gt;.spm. */
    public Bergamot(File modelDir, String libPath, int threads) {
        loadLibrary(libPath);
        handle = nativeCreate(config(modelDir).getBytes(UTF8), threads);
        if (handle == 0) throw new IllegalStateException("bergamot init failed");
    }

    /** Finds the model files by pattern (the pack may name the lex file lex.50.50.enfa or lex.enfa). */
    static String config(File dir) {
        File tpl = new File(dir, "config.template.yml");
        if (tpl.exists()) {
            try (java.io.InputStream in = new java.io.FileInputStream(tpl)) {
                java.io.ByteArrayOutputStream o = new java.io.ByteArrayOutputStream();
                byte[] b = new byte[8192]; int n;
                while ((n = in.read(b)) > 0) o.write(b, 0, n);
                return new String(o.toByteArray(), UTF8).replace("{DIR}", dir.getAbsolutePath());
            } catch (java.io.IOException ignored) {}
        }
        String model = null, lex = null, vocab = null, srcVocab = null, trgVocab = null;
        File[] fs = dir.listFiles();
        if (fs != null) for (File f : fs) {
            String n = f.getName();
            if (n.startsWith("model.") && n.endsWith(".bin")) model = f.getAbsolutePath();
            else if (n.startsWith("lex.") && n.endsWith(".bin")) lex = f.getAbsolutePath();
            else if (n.startsWith("srcvocab.") && n.endsWith(".spm")) srcVocab = f.getAbsolutePath();
            else if (n.startsWith("trgvocab.") && n.endsWith(".spm")) trgVocab = f.getAbsolutePath();
            else if (n.startsWith("vocab.") && n.endsWith(".spm")) vocab = f.getAbsolutePath();
        }
        if (model == null || (vocab == null && srcVocab == null)) throw new IllegalStateException("model files missing");
        String sv = srcVocab != null ? srcVocab : vocab, tv = trgVocab != null ? trgVocab : vocab;
        boolean alphas = model.contains("alphas");
        // Same decoding settings Firefox uses for its int8 "alphas" models.
        return "models:\n  - " + model + "\n"
                + "vocabs:\n  - " + sv + "\n  - " + tv + "\n"
                + (lex != null ? "shortlist:\n  - " + lex + "\n  - false\n" : "")
                + "beam-size: 1\nnormalize: 1.0\nword-penalty: 0\nmax-length-break: 128\nmini-batch-words: 1024\n"
                + "workspace: 128\nmax-length-factor: 2.0\nskip-cost: true\ncpu-threads: 0\nquiet: true\n"
                + "quiet-translation: true\ngemm-precision: " + (alphas ? "int8shiftAlphaAll" : "int8shiftAll") + "\nalignment: soft\n";
    }

    public synchronized List<String> translate(List<String> texts) {
        if (handle == 0) throw new IllegalStateException("closed");
        byte[][] in = new byte[texts.size()][];
        for (int i = 0; i < in.length; i++) in[i] = texts.get(i).getBytes(UTF8);
        byte[][] out = nativeTranslate(handle, in);
        List<String> res = new ArrayList<>(out.length);
        for (byte[] b : out) res.add(b == null ? null : new String(b, UTF8));
        return res;
    }

    public synchronized void close() {
        if (handle != 0) { nativeDestroy(handle); handle = 0; }
    }
}
