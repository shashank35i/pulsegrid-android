package com.pulsegrid.app;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.os.Bundle;
import android.text.SpannableStringBuilder;
import android.text.TextUtils;
import android.text.method.ScrollingMovementMethod;
import android.text.style.ForegroundColorSpan;
import android.text.style.StyleSpan;
import android.util.Base64;
import android.util.Log;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.core.content.ContextCompat;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.bottomsheet.BottomSheetBehavior;
import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.card.MaterialCardView;
import com.google.android.material.textfield.TextInputEditText;
import com.google.android.material.textfield.TextInputLayout;
import com.google.firebase.database.DataSnapshot;
import com.google.firebase.database.DatabaseError;
import com.google.firebase.database.DatabaseReference;
import com.google.firebase.database.FirebaseDatabase;
import com.google.firebase.database.ServerValue;
import com.google.firebase.database.ValueEventListener;
import com.pulsegrid.app.PredictedAlertRepository;
import com.pulsegrid.app.ui.RiskHistoryStore;
import com.pulsegrid.app.ui.RiskSparklineView;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.text.SimpleDateFormat;
import android.content.SharedPreferences;

/**
 * DocPatientsDataFragment
 * ✅ Professional Case Actions workflow
 * ✅ Clinical Assessment (editable)
 * ✅ Order Labs: Select tests -> Assign lab tech -> creates per-order records
 * ✅ Live orders list under cases/{patientId}/{caseId}/labOrders
 * ✅ Discharge locks workflow and closes case
 * ✅ NEW: Test History (permanent) from test_history/{patientId} shown always (even after resolved)
 */
public class DocPatientsDataFragment extends Fragment {

    private static final String TAG = "DocPatientsDataFragment";
    private static final String PREFS_NAME = "UserPrefs";
    private static final boolean REQUIRE_ACK_FOR_RX = true;
    // ===== Discharge listener (MUST be removed) =====
    private DatabaseReference dischargeRef;
    private ValueEventListener dischargeListener;

    // ===== Existing UI =====
    private View btnBack;
    private MaterialButton btnDischarge;
    private android.widget.ImageView ivPatientAvatar;
    private TextView tvContactNumber;
    private TextView tvDiagnosis;
    private TextView tvPatientDetails;
    private TextView tvPatientName;
    private TextView tvTestResults;
    private TextView tvWardRoom;

    // Structured test results table
    private RecyclerView rvTestResultsTable;
    private ResultsTableAdapter resultsTableAdapter;

    private MaterialCardView cardPredictedRisk;
    private TextView tvPredictedRiskLevel;
    private RiskSparklineView riskSparklineView;
    private TextView tvRiskTrendLabel;
    private TextView tvRiskUpdated;
    private LinearLayout predictedItemsContainer;
    private MaterialButton btnViewPredictedDetails;

    // ===== Workflow UI (present in XML) =====
    private MaterialButton btnTakeCase;     // used as "Case Actions"
    private MaterialButton btnOrderLabs;    // hidden (kept for backward xml)
    private MaterialButton btnCreatePrescription;
    private LinearLayout ordersContainer;
    private TextView tvOrdersEmpty;

    // ===== NEW: Test History UI =====
    private MaterialCardView cardTestHistory;
    private RecyclerView rvTestHistory;
    private TextView tvTestHistoryEmpty;
    private TextView tvTestHistoryCount;
    private TextView tvTestHistoryLastUpdated;

    // ===== Firebase =====
    private DatabaseReference predictedAlertRef;
    private ValueEventListener predictedAlertListener;

    private DatabaseReference labOrdersRef;
    private ValueEventListener labOrdersListener;

    private DatabaseReference testHistoryRef;
    private ValueEventListener testHistoryListener;

    // local store (optional)
    private RiskHistoryStore riskHistoryStore;
    private PredictedAlertRepository.PredictedAlert currentPredictedAlert;

    // ===== Runtime data =====
    private String patientId = "";
    private String doctorId = "";
    private String patientName = "Unknown Patient";
    private int patientAge = 0;
    private String patientGender = "";
    private String contactNumber = "";
    private String diagnosis = "";
    private String wardRoom = "";
    private String photoUrl = "";
    private String activeCaseId = "";
    private String labTechId = "";
    private String patientStatus = "";
    private boolean isDischarged = false;

    // ===== Static tests list =====
    private static final String[] DEFAULT_TESTS = new String[] {
            "CBC", "Blood Sugar (RBS)", "HbA1c", "ECG", "X-Ray Chest",
            "LFT", "KFT", "CRP", "D-Dimer", "Troponin"
    };

    // ===== Test History Data =====
    private final List<TestHistoryEntry> testHistory = new ArrayList<>();
    private TestHistoryAdapter testHistoryAdapter;
    private boolean hasHistory = false;
    private boolean hasPrescription = false;
    private DatabaseReference labLatestRef;
    private ValueEventListener labLatestListener;
    private DatabaseReference testLatestRef;
    private ValueEventListener testLatestListener;
    private DatabaseReference patientRxRef;
    private ValueEventListener patientRxListener;
    private long lastLabTs = 0L;
    private long lastRxTs = 0L;

    @Override
    public View onCreateView(@NonNull LayoutInflater inflater,
                             @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {

        View view = inflater.inflate(R.layout.fragment_doc_patients_data, container, false);

        btnBack = view.findViewById(R.id.btnBack);
        btnDischarge = view.findViewById(R.id.btnDischarge);
        tvPatientName = view.findViewById(R.id.tvPatientName);
        tvPatientDetails = view.findViewById(R.id.tvPatientDetails);
        tvContactNumber = view.findViewById(R.id.tvContactNumber);
        tvDiagnosis = view.findViewById(R.id.tvDiagnosis);
        tvWardRoom = view.findViewById(R.id.tvWardRoom);
        tvTestResults = view.findViewById(R.id.tvTestResults);
        rvTestResultsTable = view.findViewById(R.id.rvTestResultsTable);
        ivPatientAvatar = view.findViewById(R.id.ivPatientAvatar);

        cardPredictedRisk = view.findViewById(R.id.card_predicted_risk);
        tvPredictedRiskLevel = view.findViewById(R.id.tv_predicted_risk_level);
        riskSparklineView = view.findViewById(R.id.riskSparkline);
        tvRiskTrendLabel = view.findViewById(R.id.tvRiskTrendLabel);
        tvRiskUpdated = view.findViewById(R.id.tvRiskUpdated);
        predictedItemsContainer = view.findViewById(R.id.predicted_items_container);
        btnViewPredictedDetails = view.findViewById(R.id.btn_view_predicted_details);

        btnTakeCase = view.findViewById(R.id.btnTakeCase);
        btnOrderLabs = view.findViewById(R.id.btnOrderLabs);
        btnCreatePrescription = view.findViewById(R.id.btnCreatePrescription);
        ordersContainer = view.findViewById(R.id.orders_container);
        tvOrdersEmpty = view.findViewById(R.id.tv_orders_empty);

        // ===== NEW: Test History views =====
        cardTestHistory = view.findViewById(R.id.card_test_history);
        rvTestHistory = view.findViewById(R.id.rv_test_history);
        tvTestHistoryEmpty = view.findViewById(R.id.tv_test_history_empty);
        tvTestHistoryCount = view.findViewById(R.id.tv_test_history_count);
        tvTestHistoryLastUpdated = view.findViewById(R.id.tv_test_history_last_updated);

        if (rvTestHistory != null) {
            rvTestHistory.setLayoutManager(new LinearLayoutManager(requireContext()));
            rvTestHistory.setNestedScrollingEnabled(false);
            testHistoryAdapter = new TestHistoryAdapter(testHistory);
            rvTestHistory.setAdapter(testHistoryAdapter);
        }

        if (rvTestResultsTable != null) {
            rvTestResultsTable.setLayoutManager(new LinearLayoutManager(requireContext()));
            resultsTableAdapter = new ResultsTableAdapter();
            rvTestResultsTable.setAdapter(resultsTableAdapter);
            rvTestResultsTable.setNestedScrollingEnabled(false);
        }

        riskHistoryStore = new RiskHistoryStore(requireContext());

        // test results copy
        if (tvTestResults != null) {
            tvTestResults.setMovementMethod(new ScrollingMovementMethod());
            tvTestResults.setOnLongClickListener(v -> {
                CharSequence text = tvTestResults.getText();
                if (text == null || text.length() == 0) {
                    Toast.makeText(requireContext(), "Nothing to copy", Toast.LENGTH_SHORT).show();
                    return true;
                }
                ClipboardManager clipboard = (ClipboardManager) requireContext().getSystemService(Context.CLIPBOARD_SERVICE);
                if (clipboard != null) {
                    clipboard.setPrimaryClip(ClipData.newPlainText("Test Results", text));
                    Toast.makeText(requireContext(), "Copied", Toast.LENGTH_SHORT).show();
                }
                return true;
            });
        }

        return view;
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);

        Bundle args = getArguments();

        patientId = args != null ? safeStr(args.getString("patientId")) : "";
        doctorId = args != null ? safeStr(args.getString("doctorId")) : "";
        patientName = args != null ? safeStr(args.getString("patientName")) : "Unknown Patient";
        patientAge = args != null ? args.getInt("patientAge", 0) : 0;
        patientGender = args != null ? safeStr(args.getString("patientGender")) : "";
        contactNumber = args != null ? safeStr(args.getString("contactNumber")) : "";
        diagnosis = args != null ? safeStr(args.getString("diagnosis")) : "";
        wardRoom = args != null ? safeStr(args.getString("wardRoom")) : "";
        // reset per-patient state so previous selections don't leak
        hasHistory = false;
        hasPrescription = false;
        lastLabTs = 0L;
        lastRxTs = 0L;
        photoUrl = args != null ? safeStr(args.getString("photoUrl")) : "";
        activeCaseId = args != null ? safeStr(args.getString("caseId")) : "";

        labTechId = getArguments() != null ? getArguments().getString("labTechId", "") : "";
        patientStatus = args != null ? safeStr(args.getString("status")) : "";

        if (tvPatientName != null) tvPatientName.setText(patientName);

        if (tvPatientDetails != null) {
            String idPart = patientId.isEmpty() ? "N/A" : patientId;
            String agePart = patientAge > 0 ? (patientAge + "y") : "N/A";
            String genderPart = patientGender.isEmpty() ? "" : (", " + patientGender);
            tvPatientDetails.setText(idPart + "  •  " + agePart + genderPart);
        }

        if (tvContactNumber != null) tvContactNumber.setText(contactNumber.isEmpty() ? "N/A" : contactNumber);
        if (tvDiagnosis != null) tvDiagnosis.setText(diagnosis.isEmpty() ? "N/A" : diagnosis);
        if (tvWardRoom != null) tvWardRoom.setText(wardRoom.isEmpty() ? "N/A" : wardRoom);

        bindAvatar(photoUrl);
        if (cardPredictedRisk != null) cardPredictedRisk.setVisibility(View.GONE);

        // Back
        if (btnBack != null) {
            btnBack.setOnClickListener(v -> {
                try { requireActivity().getSupportFragmentManager().popBackStack(); }
                catch (Exception e) { Log.e(TAG, "Back nav error", e); }
            });
        }

        // Discharge
        if (btnDischarge != null) {
            btnDischarge.setOnClickListener(v -> dischargePatient(patientId, doctorId, patientName));
        }

        // ✅ PROFESSIONAL WORKFLOW: only one CTA
        applyDoctorActionsUI();

        if (btnCreatePrescription != null) {
            btnCreatePrescription.setOnClickListener(v -> showCreatePrescriptionDialog());
            btnCreatePrescription.setVisibility(View.GONE); // only shown when new report & no existing Rx
        }

        // sanity
        if (TextUtils.isEmpty(patientId) || TextUtils.isEmpty(doctorId)) {
            renderOrdersEmpty(true, "Missing doctor/patient id.");
            setWorkflowButtonsEnabled(false);
            renderTestHistoryEmpty("Missing patient id.");
            return;
        }

        // Load
        fetchTestResults(patientId, doctorId);
        fetchPredictedAlert(patientId, doctorId);
        backfillProfile(patientId, doctorId);
        ensureContactFromDoctorNode(patientId, doctorId);

        // listeners
        attachTestHistoryListener(patientId);
        attachPrescriptionListener(patientId);
        attachLatestReportListeners(patientId);
        // ensure initial visibility
        updateCreateRxVisibility();
        checkAnyReportPresence(patientId);

        // Discharge state + workflow gating + orders
        checkDischargeAndSetupWorkflow();
    }

    // =============================================================================================
    // PROFESSIONAL WORKFLOW UI
    // =============================================================================================

    private void applyDoctorActionsUI() {
        // hide the old separate button (keep in XML but not used)
        if (btnOrderLabs != null) btnOrderLabs.setVisibility(View.GONE);

        if (btnTakeCase != null) {
            btnTakeCase.setVisibility(View.VISIBLE);
            btnTakeCase.setText("Case Actions");
            btnTakeCase.setOnClickListener(v -> openCaseActionsSheet());
            btnTakeCase.setEnabled(!isDischarged);
            btnTakeCase.setAlpha(isDischarged ? 0.5f : 1f);
        }
    }

    private void openCaseActionsSheet() {
        if (isDischarged) {
            Toast.makeText(requireContext(), "Patient is discharged. Case closed.", Toast.LENGTH_SHORT).show();
            return;
        }

        BottomSheetDialog sheet = new BottomSheetDialog(requireContext());
        View content = LayoutInflater.from(requireContext())
                .inflate(R.layout.bottom_sheet_case_actions, null, false);

        TextView tvTitle = content.findViewById(R.id.tv_sheet_title);
        TextView tvSub = content.findViewById(R.id.tv_sheet_subtitle);
        MaterialCardView cardAssessment = content.findViewById(R.id.card_action_assessment);
        MaterialCardView cardLabs = content.findViewById(R.id.card_action_labs);

        if (tvTitle != null) tvTitle.setText("Case actions");
        if (tvSub != null) {
            String caseLine = TextUtils.isEmpty(activeCaseId) ? "No active case" : ("Case " + activeCaseId);
            tvSub.setText(patientName + " • " + caseLine);
        }

        if (cardAssessment != null) {
            cardAssessment.setOnClickListener(v -> {
                sheet.dismiss();
                openClinicalAssessmentSheet();
            });
        }

        if (cardLabs != null) {
            cardLabs.setOnClickListener(v -> {
                sheet.dismiss();
                ensureCaseShellThenOpenLabsPicker();
            });
        }

        showExpanded(sheet, content);
    }

