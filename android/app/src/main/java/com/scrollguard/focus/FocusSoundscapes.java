package com.scrollguard.focus;

import android.content.Context;
import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioTrack;
import android.media.MediaPlayer;
import android.net.Uri;

import java.io.File;
import java.io.FileOutputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Random;

/**
 * Gapless, continuous offline ambient focus soundscapes (Brown noise, Steady rain, 40Hz focus hum)
 * synthesized in real time via streaming AudioTrack — zero loop seams or pauses.
 */
final class FocusSoundscapes {
    static final String SOUND_NONE = "none";
    static final String SOUND_BROWN = "brown";
    static final String SOUND_RAIN = "rain";
    static final String SOUND_GAMMA = "gamma";
    static final String SOUND_CUSTOM = "custom";

    private static final String KEY_SOUND = "focus_ambient_sound_v1";
    private static final String KEY_VOLUME = "focus_ambient_vol_v1";
    private static final String KEY_CUSTOM_URI = "focus_custom_sound_uri_v1";
    private static final String KEY_CUSTOM_NAME = "focus_custom_sound_name_v1";
    private static final int SAMPLE_RATE = 22050;

    private static volatile AudioTrack activeTrack;
    private static volatile MediaPlayer customPlayer;
    private static volatile Thread renderThread;
    private static volatile boolean running = false;
    private static volatile String playingKind = SOUND_NONE;

    private FocusSoundscapes() { }

    static String selected(Context context) {
        String s = Prefs.get(context).getString(KEY_SOUND, SOUND_NONE);
        if (SOUND_BROWN.equals(s) || SOUND_RAIN.equals(s) || SOUND_GAMMA.equals(s) || SOUND_CUSTOM.equals(s)) return s;
        return SOUND_NONE;
    }

    static void setSelected(Context context, String kind) {
        String clean = (SOUND_BROWN.equals(kind) || SOUND_RAIN.equals(kind) || SOUND_GAMMA.equals(kind) || SOUND_CUSTOM.equals(kind))
                ? kind : SOUND_NONE;
        Prefs.get(context).edit().putString(KEY_SOUND, clean).apply();
    }

    static void setCustomSound(Context context, String uriString, String displayName) {
        Prefs.get(context).edit()
                .putString(KEY_CUSTOM_URI, uriString == null ? "" : uriString)
                .putString(KEY_CUSTOM_NAME, displayName == null ? "Phone audio" : displayName)
                .putString(KEY_SOUND, SOUND_CUSTOM)
                .apply();
    }

    static String customLabel(Context context) {
        return Prefs.get(context).getString(KEY_CUSTOM_NAME, "");
    }

    static int volumePercent(Context context) {
        return Math.max(15, Math.min(100, Prefs.get(context).getInt(KEY_VOLUME, 55)));
    }

    static void setVolumePercent(Context context, int pct) {
        int clamped = Math.max(15, Math.min(100, pct));
        Prefs.get(context).edit().putInt(KEY_VOLUME, clamped).apply();
        float g = clamped / 100f;
        AudioTrack t = activeTrack;
        if (t != null) {
            try { t.setVolume(g); } catch (Throwable ignored) { }
        }
        MediaPlayer mp = customPlayer;
        if (mp != null) {
            try { mp.setVolume(g, g); } catch (Throwable ignored) { }
        }
    }

    static String label(String kind) {
        if (SOUND_BROWN.equals(kind)) return "Brown noise";
        if (SOUND_RAIN.equals(kind)) return "Steady rain";
        if (SOUND_GAMMA.equals(kind)) return "40Hz focus hum";
        if (SOUND_CUSTOM.equals(kind)) return "Phone audio";
        return "Off";
    }

    static String label(Context context, String kind) {
        if (SOUND_CUSTOM.equals(kind)) {
            String name = customLabel(context);
            return name.isEmpty() ? "Phone audio" : name;
        }
        return label(kind);
    }

    static boolean isPlaying() {
        AudioTrack t = activeTrack;
        MediaPlayer mp = customPlayer;
        try {
            if (mp != null && mp.isPlaying()) return true;
            return running && t != null && t.getPlayState() == AudioTrack.PLAYSTATE_PLAYING;
        } catch (Throwable ignored) {
            return false;
        }
    }

    static String activeKind() {
        return isPlaying() ? playingKind : SOUND_NONE;
    }

    static void toggleOrPlay(Context context, String kind) {
        if (SOUND_NONE.equals(kind)) {
            stop();
            return;
        }
        if (isPlaying() && kind.equals(playingKind)) {
            stop();
            return;
        }
        play(context, kind);
    }

