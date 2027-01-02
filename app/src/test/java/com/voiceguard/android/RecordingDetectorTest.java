package com.voiceguard.android;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.media.AudioManager;
import android.media.MediaRecorder;

import org.junit.Test;

public class RecordingDetectorTest {
    private static final int NORMAL = AudioManager.MODE_NORMAL;

    @Test
    public void micSourceIsVoiceRecording() {
        assertTrue(RecordingDetector.isVoiceRecording(
                MediaRecorder.AudioSource.MIC, false, NORMAL));
    }

    @Test
    public void defaultSourceIsVoiceRecording() {
        assertTrue(RecordingDetector.isVoiceRecording(
                MediaRecorder.AudioSource.DEFAULT, false, NORMAL));
    }

    @Test
    public void voiceRecognitionAndCommunicationAreVoiceRecording() {
        assertTrue(RecordingDetector.isVoiceRecording(
                MediaRecorder.AudioSource.VOICE_RECOGNITION, false, NORMAL));
        assertTrue(RecordingDetector.isVoiceRecording(
                MediaRecorder.AudioSource.VOICE_COMMUNICATION, false, NORMAL));
    }

    @Test
    public void unprocessedAndPerformanceAreVoiceRecording() {
        assertTrue(RecordingDetector.isVoiceRecording(
                MediaRecorder.AudioSource.UNPROCESSED, false, NORMAL));
        assertTrue(RecordingDetector.isVoiceRecording(10, false, NORMAL));
    }

    @Test
    public void cameraAndCallSourcesAreNotVoiceRecording() {
        assertFalse(RecordingDetector.isVoiceRecording(
                MediaRecorder.AudioSource.CAMCORDER, false, NORMAL));
        assertFalse(RecordingDetector.isVoiceRecording(
                MediaRecorder.AudioSource.VOICE_CALL, false, NORMAL));
        assertFalse(RecordingDetector.isVoiceRecording(
                MediaRecorder.AudioSource.VOICE_UPLINK, false, NORMAL));
        assertFalse(RecordingDetector.isVoiceRecording(
                MediaRecorder.AudioSource.VOICE_DOWNLINK, false, NORMAL));
    }

    @Test
    public void silencedClientIsNotVoiceRecording() {
        assertFalse(RecordingDetector.isVoiceRecording(
                MediaRecorder.AudioSource.MIC, true, NORMAL));
    }

    @Test
    public void callAudioModesAreNotVoiceRecording() {
        assertFalse(RecordingDetector.isVoiceRecording(
                MediaRecorder.AudioSource.MIC, false,
                AudioManager.MODE_IN_CALL));
        assertFalse(RecordingDetector.isVoiceRecording(
                MediaRecorder.AudioSource.MIC, false,
                AudioManager.MODE_IN_COMMUNICATION));
    }

    @Test
    public void unknownSourceIsNotVoiceRecording() {
        assertFalse(RecordingDetector.isVoiceRecording(8, false, NORMAL));
        assertFalse(RecordingDetector.isVoiceRecording(100, false, NORMAL));
    }
}
