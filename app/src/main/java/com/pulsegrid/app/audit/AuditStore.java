package com.pulsegrid.app.audit;

import android.content.Context;
import android.content.SharedPreferences;

import com.google.gson.Gson;
import com.google.gson.reflect.TypeToken;

import java.lang.reflect.Type;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

public class AuditStore {
    private static final String PREF = "audit_store";
    private static final String KEY_EVENTS = "events";
    private final SharedPreferences prefs;
    private final Gson gson = new Gson();
    private final Type listType = new TypeToken<List<AuditEvent>>() {}.getType();

    public AuditStore(Context context) {
        prefs = context.getApplicationContext().getSharedPreferences(PREF, Context.MODE_PRIVATE);
    }

    public synchronized void append(AuditEvent event) {
        if (event == null) return;
        List<AuditEvent> list = loadAll();
        list.add(event);
        prefs.edit().putString(KEY_EVENTS, gson.toJson(list)).apply();
    }

    public synchronized List<AuditEvent> load(String patientId, AuditEvent.Type type) {
        List<AuditEvent> all = loadAll();
        List<AuditEvent> filtered = new ArrayList<>();
        for (AuditEvent e : all) {
            if (e == null) continue;
            if (patientId != null && !patientId.isEmpty() && !patientId.equals(e.patientId)) continue;
            if (type != null && e.type != type) continue;
            filtered.add(e);
        }
        Collections.sort(filtered, (a, b) -> Long.compare(b.timestampMs, a.timestampMs));
        return filtered;
    }

    private List<AuditEvent> loadAll() {
        String json = prefs.getString(KEY_EVENTS, null);
        if (json == null) return new ArrayList<>();
        try {
            List<AuditEvent> list = gson.fromJson(json, listType);
            return list == null ? new ArrayList<>() : list;
        } catch (Exception e) {
            return new ArrayList<>();
        }
    }
}