    // ======================================================================
    // Create Prescription (available even for normal / non-critical reports)
    // ======================================================================
    private void showCreatePrescriptionDialog() {
        if (!isAdded()) return;
        if (TextUtils.isEmpty(patientId) || TextUtils.isEmpty(doctorId)) {
            Toast.makeText(requireContext(), "Missing patient/doctor info", Toast.LENGTH_SHORT).show();
            return;
        }
        if (REQUIRE_ACK_FOR_RX) {
            checkActiveAlertAcknowledged(allowed -> {
                if (!isAdded()) return;
                if (!allowed) {
                    Toast.makeText(requireContext(), "Please acknowledge the active alert before creating a prescription", Toast.LENGTH_SHORT).show();
                    return;
                }
                launchRxIntent();
            });
        } else {
            launchRxIntent();
        }
    }

    private void launchRxIntent() {
        Intent intent = new Intent(requireContext(), PrescriptionEntryActivity.class);
        intent.putExtra(PrescriptionEntryActivity.EXTRA_PATIENT_ID, patientId);
        intent.putExtra(PrescriptionEntryActivity.EXTRA_PATIENT_NAME, patientName);
        intent.putExtra(PrescriptionEntryActivity.EXTRA_PATIENT_GENDER, patientGender);
        intent.putExtra(PrescriptionEntryActivity.EXTRA_PATIENT_AGE, patientAge);
        if (!TextUtils.isEmpty(activeCaseId)) {
            intent.putExtra(PrescriptionEntryActivity.EXTRA_CASE_ID, activeCaseId);
        }
        startActivity(intent);
    }

    private void checkActiveAlertAcknowledged(@NonNull java.util.function.Consumer<Boolean> cb) {
        if (TextUtils.isEmpty(patientId) || TextUtils.isEmpty(doctorId)) {
            cb.accept(true);
            return;
        }
        FirebaseDatabase.getInstance()
                .getReference("criticalNotifications")
                .child(doctorId)
                .orderByChild("patientId")
                .equalTo(patientId)
                .addListenerForSingleValueEvent(new ValueEventListener() {
                    @Override
                    public void onDataChange(@NonNull DataSnapshot snapshot) {
                        boolean blocked = false;
                        for (DataSnapshot child : snapshot.getChildren()) {
                            String status = child.child("status").getValue(String.class);
                            Boolean isResolved = child.child("isResolved").getValue(Boolean.class);
                            if (Boolean.TRUE.equals(isResolved) || "RESOLVED".equalsIgnoreCase(status)) {
                                continue;
                            }
                            if ("ACKNOWLEDGED".equalsIgnoreCase(status)) {
                                continue;
                            }
                            blocked = true;
                            break;
                        }
                        cb.accept(!blocked);
                    }

                    @Override
                    public void onCancelled(@NonNull DatabaseError error) {
                        cb.accept(true);
                    }
                });
    }

    private void savePrescription(String diagnosis, String medsRaw, String notes, String follow) {
        if (!isAdded()) return;
        if (TextUtils.isEmpty(doctorId) || TextUtils.isEmpty(patientId)) {
            Toast.makeText(requireContext(), "Missing doctor or patient", Toast.LENGTH_SHORT).show();
            return;
        }

        SharedPreferences prefs = requireContext().getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        String doctorName = prefs.getString("name", "Dr.");
        String doctorSpec = prefs.getString("department", "General Physician");
        String clinicLine = prefs.getString("location", "Clinic details");
        String regNo = prefs.getString("registrationNo", "Medical registration number not available");

        List<Map<String, Object>> meds = new ArrayList<>();
        if (!TextUtils.isEmpty(medsRaw)) {
            String[] lines = medsRaw.split("\\r?\\n");
            for (String line : lines) {
                String trimmed = line.trim();
                if (trimmed.isEmpty()) continue;

                String name = trimmed;
                String instruction = "";
                int idx = trimmed.indexOf("-");
                if (idx > 0) {
                    name = trimmed.substring(0, idx).trim();
                    instruction = trimmed.substring(idx + 1).trim();
                }

                if (!name.isEmpty()) {
                    Map<String, Object> med = new HashMap<>();
                    med.put("name", name);
                    med.put("instruction", instruction);
                    meds.add(med);
                }
            }
        }

        String ts = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault()).format(new Date());
        String rxId = "RX-" + System.currentTimeMillis();

