package com.voiceguard.android;

import android.app.AppOpsManager;
import android.app.usage.UsageEvents;
import android.app.usage.UsageStatsManager;
import android.content.Context;
import android.os.Process;

/**
 * Определение приложения на переднем плане через UsageStats
 * (нужно для фильтра «работать только в выбранных приложениях»).
 * На Android 12+ система скрывает, какое именно приложение
 * записывает микрофон, поэтому используется приложение,
 * которое было на экране в момент начала записи.
 */
public final class ForegroundApp {
    private ForegroundApp() {
    }

    public static boolean hasUsageAccess(Context context) {
        try {
            AppOpsManager appOps =
                    (AppOpsManager) context.getSystemService(
                            Context.APP_OPS_SERVICE
                    );
            if (appOps == null) {
                return false;
            }
            int mode = appOps.unsafeCheckOpNoThrow(
                    AppOpsManager.OPSTR_GET_USAGE_STATS,
                    Process.myUid(),
                    context.getPackageName()
            );
            return mode == AppOpsManager.MODE_ALLOWED;
        } catch (Exception e) {
            return false;
        }
    }

    public static String getForegroundPackage(Context context) {
        try {
            UsageStatsManager usm =
                    (UsageStatsManager) context.getSystemService(
                            Context.USAGE_STATS_SERVICE
                    );
            if (usm == null) {
                return null;
            }
            long now = System.currentTimeMillis();
            UsageEvents events = usm.queryEvents(now - 60_000L, now);
            if (events == null) {
                return null;
            }
            String last = null;
            UsageEvents.Event event = new UsageEvents.Event();
            while (events.hasNextEvent()) {
                events.getNextEvent(event);
                if (event.getEventType()
                        == UsageEvents.Event.ACTIVITY_RESUMED) {
                    last = event.getPackageName();
                }
            }
            return last;
        } catch (Exception e) {
            return null;
        }
    }
}
