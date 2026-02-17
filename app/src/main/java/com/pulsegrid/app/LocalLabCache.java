package com.pulsegrid.app;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public final class LocalLabCache {

    private static final String PREF = "lab_cache";

    private LocalLabCache() {}

    public static List<TrendPredictor.HistoryEntry> loadHistory(Context context, String patientId, String category) {
        if (context == null || patientId == null || category == null) return new ArrayList<>();
        SharedPreferences prefs = context.getSharedPreferences(PREF, Context.MODE_PRIVATE);
        String key = cacheKey(patientId, category);
        String raw = prefs.getString(key, null);
        if (raw == null) return new ArrayList<>();
        try {
            JSONArray arr = new JSONArray(raw);
            List<TrendPredictor.HistoryEntry> list = new ArrayList<>();
            for (int i = 0; i < arr.length(); i++) {
                JSONObject obj = arr.optJSONObject(i);
                if (obj == null) continue;
                long ts = obj.optLong("timestampMs", System.currentTimeMillis());
                JSONObject res = obj.optJSONObject("results");
                Map<String, String> map = new HashMap<>();
                if (res != null) {
                    JSONArray names = res.names();
                    if (names != null) {
                        for (int j = 0; j < names.length(); j++) {
                            String k = names.optString(j);
                            map.put(k, res.optString(k));
                        }
                    }
                }
                list.add(new TrendPredictor.HistoryEntry(ts, map));
            }
            return list;
        } catch (JSONException e) {
            return new ArrayList<>();
        }
    }

    public static void saveHistory(Context context, String patientId, String category, List<TrendPredictor.HistoryEntry> entries) {
        if (context == null || patientId == null || category == null || entries == null) return;
        JSONArray arr = new JSONArray();
        int start = Math.max(0, entries.size() - 20);
        for (int i = start; i < entries.size(); i++) {
            TrendPredictor.HistoryEntry he = entries.get(i);
            if (he == null || he.results == null) continue;
            JSONObject obj = new JSONObject();
            try {
                obj.put("timestampMs", he.timestampMs);
                JSONObject res = new JSONObject();
                for (Map.Entry<String, String> e : he.results.entrySet()) {
                    res.put(e.getKey(), e.getValue());
                }
                obj.put("results", res);
                arr.put(obj);
            } catch (JSONException ignored) {
            }
        }
        SharedPreferences prefs = context.getSharedPreferences(PREF, Context.MODE_PRIVATE);
        prefs.edit().putString(cacheKey(patientId, category), arr.toString()).apply();
    }

    public static void appendAndSave(Context context, String patientId, String category, Map<String, String> results) {
        List<TrendPredictor.HistoryEntry> existing = loadHistory(context, patientId, category);
        Map<String, String> copy = new HashMap<>();
        if (results != null) {
            copy.putAll(results);
        }
        existing.add(new TrendPredictor.HistoryEntry(System.currentTimeMillis(), copy));
        saveHistory(context, patientId, category, existing);
    }

    private static String cacheKey(String patientId, String category) {
        return "cache_history_" + patientId + "_" + category;
    }
}
