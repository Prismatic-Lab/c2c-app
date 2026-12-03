package com.sivr.c2c.ui;

import android.content.DialogInterface;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.style.BackgroundColorSpan;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import com.google.android.material.bottomsheet.BottomSheetBehavior;
import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.button.MaterialButtonToggleGroup;
import com.google.android.material.card.MaterialCardView;
import com.google.android.material.progressindicator.LinearProgressIndicator;
import com.sivr.c2c.BaseActivity;
import com.sivr.c2c.Lang;
import com.sivr.c2c.Prefs;
import com.sivr.c2c.R;
import com.sivr.c2c.Ui;
import com.sivr.c2c.engine.Translator;
import com.sivr.c2c.engine.Tts;
import com.sivr.c2c.engine.Words;

import java.util.List;

/**
 * Sentence panel (long-press on a sentence): the sentence (tap or long-press a word -> word panel), Persian translation
 * (offline Bergamot / online Google), TTS, pronunciation test. Arrows move to the previous/next sentence of the reading.
 */
public final class SentencePanel {
    public interface Listener { void onSentence(int index); }

    private final BaseActivity a;
    private final List<String> sentences;
    private final Listener listener;
    private int index;
    private final BottomSheetDialog d;
    private final LinearLayout body;
    private PronounceView pv;
    private int gen;

    public static SentencePanel show(BaseActivity a, List<String> sentences, int index, String focusWord, Listener l) {
        SentencePanel p = new SentencePanel(a, sentences, index, l);
        p.render(focusWord);
        p.d.show();
        return p;
    }

    private SentencePanel(final BaseActivity a, List<String> s, int idx, Listener l) {
        this.a = a; sentences = s; index = idx; listener = l;
        d = new BottomSheetDialog(a);
        ScrollView sv = new ScrollView(a);
        body = Ui.vbox(a);
        Ui.pad(body, 20, 8, 20, 28);
        sv.addView(body);
        d.setContentView(sv);
        d.getBehavior().setState(BottomSheetBehavior.STATE_EXPANDED);
        d.getBehavior().setSkipCollapsed(true);
        d.setOnDismissListener(new DialogInterface.OnDismissListener() {
            public void onDismiss(DialogInterface di) {
                if (pv != null) pv.cancel();
                Tts.get(a).stop();
                if (listener != null) listener.onSentence(-1);
            }
        });
        com.sivr.c2c.engine.Asr.get(a).prepare();
    }

    private void go(int delta) {
        int n = index + delta;
        if (n < 0 || n >= sentences.size()) return;
        if (pv != null) pv.cancel();
        Tts.get(a).stop();
        index = n;
        render(null);
    }

