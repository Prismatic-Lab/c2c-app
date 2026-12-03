package com.sivr.c2c.ui;

import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.CompoundButton;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.RadioGroup;
import android.widget.Spinner;
import android.widget.TextView;

import com.google.android.material.button.MaterialButton;
import com.google.android.material.button.MaterialButtonToggleGroup;
import com.google.android.material.card.MaterialCardView;
import com.google.android.material.checkbox.MaterialCheckBox;
import com.google.android.material.chip.Chip;
import com.google.android.material.divider.MaterialDivider;
import com.google.android.material.radiobutton.MaterialRadioButton;
import com.google.android.material.textfield.TextInputEditText;
import com.google.android.material.textfield.TextInputLayout;
import com.sivr.c2c.BaseActivity;
import com.sivr.c2c.Lang;
import com.sivr.c2c.R;
import com.sivr.c2c.Ui;
import com.sivr.c2c.book.Progress;
import com.sivr.c2c.book.Unit;
import com.sivr.c2c.engine.Words;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * One exercise block: every item kind of book-schema v1 (mcq, odd, tf, fill, match, order, open, note), "check",
 * "show answer", "start over", feedback per item and progress saved per unit (book/Progress).
 */
public final class ExerciseView extends LinearLayout {
    public interface Host { void onProgressChanged(); }

    private final BaseActivity act;
    private final JSONObject ex;
    private final String unitId, exId;
    private final Progress progress;
    private final Host host;
    private final List<Item> items = new ArrayList<>();
    private final TextView score;
    private int ok, bad, err;
    private TextView exExplain;

    public ExerciseView(BaseActivity a, String unitId, JSONObject ex, Host host) {
        super(a);
        act = a; this.ex = ex; this.unitId = unitId; this.host = host;
        exId = ex.optString("id", "ex");
        progress = new Progress(a);
        setOrientation(VERTICAL);
        ok = Ui.color(a, com.google.android.material.R.attr.colorPrimary);
        boolean dark = (getResources().getConfiguration().uiMode & android.content.res.Configuration.UI_MODE_NIGHT_MASK)
                == android.content.res.Configuration.UI_MODE_NIGHT_YES;
        ok = dark ? PronounceView.GREEN_DARK : PronounceView.GREEN_LIGHT;
        bad = dark ? PronounceView.RED_DARK : PronounceView.RED_LIGHT;
        err = Ui.color(a, com.google.android.material.R.attr.colorError);

        MaterialCardView card = Ui.card(a, true);
        LinearLayout box = Ui.vbox(a);
        Ui.pad(box, 16, 14, 16, 12);
        card.addView(box);
        addView(card, Ui.mw());

        LinearLayout head = Ui.hbox(a);
        TextView title = Ui.en(a, ex.optString("title"), Ui.TITLE_M);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        head.addView(title, Ui.weight(1));
        head.setLayoutDirection(LAYOUT_DIRECTION_LTR);
        box.addView(head, Ui.mw());
        if (!ex.optString("instruction").isEmpty()) {
            TextView ins = Ui.muted(Ui.en(a, ex.optString("instruction"), Ui.BODY_M));
            ins.setTypeface(null, Typeface.ITALIC);
            box.addView(ins, Ui.margins(Ui.mw(), a, 0, 2, 0, 2));
        }
        String fa = ex.optString("instruction_fa", ex.optString("fa"));
        if (!fa.isEmpty()) box.addView(Ui.muted(Ui.fa(a, fa, Ui.BODY_M)), Ui.margins(Ui.mw(), a, 0, 0, 0, 4));
        int secs = ex.optInt("time_limit", ex.optInt("timed_seconds", 0));
        if (secs > 0) box.addView(TimerButton.countdown(a, secs), Ui.margins(Ui.ww(), a, 0, 4, 0, 4));
        JSONArray choices = ex.optJSONArray("choices");
        if (choices != null && choices.length() > 0) {
            FlowLayout cf = new FlowLayout(a, Ui.dp(a, 6), 0);
            for (int k = 0; k < choices.length(); k++) {
                Chip ch = Ui.chip(a, choices.optString(k), false);
                ch.setTypeface(Typeface.DEFAULT);
                ch.setClickable(false);
                cf.addView(ch);
            }
            box.addView(cf, Ui.margins(Ui.mw(), a, 0, 2, 0, 6));
        }
        exExplain = Ui.muted(Ui.en(a, "", Ui.BODY_M));
        exExplain.setVisibility(GONE);

        JSONArray arr = ex.optJSONArray("items");
        if (arr != null) for (int i = 0; i < arr.length(); i++) {
            JSONObject it = arr.optJSONObject(i);
            if (it == null) continue;
            Item item = make(i, it);
            if (item == null) continue;
            items.add(item);
            if (items.size() > 1) box.addView(new MaterialDivider(a), Ui.margins(Ui.mw(), a, 0, 10, 0, 10));
            box.addView(item.view, Ui.mw());
            JSONObject st = progress.item(unitId, exId, i);
            if (st != null) {
                try { item.restore(st.opt("ans")); } catch (Exception ignored) {}
                if (st.has("ok") && !st.isNull("ok")) item.feedback(st.optBoolean("ok"), false);
                if (st.optBoolean("shown")) item.showAnswer();
            }
        }

        box.addView(exExplain, Ui.margins(Ui.mw(), a, 0, 8, 0, 0));
        LinearLayout actions = Ui.hbox(a);
        actions.setGravity(Gravity.CENTER_VERTICAL | Gravity.START);
        boolean anyGraded = false, anyOpen = false;
        for (Item it : items) { anyGraded |= it.graded; anyOpen |= it.kind.equals("open"); }
        if (anyGraded) {
            MaterialButton check = Ui.button(a, "بررسی", R.drawable.ms_check, Ui.FILLED);
            check.setOnClickListener(new OnClickListener() { public void onClick(View v) { checkAll(); } });
            actions.addView(check, Ui.ww());
        }
        if (anyGraded || anyOpen) {
            MaterialButton show = Ui.button(a, anyGraded ? "نمایش پاسخ" : "پاسخ نمونه", R.drawable.ms_visibility, Ui.TEXT);
            show.setOnClickListener(new OnClickListener() { public void onClick(View v) { showAll(); } });
            actions.addView(show, Ui.ww());
        }
        MaterialButton reset = Ui.iconButton(a, R.drawable.ms_restart_alt, "از نو", false);
        reset.setOnClickListener(new OnClickListener() { public void onClick(View v) { resetAll(); } });
        actions.addView(reset, Ui.ww());
        score = Ui.fa(a, "", Ui.LABEL_L);
        LinearLayout.LayoutParams sp = Ui.weight(1);
        score.setGravity(Gravity.END);
        actions.addView(score, sp);
        box.addView(actions, Ui.margins(Ui.mw(), a, 0, 12, 0, 0));
        updateScore();
    }

