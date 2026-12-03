package com.sivr.c2c;

import android.content.Context;
import android.content.SharedPreferences;

/** Plain private preferences (MODE_PRIVATE, app-only). The GitHub token is only sent to api.github.com. */
public final class Prefs {
    private final SharedPreferences p;
    public Prefs(Context c) { p = c.getApplicationContext().getSharedPreferences("c2c", Context.MODE_PRIVATE); }

    public String token() { return p.getString("gh_token", "").trim(); }
    public void setToken(String t) { p.edit().putString("gh_token", t == null ? "" : t.trim()).apply(); }

    /** TTS speech rate, 0.5..1.5 (1.0 = normal). */
    public float ttsRate() { return p.getFloat("tts_rate", 0.9f); }
    public void setTtsRate(float r) { p.edit().putFloat("tts_rate", r).apply(); }

    /** Sentence translation: true = online (Google), false = offline (Bergamot). */
    public boolean onlineTranslate() { return p.getBoolean("online_tr", false); }
    public void setOnlineTranslate(boolean b) { p.edit().putBoolean("online_tr", b).apply(); }

    /** Reader text size in sp. */
    public int textSize() { return p.getInt("text_sp", 18); }
    public void setTextSize(int sp) { p.edit().putInt("text_sp", sp).apply(); }

    public String lastUnit() { return p.getString("last_unit", ""); }
    public void setLastUnit(String id) { p.edit().putString("last_unit", id).apply(); }

    public int scrollFor(String unit) { return p.getInt("scroll_" + unit, 0); }
    public void setScrollFor(String unit, int y) { p.edit().putInt("scroll_" + unit, y).apply(); }

    public boolean debug() { return p.getBoolean("debug", false); }
    public void setDebug(boolean b) { p.edit().putBoolean("debug", b).apply(); }
}
