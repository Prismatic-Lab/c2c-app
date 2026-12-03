package com.sivr.c2c;

import android.content.Intent;
import android.database.Cursor;
import android.net.Uri;
import android.os.Bundle;
import android.provider.OpenableColumns;
import android.text.InputType;
import android.view.Gravity;
import android.view.Menu;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import com.google.android.material.bottomnavigation.BottomNavigationView;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.card.MaterialCardView;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.materialswitch.MaterialSwitch;
import com.google.android.material.progressindicator.LinearProgressIndicator;
import com.google.android.material.slider.Slider;
import com.google.android.material.textfield.TextInputEditText;
import com.google.android.material.textfield.TextInputLayout;
import com.sivr.c2c.book.Progress;
import com.sivr.c2c.book.Unit;
import com.sivr.c2c.engine.Lexicon;
import com.sivr.c2c.engine.Packs;
import com.sivr.c2c.engine.Translator;
import com.sivr.c2c.exam.ExamStore;
import com.sivr.c2c.packs.Catalog;
import com.sivr.c2c.packs.PackManager;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.InputStream;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Home: Library (units), Packs (pack manager), Exams (imported HTML exams), Settings. */
public final class MainActivity extends BaseActivity implements PackManager.Listener {
    static final int TAB_BOOK = 1, TAB_PACKS = 2, TAB_EXAMS = 3, TAB_SETTINGS = 4;
    static final int REQ_PACK = 11, REQ_EXAM = 12;

