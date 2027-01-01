package com.bs.cleaner;

import java.io.*;
import java.security.MessageDigest;
import java.util.*;

/** Moteur d'analyse : parcours, classement, doublons. Java pur, testable hors Android. */
final class ScanEngine {
    static final String TRASH_DIR = ".BSCleaner_Corbeille";
    static final long BIG = 50L * 1024 * 1024, MIN_DUP = 10 * 1024, DAY = 86400000L;
    static final int HEAD = 64 * 1024;
    static final int IMAGE = 0, VIDEO = 1, AUDIO = 2, DOC = 3, ARCHIVE = 4, OTHER = 5;

    interface Host {
        InputStream open(Item i) throws IOException;
        void progress(String phase, int files, long bytes);
        boolean cancelled();
        boolean apkInstalled(Item i);
    }
    static final class Result {
        final ArrayList<Item> items = new ArrayList<>();
        final long[] byType = new long[6];
        int files, unreadable;
        long bytes;
        boolean cancelled;
    }

    static String ext(String n) {
        int p = n.lastIndexOf('.');
        return p < 0 ? "" : n.substring(p + 1).toLowerCase(Locale.ROOT);
    }
    static int type(String n) {
        switch (ext(n)) {
            case "jpg": case "jpeg": case "png": case "webp": case "gif": case "heic": case "heif": case "bmp": case "dng": return IMAGE;
            case "mp4": case "mkv": case "3gp": case "avi": case "mov": case "webm": case "m4v": case "ts": return VIDEO;
            case "mp3": case "m4a": case "aac": case "ogg": case "opus": case "wav": case "flac": case "amr": case "wma": return AUDIO;
            case "pdf": case "doc": case "docx": case "xls": case "xlsx": case "ppt": case "pptx": case "txt": case "csv": case "odt": case "ods": case "epub": return DOC;
            case "zip": case "rar": case "7z": case "apk": case "apks": case "xapk": case "tar": case "gz": return ARCHIVE;
            default: return OTHER;
        }
    }

    static Result scanFiles(List<File> roots, Host h, long now) {
        Result r = new Result();
        for (File root : roots) walk(root, root, 0, r, h, now);
        finish(r, h, now);
        return r;
    }

    /** Renvoie vrai si le dossier ne contient rien, ou seulement des dossiers vides. */
    private static boolean walk(File dir, File root, int depth, Result r, Host h, long now) {
        if (h.cancelled() || depth > 60) return false;
        File[] kids = dir.listFiles();
        if (kids == null) { r.unreadable++; return false; }
        boolean empty = true;
        for (File f : kids) {
            if (h.cancelled()) return false;
            String n = f.getName();
            if (f.isDirectory()) {
                if (n.equals(TRASH_DIR)) { empty = false; continue; }
                // Dossiers privés des applis : interdits par Android, jamais touchés.
                if (depth == 1 && dir.getName().equals("Android") && (n.equals("data") || n.equals("obb"))) { empty = false; continue; }
                if (!walk(f, root, depth + 1, r, h, now)) empty = false;
                continue;
            }
            empty = false;
            // Corbeille et fichiers en cours d'Android : ils disparaissent seuls, ne jamais les compter comme copie.
            if (n.startsWith(".trashed-") || n.startsWith(".pending-")) continue;
            add(r, new Item(f, null, n, f.getPath(), f.length(), f.lastModified()), h);
        }
        if (empty && depth > 1 && !inAndroid(dir, root)) {
            Item d = new Item(dir, null, dir.getName(), dir.getPath(), 0, dir.lastModified());
            d.flags = Item.EMPTY;
            r.items.add(d);
        }
        return empty;
    }
    private static boolean inAndroid(File d, File root) {
        return d.getPath().startsWith(new File(root, "Android").getPath() + File.separator);
    }

    static void add(Result r, Item i, Host h) {
        r.items.add(i);
        r.files++; r.bytes += i.size; r.byType[type(i.name)] += i.size;
        if (r.files % 50 == 0) h.progress("Exploration des fichiers", r.files, r.bytes);
    }

    static void finish(Result r, Host h, long now) {
        for (Item i : r.items) {
            if (i.has(Item.EMPTY)) continue;
            classify(i, now);
            if (i.has(Item.APK) && !h.cancelled()) i.apkInstalled = h.apkInstalled(i);
        }
        duplicates(r.items, h);
        r.cancelled = h.cancelled();
        r.items.sort((a, b) -> Long.compare(b.size, a.size));
    }

    static void classify(Item i, long now) {
        String e = ext(i.name), p = i.path.replace('\\', '/');
        boolean dayOld = i.modified > 0 && now - i.modified > DAY;
        if (e.equals("apk") || e.equals("apks") || e.equals("xapk")) i.flags |= Item.APK;
        if (i.size >= BIG) i.flags |= Item.BIG;
        // Plus d'un jour : un téléchargement en cours n'est jamais proposé.
        if (dayOld && (p.contains("/.thumbnails/") || e.equals("tmp") || e.equals("temp") || e.equals("log")
                || e.equals("crdownload") || e.equals("part") || e.equals("partial"))) i.flags |= Item.TEMP;
        if (i.modified > 0 && now - i.modified > 90 * DAY && p.contains("/Download/")) i.flags |= Item.OLD;
    }

