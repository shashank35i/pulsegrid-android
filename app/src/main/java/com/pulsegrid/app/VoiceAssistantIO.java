package com.pulsegrid.app;

import android.Manifest;
import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Bundle;
import android.speech.RecognitionListener;
import android.speech.RecognizerIntent;
import android.speech.SpeechRecognizer;
import android.speech.tts.TextToSpeech;

import androidx.annotation.NonNull;
import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;

import java.util.ArrayList;
import java.util.Locale;

public class VoiceAssistantIO {

    public interface ListenCallback {
        void onPartial(@NonNull String text);
        void onFinal(@NonNull String text);
        void onError(@NonNull String error);
    }

    public static final int REQ_RECORD_AUDIO = 9001;

    private final Context ctx;
    private SpeechRecognizer recognizer;
    private Intent recognizerIntent;

    private TextToSpeech tts;
    private boolean ttsReady = false;

    public VoiceAssistantIO(@NonNull Context context) {
        this.ctx = context.getApplicationContext();
        initTts();
    }

    private void initTts() {
        tts = new TextToSpeech(ctx, status -> {
            ttsReady = (status == TextToSpeech.SUCCESS);
        });
    }

    public void release() {
        stopListening();
        if (recognizer != null) {
            recognizer.destroy();
            recognizer = null;
        }
        if (tts != null) {
            tts.stop();
            tts.shutdown();
            tts = null;
        }
    }

    public boolean hasMicPermission(@NonNull Activity a) {
        return ContextCompat.checkSelfPermission(a, Manifest.permission.RECORD_AUDIO)
                == PackageManager.PERMISSION_GRANTED;
    }

    public void requestMicPermission(@NonNull Activity a) {
        ActivityCompat.requestPermissions(a,
                new String[]{Manifest.permission.RECORD_AUDIO},
                REQ_RECORD_AUDIO);
    }

    public void startListening(@NonNull Activity activity,
                               @NonNull Locale locale,
                               @NonNull ListenCallback cb) {

        if (!hasMicPermission(activity)) {
            cb.onError("Mic permission not granted");
            return;
        }

        if (!SpeechRecognizer.isRecognitionAvailable(activity)) {
            cb.onError("Speech recognition not available on this device");
            return;
        }

        if (recognizer == null) {
            recognizer = SpeechRecognizer.createSpeechRecognizer(activity);
        }

        recognizerIntent = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
        recognizerIntent.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
        recognizerIntent.putExtra(RecognizerIntent.EXTRA_LANGUAGE, locale.toLanguageTag());
        recognizerIntent.putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true);
        recognizerIntent.putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1);

        recognizer.setRecognitionListener(new RecognitionListener() {
            @Override public void onReadyForSpeech(Bundle params) { }
            @Override public void onBeginningOfSpeech() { }
            @Override public void onRmsChanged(float rmsdB) { }
            @Override public void onBufferReceived(byte[] buffer) { }
            @Override public void onEndOfSpeech() { }

            @Override public void onError(int error) {
                cb.onError("Speech error: " + error);
            }

            @Override public void onResults(Bundle results) {
                ArrayList<String> list = results.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
                if (list != null && !list.isEmpty()) cb.onFinal(list.get(0));
                else cb.onError("No speech recognized");
            }

            @Override public void onPartialResults(Bundle partialResults) {
                ArrayList<String> list = partialResults.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
                if (list != null && !list.isEmpty()) cb.onPartial(list.get(0));
            }

            @Override public void onEvent(int eventType, Bundle params) { }
        });

        recognizer.startListening(recognizerIntent);
    }

    public void stopListening() {
        if (recognizer != null) {
            try { recognizer.stopListening(); } catch (Exception ignored) {}
            try { recognizer.cancel(); } catch (Exception ignored) {}
        }
    }

    public void speak(@NonNull String text, @NonNull Locale locale) {
        if (tts == null) return;
        if (ttsReady) {
            tts.setLanguage(locale);
            tts.speak(text, TextToSpeech.QUEUE_FLUSH, null, "crit_assistant");
        }
    }

    public void stopSpeaking() {
        if (tts != null) tts.stop();
    }
}
