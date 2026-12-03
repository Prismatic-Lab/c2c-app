package com.sivr.c2c;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Typeface;
import android.os.Bundle;
import android.text.Spannable;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.style.BackgroundColorSpan;
import android.text.style.ForegroundColorSpan;
import android.text.style.RelativeSizeSpan;
import android.text.style.StyleSpan;
import android.view.Gravity;
import android.view.MenuItem;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TableLayout;
import android.widget.TableRow;
import android.widget.TextView;

import androidx.appcompat.widget.Toolbar;

import com.google.android.material.appbar.MaterialToolbar;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.card.MaterialCardView;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.progressindicator.LinearProgressIndicator;
import com.sivr.c2c.book.Progress;
import com.sivr.c2c.book.Unit;
import com.sivr.c2c.engine.Tts;
import com.sivr.c2c.engine.Words;
import com.sivr.c2c.packs.PackManager;
import com.sivr.c2c.ui.ExerciseView;
import com.sivr.c2c.ui.SentencePanel;
import com.sivr.c2c.ui.TouchText;
import com.sivr.c2c.ui.WordPanel;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

/** Renders one unit.json: headings, readings (sentence spans), instructions, skill boxes, images, vocab, tables, exercises. */
public final class ReaderActivity extends BaseActivity implements ExerciseView.Host {
    public static final String EXTRA_UNIT = "unit";

    private Unit unit;
    private ScrollView scroll;
    private LinearLayout content;
    private LinearProgressIndicator progressBar;
    private TextView progressText;
    private final List<View> sectionViews = new ArrayList<>();
    private final List<Reading> readings = new ArrayList<>();
    private Reading playing;
    private Prefs prefs;

    /** A reading block: its sentences and where each one sits (paragraph TextView + char range). */
    final class Reading implements Tts.Owner {
        final List<String> sentences = new ArrayList<>();
        final List<TextView> views = new ArrayList<>();
        final List<int[]> ranges = new ArrayList<>();
        MaterialButton play;
        int current = -1;           // sentence being read aloud / shown in the panel
        boolean active;
        final Object hl = new BackgroundColorSpan(0);
        BackgroundColorSpan span;

        void highlight(int idx) {
            if (span != null) for (TextView t : views) ((Spannable) t.getText()).removeSpan(span);
            span = null;
            if (idx < 0 || idx >= sentences.size()) return;
            span = new BackgroundColorSpan(Ui.color(ReaderActivity.this, com.google.android.material.R.attr.colorTertiaryContainer));
            int[] r = ranges.get(idx);
            ((Spannable) views.get(idx).getText()).setSpan(span, r[0], r[1], Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }

        void scrollTo(int idx) {
            TextView tv = views.get(idx);
            if (tv.getLayout() == null) return;
            int line = tv.getLayout().getLineForOffset(ranges.get(idx)[0]);
            int y = tv.getLayout().getLineTop(line);
            View v = tv;
            while (v != content && v != null) { y += v.getTop(); v = (View) v.getParent(); }
            int h = scroll.getHeight();
            if (y < scroll.getScrollY() + h / 6 || y > scroll.getScrollY() + h * 2 / 3) scroll.smoothScrollTo(0, Math.max(0, y - h / 4));
        }

        void toggle() {
            if (active) { pause(); return; }
            if (playing != null && playing != this) playing.pause();
            playing = this;
            active = true;
            play.setIconResource(R.drawable.ms_pause);
            play.setText("مکث");
            int from = current < 0 || current >= sentences.size() ? 0 : current;
            List<String> ids = new ArrayList<>();
            List<String> texts = new ArrayList<>();
            for (int i = from; i < sentences.size(); i++) { texts.add(sentences.get(i)); ids.add("r" + i); }
            Tts.get(ReaderActivity.this).speakQueue(texts, ids, this);
        }

        void pause() {
            active = false;
            Tts.get(ReaderActivity.this).stopIfOwner(this);
            play.setIconResource(R.drawable.ms_play_arrow);
            play.setText(current > 0 ? "ادامه" : "خواندن متن");
        }

        void stop() {
            pause();
            current = -1;
            highlight(-1);
            play.setText("خواندن متن");
        }

        @Override public void onUtteranceStart(String id) {
            if (!active || !id.startsWith("r")) return;
            current = Integer.parseInt(id.substring(1));
            highlight(current);
            scrollTo(current);
        }

        @Override public void onUtteranceDone(String id) {
            if (!active) return;
            if (id.equals("r" + (sentences.size() - 1))) { stop(); }
        }

        @Override public void onUtteranceError(String id) { stop(); Ui.toast(ReaderActivity.this, "موتور خواندن (TTS) خطا داد"); }
    }

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        prefs = new Prefs(this);
        String id = getIntent().getStringExtra(EXTRA_UNIT);
        File dir = PackManager.get(this).dir(id == null ? "" : id);
        try { unit = Unit.load(dir); } catch (Exception e) {
            Ui.toast(this, "این واحد باز نشد: " + e.getMessage());
            finish();
            return;
        }
        prefs.setLastUnit(unit.id);

