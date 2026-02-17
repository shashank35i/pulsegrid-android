package com.pulsegrid.app;

import android.content.SharedPreferences;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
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
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class LabTechActivity extends AppCompatActivity {
    private SharedPreferences sharedPreferences;
    private static final String PREF_NAME = "UserPrefs";
    private LinearLayout navDashboard, navReports, navProfile;
    private ImageView dashboardIcon, reportsIcon, profileIcon;
    private TextView dashboardText, reportsText, profileText;
    private static final int COLOR_ACTIVE = R.color.primary;
    private static final int COLOR_INACTIVE = R.color.gray_light;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_labtech);

        long startTime = System.currentTimeMillis();
        Log.d("LabTechActivity", "onCreate started");

        sharedPreferences = getSharedPreferences(PREF_NAME, MODE_PRIVATE);
        stopService(new android.content.Intent(this, PulseGridistenerService.class));
        androidx.work.WorkManager.getInstance(this).cancelUniqueWork("critical_check");
        androidx.work.WorkManager.getInstance(this).cancelUniqueWork("immediate_critical");

        // Initialize views
        initializeViews();

        // Hide action bar
        if (getSupportActionBar() != null) {
            getSupportActionBar().hide();
        }

        // Load initial fragment immediately
        loadInitialFragment(savedInstanceState);

        // Fetch user data in background
        String userId = getIntent().getStringExtra("userId");
        if (userId != null) {
            fetchUserData(userId);
        } else {
            Log.e("LabTechActivity", "No userId provided in Intent");
        }

        // Set up navigation clicks
        setupClickListeners();

        Log.d("LabTechActivity", "onCreate completed in " + (System.currentTimeMillis() - startTime) + "ms");
    }

    private void initializeViews() {
        navDashboard = findViewById(R.id.nav_dashboard);
        navReports = findViewById(R.id.nav_reports);
        navProfile = findViewById(R.id.nav_profile);
        dashboardIcon = findViewById(R.id.dashboard_icon);
        reportsIcon = findViewById(R.id.reports_icon);
        profileIcon = findViewById(R.id.profile_icon);
        dashboardText = findViewById(R.id.dashboard_text);
        reportsText = findViewById(R.id.reports_text);
        profileText = findViewById(R.id.profile_text);
    }

    private void fetchUserData(String userId) {
        ExecutorService executor = Executors.newSingleThreadExecutor();
        Handler handler = new Handler(Looper.getMainLooper());
        executor.execute(() -> {
            DatabaseReference ref = FirebaseDatabase.getInstance().getReference("users/labtechs/" + userId);
            SharedPreferences.Editor editor = sharedPreferences.edit();
            ref.addListenerForSingleValueEvent(new ValueEventListener() {
                @Override
                public void onDataChange(DataSnapshot snapshot) {
                    handler.post(() -> {
                        if (snapshot.exists()) {
                            String name = snapshot.child("name").getValue(String.class);
                            String department = snapshot.child("department").getValue(String.class);
                            String shift = snapshot.child("shift").getValue(String.class);
                            String supervisor = snapshot.child("supervisor").getValue(String.class);
                            String profileImage = snapshot.child("profileImage").getValue(String.class);
                            editor.putString("name", name != null ? name : "Unknown Lab Technician");
                            editor.putString("department", department != null ? department : "N/A");
                            editor.putString("shift", shift != null ? shift : "N/A");
                            editor.putString("supervisor", supervisor != null ? supervisor : "N/A");
                            editor.putString("profileImage", profileImage != null ? profileImage : null);
                            editor.putString("userId", userId);
                            Log.d("LabTechActivity", "Firebase data fetched: name=" + name + ", department=" + department);
                        } else {
                            editor.putString("name", "Unknown Lab Technician");
                            editor.putString("department", "N/A");
                            editor.putString("shift", "N/A");
                            editor.putString("supervisor", "N/A");
                            editor.putString("profileImage", null);
                            editor.putString("userId", userId);
                            Log.w("LabTechActivity", "No data found for userId: " + userId);
                        }
                        editor.apply();
                    });
                }

                @Override
                public void onCancelled(DatabaseError error) {
                    handler.post(() -> {
                        editor.putString("name", "Unknown Lab Technician");
                        editor.putString("department", "N/A");
                        editor.putString("shift", "N/A");
                        editor.putString("supervisor", "N/A");
                        editor.putString("profileImage", null);
                        editor.putString("userId", userId);
                        editor.apply();
                        Log.e("LabTechActivity", "Firebase error: " + error.getMessage());
                    });
                }
            });
            executor.shutdown();
        });
    }

    private void loadInitialFragment(Bundle savedInstanceState) {
        if (savedInstanceState == null) {
            LabHomeFragment fragment = new LabHomeFragment();
            Bundle bundle = getIntent().getExtras();
            if (bundle != null) {
                fragment.setArguments(bundle);
            }
            FragmentTransaction transaction = getSupportFragmentManager().beginTransaction();
            transaction.setReorderingAllowed(true);
            transaction.replace(R.id.fragment_container, fragment);
            transaction.commit();
            new Handler(Looper.getMainLooper()).post(() -> updateNavigationState(navDashboard, dashboardIcon, dashboardText,
                    navReports, reportsIcon, reportsText, navProfile, profileIcon, profileText));
        }
    }

    private void loadFragment(Fragment fragment) {
        if (fragment instanceof LabHomeFragment || fragment instanceof LabProfileFragment) {
            Bundle bundle = getIntent().getExtras();
            if (bundle != null) {
                fragment.setArguments(bundle);
            }
        }
        FragmentTransaction transaction = getSupportFragmentManager().beginTransaction();
        transaction.setReorderingAllowed(true);
        transaction.replace(R.id.fragment_container, fragment);
        transaction.commit();
    }

    private void setupClickListeners() {
        navDashboard.setOnClickListener(v -> {
            loadFragment(new LabHomeFragment());
            updateNavigationState(navDashboard, dashboardIcon, dashboardText,
                    navReports, reportsIcon, reportsText, navProfile, profileIcon, profileText);
        });

        navReports.setOnClickListener(v -> {
            loadFragment(new LabReportsFragment());
            updateNavigationState(navReports, reportsIcon, reportsText,
                    navDashboard, dashboardIcon, dashboardText, navProfile, profileIcon, profileText);
        });

        navProfile.setOnClickListener(v -> {
            loadFragment(new LabProfileFragment());
            updateNavigationState(navProfile, profileIcon, profileText,
                    navDashboard, dashboardIcon, dashboardText, navReports, reportsIcon, reportsText);
        });
    }

    private void updateNavigationState(LinearLayout activeNav, ImageView activeIcon, TextView activeText,
                                       LinearLayout inactiveNav1, ImageView inactiveIcon1, TextView inactiveText1,
                                       LinearLayout inactiveNav2, ImageView inactiveIcon2, TextView inactiveText2) {
        // Set active state
        activeNav.setBackgroundResource(R.drawable.bg_nav_selected_dark);
        activeIcon.setColorFilter(ContextCompat.getColor(this, COLOR_ACTIVE));
        activeText.setTextColor(ContextCompat.getColor(this, COLOR_ACTIVE));

        // Set inactive state
        if (inactiveNav1.getBackground() != null) {
            inactiveNav1.setBackground(null);
        }
        if (inactiveIcon1.getColorFilter() != null) {
            inactiveIcon1.setColorFilter(ContextCompat.getColor(this, COLOR_INACTIVE));
        }
        if (inactiveText1.getCurrentTextColor() != ContextCompat.getColor(this, COLOR_INACTIVE)) {
            inactiveText1.setTextColor(ContextCompat.getColor(this, COLOR_INACTIVE));
        }

        if (inactiveNav2.getBackground() != null) {
            inactiveNav2.setBackground(null);
        }
        if (inactiveIcon2.getColorFilter() != null) {
            inactiveIcon2.setColorFilter(ContextCompat.getColor(this, COLOR_INACTIVE));
        }
        if (inactiveText2.getCurrentTextColor() != ContextCompat.getColor(this, COLOR_INACTIVE)) {
            inactiveText2.setTextColor(ContextCompat.getColor(this, COLOR_INACTIVE));
        }
    }
}
