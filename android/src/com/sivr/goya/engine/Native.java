package com.sivr.goya.engine;

/**
 * JNI over tinyasr: Goya's libgoya.so (built from /workspace/work/goya/native, shipped inside the APK). The package and
 * class name must stay com.sivr.goya.engine.Native because the library's JNI symbols are Java_com_sivr_goya_engine_Native_*.
 * Not thread-safe per session; call everything from one thread.
 */
public final class Native {
    private static Throwable loadError;
    static {
        try { System.loadLibrary("goya"); } catch (Throwable t) { loadError = t; }
    }
    private Native() {}

    public static boolean available() { return loadError == null; }

    public static native int version();
    public static native int pinBigCores();
    /** Loads an uncompressed .tzf model + silero_vad.onnx; throws IOException with tinyasr's reason. */
    public static native long load(String asrPath, String vadPath, int threads) throws java.io.IOException;
    public static native void free(long models);
    public static native String langs(long models);
    public static native long sessionNew(long models, String langs, int beam, boolean lowCpu);
    public static native String push(long session, short[] pcm, int n);
    public static native String finish(long session);
    public static native void sessionFree(long session);
}
