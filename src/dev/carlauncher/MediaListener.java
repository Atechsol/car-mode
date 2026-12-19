package dev.carlauncher;

import android.app.Notification;
import android.os.Bundle;
import android.os.SystemClock;
import android.service.notification.NotificationListenerService;
import android.service.notification.StatusBarNotification;

/**
 * Holding notification access is what lets Car Mode see media sessions. It also reads Google Maps'
 * ongoing navigation notification (next turn + distance) so the Maps card can show it. Nothing is stored
 * or sent anywhere: the latest step lives in memory only.
 */
public class MediaListener extends NotificationListenerService {
    private static final String MAPS = "com.google.android.apps.maps";
    static volatile NavInfo nav;

    @Override public void onListenerConnected() { scan(); }

    @Override public void onNotificationPosted(StatusBarNotification sbn) { if (MAPS.equals(sbn.getPackageName())) scan(); }

    @Override public void onNotificationRemoved(StatusBarNotification sbn) { if (MAPS.equals(sbn.getPackageName())) scan(); }

    private void scan() {
        NavInfo found = null;
        try {
            StatusBarNotification[] all = getActiveNotifications();
            if (all != null) for (StatusBarNotification sbn : all) {
                if (!MAPS.equals(sbn.getPackageName())) continue;
                Notification n = sbn.getNotification();
                if ((n.flags & Notification.FLAG_ONGOING_EVENT) == 0) continue;
                Bundle e = n.extras;
                NavInfo i = NavInfo.parse(e.getCharSequence(Notification.EXTRA_TITLE), e.getCharSequence(Notification.EXTRA_TEXT),
                        e.getCharSequence(Notification.EXTRA_SUB_TEXT), SystemClock.elapsedRealtime());
                if (i != null) { found = i; break; }
            }
        } catch (Exception ignored) { }
        nav = found;
    }
}
