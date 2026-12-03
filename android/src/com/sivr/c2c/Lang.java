package com.sivr.c2c;

import android.content.Context;
import android.content.res.Configuration;

import java.util.Locale;

/** The UI is Persian only (RTL). Book content is English and laid out LTR by the views that show it. */
public final class Lang {
    public static final Locale FA = new Locale("fa", "IR");

    public static Context wrap(Context base) {
        if (!FA.equals(Locale.getDefault())) Locale.setDefault(FA);
        Configuration cfg = new Configuration(base.getResources().getConfiguration());
        cfg.setLocale(FA);
        cfg.setLayoutDirection(FA);
        return base.createConfigurationContext(cfg);
    }

    /** Persian digits. */
    public static String num(long n) { return digits(String.valueOf(n)); }

    public static String digits(String s) {
        StringBuilder b = new StringBuilder(s.length());
        for (int i = 0; i < s.length(); i++) {
            char ch = s.charAt(i);
            if (ch >= '0' && ch <= '9') b.append((char) ('۰' + (ch - '0')));
            else if (ch == '.') b.append('٫');
            else b.append(ch);
        }
        return b.toString();
    }

    public static String size(long bytes) {
        if (bytes <= 0) return "—";
        double mb = bytes / 1048576.0;
        if (mb >= 100) return digits(String.valueOf(Math.round(mb))) + " مگابایت";
        if (mb >= 1) return digits(String.format(Locale.US, "%.1f", mb)) + " مگابایت";
        return digits(String.valueOf(Math.max(1, Math.round(bytes / 1024.0)))) + " کیلوبایت";
    }

    private Lang() {}
}
