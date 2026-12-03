package com.sivr.c2c.ui;

import android.content.DialogInterface;
import android.graphics.Typeface;
import android.os.Handler;
import android.os.Looper;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.style.StyleSpan;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import com.google.android.material.bottomsheet.BottomSheetBehavior;
import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.card.MaterialCardView;
import com.google.android.material.divider.MaterialDivider;
import com.google.android.material.progressindicator.CircularProgressIndicator;
import com.sivr.c2c.BaseActivity;
import com.sivr.c2c.Lang;
import com.sivr.c2c.R;
import com.sivr.c2c.Ui;
import com.sivr.c2c.engine.Lexicon;
import com.sivr.c2c.engine.Tts;
import com.sivr.c2c.engine.Words;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Word panel: lemma (morphy), Persian meaning (dict-enfa), WordNet senses by part of speech, TTS, pronunciation test. */
public final class WordPanel {
    private static final ExecutorService IO = Executors.newSingleThreadExecutor();

    public static String posFa(String p) {
        switch (p) {
            case "n": return "اسم";
            case "v": return "فعل";
            case "a": case "s": return "صفت";
            case "r": return "قید";
        }
        return p;
    }

    public static void show(final BaseActivity a, String rawWord) {
        final String word = Words.lookupForm(rawWord).isEmpty() ? rawWord : Words.lookupForm(rawWord);
        final BottomSheetDialog d = new BottomSheetDialog(a);
        ScrollView sv = new ScrollView(a);
        final LinearLayout box = Ui.vbox(a);
        Ui.pad(box, 20, 12, 20, 28);
        sv.addView(box);

        LinearLayout head = Ui.hbox(a);
        TextView w = Ui.en(a, word, Ui.DISPLAY);
        w.setTypeface(Typeface.DEFAULT_BOLD);
        head.addView(w, Ui.weight(1));
        MaterialButton speak = Ui.iconButton(a, R.drawable.ms_volume_up, "تلفظ", true);
        speak.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { Tts.get(a).speak(word, "w", null); } });
        head.addView(speak, Ui.ww());
        box.addView(head, Ui.mw());

        final TextView lemmaLine = Ui.muted(Ui.fa(a, "", Ui.BODY_M));
        lemmaLine.setVisibility(View.GONE);
        box.addView(lemmaLine, Ui.mw());

        final PronounceView pv = new PronounceView(a, word);
        box.addView(pv, Ui.margins(Ui.mw(), a, 0, 8, 0, 4));

        final CircularProgressIndicator spin = new CircularProgressIndicator(a);
        spin.setIndeterminate(true);
        box.addView(spin, Ui.margins(Ui.ww(), a, 0, 16, 0, 0));

        final LinearLayout content = Ui.vbox(a);
        box.addView(content, Ui.mw());

        d.setContentView(sv);
        d.getBehavior().setState(BottomSheetBehavior.STATE_EXPANDED);
        d.getBehavior().setSkipCollapsed(true);
        d.setOnDismissListener(new DialogInterface.OnDismissListener() {
            public void onDismiss(DialogInterface di) { pv.cancel(); Tts.get(a).stop(); }
        });
        d.show();
        Asr0.prepare(a);

        final Handler main = new Handler(Looper.getMainLooper());
        IO.execute(new Runnable() { public void run() {
            final Lexicon lx = Lexicon.get(a);
            final boolean hasWn = lx.hasWordNet(), hasFa = lx.hasPersian();
            final List<Lexicon.Lemma> lemmas = lx.morphy(word);
            final String[] fa = lx.persian(word, lemmas);
            final Map<String, List<Lexicon.Sense>> byPos = new LinkedHashMap<>();
            for (Lexicon.Lemma l : lemmas) {
                List<Lexicon.Sense> ss = lx.senses(l.lemma, l.pos);
                if (ss.isEmpty()) continue;
                String key = l.pos + "|" + l.lemma;
                byPos.put(key, ss);
            }
            main.post(new Runnable() { public void run() {
                if (!d.isShowing()) return;
                spin.setVisibility(View.GONE);
                // lemma line
                List<String> roots = new ArrayList<>();
                for (Lexicon.Lemma l : lemmas) if (!l.lemma.equals(word) && !roots.contains(l.lemma)) roots.add(l.lemma);
                if (!roots.isEmpty()) {
                    lemmaLine.setText("ریشه: " + android.text.TextUtils.join("، ", roots));
                    lemmaLine.setVisibility(View.VISIBLE);
                }
                // Persian
                content.addView(section(a, "معنی فارسی"), Ui.mw());
                if (fa != null) {
                    MaterialCardView c = Ui.card(a, false);
                    LinearLayout cb = Ui.vbox(a);
                    Ui.pad(cb, 16, 12, 16, 12);
                    if (!fa[0].equalsIgnoreCase(word)) cb.addView(Ui.muted(Ui.en(a, fa[0], Ui.LABEL_M)), Ui.mw());
                    TextView m = Ui.fa(a, fa[1], Ui.BODY_L);
                    m.setTextIsSelectable(true);
                    cb.addView(m, Ui.mw());
                    c.addView(cb);
                    content.addView(c, Ui.mw());
                } else {
                    content.addView(Ui.muted(Ui.fa(a, hasFa ? "در فرهنگ فارسی پیدا نشد." : "بستهٔ «فرهنگ انگلیسی به فارسی» نصب نیست.", Ui.BODY_M)), Ui.mw());
                }
                // WordNet
                content.addView(section(a, "معنی انگلیسی (WordNet)"), Ui.mw());
                if (!hasWn) {
                    content.addView(Ui.muted(Ui.fa(a, "بستهٔ «WordNet» نصب نیست.", Ui.BODY_M)), Ui.mw());
                } else if (byPos.isEmpty()) {
                    content.addView(Ui.muted(Ui.fa(a, "در WordNet پیدا نشد.", Ui.BODY_M)), Ui.mw());
                }
                for (Map.Entry<String, List<Lexicon.Sense>> e : byPos.entrySet()) {
                    String[] k = e.getKey().split("\\|", 2);
                    TextView h = Ui.fa(a, posFa(k[0]) + (k[1].equals(word) ? "" : " — " + k[1]), Ui.TITLE_S);
                    h.setTextColor(Ui.color(a, com.google.android.material.R.attr.colorPrimary));
                    content.addView(h, Ui.margins(Ui.mw(), a, 0, 12, 0, 4));
                    int n = 1;
                    for (Lexicon.Sense s : e.getValue()) {
                        SpannableStringBuilder sb = new SpannableStringBuilder();
                        sb.append(String.valueOf(n++)).append(". ");
                        int st = sb.length();
                        sb.append(s.gloss);
                        sb.setSpan(new StyleSpan(Typeface.BOLD), st, sb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                        for (String ex : s.examples) {
                            sb.append("\n   ");
                            int es = sb.length();
                            sb.append("“").append(ex).append("”");
                            sb.setSpan(new StyleSpan(Typeface.ITALIC), es, sb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                        }
                        if (!s.synonyms.isEmpty()) sb.append("\n   = ").append(android.text.TextUtils.join(", ", s.synonyms));
                        TextView t = Ui.en(a, sb, Ui.BODY_M);
                        t.setTextIsSelectable(true);
                        content.addView(t, Ui.margins(Ui.mw(), a, 0, 4, 0, 4));
                    }
                }
            }});
        }});
    }

    static View section(BaseActivity a, String title) {
        LinearLayout l = Ui.vbox(a);
        l.addView(new MaterialDivider(a), Ui.margins(Ui.mw(), a, 0, 16, 0, 8));
        TextView t = Ui.fa(a, title, Ui.LABEL_L);
        t.setTextColor(Ui.color(a, com.google.android.material.R.attr.colorOnSurfaceVariant));
        l.addView(t, Ui.mw());
        return l;
    }

    /** Warm the recognizer in the background when a panel opens. */
    static final class Asr0 {
        static void prepare(BaseActivity a) { com.sivr.c2c.engine.Asr.get(a).prepare(); }
    }

    private WordPanel() {}
}
