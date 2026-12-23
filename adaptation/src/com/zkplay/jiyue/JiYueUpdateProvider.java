package com.zkplay.jiyue;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.database.Cursor;
import android.net.Uri;
import android.os.ParcelFileDescriptor;

import java.io.File;
import java.io.FileNotFoundException;

/** Private, read-only content URI bridge for the already verified downloaded APK. */
public final class JiYueUpdateProvider extends ContentProvider {
    private static final String MIME_APK = "application/vnd.android.package-archive";

    @Override public boolean onCreate() { return true; }

    @Override public String getType(Uri uri) { return MIME_APK; }

    @Override
    public ParcelFileDescriptor openFile(Uri uri, String mode) throws FileNotFoundException {
        if (getContext() == null || uri == null || !"r".equals(mode)) throw new FileNotFoundException("read only");
        String name = uri.getLastPathSegment();
        if (!UpdaterCore.isSafeApkName(name)) throw new FileNotFoundException("not an update APK");
        try {
            File dir = new File(getContext().getCacheDir(), "update").getCanonicalFile();
            File apk = new File(dir, name).getCanonicalFile();
            if (!dir.equals(apk.getParentFile()) || !apk.isFile()) throw new FileNotFoundException("missing verified APK");
            return ParcelFileDescriptor.open(apk, ParcelFileDescriptor.MODE_READ_ONLY);
        } catch (java.io.IOException e) {
            FileNotFoundException missing = new FileNotFoundException(e.getMessage());
            missing.initCause(e);
            throw missing;
        }
    }

    @Override public Cursor query(Uri uri, String[] projection, String selection, String[] args, String sort) { return null; }
    @Override public Uri insert(Uri uri, ContentValues values) { return null; }
    @Override public int update(Uri uri, ContentValues values, String selection, String[] args) { return 0; }
    @Override public int delete(Uri uri, String selection, String[] args) { return 0; }
}
