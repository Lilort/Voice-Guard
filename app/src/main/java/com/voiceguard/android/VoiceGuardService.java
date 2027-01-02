package com.voiceguard.android;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.media.AudioAttributes;
import android.media.AudioManager;
import android.media.AudioRecordingConfiguration;
import android.media.MediaRecorder;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;

import java.util.List;

public class VoiceGuardService extends Service {
    public static final String ACTION_TEST = "com.voiceguard.android.action.TEST";
    public static final String ACTION_SET_ENABLED = "com.voiceguard.android.action.SET_ENABLED";

    private static final String PREFS = "voice_guard";
    private static final String KEY_ENABLED = "enabled";
    private static final String KEY_MUTED_BY_US = "muted_notification_by_us";
    private static final String KEY_PREVIOUS_NOTIFICATION_VOLUME = "previous_notification_volume";
    private static final String KEY_FALLBACK_DND = "fallback_dnd";
    private static final String KEY_PREVIOUS_DND_FILTER = "previous_dnd_filter";
    private static final String KEY_DND_CHANGED_BY_US = "dnd_changed_by_us";

    private static final String CHANNEL_ID = "voice_guard_service";
    private static final int NOTIFICATION_ID = 1001;
    private static final long RELEASE_DELAY_MS = 700L;

    private AudioManager audioManager;
    private NotificationManager notificationManager;
    private Handler handler;
    private SharedPreferences prefs;

    private boolean shieldActive = false;
    private boolean mutedByVolume = false;
    private boolean changedDndByUs = false;
    private boolean stopAfterTest = false;
    private int previousNotificationVolume = -1;
    private int previousInterruptionFilter =
            NotificationManager.INTERRUPTION_FILTER_ALL;

    private final AudioManager.AudioRecordingCallback recordingCallback =
            new AudioManager.AudioRecordingCallback() {
                @Override
                public void onRecordingConfigChanged(
                        List<AudioRecordingConfiguration> configs) {
                    handleRecordingConfigs(configs);
                }
            };

    @Override
    public void onCreate() {
        super.onCreate();

        audioManager = (AudioManager) getSystemService(Context.AUDIO_SERVICE);
        notificationManager =
                (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
        handler = new Handler(Looper.getMainLooper());
        prefs = getSharedPreferences(PREFS, MODE_PRIVATE);

        createNotificationChannel();
        startForeground(
                NOTIFICATION_ID,
                buildNotification("Готов. Жду запись голоса…")
        );

        // Безопасное восстановление после перезапуска процесса/устройства.
        try {
            boolean persistedMuted =
                    prefs.getBoolean(KEY_MUTED_BY_US, false);
            boolean persistedDnd =
                    prefs.getBoolean(KEY_DND_CHANGED_BY_US, false);

            List<AudioRecordingConfiguration> active =
                    audioManager.getActiveRecordingConfigurations();

            boolean recording = hasVoiceRecording(active);

            if (persistedDnd) {
                changedDndByUs = true;
                previousInterruptionFilter =
                        prefs.getInt(
                                KEY_PREVIOUS_DND_FILTER,
                                NotificationManager.INTERRUPTION_FILTER_ALL
                        );
            }

            if (persistedMuted && !recording) {
                restoreNotificationVolume();
            } else if (persistedMuted) {
                previousNotificationVolume =
                        prefs.getInt(
                                KEY_PREVIOUS_NOTIFICATION_VOLUME,
                                -1
                        );

                mutedByVolume = true;
                shieldActive = true;
            }

            if (persistedDnd && !recording) {
                exitShield();
            }
        } catch (Exception ignored) {
        }

        audioManager.registerAudioRecordingCallback(
                recordingCallback,
                handler
        );

        try {
            handleRecordingConfigs(
                    audioManager.getActiveRecordingConfigurations()
            );
        } catch (Exception ignored) {
        }
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent != null && ACTION_TEST.equals(intent.getAction())) {
            testShieldForFiveSeconds();
        }

        return START_STICKY;
    }

    private void handleRecordingConfigs(
            List<AudioRecordingConfiguration> configs) {

        boolean voiceRecording = hasVoiceRecording(configs);

        if (voiceRecording) {
            handler.removeCallbacks(releaseRunnable);

            if (!shieldActive) {
                enterShield();
            } else {
                updateForegroundText(
                        "🔇 Запись голоса: уведомления приходят без звука"
                );
            }
        } else if (shieldActive) {
            handler.removeCallbacks(releaseRunnable);
            handler.postDelayed(
                    releaseRunnable,
                    RELEASE_DELAY_MS
            );
        }
    }

    private final Runnable releaseRunnable = new Runnable() {
        @Override
        public void run() {
            try {
                if (hasVoiceRecording(
                        audioManager.getActiveRecordingConfigurations())) {

                    updateForegroundText(
                            "🔇 Запись голоса: уведомления приходят без звука"
                    );

                    return;
                }
            } catch (Exception ignored) {
            }

            exitShield();
        }
    };

