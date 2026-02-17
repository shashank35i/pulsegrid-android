package com.pulsegrid.app;

import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.drawable.TransitionDrawable;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;
import androidx.fragment.app.Fragment;
import androidx.fragment.app.FragmentTransaction;
import com.google.firebase.database.DataSnapshot;
import com.google.firebase.database.DatabaseError;
import com.google.firebase.database.DatabaseReference;
import com.google.firebase.database.FirebaseDatabase;
import com.google.firebase.database.ValueEventListener;

public class DoctorActivity extends AppCompatActivity {
    private LinearLayout homeNav, patientsNav, alertsNav, profileNav;
    private FrameLayout homeFrame, patientsFrame, alertsFrame, profileFrame;
    private ImageView homeIcon, patientsIcon, alertsIcon, profileIcon;
    private TextView homeText, patientsText, alertsText, profileText;
    private static final int COLOR_ACTIVE = R.color.teal_600;
    private static final int COLOR_INACTIVE = R.color.gray_light;
    private static final String PREFS_NAME = "UserPrefs";
    private static final String TAG = "DoctorActivity";

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_doctor);
        ensureNotificationInfrastructure();
        if (getSupportActionBar() != null) {
            getSupportActionBar().hide();
        }

        // Initialize views lazily
        initializeViews();

        // Get SharedPreferences and userId
        SharedPreferences prefs = getSharedPreferences(PREFS_NAME, MODE_PRIVATE);
        String userId = prefs.getString("userId", "DOC001");

        // Load initial fragment immediately
        loadInitialFragment(savedInstanceState);

        // Fetch user data in background
        new Thread(() -> fetchUserData(userId)).start();

        // Set click listeners
        setupClickListeners();
    }

    private void initializeViews() {
        homeNav = findViewById(R.id.nav_home);
        patientsNav = findViewById(R.id.nav_patients);
        alertsNav = findViewById(R.id.nav_alerts);
        profileNav = findViewById(R.id.nav_profile);
        homeFrame = findViewById(R.id.frame_home);
        patientsFrame = findViewById(R.id.frame_patients);
        alertsFrame = findViewById(R.id.frame_alerts);
        profileFrame = findViewById(R.id.frame_profile);
        homeIcon = findViewById(R.id.icon_home);
        patientsIcon = findViewById(R.id.icon_patients);
        alertsIcon = findViewById(R.id.icon_alerts);
        profileIcon = findViewById(R.id.icon_profile);
        homeText = findViewById(R.id.text_home);
        patientsText = findViewById(R.id.text_patients);
        alertsText = findViewById(R.id.text_alerts);
        profileText = findViewById(R.id.text_profile);
    }

    private void setupClickListeners() {
        homeNav.setOnClickListener(v -> {
            loadFragment(new DocHomeFragment());
            updateNavigationState(homeFrame, homeIcon, homeText, patientsFrame, patientsIcon, patientsText,
                    alertsFrame, alertsIcon, alertsText, profileFrame, profileIcon, profileText);
        });

        patientsNav.setOnClickListener(v -> {
            loadFragment(new DocPatientsFragment());
            updateNavigationState(patientsFrame, patientsIcon, patientsText, homeFrame, homeIcon, homeText,
                    alertsFrame, alertsIcon, alertsText, profileFrame, profileIcon, profileText);
        });

        alertsNav.setOnClickListener(v -> {
            loadFragment(new DocAlertsFragment());
            updateNavigationState(alertsFrame, alertsIcon, alertsText, homeFrame, homeIcon, homeText,
                    patientsFrame, patientsIcon, patientsText, profileFrame, profileIcon, profileText);
        });

        profileNav.setOnClickListener(v -> {
            loadFragment(new DocProfileFragment());
            updateNavigationState(profileFrame, profileIcon, profileText, homeFrame, homeIcon, homeText,
                    patientsFrame, patientsIcon, patientsText, alertsFrame, alertsIcon, alertsText);
        });
    }

    private void ensureNotificationInfrastructure() {
        BootReceiver.schedulePeriodicCriticalCheck(this);
        Intent serviceIntent = new Intent(this, PulseGridistenerService.class);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            startForegroundService(serviceIntent);
        } else {
            startService(serviceIntent);
        }
    }

    private void fetchUserData(String userId) {
        DatabaseReference ref = FirebaseDatabase.getInstance().getReference("users/doctors/" + userId);
        SharedPreferences prefs = getSharedPreferences(PREFS_NAME, MODE_PRIVATE);
        SharedPreferences.Editor editor = prefs.edit();

        ref.addListenerForSingleValueEvent(new ValueEventListener() {
            @Override
            public void onDataChange(DataSnapshot snapshot) {
                SharedPreferences.Editor editor = prefs.edit();
                if (snapshot.exists()) {
                    String name = snapshot.child("name").getValue(String.class);
                    String department = snapshot.child("department").getValue(String.class);
                    String email = snapshot.child("email").getValue(String.class);
                    String phone = snapshot.child("phone").getValue(String.class);
                    String location = snapshot.child("location").getValue(String.class);
                    String profileImage = snapshot.child("profileImage").getValue(String.class);

                    editor.putString("name", name != null ? name : "Dr. Unknown");
                    editor.putString("department", department != null ? department : "N/A");
                    editor.putString("userId", userId);
                    editor.putString("email", email != null ? email : "N/A");
                    editor.putString("phone", phone != null ? phone : "N/A");
                    editor.putString("location", location != null ? location : "N/A");
                    editor.putString("profileImage", profileImage);
                } else {
                    editor.putString("name", "Dr. Unknown");
                    editor.putString("department", "N/A");
                    editor.putString("userId", userId);
                    editor.putString("email", "N/A");
                    editor.putString("phone", "N/A");
                    editor.putString("location", "N/A");
                    editor.putString("profileImage", null);
                }
                editor.apply();
            }

            @Override
            public void onCancelled(DatabaseError error) {
                editor.putString("name", "Dr. Unknown");
                editor.putString("department", "N/A");
                editor.putString("userId", userId);
                editor.putString("email", "N/A");
                editor.putString("phone", "N/A");
                editor.putString("location", "N/A");
                editor.putString("profileImage", null);
                editor.apply();
            }
        });
    }

    private void loadInitialFragment(Bundle savedInstanceState) {
        if (savedInstanceState == null) {
            FragmentTransaction transaction = getSupportFragmentManager().beginTransaction();
            transaction.setReorderingAllowed(true);
            transaction.replace(R.id.fragment_container, new DocHomeFragment());
            transaction.commit();
            new Handler(Looper.getMainLooper()).post(() -> updateNavigationState(homeFrame, homeIcon, homeText,
                    patientsFrame, patientsIcon, patientsText, alertsFrame, alertsIcon, alertsText,
                    profileFrame, profileIcon, profileText));
        }
    }

    private void loadFragment(Fragment fragment) {
        FragmentTransaction transaction = getSupportFragmentManager().beginTransaction();
        transaction.setReorderingAllowed(true);
        transaction.replace(R.id.fragment_container, fragment);
        transaction.commit();
    }

    private void updateNavigationState(FrameLayout activeFrame, ImageView activeIcon, TextView activeText,
                                       FrameLayout inactiveFrame1, ImageView inactiveIcon1, TextView inactiveText1,
                                       FrameLayout inactiveFrame2, ImageView inactiveIcon2, TextView inactiveText2,
                                       FrameLayout inactiveFrame3, ImageView inactiveIcon3, TextView inactiveText3) {
        // Set active state
        if (activeFrame != null && activeFrame.getBackground() == null) {
            TransitionDrawable transition = (TransitionDrawable) getDrawable(R.drawable.bottom_nav_transition);
            activeFrame.setBackground(transition);
            if (transition != null) {
                transition.startTransition(200);
            }
        }
        if (activeIcon != null && activeIcon.getColorFilter() == null) {
            activeIcon.setColorFilter(ContextCompat.getColor(this, COLOR_ACTIVE));
        }
        if (activeText != null && activeText.getCurrentTextColor() != ContextCompat.getColor(this, COLOR_ACTIVE)) {
            activeText.setTextColor(ContextCompat.getColor(this, COLOR_ACTIVE));
        }

        // Set inactive state for others
        if (inactiveFrame1 != null && inactiveFrame1.getBackground() != null) {
            inactiveFrame1.setBackground(null);
        }
        if (inactiveIcon1 != null && inactiveIcon1.getColorFilter() != null) {
            inactiveIcon1.setColorFilter(ContextCompat.getColor(this, COLOR_INACTIVE));
        }
        if (inactiveText1 != null && inactiveText1.getCurrentTextColor() != ContextCompat.getColor(this, COLOR_INACTIVE)) {
            inactiveText1.setTextColor(ContextCompat.getColor(this, COLOR_INACTIVE));
        }
        if (inactiveFrame2 != null && inactiveFrame2.getBackground() != null) {
            inactiveFrame2.setBackground(null);
        }
        if (inactiveIcon2 != null && inactiveIcon2.getColorFilter() != null) {
            inactiveIcon2.setColorFilter(ContextCompat.getColor(this, COLOR_INACTIVE));
        }
        if (inactiveText2 != null && inactiveText2.getCurrentTextColor() != ContextCompat.getColor(this, COLOR_INACTIVE)) {
            inactiveText2.setTextColor(ContextCompat.getColor(this, COLOR_INACTIVE));
        }
        if (inactiveFrame3 != null && inactiveFrame3.getBackground() != null) {
            inactiveFrame3.setBackground(null);
        }
        if (inactiveIcon3 != null && inactiveIcon3.getColorFilter() != null) {
            inactiveIcon3.setColorFilter(ContextCompat.getColor(this, COLOR_INACTIVE));
        }
        if (inactiveText3 != null && inactiveText3.getCurrentTextColor() != ContextCompat.getColor(this, COLOR_INACTIVE)) {
            inactiveText3.setTextColor(ContextCompat.getColor(this, COLOR_INACTIVE));
        }
    }

    public void updateNavState(int navId) {
        if (navId == R.id.nav_home) {
            updateNavigationState(homeFrame, homeIcon, homeText, patientsFrame, patientsIcon, patientsText,
                    alertsFrame, alertsIcon, alertsText, profileFrame, profileIcon, profileText);
        } else if (navId == R.id.nav_patients) {
            updateNavigationState(patientsFrame, patientsIcon, patientsText, homeFrame, homeIcon, homeText,
                    alertsFrame, alertsIcon, alertsText, profileFrame, profileIcon, profileText);
        } else if (navId == R.id.nav_alerts) {
            updateNavigationState(alertsFrame, alertsIcon, alertsText, homeFrame, homeIcon, homeText,
                    patientsFrame, patientsIcon, patientsText, profileFrame, profileIcon, profileText);
        } else if (navId == R.id.nav_profile) {
            updateNavigationState(profileFrame, profileIcon, profileText, homeFrame, homeIcon, homeText,
                    patientsFrame, patientsIcon, patientsText, alertsFrame, alertsIcon, alertsText);
        }
    }
}
