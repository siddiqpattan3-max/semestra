package com.scrollguard.focus;

import android.content.Context;
import android.media.Ringtone;
import android.media.RingtoneManager;
import android.net.Uri;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;

/** Persistent preferences for alarm ringtone, volume boost, ring duration, auto-snooze, and wake challenge. */
final class AlarmSettings {
    static final String TONE_SYSTEM_DEFAULT = "";
    static final String TONE_BUILTIN_SIREN = "builtin:siren";
    static final String TONE_BUILTIN_RADAR = "builtin:radar";

    static final String CHALLENGE_NONE = "none";
    static final String CHALLENGE_MATH = "math";
    static final String CHALLENGE_PHOTO = "photo";
    static final String CHALLENGE_SHAKE = "shake";
    static final String CHALLENGE_TYPE = "type";
    static final String CHALLENGE_HOLD = "hold";

    static final String VOL_BTN_SNOOZE = "snooze";
    static final String VOL_BTN_IGNORE = "ignore";

    private static final String KEY_RINGTONE_URI = "alarm_ringtone_uri_v1";
    private static final String KEY_RINGTONE_TITLE = "alarm_ringtone_title_v1";
    private static final String KEY_VOLUME_PCT = "alarm_volume_pct_v1";
    private static final String KEY_FORCE_VOLUME = "alarm_force_volume_v1";
    private static final String KEY_GRADUAL_FADE = "alarm_gradual_fade_v1";
    private static final String KEY_RING_MINUTES = "alarm_ring_minutes_v1";
    private static final String KEY_AUTO_SNOOZE = "alarm_auto_snooze_v1";
    private static final String KEY_SNOOZE_MINUTES = "alarm_snooze_minutes_v1";
    private static final String KEY_MAX_SNOOZES = "alarm_max_snoozes_v1";
    private static final String KEY_WAKE_CHALLENGE = "alarm_wake_challenge_v1";
    private static final String KEY_VOL_BTN_ACTION = "alarm_vol_btn_action_v1";
    private static final String KEY_WAKE_CHECK = "alarm_wake_check_v1";

    private AlarmSettings() { }

    static String ringtoneUri(Context context) {
        return Prefs.get(context).getString(KEY_RINGTONE_URI, TONE_BUILTIN_SIREN);
    }

    static String ringtoneTitle(Context context) {
        String uri = ringtoneUri(context);
        String saved = Prefs.get(context).getString(KEY_RINGTONE_TITLE, "");
        if (!saved.isEmpty()) return saved;
        return labelForUri(context, uri);
    }

    static void setRingtone(Context context, String uri, String title) {
        String cleanUri = uri == null ? TONE_SYSTEM_DEFAULT : uri.trim();
        String cleanTitle = title == null || title.trim().isEmpty() ? labelForUri(context, cleanUri) : title.trim();
        Prefs.get(context).edit()
                .putString(KEY_RINGTONE_URI, cleanUri)
                .putString(KEY_RINGTONE_TITLE, cleanTitle)
                .apply();
    }

    static int volumePercent(Context context) {
        return Math.max(20, Math.min(100, Prefs.get(context).getInt(KEY_VOLUME_PCT, 100)));
    }

    static void setVolumePercent(Context context, int pct) {
        Prefs.get(context).edit().putInt(KEY_VOLUME_PCT, Math.max(20, Math.min(100, pct))).apply();
    }

    static boolean forceVolumeBoost(Context context) {
        return Prefs.get(context).getBoolean(KEY_FORCE_VOLUME, true);
    }

    static void setForceVolumeBoost(Context context, boolean enabled) {
        Prefs.get(context).edit().putBoolean(KEY_FORCE_VOLUME, enabled).apply();
    }

    static boolean gradualFadeIn(Context context) {
        return Prefs.get(context).getBoolean(KEY_GRADUAL_FADE, false);
    }

    static void setGradualFadeIn(Context context, boolean enabled) {
        Prefs.get(context).edit().putBoolean(KEY_GRADUAL_FADE, enabled).apply();
    }

    /** Ring duration in minutes before auto-snooze/stop; 0 means continuous until dismissed/snoozed. */
    static int ringDurationMinutes(Context context) {
        int val = Prefs.get(context).getInt(KEY_RING_MINUTES, 5);
        return val == 0 || val == 1 || val == 2 || val == 5 || val == 10 ? val : 5;
    }

    static void setRingDurationMinutes(Context context, int minutes) {
        int clamped = (minutes == 0 || minutes == 1 || minutes == 2 || minutes == 5 || minutes == 10) ? minutes : 5;
        Prefs.get(context).edit().putInt(KEY_RING_MINUTES, clamped).apply();
    }