    private boolean hasVoiceRecording(
            List<AudioRecordingConfiguration> configs) {

        if (configs == null) {
            return false;
        }

        for (AudioRecordingConfiguration config : configs) {
            if (isVoiceRecording(config)) {
                return true;
            }
        }

        return false;
    }

    private boolean isVoiceRecording(
            AudioRecordingConfiguration config) {

        if (config == null || config.isClientSilenced()) {
            return false;
        }

        int source = config.getClientAudioSource();

        if (source == MediaRecorder.AudioSource.CAMCORDER
                || source == MediaRecorder.AudioSource.VOICE_UPLINK
                || source == MediaRecorder.AudioSource.VOICE_DOWNLINK
                || source == MediaRecorder.AudioSource.VOICE_CALL) {
            return false;
        }

        int mode = audioManager.getMode();

        if (mode == AudioManager.MODE_IN_CALL
                || mode == AudioManager.MODE_IN_COMMUNICATION) {
            return false;
        }

        return source == MediaRecorder.AudioSource.DEFAULT
                || source == MediaRecorder.AudioSource.MIC
                || source == MediaRecorder.AudioSource.VOICE_RECOGNITION
                || source == MediaRecorder.AudioSource.VOICE_COMMUNICATION
                || source == MediaRecorder.AudioSource.UNPROCESSED
                || (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q
                && source == 10); // VOICE_PERFORMANCE
    }

    private void enterShield() {
        if (muteNotificationStream()) {
            shieldActive = true;
            mutedByVolume = true;
            changedDndByUs = false;

            updateForegroundText(
                    "🔇 Запись голоса: уведомления приходят без звука"
            );

            return;
        }

        // DND автоматически НЕ включаем.
        // Он может подавить больше, чем только звук уведомлений.
        if (prefs.getBoolean(KEY_FALLBACK_DND, false)
                && enterDndFallback()) {

            shieldActive = true;

            updateForegroundText(
                    "🔕 Резервный режим DND: уведомления сохраняются, " +
                    "но прерывания ограничены"
            );

            return;
        }

        shieldActive = false;

        updateForegroundText(
                "⚠️ Не удалось отдельно приглушить звук уведомлений " +
                "на этой прошивке"
        );
    }

    private boolean muteNotificationStream() {
        if (audioManager == null || audioManager.isVolumeFixed()) {
            return false;
        }

        // На Android 14+ проверяем, не объединены ли уведомления
        // и звонок в одну группу громкости.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE
                && notificationAndRingShareVolumeGroup()) {
            return false;
        }

        int current =
                audioManager.getStreamVolume(
                        AudioManager.STREAM_NOTIFICATION
                );

        if (current <= 0) {
            previousNotificationVolume = 0;
            mutedByVolume = false;
            return true;
        }

        previousNotificationVolume = current;

