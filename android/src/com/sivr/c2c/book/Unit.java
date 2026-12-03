package com.sivr.c2c.book;

import com.sivr.c2c.packs.PackManager;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

/** unit.json (schema v1, spec/book-schema.md). Blocks stay JSONObjects; the reader renders them by "type". */
public final class Unit {
    public static final class Section {
        public String id, title, kind;
        public final List<JSONObject> blocks = new ArrayList<>();
    }

    public final File dir;
    public final JSONObject json;
    public final String id, title;
    public final int number;
    public final List<Section> sections = new ArrayList<>();

    public Unit(File dir, JSONObject j) {
        this.dir = dir;
        this.json = j;
        id = j.optString("id");
        title = j.optString("title");
        number = j.optInt("number", 0);
        JSONArray ss = j.optJSONArray("sections");
        if (ss != null) for (int i = 0; i < ss.length(); i++) {
            JSONObject s = ss.optJSONObject(i);
            if (s == null) continue;
            Section sec = new Section();
            sec.id = s.optString("id", "s" + i);
            sec.title = s.optString("title");
            sec.kind = s.optString("kind");
            JSONArray bs = s.optJSONArray("blocks");
            if (bs != null) for (int k = 0; k < bs.length(); k++) {
                JSONObject b = bs.optJSONObject(k);
                if (b != null) sec.blocks.add(b);
            }
            sections.add(sec);
        }
    }

    public static Unit load(File packDir) throws Exception {
        File f = new File(packDir, "unit.json");
        return new Unit(packDir, new JSONObject(PackManager.readText(f)));
    }

    public static boolean isGraded(String kind) {
        return "mcq".equals(kind) || "tf".equals(kind) || "fill".equals(kind) || "match".equals(kind)
                || "odd".equals(kind) || "order".equals(kind);
    }

    /** Number of auto-checked items in the unit. */
    public int gradedCount() {
        int n = 0;
        for (Section s : sections) for (JSONObject b : s.blocks) {
            if (!"exercise".equals(b.optString("type"))) continue;
            JSONArray items = b.optJSONArray("items");
            if (items != null) for (int i = 0; i < items.length(); i++) {
                JSONObject it = items.optJSONObject(i);
                if (it != null && isGraded(it.optString("kind"))) n++;
            }
        }
        return n;
    }
}