    private PackManager pm;
    private FrameLayout body;
    private BottomNavigationView nav;
    private int tab = TAB_BOOK;
    private ScrollView scroll;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        pm = PackManager.get(this);
        LinearLayout root = Ui.vbox(this);
        root.setBackgroundColor(Ui.color(this, com.google.android.material.R.attr.colorSurface));
        body = new FrameLayout(this);
        root.addView(body, Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT, 0));
        ((LinearLayout.LayoutParams) body.getLayoutParams()).weight = 1;
        nav = new BottomNavigationView(this);
        Menu m = nav.getMenu();
        m.add(0, TAB_BOOK, 0, "کتاب").setIcon(R.drawable.ms_menu_book);
        m.add(0, TAB_PACKS, 1, "بسته‌ها").setIcon(R.drawable.ms_inventory_2);
        m.add(0, TAB_EXAMS, 2, "آزمون‌ها").setIcon(R.drawable.ms_quiz);
        m.add(0, TAB_SETTINGS, 3, "تنظیمات").setIcon(R.drawable.ms_settings);
        nav.setOnItemSelectedListener(item -> { show(item.getItemId()); return true; });
        root.addView(nav, Ui.mw());
        setContentView(root);
        applyInsets(root);
        if (b != null) tab = b.getInt("tab", TAB_BOOK);
        nav.setSelectedItemId(tab);
        show(tab);
        pm.refreshCatalog();
        handleTestIntent(getIntent());
    }

    @Override protected void onNewIntent(Intent i) { super.onNewIntent(i); handleTestIntent(i); }

    /** Test hooks (used by the CI emulator flow): --es tab packs|exams|settings, --ez sample true, --ez sample_exam true. */
    private void handleTestIntent(Intent i) {
        if (i == null) return;
        if (i.getBooleanExtra("sample", false)) importSampleUnit();
        if (i.getBooleanExtra("sample_exam", false)) importSampleExam();
        String t = i.getStringExtra("tab");
        if (t != null) {
            int n = "packs".equals(t) ? TAB_PACKS : "exams".equals(t) ? TAB_EXAMS : "settings".equals(t) ? TAB_SETTINGS : TAB_BOOK;
            nav.setSelectedItemId(n);
        }
        if (i.getBooleanExtra("import_ext", false)) importExternal();
        final String ou = i.getStringExtra("open_unit");
        if (ou != null) {
            final String auto = i.getStringExtra("auto");
            body.postDelayed(() -> startActivity(new Intent(this, ReaderActivity.class).putExtra(ReaderActivity.EXTRA_UNIT, ou)
                    .putExtra("auto", auto)), 1500);
        }
        if (i.getBooleanExtra("open_exam", false)) {
            body.postDelayed(() -> {
                List<ExamStore.Exam> l = new ExamStore(this).list();
                if (!l.isEmpty()) startActivity(new Intent(this, ExamActivity.class).putExtra(ExamActivity.EXTRA_ID, l.get(0).id));
            }, 2500);
        }
        if (i.getBooleanExtra("download_all", false)) for (Catalog.Entry e : catalogEntries(false)) if (!pm.isInstalled(e.id)) pm.download(e.id);
    }

    @Override protected void onSaveInstanceState(Bundle o) { super.onSaveInstanceState(o); o.putInt("tab", tab); }

    @Override protected void onResume() { super.onResume(); pm.addListener(this); show(tab); }
    @Override protected void onPause() { super.onPause(); pm.removeListener(this); }

    @Override public void onPacksChanged() {
        if (tab == TAB_BOOK || tab == TAB_PACKS) {
            int y = scroll == null ? 0 : scroll.getScrollY();
            show(tab);
            final int yy = y;
            if (scroll != null) scroll.post(() -> scroll.scrollTo(0, yy));
        }
    }

    private void show(int t) {
        tab = t;
        body.removeAllViews();
        scroll = new ScrollView(this);
        LinearLayout c = Ui.vbox(this);
        Ui.pad(c, 16, 8, 16, 24);
        scroll.addView(c);
        body.addView(scroll, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        if (t == TAB_BOOK) library(c);
        else if (t == TAB_PACKS) packs(c);
        else if (t == TAB_EXAMS) exams(c);
        else settings(c);
    }

    private TextView pageTitle(LinearLayout c, String title, String sub) {
        TextView h = Ui.fa(this, title, Ui.DISPLAY);
        c.addView(h, Ui.margins(Ui.mw(), this, 4, 16, 4, 0));
        if (sub != null) c.addView(Ui.muted(Ui.fa(this, sub, Ui.BODY_M)), Ui.margins(Ui.mw(), this, 4, 0, 4, 12));
        return h;
    }

    // ================================================================== library

    static final class BookItem {
        String id, title;
        int number;
        Catalog.Entry entry;
        boolean installed;
        Unit unit;
    }

    private List<BookItem> books() {
        Map<String, BookItem> map = new LinkedHashMap<>();
        Catalog cat = pm.catalog();
        if (cat != null) for (Catalog.Entry e : cat.packs) if (e.isBook()) {
            BookItem bi = new BookItem();
            bi.id = e.id; bi.title = e.title; bi.entry = e;
            try { bi.number = Integer.parseInt(e.id.replaceAll("\\D+", "")); } catch (Exception ignored) {}
            map.put(e.id, bi);
        }
        for (String id : pm.installedIds()) {
            JSONObject m = pm.manifest(id);
            boolean book = m != null && "book".equals(m.optString("kind")) || new File(pm.dir(id), "unit.json").exists();
            if (!book) continue;
            BookItem bi = map.get(id);
            if (bi == null) { bi = new BookItem(); bi.id = id; bi.title = id; map.put(id, bi); }
            bi.installed = true;
            try { bi.unit = Unit.load(pm.dir(id)); bi.title = bi.unit.title; bi.number = bi.unit.number; } catch (Exception ignored) {}
        }
        List<BookItem> l = new ArrayList<>(map.values());
        java.util.Collections.sort(l, (a, b) -> a.id.compareTo(b.id));
        return l;
    }

    private List<Catalog.Entry> catalogEntries(boolean books) {
        List<Catalog.Entry> l = new ArrayList<>();
        if (pm.catalog() != null) for (Catalog.Entry e : pm.catalog().packs) if (e.isBook() == books) l.add(e);
        return l;
    }

    private void library(LinearLayout c) {
        pageTitle(c, "کاور تو کاور", "Cover to Cover · Level 1");

        // required engines/dictionaries banner
        long need = 0;
        int missing = 0;
        boolean anyBusy = false;
        for (Catalog.Entry e : catalogEntries(false)) if (e.required && !pm.isInstalled(e.id)) {
            missing++; need += e.size;
            anyBusy |= pm.busy(e.id);
        }
        if (missing > 0) {
            MaterialCardView card = Ui.card(this, false);
            card.setCardBackgroundColor(Ui.color(this, com.google.android.material.R.attr.colorPrimaryContainer));
            LinearLayout l = Ui.vbox(this);
            Ui.pad(l, 16, 14, 16, 12);
            TextView t = Ui.fa(this, "ابزارهای یادگیری را دانلود کنید", Ui.TITLE_M);
            t.setTextColor(Ui.color(this, com.google.android.material.R.attr.colorOnPrimaryContainer));
            l.addView(t, Ui.mw());
            TextView d = Ui.fa(this, "ترجمهٔ آفلاین، فرهنگ لغت و آزمون تلفظ به " + Lang.num(missing) + " بسته نیاز دارند (حدود "
                    + Lang.size(need) + "). یک بار دانلود می‌شوند و با به‌روزرسانی برنامه پاک نمی‌شوند.", Ui.BODY_M);
            d.setTextColor(Ui.color(this, com.google.android.material.R.attr.colorOnPrimaryContainer));
            l.addView(d, Ui.margins(Ui.mw(), this, 0, 4, 0, 8));
            MaterialButton btn = Ui.button(this, anyBusy ? "در حال دانلود… (بسته‌ها)" : "دانلود همه", R.drawable.ms_download, Ui.FILLED);
            btn.setOnClickListener(v -> {
                if (!anyBusyNow()) for (Catalog.Entry e : catalogEntries(false)) if (e.required && !pm.isInstalled(e.id)) pm.download(e.id);
                nav.setSelectedItemId(TAB_PACKS);
            });
            l.addView(btn, Ui.ww());
            card.addView(l);
            c.addView(card, Ui.margins(Ui.mw(), this, 0, 4, 0, 12));
        }

        List<BookItem> books = books();
        // continue reading
        String last = new Prefs(this).lastUnit();
        for (final BookItem bi : books) if (bi.installed && bi.id.equals(last) && bi.unit != null) {
            MaterialButton cont = Ui.button(this, "ادامهٔ خواندن: " + bi.unit.title, R.drawable.ms_play_arrow, Ui.TONAL);
            cont.setOnClickListener(v -> openUnit(bi.id));
            c.addView(cont, Ui.margins(Ui.mw(), this, 0, 0, 0, 8));
        }

        TextView h = Ui.fa(this, "واحدها", Ui.TITLE_S);
        h.setTextColor(Ui.color(this, com.google.android.material.R.attr.colorPrimary));
        c.addView(h, Ui.margins(Ui.mw(), this, 4, 8, 4, 6));
        if (books.isEmpty()) {
            TextView e = Ui.muted(Ui.fa(this, pm.catalogLoading() ? "در حال گرفتن فهرست…"
                    : "هنوز واحدی از کتاب منتشر نشده است. وقتی بسته‌های کتاب آماده شوند اینجا می‌آیند.", Ui.BODY_M));
            c.addView(e, Ui.mw());
            MaterialButton imp = Ui.button(this, "وارد کردن بسته از فایل", R.drawable.ms_upload_file, Ui.OUTLINED);
            imp.setOnClickListener(v -> pickPack());
            c.addView(imp, Ui.margins(Ui.ww(), this, 0, 8, 0, 0));
        }
        Progress prog = new Progress(this);
        String token = new Prefs(this).token();
        for (final BookItem bi : books) c.addView(unitCard(bi, prog, token), Ui.margins(Ui.mw(), this, 0, 0, 0, 8));
    }

    private boolean anyBusyNow() {
        for (Catalog.Entry e : catalogEntries(false)) if (pm.busy(e.id)) return true;
        return false;
    }

    private View unitCard(final BookItem bi, Progress prog, String token) {
        MaterialCardView card = Ui.card(this, true);
        LinearLayout row = Ui.hbox(this);
        Ui.pad(row, 14, 12, 14, 12);
        TextView num = Ui.fa(this, bi.number > 0 ? Lang.num(bi.number) : "•", Ui.TITLE_M);
        num.setGravity(Gravity.CENTER);
        num.setTextColor(Ui.color(this, com.google.android.material.R.attr.colorOnSecondaryContainer));
        num.setBackground(Ui.rounded(Ui.color(this, com.google.android.material.R.attr.colorSecondaryContainer), Ui.dp(this, 22)));
        row.addView(num, Ui.lp(Ui.dp(this, 44), Ui.dp(this, 44)));
        LinearLayout mid = Ui.vbox(this);
        LinearLayout.LayoutParams mp = Ui.weight(1);
        mp.setMarginStart(Ui.dp(this, 14));
        row.addView(mid, mp);
        boolean english = bi.unit != null;
        TextView title = english ? Ui.en(this, bi.title, Ui.TITLE_M) : Ui.fa(this, bi.title, Ui.TITLE_M);
        if (english) title.setTextDirection(View.TEXT_DIRECTION_ANY_RTL);
        mid.addView(title, Ui.mw());
        PackManager.State st = pm.state(bi.id);
        if (bi.installed && bi.unit != null) {
            int total = bi.unit.gradedCount(), right = Math.min(total, prog.correct(bi.id));
            LinearProgressIndicator p = new LinearProgressIndicator(this);
            p.setMax(100);
            p.setProgress(total == 0 ? 0 : right * 100 / total);
            mid.addView(p, Ui.margins(Ui.mw(), this, 0, 6, 0, 2));
            String s = total == 0 ? "تمرینی ندارد" : "تمرین‌ها: " + Lang.num(right) + " از " + Lang.num(total) + " درست";
            if (pm.hasUpdate(bi.id)) s += " · نسخهٔ تازه موجود است";
            mid.addView(Ui.muted(Ui.fa(this, s, Ui.BODY_S)), Ui.mw());
            card.setOnClickListener(v -> openUnit(bi.id));
        } else if (st.phase == PackManager.State.DOWNLOADING || st.phase == PackManager.State.INSTALLING) {
            LinearProgressIndicator p = new LinearProgressIndicator(this);
            p.setMax(1000);
            if (st.phase == PackManager.State.INSTALLING || st.total <= 0) p.setIndeterminate(true);
            else p.setProgress((int) (st.done * 1000 / Math.max(1, st.total)));
            mid.addView(p, Ui.margins(Ui.mw(), this, 0, 6, 0, 2));
            mid.addView(Ui.muted(Ui.fa(this, st.phase == PackManager.State.INSTALLING ? "در حال نصب…"
                    : Lang.size(st.done) + " از " + Lang.size(st.total), Ui.BODY_S)), Ui.mw());
        } else {
            boolean locked = bi.entry != null && bi.entry.isPrivate && token.isEmpty();
            String s = st.phase == PackManager.State.ERROR ? st.error : locked ? "برای دانلود، توکن گیت‌هاب را در تنظیمات وارد کنید"
                    : bi.entry != null ? "دانلود نشده · " + Lang.size(bi.entry.size) : "";
            TextView sub = Ui.muted(Ui.fa(this, s, Ui.BODY_S));
            if (st.phase == PackManager.State.ERROR) sub.setTextColor(Ui.color(this, com.google.android.material.R.attr.colorError));
            mid.addView(sub, Ui.mw());
            if (bi.entry != null) {
                MaterialButton dl = Ui.iconButton(this, locked ? R.drawable.ms_lock : R.drawable.ms_download, "دانلود", true);
                dl.setOnClickListener(v -> {
                    if (locked) nav.setSelectedItemId(TAB_SETTINGS); else pm.download(bi.id);
                });
                row.addView(dl, Ui.ww());
                card.setOnClickListener(v -> { if (!locked) pm.download(bi.id); });
            }
        }
        card.addView(row);
        return card;
    }

    private void openUnit(String id) {
        startActivity(new Intent(this, ReaderActivity.class).putExtra(ReaderActivity.EXTRA_UNIT, id));
    }

    // ================================================================== packs

    private void packs(LinearLayout c) {
        pageTitle(c, "بسته‌ها", "محتوا و موتورها جدا از برنامه دانلود می‌شوند؛ به‌روزرسانی برنامه آن‌ها را پاک نمی‌کند.");
        LinearLayout bar = Ui.hbox(this);
        MaterialButton refresh = Ui.button(this, pm.catalogLoading() ? "در حال بررسی…" : "بررسی فهرست", R.drawable.ms_refresh, Ui.TONAL);
        refresh.setEnabled(!pm.catalogLoading());
        refresh.setOnClickListener(v -> pm.refreshCatalog());
        bar.addView(refresh, Ui.ww());
        MaterialButton imp = Ui.button(this, "از فایل", R.drawable.ms_upload_file, Ui.TEXT);
        imp.setOnClickListener(v -> pickPack());
        LinearLayout.LayoutParams ip = Ui.ww();
        ip.setMarginStart(Ui.dp(this, 8));
        bar.addView(imp, ip);
        c.addView(bar, Ui.mw());
        if (pm.catalogError() != null) {
            TextView e = Ui.fa(this, "فهرست تازه گرفته نشد (" + pm.catalogError() + ")؛ فهرست ذخیره‌شده نشان داده می‌شود.", Ui.BODY_S);
            e.setTextColor(Ui.color(this, com.google.android.material.R.attr.colorError));
            c.addView(e, Ui.margins(Ui.mw(), this, 0, 6, 0, 0));
        }
        List<String> shown = new ArrayList<>();
        addPackGroup(c, "موتورها و فرهنگ‌ها", catalogEntries(false), shown);
        addPackGroup(c, "کتاب", catalogEntries(true), shown);
        List<String> others = new ArrayList<>();
        for (String id : pm.installedIds()) if (!shown.contains(id)) others.add(id);
        if (!others.isEmpty()) {
            TextView h = Ui.fa(this, "واردشده از فایل", Ui.TITLE_S);
            h.setTextColor(Ui.color(this, com.google.android.material.R.attr.colorPrimary));
            c.addView(h, Ui.margins(Ui.mw(), this, 4, 18, 4, 6));
            for (String id : others) c.addView(packCard(id, null), Ui.margins(Ui.mw(), this, 0, 0, 0, 8));
        }
        long total = 0;
        for (String id : pm.installedIds()) total += pm.installedSize(id);
        c.addView(Ui.muted(Ui.fa(this, "فضای اشغال‌شده: " + Lang.size(total), Ui.BODY_S)), Ui.margins(Ui.mw(), this, 4, 12, 4, 0));
    }

    private void addPackGroup(LinearLayout c, String title, List<Catalog.Entry> list, List<String> shown) {
        if (list.isEmpty()) return;
        TextView h = Ui.fa(this, title, Ui.TITLE_S);
        h.setTextColor(Ui.color(this, com.google.android.material.R.attr.colorPrimary));
        c.addView(h, Ui.margins(Ui.mw(), this, 4, 18, 4, 6));
        for (Catalog.Entry e : list) { shown.add(e.id); c.addView(packCard(e.id, e), Ui.margins(Ui.mw(), this, 0, 0, 0, 8)); }
    }

    private View packCard(final String id, final Catalog.Entry e) {
        MaterialCardView card = Ui.card(this, true);
        LinearLayout l = Ui.vbox(this);
        Ui.pad(l, 16, 12, 12, 10);
        JSONObject man = pm.manifest(id);
        String title = e != null ? e.title : man != null ? man.optString("title_fa", id) : id;
        l.addView(Ui.fa(this, title, Ui.TITLE_S), Ui.mw());
        PackManager.State st = pm.state(id);
        boolean installed = man != null;
        StringBuilder info = new StringBuilder();
        if (installed) {
            info.append("نصب‌شده · نسخهٔ ").append(Lang.digits(man.optString("version"))).append(" · ").append(Lang.size(pm.installedSize(id)));
            if (pm.hasUpdate(id)) info.append(" · نسخهٔ ").append(Lang.digits(e.version)).append(" آماده است");
        } else if (e != null) {
            long part = pm.partialBytes(id);
            info.append("دانلود نشده · ").append(Lang.size(e.size));
            if (part > 0 && st.phase != PackManager.State.DOWNLOADING) info.append(" · ").append(Lang.size(part)).append(" دانلود شده");
            if (e.isPrivate) info.append(" · خصوصی");
        }
        TextView sub = Ui.muted(Ui.fa(this, info.toString(), Ui.BODY_S));
        l.addView(sub, Ui.mw());
        if (st.phase == PackManager.State.DOWNLOADING || st.phase == PackManager.State.INSTALLING) {
            LinearProgressIndicator p = new LinearProgressIndicator(this);
            p.setMax(1000);
            if (st.phase == PackManager.State.INSTALLING || st.total <= 0) p.setIndeterminate(true);
            else p.setProgress((int) (st.done * 1000 / Math.max(1, st.total)));
            l.addView(p, Ui.margins(Ui.mw(), this, 0, 8, 0, 2));
            l.addView(Ui.muted(Ui.fa(this, st.phase == PackManager.State.INSTALLING ? "بررسی و نصب…"
                    : Lang.size(st.done) + " از " + Lang.size(st.total), Ui.BODY_S)), Ui.mw());
        }
        if (st.phase == PackManager.State.ERROR && st.error != null) {
            TextView er = Ui.fa(this, st.error, Ui.BODY_S);
            er.setTextColor(Ui.color(this, com.google.android.material.R.attr.colorError));
            l.addView(er, Ui.mw());
        }
        LinearLayout acts = Ui.hbox(this);
        if (pm.busy(id)) {
            MaterialButton cancel = Ui.button(this, "لغو", R.drawable.ms_close, Ui.TEXT);
            cancel.setOnClickListener(v -> pm.cancel(id));
            acts.addView(cancel, Ui.ww());
        } else {
            if (!installed && e != null) {
                boolean resume = pm.partialBytes(id) > 0;
                MaterialButton dl = Ui.button(this, resume ? "ادامهٔ دانلود" : "دانلود", R.drawable.ms_download, Ui.TONAL);
                dl.setOnClickListener(v -> pm.download(id));
                acts.addView(dl, Ui.ww());
            }
            if (installed && pm.hasUpdate(id)) {
                MaterialButton up = Ui.button(this, "به‌روزرسانی", R.drawable.ms_update, Ui.TONAL);
                up.setOnClickListener(v -> { beforePackChange(id); pm.download(id); });
                acts.addView(up, Ui.ww());
            }
            if (installed) {
                MaterialButton del = Ui.button(this, "حذف", R.drawable.ms_delete, Ui.TEXT);
                del.setOnClickListener(v -> new MaterialAlertDialogBuilder(this).setTitle("حذف بسته")
                        .setMessage("«" + title + "» پاک شود؟ هر وقت بخواهید دوباره دانلود می‌شود.")
                        .setPositiveButton("حذف", (d, w) -> { beforePackChange(id); pm.delete(id); })
                        .setNegativeButton("انصراف", null).show());
                acts.addView(del, Ui.ww());
            }
        }
        if (acts.getChildCount() > 0) l.addView(acts, Ui.margins(Ui.mw(), this, 0, 6, 0, 0));
        card.addView(l);
        return card;
    }

    /** Releases open databases / models of a pack that is about to be deleted or replaced. */
    private void beforePackChange(String id) {
        if (Packs.WORDNET.equals(id) || Packs.ENFA.equals(id)) new Thread(() -> Lexicon.get(this).closeAll()).start();
        if (Packs.BERGAMOT.equals(id)) Translator.get(this).release();
    }

    private void pickPack() {
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*");
        i.putExtra(Intent.EXTRA_MIME_TYPES, new String[]{"application/zip", "application/json", "application/gzip", "application/octet-stream"});
        try { startActivityForResult(i, REQ_PACK); } catch (Exception ex) { Ui.toast(this, "انتخاب فایل ممکن نیست"); }
    }

    private void pickExam() {
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*");
        i.putExtra(Intent.EXTRA_MIME_TYPES, new String[]{"text/html", "application/zip", "application/octet-stream"});
        try { startActivityForResult(i, REQ_EXAM); } catch (Exception ex) { Ui.toast(this, "انتخاب فایل ممکن نیست"); }
    }

    private String displayName(Uri u) {
        try (Cursor cu = getContentResolver().query(u, new String[]{OpenableColumns.DISPLAY_NAME}, null, null, null)) {
            if (cu != null && cu.moveToFirst()) return cu.getString(0);
        } catch (Exception ignored) {}
        return u.getLastPathSegment();
    }

    @Override protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (res != RESULT_OK || data == null || data.getData() == null) return;
        final Uri u = data.getData();
        final String name = displayName(u);
        new Thread(() -> {
            String msg;
            try {
                if (req == REQ_PACK) msg = "بستهٔ «" + pm.importFrom(u, name) + "» وارد شد";
                else { new ExamStore(this).importUri(u, name); msg = "آزمون وارد شد"; }
            } catch (Exception ex) { msg = "وارد کردن ناموفق بود: " + ex.getMessage(); }
            final String m = msg;
            runOnUiThread(() -> { Ui.toast(this, m); show(tab); });
        }).start();
    }

    /** Debug: the sample unit from assets (testdata/unit-01.json), installed as pack "unit-00-sample". */
    private void importSampleUnit() {
        new Thread(() -> {
            String msg;
            try (InputStream in = getAssets().open("sample/unit-sample.zip")) {
                msg = "واحد نمونه وارد شد: " + pm.importStream(in, "unit-sample.zip");
            } catch (Exception ex) { msg = "خطا: " + ex.getMessage(); }
            final String m = msg;
            runOnUiThread(() -> { Ui.toast(this, m); show(tab); });
        }).start();
    }

    /** Test hook: imports every .zip/.json pushed to Android/data/com.sivr.c2c/files/import/ (adb can write there). */
    private void importExternal() {
        new Thread(() -> {
            File d = getExternalFilesDir("import");
            File[] fs = d == null ? null : d.listFiles();
            int n = 0;
            StringBuilder err = new StringBuilder();
            if (fs != null) for (File f : fs) {
                try (InputStream in = new java.io.FileInputStream(f)) { pm.importStream(in, f.getName()); n++; }
                catch (Exception ex) { err.append(f.getName()).append(": ").append(ex.getMessage()).append("\n"); android.util.Log.e("C2C", "import " + f, ex); }
            }
            final String m = n + " packs imported" + (err.length() > 0 ? "; errors: " + err : "");
            android.util.Log.i("C2C", m);
            runOnUiThread(() -> { Ui.toast(this, m); show(tab); });
        }).start();
    }

    private void importSampleExam() {
        new Thread(() -> {
            String msg;
            try (InputStream in = getAssets().open("exams/sample-exam.html")) {
                new ExamStore(this).importStream(in, "sample-exam.html");
                msg = "آزمون نمونه اضافه شد";
            } catch (Exception ex) { msg = "خطا: " + ex.getMessage(); }
            final String m = msg;
            runOnUiThread(() -> { Ui.toast(this, m); show(tab); });
        }).start();
    }

    // ================================================================== exams

    private void exams(LinearLayout c) {
        pageTitle(c, "آزمون‌ها", "آزمون‌های HTML را از حافظهٔ گوشی وارد کنید؛ بدون اینترنت و جدا از بقیهٔ برنامه اجرا می‌شوند.");
        LinearLayout bar = Ui.hbox(this);
        MaterialButton imp = Ui.button(this, "وارد کردن آزمون", R.drawable.ms_upload_file, Ui.FILLED);
        imp.setOnClickListener(v -> pickExam());
        bar.addView(imp, Ui.ww());
        MaterialButton sample = Ui.button(this, "آزمون نمونه", R.drawable.ms_quiz, Ui.TEXT);
        sample.setOnClickListener(v -> importSampleExam());
        LinearLayout.LayoutParams sp = Ui.ww();
        sp.setMarginStart(Ui.dp(this, 8));
        bar.addView(sample, sp);
        c.addView(bar, Ui.margins(Ui.mw(), this, 0, 0, 0, 12));
        final ExamStore store = new ExamStore(this);
        List<ExamStore.Exam> list = store.list();
        if (list.isEmpty()) c.addView(Ui.muted(Ui.fa(this, "هنوز آزمونی وارد نشده است. قالب فایل در docs/EXAM_FORMAT.md آمده است.", Ui.BODY_M)), Ui.mw());
        for (final ExamStore.Exam ex : list) {
            MaterialCardView card = Ui.card(this, true);
            LinearLayout l = Ui.vbox(this);
            Ui.pad(l, 16, 12, 12, 8);
            l.addView(Ui.fa(this, ex.title, Ui.TITLE_S), Ui.mw());
            JSONArray rs = store.results(ex.id);
            String sub;
            if (rs.length() == 0) sub = "هنوز اجرا نشده";
            else {
                JSONObject lastR = rs.optJSONObject(rs.length() - 1);
                double best = 0;
                for (int i = 0; i < rs.length(); i++) {
                    JSONObject r = rs.optJSONObject(i);
                    if (r.optDouble("max", 0) > 0) best = Math.max(best, r.optDouble("score") / r.optDouble("max"));
                }
                sub = Lang.num(rs.length()) + " بار · آخرین: " + Lang.digits(ExamActivity.fmt(lastR.optDouble("score"))) + " از "
                        + Lang.digits(ExamActivity.fmt(lastR.optDouble("max"))) + " · بهترین: " + Lang.num(Math.round(best * 100)) + "٪";
            }
            l.addView(Ui.muted(Ui.fa(this, sub, Ui.BODY_S)), Ui.mw());
            LinearLayout acts = Ui.hbox(this);
            MaterialButton run = Ui.button(this, "شروع", R.drawable.ms_play_arrow, Ui.TONAL);
            run.setOnClickListener(v -> startActivity(new Intent(this, ExamActivity.class).putExtra(ExamActivity.EXTRA_ID, ex.id)));
            acts.addView(run, Ui.ww());
            if (rs.length() > 0) {
                MaterialButton res = Ui.button(this, "نتیجه‌ها", 0, Ui.TEXT);
                res.setOnClickListener(v -> showResults(ex, store.results(ex.id)));
                acts.addView(res, Ui.ww());
            }
            MaterialButton del = Ui.iconButton(this, R.drawable.ms_delete, "حذف", false);
            del.setOnClickListener(v -> new MaterialAlertDialogBuilder(this).setTitle("حذف آزمون")
                    .setMessage("«" + ex.title + "» و نتیجه‌هایش پاک شود؟")
                    .setPositiveButton("حذف", (d, w) -> { store.delete(ex.id); show(tab); })
                    .setNegativeButton("انصراف", null).show());
            acts.addView(del, Ui.ww());
            l.addView(acts, Ui.margins(Ui.mw(), this, 0, 6, 0, 0));
            card.addView(l);
            c.addView(card, Ui.margins(Ui.mw(), this, 0, 0, 0, 8));
        }
    }

    private void showResults(ExamStore.Exam ex, JSONArray rs) {
        SimpleDateFormat f = new SimpleDateFormat("yyyy/MM/dd HH:mm", Locale.US);
        StringBuilder sb = new StringBuilder();
        for (int i = rs.length() - 1; i >= 0; i--) {
            JSONObject r = rs.optJSONObject(i);
            double mx = r.optDouble("max", 0);
            sb.append(Lang.digits(f.format(new Date(r.optLong("time"))))).append("   ")
              .append(Lang.digits(ExamActivity.fmt(r.optDouble("score")))).append(" از ").append(Lang.digits(ExamActivity.fmt(mx)));
            if (mx > 0) sb.append("  (").append(Lang.num(Math.round(r.optDouble("score") * 100 / mx))).append("٪)");
            sb.append('\n');
        }
        new MaterialAlertDialogBuilder(this).setTitle(ex.title).setMessage(sb.toString().trim()).setPositiveButton("باشه", null).show();
    }

    // ================================================================== settings

    private void settings(LinearLayout c) {
        final Prefs p = new Prefs(this);
        pageTitle(c, "تنظیمات", null);

        section(c, "بسته‌های خصوصی کتاب");
        c.addView(Ui.muted(Ui.fa(this, "واحدهای کتاب در مخزن خصوصی گیت‌هاب هستند. یک توکن (Fine-grained، فقط خواندن Contents مخزن c2c-book) وارد کنید. توکن فقط روی همین گوشی ذخیره و فقط به api.github.com فرستاده می‌شود.", Ui.BODY_S)), Ui.mw());
        TextInputLayout til = new TextInputLayout(this, null, com.google.android.material.R.attr.textInputOutlinedStyle);
        til.setHint("GitHub token");
        til.setEndIconMode(TextInputLayout.END_ICON_PASSWORD_TOGGLE);
        final TextInputEditText tok = new TextInputEditText(til.getContext());
        tok.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        tok.setTextDirection(View.TEXT_DIRECTION_LTR);
        tok.setText(p.token());
        til.addView(tok);
        c.addView(til, Ui.margins(Ui.mw(), this, 0, 8, 0, 0));
        MaterialButton save = Ui.button(this, "ذخیرهٔ توکن", R.drawable.ms_check, Ui.TONAL);
        save.setOnClickListener(v -> { p.setToken(tok.getText() == null ? "" : tok.getText().toString()); Ui.toast(this, "ذخیره شد"); });
        c.addView(save, Ui.margins(Ui.ww(), this, 0, 6, 0, 0));

        section(c, "خواندن با صدا");
        final TextView rateLbl = Ui.fa(this, "", Ui.BODY_M);
        c.addView(rateLbl, Ui.mw());
        Slider rate = new Slider(this);
        rate.setValueFrom(0.5f); rate.setValueTo(1.5f); rate.setStepSize(0.1f);
        rate.setValue(Math.round(p.ttsRate() * 10) / 10f);
        rateLbl.setText("سرعت گفتار: " + Lang.digits(String.format(Locale.US, "%.1f", rate.getValue())) + "×");
        rate.addOnChangeListener((s, v, user) -> {
            p.setTtsRate(v);
            rateLbl.setText("سرعت گفتار: " + Lang.digits(String.format(Locale.US, "%.1f", v)) + "×");
        });
        c.addView(rate, Ui.mw());
        MaterialButton test = Ui.button(this, "شنیدن نمونه", R.drawable.ms_volume_up, Ui.TEXT);
        test.setOnClickListener(v -> com.sivr.c2c.engine.Tts.get(this).speak("This is how the book will sound.", "t", null));
        c.addView(test, Ui.ww());

        section(c, "ترجمه و متن");
        MaterialSwitch online = new MaterialSwitch(this);
        online.setText("ترجمهٔ جمله به‌طور پیش‌فرض آنلاین (گوگل)");
        online.setTypeface(Ui.font(this, false));
        online.setChecked(p.onlineTranslate());
        online.setOnCheckedChangeListener((b, v) -> p.setOnlineTranslate(v));
        c.addView(online, Ui.mw());
        final TextView sizeLbl = Ui.fa(this, "اندازهٔ متن کتاب: " + Lang.num(p.textSize()), Ui.BODY_M);
        c.addView(sizeLbl, Ui.margins(Ui.mw(), this, 0, 8, 0, 0));
        Slider size = new Slider(this);
        size.setValueFrom(14); size.setValueTo(28); size.setStepSize(1);
        size.setValue(Math.max(14, Math.min(28, p.textSize())));
        size.addOnChangeListener((s, v, user) -> { p.setTextSize((int) v); sizeLbl.setText("اندازهٔ متن کتاب: " + Lang.num((int) v)); });
        c.addView(size, Ui.mw());

        section(c, "ابزار آزمایشی");
        MaterialButton imp = Ui.button(this, "وارد کردن بسته از فایل", R.drawable.ms_upload_file, Ui.OUTLINED);
        imp.setOnClickListener(v -> pickPack());
        c.addView(imp, Ui.ww());
        MaterialButton sample = Ui.button(this, "افزودن واحد نمونه (آزمایشی)", R.drawable.ms_menu_book, Ui.OUTLINED);
        sample.setOnClickListener(v -> importSampleUnit());
        c.addView(sample, Ui.margins(Ui.ww(), this, 0, 6, 0, 0));
        final File crash = new File(getFilesDir(), "crash.txt");
        if (crash.exists()) {
            MaterialButton cr = Ui.button(this, "آخرین خطای برنامه", R.drawable.ms_cancel, Ui.TEXT);
            cr.setOnClickListener(v -> {
                String s;
                try { s = PackManager.readText(crash); } catch (Exception ex) { s = ex.toString(); }
                new MaterialAlertDialogBuilder(this).setMessage(s).setPositiveButton("پاک کن", (d, w) -> { crash.delete(); show(tab); })
                        .setNegativeButton("بستن", null).show();
            });
            c.addView(cr, Ui.ww());
        }

        String ver = "";
        try { ver = getPackageManager().getPackageInfo(getPackageName(), 0).versionName; } catch (Exception ignored) {}
        c.addView(Ui.muted(Ui.fa(this, "کاور تو کاور " + Lang.digits(ver) + " · WordNet 3.1 (Princeton) · Bergamot/Firefox (MPL-2.0) · tinyasr (GPL-3.0) · فرهنگ انگلیسی-فارسی (MIT)", Ui.BODY_S)),
                Ui.margins(Ui.mw(), this, 0, 24, 0, 0));
    }

    private void section(LinearLayout c, String t) {
        TextView h = Ui.fa(this, t, Ui.TITLE_S);
        h.setTextColor(Ui.color(this, com.google.android.material.R.attr.colorPrimary));
        c.addView(h, Ui.margins(Ui.mw(), this, 4, 22, 4, 6));
    }
}
