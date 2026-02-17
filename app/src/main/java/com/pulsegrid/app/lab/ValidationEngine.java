package com.pulsegrid.app.lab;

import android.text.TextUtils;

import com.pulsegrid.app.ThresholdUtils;

import java.lang.reflect.Method;
import java.util.Locale;

public class ValidationEngine {

    public ValidationResult validate(Object p) {
        if (p == null) return ValidationResult.ok();

        String raw = reflectString(p,
                "getValue", "value", "getRawValue", "rawValue"
        );
        raw = raw == null ? "" : raw.trim();

        if (TextUtils.isEmpty(raw)) return ValidationResult.ok();

        Boolean numerical = reflectBoolean(p,
                "isNumerical", "getIsNumerical", "numerical", "isNumeric", "getIsNumeric"
        );
        if (numerical == null) numerical = true; // safe default

        // Non-numeric: basic sanity only
        if (!numerical) {
            return ValidationResult.ok();
        }

        float val;
        try {
            val = Float.parseFloat(raw);
        } catch (Exception e) {
            return new ValidationResult(ValidationResult.Severity.ERROR, "Enter a number", false);
        }

        if (val < 0) {
            return new ValidationResult(ValidationResult.Severity.ERROR, "Value cannot be negative", false);
        }

        String name = reflectString(p,
                "getName", "name", "getTestName", "testName", "parameterName", "getParameterName"
        );

        // extreme outlier heuristic
        if (isExtremeOutlier(name, val)) {
            return new ValidationResult(ValidationResult.Severity.WARNING, "Unusually high/low — please confirm", true);
        }

        String criticalHigh = reflectString(p,
                "getCriticalHigh", "criticalHigh", "getHighCritical", "highCritical"
        );
        String PulseGridow = reflectString(p,
                "getPulseGridow", "PulseGridow", "getLowCritical", "lowCritical"
        );

        // Threshold check
        if (ThresholdUtils.isCriticalHigh(criticalHigh, val) || ThresholdUtils.isPulseGridow(PulseGridow, val)) {
            return new ValidationResult(ValidationResult.Severity.ERROR, "Critical threshold breached", false);
        }

        return ValidationResult.ok();
    }

    public ValidationResult crossCheckHematology(Object hb, Object hct) {
        if (hb == null || hct == null) return ValidationResult.ok();

        Float hbVal = toFloat(reflectString(hb, "getValue", "value", "getRawValue", "rawValue"));
        Float hctVal = toFloat(reflectString(hct, "getValue", "value", "getRawValue", "rawValue"));
        if (hbVal == null || hctVal == null) return ValidationResult.ok();

        // Rough rule: Hct (%) ≈ 3 * Hb (g/dL)
        float expected = hbVal * 3f;
        float delta = Math.abs(expected - hctVal);
        if (delta > 8f) {
            return new ValidationResult(
                    ValidationResult.Severity.WARNING,
                    String.format(Locale.getDefault(), "Hb/Hct mismatch (expected ~%.1f)", expected),
                    true
            );
        }
        return ValidationResult.ok();
    }

    private boolean isExtremeOutlier(String name, float v) {
        String n = name == null ? "" : name.toLowerCase(Locale.getDefault());
        if (n.contains("hemoglobin") || n.equals("hb")) return v > 25 || v < 2;
        if (n.contains("hematocrit") || n.equals("hct")) return v > 70 || v < 10;
        if (n.contains("wbc") || n.contains("white")) return v > 200 || v < 1;
        if (n.contains("platelet") || n.contains("plt")) return v > 2000 || v < 10;
        // default heuristic
        return v > 1_000_000 || v > 10_000 || v < 0;
    }

    private Float toFloat(String s) {
        if (s == null || s.trim().isEmpty()) return null;
        try {
            return Float.parseFloat(s.trim());
        } catch (Exception e) {
            return null;
        }
    }

    // =========================
    // Reflection helpers
    // =========================

    private static String reflectString(Object obj, String... candidates) {
        if (obj == null) return null;

        // 1) try methods
        for (String c : candidates) {
            try {
                Method m = obj.getClass().getMethod(c);
                Object v = m.invoke(obj);
                if (v instanceof String) {
                    String s = ((String) v).trim();
                    if (!s.isEmpty()) return s;
                }
            } catch (Exception ignored) {}
        }

        // 2) try public fields
        for (String c : candidates) {
            try {
                java.lang.reflect.Field f = obj.getClass().getField(c);
                Object v = f.get(obj);
                if (v instanceof String) {
                    String s = ((String) v).trim();
                    if (!s.isEmpty()) return s;
                }
            } catch (Exception ignored) {}
        }

        return null;
    }

    private static Boolean reflectBoolean(Object obj, String... candidates) {
        if (obj == null) return null;

        // 1) try methods
        for (String c : candidates) {
            try {
                Method m = obj.getClass().getMethod(c);
                Object v = m.invoke(obj);
                if (v instanceof Boolean) return (Boolean) v;
                if (v instanceof Number) return ((Number) v).intValue() != 0;
                if (v instanceof String) {
                    String s = ((String) v).trim().toLowerCase(Locale.ROOT);
                    if ("true".equals(s) || "1".equals(s) || "yes".equals(s)) return true;
                    if ("false".equals(s) || "0".equals(s) || "no".equals(s)) return false;
                }
            } catch (Exception ignored) {}
        }

        // 2) try public fields
        for (String c : candidates) {
            try {
                java.lang.reflect.Field f = obj.getClass().getField(c);
                Object v = f.get(obj);
                if (v instanceof Boolean) return (Boolean) v;
                if (v instanceof Number) return ((Number) v).intValue() != 0;
            } catch (Exception ignored) {}
        }

        return null;
    }
}
