package com.pulsegrid.app.ui;

import android.content.Context;
import android.content.SharedPreferences;

import com.google.gson.Gson;
import com.google.gson.reflect.TypeToken;

import java.lang.reflect.Type;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

/**
 * Persists recent risk history per patient to power the sparkline.
 * Stored locally (per device) to avoid heavy network calls.
 */
public class RiskHistoryStore {

    private static final String PREF = "risk_history_store";
    private static final int MAX_DAYS_MS = 7 * 24 * 60 * 60 * 1000; // 7 days
    private static final int MAX_POINTS = 64; // safety cap

    private final SharedPreferences prefs;
    private final Gson gson = new Gson();
    private final Type listType = new TypeToken<List<Entry>>() {}.getType();

    public RiskHistoryStore(Context context) {
        prefs = context.getApplicationContext()
                .getSharedPreferences(PREF, Context.MODE_PRIVATE);
    }

    public static class Entry {
        public long tsMs;
        public String label;
        public float score;      // 0..1
        public float confidence; // 0..1
    }

    public void add(String patientId, String label, float score, float confidence, long tsMs) {
        if (patientId == null) return;
        List<Entry> list = load(patientId);
        Entry e = new Entry();
        e.tsMs = tsMs;
        e.label = label == null ? "LOW" : label.toUpperCase();
        e.score = normalizeScore(label, score);
        e.confidence = confidence;
        list.add(e);
        prune(list, tsMs);
        prefs.edit().putString(key(patientId), gson.toJson(list)).apply();
    }

    public List<Entry> load(String patientId) {
        String json = prefs.getString(key(patientId), null);
        if (json == null) return new ArrayList<>();
        try {
            List<Entry> list = gson.fromJson(json, listType);
            if (list == null) return new ArrayList<>();
            prune(list, System.currentTimeMillis());
            return list;
        } catch (Exception e) {
            return new ArrayList<>();
        }
    }

    private void prune(List<Entry> list, long nowMs) {
        long minTs = nowMs - MAX_DAYS_MS;
        Iterator<Entry> it = list.iterator();
        while (it.hasNext()) {
            Entry e = it.next();
            if (e == null || e.tsMs < minTs) {
                it.remove();
            }
        }
        if (list.size() > MAX_POINTS) {
            int drop = list.size() - MAX_POINTS;
            for (int i = 0; i < drop; i++) {
                list.remove(0);
            }
        }
    }

    private String key(String patientId) {
        return "risk_" + patientId;
    }

    private float normalizeScore(String label, float score) {
        if (score >= 0f && score <= 1f && !Float.isNaN(score)) return score;
        if ("HIGH".equalsIgnoreCase(label)) return 1.0f;
        if ("MEDIUM".equalsIgnoreCase(label) || "MED".equalsIgnoreCase(label)) return 0.6f;
        return 0.2f;
    }
}
