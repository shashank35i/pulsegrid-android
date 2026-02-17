package com.pulsegrid.app;

import android.text.TextUtils;
import android.util.Log;

import com.google.firebase.database.DatabaseReference;
import com.google.firebase.database.FirebaseDatabase;
import com.pulsegrid.app.audit.AuditEvent;
import com.pulsegrid.app.audit.AuditStore;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

public final class AiAuditRepository {

    private static final String TAG = "AiAuditRepository";

    private AiAuditRepository() {}

    public static void writeEvent(String patientId,
                                  String reportId,
                                  String doctorId,
                                  String labTechnicianId,
                                  String category,
                                  String modelVersion,
                                  String eventType,
                                  Map<String, ?> suggestedMap,
                                  Map<String, ?> appliedMap,
                                  Map<String, ?> labTechEditedMap,
                                  String explainabilitySummary) {
        if (TextUtils.isEmpty(patientId) || TextUtils.isEmpty(reportId)) return;
        String eventId = System.currentTimeMillis() + "_" + UUID.randomUUID().toString().substring(0, 6);
        Map<String, Object> payload = new HashMap<>();
        payload.put("doctorId", safe(doctorId));
        payload.put("labTechnicianId", safe(labTechnicianId));
        payload.put("category", safe(category));
        payload.put("timestampMs", System.currentTimeMillis());
        payload.put("modelVersion", safe(modelVersion));
        payload.put("eventType", safe(eventType));
        if (suggestedMap != null) payload.put("suggestedMap", new HashMap<>(suggestedMap));
        if (appliedMap != null) payload.put("appliedMap", new HashMap<>(appliedMap));
        if (labTechEditedMap != null) payload.put("labTechEditedMap", new HashMap<>(labTechEditedMap));
        if (!TextUtils.isEmpty(explainabilitySummary)) payload.put("explainabilitySummary", explainabilitySummary);

        DatabaseReference ref = FirebaseDatabase.getInstance()
                .getReference("audit_ai")
                .child(patientId)
                .child(reportId)
                .child(eventId);
        ref.setValue(payload, (error, r) -> {
            if (error != null) {
                Log.w(TAG, "audit write failed: " + error.getMessage());
            }
        });

        // also persist locally for audit trail screen
        try {
            AuditStore store = new AuditStore(MyApp.getAppContext());
            store.append(new AuditEvent(
                    patientId,
                    doctorId,
                    "doctor",
                    "AI prediction computed" + (category != null ? " (" + category + ")" : ""),
                    System.currentTimeMillis(),
                    AuditEvent.Type.PREDICTION_COMPUTED
            ));
        } catch (Throwable ignored) {}
    }

    private static String safe(String s) {
        return s == null ? "" : s;
    }
}