    static void duplicates(List<Item> items, Host h) {
        Map<Long, List<Item>> bySize = new HashMap<>();
        for (Item i : items)
            if (i.size >= MIN_DUP && !i.has(Item.EMPTY) && !i.has(Item.TEMP))
                bySize.computeIfAbsent(i.size, k -> new ArrayList<>()).add(i);
        int done = 0; long bytes = 0;
        for (List<Item> same : bySize.values()) {
            if (same.size() < 2) continue;
            // 1) début du fichier, 2) SHA-256 complet uniquement si le début est identique
            Map<String, List<Item>> heads = new HashMap<>();
            for (Item i : same) {
                if (h.cancelled()) return;
                String k = hash(i, h, HEAD);
                if (k != null) heads.computeIfAbsent(k, x -> new ArrayList<>()).add(i);
            }
            for (List<Item> cand : heads.values()) {
                if (cand.size() < 2) continue;
                Map<String, List<Item>> full = new HashMap<>();
                for (Item i : cand) {
                    if (h.cancelled()) return;
                    String k = hash(i, h, Long.MAX_VALUE);
                    done++; bytes += i.size;
                    h.progress("Recherche des doublons", done, bytes);
                    if (k != null) full.computeIfAbsent(k, x -> new ArrayList<>()).add(i);
                }
                for (Map.Entry<String, List<Item>> g : full.entrySet()) if (g.getValue().size() > 1) mark(g.getKey(), g.getValue());
            }
        }
    }
    static void mark(String key, List<Item> g) {
        Item best = g.get(0);
        for (Item i : g) if (rank(i) < rank(best) || (rank(i) == rank(best) && i.modified < best.modified)) best = i;
        for (Item i : g) { i.flags |= Item.DUP; i.group = key; i.keeper = i == best; }
    }
    /** On garde de préférence l'original : appareil photo, puis images, puis le reste. */
    private static int rank(Item i) {
        String p = i.path;
        if (p.contains("/DCIM/")) return 0;
        if (p.contains("/Pictures/") || p.contains("/Documents/") || p.contains("/Music/") || p.contains("/Movies/")) return 1;
        if (p.contains("/Download/")) return 3;
        if (p.contains("/Android/media/") || p.contains("/WhatsApp/")) return 4;
        return 2;
    }
    private static String hash(Item i, Host h, long max) {
        try (InputStream in = h.open(i)) {
            if (in == null) return null;
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] b = new byte[HEAD];
            long left = max; int n;
            while (left > 0 && (n = in.read(b, 0, (int) Math.min(b.length, left))) != -1) {
                if (h.cancelled()) return null;
                md.update(b, 0, n); left -= n;
            }
            return Base64.getEncoder().encodeToString(md.digest());
        } catch (Exception e) { return null; }
    }

    /** Vrai si cocher cet élément condamnerait la dernière copie du fichier. */
    static boolean lastCopy(Item i, List<Item> all) {
        if (!i.has(Item.DUP)) return false;
        for (Item o : all) if (o != i && o.has(Item.DUP) && o.group.equals(i.group) && !o.selected) return false;
        return true;
    }
    /** Sélection sans risque : copies en trop (fichiers courants), temporaires, dossiers vides, APK déjà installés. */
    static boolean safe(Item i) {
        return i.has(Item.TEMP) || i.has(Item.EMPTY) || (i.has(Item.APK) && i.apkInstalled)
                || (i.has(Item.DUP) && !i.keeper && type(i.name) != OTHER);
    }
    static void smartSelect(List<Item> all) {
        for (Item i : all) i.selected = false;
        Map<String, Integer> left = new HashMap<>();
        for (Item i : all) if (i.has(Item.DUP)) left.merge(i.group, 1, Integer::sum);
        for (Item i : all) {
            if (!safe(i)) continue;
            if (i.has(Item.DUP)) {
                if (left.get(i.group) < 2) continue;
                left.merge(i.group, -1, Integer::sum);
            }
            i.selected = true;
        }
    }
    /** Après suppression : un fichier devenu unique n'est plus un doublon. */
    static void regroup(List<Item> all) {
        Map<String, List<Item>> g = new HashMap<>();
        for (Item i : all) if (i.has(Item.DUP)) g.computeIfAbsent(i.group, k -> new ArrayList<>()).add(i);
        for (Map.Entry<String, List<Item>> e : g.entrySet()) {
            if (e.getValue().size() > 1) mark(e.getKey(), e.getValue());
            else for (Item i : e.getValue()) { i.flags &= ~Item.DUP; i.group = null; i.keeper = false; }
        }
        Map<Integer, Integer> s = new HashMap<>();
        for (Item i : all) if (i.has(Item.SIMILAR)) s.merge(i.simGroup, 1, Integer::sum);
        for (Item i : all) if (i.has(Item.SIMILAR) && s.get(i.simGroup) < 2) { i.flags &= ~Item.SIMILAR; i.simBest = false; }
    }

    /** Regroupe les photos dont l'empreinte visuelle est proche. hashes[k]==0 : ignorée. */
    static int similar(List<Item> photos, long[] hashes, float[] ratio, int[] pixels) {
        int group = 0;
        boolean[] used = new boolean[photos.size()];
        for (int a = 0; a < photos.size(); a++) {
            if (used[a] || hashes[a] == 0) continue;
            List<Integer> g = new ArrayList<>(); g.add(a);
            for (int b = a + 1; b < photos.size(); b++)
                if (!used[b] && hashes[b] != 0 && Math.abs(ratio[a] - ratio[b]) < 0.05f && Long.bitCount(hashes[a] ^ hashes[b]) <= 5) g.add(b);
            if (g.size() < 2) continue;
            group++;
            int best = a;
            for (int k : g) if (pixels[k] > pixels[best] || (pixels[k] == pixels[best] && photos.get(k).size > photos.get(best).size)) best = k;
            for (int k : g) { used[k] = true; Item i = photos.get(k); i.flags |= Item.SIMILAR; i.simGroup = group; i.simBest = k == best; }
        }
        return group;
    }
}