    static synchronized void play(Context context, String kind) {
        stop();
        if (SOUND_NONE.equals(kind)) return;
        if (SOUND_CUSTOM.equals(kind)) {
            String uriStr = Prefs.get(context).getString(KEY_CUSTOM_URI, "");
            if (uriStr.isEmpty()) return;
            MediaPlayer mp = null;
            try {
                mp = new MediaPlayer();
                mp.setAudioAttributes(new AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                        .build());
                mp.setDataSource(context, Uri.parse(uriStr));
                mp.setLooping(true);
                mp.prepare();
                float gain = volumePercent(context) / 100f;
                mp.setVolume(gain, gain);
                mp.start();
                customPlayer = mp;
                playingKind = SOUND_CUSTOM;
            } catch (Throwable ignored) {
                if (mp != null) {
                    try { mp.release(); } catch (Throwable ignored2) { }
                }
                stop();
            }
            return;
        }

        int minBuf = AudioTrack.getMinBufferSize(
                SAMPLE_RATE, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT);
        int bufBytes = Math.max(minBuf * 2, SAMPLE_RATE); // ~0.5s smooth ring buffer
        try {
            AudioTrack track = new AudioTrack.Builder()
                    .setAudioAttributes(new AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_MEDIA)
                            .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                            .build())
                    .setAudioFormat(new AudioFormat.Builder()
                            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                            .setSampleRate(SAMPLE_RATE)
                            .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                            .build())
                    .setBufferSizeInBytes(bufBytes)
                    .setTransferMode(AudioTrack.MODE_STREAM)
                    .build();

            float gain = volumePercent(context) / 100f;
            track.setVolume(gain);
            track.play();

            activeTrack = track;
            playingKind = kind;
            running = true;

            Thread th = new Thread(() -> streamLoop(track, kind), "focus-soundscape");
            th.setPriority(Thread.NORM_PRIORITY);
            renderThread = th;
            th.start();
        } catch (Throwable ignored) {
            stop();
        }
    }

    private static void streamLoop(AudioTrack track, String kind) {
        final int chunkSamples = 2048;
        short[] buf = new short[chunkSamples];
        Random rng = new Random();
        double brown = 0.0;
        double rainLow = 0.0;
        double rainMid = 0.0;
        double p200 = 0.0, p240 = 0.0, p100 = 0.0;
        final double d200 = 2.0 * Math.PI * 200.0 / SAMPLE_RATE;
        final double d240 = 2.0 * Math.PI * 240.0 / SAMPLE_RATE;
        final double d100 = 2.0 * Math.PI * 100.0 / SAMPLE_RATE;

        // Soft fade-in over first ~80ms only (never fades out mid-playback)
        int fadeInRemaining = (int) (SAMPLE_RATE * 0.08);
        int fadeInTotal = fadeInRemaining;

        while (running && activeTrack == track) {
            for (int i = 0; i < chunkSamples; i++) {
                double sample;
                if (SOUND_GAMMA.equals(kind)) {
                    sample = 0.28 * Math.sin(p200) + 0.28 * Math.sin(p240) + 0.12 * Math.sin(p100);
                    p200 = (p200 + d200) % (2.0 * Math.PI);
                    p240 = (p240 + d240) % (2.0 * Math.PI);
                    p100 = (p100 + d100) % (2.0 * Math.PI);
                } else if (SOUND_RAIN.equals(kind)) {
                    // Natural continuous rain: warm low wash + soft high-frequency drizzle
                    double white = rng.nextDouble() * 2.0 - 1.0;
                    rainLow = rainLow * 0.94 + white * 0.06;
                    rainMid = rainMid * 0.65 + white * 0.35;
                    sample = Math.max(-1.0, Math.min(1.0, rainLow * 2.2 + rainMid * 0.38));
                } else {
                    // Continuous warm brown noise
                    double white = rng.nextDouble() * 2.0 - 1.0;
                    brown = (brown + 0.04 * white) / 1.04;
                    sample = Math.max(-1.0, Math.min(1.0, brown * 3.2));
                }

                double env = 1.0;
                if (fadeInRemaining > 0) {
                    env = (fadeInTotal - fadeInRemaining) / (double) fadeInTotal;
                    fadeInRemaining--;
                }
                buf[i] = (short) Math.max(-32767, Math.min(32767, Math.round(sample * env * 22000.0)));
            }
            if (!running || activeTrack != track) break;
            try {
                int written = track.write(buf, 0, chunkSamples);
                if (written < 0) break;
            } catch (Throwable ignored) {
                break;
            }
        }
    }

    static synchronized void stop() {
        running = false;
        playingKind = SOUND_NONE;
        MediaPlayer mp = customPlayer;
        customPlayer = null;
        if (mp != null) {
            try { if (mp.isPlaying()) mp.stop(); } catch (Throwable ignored) { }
            try { mp.release(); } catch (Throwable ignored) { }
        }
        AudioTrack t = activeTrack;
        activeTrack = null;
        if (t != null) {
            try { t.pause(); } catch (Throwable ignored) { }
            try { t.flush(); } catch (Throwable ignored) { }
            try { t.stop(); } catch (Throwable ignored) { }
            try { t.release(); } catch (Throwable ignored) { }
        }
        renderThread = null;
    }

    static Uri ensureSoundFile(Context context, String kind) {
        if (SOUND_NONE.equals(kind)) return null;
        String fname = SOUND_RAIN.equals(kind) ? "semestra_focus_rain.wav"
                : SOUND_GAMMA.equals(kind) ? "semestra_focus_gamma.wav"
                : "semestra_focus_brown.wav";
        File out = new File(context.getCacheDir(), fname);
        if (out.exists() && out.length() > 4096) return Uri.fromFile(out);
        byte[] pcm = new byte[44100];
        ByteBuffer hdr = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN);
        hdr.put("RIFF".getBytes()).putInt(36 + pcm.length).put("WAVEfmt ".getBytes())
                .putInt(16).putShort((short) 1).putShort((short) 1).putInt(SAMPLE_RATE)
                .putInt(SAMPLE_RATE * 2).putShort((short) 2).putShort((short) 16)
                .put("data".getBytes()).putInt(pcm.length);
        try (FileOutputStream fos = new FileOutputStream(out)) {
            fos.write(hdr.array());
            fos.write(pcm);
            return Uri.fromFile(out);
        } catch (Exception ignored) {
            return null;
        }
    }
}
