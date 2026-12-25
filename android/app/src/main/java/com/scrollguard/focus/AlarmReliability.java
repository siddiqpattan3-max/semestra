package com.scrollguard.focus;

import android.app.Activity;
import android.app.AlarmManager;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.admin.DevicePolicyManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ResolveInfo;
import android.net.Uri;
import android.os.Build;
import android.os.PowerManager;
import android.provider.Settings;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Exact-alarm helpers, reliability diagnostics, Device Admin helpers, and safe Settings launchers. */
final class AlarmReliability {
    static final int REQUEST_DEVICE_ADMIN = 621;

    private AlarmReliability() { }

    static ComponentName adminComponent(Context context) {
        return new ComponentName(context, SemestraDeviceAdminReceiver.class);
    }

    static boolean isDeviceAdminActive(Context context) {
        DevicePolicyManager dpm = (DevicePolicyManager) context.getSystemService(Context.DEVICE_POLICY_SERVICE);
        return dpm != null && dpm.isAdminActive(adminComponent(context));
    }

    static boolean requestDeviceAdmin(Activity activity) {
        try {
            Intent intent = new Intent(DevicePolicyManager.ACTION_ADD_DEVICE_ADMIN)
                    .putExtra(DevicePolicyManager.EXTRA_DEVICE_ADMIN, adminComponent(activity))
                    .putExtra(DevicePolicyManager.EXTRA_ADD_EXPLANATION,
                            "Prevents accidental uninstallation of Semestra while Device Admin is active. You can turn it off anytime in Android Device admin apps. To stop Android from killing alarms, also set Battery to Unrestricted.");
            activity.startActivityForResult(intent, REQUEST_DEVICE_ADMIN);
            return true;
        } catch (Exception ignored) {
            return openAppInfoSettings(activity);
        }
    }

    static boolean removeDeviceAdmin(Context context) {
        DevicePolicyManager dpm = (DevicePolicyManager) context.getSystemService(Context.DEVICE_POLICY_SERVICE);
        ComponentName admin = adminComponent(context);
        if (dpm == null || !dpm.isAdminActive(admin)) return false;
        dpm.removeActiveAdmin(admin);
        return true;
    }

    static boolean canScheduleExactAlarms(Context context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return true;
        AlarmManager alarms = (AlarmManager) context.getSystemService(Context.ALARM_SERVICE);
        return alarms != null && alarms.canScheduleExactAlarms();
    }

    static boolean isIgnoringBatteryOptimizations(Context context) {
        PowerManager pm = (PowerManager) context.getSystemService(Context.POWER_SERVICE);
        return pm != null && pm.isIgnoringBatteryOptimizations(context.getPackageName());
    }

    static boolean notificationsEnabled(Context context) {
        return !EngineeringReminderAlarm.permissionNeeded(context);
    }

    static boolean isUnusedAppWhitelisted(Context context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return true;
        try {
            return context.getPackageManager().isAutoRevokeWhitelisted();
        } catch (Throwable ignored) {
            return true;
        }
    }

    static boolean canUseFullScreenIntent(Context context) {
        if (Build.VERSION.SDK_INT < 34) return true;
        NotificationManager nm = (NotificationManager) context.getSystemService(Context.NOTIFICATION_SERVICE);
        return nm == null || nm.canUseFullScreenIntent();
    }

