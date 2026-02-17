package com.pulsegrid.app.lab;

public class ValidationResult {
    public enum Severity { OK, WARNING, ERROR }

    public final Severity severity;
    public final String message;
    public final boolean requiresConfirm;

    public ValidationResult(Severity severity, String message, boolean requiresConfirm) {
        this.severity = severity;
        this.message = message;
        this.requiresConfirm = requiresConfirm;
    }

    public static ValidationResult ok() {
        return new ValidationResult(Severity.OK, "", false);
    }
}
