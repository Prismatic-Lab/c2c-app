package com.sivr.c2c.ui;

import android.annotation.SuppressLint;
import android.view.GestureDetector;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.widget.TextView;

/** Tap / long-press on a TextView reported as a character offset. */
public final class TouchText {
    public interface Listener {
        void onTap(TextView v, int offset);
        void onLongPress(TextView v, int offset);
    }

    @SuppressLint("ClickableViewAccessibility")
    public static void attach(final TextView tv, final Listener l) {
        final GestureDetector g = new GestureDetector(tv.getContext(), new GestureDetector.SimpleOnGestureListener() {
            @Override public boolean onDown(MotionEvent e) { return true; }
            @Override public boolean onSingleTapUp(MotionEvent e) {
                int off = offset(tv, e);
                if (off >= 0) l.onTap(tv, off);
                return true;
            }
            @Override public void onLongPress(MotionEvent e) {
                int off = offset(tv, e);
                if (off >= 0) {
                    tv.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
                    l.onLongPress(tv, off);
                }
            }
        });
        tv.setOnTouchListener(new View.OnTouchListener() {
            public boolean onTouch(View v, MotionEvent e) { return g.onTouchEvent(e); }
        });
    }

    static int offset(TextView tv, MotionEvent e) {
        if (tv.getLayout() == null) return -1;
        int x = (int) e.getX() - tv.getTotalPaddingLeft() + tv.getScrollX();
        int y = (int) e.getY() - tv.getTotalPaddingTop() + tv.getScrollY();
        android.text.Layout lay = tv.getLayout();
        if (y < 0 || y > lay.getHeight()) return -1;
        int line = lay.getLineForVertical(y);
        if (x < lay.getLineLeft(line) - 8 || x > lay.getLineRight(line) + 8) return -1;
        return lay.getOffsetForHorizontal(line, x);
    }

    private TouchText() {}
}
