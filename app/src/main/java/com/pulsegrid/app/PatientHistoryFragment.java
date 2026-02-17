package com.pulsegrid.app;

import android.content.Intent;
import android.os.Bundle;
import android.text.TextUtils;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;
import android.content.SharedPreferences;
import android.widget.Toast;
import com.google.android.material.bottomsheet.BottomSheetDialog;
import android.app.Activity;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.google.firebase.database.DataSnapshot;
import com.google.firebase.database.DatabaseError;
import com.google.firebase.database.DatabaseReference;
import com.google.firebase.database.FirebaseDatabase;
import com.google.firebase.database.ValueEventListener;
import com.pulsegrid.app.TranslationManager;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.HashMap;
import java.util.Map;
import java.util.Locale;
import java.text.NumberFormat;
import java.text.SimpleDateFormat;
import java.util.Date;

public class PatientHistoryFragment extends Fragment {

    private static final String ARG_PATIENT = "arg_patient";
    private static final String ARG_DOCTOR = "arg_doctor";
    private ActivityResultLauncher<Intent> paymentLauncher;

    // Keep exact refs so we detach the right listener (avoids leaks)
    private DatabaseReference invoicesRefAttached;
    private DatabaseReference prescriptionsRefAttached;

    private String patientId;
    private String doctorId;

    private RecyclerView rvHistory;
    private RecyclerView rvPrescriptions;
    private RecyclerView rvInvoices;
    private TextView tvEmpty;
    private TextView tvPrescriptionsEmpty;
    private TextView tvInvoicesEmpty;
    private View btnPayPending;
    private View emptyHistoryContainer;
    private TextView tvLangSwitch;
    private String currentLang;
    private PatientHistoryAdapter historyAdapter;
    private PatientPrescriptionAdapter prescriptionAdapter;
    private InvoiceAdapter invoiceAdapter;
    private ValueEventListener historyListener;
    private ValueEventListener prescriptionsListener;
    private ValueEventListener invoicesListener;
    private SharedPreferences prefs;
    private SharedPreferences.OnSharedPreferenceChangeListener langListener;
    private TranslationManager.LangListener tmLangListener;
    private final boolean enableLabHistory = false; // hide lab reports for patients
    private String doctorDisplayName = "";
    private final Map<String, InvoiceRow> invoiceIndex = new HashMap<>();

