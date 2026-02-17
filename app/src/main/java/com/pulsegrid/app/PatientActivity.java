package com.pulsegrid.app;

import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.text.TextUtils;
import android.util.Log;
import android.view.MenuItem;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.fragment.app.Fragment;

import com.google.android.material.bottomnavigation.BottomNavigationView;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.database.DataSnapshot;
import com.google.firebase.database.DatabaseError;
import com.google.firebase.database.DatabaseReference;
import com.google.firebase.database.FirebaseDatabase;
import com.google.firebase.database.ValueEventListener;

public class PatientActivity extends AppCompatActivity {

    private static final String TAG = "PatientActivity";
    private static final String PREF_NAME = "UserPrefs";
    private static final String KEY_USER_ID = "userId";
    private static final String KEY_ROLE = "role";
    private static final String KEY_DOCTOR_ID = "doctorId";
    private static final String KEY_AUTH_UID = "authUid";

    private BottomNavigationView bottomNav;
    private String patientId;
    private String doctorId;
    private FirebaseAuth auth;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_patient);
        if (getSupportActionBar() != null) getSupportActionBar().hide();

        SharedPreferences prefs = getSharedPreferences(PREF_NAME, MODE_PRIVATE);
        patientId = prefs.getString(KEY_USER_ID, null);
        doctorId = prefs.getString(KEY_DOCTOR_ID, "");
        String role = prefs.getString(KEY_ROLE, null);
        auth = FirebaseAuth.getInstance();

        if (!"PATIENT".equalsIgnoreCase(role)) {
            Log.w(TAG, "No patient role, redirecting to Login");
            startActivity(new Intent(this, LoginActivity.class));
            finish();
            return;
        }

        FirebaseUser user = auth.getCurrentUser();
        if (user == null) {
            Log.w(TAG, "No FirebaseAuth user, redirecting to Login");
            prefs.edit().clear().apply();
            startActivity(new Intent(this, LoginActivity.class));
            finish();
            return;
        }

        if (TextUtils.isEmpty(patientId)) {
            resolvePatientLink(user.getUid());
            return;
        }

        fetchDoctorAndContinue(user.getUid(), patientId);
    }

    private void resolvePatientLink(@NonNull String uid) {
        DatabaseReference linkRef = FirebaseDatabase.getInstance()
                .getReference("account_links")
                .child("patient")
                .child(uid);
        linkRef.get().addOnSuccessListener(snapshot -> {
            String pid = null;
            if (snapshot.exists()) {
                pid = snapshot.hasChild("patientId")
                        ? snapshot.child("patientId").getValue(String.class)
                        : snapshot.getValue(String.class);
            }
            if (TextUtils.isEmpty(pid)) {
                Toast.makeText(this, "Patient record not linked. Please sign in again.", Toast.LENGTH_LONG).show();
                startActivity(new Intent(this, LoginActivity.class));
                finish();
                return;
            }
            patientId = pid;
            fetchDoctorAndContinue(uid, patientId);
        }).addOnFailureListener(e -> {
            Toast.makeText(this, "Failed to load patient record: " + e.getMessage(), Toast.LENGTH_LONG).show();
            startActivity(new Intent(this, LoginActivity.class));
            finish();
        });
    }

    private void fetchDoctorAndContinue(@NonNull String uid, @NonNull String pid) {
        DatabaseReference docRef = FirebaseDatabase.getInstance()
                .getReference("patients_all")
                .child(pid)
                .child("doctorId");
        docRef.get().addOnSuccessListener(snap -> {
            String doc = snap.getValue(String.class);
            doctorId = doc != null ? doc : "";
            getSharedPreferences(PREF_NAME, MODE_PRIVATE).edit()
                    .putString(KEY_USER_ID, pid)
                    .putString(KEY_DOCTOR_ID, doctorId)
                    .putString(KEY_ROLE, "PATIENT")
                    .putString(KEY_AUTH_UID, uid)
                    .apply();
            checkOnboardingAndInit(uid);
        }).addOnFailureListener(e -> {
            doctorId = "";
            getSharedPreferences(PREF_NAME, MODE_PRIVATE).edit()
                    .putString(KEY_USER_ID, pid)
                    .putString(KEY_DOCTOR_ID, "")
                    .putString(KEY_ROLE, "PATIENT")
                    .putString(KEY_AUTH_UID, uid)
                    .apply();
            checkOnboardingAndInit(uid);
        });
    }

    private void checkOnboardingAndInit(@NonNull String uid) {
        FirebaseDatabase.getInstance()
                .getReference("accounts")
                .child(uid)
                .child("onboardingCompleted")
                .get()
                .addOnSuccessListener(snap -> {
                    Boolean done = snap.getValue(Boolean.class);
                    if (done != null && done) {
                        initNav();
                    } else {
                        Intent i = new Intent(this, PatientOnboardingActivity.class);
                        i.putExtra(PatientOnboardingActivity.EXTRA_PATIENT_ID, patientId);
                        i.putExtra(PatientOnboardingActivity.EXTRA_DOCTOR_ID, doctorId);
                        startActivity(i);
                        finish();
                    }
                })
                .addOnFailureListener(e -> initNav());
    }

    private void initNav() {
        bottomNav = findViewById(R.id.patientBottomNav);
        if (bottomNav != null) {
            bottomNav.setOnItemSelectedListener(this::onNavSelected);
            bottomNav.setSelectedItemId(R.id.nav_patient_home);
        }
    }

    private boolean onNavSelected(@NonNull MenuItem item) {
        Fragment fragment;
        int id = item.getItemId();
        if (id == R.id.nav_patient_history) {
            fragment = PatientHistoryFragment.newInstance(patientId, doctorId);
        } else if (id == R.id.nav_patient_risk) {
            fragment = PatientRiskFragment.newInstance(patientId, doctorId);
        } else if (id == R.id.nav_patient_profile) {
            fragment = PatientProfileFragment.newInstance(patientId, doctorId);
        } else {
            fragment = PatientHomeFragment.newInstance(patientId, doctorId);
        }
        getSupportFragmentManager()
                .beginTransaction()
                .replace(R.id.patientFragmentContainer, fragment)
                .commit();
        return true;
    }
}
