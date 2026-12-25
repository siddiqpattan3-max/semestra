package com.scrollguard.focus;

import android.content.Context;
import android.net.Uri;
import java.io.*;
import java.util.Locale;
import java.util.UUID;

/** Private offline copies, exposed only via temporary read grants to the chosen viewer. */
final class LibraryFiles {
    static final long MAX_FILE = 100L * 1024 * 1024;
    static File directory(Context c) throws IOException {
        File dir = new File(c.getFilesDir(), "library");
        if (!dir.isDirectory() && !dir.mkdirs()) throw new IOException("Cannot create offline library");
        return dir;
    }
    static boolean validName(String name) { return name != null && name.matches("[a-f0-9-]{36}\\.(pdf|doc|docx|ppt|pptx|txt|md|jpg|jpeg|png|epub)"); }
    static boolean own(Context c, Uri uri) { return (c.getPackageName() + ".studyfiles").equals(uri.getAuthority()) && uri.getPathSegments().size() == 2 && "library".equals(uri.getPathSegments().get(0)) && validName(uri.getLastPathSegment()); }
    static Uri uri(Context c, String name) { return new Uri.Builder().scheme("content").authority(c.getPackageName() + ".studyfiles").appendPath("library").appendPath(name).build(); }
    static Uri copy(Context c, Uri source) throws IOException {
        if (own(c, source)) return source;
        String name = StudyLibrary.displayName(c, source).toLowerCase(Locale.ROOT);
        String ext = name.contains(".") ? name.substring(name.lastIndexOf('.') + 1) : "";
        if (!ext.matches("pdf|doc|docx|ppt|pptx|txt|md|jpg|jpeg|png|epub")) throw new IOException("Choose a PDF, Office document, text, image or EPUB file.");
        File target = new File(directory(c), UUID.randomUUID() + "." + ext);
        boolean completed = false;
        try (InputStream in = c.getContentResolver().openInputStream(source); OutputStream out = new FileOutputStream(target)) {
            if (in == null) throw new IOException("The file is unavailable");
            byte[] buffer = new byte[32768]; long size = 0; int n;
            while ((n = in.read(buffer)) != -1) { size += n; if (size > MAX_FILE) throw new IOException("Files must be under 100 MB"); out.write(buffer, 0, n); }
            if (size == 0) throw new IOException("This file is empty");
            completed = true;
        } finally { if (!completed) target.delete(); }
        return uri(c, target.getName());
    }
}
