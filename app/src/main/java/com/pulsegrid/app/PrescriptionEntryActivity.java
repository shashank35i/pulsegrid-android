package com.pulsegrid.app;

import android.content.SharedPreferences;
import android.os.Bundle;
import android.text.TextUtils;
import android.widget.EditText;
import android.widget.ArrayAdapter;
import android.widget.Toast;
import android.view.LayoutInflater;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.appbar.MaterialToolbar;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.textfield.MaterialAutoCompleteTextView;
import com.google.android.material.textfield.TextInputEditText;
import com.google.firebase.database.DatabaseReference;
import com.google.firebase.database.FirebaseDatabase;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Consumer;

/**
 * Full-screen prescription entry for doctors.
 * Receives patient data via intent extras:
 *  - patientId, patientName, patientAge, patientGender
 */
public class PrescriptionEntryActivity extends AppCompatActivity {

    public static final String EXTRA_PATIENT_ID = "patientId";
    public static final String EXTRA_PATIENT_NAME = "patientName";
    public static final String EXTRA_PATIENT_AGE = "patientAge";
    public static final String EXTRA_PATIENT_GENDER = "patientGender";
    public static final String EXTRA_CASE_ID = "caseId";

    private String patientId;
    private String patientName;
    private int patientAge;
    private String patientGender;
    private String doctorId;
    private String caseId;

