package com.scrollguard.focus;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.MediaStore;
import android.text.InputType;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.lang.ref.WeakReference;
import java.util.Random;

/** Lock-screen-capable ringing screen enforcing Strict mode puzzles (Photo Match, Math, Shake, Type). */
public final class AlarmRingActivity extends Activity implements SensorEventListener {
    private static final int REQUEST_MATCH_PHOTO = 8491;
    private static final int SHAKE_TARGET = 20;
    private static final String WAKE_PHRASE = "I am awake and ready";

    private static WeakReference<AlarmRingActivity> activeRef = new WeakReference<>(null);
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Random rng = new Random();

    private boolean alarmStrict = false;
    private String effectiveChallenge = AlarmSettings.CHALLENGE_NONE;
    private LinearLayout puzzleHost;

    // Math state
    private int mathTotal = 1;
    private int mathSolved = 0;
    private int mathExpected = 0;

    // Hold state
    private int holdTicks = 0;
    private Runnable holdRunnable;

    // Photo Match state
    private Bitmap refBitmap;
    private TextView photoStatusView;
    private ProgressBar photoProgressBar;

    // Shake state
    private SensorManager sensorManager;
    private Sensor accelerometer;
    private int shakeCount = 0;
    private long lastShakeAt = 0L;
    private TextView shakeStatusView;
    private ProgressBar shakeProgressBar;

    static void stopActive() {
        AlarmRingActivity current = activeRef.get();
        if (current != null && !current.isFinishing()) current.finish();
    }

