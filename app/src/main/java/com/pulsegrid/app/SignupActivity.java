package com.pulsegrid.app;

import android.content.Intent;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.View;
import android.widget.*;
import android.text.TextUtils;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;

import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.database.*;

import java.util.HashMap;
import java.util.Map;

public class SignupActivity extends AppCompatActivity {

    public static final String EXTRA_SIGNUP_ROLE = "signup_role";

    private EditText etUserId, etName, etPassword, etEmail, etPhone, etDepartment;
    private Button btnCreateAccount;
    private ProgressBar progressBar;
    private TextView goToSignIn;
    private TextView subtitle;
    private TextView heading;

    private DatabaseReference databaseReference;
    private FirebaseAuth firebaseAuth;
    private String signupRole = "LabTechnician";

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_signup);

        if (getSupportActionBar() != null) getSupportActionBar().hide();

        initViews();

        firebaseAuth = FirebaseAuth.getInstance();
        signupRole = getIntent().getStringExtra(EXTRA_SIGNUP_ROLE);
        if (TextUtils.isEmpty(signupRole)) signupRole = "LabTechnician";

        if (isPatientSignup()) {
            databaseReference = FirebaseDatabase.getInstance().getReference();
        } else {
            databaseReference = FirebaseDatabase.getInstance()
                    .getReference("users")
                    .child("labtechs");
        }

        setupUserIdCapitalization();
        configureUiForRole();

        btnCreateAccount.setOnClickListener(v -> createAccount());

        goToSignIn.setOnClickListener(v -> {
            startActivity(new Intent(SignupActivity.this, LoginActivity.class));
            finish();
        });
    }

    private void initViews() {
        etUserId = findViewById(R.id.etUserId);
        etName = findViewById(R.id.etName);
        etPassword = findViewById(R.id.etPassword);
        etEmail = findViewById(R.id.etEmail);
        etPhone = findViewById(R.id.etPhone);
        etDepartment = findViewById(R.id.etDepartment);

        btnCreateAccount = findViewById(R.id.btnCreateAccount);
        progressBar = findViewById(R.id.progressBarSignup);
        goToSignIn = findViewById(R.id.goToSignIn);
        subtitle = findViewById(R.id.subtitleSignup);
        heading = findViewById(R.id.signupHeading);
    }

    private void setupUserIdCapitalization() {
        etUserId.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {}
            @Override
            public void afterTextChanged(Editable s) {
                String upper = s.toString().toUpperCase();
                if (!s.toString().equals(upper)) {
                    etUserId.removeTextChangedListener(this);
                    etUserId.setText(upper);
                    etUserId.setSelection(upper.length());
                    etUserId.addTextChangedListener(this);
                }
            }
        });
    }

    private boolean isPatientSignup() {
        return "patient".equalsIgnoreCase(signupRole);
    }

    private void configureUiForRole() {
        if (subtitle != null) {
            subtitle.setText(isPatientSignup() ? "Patient Sign Up" : "Lab Technician Sign Up");
        }
        if (heading != null) {
            heading.setText(isPatientSignup() ? "Create Patient Account" : "Create Account");
        }
        if (btnCreateAccount != null) {
            btnCreateAccount.setText(isPatientSignup() ? "Create Patient Account" : "Create Lab Technician Account");
        }
        if (isPatientSignup()) {
            if (etUserId != null) etUserId.setVisibility(View.GONE);
            if (etDepartment != null) etDepartment.setVisibility(View.GONE);
            if (etPhone != null) etPhone.setHint("Phone (optional)");
        }
    }

    private void createAccount() {
        String userId = etUserId != null && etUserId.getText() != null ? etUserId.getText().toString().trim() : "";
        String name = etName.getText().toString().trim();
        String password = etPassword.getText().toString().trim();
        String email = etEmail.getText().toString().trim();
        String phone = etPhone.getText().toString().trim();
        String department = etDepartment.getText().toString().trim();

        if (isPatientSignup()) {
            if (name.isEmpty() || email.isEmpty() || password.isEmpty()) {
                showSimpleAlert("Missing Fields",
                        "Name, Email and Password are required.");
                return;
            }
        } else {
            if (userId.isEmpty() || name.isEmpty() || email.isEmpty() || password.isEmpty()) {
                showSimpleAlert("Missing Fields",
                        "User ID, Name, Email and Password are required.");
                return;
            }
        }

        toggleLoading(true);

        if (isPatientSignup()) {
            createPatientAuthAccount(name, password, email, phone);
        } else {
            // Check if LAB ID already exists
            databaseReference.child(userId).addListenerForSingleValueEvent(
                    new ValueEventListener() {
                        @Override
                        public void onDataChange(DataSnapshot snapshot) {

                            if (snapshot.exists()) {
                                toggleLoading(false);
                                showSimpleAlert("User ID Exists",
                                        "This Lab Technician ID already exists.");
                            } else {
                                createAuthAccount(userId, name, password, email, phone, department);
                            }
                        }

                        @Override
                        public void onCancelled(DatabaseError error) {
                            toggleLoading(false);
                            showSimpleAlert("Database Error", error.getMessage());
                        }
                    });
        }
    }

    private void createPatientAuthAccount(String name, String password, String email, String phone) {
        firebaseAuth.createUserWithEmailAndPassword(email, password)
                .addOnCompleteListener(task -> {
                    if (task.isSuccessful()) {
                        FirebaseUser user = task.getResult() != null ? task.getResult().getUser() : null;
                        if (user == null) {
                            toggleLoading(false);
                            showSimpleAlert("Authentication Failed", "Account could not be created. Try again.");
                            return;
                        }
                        createPatientRecords(user, name, email, phone);
                    } else {
                        toggleLoading(false);
                        showSimpleAlert("Authentication Failed",
                                task.getException() != null ? task.getException().getMessage() : "Unknown error");
                    }
                });
    }

    private void createPatientRecords(FirebaseUser user, String name, String email, String phone) {
        PatientIdAllocator.allocate(new PatientIdAllocator.Callback() {
            @Override
            public void onOk(@NonNull String patientId) {
                long now = System.currentTimeMillis();
                String uid = user.getUid();

                DatabaseReference root = FirebaseDatabase.getInstance().getReference();
                Map<String, Object> updates = new HashMap<>();

                Map<String, Object> account = new HashMap<>();
                account.put("role", "patient");
                account.put("name", name);
                account.put("email", email);
                if (!TextUtils.isEmpty(phone)) account.put("phone", phone);
                account.put("createdAt", now);
                account.put("onboardingCompleted", false);
                updates.put("accounts/" + uid, account);

                Map<String, Object> patient = new HashMap<>();
                patient.put("patientId", patientId);
                patient.put("name", name);
                patient.put("phone", phone);
                patient.put("status", "PENDING");
                patient.put("linkedUid", uid);
                patient.put("createdAt", now);
                updates.put("patients/" + patientId, patient);

                Map<String, Object> link = new HashMap<>();
                link.put("patientId", patientId);
                link.put("linkedAt", now);
                updates.put("account_links/patient/" + uid, link);

                Map<String, Object> patientAll = new HashMap<>();
                patientAll.put("patientId", patientId);
                patientAll.put("fullName", name);
                patientAll.put("phone", phone);
                patientAll.put("status", "PENDING");
                patientAll.put("admittedAt", now);
                patientAll.put("doctorId", "");
                patientAll.put("activeCaseId", "");
                patientAll.put("caseStatus", "");
                updates.put("patients_all/" + patientId, patientAll);

                root.updateChildren(updates)
                        .addOnSuccessListener(unused -> {
                            toggleLoading(false);
                            showSuccessAndGoToLogin(true);
                        })
                        .addOnFailureListener(e -> {
                            toggleLoading(false);
                            showSimpleAlert("Database Error", e.getMessage());
                        });
            }

            @Override
            public void onFail(@NonNull String message) {
                toggleLoading(false);
                showSimpleAlert("Patient ID Error", message);
            }
        });
    }

    private void createAuthAccount(String userId, String name, String password,
                                   String email, String phone, String department) {

        firebaseAuth.createUserWithEmailAndPassword(email, password)
                .addOnCompleteListener(task -> {

                    if (task.isSuccessful()) {
                        saveUserInDatabase(userId, name, password, email, phone, department);
                    } else {
                        toggleLoading(false);
                        showSimpleAlert("Authentication Failed",
                                task.getException().getMessage());
                    }
                });
    }

    private void saveUserInDatabase(String userId, String name, String password,
                                    String email, String phone, String department) {

        User newUser = new User(
                userId,
                password,
                name,
                "LabTechnician",
                department,
                email,
                phone,
                null,
                "Day Shift (7AM - 3PM)",
                "Dr. Patricia Johnson",
                "ic_labtech_profile"
        );

        databaseReference.child(userId)
                .setValue(newUser)
                .addOnSuccessListener(unused -> {
                    toggleLoading(false);
                    showSuccessAndGoToLogin(false);
                })
                .addOnFailureListener(e -> {
                    toggleLoading(false);
                    showSimpleAlert("Database Error", e.getMessage());
                });
    }

    private void toggleLoading(boolean isLoading) {
        progressBar.setVisibility(isLoading ? View.VISIBLE : View.GONE);
        btnCreateAccount.setEnabled(!isLoading);
    }

    private void showSimpleAlert(String title, String message) {
        new AlertDialog.Builder(this)
                .setTitle(title)
                .setMessage(message)
                .setPositiveButton("OK", null)
                .show();
    }

    private void showSuccessAndGoToLogin(boolean isPatient) {
        new AlertDialog.Builder(this)
                .setTitle("Account Created Successfully")
                .setMessage(isPatient
                        ? "Your patient account has been created.\nYou can now sign in."
                        : "Your Lab Technician account has been created.\nYou can now sign in.")
                .setCancelable(false)
                .setPositiveButton("Go to Login", (dialog, which) -> {
                    Intent intent = new Intent(SignupActivity.this, LoginActivity.class);
                    if (isPatient) intent.putExtra("startTab", "patient");
                    startActivity(intent);
                    finish();
                })
                .show();
    }
}
