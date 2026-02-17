package com.pulsegrid.app;

import android.content.Context;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.google.mlkit.common.model.DownloadConditions;
import com.google.mlkit.nl.translate.Translator;
import com.google.mlkit.nl.translate.TranslatorOptions;
import com.google.mlkit.nl.translate.Translation;

public final class OnDeviceTranslator {

    private Translator translator;

    public interface Callback {
        void onDone(@NonNull String text);
    }

    public void close() {
        if (translator != null) {
            try { translator.close(); } catch (Exception ignored) {}
            translator = null;
        }
    }

    /**
     * Translate text from English -> targetLangCode.
     * If target is English or unsupported, returns original text.
     *
     * targetLangCode examples: "te", "hi", "ta", "kn", "ml", "mr", "bn", "gu", "ur"
     */
    public void translateFromEnglish(@NonNull Context ctx,
                                     @NonNull String englishText,
                                     @Nullable String targetLangCode,
                                     @NonNull Callback cb) {

        String t = (targetLangCode == null) ? "en" : targetLangCode.trim().toLowerCase();

        if (t.isEmpty() || "en".equals(t)) {
            cb.onDone(englishText);
            return;
        }

        // Map your simple codes -> BCP-47 tags that ML Kit accepts
        String targetTag = mapToBcp47(t);
        if (targetTag == null) {
            cb.onDone(englishText);
            return;
        }

        // ML Kit requires models; translate from EN -> targetTag
        close();

        TranslatorOptions options = new TranslatorOptions.Builder()
                .setSourceLanguage("en")
                .setTargetLanguage(targetTag)
                .build();

        translator = Translation.getClient(options);

        DownloadConditions conditions = new DownloadConditions.Builder()
                .requireWifi() // remove if you want cellular downloads
                .build();

        translator.downloadModelIfNeeded(conditions)
                .addOnSuccessListener(unused ->
                        translator.translate(englishText)
                                .addOnSuccessListener(cb::onDone)
                                .addOnFailureListener(e -> cb.onDone(englishText))
                )
                .addOnFailureListener(e -> cb.onDone(englishText));
    }

    /**
     * Returns BCP-47 compatible tags supported by ML Kit Translate.
     * Note: Some languages depend on device/services availability.
     */
    @Nullable
    private String mapToBcp47(String code) {
        switch (code) {
            case "te": return "te"; // Telugu
            case "hi": return "hi"; // Hindi
            case "ta": return "ta"; // Tamil
            case "kn": return "kn"; // Kannada
            case "ml": return "ml"; // Malayalam  ✅ FIXED (no constant needed)
            case "mr": return "mr"; // Marathi
            case "bn": return "bn"; // Bengali
            case "gu": return "gu"; // Gujarati
            case "ur": return "ur"; // Urdu
            default: return null;
        }
    }
}
