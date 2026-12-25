package com.scrollguard.focus;

import android.app.AlarmManager;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.os.Build;

import org.json.JSONObject;

/**
 * Lightweight periodic background checker (AlarmManager, zero Play Services/FCM dependency)
 * that notifies students of new DM requests or unread community messages.
 */
public final class CommunityNotificationScheduler extends BroadcastReceiver {
    private static final String CHANNEL_ID = "semestra_community_alerts";
    private static final String PREFS = "semestra_comm_notif";
    private static final int REQ_CODE = 88412;

    static void schedule(Context context) {
        if (context == null) return;
        AlarmManager am = (AlarmManager) context.getSystemService(Context.ALARM_SERVICE);
        if (am == null) return;
        Intent intent = new Intent(context, CommunityNotificationScheduler.class);
        PendingIntent pi = PendingIntent.getBroadcast(
                context, REQ_CODE, intent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        long first = System.currentTimeMillis() + 5 * 60_000L;
        am.setInexactRepeating(AlarmManager.RTC_WAKEUP, first, AlarmManager.INTERVAL_FIFTEEN_MINUTES, pi);
    }

    @Override
    public void onReceive(Context context, Intent intent) {
        if (!SupabaseClient.isSignedIn(context)) return;
        PendingResult pending = goAsync();
        String myUid = SupabaseClient.userId(context);
        SharedPreferences sp = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);

        CommunityClient.listDmThreads(context, (ok, msg, items) -> {
            int incomingReqs = 0;
            String lastRequester = "";
            if (ok && items != null) {
                for (int i = 0; i < items.length(); i++) {
                    JSONObject r = items.optJSONObject(i);
                    if (r != null && "pending".equals(r.optString("status"))
                            && myUid.equals(r.optString("recipient_id"))) {
                        incomingReqs++;
                        lastRequester = r.optString("requester_username", "A classmate");
                    }
                }
            }
            int prevReqs = sp.getInt("last_dm_reqs", 0);
            if (incomingReqs > prevReqs) {
                postNotification(context, 4101,
                        "New Semestra DM Request",
                        "@" + lastRequester + " wants to chat with you privately.");
            }
            sp.edit().putInt("last_dm_reqs", incomingReqs).apply();

            CommunityClient.listCommunities(context, (cOk, cMsg, rooms) -> {
                int totalUnread = 0;
                String sampleRoom = "";
                if (cOk && rooms != null) {
                    for (int i = 0; i < rooms.length(); i++) {
                        JSONObject c = rooms.optJSONObject(i);
                        if (c == null || !c.optBoolean("_joined") || c.optBoolean("_muted")) continue;
                        int u = c.optInt("_unread_count", 0);
                        if (u > 0) {
                            totalUnread += u;
                            if (sampleRoom.isEmpty()) sampleRoom = c.optString("name", "Community");
                        }
                    }
                }
                int prevUnread = sp.getInt("last_unread", 0);
                if (totalUnread > prevUnread && totalUnread > 0) {
                    postNotification(context, 4102,
                            totalUnread + " unread messages in Semestra",
                            "New activity in " + (sampleRoom.isEmpty() ? "your communities" : sampleRoom));
                }
                sp.edit().putInt("last_unread", totalUnread).apply();
                pending.finish();
            });
        });
    }

    private static void postNotification(Context context, int id, String title, String body) {
        if (Build.VERSION.SDK_INT >= 33 && context.checkSelfPermission(
                android.Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            return;
        }
        NotificationManager nm = (NotificationManager) context.getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm == null) return;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            NotificationChannel ch = new NotificationChannel(
                    CHANNEL_ID, "Semestra Community", NotificationManager.IMPORTANCE_DEFAULT);
            nm.createNotificationChannel(ch);
        }
        Intent open = new Intent(context, MainActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        PendingIntent pi = PendingIntent.getActivity(
                context, id, open, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        Notification.Builder b = (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
                ? new Notification.Builder(context, CHANNEL_ID)
                : new Notification.Builder(context))
                .setSmallIcon(R.drawable.ic_scrollguard)
                .setContentTitle(title)
                .setContentText(body)
                .setAutoCancel(true)
                .setContentIntent(pi);
        nm.notify(id, b.build());
    }
}
