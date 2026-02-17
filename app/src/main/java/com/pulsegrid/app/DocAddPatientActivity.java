package com.pulsegrid.app;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.util.Log;
import android.text.InputFilter;
import android.text.InputType;
import android.text.method.DigitsKeyListener;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ArrayAdapter;
import android.widget.EditText;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;

import com.google.firebase.database.DatabaseReference;
import com.google.firebase.database.FirebaseDatabase;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;

public class DocAddPatientActivity extends AppCompatActivity {
    private static final String PREFS_NAME = "UserPrefs";
    private static final String TAG = "DocAddPatientActivity";
    private EditText etPatientId, etFullName, etAge, etPhone, etWard, etDiagnosis;
    private Spinner spGender;
    private DatabaseReference dbRef;

    // Patient model
    public static class Patient {
        public String patientId;
        public String fullName;
        public int age;
        public String gender;
        public String contactNumber;
        public String wardRoom;
        public String diagnosis;
        public String doctorId;
        public String photoUrl;
        public Patient() {}
    }

    // Custom ArrayAdapter for Spinner
    private class GenderAdapter extends ArrayAdapter<CharSequence> {
        public GenderAdapter(Context context, int resource, CharSequence[] objects) {
            super(context, resource, objects);
        }

        @NonNull
        @Override
        public View getView(int position, @Nullable View convertView, @NonNull ViewGroup parent) {
            return createView(position, convertView, parent, R.layout.spinner_selected_item);
        }

        @Override
        public View getDropDownView(int position, @Nullable View convertView, @NonNull ViewGroup parent) {
            return createView(position, convertView, parent, R.layout.spinner_dropdown_item);
        }

        private View createView(int position, @Nullable View convertView, @NonNull ViewGroup parent, int layoutId) {
            if (convertView == null) {
                convertView = LayoutInflater.from(getContext()).inflate(layoutId, parent, false);
            }
            if (layoutId == R.layout.spinner_selected_item) {
                TextView textView = convertView.findViewById(R.id.spinner_text);
                ImageView arrow = convertView.findViewById(R.id.spinner_arrow);
                String item = getItem(position).toString();
                textView.setText(item);
                textView.setTextColor(ContextCompat.getColor(getContext(),
                        item.equals("Select gender") ? R.color.ink_400 : R.color.white));
                arrow.setVisibility(View.VISIBLE);
            } else {
                TextView textView = (TextView) convertView;
                textView.setText(getItem(position));
            }
            return convertView;
        }
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_add_patient);

        // Hard-block doctor-side creation; keep code for reference but gate at runtime.
        if (android.os.SystemClock.elapsedRealtime() >= 0) {
            Toast.makeText(this, "Only Admin can add patients", Toast.LENGTH_LONG).show();
            finish();
            return;
        }
        // Hide action bar
        if (getSupportActionBar() != null) {
            getSupportActionBar().hide();
        }

        // Initialize Firebase
        dbRef = FirebaseDatabase.getInstance().getReference("patients");

        // Initialize views
        etPatientId = findViewById(R.id.etPatientId);
        etPatientId.setInputType(InputType.TYPE_CLASS_NUMBER);
        etPatientId.setKeyListener(DigitsKeyListener.getInstance("0123456789"));
        etPatientId.setFilters(new InputFilter[]{new InputFilter.LengthFilter(10)});
        etFullName = findViewById(R.id.etFullName);
        etAge = findViewById(R.id.etAge);
        spGender = findViewById(R.id.tvGender);
        etPhone = findViewById(R.id.etPhone);
        etWard = findViewById(R.id.etWard);
        etDiagnosis = findViewById(R.id.etDiagnosis);
        ImageButton btnBack = findViewById(R.id.btnBack);
        findViewById(R.id.btnSave).setOnClickListener(v -> savePatient());

        // Setup gender spinner with custom adapter
        CharSequence[] genderOptions = getResources().getTextArray(R.array.gender_options);
        GenderAdapter adapter = new GenderAdapter(this, R.layout.spinner_selected_item, genderOptions);
        adapter.setDropDownViewResource(R.layout.spinner_dropdown_item);
        spGender.setAdapter(adapter);

