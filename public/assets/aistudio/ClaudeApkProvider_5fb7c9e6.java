package com.jio.jioplay.jiotvplustwo;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.database.Cursor;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import java.io.File;
import java.io.FileNotFoundException;

/** Provides bundled APKs (MicroG) to system package installer securely. */
public class ClaudeApkProvider extends ContentProvider {
    public static final String AUTHORITY = "com.shwet.media.stvplus.apkprovider";

    @Override
    public boolean onCreate() {
        return true;
    }

    @Override
    public Cursor query(Uri uri, String[] projection, String selection, String[] selectionArgs, String sortOrder) {
        return null;
    }

    @Override
    public String getType(Uri uri) {
        return "application/vnd.android.package-archive";
    }

    @Override
    public Uri insert(Uri uri, ContentValues values) {
        return null;
    }

    @Override
    public int delete(Uri uri, String selection, String[] selectionArgs) {
        return 0;
    }

    @Override
    public int update(Uri uri, ContentValues values, String selection, String[] selectionArgs) {
        return 0;
    }

    @Override
    public ParcelFileDescriptor openFile(Uri uri, String mode) throws FileNotFoundException {
        File cacheDir = getContext() != null ? (getContext().getExternalCacheDir() != null ? getContext().getExternalCacheDir() : getContext().getCacheDir()) : null;
        if (cacheDir != null) {
            File file = new File(cacheDir, "microg.apk");
            if (file.exists()) {
                return ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY);
            }
        }
        throw new FileNotFoundException(uri != null ? uri.toString() : "microg.apk");
    }
}

