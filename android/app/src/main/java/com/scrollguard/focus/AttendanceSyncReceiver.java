package com.scrollguard.focus;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** Wakes at the scheduled post-class sync time and starts AttendanceSyncService cleanly. */
public final class AttendanceSyncReceiver extends BroadcastReceiver {
    @Override public void onReceive(Context context, Intent intent) {
        if (context == null) return;
        AttendanceSyncScheduler.schedule(context);
        if (!AttendancePortal.isAutoSyncEnabled(context)) return;
        try {
            Intent service = new Intent(context, AttendanceSyncService.class);
            context.startForegroundService(service);
        } catch (Exception e) {
            AttendancePortal.setLastSyncStatus(context, "Background sync deferred (" + e.getClass().getSimpleName() + ")");
        }
    }
}
