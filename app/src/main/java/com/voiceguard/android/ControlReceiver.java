package com.voiceguard.android;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.util.Log;

/**
 * Управление из автоматизаций (Tasker, MacroDroid и т.п.):
 *  com.voiceguard.android.action.SET_ENABLED  (extra enabled=true/false, без extra — переключить)
 *  com.voiceguard.android.action.PAUSE        (extra minutes=15/30/60)
 *  com.voiceguard.android.action.RESUME
 */
public class ControlReceiver extends BroadcastReceiver {
    private static final String TAG = "VoiceGuard";
    private static final String PREFS = "voice_guard";
    private static final String KEY_ENABLED = "enabled";

    @Override
    public void onReceive(Context context, Intent intent) {
        if (intent == null || intent.getAction() == null) {
            return;
        }

        try {
            SharedPreferences prefs =
                    context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
            String action = intent.getAction();

            if (VoiceGuardService.ACTION_SET_ENABLED.equals(action)) {
                boolean enabled = intent.hasExtra("enabled")
                        ? intent.getBooleanExtra("enabled", false)
                        : !prefs.getBoolean(KEY_ENABLED, false);

                prefs.edit().putBoolean(KEY_ENABLED, enabled).apply();

                Intent service = new Intent(context, VoiceGuardService.class);
                if (enabled) {
                    context.startForegroundService(service);
                } else {
                    context.stopService(service);
                }
            } else if (VoiceGuardService.ACTION_PAUSE.equals(action)) {
                if (prefs.getBoolean(KEY_ENABLED, false)) {
                    Intent service = new Intent(context, VoiceGuardService.class);
                    service.setAction(VoiceGuardService.ACTION_PAUSE);
                    service.putExtra(
                            VoiceGuardService.EXTRA_PAUSE_MINUTES,
                            intent.getIntExtra(
                                    VoiceGuardService.EXTRA_PAUSE_MINUTES, 30
                            )
                    );
                    context.startForegroundService(service);
                }
            } else if (VoiceGuardService.ACTION_RESUME.equals(action)) {
                if (prefs.getBoolean(KEY_ENABLED, false)) {
                    Intent service = new Intent(context, VoiceGuardService.class);
                    service.setAction(VoiceGuardService.ACTION_RESUME);
                    context.startForegroundService(service);
                }
            }
        } catch (Exception e) {
            Log.w(TAG, "Control broadcast failed", e);
        }
    }
}
