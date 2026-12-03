package com.sivr.c2c.packs;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

/** catalog.json: {"packs":[{id,title_fa,kind,version,url,sha256,size,required,private,repo,tag,asset}]} */
public final class Catalog {
    public static final String URL = "https://github.com/Prismatic-Lab/c2c-packs/releases/download/catalog/catalog.json";

    public static final class Entry {
        public String id, title, kind, version, url, sha256, repo, tag, asset;
        public long size;
        public boolean required, isPrivate;

        public static Entry parse(JSONObject o) {
            Entry e = new Entry();
            e.id = o.optString("id");
            e.title = o.optString("title_fa", e.id);
            e.kind = o.optString("kind", "data");
            e.version = o.optString("version", "0");
            e.url = o.optString("url", "");
            e.sha256 = o.optString("sha256", "").toLowerCase(java.util.Locale.US);
            e.size = o.optLong("size", 0);
            e.required = o.optBoolean("required", false);
            e.isPrivate = o.optBoolean("private", false);
            e.repo = o.optString("repo", "");
            e.tag = o.optString("tag", "");
            e.asset = o.optString("asset", e.id + ".zip");
            return e;
        }

        public boolean isBook() { return "book".equals(kind); }
    }

    public final List<Entry> packs = new ArrayList<>();
    public final String raw;

    public Catalog(String json) throws org.json.JSONException {
        raw = json;
        JSONObject o = new JSONObject(json);
        JSONArray a = o.getJSONArray("packs");
        for (int i = 0; i < a.length(); i++) {
            Entry e = Entry.parse(a.getJSONObject(i));
            if (!e.id.isEmpty()) packs.add(e);
        }
    }

    public Entry find(String id) {
        for (Entry e : packs) if (e.id.equals(id)) return e;
        return null;
    }

    private static final Pattern SPLIT = Pattern.compile("[.\\-_]");

    /** Version compare: numeric parts compared as numbers ("1.10" > "1.9"). */
    public static int compare(String a, String b) {
        if (a == null) a = "";
        if (b == null) b = "";
        String[] x = SPLIT.split(a), y = SPLIT.split(b);
        for (int i = 0; i < Math.max(x.length, y.length); i++) {
            String p = i < x.length ? x[i] : "0", q = i < y.length ? y[i] : "0";
            int c;
            try { c = Long.compare(Long.parseLong(p), Long.parseLong(q)); }
            catch (NumberFormatException ex) { c = p.compareTo(q); }
            if (c != 0) return c;
        }
        return 0;
    }
}
