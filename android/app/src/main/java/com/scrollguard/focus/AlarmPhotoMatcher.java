package com.scrollguard.focus;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;

/**
 * Strict offline image verifier for Photo Match wake-up alarms.
 * Combines 32x32 luminance correlation, edge-gradient correlation, and 64-bin RGB color histogram
 * intersection — with hard gates so unrelated or same-color blank photos cannot unlock the alarm.
 */
final class AlarmPhotoMatcher {
    static final int PASS_THRESHOLD = 72;
    private static final String REF_FILENAME = "alarm_ref_photo.jpg";
    private static final int GRID = 32;

    static final class MatchResult {
        final int score;
        final int structurePct;
        final int edgePct;
        final int colorPct;
        final boolean passed;

        MatchResult(int score, int structurePct, int edgePct, int colorPct, boolean passed) {
            this.score = score;
            this.structurePct = structurePct;
            this.edgePct = edgePct;
            this.colorPct = colorPct;
            this.passed = passed;
        }

        String summary() {
            return String.format("Match: %d%% (need %d%%) · Shape %d%% · Edges %d%% · Color %d%%",
                    score, PASS_THRESHOLD, structurePct, edgePct, colorPct);
        }
    }

    private AlarmPhotoMatcher() { }

    static File referenceFile(Context context) {
        return new File(context.getFilesDir(), REF_FILENAME);
    }

    static boolean hasReference(Context context) {
        File f = referenceFile(context);
        return f.isFile() && f.length() > 512;
    }

    static boolean saveReference(Context context, Bitmap bitmap) {
        if (bitmap == null) return false;
        Bitmap scaled = scaleToMax(bitmap, 480);
        try (FileOutputStream fos = new FileOutputStream(referenceFile(context))) {
            boolean ok = scaled.compress(Bitmap.CompressFormat.JPEG, 85, fos);
            fos.flush();
            return ok;
        } catch (IOException ignored) {
            return false;
        }
    }

    static Bitmap loadReference(Context context) {
        File f = referenceFile(context);
        if (!f.isFile() || f.length() == 0) return null;
        try {
            return BitmapFactory.decodeFile(f.getAbsolutePath());
        } catch (Throwable ignored) {
            return null;
        }
    }

    static boolean clearReference(Context context) {
        File f = referenceFile(context);
        return !f.exists() || f.delete();
    }

    static int similarityPercent(Bitmap ref, Bitmap sample) {
        return compare(ref, sample).score;
    }

    static MatchResult compare(Bitmap ref, Bitmap sample) {
        if (ref == null || sample == null) return new MatchResult(0, 0, 0, 0, false);
        Bitmap r = Bitmap.createScaledBitmap(ref, GRID, GRID, true);
        Bitmap s = Bitmap.createScaledBitmap(sample, GRID, GRID, true);
        int count = GRID * GRID;
        int[] rPx = new int[count];
        int[] sPx = new int[count];
        r.getPixels(rPx, 0, GRID, 0, 0, GRID, GRID);
        s.getPixels(sPx, 0, GRID, 0, 0, GRID, GRID);
        return compare(rPx, sPx, GRID);
    }

    static int similarityPercent(int[] refPixels, int[] samplePixels) {
        int side = (int) Math.round(Math.sqrt(refPixels == null ? 0 : refPixels.length));
        if (side * side != (refPixels == null ? -1 : refPixels.length)) return 0;
        return compare(refPixels, samplePixels, side).score;
    }

