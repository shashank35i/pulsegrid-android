package com.pulsegrid.app;

import android.content.SharedPreferences;
import android.os.Bundle;
import android.text.TextUtils;
import android.util.Log;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.button.MaterialButton;
import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.google.firebase.database.DataSnapshot;
import com.google.firebase.database.DatabaseError;
import com.google.firebase.database.DatabaseReference;
import com.google.firebase.database.FirebaseDatabase;
import com.google.firebase.database.Query;
import com.google.firebase.database.ServerValue;
import com.google.firebase.database.ValueEventListener;
import com.pulsegrid.app.ai.PulseGridabPredictor;
import com.pulsegrid.app.ai.PredictionResult;

import org.json.JSONArray;
import org.json.JSONObject;

import java.lang.reflect.Method;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

public class TestEntryPlaceholderFragment extends Fragment {

    private static final String TAG = "TestEntryPlaceholderFragment";
    private static final String PREF_NAME = "TestResultsPrefs";
    private static final String CRITICAL_NOTIF_PREF = "CriticalNotificationsPrefs";
    private static final String LABTECH_NOTIF_PREF = "LabTechNotificationsPrefs";
    private String orderId;

    private TextView tvPatientName;
    private TextView tvPatientDetails;
    private TextView tvTestsOrdered;
    private TextView tvOrderingPhysician;
    private TextView tvSection;
    private ImageView ivAvatar;
    private ImageButton btnBack;
    private RecyclerView recyclerView;
    private MaterialButton btnSubmit;
    private MaterialButton btnPredict;

    // ✅ FIX: local TestParameter (no dependency on LabTestEntryFragment.TestParameter)
    private final Map<String, TestParameter> parameterMap = new HashMap<>();

    private String patientId;
    private String doctorId;
    private String labTechnicianId;
    private String caseId;
    private String category;
    private List<String> selectedTests = new ArrayList<>();

    private TestParameterAdapter.ParameterItemAdapter adapter;
    private final Map<String, String> predictionSuggestions = new HashMap<>();
    private final Map<String, Float> predictionConfidences = new HashMap<>();
    private final Map<String, Map<String, Object>> explainabilityMap = new HashMap<>();
    private final List<TrendPredictor.HistoryEntry> lastHistoryEntries = new ArrayList<>();
    private boolean lowConfidenceFlag = false;
    private boolean highRiskFlag = false;
    private long predictionRequestId = 0L;
    private boolean predictionSheetShown = false;

    // =============================================================================================
    // ✅ Local model to replace LabTestEntryFragment.TestParameter
    // =============================================================================================
    public static class TestParameter {
        private final String name;
        private final String unit;
        private final String normalRange;
        private final String PulseGridow;
        private final String criticalHigh;
        private final boolean numerical;
        private final List<String> validOptions;
        private String value; // optional (adapter may set)

        public TestParameter(String name,
                             String unit,
                             String normalRange,
                             String PulseGridow,
                             String criticalHigh,
                             boolean numerical,
                             List<String> validOptions) {
            this.name = name == null ? "" : name;
            this.unit = unit == null ? "" : unit;
            this.normalRange = normalRange == null ? "" : normalRange;
            this.PulseGridow = PulseGridow == null ? "" : PulseGridow;
            this.criticalHigh = criticalHigh == null ? "" : criticalHigh;
            this.numerical = numerical;
            this.validOptions = validOptions != null ? validOptions : new ArrayList<>();
        }

        public String getName() { return name; }
        public String getUnit() { return unit; }
        public String getNormalRange() { return normalRange; }
        public String getPulseGridow() { return PulseGridow; }
        public String getCriticalHigh() { return criticalHigh; }
        public boolean isNumerical() { return numerical; }
        public List<String> getValidOptions() { return validOptions; }

