package com.bs.cleaner;

import java.io.File;

/** Un fichier (ou dossier vide) trouvé par l'analyse. Sans dépendance Android. */
final class Item {
    static final int DUP = 1, APK = 2, BIG = 4, TEMP = 8, EMPTY = 16, OLD = 32, SIMILAR = 64;

    final File file;      // analyse complète
    final String uri;     // dossier choisi (SAF)
    final String name, path;
    final long size, modified;
    int flags;
    String group;         // doublons : empreinte SHA-256
    boolean keeper;       // copie conseillée à garder
    int simGroup;         // photos similaires
    boolean simBest;
    boolean apkInstalled;
    volatile boolean selected;

    Item(File file, String uri, String name, String path, long size, long modified) {
        this.file = file; this.uri = uri; this.name = name == null ? "(sans nom)" : name;
        this.path = path; this.size = size; this.modified = modified;
    }
    boolean has(int f) { return (flags & f) != 0; }
}
