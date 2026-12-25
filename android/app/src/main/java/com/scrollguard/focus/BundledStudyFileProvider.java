package com.scrollguard.focus;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.provider.OpenableColumns;

import java.io.File;
import java.io.FileNotFoundException;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.List;

/** Read-only access to bundled Office references for the user's document viewer. */
public final class BundledStudyFileProvider extends ContentProvider {
    static Uri uriFor(String packageName, String assetPath) {
        if (!valid(assetPath)) throw new IllegalArgumentException("Invalid study file path");
        Uri.Builder uri = new Uri.Builder().scheme("content").authority(packageName + ".studyfiles");
        for (String segment : assetPath.split("/")) uri.appendPath(segment);
        return uri.build();
    }

    private static boolean valid(String path) {
        return path != null && (path.matches("study/s[123]/[A-Za-z0-9_]+\\.(pdf|docx|pptx)")
                || (path.startsWith("library/") && LibraryFiles.validName(path.substring(8))));
    }

    private static String path(Uri uri) {
        List<String> segments = uri.getPathSegments();
        String value = String.join("/", segments);
        if (!valid(value)) throw new IllegalArgumentException("Invalid study file path");
        return value;
    }

    @Override public boolean onCreate() { return true; }

    @Override public String getType(Uri uri) {
        String asset = path(uri);
        if (asset.startsWith("library/")) {
            String ext = asset.substring(asset.lastIndexOf('.') + 1);
            String mime = android.webkit.MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext);
            return mime == null ? "application/octet-stream" : mime;
        }
        if (asset.endsWith(".docx")) return "application/vnd.openxmlformats-officedocument.wordprocessingml.document";
        if (asset.endsWith(".pptx")) return "application/vnd.openxmlformats-officedocument.presentationml.presentation";
        return "application/pdf";
    }

    @Override public synchronized ParcelFileDescriptor openFile(Uri uri, String mode) throws FileNotFoundException {
        if (!"r".equals(mode)) throw new FileNotFoundException("Read-only study file");
        String asset;
        try { asset = path(uri); }
        catch (IllegalArgumentException error) { throw new FileNotFoundException(error.getMessage()); }
        if (asset.startsWith("library/")) return ParcelFileDescriptor.open(
                new File(getContext().getFilesDir(), asset), ParcelFileDescriptor.MODE_READ_ONLY);
        File cache = new File(getContext().getCacheDir(), "study_" + asset.replace('/', '_'));
        try (InputStream input = getContext().getAssets().open(asset);
             FileOutputStream output = new FileOutputStream(cache)) {
            byte[] buffer = new byte[16_384];
            int count;
            while ((count = input.read(buffer)) != -1) output.write(buffer, 0, count);
        } catch (IOException error) {
            throw new FileNotFoundException("Could not open bundled study file: " + error.getMessage());
        }
        return ParcelFileDescriptor.open(cache, ParcelFileDescriptor.MODE_READ_ONLY);
    }

    @Override public Cursor query(Uri uri, String[] projection, String selection,
                                  String[] selectionArgs, String sortOrder) {
        String asset = path(uri);
        String[] columns = projection == null
                ? new String[]{OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE} : projection;
        MatrixCursor result = new MatrixCursor(columns, 1);
        Object[] row = new Object[columns.length];
        for (int i = 0; i < columns.length; i++) {
            if (OpenableColumns.DISPLAY_NAME.equals(columns[i])) row[i] = asset.substring(asset.lastIndexOf('/') + 1);
            else if (OpenableColumns.SIZE.equals(columns[i])) {
                if (asset.startsWith("library/")) { row[i] = new File(getContext().getFilesDir(), asset).length(); continue; }
                try (InputStream input = getContext().getAssets().open(asset)) { row[i] = input.available(); }
                catch (IOException ignored) { row[i] = null; }
            }
        }
        result.addRow(row);
        return result;
    }
    @Override public Uri insert(Uri uri, ContentValues values) { throw new UnsupportedOperationException(); }
    @Override public int delete(Uri uri, String selection, String[] selectionArgs) { throw new UnsupportedOperationException(); }
    @Override public int update(Uri uri, ContentValues values, String selection,
                                String[] selectionArgs) { throw new UnsupportedOperationException(); }
}
