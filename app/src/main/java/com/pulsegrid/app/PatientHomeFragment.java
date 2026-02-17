package com.pulsegrid.app;

import android.content.Intent;
import android.os.Bundle;
import android.text.TextUtils;
import android.view.LayoutInflater;
import android.app.Activity;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;

import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;
import android.widget.LinearLayout;
import android.widget.Toast;
import android.content.SharedPreferences;
import android.os.Vibrator;
import android.os.VibrationEffect;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.card.MaterialCardView;
import com.google.android.material.bottomsheet.BottomSheetDialog;
import androidx.appcompat.app.AlertDialog;

import com.google.firebase.database.DataSnapshot;
import com.google.firebase.database.DatabaseError;
import com.google.firebase.database.DatabaseReference;
import com.google.firebase.database.FirebaseDatabase;
import com.google.firebase.database.ValueEventListener;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Locale;
import java.text.NumberFormat;

import com.pulsegrid.app.TranslationManager;
import com.pulsegrid.app.PatientLabHistoryAdapter;
public class PatientHomeFragment extends Fragment {

    private static final String ARG_PATIENT = "arg_patient";
    private static final String ARG_DOCTOR = "arg_doctor";
    private ActivityResultLauncher<Intent> paymentLauncher;

    private String patientId;
    private String doctorId;

    private RecyclerView rvLatest;
    private TextView tvRiskLevel;
    private TextView tvRiskSummary;
    private TextView tvPrecautions;
    private View emptyLatestContainer;
    private TextView tvEmptyLatest;
    private MaterialButton btnOpenAssistant;
    private LinearLayout planContainer;
    private TextView tvLatestHeader;
    private TextView tvLatestValues;
    private MaterialCardView cardDoctorAssignment;
    private TextView tvAssignedDoctor;
    private TextView tvPendingAmount;
    private MaterialButton btnPayNow;
    private String pendingInvoiceId = "";
    private long pendingAmountPaise = 0L;
    private com.pulsegrid.app.patient.TodayPlanStore planStore;
    private final Map<String, String> latestResults = new HashMap<>();
    private RecyclerView rvLabHistory;
    private View historyEmpty;
    private PatientLabHistoryAdapter historyAdapter;
    private ValueEventListener historyListener;
    private TextView tvLangSwitch;
    private String currentLang;
    private SharedPreferences prefs;
    private SharedPreferences.OnSharedPreferenceChangeListener langListener;
    private TranslationManager.LangListener tmLangListener;

    private PatientLatestAdapter latestAdapter;
    private ValueEventListener latestListener;
    private ValueEventListener riskListener;
    private ValueEventListener assignmentListener;
    private ValueEventListener invoiceListener;
    private String currentRisk;
    private boolean hasRecentLabs = false;
    private boolean pendingPromptShown = false;

