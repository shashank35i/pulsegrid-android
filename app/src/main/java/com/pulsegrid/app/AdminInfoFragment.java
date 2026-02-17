package com.pulsegrid.app;

import android.app.AlertDialog;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ArrayAdapter;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.google.firebase.database.DataSnapshot;
import com.google.firebase.database.DatabaseError;
import com.google.firebase.database.DatabaseReference;
import com.google.firebase.database.FirebaseDatabase;
import com.google.firebase.database.MutableData;
import com.google.firebase.database.Transaction;
import com.google.firebase.database.ValueEventListener;

import java.text.NumberFormat;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

public class AdminInfoFragment extends Fragment {

    // UI
    private RecyclerView rvAssignments;
    private RecyclerView rvPayments;
    private LinearLayout emptyState;
    private TextView tabAssign;
    private TextView tabPay;
    private TextView tvSectionTitle;
    private TextView tvSectionHint;

    private TextView chipAll, chipActive, chipDischarged, chipUnpaid, chipPaid;
    private EditText etSearch;
    private View btnAssign;

    // State
    private boolean isAssignmentsTab = true;
    private String currentFilter = "ALL";   // Assignments: ALL/ACTIVE/DISCHARGED/UNPAID/PAID; Payments: ALL/UNPAID/PAID
    private String searchText = "";
    private String selectedPatientId = "";
    private AssignmentRow selectedRow = null;

    // Data
    private AssignmentAdapter adapter;
    private PaymentAdapter payAdapter;

    private ValueEventListener assignmentsListener;
    private ValueEventListener paymentsListener;

    // ✅ Doctors cache listener (so we can remove it properly)
    private ValueEventListener doctorsListener;

    private final Map<String, Boolean> pendingMap = new HashMap<>();
    private final Map<String, String> patientNameCache = new HashMap<>();

    private List<AssignmentRow> assignmentsMaster = new ArrayList<>();
    private List<InvoiceRow> paymentsMaster = new ArrayList<>();

    // ✅ Doctor cache for UI labels
    private final Map<String, DoctorItem> doctorCache = new HashMap<>();

    // ✅ Resolver used by adapter
    interface DoctorLabelResolver { String resolve(String doctorId); }

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater,
                             @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        View view = inflater.inflate(R.layout.frag_admin_info, container, false);

        rvAssignments = view.findViewById(R.id.rvAssignments);
        rvPayments = view.findViewById(R.id.rvPayments);
        emptyState = view.findViewById(R.id.emptyState);

        tabAssign = view.findViewById(R.id.tabAssignments);
        tabPay = view.findViewById(R.id.tabPayments);

        tvSectionTitle = view.findViewById(R.id.tvSectionTitle);
        tvSectionHint = view.findViewById(R.id.tvSectionHint);

        chipAll = view.findViewById(R.id.chipAll);
        chipActive = view.findViewById(R.id.chipActive);
        chipDischarged = view.findViewById(R.id.chipDischarged);
        chipUnpaid = view.findViewById(R.id.chipUnpaid);
        chipPaid = view.findViewById(R.id.chipPaid);

        etSearch = view.findViewById(R.id.etSearch);
        btnAssign = view.findViewById(R.id.btnAssign);

        // Lists
        if (rvAssignments != null) {
            rvAssignments.setLayoutManager(new LinearLayoutManager(getContext()));
            // ✅ IMPORTANT: adapter now needs resolver so it can display "Doctor Name — Dept"
            adapter = new AssignmentAdapter(this::onRowSelected, this::resolveDoctorLabel);
            rvAssignments.setAdapter(adapter);
        }
        if (rvPayments != null) {
            rvPayments.setLayoutManager(new LinearLayoutManager(getContext()));
            payAdapter = new PaymentAdapter(this::showMarkPaidDialog);
            rvPayments.setAdapter(payAdapter);
        }

        // Tabs
        if (tabAssign != null && tabPay != null) {
            tabAssign.setOnClickListener(v -> switchTab(true));
            tabPay.setOnClickListener(v -> switchTab(false));
        }

        // Assign CTA
        if (btnAssign != null) btnAssign.setOnClickListener(v -> showAssignDialog());

        // Chips
        setupChipListeners();

        // Search
        setupSearchListener();

        // Default
        switchTab(true);

        // ✅ Fetch doctors cache FIRST (for doctor label + dept in list)
        fetchDoctorsCache();

        // Fetch
        fetchAssignments();
        fetchPayments();

