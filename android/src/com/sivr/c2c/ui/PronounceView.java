package com.sivr.c2c.ui;

import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.style.ForegroundColorSpan;
import android.text.style.StyleSpan;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.google.android.material.button.MaterialButton;
import com.google.android.material.progressindicator.LinearProgressIndicator;
import com.sivr.c2c.BaseActivity;
import com.sivr.c2c.Lang;
import com.sivr.c2c.R;
import com.sivr.c2c.Ui;
import com.sivr.c2c.engine.Asr;
import com.sivr.c2c.engine.Words;

/**
 * Pronunciation test: record -> tinyasr -> word-level diff against the target (green = said right, red = missed),
 * score = matched target words / all target words.
 */
public final class PronounceView extends LinearLayout implements Asr.Callback {
    private final BaseActivity act;
    private final String target;
    private final MaterialButton mic;
    private final LinearProgressIndicator level;
    private final TextView status, result, heard;
    private boolean active;

    public static final int GREEN_LIGHT = 0xFF1B873F, GREEN_DARK = 0xFF7DD99A, RED_LIGHT = 0xFFC62828, RED_DARK = 0xFFFF8A80;

    public PronounceView(BaseActivity a, String targetText) {
        super(a);
        act = a;
        target = targetText;
        setOrientation(VERTICAL);
        LinearLayout row = Ui.hbox(a);
        mic = Ui.button(a, "آزمون تلفظ", R.drawable.ms_mic, Ui.TONAL);
        row.addView(mic, Ui.ww());
        status = Ui.muted(Ui.fa(a, "", Ui.BODY_S));
        LinearLayout.LayoutParams sp = Ui.weight(1);
        sp.setMarginStart(Ui.dp(a, 12));
        row.addView(status, sp);
        addView(row, Ui.mw());
        level = new LinearProgressIndicator(a);
        level.setMax(100);
        level.setVisibility(GONE);
        addView(level, Ui.margins(Ui.mw(), a, 0, 6, 0, 0));
        result = Ui.en(a, "", Ui.BODY_L);
        result.setVisibility(GONE);
        result.setTextSize(19);
        addView(result, Ui.margins(Ui.mw(), a, 0, 8, 0, 0));
        heard = Ui.muted(Ui.fa(a, "", Ui.BODY_S));
        heard.setVisibility(GONE);
        addView(heard, Ui.margins(Ui.mw(), a, 0, 4, 0, 0));
        mic.setOnClickListener(new OnClickListener() { public void onClick(View v) { toggle(); } });
    }

    private void toggle() {
        final Asr asr = Asr.get(act);
        if (active) { asr.stop(); status.setText("در حال بررسی…"); return; }
        if (!asr.available()) {
            status.setText("بستهٔ «تشخیص گفتار» نصب نیست — از بخش بسته‌ها دانلودش کنید.");
            return;
        }
        act.withMic(new Runnable() { public void run() {
            com.sivr.c2c.engine.Tts.get(act).stop();
            active = true;
            mic.setText("پایان");
            mic.setIconResource(R.drawable.ms_stop);
            status.setText("بخوانید…");
            level.setVisibility(VISIBLE);
            result.setVisibility(GONE);
            heard.setVisibility(GONE);
            asr.start(PronounceView.this);
        }});
    }

    @Override public void onLevel(float l) { level.setProgressCompat(Math.round(l * 100), true); }

    @Override public void onPartial(String text) {
        heard.setVisibility(VISIBLE);
        Ui.ltr(heard);
        heard.setText(text);
    }

    @Override public void onResult(String text, String error) {
        active = false;
        mic.setText("دوباره");
        mic.setIconResource(R.drawable.ms_mic);
        level.setVisibility(GONE);
        if (error != null) {
            status.setText("mic-permission".equals(error) ? "اجازهٔ میکروفون داده نشده" : "model-missing".equals(error)
                    ? "بستهٔ تشخیص گفتار نصب نیست" : "model-corrupt".equals(error) ? "مدل تشخیص گفتار بار نشد؛ بسته را دوباره دانلود کنید"
                    : "میکروفون در دسترس نیست");
            return;
        }
        Words.Diff d = Words.diff(target, text);
        boolean dark = (getResources().getConfiguration().uiMode & android.content.res.Configuration.UI_MODE_NIGHT_MASK)
                == android.content.res.Configuration.UI_MODE_NIGHT_YES;
        int g = dark ? GREEN_DARK : GREEN_LIGHT, r = dark ? RED_DARK : RED_LIGHT;
        SpannableStringBuilder sb = new SpannableStringBuilder(target);
        for (int i = 0; i < d.target.size(); i++) {
            Words.Tok t = d.target.get(i);
            sb.setSpan(new ForegroundColorSpan(d.ok[i] ? g : r), t.start, t.end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            if (!d.ok[i]) sb.setSpan(new StyleSpan(Typeface.BOLD), t.start, t.end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
        result.setText(sb);
        result.setVisibility(VISIBLE);
        status.setText("امتیاز: " + Lang.num(d.score) + "٪  (" + Lang.num(d.matched) + " از " + Lang.num(d.target.size()) + " واژه)");
        status.setTextColor(d.score >= 80 ? g : d.score >= 50 ? Ui.color(act, com.google.android.material.R.attr.colorOnSurface) : r);
        heard.setVisibility(VISIBLE);
        heard.setText(d.heard.isEmpty() ? "چیزی شنیده نشد." : "شنیده شد: " + d.heard);
        heard.setTextDirection(TEXT_DIRECTION_FIRST_STRONG);
    }

    /** Stops a running test (panel closed). */
    public void cancel() { if (active) { Asr.get(act).cancel(); active = false; } }
}
