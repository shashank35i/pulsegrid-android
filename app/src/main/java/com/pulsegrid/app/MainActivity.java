package com.pulsegrid.app;

import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Bundle;
import androidx.appcompat.app.AppCompatActivity;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;

public class MainActivity extends AppCompatActivity {
    private SharedPreferences sharedPreferences;
    private static final String PREF_NAME = "UserPrefs";
    private static final String KEY_USER_ID = "userId";
    private static final String KEY_ROLE = "role";

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        sharedPreferences = getSharedPreferences(PREF_NAME, MODE_PRIVATE);
        String userId = sharedPreferences.getString(KEY_USER_ID, null);
        String role = sharedPreferences.getString(KEY_ROLE, null);
if(getSupportActionBar()!=null){
    getSupportActionBar().hide();
}
        if ("PATIENT".equalsIgnoreCase(role)) {
            FirebaseUser current = FirebaseAuth.getInstance().getCurrentUser();
            if (current == null) {
                sharedPreferences.edit().clear().apply();
                startActivity(new Intent(this, LoginActivity.class));
                finish();
                return;
            }
        }
        if (userId != null && role != null) {
            // User is logged in, redirect to appropriate activity
            Intent intent;
            if ("PATIENT".equalsIgnoreCase(role)) {
                intent = new Intent(this, PatientActivity.class);
            } else if ("Doctor".equals(role)) {
                intent = new Intent(this, DoctorActivity.class);
            } else {
                intent = new Intent(this, LabTechActivity.class);
            }
            intent.putExtra("userId", userId);
            startActivity(intent);
            finish();
        } else {
            // No logged-in user, go to LoginActivity
            startActivity(new Intent(this, LoginActivity.class));
            finish();
        }
    }
}
