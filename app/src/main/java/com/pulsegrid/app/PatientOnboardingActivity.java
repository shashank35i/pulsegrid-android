package com.pulsegrid.app;

import android.content.ContentResolver;
import android.content.Intent;
import android.database.Cursor;
import android.net.Uri;
import android.os.Bundle;
import android.provider.OpenableColumns;
import android.text.TextUtils;
import android.view.View;
import android.widget.EditText;
import android.widget.ProgressBar;
import android.widget.TextView;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.widget.SwitchCompat;

import com.google.android.material.button.MaterialButton;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.database.DatabaseReference;
import com.google.firebase.database.FirebaseDatabase;
import com.google.firebase.storage.FirebaseStorage;
import com.google.firebase.storage.StorageReference;

import java.util.HashMap;
import java.util.Map;

public class PatientOnboardingActivity extends AppCompatActivity {

    public static final String EXTRA_PATIENT_ID = "patientId";
    public static final String EXTRA_DOCTOR_ID = "doctorId";

    private String patientId;
    private String doctorId;
    private String uid;

    private int step = 0;

    private View stepProfile;
    private View stepIntake;
    private View stepUploads;
    private View stepPrefs;

    private EditText etName, etDob, etGender, etBlood, etAddress;
    private EditText etAllergies, etMeds, etConditions, etSurgeries, etEmergency;
    private TextView tvUploadCount;
    private SwitchCompat swNotifications, swVoice;

    private MaterialButton btnBack, btnNext, btnSkip, btnPickUpload;
    private ProgressBar progress;

    private int uploadedCount = 0;