    private void render(String focusWord) {
        final int myGen = ++gen;
        body.removeAllViews();
        if (listener != null) listener.onSentence(index);
        final String sentence = sentences.get(index);

        // header: label + counter + prev/next (RTL: "previous" sits on the right)
        LinearLayout head = Ui.hbox(a);
        TextView label = Ui.muted(Ui.fa(a, "جمله " + Lang.num(index + 1) + " از " + Lang.num(sentences.size()), Ui.LABEL_L));
        head.addView(label, Ui.weight(1));
        MaterialButton prev = Ui.iconButton(a, R.drawable.ms_chevron_right, "جملهٔ قبل", false);
        MaterialButton next = Ui.iconButton(a, R.drawable.ms_chevron_left, "جملهٔ بعد", false);
        prev.setEnabled(index > 0);
        next.setEnabled(index < sentences.size() - 1);
        prev.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { go(-1); } });
        next.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { go(1); } });
        head.addView(prev, Ui.ww());
        head.addView(next, Ui.ww());
        body.addView(head, Ui.mw());

        // the sentence
        SpannableString ss = new SpannableString(sentence);
        if (focusWord != null) {
            for (Words.Tok t : Words.tokens(sentence)) if (t.text.equals(focusWord)) {
                ss.setSpan(new BackgroundColorSpan(Ui.color(a, com.google.android.material.R.attr.colorTertiaryContainer)),
                        t.start, t.end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                break;
            }
        }
        final TextView en = Ui.en(a, ss, Ui.BODY_L);
        en.setTextSize(new Prefs(a).textSize() + 2);
        en.setLineSpacing(0, 1.25f);
        TouchText.attach(en, new TouchText.Listener() {
            public void onTap(TextView v, int off) { word(off); }
            public void onLongPress(TextView v, int off) { word(off); }
            void word(int off) {
                Words.Tok t = Words.at(sentence, off);
                if (t != null) WordPanel.show(a, t.text);
            }
        });
        body.addView(en, Ui.margins(Ui.mw(), a, 0, 4, 0, 2));
        body.addView(Ui.muted(Ui.fa(a, "برای معنی هر واژه روی آن بزنید.", Ui.BODY_S)), Ui.mw());

        // actions
        LinearLayout actions = Ui.hbox(a);
        MaterialButton play = Ui.button(a, "پخش", R.drawable.ms_volume_up, Ui.FILLED);
        play.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { Tts.get(a).speak(sentence, "s", null); } });
        actions.addView(play, Ui.ww());
        body.addView(actions, Ui.margins(Ui.mw(), a, 0, 12, 0, 0));

        pv = new PronounceView(a, sentence);
        body.addView(pv, Ui.margins(Ui.mw(), a, 0, 8, 0, 0));

        // translation
        body.addView(WordPanel.section(a, "ترجمه"), Ui.mw());
        final MaterialButtonToggleGroup tg = new MaterialButtonToggleGroup(a);
        tg.setSingleSelection(true);
        tg.setSelectionRequired(true);
        final MaterialButton off = Ui.button(a, "آفلاین", R.drawable.ms_wifi_off, Ui.OUTLINED);
        final MaterialButton on = Ui.button(a, "آنلاین (گوگل)", R.drawable.ms_cloud, Ui.OUTLINED);
        off.setId(View.generateViewId());
        on.setId(View.generateViewId());
        tg.addView(off);
        tg.addView(on);
        body.addView(tg, Ui.margins(Ui.ww(), a, 0, 4, 0, 8));
        MaterialCardView card = Ui.card(a, false);
        LinearLayout cb = Ui.vbox(a);
        Ui.pad(cb, 16, 12, 16, 12);
        final LinearProgressIndicator prog = new LinearProgressIndicator(a);
        prog.setIndeterminate(true);
        cb.addView(prog, Ui.mw());
        final TextView fa = Ui.fa(a, "", Ui.BODY_L);
        fa.setTextIsSelectable(true);
        cb.addView(fa, Ui.mw());
        card.addView(cb);
        body.addView(card, Ui.mw());

        final Prefs prefs = new Prefs(a);
        tg.check(prefs.onlineTranslate() ? on.getId() : off.getId());
        final Runnable run = new Runnable() { public void run() {
            final boolean online = tg.getCheckedButtonId() == on.getId();
            prog.setVisibility(View.VISIBLE);
            fa.setText("");
            Translator.get(a).translate(sentence, online, new Translator.Callback() {
                public void done(String res, String err) {
                    if (myGen != gen) return;
                    prog.setVisibility(View.GONE);
                    if (res != null) {
                        fa.setText(res);
                        fa.setTextColor(Ui.color(a, com.google.android.material.R.attr.colorOnSurface));
                    } else {
                        fa.setText(err);
                        fa.setTextColor(Ui.color(a, com.google.android.material.R.attr.colorError));
                    }
                }
            });
        }};
        tg.addOnButtonCheckedListener(new MaterialButtonToggleGroup.OnButtonCheckedListener() {
            public void onButtonChecked(MaterialButtonToggleGroup g, int id, boolean checked) {
                if (!checked) return;
                prefs.setOnlineTranslate(id == on.getId());
                run.run();
            }
        });
        run.run();
    }
}
