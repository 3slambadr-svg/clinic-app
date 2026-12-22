package com.drbadr.clinic;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.provider.OpenableColumns;

import java.io.File;
import java.io.FileNotFoundException;

/**
 * بيسلّم صور الروشتة لباقي التطبيقات (واتساب وغيره) من غير ما نحتاج صلاحية تخزين.
 *
 * ملفات بتتكتب في cacheDir/rx، والتطبيق التاني بياخد content://…/الاسم بصلاحية قراءة مؤقتة
 * (FLAG_GRANT_READ_URI_PERMISSION) مع الـ Intent.
 * لازم يتسجّل في AndroidManifest.xml — التفاصيل في تقرير الشاشة.
 */
public class RxFilesProvider extends ContentProvider {

    public static final String AUTHORITY = "com.drbadr.clinic.rxfiles";

    static File dir(android.content.Context c) {
        File d = new File(c.getCacheDir(), "rx");
        if (!d.exists()) d.mkdirs();
        return d;
    }

    /** content://…/الاسم — بيحوّل اسم الملف لـ URI آمن */
    public static Uri uriFor(String fileName) {
        return Uri.parse("content://" + AUTHORITY + "/" + Uri.encode(fileName));
    }

    @Override public boolean onCreate() { return true; }

    File fileFor(Uri uri) {
        if (getContext() == null) return null;
        String name = uri.getLastPathSegment();
        if (name == null || name.isEmpty()) return null;
        try {
            File d = dir(getContext());
            File f = new File(d, name);
            if (!f.getCanonicalPath().startsWith(d.getCanonicalPath() + File.separator)) return null;
            return f;
        } catch (Exception e) {
            return null;
        }
    }

    @Override
    public Cursor query(Uri uri, String[] projection, String selection, String[] args, String sort) {
        File f = fileFor(uri);
        if (f == null || !f.exists()) return null;
        MatrixCursor c = new MatrixCursor(new String[]{OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE});
        c.addRow(new Object[]{f.getName(), f.length()});
        return c;
    }

    @Override public String getType(Uri uri) { return "image/jpeg"; }

    @Override
    public ParcelFileDescriptor openFile(Uri uri, String mode) throws FileNotFoundException {
        File f = fileFor(uri);
        if (f == null || !f.exists()) throw new FileNotFoundException(uri.toString());
        return ParcelFileDescriptor.open(f, ParcelFileDescriptor.MODE_READ_ONLY);
    }

    @Override public Uri insert(Uri uri, ContentValues values) { throw new UnsupportedOperationException(); }

    @Override public int delete(Uri uri, String selection, String[] args) { return 0; }

    @Override public int update(Uri uri, ContentValues values, String selection, String[] args) {
        throw new UnsupportedOperationException();
    }
}