    static void scheduleExactOrIdle(Context context, long triggerAtMillis, PendingIntent operation) {
        AlarmManager alarms = (AlarmManager) context.getSystemService(Context.ALARM_SERVICE);
        if (alarms == null || operation == null) return;
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S || alarms.canScheduleExactAlarms()) {
            try {
                alarms.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtMillis, operation);
                return;
            } catch (SecurityException ignored) { }
        }
        alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtMillis, operation);
    }

    static void scheduleAlarmClockOrIdle(Context context, long triggerAtMillis,
                                         PendingIntent showIntent, PendingIntent fireIntent) {
        AlarmManager alarms = (AlarmManager) context.getSystemService(Context.ALARM_SERVICE);
        if (alarms == null || fireIntent == null) return;
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S || alarms.canScheduleExactAlarms()) {
            try {
                alarms.setAlarmClock(new AlarmManager.AlarmClockInfo(triggerAtMillis, showIntent), fireIntent);
                return;
            } catch (SecurityException ignored) { }
        }
        alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtMillis, fireIntent);
    }

    static int readyCoreChecks(Context context) {
        int score = 0;
        if (isIgnoringBatteryOptimizations(context)) score++;
        if (canScheduleExactAlarms(context)) score++;
        if (notificationsEnabled(context)) score++;
        if (isUnusedAppWhitelisted(context)) score++;
        return score;
    }

    static int totalCoreChecks() { return 4; }

    static String summaryLine(Context context) {
        List<String> missing = new ArrayList<>();
        if (!isIgnoringBatteryOptimizations(context)) missing.add("Battery");
        if (!canScheduleExactAlarms(context)) missing.add("Alarms");
        if (!notificationsEnabled(context)) missing.add("Notifications");
        if (!isUnusedAppWhitelisted(context)) missing.add("Unused pause");
        if (missing.isEmpty()) {
            return isDeviceAdminActive(context)
                    ? "4 of 4 alarm checks ready · Device Admin on"
                    : "4 of 4 alarm checks ready · tap for Device Admin & OEM tips";
        }
        return "Needs " + String.join(", ", missing) + " · tap to configure";
    }

    static String oemGuidance() {
        String brand = ((Build.MANUFACTURER == null ? "" : Build.MANUFACTURER)
                + " " + (Build.BRAND == null ? "" : Build.BRAND)).toLowerCase(Locale.ROOT);
        if (brand.contains("vivo") || brand.contains("iqoo")) {
            return "Vivo / Funtouch OS:\n"
                    + "1. App info -> Battery -> Unrestricted\n"
                    + "2. iManager -> App manager -> Autostart -> enable Semestra\n"
                    + "3. Background power management -> Allow high background power consumption\n"
                    + "4. Lock Semestra in Recents (swipe down or tap Lock icon) so alarms stay alive.";
        }
        if (brand.contains("xiaomi") || brand.contains("redmi") || brand.contains("poco")) {
            return "Xiaomi / MIUI / HyperOS:\n"
                    + "1. App info -> Battery saver -> No restrictions\n"
                    + "2. Security -> Permissions -> Autostart -> enable Semestra\n"
                    + "3. Lock Semestra in Recents.";
        }
        if (brand.contains("oppo") || brand.contains("realme") || brand.contains("oneplus")) {
            return "OPPO / realme / OnePlus:\n"
                    + "1. App info -> Battery usage -> Allow background activity & Auto launch\n"
                    + "2. Disable battery optimization and lock Semestra in Recents.";
        }
        if (brand.contains("samsung")) {
            return "Samsung One UI:\n"
                    + "1. App info -> Battery -> Unrestricted\n"
                    + "2. Device care -> Battery -> Background usage limits -> Never auto sleeping apps -> add Semestra.";
        }
        return "Android background alarm checklist:\n"
                + "1. App info -> Battery -> Unrestricted (ignore battery optimizations)\n"
                + "2. Allow Alarms & reminders and Notifications\n"
                + "3. Turn off Pause app activity if unused.";
    }

    static boolean openBatteryOptimizationSettings(Context context) {
        return launchIntent(context, new Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
                || openAppInfoSettings(context);
    }

    static boolean openExactAlarmSettings(Context context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            Intent intent = new Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM)
                    .setData(Uri.parse("package:" + context.getPackageName()));
            if (launchIntent(context, intent)) return true;
        }
        return openAppInfoSettings(context);
    }

    static boolean openNotificationSettings(Context context) {
        Intent intent = new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                .putExtra(Settings.EXTRA_APP_PACKAGE, context.getPackageName());
        return launchIntent(context, intent) || openAppInfoSettings(context);
    }

    static boolean openFullScreenIntentSettings(Context context) {
        if (Build.VERSION.SDK_INT >= 34) {
            Intent intent = new Intent(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT)
                    .setData(Uri.parse("package:" + context.getPackageName()));
            if (launchIntent(context, intent)) return true;
        }
        return openNotificationSettings(context);
    }

    static boolean openAppInfoSettings(Context context) {
        Intent intent = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                Uri.parse("package:" + context.getPackageName()));
        return launchIntent(context, intent);
    }

    static boolean openOemBackgroundSettings(Context context) {
        ComponentName[] candidates = {
                new ComponentName("com.iqoo.secure", "com.iqoo.secure.ui.phoneoptimize.BgStartUpManager"),
                new ComponentName("com.iqoo.secure", "com.iqoo.secure.ui.phoneoptimize.AddWhiteListActivity"),
                new ComponentName("com.vivo.permissionmanager", "com.vivo.permissionmanager.activity.BgStartUpManagerActivity"),
                new ComponentName("com.miui.securitycenter", "com.miui.permcenter.autostart.AutoStartManagementActivity"),
                new ComponentName("com.coloros.safecenter", "com.coloros.safecenter.permission.startup.StartupAppListActivity"),
                new ComponentName("com.oplus.safecenter", "com.oplus.safecenter.permission.startup.StartupAppListActivity"),
                new ComponentName("com.samsung.android.lool", "com.samsung.android.sm.battery.ui.BatteryActivity")
        };
        for (ComponentName candidate : candidates) {
            Intent intent = new Intent().setComponent(candidate);
            ResolveInfo resolved = context.getPackageManager().resolveActivity(intent, 0);
            if (resolved != null && resolved.activityInfo != null && resolved.activityInfo.exported
                    && launchIntent(context, intent)) {
                return true;
            }
        }
        return openBatteryOptimizationSettings(context);
    }

    private static boolean launchIntent(Context context, Intent intent) {
        try {
            if (!(context instanceof Activity)) intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            context.startActivity(intent);
            return true;
        } catch (Exception ignored) {
            return false;
        }
    }
}
