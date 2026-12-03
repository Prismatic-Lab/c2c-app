package com.sivr.c2c;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.Map;

/** Small HTTP helpers (HttpURLConnection, no libraries). */
public final class Net {
    public static final String UA = "C2C-Android/0.1";

    public static HttpURLConnection open(String url, Map<String, String> headers) throws IOException {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setConnectTimeout(20000);
        c.setReadTimeout(30000);
        c.setRequestProperty("User-Agent", UA);
        if (headers != null) for (Map.Entry<String, String> e : headers.entrySet()) c.setRequestProperty(e.getKey(), e.getValue());
        return c;
    }

    /** GET that follows redirects (http->https too). Throws on non-2xx with the status in the message. */
    public static String getString(String url, Map<String, String> headers) throws IOException {
        for (int hop = 0; hop < 6; hop++) {
            HttpURLConnection c = open(url, headers);
            c.setInstanceFollowRedirects(false);
            int code = c.getResponseCode();
            if (code >= 300 && code < 400 && c.getHeaderField("Location") != null) {
                url = new URL(new URL(url), c.getHeaderField("Location")).toString();
                c.disconnect();
                continue;
            }
            if (code < 200 || code >= 300) { c.disconnect(); throw new IOException("HTTP " + code); }
            try (InputStream in = c.getInputStream()) { return new String(readAll(in), "UTF-8"); }
            finally { c.disconnect(); }
        }
        throw new IOException("too many redirects");
    }

    public static byte[] readAll(InputStream in) throws IOException {
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        byte[] b = new byte[16384];
        int n;
        while ((n = in.read(b)) > 0) o.write(b, 0, n);
        return o.toByteArray();
    }

    private Net() {}
}