    private TextInputEditText etDiagnosis;
    private TextInputEditText etNotes;
    private TextInputEditText etFollow;
    private RecyclerView rvMeds;
    private MedicinesAdapter medicinesAdapter;
    private ArrayAdapter<String> medSuggestionsAdapter;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_prescription_entry);

        patientId = getIntent().getStringExtra(EXTRA_PATIENT_ID);
        patientName = getIntent().getStringExtra(EXTRA_PATIENT_NAME);
        patientAge = getIntent().getIntExtra(EXTRA_PATIENT_AGE, 0);
        patientGender = getIntent().getStringExtra(EXTRA_PATIENT_GENDER);
        caseId = getIntent().getStringExtra(EXTRA_CASE_ID);

        SharedPreferences prefs = getSharedPreferences("UserPrefs", MODE_PRIVATE);
        doctorId = prefs.getString("userId", "");

        if (TextUtils.isEmpty(doctorId) || TextUtils.isEmpty(patientId)) {
            Toast.makeText(this, "Missing doctor/patient info", Toast.LENGTH_LONG).show();
            finish();
            return;
        }

        ((TextInputEditText) findViewById(R.id.etPatientName)).setText(patientName);
        ((TextInputEditText) findViewById(R.id.etPatientId)).setText(patientId);
        ((TextInputEditText) findViewById(R.id.etPatientMeta)).setText(buildMeta());

        etDiagnosis = findViewById(R.id.etRxDiagnosis);
        etNotes = findViewById(R.id.etRxNotes);
        etFollow = findViewById(R.id.etRxFollow);
        rvMeds = findViewById(R.id.rvMeds);

        medSuggestionsAdapter = new ArrayAdapter<>(
                this,
                android.R.layout.simple_dropdown_item_1line,
                getDefaultMedicineList()
        );

        medicinesAdapter = new MedicinesAdapter();
        rvMeds.setLayoutManager(new LinearLayoutManager(this));
        rvMeds.setAdapter(medicinesAdapter);

        MaterialButton btnAddMed = findViewById(R.id.btnAddMedicine);
        btnAddMed.setOnClickListener(v -> medicinesAdapter.addRow());

        MaterialButton btnSave = findViewById(R.id.btnSaveRx);
        btnSave.setOnClickListener(v -> savePrescription());

        MaterialToolbar topBar = findViewById(R.id.topAppBar);
        if (topBar != null) {
            topBar.setNavigationOnClickListener(v -> finish());
        }
    }

    private String buildMeta() {
        String age = patientAge > 0 ? patientAge + "y" : "";
        String gender = TextUtils.isEmpty(patientGender) ? "" : patientGender;
        if (TextUtils.isEmpty(age) && TextUtils.isEmpty(gender)) return "";
        if (TextUtils.isEmpty(age)) return gender;
        if (TextUtils.isEmpty(gender)) return age;
        return age + ", " + gender;
    }

    private void savePrescription() {
        String diagnosis = val(etDiagnosis);
        String notes = val(etNotes);
        String follow = val(etFollow);
        List<Map<String, Object>> meds = medicinesAdapter.buildPayload();

        if (TextUtils.isEmpty(diagnosis) && TextUtils.isEmpty(notes) && meds.isEmpty()) {
            Toast.makeText(this, "Add diagnosis, medicines, or notes", Toast.LENGTH_SHORT).show();
            return;
        }

        SharedPreferences prefs = getSharedPreferences("UserPrefs", MODE_PRIVATE);
        String doctorName = prefs.getString("name", "Dr.");
        String doctorSpec = prefs.getString("department", "General Physician");
        String clinicLine = prefs.getString("location", "Clinic details");
        String regNo = prefs.getString("registrationNo", "Medical registration number not available");

        String ts = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault()).format(new Date());
        String rxId = "RX-" + System.currentTimeMillis();

        Map<String, Object> payload = new HashMap<>();
        payload.put("prescriptionId", rxId);
        payload.put("patientId", patientId);
        payload.put("patientName", patientName);
        payload.put("doctorId", doctorId);
        payload.put("doctorName", doctorName);
        payload.put("doctorSpecialty", doctorSpec);
        payload.put("clinicLine", clinicLine);
        payload.put("registrationNo", regNo);
        payload.put("patientMeta", buildMeta());
        payload.put("patientAge", patientAge > 0 ? String.valueOf(patientAge) : "");
        payload.put("patientGender", patientGender == null ? "" : patientGender);
        payload.put("diagnosis", diagnosis);
        payload.put("notes", notes);
        payload.put("signatureName", doctorName);
        payload.put("timestamp", ts);
        payload.put("timestampMs", System.currentTimeMillis());
        payload.put("followUp", follow);
        payload.put("medicines", meds);

        Map<String, Object> updates = new HashMap<>();
        updates.put("prescriptions/" + doctorId + "/" + patientId + "/" + rxId, payload);
        updates.put("patient_prescriptions/" + patientId + "/" + rxId, payload);

        FirebaseDatabase.getInstance().getReference().updateChildren(updates)
                .addOnSuccessListener(v -> {
                    createInvoiceIfMissing(rxId);
                    Toast.makeText(this, "Prescription saved", Toast.LENGTH_SHORT).show();
                    finish();
                })
                .addOnFailureListener(e -> Toast.makeText(this,
                        "Failed: " + (e != null ? e.getMessage() : "unknown error"), Toast.LENGTH_LONG).show());
    }

    private String val(TextInputEditText et) {
        return et != null && et.getText() != null ? et.getText().toString().trim() : "";
    }

    // ------------------ Adapter for dynamic medicine rows ------------------
        private class MedicinesAdapter extends RecyclerView.Adapter<MedicinesAdapter.MedVH> {
            private final List<MedicineRow> rows = new ArrayList<>();

        MedicinesAdapter() { rows.add(new MedicineRow()); }

        void addRow() {
            rows.add(new MedicineRow());
            notifyItemInserted(rows.size() - 1);
        }

        List<Map<String, Object>> buildPayload() {
            List<Map<String, Object>> out = new ArrayList<>();
            for (MedicineRow r : rows) {
                if (r == null) continue;
                String name = r.name;
                String instr = r.instruction;
                if (TextUtils.isEmpty(name)) continue;
                Map<String, Object> m = new HashMap<>();
                m.put("name", name);
                m.put("instruction", instr);
                out.add(m);
            }
            return out;
        }

        @NonNull
        @Override
        public MedVH onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            android.view.View v = LayoutInflater.from(parent.getContext())
                    .inflate(R.layout.item_medicine_entry, parent, false);
            return new MedVH(v);
        }

        @Override
        public void onBindViewHolder(@NonNull MedVH holder, int position) {
            MedicineRow row = rows.get(position);
            if (row == null) return;

            if (!TextUtils.equals(holder.nameEt.getText(), row.name)) {
                holder.nameEt.setText(row.name);
            }
            if (!TextUtils.equals(holder.instructionEt.getText(), row.instruction)) {
                holder.instructionEt.setText(row.instruction);
            }

            holder.nameEt.addTextChangedListener(new SimpleWatcher(s -> row.name = s));
            holder.instructionEt.addTextChangedListener(new SimpleWatcher(s -> row.instruction = s));

            holder.nameEt.setAdapter(medSuggestionsAdapter);
            holder.nameEt.setThreshold(1);
        }

        @Override
        public int getItemCount() {
            return rows.size();
        }

        class MedVH extends RecyclerView.ViewHolder {
            final MaterialAutoCompleteTextView nameEt;
            final EditText instructionEt;

            MedVH(@NonNull android.view.View itemView) {
                super(itemView);
                nameEt = itemView.findViewById(R.id.etMedName);
                instructionEt = itemView.findViewById(R.id.etMedInstruction);
            }
        }

        private static class MedicineRow {
            String name = "";
            String instruction = "";
        }

        private static class SimpleWatcher implements android.text.TextWatcher {
            private final java.util.function.Consumer<String> consumer;
            SimpleWatcher(java.util.function.Consumer<String> consumer) { this.consumer = consumer; }
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) { consumer.accept(s.toString()); }
            @Override public void afterTextChanged(android.text.Editable s) {}
        }
    }

    private List<String> getDefaultMedicineList() {
        // lightweight curated list; ideally fetch from DB / prefs
        return java.util.Arrays.asList(
                "Paracetamol 500mg",
                "Amoxicillin 500mg",
                "Azithromycin 500mg",
                "Cefixime 200mg",
                "Ibuprofen 400mg",
                "Pantoprazole 40mg",
                "Metformin 500mg",
                "Aspirin 75mg",
                "Atorvastatin 10mg",
                "Omeprazole 20mg",
                "ORS Sachet",
                "Vitamin D3 60k"
        );
    }

    private void createInvoiceIfMissing(@NonNull String rxId) {
        DatabaseReference invRef = FirebaseDatabase.getInstance()
                .getReference("invoices")
                .child(patientId)
                .child(rxId);

        invRef.get().addOnSuccessListener(snap -> {
            if (snap.exists()) return;

            long amountPaise = 50000; // default consult fee: ₹500
            long now = System.currentTimeMillis();

            Map<String, Object> invoice = new HashMap<>();
            invoice.put("invoiceId", rxId);
            invoice.put("prescriptionId", rxId);
            invoice.put("patientId", patientId);
            invoice.put("doctorId", doctorId);
            invoice.put("amountPaise", amountPaise);
            invoice.put("status", "PENDING");
            invoice.put("createdAt", now);
            invoice.put("notes", "Consultation fee for prescription " + rxId);

            Map<String, Object> updates = new HashMap<>();
            updates.put("invoices/" + patientId + "/" + rxId, invoice);
            FirebaseDatabase.getInstance().getReference().updateChildren(updates);
        });
    }
}
