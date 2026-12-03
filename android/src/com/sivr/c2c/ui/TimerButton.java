package com.sivr.c2c.ui;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.HapticFeedbackConstants;
import android.view.View;

import com.google.android.material.button.MaterialButton;
import com.sivr.c2c.Lang;
import com.sivr.c2c.R;
import com.sivr.c2c.Ui;

/**
 * Countdown (exercise time_limit / timed_seconds) or stopwatch (timed reading; reports reading speed when words > 0).
 */
public final class TimerButton {
    public static MaterialButton countdown(final Context c, final int seconds) {
        final MaterialButton b = Ui.button(c, label(seconds), R.drawable.ms_update, Ui.TONAL);
        final Handler h = new Handler(Looper.getMainLooper());
        final long[] end = {0};
        final Runnable tick = new Runnable() { public void run() {
            long left = (end[0] - SystemClock.elapsedRealtime() + 999) / 1000;
            if (left <= 0) {
                end[0] = 0;
                b.setText("وقت تمام شد · " + label(seconds));
                b.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
                return;
            }
            b.setText("مانده: " + Lang.num(left) + " ثانیه");
            h.postDelayed(this, 250);
        }};
        b.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
            h.removeCallbacks(tick);
            if (end[0] != 0) { end[0] = 0; b.setText(label(seconds)); return; }
            end[0] = SystemClock.elapsedRealtime() + seconds * 1000L;
            tick.run();
        }});
        return b;
    }

    static String label(int s) { return "زمان‌سنج " + Lang.num(s) + " ثانیه"; }

    public static MaterialButton stopwatch(final Context c, final int words) {
        final MaterialButton b = Ui.button(c, "زمان‌سنج", R.drawable.ms_update, Ui.TEXT);
        final Handler h = new Handler(Looper.getMainLooper());
        final long[] start = {0};
        final Runnable tick = new Runnable() { public void run() {
            b.setText(fmt(SystemClock.elapsedRealtime() - start[0]) + " · توقف");
            h.postDelayed(this, 500);
        }};
        b.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
            if (start[0] == 0) { start[0] = SystemClock.elapsedRealtime(); tick.run(); return; }
            h.removeCallbacks(tick);
            long ms = SystemClock.elapsedRealtime() - start[0];
            start[0] = 0;
            String s = "زمان: " + fmt(ms);
            if (words > 0 && ms > 5000) s += " · " + Lang.num(Math.round(words * 60000.0 / ms)) + " واژه در دقیقه";
            b.setText(s);
        }});
        return b;
    }

    static String fmt(long ms) {
        long s = ms / 1000;
        return Lang.digits(String.format(java.util.Locale.US, "%d:%02d", s / 60, s % 60));
    }

    private TimerButton() {}
}