    public static PatientHomeFragment newInstance(String patientId, String doctorId) {
        PatientHomeFragment fragment = new PatientHomeFragment();
        Bundle args = new Bundle();
        args.putString(ARG_PATIENT, patientId);
        args.putString(ARG_DOCTOR, doctorId);
        fragment.setArguments(args);
        return fragment;
    }

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle savedInstanceState) {
        return inflater.inflate(R.layout.fragment_patient_home, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        patientId = getArguments() != null ? getArguments().getString(ARG_PATIENT, "") : "";
        doctorId = getArguments() != null ? getArguments().getString(ARG_DOCTOR, "") : "";
        currentLang = TranslationManager.currentLang(requireContext());

        rvLatest = null;
        tvRiskLevel = view.findViewById(R.id.tvRiskLevelHome);
        tvRiskSummary = view.findViewById(R.id.tvRiskSummaryHome);
        tvPrecautions = view.findViewById(R.id.tvPrecautionsHome);
        emptyLatestContainer = null;
        tvEmptyLatest = null;
        tvLatestHeader = view.findViewById(R.id.tvLatestHeader);
        tvLatestValues = view.findViewById(R.id.tvLatestValues);
        btnOpenAssistant = view.findViewById(R.id.btnOpenAssistantHome);
        planContainer = view.findViewById(R.id.planContainer);
        tvLangSwitch = view.findViewById(R.id.tvLangSwitchHome);
        cardDoctorAssignment = view.findViewById(R.id.cardDoctorAssignment);
        tvAssignedDoctor = view.findViewById(R.id.tvAssignedDoctor);
        tvPendingAmount = view.findViewById(R.id.tvPendingAmount);
        btnPayNow = view.findViewById(R.id.btnPayNow);
        rvLabHistory = view.findViewById(R.id.rvLabHistory);
        historyEmpty = view.findViewById(R.id.historyEmpty);

        latestAdapter = new PatientLatestAdapter();
        historyAdapter = new PatientLabHistoryAdapter();
        if (rvLabHistory != null) {
            rvLabHistory.setLayoutManager(new LinearLayoutManager(getContext()));
            rvLabHistory.setAdapter(historyAdapter);
        }
        planStore = new com.pulsegrid.app.patient.TodayPlanStore(requireContext());
        if (btnOpenAssistant != null) {
            btnOpenAssistant.setOnClickListener(v -> {
                try { v.performHapticFeedback(android.view.HapticFeedbackConstants.VIRTUAL_KEY); } catch (Throwable ignored) {}
                pulseOnce(v);
                PatientOfflineChatBottomSheet.show(
                        getParentFragmentManager(),
                        patientId,
                        doctorId,
                        "",
                        "LOW",
                        new ArrayList<>(),
                        new HashMap<>()
                );
            });
        }
        if (btnPayNow != null) {
            btnPayNow.setOnClickListener(v -> showPaySheet());
        }

        fetchLatest();
        fetchRisk();
        observeAssignment();
        fetchPendingInvoice(); // ensure prompt even before assignment change events
        renderTodayPlan(); // initial (hidden until data arrives)
        setupLanguageSwitcher();
        TranslationManager.apply(view, requireContext());
        fetchHistory();

        // ensure the payment card is shown even before doctor assignment arrives
        if (cardDoctorAssignment != null) cardDoctorAssignment.setVisibility(View.VISIBLE);
    }
    private void initPaymentLauncher() {
        paymentLauncher = registerForActivityResult(
                new ActivityResultContracts.StartActivityForResult(),
                result -> {
                    if (!isAdded()) return;

                    // User backed out / no data
                    if (result.getResultCode() != Activity.RESULT_OK || result.getData() == null) {
                        showPaymentResultSheet("CANCELLED", "Payment cancelled", null, null, null);
                        return;
                    }

                    Intent data = result.getData();
                    String status = data.getStringExtra(PaymentProxyActivity.EXTRA_RESULT_STATUS);
                    String message = data.getStringExtra(PaymentProxyActivity.EXTRA_RESULT_MESSAGE);
                    String orderId = data.getStringExtra(PaymentProxyActivity.EXTRA_RZP_ORDER_ID);
                    String paymentId = data.getStringExtra(PaymentProxyActivity.EXTRA_RZP_PAYMENT_ID);
                    String signature = data.getStringExtra(PaymentProxyActivity.EXTRA_RZP_SIGNATURE);

                    if (TextUtils.isEmpty(status)) status = "FAILED";
                    if (TextUtils.isEmpty(message)) {
                        message = "PAID".equalsIgnoreCase(status) ? "Payment successful" :
                                ("CANCELLED".equalsIgnoreCase(status) ? "Payment cancelled" : "Payment failed");
                    }

                    showPaymentResultSheet(status, message, orderId, paymentId, signature);

                    // ✅ No manual refresh needed — your invoices listener updates automatically
                }
        );
    }
    private void showPaymentResultSheet(String status, String message,
                                        @Nullable String orderId,
                                        @Nullable String paymentId,
                                        @Nullable String signature) {

        if (!isAdded()) return;

        BottomSheetDialog dialog = new BottomSheetDialog(requireContext(), R.style.BottomSheetTheme);
        View sheet = LayoutInflater.from(requireContext()).inflate(R.layout.dialog_simple_result, null);
        dialog.setContentView(sheet);

        TextView tvTitle = sheet.findViewById(R.id.tvResultTitle);
        TextView tvMsg = sheet.findViewById(R.id.tvResultMsg);
        TextView tvTxn = sheet.findViewById(R.id.tvResultTxn);
        View btnOk = sheet.findViewById(R.id.btnResultOk);

        boolean paid = "PAID".equalsIgnoreCase(status);
        boolean cancelled = "CANCELLED".equalsIgnoreCase(status);

        if (tvTitle != null) {
            tvTitle.setText(paid ? "Payment Successful ✅" : (cancelled ? "Payment Cancelled" : "Payment Failed ❌"));
        }
        if (tvMsg != null) tvMsg.setText(message);

        // Real-world: PaymentId is the most useful transaction reference
        String txn = !TextUtils.isEmpty(paymentId) ? paymentId :
                (!TextUtils.isEmpty(orderId) ? orderId : "—");
        if (tvTxn != null) tvTxn.setText("Transaction ID: " + txn);

        if (btnOk != null) btnOk.setOnClickListener(v -> dialog.dismiss());

        dialog.show();
    }

    private void renderTodayPlan() {
        if (planContainer == null) return;
        // Show only when we have a risk assessment or some recent labs to ground the plan
        if (TextUtils.isEmpty(currentRisk) && !hasRecentLabs) {
            planContainer.setVisibility(View.GONE);
            return;
        }
        planContainer.setVisibility(View.VISIBLE);
        planContainer.removeAllViews();
        String risk = !TextUtils.isEmpty(currentRisk) ? currentRisk : "LOW";
        com.pulsegrid.app.patient.TodayPlanEngine.Plan plan =
                new com.pulsegrid.app.patient.TodayPlanEngine().generate(risk, latestResults);
        addCaption();
        addSection(translate("Today's plan"), translateList(plan.actions), true);
        addSection(translate("When to contact doctor"), translateList(plan.triggers), false);
    }

    private void addCaption() {
        android.content.Context ctx = requireContext();
        TextView cap = new TextView(ctx);
        cap.setText(translate(hasRecentLabs ? "Tailored from your latest labs and risk status." : "Based on your current risk status."));
        cap.setTextColor(ContextCompat.getColor(ctx, R.color.gray_light));
        cap.setTextSize(12f);
        cap.setPadding(0, 0, 0, dp(6));
        planContainer.addView(cap);
    }

    private void addSection(String title, java.util.List<String> items, boolean checklist) {
        android.content.Context ctx = requireContext();
        TextView header = new TextView(ctx);
        header.setText(title);
        header.setTextColor(ContextCompat.getColor(ctx, R.color.white));
        header.setTextSize(14f);
        header.setPadding(0, dp(6), 0, dp(4));
        planContainer.addView(header);
        for (int i = 0; i < items.size(); i++) {
            final int idx = i;
            View row = LayoutInflater.from(ctx).inflate(R.layout.item_today_plan, planContainer, false);
            TextView tv = row.findViewById(R.id.tvPlanText);
            View check = row.findViewById(R.id.ivCheck);
            tv.setText(items.get(i));
            if (checklist) {
                boolean checked = planStore.isChecked(patientId, idx);
                check.setVisibility(checked ? View.VISIBLE : View.INVISIBLE);
                row.setOnClickListener(v -> {
                    boolean newVal = !planStore.isChecked(patientId, idx);
                    planStore.setChecked(patientId, idx, newVal);
                    check.setVisibility(newVal ? View.VISIBLE : View.INVISIBLE);
                    v.animate().alpha(newVal ? 0.6f : 1f).setDuration(180).start();
                });
            } else {
                check.setVisibility(View.GONE);
            }
            planContainer.addView(row);
        }
    }

    private void setupLanguageSwitcher() {
        if (tvLangSwitch == null) return;
        updateLangLabel();
        tvLangSwitch.setOnClickListener(v -> {
            cycleLang();
            v.animate().scaleX(1.05f).scaleY(1.05f).setDuration(100)
                    .withEndAction(() -> v.animate().scaleX(1f).scaleY(1f).setDuration(120).start())
                    .start();
        });
    }

    private void cycleLang() {
        String[] langs = TranslationManager.SUPPORTED;
        int idx = java.util.Arrays.asList(langs).indexOf(currentLang);
        idx = (idx + 1) % langs.length;
        currentLang = langs[idx];
        TranslationManager.setLang(requireContext(), currentLang);
        updateLangLabel();
        applyTranslations();
    }

    private void updateLangLabel() {
        if (tvLangSwitch != null) {
            tvLangSwitch.setText("Language: " + TranslationManager.displayName(currentLang));
        }
    }

    private void applyTranslations() {
        updateLangLabel();
        if (tvEmptyLatest != null)
            tvEmptyLatest.setText(TranslationManager.t(requireContext(), "No Lab History yet. Your reports will appear here once submitted."));
        // Precaution body already personalized; leave text content.
        renderTodayPlan();
        if (getView() != null) {
            TranslationManager.apply(getView(), requireContext());
        }
    }

    private List<String> translateList(List<String> items) {
        List<String> out = new ArrayList<>();
        if (items == null) return out;
        for (String s : items) out.add(TranslationManager.translateWithContext(requireContext(), s));
        return out;
    }

    private String translate(String text) {
        return TranslationManager.t(requireContext(), text);
    }

    private int dp(int v) {
        float d = getResources().getDisplayMetrics().density;
        return (int) (v * d);
    }

    private void fetchLatest() {
        if (TextUtils.isEmpty(patientId)) return;
        DatabaseReference ref = FirebaseDatabase.getInstance()
                .getReference("lab_latest")
                .child(patientId);

        latestListener = new ValueEventListener() {
            @Override
            public void onDataChange(@NonNull DataSnapshot snapshot) {
                List<PatientLabEntry> list = new ArrayList<>();
                for (DataSnapshot catSnap : snapshot.getChildren()) {
                    PatientLabEntry entry = new PatientLabEntry();
                    entry.category = catSnap.getKey();
                    entry.timestamp = catSnap.child("timestamp").getValue(String.class);
                    Long tsMs = catSnap.child("timestampMs").getValue(Long.class);
                    entry.timestampMs = tsMs != null ? tsMs : 0L;
                    entry.doctorId = catSnap.child("doctorId").getValue(String.class);
                    entry.labTechnicianId = catSnap.child("labTechnicianId").getValue(String.class);

                    DataSnapshot resultsSnap = catSnap.child("results");
                    if (resultsSnap.exists()) {
                        for (DataSnapshot rs : resultsSnap.getChildren()) {
                            Object raw = rs.getValue();
                            if (raw != null) entry.results.put(rs.getKey(), raw.toString());
                        }
                    }
                    DataSnapshot listSnap = catSnap.child("resultsList");
                    if (listSnap.exists()) {
                        entry.resultsList.clear();
                        for (DataSnapshot rs : listSnap.getChildren()) {
                            Map<String, Object> m = new HashMap<>();
                            for (DataSnapshot f : rs.getChildren()) {
                                m.put(f.getKey(), f.getValue());
                            }
                            entry.resultsList.add(m);
                            // also hydrate results/units maps for backwards adapters
                            String tn = rs.child("testName").getValue(String.class);
                            String val = rs.child("value").getValue(String.class);
                            String unit = rs.child("unit").getValue(String.class);
                            if (!TextUtils.isEmpty(tn) && val != null) entry.results.put(tn, val);
                            if (!TextUtils.isEmpty(tn) && unit != null) entry.units.put(tn, unit);
                        }
                    }
                    DataSnapshot unitsSnap = catSnap.child("units");
                    if (unitsSnap.exists()) {
                        for (DataSnapshot us : unitsSnap.getChildren()) {
                            Object raw = us.getValue();
                            if (raw != null) entry.units.put(us.getKey(), raw.toString());
                        }
                    }
                    DataSnapshot flagsSnap = catSnap.child("criticalFlags");
                    if (flagsSnap.exists()) {
                        for (DataSnapshot fs : flagsSnap.getChildren()) {
                            Boolean val = fs.getValue(Boolean.class);
                            if (val != null) entry.criticalFlags.put(fs.getKey(), val);
                        }
                    }
                    if (!entry.results.isEmpty()) list.add(entry);
                }
                Collections.sort(list, Comparator.comparingLong(e -> -e.timestampMs));
                // Show only the most recent entry inside summary card
                if (!list.isEmpty()) {
                    PatientLabEntry top = list.get(0);
                    bindLatestSummary(top);
                    latestAdapter.setEntries(Collections.singletonList(top));
                } else {
                    bindLatestSummary(null);
                    latestAdapter.setEntries(new ArrayList<>());
                }
                hasRecentLabs = !list.isEmpty();
                latestResults.clear();
                if (!list.isEmpty() && list.get(0) != null && list.get(0).results != null) {
                    for (Map.Entry<String, ?> e : list.get(0).results.entrySet()) {
                        if (e.getKey() != null && e.getValue() != null) {
                            latestResults.put(e.getKey(), e.getValue().toString());
                        }
                    }
                }
                if (emptyLatestContainer != null) {
                    boolean showEmpty = list.isEmpty();
                    emptyLatestContainer.setVisibility(showEmpty ? View.VISIBLE : View.GONE);
                }
                renderTodayPlan();
            }

            @Override
            public void onCancelled(@NonNull DatabaseError error) {
            }
        };

        ref.addValueEventListener(latestListener);
    }

    private void bindLatestSummary(@Nullable PatientLabEntry entry) {
        if (tvLatestHeader == null || tvLatestValues == null) return;
        if (entry == null) {
            tvLatestHeader.setVisibility(View.GONE);
            tvLatestValues.setVisibility(View.GONE);
            return;
        }
        tvLatestHeader.setVisibility(View.VISIBLE);
        tvLatestValues.setVisibility(View.VISIBLE);

        StringBuilder sb = new StringBuilder();
        sb.append(entry.category != null ? entry.category : "Latest report");
        if (!TextUtils.isEmpty(entry.timestamp)) {
            sb.append(" • ").append(entry.timestamp);
        }
        sb.append("\n");
        if (entry.resultsList != null && !entry.resultsList.isEmpty()) {
            int shown = 0;
            for (Map<String, Object> m : entry.resultsList) {
                String n = m.get("testName") != null ? m.get("testName").toString() : "";
                String v = m.get("value") != null ? m.get("value").toString() : "";
                String u = m.get("unit") != null ? m.get("unit").toString() : "";
                if (!TextUtils.isEmpty(n) && !TextUtils.isEmpty(v)) {
                    sb.append("• ").append(n).append(": ").append(v);
                    if (!TextUtils.isEmpty(u)) sb.append(" ").append(u);
                    sb.append("\n");
                    if (++shown >= 4) break; // keep compact
                }
            }
            if (entry.resultsList.size() > shown) {
                sb.append("+").append(entry.resultsList.size() - shown).append(" more");
            }
        } else if (entry.results != null && !entry.results.isEmpty()) {
            int shown = 0;
            for (Map.Entry<String, ?> e : entry.results.entrySet()) {
                if (shown >= 4) break;
                sb.append("• ").append(e.getKey()).append(": ").append(e.getValue()).append("\n");
                shown++;
            }
            if (entry.results.size() > shown) {
                sb.append("+").append(entry.results.size() - shown).append(" more");
            }
        } else {
            sb.append("No values provided.");
        }
        tvLatestHeader.setText("Latest Report");
        tvLatestValues.setText(sb.toString().trim());
    }

    private void fetchRisk() {
        if (TextUtils.isEmpty(patientId) || TextUtils.isEmpty(doctorId)) return;
        DatabaseReference ref = FirebaseDatabase.getInstance()
                .getReference("predictedAlerts")
                .child(doctorId)
                .child(patientId);

        riskListener = new ValueEventListener() {
            @Override
            public void onDataChange(@NonNull DataSnapshot snapshot) {
                PredictedAlertRepository.PredictedAlert alert = PredictedAlertRepository.fromSnapshot(snapshot);
                bindRisk(alert);
            }

            @Override
            public void onCancelled(@NonNull DatabaseError error) {
            }
        };
        ref.addValueEventListener(riskListener);
    }

    private void observeAssignment() {
        if (TextUtils.isEmpty(patientId)) return;
        DatabaseReference ref = FirebaseDatabase.getInstance().getReference("patients_all").child(patientId);
        if (assignmentListener != null) ref.removeEventListener(assignmentListener);
        assignmentListener = new ValueEventListener() {
            @Override
            public void onDataChange(@NonNull DataSnapshot snapshot) {
                String docId = snapshot.child("doctorId").getValue(String.class);
                doctorId = docId == null ? "" : docId;
                if (tvAssignedDoctor != null) {
                    tvAssignedDoctor.setText(TextUtils.isEmpty(doctorId) ? "Doctor: To be assigned" : "Doctor: " + doctorId);
                }
                if (cardDoctorAssignment != null) cardDoctorAssignment.setVisibility(View.VISIBLE);
                fetchPendingInvoice(); // refresh when doctor assignment changes
            }

            @Override
            public void onCancelled(@NonNull DatabaseError error) { }
        };
        ref.addValueEventListener(assignmentListener);
    }

    private void fetchPendingInvoice() {
        if (TextUtils.isEmpty(patientId)) return;
        DatabaseReference invRef = FirebaseDatabase.getInstance().getReference("invoices").child(patientId);
        if (invoiceListener != null) invRef.removeEventListener(invoiceListener);
        invoiceListener = new ValueEventListener() {
            @Override
            public void onDataChange(@NonNull DataSnapshot snapshot) {
                DataSnapshot latest = null;
                for (DataSnapshot child : snapshot.getChildren()) {
                    String status = child.child("status").getValue(String.class);
                    if (!"PENDING".equalsIgnoreCase(status)) continue;
                    if (latest == null) latest = child;
                    else {
                        Long a = latest.child("createdAt").getValue(Long.class);
                        Long b = child.child("createdAt").getValue(Long.class);
                        if (b != null && (a == null || b > a)) latest = child;
                    }
                }
                if (latest == null) {
                    pendingInvoiceId = "";
                    pendingAmountPaise = 0L;
                    pendingPromptShown = false;
                    if (tvPendingAmount != null) tvPendingAmount.setText("No pending invoice");
                    if (btnPayNow != null) {
                        btnPayNow.setEnabled(false);
                        btnPayNow.setVisibility(View.GONE);
                    }
                    return;
                }
                pendingInvoiceId = latest.getKey();
                Long amt = latest.child("amountPaise").getValue(Long.class);
                pendingAmountPaise = amt == null ? 0L : amt;
                if (tvPendingAmount != null) {
                    tvPendingAmount.setText("Pending: " + formatCurrency(pendingAmountPaise));
                }
                if (btnPayNow != null) {
                    btnPayNow.setVisibility(View.VISIBLE);
                    btnPayNow.setEnabled(pendingAmountPaise > 0);
                }
                if (!pendingPromptShown && pendingAmountPaise > 0) {
                    showPendingPaymentPrompt();
                    pendingPromptShown = true;
                }
            }

            @Override
            public void onCancelled(@NonNull DatabaseError error) { }
        };
        invRef.addValueEventListener(invoiceListener);
    }

    private void showPaySheet() {
        if (TextUtils.isEmpty(pendingInvoiceId) || pendingAmountPaise <= 0) {
            Toast.makeText(requireContext(), "No pending invoice", Toast.LENGTH_SHORT).show();
            return;
        }
        BottomSheetDialog dialog = new BottomSheetDialog(requireContext(), R.style.BottomSheetTheme);
        View sheet = LayoutInflater.from(requireContext()).inflate(R.layout.dialog_patient_pay, null);
        dialog.setContentView(sheet);
        TextView tvAmount = sheet.findViewById(R.id.tvPayAmount);
        TextView tvDoctor = sheet.findViewById(R.id.tvPayDoctor);
        View btnCancel = sheet.findViewById(R.id.btnPayCancel);
        View btnConfirm = sheet.findViewById(R.id.btnPayConfirm);
        if (tvAmount != null) tvAmount.setText(formatCurrency(pendingAmountPaise));
        if (tvDoctor != null) tvDoctor.setText("Doctor: " + doctorId);
        if (btnCancel != null) btnCancel.setOnClickListener(v -> dialog.dismiss());
        if (btnConfirm != null) btnConfirm.setOnClickListener(v -> {
            dialog.dismiss();
            launchRazorpayPayment();
        });
        dialog.show();
    }

    private void showPendingPaymentPrompt() {
        View sheet = LayoutInflater.from(requireContext()).inflate(R.layout.dialog_pending_invoice_prompt, null);
        TextView tvAmount = sheet.findViewById(R.id.tvPromptAmount);
        TextView tvTitle = sheet.findViewById(R.id.tvPromptTitle);
        View btnLater = sheet.findViewById(R.id.btnPromptLater);
        View btnPay = sheet.findViewById(R.id.btnPromptPay);
        if (tvTitle != null) tvTitle.setText("Complete your bill");
        if (tvAmount != null) tvAmount.setText(formatCurrency(pendingAmountPaise));

        AlertDialog dialog = new AlertDialog.Builder(requireContext(), R.style.CustomDialogTheme)
                .setView(sheet)
                .setCancelable(true)
                .create();

        if (btnLater != null) btnLater.setOnClickListener(v -> dialog.dismiss());
        if (btnPay != null) btnPay.setOnClickListener(v -> {
            dialog.dismiss();
            showPaySheet();
        });

        dialog.show();
        vibrateShort();
    }

    private void vibrateShort() {
        try {
            Vibrator vb = (Vibrator) requireContext().getSystemService(android.content.Context.VIBRATOR_SERVICE);
            if (vb != null) {
                if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
                    vb.vibrate(VibrationEffect.createOneShot(80, VibrationEffect.DEFAULT_AMPLITUDE));
                } else {
                    //noinspection deprecation
                    vb.vibrate(80);
                }
            }
        } catch (Exception ignored) { }
    }

    private void launchRazorpayPayment() {
        if (TextUtils.isEmpty(pendingInvoiceId) || pendingAmountPaise <= 0) {
            Toast.makeText(requireContext(), "No pending invoice", Toast.LENGTH_SHORT).show();
            return;
        }

        Intent intent = new Intent(requireContext(), PaymentProxyActivity.class);
        intent.putExtra(PaymentProxyActivity.EXTRA_PATIENT_ID, patientId);
        intent.putExtra(PaymentProxyActivity.EXTRA_INVOICE_ID, pendingInvoiceId);
        intent.putExtra(PaymentProxyActivity.EXTRA_AMOUNT_PAISE, pendingAmountPaise);

        // ✅ IMPORTANT: use launcher so we get status back and show success bottom sheet
        if (paymentLauncher != null) {
            paymentLauncher.launch(intent);
        } else {
            startActivity(intent); // fallback
        }
    }


    private String formatCurrency(long paise) {
        NumberFormat nf = NumberFormat.getCurrencyInstance(new Locale("en", "IN"));
        return nf.format(paise / 100.0);
    }

    private void bindRisk(@Nullable PredictedAlertRepository.PredictedAlert alert) {
        if (tvRiskLevel == null || tvRiskSummary == null || tvPrecautions == null) return;
        if (alert == null) {
            currentRisk = null;
            tvRiskLevel.setText("—");
            tvRiskLevel.setBackgroundTintList(android.content.res.ColorStateList.valueOf(
                    ContextCompat.getColor(requireContext(), R.color.ink_500)));
            tvRiskSummary.setText("Run a lab test to get your risk status.");
            tvPrecautions.setText("We will generate a care plan after your next lab result.");
            renderTodayPlan();
            return;
        }
        String risk = !TextUtils.isEmpty(alert.riskLevel) ? alert.riskLevel : "LOW";
        currentRisk = risk;
        tvRiskLevel.setText(translate(risk.toUpperCase()));
        int color = ContextCompat.getColor(requireContext(), getRiskColor(risk));
        tvRiskLevel.setBackgroundTintList(android.content.res.ColorStateList.valueOf(color));
        tvRiskSummary.setText(alert.category != null ? translate(alert.category) : translate("Predicted Risk"));
        tvPrecautions.setText(translate(getPrecautionText(risk)));
        renderTodayPlan();
    }

    private int getRiskColor(String risk) {
        if ("HIGH".equalsIgnoreCase(risk)) return R.color.urgent;
        if ("MEDIUM".equalsIgnoreCase(risk)) return R.color.warning_yellow;
        return R.color.green_500;
    }

    private String getPrecautionText(String risk) {
        if ("HIGH".equalsIgnoreCase(risk)) {
            return "High risk: Stay near care team, watch for warning signs, keep emergency contacts ready.";
        } else if ("MEDIUM".equalsIgnoreCase(risk)) {
            return "Moderate risk: Monitor symptoms, repeat labs as scheduled, follow diet/medication instructions.";
        }
        return "Low risk: Maintain medications, stay hydrated, and follow your clinician's routine advice.";
    }

    private void pulseOnce(View v) {
        if (v == null) return;
        v.animate().scaleX(1.08f).scaleY(1.08f).setDuration(120)
                .withEndAction(() -> v.animate().scaleX(1f).scaleY(1f).setDuration(140).start())
                .start();
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        if (latestListener != null && !TextUtils.isEmpty(patientId)) {
            FirebaseDatabase.getInstance().getReference("lab_latest").child(patientId).removeEventListener(latestListener);
        }
        if (historyListener != null && !TextUtils.isEmpty(patientId)) {
            FirebaseDatabase.getInstance().getReference("lab_history").child(patientId).removeEventListener(historyListener);
        }
        if (riskListener != null && !TextUtils.isEmpty(patientId) && !TextUtils.isEmpty(doctorId)) {
            FirebaseDatabase.getInstance().getReference("predictedAlerts").child(doctorId).child(patientId).removeEventListener(riskListener);
        }
        if (assignmentListener != null && !TextUtils.isEmpty(patientId)) {
            FirebaseDatabase.getInstance().getReference("patients_all").child(patientId).removeEventListener(assignmentListener);
        }
        if (invoiceListener != null && !TextUtils.isEmpty(patientId)) {
            FirebaseDatabase.getInstance().getReference("invoices").child(patientId).removeEventListener(invoiceListener);
        }
        pendingPromptShown = false;
    }

    @Override
    public void onResume() {
        super.onResume();
        setupLanguageSwitcher(); // refresh language label
        currentLang = TranslationManager.currentLang(requireContext());
        applyTranslations();
    }

    @Override
    public void onStart() {
        super.onStart();
        if (prefs == null) {
            prefs = requireContext().getSharedPreferences("UserPrefs", android.content.Context.MODE_PRIVATE);
        }
        if (langListener == null) {
            langListener = (sp, key) -> {
                if ("patient_lang".equals(key)) {
                    currentLang = TranslationManager.currentLang(requireContext());
                    applyTranslations();
                    if (latestAdapter != null) latestAdapter.notifyDataSetChanged();
                }
            };
        }
        prefs.registerOnSharedPreferenceChangeListener(langListener);
        if (tmLangListener == null) {
            tmLangListener = lang -> {
                if (!isAdded()) return;
                currentLang = lang;
                applyTranslations();
                if (latestAdapter != null) latestAdapter.notifyDataSetChanged();
            };
        }
        TranslationManager.addLangListener(tmLangListener);
    }

    @Override
    public void onStop() {
        super.onStop();
        if (prefs != null && langListener != null) {
            prefs.unregisterOnSharedPreferenceChangeListener(langListener);
        }
        if (tmLangListener != null) {
            TranslationManager.removeLangListener(tmLangListener);
        }
    }

    private void fetchHistory() {
        if (TextUtils.isEmpty(patientId)) return;
        DatabaseReference ref = FirebaseDatabase.getInstance()
                .getReference("lab_history")
                .child(patientId);

        historyListener = new ValueEventListener() {
            @Override
            public void onDataChange(@NonNull DataSnapshot snapshot) {
                List<PatientLabHistoryAdapter.HistoryEntry> list = new ArrayList<>();
                for (DataSnapshot child : snapshot.getChildren()) {
                    PatientLabHistoryAdapter.HistoryEntry e = new PatientLabHistoryAdapter.HistoryEntry();
                    e.id = child.getKey();
                    Long ts = child.child("timestampMs").getValue(Long.class);
                    e.timestampMs = ts != null ? ts : safeLong(child.getKey());
                    e.timestampRaw = child.child("timestamp").getValue(String.class);
                    e.category = child.child("category").getValue(String.class);
                    String orderId = child.child("orderId").getValue(String.class);
                    String source = child.child("labTechnicianId").getValue(String.class);
                    e.source = TextUtils.isEmpty(orderId) ? source : ("Order " + orderId);

                    List<PatientLabHistoryAdapter.ResultRow> rows = new ArrayList<>();
                    DataSnapshot listNode = child.child("resultsList");
                    if (listNode.exists()) {
                        for (DataSnapshot r : listNode.getChildren()) {
                            PatientLabHistoryAdapter.ResultRow row = new PatientLabHistoryAdapter.ResultRow();
                            row.testName = r.child("testName").getValue(String.class);
                            row.value = r.child("value").getValue(String.class);
                            row.unit = r.child("unit").getValue(String.class);
                            row.category = r.child("category").getValue(String.class);
                            row.alertMessage = r.child("alertMessage").getValue(String.class);
                            if (!TextUtils.isEmpty(row.testName) && !TextUtils.isEmpty(row.value)) rows.add(row);
                        }
                    } else {
                        DataSnapshot res = child.child("results");
                        for (DataSnapshot r : res.getChildren()) {
                            PatientLabHistoryAdapter.ResultRow row = new PatientLabHistoryAdapter.ResultRow();
                            row.testName = r.getKey();
                            row.value = r.getValue(String.class);
                            row.unit = child.child("units").child(row.testName != null ? row.testName : "").getValue(String.class);
                            if (!TextUtils.isEmpty(row.testName) && !TextUtils.isEmpty(row.value)) rows.add(row);
                        }
                    }
                    e.rows = rows;
                    if (!rows.isEmpty()) list.add(e);
                }
                Collections.sort(list, (a, b) -> Long.compare(b.timestampMs, a.timestampMs));
                historyAdapter.setItems(list);
                if (historyEmpty != null) historyEmpty.setVisibility(list.isEmpty() ? View.VISIBLE : View.GONE);
                if (rvLabHistory != null) rvLabHistory.setVisibility(list.isEmpty() ? View.GONE : View.VISIBLE);
            }

            @Override
            public void onCancelled(@NonNull DatabaseError error) { }
        };

        ref.addValueEventListener(historyListener);
    }

    private long safeLong(String key) {
        try { return Long.parseLong(key); } catch (Exception e) { return 0L; }
    }
}
