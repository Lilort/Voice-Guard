package com.voiceguard.android;

import android.content.Intent;
import android.content.SharedPreferences;
import android.service.quicksettings.Tile;
import android.service.quicksettings.TileService;
import android.util.Log;

/**
 * Плитка в быстрых настройках: одно касание включает
 * или выключает защиту.
 */
public class VoiceGuardTileService extends TileService {
    private static final String TAG = "VoiceGuard";
    private static final String PREFS = "voice_guard";
    private static final String KEY_ENABLED = "enabled";

    @Override
    public void onStartListening() {
        super.onStartListening();
        updateTile();
    }

    @Override
    public void onClick() {
        super.onClick();

        SharedPreferences prefs =
                getSharedPreferences(PREFS, MODE_PRIVATE);
        boolean enabled = prefs.getBoolean(KEY_ENABLED, false);
        boolean newState = !enabled;

        prefs.edit().putBoolean(KEY_ENABLED, newState).apply();

        Intent service = new Intent(this, VoiceGuardService.class);
        try {
            if (newState) {
                startForegroundService(service);
            } else {
                stopService(service);
            }
        } catch (Exception e) {
            Log.w(TAG, "Tile toggle failed", e);
        }

        updateTile();
    }

    private void updateTile() {
        Tile tile = getQsTile();
        if (tile == null) {
            return;
        }

        boolean enabled = getSharedPreferences(PREFS, MODE_PRIVATE)
                .getBoolean(KEY_ENABLED, false);

        tile.setState(enabled ? Tile.STATE_ACTIVE : Tile.STATE_INACTIVE);
        tile.setLabel(getString(R.string.app_name));
        tile.updateTile();
    }
}