        LinearLayout root = Ui.vbox(this);
        root.setBackgroundColor(Ui.color(this, com.google.android.material.R.attr.colorSurface));
        MaterialToolbar tb = toolbar(unitTitle(unit), true);
        tb.getMenu().add(0, 1, 0, "فهرست").setIcon(R.drawable.ms_toc).setShowAsAction(MenuItem.SHOW_AS_ACTION_ALWAYS);
        tb.getMenu().add(0, 2, 0, "بزرگ‌تر کردن متن");
        tb.getMenu().add(0, 3, 0, "کوچک‌تر کردن متن");
        tb.setOnMenuItemClickListener(new Toolbar.OnMenuItemClickListener() {
            public boolean onMenuItemClick(MenuItem m) {
                if (m.getItemId() == 1) toc();
                else if (m.getItemId() == 2) textSize(+1);
                else if (m.getItemId() == 3) textSize(-1);
                return true;
            }
        });
        root.addView(tb, Ui.mw());
        LinearLayout pr = Ui.hbox(this);
        Ui.pad(pr, 16, 0, 16, 4);
        progressBar = new LinearProgressIndicator(this);
        progressBar.setMax(100);
        progressBar.setTrackCornerRadius(Ui.dp(this, 3));
        pr.addView(progressBar, Ui.weight(1));
        progressText = Ui.muted(Ui.fa(this, "", Ui.LABEL_M));
        LinearLayout.LayoutParams tp = Ui.ww();
        tp.setMarginStart(Ui.dp(this, 10));
        pr.addView(progressText, tp);
        root.addView(pr, Ui.mw());

