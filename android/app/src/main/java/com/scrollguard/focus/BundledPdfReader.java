package com.scrollguard.focus;

import android.app.Activity;
import android.app.AlertDialog;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.ColorMatrixColorFilter;
import android.graphics.pdf.PdfRenderer;
import android.os.ParcelFileDescriptor;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.Collections;
import java.util.HashSet;
import java.util.Set;

/** On-demand, offline PDF reader; renders one page at a time with night mode, scrubber, and bookmarks. */
final class BundledPdfReader {
    private static final ColorMatrixColorFilter NIGHT_FILTER = new ColorMatrixColorFilter(new float[]{
            -1f, 0f, 0f, 0f, 238f,
            0f, -1f, 0f, 0f, 238f,
            0f, 0f, -1f, 0f, 238f,
            0f, 0f, 0f, 1f, 0f
    });

    private BundledPdfReader() { }

    static AlertDialog show(Activity activity, String assetPath, String title) throws IOException {
        return show(activity, assetPath, title, "");
    }

    static AlertDialog show(Activity activity, String assetPath, String title, String subject) throws IOException {
        if (!assetPath.matches("study/s[123]/[A-Za-z0-9_]+\\.pdf")) throw new IOException("Invalid study file path.");
        File cached = new File(activity.getCacheDir(), assetPath.replace('/', '_'));
        if (!cached.isFile() || cached.length() == 0) {
            try (InputStream input = activity.getAssets().open(assetPath); FileOutputStream output = new FileOutputStream(cached)) {
                byte[] buffer = new byte[16_384];
                int count;
                while ((count = input.read(buffer)) != -1) output.write(buffer, 0, count);
            }
        }
        ParcelFileDescriptor descriptor = ParcelFileDescriptor.open(cached, ParcelFileDescriptor.MODE_READ_ONLY);
        return showDocument(activity, descriptor, title, assetPath, subject);
    }

    static AlertDialog showUri(Activity activity, android.net.Uri uri, String title) throws IOException {
        return showUri(activity, uri, title, "");
    }

    static AlertDialog showUri(Activity activity, android.net.Uri uri, String title, String subject) throws IOException {
        ParcelFileDescriptor descriptor = activity.getContentResolver().openFileDescriptor(uri, "r");
        if (descriptor == null) throw new IOException("File unavailable");
        return showDocument(activity, descriptor, title, uri.toString(), subject);
    }

    static String preferenceKey(String documentKey) {
        return "reader_" + android.util.Base64.encodeToString(
                documentKey.getBytes(java.nio.charset.StandardCharsets.UTF_8),
                android.util.Base64.NO_WRAP | android.util.Base64.URL_SAFE);
    }

