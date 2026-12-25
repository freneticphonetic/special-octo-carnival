package org.freneticresearch.carnival;

/** One model and one persistent voice per session. Calls are serialized by the activity's worker. */
final class NativeEngine implements AutoCloseable {
    static { System.loadLibrary("neutts"); System.loadLibrary("carnival"); }
    private long handle;
    NativeEngine(String backbone, String decoder, String data) { handle = open(backbone, decoder, data); }
    void voice(String path, String transcript, String language) { select(handle, path, transcript, language); }
    float[] speak(String text, String language, long seed) { return synthesize(handle, text, language, seed); }
    int cloneVoice(String encoder, float[] samples, int rate, String transcript, String language, String out) {
        return encode(handle, encoder, samples, rate, transcript, language, out);
    }
    public void close() { if (handle != 0) { destroy(handle); handle = 0; } }
    private static native long open(String backbone, String decoder, String data);
    private static native void select(long handle, String path, String transcript, String language);
    private static native float[] synthesize(long handle, String text, String language, long seed);
    private static native int encode(long handle, String encoder, float[] samples, int rate, String transcript, String language, String out);
    private static native void destroy(long handle);
}
