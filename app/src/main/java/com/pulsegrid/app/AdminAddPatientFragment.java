package com.pulsegrid.app;

import android.os.Bundle;
import android.text.TextUtils;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;

import com.google.firebase.database.DataSnapshot;
import com.google.firebase.database.DatabaseError;
import com.google.firebase.database.DatabaseReference;
import com.google.firebase.database.FirebaseDatabase;
import com.google.firebase.database.MutableData;
import com.google.firebase.database.Transaction;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

public class AdminAddPatientFragment extends Fragment {

    private EditText etPatientId, etFullName, etPhone, etAge, etGender, etDob, etBloodGroup, etAddress;
    private EditText etWardRoom, etChiefComplaint, etInitialInvoice, etNotes;

    private View btnSave;

    // counter node: stores "last issued" 10-digit patient id
    private static final String COUNTER_PATH = "counters/patientSeq10";
    private static final long FIRST_PATIENT_ID = 1234567891L;

    private interface DoneCallback { void done(); }

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater,
                             @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        return inflater.inflate(R.layout.frag_admin_add_patient, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);

        View btnBack = view.findViewById(R.id.btnBack);
        btnSave = view.findViewById(R.id.btnSave);

        etPatientId = view.findViewById(R.id.etPatientId);
        etFullName = view.findViewById(R.id.etFullName);
        etPhone = view.findViewById(R.id.etPhone);
        etAge = view.findViewById(R.id.etAge);
        etGender = view.findViewById(R.id.etGender);
        etDob = view.findViewById(R.id.etDob);
        etBloodGroup = view.findViewById(R.id.etBloodGroup);
        etAddress = view.findViewById(R.id.etAddress);

        etWardRoom = view.findViewById(R.id.etWardRoom);
        etChiefComplaint = view.findViewById(R.id.etChiefComplaint);
        etInitialInvoice = view.findViewById(R.id.etInitialInvoice);
        etNotes = view.findViewById(R.id.etNotes);

        if (btnBack != null) {
            btnBack.setOnClickListener(v ->
                    requireActivity().getSupportFragmentManager().popBackStack()
            );
        }

        // ✅ Admin should NOT type patientId
        if (etPatientId != null) {
            etPatientId.setEnabled(false);
            etPatientId.setFocusable(false);
            etPatientId.setHint("Auto-generated");
        }

        // ✅ show next id immediately in field
        previewNextPatientId();

