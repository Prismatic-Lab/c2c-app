package com.sivr.c2c;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.core.widget.TextViewCompat;

import com.google.android.material.button.MaterialButton;
import com.google.android.material.card.MaterialCardView;
import com.google.android.material.chip.Chip;
import com.google.android.material.color.MaterialColors;

/** Programmatic Material 3 view helpers. UI text uses Vazirmatn (Persian); book text uses the system sans (LTR). */
public final class Ui {
    private static Typeface regular, bold;

    public static Typeface font(Context c, boolean isBold) {
        if (regular == null) {
            try {
                regular = Typeface.createFromAsset(c.getAssets(), "fonts/Vazirmatn-Regular.ttf");
                bold = Typeface.createFromAsset(c.getAssets(), "fonts/Vazirmatn-Bold.ttf");
            } catch (Throwable t) { regular = Typeface.DEFAULT; bold = Typeface.DEFAULT_BOLD; }
        }
        return isBold ? bold : regular;
    }

    public static int dp(Context c, float v) {
        return Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, c.getResources().getDisplayMetrics()));
    }

    public static int color(View v, int attr) { return MaterialColors.getColor(v, attr); }
    public static int color(Context c, int attr) { return MaterialColors.getColor(c, attr, 0xFF888888); }

    // text appearances
    public static final int DISPLAY = com.google.android.material.R.style.TextAppearance_Material3_HeadlineSmall;
    public static final int TITLE_L = com.google.android.material.R.style.TextAppearance_Material3_TitleLarge;
    public static final int TITLE_M = com.google.android.material.R.style.TextAppearance_Material3_TitleMedium;
    public static final int TITLE_S = com.google.android.material.R.style.TextAppearance_Material3_TitleSmall;
    public static final int BODY_L = com.google.android.material.R.style.TextAppearance_Material3_BodyLarge;
    public static final int BODY_M = com.google.android.material.R.style.TextAppearance_Material3_BodyMedium;
    public static final int BODY_S = com.google.android.material.R.style.TextAppearance_Material3_BodySmall;
    public static final int LABEL_L = com.google.android.material.R.style.TextAppearance_Material3_LabelLarge;
    public static final int LABEL_M = com.google.android.material.R.style.TextAppearance_Material3_LabelMedium;

    /** Persian UI text. */
    public static TextView fa(Context c, CharSequence s, int appearance) {
        TextView t = new TextView(c);
        TextViewCompat.setTextAppearance(t, appearance);
        boolean b = appearance == TITLE_L || appearance == TITLE_M || appearance == TITLE_S || appearance == DISPLAY || appearance == LABEL_L;
        t.setTypeface(font(c, b));
        t.setText(s);
        t.setTextColor(color(c, com.google.android.material.R.attr.colorOnSurface));
        t.setTextDirection(View.TEXT_DIRECTION_RTL);
        t.setGravity(Gravity.START);
        t.setLineSpacing(0, 1.15f);
        return t;
    }

    /** English (book) text, always LTR. */
    public static TextView en(Context c, CharSequence s, int appearance) {
        TextView t = new TextView(c);
        TextViewCompat.setTextAppearance(t, appearance);
        t.setText(s);
        t.setTextColor(color(c, com.google.android.material.R.attr.colorOnSurface));
        ltr(t);
        return t;
    }

    public static void ltr(TextView t) {
        t.setTextDirection(View.TEXT_DIRECTION_LTR);
        t.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        t.setTextAlignment(View.TEXT_ALIGNMENT_VIEW_START);
    }

    public static TextView muted(TextView t) {
        t.setTextColor(color(t.getContext(), com.google.android.material.R.attr.colorOnSurfaceVariant));
        return t;
    }

    public static final int FILLED = 0, TONAL = 1, OUTLINED = 2, TEXT = 3;

    public static MaterialButton button(Context c, CharSequence label, int icon, int kind) {
        int attr = kind == TONAL ? R.attr.c2cTonalButton : kind == OUTLINED ? R.attr.c2cOutlinedButton
                : kind == TEXT ? R.attr.c2cTextButton : com.google.android.material.R.attr.materialButtonStyle;
        MaterialButton b = new MaterialButton(c, null, attr);
        b.setText(label);
        b.setTypeface(font(c, true));
        b.setAllCaps(false);
        if (icon != 0) { b.setIconResource(icon); b.setIconGravity(MaterialButton.ICON_GRAVITY_TEXT_START); }
        return b;
    }

    public static MaterialButton iconButton(Context c, int icon, String desc, boolean tonal) {
        MaterialButton b = new MaterialButton(c, null, tonal ? R.attr.c2cTonalIconButton : R.attr.c2cIconButton);
        b.setIconResource(icon);
        b.setContentDescription(desc);
        b.setTooltipText(desc);
        return b;
    }

    public static Chip chip(Context c, CharSequence label, boolean filter) {
        Chip ch = new Chip(c, null, filter ? R.attr.c2cFilterChip : R.attr.c2cAssistChip);
        ch.setText(label);
        ch.setTypeface(font(c, false));
        if (filter) ch.setCheckable(true);
        return ch;
    }

    public static MaterialCardView card(Context c, boolean outlined) {
        MaterialCardView v = new MaterialCardView(c, null, outlined ? R.attr.c2cOutlinedCard : R.attr.c2cFilledCard);
        return v;
    }

    public static LinearLayout vbox(Context c) {
        LinearLayout l = new LinearLayout(c);
        l.setOrientation(LinearLayout.VERTICAL);
        return l;
    }

    public static LinearLayout hbox(Context c) {
        LinearLayout l = new LinearLayout(c);
        l.setOrientation(LinearLayout.HORIZONTAL);
        l.setGravity(Gravity.CENTER_VERTICAL);
        return l;
    }

    public static LinearLayout.LayoutParams lp(int w, int h) { return new LinearLayout.LayoutParams(w, h); }
    public static LinearLayout.LayoutParams mw() { return lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT); }
    public static LinearLayout.LayoutParams ww() { return lp(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT); }
    public static LinearLayout.LayoutParams weight(float w) { LinearLayout.LayoutParams p = lp(0, ViewGroup.LayoutParams.WRAP_CONTENT); p.weight = w; return p; }

    public static LinearLayout.LayoutParams margins(LinearLayout.LayoutParams p, Context c, int l, int t, int r, int b) {
        p.setMargins(dp(c, l), dp(c, t), dp(c, r), dp(c, b));
        return p;
    }

    public static void pad(View v, int l, int t, int r, int b) {
        Context c = v.getContext();
        v.setPaddingRelative(dp(c, l), dp(c, t), dp(c, r), dp(c, b));
    }

    public static GradientDrawable rounded(int color, float radiusPx) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(color);
        d.setCornerRadius(radiusPx);
        return d;
    }

    public static void tint(MaterialButton b, int bgAttr, int fgAttr) {
        b.setBackgroundTintList(ColorStateList.valueOf(color(b, bgAttr)));
        b.setTextColor(color(b, fgAttr));
        b.setIconTint(ColorStateList.valueOf(color(b, fgAttr)));
    }

    public static void toast(Context c, String s) { Toast.makeText(c, s, Toast.LENGTH_SHORT).show(); }

    public static boolean empty(String s) { return s == null || TextUtils.isEmpty(s.trim()); }

    private Ui() {}
}
