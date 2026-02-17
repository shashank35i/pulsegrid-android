package com.pulsegrid.app;

import android.content.Context;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.List;
import java.util.Locale;
import java.util.Map;

public final class OfflineAssistantEngine {

    private final OnDeviceTranslator translator = new OnDeviceTranslator();

    public interface Callback {
        void onDone(@NonNull String reply);
    }

    public void close() {
        translator.close();
    }

    public void reply(@NonNull Context ctx,
                      @Nullable String riskLevel,
                      @Nullable String category,
                      @Nullable List<PredictedAlertRepository.PredictedItem> items,
                      @Nullable Map<String, String> lastLabs,
                      @Nullable String patientSummary,
                      @NonNull String userMessage,
                      @NonNull Callback cb) {

        String risk = (riskLevel == null || riskLevel.trim().isEmpty()) ? "LOW" : riskLevel.trim();

        int tpl = AssistantReplyComposer.TPL_UNKNOWN;
        try {
            AssistantTFLiteModel.getInstance().init(ctx);
            tpl = AssistantTFLiteModel.getInstance().predictTemplateId(userMessage, risk, category);
        } catch (Throwable ignored) {
            tpl = AssistantReplyComposer.TPL_UNKNOWN;
        }

        String english = AssistantReplyComposer.compose(tpl, risk, category, items, lastLabs, userMessage);

        // Translate if needed
        String lang = TranslationManager.currentLang(ctx); // your existing language setting
        translator.translateFromEnglish(ctx, english, lang, cb::onDone);
    }

    public static Locale ttsLocaleForLang(String langCode) {
        if (langCode == null) return Locale.ENGLISH;
        switch (langCode.toLowerCase()) {
            case "te": return new Locale("te", "IN");
            case "hi": return new Locale("hi", "IN");
            case "ta": return new Locale("ta", "IN");
            case "kn": return new Locale("kn", "IN");
            case "ml": return new Locale("ml", "IN");
            default: return Locale.ENGLISH;
        }
    }

    public static String sttTagForLang(String langCode) {
        if (langCode == null) return "en-IN";
        switch (langCode.toLowerCase()) {
            case "te": return "te-IN";
            case "hi": return "hi-IN";
            case "ta": return "ta-IN";
            case "kn": return "kn-IN";
            case "ml": return "ml-IN";
            default: return "en-IN";
        }
    }
}
