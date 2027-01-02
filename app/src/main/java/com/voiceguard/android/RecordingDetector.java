package com.voiceguard.android;

import android.media.AudioManager;
import android.media.MediaRecorder;

/**
 * Чистая логика определения «голосовой записи» по параметрам
 * AudioRecordingConfiguration. Вынесена в отдельный класс,
 * чтобы её можно было покрыть юнит-тестами.
 */
public final class RecordingDetector {
    private static final int SOURCE_VOICE_PERFORMANCE = 10;

    private RecordingDetector() {
    }

    public static boolean isVoiceRecording(
            int source,
            boolean clientSilenced,
            int audioMode) {

        if (clientSilenced) {
            return false;
        }

        if (audioMode == AudioManager.MODE_IN_CALL
                || audioMode == AudioManager.MODE_IN_COMMUNICATION) {
            return false;
        }

        if (source == MediaRecorder.AudioSource.CAMCORDER
                || source == MediaRecorder.AudioSource.VOICE_UPLINK
                || source == MediaRecorder.AudioSource.VOICE_DOWNLINK
                || source == MediaRecorder.AudioSource.VOICE_CALL) {
            return false;
        }

        return source == MediaRecorder.AudioSource.DEFAULT
                || source == MediaRecorder.AudioSource.MIC
                || source == MediaRecorder.AudioSource.VOICE_RECOGNITION
                || source == MediaRecorder.AudioSource.VOICE_COMMUNICATION
                || source == MediaRecorder.AudioSource.UNPROCESSED
                || source == SOURCE_VOICE_PERFORMANCE;
    }
}