    static MatchResult compare(int[] refPixels, int[] samplePixels, int side) {
        if (refPixels == null || samplePixels == null || side < 4
                || refPixels.length != side * side || samplePixels.length != side * side) {
            return new MatchResult(0, 0, 0, 0, false);
        }
        int n = refPixels.length;
        double[] rLum = new double[n];
        double[] sLum = new double[n];
        double[] rHist = new double[64];
        double[] sHist = new double[64];

        for (int i = 0; i < n; i++) {
            int c1 = refPixels[i];
            int c2 = samplePixels[i];
            int r1 = Color.red(c1), g1 = Color.green(c1), b1 = Color.blue(c1);
            int r2 = Color.red(c2), g2 = Color.green(c2), b2 = Color.blue(c2);

            rLum[i] = 0.299 * r1 + 0.587 * g1 + 0.114 * b1;
            sLum[i] = 0.299 * r2 + 0.587 * g2 + 0.114 * b2;

            // 4x4x4 = 64-bin quantized RGB histogram
            int bin1 = ((r1 >> 6) << 4) | ((g1 >> 6) << 2) | (b1 >> 6);
            int bin2 = ((r2 >> 6) << 4) | ((g2 >> 6) << 2) | (b2 >> 6);
            rHist[bin1] += 1.0;
            sHist[bin2] += 1.0;
        }

        // 1. Structure: zero-clamped Pearson correlation (0 correlation = 0%, NEVER 50%!)
        double structCorr = pearsonCorrelation(rLum, sLum);
        double structScore = Math.max(0.0, structCorr);

        // 2. Edges: gradient magnitude correlation (horizontal + vertical finite differences)
        int gCount = (side - 1) * (side - 1);
        double[] rGrad = new double[gCount];
        double[] sGrad = new double[gCount];
        int idx = 0;
        for (int y = 0; y < side - 1; y++) {
            for (int x = 0; x < side - 1; x++) {
                int p = y * side + x;
                double rx = rLum[p + 1] - rLum[p];
                double ry = rLum[p + side] - rLum[p];
                double sx = sLum[p + 1] - sLum[p];
                double sy = sLum[p + side] - sLum[p];
                rGrad[idx] = Math.sqrt(rx * rx + ry * ry);
                sGrad[idx] = Math.sqrt(sx * sx + sy * sy);
                idx++;
            }
        }
        double edgeCorr = pearsonCorrelation(rGrad, sGrad);
        double edgeScore = Math.max(0.0, edgeCorr);

        // 3. Color distribution: histogram intersection
        double colorInter = 0.0;
        for (int i = 0; i < 64; i++) {
            colorInter += Math.min(rHist[i], sHist[i]);
        }
        double colorScore = colorInter / n;

        // Weighted score: structure (45%) + edges (35%) + color (20%)
        double combined = (0.45 * structScore + 0.35 * edgeScore + 0.20 * colorScore) * 100.0;

        // Hard gates: reject flat/blank photos or unrelated images with similar overall colors
        boolean gatesPassed = structCorr >= 0.45 && edgeCorr >= 0.35;
        if (!gatesPassed) {
            combined = Math.min(combined, PASS_THRESHOLD - 12);
        }

        int finalScore = (int) Math.max(0, Math.min(100, Math.round(combined)));
        int structPct = (int) Math.round(structScore * 100.0);
        int edgePct = (int) Math.round(edgeScore * 100.0);
        int colorPct = (int) Math.round(colorScore * 100.0);
        boolean passed = gatesPassed && finalScore >= PASS_THRESHOLD;
        return new MatchResult(finalScore, structPct, edgePct, colorPct, passed);
    }

    private static double pearsonCorrelation(double[] a, double[] b) {
        int n = a.length;
        double meanA = 0.0, meanB = 0.0;
        for (int i = 0; i < n; i++) {
            meanA += a[i];
            meanB += b[i];
        }
        meanA /= n;
        meanB /= n;

        double num = 0.0, denA = 0.0, denB = 0.0;
        for (int i = 0; i < n; i++) {
            double da = a[i] - meanA;
            double db = b[i] - meanB;
            num += da * db;
            denA += da * da;
            denB += db * db;
        }
        if (denA < 1e-2 || denB < 1e-2) {
            // Flat / blank images (e.g. covering camera lens or plain dark wall) fail correlation
            return 0.0;
        }
        return num / Math.sqrt(denA * denB);
    }

    private static Bitmap scaleToMax(Bitmap src, int maxDim) {
        int w = src.getWidth(), h = src.getHeight();
        if (w <= maxDim && h <= maxDim) return src;
        float ratio = Math.min(maxDim / (float) w, maxDim / (float) h);
        return Bitmap.createScaledBitmap(src,
                Math.max(1, Math.round(w * ratio)),
                Math.max(1, Math.round(h * ratio)), true);
    }
}
