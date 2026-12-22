package com.bsinaly.bsiptv;

import android.util.Xml;

import org.xmlpull.v1.XmlPullParser;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.Set;
import java.util.TimeZone;
import java.util.concurrent.ConcurrentHashMap;
import java.util.zip.GZIPInputStream;

/** Guide des programmes (XMLTV) : « En ce moment » et « À suivre » par chaîne. */
public class Epg {
    public static final long MAX_AGE_MS = 8 * 60 * 60 * 1000L;
    public static final String[] SOURCES = {
            "https://raw.githubusercontent.com/mosesmrima/tv-epg/data/guide.xml.gz",
            "https://epgshare01.online/epgshare01/epg_ripper_FR1.xml.gz"
    };
    static final String UA = "VLC/3.0.20 LibVLC/3.0.20";

    /** Lu par l'interface pendant que le guide se charge en arrière-plan : table sûre entre threads. */
    public static final ConcurrentHashMap<String, Slot> MAP = new ConcurrentHashMap<>();
    public static volatile boolean loaded = false;

    private static final SimpleDateFormat FMT = new SimpleDateFormat("yyyyMMddHHmmss Z", Locale.US);
    private static final SimpleDateFormat FMT_UTC = new SimpleDateFormat("yyyyMMddHHmmss", Locale.US);
    private static final SimpleDateFormat HHMM = new SimpleDateFormat("HH:mm", Locale.FRANCE);

    static {
        FMT_UTC.setTimeZone(TimeZone.getTimeZone("UTC"));
    }

    public static final class Slot {
        public volatile String nowTitle;
        public volatile long nowStart;
        public volatile long nowStop;
        public volatile String nextTitle;
        public volatile long nextStart;
        public volatile long nextStop;
    }

    public static String norm(String s) {
        if (s == null) return "";
        String lower = s.toLowerCase(Locale.US);
        StringBuilder sb = new StringBuilder(lower.length());
        for (int i = 0; i < lower.length(); i++) {
            char c = lower.charAt(i);
            if ((c >= 'a' && c <= 'z') || (c >= '0' && c <= '9')) sb.append(c);
        }
        return sb.toString();
    }

    private static synchronized long parseTime(String s) {
        if (s == null) return 0L;
        String t = s.trim();
        try {
            return FMT.parse(t).getTime();
        } catch (Exception e) {
            try {
                String d = t.replaceAll("[^0-9]", "");
                if (d.length() >= 14) return FMT_UTC.parse(d.substring(0, 14)).getTime();
            } catch (Exception ignored) {
            }
            return 0L;
        }
    }

    public static void loadAll(Set<String> ids, File cacheDir, boolean force) {
        for (String src : SOURCES) {
            try {
                loadOne(src, ids, cacheDir, force);
            } catch (Throwable ignored) {
            }
        }
        loaded = true;
    }

    private static File cacheFile(File dir, String src) {
        return new File(dir, "epg_" + Integer.toHexString(src.hashCode()) + ".gz");
    }

    private static void loadOne(String src, Set<String> ids, File dir, boolean force) throws Exception {
        File cache = dir != null ? cacheFile(dir, src) : null;
        boolean fresh = !force && cache != null && cache.exists() && cache.length() > 1024
                && System.currentTimeMillis() - cache.lastModified() < MAX_AGE_MS;
        if (cache != null && !fresh) {
            File tmp = new File(dir, cache.getName() + ".tmp");
            if (downloadTo(src, tmp)) {
                cache.delete();
                if (!tmp.renameTo(cache)) tmp.delete();
            } else {
                tmp.delete();
            }
        }
        if (cache != null && cache.exists() && cache.length() > 1024) {
            try (InputStream in = new GZIPInputStream(new FileInputStream(cache), 65536)) {
                parse(in, ids);
            }
            return;
        }
        streamParse(src, ids);
    }

