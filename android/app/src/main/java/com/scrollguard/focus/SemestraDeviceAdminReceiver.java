package com.scrollguard.focus;

import android.app.admin.DeviceAdminReceiver;
import android.content.Context;
import android.content.Intent;
import android.widget.Toast;

/** Optional Device Administrator receiver so casual app uninstallation is blocked while active. */
public final class SemestraDeviceAdminReceiver extends DeviceAdminReceiver {
    @Override public void onEnabled(Context context, Intent intent) {
        Toast.makeText(context, "Semestra Device Admin active", Toast.LENGTH_SHORT).show();
    }

    @Override public CharSequence onDisableRequested(Context context, Intent intent) {
        return "Deactivating Device Admin removes Semestra's casual-uninstall protection.";
    }

    @Override public void onDisabled(Context context, Intent intent) {
        Toast.makeText(context, "Semestra Device Admin removed", Toast.LENGTH_SHORT).show();
    }
}
