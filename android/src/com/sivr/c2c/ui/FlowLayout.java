package com.sivr.c2c.ui;

import android.content.Context;
import android.view.View;
import android.view.ViewGroup;

/** Wraps children into lines (left-to-right, for English fill-in sentences and word banks). */
public final class FlowLayout extends ViewGroup {
    private final int hGap, vGap;

    public FlowLayout(Context c, int hGapPx, int vGapPx) {
        super(c);
        hGap = hGapPx; vGap = vGapPx;
        setLayoutDirection(LAYOUT_DIRECTION_LTR);
    }

    @Override protected void onMeasure(int wSpec, int hSpec) {
        int maxW = MeasureSpec.getSize(wSpec) - getPaddingLeft() - getPaddingRight();
        boolean unbounded = MeasureSpec.getMode(wSpec) == MeasureSpec.UNSPECIFIED;
        int x = 0, y = 0, lineH = 0, widest = 0;
        for (int i = 0; i < getChildCount(); i++) {
            View c = getChildAt(i);
            if (c.getVisibility() == GONE) continue;
            c.measure(MeasureSpec.makeMeasureSpec(unbounded ? 0 : maxW, unbounded ? MeasureSpec.UNSPECIFIED : MeasureSpec.AT_MOST),
                    MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED));
            int cw = c.getMeasuredWidth(), ch = c.getMeasuredHeight();
            if (!unbounded && x > 0 && x + cw > maxW) { x = 0; y += lineH + vGap; lineH = 0; }
            x += cw + hGap;
            lineH = Math.max(lineH, ch);
            widest = Math.max(widest, x - hGap);
        }
        int h = y + lineH + getPaddingTop() + getPaddingBottom();
        int w = unbounded ? widest + getPaddingLeft() + getPaddingRight() : MeasureSpec.getSize(wSpec);
        setMeasuredDimension(w, resolveSize(h, hSpec));
    }

    @Override protected void onLayout(boolean changed, int l, int t, int r, int b) {
        int maxW = r - l - getPaddingLeft() - getPaddingRight();
        int x = 0, y = 0, lineH = 0;
        // first pass per line to center children vertically within the line
        int i = 0, n = getChildCount();
        while (i < n) {
            int start = i; x = 0; lineH = 0;
            while (i < n) {
                View c = getChildAt(i);
                if (c.getVisibility() == GONE) { i++; continue; }
                int cw = c.getMeasuredWidth();
                if (x > 0 && x + cw > maxW) break;
                x += cw + hGap;
                lineH = Math.max(lineH, c.getMeasuredHeight());
                i++;
            }
            x = 0;
            for (int k = start; k < i; k++) {
                View c = getChildAt(k);
                if (c.getVisibility() == GONE) continue;
                int top = getPaddingTop() + y + (lineH - c.getMeasuredHeight()) / 2;
                c.layout(getPaddingLeft() + x, top, getPaddingLeft() + x + c.getMeasuredWidth(), top + c.getMeasuredHeight());
                x += c.getMeasuredWidth() + hGap;
            }
            y += lineH + vGap;
            if (start == i) i++;
        }
    }
}