        @Nullable public String getValue() { return value; }
        public void setValue(@Nullable String v) { value = v; }
    }

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater,
                             @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        try {
            View view = inflater.inflate(R.layout.fragment_test_entry_placeholder, container, false);
            btnBack = view.findViewById(R.id.btnBack);
            ivAvatar = view.findViewById(R.id.iv_avatar);
            tvPatientName = view.findViewById(R.id.tv_patient_name);
            tvPatientDetails = view.findViewById(R.id.tv_patient_details);
            tvTestsOrdered = view.findViewById(R.id.tv_tests_ordered);
            tvOrderingPhysician = view.findViewById(R.id.tv_ordering_physician);
            tvSection = view.findViewById(R.id.tv_section);
            recyclerView = view.findViewById(R.id.recycler_view_parameters);
            btnSubmit = view.findViewById(R.id.btn_submit);
            btnPredict = view.findViewById(R.id.btn_predict);

            if (recyclerView != null) {
                recyclerView.setLayoutManager(new LinearLayoutManager(getContext()));
                recyclerView.setHasFixedSize(true);
            }

            if (btnPredict != null) {
                btnPredict.setOnClickListener(v -> triggerPrediction());
            }
            return view;
        } catch (Exception e) {
            Log.e(TAG, "Error inflating view", e);
            return null;
        }
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);

        // ----------------------------
        // Args (SAFE)
        // ----------------------------
        Bundle args = getArguments();
        if (args == null) {
            Log.e(TAG, "Args are null → cannot render form");
            Toast.makeText(getContext(), "Missing order details", Toast.LENGTH_SHORT).show();
            return;
        }

        orderId = safeString(args.getString("orderId", ""));
        patientId = safeString(args.getString("patientId", ""));
        doctorId = safeString(args.getString("doctorId", ""));
        labTechnicianId = safeString(args.getString("labTechId", ""));
        caseId = safeString(args.getString("caseId", ""));

        // category might be missing in your order workflow → keep a stable default
        category = safeString(args.getString("category", ""));
        if (TextUtils.isEmpty(category)) category = "general";

        String patientName = safeString(args.getString("patientName", ""));
        int patientAge = args.getInt("patientAge", 0);
        String patientGender = safeString(args.getString("patientGender", ""));
        String testsOrderedRaw = safeString(args.getString("testsOrdered", ""));
        String doctorName = safeString(args.getString("doctorName", "Unknown Doctor"));

        // ✅ selectedTests might be passed as ArrayList OR only as "testsOrdered" string.
        ArrayList<String> selectedTestsArg = args.getStringArrayList("selectedTests");
        selectedTests = selectedTestsArg != null ? new ArrayList<>(selectedTestsArg) : new ArrayList<>();

        // Fallback: parse "testsOrdered" csv if selectedTests not provided
        if (selectedTests.isEmpty() && !TextUtils.isEmpty(testsOrderedRaw)) {
            // supports "A, B, C" or "A,B,C"
            String[] parts = testsOrderedRaw.split(",");
            for (String p : parts) {
                String t = p != null ? p.trim() : "";
                if (!t.isEmpty()) selectedTests.add(t);
            }
        }

        Log.d(TAG, "orderId=" + orderId + ", patientId=" + patientId + ", doctorId=" + doctorId
                + ", labTechId=" + labTechnicianId + ", category=" + category);
        Log.d(TAG, "Selected tests received: " + selectedTests);

        // ----------------------------
        // Header UI
        // ----------------------------
        if (tvPatientName != null) {
            tvPatientName.setText(TextUtils.isEmpty(patientName) ? "Unknown Patient" : patientName);
        }

        if (tvPatientDetails != null) {
            String genderPart = TextUtils.isEmpty(patientGender) ? "" : (", " + patientGender);
            tvPatientDetails.setText("ID: " + (TextUtils.isEmpty(patientId) ? "—" : patientId)
                    + " • " + patientAge + "y" + genderPart);
        }

        if (tvTestsOrdered != null) {
            // Show exactly what doctor ordered (preferred)
            if (!TextUtils.isEmpty(testsOrderedRaw)) {
                tvTestsOrdered.setText("Tests Ordered: " + testsOrderedRaw);
            } else if (!selectedTests.isEmpty()) {
                tvTestsOrdered.setText("Tests Ordered: " + TextUtils.join(", ", selectedTests));
            } else {
                tvTestsOrdered.setText("Tests Ordered: —");
            }
        }

        if (tvOrderingPhysician != null) {
            tvOrderingPhysician.setText("Ordering Physician: " + (TextUtils.isEmpty(doctorName) ? "Unknown Doctor" : doctorName));
        }

        if (tvSection != null) {
            tvSection.setText("Section: " + (TextUtils.isEmpty(category) ? "General" : category));
        }

        if (btnBack != null) {
            btnBack.setOnClickListener(v -> requireActivity().getSupportFragmentManager().popBackStack());
        }

        if (btnSubmit != null) {
            btnSubmit.setOnClickListener(v -> saveTestResults());
        }

        if (btnPredict != null) {
            btnPredict.setOnClickListener(v -> triggerPrediction());
        }

        // ----------------------------
        // ✅ CORE FIX: Build PARAMETERS from selected tests WITH THRESHOLDS
        // (This enables red/yellow borders + critical alerts)
        // ----------------------------
        parameterMap.clear();
        List<TestParameter> parameterList = new ArrayList<>();

        if (selectedTests.isEmpty()) {
            Log.e(TAG, "No selected tests found (selectedTests empty + testsOrdered empty) → nothing to render");
            Toast.makeText(getContext(), "No ordered tests found", Toast.LENGTH_SHORT).show();
        } else {
            for (String testName : selectedTests) {
                if (TextUtils.isEmpty(testName)) continue;

                List<String> paramNames = getParameterNamesForTestCard(testName);

                // If mapping returns empty, at least show a single row for that test
                if (paramNames == null || paramNames.isEmpty()) {
                    String fallbackParam = testName.trim();
                    if (!parameterMap.containsKey(fallbackParam)) {
                        ParamMeta meta = metaFor(fallbackParam);
                        TestParameter p = new TestParameter(
                                fallbackParam,
                                meta.unit,
                                meta.normalRange,
                                meta.PulseGridow,
                                meta.criticalHigh,
                                true,
                                new ArrayList<>()
                        );
                        parameterMap.put(fallbackParam, p);
                        parameterList.add(p);
                    }
                    continue;
                }

                for (String paramName : paramNames) {
                    if (TextUtils.isEmpty(paramName)) continue;
                    if (parameterMap.containsKey(paramName)) continue; // avoid duplicates

                    ParamMeta meta = metaFor(paramName);

                    TestParameter param = new TestParameter(
                            paramName,
                            meta.unit,
                            meta.normalRange,
                            meta.PulseGridow,
                            meta.criticalHigh,
                            true,
                            new ArrayList<>()
                    );

                    parameterMap.put(paramName, param);
                    parameterList.add(param);
                }
            }
        }

        Log.d(TAG, "Final parameter count = " + parameterList.size());

        // ----------------------------
        // RecyclerView
        // ----------------------------
        if (recyclerView != null) {
            recyclerView.setLayoutManager(new LinearLayoutManager(getContext()));
            recyclerView.setHasFixedSize(true);

            adapter = new TestParameterAdapter.ParameterItemAdapter(parameterList, parameterMap);
            recyclerView.setAdapter(adapter);

            // If your adapter supports it, keep stable IDs (optional)
            try {
                recyclerView.setItemAnimator(null);
            } catch (Exception ignored) {}
        }

        // ----------------------------
        // Optional: immediately refresh UI so borders can re-evaluate after recycle
        // (only matters if adapter does color logic in onBind)
        // ----------------------------
        if (adapter != null) {
            adapter.notifyDataSetChanged();
        }
    }


    // =============================================================================================
    // ✅ Reflection loader: LabTestEntryFragment.getParametersForCategory(category)
    // Works even if LabTestEntryFragment.TestParameter was removed/renamed.
    // =============================================================================================
    @NonNull
    private List<TestParameter> loadParametersForCategory(@Nullable String category) {
        List<TestParameter> out = new ArrayList<>();
        try {
            Class<?> cls = Class.forName("com.pulsegrid.app.LabTestEntryFragment");
            Method m = cls.getMethod("getParametersForCategory", String.class);
            Object res = m.invoke(null, category);

            if (res instanceof List) {
                List<?> list = (List<?>) res;
                for (Object o : list) {
                    if (o == null) continue;

                    String name = reflectString(o, "getName", "name");
                    String unit = reflectString(o, "getUnit", "unit");
                    String normal = reflectString(o, "getNormalRange", "normalRange");
                    String low = reflectString(o, "getPulseGridow", "PulseGridow");
                    String high = reflectString(o, "getCriticalHigh", "criticalHigh");
                    Boolean numerical = reflectBoolean(o, "isNumerical", "getIsNumerical", "numerical", "isNumeric");
                    List<String> opts = reflectStringList(o, "getValidOptions", "validOptions", "getOptions", "options");

                    if (!TextUtils.isEmpty(name)) {
                        out.add(new TestParameter(
                                name,
                                unit != null ? unit : "",
                                normal != null ? normal : "",
                                low != null ? low : "",
                                high != null ? high : "",
                                numerical != null && numerical,
                                opts != null ? opts : new ArrayList<>()
                        ));
                    }
                }
            }
        } catch (Exception e) {
            Log.e(TAG, "Failed to load parameters via reflection: " + e.getMessage(), e);
        }

        return out;
    }

    private void saveTestResults() {

        if (!isAdded()) return;

        // IMPORTANT: do NOT over-sanitize ids or doctor won't see alerts.
        String usedPatientId = TextUtils.isEmpty(patientId) ? "UNKNOWN_PATIENT" : patientId.trim();
        String usedDoctorId  = TextUtils.isEmpty(doctorId)  ? "UNKNOWN_DOCTOR"  : doctorId.trim();
        String usedLabTechId = TextUtils.isEmpty(labTechnicianId) ? "UNKNOWN_LABTECH" : labTechnicianId.trim();
        String usedCategory  = TextUtils.isEmpty(category) ? "general" : category.trim();

        // patientName: always pick from args (your fragment doesn't store it as a field)
        String usedPatientName = "Unknown Patient";
        Bundle args = getArguments();
        if (args != null) {
            String pn = args.getString("patientName", "");
            if (!TextUtils.isEmpty(pn)) usedPatientName = pn.trim();
        }

        if (parameterMap == null || parameterMap.isEmpty()) {
            Toast.makeText(getContext(), "No parameters to save", Toast.LENGTH_SHORT).show();
            Log.e(TAG, "parameterMap empty – aborting save");
            return;
        }

        Map<String, String> results = new HashMap<>();
        Map<String, String> units = new HashMap<>();
        Map<String, Boolean> warningFlags = new HashMap<>();
        Map<String, Boolean> criticalFlags = new HashMap<>();
        List<Map<String, Object>> criticalItems = new ArrayList<>();
        List<Map<String, Object>> resultsList = new ArrayList<>();

        for (Map.Entry<String, TestParameter> entry : parameterMap.entrySet()) {
            String paramName = entry.getKey();
            TestParameter param = entry.getValue();
            String value = getEnteredValue(paramName);

            if (value == null || value.trim().isEmpty()) continue;

            results.put(paramName, value);
            units.put(paramName, param.getUnit());

            Severity sev = evaluateSeverity(param, value);

            if (sev == Severity.WARNING) {
                warningFlags.put(paramName, true);
            } else if (sev == Severity.CRITICAL) {
                criticalFlags.put(paramName, true);

                Map<String, Object> item = new HashMap<>();
                item.put("parameter", paramName);
                item.put("value", value);
                item.put("timestampMs", System.currentTimeMillis());
                item.put("unit", param.getUnit());
                item.put("normalRange", param.getNormalRange());
                item.put("PulseGridow", param.getPulseGridow());
                item.put("criticalHigh", param.getCriticalHigh());
                criticalItems.add(item);
            }

            Map<String, Object> row = new HashMap<>();
            row.put("testName", paramName);
            row.put("value", value);
            row.put("unit", param.getUnit());
            row.put("normalRange", param.getNormalRange());
            String categoryTag = sev == Severity.CRITICAL ? "CRITICAL" :
                    (sev == Severity.WARNING ? "HIGH" : "NORMAL");
            row.put("category", categoryTag);

            String alertMessage = "";
            if (sev == Severity.CRITICAL) {
                alertMessage = "Critical deviation";
            } else if (sev == Severity.WARNING) {
                alertMessage = "Outside normal range";
            }
            row.put("alertMessage", alertMessage);
            resultsList.add(row);
        }

        if (results.isEmpty()) {
            Toast.makeText(getContext(), "Enter at least one value", Toast.LENGTH_SHORT).show();
            return;
        }

        long nowMs = System.currentTimeMillis();
        String timestamp = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault()).format(new Date(nowMs));

        // ✅ Push doctor alert FIRST (DocAlertsFragment reads: criticalNotifications/{doctorId}/{alertId})
        if (!criticalItems.isEmpty()) {
            pushCriticalAlertForDoctor(
                    usedDoctorId,
                    usedPatientId,
                    usedPatientName,
                    criticalItems,
                    resultsList
            );
        }

        DatabaseReference root = FirebaseDatabase.getInstance().getReference();

        Map<String, Object> payload = new HashMap<>();
        payload.put("patientId", usedPatientId);
        payload.put("patientName", usedPatientName);
        payload.put("doctorId", usedDoctorId);
        payload.put("labTechnicianId", usedLabTechId);
        payload.put("category", usedCategory);
        payload.put("timestamp", timestamp);
        payload.put("timestampMs", nowMs);
        payload.put("results", results);
        payload.put("units", units);
        payload.put("warningFlags", warningFlags);
        payload.put("criticalFlags", criticalFlags);
        payload.put("criticalItems", criticalItems);
        payload.put("resultsList", resultsList);
        payload.put("testsOrdered", TextUtils.join(", ", selectedTests));
        payload.put("orderId", orderId);

        Map<String, Object> updates = new HashMap<>();

        // doctor scoped patient node (backward compat)
        updates.put("patients/" + usedDoctorId + "/" + usedPatientId + "/testResults/" + usedLabTechId + "/" + sanitizeForPath(usedCategory), payload);

        // global history/latest by patient
        updates.put("lab_history/" + usedPatientId + "/" + nowMs, payload);
        updates.put("lab_latest/" + usedPatientId + "/" + sanitizeForPath(usedCategory), payload);
        // mirror for doctor screens that read test_history
        updates.put("test_history/" + usedPatientId + "/" + nowMs, payload);
        updates.put("test_latest/" + usedPatientId + "/" + sanitizeForPath(usedCategory), payload);

        // notification for lab tech inbox/history screen
        String notifId = root.child("lab_notifications").child(usedLabTechId).push().getKey();
        if (notifId != null) {
            Map<String, Object> notif = new HashMap<>();
            notif.put("message", "Report submitted for " + usedPatientName + " (" + usedCategory + ")");
            notif.put("patientId", usedPatientId);
            notif.put("patientName", usedPatientName);
            notif.put("orderId", orderId);
            notif.put("timestampMs", nowMs);
            notif.put("type", "RESULT_SUBMITTED");
            updates.put("lab_notifications/" + usedLabTechId + "/" + notifId, notif);
        }

        root.updateChildren(updates, (error, ref) -> {
            if (error != null) {
                Log.e(TAG, "Firebase save failed: " + error.getMessage());
                Toast.makeText(getContext(), "Save failed: " + error.getMessage(), Toast.LENGTH_LONG).show();
                return;
            }

            // ✅ Remove from inbox so LabReportsFragment list updates
                    markOrderCompletedAndRemoveFromInbox();

                    Toast.makeText(getContext(), "Lab report submitted", Toast.LENGTH_SHORT).show();
                    // Navigate back to lab inbox so the tech sees updated list
                    try {
                        requireActivity().getSupportFragmentManager()
                                .beginTransaction()
                                .replace(R.id.fragment_container, new LabReportsFragment())
                                .commit();
                    } catch (Exception e) {
                        // fallback: pop if container not found
                        requireActivity().getSupportFragmentManager().popBackStack();
                    }
                });
    }

    private void markOrderCompletedAndRemoveFromInbox() {
        if (TextUtils.isEmpty(labTechnicianId) || TextUtils.isEmpty(orderId)) {
            Log.w(TAG, "Cannot remove order: missing labTechId or orderId");
            return;
        }

        DatabaseReference root = FirebaseDatabase.getInstance().getReference();
        String basePath = "labOrdersInbox/" + labTechnicianId + "/" + orderId;

        // Step 1: mark completed
        Map<String, Object> step1 = new HashMap<>();
        step1.put(basePath + "/status", "COMPLETED");
        step1.put(basePath + "/completedAt", ServerValue.TIMESTAMP);
        if (!TextUtils.isEmpty(caseId) && !TextUtils.isEmpty(patientId)) {
            step1.put("cases/" + patientId + "/" + caseId + "/labOrders/" + orderId + "/status", "COMPLETED");
            step1.put("cases/" + patientId + "/" + caseId + "/labOrders/" + orderId + "/completedAt", ServerValue.TIMESTAMP);
        }

        root.updateChildren(step1)
                .addOnSuccessListener(v -> {
                    // Step 2: delete the order node
                    root.child(basePath)
                            .removeValue()
                            .addOnSuccessListener(v2 -> Log.d(TAG, "Order removed from inbox: " + orderId))
                            .addOnFailureListener(e -> Log.e(TAG, "Failed to remove order from inbox", e));
                })
                .addOnFailureListener(e -> Log.e(TAG, "Failed to mark completed", e));
    }


    @NonNull
    private static String safePath(@Nullable String v, @NonNull String fallback) {
        if (v == null) return fallback;
        String s = v.trim();
        if (s.isEmpty()) return fallback;
        return s.replaceAll("[^a-zA-Z0-9_-]", "_");
    }


    private void triggerPrediction() {
        if (btnPredict != null) btnPredict.setEnabled(false);
        predictionRequestId = System.currentTimeMillis();
        predictionSheetShown = false;

        if (TextUtils.isEmpty(patientId) || TextUtils.isEmpty(category)) {
            Toast.makeText(getContext(), "Cannot predict without patient or category", Toast.LENGTH_SHORT).show();
            if (btnPredict != null) btnPredict.setEnabled(true);
            return;
        }

        fetchHistoryEntries(new HistoryCallback() {
            @Override
            public void onHistoryLoaded(List<TrendPredictor.HistoryEntry> entries) {
                if (predictionSheetShown) return;
                if (btnPredict != null) btnPredict.setEnabled(true);
                if (entries.isEmpty()) {
                    Toast.makeText(getContext(), "Not enough history for AI prediction", Toast.LENGTH_SHORT).show();
                    return;
                }
                lastHistoryEntries.clear();
                lastHistoryEntries.addAll(entries);

                Map<String, TrendPredictor.Prediction> predictions =
                        TrendPredictor.buildPredictions(entries, parameterMap.keySet());

                if (predictions.isEmpty()) {
                    Toast.makeText(getContext(), "AI prediction returned no suggestions", Toast.LENGTH_SHORT).show();
                    return;
                }
                applyPredictionValues(predictions);
                predictionSheetShown = true;

                String explainSummary = AiExplainabilityUtils.summarize(explainabilityMap);
                AiAuditRepository.writeEvent(patientId, "predict_" + sanitizeForPath(category),
                        doctorId, labTechnicianId, category, TrendPredictor.MODEL_VERSION,
                        "SUGGESTIONS_GENERATED", new HashMap<>(predictionSuggestions),
                        null, null, explainSummary);

                Toast.makeText(getContext(), "AI suggestions loaded", Toast.LENGTH_SHORT).show();
            }

            @Override
            public void onHistoryError(String message) {
                if (btnPredict != null) btnPredict.setEnabled(true);
                Toast.makeText(getContext(), "Failed to load history for prediction", Toast.LENGTH_SHORT).show();
                Log.w(TAG, "Prediction history load failed: " + message);
            }
        });
    }
    private void pushCriticalAlertForDoctor(
            @NonNull String doctorId,
            @NonNull String patientId,
            @NonNull String patientName,
            @NonNull List<Map<String, Object>> criticalItems,
            @NonNull List<Map<String, Object>> fullResultsList
    ) {
        if (criticalItems == null || criticalItems.isEmpty()) return;

        DatabaseReference root = FirebaseDatabase.getInstance().getReference();
        String alertId = root.child("criticalNotifications").child(doctorId).push().getKey();
        if (alertId == null) return;

        Map<String, Object> payload = new HashMap<>();
        payload.put("notificationId", alertId);
        payload.put("patientId", patientId);
        payload.put("patientName", patientName);

        payload.put("timestamp", ServerValue.TIMESTAMP);

        // ✅ write BOTH keys (DocHome currently reads isResolved; DocAlerts uses resolved)
        payload.put("resolved", false);
        payload.put("isResolved", false);

        List<Map<String, Object>> results = new ArrayList<>();
        for (Map<String, Object> item : criticalItems) {
            String param = String.valueOf(item.get("parameter"));
            String value = String.valueOf(item.get("value"));
            String unit  = item.get("unit") != null ? String.valueOf(item.get("unit")) : "";

            Map<String, Object> r = new HashMap<>();
            r.put("testName", param);
            r.put("value", value);
            r.put("alertMessage", "Critical value detected");
            r.put("category", "Lab");
            r.put("unit", unit);
            results.add(r);
        }
        payload.put("criticalResults", results);
        // Also store full submitted rows so doctor can see all values
        payload.put("fullResults", fullResultsList);

        root.child("criticalNotifications")
                .child(doctorId)
                .child(alertId)
                .setValue(payload)
                .addOnSuccessListener(v -> Log.d(TAG, "Doctor alert pushed: " + alertId))
                .addOnFailureListener(e -> Log.e(TAG, "Failed to push doctor alert", e));
    }



    private void applyPredictionValues(Map<String, TrendPredictor.Prediction> predictions) {
        predictionSuggestions.clear();
        predictionConfidences.clear();
        explainabilityMap.clear();
        if (predictions == null || predictions.isEmpty()) return;

        explainabilityMap.putAll(AiExplainabilityUtils.buildExplainability(predictions, lastHistoryEntries));

        List<AiSuggestionAdapter.Item> items = new ArrayList<>();
        for (Map.Entry<String, TrendPredictor.Prediction> entry : predictions.entrySet()) {
            String testName = entry.getKey();
            TrendPredictor.Prediction prediction = entry.getValue();
            if (testName == null || prediction == null || prediction.suggestedValue == null) continue;

            String suggestion = prediction.suggestedValue.trim();
            predictionSuggestions.put(testName, suggestion);
            predictionConfidences.put(testName, prediction.confidence);

            String existing = getEnteredValue(testName);
            String confLabel = confidenceLabel(prediction.confidence);
            String reason = buildReason(prediction);

            Map<String, Object> exp = explainabilityMap.get(testName);
            String explain = exp != null ? formatExplainability(exp) : "";

            items.add(new AiSuggestionAdapter.Item(testName, existing, suggestion, confLabel, reason, explain, true, "PREDICT"));
        }

        float avgConf = 0f;
        for (Float f : predictionConfidences.values()) if (f != null) avgConf += f;
        if (!predictionConfidences.isEmpty()) avgConf /= predictionConfidences.size();

        lowConfidenceFlag = avgConf < 0.45f;
        highRiskFlag = avgConf > 0.8f;

        items.addAll(buildOfflineResponseItems());
        showAiSuggestionSheet(items);
    }

    private List<AiSuggestionAdapter.Item> buildOfflineResponseItems() {
        List<AiSuggestionAdapter.Item> items = new ArrayList<>();
        String mode = "OFFLINE_QA";
        String conf = "OFFLINE";

        items.add(new AiSuggestionAdapter.Item(
                "What is this sheet?",
                "What is the AI suggestions sheet for?",
                "It lists AI-generated lab value suggestions and offline help notes.",
                conf,
                "Answer format: quick, then short detail.",
                "Use Apply Selected to fill values. Offline notes are read-only.",
                false,
                mode
        ));
        // (kept your full offline items list unchanged)
        items.add(new AiSuggestionAdapter.Item(
                "How accurate are suggestions?",
                "How reliable are these predictions?",
                "Accuracy varies by test, data history, and context. Review before applying.",
                conf,
                "AI provides assistance, not a diagnosis.",
                "Always follow local protocol and clinician judgment.",
                false,
                mode
        ));
        items.add(new AiSuggestionAdapter.Item(
                "What does LOW or HIGH mean?",
                "What does the confidence label indicate?",
                "It reflects model confidence, not clinical certainty.",
                conf,
                "Higher confidence means the model saw strong patterns.",
                "Low confidence means extra review is needed.",
                false,
                mode
        ));
        items.add(new AiSuggestionAdapter.Item(
                "Why no suggestions?",
                "Why might there be no AI suggestions?",
                "Possible reasons: missing history, limited data, or unsupported test.",
                conf,
                "Offline mode still shows help notes.",
                "Try entering more values or check history.",
                false,
                mode
        ));
        items.add(new AiSuggestionAdapter.Item(
                "What is a critical flag?",
                "What does a critical alert mean?",
                "A critical flag means the value crosses a defined threshold.",
                conf,
                "Thresholds are configured per parameter.",
                "Escalate per facility workflow.",
                false,
                mode
        ));
        items.add(new AiSuggestionAdapter.Item(
                "How are trends used?",
                "How does the model use trends?",
                "It looks at recent history and weighted averages to estimate the next value.",
                conf,
                "Faster changes increase trend weight.",
                "No history means no trend signal.",
                false,
                mode
        ));
        items.add(new AiSuggestionAdapter.Item(
                "Can I edit after apply?",
                "Can I change values after applying?",
                "Yes. Applied values are editable in the test entry list.",
                conf,
                "Apply only fills fields; it does not lock them.",
                "Verify before saving results.",
                false,
                mode
        ));
        items.add(new AiSuggestionAdapter.Item(
                "What is explainability?",
                "What does the explainability line show?",
                "It summarizes how the model formed a suggestion.",
                conf,
                "Method, sample count, and variance may be shown.",
                "Use it as context, not as a rule.",
                false,
                mode
        ));
        items.add(new AiSuggestionAdapter.Item(
                "What if value is not numeric?",
                "How does AI handle non-numeric values?",
                "It uses category tokens like Positive or Negative when supported.",
                conf,
                "If it cannot map a token, it may skip the suggestion.",
                "Manual entry remains valid.",
                false,
                mode
        ));
        items.add(new AiSuggestionAdapter.Item(
                "Why is offline shown?",
                "Why does it say offline?",
                "Predictions run locally with a lightweight model.",
                conf,
                "No network request is required to display suggestions.",
                "This helps speed and privacy.",
                false,
                mode
        ));
        items.add(new AiSuggestionAdapter.Item(
                "What if unit looks wrong?",
                "Why does the unit look unexpected?",
                "Some units are normalized for display or conversion.",
                conf,
                "Check the unit shown on the parameter row.",
                "Use the correct unit when entering values.",
                false,
                mode
        ));
        items.add(new AiSuggestionAdapter.Item(
                "How is history chosen?",
                "Which history entries are used?",
                "Recent entries for the same patient and category are used.",
                conf,
                "The list is limited to the latest records.",
                "More history improves trend stability.",
                false,
                mode
        ));
        items.add(new AiSuggestionAdapter.Item(
                "What if history is empty?",
                "What happens when there is no history?",
                "The model may return no suggestion or use defaults.",
                conf,
                "No history means lower confidence.",
                "Consider entering the current value manually.",
                false,
                mode
        ));
        items.add(new AiSuggestionAdapter.Item(
                "What does apply selected do?",
                "What happens when I tap Apply Selected?",
                "Only checked items are written into the form fields.",
                conf,
                "Unchecked items remain unchanged.",
                "Offline notes are never applied.",
                false,
                mode
        ));
        items.add(new AiSuggestionAdapter.Item(
                "Why is this item not selectable?",
                "Why is the checkbox missing?",
                "Offline answers are informational and not meant to fill fields.",
                conf,
                "This prevents accidental overwrites.",
                "Use them as guidance only.",
                false,
                mode
        ));
        items.add(new AiSuggestionAdapter.Item(
                "How to reduce errors?",
                "How can I reduce entry mistakes?",
                "Verify units, confirm critical thresholds, and review before saving.",
                conf,
                "Use Apply Selected only when confidence is adequate.",
                "Recheck abnormal values.",
                false,
                mode
        ));
        items.add(new AiSuggestionAdapter.Item(
                "What is a normal range?",
                "What does normal range indicate?",
                "It is the expected interval for a parameter under standard conditions.",
                conf,
                "Ranges differ by lab and patient context.",
                "Always follow local reference ranges.",
                false,
                mode
        ));
        items.add(new AiSuggestionAdapter.Item(
                "How are critical limits set?",
                "Who sets critical thresholds?",
                "They are defined by lab policy and configured in the app.",
                conf,
                "They may be updated by administrators.",
                "Contact your supervisor for changes.",
                false,
                mode
        ));
        items.add(new AiSuggestionAdapter.Item(
                "Why is confidence low?",
                "What causes low confidence?",
                "Sparse data, inconsistent trends, or unusual values can lower confidence.",
                conf,
                "Low confidence is a warning to review carefully.",
                "Do not auto-apply in doubt.",
                false,
                mode
        ));
        items.add(new AiSuggestionAdapter.Item(
                "Is this a diagnosis?",
                "Does this mean the patient has a condition?",
                "No. Suggestions are not diagnoses and do not replace clinicians.",
                conf,
                "They are only a data entry aid.",
                "Clinical decisions must be made by a clinician.",
                false,
                mode
        ));
        items.add(new AiSuggestionAdapter.Item(
                "What if I disagree?",
                "What if I think the suggestion is wrong?",
                "Ignore it and enter the correct value manually.",
                conf,
                "You are always in control of final values.",
                "Only save what you verify.",
                false,
                mode
        ));
        items.add(new AiSuggestionAdapter.Item(
                "How to refresh suggestions?",
                "How can I get updated suggestions?",
                "Update the form values and tap Predict again.",
                conf,
                "New entries can change the trend signal.",
                "Make sure history is saved.",
                false,
                mode
        ));
        items.add(new AiSuggestionAdapter.Item(
                "What data is used?",
                "What data does the model use?",
                "It uses recent lab history for the same patient and category.",
                conf,
                "No personal identifiers are needed for prediction logic.",
                "Local caching improves speed.",
                false,
                mode
        ));
        items.add(new AiSuggestionAdapter.Item(
                "What is the safest action?",
                "What should I do if unsure?",
                "Verify with a senior or follow the escalation policy.",
                conf,
                "This tool is informational only.",
                "Use clinical judgment.",
                false,
                mode
        ));
        items.add(new AiSuggestionAdapter.Item(
                "How to interpret outliers?",
                "What if a value looks like an outlier?",
                "Double-check the unit, re-run the test if required, and follow policy.",
                conf,
                "Outliers can be true findings or entry errors.",
                "Always verify before saving.",
                false,
                mode
        ));

        return items;
    }

    private String confidenceLabel(float c) {
        if (c >= 0.75f) return "HIGH";
        if (c >= 0.5f) return "MED";
        return "LOW";
    }

    private String buildReason(TrendPredictor.Prediction p) {
        if (p == null) return "trend";
        if (p.hasNumeric && Math.abs(p.slopePerHour) > 0.01f) return "trend";
        if (p.hasNumeric) return "last value";
        return "EWMA";
    }

    private String formatExplainability(Map<String, Object> exp) {
        if (exp == null || exp.isEmpty()) return "";
        String method = String.valueOf(exp.get("methodUsed"));
        Object samples = exp.get("samplesUsed");
        Object variance = exp.get("variance");
        Object reason = exp.get("confidenceReason");
        StringBuilder sb = new StringBuilder();
        sb.append("Method: ").append(method);
        if (samples != null) sb.append(" • n=").append(samples);
        if (variance != null) sb.append(" • var=").append(variance);
        if (reason != null) sb.append(" • ").append(reason);
        return sb.toString();
    }

    private void showAiSuggestionSheet(List<AiSuggestionAdapter.Item> items) {
        if (getContext() == null) return;
        BottomSheetDialog dialog = new BottomSheetDialog(requireContext(), R.style.BottomSheetTheme);
        View sheet = LayoutInflater.from(requireContext()).inflate(R.layout.bottomsheet_ai_suggestions, null);
        dialog.setContentView(sheet);

        RecyclerView rv = sheet.findViewById(R.id.rvAiSuggestions);
        TextView tvEmpty = sheet.findViewById(R.id.tvAiSuggestionsEmpty);
        TextView tvLowBanner = sheet.findViewById(R.id.tvLowConfidenceBanner);
        TextView tvHighNotice = sheet.findViewById(R.id.tvHighRiskNotice);
        MaterialButton btnApplySelected = sheet.findViewById(R.id.btnApplySelected);
        MaterialButton btnApplyAll = sheet.findViewById(R.id.btnApplyAll);
        MaterialButton btnCancel = sheet.findViewById(R.id.btnCancelAi);

        AiSuggestionAdapter adapterSheet = new AiSuggestionAdapter();
        rv.setLayoutManager(new LinearLayoutManager(requireContext()));
        rv.setAdapter(adapterSheet);
        adapterSheet.setItems(items);

        if (tvEmpty != null) tvEmpty.setVisibility(items.isEmpty() ? View.VISIBLE : View.GONE);
        if (tvLowBanner != null) tvLowBanner.setVisibility(lowConfidenceFlag ? View.VISIBLE : View.GONE);
        if (tvHighNotice != null) tvHighNotice.setVisibility(highRiskFlag ? View.VISIBLE : View.GONE);

        View.OnClickListener applyClick = v -> {
            Map<String, String> selected = adapterSheet.getSelectedMap();
            if (selected.isEmpty()) {
                dialog.dismiss();
                return;
            }
            applySelectedSuggestions(selected);
            dialog.dismiss();
        };

        if (btnApplySelected != null) btnApplySelected.setOnClickListener(applyClick);
        if (btnApplyAll != null) {
            btnApplyAll.setOnClickListener(v -> {
                for (AiSuggestionAdapter.Item item : items) item.selected = true;
                applyClick.onClick(v);
            });
        }
        if (btnCancel != null) btnCancel.setOnClickListener(v -> dialog.dismiss());

        dialog.show();
    }

    private void applySelectedSuggestions(Map<String, String> selected) {
        if (selected == null || selected.isEmpty()) return;

        Map<String, String> overwriteCandidates = new HashMap<>();
        Map<String, String> emptyTargets = new HashMap<>();
        for (Map.Entry<String, String> e : selected.entrySet()) {
            String key = e.getKey();
            String val = e.getValue();
            String existing = getEnteredValue(key);
            if (existing == null || existing.trim().isEmpty()) emptyTargets.put(key, val);
            else overwriteCandidates.put(key, val);
        }

        if (adapter != null && !emptyTargets.isEmpty()) adapter.setPrefillValues(emptyTargets, true);
        if (!overwriteCandidates.isEmpty()) showPredictionOverwriteDialog(overwriteCandidates);

        AiAuditRepository.writeEvent(patientId, "apply_" + sanitizeForPath(category),
                doctorId, labTechnicianId, category, TrendPredictor.MODEL_VERSION,
                "SUGGESTIONS_APPLIED", new HashMap<>(selected), null, null,
                AiExplainabilityUtils.summarize(explainabilityMap));
    }

    private void showPredictionOverwriteDialog(Map<String, String> suggestions) {
        if (suggestions == null || suggestions.isEmpty() || getContext() == null) return;
        String names = TextUtils.join(", ", suggestions.keySet());
        AlertDialog.Builder builder = new AlertDialog.Builder(requireContext(), R.style.CustomDialogTheme);
        builder.setTitle("AI Suggestions");
        builder.setMessage("Overwrite existing values for: " + names + "?");
        builder.setPositiveButton("Overwrite", (dialog, which) -> {
            if (adapter != null) adapter.setPrefillValues(suggestions, true);
        });
        builder.setNegativeButton("Keep current", null);
        builder.show();
    }

    // =============================================================================================
    // ✅ FIX: call PredictedAlertRepository via reflection (no signature dependency)
    // =============================================================================================
    private void schedulePredictedAlertUpdate(String patientName) {
        if (TextUtils.isEmpty(patientId) || TextUtils.isEmpty(doctorId)) return;

        fetchHistoryEntries(new HistoryCallback() {
            @Override
            public void onHistoryLoaded(List<TrendPredictor.HistoryEntry> entries) {
                try {
                    Map<String, TrendPredictor.Prediction> predictions =
                            TrendPredictor.buildPredictions(entries, parameterMap.keySet());

                    Class<?> repoCls = Class.forName("com.pulsegrid.app.PredictedAlertRepository");

                    // find buildPredictedAlert(...)
                    Method build = null;
                    for (Method m : repoCls.getMethods()) {
                        if (!"buildPredictedAlert".equals(m.getName())) continue;
                        if (m.getParameterTypes().length == 6) { build = m; break; }
                    }
                    if (build == null) {
                        Log.w(TAG, "PredictedAlertRepository.buildPredictedAlert not found");
                        return;
                    }

                    Object alert = build.invoke(null,
                            patientId,
                            patientName,
                            doctorId,
                            category,
                            predictions,
                            parameterMap
                    );

                    Method save = repoCls.getMethod("savePredictedAlert", String.class, String.class,
                            alert != null ? alert.getClass() : Object.class);

                    // If exact alert type resolution fails, fallback to scanning
                    try {
                        save.invoke(null, doctorId, patientId, alert);
                    } catch (Exception typeMismatch) {
                        Method save2 = null;
                        for (Method m : repoCls.getMethods()) {
                            if (!"savePredictedAlert".equals(m.getName())) continue;
                            if (m.getParameterTypes().length == 3) { save2 = m; break; }
                        }
                        if (save2 != null) save2.invoke(null, doctorId, patientId, alert);
                    }

                } catch (Exception e) {
                    Log.w(TAG, "Failed to refresh predicted alerts: " + e.getMessage(), e);
                }
            }

            @Override
            public void onHistoryError(String message) {
                Log.w(TAG, "Failed to refresh predicted alerts: " + message);
            }
        });
    }

    private void fetchHistoryEntries(final HistoryCallback callback) {
        if (callback == null) return;
        if (TextUtils.isEmpty(patientId)) {
            callback.onHistoryError("Patient ID missing");
            return;
        }

        List<TrendPredictor.HistoryEntry> cached =
                LocalLabCache.loadHistory(getContext(), patientId, TextUtils.isEmpty(category) ? "general" : category);

        if (!cached.isEmpty()) {
            lastHistoryEntries.clear();
            lastHistoryEntries.addAll(cached);
            callback.onHistoryLoaded(new ArrayList<>(cached));
        }

        DatabaseReference historyRef = FirebaseDatabase.getInstance()
                .getReference("lab_history")
                .child(patientId);

        Query query = historyRef.orderByChild("timestampMs").limitToLast(20);
        query.addListenerForSingleValueEvent(new ValueEventListener() {
            @Override
            public void onDataChange(@NonNull DataSnapshot snapshot) {
                List<TrendPredictor.HistoryEntry> entries = new ArrayList<>();
                String categoryFilter = TextUtils.isEmpty(category) ? "" : category;

                for (DataSnapshot child : snapshot.getChildren()) {
                    String entryCategory = child.child("category").getValue(String.class);
                    if (!TextUtils.isEmpty(categoryFilter) && !categoryFilter.equals(entryCategory)) continue;

                    Long ts = child.child("timestampMs").getValue(Long.class);
                    if (ts == null) {
                        Object rawTs = child.child("timestampMs").getValue();
                        if (rawTs instanceof Number) ts = ((Number) rawTs).longValue();
                    }
                    if (ts == null) ts = System.currentTimeMillis();

                    Map<String, String> results = new HashMap<>();
                    DataSnapshot resultsSnapshot = child.child("results");
                    for (DataSnapshot paramSnapshot : resultsSnapshot.getChildren()) {
                        String key = paramSnapshot.getKey();
                        Object value = paramSnapshot.getValue();
                        if (key != null && value != null) results.put(key, String.valueOf(value));
                    }

                    entries.add(new TrendPredictor.HistoryEntry(ts, results));
                }

                lastHistoryEntries.clear();
                lastHistoryEntries.addAll(entries);

                LocalLabCache.saveHistory(getContext(), patientId, TextUtils.isEmpty(category) ? "general" : category, entries);
                callback.onHistoryLoaded(entries);
            }

            @Override
            public void onCancelled(@NonNull DatabaseError error) {
                callback.onHistoryError(error.getMessage());
            }
        });
    }

    private String getEnteredValue(String testName) {
        if (adapter != null && testName != null) return adapter.getValueForParameter(testName);
        Log.w(TAG, "Adapter or testName is null, returning empty string");
        return "";
    }

    private interface HistoryCallback {
        void onHistoryLoaded(List<TrendPredictor.HistoryEntry> entries);
        void onHistoryError(String message);
    }

    // ===== mapping: selected test card -> parameter names =====
    public static List<String> getParameterNamesForTestCard(String testName)
    {
        if (testName == null) return Collections.emptyList();

        switch (testName) {
            case "Complete Blood Count (CBC)":
                return Arrays.asList("Hemoglobin", "Hematocrit", "Platelets", "WBC", "ANC");
            case "ESR":
                return Arrays.asList("ESR");
            case "Blood Grouping":
                return Arrays.asList("ABO Group", "Rh Factor");

            case "Electrolytes":
                return Arrays.asList("Sodium", "Potassium", "Calcium (Total)", "Calcium (Ionized)", "Magnesium", "Phosphorus", "Chloride", "Bicarbonate");
            case "Basic Chemistry":
                return Arrays.asList("Glucose", "Lactate", "Bicarbonate", "Chloride", "Urea", "Creatinine");

            case "Blood Culture":
                return Arrays.asList("Blood Culture");
            case "CSF Culture":
                return Arrays.asList("CSF Culture / Gram Stain");
            case "TB Smear":
                return Arrays.asList("TB Smear / NAT");

            case "PT":
                return Arrays.asList("PT");
            case "INR":
                return Arrays.asList("INR");
            case "APTT":
                return Arrays.asList("APTT");

            case "Malignant Cells":
                return Arrays.asList("Malignant Cells");
            case "Pathogens on Smear":
                return Arrays.asList("Pathogens on Smear");

            case "pH":
                return Arrays.asList("pH");
            case "pCO₂":
                return Arrays.asList("pCO₂");
            case "pO₂":
                return Arrays.asList("pO₂");

            case "Tension Pneumothorax":
                return Arrays.asList("Tension Pneumothorax");
            case "Pulmonary Embolism":
                return Arrays.asList("Pulmonary Embolism");
            case "Aortic Dissection":
                return Arrays.asList("Aortic Dissection");
            case "New Pneumoperitoneum":
                return Arrays.asList("New Pneumoperitoneum");
            case "Pulmonary Edema":
                return Arrays.asList("Pulmonary Edema");

            case "Renal Function Tests (RFT)":
                return Arrays.asList("Uric Acid");
            case "Liver Function Tests (LFT)":
                return Arrays.asList("Total Bilirubin", "Direct Bilirubin", "AST (SGOT)", "ALT (SGPT)", "ALP", "GGT");

            default:
                return Collections.emptyList();
        }
    }

    private float parseValueForUnit(String value, String unit, String parameterName) {
        float parsed = parseFloatSafe(value, Float.NaN);
        if (Float.isNaN(parsed)) return parsed;

        if (unit != null && parameterName != null && parameterName.equalsIgnoreCase("Platelets")) {
            String normalizedUnit = unit.toLowerCase(Locale.US);
            if (normalizedUnit.contains("10^3") || normalizedUnit.contains("×10³") || normalizedUnit.contains("x10^3")) {
                if (parsed > 1000f) parsed = parsed / 1000f;
            }
        }
        return parsed;
    }

    private static boolean isNumeric(String s) {
        if (s == null) return false;
        s = s.trim();
        if (s.isEmpty()) return false;
        try { Float.parseFloat(s); return true; } catch (NumberFormatException e) { return false; }
    }

    private static float parseFloatSafe(String s, float fallback) {
        try { return Float.parseFloat(s.trim()); } catch (Exception e) { return fallback; }
    }
    // -------------------- PARAMETER META (UNIT / NORMAL / CRITICAL LIMITS) --------------------


    // -------------------- META CATALOG --------------------

    private static final Map<String, ParamMeta> PARAM_CATALOG = new HashMap<>();

    /** Metadata about a parameter. Supports numeric + option-only parameters. */
    private static class ParamMeta {
        final String unit;
        final String normalRange;   // for numeric ranges "a-b"
        final String PulseGridow;   // numeric threshold
        final String criticalHigh;  // numeric threshold
        final boolean numerical;    // true => numeric input expected
        final List<String> options; // if not empty, treat as option-only dropdown/select

        // ✅ MAIN constructor (6 args)
        ParamMeta(String unit,
                  String normalRange,
                  String PulseGridow,
                  String criticalHigh,
                  boolean numerical,
                  List<String> options) {
            this.unit = unit == null ? "" : unit;
            this.normalRange = normalRange == null ? "" : normalRange;
            this.PulseGridow = PulseGridow == null ? "" : PulseGridow;
            this.criticalHigh = criticalHigh == null ? "" : criticalHigh;
            this.numerical = numerical;
            this.options = (options == null) ? new ArrayList<>() : new ArrayList<>(options);
        }

        // ✅ COMPAT constructor (4 args) so old code works
        ParamMeta(String unit,
                  String normalRange,
                  String PulseGridow,
                  String criticalHigh) {
            this(unit, normalRange, PulseGridow, criticalHigh, true, null);
        }

        // ✅ COMPAT constructor (only options)
        ParamMeta(List<String> options) {
            this("", "", "", "", false, options);
        }

        boolean hasOptions() {
            return options != null && !options.isEmpty();
        }
    }

    static {
        // ---------------- CBC ----------------
        PARAM_CATALOG.put("Hemoglobin", new ParamMeta("g/dL", "12-16", "7", "20"));
        PARAM_CATALOG.put("Hematocrit", new ParamMeta("%", "36-46", "20", "60"));
        PARAM_CATALOG.put("Platelets", new ParamMeta("x10^3/µL", "150-450", "50", "1000"));
        PARAM_CATALOG.put("WBC", new ParamMeta("x10^3/µL", "4-11", "2", "30"));
        PARAM_CATALOG.put("ANC", new ParamMeta("x10^3/µL", "1.5-8", "0.5", "20"));

        // ---------------- Electrolytes ----------------
        PARAM_CATALOG.put("Sodium", new ParamMeta("mmol/L", "135-145", "120", "160"));
        PARAM_CATALOG.put("Potassium", new ParamMeta("mmol/L", "3.5-5.1", "2.5", "6.5"));
        PARAM_CATALOG.put("Chloride", new ParamMeta("mmol/L", "98-107", "80", "120"));
        PARAM_CATALOG.put("Bicarbonate", new ParamMeta("mmol/L", "22-28", "10", "40"));
        PARAM_CATALOG.put("Calcium (Total)", new ParamMeta("mg/dL", "8.6-10.2", "7", "13"));
        PARAM_CATALOG.put("Calcium (Ionized)", new ParamMeta("mmol/L", "1.12-1.32", "0.9", "1.6"));
        PARAM_CATALOG.put("Magnesium", new ParamMeta("mg/dL", "1.7-2.2", "1.0", "4.0"));
        PARAM_CATALOG.put("Phosphorus", new ParamMeta("mg/dL", "2.5-4.5", "1.0", "8.0"));

        // ---------------- Chemistry / RFT ----------------
        PARAM_CATALOG.put("Glucose", new ParamMeta("mg/dL", "70-140", "40", "400"));
        PARAM_CATALOG.put("Lactate", new ParamMeta("mmol/L", "0.5-2.2", "0", "4.0"));
        PARAM_CATALOG.put("Urea", new ParamMeta("mg/dL", "7-20", "0", "200"));
        PARAM_CATALOG.put("Creatinine", new ParamMeta("mg/dL", "0.6-1.3", "0", "10"));
        PARAM_CATALOG.put("Uric Acid", new ParamMeta("mg/dL", "3.5-7.2", "0", "12"));

        // ---------------- LFT ----------------
        PARAM_CATALOG.put("Total Bilirubin", new ParamMeta("mg/dL", "0.2-1.2", "0", "10"));
        PARAM_CATALOG.put("Direct Bilirubin", new ParamMeta("mg/dL", "0-0.3", "0", "5"));
        PARAM_CATALOG.put("AST (SGOT)", new ParamMeta("U/L", "10-40", "0", "500"));
        PARAM_CATALOG.put("ALT (SGPT)", new ParamMeta("U/L", "7-56", "0", "500"));
        PARAM_CATALOG.put("ALP", new ParamMeta("U/L", "44-147", "0", "1000"));
        PARAM_CATALOG.put("GGT", new ParamMeta("U/L", "9-48", "0", "500"));

        // ---------------- Coag ----------------
        PARAM_CATALOG.put("PT", new ParamMeta("sec", "11-13.5", "0", "25"));
        PARAM_CATALOG.put("INR", new ParamMeta("", "0.8-1.2", "0", "5"));
        PARAM_CATALOG.put("APTT", new ParamMeta("sec", "25-35", "0", "100"));

        // ---------------- ABG ----------------
        PARAM_CATALOG.put("pH", new ParamMeta("", "7.35-7.45", "7.1", "7.7"));
        PARAM_CATALOG.put("pCO₂", new ParamMeta("mmHg", "35-45", "20", "80"));
        PARAM_CATALOG.put("pO₂", new ParamMeta("mmHg", "80-100", "50", "200"));

        // ✅ OPTION-ONLY examples (add as many as you want)
        PARAM_CATALOG.put("ABO Group", new ParamMeta("", "", "", "", false, Arrays.asList("A", "B", "AB", "O")));
        PARAM_CATALOG.put("Rh Factor", new ParamMeta("", "", "", "", false, Arrays.asList("Positive", "Negative")));
        PARAM_CATALOG.put("Blood Culture", new ParamMeta("", "", "", "", false, Arrays.asList("Positive", "Negative", "Pending")));
        PARAM_CATALOG.put("TB Smear / NAT", new ParamMeta("", "", "", "", false, Arrays.asList("Positive", "Negative", "Pending")));
        PARAM_CATALOG.put("Malignant Cells", new ParamMeta("", "", "", "", false, Arrays.asList("Present", "Absent")));
        PARAM_CATALOG.put("Tension Pneumothorax", new ParamMeta("", "", "", "", false, Arrays.asList("Yes", "No")));
    }

    @NonNull
    private static ParamMeta metaFor(@Nullable String paramName) {
        if (paramName == null) {
            return new ParamMeta("", "", "", "", true, null);
        }
        ParamMeta m = PARAM_CATALOG.get(paramName.trim());
        return (m != null) ? m : new ParamMeta("", "", "", "", true, null);
    }

    /** Exposed helper so other screens can build parameters with sane defaults (units/thresholds/options). */
    public static TestParameter defaultParam(@NonNull String name) {
        ParamMeta m = metaFor(name);
        List<String> opts = m.options != null ? new ArrayList<>(m.options) : new ArrayList<>();
        return new TestParameter(
                name,
                m.unit,
                m.normalRange,
                m.PulseGridow,
                m.criticalHigh,
                m.numerical,
                opts
        );
    }