        scroll = new ScrollView(this);
        scroll.setId(View.generateViewId());
        content = Ui.vbox(this);
        Ui.pad(content, 16, 4, 16, 48);
        scroll.addView(content);
        root.addView(scroll, Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT, 0));
        ((LinearLayout.LayoutParams) scroll.getLayoutParams()).weight = 1;
        setContentView(root);
        applyInsets(root);
        build();
        onProgressChanged();
        final int y = prefs.scrollFor(unit.id);
        if (y > 0) scroll.post(new Runnable() { public void run() { scroll.scrollTo(0, y); } });
        // CI/test hook: open a panel directly
        String auto = getIntent().getStringExtra("auto");
        if (auto != null) scroll.postDelayed(new Runnable() { public void run() { autoOpen(getIntent().getStringExtra("auto")); } }, 1200);
    }

    static String unitTitle(Unit u) {
        return u.number > 0 ? "واحد " + Lang.num(u.number) + " · " + u.title : u.title;
    }

    private void autoOpen(String what) {
        if (readings.isEmpty()) return;
        Reading r = readings.get(0);
        if ("sentence".equals(what)) openSentence(r, Math.min(1, r.sentences.size() - 1), null);
        else if ("word".equals(what)) {
            List<Words.Tok> t = Words.tokens(r.sentences.get(0));
            WordPanel.show(this, t.size() > 1 ? t.get(1).text : t.get(0).text);
        } else if (what.startsWith("scroll:")) {
            String exId = what.substring(7);
            View v = content.findViewWithTag(exId);
            if (v != null) scroll.scrollTo(0, v.getTop());
        }
    }

    @Override protected void onPause() {
        super.onPause();
        if (unit != null) prefs.setScrollFor(unit.id, scroll.getScrollY());
        if (playing != null) playing.pause();
    }

    @Override public void onProgressChanged() {
        int total = unit.gradedCount();
        int right = Math.min(total, new Progress(this).correct(unit.id));
        progressBar.setProgressCompat(total == 0 ? 0 : right * 100 / total, true);
        progressText.setText(total == 0 ? "" : Lang.num(right) + "/" + Lang.num(total));
    }

    private void textSize(int d) {
        int s = Math.max(14, Math.min(28, prefs.textSize() + d));
        prefs.setTextSize(s);
        for (Reading r : readings) for (TextView t : r.views) t.setTextSize(s);
    }

    private void toc() {
        String[] names = new String[unit.sections.size()];
        for (int i = 0; i < names.length; i++) names[i] = unit.sections.get(i).title;
        new MaterialAlertDialogBuilder(this).setTitle("فهرست").setItems(names, (d, i) -> scroll.smoothScrollTo(0, sectionViews.get(i).getTop()))
                .show();
    }

    // ------------------------------------------------------------------ rendering

    private void build() {
        for (Unit.Section s : unit.sections) {
            TextView st = Ui.en(this, s.title, Ui.TITLE_L);
            st.setTypeface(Typeface.DEFAULT_BOLD);
            st.setTextColor(Ui.color(this, com.google.android.material.R.attr.colorPrimary));
            content.addView(st, Ui.margins(Ui.mw(), this, 0, 20, 0, 6));
            sectionViews.add(st);
            for (JSONObject b : s.blocks) {
                View v;
                try { v = block(b); } catch (Exception e) { v = Ui.muted(Ui.fa(this, "(بلوک نامعتبر: " + b.optString("id") + ")", Ui.BODY_S)); }
                if (v != null) {
                    v.setTag(b.optString("id"));
                    content.addView(v, Ui.margins(Ui.mw(), this, 0, 6, 0, 6));
                }
            }
        }
    }

    private View block(JSONObject b) throws Exception {
        switch (b.optString("type")) {
            case "heading": {
                int lv = b.optInt("level", 2);
                TextView t = Ui.en(this, b.optString("text"), lv <= 1 ? Ui.TITLE_L : lv == 2 ? Ui.TITLE_M : Ui.TITLE_S);
                t.setTypeface(Typeface.DEFAULT_BOLD);
                return t;
            }
            case "instruction": {
                LinearLayout l = Ui.vbox(this);
                TextView t = Ui.en(this, b.optString("text"), Ui.BODY_L);
                t.setTypeface(null, Typeface.ITALIC);
                l.addView(t, Ui.mw());
                if (!b.optString("fa").isEmpty()) l.addView(Ui.muted(Ui.fa(this, b.optString("fa"), Ui.BODY_M)), Ui.mw());
                return l;
            }
            case "skill": {
                MaterialCardView c = Ui.card(this, false);
                c.setCardBackgroundColor(Ui.color(this, com.google.android.material.R.attr.colorSecondaryContainer));
                LinearLayout l = Ui.vbox(this);
                Ui.pad(l, 16, 12, 16, 14);
                TextView t = Ui.en(this, b.optString("title"), Ui.TITLE_M);
                t.setTypeface(Typeface.DEFAULT_BOLD);
                t.setTextColor(Ui.color(this, com.google.android.material.R.attr.colorOnSecondaryContainer));
                l.addView(t, Ui.mw());
                TextView x = Ui.en(this, b.optString("text"), Ui.BODY_M);
                x.setTextColor(Ui.color(this, com.google.android.material.R.attr.colorOnSecondaryContainer));
                l.addView(x, Ui.margins(Ui.mw(), this, 0, 4, 0, 0));
                c.addView(l);
                return c;
            }
            case "reading": return reading(b);
            case "image": {
                LinearLayout l = Ui.vbox(this);
                File f = new File(unit.dir, b.optString("src"));
                Bitmap bm = f.exists() ? BitmapFactory.decodeFile(f.getPath()) : null;
                if (bm != null) {
                    ImageView iv = new ImageView(this);
                    iv.setImageBitmap(bm);
                    iv.setAdjustViewBounds(true);
                    iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
                    l.addView(iv, Ui.mw());
                }
                if (!b.optString("caption").isEmpty()) {
                    TextView cap = Ui.muted(Ui.en(this, b.optString("caption"), Ui.BODY_S));
                    cap.setGravity(Gravity.CENTER);
                    l.addView(cap, Ui.mw());
                }
                return l.getChildCount() == 0 ? null : l;
            }
            case "vocab": return vocab(b);
            case "table": return table(b);
            case "chart": {
                MaterialCardView c = Ui.card(this, true);
                LinearLayout l = Ui.vbox(this);
                Ui.pad(l, 16, 12, 16, 12);
                TextView t = Ui.en(this, b.optString("title"), Ui.TITLE_S);
                l.addView(t, Ui.mw());
                if (!b.optString("note").isEmpty()) l.addView(Ui.muted(Ui.en(this, b.optString("note"), Ui.BODY_M)), Ui.mw());
                l.addView(Ui.muted(Ui.fa(this, "این صفحه در کتاب یک جدول برای پر کردن روی کاغذ است.", Ui.BODY_S)), Ui.mw());
                c.addView(l);
                return c;
            }
            case "exercise": return new ExerciseView(this, unit.id, b, this);
        }
        return null;
    }

    private View reading(JSONObject b) {
        final Reading r = new Reading();
        LinearLayout l = Ui.vbox(this);
        TextView title = Ui.en(this, b.optString("title"), Ui.TITLE_L);
        title.setTypeface(Typeface.SERIF, Typeface.BOLD);
        l.addView(title, Ui.mw());
        if (!b.optString("subtitle").isEmpty()) {
            TextView sub = Ui.muted(Ui.en(this, b.optString("subtitle"), Ui.BODY_M));
            sub.setTypeface(Typeface.SERIF, Typeface.ITALIC);
            l.addView(sub, Ui.mw());
        }
        StringBuilder meta = new StringBuilder();
        if (!b.optString("source").isEmpty()) meta.append(b.optString("source"));
        if (b.optInt("words", 0) > 0) meta.append(meta.length() > 0 ? " · " : "").append(b.optInt("words")).append(" words");
        if (!b.optString("audio").isEmpty()) meta.append(meta.length() > 0 ? " · " : "").append("\uD83C\uDFA7 ").append(b.optString("audio"));
        if (!b.optString("image_caption").isEmpty()) meta.append(meta.length() > 0 ? " · " : "").append("Photo: ").append(b.optString("image_caption"));
        if (meta.length() > 0) l.addView(Ui.muted(Ui.en(this, meta, Ui.BODY_S)), Ui.mw());
        if (!b.optString("note").isEmpty()) {
            TextView nt = Ui.muted(Ui.en(this, b.optString("note"), Ui.BODY_S));
            nt.setTypeface(null, Typeface.ITALIC);
            l.addView(nt, Ui.mw());
        }
        final java.util.Set<String> boldWords = new java.util.HashSet<>();
        JSONArray bw = b.optJSONArray("bold");
        if (bw != null) for (int i = 0; i < bw.length(); i++) boldWords.add(bw.optString(i).toLowerCase(java.util.Locale.US));
        boolean numbered = b.optBoolean("numbered", true);

        LinearLayout bar = Ui.hbox(this);
        r.play = Ui.button(this, "خواندن متن", R.drawable.ms_play_arrow, Ui.TONAL);
        r.play.setOnClickListener(v -> r.toggle());
        bar.addView(r.play, Ui.ww());
        MaterialButton stop = Ui.iconButton(this, R.drawable.ms_stop, "توقف", false);
        stop.setOnClickListener(v -> r.stop());
        bar.addView(stop, Ui.ww());
        TextView hint = Ui.muted(Ui.fa(this, "نگه‌داشتن روی جمله: ترجمه و تلفظ · زدن روی واژه: معنی", Ui.BODY_S));
        LinearLayout.LayoutParams hp = Ui.weight(1);
        hp.setMarginStart(Ui.dp(this, 8));
        bar.addView(hint, hp);
        l.addView(bar, Ui.margins(Ui.mw(), this, 0, 6, 0, 4));
        if (b.optBoolean("timed", false)) l.addView(com.sivr.c2c.ui.TimerButton.stopwatch(this, b.optInt("words", 0)), Ui.ww());

        JSONArray ps = b.optJSONArray("paragraphs");
        int size = prefs.textSize();
        if (ps != null) for (int i = 0; i < ps.length(); i++) {
            JSONObject p = ps.optJSONObject(i);
            if (p == null) continue;
            JSONArray ss = p.optJSONArray("sentences");
            if (ss == null) continue;
            StringBuilder sb = new StringBuilder();
            String num = numbered && p.has("n") ? p.optString("n") + "  " : "";
            sb.append(num);
            final int firstIdx = r.sentences.size();
            final List<int[]> local = new ArrayList<>();
            for (int k = 0; k < ss.length(); k++) {
                String s = ss.optString(k).trim();
                if (s.isEmpty()) continue;
                if (sb.length() > num.length()) sb.append(' ');
                int st = sb.length();
                sb.append(s);
                local.add(new int[]{st, sb.length()});
                r.sentences.add(s);
            }
            SpannableString sp = new SpannableString(sb);
            if (!num.isEmpty()) {
                sp.setSpan(new StyleSpan(Typeface.BOLD), 0, num.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                sp.setSpan(new RelativeSizeSpan(0.75f), 0, num.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                sp.setSpan(new ForegroundColorSpan(Ui.color(this, com.google.android.material.R.attr.colorPrimary)), 0, num.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            }
            if (!boldWords.isEmpty()) for (Words.Tok w : Words.tokens(sb)) {
                String lw = w.text.toLowerCase(java.util.Locale.US);
                if (boldWords.contains(lw) || boldWords.contains(Words.lookupForm(w.text))) {
                    sp.setSpan(new StyleSpan(Typeface.BOLD), w.start, w.end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                }
            }
            boolean italic = "italic".equals(p.optString("style")) || p.optBoolean("summary", false);
            final TextView tv = Ui.en(this, sp, Ui.BODY_L);
            tv.setText(sp, TextView.BufferType.SPANNABLE);
            tv.setTextSize(size);
            tv.setTypeface(Typeface.SERIF, italic ? Typeface.ITALIC : Typeface.NORMAL);
            if (p.optBoolean("summary", false)) tv.setPadding(Ui.dp(this, 12), 0, 0, 0);
            tv.setLineSpacing(0, 1.35f);
            for (int[] rg : local) { r.views.add(tv); r.ranges.add(rg); }
            TouchText.attach(tv, new TouchText.Listener() {
                public void onTap(TextView v, int off) {
                    Words.Tok w = Words.at(v.getText(), off);
                    if (w != null && sentenceAt(off) >= 0) WordPanel.show(ReaderActivity.this, w.text);
                }
                public void onLongPress(TextView v, int off) {
                    int si = sentenceAt(off);
                    if (si < 0) return;
                    Words.Tok w = Words.at(v.getText(), off);
                    openSentence(r, firstIdx + si, w == null ? null : w.text);
                }
                int sentenceAt(int off) {
                    for (int k = 0; k < local.size(); k++) if (off >= local.get(k)[0] && off <= local.get(k)[1]) return k;
                    return -1;
                }
            });
            l.addView(tv, Ui.margins(Ui.mw(), this, 0, 6, 0, 6));
        }
        readings.add(r);
        return l;
    }

    private void openSentence(final Reading r, int idx, String word) {
        if (playing != null) playing.pause();
        SentencePanel.show(this, r.sentences, idx, word, i -> {
            if (i >= 0) { r.current = i; r.highlight(i); r.scrollTo(i); }
            else r.highlight(-1);
        });
    }

    private View vocab(JSONObject b) {
        MaterialCardView c = Ui.card(this, true);
        LinearLayout l = Ui.vbox(this);
        Ui.pad(l, 16, 10, 16, 10);
        TextView h = Ui.fa(this, "واژه‌ها", Ui.LABEL_L);
        h.setTextColor(Ui.color(this, com.google.android.material.R.attr.colorPrimary));
        l.addView(h, Ui.mw());
        JSONArray items = b.optJSONArray("items");
        if (items != null) for (int i = 0; i < items.length(); i++) {
            final JSONObject it = items.optJSONObject(i);
            if (it == null) continue;
            LinearLayout row = Ui.vbox(this);
            TextView w = Ui.en(this, it.optString("word"), Ui.TITLE_M);
            w.setTypeface(Typeface.DEFAULT_BOLD);
            w.setTextColor(Ui.color(this, com.google.android.material.R.attr.colorPrimary));
            w.setOnClickListener(v -> WordPanel.show(this, it.optString("word")));
            row.addView(w, Ui.mw());
            if (!it.optString("def").isEmpty()) row.addView(Ui.en(this, it.optString("def"), Ui.BODY_M), Ui.mw());
            if (!it.optString("example").isEmpty()) {
                TextView e = Ui.muted(Ui.en(this, "“" + it.optString("example") + "”", Ui.BODY_M));
                e.setTypeface(null, Typeface.ITALIC);
                row.addView(e, Ui.mw());
            }
            l.addView(row, Ui.margins(Ui.mw(), this, 0, 6, 0, 2));
        }
        c.addView(l);
        return c;
    }

    private View table(JSONObject b) {
        android.widget.HorizontalScrollView hs = new android.widget.HorizontalScrollView(this);
        hs.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        TableLayout t = new TableLayout(this);
        t.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        int line = Ui.color(this, com.google.android.material.R.attr.colorOutlineVariant);
        t.setBackgroundColor(line);
        t.setPadding(1, 1, 1, 1);
        JSONArray rows = b.optJSONArray("rows");
        if (rows != null) for (int i = 0; i < rows.length(); i++) {
            JSONArray row = rows.optJSONArray(i);
            if (row == null) continue;
            TableRow tr = new TableRow(this);
            for (int k = 0; k < row.length(); k++) {
                TextView cell = Ui.en(this, row.optString(k), Ui.BODY_M);
                if (i == 0) cell.setTypeface(Typeface.DEFAULT_BOLD);
                cell.setBackgroundColor(Ui.color(this, i == 0 ? com.google.android.material.R.attr.colorSurfaceContainerHigh
                        : com.google.android.material.R.attr.colorSurface));
                cell.setPadding(Ui.dp(this, 10), Ui.dp(this, 6), Ui.dp(this, 10), Ui.dp(this, 6));
                cell.setMaxWidth(Ui.dp(this, 260));
                TableRow.LayoutParams lp = new TableRow.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.MATCH_PARENT);
                lp.setMargins(1, 1, 1, 1);
                tr.addView(cell, lp);
            }
            t.addView(tr);
        }
        hs.addView(t);
        return hs;
    }

    @Override protected void onDestroy() {
        super.onDestroy();
        if (playing != null) Tts.get(this).stopIfOwner(playing);
    }
}
