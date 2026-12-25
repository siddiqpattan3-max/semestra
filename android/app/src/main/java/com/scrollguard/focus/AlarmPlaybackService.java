package com.scrollguard.focus;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.media.AudioAttributes;
import android.media.AudioFocusRequest;
import android.media.AudioManager;
import android.media.MediaPlayer;
import android.media.RingtoneManager;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.PowerManager;
import android.os.VibrationEffect;
import android.os.Vibrator;

import java.time.LocalTime;

/** Foreground service that plays alarm audio at boosted volume, vibrates, and handles auto-snooze timeouts. */
public final class AlarmPlaybackService extends Service {
    static final String ACTION_START = "com.scrollguard.focus.ALARM_SVC_START";
    static final String ACTION_DISMISS = "com.scrollguard.focus.ALARM_SVC_DISMISS";
    static final String ACTION_SNOOZE = "com.scrollguard.focus.ALARM_SVC_SNOOZE";
    static final String ACTION_PREVIEW = "com.scrollguard.focus.ALARM_SVC_PREVIEW";
    static final String ACTION_STOP_PREVIEW = "com.scrollguard.focus.ALARM_SVC_STOP_PREVIEW";

    private static final String CHANNEL_SILENT_ALARM = "study_alarms_silent_v3";
    private static final String CHANNEL_STATUS = "study_alarms_status_v1";
    private static final int NOTIFICATION_ID = 8401;
    private static final int MISSED_NOTIFICATION_ID = 8402;

    private static volatile boolean activeRinging = false;
    private static volatile boolean activeStrict = false;
    private static volatile String activeLabel = "";
    private static volatile int activeSnoozeCount = 0;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private MediaPlayer player;
    private Vibrator vibrator;
    private AudioManager audioManager;
    private AudioFocusRequest focusRequest;
    private PowerManager.WakeLock wakeLock;

    private boolean volumeRestored = true;
    private int savedAlarmVolume = -1;
    private float currentGain = 1.0f;
    private boolean previewMode = false;

    private String alarmId = "";
    private String alarmLabel = "Study alarm";
    private String alarmTime = "";
    private boolean alarmVibrate = true;
    private String alarmRingtoneUri = "";
    private boolean alarmStrict = false;
    private String alarmPuzzle = "";
    private int snoozeCount = 0;

    private final Runnable ringTimeoutRunnable = this::onRingDurationElapsed;
    private final Runnable previewStopRunnable = this::stopAndShutdown;
    private final Runnable fadeStepRunnable = new Runnable() {
        @Override public void run() {
            if (player == null) return;
            currentGain = Math.min(1.0f, currentGain + 0.08f);
            try { player.setVolume(currentGain, currentGain); } catch (Throwable ignored) { }
            if (currentGain < 1.0f) handler.postDelayed(this, 1000L);
        }
    };

    static boolean isRinging() { return activeRinging; }
    static boolean isStrictRinging() { return activeRinging && activeStrict; }
    static String currentLabel() { return activeLabel; }
    static int currentSnoozeCount() { return activeSnoozeCount; }

    @Override public IBinder onBind(Intent intent) { return null; }

