package com.bs.cleaner;

import android.content.*;
import android.database.*;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.provider.OpenableColumns;
import android.webkit.MimeTypeMap;
import java.io.*;

/** Ouvre un fichier en lecture seule dans une autre appli (aperçu avant suppression). Non exporté. */
public class OpenProvider extends ContentProvider {
    static Uri uri(File f) {
        return new Uri.Builder().scheme("content").authority("com.bs.cleaner.open").appendPath(f.getPath()).build();
    }
    private static File file(Uri u) { return new File(u.getLastPathSegment()); }
    @Override public boolean onCreate() { return true; }
    @Override public ParcelFileDescriptor openFile(Uri u, String mode) throws FileNotFoundException {
        if (!"r".equals(mode)) throw new FileNotFoundException("Lecture seule");
        return ParcelFileDescriptor.open(file(u), ParcelFileDescriptor.MODE_READ_ONLY);
    }
    @Override public Cursor query(Uri u, String[] p, String s, String[] a, String o) {
        String[] cols = p != null ? p : new String[]{OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE};
        Object[] row = new Object[cols.length];
        for (int i = 0; i < cols.length; i++) {
            if (OpenableColumns.DISPLAY_NAME.equals(cols[i])) row[i] = file(u).getName();
            else if (OpenableColumns.SIZE.equals(cols[i])) row[i] = file(u).length();
        }
        MatrixCursor c = new MatrixCursor(cols, 1); c.addRow(row); return c;
    }
    @Override public String getType(Uri u) {
        String m = MimeTypeMap.getSingleton().getMimeTypeFromExtension(ScanEngine.ext(file(u).getName()));
        return m == null ? "application/octet-stream" : m;
    }
    @Override public Uri insert(Uri u, ContentValues v) { return null; }
    @Override public int delete(Uri u, String s, String[] a) { return 0; }
    @Override public int update(Uri u, ContentValues v, String s, String[] a) { return 0; }
}