    // ------------------------------------------------------------------ actions

    private void checkAll() {
        for (Item it : items) {
            if (!it.graded) {
                if (it.kind.equals("open")) { it.checkOpen(); if (String.valueOf(it.answer()).trim().length() > 0) it.showAnswer(); }
                continue;
            }
            Boolean r = it.check();
            if (r == null) { it.unanswered(); continue; }
            it.feedback(r, true);
            save(it, r, false);
        }
        updateScore();
        host.onProgressChanged();
    }

    private void showAll() {
        if (!ex.optString("explain").isEmpty()) { exExplain.setText(ex.optString("explain")); exExplain.setVisibility(VISIBLE); }
        for (Item it : items) {
            it.showAnswer();
            JSONObject st = progress.item(unitId, exId, it.index);
            try {
                if (st == null) st = new JSONObject();
                st.put("shown", true);
                st.put("graded", it.graded);
                progress.save(unitId, exId, it.index, st);
            } catch (Exception ignored) {}
        }
    }

    private void resetAll() {
        progress.resetExercise(unitId, exId);
        for (Item it : items) it.reset();
        updateScore();
        host.onProgressChanged();
    }

    private void save(Item it, Boolean r, boolean keepShown) {
        try {
            JSONObject st = new JSONObject();
            Object ans = it.answer();
            if (ans != null) st.put("ans", ans);
            if (r != null) st.put("ok", r.booleanValue());
            st.put("graded", it.graded);
            JSONObject old = progress.item(unitId, exId, it.index);
            if (keepShown && old != null && old.optBoolean("shown")) st.put("shown", true);
            progress.save(unitId, exId, it.index, st);
        } catch (Exception ignored) {}
    }

    /** User changed an answer: drop the old verdict, keep the draft. */
    private void changed(Item it) {
        it.clearFeedback();
        save(it, null, true);
        updateScore();
    }

    private void updateScore() {
        int graded = 0, right = 0, checked = 0;
        for (Item it : items) {
            if (!it.graded) continue;
            graded++;
            JSONObject st = progress.item(unitId, exId, it.index);
            if (st != null && st.has("ok")) { checked++; if (st.optBoolean("ok")) right++; }
        }
        if (graded == 0 || checked == 0) { score.setText(""); return; }
        score.setText(Lang.num(right) + " از " + Lang.num(graded) + " درست");
        score.setTextColor(right == graded ? ok : Ui.color(act, com.google.android.material.R.attr.colorOnSurfaceVariant));
    }

