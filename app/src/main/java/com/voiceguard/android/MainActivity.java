package com.voiceguard.android;

import android.Manifest;
import android.app.Activity;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.PowerManager;
import android.provider.Settings;
import android.service.quicksettings.TileService;
import android.util.Log;
import android.view.Gravity;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.Set;

public class MainActivity extends Activity {
    private static final String TAG = "VoiceGuard";
    private static final String PREFS = "voice_guard";
    private static final String KEY_ENABLED = "enabled";
    private static final String KEY_FALLBACK_DND = "fallback_dnd";
    private static final String KEY_APP_FILTER_ENABLED = "app_filter_enabled";
    private static final String KEY_ALLOWED_APPS = "allowed_apps";
    private static final int REQUEST_NOTIFICATIONS = 100;
    private static final String TEST_CHANNEL_ID = "voice_guard_test_v2";

    private SharedPreferences prefs;
    private TextView status;
    private TextView details;
    private Switch enableSwitch;
    private Switch fallbackSwitch;
    private Switch appFilterSwitch;
    private Button dndAccessButton;
    private Button usageAccessButton;
    private Button pickAppsButton;
    private TextView historyView;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        prefs = getSharedPreferences(PREFS, MODE_PRIVATE);
        buildUi();
    }

    @Override
    protected void onResume() {
        super.onResume();
        refreshUi();
    }

    private void buildUi() {
        int pad = dp(20);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(pad, pad, pad, pad);

        TextView title = new TextView(this);
        title.setText(R.string.app_name);
        title.setTextSize(30);
        title.setGravity(Gravity.CENTER_HORIZONTAL);
        title.setPadding(0, 0, 0, dp(8));
        root.addView(title, new LinearLayout.LayoutParams(-1, -2));

        TextView subtitle = new TextView(this);
        subtitle.setText(R.string.main_subtitle);
        subtitle.setTextSize(16);
        subtitle.setGravity(Gravity.CENTER_HORIZONTAL);
        subtitle.setPadding(0, 0, 0, dp(18));
        root.addView(subtitle, new LinearLayout.LayoutParams(-1, -2));

        enableSwitch = new Switch(this);
        enableSwitch.setText(R.string.switch_auto);
        enableSwitch.setTextSize(18);
        enableSwitch.setChecked(prefs.getBoolean(KEY_ENABLED, false));
        enableSwitch.setOnCheckedChangeListener((buttonView, isChecked) -> {
            prefs.edit().putBoolean(KEY_ENABLED, isChecked).apply();
            if (isChecked) {
                requestNotificationPermissionIfNeeded();
                startGuard();
            } else {
                stopGuard();
            }
            refreshUi();
        });
        root.addView(enableSwitch, new LinearLayout.LayoutParams(-1, -2));

        status = new TextView(this);
        status.setTextSize(16);
        status.setPadding(0, dp(12), 0, dp(6));
        root.addView(status, new LinearLayout.LayoutParams(-1, -2));

        details = new TextView(this);
        details.setTextSize(14);
        details.setPadding(0, 0, 0, dp(14));
        root.addView(details, new LinearLayout.LayoutParams(-1, -2));

        Button batteryButton = new Button(this);
        batteryButton.setText(R.string.btn_battery);
        batteryButton.setOnClickListener(v -> requestBatteryExemption());
        root.addView(batteryButton, new LinearLayout.LayoutParams(-1, -2));

        dndAccessButton = new Button(this);
        dndAccessButton.setText(R.string.btn_dnd_access);
        dndAccessButton.setOnClickListener(v -> openDndSettings());
        root.addView(dndAccessButton, new LinearLayout.LayoutParams(-1, -2));

        usageAccessButton = new Button(this);
        usageAccessButton.setText(R.string.btn_usage_access);
        usageAccessButton.setOnClickListener(v -> openUsageAccessSettings());
        root.addView(usageAccessButton, new LinearLayout.LayoutParams(-1, -2));

        Button testButton = new Button(this);
        testButton.setText(R.string.btn_test);
        testButton.setOnClickListener(v -> testShield());
        root.addView(testButton, new LinearLayout.LayoutParams(-1, -2));

        fallbackSwitch = new Switch(this);
        fallbackSwitch.setText(R.string.switch_fallback_dnd);
        fallbackSwitch.setChecked(prefs.getBoolean(KEY_FALLBACK_DND, true));
        fallbackSwitch.setOnCheckedChangeListener((buttonView, isChecked) -> {
            prefs.edit().putBoolean(KEY_FALLBACK_DND, isChecked).apply();
            if (isChecked) openDndSettings();
            refreshUi();
        });
        root.addView(fallbackSwitch, new LinearLayout.LayoutParams(-1, -2));

        appFilterSwitch = new Switch(this);
        appFilterSwitch.setText(R.string.switch_app_filter);
        appFilterSwitch.setChecked(prefs.getBoolean(KEY_APP_FILTER_ENABLED, false));
        appFilterSwitch.setOnCheckedChangeListener((buttonView, isChecked) -> {
            prefs.edit().putBoolean(KEY_APP_FILTER_ENABLED, isChecked).apply();
            if (isChecked && !ForegroundApp.hasUsageAccess(this)) {
                openUsageAccessSettings();
            }
            refreshUi();
        });
        root.addView(appFilterSwitch, new LinearLayout.LayoutParams(-1, -2));

        pickAppsButton = new Button(this);
        pickAppsButton.setText(R.string.btn_pick_apps_off);
        pickAppsButton.setOnClickListener(v ->
                startActivity(new Intent(this, AppPickerActivity.class)));
        root.addView(pickAppsButton, new LinearLayout.LayoutParams(-1, -2));

        Button stopButton = new Button(this);
        stopButton.setText(R.string.btn_stop);
        stopButton.setOnClickListener(v -> {
            prefs.edit().putBoolean(KEY_ENABLED, false).apply();
            if (enableSwitch != null) enableSwitch.setChecked(false);
            stopGuard();
        });
        root.addView(stopButton, new LinearLayout.LayoutParams(-1, -2));

        TextView historyTitle = new TextView(this);
        historyTitle.setText(R.string.history_title);
        historyTitle.setTextSize(18);
        historyTitle.setPadding(0, dp(20), 0, dp(6));
        root.addView(historyTitle, new LinearLayout.LayoutParams(-1, -2));

        historyView = new TextView(this);
        historyView.setTextSize(13);
        root.addView(historyView, new LinearLayout.LayoutParams(-1, -2));

        Button clearHistoryButton = new Button(this);
        clearHistoryButton.setText(R.string.btn_clear_history);
        clearHistoryButton.setOnClickListener(v -> {
            HistoryStore.clear(this);
            refreshUi();
        });
        root.addView(clearHistoryButton, new LinearLayout.LayoutParams(-1, -2));

        TextView note = new TextView(this);
        note.setText(R.string.note_privacy);
        note.setTextSize(13);
        note.setPadding(0, dp(18), 0, 0);
        root.addView(note, new LinearLayout.LayoutParams(-1, -2));

        ScrollView scroll = new ScrollView(this);
        scroll.addView(root);
        setContentView(scroll);
    }

    private void refreshUi() {
        boolean enabled = prefs.getBoolean(KEY_ENABLED, false);
        boolean fallback = prefs.getBoolean(KEY_FALLBACK_DND, true);
        boolean appFilter = prefs.getBoolean(KEY_APP_FILTER_ENABLED, false);
        boolean batteryExempt = false;
        boolean dndAccess = false;
        boolean usageAccess = ForegroundApp.hasUsageAccess(this);

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            PowerManager pm = (PowerManager) getSystemService(Context.POWER_SERVICE);
            batteryExempt = pm != null && pm.isIgnoringBatteryOptimizations(getPackageName());
        }

        NotificationManager nm = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm != null) {
            dndAccess = nm.isNotificationPolicyAccessGranted();
        }

        if (status != null) {
            status.setText(enabled ? R.string.status_on : R.string.status_off);
        }
        if (details != null) {
            String mode = getString(fallback
                    ? R.string.details_mode_dnd
                    : R.string.details_mode_vol);
            String battery = getString(batteryExempt
                    ? R.string.details_battery_ok
                    : R.string.details_battery_warn);
            String dnd = getString(dndAccess
                    ? R.string.details_dnd_ok
                    : R.string.details_dnd_warn);
            String usage = getString(usageAccess
                    ? R.string.details_usage_ok
                    : R.string.details_usage_warn);
            details.setText(mode + "\n" + battery + "\n" + dnd + "\n" + usage);
        }
        if (dndAccessButton != null) {
            dndAccessButton.setText(dndAccess
                    ? R.string.btn_dnd_access_granted
                    : R.string.btn_dnd_access);
        }
        if (usageAccessButton != null) {
            usageAccessButton.setText(usageAccess
                    ? R.string.btn_usage_access_granted
                    : R.string.btn_usage_access);
        }
        if (pickAppsButton != null) {
            Set<String> allowed = prefs.getStringSet(KEY_ALLOWED_APPS, null);
            int count = allowed == null ? 0 : allowed.size();
            pickAppsButton.setText(appFilter
                    ? getString(R.string.btn_pick_apps_count, count)
                    : getString(R.string.btn_pick_apps_off));
        }
        if (historyView != null) {
            historyView.setText(buildHistoryText());
        }
    }

    private String buildHistoryText() {
        List<HistoryStore.Entry> entries = HistoryStore.read(this);
        if (entries.isEmpty()) {
            return getString(R.string.history_empty);
        }

        StringBuilder sb = new StringBuilder();
        SimpleDateFormat fmt = new SimpleDateFormat("dd.MM HH:mm", Locale.getDefault());
        int shown = 0;
        for (int i = entries.size() - 1; i >= 0 && shown < 20; i--, shown++) {
            HistoryStore.Entry e = entries.get(i);
            long durSec = Math.max(0, (e.endMs - e.startMs) / 1000);
            String dur = durSec >= 60
                    ? getString(R.string.history_dur_min, durSec / 60, durSec % 60)
                    : getString(R.string.history_dur_sec, durSec);
            sb.append(fmt.format(new Date(e.startMs)))
                    .append(" • ").append(dur)
                    .append(" • ").append(getString(e.shielded
                            ? R.string.history_shielded
                            : R.string.history_not_shielded))
                    .append(" • ").append(appLabel(e.pkg))
                    .append("\n");
        }
        return sb.toString();
    }

    private String appLabel(String pkg) {
        if (pkg == null || pkg.isEmpty()) {
            return getString(R.string.history_app_unknown);
        }
        try {
            PackageManager pm = getPackageManager();
            ApplicationInfo ai = pm.getApplicationInfo(pkg, 0);
            return pm.getApplicationLabel(ai).toString();
        } catch (Exception e) {
            return pkg;
        }
    }

    private void requestNotificationPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
                && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, REQUEST_NOTIFICATIONS);
        }
    }

    private void startGuard() {
        Intent intent = new Intent(this, VoiceGuardService.class);
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                startForegroundService(intent);
            } else {
                startService(intent);
            }
            Toast.makeText(this, R.string.toast_started, Toast.LENGTH_SHORT).show();
        } catch (Exception e) {
            Log.w(TAG, "Failed to start service", e);
            Toast.makeText(this,
                    getString(R.string.toast_start_failed, e.getClass().getSimpleName()),
                    Toast.LENGTH_LONG).show();
            prefs.edit().putBoolean(KEY_ENABLED, false).apply();
        }
        refreshTile();
    }

    private void stopGuard() {
        stopService(new Intent(this, VoiceGuardService.class));
        Toast.makeText(this, R.string.toast_stopped, Toast.LENGTH_SHORT).show();
        refreshTile();
        refreshUi();
    }

    private void refreshTile() {
        try {
            TileService.requestListeningState(
                    this,
                    new ComponentName(this, VoiceGuardTileService.class));
        } catch (Exception e) {
            Log.w(TAG, "Tile refresh failed", e);
        }
    }

    private void testShield() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
                && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, REQUEST_NOTIFICATIONS);
            Toast.makeText(this, R.string.toast_need_notif_perm, Toast.LENGTH_LONG).show();
            return;
        }

        startGuardIfNeededForTest();
        new Handler().postDelayed(this::postTestNotification, 450L);
    }

    private void startGuardIfNeededForTest() {
        Intent intent = new Intent(this, VoiceGuardService.class);
        intent.setAction(VoiceGuardService.ACTION_TEST);
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) startForegroundService(intent); else startService(intent);
        } catch (Exception e) {
            Log.w(TAG, "Failed to start test", e);
            Toast.makeText(this, R.string.toast_test_failed, Toast.LENGTH_LONG).show();
        }
    }

    private void postTestNotification() {
        NotificationManager nm = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm == null) return;
        createTestChannel(nm);
        android.app.Notification notification = new android.app.Notification.Builder(this, TEST_CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_mic)
                .setContentTitle(getString(R.string.test_notif_title))
                .setContentText(getString(R.string.test_notif_text))
                .setAutoCancel(true)
                .build();
        try {
            nm.notify(2002, notification);
        } catch (SecurityException e) {
            Toast.makeText(this, R.string.toast_no_notif_perm, Toast.LENGTH_LONG).show();
        }
    }

    private void createTestChannel(NotificationManager nm) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return;
        NotificationChannel channel = new NotificationChannel(
                TEST_CHANNEL_ID,
                getString(R.string.test_channel_name),
                NotificationManager.IMPORTANCE_DEFAULT);
        channel.setDescription(getString(R.string.test_channel_desc));
        nm.createNotificationChannel(channel);
    }

    private void openDndSettings() {
        try {
            startActivity(new Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS));
        } catch (Exception e) {
            startActivity(new Intent(Settings.ACTION_SETTINGS));
        }
    }

    private void openUsageAccessSettings() {
        try {
            startActivity(new Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS));
        } catch (Exception e) {
            startActivity(new Intent(Settings.ACTION_SETTINGS));
        }
    }

    private void requestBatteryExemption() {
        try {
            Intent intent = new Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS);
            intent.setData(Uri.parse("package:" + getPackageName()));
            startActivity(intent);
        } catch (Exception e) {
            try {
                startActivity(new Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS));
            } catch (Exception ignored) {
                Toast.makeText(this, R.string.toast_battery_manual, Toast.LENGTH_LONG).show();
            }
        }
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == REQUEST_NOTIFICATIONS && grantResults.length > 0
                && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
            Toast.makeText(this, R.string.toast_perm_granted, Toast.LENGTH_SHORT).show();
        }
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }
}