        return view;
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        DatabaseReference root = FirebaseDatabase.getInstance().getReference();
        if (assignmentsListener != null) root.child("patients_all").removeEventListener(assignmentsListener);
        if (paymentsListener != null) root.child("invoices").removeEventListener(paymentsListener);
        if (doctorsListener != null) root.child("users").child("doctors").removeEventListener(doctorsListener);
    }

    // --------------------------
    // Tabs + UI
    // --------------------------

    private void switchTab(boolean assignments) {
        isAssignmentsTab = assignments;

        // Tab styles
        if (tabAssign != null) {
            tabAssign.setTextColor(assignments ? ContextCompat.getColor(requireContext(), android.R.color.white)
                    : ContextCompat.getColor(requireContext(), R.color.gray_light));
            tabAssign.setBackgroundResource(assignments ? R.drawable.bg_tab_selected : android.R.color.transparent);
        }
        if (tabPay != null) {
            tabPay.setTextColor(assignments ? ContextCompat.getColor(requireContext(), R.color.gray_light)
                    : ContextCompat.getColor(requireContext(), android.R.color.white));
            tabPay.setBackgroundResource(assignments ? android.R.color.transparent : R.drawable.bg_tab_selected);
        }

        // Lists visibility
        if (rvAssignments != null) rvAssignments.setVisibility(assignments ? View.VISIBLE : View.GONE);
        if (rvPayments != null) rvPayments.setVisibility(assignments ? View.GONE : View.VISIBLE);

        // Header texts
        if (tvSectionTitle != null) tvSectionTitle.setText(assignments ? "Assignments" : "Invoices & Payments");
        if (tvSectionHint != null) tvSectionHint.setText(assignments
                ? "Assign only after invoice is cleared"
                : "Mark paid updates revenue instantly");

        // Chips become TAB-aware
        configureChipsForTab(assignments);

        // Reset selection when leaving assignments
        if (!assignments) {
            selectedPatientId = "";
            selectedRow = null;
        }
        updateAssignEnabled();

        // Apply filters for active tab
        applyCurrentTabFilter();
    }

    private void configureChipsForTab(boolean assignments) {
        // Reset filter
        currentFilter = "ALL";
        refreshChipStyles();

        if (assignments) {
            // Show all chips
            setVisible(chipActive, true);
            setVisible(chipDischarged, true);

            if (chipAll != null) chipAll.setText("All");
            if (chipActive != null) chipActive.setText("Active");
            if (chipDischarged != null) chipDischarged.setText("Discharged");
            if (chipUnpaid != null) chipUnpaid.setText("Unpaid");
            if (chipPaid != null) chipPaid.setText("Paid");
        } else {
            // Payments: only ALL / UNPAID / PAID are relevant
            setVisible(chipActive, false);
            setVisible(chipDischarged, false);

            if (chipAll != null) chipAll.setText("All");
            if (chipUnpaid != null) chipUnpaid.setText("Unpaid");
            if (chipPaid != null) chipPaid.setText("Paid");
        }
    }

    private void setVisible(View v, boolean visible) {
        if (v == null) return;
        v.setVisibility(visible ? View.VISIBLE : View.GONE);
    }

    private void setupChipListeners() {
        if (chipAll != null) chipAll.setOnClickListener(v -> { currentFilter = "ALL"; applyCurrentTabFilter(); });
        if (chipActive != null) chipActive.setOnClickListener(v -> { currentFilter = "ACTIVE"; applyCurrentTabFilter(); });
        if (chipDischarged != null) chipDischarged.setOnClickListener(v -> { currentFilter = "DISCHARGED"; applyCurrentTabFilter(); });
        if (chipUnpaid != null) chipUnpaid.setOnClickListener(v -> { currentFilter = "UNPAID"; applyCurrentTabFilter(); });
        if (chipPaid != null) chipPaid.setOnClickListener(v -> { currentFilter = "PAID"; applyCurrentTabFilter(); });

        refreshChipStyles();
    }

    private void refreshChipStyles() {
        setChipSelected(chipAll, "ALL".equals(currentFilter));
        setChipSelected(chipActive, "ACTIVE".equals(currentFilter));
        setChipSelected(chipDischarged, "DISCHARGED".equals(currentFilter));
        setChipSelected(chipUnpaid, "UNPAID".equals(currentFilter));
        setChipSelected(chipPaid, "PAID".equals(currentFilter));
    }

    private void setChipSelected(TextView chip, boolean selected) {
        if (chip == null) return;
        chip.setSelected(selected);
        chip.setAlpha(selected ? 1f : 0.75f);
        chip.setBackgroundResource(selected ? R.drawable.bg_chip_selected : R.drawable.bg_chip_dark);
        chip.setTextColor(ContextCompat.getColor(requireContext(),
                selected ? android.R.color.white : R.color.gray_light));
    }

    private void setupSearchListener() {
        if (etSearch == null) return;
        etSearch.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) { }
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {
                searchText = s == null ? "" : s.toString().trim();
                applyCurrentTabFilter();
            }
            @Override public void afterTextChanged(Editable s) { }
        });
    }

    private void applyCurrentTabFilter() {
        refreshChipStyles();
        if (isAssignmentsTab) {
            applyAssignmentsFilter();
        } else {
            applyPaymentsFilter();
        }
    }

    // --------------------------
    // Doctors Cache (for real-world labels)
    // --------------------------

    private void fetchDoctorsCache() {
        DatabaseReference ref = FirebaseDatabase.getInstance().getReference("users").child("doctors");

        doctorsListener = new ValueEventListener() {
            @Override public void onDataChange(@NonNull DataSnapshot snapshot) {
                doctorCache.clear();

                for (DataSnapshot child : snapshot.getChildren()) {
                    String id = child.getKey();
                    if (id == null) continue;

                    Boolean active = child.child("active").getValue(Boolean.class);
                    if (active != null && !active) continue;

                    DoctorItem d = new DoctorItem();
                    d.id = id;
                    d.name = child.child("fullName").getValue(String.class);
                    d.dept = child.child("department").getValue(String.class);
                    doctorCache.put(id, d);
                }

                // refresh assignment list so labels update instantly
                if (isAdded() && isAssignmentsTab) applyAssignmentsFilter();
            }
            @Override public void onCancelled(@NonNull DatabaseError error) { }
        };

        ref.addValueEventListener(doctorsListener);
    }

    private String resolveDoctorLabel(String doctorId) {
        if (TextUtils.isEmpty(doctorId)) return "Unassigned";
        DoctorItem d = doctorCache.get(doctorId);
        if (d == null) return doctorId;

        String name = (d.name == null || d.name.trim().isEmpty()) ? d.id : d.name.trim();
        String dept = (d.dept == null || d.dept.trim().isEmpty()) ? "" : (" — " + d.dept.trim());
        return name + dept;
    }

    // --------------------------
    // RTDB: Assignments
    // --------------------------

    private void fetchAssignments() {
        DatabaseReference ref = FirebaseDatabase.getInstance().getReference("patients_all");

        assignmentsListener = new ValueEventListener() {
            @Override
            public void onDataChange(@NonNull DataSnapshot snapshot) {
                List<AssignmentRow> list = new ArrayList<>();
                patientNameCache.clear();

                for (DataSnapshot child : snapshot.getChildren()) {
                    String patientId = child.getKey();
                    if (patientId == null) continue;

                    String doctorId = child.child("doctorId").getValue(String.class);
                    String status = child.child("status").getValue(String.class);
                    String activeCaseId = child.child("activeCaseId").getValue(String.class);
                    String fullName = child.child("fullName").getValue(String.class);

                    if (!TextUtils.isEmpty(fullName)) patientNameCache.put(patientId, fullName);

                    AssignmentRow row = new AssignmentRow();
                    row.patientId = patientId;
                    row.patientName = fullName == null ? "" : fullName;
                    row.doctorId = doctorId == null ? "" : doctorId;
                    row.patientStatus = status == null ? "" : status;
                    row.activeCaseId = activeCaseId == null ? "" : activeCaseId;

                    // ✅ Real-world: assigned flag for "ASSIGNED" tag
                    row.isAssigned = !TextUtils.isEmpty(row.doctorId);

                    list.add(row);

                    // async check invoice pending flag
                    checkPendingInvoices(row);
                }

                assignmentsMaster = list;
                applyAssignmentsFilter();
            }

            @Override
            public void onCancelled(@NonNull DatabaseError error) { }
        };

        ref.addValueEventListener(assignmentsListener);
    }

    private void checkPendingInvoices(AssignmentRow row) {
        if (row == null || TextUtils.isEmpty(row.patientId)) return;

        DatabaseReference invRef = FirebaseDatabase.getInstance()
                .getReference("invoices")
                .child(row.patientId);

        invRef.addListenerForSingleValueEvent(new ValueEventListener() {
            @Override public void onDataChange(@NonNull DataSnapshot snapshot) {
                boolean pending = false;
                for (DataSnapshot child : snapshot.getChildren()) {
                    String status = child.child("status").getValue(String.class);
                    if ("PENDING".equalsIgnoreCase(status)) {
                        pending = true;
                        break;
                    }
                }
                row.pendingInvoice = pending;
                pendingMap.put(row.patientId, pending);

                // Update list UI (only if we are on assignments tab)
                if (isAssignmentsTab) applyAssignmentsFilter();
                updateAssignEnabled();
            }
            @Override public void onCancelled(@NonNull DatabaseError error) { }
        });
    }

    private void applyAssignmentsFilter() {
        String q = searchText.toLowerCase(Locale.getDefault());

        List<AssignmentRow> filtered = new ArrayList<>();
        for (AssignmentRow row : assignmentsMaster) {
            if (row == null) continue;

            // chip filter
            boolean match;
            switch (currentFilter) {
                case "ACTIVE":
                    match = "ACTIVE".equalsIgnoreCase(row.patientStatus);
                    break;
                case "DISCHARGED":
                    match = "DISCHARGED".equalsIgnoreCase(row.patientStatus);
                    break;
                case "UNPAID":
                    match = row.pendingInvoice;
                    break;
                case "PAID":
                    match = !row.pendingInvoice;
                    break;
                default:
                    match = true;
            }
            if (!match) continue;

            // search filter (includes doctor label too)
            if (!q.isEmpty()) {
                String pId = safeLower(row.patientId);
                String pName = safeLower(row.patientName);
                String dId = safeLower(row.doctorId);
                String cId = safeLower(row.activeCaseId);
                String dLabel = safeLower(resolveDoctorLabel(row.doctorId));

                boolean hit = pId.contains(q) || pName.contains(q) || dId.contains(q) || dLabel.contains(q) || cId.contains(q);
                if (!hit) continue;
            }

            filtered.add(row);
        }

        if (adapter != null) {
            adapter.setItems(filtered);
            adapter.setSelectedId(selectedPatientId);
        }

        if (emptyState != null) {
            boolean showEmpty = filtered.isEmpty() && isAssignmentsTab;
            emptyState.setVisibility(showEmpty ? View.VISIBLE : View.GONE);
        }
    }

    // --------------------------
    // RTDB: Payments
    // --------------------------

    private void fetchPayments() {
        DatabaseReference ref = FirebaseDatabase.getInstance().getReference("invoices");

        paymentsListener = new ValueEventListener() {
            @Override
            public void onDataChange(@NonNull DataSnapshot snapshot) {
                List<InvoiceRow> list = new ArrayList<>();

                for (DataSnapshot patient : snapshot.getChildren()) {
                    String patientId = patient.getKey();
                    if (patientId == null) continue;

                    for (DataSnapshot inv : patient.getChildren()) {
                        InvoiceRow row = new InvoiceRow();
                        row.patientId = patientId;
                        row.patientName = patientNameCache.containsKey(patientId)
                                ? patientNameCache.get(patientId)
                                : "";

                        row.invoiceId = inv.getKey();
                        row.status = inv.child("status").getValue(String.class);

                        Long created = inv.child("createdAt").getValue(Long.class);
                        row.createdAt = created == null ? 0 : created;

                        Long amt = inv.child("amountPaise").getValue(Long.class);
                        row.amountPaise = amt == null ? 0 : amt;

                        row.notes = inv.child("notes").getValue(String.class);

                        list.add(row);
                    }
                }

                Collections.sort(list, Comparator.comparingLong((InvoiceRow r) -> r.createdAt).reversed());

                paymentsMaster = list;
                applyPaymentsFilter();
            }

            @Override public void onCancelled(@NonNull DatabaseError error) { }
        };

        ref.addValueEventListener(paymentsListener);
    }

    private void applyPaymentsFilter() {
        String q = searchText.toLowerCase(Locale.getDefault());

        List<InvoiceRow> filtered = new ArrayList<>();
        for (InvoiceRow row : paymentsMaster) {
            if (row == null) continue;

            boolean match;
            switch (currentFilter) {
                case "UNPAID":
                    match = "PENDING".equalsIgnoreCase(row.status);
                    break;
                case "PAID":
                    match = "PAID".equalsIgnoreCase(row.status);
                    break;
                default:
                    match = true;
            }
            if (!match) continue;

            if (!q.isEmpty()) {
                String pid = safeLower(row.patientId);
                String pname = safeLower(row.patientName);
                String iid = safeLower(row.invoiceId);
                String st = safeLower(row.status);

                boolean hit = pid.contains(q) || pname.contains(q) || iid.contains(q) || st.contains(q);
                if (!hit) continue;
            }

            filtered.add(row);
        }

        if (payAdapter != null) payAdapter.setItems(filtered);

        if (emptyState != null) {
            boolean showEmpty = filtered.isEmpty() && !isAssignmentsTab;
            emptyState.setVisibility(showEmpty ? View.VISIBLE : View.GONE);
        }
    }

    // --------------------------
    // Assign flow
    // --------------------------

    private void onRowSelected(AssignmentRow row) {
        selectedRow = row;
        selectedPatientId = row != null ? row.patientId : "";
        if (adapter != null) adapter.setSelectedId(selectedPatientId);
        updateAssignEnabled();
    }

    private void updateAssignEnabled() {
        if (btnAssign == null) return;

        boolean enable = isAssignmentsTab
                && selectedRow != null
                && (selectedRow.doctorId == null || selectedRow.doctorId.isEmpty())
                && !selectedRow.pendingInvoice;

        btnAssign.setEnabled(enable);
        btnAssign.setAlpha(enable ? 1f : 0.4f);
    }

    private void showAssignDialog() {
        if (!isAdded()) return;

        if (TextUtils.isEmpty(selectedPatientId)) {
            toast("Select a patient row first");
            return;
        }
        if (selectedRow != null && !TextUtils.isEmpty(selectedRow.doctorId)) {
            toast("Patient already assigned");
            return;
        }
        if (selectedRow != null && selectedRow.pendingInvoice) {
            toast("Payment pending. Ask patient to clear invoice before assignment.");
            return;
        }

        BottomSheetDialog dialog = new BottomSheetDialog(requireContext(), R.style.BottomSheetTheme);
        View sheet = LayoutInflater.from(requireContext()).inflate(R.layout.dialog_admin_assign, null);
        dialog.setContentView(sheet);

        EditText etPatient = sheet.findViewById(R.id.etAssignPatientId);
        Spinner spDoctor = sheet.findViewById(R.id.spAssignDoctor);
        EditText etNotes = sheet.findViewById(R.id.etAssignNotes);
        TextView btnCancel = sheet.findViewById(R.id.btnAssignCancel);
        TextView btnSave = sheet.findViewById(R.id.btnAssignSave);

        if (etPatient != null) {
            etPatient.setText(selectedPatientId);
            etPatient.setEnabled(false);
        }

        // ✅ Spinner shows "Dr Name — Dept" but we SAVE the doctorId
        loadDoctorsIntoSpinner(spDoctor);

        if (btnCancel != null) btnCancel.setOnClickListener(v -> dialog.dismiss());

        if (btnSave != null) btnSave.setOnClickListener(v -> {
            String pid = safe(etPatient);
            String notes = safe(etNotes);

            DoctorItem selected = null;
            if (spDoctor != null && spDoctor.getSelectedItem() instanceof DoctorItem) {
                selected = (DoctorItem) spDoctor.getSelectedItem();
            }
            String docId = (selected != null) ? selected.id : "";

            if (pid.isEmpty() || docId.isEmpty() || "NO_DOCTORS".equals(docId)) {
                toast("Patient and Doctor required");
                return;
            }

            assignPatient(pid, docId, notes, dialog);
        });

        dialog.show();
    }

    static class DoctorItem {
        String id;
        String name;
        String dept;

        @NonNull
        @Override
        public String toString() {
            String n = (name == null || name.trim().isEmpty()) ? id : name.trim();
            String d = (dept == null || dept.trim().isEmpty()) ? "" : (" — " + dept.trim());
            return n + d;
        }
    }

    private void loadDoctorsIntoSpinner(Spinner spDoctor) {
        if (spDoctor == null || !isAdded()) return;

        DatabaseReference ref = FirebaseDatabase.getInstance()
                .getReference("users")
                .child("doctors");

        ref.addListenerForSingleValueEvent(new ValueEventListener() {
            @Override
            public void onDataChange(@NonNull DataSnapshot snapshot) {
                if (!isAdded()) return;

                List<DoctorItem> docs = new ArrayList<>();

                for (DataSnapshot child : snapshot.getChildren()) {
                    String id = child.getKey();
                    if (id == null) continue;

                    Boolean active = child.child("active").getValue(Boolean.class);
                    if (active != null && !active) continue;

                    DoctorItem d = new DoctorItem();
                    d.id = id;
                    d.name = child.child("fullName").getValue(String.class);
                    d.dept = child.child("department").getValue(String.class);

                    docs.add(d);
                }

                if (docs.isEmpty()) {
                    DoctorItem none = new DoctorItem();
                    none.id = "NO_DOCTORS";
                    none.name = "No doctors found";
                    none.dept = "";
                    docs.add(none);
                }

                ArrayAdapter<DoctorItem> ad = new ArrayAdapter<>(
                        requireContext(),
                        android.R.layout.simple_spinner_dropdown_item,
                        docs
                );
                spDoctor.setAdapter(ad);
            }

            @Override public void onCancelled(@NonNull DatabaseError error) { }
        });
    }

    @SuppressWarnings("unchecked")
    private void assignPatient(String patientId, String doctorId, String notes, BottomSheetDialog dialog) {
        DatabaseReference root = FirebaseDatabase.getInstance().getReference();
        DatabaseReference patientRef = root.child("patients_all").child(patientId);

        patientRef.get().addOnSuccessListener(snapshot -> {
            if (!snapshot.exists()) {
                toast("Patient not found");
                return;
            }
            if (pendingMap.containsKey(patientId) && Boolean.TRUE.equals(pendingMap.get(patientId))) {
                toast("Payment pending. Ask patient to clear invoice before assignment.");
                return;
            }

            String oldDoctor = snapshot.child("doctorId").getValue(String.class);
            String activeCaseId = snapshot.child("activeCaseId").getValue(String.class);

            if (TextUtils.isEmpty(activeCaseId)) {
                long now = System.currentTimeMillis();
                activeCaseId = "CASE-" + now;
                Map<String, Object> caseNode = new HashMap<>();
                caseNode.put("caseId", activeCaseId);
                caseNode.put("patientId", patientId);
                caseNode.put("createdAt", now);
                caseNode.put("status", "OPEN");
                caseNode.put("assignedDoctorId", doctorId);
                root.child("cases").child(patientId).child(activeCaseId).setValue(caseNode);
            }

            Map<String, Object> patientData = (Map<String, Object>) snapshot.getValue();
            if (patientData == null) patientData = new HashMap<>();
            patientData.put("doctorId", doctorId);
            patientData.put("activeCaseId", activeCaseId);
            patientData.put("caseStatus", "OPEN");

            Map<String, Object> updates = new HashMap<>();
            updates.put("patients_all/" + patientId + "/doctorId", doctorId);
            updates.put("patients_all/" + patientId + "/activeCaseId", activeCaseId);
            updates.put("patients_all/" + patientId + "/caseStatus", "OPEN");

            updates.put("patient_index/" + patientId + "/doctorId", doctorId);
            updates.put("patient_index/" + patientId + "/activeCaseId", activeCaseId);

            updates.put("patients/" + doctorId + "/" + patientId, patientData);

            if (oldDoctor != null && !oldDoctor.isEmpty() && !oldDoctor.equals(doctorId)) {
                updates.put("patients/" + oldDoctor + "/" + patientId, null);
            }

            updates.put("cases/" + patientId + "/" + activeCaseId + "/assignedDoctorId", doctorId);

            long now = System.currentTimeMillis();
            Map<String, Object> audit = new HashMap<>();
            audit.put("type", "ASSIGNED");
            audit.put("timestamp", now);
            audit.put("doctorId", doctorId);
            audit.put("notes", notes);
            updates.put("audit/" + patientId + "/" + now, audit);

            root.updateChildren(updates)
                    .addOnSuccessListener(v -> {
                        toast("Assigned");
                        if (dialog != null && dialog.isShowing()) dialog.dismiss();
                    })
                    .addOnFailureListener(e -> toast("Failed: " + e.getMessage()));

        }).addOnFailureListener(e -> toast("Error: " + e.getMessage()));
    }

    // --------------------------
    // Payments: Mark Paid (REAL)
    // --------------------------

    private void showMarkPaidDialog(InvoiceRow row) {
        if (!isAdded() || row == null) return;

        if (!"PENDING".equalsIgnoreCase(row.status)) {
            toast("Already paid");
            return;
        }
        if (TextUtils.isEmpty(row.patientId) || TextUtils.isEmpty(row.invoiceId)) {
            toast("Invalid invoice");
            return;
        }

        NumberFormat nf = NumberFormat.getCurrencyInstance(new Locale("en", "IN"));
        String amount = nf.format(row.amountPaise / 100.0);
        String title = "Mark as PAID?";
        String msg = (row.patientName != null && !row.patientName.isEmpty()
                ? row.patientName + " (" + row.patientId + ")"
                : row.patientId)
                + "\nInvoice: " + row.invoiceId
                + "\nAmount: " + amount;

        new AlertDialog.Builder(requireContext())
                .setTitle(title)
                .setMessage(msg)
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Mark Paid", (d, w) -> markInvoicePaid(row))
                .show();
    }

    private void markInvoicePaid(InvoiceRow row) {
        DatabaseReference root = FirebaseDatabase.getInstance().getReference();
        long now = System.currentTimeMillis();

        Map<String, Object> updates = new HashMap<>();
        updates.put("invoices/" + row.patientId + "/" + row.invoiceId + "/status", "PAID");
        updates.put("invoices/" + row.patientId + "/" + row.invoiceId + "/paidAt", now);

        // Audit
        Map<String, Object> audit = new HashMap<>();
        audit.put("type", "INVOICE_PAID");
        audit.put("timestamp", now);
        audit.put("invoiceId", row.invoiceId);
        audit.put("amountPaise", row.amountPaise);
        updates.put("audit/" + row.patientId + "/" + now, audit);

        root.updateChildren(updates)
                .addOnSuccessListener(v -> {
                    // Update revenue (safe, transactional)
                    addRevenue(row.amountPaise);

                    // Pending map refresh (assignment enable)
                    pendingMap.put(row.patientId, false);
                    toast("Marked paid");

                    if (isAssignmentsTab) {
                        applyAssignmentsFilter();
                        updateAssignEnabled();
                    } else {
                        applyPaymentsFilter();
                    }
                })
                .addOnFailureListener(e -> toast("Failed: " + e.getMessage()));
    }

    private void addRevenue(long amountPaise) {
        if (amountPaise <= 0) return;

        DatabaseReference rev = FirebaseDatabase.getInstance().getReference("revenue");
        String dayKey = new SimpleDateFormat("yyyy-MM-dd", Locale.getDefault()).format(new Date());
        String monthKey = new SimpleDateFormat("yyyy-MM", Locale.getDefault()).format(new Date());

        incrementLong(rev.child("daily").child(dayKey), amountPaise);
        incrementLong(rev.child("monthly").child(monthKey), amountPaise);
        incrementLong(rev.child("total"), amountPaise);
    }

    private void incrementLong(DatabaseReference ref, long delta) {
        ref.runTransaction(new Transaction.Handler() {
            @NonNull
            @Override
            public Transaction.Result doTransaction(@NonNull MutableData currentData) {
                Long cur = currentData.getValue(Long.class);
                if (cur == null) cur = 0L;
                currentData.setValue(cur + delta);
                return Transaction.success(currentData);
            }

            @Override
            public void onComplete(@Nullable DatabaseError error, boolean committed, @Nullable DataSnapshot currentData) { }
        });
    }

    // --------------------------
    // Helpers + Models
    // --------------------------

    private String safe(EditText et) {
        return et != null && et.getText() != null ? et.getText().toString().trim() : "";
    }

    private String safeLower(String s) {
        return s == null ? "" : s.toLowerCase(Locale.getDefault());
    }

    private void toast(String msg) {
        if (!isAdded()) return;
        Toast.makeText(requireContext(), msg, Toast.LENGTH_SHORT).show();
    }

    private static class InvoiceRow {
        String patientId;
        String patientName;
        String invoiceId;
        String status;
        long amountPaise;
        long createdAt;
        String notes;
    }

    private static class AssignmentRow {
        String patientId;
        String patientName;
        String doctorId;
        String patientStatus;
        boolean pendingInvoice;
        String activeCaseId;

        boolean isAssigned; // ✅ for ASSIGNED tag
    }

    // --------------------------
    // Adapters
    // --------------------------

    private static class PaymentAdapter extends RecyclerView.Adapter<PaymentAdapter.VH> {
        interface OnMarkPaid { void onClick(InvoiceRow row); }

        private final List<InvoiceRow> items = new ArrayList<>();
        private final OnMarkPaid onMarkPaid;

        PaymentAdapter(OnMarkPaid cb) { this.onMarkPaid = cb; }

        void setItems(List<InvoiceRow> list) {
            items.clear();
            if (list != null) items.addAll(list);
            notifyDataSetChanged();
        }

        @NonNull @Override
        public VH onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            View view = LayoutInflater.from(parent.getContext()).inflate(R.layout.item_payment_row, parent, false);
            return new VH(view, onMarkPaid);
        }

        @Override
        public void onBindViewHolder(@NonNull VH holder, int position) {
            holder.bind(items.get(position));
        }

        @Override public int getItemCount() { return items.size(); }

        static class VH extends RecyclerView.ViewHolder {
            TextView tvTitle, tvSub, tvStatus, tvAction;
            OnMarkPaid cb;

            VH(@NonNull View itemView, OnMarkPaid cb) {
                super(itemView);
                this.cb = cb;
                tvTitle = itemView.findViewById(R.id.tvPayTitle);
                tvSub = itemView.findViewById(R.id.tvPaySub);
                tvStatus = itemView.findViewById(R.id.tvPayStatus);
                tvAction = itemView.findViewById(R.id.tvPayAction);
            }

            void bind(InvoiceRow row) {
                if (row == null) return;

                NumberFormat nf = NumberFormat.getCurrencyInstance(new Locale("en", "IN"));
                String amount = nf.format(row.amountPaise / 100.0);

                String namePart = (row.patientName != null && !row.patientName.isEmpty())
                        ? row.patientName + " • " + row.patientId
                        : row.patientId;

                String invId = (row.invoiceId == null ? "" : row.invoiceId);
                tvTitle.setText(namePart + "  |  " + invId);

                String notes = row.notes == null ? "" : row.notes.trim();
                String notesPart = notes.isEmpty() ? "" : (" • " + notes);

                String datePart = "";
                if (row.createdAt > 0) {
                    datePart = new SimpleDateFormat("dd MMM, HH:mm", Locale.getDefault())
                            .format(new Date(row.createdAt));
                    datePart = " • " + datePart;
                }

                tvSub.setText(amount + datePart + notesPart);

                String st = row.status == null ? "" : row.status.toUpperCase(Locale.getDefault());
                tvStatus.setText(st);

                // ✅ REAL WORLD: no manual mark paid
                tvAction.setVisibility(View.GONE);
            }
        }
    }

    private static class AssignmentAdapter extends RecyclerView.Adapter<AssignmentAdapter.VH> {
        interface OnSelect { void onClick(AssignmentRow row); }

        private final List<AssignmentRow> items = new ArrayList<>();
        private final OnSelect onSelect;
        private final DoctorLabelResolver resolver;
        private String selectedId = "";

        AssignmentAdapter(OnSelect onSelect, DoctorLabelResolver resolver) {
            this.onSelect = onSelect;
            this.resolver = resolver;
        }

        void setItems(List<AssignmentRow> list) {
            items.clear();
            if (list != null) items.addAll(list);
            notifyDataSetChanged();
        }

        void setSelectedId(String id) {
            selectedId = id == null ? "" : id;
            notifyDataSetChanged();
        }

        @NonNull @Override
        public VH onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            View view = LayoutInflater.from(parent.getContext()).inflate(R.layout.item_assignment_row, parent, false);
            return new VH(view, onSelect, resolver);
        }

        @Override
        public void onBindViewHolder(@NonNull VH holder, int position) {
            holder.bind(items.get(position), selectedId);
        }

        @Override public int getItemCount() { return items.size(); }

        static class VH extends RecyclerView.ViewHolder {
            TextView tvTitle, tvSub, tvStatus;
            OnSelect cb;
            DoctorLabelResolver resolver;

            VH(@NonNull View itemView, OnSelect cb, DoctorLabelResolver resolver) {
                super(itemView);
                this.cb = cb;
                this.resolver = resolver;
                tvTitle = itemView.findViewById(R.id.tvAssignTitle);
                tvSub = itemView.findViewById(R.id.tvAssignSub);
                tvStatus = itemView.findViewById(R.id.tvAssignStatus);
            }

            void bind(AssignmentRow row, String selectedId) {
                if (row == null) return;

                String title = (!TextUtils.isEmpty(row.patientName))
                        ? row.patientName + " • " + row.patientId
                        : row.patientId;
                tvTitle.setText(title);

                String docDisplay;
                if (TextUtils.isEmpty(row.doctorId)) {
                    docDisplay = "Unassigned";
                } else {
                    docDisplay = (resolver != null) ? resolver.resolve(row.doctorId) : row.doctorId;
                }

                String caseId = (row.activeCaseId == null || row.activeCaseId.isEmpty()) ? "--" : row.activeCaseId;
                tvSub.setText("Doctor: " + docDisplay + "  •  Case: " + caseId);

                // ✅ Real-world tags: PATIENT_STATUS • ASSIGNED/UNASSIGNED • PAID/UNPAID
                List<String> tags = new ArrayList<>();

                String pt = (row.patientStatus == null) ? "" : row.patientStatus.trim();
                if (!pt.isEmpty()) tags.add(pt.toUpperCase(Locale.getDefault()));

                tags.add(row.isAssigned ? "ASSIGNED" : "UNASSIGNED");
                tags.add(row.pendingInvoice ? "UNPAID" : "PAID");

                tvStatus.setText(TextUtils.join(" • ", tags));

                boolean isSelected = row.patientId != null && row.patientId.equals(selectedId);
                itemView.setAlpha(isSelected ? 1f : 0.75f);
                itemView.setOnClickListener(v -> { if (cb != null) cb.onClick(row); });
            }
        }
    }
}