    static boolean autoSnoozeEnabled(Context context) {
        return Prefs.get(context).getBoolean(KEY_AUTO_SNOOZE, true);
    }

    static void setAutoSnoozeEnabled(Context context, boolean enabled) {
        Prefs.get(context).edit().putBoolean(KEY_AUTO_SNOOZE, enabled).apply();
    }

    static int snoozeMinutes(Context context) {
        int val = Prefs.get(context).getInt(KEY_SNOOZE_MINUTES, 5);
        return Math.max(1, Math.min(30, val));
    }

    static void setSnoozeMinutes(Context context, int minutes) {
        Prefs.get(context).edit().putInt(KEY_SNOOZE_MINUTES, Math.max(1, Math.min(30, minutes))).apply();
    }

    /** Maximum auto-snoozes; 0 means unlimited. */
    static int maxAutoSnoozes(Context context) {
        int val = Prefs.get(context).getInt(KEY_MAX_SNOOZES, 5);
        return val >= 0 ? Math.min(20, val) : 5;
    }

    static void setMaxAutoSnoozes(Context context, int count) {
        Prefs.get(context).edit().putInt(KEY_MAX_SNOOZES, Math.max(0, Math.min(20, count))).apply();
    }

    static String wakeChallenge(Context context) {
        String val = Prefs.get(context).getString(KEY_WAKE_CHALLENGE, CHALLENGE_MATH);
        return normalizeChallenge(val, CHALLENGE_MATH);
    }

    static void setWakeChallenge(Context context, String mode) {
        Prefs.get(context).edit().putString(KEY_WAKE_CHALLENGE, normalizeChallenge(mode, CHALLENGE_NONE)).apply();
    }

    static String normalizeChallenge(String mode, String fallback) {
        if (CHALLENGE_MATH.equals(mode) || CHALLENGE_PHOTO.equals(mode)
                || CHALLENGE_SHAKE.equals(mode) || CHALLENGE_TYPE.equals(mode)
                || CHALLENGE_HOLD.equals(mode) || CHALLENGE_NONE.equals(mode)) {
            return mode;
        }
        return fallback;
    }

    static String challengeLabel(String mode) {
        if (CHALLENGE_MATH.equals(mode)) return "Math puzzle";
        if (CHALLENGE_PHOTO.equals(mode)) return "Photo match";
        if (CHALLENGE_SHAKE.equals(mode)) return "Shake 20×";
        if (CHALLENGE_TYPE.equals(mode)) return "Type phrase";
        if (CHALLENGE_HOLD.equals(mode)) return "Hold 3s";
        return "Off";
    }

    static boolean wakeCheckEnabled(Context context) {
        return Prefs.get(context).getBoolean(KEY_WAKE_CHECK, true);
    }

    static void setWakeCheckEnabled(Context context, boolean enabled) {
        Prefs.get(context).edit().putBoolean(KEY_WAKE_CHECK, enabled).apply();
    }

    static String formatCountdown(long triggerAtMillis) {
        long diffMin = Math.max(0L, (triggerAtMillis - System.currentTimeMillis() + 59_999L) / 60_000L);
        if (diffMin <= 1L) return "Rings in <1m";
        long hrs = diffMin / 60L;
        long mins = diffMin % 60L;
        if (hrs == 0L) return "Rings in " + mins + "m";
        if (mins == 0L) return "Rings in " + hrs + "h";
        return "Rings in " + hrs + "h " + mins + "m";
    }

    static String volumeButtonAction(Context context) {
        String val = Prefs.get(context).getString(KEY_VOL_BTN_ACTION, VOL_BTN_SNOOZE);
        return VOL_BTN_IGNORE.equals(val) ? VOL_BTN_IGNORE : VOL_BTN_SNOOZE;
    }

    static void setVolumeButtonAction(Context context, String action) {
        String clean = VOL_BTN_IGNORE.equals(action) ? VOL_BTN_IGNORE : VOL_BTN_SNOOZE;
        Prefs.get(context).edit().putString(KEY_VOL_BTN_ACTION, clean).apply();
    }

    static String resolveEffectiveUri(Context context, String perAlarmUri) {
        if (perAlarmUri != null && !perAlarmUri.trim().isEmpty()) return perAlarmUri.trim();
        return ringtoneUri(context);
    }

