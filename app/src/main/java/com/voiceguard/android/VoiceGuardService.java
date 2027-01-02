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
import android.util.Log;

import java.util.Collections;
import java.util.List;
import java.util.Set;

public class VoiceGuardService extends Service {
    private static final String TAG = "VoiceGuard";
    public static final String ACTION_TEST = "com.voiceguard.android.action.TEST";
    public static final String ACTION_SET_ENABLED = "com.voiceguard.android.action.SET_ENABLED";

    private static final String PREFS = "voice_guard";
    private static final String KEY_ENABLED = "enabled";
    private static final String KEY_APP_FILTER_ENABLED = "app_filter_enabled";
    private static final String KEY_ALLOWED_APPS = "allowed_apps";
    private static final String KEY_MUTED_BY_US = "muted_notification_by_us";
    private static final String KEY_PREVIOUS_NOTIFICATION_VOLUME = "previous_notification_volume";
    private static final String KEY_FALLBACK_DND = "fallback_dnd";
    private static final String KEY_PREVIOUS_DND_FILTER = "previous_dnd_filter";
    private static final String KEY_DND_CHANGED_BY_US = "dnd_changed_by_us";
    private static final String KEY_POLICY_CHANGED_BY_US = "policy_changed_by_us";
    private static final String KEY_PREV_POLICY_CATEGORIES = "prev_policy_categories";
    private static final String KEY_PREV_POLICY_CALL_SENDERS = "prev_policy_call_senders";
    private static final String KEY_PREV_POLICY_MESSAGE_SENDERS = "prev_policy_message_senders";
    private static final String KEY_PREV_POLICY_CONVERSATION_SENDERS = "prev_policy_conversation_senders";
    private static final String KEY_PREV_POLICY_SUPPRESSED_EFFECTS = "prev_policy_suppressed_effects";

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
    private boolean sessionSuppressed = false;
    private long sessionStartMs = 0;
    private String sessionPkg = null;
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
        } catch (Exception e) {
            Log.w(TAG, "Restore after restart failed", e);
        }

        audioManager.registerAudioRecordingCallback(
                recordingCallback,
                handler
        );

        try {
            handleRecordingConfigs(
                    audioManager.getActiveRecordingConfigurations()
            );
        } catch (Exception e) {
            Log.w(TAG, "Initial recording check failed", e);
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

            if (shieldActive) {
                updateForegroundText(
                        "🔇 Запись голоса: уведомления приходят без звука"
                );
            } else if (!sessionSuppressed) {
                if (shouldShieldForCurrentSession()) {
                    enterShield();
                } else {
                    sessionSuppressed = true;
                    sessionStartMs = System.currentTimeMillis();
                    sessionPkg = ForegroundApp.hasUsageAccess(this)
                            ? ForegroundApp.getForegroundPackage(this)
                            : null;

                    updateForegroundText(
                            "🎙 Запись в приложении вне списка — " +
                            "звук уведомлений не меняю"
                    );
                }
            }
        } else if (shieldActive || sessionSuppressed) {
            handler.removeCallbacks(releaseRunnable);
            handler.postDelayed(
                    releaseRunnable,
                    RELEASE_DELAY_MS
            );
        }
    }

    /**
     * Фильтр «работать только в выбранных приложениях».
     * Если фильтр выключен или нет доступа к статистике —
     * защита работает везде (fail-open).
     */
    private boolean shouldShieldForCurrentSession() {
        if (!prefs.getBoolean(KEY_APP_FILTER_ENABLED, false)) {
            return true;
        }
        if (!ForegroundApp.hasUsageAccess(this)) {
            return true;
        }

        String foreground = ForegroundApp.getForegroundPackage(this);
        if (foreground == null || foreground.equals(getPackageName())) {
            return true;
        }

        Set<String> allowed = prefs.getStringSet(
                KEY_ALLOWED_APPS,
                Collections.emptySet()
        );

        return allowed != null && allowed.contains(foreground);
    }

    private void beginSession() {
        sessionStartMs = System.currentTimeMillis();
        sessionPkg = ForegroundApp.hasUsageAccess(this)
                ? ForegroundApp.getForegroundPackage(this)
                : null;
    }

    private final Runnable releaseRunnable = new Runnable() {
        @Override
        public void run() {
            try {
                if (hasVoiceRecording(
                        audioManager.getActiveRecordingConfigurations())) {

                    if (shieldActive) {
                        updateForegroundText(
                                "🔇 Запись голоса: уведомления приходят без звука"
                        );
                    }

                    return;
                }
            } catch (Exception e) {
                Log.w(TAG, "Recording re-check failed", e);
            }

            boolean wasSuppressed = sessionSuppressed;
            if (sessionSuppressed) {
                if (sessionStartMs > 0) {
                    HistoryStore.append(
                            VoiceGuardService.this,
                            sessionStartMs,
                            System.currentTimeMillis(),
                            false,
                            sessionPkg
                    );
                }
                sessionSuppressed = false;
                sessionStartMs = 0;
                sessionPkg = null;
            }

            if (shieldActive) {
                exitShield();
            } else if (wasSuppressed) {
                updateForegroundText("Готов. Жду запись голоса…");
            }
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

        if (config == null) {
            return false;
        }

        return RecordingDetector.isVoiceRecording(
                config.getClientAudioSource(),
                config.isClientSilenced(),
                audioManager.getMode()
        );
    }

    private void enterShield() {
        if (muteNotificationStream()) {
            shieldActive = true;
            mutedByVolume = true;
            changedDndByUs = false;
            beginSession();

            updateForegroundText(
                    "🔇 Запись голоса: уведомления приходят без звука"
            );

            return;
        }

        // Резервный режим «Не беспокоить»: включаем, если отдельно
        // приглушить громкость уведомлений на этом устройстве нельзя.
        if (prefs.getBoolean(KEY_FALLBACK_DND, true)
                && enterDndFallback()) {

            shieldActive = true;
            beginSession();

            updateForegroundText(
                    "🔕 Запись голоса: режим «Не беспокоить» — " +
                    "звонки и будильники проходят, уведомления без звука"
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
        int ringBefore =
                audioManager.getStreamVolume(
                        AudioManager.STREAM_RING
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

            // На устройствах, где уведомления и звонок используют одну
            // громкость, обнуление уведомлений обнулило и звонок —
            // откатываем и оставляем работу резервному режиму.
            if (ringBefore > 0
                    && audioManager.getStreamVolume(
                            AudioManager.STREAM_RING) == 0) {

                audioManager.setStreamVolume(
                        AudioManager.STREAM_RING,
                        ringBefore,
                        0
                );
                audioManager.setStreamVolume(
                        AudioManager.STREAM_NOTIFICATION,
                        current,
                        0
                );

                previousNotificationVolume = -1;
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

        try {
            NotificationManager.Policy previous =
                    notificationManager.getNotificationPolicy();

            if (previous == null) {
                return false;
            }

            prefs.edit()
                    .putInt(
                            KEY_PREVIOUS_DND_FILTER,
                            current
                    )
                    .putInt(
                            KEY_PREV_POLICY_CATEGORIES,
                            previous.priorityCategories
                    )
                    .putInt(
                            KEY_PREV_POLICY_CALL_SENDERS,
                            previous.priorityCallSenders
                    )
                    .putInt(
                            KEY_PREV_POLICY_MESSAGE_SENDERS,
                            previous.priorityMessageSenders
                    )
                    .putInt(
                            KEY_PREV_POLICY_CONVERSATION_SENDERS,
                            previous.priorityConversationSenders
                    )
                    .putInt(
                            KEY_PREV_POLICY_SUPPRESSED_EFFECTS,
                            previous.suppressedVisualEffects
                    )
                    .apply();

            previousInterruptionFilter = current;

            // Приоритетный режим «Не беспокоить»: пропускаем только
            // звонки и будильники, остальные уведомления — без звука.
            NotificationManager.Policy desired = buildPolicy(
                    NotificationManager.Policy.PRIORITY_CATEGORY_CALLS
                            | NotificationManager.Policy.PRIORITY_CATEGORY_ALARMS,
                    NotificationManager.Policy.PRIORITY_SENDERS_ANY,
                    previous.priorityMessageSenders,
                    NotificationManager.Policy.CONVERSATION_SENDERS_NONE,
                    previous.suppressedVisualEffects
            );

            notificationManager.setNotificationPolicy(desired);
            notificationManager.setInterruptionFilter(
                    NotificationManager.INTERRUPTION_FILTER_PRIORITY
            );

            changedDndByUs =
                    notificationManager.getCurrentInterruptionFilter()
                            == NotificationManager.INTERRUPTION_FILTER_PRIORITY;

            if (!changedDndByUs) {
                notificationManager.setNotificationPolicy(previous);
                return false;
            }

            prefs.edit()
                    .putBoolean(KEY_DND_CHANGED_BY_US, true)
                    .putBoolean(KEY_POLICY_CHANGED_BY_US, true)
                    .apply();

            return true;

        } catch (RuntimeException e) {
            changedDndByUs = false;
            return false;
        }
    }

    @SuppressWarnings("deprecation")
    private NotificationManager.Policy buildPolicy(
            int categories,
            int callSenders,
            int messageSenders,
            int conversationSenders,
            int suppressedEffects) {

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            return new NotificationManager.Policy(
                    categories,
                    callSenders,
                    messageSenders,
                    conversationSenders,
                    suppressedEffects
            );
        }

        try {
            return new NotificationManager.Policy(
                    categories,
                    callSenders,
                    messageSenders,
                    suppressedEffects
            );
        } catch (NoSuchMethodError e) {
            return new NotificationManager.Policy(
                    categories,
                    callSenders,
                    messageSenders
            );
        }
    }

    private void restorePreviousPolicy() {
        if (notificationManager == null
                || !prefs.getBoolean(KEY_POLICY_CHANGED_BY_US, false)) {
            return;
        }

        try {
            NotificationManager.Policy previous = buildPolicy(
                    prefs.getInt(KEY_PREV_POLICY_CATEGORIES, 0),
                    prefs.getInt(KEY_PREV_POLICY_CALL_SENDERS, 0),
                    prefs.getInt(KEY_PREV_POLICY_MESSAGE_SENDERS, 0),
                    prefs.getInt(KEY_PREV_POLICY_CONVERSATION_SENDERS, 0),
                    prefs.getInt(KEY_PREV_POLICY_SUPPRESSED_EFFECTS, 0)
            );

            notificationManager.setNotificationPolicy(previous);

        } catch (RuntimeException ignored) {
        } finally {
            prefs.edit()
                    .putBoolean(KEY_POLICY_CHANGED_BY_US, false)
                    .remove(KEY_PREV_POLICY_CATEGORIES)
                    .remove(KEY_PREV_POLICY_CALL_SENDERS)
                    .remove(KEY_PREV_POLICY_MESSAGE_SENDERS)
                    .remove(KEY_PREV_POLICY_CONVERSATION_SENDERS)
                    .remove(KEY_PREV_POLICY_SUPPRESSED_EFFECTS)
                    .apply();
        }
    }

    private void exitShield() {
        if (!shieldActive
                && !mutedByVolume
                && !changedDndByUs) {
            return;
        }

        if (sessionStartMs > 0) {
            HistoryStore.append(
                    this,
                    sessionStartMs,
                    System.currentTimeMillis(),
                    shieldActive,
                    sessionPkg
            );
        }
        sessionStartMs = 0;
        sessionPkg = null;

        if (mutedByVolume) {
            restoreNotificationVolume();
        }

        if (changedDndByUs) {
            if (notificationManager != null
                    && notificationManager.isNotificationPolicyAccessGranted()) {

                try {
                    int currentFilter =
                            notificationManager.getCurrentInterruptionFilter();

                    boolean weSetPriority =
                            currentFilter == NotificationManager
                                    .INTERRUPTION_FILTER_PRIORITY
                                    && previousInterruptionFilter
                                    == NotificationManager.INTERRUPTION_FILTER_ALL;

                    if (currentFilter == NotificationManager
                            .INTERRUPTION_FILTER_ALARMS
                            || weSetPriority) {

                        notificationManager.setInterruptionFilter(
                                previousInterruptionFilter
                        );
                    }

                } catch (SecurityException ignored) {
                }
            }

            restorePreviousPolicy();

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

        // Тестовое приглушение не попадает в журнал истории.
        sessionStartMs = 0;
        sessionPkg = null;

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
        } catch (Exception e) {
            Log.w(TAG, "Unregister recording callback failed", e);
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