    @Override public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent == null) {
            stopAndShutdown();
            return START_NOT_STICKY;
        }
        String action = intent.getAction();
        if (ACTION_DISMISS.equals(action)) {
            boolean solved = intent.getBooleanExtra(StudyAlarmReceiver.EXTRA_SOLVED, false);
            if (activeRinging && alarmStrict && !solved) {
                try { startActivity(ringUiIntent()); } catch (Throwable ignored) { }
                return START_STICKY;
            }
            if (activeRinging && alarmStrict && solved && AlarmSettings.wakeCheckEnabled(this)) {
                StudyAlarmReceiver.scheduleWakeCheck(this, alarmId, alarmLabel, alarmRingtoneUri, alarmPuzzle);
            }
            if (activeRinging && !previewMode) {
                AlarmHistory.log(this, alarmId, alarmLabel, alarmTime,
                        AlarmHistory.STATUS_DISMISSED,
                        solved ? "Turned off (puzzle solved)" : "Turned off");
            }
            stopAndShutdown();
            return START_NOT_STICKY;
        }
        if (ACTION_STOP_PREVIEW.equals(action)) {
            if (previewMode) stopAndShutdown();
            return START_NOT_STICKY;
        }
        if (ACTION_SNOOZE.equals(action)) {
            boolean isAuto = intent.getBooleanExtra(StudyAlarmReceiver.EXTRA_AUTO_SNOOZE, false);
            if (activeRinging && alarmStrict && !isAuto) {
                try { startActivity(ringUiIntent()); } catch (Throwable ignored) { }
                return START_STICKY;
            }
            int mins = intent.getIntExtra(StudyAlarmReceiver.EXTRA_SNOOZE_MINUTES, AlarmSettings.snoozeMinutes(this));
            performSnooze(mins, isAuto);
            return START_NOT_STICKY;
        }
        if (ACTION_PREVIEW.equals(action)) {
            String uri = intent.getStringExtra(StudyAlarmReceiver.EXTRA_RINGTONE_URI);
            startPreview(uri);
            return START_NOT_STICKY;
        }
        if (ACTION_START.equals(action)) {
            alarmId = safe(intent.getStringExtra(StudyAlarmReceiver.EXTRA_ID), "");
            alarmLabel = safe(intent.getStringExtra(StudyAlarmReceiver.EXTRA_LABEL), "Study alarm");
            alarmTime = safe(intent.getStringExtra(StudyAlarmReceiver.EXTRA_TIME), "");
            alarmVibrate = intent.getBooleanExtra(StudyAlarmReceiver.EXTRA_VIBRATE, true);
            alarmRingtoneUri = intent.getStringExtra(StudyAlarmReceiver.EXTRA_RINGTONE_URI);
            if (alarmRingtoneUri == null) alarmRingtoneUri = "";
            alarmStrict = intent.getBooleanExtra(StudyAlarmReceiver.EXTRA_STRICT, false);
            alarmPuzzle = intent.getStringExtra(StudyAlarmReceiver.EXTRA_PUZZLE);
            if (alarmPuzzle == null) alarmPuzzle = "";
            snoozeCount = Math.max(0, intent.getIntExtra(StudyAlarmReceiver.EXTRA_SNOOZE_COUNT, 0));
            startAlarmRinging();
            return START_STICKY;
        }
        stopAndShutdown();
        return START_NOT_STICKY;
    }

    private void startPreview(String uriOverride) {
        stopPlaybackOnly();
        previewMode = true;
        activeRinging = false;
        Notification notice = buildPreviewNotification();
        startForegroundTyped(notice);
        applyAlarmVolumeBoost();
        startMediaPlayback(uriOverride != null ? uriOverride : AlarmSettings.ringtoneUri(this), false);
        handler.postDelayed(previewStopRunnable, 5_000L);
    }

    private void startAlarmRinging() {
        stopPlaybackOnly();
        previewMode = false;
        activeRinging = true;
        activeStrict = alarmStrict;
        activeLabel = alarmLabel;
        activeSnoozeCount = snoozeCount;

        NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        if (nm != null) nm.cancel(MISSED_NOTIFICATION_ID);

        Notification notice = buildRingingNotification();
        startForegroundTyped(notice);
        acquireWakeLock();
        applyAlarmVolumeBoost();

        String effectiveUri = AlarmSettings.resolveEffectiveUri(this, alarmRingtoneUri);
        startMediaPlayback(effectiveUri, AlarmSettings.gradualFadeIn(this));
        if (alarmVibrate) startVibration();
        AlarmHistory.log(this, alarmId, alarmLabel, alarmTime,
                AlarmHistory.STATUS_RANG,
                snoozeCount > 0 ? "Re-rang (snooze #" + snoozeCount + ")" : "Alarm rang");

        int ringMinutes = AlarmSettings.ringDurationMinutes(this);
        if (ringMinutes > 0) {
            handler.postDelayed(ringTimeoutRunnable, ringMinutes * 60_000L);
        }

        // Launch full-screen ring UI as well (exempted during alarm clock trigger)
        try {
            startActivity(ringUiIntent());
        } catch (Throwable ignored) { }
    }

    private void onRingDurationElapsed() {
        if (previewMode || !activeRinging) return;
        int maxSnoozes = AlarmSettings.maxAutoSnoozes(this);
        boolean canAutoSnooze = AlarmSettings.autoSnoozeEnabled(this)
                && (maxSnoozes == 0 || snoozeCount < maxSnoozes);
        if (canAutoSnooze) {
            performSnooze(AlarmSettings.snoozeMinutes(this), true);
        } else {
            AlarmHistory.log(this, alarmId, alarmLabel, alarmTime,
                    AlarmHistory.STATUS_MISSED, "Not turned off (auto-snooze ended)");
            postStatusNotification("Missed alarm", alarmLabel + (alarmTime.isEmpty() ? "" : " (" + alarmTime + ")"));
            stopAndShutdown();
        }
    }

    private void performSnooze(int snoozeMinutes, boolean isAuto) {
        int nextCount = snoozeCount + 1;
        StudyAlarmReceiver.scheduleSnooze(this, alarmId, alarmLabel, alarmVibrate, alarmRingtoneUri,
                nextCount, snoozeMinutes, alarmStrict, alarmPuzzle);
        LocalTime nextTime = LocalTime.now().plusMinutes(snoozeMinutes);
        String nextText = StudyAlarms.formatTime(nextTime.getHour(), nextTime.getMinute());
        int max = AlarmSettings.maxAutoSnoozes(this);
        String countText = isAuto && max > 0 ? " (" + nextCount + "/" + max + ")" : "";
        String prefix = isAuto ? "Auto-snoozed" + countText : "Snoozed";
        AlarmHistory.log(this, alarmId, alarmLabel, alarmTime,
                AlarmHistory.STATUS_SNOOZED, prefix + " until " + nextText);
        postStatusNotification(prefix + " · rings at " + nextText, alarmLabel);
        stopAndShutdown();
    }

    private void startForegroundTyped(Notification notice) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(NOTIFICATION_ID, notice, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK);
        } else {
            startForeground(NOTIFICATION_ID, notice);
        }
    }

    private void acquireWakeLock() {
        try {
            if (wakeLock != null && wakeLock.isHeld()) return;
            PowerManager pm = (PowerManager) getSystemService(POWER_SERVICE);
            if (pm != null) {
                wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "semestra:alarm_playback");
                int ringMins = AlarmSettings.ringDurationMinutes(this);
                long holdMs = ringMins == 0 ? 15 * 60_000L : (ringMins * 60_000L) + 15_000L;
                wakeLock.acquire(holdMs);
            }
        } catch (Throwable ignored) { }
    }

    private void applyAlarmVolumeBoost() {
        try {
            audioManager = (AudioManager) getSystemService(AUDIO_SERVICE);
            if (audioManager == null) return;
            AudioAttributes attrs = new AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ALARM)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build();
            focusRequest = new AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
                    .setAudioAttributes(attrs)
                    .build();
            audioManager.requestAudioFocus(focusRequest);

            if (AlarmSettings.forceVolumeBoost(this)) {
                int maxVol = audioManager.getStreamMaxVolume(AudioManager.STREAM_ALARM);
                int current = audioManager.getStreamVolume(AudioManager.STREAM_ALARM);
                int target = Math.max(1, Math.round(maxVol * (AlarmSettings.volumePercent(this) / 100f)));
                if (volumeRestored) {
                    savedAlarmVolume = current;
                    volumeRestored = false;
                }
                if (current < target) {
                    audioManager.setStreamVolume(AudioManager.STREAM_ALARM, target, 0);
                }
            }
        } catch (Throwable ignored) { }
    }

    private void restoreAlarmVolume() {
        try {
            if (audioManager != null) {
                if (!volumeRestored && savedAlarmVolume >= 0) {
                    audioManager.setStreamVolume(AudioManager.STREAM_ALARM, savedAlarmVolume, 0);
                }
                if (focusRequest != null) {
                    audioManager.abandonAudioFocusRequest(focusRequest);
                    focusRequest = null;
                }
            }
        } catch (Throwable ignored) { }
        volumeRestored = true;
        savedAlarmVolume = -1;
    }

    private void startMediaPlayback(String toneSpec, boolean fadeIn) {
        Uri resolved = resolvePlayableUri(toneSpec);
        if (!tryStartPlayer(resolved, fadeIn)) {
            Uri fallback = AlarmSettings.ensureBuiltInToneFile(this, AlarmSettings.TONE_BUILTIN_SIREN);
            if (fallback != null) tryStartPlayer(fallback, fadeIn);
        }
    }

    private Uri resolvePlayableUri(String toneSpec) {
        String clean = toneSpec == null ? "" : toneSpec.trim();
        if (AlarmSettings.TONE_BUILTIN_SIREN.equals(clean) || AlarmSettings.TONE_BUILTIN_RADAR.equals(clean)) {
            Uri wav = AlarmSettings.ensureBuiltInToneFile(this, clean);
            if (wav != null) return wav;
        }
        if (!clean.isEmpty()) {
            try { return Uri.parse(clean); } catch (Throwable ignored) { }
        }
        Uri sys = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM);
        if (sys == null) sys = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE);
        if (sys == null) sys = AlarmSettings.ensureBuiltInToneFile(this, AlarmSettings.TONE_BUILTIN_SIREN);
        return sys;
    }

    private boolean tryStartPlayer(Uri uri, boolean fadeIn) {
        if (uri == null) return false;
        try {
            player = new MediaPlayer();
            player.setAudioAttributes(new AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ALARM)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build());
            player.setDataSource(this, uri);
            player.setLooping(true);
            player.prepare();
            currentGain = fadeIn ? 0.15f : 1.0f;
            player.setVolume(currentGain, currentGain);
            player.start();
            if (fadeIn) handler.postDelayed(fadeStepRunnable, 1000L);
            return true;
        } catch (Throwable ignored) {
            try { if (player != null) player.release(); } catch (Throwable ignored2) { }
            player = null;
            return false;
        }
    }

    private void startVibration() {
        try {
            vibrator = (Vibrator) getSystemService(VIBRATOR_SERVICE);
            if (vibrator != null && vibrator.hasVibrator()) {
                long[] pattern = {0, 700, 300, 700, 300};
                AudioAttributes attrs = new AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_ALARM)
                        .build();
                vibrator.vibrate(VibrationEffect.createWaveform(pattern, 0), attrs);
            }
        } catch (Throwable ignored) { }
    }

    private void stopPlaybackOnly() {
        handler.removeCallbacks(ringTimeoutRunnable);
        handler.removeCallbacks(previewStopRunnable);
        handler.removeCallbacks(fadeStepRunnable);
        try {
            if (player != null) {
                if (player.isPlaying()) player.stop();
                player.release();
            }
        } catch (Throwable ignored) { }
        player = null;
        try { if (vibrator != null) vibrator.cancel(); } catch (Throwable ignored) { }
        restoreAlarmVolume();
        try { if (wakeLock != null && wakeLock.isHeld()) wakeLock.release(); } catch (Throwable ignored) { }
        wakeLock = null;
    }

    private void stopAndShutdown() {
        activeRinging = false;
        activeStrict = false;
        activeLabel = "";
        activeSnoozeCount = 0;
        previewMode = false;
        stopPlaybackOnly();
        AlarmRingActivity.stopActive();
        try { stopForeground(STOP_FOREGROUND_REMOVE); } catch (Throwable ignored) { }
        NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        if (nm != null) nm.cancel(NOTIFICATION_ID);
        stopSelf();
    }

    private Intent ringUiIntent() {
        return new Intent(this, AlarmRingActivity.class)
                .putExtra(StudyAlarmReceiver.EXTRA_ID, alarmId)
                .putExtra(StudyAlarmReceiver.EXTRA_LABEL, alarmLabel)
                .putExtra(StudyAlarmReceiver.EXTRA_TIME, alarmTime)
                .putExtra(StudyAlarmReceiver.EXTRA_VIBRATE, alarmVibrate)
                .putExtra(StudyAlarmReceiver.EXTRA_RINGTONE_URI, alarmRingtoneUri)
                .putExtra(StudyAlarmReceiver.EXTRA_SNOOZE_COUNT, snoozeCount)
                .putExtra(StudyAlarmReceiver.EXTRA_STRICT, alarmStrict)
                .putExtra(StudyAlarmReceiver.EXTRA_PUZZLE, alarmPuzzle)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
    }

    private Notification buildRingingNotification() {
        NotificationManager manager = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        if (manager != null) ensureChannels(manager);

        PendingIntent ringPending = PendingIntent.getActivity(this, 8401, ringUiIntent(),
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);

        String title = alarmTime.isEmpty() ? alarmLabel : alarmTime + " · " + alarmLabel;
        if (alarmStrict) {
            Notification.Builder b = new Notification.Builder(this, CHANNEL_SILENT_ALARM)
                    .setSmallIcon(R.drawable.ic_scrollguard)
                    .setContentTitle("🔒 " + title)
                    .setContentText("STRICT ALARM · solve puzzle to turn off (volume & snooze locked)")
                    .setCategory(Notification.CATEGORY_ALARM)
                    .setVisibility(Notification.VISIBILITY_PUBLIC)
                    .setOngoing(true)
                    .setAutoCancel(false)
                    .setContentIntent(ringPending)
                    .setFullScreenIntent(ringPending, true)
                    .addAction(new Notification.Action.Builder(null, "Solve puzzle", ringPending).build());
            return b.build();
        }

        PendingIntent dismissPending = PendingIntent.getService(this, 8404,
                new Intent(this, AlarmPlaybackService.class).setAction(ACTION_DISMISS),
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);

        int snoozeMins = AlarmSettings.snoozeMinutes(this);
        PendingIntent snoozePending = PendingIntent.getService(this, 8403,
                new Intent(this, AlarmPlaybackService.class)
                        .setAction(ACTION_SNOOZE)
                        .putExtra(StudyAlarmReceiver.EXTRA_SNOOZE_MINUTES, snoozeMins),
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);

        String sub = snoozeCount > 0
                ? "Snoozed ring #" + snoozeCount + " · tap to open, snooze " + snoozeMins + "m, or dismiss"
                : "Semestra study alarm · tap to open, snooze " + snoozeMins + "m, or dismiss";
        return new Notification.Builder(this, CHANNEL_SILENT_ALARM)
                .setSmallIcon(R.drawable.ic_scrollguard)
                .setContentTitle(title)
                .setContentText(sub)
                .setCategory(Notification.CATEGORY_ALARM)
                .setVisibility(Notification.VISIBILITY_PUBLIC)
                .setOngoing(true)
                .setAutoCancel(false)
                .setContentIntent(ringPending)
                .setFullScreenIntent(ringPending, true)
                .addAction(new Notification.Action.Builder(null, "Snooze " + snoozeMins + "m", snoozePending).build())
                .addAction(new Notification.Action.Builder(null, "Dismiss", dismissPending).build())
                .build();
    }

    private Notification buildPreviewNotification() {
        NotificationManager manager = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        if (manager != null) ensureChannels(manager);
        PendingIntent stopPending = PendingIntent.getService(this, 8406,
                new Intent(this, AlarmPlaybackService.class).setAction(ACTION_STOP_PREVIEW),
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        return new Notification.Builder(this, CHANNEL_SILENT_ALARM)
                .setSmallIcon(R.drawable.ic_scrollguard)
                .setContentTitle("Previewing alarm ringtone")
                .setContentText("Testing at " + AlarmSettings.volumePercent(this) + "% alarm volume")
                .setCategory(Notification.CATEGORY_ALARM)
                .addAction(new Notification.Action.Builder(null, "Stop", stopPending).build())
                .build();
    }

    private void postStatusNotification(String title, String body) {
        NotificationManager manager = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        if (manager == null) return;
        ensureChannels(manager);
        PendingIntent openAlarms = PendingIntent.getActivity(this, 8405,
                new Intent(this, MainActivity.class).putExtra("open_alarms", true)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP),
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        Notification notice = new Notification.Builder(this, CHANNEL_STATUS)
                .setSmallIcon(R.drawable.ic_scrollguard)
                .setContentTitle(title)
                .setContentText(body)
                .setAutoCancel(true)
                .setContentIntent(openAlarms)
                .build();
        manager.notify(MISSED_NOTIFICATION_ID, notice);
    }

    private static void ensureChannels(NotificationManager manager) {
        NotificationChannel alarmChannel = new NotificationChannel(
                CHANNEL_SILENT_ALARM, "Study alarms (active ring)", NotificationManager.IMPORTANCE_HIGH);
        alarmChannel.setDescription("Ongoing high-priority notification while a study alarm is ringing.");
        alarmChannel.setSound(null, null);
        alarmChannel.enableVibration(false);
        manager.createNotificationChannel(alarmChannel);

        NotificationChannel statusChannel = new NotificationChannel(
                CHANNEL_STATUS, "Alarm status & auto-snooze", NotificationManager.IMPORTANCE_DEFAULT);
        statusChannel.setDescription("Shows auto-snooze and missed alarm updates.");
        manager.createNotificationChannel(statusChannel);
    }

    private static String safe(String value, String fallback) {
        return value == null || value.trim().isEmpty() ? fallback : value.trim();
    }

    @Override public void onDestroy() {
        activeRinging = false;
        stopPlaybackOnly();
        super.onDestroy();
    }
}
