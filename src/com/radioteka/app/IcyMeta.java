package com.radioteka.app;

import java.io.BufferedInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.Charset;
import java.util.Locale;

/**
 * Reads the ICY "now playing" title out of a stream's metadata blocks.
 *
 * Egyptian stations are inconsistent here: some send nothing at all, some send
 * a generic "ON AIR", some send the station name back. Everything in here is
 * best effort, so a missing header, a dropped connection or junk metadata just
 * ends the thread and the app carries on showing the station name.
 */
public class IcyMeta implements Runnable {

    public interface Listener {
        void onTitle(String title);
    }

    private static final int MAX_TITLE = 160;

    private final String url;
    private final String stationName;
    private final Listener listener;
    private volatile boolean running = true;
    private volatile HttpURLConnection conn;

    public IcyMeta(String url, String stationName, Listener listener) {
        this.url = url;
        this.stationName = stationName;
        this.listener = listener;
    }

    public void stop() {
        running = false;
        HttpURLConnection c = conn;
        if (c != null) {
            try { c.disconnect(); } catch (Exception ignored) {}
        }
    }

    public void run() {
        InputStream in = null;
        try {
            HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
            conn = c;
            c.setConnectTimeout(10000);
            c.setReadTimeout(20000);
            c.setRequestProperty("Icy-MetaData", "1");
            c.setRequestProperty("User-Agent", "Radioteka/1.4");
            c.connect();

            String metaIntHeader = c.getHeaderField("icy-metaint");
            if (metaIntHeader == null) metaIntHeader = c.getHeaderField("Icy-MetaInt");
            if (metaIntHeader == null) return;                 // stream carries no ICY metadata
            int metaInt;
            try {
                metaInt = Integer.parseInt(metaIntHeader.trim());
            } catch (NumberFormatException e) {
                return;
            }
            if (metaInt <= 0 || metaInt > 65536) return;

            in = new BufferedInputStream(c.getInputStream(), 16 * 1024);
            byte[] audio = new byte[4096];
            byte[] len = new byte[1];
            String last = null;

            while (running) {
                int left = metaInt;
                while (left > 0 && running) {
                    int n = in.read(audio, 0, Math.min(audio.length, left));
                    if (n < 0) return;
                    left -= n;
                }
                if (readFully(in, len) < 0) return;
                int metaLen = (len[0] & 0xFF) * 16;
                if (metaLen == 0) continue;                    // no change this block
                byte[] meta = new byte[metaLen];
                if (readFully(in, meta) < 0) return;
                String title = parse(meta);
                if (title != null && !title.equals(last)) {
                    last = title;
                    listener.onTitle(title);
                }
            }
        } catch (Exception ignored) {
            // offline, blocked, or the station dropped the metadata connection
        } finally {
            try { if (in != null) in.close(); } catch (Exception ignored) {}
            HttpURLConnection c = conn;
            if (c != null) {
                try { c.disconnect(); } catch (Exception ignored) {}
            }
        }
    }

    private static int readFully(InputStream in, byte[] buf) throws IOException {
        int off = 0;
        while (off < buf.length) {
            int n = in.read(buf, off, buf.length - off);
            if (n < 0) return -1;
            off += n;
        }
        return off;
    }

    /** Pull StreamTitle out of one metadata block, dropping the generic values. */
    private String parse(byte[] meta) {
        String s = new String(meta, Charset.forName("UTF-8"));
        int i = s.indexOf("StreamTitle='");
        if (i < 0) return null;
        i += "StreamTitle='".length();
        int j = s.indexOf("';", i);
        if (j < 0) j = s.indexOf('\'', i);
        if (j < 0) return null;
        String t = s.substring(i, j).trim();
        if (t.length() == 0 || t.length() > MAX_TITLE) return null;
        String low = t.toLowerCase(Locale.US);
        if (low.equals("on air") || low.equals("onair") || low.equals("on-air")
                || low.equals("live") || low.equals("unknown") || low.equals("no title")) {
            return null;
        }
        if (stationName != null && low.equals(stationName.trim().toLowerCase(Locale.US))) {
            return null;
        }
        return t;
    }
}