        FirebaseDatabase.getInstance().getReference("patients_all").child(patientId).get()
                .addOnSuccessListener(snap -> {
                    Integer ageInt = snap.child("age").getValue(Integer.class);
                    String age = ageInt != null ? String.valueOf(ageInt) : (patientAge > 0 ? String.valueOf(patientAge) : "");
                    String gender = snap.child("gender").getValue(String.class);
                    if (gender == null) gender = patientGender;

                    Map<String, Object> payload = new HashMap<>();
                    payload.put("prescriptionId", rxId);
                    payload.put("patientId", patientId);
                    payload.put("patientName", patientName);
                    payload.put("doctorId", doctorId);
                    payload.put("doctorName", doctorName);
                    payload.put("doctorSpecialty", doctorSpec);
                    payload.put("clinicLine", clinicLine);
                    payload.put("registrationNo", regNo);
                    payload.put("patientMeta", (!TextUtils.isEmpty(age) || !TextUtils.isEmpty(gender)) ? (age + (TextUtils.isEmpty(gender) ? "" : ", " + gender)) : "");
                    payload.put("patientAge", age);
                    payload.put("patientGender", gender);
                    payload.put("diagnosis", diagnosis);
                    payload.put("notes", notes);
                    payload.put("signatureName", doctorName);
                    payload.put("timestamp", ts);
                    payload.put("timestampMs", System.currentTimeMillis());
                    payload.put("followUp", follow);
                    payload.put("medicines", meds);

                    writePrescriptionNode(rxId, payload);
                })
                .addOnFailureListener(e -> {
                    Map<String, Object> payload = new HashMap<>();
                    payload.put("prescriptionId", rxId);
                    payload.put("patientId", patientId);
                    payload.put("patientName", patientName);
                    payload.put("doctorId", doctorId);
                    payload.put("doctorName", doctorName);
                    payload.put("doctorSpecialty", doctorSpec);
                    payload.put("clinicLine", clinicLine);
                    payload.put("registrationNo", regNo);
                    payload.put("patientMeta", "");
                    payload.put("diagnosis", diagnosis);
                    payload.put("notes", notes);
                    payload.put("signatureName", doctorName);
                    payload.put("timestamp", ts);
                    payload.put("timestampMs", System.currentTimeMillis());
                    payload.put("followUp", follow);
                    payload.put("medicines", meds);
                    writePrescriptionNode(rxId, payload);
                });
    }

    private void writePrescriptionNode(String rxId, Map<String, Object> payload) {
        if (!isAdded()) return;

        if (TextUtils.isEmpty(rxId) || payload == null) {
            Toast.makeText(requireContext(), "Invalid prescription data", Toast.LENGTH_SHORT).show();
            return;
        }

        Map<String, Object> updates = new HashMap<>();
        updates.put("prescriptions/" + doctorId + "/" + patientId + "/" + rxId, payload);
        updates.put("patient_prescriptions/" + patientId + "/" + rxId, payload);

        FirebaseDatabase.getInstance().getReference().updateChildren(updates)
                .addOnSuccessListener(v -> {
                    if (!isAdded()) return;
                    Toast.makeText(requireContext(), "Prescription saved", Toast.LENGTH_SHORT).show();
                })
                .addOnFailureListener(e -> {
                    if (!isAdded()) return;
                    Toast.makeText(requireContext(),
                            "Failed to save prescription: " + (e != null ? e.getMessage() : "Unknown error"),
                            Toast.LENGTH_LONG).show();
                });
    }

    // =============================================================================================
    // CASE CREATION (shell) — used by both assessment and labs
    // =============================================================================================

    private void openClinicalAssessmentSheet() {
        if (isDischarged) return;
        ensureCaseShellThenOpenAssessment();
    }

    private void ensureCaseShellThenOpenAssessment() {
        if (!TextUtils.isEmpty(activeCaseId)) {
            openClinicalAssessmentSheetWithCase(activeCaseId);
            attachLabOrdersListener(activeCaseId);
            return;
        }
        createCaseShell(caseId -> {
            openClinicalAssessmentSheetWithCase(caseId);
            attachLabOrdersListener(caseId);
        });
    }

    private void ensureCaseShellThenOpenLabsPicker() {
        if (!TextUtils.isEmpty(activeCaseId)) {
            openLabsPickerSheet(activeCaseId);
            attachLabOrdersListener(activeCaseId);
            return;
        }
        createCaseShell(caseId -> {
            openLabsPickerSheet(caseId);
            attachLabOrdersListener(caseId);
        });
    }

    private interface CaseCallback { void onReady(@NonNull String caseId); }

    private void createCaseShell(@NonNull CaseCallback cb) {
        String caseId = "CASE_" + UUID.randomUUID().toString()
                .replace("-", "")
                .substring(0, 12)
                .toUpperCase(Locale.ROOT);

        long now = System.currentTimeMillis();

        Map<String, Object> caseObj = new HashMap<>();
        caseObj.put("caseId", caseId);
        caseObj.put("patientId", patientId);
        caseObj.put("patientName", patientName);
        caseObj.put("doctorId", doctorId);
        caseObj.put("status", "OPEN");
        caseObj.put("createdAt", now);

        Map<String, Object> updates = new HashMap<>();
        updates.put("cases/" + patientId + "/" + caseId, caseObj);
        updates.put("patients_all/" + patientId + "/activeCaseId", caseId);
        updates.put("patients/" + doctorId + "/" + patientId + "/activeCaseId", caseId);

        FirebaseDatabase.getInstance().getReference().updateChildren(updates)
                .addOnSuccessListener(v -> {
                    activeCaseId = caseId;
                    cb.onReady(caseId);
                })
                .addOnFailureListener(e ->
                        Toast.makeText(requireContext(), "Failed: " + e.getMessage(), Toast.LENGTH_SHORT).show()
                );
    }

    // =============================================================================================
    // CLINICAL ASSESSMENT — Professional Bottom Sheet
    // =============================================================================================

    private void openClinicalAssessmentSheetWithCase(@NonNull String caseId) {
        BottomSheetDialog sheet = new BottomSheetDialog(requireContext());
        View content = LayoutInflater.from(requireContext())
                .inflate(R.layout.bottom_sheet_clinical_assessment, null, false);

        TextView tvHeader = content.findViewById(R.id.tv_assess_header);
        TextView tvMeta = content.findViewById(R.id.tv_assess_meta);

        TextInputLayout tilChief = content.findViewById(R.id.tilChief);
        TextInputLayout tilHistory = content.findViewById(R.id.tilHistory);
        TextInputLayout tilProvDx = content.findViewById(R.id.tilProvDx);
        TextInputLayout tilVitals = content.findViewById(R.id.tilVitals);
        TextInputLayout tilPlan = content.findViewById(R.id.tilPlan);

        TextInputEditText etChief = content.findViewById(R.id.etChief);
        TextInputEditText etHistory = content.findViewById(R.id.etHistory);
        TextInputEditText etProvDx = content.findViewById(R.id.etProvDx);
        TextInputEditText etVitals = content.findViewById(R.id.etVitals);
        TextInputEditText etPlan = content.findViewById(R.id.etPlan);

        MaterialButton btnCancel = content.findViewById(R.id.btnAssessCancel);
        MaterialButton btnSave = content.findViewById(R.id.btnAssessSave);

        if (tvHeader != null) tvHeader.setText("Clinical assessment");
        if (tvMeta != null) tvMeta.setText(patientName + " • Case " + caseId);

        // Prefill existing assessment
        FirebaseDatabase.getInstance()
                .getReference("cases")
                .child(patientId)
                .child(caseId)
                .child("assessment")
                .addListenerForSingleValueEvent(new ValueEventListener() {
                    @Override public void onDataChange(@NonNull DataSnapshot snap) {
                        setTextIfAny(etChief, snap.child("chiefComplaint").getValue(String.class));
                        setTextIfAny(etHistory, snap.child("history").getValue(String.class));
                        setTextIfAny(etProvDx, snap.child("provisionalDiagnosis").getValue(String.class));
                        setTextIfAny(etVitals, snap.child("vitals").getValue(String.class));
                        setTextIfAny(etPlan, snap.child("plan").getValue(String.class));
                    }
                    @Override public void onCancelled(@NonNull DatabaseError error) {}
                });

        if (btnCancel != null) btnCancel.setOnClickListener(v -> sheet.dismiss());

        if (btnSave != null) {
            btnSave.setOnClickListener(v -> {
                String chief = text(etChief);
                String history = text(etHistory);
                String provDx = text(etProvDx);
                String vitals = text(etVitals);
                String plan = text(etPlan);

                // clear errors
                if (tilChief != null) tilChief.setError(null);
                if (tilHistory != null) tilHistory.setError(null);
                if (tilProvDx != null) tilProvDx.setError(null);

                boolean ok = true;
                if (TextUtils.isEmpty(chief)) { ok = false; if (tilChief != null) tilChief.setError("Enter chief complaint"); }
                if (TextUtils.isEmpty(history)) { ok = false; if (tilHistory != null) tilHistory.setError("Enter history/notes"); }
                if (TextUtils.isEmpty(provDx)) { ok = false; if (tilProvDx != null) tilProvDx.setError("Enter provisional diagnosis"); }
                if (!ok) return;

                sheet.dismiss();
                ensureCaseIdThenSaveAssessment(caseId, chief, history, vitals, provDx, plan);
            });
        }

        showExpanded(sheet, content);
    }

    private void ensureCaseIdThenSaveAssessment(@NonNull String caseId,
                                                @NonNull String chief,
                                                @NonNull String history,
                                                @NonNull String vitals,
                                                @NonNull String provisionalDx,
                                                @NonNull String plan) {

        long now = System.currentTimeMillis();

        Map<String, Object> assessment = new HashMap<>();
        assessment.put("chiefComplaint", chief);
        assessment.put("history", history);
        assessment.put("vitals", vitals);
        assessment.put("provisionalDiagnosis", provisionalDx);
        assessment.put("plan", plan);
        assessment.put("updatedAt", now);

        Map<String, Object> audit = new HashMap<>();
        audit.put("type", "ASSESSMENT_SAVED");
        audit.put("timestamp", now);
        audit.put("doctorId", doctorId);
        audit.put("note", "Doctor saved/updated assessment.");

        Map<String, Object> updates = new HashMap<>();
        updates.put("cases/" + patientId + "/" + caseId + "/assessment", assessment);
        updates.put("audit/" + patientId + "/" + now, audit);

        // Mirror diagnosis
        updates.put("patients_all/" + patientId + "/diagnosis", provisionalDx);
        updates.put("patients/" + doctorId + "/" + patientId + "/diagnosis", provisionalDx);

        FirebaseDatabase.getInstance().getReference().updateChildren(updates)
                .addOnSuccessListener(v -> {
                    if (tvDiagnosis != null) tvDiagnosis.setText(provisionalDx);
                    Toast.makeText(requireContext(), "Assessment saved", Toast.LENGTH_SHORT).show();
                })
                .addOnFailureListener(e ->
                        Toast.makeText(requireContext(), "Failed: " + e.getMessage(), Toast.LENGTH_SHORT).show()
                );
    }

    // =============================================================================================
    // ORDER LABS — 2-step bottom sheets
    // =============================================================================================

    private void openLabsPickerSheet(@NonNull String caseId) {

        // ✅ USE THE REAL OrderLabsBottomSheet (with white text)
        OrderLabsBottomSheet sheet =
                OrderLabsBottomSheet.newInstance(patientName, caseId);

        sheet.setListener((selectedTests, testsOrderedCsv) -> {
            if (selectedTests == null || selectedTests.isEmpty()) {
                Toast.makeText(requireContext(),
                        "Select at least one test",
                        Toast.LENGTH_SHORT).show();
                return;
            }

            // continue existing workflow — assign lab tech
            openLabTechPickerSheet(caseId, selectedTests, null);
        });

        sheet.show(getParentFragmentManager(), "OrderLabsBottomSheet");
    }


    private void openLabTechPickerSheet(@NonNull String caseId,
                                        @NonNull List<String> selectedTests,
                                        @Nullable String orderIdToReassign) {

        BottomSheetDialog sheet = new BottomSheetDialog(requireContext());
        View content = LayoutInflater.from(requireContext())
                .inflate(R.layout.bottom_sheet_labtech_picker, null, false);

        TextView tvHeader = content.findViewById(R.id.tv_lt_header);
        TextView tvMeta = content.findViewById(R.id.tv_lt_meta);
        RecyclerView rv = content.findViewById(R.id.rv_labtechs);
        MaterialButton btnCancel = content.findViewById(R.id.btnLtCancel);

        if (tvHeader != null) tvHeader.setText(orderIdToReassign == null ? "Assign lab technician" : "Reassign lab technician");
        if (tvMeta != null) tvMeta.setText(patientName + " • Case " + caseId);

        if (rv != null) {
            rv.setLayoutManager(new LinearLayoutManager(requireContext()));
        }

        if (btnCancel != null) btnCancel.setOnClickListener(v -> sheet.dismiss());

        DatabaseReference ref = FirebaseDatabase.getInstance().getReference("users").child("labtechs");
        ref.addListenerForSingleValueEvent(new ValueEventListener() {
            @Override public void onDataChange(@NonNull DataSnapshot snapshot) {
                List<LabTechRow> rows = new ArrayList<>();
                for (DataSnapshot child : snapshot.getChildren()) {
                    String id = child.getKey();
                    String name = child.child("name").getValue(String.class);
                    String dept = child.child("department").getValue(String.class);
                    if (TextUtils.isEmpty(id) || TextUtils.isEmpty(name)) continue;
                    rows.add(new LabTechRow(id, name, dept));
                }

                if (rows.isEmpty()) {
                    Toast.makeText(requireContext(), "No lab technicians found", Toast.LENGTH_SHORT).show();
                    sheet.dismiss();
                    return;
                }

                LabTechAdapter adapter = new LabTechAdapter(rows, picked -> {
                    sheet.dismiss();
                    if (orderIdToReassign == null) {
                        createLabOrder(caseId, selectedTests, picked);
                    } else {
                        reassignLabOrder(caseId, orderIdToReassign, picked);
                    }
                });

                if (rv != null) rv.setAdapter(adapter);
            }

            @Override public void onCancelled(@NonNull DatabaseError error) {
                Toast.makeText(requireContext(), "Failed: " + error.getMessage(), Toast.LENGTH_SHORT).show();
                sheet.dismiss();
            }
        });

        showExpanded(sheet, content);
    }

    private void createLabOrder(@NonNull String caseId,
                                @NonNull List<String> selectedTests,
                                @NonNull LabTechRow labTech) {

        long now = System.currentTimeMillis();
        final String orderId = "ORD_" + UUID.randomUUID().toString()
                .replace("-", "")
                .substring(0, 10)
                .toUpperCase(Locale.ROOT);

        List<String> testsList = new ArrayList<>(selectedTests);

        Map<String, Object> order = new HashMap<>();
        order.put("orderId", orderId);
        order.put("caseId", caseId);
        order.put("patientId", patientId);
        order.put("patientName", patientName);
        order.put("doctorId", doctorId);
        String doctorNameLocal = requireContext()
                .getSharedPreferences("UserPrefs", Context.MODE_PRIVATE)
                .getString("name", "Doctor");
        order.put("doctorName", doctorNameLocal);
        order.put("labTechId", labTech.id);
        order.put("labTechName", labTech.name);

        order.put("status", "NEW");          // ✅
        order.put("createdAt", now);
        order.put("updatedAt", now);         // ✅ optional but recommended
        order.put("tests", testsList);

        String testsOrderedStr = TextUtils.join(", ", selectedTests);
        DatabaseReference root = FirebaseDatabase.getInstance().getReference();
        String notifId = root.child("lab_notifications").child(labTech.id).push().getKey();

        Map<String, Object> audit = new HashMap<>();
        audit.put("type", "LAB_ORDER_CREATED");
        audit.put("timestamp", now);
        audit.put("doctorId", doctorId);
        audit.put("note", "Order " + orderId + " • " + testsOrderedStr + " • Assigned to " + labTech.name);

        Map<String, Object> updates = new HashMap<>();
        updates.put("cases/" + patientId + "/" + caseId + "/labOrders/" + orderId, order);
        updates.put("labOrdersInbox/" + labTech.id + "/" + orderId, order);

        // backward compat summary fields
        updates.put("patients/" + doctorId + "/" + patientId + "/testsOrdered", testsOrderedStr);
        updates.put("patients_all/" + patientId + "/testsOrdered", testsOrderedStr);

        updates.put("audit/" + patientId + "/" + now, audit);
        if (notifId != null) {
            Map<String, Object> notif = new HashMap<>();
            notif.put("message", "New lab order " + orderId + " • " + testsOrderedStr);
            notif.put("patientId", patientId);
            notif.put("patientName", patientName);
            notif.put("orderId", orderId);
            notif.put("doctorId", doctorId);
            notif.put("doctorName", doctorNameLocal);
            notif.put("testsOrdered", testsOrderedStr);
            notif.put("patientAge", patientAge);
            notif.put("patientGender", patientGender);
            notif.put("caseId", caseId);
            notif.put("timestampMs", now);
            notif.put("type", "ORDER_CREATED");
            updates.put("lab_notifications/" + labTech.id + "/" + notifId, notif);
        }

        root.updateChildren(updates)
                .addOnSuccessListener(v ->
                        Toast.makeText(requireContext(), "Order placed • " + labTech.name, Toast.LENGTH_SHORT).show()
                )
                .addOnFailureListener(e ->
                        Toast.makeText(requireContext(), "Failed: " + e.getMessage(), Toast.LENGTH_SHORT).show()
                );
    }



    private void reassignLabOrder(@NonNull String caseId,
                                  @NonNull String orderId,
                                  @NonNull LabTechRow newLabTech) {

        long now = System.currentTimeMillis();

        FirebaseDatabase.getInstance()
                .getReference("cases")
                .child(patientId)
                .child(caseId)
                .child("labOrders")
                .child(orderId)
                .addListenerForSingleValueEvent(new ValueEventListener() {
                    @Override public void onDataChange(@NonNull DataSnapshot snapshot) {
                        String oldLabTechId = snapshot.child("labTechId").getValue(String.class);

                        @SuppressWarnings("unchecked")
                        Map<String, Object> orderMap = (Map<String, Object>) snapshot.getValue();
                        if (orderMap == null) orderMap = new HashMap<>();

                        orderMap.put("labTechId", newLabTech.id);
                        orderMap.put("labTechName", newLabTech.name);
                        orderMap.put("reassignedAt", now);

                        Map<String, Object> updates = new HashMap<>();

                        if (!TextUtils.isEmpty(oldLabTechId)) {
                            updates.put("labOrdersInbox/" + oldLabTechId + "/" + orderId, null);
                        }

                        updates.put("cases/" + patientId + "/" + caseId + "/labOrders/" + orderId + "/labTechId", newLabTech.id);
                        updates.put("cases/" + patientId + "/" + caseId + "/labOrders/" + orderId + "/labTechName", newLabTech.name);
                        updates.put("cases/" + patientId + "/" + caseId + "/labOrders/" + orderId + "/reassignedAt", now);

                        updates.put("labOrdersInbox/" + newLabTech.id + "/" + orderId, orderMap);

                        Map<String, Object> audit = new HashMap<>();
                        audit.put("type", "LAB_ORDER_REASSIGNED");
                        audit.put("timestamp", now);
                        audit.put("doctorId", doctorId);
                        audit.put("note", "Order " + orderId + " reassigned to " + newLabTech.name);
                        updates.put("audit/" + patientId + "/" + now, audit);

                        FirebaseDatabase.getInstance().getReference().updateChildren(updates)
                                .addOnSuccessListener(v ->
                                        Toast.makeText(requireContext(), "Reassigned • " + newLabTech.name, Toast.LENGTH_SHORT).show()
                                )
                                .addOnFailureListener(e ->
                                        Toast.makeText(requireContext(), "Failed: " + e.getMessage(), Toast.LENGTH_SHORT).show()
                                );
                    }

                    @Override public void onCancelled(@NonNull DatabaseError error) {
                        Toast.makeText(requireContext(), "Failed: " + error.getMessage(), Toast.LENGTH_SHORT).show();
                    }
                });
    }

    private void markOrderResolved(@NonNull String caseId, @NonNull String orderId, @Nullable String ltId) {
        long now = System.currentTimeMillis();
        Map<String, Object> updates = new HashMap<>();

        updates.put("cases/" + patientId + "/" + caseId + "/labOrders/" + orderId + "/status", "RESOLVED");
        updates.put("cases/" + patientId + "/" + caseId + "/labOrders/" + orderId + "/resolvedAt", now);

        if (!TextUtils.isEmpty(ltId)) {
            updates.put("labOrdersInbox/" + ltId + "/" + orderId + "/status", "RESOLVED");
            updates.put("labOrdersInbox/" + ltId + "/" + orderId + "/resolvedAt", now);
        }

        Map<String, Object> audit = new HashMap<>();
        audit.put("type", "LAB_ORDER_RESOLVED");
        audit.put("timestamp", now);
        audit.put("doctorId", doctorId);
        audit.put("note", "Order " + orderId + " marked RESOLVED by doctor.");
        updates.put("audit/" + patientId + "/" + now, audit);

        FirebaseDatabase.getInstance().getReference().updateChildren(updates)
                .addOnSuccessListener(v -> Toast.makeText(requireContext(), "Order resolved", Toast.LENGTH_SHORT).show())
                .addOnFailureListener(e -> Toast.makeText(requireContext(), "Failed: " + e.getMessage(), Toast.LENGTH_SHORT).show());
    }

    // =============================================================================================
    // LAB ORDERS UI (live under case)
    // =============================================================================================

    private void checkDischargeAndSetupWorkflow() {
        if (TextUtils.isEmpty(patientId) || TextUtils.isEmpty(doctorId) || !isAdded()) return;

        // remove older listener if any
        stopDischargeListener();

        dischargeRef = FirebaseDatabase.getInstance()
                .getReference("patients")
                .child(doctorId)
                .child(patientId)
                .child("discharged");

        dischargeListener = new ValueEventListener() {
            @Override public void onDataChange(@NonNull DataSnapshot snapshot) {
                Boolean discharged = snapshot.getValue(Boolean.class);
                isDischarged = discharged != null && discharged;

                applyDoctorActionsUI();

                if (btnDischarge != null) btnDischarge.setVisibility(isDischarged ? View.GONE : View.VISIBLE);
                setWorkflowButtonsEnabled(!isDischarged);

                if (isDischarged) {
                    stopLabOrdersListener();
                    renderOrdersEmpty(true, "Patient is discharged. Case closed.");
                    return;
                }

                // If we already know the case, attach orders
                if (!TextUtils.isEmpty(activeCaseId)) {
                    attachLabOrdersListener(activeCaseId);
                    return;
                }

                // Otherwise try loading activeCaseId from patients_all
                tryLoadActiveCaseIdThenOrders();
            }

            @Override public void onCancelled(@NonNull DatabaseError error) {
                // best effort: still try to load orders
                if (!TextUtils.isEmpty(activeCaseId)) attachLabOrdersListener(activeCaseId);
                else tryLoadActiveCaseIdThenOrders();
            }
        };

        dischargeRef.addValueEventListener(dischargeListener);
    }


    private void setWorkflowButtonsEnabled(boolean enabled) {
        if (btnTakeCase != null) { btnTakeCase.setEnabled(enabled); btnTakeCase.setAlpha(enabled ? 1f : 0.5f); }
        if (btnOrderLabs != null) { btnOrderLabs.setEnabled(enabled); btnOrderLabs.setAlpha(enabled ? 1f : 0.5f); }
    }
    private void stopDischargeListener() {
        if (dischargeRef != null && dischargeListener != null) {
            try { dischargeRef.removeEventListener(dischargeListener); } catch (Exception ignored) {}
        }
        dischargeRef = null;
        dischargeListener = null;
    }

    private void tryLoadActiveCaseIdThenOrders() {
        FirebaseDatabase.getInstance()
                .getReference("patients_all")
                .child(patientId)
                .child("activeCaseId")
                .addListenerForSingleValueEvent(new ValueEventListener() {
                    @Override public void onDataChange(@NonNull DataSnapshot snapshot) {

                        // ✅ WAS: snapshot.getValue(String.class)  (can crash if node became object)
                        String cid = getStringFlex(snapshot);

                        if (!TextUtils.isEmpty(cid)) {
                            activeCaseId = cid;
                            attachLabOrdersListener(cid);
                        } else {
                            renderOrdersEmpty(true, "No active case.\nTap “Case Actions” to start.");
                        }
                    }

                    @Override public void onCancelled(@NonNull DatabaseError error) {
                        renderOrdersEmpty(true, "Unable to load case.\nTap “Case Actions” to start.");
                    }
                });
    }


    private void attachLabOrdersListener(@NonNull String caseId) {
        if (ordersContainer == null) return;

        stopLabOrdersListener();

        labOrdersRef = FirebaseDatabase.getInstance()
                .getReference("cases")
                .child(patientId)
                .child(caseId)
                .child("labOrders");

        labOrdersListener = new ValueEventListener() {
            @Override public void onDataChange(@NonNull DataSnapshot snapshot) {
                if (ordersContainer == null) return;

                ordersContainer.removeAllViews();

                if (!snapshot.exists() || !snapshot.hasChildren()) {
                    renderOrdersEmpty(true, "No lab orders yet.\nOpen “Case Actions” → Order labs.");
                    return;
                }

                renderOrdersEmpty(false, null);

                // sort by updatedAt/createdAt desc
                List<DataSnapshot> nodes = new ArrayList<>();
                for (DataSnapshot child : snapshot.getChildren()) nodes.add(child);
                nodes.sort((a, b) -> {
                    long ta = getTsForOrder(a);
                    long tb = getTsForOrder(b);
                    return Long.compare(tb, ta);
                });

                for (DataSnapshot child : nodes) {
                    String orderId = child.child("orderId").getValue(String.class);
                    if (TextUtils.isEmpty(orderId)) orderId = child.getKey();
                    if (TextUtils.isEmpty(orderId)) continue;

                    String status = child.child("status").getValue(String.class);
                    if (TextUtils.isEmpty(status)) status = "NEW";

                    String ltName = child.child("labTechName").getValue(String.class);
                    String ltId = child.child("labTechId").getValue(String.class);

                    // ✅ flexible read
                    List<String> testsList = readTestsFlexible(child.child("tests"));
                    String testsStr = testsList.isEmpty() ? "" : TextUtils.join(", ", testsList);

                    ordersContainer.addView(buildOrderCard(caseId, orderId, status, ltName, ltId, testsStr));
                }
            }

            @Override public void onCancelled(@NonNull DatabaseError error) {
                renderOrdersEmpty(true, "Failed to load orders.");
            }
        };

        labOrdersRef.addValueEventListener(labOrdersListener);
    }


    private void stopLabOrdersListener() {
        if (labOrdersRef != null && labOrdersListener != null) {
            try { labOrdersRef.removeEventListener(labOrdersListener); } catch (Exception ignored) {}
        }
        labOrdersRef = null;
        labOrdersListener = null;
    }

    private long getTsForOrder(@NonNull DataSnapshot node) {
        Long upd = node.child("updatedAt").getValue(Long.class);
        Long crt = node.child("createdAt").getValue(Long.class);
        long tUpd = upd != null ? upd : 0L;
        long tCrt = crt != null ? crt : 0L;
        return Math.max(tUpd, tCrt);
    }

    private void renderOrdersEmpty(boolean empty, @Nullable String message) {
        if (tvOrdersEmpty != null) {
            tvOrdersEmpty.setVisibility(empty ? View.VISIBLE : View.GONE);
            if (!TextUtils.isEmpty(message)) tvOrdersEmpty.setText(message);
        }
        if (ordersContainer != null) ordersContainer.setVisibility(empty ? View.GONE : View.VISIBLE);
    }

    // 1) Build order card: hide buttons when completed/resolved + visible styling
    private View buildOrderCard(@NonNull String caseId,
                                @NonNull String orderId,
                                @NonNull String status,
                                @Nullable String labTechName,
                                @Nullable String labTechId,
                                @Nullable String testsStr) {

        Context ctx = requireContext();

        MaterialCardView card = new MaterialCardView(ctx);
        card.setUseCompatPadding(true);
        card.setRadius(dp(16));
        card.setCardBackgroundColor(ContextCompat.getColor(ctx, R.color.black));
        card.setStrokeWidth(dp(1));
        card.setStrokeColor(ContextCompat.getColor(ctx, R.color.gray_light));

        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
        );
        clp.bottomMargin = dp(10);
        card.setLayoutParams(clp);

        LinearLayout col = new LinearLayout(ctx);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(dp(12), dp(12), dp(12), dp(12));
        card.addView(col);

        TextView t1 = new TextView(ctx);
        t1.setTextColor(ContextCompat.getColor(ctx, R.color.white));
        t1.setTextSize(14f);
        t1.setTypeface(Typeface.DEFAULT_BOLD);
        t1.setText("Order: " + orderId);

        TextView t2 = new TextView(ctx);
        t2.setTextColor(ContextCompat.getColor(ctx, R.color.gray_light));
        t2.setTextSize(12.5f);
        t2.setText("Status: " + status);

        TextView t3 = new TextView(ctx);
        t3.setTextColor(ContextCompat.getColor(ctx, R.color.gray_light));
        t3.setTextSize(12.5f);
        String lt = TextUtils.isEmpty(labTechName) ? "Unassigned" : labTechName;
        t3.setText("LabTech: " + lt);

        TextView t4 = new TextView(ctx);
        t4.setTextColor(ContextCompat.getColor(ctx, R.color.gray_light));
        t4.setTextSize(12.5f);
        t4.setText("Tests: " + (TextUtils.isEmpty(testsStr) ? "N/A" : testsStr));

        // ✅ New done logic:
        boolean done = "COMPLETED".equalsIgnoreCase(status)
                || "ACKNOWLEDGED".equalsIgnoreCase(status)
                || "RESOLVED".equalsIgnoreCase(status); // keep if already used

        TextView badge = new TextView(ctx);
        badge.setTextSize(12.5f);
        badge.setTypeface(Typeface.DEFAULT_BOLD);
        badge.setPadding(dp(10), dp(6), dp(10), dp(6));

        String badgeText;
        if ("ACKNOWLEDGED".equalsIgnoreCase(status)) badgeText = "✅ ACKNOWLEDGED";
        else if ("COMPLETED".equalsIgnoreCase(status)) badgeText = "✅ COMPLETED";
        else if ("RESOLVED".equalsIgnoreCase(status)) badgeText = "✅ RESOLVED";
        else badgeText = "⏳ ACTIVE";

        badge.setText(badgeText);
        badge.setTextColor(ContextCompat.getColor(ctx, R.color.white));
        badge.setBackground(ContextCompat.getDrawable(ctx, R.drawable.bg_pill_solid));

        int badgeColor = ContextCompat.getColor(ctx, done ? R.color.teal_600 : R.color.gray_700);
        badge.setBackgroundTintList(ColorStateList.valueOf(badgeColor));

        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
        );
        blp.topMargin = dp(10);
        badge.setLayoutParams(blp);

        col.addView(t1);
        col.addView(t2);
        col.addView(t3);
        col.addView(t4);

        // If discharged, lock actions.
        if (isDischarged) {
            col.addView(badge);
            return card;
        }

        // If already acknowledged/resolved, no actions
        if ("ACKNOWLEDGED".equalsIgnoreCase(status) || "RESOLVED".equalsIgnoreCase(status)) {
            col.addView(badge);
            return card;
        }

        LinearLayout actions = new LinearLayout(ctx);
        actions.setOrientation(LinearLayout.HORIZONTAL);
        actions.setGravity(Gravity.END);
        actions.setPadding(0, dp(10), 0, 0);

        MaterialButton btnReassign = new MaterialButton(
                ctx, null, com.google.android.material.R.attr.materialButtonOutlinedStyle
        );
        btnReassign.setText("Reassign");
        btnReassign.setTextSize(12f);
        btnReassign.setStrokeColor(ColorStateList.valueOf(ContextCompat.getColor(ctx, R.color.white)));
        btnReassign.setTextColor(ContextCompat.getColor(ctx, R.color.white));

        // ✅ Doctor action is now ACKNOWLEDGE (only when COMPLETED)
        MaterialButton btnAck = new MaterialButton(ctx);
        btnAck.setText("Acknowledge");
        btnAck.setTextSize(12f);
        btnAck.setBackgroundTintList(ColorStateList.valueOf(ContextCompat.getColor(ctx, R.color.teal_600)));
        btnAck.setTextColor(ContextCompat.getColor(ctx, R.color.white));

        boolean canAck = "COMPLETED".equalsIgnoreCase(status);
        btnAck.setEnabled(canAck);
        btnAck.setAlpha(canAck ? 1f : 0.45f);

        // Reassign allowed while NEW/IN_PROGRESS/etc.
        btnReassign.setOnClickListener(v -> openLabTechPickerSheet(caseId, parseTests(testsStr), orderId));

        btnAck.setOnClickListener(v -> {
            if (!canAck) {
                Toast.makeText(requireContext(), "Wait for lab to complete results first.", Toast.LENGTH_SHORT).show();
                return;
            }
            confirmAcknowledge(caseId, orderId, labTechId);
        });

        actions.addView(btnReassign);
        actions.addView(space(ctx, dp(10)));
        actions.addView(btnAck);

        col.addView(actions);
        col.addView(badge);

        return card;
    }
    private void confirmAcknowledge(@NonNull String caseId, @NonNull String orderId, @Nullable String ltId) {
        AlertDialog dialog = new AlertDialog.Builder(requireContext(), R.style.CustomDialogTheme)
                .setTitle("Acknowledge results")
                .setMessage("Acknowledge results for " + orderId + "?\nThis confirms you've reviewed the lab output.")
                .setPositiveButton("Acknowledge", (d, w) -> markOrderAcknowledged(caseId, orderId, ltId))
                .setNegativeButton("Cancel", null)
                .create();

        dialog.setOnShowListener(d -> {
            if (dialog.getWindow() != null) dialog.getWindow().setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        });

        dialog.show();
    }
    private void markOrderAcknowledged(@NonNull String caseId, @NonNull String orderId, @Nullable String ltId) {
        long now = System.currentTimeMillis();

        Map<String, Object> updates = new HashMap<>();
        updates.put("cases/" + patientId + "/" + caseId + "/labOrders/" + orderId + "/status", "ACKNOWLEDGED");
        updates.put("cases/" + patientId + "/" + caseId + "/labOrders/" + orderId + "/acknowledgedAt", now);
        updates.put("cases/" + patientId + "/" + caseId + "/labOrders/" + orderId + "/updatedAt", now);

        // optional mirror in inbox
        if (!TextUtils.isEmpty(ltId)) {
            updates.put("labOrdersInbox/" + ltId + "/" + orderId + "/status", "ACKNOWLEDGED");
            updates.put("labOrdersInbox/" + ltId + "/" + orderId + "/acknowledgedAt", now);
            updates.put("labOrdersInbox/" + ltId + "/" + orderId + "/updatedAt", now);
        }

        Map<String, Object> audit = new HashMap<>();
        audit.put("type", "LAB_ORDER_ACKNOWLEDGED");
        audit.put("timestamp", now);
        audit.put("doctorId", doctorId);
        audit.put("note", "Order " + orderId + " acknowledged by doctor.");
        updates.put("audit/" + patientId + "/" + now, audit);

        FirebaseDatabase.getInstance().getReference().updateChildren(updates)
                .addOnSuccessListener(v -> Toast.makeText(requireContext(), "Acknowledged", Toast.LENGTH_SHORT).show())
                .addOnFailureListener(e -> Toast.makeText(requireContext(), "Failed: " + e.getMessage(), Toast.LENGTH_SHORT).show());
    }



    @NonNull
    private static String safeString(@Nullable Object v) {
        if (v == null) return "";
        if (v instanceof String) return ((String) v).trim();

        // if number/bool etc
        if (v instanceof Number || v instanceof Boolean) return String.valueOf(v);

        // Firebase sometimes stores "indexed arrays" as Map: {0:"CBC",1:"CRP"}
        if (v instanceof Map) {
            Map<?, ?> map = (Map<?, ?>) v;

            // If it's an indexed map, rebuild in order
            List<Integer> keys = new ArrayList<>();
            boolean numeric = true;
            for (Object k : map.keySet()) {
                try { keys.add(Integer.parseInt(String.valueOf(k))); }
                catch (Exception e) { numeric = false; break; }
            }

            if (numeric) {
                java.util.Collections.sort(keys);
                StringBuilder sb = new StringBuilder();
                for (int i = 0; i < keys.size(); i++) {
                    Object val = map.get(String.valueOf(keys.get(i)));
                    if (val == null) val = map.get(keys.get(i));
                    String s = safeString(val);
                    if (s.isEmpty()) continue;
                    if (sb.length() > 0) sb.append("\n");
                    sb.append(s);
                }
                return sb.toString().trim();
            }

            // Otherwise join values
            StringBuilder sb = new StringBuilder();
            for (Object val : map.values()) {
                String s = safeString(val);
                if (s.isEmpty()) continue;
                if (sb.length() > 0) sb.append("\n");
                sb.append(s);
            }
            return sb.toString().trim();
        }

        // List -> join lines
        if (v instanceof List) {
            List<?> list = (List<?>) v;
            StringBuilder sb = new StringBuilder();
            for (Object o : list) {
                String s = safeString(o);
                if (s.isEmpty()) continue;
                if (sb.length() > 0) sb.append("\n");
                sb.append(s);
            }
            return sb.toString().trim();
        }

        // fallback
        return String.valueOf(v).trim();
    }

    @NonNull
    private static String getStringFlex(@NonNull DataSnapshot snap) {
        return safeString(snap.getValue());
    }

    private static long getLongFlex(@NonNull DataSnapshot snap) {
        Object v = snap.getValue();
        if (v instanceof Long) return (Long) v;
        if (v instanceof Integer) return ((Integer) v).longValue();
        if (v instanceof Double) return ((Double) v).longValue();
        if (v instanceof String) {
            try { return Long.parseLong(((String) v).trim()); } catch (Exception ignored) {}
        }
        return 0L;
    }

    private static int getIntFlex(@NonNull DataSnapshot snap) {
        Object v = snap.getValue();
        if (v instanceof Integer) return (Integer) v;
        if (v instanceof Long) return ((Long) v).intValue();
        if (v instanceof Double) return ((Double) v).intValue();
        if (v instanceof String) {
            try { return Integer.parseInt(((String) v).trim()); } catch (Exception ignored) {}
        }
        return 0;
    }

    private static boolean getBoolFlex(@NonNull DataSnapshot snap) {
        Object v = snap.getValue();
        if (v instanceof Boolean) return (Boolean) v;
        if (v instanceof String) {
            String s = ((String) v).trim().toLowerCase(Locale.ROOT);
            return s.equals("true") || s.equals("1") || s.equals("yes");
        }
        if (v instanceof Number) return ((Number) v).intValue() != 0;
        return false;
    }

    private void confirmResolve(@NonNull String caseId, @NonNull String orderId, @Nullable String ltId) {
        AlertDialog dialog = new AlertDialog.Builder(requireContext(), R.style.CustomDialogTheme)
                .setTitle("Resolve order")
                .setMessage("Mark " + orderId + " as RESOLVED?\nDo this after results are received.")
                .setPositiveButton("Resolve", (d, w) -> markOrderResolved(caseId, orderId, ltId))
                .setNegativeButton("Cancel", null)
                .create();

        dialog.setOnShowListener(d -> {
            if (dialog.getWindow() != null) dialog.getWindow().setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        });

        dialog.show();
    }

    private List<String> parseTests(@Nullable String testsStr) {
        List<String> tests = new ArrayList<>();
        if (TextUtils.isEmpty(testsStr)) return tests;
        String[] parts = testsStr.split(",");
        for (String p : parts) {
            String s = p.trim();
            if (!TextUtils.isEmpty(s)) tests.add(s);
        }
        return tests;
    }

    private View space(Context ctx, int w) {
        View v = new View(ctx);
        v.setLayoutParams(new LinearLayout.LayoutParams(w, 1));
        return v;
    }

    // =============================================================================================
    // Bottom sheet expand helper
    // =============================================================================================

    private void showExpanded(@NonNull BottomSheetDialog sheet, @NonNull View content) {
        sheet.setContentView(content);
        sheet.setOnShowListener(d -> {
            View bottom = sheet.findViewById(com.google.android.material.R.id.design_bottom_sheet);
            if (bottom != null) {
                bottom.setBackground(new ColorDrawable(Color.TRANSPARENT));
                BottomSheetBehavior<View> b = BottomSheetBehavior.from(bottom);
                b.setSkipCollapsed(true);
                b.setState(BottomSheetBehavior.STATE_EXPANDED);
            }
        });
        sheet.show();
    }

    // =============================================================================================
    // Adapters (Tests + LabTech)
    // =============================================================================================

    private static class TestsAdapter extends RecyclerView.Adapter<TestsAdapter.VH> {
        private final List<String> tests;
        private final Set<String> selected;

        TestsAdapter(List<String> tests, Set<String> selected) {
            this.tests = tests;
            this.selected = selected;
        }

        @NonNull @Override
        public VH onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            View v = LayoutInflater.from(parent.getContext())
                    .inflate(R.layout.item_test_pick, parent, false);
            return new VH(v);
        }

        @Override
        public void onBindViewHolder(@NonNull VH h, int position) {
            String t = tests.get(position);
            h.tv.setText(t);

            h.cb.setOnCheckedChangeListener(null);
            h.cb.setChecked(selected.contains(t));

            h.itemView.setOnClickListener(v -> h.cb.setChecked(!h.cb.isChecked()));

            h.cb.setOnCheckedChangeListener((buttonView, isChecked) -> {
                if (isChecked) selected.add(t);
                else selected.remove(t);
            });
        }

        @Override public int getItemCount() { return tests.size(); }

        static class VH extends RecyclerView.ViewHolder {
            TextView tv; CheckBox cb;
            VH(@NonNull View itemView) {
                super(itemView);
                tv = itemView.findViewById(R.id.tv);
                cb = itemView.findViewById(R.id.cb);
            }
        }
    }

    private interface LabTechClick { void onPick(@NonNull LabTechRow row); }

    private static class LabTechAdapter extends RecyclerView.Adapter<LabTechAdapter.VH> {
        private final List<LabTechRow> rows;
        private final LabTechClick click;

        LabTechAdapter(List<LabTechRow> rows, LabTechClick click) {
            this.rows = rows;
            this.click = click;
        }

        @NonNull @Override
        public VH onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            View v = LayoutInflater.from(parent.getContext()).inflate(R.layout.item_labtech_row, parent, false);
            return new VH(v);
        }

        @Override
        public void onBindViewHolder(@NonNull VH holder, int position) {
            LabTechRow r = rows.get(position);
            holder.name.setText(r.name);
            holder.dept.setText(TextUtils.isEmpty(r.dept) ? "Lab Technician" : r.dept);
            holder.itemView.setOnClickListener(v -> click.onPick(r));
        }

        @Override
        public int getItemCount() { return rows.size(); }

        static class VH extends RecyclerView.ViewHolder {
            final TextView name, dept;
            VH(@NonNull View itemView) {
                super(itemView);
                name = itemView.findViewById(R.id.tv_lt_name);
                dept = itemView.findViewById(R.id.tv_lt_dept);
            }
        }
    }

    private static class LabTechRow {
        final String id;
        final String name;
        final String dept;
        LabTechRow(String id, String name, String dept) {
            this.id = id;
            this.name = name;
            this.dept = dept;
        }
    }

    // =============================================================================================
    // ✅ TEST HISTORY (Permanent) — loads from test_history/{patientId}/{notificationId}
    // =============================================================================================

    private void attachTestHistoryListener(@NonNull String pid) {
        if (!isAdded() || TextUtils.isEmpty(pid)) return;

        stopTestHistoryListener();

        testHistoryRef = FirebaseDatabase.getInstance()
                .getReference("test_history")
                .child(pid);

        testHistoryListener = new ValueEventListener() {
            @Override
            public void onDataChange(@NonNull DataSnapshot snapshot) {
                testHistory.clear();

                if (snapshot.exists() && snapshot.hasChildren()) {
                    for (DataSnapshot child : snapshot.getChildren()) {
                        String notifId = child.getKey();
                        if (TextUtils.isEmpty(notifId)) continue;

                        long tsMs = 0L;
                        try {
                            Long v = child.child("timestampMs").getValue(Long.class);
                            if (v != null) tsMs = v;
                        } catch (Exception ignored) {}

                        String tsRaw = child.child("timestampRaw").getValue(String.class);
                        String source = child.child("source").getValue(String.class);

                        List<TestResultRow> rows = new ArrayList<>();

                        DataSnapshot listNode = child.child("resultsList");
                        if (listNode.exists() && listNode.hasChildren()) {
                            for (DataSnapshot r : listNode.getChildren()) {
                                String testName = r.child("testName").getValue(String.class);
                                String value = r.child("value").getValue(String.class);
                                String unit = r.child("unit").getValue(String.class);
                                String category = r.child("category").getValue(String.class);
                                String alertMessage = r.child("alertMessage").getValue(String.class);
                                String normalRange = r.child("normalRange").getValue(String.class);
                                if (!TextUtils.isEmpty(testName) && !TextUtils.isEmpty(value)) {
                                            rows.add(new TestResultRow(
                                                    testName,
                                                    value,
                                                    unit != null ? unit : "",
                                                    category != null ? category : "",
                                                    alertMessage != null ? alertMessage : "",
                                                    normalRange != null ? normalRange : ""
                                            ));
                                }
                            }
                        } else {
                            DataSnapshot resultsNode = child.child("results");
                            if (resultsNode.exists() && resultsNode.hasChildren()) {
                                for (DataSnapshot r : resultsNode.getChildren()) {
                                    String testName = r.getKey();
                                    String value = r.getValue(String.class);
                                    String unit = child.child("units").child(testName != null ? testName : "").getValue(String.class);
                                    if (!TextUtils.isEmpty(testName) && !TextUtils.isEmpty(value)) {
                                        rows.add(new TestResultRow(
                                                testName,
                                                value,
                                                unit != null ? unit : "",
                                                "",
                                                ""
                                        ));
                                    }
                                }
                            }
                        }

                        if (rows.isEmpty()) continue;
                        if (tsMs <= 0) tsMs = System.currentTimeMillis();

                        testHistory.add(new TestHistoryEntry(
                                notifId,
                                tsMs,
                                tsRaw != null ? tsRaw : "",
                                source != null ? source : "",
                                rows
                        ));
                    }
                }

                // newest first
                testHistory.sort((a, b) -> Long.compare(b.timestampMs, a.timestampMs));

                renderTestHistoryUI();
                if (testHistoryAdapter != null) testHistoryAdapter.notifyDataSetChanged();

                // Also: if main TestResults is empty, show latest history there
                if (tvTestResults != null) {
                    CharSequence cur = tvTestResults.getText();
                    boolean empty = (cur == null) || cur.toString().trim().isEmpty() || cur.toString().toLowerCase(Locale.ROOT).contains("loading");
                    if (empty && !testHistory.isEmpty()) {
                        tvTestResults.setText(buildPrettyTestBlock(testHistory.get(0).results));
                    }
                }

                hasHistory = testHistory != null && !testHistory.isEmpty();
                updateCreateRxVisibility();
            }

            @Override
            public void onCancelled(@NonNull DatabaseError error) {
                Log.w(TAG, "Test history load failed: " + error.getMessage(), error.toException());
                renderTestHistoryEmpty("Failed to load history");
            }
        };

        testHistoryRef.addValueEventListener(testHistoryListener);
    }

    private void stopTestHistoryListener() {
        if (testHistoryRef != null && testHistoryListener != null) {
            try { testHistoryRef.removeEventListener(testHistoryListener); } catch (Exception ignored) {}
        }
        testHistoryRef = null;
        testHistoryListener = null;
        lastLabTs = 0L;

        if (labLatestRef != null && labLatestListener != null) {
            try { labLatestRef.removeEventListener(labLatestListener); } catch (Exception ignored) {}
        }
        labLatestRef = null;
        labLatestListener = null;

        if (testLatestRef != null && testLatestListener != null) {
            try { testLatestRef.removeEventListener(testLatestListener); } catch (Exception ignored) {}
        }
        testLatestRef = null;
        testLatestListener = null;

        if (patientRxRef != null && patientRxListener != null) {
            try { patientRxRef.removeEventListener(patientRxListener); } catch (Exception ignored) {}
        }
        patientRxRef = null;
        patientRxListener = null;
        lastRxTs = 0L;
    }

    private void attachPrescriptionListener(@NonNull String pid) {
        stopPrescriptionListener();
        patientRxRef = FirebaseDatabase.getInstance()
                .getReference("patient_prescriptions")
                .child(pid);

        lastRxTs = 0L;
        patientRxListener = new ValueEventListener() {
            @Override
            public void onDataChange(@NonNull DataSnapshot snapshot) {
                hasPrescription = snapshot.exists();
                lastRxTs = 0L;
                if (snapshot.exists()) {
                    for (DataSnapshot child : snapshot.getChildren()) {
                        Long ts = child.child("timestampMs").getValue(Long.class);
                        if (ts == null) ts = child.child("updatedAt").getValue(Long.class);
                        if (ts == null) ts = child.child("createdAt").getValue(Long.class);
                        if (ts == null && child.getValue() instanceof Long) {
                            ts = child.getValue(Long.class);
                        }
                        if (ts != null && ts > lastRxTs) lastRxTs = ts;
                    }
                }
                updateCreateRxVisibility();
            }

            @Override
            public void onCancelled(@NonNull DatabaseError error) {
                hasPrescription = false;
                lastRxTs = 0L;
                updateCreateRxVisibility();
            }
        };
        patientRxRef.addValueEventListener(patientRxListener);
    }

    private void stopPrescriptionListener() {
        if (patientRxRef != null && patientRxListener != null) {
            try { patientRxRef.removeEventListener(patientRxListener); } catch (Exception ignored) {}
        }
        patientRxRef = null;
        patientRxListener = null;
    }

    private void updateCreateRxVisibility() {
        if (btnCreatePrescription == null) return;
        boolean hasFreshReport = lastLabTs > 0;
        boolean needsPrescription = hasFreshReport && (lastLabTs > lastRxTs);
        boolean canShow = !isDischarged && !TextUtils.isEmpty(patientId) && needsPrescription;
        btnCreatePrescription.setVisibility(canShow ? View.VISIBLE : View.GONE);
        btnCreatePrescription.setEnabled(canShow);
        btnCreatePrescription.setAlpha(canShow ? 1f : 0.5f);
    }

    private void checkAnyReportPresence(@NonNull String pid) {
        FirebaseDatabase.getInstance()
                .getReference("lab_latest")
                .child(pid)
                .limitToLast(1)
                .addListenerForSingleValueEvent(new ValueEventListener() {
                    @Override
                    public void onDataChange(@NonNull DataSnapshot snapshot) {
                        if (snapshot.exists()) {
                            long max = extractMaxTimestamp(snapshot);
                            if (max > lastLabTs) lastLabTs = max;
                        }
                        updateCreateRxVisibility();
                    }

                    @Override
                    public void onCancelled(@NonNull DatabaseError error) { }
                });
        FirebaseDatabase.getInstance()
                .getReference("test_latest")
                .child(pid)
                .limitToLast(1)
                .addListenerForSingleValueEvent(new ValueEventListener() {
                    @Override
                    public void onDataChange(@NonNull DataSnapshot snapshot) {
                        if (snapshot.exists()) {
                            long max = extractMaxTimestamp(snapshot);
                            if (max > lastLabTs) lastLabTs = max;
                        }
                        updateCreateRxVisibility();
                    }

                    @Override
                    public void onCancelled(@NonNull DatabaseError error) { }
                });
    }

    private void attachLatestReportListeners(@NonNull String pid) {
        lastLabTs = 0L;
        labLatestRef = FirebaseDatabase.getInstance().getReference("lab_latest").child(pid);
        labLatestListener = new ValueEventListener() {
            @Override public void onDataChange(@NonNull DataSnapshot snapshot) {
                if (snapshot.exists()) {
                    long max = extractMaxTimestamp(snapshot);
                    if (max > lastLabTs) lastLabTs = max;
                    updateCreateRxVisibility();
                }
            }
            @Override public void onCancelled(@NonNull DatabaseError error) { }
        };
        labLatestRef.addValueEventListener(labLatestListener);

        testLatestRef = FirebaseDatabase.getInstance().getReference("test_latest").child(pid);
        testLatestListener = new ValueEventListener() {
            @Override public void onDataChange(@NonNull DataSnapshot snapshot) {
                if (snapshot.exists()) {
                    long max = extractMaxTimestamp(snapshot);
                    if (max > lastLabTs) lastLabTs = max;
                    updateCreateRxVisibility();
                }
            }
            @Override public void onCancelled(@NonNull DatabaseError error) { }
        };
        testLatestRef.addValueEventListener(testLatestListener);
    }

    private long extractMaxTimestamp(@NonNull DataSnapshot snapshot) {
        long max = 0L;
        if (snapshot.getChildrenCount() == 0) {
            Long val = snapshot.getValue(Long.class);
            if (val != null) return val;
        }
        for (DataSnapshot child : snapshot.getChildren()) {
            Long ts = child.child("timestampMs").getValue(Long.class);
            if (ts == null) ts = child.child("updatedAt").getValue(Long.class);
            if (ts == null) ts = child.child("createdAt").getValue(Long.class);
            if (ts == null) ts = child.child("tsMs").getValue(Long.class);
            if (ts == null && child.getValue() instanceof Long) {
                ts = child.getValue(Long.class);
            }
            if (ts != null && ts > max) max = ts;
        }
        return max;
    }

    private void renderTestHistoryUI() {
        boolean has = testHistory != null && !testHistory.isEmpty();

        updateTestHistoryMeta();

        if (tvTestHistoryEmpty != null) tvTestHistoryEmpty.setVisibility(has ? View.GONE : View.VISIBLE);
        if (rvTestHistory != null) rvTestHistory.setVisibility(has ? View.VISIBLE : View.GONE);

        if (!has) {
            if (tvTestHistoryEmpty != null) tvTestHistoryEmpty.setText("No history yet.");
        }
    }

    private void renderTestHistoryEmpty(@NonNull String msg) {
        if (tvTestHistoryEmpty != null) {
            tvTestHistoryEmpty.setVisibility(View.VISIBLE);
            tvTestHistoryEmpty.setText(msg);
        }
        if (rvTestHistory != null) rvTestHistory.setVisibility(View.GONE);
        updateTestHistoryMeta();
    }

    private void updateTestHistoryMeta() {
        if (tvTestHistoryCount != null) {
            String countText = (testHistory == null || testHistory.isEmpty()) ? "0 entries" : (testHistory.size() + " entries");
            tvTestHistoryCount.setText(countText);
        }
        if (tvTestHistoryLastUpdated != null) {
            String updated = "Awaiting submissions";
            if (testHistory != null && !testHistory.isEmpty()) {
                updated = "Last update: " + formatHistoryTime(testHistory.get(0).timestampMs);
            }
            tvTestHistoryLastUpdated.setText(updated);
        }
    }

    // =============================================================================================
    // ✅ Predicted Alerts (doctor view)
    // =============================================================================================

    private void fetchPredictedAlert(@NonNull String pid, @NonNull String did) {
        if (!isAdded()) return;

        if (predictedAlertRef != null && predictedAlertListener != null) {
            try { predictedAlertRef.removeEventListener(predictedAlertListener); } catch (Exception ignored) {}
        }

        predictedAlertRef = FirebaseDatabase.getInstance()
                .getReference("predictedAlerts")
                .child(did)
                .child(pid);

        predictedAlertListener = new ValueEventListener() {
            @Override public void onDataChange(@NonNull DataSnapshot snapshot) {
                PredictedAlertRepository.PredictedAlert alert = PredictedAlertRepository.fromSnapshot(snapshot);
                currentPredictedAlert = alert;

                if (alert == null) {
                    if (cardPredictedRisk != null) cardPredictedRisk.setVisibility(View.GONE);
                    return;
                }

                if (cardPredictedRisk != null) cardPredictedRisk.setVisibility(View.VISIBLE);

                String level = !TextUtils.isEmpty(alert.riskLevel) ? alert.riskLevel.toUpperCase(Locale.ROOT) : "LOW";
                if (tvPredictedRiskLevel != null) tvPredictedRiskLevel.setText(level);

                if (tvRiskTrendLabel != null) {
                    if (tvRiskTrendLabel != null) {
                        tvRiskTrendLabel.setText(resolveTrendLabel(alert));
                    }

                }

                if (tvRiskUpdated != null) {
                    String updated = !TextUtils.isEmpty(alert.generatedAt) ? ("Updated: " + alert.generatedAt) : "Updated just now";
                    tvRiskUpdated.setText(updated);
                }

                // Items
                if (predictedItemsContainer != null) {
                    predictedItemsContainer.removeAllViews();
                    if (alert.predictedItems != null && !alert.predictedItems.isEmpty()) {
                        int max = Math.min(3, alert.predictedItems.size());
                        for (int i = 0; i < max; i++) {
                            PredictedAlertRepository.PredictedItem item = alert.predictedItems.get(i);
                            predictedItemsContainer.addView(buildPredictedRow(item));
                        }
                    } else {
                        TextView tv = new TextView(requireContext());
                        tv.setTextColor(ContextCompat.getColor(requireContext(), R.color.gray_light));
                        tv.setTextSize(13f);
                        tv.setText("No predicted parameters.");
                        predictedItemsContainer.addView(tv);
                    }
                }

                // Sparkline (safe: if your custom view exposes a method, we call it via reflection)
                pushRiskToSparkline(alert);

                if (btnViewPredictedDetails != null) {
                    btnViewPredictedDetails.setOnClickListener(v -> showPredictedDetailsDialog(alert));
                }
            }

            @Override public void onCancelled(@NonNull DatabaseError error) {
                Log.w(TAG, "predicted alert load failed: " + error.getMessage(), error.toException());
                if (cardPredictedRisk != null) cardPredictedRisk.setVisibility(View.GONE);
            }
        };

        predictedAlertRef.addValueEventListener(predictedAlertListener);
    }
    private String resolveTrendLabel(@NonNull PredictedAlertRepository.PredictedAlert alert) {
        // Try common field/method names safely without breaking compilation
        String v = reflectString(alert,
                "trendLabel",
                "trend",
                "trendDirection",
                "riskTrend",
                "trendText",
                "trend_label"
        );

        if (!TextUtils.isEmpty(v)) return v;

        // fallback: derive simple trend from RiskHistoryStore if possible
        try {
            // if your RiskHistoryStore has getLast7Days(patientId) returning List<Entry>
            Object listObj = riskHistoryStore.getClass()
                    .getMethod("getLast7Days", String.class)
                    .invoke(riskHistoryStore, patientId);

            if (listObj instanceof List) {
                List<?> list = (List<?>) listObj;
                if (list.size() >= 2) {
                    float a = extractEntryValue(list.get(list.size() - 2));
                    float b = extractEntryValue(list.get(list.size() - 1));
                    if (b > a) return "Rising";
                    if (b < a) return "Falling";
                    return "Stable";
                }
            }
        } catch (Exception ignored) {}

        return "Trend";
    }

    private String reflectString(@NonNull Object obj, @NonNull String... keys) {
        for (String k : keys) {
            // 1) public field
            try {
                java.lang.reflect.Field f = obj.getClass().getField(k);
                Object val = f.get(obj);
                if (val instanceof String && !TextUtils.isEmpty((String) val)) return (String) val;
            } catch (Exception ignored) {}

            // 2) getter method: getX()
            try {
                String m = "get" + Character.toUpperCase(k.charAt(0)) + k.substring(1);
                java.lang.reflect.Method method = obj.getClass().getMethod(m);
                Object val = method.invoke(obj);
                if (val instanceof String && !TextUtils.isEmpty((String) val)) return (String) val;
            } catch (Exception ignored) {}

            // 3) direct method: x()
            try {
                java.lang.reflect.Method method = obj.getClass().getMethod(k);
                Object val = method.invoke(obj);
                if (val instanceof String && !TextUtils.isEmpty((String) val)) return (String) val;
            } catch (Exception ignored) {}
        }
        return null;
    }

    private float extractEntryValue(@NonNull Object entryObj) {
        // tries entry.value or entry.getValue()
        try {
            java.lang.reflect.Field f = entryObj.getClass().getField("value");
            Object v = f.get(entryObj);
            if (v instanceof Number) return ((Number) v).floatValue();
        } catch (Exception ignored) {}

        try {
            java.lang.reflect.Method m = entryObj.getClass().getMethod("getValue");
            Object v = m.invoke(entryObj);
            if (v instanceof Number) return ((Number) v).floatValue();
        } catch (Exception ignored) {}

        return 0f;
    }

    private View buildPredictedRow(@NonNull PredictedAlertRepository.PredictedItem item) {
        TextView tv = new TextView(requireContext());
        tv.setTextColor(ContextCompat.getColor(requireContext(), R.color.white));
        tv.setTextSize(13.5f);
        tv.setPadding(0, dp(6), 0, dp(2));

        String name = item.name != null ? item.name : "Parameter";
        String val = String.format(Locale.getDefault(), "%.2f", item.predictedValue);
        String conf = String.valueOf(Math.round(item.confidence * 100)) + "%";

        tv.setText("• " + name + " ≈ " + val + "  (" + conf + ")");
        return tv;
    }

    private void showPredictedDetailsDialog(@NonNull PredictedAlertRepository.PredictedAlert alert) {
        SpannableStringBuilder sb = new SpannableStringBuilder();

        String level = !TextUtils.isEmpty(alert.riskLevel) ? alert.riskLevel.toUpperCase(Locale.ROOT) : "LOW";
        sb.append("Risk: ").append(level).append("\n");

        if (alert.predictedWindowHours > 0) {
            sb.append("Window: ").append(String.valueOf(Math.round(alert.predictedWindowHours))).append(" hours\n");
        }
        if (!TextUtils.isEmpty(alert.generatedAt)) {
            sb.append("Generated: ").append(alert.generatedAt).append("\n");
        }

        sb.append("\nPredictions:\n");

        if (alert.predictedItems != null && !alert.predictedItems.isEmpty()) {
            for (PredictedAlertRepository.PredictedItem item : alert.predictedItems) {
                String name = item.name != null ? item.name : "Parameter";
                String val = String.format(Locale.getDefault(), "%.2f", item.predictedValue);
                String conf = String.valueOf(Math.round(item.confidence * 100)) + "%";

                sb.append("• ").append(name)
                        .append(" ≈ ").append(val)
                        .append(" (").append(conf).append(")");

                if (!TextUtils.isEmpty(item.thresholdRule)) {
                    sb.append("\n   Rule: ").append(item.thresholdRule);
                }
                if (!TextUtils.isEmpty(item.reason)) {
                    sb.append("\n   ").append(item.reason);
                }
                sb.append("\n\n");
            }
        } else {
            sb.append("No predicted items.\n");
        }

        new AlertDialog.Builder(requireContext(), R.style.CustomDialogTheme)
                .setTitle("Predicted Risk Details")
                .setMessage(sb)
                .setPositiveButton("Close", null)
                .show();
    }

    private void pushRiskToSparkline(@NonNull PredictedAlertRepository.PredictedAlert alert) {
        if (riskSparklineView == null) return;

        // Map risk to number for history (LOW=1, MEDIUM=2, HIGH=3, CRITICAL=4)
        float v = 1f;
        String level = alert.riskLevel != null ? alert.riskLevel : "LOW";
        if ("MEDIUM".equalsIgnoreCase(level)) v = 2f;
        else if ("HIGH".equalsIgnoreCase(level)) v = 3f;
        else if ("CRITICAL".equalsIgnoreCase(level)) v = 4f;

        // Store inside your RiskHistoryStore if available (no hard dependency on its API)
        try {
            // common patterns:
            // riskHistoryStore.add(patientId, v);
            // riskHistoryStore.append(patientId, v);
            riskHistoryStore.getClass().getMethod("add", String.class, float.class).invoke(riskHistoryStore, patientId, v);
        } catch (Exception ignored) {
            try {
                riskHistoryStore.getClass().getMethod("append", String.class, float.class).invoke(riskHistoryStore, patientId, v);
            } catch (Exception ignored2) {}
        }

        // Try to fetch last entries and render sparkline (reflection-safe)
        try {
            Object entries = null;

            try { // getLast7Days(patientId)
                entries = riskHistoryStore.getClass().getMethod("getLast7Days", String.class).invoke(riskHistoryStore, patientId);
            } catch (Exception ignored3) {}

            // Try view.setEntries(entries) / setData(entries) / setHistory(entries)
            if (entries != null) {
                try { riskSparklineView.getClass().getMethod("setEntries", List.class).invoke(riskSparklineView, entries); return; } catch (Exception ignored4) {}
                try { riskSparklineView.getClass().getMethod("setData", List.class).invoke(riskSparklineView, entries); return; } catch (Exception ignored5) {}
                try { riskSparklineView.getClass().getMethod("setHistory", List.class).invoke(riskSparklineView, entries); return; } catch (Exception ignored6) {}
            }
        } catch (Exception ignored) {}

        // If nothing worked, keep view visible but do not crash.
    }

    // =============================================================================================
    // ✅ Test Results (top card) - safe load + fallback to latest history
    // =============================================================================================
    @NonNull
    private List<String> readTestsFlexible(@NonNull DataSnapshot testsNode) {
        List<String> out = new ArrayList<>();
        if (!testsNode.exists()) return out;

        Object raw = testsNode.getValue();
        if (raw == null) return out;

        // String
        if (raw instanceof String) {
            String s = ((String) raw).trim();
            if (!s.isEmpty()) out.add(s);
            return out;
        }

        // List
        if (raw instanceof List) {
            List<?> list = (List<?>) raw;
            for (Object o : list) {
                if (o == null) continue;
                String s = String.valueOf(o).trim();
                if (!s.isEmpty() && !"null".equalsIgnoreCase(s)) out.add(s);
            }
            return out;
        }

        // Map ( {0:"CBC",1:"CRP"} )
        if (raw instanceof Map) {
            Map<?, ?> map = (Map<?, ?>) raw;

            // try numeric ordering if keys are indexes
            List<Integer> keys = new ArrayList<>();
            boolean numeric = true;
            for (Object k : map.keySet()) {
                try { keys.add(Integer.parseInt(String.valueOf(k))); }
                catch (Exception e) { numeric = false; break; }
            }

            if (numeric) {
                java.util.Collections.sort(keys);
                for (Integer k : keys) {
                    Object v = map.get(String.valueOf(k));
                    if (v == null) v = map.get(k);
                    if (v == null) continue;
                    String s = String.valueOf(v).trim();
                    if (!s.isEmpty() && !"null".equalsIgnoreCase(s)) out.add(s);
                }
            } else {
                for (Object v : map.values()) {
                    if (v == null) continue;
                    String s = String.valueOf(v).trim();
                    if (!s.isEmpty() && !"null".equalsIgnoreCase(s)) out.add(s);
                }
            }
            return out;
        }

        // fallback
        String s = String.valueOf(raw).trim();
        if (!s.isEmpty() && !"null".equalsIgnoreCase(s)) out.add(s);
        return out;
    }

    private void fetchTestResults(@NonNull String pid, @NonNull String did) {
        if (tvTestResults == null) return;
        tvTestResults.setText("Test Results: Loading...");

        FirebaseDatabase.getInstance()
                .getReference("patients")
                .child(did)
                .child(pid)
                .child("testResults")
                .addListenerForSingleValueEvent(new ValueEventListener() {
                    @Override public void onDataChange(@NonNull DataSnapshot snapshot) {

                        // Prefer structured resultsList
                        List<TestResultRow> rows = new ArrayList<>();
                        DataSnapshot listNode = snapshot.child("resultsList");
                        if (listNode.exists()) {
                            for (DataSnapshot r : listNode.getChildren()) {
                                String testName = r.child("testName").getValue(String.class);
                                String value = r.child("value").getValue(String.class);
                                String unit = r.child("unit").getValue(String.class);
                                String category = r.child("category").getValue(String.class);
                                String alertMessage = r.child("alertMessage").getValue(String.class);
                                String normalRange = r.child("normalRange").getValue(String.class);
                                if (!TextUtils.isEmpty(testName) && !TextUtils.isEmpty(value)) {
                                    rows.add(new TestResultRow(
                                            testName,
                                            value,
                                            unit != null ? unit : "",
                                            category != null ? category : "",
                                            alertMessage != null ? alertMessage : "",
                                            normalRange != null ? normalRange : ""
                                    ));
                                }
                            }
                        } else {
                            // fallback: flat map
                            rows = buildRowsFromMap(snapshot);
                        }

                        if (!rows.isEmpty()) {
                            // show table + hide plain text
                            if (resultsTableAdapter != null && rvTestResultsTable != null) {
                                resultsTableAdapter.setItems(rows);
                                rvTestResultsTable.setVisibility(View.VISIBLE);
                                tvTestResults.setVisibility(View.GONE);
                            } else {
                                tvTestResults.setText(buildPrettyTestBlock(rows));
                            }
                            return;
                        }

                        // fallback: latest from test_history
                        FirebaseDatabase.getInstance()
                                .getReference("test_history")
                                .child(pid)
                                .orderByChild("timestampMs")
                                .limitToLast(1)
                                .addListenerForSingleValueEvent(new ValueEventListener() {
                                    @Override public void onDataChange(@NonNull DataSnapshot snap) {
                                        if (!snap.exists() || !snap.hasChildren()) {
                                            tvTestResults.setText("No test results yet.");
                                            return;
                                        }

                                        for (DataSnapshot child : snap.getChildren()) {
                                            List<TestResultRow> rows = new ArrayList<>();

                                            DataSnapshot listNode = child.child("resultsList");
                                            if (listNode.exists() && listNode.hasChildren()) {
                                                for (DataSnapshot r : listNode.getChildren()) {
                                                    String testName = r.child("testName").getValue(String.class);
                                                    String value = r.child("value").getValue(String.class);
                                                    String unit = r.child("unit").getValue(String.class);
                                                    String category = r.child("category").getValue(String.class);
                                                    String alertMessage = r.child("alertMessage").getValue(String.class);
                                                    String normalRange = r.child("normalRange").getValue(String.class);

                                                    if (!TextUtils.isEmpty(testName) && !TextUtils.isEmpty(value)) {
                                                    rows.add(new TestResultRow(
                                                            testName,
                                                            value,
                                                            unit != null ? unit : "",
                                                            category != null ? category : "",
                                                            alertMessage != null ? alertMessage : "",
                                                            normalRange != null ? normalRange : ""
                                                    ));
                                                    }
                                                }
                                            } else {
                                                rows = buildRowsFromMap(child);
                                            }
                                            tvTestResults.setText(buildPrettyTestBlock(rows));
                                            break;
                                        }
                                    }

                                    @Override public void onCancelled(@NonNull DatabaseError error) {
                                        tvTestResults.setText("Failed to load test results.");
                                    }
                                });
                    }

                    @Override public void onCancelled(@NonNull DatabaseError error) {
                        tvTestResults.setText("Failed to load test results.");
                    }
                });
    }


    private CharSequence buildPrettyTestBlock(@NonNull List<TestResultRow> rows) {
        SpannableStringBuilder sb = new SpannableStringBuilder();
        for (TestResultRow r : rows) {
            int start = sb.length();
            sb.append("• ").append(r.testName).append(": ").append(r.value);
            if (!TextUtils.isEmpty(r.unit)) sb.append(" ").append(r.unit);

            // highlight HIGH/CRITICAL categories
            boolean highlight = "HIGH".equalsIgnoreCase(r.category)
                    || "CRITICAL".equalsIgnoreCase(r.category)
                    || (r.alertMessage != null && r.alertMessage.toLowerCase(Locale.ROOT).contains("critical"));

            if (highlight) {
                sb.setSpan(new StyleSpan(Typeface.BOLD), start, sb.length(), 0);
                sb.setSpan(new ForegroundColorSpan(ContextCompat.getColor(requireContext(), R.color.urgent)), start, sb.length(), 0);
            }

            if (!TextUtils.isEmpty(r.alertMessage)) {
                sb.append("\n   ").append(r.alertMessage);
            }
            sb.append("\n\n");
        }
        return sb.toString().trim().isEmpty() ? "No test results yet." : sb.toString().trim();
    }

    // =============================================================================================
    // ✅ Profile Backfill (keeps your screen consistent even if args missing)
    // =============================================================================================

    private void backfillProfile(@NonNull String pid, @NonNull String did) {
        FirebaseDatabase.getInstance()
                .getReference("patients_all")
                .child(pid)
                .addListenerForSingleValueEvent(new ValueEventListener() {
                    @Override public void onDataChange(@NonNull DataSnapshot snapshot) {
                        if (!snapshot.exists()) return;

                        String name   = getStringFlex(snapshot.child("name"));
                        String gender = getStringFlex(snapshot.child("gender"));
                        int age       = getIntFlex(snapshot.child("age"));

                        String contact = getStringFlex(snapshot.child("contactNumber"));
                        String diag    = getStringFlex(snapshot.child("diagnosis"));
                        String ward    = getStringFlex(snapshot.child("wardRoom"));
                        String photo   = getStringFlex(snapshot.child("photoUrl"));
                        String active  = getStringFlex(snapshot.child("activeCaseId"));

                        if (!TextUtils.isEmpty(name)) patientName = name;
                        if (!TextUtils.isEmpty(gender)) patientGender = gender;
                        if (age > 0) patientAge = age;
                        if (!TextUtils.isEmpty(contact)) contactNumber = contact;
                        if (!TextUtils.isEmpty(diag)) diagnosis = diag;
                        if (!TextUtils.isEmpty(ward)) wardRoom = ward;
                        if (!TextUtils.isEmpty(photo)) photoUrl = photo;
                        if (!TextUtils.isEmpty(active)) activeCaseId = active;

                        if (tvPatientName != null) tvPatientName.setText(patientName);

                        if (tvPatientDetails != null) {
                            String idPart = patientId.isEmpty() ? "N/A" : patientId;
                            String agePart = patientAge > 0 ? (patientAge + "y") : "N/A";
                            String genderPart = patientGender.isEmpty() ? "" : (", " + patientGender);
                            tvPatientDetails.setText(idPart + "  •  " + agePart + genderPart);
                        }

                        if (tvContactNumber != null) tvContactNumber.setText(contactNumber.isEmpty() ? "N/A" : contactNumber);
                        if (tvDiagnosis != null) tvDiagnosis.setText(diagnosis.isEmpty() ? "N/A" : diagnosis);
                        if (tvWardRoom != null) tvWardRoom.setText(wardRoom.isEmpty() ? "N/A" : wardRoom);

                        if (ivPatientAvatar != null && !TextUtils.isEmpty(photoUrl)) bindAvatar(photoUrl);
                    }

                    @Override public void onCancelled(@NonNull DatabaseError error) {}
                });
    }


    /**
     * When launched from alerts, contact may be absent in bundled args and sometimes missing in patients_all.
     * Fetch doctor-scoped patient node to backfill contact/diagnosis/ward safely.
     */
    private void ensureContactFromDoctorNode(@NonNull String pid, @NonNull String did) {
        if (TextUtils.isEmpty(pid) || TextUtils.isEmpty(did)) return;
        if (!TextUtils.isEmpty(contactNumber) && !"N/A".equalsIgnoreCase(contactNumber)) return;

        FirebaseDatabase.getInstance()
                .getReference("patients")
                .child(did)
                .child(pid)
                .addListenerForSingleValueEvent(new ValueEventListener() {
                    @Override public void onDataChange(@NonNull DataSnapshot snapshot) {
                        if (!snapshot.exists()) return;
                        String contact = getStringFlex(snapshot.child("contactNumber"));
                        String diag    = getStringFlex(snapshot.child("diagnosis"));
                        String ward    = getStringFlex(snapshot.child("wardRoom"));

                        if (!TextUtils.isEmpty(contact)) {
                            contactNumber = contact;
                            if (tvContactNumber != null) tvContactNumber.setText(contactNumber);
                        }
                        if (!TextUtils.isEmpty(diag)) {
                            diagnosis = diag;
                            if (tvDiagnosis != null) tvDiagnosis.setText(diagnosis);
                        }
                        if (!TextUtils.isEmpty(ward)) {
                            wardRoom = ward;
                            if (tvWardRoom != null) tvWardRoom.setText(wardRoom);
                        }
                    }

                    @Override public void onCancelled(@NonNull DatabaseError error) {}
                });
    }


    // =============================================================================================
    // ✅ Avatar binding (base64 or placeholder)
    // =============================================================================================

    private void bindAvatar(@Nullable String pUrl) {
        if (ivPatientAvatar == null) return;

        if (TextUtils.isEmpty(pUrl)) {
            ivPatientAvatar.setImageResource(R.drawable.ic_person_placeholder);
            return;
        }

        String data = pUrl;

        // strip data: prefix if present
        if (data.contains(",")) {
            String possiblePrefix = data.substring(0, data.indexOf(','));
            if (possiblePrefix.startsWith("data:")) {
                data = data.substring(data.indexOf(',') + 1);
            }
        }

        // URL? (If you already use Glide elsewhere, you can swap. Here we keep safe-no-deps)
        if (data.startsWith("http://") || data.startsWith("https://")) {
            // no Glide imported here; keep placeholder
            ivPatientAvatar.setImageResource(R.drawable.ic_person_placeholder);
            return;
        }

        try {
            byte[] decoded = Base64.decode(data, Base64.DEFAULT);
            Bitmap bmp = BitmapFactory.decodeByteArray(decoded, 0, decoded.length);
            if (bmp != null) {
                ivPatientAvatar.setImageBitmap(bmp);
                return;
            }
        } catch (Exception ignored) {}

        ivPatientAvatar.setImageResource(R.drawable.ic_person_placeholder);
    }

    // =============================================================================================
    // ✅ Discharge (locks workflow + closes case)
    // =============================================================================================

    private void dischargePatient(@NonNull String pid, @NonNull String did, @NonNull String pName) {
        if (TextUtils.isEmpty(pid) || TextUtils.isEmpty(did)) return;

        new AlertDialog.Builder(requireContext(), R.style.CustomDialogTheme)
                .setTitle("Discharge patient?")
                .setMessage("This will close the case and lock actions for this patient.")
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Discharge", (dialog, which) -> {
                    long now = System.currentTimeMillis();

                    Map<String, Object> updates = new HashMap<>();
                    updates.put("patients/" + did + "/" + pid + "/discharged", true);
                    updates.put("patients_all/" + pid + "/discharged", true);
                    updates.put("patients/" + did + "/" + pid + "/status", "Discharged");
                    updates.put("patients_all/" + pid + "/status", "Discharged");

                    if (!TextUtils.isEmpty(activeCaseId)) {
                        updates.put("cases/" + pid + "/" + activeCaseId + "/status", "CLOSED");
                        updates.put("cases/" + pid + "/" + activeCaseId + "/closedAt", now);
                    }

                    Map<String, Object> audit = new HashMap<>();
                    audit.put("type", "PATIENT_DISCHARGED");
                    audit.put("timestamp", now);
                    audit.put("doctorId", did);
                    audit.put("note", "Patient discharged by doctor.");

                    updates.put("audit/" + pid + "/" + now, audit);

                    FirebaseDatabase.getInstance().getReference().updateChildren(updates)
                            .addOnSuccessListener(v -> Toast.makeText(requireContext(), "Discharged", Toast.LENGTH_SHORT).show())
                            .addOnFailureListener(e -> Toast.makeText(requireContext(), "Failed: " + e.getMessage(), Toast.LENGTH_LONG).show());
                })
                .show();
    }

    // =============================================================================================
    // ✅ Test History Models + Adapter (user-friendly expandable list)
    // =============================================================================================

    private class ResultsTableAdapter extends RecyclerView.Adapter<ResultsTableAdapter.VH> {
        private final List<TestResultRow> items = new ArrayList<>();

        void setItems(@NonNull List<TestResultRow> rows) {
            items.clear();
            items.addAll(rows);
            notifyDataSetChanged();
        }

        @NonNull @Override public VH onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            View v = LayoutInflater.from(parent.getContext()).inflate(R.layout.item_result_row_detailed, parent, false);
            return new VH(v);
        }

        @Override public void onBindViewHolder(@NonNull VH holder, int position) {
            holder.bind(items.get(position));
        }

        @Override public int getItemCount() { return items.size(); }

        class VH extends RecyclerView.ViewHolder {
            final TextView name, val, unit, range, comment;
            VH(@NonNull View itemView) {
                super(itemView);
                name = itemView.findViewById(R.id.tvResultName);
                val = itemView.findViewById(R.id.tvResultValue);
                unit = itemView.findViewById(R.id.tvResultUnit);
                range = itemView.findViewById(R.id.tvResultRange);
                comment = itemView.findViewById(R.id.tvResultComment);
            }
            void bind(@NonNull TestResultRow row) {
                name.setText(row.testName);
                val.setText(row.value);
                unit.setText(TextUtils.isEmpty(row.unit) ? "" : row.unit);
                range.setText(TextUtils.isEmpty(row.normalRange) ? "" : row.normalRange);

                val.setTextColor(ContextCompat.getColor(itemView.getContext(), R.color.white));
                val.setTypeface(Typeface.DEFAULT);
                if ("CRITICAL".equalsIgnoreCase(row.category)) {
                    val.setTextColor(ContextCompat.getColor(itemView.getContext(), R.color.urgent));
                    val.setTypeface(Typeface.DEFAULT_BOLD);
                } else if ("HIGH".equalsIgnoreCase(row.category)) {
                    val.setTextColor(ContextCompat.getColor(itemView.getContext(), R.color.warning_yellow));
                }

                if (!TextUtils.isEmpty(row.alertMessage)) {
                    comment.setVisibility(View.VISIBLE);
                    comment.setText(row.alertMessage);
                } else {
                    comment.setVisibility(View.GONE);
                }
            }
        }
    }

    private static class TestHistoryEntry {
        final String id;            // notificationId
        final long timestampMs;
        final String timestampRaw;
        final String source;
        final List<TestResultRow> results;

        TestHistoryEntry(String id, long timestampMs, String timestampRaw, String source, List<TestResultRow> results) {
            this.id = id;
            this.timestampMs = timestampMs;
            this.timestampRaw = timestampRaw;
            this.source = source;
            this.results = results != null ? results : new ArrayList<>();
        }
    }

    private static class TestResultRow {
        final String testName;
        final String value;
        final String unit;
        final String category;
        final String alertMessage;
        final String normalRange;

        TestResultRow(String testName, String value, String unit, String category, String alertMessage) {
            this(testName, value, unit, category, alertMessage, "");
        }

        TestResultRow(String testName, String value, String unit, String category, String alertMessage, String normalRange) {
            this.testName = testName;
            this.value = value;
            this.unit = unit;
            this.category = category;
            this.alertMessage = alertMessage;
            this.normalRange = normalRange;
        }
    }

    private class TestHistoryAdapter extends RecyclerView.Adapter<TestHistoryAdapter.VH> {

        private final List<TestHistoryEntry> items;
        private final Set<String> expanded = new HashSet<>();

        TestHistoryAdapter(List<TestHistoryEntry> items) {
            this.items = items != null ? items : new ArrayList<>();
        }

        @NonNull
        @Override
        public VH onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            View item = LayoutInflater.from(parent.getContext())
                    .inflate(R.layout.item_test_history_entry, parent, false);
            return new VH(item);
        }

        @Override
        public void onBindViewHolder(@NonNull VH holder, int position) {
            holder.bind(items.get(position));
        }

        @Override
        public int getItemCount() {
            return items.size();
        }

        class VH extends RecyclerView.ViewHolder {
            final TextView tvHeader;
            final TextView tvSource;
            final TextView tvRaw;
            final TextView tvSummary;
            final LinearLayout detailsContainer;
            final MaterialButton btnToggle;

            VH(@NonNull View itemView) {
                super(itemView);
                tvHeader = itemView.findViewById(R.id.tv_history_header);
                tvSource = itemView.findViewById(R.id.tv_history_source);
                tvRaw = itemView.findViewById(R.id.tv_history_raw);
                tvSummary = itemView.findViewById(R.id.tv_history_summary);
                detailsContainer = itemView.findViewById(R.id.ll_history_details);
                btnToggle = itemView.findViewById(R.id.btn_history_toggle);
            }

            void bind(@NonNull TestHistoryEntry entry) {
                String when = formatHistoryTime(entry.timestampMs);
                tvHeader.setText(when);
                tvSource.setText(TextUtils.isEmpty(entry.source) ? "Lab report" : entry.source);
                tvRaw.setText(!TextUtils.isEmpty(entry.timestampRaw) ? entry.timestampRaw : "Recorded on " + when);
                tvSummary.setText(buildSummaryLine(entry.results));

                boolean isExpanded = expanded.contains(entry.id);
                detailsContainer.setVisibility(isExpanded ? View.VISIBLE : View.GONE);
                btnToggle.setText(isExpanded ? "Hide details" : "View details");
                if (isExpanded) {
                    populateDetailRows(detailsContainer, entry.results);
                }

                View.OnClickListener toggle = v -> {
                    int pos = getBindingAdapterPosition();
                    if (pos == RecyclerView.NO_POSITION) return;
                    if (expanded.contains(entry.id)) expanded.remove(entry.id);
                    else expanded.add(entry.id);
                    notifyItemChanged(pos);
                };

                btnToggle.setOnClickListener(toggle);
                itemView.setOnClickListener(toggle);
            }
        }

        private String buildSummaryLine(List<TestResultRow> rows) {
            if (rows == null || rows.isEmpty()) return "No results";
            StringBuilder sb = new StringBuilder();
            int n = Math.min(2, rows.size());
            for (int i = 0; i < n; i++) {
                TestResultRow r = rows.get(i);
                if (i > 0) sb.append("  •  ");
                sb.append(r.testName).append(": ").append(r.value);
                if (!TextUtils.isEmpty(r.unit)) sb.append(" ").append(r.unit);
            }
            if (rows.size() > 2) sb.append("  +").append(rows.size() - 2).append(" more tests");
            return sb.toString();
        }

        private void populateDetailRows(@NonNull LinearLayout container, List<TestResultRow> rows) {
            container.removeAllViews();
            if (rows == null || rows.isEmpty()) return;

            Context ctx = container.getContext();
            LayoutInflater inf = LayoutInflater.from(ctx);
            for (TestResultRow row : rows) {
                if (row == null) continue;

                View item = inf.inflate(R.layout.item_result_row_detailed, container, false);
                TextView name = item.findViewById(R.id.tvResultName);
                TextView val = item.findViewById(R.id.tvResultValue);
                TextView unit = item.findViewById(R.id.tvResultUnit);
                TextView range = item.findViewById(R.id.tvResultRange);
                TextView comment = item.findViewById(R.id.tvResultComment);

                name.setText(row.testName);
                val.setText(row.value);
                unit.setText(TextUtils.isEmpty(row.unit) ? "" : row.unit);
                range.setText(TextUtils.isEmpty(row.normalRange) ? "" : row.normalRange);

                boolean critical = isCritical(row);
                if (critical) {
                    val.setTextColor(ContextCompat.getColor(ctx, R.color.urgent));
                    val.setTypeface(Typeface.DEFAULT_BOLD);
                } else if ("HIGH".equalsIgnoreCase(row.category)) {
                    val.setTextColor(ContextCompat.getColor(ctx, R.color.warning_yellow));
                }

                if (!TextUtils.isEmpty(row.alertMessage)) {
                    comment.setVisibility(View.VISIBLE);
                    comment.setText(row.alertMessage);
                } else {
                    comment.setVisibility(View.GONE);
                }

                container.addView(item);
            }
        }

        private boolean isCritical(@NonNull TestResultRow row) {
            if ("HIGH".equalsIgnoreCase(row.category) || "CRITICAL".equalsIgnoreCase(row.category)) return true;
            return !TextUtils.isEmpty(row.alertMessage) && row.alertMessage.toLowerCase(Locale.ROOT).contains("critical");
        }
    }

    /**
     * Builds structured rows from legacy "results" + "units" + flags maps when resultsList is absent.
     */
    private List<TestResultRow> buildRowsFromMap(@NonNull DataSnapshot node) {
        List<TestResultRow> rows = new ArrayList<>();

        DataSnapshot resultsNode = node.child("results");
        if (!resultsNode.exists()) return rows;

        Map<String, Boolean> critical = new HashMap<>();
        Map<String, Boolean> warning = new HashMap<>();
        DataSnapshot critNode = node.child("criticalFlags");
        DataSnapshot warnNode = node.child("warningFlags");
        for (DataSnapshot c : critNode.getChildren()) {
            Boolean v = c.getValue(Boolean.class);
            if (v != null && v) critical.put(c.getKey(), true);
        }
        for (DataSnapshot w : warnNode.getChildren()) {
            Boolean v = w.getValue(Boolean.class);
            if (v != null && v) warning.put(w.getKey(), true);
        }

        for (DataSnapshot r : resultsNode.getChildren()) {
            String testName = r.getKey();
            String value = r.getValue(String.class);
            if (TextUtils.isEmpty(testName) || TextUtils.isEmpty(value)) continue;

            String unit = node.child("units").child(testName).getValue(String.class);
            String normalRange = node.child("normalRanges").child(testName).getValue(String.class);
            String category = "";
            if (critical.containsKey(testName)) category = "CRITICAL";
            else if (warning.containsKey(testName)) category = "HIGH";

            rows.add(new TestResultRow(
                    testName,
                    value,
                    unit != null ? unit : "",
                    category,
                    "",
                    normalRange != null ? normalRange : ""
            ));
        }
        return rows;
    }

    private void fetchIntakeSummary() {
    }
    
    private String formatHistoryTime(long tsMs) {
        java.util.Calendar cal = java.util.Calendar.getInstance();
        cal.setTimeInMillis(tsMs);
        java.util.Calendar now = java.util.Calendar.getInstance();

        java.text.SimpleDateFormat timeFmt = new java.text.SimpleDateFormat("h:mm a", Locale.getDefault());
        java.text.SimpleDateFormat dateFmt = new java.text.SimpleDateFormat("MMM dd", Locale.getDefault());

        String time = timeFmt.format(cal.getTime());
        String date;

        if (cal.get(java.util.Calendar.YEAR) == now.get(java.util.Calendar.YEAR) &&
                cal.get(java.util.Calendar.DAY_OF_YEAR) == now.get(java.util.Calendar.DAY_OF_YEAR)) {
            date = "Today";
        } else if (cal.get(java.util.Calendar.YEAR) == now.get(java.util.Calendar.YEAR) &&
                cal.get(java.util.Calendar.DAY_OF_YEAR) == now.get(java.util.Calendar.DAY_OF_YEAR) - 1) {
            date = "Yesterday";
        } else {
            date = dateFmt.format(cal.getTime());
        }

        return date + " • " + time;
    }

    // =============================================================================================
    // Small helpers
    // =============================================================================================

    private void setTextIfAny(@Nullable TextInputEditText edit, @Nullable String val) {
        if (edit != null && !TextUtils.isEmpty(val)) edit.setText(val);
    }

    private String text(@Nullable TextInputEditText e) {
        return (e == null || e.getText() == null) ? "" : e.getText().toString().trim();
    }

    @NonNull
    private static String safeStr(@Nullable String s) { return s == null ? "" : s; }

    private int dp(int v) {
        float d = requireContext().getResources().getDisplayMetrics().density;
        return Math.round(v * d);
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();

        if (predictedAlertRef != null && predictedAlertListener != null) {
            try { predictedAlertRef.removeEventListener(predictedAlertListener); } catch (Exception ignored) {}
        }

        stopLabOrdersListener();
        stopTestHistoryListener();
        stopDischargeListener();
    }

}
