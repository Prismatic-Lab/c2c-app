package com.sivr.c2c.engine;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** English word tokens with their character ranges, normalization and the pronunciation diff. */
public final class Words {
    public static final Pattern WORD = Pattern.compile("[A-Za-z0-9]+(?:['’\\-][A-Za-z0-9]+)*");

    public static final class Tok {
        public final String text; public final int start, end;
        Tok(String t, int s, int e) { text = t; start = s; end = e; }
    }

    public static List<Tok> tokens(CharSequence s) {
        List<Tok> out = new ArrayList<>();
        Matcher m = WORD.matcher(s);
        while (m.find()) out.add(new Tok(m.group(), m.start(), m.end()));
        return out;
    }

    /** The word at character offset off, or null. */
    public static Tok at(CharSequence s, int off) {
        for (Tok t : tokens(s)) if (off >= t.start && off < t.end) return t;
        // touching the end of a word counts too
        for (Tok t : tokens(s)) if (off == t.end) return t;
        return null;
    }

    public static String norm(String w) {
        String s = w.toLowerCase(Locale.US).replace('’', '\'');
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (Character.isLetterOrDigit(c) || c == '\'') b.append(c);
        }
        String r = b.toString();
        if (r.endsWith("'s") && r.length() > 2) return r;   // keep possessive: compared as-is
        return r;
    }

    /** Looks up form: lowercase, straight apostrophe, possessive 's stripped. */
    public static String lookupForm(String w) {
        String s = w.toLowerCase(Locale.US).replace('’', '\'');
        if (s.endsWith("'s")) s = s.substring(0, s.length() - 2);
        else if (s.endsWith("s'")) s = s.substring(0, s.length() - 1);
        return s.replaceAll("^[^a-z0-9]+|[^a-z0-9]+$", "");
    }

    public static final class Diff {
        public final List<Tok> target;
        public final boolean[] ok;
        public final int matched;
        public final int score;          // 0..100
        public final String heard;
        Diff(List<Tok> t, boolean[] ok, int matched, String heard) {
            target = t; this.ok = ok; this.matched = matched; this.heard = heard;
            score = t.isEmpty() ? 0 : Math.round(100f * matched / t.size());
        }
    }

    /** Word-level LCS alignment of what was heard against the target sentence. */
    public static Diff diff(String targetText, String heard) {
        List<Tok> t = tokens(targetText);
        List<Tok> h = tokens(heard == null ? "" : heard);
        int n = t.size(), m = h.size();
        String[] a = new String[n], b = new String[m];
        for (int i = 0; i < n; i++) a[i] = norm(t.get(i).text);
        for (int j = 0; j < m; j++) b[j] = norm(h.get(j).text);
        int[][] L = new int[n + 1][m + 1];
        for (int i = n - 1; i >= 0; i--)
            for (int j = m - 1; j >= 0; j--)
                L[i][j] = same(a[i], b[j]) ? L[i + 1][j + 1] + 1 : Math.max(L[i + 1][j], L[i][j + 1]);
        boolean[] ok = new boolean[n];
        int i = 0, j = 0, k = 0;
        while (i < n && j < m) {
            if (same(a[i], b[j])) { ok[i] = true; k++; i++; j++; }
            else if (L[i + 1][j] >= L[i][j + 1]) i++;
            else j++;
        }
        return new Diff(t, ok, k, heard == null ? "" : heard.trim());
    }

    static boolean same(String x, String y) {
        if (x.equals(y)) return true;
        // tolerate a dropped possessive / apostrophe ("john's" ~ "johns")
        return x.replace("'", "").equals(y.replace("'", ""));
    }

    private Words() {}
}
