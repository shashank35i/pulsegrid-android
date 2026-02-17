package com.pulsegrid.app;

import android.text.TextUtils;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.List;
import java.util.Locale;
import java.util.Map;

public final class AssistantReplyComposer {

    // Template IDs (returned by offline model)
    public static final int TPL_GREETING = 1;
    public static final int TPL_RISK_EXPLAIN = 2;
    public static final int TPL_TODAY_ACTIONS = 3;
    public static final int TPL_DIET = 4;
    public static final int TPL_CONTACT = 5;
    public static final int TPL_LAB_EXPLAIN = 6;
    public static final int TPL_UNKNOWN = 99;

    private AssistantReplyComposer() {}

    @NonNull
    public static String compose(int templateId,
                                 @NonNull String riskLevel,
                                 @Nullable String category,
                                 @Nullable List<PredictedAlertRepository.PredictedItem> items,
                                 @Nullable Map<String, String> lastLabs,
                                 @NonNull String userMessage) {

        String risk = riskLevel.toUpperCase(Locale.ROOT);
        String cat = category == null ? "" : category.trim();

        StringBuilder sb = new StringBuilder();

        switch (templateId) {
            case TPL_GREETING:
                sb.append("• Hello. Tell me what you want to know about your reports.\n")
                        .append("• You can ask: risk, what to do today, diet, or when to contact doctor.\n");
                break;

            case TPL_RISK_EXPLAIN:
                sb.append("• Your risk");
                if (!TextUtils.isEmpty(cat)) sb.append(" (").append(cat).append(")");
                sb.append(": ").append(risk).append(".\n");
                sb.append("• ").append(riskSummary(risk)).append("\n");
                appendSignals(sb, items);
                appendLabs(sb, lastLabs);
                break;

            case TPL_TODAY_ACTIONS: {
                com.pulsegrid.app.patient.TodayPlanEngine.Plan plan =
                        new com.pulsegrid.app.patient.TodayPlanEngine().generate(risk, lastLabs);
                sb.append("• Today’s plan:\n");
                for (int i = 0; i < Math.min(5, plan.actions.size()); i++) {
                    sb.append("  - ").append(plan.actions.get(i)).append("\n");
                }
                if ("HIGH".equalsIgnoreCase(risk)) {
                    sb.append("• Because this is HIGH risk, contact your doctor/care team soon.\n");
                }
                appendLabs(sb, lastLabs);
                break;
            }

            case TPL_DIET:
                sb.append("• Diet/Hydration:\n")
                        .append("  - Drink steady fluids unless your doctor restricted it.\n")
                        .append("  - Simple home food; avoid heavy fried foods.\n")
                        .append("  - If sugar/kidney issues exist, follow your clinician’s plan.\n");
                appendLabs(sb, lastLabs);
                break;

            case TPL_CONTACT:
                sb.append("• Contact your doctor/care team if:\n")
                        .append("  - You feel worse or get new severe symptoms.\n")
                        .append("  - You have breathing trouble, chest pain, fainting, confusion.\n")
                        .append("  - Any value is marked critical by your lab.\n");
                appendSignals(sb, items);
                break;

            case TPL_LAB_EXPLAIN:
                sb.append("• From your latest labs:\n");
                appendLabs(sb, lastLabs);
                sb.append("• Tell me which test you want explained (example: Sodium, Hemoglobin).\n");
                break;

            default:
                // still grounded fallback
                sb.append(OfflinePrecautionsEngine.generateReply(risk, cat, items, lastLabs, userMessage));
                return ensureDisclaimer(sb.toString(), risk);
        }

        return ensureDisclaimer(sb.toString(), risk);
    }

    private static void appendSignals(StringBuilder sb, List<PredictedAlertRepository.PredictedItem> items) {
        if (items == null || items.isEmpty()) return;
        sb.append("• Signals:\n");
        int c = 0;
        for (PredictedAlertRepository.PredictedItem it : items) {
            if (it == null) continue;
            if (c++ >= 4) break;
            sb.append("  - ").append(it.name)
                    .append(" last ").append(it.lastValue)
                    .append(", predicted ").append(it.predictedValue)
                    .append("\n");
        }
    }

    private static void appendLabs(StringBuilder sb, Map<String, String> labs) {
        if (labs == null || labs.isEmpty()) return;
        sb.append("• Latest labs:\n");
        int c = 0;
        for (Map.Entry<String, String> e : labs.entrySet()) {
            if (e == null) continue;
            if (c++ >= 6) break;
            sb.append("  - ").append(e.getKey()).append(": ").append(e.getValue()).append("\n");
        }
    }

    private static String riskSummary(String risk) {
        if ("HIGH".equalsIgnoreCase(risk)) return "Higher risk: watch symptoms and reach out to your doctor.";
        if ("MEDIUM".equalsIgnoreCase(risk)) return "Moderate risk: stay on your plan and repeat labs as scheduled.";
        return "Low risk: stay on routine and hydrate.";
    }

    private static String ensureDisclaimer(String s, String risk) {
        String out = s.trim();
        if (!out.toLowerCase(Locale.ROOT).contains("not medical advice")) {
            out += "\n• Not medical advice.";
        }
        if ("HIGH".equalsIgnoreCase(risk)) {
            String lower = out.toLowerCase(Locale.ROOT);
            if (!(lower.contains("contact") || lower.contains("doctor") || lower.contains("care team"))) {
                out = "• Because this is HIGH risk, contact your doctor/care team soon.\n" + out;
            }
        }
        return out;
    }
}
