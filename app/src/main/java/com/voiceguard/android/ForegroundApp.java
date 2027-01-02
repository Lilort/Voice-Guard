package com.voiceguard.android;

import android.app.AppOpsManager;
import android.app.KeyguardManager;
import android.app.usage.UsageEvents;
import android.app.usage.UsageStatsManager;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.os.PowerManager;
import android.os.Process;
import android.util.Log;

/**
 * Определение приложения на переднем плане через UsageStats
 * (нужно для фильтра «работать только в выбранных приложениях»).
 * На Android 12+ система скрывает, какое именно приложение
 * записывает микрофон, поэтому используется приложение,
 * которое было на экране в момент начала записи.
 */
public final class ForegroundApp {
    private static final String TAG = "VoiceGuard";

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
            Log.w(TAG, "Usage access check failed", e);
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
            Log.w(TAG, "Foreground app lookup failed", e);
            return null;
        }
    }

    /**
     * Экран выключен или устройство заблокировано. В этом состоянии
     * статистика не знает, какое приложение пишет микрофон
     * (например, звонок или голосовое на локскрине), поэтому фильтр
     * приложений не должен блокировать защиту.
     */
    public static boolean isDeviceLockedOrScreenOff(Context context) {
        try {
            PowerManager pm =
                    (PowerManager) context.getSystemService(
                            Context.POWER_SERVICE
                    );
            if (pm != null && !pm.isInteractive()) {
                return true;
            }
            KeyguardManager km =
                    (KeyguardManager) context.getSystemService(
                            Context.KEYGUARD_SERVICE
                    );
            return km != null && km.isKeyguardLocked();
        } catch (Exception e) {
            Log.w(TAG, "Lock state check failed", e);
            return false;
        }
    }

    /**
     * Приложение — лаунчер или системный UI: значит, реального
     * приложения на экране нет, и фильтровать по нему нельзя.
     */
    public static boolean isLauncher(Context context, String pkg) {
        if (pkg == null) {
            return false;
        }
        try {
            if ("com.android.systemui".equals(pkg)) {
                return true;
            }
            Intent home = new Intent(Intent.ACTION_MAIN);
            home.addCategory(Intent.CATEGORY_HOME);
            ResolveInfo ri = context.getPackageManager().resolveActivity(
                    home,
                    PackageManager.MATCH_DEFAULT_ONLY
            );
            return ri != null
                    && ri.activityInfo != null
                    && pkg.equals(ri.activityInfo.packageName);
        } catch (Exception e) {
            Log.w(TAG, "Launcher resolve failed", e);
            return false;
        }
    }
}
