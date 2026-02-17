package com.pulsegrid.app;

import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.text.Editable;
import android.text.InputType;
import android.text.TextUtils;
import android.text.TextWatcher;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;

import android.view.View;
import android.widget.*;

import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.annotation.NonNull;

import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.google.firebase.database.*;

import java.util.HashMap;
import java.util.Map;

public class LoginActivity extends AppCompatActivity {

    // Doctor views
    private EditText etDoctorUserId, etDoctorPassword;
    private Button btnSignInDoctor;

    // LabTech views
    private EditText etLabUserId, etLabPassword;
    private Button btnSignInLab;
    private TextView tvForgotLab, tvSignupLab;

    // Patient views
    private EditText etPatientId, etPatientVerifier;
    private Button btnPatientLogin;
    private TextView tvPatientHint;
    private TextView tvAdminLogin;
    // Admin views
    private EditText etAdminUserId, etAdminPassword;
    private Button btnAdminLogin;
    private FirebaseAuth firebaseAuth;

    // Tab views
    private TextView tabDoctor, tabLabTech, tabPatient, tabAdmin;
    private LinearLayout containerDoctor, containerLabTech, containerPatient, containerAdmin;

    private ProgressBar progressBar;

    private DatabaseReference databaseReference;
    private SharedPreferences sharedPreferences;

    private static final String PREF_NAME = "UserPrefs";
    private static final String KEY_USER_ID = "userId";
    private static final String KEY_ROLE = "role";
    private static final String KEY_DOCTOR_ID = "doctorId";
    private static final String KEY_AUTH_UID = "authUid";