        if (btnSave != null) {
            btnSave.setOnClickListener(v -> onSave());
        }
    }

    private void previewNextPatientId() {
        if (!isAdded() || etPatientId == null) return;

        DatabaseReference seqRef = FirebaseDatabase.getInstance().getReference(COUNTER_PATH);

        seqRef.get().addOnSuccessListener(snap -> {
            Long lastIssued = snap.getValue(Long.class);

            long next = (lastIssued == null) ? FIRST_PATIENT_ID : (lastIssued + 1L);

            // must be 10 digits
            if (next < 1000000000L || next > 9999999999L) {
                etPatientId.setText("—");
                return;
            }

            etPatientId.setText(String.valueOf(next)); // ✅ shows in field
        }).addOnFailureListener(e -> {
            etPatientId.setText("—");
        });
    }
    private void createPatientAutoId10Digits(
            @NonNull String name,
            @NonNull String phoneDigits,
            @Nullable String notes,
            long invoicePaise,
            @Nullable Integer age,
            @Nullable String gender,
            @Nullable String dob,
            @Nullable String bloodGroup,
            @Nullable String address,
            @Nullable String wardRoom,
            @Nullable String chiefComplaint,
            @NonNull DoneCallback onDone
    ) {
        DatabaseReference root = FirebaseDatabase.getInstance().getReference();
        long now = System.currentTimeMillis();
        String caseId = "CASE-" + now;

        // allocate an unused sequential patient id (10 digits), then create patient
        allocateUniquePatientId10Digits(root, 0, new IdCallback() {
            @Override
            public void onOk(@NonNull String patientId) {

                // ✅ show final issued id in UI field
                if (etPatientId != null) etPatientId.setText(patientId);

                // ✅ optional random 10-digit public id (shareable token)
                String publicId = generateRandom10Digits();

                // ---------- patient master ----------
                Map<String, Object> patient = new HashMap<>();
                patient.put("patientId", patientId);     // sequential 10-digit internal ID
                patient.put("publicId", publicId);       // random 10-digit token (optional)
                patient.put("fullName", name);
                patient.put("phone", phoneDigits);

                if (age != null) patient.put("age", age);
                if (!isEmpty(gender)) patient.put("gender", gender);
                if (!isEmpty(dob)) patient.put("dob", dob);
                if (!isEmpty(bloodGroup)) patient.put("bloodGroup", bloodGroup);
                if (!isEmpty(address)) patient.put("address", address);

                patient.put("status", "ACTIVE");
                patient.put("admittedAt", now);

                patient.put("doctorId", "");
                patient.put("activeCaseId", caseId);
                patient.put("caseStatus", "OPEN");
                patient.put("wardRoom", isEmpty(wardRoom) ? "" : wardRoom);
                patient.put("diagnosis", "");

                // ---------- auth: PHONE_LAST4 ----------
                String last4 = phoneDigits.length() >= 4
                        ? phoneDigits.substring(phoneDigits.length() - 4)
                        : phoneDigits;
                String verifierHash = sha256(last4);

                Map<String, Object> auth = new HashMap<>();
                auth.put("doctorId", "");
                auth.put("patientId", patientId);
                auth.put("verifierType", "PHONE_LAST4");
                auth.put("verifierValueHash", verifierHash);
                auth.put("createdAtMs", now);

                // ---------- case ----------
                Map<String, Object> caseNode = new HashMap<>();
                caseNode.put("caseId", caseId);
                caseNode.put("patientId", patientId);
                caseNode.put("createdAt", now);
                caseNode.put("status", "OPEN");
                caseNode.put("assignedDoctorId", "");
                caseNode.put("chiefComplaint", isEmpty(chiefComplaint) ? "" : chiefComplaint);
                caseNode.put("admissionNotes", isEmpty(notes) ? "" : notes);
                caseNode.put("severity", "NORMAL");
                caseNode.put("diagnosis", "");

                // ---------- multi-path update ----------
                Map<String, Object> updates = new HashMap<>();
                updates.put("patients_all/" + patientId, patient);
                updates.put("patient_auth/" + patientId, auth);
                updates.put("patient_index/" + patientId + "/doctorId", "");
                updates.put("patient_index/" + patientId + "/activeCaseId", caseId);
                updates.put("cases/" + patientId + "/" + caseId, caseNode);

                // optional invoice
                if (invoicePaise > 0) {
                    String invId = "INV-" + now;
                    Map<String, Object> inv = new HashMap<>();
                    inv.put("invoiceId", invId);
                    inv.put("patientId", patientId);
                    inv.put("amountPaise", invoicePaise);
                    inv.put("status", "PENDING");
                    inv.put("createdAt", now);
                    inv.put("notes", isEmpty(notes) ? "" : notes);
                    inv.put("caseId", caseId);
                    updates.put("invoices/" + patientId + "/" + invId, inv);
                }

                Map<String, Object> audit = new HashMap<>();
                audit.put("type", "PATIENT_CREATED");
                audit.put("timestamp", now);
                audit.put("meta", "Created via admin");
                updates.put("audit/" + patientId + "/" + now, audit);

                root.updateChildren(updates)
                        .addOnSuccessListener(v -> {
                            onDone.done();
                            toast("Patient created: " + patientId);

                            previewNextPatientId();
                            requireActivity().getSupportFragmentManager().popBackStack();
                        })
                        .addOnFailureListener(e -> {
                            onDone.done();
                            toast("Failed: " + e.getMessage());

                            // counter already advanced, so preview will move forward
                            previewNextPatientId();
                        });
            }

            @Override
            public void onFail(@NonNull String message) {
                onDone.done();
                toast(message);
                previewNextPatientId();
            }
        });
    }

    /** Callback for allocated id */
    private interface IdCallback {
        void onOk(@NonNull String patientId);
        void onFail(@NonNull String message);
    }

    /**
     * Allocates a 10-digit sequential patient ID from counters/patientSeq10,
     * then verifies it does NOT already exist in patients_all/<id>.
     * If it exists (due to old data/counter reset), it retries (counter advances again).
     */
    private void allocateUniquePatientId10Digits(
            @NonNull DatabaseReference root,
            int attempt,
            @NonNull IdCallback cb
    ) {
        final int MAX_ATTEMPTS = 25;
        if (!isAdded()) return;

        if (attempt >= MAX_ATTEMPTS) {
            cb.onFail("Failed to generate unique Patient ID (too many retries). Check counters/patientSeq10.");
            return;
        }

        DatabaseReference seqRef = root.child("counters").child("patientSeq10");

        // 1) allocate using atomic transaction
        seqRef.runTransaction(new Transaction.Handler() {
            @NonNull
            @Override
            public Transaction.Result doTransaction(@NonNull MutableData currentData) {
                Long lastIssued = currentData.getValue(Long.class);
                long next = (lastIssued == null) ? FIRST_PATIENT_ID : (lastIssued + 1L);

                // must be 10 digits
                if (next < 1000000000L || next > 9999999999L) {
                    return Transaction.abort();
                }

                currentData.setValue(next);
                return Transaction.success(currentData);
            }

            @Override
            public void onComplete(@Nullable DatabaseError error, boolean committed, @Nullable DataSnapshot currentData) {
                if (!isAdded()) return;

                if (error != null || !committed || currentData == null) {
                    cb.onFail("Failed to generate Patient ID: " + (error != null ? error.getMessage() : "Try again"));
                    return;
                }

                Long issued = currentData.getValue(Long.class);
                if (issued == null) {
                    cb.onFail("Failed to generate Patient ID");
                    return;
                }

                String candidateId = String.valueOf(issued);

                // 2) verify candidate is not already used in patients_all
                root.child("patients_all").child(candidateId).get()
                        .addOnSuccessListener(snap -> {
                            if (snap.exists()) {
                                // collision from old data/counter reset -> retry (counter already moved forward)
                                allocateUniquePatientId10Digits(root, attempt + 1, cb);
                            } else {
                                cb.onOk(candidateId);
                            }
                        })
                        .addOnFailureListener(e -> cb.onFail("ID check failed: " + e.getMessage()));
            }
        });
    }

    private void onSave() {
        if (!isAdded()) return;

        String name = safe(etFullName);
        String phone = safe(etPhone);
        String ageStr = safe(etAge);
        String gender = safe(etGender);
        String dob = safe(etDob);
        String blood = safe(etBloodGroup);
        String address = safe(etAddress);

        String wardRoom = safe(etWardRoom);
        String chiefComplaint = safe(etChiefComplaint);
        String notes = safe(etNotes);

        String invoiceStr = safe(etInitialInvoice);
        long invoicePaise = 0L;
        if (!TextUtils.isEmpty(invoiceStr)) {
            try {
                double amt = Double.parseDouble(invoiceStr);
                invoicePaise = Math.round(amt * 100.0);
            } catch (Exception ignored) {}
        }

        // ✅ validations
        if (TextUtils.isEmpty(name)) { toast("Full name required"); return; }

        String digitsOnly = phone.replaceAll("[^0-9]", "");
        if (digitsOnly.length() < 10) { toast("Enter valid phone number"); return; }

        Integer age = null;
        if (!TextUtils.isEmpty(ageStr)) {
            try { age = Integer.parseInt(ageStr); } catch (Exception ignored) {}
            if (age != null && (age < 0 || age > 120)) { toast("Age looks invalid"); return; }
        }

        // ✅ disable save to prevent double taps
        if (btnSave != null) btnSave.setEnabled(false);

        createPatientAutoId10Digits(
                name,
                digitsOnly,
                notes,
                invoicePaise,
                age,
                gender,
                dob,
                blood,
                address,
                wardRoom,
                chiefComplaint,
                () -> { if (btnSave != null) btnSave.setEnabled(true); }
        );
    }



    private String generateRandom10Digits() {
        long min = 1000000000L;
        long max = 9999999999L;
        long val = min + (long) (Math.random() * (max - min + 1));
        return String.valueOf(val);
    }

    private boolean isEmpty(String s) {
        return s == null || s.trim().isEmpty();
    }

    private String safe(EditText et) {
        return et != null && et.getText() != null ? et.getText().toString().trim() : "";
    }

    private void toast(String msg) {
        if (!isAdded()) return;
        Toast.makeText(requireContext(), msg, Toast.LENGTH_SHORT).show();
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
}
