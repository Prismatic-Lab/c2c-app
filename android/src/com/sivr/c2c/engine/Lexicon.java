package com.sivr.c2c.engine;

import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;

import com.sivr.c2c.packs.PackManager;

import org.json.JSONArray;

import java.io.File;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * WordNet 3.1 (dict-wordnet31/wordnet.sqlite) with WordNet's morphy lemmatizer (exception table + suffix rules, ported
 * from packs/test_wordnet.py), and the English-Persian dictionary (dict-enfa/enfa.sqlite). Call from a worker thread.
 */
public final class Lexicon {
    public static final class Sense {
        public String lemma, pos, gloss;
        public List<String> examples = new ArrayList<>(), synonyms = new ArrayList<>();
    }

    public static final class Lemma {
        public final String lemma, pos;   // pos: n v a r
        Lemma(String l, String p) { lemma = l; pos = p; }
    }

    private static Lexicon instance;
    public static synchronized Lexicon get(Context c) {
        if (instance == null) instance = new Lexicon(c.getApplicationContext());
        return instance;
    }

    private final Context ctx;
    private SQLiteDatabase wn, fa;
    private String wnVer, faVer;

    private Lexicon(Context c) { ctx = c; }

    public synchronized boolean hasWordNet() { return wn() != null; }
    public synchronized boolean hasPersian() { return fa() != null; }

    private SQLiteDatabase open(String pack, String file) {
        PackManager pm = PackManager.get(ctx);
        if (!pm.isInstalled(pack)) return null;
        File f = new File(pm.dir(pack), file);
        if (!f.exists()) return null;
        try {
            return SQLiteDatabase.openDatabase(f.getPath(), null, SQLiteDatabase.OPEN_READONLY | SQLiteDatabase.NO_LOCALIZED_COLLATORS);
        } catch (Exception e) { return null; }
    }

    private SQLiteDatabase wn() {
        String v = PackManager.get(ctx).installedVersion(Packs.WORDNET);
        if (v == null) { close(true); return null; }
        if (wn == null || !v.equals(wnVer)) { close(true); wn = open(Packs.WORDNET, "wordnet.sqlite"); wnVer = v; }
        return wn;
    }

    private SQLiteDatabase fa() {
        String v = PackManager.get(ctx).installedVersion(Packs.ENFA);
        if (v == null) { close(false); return null; }
        if (fa == null || !v.equals(faVer)) { close(false); fa = open(Packs.ENFA, "enfa.sqlite"); faVer = v; }
        return fa;
    }

    /** Closes the databases (before a pack is deleted/updated). */
    public synchronized void closeAll() { close(true); close(false); }

    private void close(boolean wordnet) {
        if (wordnet) { if (wn != null) wn.close(); wn = null; wnVer = null; }
        else { if (fa != null) fa.close(); fa = null; faVer = null; }
    }

    // ------------------------------------------------------------------ morphy

    private static final String[][] N = {{"s", ""}, {"ses", "s"}, {"xes", "x"}, {"zes", "z"}, {"ches", "ch"}, {"shes", "sh"}, {"men", "man"}, {"ies", "y"}};
    private static final String[][] V = {{"s", ""}, {"ies", "y"}, {"es", "e"}, {"es", ""}, {"ed", "e"}, {"ed", ""}, {"ing", "e"}, {"ing", ""}};
    private static final String[][] A = {{"er", ""}, {"est", ""}, {"er", "e"}, {"est", "e"}};
    private static final String[][] R = {};
    private static final String POS = "nvar";

    private boolean exists(SQLiteDatabase db, String lemma, String pos) {
        try (Cursor c = db.rawQuery("SELECT 1 FROM words WHERE lemma=? AND pos=? LIMIT 1", new String[]{lemma, pos})) {
            return c.moveToFirst();
        }
    }

    /** Base forms of a word with their parts of speech, in n, v, a, r order. */
    public synchronized List<Lemma> morphy(String word) {
        List<Lemma> out = new ArrayList<>();
        SQLiteDatabase db = wn();
        if (db == null) return out;
        String w = word.toLowerCase(java.util.Locale.US).trim();
        for (int i = 0; i < POS.length(); i++) {
            String p = String.valueOf(POS.charAt(i));
            Set<String> c = new LinkedHashSet<>();
            if (exists(db, w, p)) c.add(w);
            try (Cursor cu = db.rawQuery("SELECT lemma FROM exc WHERE form=? AND pos=?", new String[]{w, p})) {
                while (cu.moveToNext()) c.add(cu.getString(0));
            }
            String[][] rules = p.equals("n") ? N : p.equals("v") ? V : p.equals("a") ? A : R;
            for (String[] r : rules) {
                if (w.endsWith(r[0]) && w.length() > r[0].length()) c.add(w.substring(0, w.length() - r[0].length()) + r[1]);
            }
            for (String x : c) if (exists(db, x, p)) out.add(new Lemma(x, p));
        }
        return out;
    }

    /** Senses of lemma as pos, in frequency order. */
    public synchronized List<Sense> senses(String lemma, String pos) {
        List<Sense> out = new ArrayList<>();
        SQLiteDatabase db = wn();
        if (db == null) return out;
        try (Cursor c = db.rawQuery("SELECT s.pos, s.gloss, s.examples, s.lemmas FROM words w JOIN synsets s ON s.id=w.synset"
                + " WHERE w.lemma=? AND w.pos=? ORDER BY w.sense", new String[]{lemma, pos})) {
            while (c.moveToNext()) {
                Sense s = new Sense();
                s.lemma = lemma;
                s.pos = c.getString(0);
                s.gloss = c.getString(1);
                s.examples = list(c.getString(2));
                for (String l : list(c.getString(3))) if (!l.equalsIgnoreCase(lemma)) s.synonyms.add(l);
                out.add(s);
            }
        }
        return out;
    }

    private static List<String> list(String json) {
        List<String> l = new ArrayList<>();
        if (json == null) return l;
        try {
            JSONArray a = new JSONArray(json);
            for (int i = 0; i < a.length(); i++) l.add(a.optString(i));
        } catch (Exception e) { if (!json.isEmpty()) l.add(json); }
        return l;
    }

    // ------------------------------------------------------------------ Persian

    /** Persian meaning of the word, falling back to its lemmas. Returns {headword, meaning} or null. */
    public synchronized String[] persian(String word, List<Lemma> lemmas) {
        SQLiteDatabase db = fa();
        if (db == null) return null;
        List<String> tries = new ArrayList<>();
        tries.add(word);
        for (Lemma l : lemmas) if (!tries.contains(l.lemma)) tries.add(l.lemma);
        for (String t : tries) {
            StringBuilder sb = new StringBuilder();
            try (Cursor c = db.rawQuery("SELECT meaning FROM entries WHERE word=? LIMIT 4", new String[]{t})) {
                while (c.moveToNext()) { if (sb.length() > 0) sb.append("\n"); sb.append(c.getString(0)); }
            }
            if (sb.length() > 0) return new String[]{t, sb.toString().trim()};
        }
        return null;
    }
}