    // "Doctor" or "LabTechnician" or "PATIENT"
    private String selectedRole = "Doctor";

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_login);

        if (getSupportActionBar() != null) getSupportActionBar().hide();

        initViews();
        setupUserIdUppercase(etDoctorUserId);
        setupUserIdUppercase(etLabUserId);
        setupUserIdUppercase(etAdminUserId);
        setupTabSwitching();
        setupButtonListeners();
        firebaseAuth = FirebaseAuth.getInstance();

        databaseReference = FirebaseDatabase.getInstance().getReference("users");
        sharedPreferences = getSharedPreferences(PREF_NAME, MODE_PRIVATE);

        // Default: Doctor tab selected
        showDoctorLogin();
    }

    private void initViews() {
        // Tabs
        tabDoctor = findViewById(R.id.tabDoctor);
        tabLabTech = findViewById(R.id.tabLabTech);
        tabPatient = findViewById(R.id.tabPatient);
        tabAdmin = findViewById(R.id.tabAdmin);

        // Containers inside card
        containerDoctor = findViewById(R.id.containerDoctor);
        containerLabTech = findViewById(R.id.containerLabTech);
        containerPatient = findViewById(R.id.containerPatient);
        containerAdmin = findViewById(R.id.containerAdmin);

        // Doctor fields
        etDoctorUserId = findViewById(R.id.etDoctorUserId);
        etDoctorPassword = findViewById(R.id.etDoctorPassword);
        btnSignInDoctor = findViewById(R.id.btnSignInDoctor);

        // LabTech fields
        etLabUserId = findViewById(R.id.etLabUserId);
        etLabPassword = findViewById(R.id.etLabPassword);
        btnSignInLab = findViewById(R.id.btnSignInLab);
        tvForgotLab = findViewById(R.id.tvForgotLab);
        tvSignupLab = findViewById(R.id.tvSignupLab);

        // Patient fields
        etPatientId = findViewById(R.id.etPatientId);
        etPatientVerifier = findViewById(R.id.etPatientVerifier);
        btnPatientLogin = findViewById(R.id.btnPatientLogin);
        tvPatientHint = findViewById(R.id.tvPatientHint);
        tvAdminLogin = findViewById(R.id.tvAdminLogin);
        etAdminUserId = findViewById(R.id.etAdminUserId);
        etAdminPassword = findViewById(R.id.etAdminPassword);
        btnAdminLogin = findViewById(R.id.btnAdminLogin);

        progressBar = findViewById(R.id.progressBar);
    }

    private void setupUserIdUppercase(EditText editText) {
        editText.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {}
            @Override
            public void afterTextChanged(Editable s) {
                String upper = s.toString().toUpperCase();
                if (!s.toString().equals(upper)) {
                    editText.removeTextChangedListener(this);
                    editText.setText(upper);
                    editText.setSelection(upper.length());
                    editText.addTextChangedListener(this);
                }
            }
        });
    }

    private void setupTabSwitching() {
        tabDoctor.setOnClickListener(v -> showDoctorLogin());
        tabLabTech.setOnClickListener(v -> showLabTechLogin());
        tabPatient.setOnClickListener(v -> showPatientLogin());
        if (tabAdmin != null) tabAdmin.setOnClickListener(v -> showAdminLogin());

        if ("patient".equalsIgnoreCase(getIntent().getStringExtra("startTab"))) {
            showPatientLogin();
        }
    }

    private void showDoctorLogin() {
        selectedRole = "Doctor";

        containerDoctor.setVisibility(View.VISIBLE);
        containerLabTech.setVisibility(View.GONE);
        containerPatient.setVisibility(View.GONE);
        if (containerAdmin != null) containerAdmin.setVisibility(View.GONE);
        applyTabState("Doctor");
    }


    private void showLabTechLogin() {
        selectedRole = "LabTechnician";

        containerDoctor.setVisibility(View.GONE);
        containerLabTech.setVisibility(View.VISIBLE);
        containerPatient.setVisibility(View.GONE);
        if (containerAdmin != null) containerAdmin.setVisibility(View.GONE);
        applyTabState("LabTechnician");
    }

    private void showPatientLogin() {
        selectedRole = "PATIENT";
        containerDoctor.setVisibility(View.GONE);
        containerLabTech.setVisibility(View.GONE);
        containerPatient.setVisibility(View.VISIBLE);
        if (containerAdmin != null) containerAdmin.setVisibility(View.GONE);

        applyTabState("PATIENT");

        // Provide patient-friendly hint
        updatePatientHint(null);
    }

    private void showAdminLogin() {
        selectedRole = "Admin";
        containerDoctor.setVisibility(View.GONE);
        containerLabTech.setVisibility(View.GONE);
        containerPatient.setVisibility(View.GONE);
        if (containerAdmin != null) containerAdmin.setVisibility(View.VISIBLE);

        applyTabState("Admin");
        if (etAdminUserId != null) etAdminUserId.setText("");
        if (etAdminPassword != null) etAdminPassword.setText("");
    }

    private void applyTabState(String active) {
        setTabStyle(tabDoctor, "Doctor".equals(active));
        setTabStyle(tabLabTech, "LabTechnician".equals(active));
        setTabStyle(tabPatient, "PATIENT".equals(active));
        if (tabAdmin != null) setTabStyle(tabAdmin, "Admin".equals(active));
    }

    private void setTabStyle(TextView tab, boolean active) {
        if (tab == null) return;
        tab.setBackgroundColor(getResources().getColor(active ? android.R.color.black : android.R.color.transparent));
        tab.setTextColor(getResources().getColor(active ? R.color.white : R.color.gray_light));
        tab.setAlpha(active ? 1f : 0.7f);
    }


    private void setupButtonListeners() {
        btnSignInDoctor.setOnClickListener(v -> attemptLoginForRole("Doctor"));
        btnSignInLab.setOnClickListener(v -> attemptLoginForRole("LabTechnician"));
        btnPatientLogin.setOnClickListener(v -> attemptPatientLogin());
        if (btnAdminLogin != null) {
            btnAdminLogin.setOnClickListener(v -> attemptAdminLogin(
                    etAdminUserId.getText() != null ? etAdminUserId.getText().toString().trim() : "",
                    etAdminPassword.getText() != null ? etAdminPassword.getText().toString().trim() : ""
            ));
        }

        // Forgot password: LabTechnician only
        tvForgotLab.setOnClickListener(v -> showForgotPasswordDialog());

        // Signup: LabTechnician only
        tvSignupLab.setOnClickListener(v ->
                startActivity(new Intent(LoginActivity.this, SignupActivity.class)));

        if (tvAdminLogin != null) {
            tvAdminLogin.setOnClickListener(v -> {
                Intent i = new Intent(LoginActivity.this, SignupActivity.class);
                i.putExtra(SignupActivity.EXTRA_SIGNUP_ROLE, "patient");
                startActivity(i);
            });
        }
    }

    // Admin handled inline via tab

    private void attemptLoginForRole(String role) {
        selectedRole = role;

        EditText userField = role.equals("Doctor") ? etDoctorUserId : etLabUserId;
        EditText passField = role.equals("Doctor") ? etDoctorPassword : etLabPassword;

        String userId = userField.getText().toString().trim();
        String password = passField.getText().toString().trim();

        if (userId.isEmpty()) {
            userField.setError("User ID cannot be empty");
            return;
        }
        if (password.isEmpty()) {
            passField.setError("Password cannot be empty");
            return;
        }

        toggleLoading(true);

        String rolePath = role.equals("Doctor") ? "doctors" : "labtechs";
        validateCredentials(userId, password, rolePath);
    }

    private void attemptAdminLogin(String userId, String password) {
        selectedRole = "Admin";
        if (userId == null) userId = "";
        if (password == null) password = "";
        if (userId.isEmpty()) { showAlert("Missing", "Enter Admin ID"); return; }
        if (password.isEmpty()) { showAlert("Missing", "Enter password"); return; }
        toggleLoading(true);
        validateCredentials(userId, password, "admins");
    }

    private void toggleLoading(boolean isLoading) {
        progressBar.setVisibility(isLoading ? View.VISIBLE : View.GONE);
        btnSignInDoctor.setEnabled(!isLoading);
        btnSignInLab.setEnabled(!isLoading);
        btnPatientLogin.setEnabled(!isLoading);
        if (btnAdminLogin != null) btnAdminLogin.setEnabled(!isLoading);
    }

    private void validateCredentials(String userId, String enteredPassword, String rolePath) {

        DatabaseReference ref = FirebaseDatabase.getInstance()
                .getReference("users")
                .child(rolePath)
                .child(userId);

        ref.addListenerForSingleValueEvent(new ValueEventListener() {
            @Override
            public void onDataChange(DataSnapshot snapshot) {

                if (!snapshot.exists()) {
                    toggleLoading(false);
                    showAlert("User Not Found", "No account exists with this User ID.");
                    return;
                }

                User user = snapshot.getValue(User.class);

                if (user == null) {
                    toggleLoading(false);
                    showAlert("Error", "User data is corrupted.");
                    return;
                }

                String dbPassword = user.getPassword();
                String email = user.getEmail();

                // ---------- 1️⃣ ATTEMPT FIREBASE AUTH FIRST ----------
                if (email != null && !email.isEmpty()) {

                    firebaseAuth.signInWithEmailAndPassword(email, enteredPassword)
                            .addOnCompleteListener(authTask -> {

                                if (authTask.isSuccessful()) {
                                    // Login success via Firebase
                                    toggleLoading(false);
                                    saveSession(userId);
                                    navigateToDashboard(user);
                                } else {
                                    // Firebase failed → fallback to Realtime DB
                                    fallbackToRealtimeDB(dbPassword, enteredPassword, userId, user);
                                }
                            });

                } else {
                    // No email → directly fallback to DB password
                    fallbackToRealtimeDB(dbPassword, enteredPassword, userId, user);
                }
            }

            @Override
            public void onCancelled(DatabaseError error) {
                toggleLoading(false);
                showAlert("Database Error", error.getMessage());
            }
        });
    }


    /// ---------- FALLBACK FUNCTION ----------
    private void fallbackToRealtimeDB(String dbPassword, String enteredPassword,
                                      String userId, User user) {

        toggleLoading(false);

        if (dbPassword != null && dbPassword.equals(enteredPassword)) {
            // LOGIN SUCCESS USING REALTIME DATABASE
            saveSession(userId);
            navigateToDashboard(user);
            return;
        }

        // BOTH FAILED
        showAlert("Invalid Login", "Entered User ID or Password is incorrect.");
    }

    private void attemptPatientLogin() {
        selectedRole = "PATIENT";
        String email = etPatientId.getText() != null ? etPatientId.getText().toString().trim() : "";
        String password = etPatientVerifier.getText() != null ? etPatientVerifier.getText().toString().trim() : "";

        if (TextUtils.isEmpty(email)) {
            etPatientId.setError("Email required");
            return;
        }
        if (TextUtils.isEmpty(password)) {
            etPatientVerifier.setError("Password required");
            return;
        }

        toggleLoading(true);
        firebaseAuth.signInWithEmailAndPassword(email, password)
                .addOnCompleteListener(task -> {
                    toggleLoading(false);
                    if (!task.isSuccessful()) {
                        showAlert("Login failed", task.getException() != null ? task.getException().getMessage() : "Unable to sign in");
                        return;
                    }
                    FirebaseUser user = firebaseAuth.getCurrentUser();
                    if (user == null) {
                        showAlert("Login failed", "No user session created. Please try again.");
                        return;
                    }
                    ensurePatientLink(user, email);
                });
    }

    private void ensurePatientLink(@NonNull FirebaseUser user, @NonNull String emailInput) {
        String uid = user.getUid();
        DatabaseReference root = FirebaseDatabase.getInstance().getReference();
        DatabaseReference linkRef = root.child("account_links").child("patient").child(uid);

        linkRef.get().addOnSuccessListener(snapshot -> {
            String patientId = null;
            if (snapshot.exists()) {
                patientId = snapshot.hasChild("patientId")
                        ? snapshot.child("patientId").getValue(String.class)
                        : snapshot.getValue(String.class);
            }

            if (!TextUtils.isEmpty(patientId)) {
                fetchDoctorAndProceed(uid, patientId);
                return;
            }

            createPatientForAccount(user, emailInput);
        }).addOnFailureListener(e ->
                showAlert("Error", "Unable to load account link: " + e.getMessage())
        );
    }

    private void createPatientForAccount(@NonNull FirebaseUser user, @NonNull String emailInput) {
        PatientIdAllocator.allocate(new PatientIdAllocator.Callback() {
            @Override
            public void onOk(@NonNull String patientId) {
                long now = System.currentTimeMillis();
                String uid = user.getUid();
                String name = user.getDisplayName() != null ? user.getDisplayName() : "";
                String phone = user.getPhoneNumber() != null ? user.getPhoneNumber() : "";

                DatabaseReference root = FirebaseDatabase.getInstance().getReference();
                Map<String, Object> updates = new HashMap<>();

                Map<String, Object> account = new HashMap<>();
                account.put("role", "patient");
                account.put("name", name);
                account.put("email", emailInput);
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
                        .addOnSuccessListener(unused -> fetchDoctorAndProceed(uid, patientId))
                        .addOnFailureListener(e -> showAlert("Error", "Failed to create patient: " + e.getMessage()));
            }

            @Override
            public void onFail(@NonNull String message) {
                showAlert("Patient ID Error", message);
            }
        });
    }

    private void fetchDoctorAndProceed(@NonNull String uid, @NonNull String patientId) {
        DatabaseReference docRef = FirebaseDatabase.getInstance()
                .getReference("patients_all")
                .child(patientId)
                .child("doctorId");
        docRef.get().addOnSuccessListener(snap -> {
            String doctorId = snap.getValue(String.class);
            savePatientSession(uid, patientId, doctorId == null ? "" : doctorId);
            routeAfterLogin(uid, patientId, doctorId == null ? "" : doctorId);
        }).addOnFailureListener(e -> {
            savePatientSession(uid, patientId, "");
            routeAfterLogin(uid, patientId, "");
        });
    }

    private void routeAfterLogin(@NonNull String uid, @NonNull String patientId, @NonNull String doctorId) {
        FirebaseDatabase.getInstance()
                .getReference("accounts")
                .child(uid)
                .child("onboardingCompleted")
                .get()
                .addOnSuccessListener(snap -> {
                    Boolean done = snap.getValue(Boolean.class);
                    if (done != null && done) {
                        navigateToPatient(patientId, doctorId);
                    } else {
                        Intent i = new Intent(this, PatientOnboardingActivity.class);
                        i.putExtra(PatientOnboardingActivity.EXTRA_PATIENT_ID, patientId);
                        i.putExtra(PatientOnboardingActivity.EXTRA_DOCTOR_ID, doctorId);
                        startActivity(i);
                        finish();
                    }
                })
                .addOnFailureListener(e -> {
                    Intent i = new Intent(this, PatientOnboardingActivity.class);
                    i.putExtra(PatientOnboardingActivity.EXTRA_PATIENT_ID, patientId);
                    i.putExtra(PatientOnboardingActivity.EXTRA_DOCTOR_ID, doctorId);
                    startActivity(i);
                    finish();
                });
    }

    private void updatePatientHint(String ignored) {
        if (tvPatientHint == null || etPatientVerifier == null || etPatientId == null) return;
        tvPatientHint.setText("Sign in with email and password");
        etPatientVerifier.setHint("Password");
        etPatientVerifier.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        etPatientId.setHint("Email");
        etPatientId.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS);
    }



    private void saveSession(String userId) {
        sharedPreferences.edit()
                .putString(KEY_USER_ID, userId)
                .putString(KEY_ROLE, selectedRole)
                .apply();
        if (!"Doctor".equals(selectedRole)) {
            stopService(new Intent(this, PulseGridistenerService.class));
            androidx.work.WorkManager.getInstance(this).cancelUniqueWork("critical_check");
            androidx.work.WorkManager.getInstance(this).cancelUniqueWork("immediate_critical");
        }
        if ("Admin".equals(selectedRole)) {
            // Admin should not have lingering doctor/lab listeners
            stopService(new Intent(this, PulseGridistenerService.class));
        }
    }

    private void savePatientSession(@NonNull String uid, @NonNull String patientId, @NonNull String doctorId) {
        sharedPreferences.edit()
                .putString(KEY_USER_ID, patientId)
                .putString(KEY_ROLE, "PATIENT")
                .putString(KEY_DOCTOR_ID, doctorId)
                .putString(KEY_AUTH_UID, uid)
                .apply();
    }

    private void navigateToDashboard(User user) {
        Intent intent;
        if (selectedRole.equals("Doctor")) {
            intent = new Intent(this, DoctorActivity.class);
        } else if (selectedRole.equals("LabTechnician")) {
            intent = new Intent(this, LabTechActivity.class);
        } else if (selectedRole.equals("Admin")) {
            intent = new Intent(this, AdminActivity.class);
        } else {
            intent = new Intent(this, LabTechActivity.class);
        }

        intent.putExtra("userId", user.getUserId());
        intent.putExtra("name", user.getName());
        intent.putExtra("department", user.getDepartment());
        intent.putExtra("email", user.getEmail());
        intent.putExtra("phone", user.getPhone());
        intent.putExtra("location", user.getLocation());
        intent.putExtra("shift", user.getShift());
        intent.putExtra("supervisor", user.getSupervisor());
        intent.putExtra("profileImage", user.getProfileImage());

        startActivity(intent);
        finish();
    }

    private void navigateToPatient(String patientId, String doctorId) {
        sharedPreferences.edit()
                .putString(KEY_USER_ID, patientId)
                .putString(KEY_ROLE, "PATIENT")
                .putString(KEY_DOCTOR_ID, doctorId)
                .putString(KEY_AUTH_UID, firebaseAuth.getCurrentUser() != null ? firebaseAuth.getCurrentUser().getUid() : "")
                .apply();
        Intent intent = new Intent(this, PatientActivity.class);
        intent.putExtra("userId", patientId);
        intent.putExtra("doctorId", doctorId);
        startActivity(intent);
        finish();
    }

    private void showForgotPasswordDialog() {
        // Inflate layout
        View view = getLayoutInflater().inflate(R.layout.forgot_password_bottom, null);

        EditText etEmail = view.findViewById(R.id.etResetEmail);
        Button btnSend = view.findViewById(R.id.btnSendReset);
        ImageView btnClose = view.findViewById(R.id.btnClose);

        // Bottom Sheet Dialog
        final BottomSheetDialog dialog = new BottomSheetDialog(LoginActivity.this, R.style.BottomSheetTheme);
        dialog.setContentView(view);
        dialog.show();

        btnClose.setOnClickListener(v -> dialog.dismiss());

        btnSend.setOnClickListener(v -> {
            String email = etEmail.getText().toString().trim();

            if (email.isEmpty()) {
                etEmail.setError("Email is required");
                return;
            }

            btnSend.setEnabled(false);

            firebaseAuth.sendPasswordResetEmail(email)
                    .addOnCompleteListener(task -> {
                        btnSend.setEnabled(true);

                        if (task.isSuccessful()) {
                            Toast.makeText(LoginActivity.this,
                                    "Password reset email sent!", Toast.LENGTH_LONG).show();
                            dialog.dismiss();
                        } else {
                            Toast.makeText(LoginActivity.this,
                                    "Error: " + task.getException().getMessage(),
                                    Toast.LENGTH_LONG).show();
                        }
                    });
        });
    }


    private void showAlert(String title, String message) {
        new AlertDialog.Builder(this)
                .setTitle(title)
                .setMessage(message)
                .setPositiveButton("OK", null)
                .show();
    }
}