// -------------------- SEVERITY --------------------

    private enum Severity { NORMAL, WARNING, CRITICAL }

    @NonNull
    private Severity evaluateSeverity(@NonNull TestParameter param, @Nullable String rawValue) {
        if (rawValue == null) return Severity.NORMAL;

        String v = rawValue.trim();
        if (v.isEmpty()) return Severity.NORMAL;

        // ✅ OPTION / TOKEN BASED PARAMETERS
        if (!param.isNumerical()) {

            // If options exist, invalid option => WARNING (so you can turn border yellow)
            List<String> opts = param.getValidOptions();
            if (opts != null && !opts.isEmpty()) {
                boolean ok = false;
                for (String o : opts) {
                    if (o != null && o.equalsIgnoreCase(v)) { ok = true; break; }
                }
                if (!ok) return Severity.WARNING;
            }

            // Critical rules for typical "Positive/Present/Yes"
            String pname = (param.getName() == null) ? "" : param.getName().toLowerCase(Locale.ROOT);

            // Any "Yes" on imaging emergency flags => CRITICAL
            if (matchesYesToken(v)) return Severity.CRITICAL;

            // Culture/TB/Malignant/Pathogen "Positive/Present" => CRITICAL
            if (matchesPositiveToken(v) || v.equalsIgnoreCase("present")) {
                if (pname.contains("culture")
                        || pname.contains("tb")
                        || pname.contains("malignant")
                        || pname.contains("pathogen")
                        || pname.contains("gram stain")
                        || pname.contains("nat")) {
                    return Severity.CRITICAL;
                }
                // default: still treat positive-like as WARNING if not sure
                return Severity.WARNING;
            }

            // Negative/Absent/No => NORMAL
            if (matchesNegativeToken(v) || matchesNegativeCriticalToken(v)) return Severity.NORMAL;

            return Severity.NORMAL;
        }

        // ✅ NUMERIC PARAMETERS
        float num;
        try {
            num = Float.parseFloat(v);
        } catch (Exception e) {
            // If numeric parameter has non-numeric input, mark WARNING (so UI shows yellow)
            return Severity.WARNING;
        }

        // CRITICAL first
        try {
            if (!TextUtils.isEmpty(param.getPulseGridow())) {
                float low = Float.parseFloat(param.getPulseGridow().trim());
                if (num < low) return Severity.CRITICAL;
            }
            if (!TextUtils.isEmpty(param.getCriticalHigh())) {
                float high = Float.parseFloat(param.getCriticalHigh().trim());
                if (num > high) return Severity.CRITICAL;
            }
        } catch (Exception ignored) {}

        // WARNING if outside normal range "a-b"
        try {
            String r = param.getNormalRange();
            if (!TextUtils.isEmpty(r) && r.contains("-")) {
                String[] parts = r.split("-");
                if (parts.length >= 2) {
                    float nLow = Float.parseFloat(parts[0].trim());
                    float nHigh = Float.parseFloat(parts[1].trim());
                    if (num < nLow || num > nHigh) return Severity.WARNING;
                }
            }
        } catch (Exception ignored) {}

        return Severity.NORMAL;
    }

