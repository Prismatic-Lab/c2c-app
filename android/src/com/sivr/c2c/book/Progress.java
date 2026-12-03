package com.sivr.c2c.book;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONObject;

import java.util.Iterator;

/**
 * Per-unit exercise progress: prefs "progress", key = unit id, value = JSON
 * {"&lt;exerciseId&gt;#&lt;itemIndex&gt;": {"ans": ..., "ok": true|false|null, "shown": bool}}.
 */
public final class Progress {
    private final SharedPreferences p;
    public Progress(Context c) { p = c.getApplicationContext().getSharedPreferences("progress", Context.MODE_PRIVATE); }

    public JSONObject unit(String unitId) {
        try { return new JSONObject(p.getString(unitId, "{}")); } catch (Exception e) { return new JSONObject(); }
    }

    public JSONObject item(String unitId, String exId, int idx) {
        JSONObject u = unit(unitId);
        return u.optJSONObject(exId + "#" + idx);
    }

    public void save(String unitId, String exId, int idx, JSONObject state) {
        JSONObject u = unit(unitId);
        try {
            if (state == null) u.remove(exId + "#" + idx); else u.put(exId + "#" + idx, state);
        } catch (Exception ignored) {}
        p.edit().putString(unitId, u.toString()).apply();
    }

    public void resetExercise(String unitId, String exId) {
        JSONObject u = unit(unitId);
        Iterator<String> it = u.keys();
        java.util.List<String> rm = new java.util.ArrayList<>();
        while (it.hasNext()) { String k = it.next(); if (k.startsWith(exId + "#")) rm.add(k); }
        for (String k : rm) u.remove(k);
        p.edit().putString(unitId, u.toString()).apply();
    }

    /** Items answered correctly (graded kinds only). */
    public int correct(String unitId) {
        JSONObject u = unit(unitId);
        int n = 0;
        Iterator<String> it = u.keys();
        while (it.hasNext()) {
            JSONObject s = u.optJSONObject(it.next());
            if (s != null && s.optBoolean("ok", false) && s.optBoolean("graded", true)) n++;
        }
        return n;
    }
}
