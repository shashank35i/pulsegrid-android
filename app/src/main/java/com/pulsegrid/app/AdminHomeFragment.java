package com.pulsegrid.app;

import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;

import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.google.firebase.database.DataSnapshot;
import com.google.firebase.database.DatabaseError;
import com.google.firebase.database.DatabaseReference;
import com.google.firebase.database.FirebaseDatabase;
import com.google.firebase.database.ValueEventListener;
import com.google.firebase.database.Query;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.text.NumberFormat;


public class AdminHomeFragment extends Fragment {

    private TextView tvRevToday;
    private TextView tvRevMonth;
    private TextView tvRevTotal;
    private TextView tvRevenueUpdated;
    private ValueEventListener revDayListener;
    private ValueEventListener revMonthListener;
    private ValueEventListener revTotalListener;
    private TextView tvActivePatients;
    private TextView tvUnpaidInvoices;
    private TextView tvDischargedToday;
    private ValueEventListener activeListener;
    private ValueEventListener unpaidListener;
    private ValueEventListener dischargedListener;
    private com.google.firebase.database.Query activeQuery;
    private com.google.firebase.database.Query dischargedQuery;

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater,
                             @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        View view = inflater.inflate(R.layout.frag_admin_home, container, false);
        View btnAdd = view.findViewById(R.id.btnAddPatient);
        View btnPending = view.findViewById(R.id.btnPendingRegs);

