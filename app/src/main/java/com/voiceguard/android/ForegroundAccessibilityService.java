package com.voiceguard.android;

import android.accessibilityservice.AccessibilityService;
import android.content.Intent;
import android.view.accessibility.AccessibilityEvent;

/**
 * Запасной источник определения приложения на экране для фильтра
 * приложений. Нужен на прошивках, где UsageStats возвращает пустоту
 * (часть Xiaomi/Huawei/OPPO и т.п.). Слушает только события смены
 * окна, содержимое экрана не читает.
 */
public class ForegroundAccessibilityService extends AccessibilityService {
    private static volatile boolean connected = false;
    private static volatile String lastPackage = null;

    public static boolean isConnected() {
        return connected;
    }

    public static String getLastPackage() {
        return lastPackage;
    }

    @Override
    protected void onServiceConnected() {
        super.onServiceConnected();
        connected = true;
    }

    @Override
    public void onAccessibilityEvent(AccessibilityEvent event) {
        if (event == null) {
            return;
        }
        if (event.getEventType()
                == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) {
            CharSequence pkg = event.getPackageName();
            if (pkg != null) {
                lastPackage = pkg.toString();
            }
        }
    }

    @Override
    public void onInterrupt() {
    }

    @Override
    public boolean onUnbind(Intent intent) {
        connected = false;
        return super.onUnbind(intent);
    }

    @Override
    public void onDestroy() {
        connected = false;
        super.onDestroy();
    }
}