    private ActivityResultLauncher<String[]> pickLauncher;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_patient_onboarding);
        if (getSupportActionBar() != null) getSupportActionBar().hide();

        patientId = getIntent().getStringExtra(EXTRA_PATIENT_ID);
        doctorId = getIntent().getStringExtra(EXTRA_DOCTOR_ID);
        FirebaseUser user = FirebaseAuth.getInstance().getCurrentUser();
        uid = user != null ? user.getUid() : "";

        if (TextUtils.isEmpty(patientId) || TextUtils.isEmpty(uid)) {
            startActivity(new Intent(this, LoginActivity.class));
            finish();
            return;
        }

        bindViews();
        setupPicker();
        updateStep();

        btnBack.setOnClickListener(v -> {
            if (step > 0) {
                step--;
                updateStep();
            }
        });

        btnNext.setOnClickListener(v -> {
            if (step < 3) {
                step++;
                updateStep();
            } else {
                saveAndFinish();
            }
        });

        btnSkip.setOnClickListener(v -> {
            if (step < 3) {
                step++;
                updateStep();
            } else {
                saveAndFinish();
            }
        });

        btnPickUpload.setOnClickListener(v ->
                pickLauncher.launch(new String[]{"application/pdf", "image/*"}));
    }

    private void bindViews() {
        stepProfile = findViewById(R.id.stepProfile);
        stepIntake = findViewById(R.id.stepIntake);
        stepUploads = findViewById(R.id.stepUploads);
        stepPrefs = findViewById(R.id.stepPrefs);

        etName = findViewById(R.id.etOnboardName);
        etDob = findViewById(R.id.etOnboardDob);
        etGender = findViewById(R.id.etOnboardGender);
        etBlood = findViewById(R.id.etOnboardBlood);
        etAddress = findViewById(R.id.etOnboardAddress);

        etAllergies = findViewById(R.id.etOnboardAllergies);
        etMeds = findViewById(R.id.etOnboardMeds);
        etConditions = findViewById(R.id.etOnboardConditions);
        etSurgeries = findViewById(R.id.etOnboardSurgeries);
        etEmergency = findViewById(R.id.etOnboardEmergency);

        tvUploadCount = findViewById(R.id.tvUploadCount);
        swNotifications = findViewById(R.id.swNotifications);
        swVoice = findViewById(R.id.swVoiceAssistant);

        btnBack = findViewById(R.id.btnBack);
        btnNext = findViewById(R.id.btnNext);
        btnSkip = findViewById(R.id.btnSkip);
        btnPickUpload = findViewById(R.id.btnPickUpload);
        progress = findViewById(R.id.progressOnboard);
    }

    private void setupPicker() {
        pickLauncher = registerForActivityResult(
                new ActivityResultContracts.OpenDocument(),
                uri -> {
                    if (uri == null) return;
                    uploadFile(uri);
                }
        );
    }

    private void updateStep() {
        stepProfile.setVisibility(step == 0 ? View.VISIBLE : View.GONE);
        stepIntake.setVisibility(step == 1 ? View.VISIBLE : View.GONE);
        stepUploads.setVisibility(step == 2 ? View.VISIBLE : View.GONE);
        stepPrefs.setVisibility(step == 3 ? View.VISIBLE : View.GONE);

        btnBack.setVisibility(step == 0 ? View.INVISIBLE : View.VISIBLE);
        btnNext.setText(step == 3 ? "Finish" : "Next");
        btnSkip.setText(step == 3 ? "Finish" : "Skip");
    }

    private void uploadFile(@NonNull Uri uri) {
        String filename = guessFileName(uri);
        String mime = getContentResolver().getType(uri);
        if (TextUtils.isEmpty(mime)) mime = "application/octet-stream";
        final String mimeFinal = mime;
        final String filenameFinal = filename;

        String uploadId = "UP-" + System.currentTimeMillis();
        String storagePath = "patient_uploads/" + patientId + "/" + uploadId + "_" + filenameFinal;

        StorageReference ref = FirebaseStorage.getInstance().getReference(storagePath);
        progress.setVisibility(View.VISIBLE);
        ref.putFile(uri)
                .addOnSuccessListener(task -> ref.getDownloadUrl().addOnSuccessListener(download -> {
                    DatabaseReference metaRef = FirebaseDatabase.getInstance()
                            .getReference("patient_uploads")
                            .child(patientId)
                            .child(uploadId);
                    Map<String, Object> meta = new HashMap<>();
                    meta.put("type", mimeFinal != null && mimeFinal.startsWith("image") ? "image" : "pdf");
                    meta.put("storagePath", storagePath);
                    meta.put("filename", filenameFinal);
                    meta.put("mime", mimeFinal);
                    meta.put("uploadedAt", System.currentTimeMillis());
                    metaRef.setValue(meta);
                    uploadedCount++;
                    updateUploadCount();
                    progress.setVisibility(View.GONE);
                }))
                .addOnFailureListener(e -> progress.setVisibility(View.GONE));
    }

    private void updateUploadCount() {
        if (tvUploadCount != null) {
            tvUploadCount.setText(uploadedCount + " file(s) uploaded");
        }
    }

    private String guessFileName(Uri uri) {
        String name = "document";
        try {
            ContentResolver cr = getContentResolver();
            Cursor c = cr.query(uri, null, null, null, null);
            if (c != null) {
                int idx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME);
                if (c.moveToFirst() && idx >= 0) {
                    name = c.getString(idx);
                }
                c.close();
            }
        } catch (Exception ignored) {}
        return name;
    }

    private void saveAndFinish() {
        progress.setVisibility(View.VISIBLE);
        DatabaseReference root = FirebaseDatabase.getInstance().getReference();
        Map<String, Object> updates = new HashMap<>();

        Map<String, Object> patient = new HashMap<>();
        String name = text(etName);
        putIfNotEmpty(patient, "name", name);
        putIfNotEmpty(patient, "dob", text(etDob));
        putIfNotEmpty(patient, "gender", text(etGender));
        putIfNotEmpty(patient, "bloodGroup", text(etBlood));
        putIfNotEmpty(patient, "address", text(etAddress));
        updates.put("patients/" + patientId, patient);
        if (!TextUtils.isEmpty(name)) {
            updates.put("patients_all/" + patientId + "/fullName", name);
        }

        Map<String, Object> intake = new HashMap<>();
        putIfNotEmpty(intake, "allergies", text(etAllergies));
        putIfNotEmpty(intake, "meds", text(etMeds));
        putIfNotEmpty(intake, "conditions", text(etConditions));
        putIfNotEmpty(intake, "surgeries", text(etSurgeries));
        putIfNotEmpty(intake, "emergencyContact", text(etEmergency));
        intake.put("updatedAt", System.currentTimeMillis());
        updates.put("patient_intake/" + patientId, intake);

        Map<String, Object> prefs = new HashMap<>();
        prefs.put("notifications", swNotifications != null && swNotifications.isChecked());
        prefs.put("voiceAssistant", swVoice != null && swVoice.isChecked());
        updates.put("accounts/" + uid + "/preferences", prefs);
        updates.put("accounts/" + uid + "/onboardingCompleted", true);

        root.updateChildren(updates)
                .addOnSuccessListener(unused -> {
                    progress.setVisibility(View.GONE);
                    Intent i = new Intent(this, PatientActivity.class);
                    i.putExtra("userId", patientId);
                    i.putExtra("doctorId", doctorId);
                    startActivity(i);
                    finish();
                })
                .addOnFailureListener(e -> progress.setVisibility(View.GONE));
    }

    private void putIfNotEmpty(@NonNull Map<String, Object> map, @NonNull String key, String value) {
        if (!TextUtils.isEmpty(value)) map.put(key, value);
    }

    private String text(EditText et) {
        return et != null && et.getText() != null ? et.getText().toString().trim() : "";
    }
}
