package com.sivr.c2c;

import android.annotation.SuppressLint;
import android.net.Uri;
import android.os.Bundle;
import android.view.ViewGroup;
import android.webkit.JavascriptInterface;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.LinearLayout;

import com.google.android.material.appbar.MaterialToolbar;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.sivr.c2c.exam.ExamStore;

import org.json.JSONObject;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.InputStream;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/**
 * Runs an imported HTML exam in a sandboxed WebView: pages are served only from the exam's own folder under a private
 * origin (https://&lt;id&gt;.exam.c2c/), every other request (network, file://, content://) is refused, and a CSP header
 * blocks outside connections. JS bridge "C2C": submit(json {score,max,answers}), saveState(str), loadState().
 */
public final class ExamActivity extends BaseActivity {
    public static final String EXTRA_ID = "exam";

    private ExamStore store;
    private ExamStore.Exam exam;
    private WebView web;
    private String host;

    static final String CSP = "default-src 'self' data: blob: 'unsafe-inline' 'unsafe-eval'; connect-src 'self'; "
            + "form-action 'none'; frame-src 'self' data: blob:";

    @SuppressLint({"SetJavaScriptEnabled", "AddJavascriptInterface"})
    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        store = new ExamStore(this);
        exam = store.get(String.valueOf(getIntent().getStringExtra(EXTRA_ID)));
        if (exam == null) { finish(); return; }
        host = exam.id.toLowerCase(Locale.US) + ".exam.c2c";

        LinearLayout root = Ui.vbox(this);
        root.setBackgroundColor(Ui.color(this, com.google.android.material.R.attr.colorSurface));
        MaterialToolbar tb = toolbar(exam.title, true);
        root.addView(tb, Ui.mw());
        web = new WebView(this);
        root.addView(web, Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT, 0));
        ((LinearLayout.LayoutParams) web.getLayoutParams()).weight = 1;
        setContentView(root);
        applyInsets(root);

        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setAllowFileAccess(false);
        s.setAllowContentAccess(false);
        s.setGeolocationEnabled(false);
        s.setSupportMultipleWindows(false);
        s.setJavaScriptCanOpenWindowsAutomatically(false);
        s.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);
        s.setMediaPlaybackRequiresUserGesture(false);
        s.setSaveFormData(false);
        web.addJavascriptInterface(new Bridge(), "C2C");
        web.setWebViewClient(new WebViewClient() {
            @Override public WebResourceResponse shouldInterceptRequest(WebView v, WebResourceRequest req) {
                return serve(req.getUrl());
            }
            @Override public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest req) {
                return !host.equals(req.getUrl().getHost());  // no navigation away from the exam
            }
        });
        web.loadUrl("https://" + host + "/index.html");
    }

    private static final Map<String, String> MIME = new HashMap<>();
    static {
        MIME.put("html", "text/html"); MIME.put("htm", "text/html"); MIME.put("js", "text/javascript");
        MIME.put("mjs", "text/javascript"); MIME.put("css", "text/css"); MIME.put("json", "application/json");
        MIME.put("png", "image/png"); MIME.put("jpg", "image/jpeg"); MIME.put("jpeg", "image/jpeg"); MIME.put("gif", "image/gif");
        MIME.put("webp", "image/webp"); MIME.put("svg", "image/svg+xml"); MIME.put("mp3", "audio/mpeg"); MIME.put("ogg", "audio/ogg");
        MIME.put("wav", "audio/wav"); MIME.put("m4a", "audio/mp4"); MIME.put("mp4", "video/mp4"); MIME.put("woff", "font/woff");
        MIME.put("woff2", "font/woff2"); MIME.put("ttf", "font/ttf"); MIME.put("txt", "text/plain");
    }

    private WebResourceResponse serve(Uri u) {
        try {
            if (!"https".equals(u.getScheme()) || !host.equals(u.getHost())) return refuse();
            String path = u.getPath() == null || u.getPath().equals("/") ? "/index.html" : u.getPath();
            File f = new File(exam.dir, path);
            String base = exam.dir.getCanonicalPath() + File.separator;
            if (!f.getCanonicalPath().startsWith(base) || !f.isFile() || f.getName().startsWith(".")) return notFound();
            String n = f.getName().toLowerCase(Locale.US);
            String ext = n.contains(".") ? n.substring(n.lastIndexOf('.') + 1) : "";
            String mime = MIME.containsKey(ext) ? MIME.get(ext) : "application/octet-stream";
            Map<String, String> h = new HashMap<>();
            h.put("Content-Security-Policy", CSP);
            h.put("Cache-Control", "no-store");
            InputStream in = new FileInputStream(f);
            return new WebResourceResponse(mime, mime.startsWith("text/") || mime.endsWith("json") ? "utf-8" : null, 200, "OK", h, in);
        } catch (Exception e) {
            return notFound();
        }
    }

    private static WebResourceResponse refuse() {
        return new WebResourceResponse("text/plain", "utf-8", 403, "Forbidden", new HashMap<String, String>(), new ByteArrayInputStream(new byte[0]));
    }

    private static WebResourceResponse notFound() {
        return new WebResourceResponse("text/plain", "utf-8", 404, "Not Found", new HashMap<String, String>(), new ByteArrayInputStream(new byte[0]));
    }

    final class Bridge {
        @JavascriptInterface public void submit(String json) {
            final JSONObject r = new JSONObject();
            double score = 0, max = 0;
            try {
                JSONObject in = new JSONObject(json);
                score = in.optDouble("score", 0);
                max = in.optDouble("max", 0);
                r.put("time", System.currentTimeMillis());
                r.put("score", score);
                r.put("max", max);
                if (in.has("answers")) r.put("answers", in.get("answers"));
                store.addResult(exam.id, r);
            } catch (Exception e) {
                runOnUiThread(() -> Ui.toast(ExamActivity.this, "نتیجهٔ نامعتبر از آزمون"));
                return;
            }
            final double sc = score, mx = max;
            runOnUiThread(() -> {
                if (isFinishing()) return;
                String pct = mx > 0 ? " (" + Lang.num(Math.round(sc * 100 / mx)) + "٪)" : "";
                new MaterialAlertDialogBuilder(ExamActivity.this)
                        .setTitle("نتیجه ثبت شد")
                        .setMessage("نمره: " + Lang.digits(fmt(sc)) + " از " + Lang.digits(fmt(mx)) + pct)
                        .setPositiveButton("باشه", null)
                        .setNegativeButton("بستن آزمون", (d, w) -> finish())
                        .show();
            });
        }

        @JavascriptInterface public void saveState(String s) { store.saveState(exam.id, s); }
        @JavascriptInterface public String loadState() { return store.loadState(exam.id); }
        @JavascriptInterface public String version() { return "1"; }
        @JavascriptInterface public void close() { runOnUiThread(ExamActivity.this::finish); }
    }

    static String fmt(double d) { return d == Math.rint(d) ? String.valueOf((long) d) : String.format(Locale.US, "%.1f", d); }

    @Override public void onBackPressed() {
        if (web != null && web.canGoBack()) web.goBack(); else super.onBackPressed();
    }

    @Override protected void onDestroy() {
        if (web != null) { web.removeJavascriptInterface("C2C"); web.destroy(); }
        super.onDestroy();
    }
}