        try {
            audioManager.setStreamVolume(
                    AudioManager.STREAM_NOTIFICATION,
                    0,
                    AudioManager.FLAG_REMOVE_SOUND_AND_VIBRATE
            );

            int after =
                    audioManager.getStreamVolume(
                            AudioManager.STREAM_NOTIFICATION
                    );

            if (after != 0) {
                return false;
            }

            prefs.edit()
                    .putBoolean(KEY_MUTED_BY_US, true)
                    .putInt(
                            KEY_PREVIOUS_NOTIFICATION_VOLUME,
                            previousNotificationVolume
                    )
                    .apply();

            mutedByVolume = true;

            return true;

        } catch (RuntimeException e) {
            return false;
        }
    }

    private boolean notificationAndRingShareVolumeGroup() {
        if (Build.VERSION.SDK_INT
                < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            return false;
        }

        try {
            AudioAttributes notification =
                    new AudioAttributes.Builder()
                            .setLegacyStreamType(
                                    AudioManager.STREAM_NOTIFICATION
                            )
                            .build();

            AudioAttributes ring =
                    new AudioAttributes.Builder()
                            .setLegacyStreamType(
                                    AudioManager.STREAM_RING
                            )
                            .build();

            int notificationGroup =
                    audioManager.getVolumeGroupIdForAttributes(
                            notification
                    );

            int ringGroup =
                    audioManager.getVolumeGroupIdForAttributes(ring);

            return notificationGroup == ringGroup;

        } catch (RuntimeException e) {
            return false;
        }
    }

    private void restoreNotificationVolume() {
        int restoreTo =
                previousNotificationVolume >= 0
                        ? previousNotificationVolume
                        : prefs.getInt(
                                KEY_PREVIOUS_NOTIFICATION_VOLUME,
                                -1
                        );

        if (restoreTo < 0
                || audioManager == null
                || audioManager.isVolumeFixed()) {

            clearMuteState();
            return;
        }

        try {
            // Восстанавливаем только если поток всё ещё равен нулю.
            // Если пользователь сам поменял громкость, не перезаписываем её.
            if (audioManager.getStreamVolume(
                    AudioManager.STREAM_NOTIFICATION) == 0) {

                audioManager.setStreamVolume(
                        AudioManager.STREAM_NOTIFICATION,
                        restoreTo,
                        0
                );
            }

        } catch (RuntimeException ignored) {
        } finally {
            clearMuteState();
        }
    }

    private void clearMuteState() {
        mutedByVolume = false;
        previousNotificationVolume = -1;

        prefs.edit()
                .putBoolean(KEY_MUTED_BY_US, false)
                .remove(KEY_PREVIOUS_NOTIFICATION_VOLUME)
                .apply();
    }

    private boolean enterDndFallback() {
        if (notificationManager == null
                || !notificationManager.isNotificationPolicyAccessGranted()) {
            return false;
        }

        int current =
                notificationManager.getCurrentInterruptionFilter();

        if (current != NotificationManager.INTERRUPTION_FILTER_ALL) {
            changedDndByUs = false;
            shieldActive = true;
            previousInterruptionFilter = current;
            return true;
        }

        previousInterruptionFilter = current;

        prefs.edit()
                .putInt(
                        KEY_PREVIOUS_DND_FILTER,
                        previousInterruptionFilter
                )
                .apply();

        try {
            notificationManager.setInterruptionFilter(
                    NotificationManager.INTERRUPTION_FILTER_ALARMS
            );

            changedDndByUs =
                    notificationManager.getCurrentInterruptionFilter()
                            == NotificationManager.INTERRUPTION_FILTER_ALARMS;

            prefs.edit()
                    .putBoolean(KEY_DND_CHANGED_BY_US, changedDndByUs)
                    .apply();

            return changedDndByUs;

        } catch (SecurityException e) {
            changedDndByUs = false;
            return false;
        }
    }

    private void exitShield() {
        if (!shieldActive
                && !mutedByVolume
                && !changedDndByUs) {
            return;
        }

        if (mutedByVolume) {
            restoreNotificationVolume();
        }

        if (changedDndByUs
                && notificationManager != null
                && notificationManager.isNotificationPolicyAccessGranted()) {

            try {
                if (notificationManager.getCurrentInterruptionFilter()
                        == NotificationManager.INTERRUPTION_FILTER_ALARMS) {

                    notificationManager.setInterruptionFilter(
                            previousInterruptionFilter
                    );
                }

            } catch (SecurityException ignored) {
            }
        }

        if (changedDndByUs) {
            prefs.edit()
                    .putBoolean(KEY_DND_CHANGED_BY_US, false)
                    .remove(KEY_PREVIOUS_DND_FILTER)
                    .apply();
        }

        changedDndByUs = false;
        shieldActive = false;

        updateForegroundText(
                "Готов. Жду запись голоса…"
        );
    }

    private void testShieldForFiveSeconds() {
        if (shieldActive) {
            return;
        }

        stopAfterTest =
                !prefs.getBoolean(KEY_ENABLED, false);

        enterShield();

        handler.postDelayed(() -> {
            if (shieldActive) {
                exitShield();
            }

            if (stopAfterTest) {
                stopAfterTest = false;
                stopSelf();
            }
        }, 5000L);
    }

    private void createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
                && notificationManager != null) {

            NotificationChannel channel =
                    new NotificationChannel(
                            CHANNEL_ID,
                            "Voice Guard",
                            NotificationManager.IMPORTANCE_LOW
                    );

            channel.setDescription(
                    "Фоновый мониторинг записи голоса"
            );

            channel.setShowBadge(false);

            notificationManager.createNotificationChannel(channel);
        }
    }

    private Notification buildNotification(String text) {
        Intent openIntent =
                new Intent(this, MainActivity.class);

        PendingIntent pendingIntent =
                PendingIntent.getActivity(
                        this,
                        0,
                        openIntent,
                        PendingIntent.FLAG_UPDATE_CURRENT
                                | PendingIntent.FLAG_IMMUTABLE
                );

        Notification.Builder builder =
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
                        ? new Notification.Builder(this, CHANNEL_ID)
                        : new Notification.Builder(this);

        return builder
                .setSmallIcon(R.drawable.ic_mic)
                .setContentTitle("Voice Guard")
                .setContentText(text)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setContentIntent(pendingIntent)
                .setCategory(Notification.CATEGORY_SERVICE)
                .build();
    }

    private void updateForegroundText(String text) {
        if (notificationManager != null) {
            notificationManager.notify(
                    NOTIFICATION_ID,
                    buildNotification(text)
            );
        }
    }

    @Override
    public void onDestroy() {
        try {
            if (audioManager != null) {
                audioManager.unregisterAudioRecordingCallback(
                        recordingCallback
                );
            }
        } catch (Exception ignored) {
        }

        handler.removeCallbacksAndMessages(null);

        exitShield();

        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }
}