// -------------------- TOKEN MATCHERS --------------------

    private static boolean matchesPositiveToken(@Nullable String text) {
        if (text == null) return false;
        String t = text.trim().toLowerCase(Locale.ROOT);

        // contains tokens so "pos", "positive", "detected", "reactive" etc are caught
        String[] tokens = new String[]{
                "positive", "pos", "detected", "present", "reactive", "react", "+"
        };
        for (String tok : tokens) {
            if (t.contains(tok)) return true;
        }
        return false;
    }

    private static boolean matchesYesToken(@Nullable String text) {
        if (text == null) return false;
        String t = text.trim().toLowerCase(Locale.ROOT);
        return t.equals("yes") || t.equals("y") || t.equals("true") || t.equals("1");
    }

    private static boolean matchesNegativeToken(@Nullable String text) {
        if (text == null) return false;
        String t = text.trim().toLowerCase(Locale.ROOT);

        String[] tokens = new String[]{
                "negative", "neg", "no", "absent", "not detected", "notdetected", "-"
        };
        for (String tok : tokens) {
            if (t.contains(tok)) return true;
        }
        return false;
    }

    /** For fields where "Negative/No/Absent" indicates non-critical. */
    private static boolean matchesNegativeCriticalToken(@Nullable String token) {
        if (token == null) return false;
        String t = token.trim();
        return t.equalsIgnoreCase("No")
                || t.equalsIgnoreCase("Absent")
                || t.equalsIgnoreCase("Negative")
                || t.equalsIgnoreCase("Non Reactive");
    }


    private static String safeString(String s) {
        return s == null ? "" : s.trim();
    }

    private Map<String, Object> buildAiBlock(Map<String, String> suggestions,
                                             Map<String, Float> confidences,
                                             Map<String, String> enteredValues) {
        Map<String, Object> ai = new HashMap<>();
        ai.put("used", !suggestions.isEmpty());
        ai.put("modelVersion", TrendPredictor.MODEL_VERSION);
        ai.put("suggested", new HashMap<>(suggestions));
        ai.put("confidence", new HashMap<>(confidences));
        if (!explainabilityMap.isEmpty()) ai.put("explainability", new HashMap<>(explainabilityMap));

        Map<String, Boolean> edited = new HashMap<>();
        for (String key : suggestions.keySet()) {
            String suggestion = suggestions.get(key);
            String actual = enteredValues != null ? enteredValues.get(key) : null;
            boolean changed = actual == null || !actual.trim().equalsIgnoreCase(suggestion != null ? suggestion.trim() : "");
            edited.put(key, changed);
        }
        ai.put("labTechEdited", edited);
        return ai;
    }

    private String sanitizeForPath(String raw) {
        if (raw == null) return "general";
        String trimmed = raw.trim();
        if (trimmed.isEmpty()) return "general";
        return trimmed.replaceAll("[^a-zA-Z0-9_-]", "_");
    }

    private PredictionResult samplePredictionCall(List<Double> historyList) {
        PulseGridabPredictor predictor = PulseGridabPredictor.getInstance(getContext());
        if (predictor == null) return null;
        return predictor.predictNext(historyList);
    }

    // =============================================================================================
    // Reflection helpers (kept inside file)
    // =============================================================================================
    @Nullable
    private static String reflectString(@NonNull Object obj, @NonNull String... candidates) {
        for (String c : candidates) {
            try {
                Method m = obj.getClass().getMethod(c);
                Object v = m.invoke(obj);
                if (v instanceof String) return (String) v;
            } catch (Exception ignored) {}
            try {
                java.lang.reflect.Field f = obj.getClass().getField(c);
                Object v = f.get(obj);
                if (v instanceof String) return (String) v;
            } catch (Exception ignored) {}
        }
        return null;
    }

    @Nullable
    private static Boolean reflectBoolean(@NonNull Object obj, @NonNull String... candidates) {
        for (String c : candidates) {
            try {
                Method m = obj.getClass().getMethod(c);
                Object v = m.invoke(obj);
                if (v instanceof Boolean) return (Boolean) v;
                if (v instanceof Number) return ((Number) v).intValue() != 0;
            } catch (Exception ignored) {}
            try {
                java.lang.reflect.Field f = obj.getClass().getField(c);
                Object v = f.get(obj);
                if (v instanceof Boolean) return (Boolean) v;
                if (v instanceof Number) return ((Number) v).intValue() != 0;
            } catch (Exception ignored) {}
        }
        return null;
    }

    @Nullable
    private static List<String> reflectStringList(@NonNull Object obj, @NonNull String... candidates) {
        for (String c : candidates) {
            try {
                Method m = obj.getClass().getMethod(c);
                Object v = m.invoke(obj);
                if (v instanceof List) {
                    List<?> list = (List<?>) v;
                    List<String> out = new ArrayList<>();
                    for (Object o : list) if (o != null) out.add(String.valueOf(o));
                    return out;
                }
            } catch (Exception ignored) {}
            try {
                java.lang.reflect.Field f = obj.getClass().getField(c);
                Object v = f.get(obj);
                if (v instanceof List) {
                    List<?> list = (List<?>) v;
                    List<String> out = new ArrayList<>();
                    for (Object o : list) if (o != null) out.add(String.valueOf(o));
                    return out;
                }
            } catch (Exception ignored) {}
        }
        return null;
    }
}
