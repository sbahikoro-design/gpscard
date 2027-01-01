package com.bs.cleaner;

import java.io.*;
import java.util.*;

/** Corbeille : une par mémoire (interne, carte SD), à la racine, avec une fiche par fichier. Java pur. */
final class Trash {
    static final long KEEP = 30 * ScanEngine.DAY;
    static final class Entry { File data, info; String original; long size, date; boolean selected; }

    static File rootOf(File f, List<File> roots) {
        for (File r : roots) if (f.getPath().startsWith(r.getPath() + File.separator)) return r;
        return null;
    }
    static boolean put(File f, List<File> roots, long now) {
        File root = rootOf(f, roots);
        if (root == null) return false;
        File dir = new File(root, ScanEngine.TRASH_DIR);
        if (!dir.isDirectory() && !dir.mkdirs()) return false;
        try { new File(dir, ".nomedia").createNewFile(); } catch (IOException ignored) { }
        String id = UUID.randomUUID().toString();
        File info = new File(dir, id + ".fiche"), data = new File(dir, id + ".data");
        Properties p = new Properties();
        p.setProperty("chemin", f.getPath());
        p.setProperty("taille", Long.toString(f.length()));
        p.setProperty("date", Long.toString(now));
        // La fiche d'abord : un fichier déplacé est toujours restaurable.
        try (OutputStream o = new FileOutputStream(info)) { p.store(o, null); }
        catch (IOException e) { info.delete(); return false; }
        if (f.renameTo(data)) return true;
        info.delete();
        return false;
    }
    static List<Entry> list(List<File> roots) {
        List<Entry> out = new ArrayList<>();
        for (File r : roots) {
            File[] fs = new File(r, ScanEngine.TRASH_DIR).listFiles((d, n) -> n.endsWith(".fiche"));
            if (fs != null) for (File f : fs) {
                Properties p = new Properties();
                try (InputStream in = new FileInputStream(f)) {
                    p.load(in);
                    Entry e = new Entry();
                    e.info = f;
                    e.data = new File(f.getParentFile(), f.getName().replace(".fiche", ".data"));
                    e.original = p.getProperty("chemin");
                    e.date = Long.parseLong(p.getProperty("date"));
                    if (e.original == null || !e.data.exists()) continue;
                    e.size = e.data.length();
                    out.add(e);
                } catch (Exception ignored) { }
            }
        }
        out.sort((a, b) -> Long.compare(b.date, a.date));
        return out;
    }
    /** Remet le fichier à sa place ; renvoie son emplacement, ou null en cas d'échec. */
    static File restore(Entry e) {
        File t = new File(e.original);
        File parent = t.getParentFile();
        if (parent == null || (!parent.isDirectory() && !parent.mkdirs())) return null;
        String n = t.getName(); int dot = n.lastIndexOf('.');
        String base = dot > 0 ? n.substring(0, dot) : n, x = dot > 0 ? n.substring(dot) : "";
        for (int k = 1; t.exists(); k++) t = new File(parent, base + " (restauré " + k + ")" + x);
        if (!e.data.renameTo(t)) return null;
        e.info.delete();
        return t;
    }
    static boolean purge(Entry e) {
        if (!e.data.delete()) return false;
        e.info.delete();
        return true;
    }
    static void expire(List<File> roots, long now) {
        for (Entry e : list(roots)) if (now - e.date > KEEP) purge(e);
    }
}
