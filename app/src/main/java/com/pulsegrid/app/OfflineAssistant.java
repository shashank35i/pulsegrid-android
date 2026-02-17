package com.pulsegrid.app;

import android.content.Context;
import android.text.TextUtils;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

public final class OfflineAssistant {

    private static final String TAG = "OfflineAssistant";

    // Keep responses short & safe (works for both typing and voice)
    private static final int MAX_WORDS = 110;

    private OfflineAssistant() {}

    /**
     * Offline assistant reply:
     * 1) Build safe grounded prompt (labs/risk/predicted items)
     * 2) Ask local model runner (if available)
     * 3) If runner not available/fails -> fallback to OfflinePrecautionsEngine
     * 4) Apply translation policy (light)
     */
    @NonNull
    public static String generateReply(@NonNull Context ctx,
                                       @Nullable String riskLevel,
                                       @Nullable String category,
                                       @Nullable List<PredictedAlertRepository.PredictedItem> items,
                                       @Nullable Map<String, String> lastLabs,
                                       @Nullable String patientSummary,
                                       @Nullable String userMessage) {

        String safeRisk = !TextUtils.isEmpty(riskLevel) ? riskLevel.trim() : "LOW";
        String safeCategory = category == null ? "" : category.trim();
        String safeUser = userMessage == null ? "" : userMessage.trim();
        String safePatientSummary = patientSummary == null ? "" : patientSummary.trim();

        // Language: based on your TranslationManager setting + user text heuristics
        String lang = TranslationManager.currentLang(ctx);
        boolean userAskedTelugu = containsTelugu(safeUser) || safeUser.toLowerCase(Locale.ROOT).contains("telugu");
        if (userAskedTelugu) lang = "te"; // your manager can still decide exact codes

        // Build compact JSON context to keep model grounded
        JSONObject ctxJson = new JSONObject();
        try {
            ctxJson.put("riskLevel", safeRisk.toUpperCase(Locale.ROOT));
            ctxJson.put("category", safeCategory);
            if (!TextUtils.isEmpty(safePatientSummary)) ctxJson.put("patientSummary", safePatientSummary);

            JSONObject labs = new JSONObject();
            if (lastLabs != null) {
                int c = 0;
                for (Map.Entry<String, String> e : lastLabs.entrySet()) {
                    if (e == null) continue;
                    if (c++ >= 10) break;
                    String k = e.getKey();
                    String v = e.getValue();
                    if (!TextUtils.isEmpty(k) && v != null) labs.put(k, v);
                }
            }
            ctxJson.put("latestLabs", labs);

            JSONArray sig = new JSONArray();
            if (items != null) {
                int c = 0;
                for (PredictedAlertRepository.PredictedItem it : items) {
                    if (it == null) continue;
                    if (c++ >= 5) break;
                    JSONObject o = new JSONObject();
                    o.put("name", it.name);
                    o.put("lastValue", it.lastValue);
                    o.put("predictedValue", it.predictedValue);
                    o.put("thresholdRule", it.thresholdRule);
                    o.put("confidence", it.confidence);
                    sig.put(o);
                }
            }
            ctxJson.put("signals", sig);

            ctxJson.put("userQuestion", safeUser);
            ctxJson.put("lang", lang);
        } catch (Exception ignored) {}

        // System prompt: strict grounding + safety + brevity
        final String system = buildSystemPrompt(lang);

        // Try local model runner
        String modelReply = null;
        try {
            modelReply = LocalAssistantModel.getInstance(ctx).generate(system, ctxJson.toString());
        } catch (Throwable t) {
            Log.w(TAG, "Local model failed: " + t.getMessage());
        }

        String reply;
        if (!TextUtils.isEmpty(modelReply)) {
            reply = postProcess(ctx, modelReply, safeRisk, lang);
        } else {
            // Fallback to your current hardcoded engine (still grounded)
            reply = OfflinePrecautionsEngine.generateReply(safeRisk, safeCategory, items, lastLabs, safeUser);
            reply = postProcess(ctx, reply, safeRisk, lang);
        }
        return reply;
    }

    private static String buildSystemPrompt(String lang) {
        // Keep it extremely clear so even small models follow it
        String base =
                "You are a bedside assistant for a patient. " +
                        "Reply in kind, simple language. " +
                        "Use 3 to 6 short bullet lines. " +
                        "NEVER invent lab values. Use only the JSON context provided. " +
                        "If riskLevel is HIGH, tell them to contact their doctor/care team. " +
                        "If user asks something not supported by the context, say what is missing. " +
                        "End with: 'Not medical advice.' " +
                        "Keep under " + MAX_WORDS + " words.";
        if ("te".equalsIgnoreCase(lang) || "telugu".equalsIgnoreCase(lang)) {
            base += " Respond in Telugu (simple Telugu).";
        }
        return base;
    }

    private static String postProcess(Context ctx, String text, String risk, String lang) {
        if (text == null) text = "";
        text = text.trim();

        // Normalize tokens + ensure disclaimer
        text = text.replaceAll("(?i)\\b(low)\\b", "LOW")
                .replaceAll("(?i)\\b(medium)\\b", "MEDIUM")
                .replaceAll("(?i)\\b(high)\\b", "HIGH");

        if (!text.toLowerCase(Locale.ROOT).contains("not medical advice")
                && !("te".equalsIgnoreCase(lang) && containsTelugu(text))) {
            text = text + "\n• Not medical advice.";
        }

        // Enforce HIGH risk reminder if missing
        if ("HIGH".equalsIgnoreCase(risk)) {
            String lower = text.toLowerCase(Locale.ROOT);
            if (!(lower.contains("contact") || lower.contains("doctor") || lower.contains("care team"))) {
                text = "• Because this is HIGH risk, contact your doctor/care team soon.\n" + text;
            }
        }

        // Hard word cap (safety + UX)
        text = trimToWordCount(text, MAX_WORDS);
        return text;
    }

    private static String trimToWordCount(String s, int maxWords) {
        if (TextUtils.isEmpty(s)) return "";
        String[] w = s.split("\\s+");
        if (w.length <= maxWords) return s;
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < maxWords; i++) {
            sb.append(w[i]).append(" ");
        }
        sb.append("…");
        return sb.toString().trim();
    }

    private static boolean containsTelugu(String s) {
        if (s == null) return false;
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c >= '\u0C00' && c <= '\u0C7F') return true;
        }
        return false;
    }
}