    public static PatientHistoryFragment newInstance(String patientId, String doctorId) {
        PatientHistoryFragment fragment = new PatientHistoryFragment();
        Bundle args = new Bundle();
        args.putString(ARG_PATIENT, patientId);
        args.putString(ARG_DOCTOR, doctorId);
        fragment.setArguments(args);
        return fragment;
    }

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle savedInstanceState) {
        return inflater.inflate(R.layout.fragment_patient_history, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        patientId = getArguments() != null ? getArguments().getString(ARG_PATIENT, "") : "";
        doctorId = getArguments() != null ? getArguments().getString(ARG_DOCTOR, "") : "";

        rvHistory = view.findViewById(R.id.rvHistoryLabs);
        rvPrescriptions = view.findViewById(R.id.rvHistoryPrescriptions);
        rvInvoices = view.findViewById(R.id.rvInvoices);
        tvEmpty = view.findViewById(R.id.tvHistoryEmpty);
        tvPrescriptionsEmpty = view.findViewById(R.id.tvPrescriptionsEmpty);
        tvInvoicesEmpty = view.findViewById(R.id.tvInvoicesEmpty);
        btnPayPending = null; // deprecated button removed from layout
        emptyHistoryContainer = view.findViewById(R.id.emptyHistoryContainer);
        tvLangSwitch = view.findViewById(R.id.tvLangSwitchHistory);
        currentLang = TranslationManager.currentLang(requireContext());
        rvHistory.setLayoutManager(new LinearLayoutManager(getContext()));
        historyAdapter = new PatientHistoryAdapter();
        rvHistory.setAdapter(historyAdapter);
        initPaymentLauncher();

        if (rvPrescriptions != null) {
            rvPrescriptions.setLayoutManager(new LinearLayoutManager(getContext()));
            prescriptionAdapter = new PatientPrescriptionAdapter(entry -> openPrescription(entry));
            rvPrescriptions.setAdapter(prescriptionAdapter);
        }
        if (rvInvoices != null) {
            rvInvoices.setLayoutManager(new LinearLayoutManager(getContext()));
            invoiceAdapter = new InvoiceAdapter();
            rvInvoices.setAdapter(invoiceAdapter);
        }

        setupLanguageSwitcher();
        applyTranslations();
        TranslationManager.apply(view, requireContext());
        fetchHistory();
        fetchPrescriptions();
        fetchInvoices();
        fetchDoctorName();
        setupTabs(view);
    }

    private void fetchHistory() {
        if (!enableLabHistory) {
            // Hide lab history silently (no dialog/text)
            if (emptyHistoryContainer != null) emptyHistoryContainer.setVisibility(View.GONE);
            if (rvHistory != null) rvHistory.setVisibility(View.GONE);
            return;
        }
        if (TextUtils.isEmpty(patientId)) return;
        DatabaseReference ref = FirebaseDatabase.getInstance()
                .getReference("lab_history")
                .child(patientId);

        historyListener = new ValueEventListener() {
            @Override
            public void onDataChange(@NonNull DataSnapshot snapshot) {
                Map<String, PatientLabEntry> grouped = new HashMap<>();
                for (DataSnapshot entrySnap : snapshot.getChildren()) {
                    String category = entrySnap.child("category").getValue(String.class);
                    if (TextUtils.isEmpty(category)) category = "Lab Report";
                    PatientLabEntry entry = grouped.getOrDefault(category, new PatientLabEntry());
                    entry.category = category;
                    String tsLabel = entrySnap.child("timestamp").getValue(String.class);
                    Long tsMs = entrySnap.child("timestampMs").getValue(Long.class);
                    long tsVal = tsMs != null ? tsMs : 0L;
                    if (tsVal > entry.timestampMs) {
                        entry.timestampMs = tsVal;
                        entry.timestamp = tsLabel;
                    }
                    for (DataSnapshot result : entrySnap.child("results").getChildren()) {
                        Object raw = result.getValue();
                        if (raw != null) entry.results.put(result.getKey(), raw.toString());
                    }
                    for (DataSnapshot unit : entrySnap.child("units").getChildren()) {
                        Object raw = unit.getValue();
                        if (raw != null) entry.units.put(unit.getKey(), raw.toString());
                    }
                    grouped.put(category, entry);
                }
                List<PatientLabEntry> list = new ArrayList<>(grouped.values());
                Collections.sort(list, Comparator.comparingLong(e -> -e.timestampMs));
                historyAdapter.setHistory(list);
                if (emptyHistoryContainer != null) {
                    boolean showEmpty = list.isEmpty();
                    emptyHistoryContainer.setVisibility(showEmpty ? View.VISIBLE : View.GONE);
                    rvHistory.setVisibility(showEmpty ? View.GONE : View.VISIBLE);
                }
            }

            @Override
            public void onCancelled(@NonNull DatabaseError error) {
            }
        };
        ref.addValueEventListener(historyListener);
    }

    private void fetchPrescriptions() {
        if (TextUtils.isEmpty(patientId)) return;
        DatabaseReference root = FirebaseDatabase.getInstance().getReference("prescriptions");

        // If we already have doctorId, use it.
        if (!TextUtils.isEmpty(doctorId)) {
            attachPrescriptionListener(root.child(doctorId).child(patientId));
            return;
        }

        // Try to resolve doctorId from patients_all first (cheaper than scanning all prescriptions)
        FirebaseDatabase.getInstance().getReference("patients_all").child(patientId).child("doctorId")
                .get()
                .addOnSuccessListener(snap -> {
                    String docId = snap.getValue(String.class);
                    if (!TextUtils.isEmpty(docId)) {
                        doctorId = docId;
                        attachPrescriptionListener(root.child(docId).child(patientId));
                        return;
                    }
                    // Fallback: scan prescriptions tree to find any doctor node that has this patient
                    root.addListenerForSingleValueEvent(new ValueEventListener() {
                        @Override public void onDataChange(@NonNull DataSnapshot snapshot) {
                            DatabaseReference found = null;
                            for (DataSnapshot docSnap : snapshot.getChildren()) {
                                if (docSnap.hasChild(patientId)) {
                                    found = docSnap.getRef().child(patientId);
                                    break;
                                }
                            }
                            if (found != null) {
                                attachPrescriptionListener(found);
                            } else {
                                if (prescriptionAdapter != null) prescriptionAdapter.setItems(new ArrayList<>());
                                if (tvPrescriptionsEmpty != null) tvPrescriptionsEmpty.setVisibility(View.VISIBLE);
                            }
                        }
                        @Override public void onCancelled(@NonNull DatabaseError error) { }
                    });
                })
                .addOnFailureListener(e -> {
                    if (prescriptionAdapter != null) prescriptionAdapter.setItems(new ArrayList<>());
                    if (tvPrescriptionsEmpty != null) tvPrescriptionsEmpty.setVisibility(View.VISIBLE);
                });
    }

    private void attachPrescriptionListener(DatabaseReference ref) {
        if (prescriptionsListener != null) {
            FirebaseDatabase.getInstance().getReference().removeEventListener(prescriptionsListener);
        }

        prescriptionsListener = new ValueEventListener() {
            @Override
            public void onDataChange(@NonNull DataSnapshot snapshot) {
                List<PrescriptionEntry> list = new ArrayList<>();
                for (DataSnapshot child : snapshot.getChildren()) {
                    PrescriptionEntry entry = new PrescriptionEntry();
                    entry.prescriptionId = child.child("prescriptionId").getValue(String.class);
                    String childDoctorId = child.child("doctorId").getValue(String.class);
                    entry.doctorId = !TextUtils.isEmpty(doctorId) ? doctorId : safe(childDoctorId);
                    entry.patientId = patientId;
                    entry.patientName = child.child("patientName").getValue(String.class);
                    entry.doctorName = child.child("doctorName").getValue(String.class);
                    if (TextUtils.isEmpty(entry.doctorName)) {
                        entry.doctorName = !TextUtils.isEmpty(doctorDisplayName) ? doctorDisplayName
                                : (!TextUtils.isEmpty(entry.doctorId) ? entry.doctorId : "Doctor");
                    }
                    entry.doctorSpecialty = child.child("doctorSpecialty").getValue(String.class);
                    entry.clinicLine = child.child("clinicLine").getValue(String.class);
                    entry.registrationNo = child.child("registrationNo").getValue(String.class);
                    entry.dateLabel = child.child("timestamp").getValue(String.class);
                    Long tsMs = child.child("timestampMs").getValue(Long.class);
                    entry.timestampMs = tsMs != null ? tsMs : 0L;
                    entry.diagnosis = child.child("diagnosis").getValue(String.class);
                    entry.notes = child.child("notes").getValue(String.class);
                    entry.signatureName = child.child("signatureName").getValue(String.class);
                    for (DataSnapshot medSnap : child.child("medicines").getChildren()) {
                        String name = medSnap.child("name").getValue(String.class);
                        String instruction = medSnap.child("instruction").getValue(String.class);
                        if (!TextUtils.isEmpty(name)) {
                            entry.medicines.add(new PrescriptionEntry.MedicineItem(name, instruction));
                        }
                    }
                    list.add(entry);
                }
                Collections.sort(list, Comparator.comparingLong(e -> -e.timestampMs));
                if (prescriptionAdapter != null) prescriptionAdapter.setItems(list);
                if (tvPrescriptionsEmpty != null) {
                    tvPrescriptionsEmpty.setVisibility(list.isEmpty() ? View.VISIBLE : View.GONE);
                }
            }

            @Override
            public void onCancelled(@NonNull DatabaseError error) {
            }
        };
        ref.addValueEventListener(prescriptionsListener);
    }

    private void openPrescription(PrescriptionEntry entry) {
        if (entry == null || TextUtils.isEmpty(entry.prescriptionId)) return;

        InvoiceRow inv = invoiceIndex.get(entry.prescriptionId);
        if (inv != null && !"PAID".equalsIgnoreCase(inv.status)) {
            // Double-check latest status before blocking
            FirebaseDatabase.getInstance()
                    .getReference("invoices")
                    .child(patientId)
                    .child(entry.prescriptionId)
                    .addListenerForSingleValueEvent(new ValueEventListener() {
                        @Override public void onDataChange(@NonNull DataSnapshot snap) {
                            String status = snap.child("status").getValue(String.class);
                            Long amt = snap.child("amountPaise").getValue(Long.class);
                            long amount = amt != null ? amt : (inv.amountPaise > 0 ? inv.amountPaise : 0);
                            if ("PAID".equalsIgnoreCase(status)) {
                                // refresh cache and open
                                InvoiceRow refreshed = new InvoiceRow();
                                refreshed.invoiceId = entry.prescriptionId;
                                refreshed.status = "PAID";
                                refreshed.amountPaise = amount;
                                refreshed.paidAt = snap.child("paidAt").getValue(Long.class) != null ?
                                        snap.child("paidAt").getValue(Long.class) : inv.paidAt;
                                invoiceIndex.put(entry.prescriptionId, refreshed);
                                openPrescriptionFragment(entry);
                            } else {
                                startInvoicePayment(entry.prescriptionId, amount);
                            }
                        }
                        @Override public void onCancelled(@NonNull DatabaseError error) {
                            startInvoicePayment(entry.prescriptionId, inv.amountPaise);
                        }
                    });
            return;
        }
        openPrescriptionFragment(entry);
    }

    private void openPrescriptionFragment(PrescriptionEntry entry) {
        PatientPrescriptionFragment fragment = PatientPrescriptionFragment.newInstance(patientId, doctorId, entry.prescriptionId);
        requireActivity().getSupportFragmentManager()
                .beginTransaction()
                .replace(R.id.patientFragmentContainer, fragment)
                .addToBackStack(null)
                .commit();
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        if (historyListener != null && !TextUtils.isEmpty(patientId)) {
            FirebaseDatabase.getInstance().getReference("lab_history").child(patientId).removeEventListener(historyListener);
        }
        if (prescriptionsListener != null && !TextUtils.isEmpty(patientId)) {
            // Detach broadly to avoid leaking listener when doctorId was resolved dynamically
            FirebaseDatabase.getInstance().getReference("prescriptions").removeEventListener(prescriptionsListener);
        }
    }

    private void fetchInvoices() {
        if (TextUtils.isEmpty(patientId)) return;
        DatabaseReference invRef = FirebaseDatabase.getInstance().getReference("invoices").child(patientId);
        invoicesListener = new ValueEventListener() {
            @Override public void onDataChange(@NonNull DataSnapshot snapshot) {
                List<InvoiceRow> list = new ArrayList<>();
                invoiceIndex.clear();
                for (DataSnapshot inv : snapshot.getChildren()) {
                    InvoiceRow row = new InvoiceRow();
                    row.invoiceId = inv.getKey();
                    row.status = inv.child("status").getValue(String.class);
                    row.amountPaise = safeLong(inv.child("amountPaise").getValue(Long.class));
                    row.createdAt = safeLong(inv.child("createdAt").getValue(Long.class));
                    row.paidAt = safeLong(inv.child("paidAt").getValue(Long.class));
                    row.mode = inv.child("mode").getValue(String.class);
                    row.razorpayOrderId = inv.child("razorpayOrderId").getValue(String.class);
                    row.razorpayPaymentId = inv.child("razorpayPaymentId").getValue(String.class);
                    row.razorpaySignature = inv.child("razorpaySignature").getValue(String.class);
                    row.notes = inv.child("notes").getValue(String.class);
                    if (TextUtils.isEmpty(row.status)) row.status = "PENDING";
                    list.add(row);
                    if (!TextUtils.isEmpty(row.invoiceId)) {
                        invoiceIndex.put(row.invoiceId, row);
                    }
                }
                Collections.sort(list, Comparator.comparingLong(r -> -r.createdAt));
                if (invoiceAdapter != null) invoiceAdapter.setItems(list);
                if (tvInvoicesEmpty != null) tvInvoicesEmpty.setVisibility(list.isEmpty() ? View.VISIBLE : View.GONE);
            }
            @Override public void onCancelled(@NonNull DatabaseError error) { }
        };
        invRef.addValueEventListener(invoicesListener);
    }

    private void startInvoicePayment(String invoiceId, long amountPaise) {
        if (TextUtils.isEmpty(patientId) || TextUtils.isEmpty(invoiceId) || amountPaise <= 0) {
            Toast.makeText(requireContext(), "Invalid invoice", Toast.LENGTH_SHORT).show();
            return;
        }
        BottomSheetDialog dialog = new BottomSheetDialog(requireContext(), R.style.BottomSheetTheme);
        View sheet = LayoutInflater.from(requireContext()).inflate(R.layout.dialog_patient_pay, null);
        dialog.setContentView(sheet);
        TextView tvAmount = sheet.findViewById(R.id.tvPayAmount);
        TextView tvDoctor = sheet.findViewById(R.id.tvPayDoctor);
        View btnCancel = sheet.findViewById(R.id.btnPayCancel);
        View btnConfirm = sheet.findViewById(R.id.btnPayConfirm);
        if (tvAmount != null) tvAmount.setText(formatCurrency(amountPaise));
        if (tvDoctor != null) tvDoctor.setText("Patient ID: " + patientId);
        if (btnCancel != null) btnCancel.setOnClickListener(v -> dialog.dismiss());
        if (btnConfirm != null) btnConfirm.setOnClickListener(v -> {
            dialog.dismiss();
            launchRazorpay(invoiceId, amountPaise);
        });
        dialog.show();
    }

    private String formatCurrency(long paise) {
        NumberFormat nf = NumberFormat.getCurrencyInstance(new Locale("en", "IN"));
        return nf.format(paise / 100.0);
    }

    private void launchRazorpay(String invoiceId, long amountPaise) {
        Intent intent = new Intent(requireContext(), PaymentProxyActivity.class);
        intent.putExtra(PaymentProxyActivity.EXTRA_PATIENT_ID, patientId);
        intent.putExtra(PaymentProxyActivity.EXTRA_INVOICE_ID, invoiceId);
        intent.putExtra(PaymentProxyActivity.EXTRA_AMOUNT_PAISE, amountPaise);

        // ✅ IMPORTANT: use launcher (so we get result and show success screen)
        if (paymentLauncher != null) {
            paymentLauncher.launch(intent);
        } else {
            startActivity(intent); // fallback
        }
    }
    private void initPaymentLauncher() {
        paymentLauncher = registerForActivityResult(
                new ActivityResultContracts.StartActivityForResult(),
                result -> {
                    if (!isAdded()) return;

                    // If user backed out or activity finished without result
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
                        message = "PAID".equals(status) ? "Payment successful" :
                                ("CANCELLED".equals(status) ? "Payment cancelled" : "Payment failed");
                    }

                    showPaymentResultSheet(status, message, orderId, paymentId, signature);

                    // ✅ No need to manually refresh invoices — your RTDB listener will update automatically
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

        // Real-world: show PaymentId as primary transaction id
        String txnLine = "";
        if (!TextUtils.isEmpty(paymentId)) txnLine = "Transaction ID: " + paymentId;
        else if (!TextUtils.isEmpty(orderId)) txnLine = "Order ID: " + orderId;
        else txnLine = "Transaction ID: —";

        if (tvTxn != null) tvTxn.setText(txnLine);

        if (btnOk != null) btnOk.setOnClickListener(v -> dialog.dismiss());

        dialog.show();
    }


    @Override
    public void onResume() {
        super.onResume();
        setupLanguageSwitcher();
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
                    if (historyAdapter != null) historyAdapter.notifyDataSetChanged();
                }
            };
        }
        prefs.registerOnSharedPreferenceChangeListener(langListener);
        if (tmLangListener == null) {
            tmLangListener = lang -> {
                if (!isAdded()) return;
                currentLang = lang;
                applyTranslations();
                if (historyAdapter != null) historyAdapter.notifyDataSetChanged();
            };
        }
        TranslationManager.addLangListener(tmLangListener);
    }


    @Override
    public void onStop() {
        super.onStop();

        // Language preference listener
        if (prefs != null && langListener != null) {
            prefs.unregisterOnSharedPreferenceChangeListener(langListener);
        }

        // TranslationManager listener
        if (tmLangListener != null) {
            TranslationManager.removeLangListener(tmLangListener);
        }

        // ✅ Detach invoices listener safely
        if (invoicesListener != null && !TextUtils.isEmpty(patientId)) {
            FirebaseDatabase.getInstance()
                    .getReference("invoices")
                    .child(patientId)
                    .removeEventListener(invoicesListener);
            invoicesListener = null;
        }
    }


    private void setupLanguageSwitcher() {
        if (tvLangSwitch == null) return;
        tvLangSwitch.setText("Language: " + TranslationManager.displayName(currentLang));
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
        setupLanguageSwitcher();
        applyTranslations();
    }

    private void applyTranslations() {
        if (tvLangSwitch != null) tvLangSwitch.setText("Language: " + TranslationManager.displayName(currentLang));
        if (tvEmpty != null) tvEmpty.setText(TranslationManager.t(requireContext(), "No Lab History yet. Your reports will appear here once submitted."));
        if (getView() != null) TranslationManager.apply(getView(), requireContext());
    }

    private void fetchDoctorName() {
        if (TextUtils.isEmpty(doctorId)) return;
        DatabaseReference ref = FirebaseDatabase.getInstance().getReference("users").child("doctors").child(doctorId).child("name");
        ref.get().addOnSuccessListener(snap -> {
            String name = snap.getValue(String.class);
            if (!TextUtils.isEmpty(name)) {
                doctorDisplayName = name;
                if (prescriptionAdapter != null) prescriptionAdapter.updateDoctorName(doctorDisplayName);
            }
        });
    }

    private long safeLong(Long v) { return v == null ? 0L : v; }
    private static String safe(String s) { return s == null ? "" : s.trim(); }

    private void setupTabs(View root) {
        TextView tabRx = root.findViewById(R.id.tabPrescriptions);
        TextView tabInv = root.findViewById(R.id.tabInvoices);
        if (tabRx != null) tabRx.setOnClickListener(v -> switchTab(true));
        if (tabInv != null) tabInv.setOnClickListener(v -> switchTab(false));
        switchTab(true);
    }

    private void switchTab(boolean prescriptions) {
        TextView tabRx = getView() != null ? getView().findViewById(R.id.tabPrescriptions) : null;
        TextView tabInv = getView() != null ? getView().findViewById(R.id.tabInvoices) : null;
        if (tabRx != null) {
            tabRx.setBackgroundResource(prescriptions ? R.drawable.bg_chip_selected : R.drawable.bg_chip_dark);
            tabRx.setTextColor(getResources().getColor(prescriptions ? android.R.color.white : R.color.gray_light));
        }
        if (tabInv != null) {
            tabInv.setBackgroundResource(!prescriptions ? R.drawable.bg_chip_selected : R.drawable.bg_chip_dark);
            tabInv.setTextColor(getResources().getColor(!prescriptions ? android.R.color.white : R.color.gray_light));
        }
        if (rvPrescriptions != null) rvPrescriptions.setVisibility(prescriptions ? View.VISIBLE : View.GONE);
        if (rvInvoices != null) rvInvoices.setVisibility(prescriptions ? View.GONE : View.VISIBLE);
        if (tvPrescriptionsEmpty != null) tvPrescriptionsEmpty.setVisibility(prescriptions && prescriptionAdapter != null && prescriptionAdapter.getItemCount() == 0 ? View.VISIBLE : View.GONE);
        if (tvInvoicesEmpty != null) tvInvoicesEmpty.setVisibility(!prescriptions && invoiceAdapter != null && invoiceAdapter.getItemCount() == 0 ? View.VISIBLE : View.GONE);
        if (emptyHistoryContainer != null) {
            emptyHistoryContainer.setVisibility((!prescriptions) ? View.GONE : emptyHistoryContainer.getVisibility());
        }
    }

    // ===== Models / Adapters for invoices =====
    private static class InvoiceRow {
        String invoiceId;
        String status;
        long amountPaise;
        long createdAt;
        long paidAt;
        String mode;
        String razorpayOrderId;
        String razorpayPaymentId;
        String razorpaySignature;
        String notes;
    }

    private class InvoiceAdapter extends RecyclerView.Adapter<InvoiceAdapter.VH> {
        private final List<InvoiceRow> items = new ArrayList<>();
        void setItems(List<InvoiceRow> list) {
            items.clear();
            if (list != null) items.addAll(list);
            notifyDataSetChanged();
        }
        @NonNull @Override public VH onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            View v = LayoutInflater.from(parent.getContext()).inflate(R.layout.item_payment_row, parent, false);
            return new VH(v);
        }
        @Override public void onBindViewHolder(@NonNull VH holder, int position) { holder.bind(items.get(position)); }
        @Override public int getItemCount() { return items.size(); }
        class VH extends RecyclerView.ViewHolder {
            TextView tvTitle, tvSub, tvStatus, tvAction;
            VH(View item) {
                super(item);
                tvTitle = item.findViewById(R.id.tvPayTitle);
                tvSub = item.findViewById(R.id.tvPaySub);
                tvStatus = item.findViewById(R.id.tvPayStatus);
                tvAction = item.findViewById(R.id.tvPayAction);
            }
            void bind(InvoiceRow row) {
                if (row == null) return;
                tvTitle.setText("Invoice " + (row.invoiceId == null ? "" : row.invoiceId));
                tvSub.setText(formatCurrency(row.amountPaise));
                String st = row.status == null ? "" : row.status.toUpperCase(Locale.getDefault());
                tvStatus.setText(st);
                if ("PENDING".equalsIgnoreCase(row.status)) {
                    tvAction.setVisibility(View.VISIBLE);
                    tvAction.setOnClickListener(v -> startInvoicePayment(row.invoiceId, row.amountPaise));
                } else {
                    tvAction.setVisibility(View.GONE);
                }
                itemView.setOnClickListener(v -> showInvoiceDetail(row));
            }
        }
    }
    private void setTextOrHideRow(View root, int tvId, String value, @Nullable Integer rowContainerId) {
        TextView tv = root.findViewById(tvId);
        View row = rowContainerId != null ? root.findViewById(rowContainerId) : tv;
        boolean empty = TextUtils.isEmpty(value);

        if (tv != null) tv.setText(empty ? "—" : value);

        // If you have a row container (recommended), hide the whole row when empty
        if (row != null) row.setVisibility(empty ? View.GONE : View.VISIBLE);
    }

    private void showInvoiceDetail(InvoiceRow row) {
        if (!isAdded() || row == null) return;

        BottomSheetDialog dialog = new BottomSheetDialog(requireContext(), R.style.BottomSheetTheme);
        View sheet = LayoutInflater.from(requireContext()).inflate(R.layout.dialog_invoice_detail, null);
        dialog.setContentView(sheet);

        // Basic
        setText(sheet, R.id.tvInvId, row.invoiceId);
        setText(sheet, R.id.tvInvAmount, formatCurrency(row.amountPaise));
        setText(sheet, R.id.tvInvStatus, row.status == null ? "" : row.status.toUpperCase(Locale.getDefault()));
        setText(sheet, R.id.tvInvMode, TextUtils.isEmpty(row.mode) ? "—" : row.mode);

        // ✅ Real-world: PaymentId is the most useful for the user
        setTextOrDash(sheet, R.id.tvInvPaymentId, row.razorpayPaymentId);

        // ✅ Hide OrderId + Signature rows if blank (since they can be empty without backend order/sign verify)
        setTextOrHide(sheet, R.id.tvInvOrderId, row.razorpayOrderId);
        setTextOrHide(sheet, R.id.tvInvSignature, row.razorpaySignature);

        // Notes + timestamps
        setText(sheet, R.id.tvInvNotes, TextUtils.isEmpty(row.notes) ? "—" : row.notes);
        setText(sheet, R.id.tvInvCreatedAt, formatDateTime(row.createdAt));
        setText(sheet, R.id.tvInvPaidAt, row.paidAt > 0 ? formatDateTime(row.paidAt) : "—");

        // Pay button only when pending
        View btnPay = sheet.findViewById(R.id.btnInvPay);
        if ("PENDING".equalsIgnoreCase(row.status) && btnPay != null) {
            btnPay.setVisibility(View.VISIBLE);
            btnPay.setOnClickListener(v -> {
                dialog.dismiss();
                startInvoicePayment(row.invoiceId, row.amountPaise);
            });
        } else if (btnPay != null) {
            btnPay.setVisibility(View.GONE);
        }

        // Close
        View btnClose = sheet.findViewById(R.id.btnInvClose);
        if (btnClose != null) btnClose.setOnClickListener(v -> dialog.dismiss());

        // Share / Download (simple text export)
        View btnShare = sheet.findViewById(R.id.btnInvShare);
        if (btnShare != null) btnShare.setOnClickListener(v -> shareInvoice(row));

        View btnDownload = sheet.findViewById(R.id.btnInvDownload);
        if (btnDownload != null) btnDownload.setOnClickListener(v -> shareInvoice(row));

        dialog.show();
    }

    /** Writes text or "—" (keeps row visible). */
    private void setTextOrDash(View root, int id, @Nullable String value) {
        TextView tv = root.findViewById(id);
        if (tv != null) tv.setText(TextUtils.isEmpty(value) ? "—" : value);
    }

    /** Hides the TextView if empty, shows it otherwise. (No extra row container needed) */
    private void setTextOrHide(View root, int id, @Nullable String value) {
        TextView tv = root.findViewById(id);
        if (tv == null) return;

        if (TextUtils.isEmpty(value)) {
            tv.setText("—");
            tv.setVisibility(View.GONE);   // ✅ hide field fully
        } else {
            tv.setVisibility(View.VISIBLE);
            tv.setText(value);
        }
    }


    private void setText(View root, int id, String value) {
        TextView tv = root.findViewById(id);
        if (tv != null) tv.setText(TextUtils.isEmpty(value) ? "—" : value);
    }

    private String formatDateTime(long ts) {
        if (ts <= 0) return "—";
        return new SimpleDateFormat("dd MMM yyyy, hh:mm a", Locale.getDefault()).format(new Date(ts));
    }

    private void shareInvoice(InvoiceRow row) {
        StringBuilder sb = new StringBuilder();
        sb.append("Invoice ").append(row.invoiceId == null ? "" : row.invoiceId).append("\n");
        sb.append("Amount: ").append(formatCurrency(row.amountPaise)).append("\n");
        sb.append("Status: ").append(row.status).append("\n");
        sb.append("Mode: ").append(row.mode).append("\n");
        if (!TextUtils.isEmpty(row.razorpayOrderId)) sb.append("OrderId: ").append(row.razorpayOrderId).append("\n");
        if (!TextUtils.isEmpty(row.razorpayPaymentId)) sb.append("PaymentId: ").append(row.razorpayPaymentId).append("\n");
        if (!TextUtils.isEmpty(row.razorpaySignature)) sb.append("Signature: ").append(row.razorpaySignature).append("\n");
        sb.append("Created: ").append(formatDateTime(row.createdAt)).append("\n");
        if (row.paidAt > 0) sb.append("Paid at: ").append(formatDateTime(row.paidAt)).append("\n");
        if (!TextUtils.isEmpty(row.notes)) sb.append("Notes: ").append(row.notes);

        android.content.Intent shareIntent = new android.content.Intent(android.content.Intent.ACTION_SEND);
        shareIntent.setType("text/plain");
        shareIntent.putExtra(android.content.Intent.EXTRA_SUBJECT, "Invoice " + row.invoiceId);
        shareIntent.putExtra(android.content.Intent.EXTRA_TEXT, sb.toString());
        startActivity(android.content.Intent.createChooser(shareIntent, "Share Invoice"));
    }
}
