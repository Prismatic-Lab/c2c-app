package com.sivr.c2c.engine;

import android.content.Context;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.speech.tts.TextToSpeech;
import android.speech.tts.UtteranceProgressListener;

import com.sivr.c2c.Prefs;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Android TextToSpeech in en-US. One owner at a time receives the utterance callbacks (on the main thread). */
public final class Tts {
    public interface Owner {
        void onUtteranceStart(String id);
        void onUtteranceDone(String id);
        void onUtteranceError(String id);
    }

    private static Tts instance;
    public static synchronized Tts get(Context c) {
        if (instance == null) instance = new Tts(c.getApplicationContext());
        return instance;
    }

    private final Context ctx;
    private final Handler main = new Handler(Looper.getMainLooper());
    private TextToSpeech tts;
    private boolean ready, failed;
    private Owner owner;
    private final List<Runnable> pending = new ArrayList<>();

    private Tts(Context c) { ctx = c; init(); }

    private void init() {
        tts = new TextToSpeech(ctx, new TextToSpeech.OnInitListener() {
            public void onInit(int status) {
                if (status == TextToSpeech.SUCCESS) {
                    int r = tts.setLanguage(Locale.US);
                    if (r == TextToSpeech.LANG_MISSING_DATA || r == TextToSpeech.LANG_NOT_SUPPORTED) tts.setLanguage(Locale.ENGLISH);
                    ready = true;
                    tts.setOnUtteranceProgressListener(new UtteranceProgressListener() {
                        @Override public void onStart(final String id) { post(id, 0); }
                        @Override public void onDone(final String id) { post(id, 1); }
                        @Override public void onError(final String id) { post(id, 2); }
                        @Override public void onStop(String id, boolean interrupted) { }
                    });
                    for (Runnable r2 : pending) r2.run();
                } else failed = true;
                pending.clear();
            }
        });
    }

    private void post(final String id, final int what) {
        main.post(new Runnable() { public void run() {
            Owner o = owner;
            if (o == null) return;
            if (what == 0) o.onUtteranceStart(id); else if (what == 1) o.onUtteranceDone(id); else o.onUtteranceError(id);
        }});
    }

    public boolean failed() { return failed; }

    /** Speaks one text (flushes anything queued). */
    public void speak(final String text, final String id, final Owner o) {
        Runnable r = new Runnable() { public void run() {
            owner = o;
            tts.setSpeechRate(new Prefs(ctx).ttsRate());
            Bundle b = new Bundle();
            tts.speak(text, TextToSpeech.QUEUE_FLUSH, b, id);
        }};
        if (ready) r.run(); else if (!failed) pending.add(r);
    }

    /** Queues texts with ids (read-aloud). */
    public void speakQueue(final List<String> texts, final List<String> ids, final Owner o) {
        Runnable r = new Runnable() { public void run() {
            owner = o;
            tts.setSpeechRate(new Prefs(ctx).ttsRate());
            for (int i = 0; i < texts.size(); i++)
                tts.speak(texts.get(i), i == 0 ? TextToSpeech.QUEUE_FLUSH : TextToSpeech.QUEUE_ADD, new Bundle(), ids.get(i));
        }};
        if (ready) r.run(); else if (!failed) pending.add(r);
    }

    public void stop() {
        owner = null;
        if (ready) tts.stop();
        pending.clear();
    }

    public void stopIfOwner(Owner o) { if (owner == o) stop(); }
}
