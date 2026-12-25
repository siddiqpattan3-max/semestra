package com.scrollguard.focus;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

public final class FocusDndReceiver extends BroadcastReceiver {
    @Override public void onReceive(Context context, Intent intent) { FocusDnd.recover(context); }
}
