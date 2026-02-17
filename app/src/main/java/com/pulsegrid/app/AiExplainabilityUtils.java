package com.pulsegrid.app;

import android.text.TextUtils;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

public final class AiExplainabilityUtils {

    private AiExplainabilityUtils() {}

    public static Map<String, Map<String, Object>> buildExplainability(Map<String, TrendPredictor.Prediction> predictions,
                                                                       List<TrendPredictor.HistoryEntry> historyEntries) {
        Map<String, Map<String, Object>> map = new HashMap<>();
        if (predictions == null || predictions.isEmpty()) return map;
        for (Map.Entry<String, TrendPredictor.Prediction> e : predictions.entrySet()) {
            String name = e.getKey();
            TrendPredictor.Prediction p = e.getValue();
            if (p == null || name == null) continue;
            Map<String, Object> m = new HashMap<>();
            List<Float> series = extractValues(historyEntries, name);
            float variance = computeVariance(series);
            String method = methodUsed(p);
            String reason = confidenceReason(p.confidence, variance, series.size());
            m.put("methodUsed", method);
            m.put("samplesUsed", series.size());
            m.put("slope", p.slopePerHour);
            m.put("variance", variance);
            m.put("confidenceReason", reason);
            map.put(name, m);
        }
        return map;
    }

    public static String summarize(Map<String, Map<String, Object>> explainability) {
        if (explainability == null || explainability.isEmpty()) return "";
        StringBuilder sb = new StringBuilder();
        int count = 0;
        for (Map.Entry<String, Map<String, Object>> e : explainability.entrySet()) {
            if (count++ >= 3) break;
            String name = e.getKey();
            Map<String, Object> m = e.getValue();
            String method = m != null ? String.valueOf(m.get("methodUsed")) : "";
            Object confReason = m != null ? m.get("confidenceReason") : "";
            sb.append(name).append(": ").append(method);
            if (!TextUtils.isEmpty(String.valueOf(confReason))) {
                sb.append(" (").append(confReason).append(")");
            }
            sb.append("; ");
        }
        return sb.toString().trim();
    }

    private static List<Float> extractValues(List<TrendPredictor.HistoryEntry> historyEntries, String param) {
        List<Float> values = new ArrayList<>();
        if (historyEntries == null || param == null) return values;
        for (TrendPredictor.HistoryEntry he : historyEntries) {
            if (he == null || he.results == null) continue;
            String raw = he.results.get(param);
            float f = parse(raw);
            if (!Float.isNaN(f)) values.add(f);
        }
        return values;
    }

    private static float computeVariance(List<Float> list) {
        if (list == null || list.isEmpty()) return 0f;
        float mean = 0f;
        for (Float f : list) mean += f;
        mean /= list.size();
        float sum = 0f;
        for (Float f : list) {
            float d = f - mean;
            sum += d * d;
        }
        return sum / list.size();
    }

    private static float parse(String raw) {
        try {
            return Float.parseFloat(raw);
        } catch (Exception e) {
            return Float.NaN;
        }
    }

    private static String methodUsed(TrendPredictor.Prediction p) {
        if (p == null) return "UNKNOWN";
        if (!p.hasNumeric) return "LAST_VALUE";
        if (Math.abs(p.slopePerHour) > 0.01f) return "TREND";
        return "EWMA";
    }

    private static String confidenceReason(float confidence, float variance, int samples) {
        String band = confidence >= 0.75f ? "high" : confidence >= 0.5f ? "moderate" : "low";
        return String.format(Locale.getDefault(), "%s confidence, n=%d, var=%.3f", band, samples, variance);
    }
}