    @Override protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        activeRef = new WeakReference<>(this);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            setShowWhenLocked(true);
            setTurnScreenOn(true);
        } else {
            getWindow().addFlags(WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED
                    | WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON);
        }
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);

        Intent intent = getIntent();
        String label = intent.getStringExtra(StudyAlarmReceiver.EXTRA_LABEL);
        String timeText = intent.getStringExtra(StudyAlarmReceiver.EXTRA_TIME);
        int snoozeCount = Math.max(0, intent.getIntExtra(StudyAlarmReceiver.EXTRA_SNOOZE_COUNT, 0));
        alarmStrict = intent.getBooleanExtra(StudyAlarmReceiver.EXTRA_STRICT, AlarmPlaybackService.isStrictRinging());
        String perAlarmPuzzle = intent.getStringExtra(StudyAlarmReceiver.EXTRA_PUZZLE);
        if (perAlarmPuzzle == null) perAlarmPuzzle = "";

        if (label == null || label.trim().isEmpty()) label = "Study alarm";
        if (timeText == null || timeText.trim().isEmpty()) {
            timeText = StudyAlarms.formatTime(java.time.LocalTime.now().getHour(), java.time.LocalTime.now().getMinute());
        }

        if (alarmStrict) {
            String fallback = AlarmSettings.wakeChallenge(this);
            if (AlarmSettings.CHALLENGE_NONE.equals(fallback) || AlarmSettings.CHALLENGE_HOLD.equals(fallback)) {
                fallback = AlarmSettings.CHALLENGE_MATH;
            }
            effectiveChallenge = perAlarmPuzzle.isEmpty()
                    ? fallback
                    : AlarmSettings.normalizeChallenge(perAlarmPuzzle, fallback);
            if (AlarmSettings.CHALLENGE_NONE.equals(effectiveChallenge)
                    || AlarmSettings.CHALLENGE_HOLD.equals(effectiveChallenge)) {
                effectiveChallenge = AlarmSettings.CHALLENGE_MATH;
            }
        } else {
            effectiveChallenge = perAlarmPuzzle.isEmpty()
                    ? AlarmSettings.wakeChallenge(this)
                    : AlarmSettings.normalizeChallenge(perAlarmPuzzle, AlarmSettings.CHALLENGE_NONE);
        }

        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setBackgroundColor(0xff0f172a);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setGravity(Gravity.CENTER);
        int pad = dp(24);
        root.setPadding(pad, pad, pad, pad);

        int maxSnoozes = AlarmSettings.maxAutoSnoozes(this);
        String topBadge;
        if (alarmStrict) {
            topBadge = "🔒 STRICT MODE  ·  " + AlarmSettings.challengeLabel(effectiveChallenge).toUpperCase();
        } else if (snoozeCount > 0) {
            topBadge = "SNOOZE #" + snoozeCount + (maxSnoozes > 0 ? " OF " + maxSnoozes : "") + "  ·  SEMESTRA";
        } else {
            topBadge = "SEMESTRA  /  EASY ALARM";
        }
        TextView brand = new TextView(this);
        brand.setText(topBadge);
        brand.setTextColor(alarmStrict ? 0xfff87171 : snoozeCount > 0 ? 0xfffbbf24 : 0xffbceb78);
        brand.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        brand.setTypeface(Typeface.DEFAULT_BOLD);
        brand.setGravity(Gravity.CENTER);
        root.addView(brand);

        TextView clock = new TextView(this);
        clock.setText(timeText);
        clock.setTextColor(Color.WHITE);
        clock.setTextSize(TypedValue.COMPLEX_UNIT_SP, 54);
        clock.setTypeface(Typeface.DEFAULT_BOLD);
        clock.setGravity(Gravity.CENTER);
        clock.setPadding(0, dp(12), 0, dp(4));
        root.addView(clock);

        TextView title = new TextView(this);
        title.setText(label);
        title.setTextColor(0xffe5e7eb);
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 19);
        title.setGravity(Gravity.CENTER);
        title.setPadding(0, 0, 0, dp(6));
        root.addView(title);

        TextView meta = new TextView(this);
        if (alarmStrict) {
            meta.setText("Solve the puzzle to turn off · Volume & snooze are locked");
            meta.setTextColor(0xfffca5a5);
        } else {
            int ringMins = AlarmSettings.ringDurationMinutes(this);
            int snoozeMins = AlarmSettings.snoozeMinutes(this);
            meta.setText((ringMins == 0 ? "Rings until dismissed" : "Rings " + ringMins + " min")
                    + (AlarmSettings.autoSnoozeEnabled(this) ? " · Auto-snooze " + snoozeMins + "m" : ""));
            meta.setTextColor(0xff94a3b8);
        }
        meta.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        meta.setGravity(Gravity.CENTER);
        meta.setPadding(0, 0, 0, dp(22));
        root.addView(meta);

        puzzleHost = new LinearLayout(this);
        puzzleHost.setOrientation(LinearLayout.VERTICAL);
        root.addView(puzzleHost, new LinearLayout.LayoutParams(-1, -2));

        renderChallenge(effectiveChallenge);

        if (!alarmStrict) {
            int snoozeMins = AlarmSettings.snoozeMinutes(this);
            LinearLayout snoozeRow = new LinearLayout(this);
            snoozeRow.setOrientation(LinearLayout.HORIZONTAL);
            LinearLayout.LayoutParams rowLp = new LinearLayout.LayoutParams(-1, dp(50));
            rowLp.topMargin = dp(14);

            Button snoozeDefault = styledButton("Snooze " + snoozeMins + " min", 0xff253147, Color.WHITE);
            LinearLayout.LayoutParams s1 = new LinearLayout.LayoutParams(0, -1, 1.4f);
            s1.rightMargin = dp(8);
            snoozeDefault.setOnClickListener(v -> snoozeAlarm(snoozeMins));
            snoozeRow.addView(snoozeDefault, s1);

            Button snoozeTen = styledButton("+10 min", 0xff1e293b, 0xffcbd5e1);
            snoozeTen.setOnClickListener(v -> snoozeAlarm(10));
            snoozeRow.addView(snoozeTen, new LinearLayout.LayoutParams(0, -1, 1f));
            root.addView(snoozeRow, rowLp);
        }

        scroll.addView(root);
        setContentView(scroll);
    }

    private void renderChallenge(String challenge) {
        unregisterShake();
        puzzleHost.removeAllViews();
        if (AlarmSettings.CHALLENGE_PHOTO.equals(challenge)) {
            buildPhotoMatchDismiss(puzzleHost);
        } else if (AlarmSettings.CHALLENGE_SHAKE.equals(challenge)) {
            buildShakeDismiss(puzzleHost);
        } else if (AlarmSettings.CHALLENGE_TYPE.equals(challenge)) {
            buildTypeDismiss(puzzleHost);
        } else if (AlarmSettings.CHALLENGE_MATH.equals(challenge)) {
            mathTotal = alarmStrict ? 2 : 1;
            mathSolved = 0;
            buildMathDismiss(puzzleHost);
        } else if (AlarmSettings.CHALLENGE_HOLD.equals(challenge) && !alarmStrict) {
            buildHoldDismiss(puzzleHost);
        } else if (!alarmStrict) {
            Button dismiss = styledButton("Dismiss alarm", 0xffbceb78, 0xff111827);
            dismiss.setOnClickListener(v -> dismissAlarmSolved());
            puzzleHost.addView(dismiss, new LinearLayout.LayoutParams(-1, dp(54)));
        } else {
            mathTotal = 2;
            mathSolved = 0;
            buildMathDismiss(puzzleHost);
        }
    }

    private void buildPhotoMatchDismiss(LinearLayout host) {
        refBitmap = AlarmPhotoMatcher.loadReference(this);
        LinearLayout box = cardBox();

        TextView heading = new TextView(this);
        heading.setText("Photo Match Puzzle");
        heading.setTextColor(Color.WHITE);
        heading.setTextSize(TypedValue.COMPLEX_UNIT_SP, 17);
        heading.setTypeface(Typeface.DEFAULT_BOLD);
        heading.setGravity(Gravity.CENTER);
        box.addView(heading);

        TextView sub = new TextView(this);
        sub.setText(refBitmap != null
                ? "Take a photo similar to your saved reference image to unlock & turn off the alarm."
                : "No reference photo saved yet. Use the backup math puzzle below to turn off.");
        sub.setTextColor(0xffcbd5e1);
        sub.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        sub.setGravity(Gravity.CENTER);
        sub.setPadding(0, dp(6), 0, dp(10));
        box.addView(sub);

        if (refBitmap != null) {
            ImageView preview = new ImageView(this);
            preview.setImageBitmap(refBitmap);
            preview.setScaleType(ImageView.ScaleType.CENTER_CROP);
            preview.setBackground(pillDrawable(0xff0f172a, 12));
            LinearLayout.LayoutParams imgLp = new LinearLayout.LayoutParams(dp(180), dp(180));
            imgLp.gravity = Gravity.CENTER_HORIZONTAL;
            imgLp.bottomMargin = dp(10);
            box.addView(preview, imgLp);

            photoProgressBar = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
            photoProgressBar.setMax(100);
            photoProgressBar.setProgress(0);
            LinearLayout.LayoutParams pbLp = new LinearLayout.LayoutParams(-1, dp(14));
            pbLp.bottomMargin = dp(6);
            box.addView(photoProgressBar, pbLp);

            photoStatusView = new TextView(this);
            photoStatusView.setText("Need ≥ " + AlarmPhotoMatcher.PASS_THRESHOLD + "% similarity");
            photoStatusView.setTextColor(0xff94a3b8);
            photoStatusView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
            photoStatusView.setGravity(Gravity.CENTER);
            photoStatusView.setPadding(0, 0, 0, dp(12));
            box.addView(photoStatusView);

            Button snap = styledButton("📷 Take matching photo", 0xffbceb78, 0xff111827);
            snap.setOnClickListener(v -> openCameraForMatch());
            box.addView(snap, new LinearLayout.LayoutParams(-1, dp(52)));

            Button fallback = styledButton("Camera unavailable? Solve 3 math puzzles", 0xff334155, 0xffe2e8f0);
            fallback.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
            LinearLayout.LayoutParams fLp = new LinearLayout.LayoutParams(-1, dp(42));
            fLp.topMargin = dp(10);
            fallback.setOnClickListener(v -> {
                mathTotal = 3;
                mathSolved = 0;
                puzzleHost.removeAllViews();
                buildMathDismiss(puzzleHost);
            });
            box.addView(fallback, fLp);
        } else {
            Button fallback = styledButton("Solve 3 math puzzles to dismiss", 0xffbceb78, 0xff111827);
            fallback.setOnClickListener(v -> {
                mathTotal = 3;
                mathSolved = 0;
                puzzleHost.removeAllViews();
                buildMathDismiss(puzzleHost);
            });
            box.addView(fallback, new LinearLayout.LayoutParams(-1, dp(52)));
        }
        host.addView(box, new LinearLayout.LayoutParams(-1, -2));
    }

    private void openCameraForMatch() {
        Intent cam = new Intent(MediaStore.ACTION_IMAGE_CAPTURE);
        try {
            startActivityForResult(cam, REQUEST_MATCH_PHOTO);
        } catch (Exception e) {
            Toast.makeText(this, "No camera app available — use math fallback", Toast.LENGTH_SHORT).show();
        }
    }

    @Override protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode != REQUEST_MATCH_PHOTO || resultCode != RESULT_OK || data == null || data.getExtras() == null) {
            return;
        }
        Object raw = data.getExtras().get("data");
        if (!(raw instanceof Bitmap) || refBitmap == null) {
            Toast.makeText(this, "Could not read photo — try again", Toast.LENGTH_SHORT).show();
            return;
        }
        Bitmap sample = (Bitmap) raw;
        AlarmPhotoMatcher.MatchResult result = AlarmPhotoMatcher.compare(refBitmap, sample);
        if (photoProgressBar != null) photoProgressBar.setProgress(result.score);
        if (result.passed) {
            if (photoStatusView != null) {
                photoStatusView.setText(result.summary() + " — Unlocked!");
                photoStatusView.setTextColor(0xffbceb78);
            }
            Toast.makeText(this, "Photo matched (" + result.score + "%)! Alarm dismissed.", Toast.LENGTH_SHORT).show();
            dismissAlarmSolved();
        } else {
            if (photoStatusView != null) {
                photoStatusView.setText(result.summary() + "\nNot the same object — try matching framing & angle.");
                photoStatusView.setTextColor(0xfffca5a5);
            }
            Toast.makeText(this, "Different photo rejected (" + result.score + "% < " + AlarmPhotoMatcher.PASS_THRESHOLD + "%).", Toast.LENGTH_LONG).show();
        }
    }

    private void buildMathDismiss(LinearLayout host) {
        int op = rng.nextInt(3);
        int a, b;
        String expr;
        if (op == 0) {
            a = 14 + rng.nextInt(45);
            b = 13 + rng.nextInt(37);
            mathExpected = a + b;
            expr = a + " + " + b;
        } else if (op == 1) {
            a = 35 + rng.nextInt(55);
            b = 12 + rng.nextInt(25);
            mathExpected = a - b;
            expr = a + " - " + b;
        } else {
            a = 4 + rng.nextInt(9);
            b = 6 + rng.nextInt(8);
            mathExpected = a * b;
            expr = a + " × " + b;
        }

        LinearLayout box = cardBox();
        TextView step = new TextView(this);
        step.setText("Puzzle " + (mathSolved + 1) + " of " + mathTotal);
        step.setTextColor(0xfffbbf24);
        step.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        step.setTypeface(Typeface.DEFAULT_BOLD);
        step.setGravity(Gravity.CENTER);
        box.addView(step);

        TextView prompt = new TextView(this);
        prompt.setText("Solve:  " + expr + " = ?");
        prompt.setTextColor(Color.WHITE);
        prompt.setTextSize(TypedValue.COMPLEX_UNIT_SP, 24);
        prompt.setTypeface(Typeface.DEFAULT_BOLD);
        prompt.setGravity(Gravity.CENTER);
        prompt.setPadding(0, dp(6), 0, dp(10));
        box.addView(prompt);

        EditText answer = new EditText(this);
        answer.setHint("Enter answer");
        answer.setHintTextColor(0xff94a3b8);
        answer.setTextColor(Color.WHITE);
        answer.setGravity(Gravity.CENTER);
        answer.setInputType(InputType.TYPE_CLASS_NUMBER);
        answer.setTextSize(TypedValue.COMPLEX_UNIT_SP, 20);
        LinearLayout.LayoutParams ansLp = new LinearLayout.LayoutParams(-1, -2);
        ansLp.bottomMargin = dp(12);
        box.addView(answer, ansLp);

        Button verify = styledButton(mathSolved + 1 < mathTotal ? "Check & Next" : "Verify & Turn Off",
                0xffbceb78, 0xff111827);
        verify.setOnClickListener(v -> {
            int parsed = -9999;
            try { parsed = Integer.parseInt(answer.getText().toString().trim()); } catch (NumberFormatException ignored) { }
            if (parsed == mathExpected) {
                mathSolved++;
                if (mathSolved >= mathTotal) {
                    dismissAlarmSolved();
                } else {
                    host.removeAllViews();
                    buildMathDismiss(host);
                }
            } else {
                answer.setError("Wrong — try again");
                answer.setText("");
                Toast.makeText(this, "Wrong answer — solve " + expr, Toast.LENGTH_SHORT).show();
            }
        });
        box.addView(verify, new LinearLayout.LayoutParams(-1, dp(50)));
        host.addView(box, new LinearLayout.LayoutParams(-1, -2));
    }

    private void buildShakeDismiss(LinearLayout host) {
        shakeCount = 0;
        LinearLayout box = cardBox();

        TextView heading = new TextView(this);
        heading.setText("Shake Phone " + SHAKE_TARGET + "×");
        heading.setTextColor(Color.WHITE);
        heading.setTextSize(TypedValue.COMPLEX_UNIT_SP, 20);
        heading.setTypeface(Typeface.DEFAULT_BOLD);
        heading.setGravity(Gravity.CENTER);
        box.addView(heading);

        shakeStatusView = new TextView(this);
        shakeStatusView.setText("0 / " + SHAKE_TARGET + " shakes");
        shakeStatusView.setTextColor(0xffbceb78);
        shakeStatusView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 28);
        shakeStatusView.setTypeface(Typeface.DEFAULT_BOLD);
        shakeStatusView.setGravity(Gravity.CENTER);
        shakeStatusView.setPadding(0, dp(10), 0, dp(10));
        box.addView(shakeStatusView);

        shakeProgressBar = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        shakeProgressBar.setMax(SHAKE_TARGET);
        shakeProgressBar.setProgress(0);
        box.addView(shakeProgressBar, new LinearLayout.LayoutParams(-1, dp(16)));

        Button fallback = styledButton("No sensor? Switch to Math puzzle", 0xff334155, 0xffe2e8f0);
        fallback.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        LinearLayout.LayoutParams fLp = new LinearLayout.LayoutParams(-1, dp(42));
        fLp.topMargin = dp(12);
        fallback.setOnClickListener(v -> renderChallenge(AlarmSettings.CHALLENGE_MATH));
        box.addView(fallback, fLp);

        host.addView(box, new LinearLayout.LayoutParams(-1, -2));

        sensorManager = (SensorManager) getSystemService(SENSOR_SERVICE);
        if (sensorManager != null) {
            accelerometer = sensorManager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER);
            if (accelerometer != null) {
                sensorManager.registerListener(this, accelerometer, SensorManager.SENSOR_DELAY_UI);
            }
        }
    }

    @Override public void onSensorChanged(SensorEvent event) {
        if (event == null || event.values.length < 3 || !AlarmSettings.CHALLENGE_SHAKE.equals(effectiveChallenge)) return;
        float x = event.values[0], y = event.values[1], z = event.values[2];
        double gForce = Math.sqrt(x * x + y * y + z * z) / SensorManager.GRAVITY_EARTH;
        long now = System.currentTimeMillis();
        if (gForce > 2.2 && now - lastShakeAt > 250L) {
            lastShakeAt = now;
            shakeCount++;
            if (shakeProgressBar != null) shakeProgressBar.setProgress(Math.min(SHAKE_TARGET, shakeCount));
            if (shakeStatusView != null) shakeStatusView.setText(shakeCount + " / " + SHAKE_TARGET + " shakes");
            if (shakeCount >= SHAKE_TARGET) {
                unregisterShake();
                dismissAlarmSolved();
            }
        }
    }

    @Override public void onAccuracyChanged(Sensor sensor, int accuracy) { }

    private void unregisterShake() {
        try {
            if (sensorManager != null) sensorManager.unregisterListener(this);
        } catch (Throwable ignored) { }
    }

    private void buildTypeDismiss(LinearLayout host) {
        LinearLayout box = cardBox();
        TextView heading = new TextView(this);
        heading.setText("Type this phrase to turn off:");
        heading.setTextColor(0xffcbd5e1);
        heading.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        heading.setGravity(Gravity.CENTER);
        box.addView(heading);

        TextView phrase = new TextView(this);
        phrase.setText("\"" + WAKE_PHRASE + "\"");
        phrase.setTextColor(Color.WHITE);
        phrase.setTextSize(TypedValue.COMPLEX_UNIT_SP, 18);
        phrase.setTypeface(Typeface.DEFAULT_BOLD);
        phrase.setGravity(Gravity.CENTER);
        phrase.setPadding(0, dp(8), 0, dp(12));
        box.addView(phrase);

        EditText input = new EditText(this);
        input.setHint("Type here");
        input.setHintTextColor(0xff94a3b8);
        input.setTextColor(Color.WHITE);
        input.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.bottomMargin = dp(12);
        box.addView(input, lp);

        Button verify = styledButton("Verify & Turn Off", 0xffbceb78, 0xff111827);
        verify.setOnClickListener(v -> {
            String typed = input.getText().toString().trim().replaceAll("\\s+", " ");
            if (typed.equalsIgnoreCase(WAKE_PHRASE)) {
                dismissAlarmSolved();
            } else {
                input.setError("Phrase does not match");
                Toast.makeText(this, "Type exactly: " + WAKE_PHRASE, Toast.LENGTH_SHORT).show();
            }
        });
        box.addView(verify, new LinearLayout.LayoutParams(-1, dp(50)));
        host.addView(box, new LinearLayout.LayoutParams(-1, -2));
    }

    private void buildHoldDismiss(LinearLayout host) {
        Button hold = styledButton("Hold 3s to Dismiss", 0xffbceb78, 0xff111827);
        holdRunnable = new Runnable() {
            @Override public void run() {
                holdTicks++;
                if (holdTicks >= 3) {
                    hold.setText("Dismissed");
                    dismissAlarmSolved();
                } else {
                    hold.setText("Keep holding... " + (3 - holdTicks) + "s");
                    handler.postDelayed(this, 1000L);
                }
            }
        };
        hold.setOnTouchListener((v, event) -> {
            int act = event.getActionMasked();
            if (act == MotionEvent.ACTION_DOWN) {
                holdTicks = 0;
                hold.setText("Keep holding... 3s");
                handler.removeCallbacks(holdRunnable);
                handler.postDelayed(holdRunnable, 1000L);
                return true;
            }
            if (act == MotionEvent.ACTION_UP || act == MotionEvent.ACTION_CANCEL) {
                handler.removeCallbacks(holdRunnable);
                holdTicks = 0;
                hold.setText("Hold 3s to Dismiss");
                return true;
            }
            return false;
        });
        host.addView(hold, new LinearLayout.LayoutParams(-1, dp(56)));
    }

    private LinearLayout cardBox() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(16), dp(16), dp(16), dp(16));
        box.setBackground(pillDrawable(0xff1e293b, 18));
        return box;
    }

    private Button styledButton(String text, int bg, int fg) {
        Button b = new Button(this);
        b.setText(text);
        b.setTextColor(fg);
        b.setBackground(pillDrawable(bg, 14));
        b.setAllCaps(false);
        b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        b.setTypeface(Typeface.DEFAULT_BOLD);
        return b;
    }

    private GradientDrawable pillDrawable(int color, int radiusDp) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(color);
        d.setCornerRadius(dp(radiusDp));
        return d;
    }

    private void dismissAlarmSolved() {
        unregisterShake();
        try {
            startService(new Intent(this, AlarmPlaybackService.class)
                    .setAction(AlarmPlaybackService.ACTION_DISMISS)
                    .putExtra(StudyAlarmReceiver.EXTRA_SOLVED, true));
        } catch (Throwable ignored) { }
        StudyAlarmReceiver.cancelNotification(this);
        finish();
    }

    private void snoozeAlarm(int minutes) {
        if (alarmStrict) return;
        unregisterShake();
        try {
            startService(new Intent(this, AlarmPlaybackService.class)
                    .setAction(AlarmPlaybackService.ACTION_SNOOZE)
                    .putExtra(StudyAlarmReceiver.EXTRA_SNOOZE_MINUTES, minutes));
        } catch (Throwable ignored) { }
        finish();
    }

    @Override public void onBackPressed() {
        // Prevent accidental back-press dismissal while alarm is ringing
    }

    @Override public boolean dispatchKeyEvent(KeyEvent event) {
        int code = event.getKeyCode();
        if (code == KeyEvent.KEYCODE_VOLUME_UP || code == KeyEvent.KEYCODE_VOLUME_DOWN) {
            if (alarmStrict) {
                // In Strict mode, volume buttons NEVER snooze or mute the alarm!
                return true;
            }
            if (event.getAction() == KeyEvent.ACTION_DOWN) {
                if (AlarmSettings.VOL_BTN_SNOOZE.equals(AlarmSettings.volumeButtonAction(this))) {
                    snoozeAlarm(AlarmSettings.snoozeMinutes(this));
                }
            }
            return true;
        }
        return super.dispatchKeyEvent(event);
    }

    @Override protected void onDestroy() {
        unregisterShake();
        if (holdRunnable != null) handler.removeCallbacks(holdRunnable);
        if (activeRef.get() == this) activeRef.clear();
        super.onDestroy();
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }
}
