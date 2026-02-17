package com.pulsegrid.app.audit;

public class AuditEvent {
    public enum Type {
        LAB_REPORT_SUBMITTED,
        PREDICTION_COMPUTED,
        CRITICAL_ALERT_TRIGGERED,
        DOCTOR_ACKNOWLEDGED,
        DOCTOR_RESOLVED
    }

    public String patientId;
    public String actorId;
    public String actorRole;
    public String notes;
    public long timestampMs;
    public Type type;

    public AuditEvent() {}

    public AuditEvent(String patientId, String actorId, String actorRole, String notes, long timestampMs, Type type) {
        this.patientId = patientId;
        this.actorId = actorId;
        this.actorRole = actorRole;
        this.notes = notes;
        this.timestampMs = timestampMs;
        this.type = type;
    }
}