    static String labelForUri(Context context, String uriStr) {
        if (uriStr == null || uriStr.trim().isEmpty()) return "System default alarm";
        String clean = uriStr.trim();
        if (TONE_BUILTIN_SIREN.equals(clean)) return "High-Alert Siren (Built-in)";
        if (TONE_BUILTIN_RADAR.equals(clean)) return "Urgent Radar (Built-in)";
        try {
            Uri uri = Uri.parse(clean);
            Ringtone r = RingtoneManager.getRingtone(context, uri);
            if (r != null) {
                String title = r.getTitle(context);
                if (title != null && !title.trim().isEmpty()) return title.trim();
            }
            String last = uri.getLastPathSegment();
            if (last != null && !last.trim().isEmpty()) {
                int slash = last.lastIndexOf('/');
                return slash >= 0 ? last.substring(slash + 1) : last;
            }
        } catch (Throwable ignored) { }
        return "Custom audio";
    }

    static String summaryLine(Context context) {
        int ringMins = ringDurationMinutes(context);
        String dur = ringMins == 0 ? "Continuous" : ringMins + "m ring";
        String snooze = autoSnoozeEnabled(context)
                ? "Auto-snooze " + snoozeMinutes(context) + "m"
                : "No auto-snooze";
        return ringtoneTitle(context) + " · " + volumePercent(context) + "% vol · " + dur + " · " + snooze;
    }

    /** Generates (and caches) a loud, loopable 16-bit PCM WAV file for built-in alert tones. */
    static Uri ensureBuiltInToneFile(Context context, String toneId) {
        boolean radar = TONE_BUILTIN_RADAR.equals(toneId);
        File out = new File(context.getCacheDir(), radar ? "semestra_alarm_radar.wav" : "semestra_alarm_siren.wav");
        if (out.exists() && out.length() > 1024) return Uri.fromFile(out);

        final int sampleRate = 22050;
        final double durationSec = 2.0;
        final int numSamples = (int) (sampleRate * durationSec);
        byte[] pcm = new byte[numSamples * 2];

        for (int i = 0; i < numSamples; i++) {
            double t = i / (double) sampleRate;
            double env;
            double sample;
            if (radar) {
                // 4 sharp pulses per 2 seconds: 0.0-0.18, 0.25-0.43, 0.50-0.68, 0.75-0.93, then brief pause
                double phase = t % 1.0;
                boolean active = (phase < 0.17) || (phase >= 0.24 && phase < 0.41)
                        || (phase >= 0.48 && phase < 0.65) || (phase >= 0.72 && phase < 0.89);
                env = active ? 0.96 : 0.0;
                sample = 0.60 * Math.sin(2.0 * Math.PI * 1046.5 * t)
                        + 0.30 * Math.sin(2.0 * Math.PI * 1568.0 * t)
                        + 0.10 * Math.sin(2.0 * Math.PI * 2093.0 * t);
            } else {
                // Urgent dual-tone alternating siren (0.5s high, 0.5s mid-high) with crisp harmonic punch
                double freq = ((int) (t * 2.0) % 2 == 0) ? 987.77 : 1318.51;
                double local = (t * 2.0) % 1.0;
                env = local < 0.92 ? 0.96 : 0.25;
                sample = 0.65 * Math.sin(2.0 * Math.PI * freq * t)
                        + 0.25 * Math.sin(2.0 * Math.PI * (freq * 1.5) * t)
                        + 0.10 * Math.sin(2.0 * Math.PI * (freq * 2.0) * t);
            }
            short val = (short) Math.max(-32767, Math.min(32767, Math.round(sample * env * 32767.0)));
            pcm[i * 2] = (byte) (val & 0xff);
            pcm[i * 2 + 1] = (byte) ((val >> 8) & 0xff);
        }

        try (FileOutputStream fos = new FileOutputStream(out)) {
            writeWavHeader(fos, numSamples * 2, sampleRate, 1, 16);
            fos.write(pcm);
            fos.flush();
            return Uri.fromFile(out);
        } catch (IOException ignored) {
            return null;
        }
    }

    private static void writeWavHeader(FileOutputStream fos, int pcmDataBytes, int sampleRate, int channels, int bitsPerSample)
            throws IOException {
        int byteRate = sampleRate * channels * bitsPerSample / 8;
        int blockAlign = channels * bitsPerSample / 8;
        ByteBuffer hdr = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN);
        hdr.put(new byte[]{'R', 'I', 'F', 'F'});
        hdr.putInt(36 + pcmDataBytes);
        hdr.put(new byte[]{'W', 'A', 'V', 'E'});
        hdr.put(new byte[]{'f', 'm', 't', ' '});
        hdr.putInt(16);
        hdr.putShort((short) 1); // PCM
        hdr.putShort((short) channels);
        hdr.putInt(sampleRate);
        hdr.putInt(byteRate);
        hdr.putShort((short) blockAlign);
        hdr.putShort((short) bitsPerSample);
        hdr.put(new byte[]{'d', 'a', 't', 'a'});
        hdr.putInt(pcmDataBytes);
        fos.write(hdr.array());
    }
}