        // Handle back button
        btnBack.setOnClickListener(v -> finish());

    }


    private void savePatient() {
        // Validation and saving logic remains unchanged
        String patientId = etPatientId.getText().toString().trim();
        String fullName = etFullName.getText().toString().trim();
        String ageStr = etAge.getText().toString().trim();
        String gender = spGender.getSelectedItem() != null ? spGender.getSelectedItem().toString() : "";
        String phone = etPhone.getText().toString().trim();
        String ward = etWard.getText().toString().trim();
        String diagnosis = etDiagnosis.getText().toString().trim();

        if (patientId.isEmpty()) {
            etPatientId.setError("Patient ID is required");
            etPatientId.requestFocus();
            return;
        }
        if (!patientId.matches("\\d{10}")) {
            etPatientId.setError("Patient ID must be 10 digits (e.g., 240126171626)");
            etPatientId.requestFocus();
            return;
        }
        if (fullName.isEmpty()) {
            etFullName.setError("Full Name is required");
            etFullName.requestFocus();
            return;
        }
        if (ageStr.isEmpty()) {
            etAge.setError("Age is required");
            etAge.requestFocus();
            return;
        }
        int age;
        try {
            age = Integer.parseInt(ageStr);
            if (age <= 0 || age > 150) {
                etAge.setError("Enter a valid age (1-150)");
                etAge.requestFocus();
                return;
            }
        } catch (NumberFormatException e) {
            etAge.setError("Age must be a number");
            etAge.requestFocus();
            return;
        }
        if (gender.isEmpty() || gender.equals("Select gender")) {
            Toast.makeText(this, "Please select a gender", Toast.LENGTH_SHORT).show();
            spGender.requestFocus();
            return;
        }
        if (phone.isEmpty()) {
            etPhone.setError("Contact Number is required");
            etPhone.requestFocus();
            return;
        }
        if (!phone.matches("\\+?\\d{10,15}")) {
            etPhone.setError("Enter a valid phone number");
            etPhone.requestFocus();
            return;
        }
        if (ward.isEmpty()) {
            etWard.setError("Ward/Room is required");
            etWard.requestFocus();
            return;
        }

        SharedPreferences prefs = getSharedPreferences(PREFS_NAME, MODE_PRIVATE);
        String doctorId = prefs.getString("userId", null);
        if (doctorId == null) {
            Toast.makeText(this, "Error: Doctor not logged in", Toast.LENGTH_SHORT).show();
            finish();
            return;
        }

        Patient patient = new Patient();
        patient.patientId = patientId;
        patient.fullName = fullName;
        patient.age = age;
        patient.gender = gender;
        patient.contactNumber = phone;
        patient.wardRoom = ward;
        patient.diagnosis = diagnosis.isEmpty() ? null : diagnosis;
        patient.doctorId = doctorId;

        patient.photoUrl = null;
        Log.d(TAG, "Photo capture removed; photoUrl set to null");

        dbRef.child(doctorId).child(patientId).setValue(patient)
                .addOnSuccessListener(aVoid -> {
                Toast.makeText(this, "Patient added successfully", Toast.LENGTH_SHORT).show();

                    // Add patient auth/index without affecting existing paths
                    writePatientAuth(patient, doctorId, age, phone);
                    finish();
                })
                .addOnFailureListener(e -> {
                    Log.e(TAG, "Failed to save patient", e);
                    Toast.makeText(this, "Failed to add patient: " + e.getMessage(), Toast.LENGTH_SHORT).show();
                });
    }

    private void writePatientAuth(Patient patient, String doctorId, int age, String phone) {
        if (patient == null || patient.patientId == null || doctorId == null) return;

        String verifierType;
        String verifierRaw;
        if (phone != null && phone.length() >= 4) {
            verifierType = "PHONE_LAST4";
            verifierRaw = phone.substring(phone.length() - 4);
        } else {
            verifierType = "AGE";
            verifierRaw = String.valueOf(age);
        }

        String verifierHash = sha256(verifierRaw);
        long now = System.currentTimeMillis();

        Map<String, Object> updates = new HashMap<>();
        Map<String, Object> authPayload = new HashMap<>();
        authPayload.put("doctorId", doctorId);
        authPayload.put("patientId", patient.patientId);
        authPayload.put("verifierType", verifierType);
        authPayload.put("verifierValueHash", verifierHash);
        authPayload.put("createdAtMs", now);
        updates.put("patient_auth/" + patient.patientId, authPayload);

        Map<String, Object> indexPayload = new HashMap<>();
        indexPayload.put("doctorId", doctorId);
        updates.put("patient_index/" + patient.patientId, indexPayload);

        FirebaseDatabase.getInstance().getReference().updateChildren(updates)
                .addOnSuccessListener(aVoid -> Log.d(TAG, "Patient auth/index written for " + patient.patientId))
                .addOnFailureListener(e -> Log.w(TAG, "Failed to write patient auth/index for " + patient.patientId, e));
    }

    private String sha256(String input) {
        if (input == null) return "";
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hash = digest.digest(input.getBytes(StandardCharsets.UTF_8));
            StringBuilder hexString = new StringBuilder();
            for (byte b : hash) {
                String hex = Integer.toHexString(0xff & b);
                if (hex.length() == 1) hexString.append('0');
                hexString.append(hex);
            }
            return hexString.toString();
        } catch (NoSuchAlgorithmException e) {
            Log.e(TAG, "SHA-256 not available", e);
            return "";
        }
    }

    // photo capture removed; no bitmap handling required
}