    private static HttpURLConnection open(String src) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL(src).openConnection();
        c.setRequestProperty("User-Agent", UA);
        c.setConnectTimeout(20000);
        c.setReadTimeout(60000);
        c.setInstanceFollowRedirects(true);
        c.connect();
        return c;
    }

    private static boolean downloadTo(String src, File out) {
        HttpURLConnection c = null;
        try {
            c = open(src);
            if (c.getResponseCode() / 100 != 2) return false;
            try (InputStream in = c.getInputStream(); FileOutputStream fo = new FileOutputStream(out)) {
                byte[] buf = new byte[65536];
                int n;
                while ((n = in.read(buf)) > 0) fo.write(buf, 0, n);
            }
            return out.length() > 1024;
        } catch (Throwable t) {
            return false;
        } finally {
            if (c != null) c.disconnect();
        }
    }

    private static void streamParse(String src, Set<String> ids) throws Exception {
        HttpURLConnection c = open(src);
        try {
            if (c.getResponseCode() / 100 != 2) return;
            InputStream in = c.getInputStream();
            if (src.endsWith(".gz")) in = new GZIPInputStream(in, 65536);
            try {
                parse(in, ids);
            } finally {
                try { in.close(); } catch (Exception ignored) { }
            }
        } finally {
            c.disconnect();
        }
    }

    public static void parse(InputStream in, Set<String> ids) {
        long now = System.currentTimeMillis();
        try {
            XmlPullParser p = Xml.newPullParser();
            p.setInput(in, null);
            String chan = null, title = null;
            long start = 0, stop = 0;
            boolean inTitle = false, wanted = false;
            int ev = p.getEventType();
            while (ev != XmlPullParser.END_DOCUMENT) {
                if (ev == XmlPullParser.START_TAG) {
                    String n = p.getName();
                    if ("programme".equals(n)) {
                        chan = norm(p.getAttributeValue(null, "channel"));
                        wanted = ids.contains(chan);
                        start = parseTime(p.getAttributeValue(null, "start"));
                        stop = parseTime(p.getAttributeValue(null, "stop"));
                        title = null;
                    } else if ("title".equals(n)) {
                        inTitle = true;
                    }
                } else if (ev == XmlPullParser.TEXT) {
                    if (inTitle && title == null) {
                        String t = p.getText();
                        if (t != null && t.trim().length() > 0) title = t.trim();
                    }
                } else if (ev == XmlPullParser.END_TAG) {
                    String n = p.getName();
                    if ("title".equals(n)) {
                        inTitle = false;
                    } else if ("programme".equals(n) && wanted && title != null && stop > now) {
                        Slot s = MAP.get(chan);
                        if (s == null) {
                            s = new Slot();
                            MAP.put(chan, s);
                        }
                        if (start <= now) {
                            s.nowTitle = title;
                            s.nowStart = start;
                            s.nowStop = stop;
                        } else if (s.nextTitle == null || start < s.nextStart) {
                            s.nextTitle = title;
                            s.nextStart = start;
                            s.nextStop = stop;
                        }
                    }
                }
                ev = p.next();
            }
        } catch (Throwable ignored) {
        }
    }

    public static synchronized String hhmm(long t) {
        try {
            return HHMM.format(new Date(t));
        } catch (Exception e) {
            return "";
        }
    }

    public static Slot get(String id) {
        if (id == null || id.length() == 0) return null;
        Slot s = MAP.get(id);
        if (s == null) return null;
        long now = System.currentTimeMillis();
        if (s.nowTitle != null && s.nowStop > 0 && s.nowStop <= now) {
            // Le programme est fini : le suivant prend sa place
            if (s.nextTitle != null && s.nextStart <= now) {
                s.nowTitle = s.nextTitle;
                s.nowStart = s.nextStart;
                s.nowStop = s.nextStop;
                s.nextTitle = null;
            } else s.nowTitle = null;
        }
        return s.nowTitle == null && s.nextTitle == null ? null : s;
    }

    /** Avancement du programme en cours, sur 1000, ou -1. */
    public static int progress(Slot s) {
        if (s == null || s.nowTitle == null || s.nowStop <= s.nowStart) return -1;
        return (int) Math.max(0, Math.min(1000, (System.currentTimeMillis() - s.nowStart) * 1000 / (s.nowStop - s.nowStart)));
    }
}