    // ------------------------------------------------------------------ items

    abstract class Item {
        final int index;
        final JSONObject it;
        final String kind;
        final boolean graded;
        final LinearLayout view;
        final TextView feedback;

        Item(int index, JSONObject it) {
            this.index = index; this.it = it;
            kind = it.optString("kind");
            graded = Unit.isGraded(kind);
            view = Ui.vbox(act);
            feedback = Ui.fa(act, "", Ui.BODY_M);
            feedback.setVisibility(GONE);
        }

        void addFeedbackView() { view.addView(feedback, Ui.margins(Ui.mw(), act, 0, 6, 0, 0)); }

        abstract Object answer();
        abstract void restore(Object ans) throws Exception;
        /** null = not answered. */
        Boolean check() { return null; }
        void showAnswer() {}
        void markCorrectness(boolean show) {}
        void reset() { clearFeedback(); }
        void checkOpen() {}

        void unanswered() {
            feedback.setVisibility(VISIBLE);
            feedback.setTextColor(Ui.color(act, com.google.android.material.R.attr.colorOnSurfaceVariant));
            feedback.setText("هنوز جواب نداده‌اید.");
        }

        void feedback(boolean right, boolean fresh) {
            feedback.setVisibility(VISIBLE);
            feedback.setTextColor(right ? ok : bad);
            StringBuilder sb = new StringBuilder(right ? "✓ درست" : "✗ نادرست");
            String exp = it.optString("explain"), expFa = it.optString("explain_fa");
            if (!right || fresh) {
                if (!expFa.isEmpty()) sb.append(" — ").append(expFa);
                else if (!exp.isEmpty()) sb.append("\n").append(exp);
            }
            feedback.setText(sb.toString());
            feedback.setTextDirection(TEXT_DIRECTION_FIRST_STRONG);
            markCorrectness(true);
        }

        void clearFeedback() {
            feedback.setVisibility(GONE);
            markCorrectness(false);
        }
    }

    private Item make(int i, JSONObject it) {
        switch (it.optString("kind")) {
            case "mcq": case "odd": return new Choice(i, it);
            case "tf": return new TrueFalse(i, it);
            case "fill": return new Fill(i, it);
            case "match": return new Match(i, it);
            case "order": return new Order(i, it);
            case "open": return new Open(i, it);
            case "note": return new Note(i, it);
        }
        return null;
    }

    /** Question text: LTR, tap a word for the word panel, long-press for the sentence panel. */
    private TextView question(int index, final String q) {
        String num = (index + 1) + ". ";
        final TextView t = Ui.en(act, num + q, Ui.BODY_L);
        final int base = num.length();
        TouchText.attach(t, new TouchText.Listener() {
            public void onTap(TextView v, int off) {
                Words.Tok w = Words.at(q, off - base);
                if (w != null) WordPanel.show(act, w.text);
            }
            public void onLongPress(TextView v, int off) {
                List<String> one = new ArrayList<>();
                one.add(q);
                Words.Tok w = Words.at(q, off - base);
                SentencePanel.show(act, one, 0, w == null ? null : w.text, null);
            }
        });
        return t;
    }

    static List<Integer> ints(JSONArray a) {
        List<Integer> l = new ArrayList<>();
        if (a != null) for (int i = 0; i < a.length(); i++) l.add(a.optInt(i));
        return l;
    }

    /** "a. text" / "1) text" / "(b) text" -> "a" / "1" / "b"; null when the text has no label. */
    static String label(String s) {
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("^\\(?([A-Za-z0-9]{1,2})[.)]\\s").matcher(s);
        if (m.find()) return m.group(1);
        m = java.util.regex.Pattern.compile("^Paragraphs?\\s+(\\d+)\\b").matcher(s);
        return m.find() ? m.group(1) : null;
    }