        if (btnAdd != null) {
            btnAdd.setOnClickListener(v -> openAddPatientScreen());
        }
        if (btnPending != null) {
            btnPending.setOnClickListener(v -> openPendingRegistrations());
        }
        tvRevToday = view.findViewById(R.id.tvRevToday);
        tvRevMonth = view.findViewById(R.id.tvRevMonth);
        tvRevTotal = view.findViewById(R.id.tvRevTotal);
        tvRevenueUpdated = view.findViewById(R.id.tvRevenueUpdated);
        tvActivePatients = view.findViewById(R.id.tvActivePatients);
        tvUnpaidInvoices = view.findViewById(R.id.tvUnpaidInvoices);
        tvDischargedToday = view.findViewById(R.id.tvDischargedToday);
        attachRevenueListeners();
        attachCounters();
        return view;
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        detachRevenueListeners();
        detachCounters();
    }
    private void openAddPatientScreen() {
        int hostId = ((View) requireView().getParent()).getId(); // ✅ gets your real container id

        requireActivity().getSupportFragmentManager()
                .beginTransaction()
                .replace(hostId, new AdminAddPatientFragment())
                .addToBackStack("AdminAddPatient")
                .commit();
    }

    private void openPendingRegistrations() {
        int hostId = ((View) requireView().getParent()).getId();
        requireActivity().getSupportFragmentManager()
                .beginTransaction()
                .replace(hostId, new AdminPendingFragment())
                .addToBackStack("AdminPending")
                .commit();
    }

    private void attachRevenueListeners() {
        DatabaseReference base = FirebaseDatabase.getInstance().getReference("revenue");
        String dayKey = new SimpleDateFormat("yyyy-MM-dd", Locale.getDefault()).format(new Date());
        String monthKey = new SimpleDateFormat("yyyy-MM", Locale.getDefault()).format(new Date());

        revDayListener = base.child("daily").child(dayKey).addValueEventListener(new ValueEventListener() {
            @Override public void onDataChange(@NonNull DataSnapshot snapshot) { updateRevText(tvRevToday, snapshot.getValue(Long.class)); }
            @Override public void onCancelled(@NonNull DatabaseError error) { }
        });
        revMonthListener = base.child("monthly").child(monthKey).addValueEventListener(new ValueEventListener() {
            @Override public void onDataChange(@NonNull DataSnapshot snapshot) { updateRevText(tvRevMonth, snapshot.getValue(Long.class)); }
            @Override public void onCancelled(@NonNull DatabaseError error) { }
        });
        revTotalListener = base.child("total").addValueEventListener(new ValueEventListener() {
            @Override public void onDataChange(@NonNull DataSnapshot snapshot) { updateRevText(tvRevTotal, snapshot.getValue(Long.class)); }
            @Override public void onCancelled(@NonNull DatabaseError error) { }
        });
        if (tvRevenueUpdated != null) {
            tvRevenueUpdated.setText("Live • " + new SimpleDateFormat("HH:mm", Locale.getDefault()).format(new Date()));
        }
    }

    private void detachRevenueListeners() {
        DatabaseReference base = FirebaseDatabase.getInstance().getReference("revenue");
        String dayKey = new SimpleDateFormat("yyyy-MM-dd", Locale.getDefault()).format(new Date());
        String monthKey = new SimpleDateFormat("yyyy-MM", Locale.getDefault()).format(new Date());
        if (revDayListener != null) base.child("daily").child(dayKey).removeEventListener(revDayListener);
        if (revMonthListener != null) base.child("monthly").child(monthKey).removeEventListener(revMonthListener);
        if (revTotalListener != null) base.child("total").removeEventListener(revTotalListener);
    }

    private void updateRevText(TextView tv, Long paise) {
        if (tv == null) return;
        long value = paise == null ? 0L : paise;
        NumberFormat nf = NumberFormat.getCurrencyInstance(new Locale("en", "IN"));
        tv.setText(nf.format(value / 100.0));
    }

    private void attachCounters() {
        DatabaseReference patientsAll = FirebaseDatabase.getInstance().getReference("patients_all");
        activeQuery = patientsAll.orderByChild("status").equalTo("ACTIVE");
        activeListener = activeQuery.addValueEventListener(new ValueEventListener() {
                    @Override public void onDataChange(@NonNull DataSnapshot snapshot) {
                        long count = snapshot.getChildrenCount();
                        if (tvActivePatients != null) tvActivePatients.setText(String.valueOf(count));
                    }
                    @Override public void onCancelled(@NonNull DatabaseError error) { }
                });

        long startOfDay = startOfTodayMs();
        dischargedQuery = patientsAll.orderByChild("status").equalTo("DISCHARGED");
        dischargedListener = dischargedQuery.addValueEventListener(new ValueEventListener() {
                    @Override public void onDataChange(@NonNull DataSnapshot snapshot) {
                        long count = 0;
                        for (DataSnapshot child : snapshot.getChildren()) {
                            Long ts = child.child("dischargedAt").getValue(Long.class);
                            if (ts != null && ts >= startOfDay) count++;
                        }
                        if (tvDischargedToday != null) tvDischargedToday.setText(String.valueOf(count));
                    }
                    @Override public void onCancelled(@NonNull DatabaseError error) { }
                });

        DatabaseReference invoicesRoot = FirebaseDatabase.getInstance().getReference("invoices");
        unpaidListener = invoicesRoot.addValueEventListener(new ValueEventListener() {
            @Override public void onDataChange(@NonNull DataSnapshot snapshot) {
                long count = 0;
                for (DataSnapshot patient : snapshot.getChildren()) {
                    for (DataSnapshot inv : patient.getChildren()) {
                        String status = inv.child("status").getValue(String.class);
                        if ("PENDING".equalsIgnoreCase(status)) count++;
                    }
                }
                if (tvUnpaidInvoices != null) tvUnpaidInvoices.setText(String.valueOf(count));
            }
            @Override public void onCancelled(@NonNull DatabaseError error) { }
        });
    }

    private void detachCounters() {
        if (activeQuery != null && activeListener != null) activeQuery.removeEventListener(activeListener);
        if (dischargedQuery != null && dischargedListener != null) dischargedQuery.removeEventListener(dischargedListener);
        DatabaseReference invoicesRoot = FirebaseDatabase.getInstance().getReference("invoices");
        if (unpaidListener != null) invoicesRoot.removeEventListener(unpaidListener);
    }

    private long startOfTodayMs() {
        java.util.Calendar cal = java.util.Calendar.getInstance();
        cal.set(java.util.Calendar.HOUR_OF_DAY, 0);
        cal.set(java.util.Calendar.MINUTE, 0);
        cal.set(java.util.Calendar.SECOND, 0);
        cal.set(java.util.Calendar.MILLISECOND, 0);
        return cal.getTimeInMillis();
    }

    private void showAddPatientSheet() {
        if (!isAdded()) return;
        BottomSheetDialog dialog = new BottomSheetDialog(requireContext(), R.style.BottomSheetTheme);
        View sheet = LayoutInflater.from(requireContext()).inflate(R.layout.dialog_admin_add_patient, null);
        dialog.setContentView(sheet);

        EditText etPatientId = sheet.findViewById(R.id.etPatientId);
        EditText etFullName = sheet.findViewById(R.id.etFullName);
        EditText etAge = sheet.findViewById(R.id.etAge);
        EditText etGender = sheet.findViewById(R.id.etGender);
        EditText etDob = sheet.findViewById(R.id.etDob);
        EditText etBlood = sheet.findViewById(R.id.etBloodGroup);
        EditText etAddress = sheet.findViewById(R.id.etAddress);
        EditText etPhone = sheet.findViewById(R.id.etPhone);
        EditText etInitialInvoice = sheet.findViewById(R.id.etInitialInvoice);
        EditText etNotes = sheet.findViewById(R.id.etNotes);
        TextView btnCancel = sheet.findViewById(R.id.btnCancel);
        TextView btnSave = sheet.findViewById(R.id.btnSave);

        btnCancel.setOnClickListener(v -> dialog.dismiss());
        btnSave.setOnClickListener(v -> {
            String patientId = safe(etPatientId);
            String name = safe(etFullName);
            String ageStr = safe(etAge);
            String gender = safe(etGender);
            String dob = safe(etDob);
            String blood = safe(etBlood);
            String address = safe(etAddress);
            String phone = safe(etPhone);
            String notes = safe(etNotes);
            String invoiceStr = safe(etInitialInvoice);
            long invoicePaise = 0;
            if (!invoiceStr.isEmpty()) {
                try {
                    double amt = Double.parseDouble(invoiceStr);
                    invoicePaise = Math.round(amt * 100);
                } catch (NumberFormatException ignored) { }
            }

            if (patientId.isEmpty()) {
                toast("Patient ID required");
                return;
            }
            if (name.isEmpty()) {
                toast("Full name required");
                return;
            }
            if (phone.length() < 4) {
                toast("Phone must have at least 4 digits");
                return;
            }
            Integer age = null;
            if (!ageStr.isEmpty()) {
                try { age = Integer.parseInt(ageStr); } catch (NumberFormatException ignored) { }
            }
            createPatient(patientId, name, phone, notes, invoicePaise, dialog,
                    age, gender, dob, blood, address);
        });

        dialog.show();
    }

    private void createPatient(String patientId, String name, String phone, String notes, long invoicePaise,
                               BottomSheetDialog dialog, @Nullable Integer age, @Nullable String gender,
                               @Nullable String dob, @Nullable String bloodGroup, @Nullable String address) {
        DatabaseReference root = FirebaseDatabase.getInstance().getReference();
        long now = System.currentTimeMillis();
        String today = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault()).format(new Date(now));

        Map<String, Object> patient = new HashMap<>();
        patient.put("patientId", patientId);
        patient.put("fullName", name);
        patient.put("phone", phone);
        if (age != null) patient.put("age", age);
        if (gender != null && !gender.isEmpty()) patient.put("gender", gender);
        if (dob != null && !dob.isEmpty()) patient.put("dob", dob);
        if (bloodGroup != null && !bloodGroup.isEmpty()) patient.put("bloodGroup", bloodGroup);
        if (address != null && !address.isEmpty()) patient.put("address", address);
        patient.put("status", "ACTIVE");
        patient.put("admittedAt", now);
        patient.put("doctorId", "");
        patient.put("wardRoom", "");
        patient.put("diagnosis", "");
        patient.put("labTech", "");
        String caseId = "CASE-" + now;
        patient.put("activeCaseId", caseId);
        patient.put("caseStatus", "OPEN");

        String last4 = phone.substring(phone.length() - 4);
        String verifierHash = sha256(last4);

        Map<String, Object> updates = new HashMap<>();
        updates.put("patients_all/" + patientId, patient);

        Map<String, Object> auth = new HashMap<>();
        auth.put("doctorId", "");
        auth.put("patientId", patientId);
        auth.put("verifierType", "PHONE_LAST4");
        auth.put("verifierValueHash", verifierHash);
        auth.put("createdAtMs", now);
        updates.put("patient_auth/" + patientId, auth);

        updates.put("patient_index/" + patientId + "/doctorId", "");
        updates.put("patient_index/" + patientId + "/activeCaseId", caseId);

        Map<String, Object> caseNode = new HashMap<>();
        caseNode.put("caseId", caseId);
        caseNode.put("patientId", patientId);
        caseNode.put("createdAt", now);
        caseNode.put("status", "OPEN");
        caseNode.put("assignedDoctorId", "");
        updates.put("cases/" + patientId + "/" + caseId, caseNode);

        if (invoicePaise > 0) {
            String invId = "INV-" + now;
            Map<String, Object> inv = new HashMap<>();
            inv.put("invoiceId", invId);
            inv.put("patientId", patientId);
            inv.put("amountPaise", invoicePaise);
            inv.put("status", "PENDING");
            inv.put("createdAt", now);
            inv.put("notes", notes);
            inv.put("caseId", caseId);
            updates.put("invoices/" + patientId + "/" + invId, inv);
        }

        Map<String, Object> audit = new HashMap<>();
        audit.put("type", "PATIENT_CREATED");
        audit.put("timestamp", now);
        audit.put("meta", "Created via admin");
        updates.put("audit/" + patientId + "/"+ now, audit);

        root.updateChildren(updates)
                .addOnSuccessListener(v -> {
                    toast("Patient saved");
                    if (dialog != null && dialog.isShowing()) dialog.dismiss();
                })
                .addOnFailureListener(e -> toast("Failed: " + e.getMessage()));
    }

    private String sha256(String input) {
        if (input == null) return "";
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hash = digest.digest(input.getBytes(StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder();
            for (byte b : hash) {
                String hex = Integer.toHexString(0xff & b);
                if (hex.length() == 1) sb.append('0');
                sb.append(hex);
            }
            return sb.toString();
        } catch (NoSuchAlgorithmException e) {
            return "";
        }
    }

    private String safe(EditText et) {
        return et != null && et.getText() != null ? et.getText().toString().trim() : "";
    }

    private void toast(String msg) {
        if (!isAdded()) return;
        Toast.makeText(requireContext(), msg, Toast.LENGTH_SHORT).show();
    }
}
