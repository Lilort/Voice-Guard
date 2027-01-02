package com.voiceguard.android;

import android.Manifest;
import android.app.Activity;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.PowerManager;
import android.provider.Settings;
import android.view.Gravity;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import java.util.Locale;

public class MainActivity extends Activity {
    private static final String PREFS = "voice_guard";
    private static final String KEY_ENABLED = "enabled";
    private static final String KEY_FALLBACK_DND = "fallback_dnd";
    private static final int REQUEST_NOTIFICATIONS = 100;
    private static final String TEST_CHANNEL_ID = "voice_guard_test_v2";

    private SharedPreferences prefs;
    private TextView status;
    private TextView details;
    private Switch enableSwitch;
    private Switch fallbackSwitch;
    private Button dndAccessButton;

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
        title.setText("Voice Guard");
        title.setTextSize(30);
        title.setGravity(Gravity.CENTER_HORIZONTAL);
        title.setPadding(0, 0, 0, dp(8));
        root.addView(title, new LinearLayout.LayoutParams(-1, -2));

        TextView subtitle = new TextView(this);
        subtitle.setText("Когда любое приложение записывает голос, Voice Guard временно убирает только звук уведомлений.\nУведомления продолжают приходить и остаются в шторке.");
        subtitle.setTextSize(16);
        subtitle.setGravity(Gravity.CENTER_HORIZONTAL);
        subtitle.setPadding(0, 0, 0, dp(18));
        root.addView(subtitle, new LinearLayout.LayoutParams(-1, -2));

        enableSwitch = new Switch(this);
        enableSwitch.setText("Работать автоматически");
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
        batteryButton.setText("Разрешить работу без оптимизации батареи");
        batteryButton.setOnClickListener(v -> requestBatteryExemption());
        root.addView(batteryButton, new LinearLayout.LayoutParams(-1, -2));

        dndAccessButton = new Button(this);
        dndAccessButton.setText("Доступ к режиму «Не беспокоить» (резервный режим)");
        dndAccessButton.setOnClickListener(v -> openDndSettings());
        root.addView(dndAccessButton, new LinearLayout.LayoutParams(-1, -2));

        Button testButton = new Button(this);
        testButton.setText("Проверить: уведомление без звука (5 сек)");
        testButton.setOnClickListener(v -> testShield());
        root.addView(testButton, new LinearLayout.LayoutParams(-1, -2));

        fallbackSwitch = new Switch(this);
        fallbackSwitch.setText("Резервный режим «Не беспокоить» (если громкость уведомлений не отделяется от звонка)");
        fallbackSwitch.setChecked(prefs.getBoolean(KEY_FALLBACK_DND, true));
        fallbackSwitch.setOnCheckedChangeListener((buttonView, isChecked) -> {
            prefs.edit().putBoolean(KEY_FALLBACK_DND, isChecked).apply();
            if (isChecked) openDndSettings();
            refreshUi();
        });
        root.addView(fallbackSwitch, new LinearLayout.LayoutParams(-1, -2));

        Button stopButton = new Button(this);
        stopButton.setText("Остановить мониторинг");
        stopButton.setOnClickListener(v -> {
            prefs.edit().putBoolean(KEY_ENABLED, false).apply();
            if (enableSwitch != null) enableSwitch.setChecked(false);
            stopGuard();
        });
        root.addView(stopButton, new LinearLayout.LayoutParams(-1, -2));

        TextView note = new TextView(this);
        note.setText("Voice Guard не записывает, не слушает и не сохраняет микрофон. Android сообщает только факт активной записи. Приложение работает на всех устройствах Android 10+.");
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
        boolean batteryExempt = false;
        boolean dndAccess = false;

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            PowerManager pm = (PowerManager) getSystemService(Context.POWER_SERVICE);
            batteryExempt = pm != null && pm.isIgnoringBatteryOptimizations(getPackageName());
        }

        NotificationManager nm = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm != null) {
            dndAccess = nm.isNotificationPolicyAccessGranted();
        }

        if (status != null) {
            status.setText(enabled
                    ? "🟢 Защита включена"
                    : "⚪ Защита выключена");
        }
        if (details != null) {
            String mode = fallback
                    ? "Режим: громкость уведомлений + «Не беспокоить» как резерв"
                    : "Режим: только громкость уведомлений";
            String battery = batteryExempt ? "✅ Батарея: без оптимизации" : "🟡 Батарея: оптимизация может остановить сервис";
            String dnd = dndAccess ? "✅ Доступ к «Не беспокоить» выдан" : "🟡 Доступ к «Не беспокоить» не выдан (на части устройств нужен для резерва)";
            details.setText(String.format(Locale.getDefault(), "%s\n%s\n%s", mode, battery, dnd));
        }
        if (dndAccessButton != null) {
            dndAccessButton.setText(dndAccess
                    ? "✅ Доступ к «Не беспокоить» выдан (открыть настройки)"
                    : "Разрешить доступ к «Не беспокоить» (резервный режим)");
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
            Toast.makeText(this, "Voice Guard запущен", Toast.LENGTH_SHORT).show();
        } catch (Exception e) {
            Toast.makeText(this, "Не удалось запустить сервис: " + e.getClass().getSimpleName(), Toast.LENGTH_LONG).show();
            prefs.edit().putBoolean(KEY_ENABLED, false).apply();
        }
    }

    private void stopGuard() {
        stopService(new Intent(this, VoiceGuardService.class));
        Toast.makeText(this, "Voice Guard остановлен", Toast.LENGTH_SHORT).show();
        refreshUi();
    }

    private void testShield() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
                && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, REQUEST_NOTIFICATIONS);
            Toast.makeText(this, "Разреши уведомления и нажми тест ещё раз", Toast.LENGTH_LONG).show();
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
            Toast.makeText(this, "Не удалось запустить тест", Toast.LENGTH_LONG).show();
        }
    }

    private void postTestNotification() {
        NotificationManager nm = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm == null) return;
        createTestChannel(nm);
        android.app.Notification notification = new android.app.Notification.Builder(this, TEST_CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_mic)
                .setContentTitle("Voice Guard — тест")
                .setContentText("Если защита работает, уведомление видно, но звука нет")
                .setAutoCancel(true)
                .build();
        try {
            nm.notify(2002, notification);
        } catch (SecurityException e) {
            Toast.makeText(this, "Нет разрешения на уведомления", Toast.LENGTH_LONG).show();
        }
    }

    private void createTestChannel(NotificationManager nm) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return;
        NotificationChannel channel = new NotificationChannel(
                TEST_CHANNEL_ID,
                "Тестовые уведомления",
                NotificationManager.IMPORTANCE_DEFAULT);
        channel.setDescription("Канал для проверки Voice Guard");
        nm.createNotificationChannel(channel);
    }

    private void openDndSettings() {
        try {
            startActivity(new Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS));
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
                Toast.makeText(this, "Открой настройки батареи вручную для Voice Guard", Toast.LENGTH_LONG).show();
            }
        }
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == REQUEST_NOTIFICATIONS && grantResults.length > 0
                && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
            Toast.makeText(this, "Разрешение получено. Нажми тест ещё раз.", Toast.LENGTH_SHORT).show();
        }
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }
}