    /** Loose compare form: lowercase, punctuation/apostrophes dropped, spaces collapsed. */
    static String normalize(String s) {
        String r = s.toLowerCase(Locale.US).replace("’", "").replace("'", "");
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < r.length(); i++) { char c = r.charAt(i); b.append(Character.isLetterOrDigit(c) ? c : ' '); }
        return b.toString().trim().replaceAll("\\s+", " ");
    }

    // mcq / odd ------------------------------------------------------------
    final class Choice extends Item {
        final List<CompoundButton> opts = new ArrayList<>();
        final List<Integer> answer;
        final boolean multi;

        Choice(int i, JSONObject it) {
            super(i, it);
            answer = ints(it.optJSONArray("answer"));
            multi = answer.size() > 1 || it.optBoolean("multi");
            String q = it.optString("q");
            if ("odd".equals(kind) && !q.isEmpty()) {
                view.addView(question(i, q), Ui.mw());
                view.addView(Ui.muted(Ui.fa(act, "واژه‌ای را که به این گروه نمی‌خورد انتخاب کنید.", Ui.BODY_S)), Ui.mw());
            } else if (!q.isEmpty()) view.addView(question(i, q), Ui.mw());
            JSONArray o = it.optJSONArray("options");
            ViewGroup group = multi ? Ui.vbox(act) : new RadioGroup(act);
            group.setLayoutDirection(LAYOUT_DIRECTION_LTR);
            if (o != null) for (int k = 0; k < o.length(); k++) {
                CompoundButton b = multi ? new MaterialCheckBox(act) : new MaterialRadioButton(act);
                b.setText(o.optString(k));
                b.setTextSize(16);
                b.setLayoutDirection(LAYOUT_DIRECTION_LTR);
                b.setTextDirection(TEXT_DIRECTION_LTR);
                b.setId(View.generateViewId());
                b.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
                    public void onCheckedChanged(CompoundButton bb, boolean c) { if (bb.isPressed()) changed(Choice.this); }
                });
                opts.add(b);
                group.addView(b, Ui.mw());
            }
            view.addView(group, Ui.mw());
            addFeedbackView();
        }

        List<Integer> picked() {
            List<Integer> l = new ArrayList<>();
            for (int k = 0; k < opts.size(); k++) if (opts.get(k).isChecked()) l.add(k);
            return l;
        }

        Object answer() { return new JSONArray(picked()); }
        void restore(Object a) { List<Integer> l = ints((JSONArray) a); for (int k : l) if (k < opts.size()) opts.get(k).setChecked(true); }
        Boolean check() {
            List<Integer> p = picked();
            if (p.isEmpty()) return null;
            return new java.util.HashSet<>(p).equals(new java.util.HashSet<>(answer));
        }
        void markCorrectness(boolean show) {
            for (int k = 0; k < opts.size(); k++) {
                CompoundButton b = opts.get(k);
                if (!show) { b.setTextColor(Ui.color(act, com.google.android.material.R.attr.colorOnSurface)); b.setTypeface(null, Typeface.NORMAL); continue; }
                if (b.isChecked()) b.setTextColor(answer.contains(k) ? ok : bad);
            }
        }
        void showAnswer() {
            for (int k = 0; k < opts.size(); k++) if (answer.contains(k)) {
                opts.get(k).setTextColor(ok);
                opts.get(k).setTypeface(null, Typeface.BOLD);
            }
        }
        void reset() { super.reset(); for (CompoundButton b : opts) b.setChecked(false); if (!multi && !opts.isEmpty()) ((RadioGroup) opts.get(0).getParent()).clearCheck(); }
    }

    // tf ---------------------------------------------------------------
    final class TrueFalse extends Item {
        final MaterialButtonToggleGroup tg;
        final MaterialButton t, f;
        final boolean answer;

        TrueFalse(int i, JSONObject it) {
            super(i, it);
            answer = it.optBoolean("answer");
            view.addView(question(i, it.optString("q")), Ui.mw());
            JSONArray labels = it.optJSONArray("labels");
            String lt = labels != null && labels.length() > 0 ? labels.optString(0) : "True";
            String lf = labels != null && labels.length() > 1 ? labels.optString(1) : "False";
            tg = new MaterialButtonToggleGroup(act);
            tg.setSingleSelection(true);
            tg.setLayoutDirection(LAYOUT_DIRECTION_LTR);
            t = Ui.button(act, lt, 0, Ui.OUTLINED);
            f = Ui.button(act, lf, 0, Ui.OUTLINED);
            t.setTypeface(Typeface.DEFAULT);
            f.setTypeface(Typeface.DEFAULT);
            t.setId(View.generateViewId());
            f.setId(View.generateViewId());
            tg.addView(t);
            tg.addView(f);
            tg.addOnButtonCheckedListener(new MaterialButtonToggleGroup.OnButtonCheckedListener() {
                public void onButtonChecked(MaterialButtonToggleGroup g, int id, boolean checked) {
                    if (restoring) return;
                    changed(TrueFalse.this);
                }
            });
            LinearLayout.LayoutParams lp = Ui.margins(Ui.ww(), act, 0, 6, 0, 0);
            lp.gravity = Gravity.LEFT;
            view.addView(tg, lp);
            addFeedbackView();
        }
        boolean restoring;

        Object answer() {
            int c = tg.getCheckedButtonId();
            return c == t.getId() ? Boolean.TRUE : c == f.getId() ? Boolean.FALSE : null;
        }
        void restore(Object a) { restoring = true; if (a instanceof Boolean) tg.check((Boolean) a ? t.getId() : f.getId()); restoring = false; }
        Boolean check() { Object a = answer(); return a == null ? null : ((Boolean) a) == answer; }
        void markCorrectness(boolean show) {
            for (MaterialButton b : new MaterialButton[]{t, f}) {
                b.setStrokeColor(ColorStateList.valueOf(Ui.color(act, com.google.android.material.R.attr.colorOutline)));
                if (show && b.isChecked()) b.setStrokeColor(ColorStateList.valueOf((b == t) == answer ? ok : bad));
            }
        }
        void showAnswer() {
            MaterialButton b = answer ? t : f;
            b.setStrokeColor(ColorStateList.valueOf(ok));
            b.setStrokeWidth(Ui.dp(act, 2));
        }
        void reset() { super.reset(); restoring = true; tg.clearChecked(); restoring = false; t.setStrokeWidth(Ui.dp(act, 1)); f.setStrokeWidth(Ui.dp(act, 1)); }
    }

    // fill -------------------------------------------------------------
    final class Fill extends Item {
        final List<EditText> blanks = new ArrayList<>();
        final List<Chip> bank = new ArrayList<>();
        EditText focused;
        final JSONArray answer, alts;
        boolean restoring;

        Fill(int i, JSONObject it) {
            super(i, it);
            answer = it.optJSONArray("answer");
            alts = it.optJSONArray("alts");
            String q = it.optString("q");
            FlowLayout fl = new FlowLayout(act, Ui.dp(act, 5), Ui.dp(act, 2));
            TextView num = Ui.en(act, (i + 1) + ".", Ui.BODY_L);
            fl.addView(num);
            String[] parts = q.split("___", -1);
            for (int p = 0; p < parts.length; p++) {
                for (final String w : parts[p].trim().split("\\s+")) {
                    if (w.isEmpty()) continue;
                    TextView tv = Ui.en(act, w, Ui.BODY_L);
                    tv.setOnClickListener(new OnClickListener() { public void onClick(View v) { WordPanel.show(act, w); } });
                    fl.addView(tv);
                }
                if (p < parts.length - 1) {
                    final EditText e = new EditText(act);
                    e.setMinWidth(Ui.dp(act, 96));
                    e.setSingleLine(true);
                    e.setTextSize(16);
                    e.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
                    e.setTextDirection(TEXT_DIRECTION_LTR);
                    e.setGravity(Gravity.CENTER);
                    e.setPadding(Ui.dp(act, 6), Ui.dp(act, 2), Ui.dp(act, 6), Ui.dp(act, 6));
                    e.setOnFocusChangeListener(new OnFocusChangeListener() {
                        public void onFocusChange(View v, boolean has) { if (has) focused = e; }
                    });
                    e.addTextChangedListener(new TextWatcher() {
                        public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
                        public void onTextChanged(CharSequence s, int a, int b, int c) {}
                        public void afterTextChanged(Editable s) { if (!restoring) { changed(Fill.this); markBank(); } }
                    });
                    blanks.add(e);
                    fl.addView(e);
                }
            }
            view.addView(fl, Ui.mw());
            JSONArray b = it.optJSONArray("bank");
            if (b != null && b.length() > 0) {
                FlowLayout bf = new FlowLayout(act, Ui.dp(act, 6), 0);
                for (int k = 0; k < b.length(); k++) {
                    final Chip c = Ui.chip(act, b.optString(k), false);
                    c.setTypeface(Typeface.DEFAULT);
                    c.setOnClickListener(new OnClickListener() { public void onClick(View v) { put(c.getText().toString()); } });
                    bank.add(c);
                    bf.addView(c);
                }
                view.addView(bf, Ui.margins(Ui.mw(), act, 0, 4, 0, 0));
            }
            addFeedbackView();
        }

        void put(String w) {
            EditText target = focused;
            if (target == null || target.length() > 0) {
                for (EditText e : blanks) if (e.length() == 0) { target = e; break; }
            }
            if (target == null) target = blanks.isEmpty() ? null : blanks.get(0);
            if (target == null) return;
            target.setText(w);
            int idx = blanks.indexOf(target);
            focused = idx + 1 < blanks.size() ? blanks.get(idx + 1) : target;
        }

        void markBank() {
            for (Chip c : bank) {
                boolean used = false;
                for (EditText e : blanks) if (normalize(e.getText().toString()).equals(normalize(c.getText().toString()))) used = true;
                c.setAlpha(used ? 0.4f : 1f);
            }
        }

        Object answer() {
            JSONArray a = new JSONArray();
            for (EditText e : blanks) a.put(e.getText().toString());
            return a;
        }
        void restore(Object a) {
            restoring = true;
            JSONArray j = (JSONArray) a;
            for (int k = 0; k < blanks.size() && k < j.length(); k++) blanks.get(k).setText(j.optString(k));
            restoring = false;
            markBank();
        }
        boolean blankOk(int k) {
            String v = normalize(blanks.get(k).getText().toString());
            if (answer != null && k < answer.length() && v.equals(normalize(answer.optString(k)))) return true;
            JSONArray al = alts != null ? alts.optJSONArray(k) : null;
            if (al != null) for (int m = 0; m < al.length(); m++) if (v.equals(normalize(al.optString(m)))) return true;
            return false;
        }
        Boolean check() {
            boolean any = false;
            for (EditText e : blanks) if (e.length() > 0) any = true;
            if (!any) return null;
            for (int k = 0; k < blanks.size(); k++) if (!blankOk(k)) return false;
            return true;
        }
        void markCorrectness(boolean show) {
            for (int k = 0; k < blanks.size(); k++) {
                EditText e = blanks.get(k);
                e.setTextColor(!show ? Ui.color(act, com.google.android.material.R.attr.colorOnSurface) : blankOk(k) ? ok : bad);
            }
        }
        void showAnswer() {
            feedback.setVisibility(VISIBLE);
            List<String> s = new ArrayList<>();
            if (answer != null) for (int k = 0; k < answer.length(); k++) s.add(answer.optString(k));
            String prev = feedback.getText().toString();
            String line = "پاسخ: " + android.text.TextUtils.join(" / ", s);
            if (!prev.contains(line)) feedback.setText(prev.isEmpty() ? line : prev + "\n" + line);
            feedback.setTextDirection(TEXT_DIRECTION_FIRST_STRONG);
            if (prev.isEmpty()) feedback.setTextColor(ok);
        }
        void reset() { super.reset(); restoring = true; for (EditText e : blanks) e.setText(""); restoring = false; markBank(); }
    }

    // match ------------------------------------------------------------
    final class Match extends Item {
        final List<Spinner> spinners = new ArrayList<>();
        final List<Integer> answer;
        final List<String> labels = new ArrayList<>();
        final List<Integer> last = new ArrayList<>();
        final JSONArray right;
        boolean restoring;

        Match(int i, JSONObject it) {
            super(i, it);
            answer = ints(it.optJSONArray("answer"));
            JSONArray left = it.optJSONArray("left");
            right = it.optJSONArray("right");
            if (!it.optString("q").isEmpty()) view.addView(question(i, it.optString("q")), Ui.mw());
            else view.addView(Ui.en(act, (i + 1) + ".", Ui.BODY_L), Ui.mw());
            List<String> choices = new ArrayList<>();
            choices.add("—");
            if (right != null) for (int k = 0; k < right.length(); k++) {
                String r = right.optString(k);
                String lb = label(r);
                labels.add(lb != null ? lb : String.valueOf((char) ('a' + k)));
                choices.add(lb != null ? r : (char) ('a' + k) + ". " + r);
            }
            // the right column, listed once
            LinearLayout rl = Ui.vbox(act);
            for (int k = 1; k < choices.size(); k++) rl.addView(Ui.muted(Ui.en(act, choices.get(k), Ui.BODY_M)), Ui.mw());
            view.addView(rl, Ui.margins(Ui.mw(), act, 0, 2, 0, 6));
            if (left != null) for (int k = 0; k < left.length(); k++) {
                LinearLayout row = Ui.hbox(act);
                row.setLayoutDirection(LAYOUT_DIRECTION_LTR);
                String ls = left.optString(k);
                TextView l = Ui.en(act, label(ls) != null ? ls : (k + 1) + ") " + ls, Ui.BODY_L);
                row.addView(l, Ui.weight(1.2f));
                Spinner sp = new Spinner(act);
                ArrayAdapter<String> ad = new ArrayAdapter<String>(act, android.R.layout.simple_spinner_item, choices) {
                    @Override public View getView(int pos, View cv, ViewGroup parent) {
                        TextView v = (TextView) super.getView(pos, cv, parent);
                        String s = getItem(pos);
                        v.setText(pos == 0 ? "—" : labels.get(pos - 1));
                        v.setTextSize(17);
                        v.setGravity(Gravity.CENTER);
                        return v;
                    }
                };
                ad.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
                sp.setAdapter(ad);
                final int row_ = k;
                sp.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
                    public void onItemSelected(AdapterView<?> p, View v, int pos, long id) {
                        if (restoring || pos == last.get(row_)) return;
                        last.set(row_, pos);
                        changed(Match.this);
                    }
                    public void onNothingSelected(AdapterView<?> p) {}
                });
                spinners.add(sp);
                last.add(0);
                row.addView(sp, Ui.lp(Ui.dp(act, 92), ViewGroup.LayoutParams.WRAP_CONTENT));
                view.addView(row, Ui.mw());
            }
            addFeedbackView();
        }

        Object answer() {
            JSONArray a = new JSONArray();
            for (Spinner s : spinners) a.put(s.getSelectedItemPosition() - 1);
            return a;
        }
        void restore(Object a) {
            restoring = true;
            JSONArray j = (JSONArray) a;
            for (int k = 0; k < spinners.size() && k < j.length(); k++) {
                int pos = Math.max(0, Math.min(j.optInt(k) + 1, spinners.get(k).getCount() - 1));
                spinners.get(k).setSelection(pos, false);
                last.set(k, pos);
            }
            restoring = false;
        }
        Boolean check() {
            boolean any = false;
            for (Spinner s : spinners) if (s.getSelectedItemPosition() > 0) any = true;
            if (!any) return null;
            for (int k = 0; k < spinners.size(); k++)
                if (k >= answer.size() || spinners.get(k).getSelectedItemPosition() - 1 != answer.get(k)) return false;
            return true;
        }
        void showAnswer() {
            StringBuilder sb = new StringBuilder();
            JSONArray left = it.optJSONArray("left");
            for (int k = 0; k < answer.size(); k++) {
                String ll = left != null ? label(left.optString(k)) : null;
                int ri = answer.get(k);
                sb.append(k == 0 ? "" : "   ").append(ll != null ? ll : String.valueOf(k + 1)).append("→")
                  .append(ri >= 0 && ri < labels.size() ? labels.get(ri) : "?");
            }
            feedback.setVisibility(VISIBLE);
            String prev = feedback.getText().toString();
            String line = "پاسخ: " + sb;
            if (!prev.contains(line)) feedback.setText(prev.isEmpty() ? line : prev + "\n" + line);
            if (prev.isEmpty()) feedback.setTextColor(ok);
        }
        void reset() { super.reset(); restoring = true; for (int k = 0; k < spinners.size(); k++) { spinners.get(k).setSelection(0, false); last.set(k, 0); } restoring = false; }
    }

    // order --------------------------------------------------------------
    /** answer = the item indexes in the correct order (answer[k] = index of the item that comes k-th). */
    final class Order extends Item {
        final JSONArray texts;
        final List<Integer> answer;
        final List<Integer> cur = new ArrayList<>();
        final LinearLayout list;

        Order(int i, JSONObject it) {
            super(i, it);
            texts = it.optJSONArray("items");
            answer = ints(it.optJSONArray("answer"));
            if (!it.optString("q").isEmpty()) view.addView(question(i, it.optString("q")), Ui.mw());
            else view.addView(Ui.muted(Ui.fa(act, Lang.num(i + 1) + ". با فلش‌ها به ترتیب درست بچینید.", Ui.BODY_M)), Ui.mw());
            for (int k = 0; texts != null && k < texts.length(); k++) cur.add(k);
            list = Ui.vbox(act);
            view.addView(list, Ui.mw());
            addFeedbackView();
            draw();
        }

        void draw() {
            list.removeAllViews();
            for (int pos = 0; pos < cur.size(); pos++) {
                final int p = pos;
                LinearLayout row = Ui.hbox(act);
                row.setLayoutDirection(LAYOUT_DIRECTION_LTR);
                TextView t = Ui.en(act, (pos + 1) + ". " + texts.optString(cur.get(pos)), Ui.BODY_L);
                row.addView(t, Ui.weight(1));
                MaterialButton up = Ui.iconButton(act, R.drawable.ms_expand_more, "بالا", false);
                up.setRotation(180);
                up.setEnabled(pos > 0);
                up.setOnClickListener(new OnClickListener() { public void onClick(View v) { swap(p, p - 1); } });
                MaterialButton dn = Ui.iconButton(act, R.drawable.ms_expand_more, "پایین", false);
                dn.setEnabled(pos < cur.size() - 1);
                dn.setOnClickListener(new OnClickListener() { public void onClick(View v) { swap(p, p + 1); } });
                row.addView(up, Ui.ww());
                row.addView(dn, Ui.ww());
                list.addView(row, Ui.mw());
            }
        }

        void swap(int a, int b) {
            int x = cur.get(a); cur.set(a, cur.get(b)); cur.set(b, x);
            moved = true;
            draw();
            changed(this);
        }
        boolean moved;

        Object answer() { return new JSONArray(cur); }
        void restore(Object a) {
            List<Integer> l = ints((JSONArray) a);
            if (l.size() == cur.size()) { cur.clear(); cur.addAll(l); moved = true; draw(); }
        }
        Boolean check() { return cur.equals(answer); }
        void markCorrectness(boolean show) {
            for (int k = 0; k < list.getChildCount(); k++) {
                TextView t = (TextView) ((LinearLayout) list.getChildAt(k)).getChildAt(0);
                t.setTextColor(!show ? Ui.color(act, com.google.android.material.R.attr.colorOnSurface)
                        : (k < answer.size() && cur.get(k).equals(answer.get(k))) ? ok : bad);
            }
        }
        void showAnswer() {
            cur.clear(); cur.addAll(answer); draw(); markCorrectness(true);
        }
        void reset() { super.reset(); cur.clear(); for (int k = 0; texts != null && k < texts.length(); k++) cur.add(k); draw(); }
    }

    // open ---------------------------------------------------------------
    final class Open extends Item {
        final TextInputEditText edit;
        final TextView model;
        boolean restoring;

        Open(int i, JSONObject it) {
            super(i, it);
            view.addView(question(i, it.optString("q")), Ui.mw());
            TextInputLayout til = new TextInputLayout(act);
            til.setHint("پاسخ شما");
            edit = new TextInputEditText(til.getContext());
            edit.setMinLines(2);
            edit.setTextDirection(TEXT_DIRECTION_LTR);
            edit.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
            til.addView(edit);
            view.addView(til, Ui.margins(Ui.mw(), act, 0, 6, 0, 0));
            edit.addTextChangedListener(new TextWatcher() {
                public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
                public void onTextChanged(CharSequence s, int a, int b, int c) {}
                public void afterTextChanged(Editable s) { if (!restoring) save(Open.this, null, true); }
            });
            LinearLayout row = Ui.hbox(act);
            MaterialButton show = Ui.button(act, "پاسخ نمونه", R.drawable.ms_lightbulb, Ui.TEXT);
            show.setOnClickListener(new OnClickListener() { public void onClick(View v) { checkOpen(); showAnswer(); } });
            row.addView(show, Ui.ww());
            view.addView(row, Ui.mw());
            model = Ui.en(act, "", Ui.BODY_M);
            model.setVisibility(GONE);
            model.setBackground(Ui.rounded(Ui.color(act, com.google.android.material.R.attr.colorSecondaryContainer), Ui.dp(act, 12)));
            model.setTextColor(Ui.color(act, com.google.android.material.R.attr.colorOnSecondaryContainer));
            model.setPadding(Ui.dp(act, 12), Ui.dp(act, 8), Ui.dp(act, 12), Ui.dp(act, 8));
            model.setTextIsSelectable(true);
            view.addView(model, Ui.margins(Ui.mw(), act, 0, 4, 0, 0));
            addFeedbackView();
        }

        Object answer() { return edit.getText() == null ? "" : edit.getText().toString(); }
        void restore(Object a) { restoring = true; edit.setText(String.valueOf(a)); restoring = false; }
        void checkOpen() {
            JSONArray kw = it.optJSONArray("keywords");
            String txt = normalize(String.valueOf(answer()));
            if (txt.isEmpty()) { unanswered(); return; }
            if (kw == null || kw.length() == 0) return;
            int hit = 0;
            for (int k = 0; k < kw.length(); k++) if (txt.contains(normalize(kw.optString(k)))) hit++;
            feedback.setVisibility(VISIBLE);
            feedback.setTextColor(hit > 0 ? ok : Ui.color(act, com.google.android.material.R.attr.colorOnSurfaceVariant));
            feedback.setText("واژه‌های کلیدی به‌کاررفته: " + Lang.num(hit) + " از " + Lang.num(kw.length()));
        }
        void showAnswer() {
            model.setText("Model answer: " + it.optString("model"));
            model.setVisibility(VISIBLE);
        }
        void reset() { super.reset(); restoring = true; edit.setText(""); restoring = false; model.setVisibility(GONE); }
    }

    // note ---------------------------------------------------------------
    final class Note extends Item {
        final MaterialCheckBox done;
        Note(int i, JSONObject it) {
            super(i, it);
            view.addView(question(i, it.optString("q")), Ui.mw());
            done = new MaterialCheckBox(act);
            done.setText("انجام شد");
            done.setTypeface(Ui.font(act, false));
            done.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
                public void onCheckedChanged(CompoundButton b, boolean c) { if (b.isPressed()) save(Note.this, null, false); }
            });
            view.addView(done, Ui.ww());
        }
        Object answer() { return done.isChecked(); }
        void restore(Object a) { done.setChecked(Boolean.TRUE.equals(a)); }
        void reset() { done.setChecked(false); }
    }
}