    private static AlertDialog showDocument(Activity activity, ParcelFileDescriptor descriptor, String title,
                                            String documentKey, String subject) throws IOException {
        PdfRenderer renderer;
        try { renderer = new PdfRenderer(descriptor); }
        catch (IOException error) { descriptor.close(); throw error; }

        ReaderState state = new ReaderState(activity, descriptor, renderer);
        state.key = preferenceKey(documentKey);
        state.page = Prefs.get(activity).getInt(state.key + "_page", 0);
        state.night = Prefs.get(activity).getBoolean("reader_night_mode", false);

        LinearLayout shell = new LinearLayout(activity);
        shell.setOrientation(LinearLayout.VERTICAL);
        shell.setPadding(dp(activity, 12), dp(activity, 8), dp(activity, 12), dp(activity, 8));

        LinearLayout topBar = new LinearLayout(activity);
        topBar.setGravity(Gravity.CENTER_VERTICAL);
        TextView counter = new TextView(activity);
        counter.setTextSize(14);
        topBar.addView(counter, new LinearLayout.LayoutParams(0, -2, 1));
        Button starBtn = button(activity, "☆");
        starBtn.setTextSize(16);
        topBar.addView(starBtn, new LinearLayout.LayoutParams(dp(activity, 44), dp(activity, 40)));
        Button nightBtn = button(activity, state.night ? "Day" : "Night");
        topBar.addView(nightBtn, new LinearLayout.LayoutParams(-2, dp(activity, 40)));
        shell.addView(topBar);

        SeekBar scrubber = new SeekBar(activity);
        int maxPages = Math.max(1, renderer.getPageCount());
        scrubber.setMax(Math.max(0, maxPages - 1));
        scrubber.setVisibility(maxPages > 1 ? View.VISIBLE : View.GONE);
        shell.addView(scrubber);

        ScrollView vertical = new ScrollView(activity);
        HorizontalScrollView horizontal = new HorizontalScrollView(activity);
        ImageView image = new ImageView(activity);
        image.setContentDescription("PDF page");
        image.setAdjustViewBounds(true);
        horizontal.addView(image);
        vertical.addView(horizontal);
        shell.addView(vertical, new LinearLayout.LayoutParams(-1, 0, 1));

        LinearLayout controls = new LinearLayout(activity);
        shell.addView(controls);
        Button previous = button(activity, "Previous");
        Button next = button(activity, "Next");
        Button zoom = button(activity, "Zoom +");
        controls.addView(previous, new LinearLayout.LayoutParams(0, dp(activity, 46), 1));
        controls.addView(next, new LinearLayout.LayoutParams(0, dp(activity, 46), 1));
        controls.addView(zoom, new LinearLayout.LayoutParams(0, dp(activity, 46), 1));

        LinearLayout tools = new LinearLayout(activity);
        shell.addView(tools);
        Button jump = button(activity, "Go to page");
        Button bookmark = button(activity, "Bookmarks");
        Button note = button(activity, "Page note");
        tools.addView(jump, new LinearLayout.LayoutParams(0, dp(activity, 46), 1));
        tools.addView(bookmark, new LinearLayout.LayoutParams(0, dp(activity, 46), 1));
        tools.addView(note, new LinearLayout.LayoutParams(0, dp(activity, 46), 1));

        state.shell = shell;
        state.image = image;
        state.counter = counter;
        state.previous = previous;
        state.next = next;
        state.zoomButton = zoom;
        state.starButton = starBtn;
        state.nightButton = nightBtn;
        state.scrubber = scrubber;
        state.vertical = vertical;
        state.horizontal = horizontal;

        starBtn.setOnClickListener(v -> {
            Set<String> marks = new HashSet<>(Prefs.get(activity).getStringSet(state.key + "_marks", Collections.emptySet()));
            String current = String.valueOf(state.page + 1);
            boolean added = marks.add(current);
            if (!added) marks.remove(current);
            Prefs.get(activity).edit().putStringSet(state.key + "_marks", marks).apply();
            state.updateHeader();
            Toast.makeText(activity, added ? "Bookmarked page " + current : "Removed bookmark", Toast.LENGTH_SHORT).show();
        });

        nightBtn.setOnClickListener(v -> {
            state.night = !state.night;
            Prefs.get(activity).edit().putBoolean("reader_night_mode", state.night).apply();
            state.applyTheme();
        });

        scrubber.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar bar, int progress, boolean fromUser) {
                if (fromUser) counter.setText("Page " + (progress + 1) + " of " + renderer.getPageCount());
            }
            @Override public void onStartTrackingTouch(SeekBar bar) { }
            @Override public void onStopTrackingTouch(SeekBar bar) {
                state.page = bar.getProgress();
                state.render();
            }
        });

        jump.setOnClickListener(v -> {
            android.widget.EditText input = new android.widget.EditText(activity);
            input.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);
            input.setHint("1–" + renderer.getPageCount());
            AlertDialog pick = new AlertDialog.Builder(activity).setTitle("Go to page").setView(input)
                    .setNegativeButton("Cancel", null).setPositiveButton("Go", null).create();
            pick.setOnShowListener(d -> pick.getButton(-1).setOnClickListener(w -> {
                try {
                    int page = Integer.parseInt(input.getText().toString().trim());
                    if (page < 1 || page > renderer.getPageCount()) throw new IllegalArgumentException();
                    state.page = page - 1;
                    state.render();
                    pick.dismiss();
                } catch (Exception e) {
                    input.setError("Enter a page in this book");
                }
            }));
            pick.show();
        });

        bookmark.setOnClickListener(v -> {
            Set<String> marks = new HashSet<>(Prefs.get(activity).getStringSet(state.key + "_marks", Collections.emptySet()));
            java.util.List<String> ordered = new java.util.ArrayList<>(marks);
            ordered.sort(java.util.Comparator.comparingInt(Integer::parseInt));
            String current = String.valueOf(state.page + 1);
            String[] labels = new String[ordered.size() + 1];
            labels[0] = (marks.contains(current) ? "Remove bookmark: " : "Bookmark page ") + current;
            for (int i = 0; i < ordered.size(); i++) labels[i + 1] = "Open page " + ordered.get(i);
            new AlertDialog.Builder(activity).setTitle("Bookmarks").setItems(labels, (d, which) -> {
                if (which == 0) {
                    if (!marks.add(current)) marks.remove(current);
                    Prefs.get(activity).edit().putStringSet(state.key + "_marks", marks).apply();
                    state.updateHeader();
                } else {
                    state.page = Integer.parseInt(ordered.get(which - 1)) - 1;
                    state.render();
                }
            }).show();
        });

        note.setOnClickListener(v -> {
            android.widget.EditText input = new android.widget.EditText(activity);
            input.setHint("What do you want to remember?");
            input.setMinLines(3);
            new AlertDialog.Builder(activity).setTitle("Note for page " + (state.page + 1)).setView(input)
                    .setNegativeButton("Cancel", null).setPositiveButton("Save note", (d, w) -> {
                        String value = input.getText().toString().trim();
                        if (!value.isEmpty()) {
                            boolean saved = StudyLibrary.addNote(activity,
                                    title.substring(0, Math.min(130, title.length())) + " · p. " + (state.page + 1),
                                    "Notes", subject, value.substring(0, Math.min(10000, value.length())));
                            Toast.makeText(activity,
                                    saved ? "Page note saved in your library" : "Library is full; note was not saved",
                                    Toast.LENGTH_LONG).show();
                        }
                    }).show();
        });

        previous.setOnClickListener(v -> { state.page--; state.render(); });
        next.setOnClickListener(v -> { state.page++; state.render(); });
        zoom.setOnClickListener(v -> { state.zoom = !state.zoom; state.render(); });

        AlertDialog dialog = new AlertDialog.Builder(activity).setTitle(title).setView(shell)
                .setPositiveButton("Close", null).create();
        dialog.setOnDismissListener(ignored -> state.close());
        dialog.setOnShowListener(ignored -> {
            if (dialog.getWindow() != null) {
                dialog.getWindow().setLayout(-1, (int) (activity.getResources().getDisplayMetrics().heightPixels * 0.90f));
            }
            state.applyTheme();
            state.render();
        });
        dialog.show();
        return dialog;
    }

    private static Button button(Activity activity, String label) {
        Button button = new Button(activity);
        button.setText(label);
        button.setTextSize(12);
        button.setAllCaps(false);
        button.setMinWidth(0);
        button.setMinimumWidth(0);
        return button;
    }

    private static int dp(Activity activity, int value) {
        return (int) (value * activity.getResources().getDisplayMetrics().density + 0.5f);
    }

    private static final class ReaderState {
        final Activity activity;
        final ParcelFileDescriptor descriptor;
        final PdfRenderer renderer;
        LinearLayout shell;
        ImageView image;
        TextView counter;
        Button previous, next, zoomButton, starButton, nightButton;
        SeekBar scrubber;
        ScrollView vertical;
        HorizontalScrollView horizontal;
        Bitmap bitmap;
        int page;
        boolean zoom;
        boolean night;
        String key;

        ReaderState(Activity activity, ParcelFileDescriptor descriptor, PdfRenderer renderer) {
            this.activity = activity;
            this.descriptor = descriptor;
            this.renderer = renderer;
        }

        void applyTheme() {
            shell.setBackgroundColor(night ? 0xff161820 : Color.rgb(248, 250, 253));
            counter.setTextColor(night ? 0xffd0d7e3 : Color.rgb(70, 93, 117));
            image.setColorFilter(night ? NIGHT_FILTER : null);
            nightButton.setText(night ? "Day" : "Night");
        }

        void updateHeader() {
            Set<String> marks = Prefs.get(activity).getStringSet(key + "_marks", Collections.emptySet());
            boolean marked = marks.contains(String.valueOf(page + 1));
            starButton.setText(marked ? "★" : "☆");
            String focusSuffix = !"idle".equals(FocusEngine.mode(activity))
                    ? " · Focus active" : "";
            counter.setText("Page " + (page + 1) + " of " + renderer.getPageCount() + (marked ? " ★" : "") + focusSuffix);
        }

        void render() {
            page = Math.max(0, Math.min(renderer.getPageCount() - 1, page));
            Prefs.get(activity).edit().putInt(key + "_page", page).apply();
            if (bitmap != null) { image.setImageDrawable(null); bitmap.recycle(); bitmap = null; }
            try (PdfRenderer.Page current = renderer.openPage(page)) {
                int screenWidth = activity.getResources().getDisplayMetrics().widthPixels;
                float scale = (screenWidth - dp(activity, 46)) / (float) current.getWidth() * (zoom ? 1.8f : 1f);
                int width = Math.min(2400, Math.max(1, Math.round(current.getWidth() * scale)));
                int height = Math.min(3400, Math.max(1, Math.round(current.getHeight() * scale)));
                bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
                bitmap.eraseColor(Color.WHITE);
                current.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY);
                image.setImageBitmap(bitmap);
                updateHeader();
                scrubber.setProgress(page);
                previous.setEnabled(page > 0);
                next.setEnabled(page + 1 < renderer.getPageCount());
                zoomButton.setText(zoom ? "Zoom -" : "Zoom +");
                vertical.scrollTo(0, 0);
                horizontal.scrollTo(0, 0);
            } catch (RuntimeException error) {
                counter.setText("Could not render this page.");
            }
        }

        void close() {
            if (bitmap != null) { image.setImageDrawable(null); bitmap.recycle(); bitmap = null; }
            renderer.close();
            try { descriptor.close(); } catch (IOException ignored) { }
        }
    }
}
