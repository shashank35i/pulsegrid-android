package com.pulsegrid.app;

import android.app.AlertDialog;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.drawable.TransitionDrawable;
import android.media.RingtoneManager;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.text.TextUtils;
import android.util.Base64;
import android.util.Log;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.Animation;
import android.view.animation.AnimationSet;
import android.view.animation.ScaleAnimation;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.app.ActivityCompat;
import androidx.core.app.NotificationCompat;
import androidx.core.app.NotificationManagerCompat;
import androidx.core.content.ContextCompat;
import androidx.fragment.app.Fragment;
import androidx.fragment.app.FragmentTransaction;
import androidx.recyclerview.widget.DiffUtil;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.ListAdapter;
import androidx.recyclerview.widget.RecyclerView;

import com.bumptech.glide.Glide;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.imageview.ShapeableImageView;
import com.google.firebase.database.ChildEventListener;
import com.google.firebase.database.DataSnapshot;
import com.google.firebase.database.DatabaseError;
import com.google.firebase.database.DatabaseReference;
import com.google.firebase.database.FirebaseDatabase;
import com.google.firebase.database.Query;
import com.google.firebase.database.ValueEventListener;
import com.google.firebase.messaging.FirebaseMessaging;
import com.google.gson.Gson;
import com.google.gson.reflect.TypeToken;

import java.lang.reflect.Type;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.Collections;
import java.util.concurrent.ConcurrentHashMap;

public class DocHomeFragment extends Fragment {
    private static final int ANIMATION_DURATION = 100;
    private static final String CHANNEL_ID = "critical_alerts_channel_v1";
    private static final int COLOR_ACTIVE = R.color.teal_600;
    private static final int COLOR_INACTIVE = R.color.gray_light;
    private static final String PREFS_NAME = "UserPrefs";
    private static final String PREF_KEY_PATIENTS_CACHE = "cached_patients_json";
    private static final String PREF_KEY_PROCESSED_NOTIFS = "processed_notifications_set";
    private static final int REQUEST_CODE_POST_NOTIFICATIONS = 2001;
    private static final String TAG = "DocHomeFragment";

    private AlertDialog activeNotifDialog;

    private ChildEventListener criticalStatusListener;
    private View emptyStateView;
    private ChildEventListener incrementalPatientsListener;
    private ValueEventListener initialPatientsSnapshotListener;
    private ChildEventListener notificationsChildListener;

    private DatabaseReference notificationsRef;
    private PatientAdapter patientAdapter;
    private DatabaseReference patientsRef;

    private RecyclerView rvPatients;
    private TextView valueActive;
    private TextView valueCritical;
    private TextView valueTotal;

    private final Map<String, Patient> patientMap = new HashMap<>();
    private final Map<String, String> latestReportLabels = new ConcurrentHashMap<>();
    private final Set<String> reportFetchInFlight = Collections.synchronizedSet(new HashSet<>());
    private final Handler mainHandler = new Handler(Looper.getMainLooper());

    private final Runnable applyListRunnable = new Runnable() {
        @Override public void run() {
            ArrayList<Patient> list = new ArrayList<>(patientMap.values());
            if (patientAdapter != null) patientAdapter.submitList(list);
            updateCountsFromMap();
            saveCachedPatients(list);
            updateEmptyStateVisibility();
        }
    };

    private final List<CriticalNotification> pendingNotifList = new ArrayList<>();
    private final Runnable showPendingNotificationsRunnable = new Runnable() {
        @Override public void run() { showPendingNotificationsNow(); }
    };

    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, ViewGroup container, Bundle savedInstanceState) {
        View root = inflater.inflate(R.layout.fragment_doc_home, container, false);

        final FrameLayout avatarContainer = root.findViewById(R.id.avatar_container);
        final FrameLayout bellContainer = root.findViewById(R.id.bell_container);
        final TextView viewAll = root.findViewById(R.id.view_all);
        final FrameLayout addPatientContainer = root.findViewById(R.id.add_patient_container);

        valueCritical = root.findViewById(R.id.value_critical);
        valueTotal = root.findViewById(R.id.value_total);
        valueActive = root.findViewById(R.id.value_active);
        rvPatients = root.findViewById(R.id.rv_patients);

        if (rvPatients == null) {
            throw new IllegalStateException("fragment_doc_home must include a RecyclerView with id rv_patients");
        }

        avatarContainer.setBackgroundResource(R.drawable.bg_brand_circle_dark);
        bellContainer.setBackgroundResource(R.drawable.nav_selector);
        viewAll.setBackgroundResource(R.drawable.nav_selector);
        addPatientContainer.setBackgroundResource(R.drawable.bg_brand_circle_dark);

        TextView welcomeText = root.findViewById(R.id.welcome);
        TextView dateText = root.findViewById(R.id.date);

        final SharedPreferences prefs = requireContext().getSharedPreferences(PREFS_NAME, 0);
        String name = prefs.getString("name", "Dr. Unknown");
        welcomeText.setText("Welcome, " + name);
        dateText.setText(new SimpleDateFormat("EEEE, MMMM d", Locale.getDefault()).format(new Date()));

        String doctorId = prefs.getString("userId", "");

        patientAdapter = new PatientAdapter(doctorId);
        rvPatients.setLayoutManager(new LinearLayoutManager(requireContext()));
        rvPatients.setHasFixedSize(true);
        rvPatients.setItemViewCacheSize(20);
        rvPatients.setAdapter(patientAdapter);

        emptyStateView = root.findViewById(R.id.empty_state_container);
        if (emptyStateView == null) {
            emptyStateView = createEmptyStateView();
            ViewGroup parent = (ViewGroup) rvPatients.getParent();
            if (parent != null) {
                int rvIndex = parent.indexOfChild(rvPatients);
                FrameLayout wrapper = new FrameLayout(requireContext());
                FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT
                );
                wrapper.setLayoutParams(lp);
                wrapper.addView(emptyStateView);
                parent.addView(wrapper, rvIndex + 1);
            }
        }

        createNotificationChannel();

        FirebaseMessaging.getInstance().getToken().addOnCompleteListener(task -> {
            if (!task.isSuccessful()) {
                Log.w(TAG, "Fetching FCM token failed", task.getException());
                return;
            }
            String token = (String) task.getResult();
            prefs.edit().putString("fcmToken", token).apply();
            Log.d(TAG, "FCM token saved: " + token);
        });

        if (doctorId == null || doctorId.isEmpty()) {
            Log.e(TAG, "Doctor ID is missing");
            patientMap.clear();
            mainHandler.post(applyListRunnable);
            return root;
        }

        patientsRef = FirebaseDatabase.getInstance().getReference("patients").child(doctorId);
        notificationsRef = FirebaseDatabase.getInstance().getReference("criticalNotifications").child(doctorId);

        try { patientsRef.keepSynced(true); } catch (Exception ignored) {}
        try { notificationsRef.keepSynced(true); } catch (Exception ignored) {}

        loadCachedPatientsAndAttachListeners();

        avatarContainer.setOnClickListener(v -> {
            applyClickAnimation(avatarContainer);
            updateViewState(avatarContainer, bellContainer, viewAll, addPatientContainer);
            loadFragment(new DocProfileFragment(), R.id.nav_profile);
        });

        bellContainer.setOnClickListener(v -> {
            applyClickAnimation(bellContainer);
            updateViewState(bellContainer, avatarContainer, viewAll, addPatientContainer);
            loadFragment(new DocAlertsFragment(), R.id.nav_alerts);
        });

        viewAll.setOnClickListener(v -> {
            applyClickAnimation(viewAll);
            updateViewState(viewAll, avatarContainer, bellContainer, addPatientContainer);
            loadFragment(new DocPatientsFragment(), R.id.nav_patients);
        });

        addPatientContainer.setOnClickListener(v -> {
            applyClickAnimation(addPatientContainer);
            updateViewState(addPatientContainer, avatarContainer, bellContainer, viewAll);
            startActivity(new Intent(requireContext(), DocAddPatientActivity.class));
        });

        updateViewState(null, avatarContainer, bellContainer, viewAll, addPatientContainer);
        updateEmptyStateVisibility();

        return root;
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();

        if (initialPatientsSnapshotListener != null && patientsRef != null) {
            patientsRef.removeEventListener(initialPatientsSnapshotListener);
        }
        if (incrementalPatientsListener != null && patientsRef != null) {
            patientsRef.removeEventListener(incrementalPatientsListener);
        }
        if (notificationsChildListener != null && notificationsRef != null) {
            notificationsRef.removeEventListener(notificationsChildListener);
        }
        if (criticalStatusListener != null && patientsRef != null) {
            patientsRef.removeEventListener(criticalStatusListener);
        }

        mainHandler.removeCallbacksAndMessages(null);

        if (activeNotifDialog != null && activeNotifDialog.isShowing()) {
            activeNotifDialog.dismiss();
        }
    }

    private void loadCachedPatientsAndAttachListeners() {
        SharedPreferences prefs = requireContext().getSharedPreferences(PREFS_NAME, 0);
        String cached = prefs.getString(PREF_KEY_PATIENTS_CACHE, null);
        if (cached != null) {
            try {
                Type listType = new TypeToken<List<Patient>>() {}.getType();
                List<Patient> cachedList = new Gson().fromJson(cached, listType);
                synchronized (patientMap) {
                    patientMap.clear();
                    if (cachedList != null) {
                        for (Patient p : cachedList) {
                            if (p != null && p.patientId != null && !p.discharged) {
                                patientMap.put(p.patientId, p);
                            }
                        }
                    }
                }
                mainHandler.post(applyListRunnable);
            } catch (Exception e) {
                Log.w(TAG, "unable to parse cached patients", e);
            }
        }

        if (patientsRef == null) return;

        initialPatientsSnapshotListener = new ValueEventListener() {
            @Override
            public void onDataChange(@NonNull DataSnapshot snapshot) {
                Map<String, Patient> newMap = new HashMap<>();
                for (DataSnapshot child : snapshot.getChildren()) {
                    Patient p = snapshotToPatient(child);
                    if (p != null && p.patientId != null && !p.discharged) {
                        newMap.put(p.patientId, p);
                    }
                }
                synchronized (patientMap) {
                    patientMap.clear();
                    patientMap.putAll(newMap);
                }
                mainHandler.post(applyListRunnable);
                attachIncrementalPatientsListener();
                attachNotificationsChildListener();
                attachCriticalStatusListener();
            }

            @Override
            public void onCancelled(@NonNull DatabaseError error) {
                Log.e(TAG, "initial patients load cancelled: " + error.getMessage());
                attachIncrementalPatientsListener();
                attachNotificationsChildListener();
                attachCriticalStatusListener();
            }
        };

        patientsRef.addListenerForSingleValueEvent(initialPatientsSnapshotListener);
    }

    private void attachIncrementalPatientsListener() {
        if (patientsRef == null) return;

        if (incrementalPatientsListener != null) {
            try { patientsRef.removeEventListener(incrementalPatientsListener); } catch (Exception ignored) {}
        }

        incrementalPatientsListener = new ChildEventListener() {
            @Override
            public void onChildAdded(@NonNull DataSnapshot snapshot, String previousChildName) {
                Patient p = snapshotToPatient(snapshot);
                if (p == null || p.patientId == null) return;
                synchronized (patientMap) {
                    if (p.discharged) patientMap.remove(p.patientId);
                    else patientMap.put(p.patientId, p);
                }
                scheduleApplyList();
            }

            @Override
            public void onChildChanged(@NonNull DataSnapshot snapshot, String previousChildName) {
                Patient p = snapshotToPatient(snapshot);
                if (p == null || p.patientId == null) return;
                synchronized (patientMap) {
                    if (p.discharged) patientMap.remove(p.patientId);
                    else patientMap.put(p.patientId, p);
                }
                scheduleApplyList();
            }

            @Override
            public void onChildRemoved(@NonNull DataSnapshot snapshot) {
                String id = snapshot.child("patientId").getValue(String.class);
                if (id == null) id = snapshot.getKey();
                if (id == null) return;
                synchronized (patientMap) {
                    patientMap.remove(id);
                }
                scheduleApplyList();
            }

            @Override public void onChildMoved(@NonNull DataSnapshot snapshot, String previousChildName) {}
            @Override public void onCancelled(@NonNull DatabaseError error) {
                Log.e(TAG, "incremental patients listener cancelled: " + error.getMessage());
            }
        };

        patientsRef.addChildEventListener(incrementalPatientsListener);
    }

    private void attachNotificationsChildListener() {
        if (notificationsRef == null) return;

        if (notificationsChildListener != null) {
            try { notificationsRef.removeEventListener(notificationsChildListener); } catch (Exception ignored) {}
        }

        final SharedPreferences prefs = requireContext().getSharedPreferences(PREFS_NAME, 0);
        Set<String> processed = prefs.getStringSet(PREF_KEY_PROCESSED_NOTIFS, null);
        final Set<String> processedLocal = processed == null ? new HashSet<>() : new HashSet<>(processed);

        notificationsChildListener = new ChildEventListener() {
            @Override
            public void onChildAdded(@NonNull DataSnapshot snapshot, String previousChildName) {
                String key = snapshot.getKey();
                if (key == null) return;

                Object isResolvedRaw = snapshot.child("isResolved").getValue();
                boolean isResolved = parseResolved(isResolvedRaw);
                String patientId = snapshot.child("patientId").getValue(String.class);

                boolean alreadyProcessed = processedLocal.contains(key);

                if (patientId != null && patientsRef != null) {
                    String newStatus = isResolved ? "Stable" : "Critical";
                    patientsRef.child(patientId).child("status").setValue(newStatus);
                }

                if (!isResolved && !alreadyProcessed) {
                    List<CriticalNotification> extracted = extractNotificationsFromSnapshot(snapshot);
                    synchronized (pendingNotifList) {
                        pendingNotifList.addAll(extracted);
                    }
                    mainHandler.removeCallbacks(showPendingNotificationsRunnable);
                    mainHandler.postDelayed(showPendingNotificationsRunnable, 200L);
                }

                processedLocal.add(key);
                prefs.edit().putStringSet(PREF_KEY_PROCESSED_NOTIFS, processedLocal).apply();
            }

            @Override
            public void onChildChanged(@NonNull DataSnapshot snapshot, String previousChildName) {
                String patientId = snapshot.child("patientId").getValue(String.class);
                Object isResolvedRaw = snapshot.child("isResolved").getValue();
                boolean isResolved = parseResolved(isResolvedRaw);
                if (patientId != null && patientsRef != null) {
                    String newStatus = isResolved ? "Stable" : "Critical";
                    patientsRef.child(patientId).child("status").setValue(newStatus);
                }
            }

            @Override
            public void onChildRemoved(@NonNull DataSnapshot snapshot) {
                String patientId = snapshot.child("patientId").getValue(String.class);
                if (patientId != null && patientsRef != null) {
                    patientsRef.child(patientId).child("status").setValue("Stable");
                }
            }

            @Override public void onChildMoved(@NonNull DataSnapshot snapshot, String previousChildName) {}

            @Override
            public void onCancelled(@NonNull DatabaseError error) {
                Log.e(TAG, "notifications listener cancelled: " + error.getMessage());
            }
        };

        notificationsRef.addChildEventListener(notificationsChildListener);
    }

    private static boolean parseResolved(Object raw) {
        if (raw instanceof Boolean) return (Boolean) raw;
        if (raw instanceof String) {
            String s = ((String) raw).trim().toLowerCase(Locale.ROOT);
            return "true".equals(s) || "1".equals(s);
        }
        if (raw instanceof Number) return ((Number) raw).intValue() != 0;
        return false;
    }

    private void attachCriticalStatusListener() {
        if (patientsRef == null) return;

        if (criticalStatusListener != null) {
            try { patientsRef.removeEventListener(criticalStatusListener); } catch (Exception ignored) {}
        }

        Query criticalQuery = patientsRef.orderByChild("status").equalTo("Critical");

        criticalStatusListener = new ChildEventListener() {
            @Override
            public void onChildAdded(@NonNull DataSnapshot snapshot, String previousChildName) {
                Patient p = snapshotToPatient(snapshot);
                if (p == null || p.patientId == null) return;
                synchronized (patientMap) {
                    if (!p.discharged) patientMap.put(p.patientId, p);
                    else patientMap.remove(p.patientId);
                }
                mainHandler.post(applyListRunnable);
            }

            @Override
            public void onChildChanged(@NonNull DataSnapshot snapshot, String previousChildName) {
                Patient p = snapshotToPatient(snapshot);
                if (p == null || p.patientId == null) return;
                synchronized (patientMap) {
                    if (p.discharged) patientMap.remove(p.patientId);
                    else patientMap.put(p.patientId, p);
                }
                mainHandler.post(applyListRunnable);
            }

            @Override
            public void onChildRemoved(@NonNull DataSnapshot snapshot) {
                String id = snapshot.child("patientId").getValue(String.class);
                if (id == null) id = snapshot.getKey();
                if (id == null) return;
                synchronized (patientMap) { patientMap.remove(id); }
                mainHandler.post(applyListRunnable);
            }

            @Override public void onChildMoved(@NonNull DataSnapshot snapshot, String previousChildName) {}
            @Override public void onCancelled(@NonNull DatabaseError error) {
                Log.e(TAG, "criticalStatusListener cancelled: " + error.getMessage());
            }
        };

        criticalQuery.addChildEventListener(criticalStatusListener);
    }

    private Patient snapshotToPatient(DataSnapshot snapshot) {
        try {
            String patientId = snapshot.child("patientId").getValue(String.class);
            if (patientId == null) patientId = snapshot.getKey();

            String fullName = snapshot.child("fullName").getValue(String.class);
            String photoUrl = snapshot.child("photoUrl").getValue(String.class);

            Integer ageObj = snapshot.child("age").getValue(Integer.class);
            int age = ageObj != null ? ageObj : 0;

            String gender = snapshot.child("gender").getValue(String.class);
            String contactNumber = snapshot.child("contactNumber").getValue(String.class);
            if (TextUtils.isEmpty(contactNumber)) {
                contactNumber = snapshot.child("phone").getValue(String.class);
            }
            String diagnosis = snapshot.child("diagnosis").getValue(String.class);
            String wardRoom = snapshot.child("wardRoom").getValue(String.class);
            String testsOrdered = snapshot.child("testsOrdered").getValue(String.class);
            String activeCaseId = snapshot.child("activeCaseId").getValue(String.class);
            String labTechId = snapshot.child("labTech").getValue(String.class);

            Boolean dischargedB = snapshot.child("discharged").getValue(Boolean.class);
            boolean discharged;
            if (dischargedB != null) {
                discharged = dischargedB;
            } else {
                String dStr = snapshot.child("discharged").getValue(String.class);
                discharged = "true".equalsIgnoreCase(dStr) || "1".equals(dStr);
            }

            String status = snapshot.child("status").getValue(String.class);
            if (status == null) status = "Stable";

            if (patientId != null && fullName != null) {
                return new Patient(patientId, fullName, photoUrl, age, gender, contactNumber,
                        diagnosis, wardRoom, testsOrdered, status, discharged, activeCaseId, labTechId);
            }
            return null;
        } catch (Exception e) {
            Log.w(TAG, "Error parsing patient snapshot", e);
            return null;
        }
    }

    private void saveCachedPatients(List<Patient> patients) {
        try {
            SharedPreferences prefs = requireContext().getSharedPreferences(PREFS_NAME, 0);
            String json = new Gson().toJson(patients);
            prefs.edit().putString(PREF_KEY_PATIENTS_CACHE, json).apply();
        } catch (Exception e) {
            Log.w(TAG, "Failed to save patient cache", e);
        }
    }

    // -------------------------------------------------------------------------------------------------
    // Latest lab report badge (doctor orders -> show when a test_latest entry exists)
    // -------------------------------------------------------------------------------------------------
    private void fetchLatestReportLabel(@NonNull String patientId, @Nullable String testsOrdered, @Nullable TextView badge) {
        if (latestReportLabels.containsKey(patientId) || reportFetchInFlight.contains(patientId)) return;
        reportFetchInFlight.add(patientId);

        DatabaseReference testLatestRef = FirebaseDatabase.getInstance()
                .getReference("test_latest")
                .child(patientId);

        testLatestRef.orderByChild("timestampMs").limitToLast(1).addListenerForSingleValueEvent(new ValueEventListener() {
            @Override
            public void onDataChange(@NonNull DataSnapshot snapshot) {
                String label = buildReportLabelFromSnapshot(snapshot);

                // fallback to lab_latest if empty
                if (TextUtils.isEmpty(label)) {
                    FirebaseDatabase.getInstance()
                            .getReference("lab_latest")
                            .child(patientId)
                            .orderByChild("timestampMs")
                            .limitToLast(1)
                            .addListenerForSingleValueEvent(new ValueEventListener() {
                                @Override
                                public void onDataChange(@NonNull DataSnapshot snap) {
                                    String l2 = buildReportLabelFromSnapshot(snap);
                                    latestReportLabels.put(patientId, l2);
                                    reportFetchInFlight.remove(patientId);
                                    mainHandler.post(applyListRunnable);
                                    if (badge != null && !TextUtils.isEmpty(l2)) {
                                        badge.setText(l2);
                                    }
                                }
                                @Override public void onCancelled(@NonNull DatabaseError error) {
                                    reportFetchInFlight.remove(patientId);
                                    latestReportLabels.put(patientId, "");
                                }
                            });
                    return;
                }

                latestReportLabels.put(patientId, label);
                reportFetchInFlight.remove(patientId);
                mainHandler.post(applyListRunnable);
                if (badge != null && !TextUtils.isEmpty(label)) {
                    badge.setText(label);
                }
            }

            @Override
            public void onCancelled(@NonNull DatabaseError error) {
                reportFetchInFlight.remove(patientId);
                latestReportLabels.put(patientId, "");
                mainHandler.post(applyListRunnable);
            }
        });
    }

    private String buildReportLabelFromSnapshot(@NonNull DataSnapshot snapshot) {
        long ts = 0L;
        String cat = "";
        for (DataSnapshot child : snapshot.getChildren()) {
            Long t = child.child("timestampMs").getValue(Long.class);
            if (t != null && t > ts) ts = t;
            String c = child.child("category").getValue(String.class);
            if (TextUtils.isEmpty(c) && child.getKey() != null) c = child.getKey();
            if (!TextUtils.isEmpty(c)) cat = c;
        }
        if (ts > 0) {
            return "Report received " + formatReportTime(ts) + (TextUtils.isEmpty(cat) ? "" : " • " + cat);
        }
        return "";
    }

    private String formatReportTime(long ts) {
        SimpleDateFormat sdf = new SimpleDateFormat("MMM d, h:mm a", Locale.getDefault());
        return sdf.format(new Date(ts));
    }

    private void scheduleApplyList() {
        mainHandler.removeCallbacks(applyListRunnable);
        mainHandler.postDelayed(applyListRunnable, 100L);
    }

    private void openPatientDetails(Patient p) {
        if (p == null) return;

        String doctorId = "";
        try {
            SharedPreferences prefs = requireContext().getSharedPreferences(PREFS_NAME, 0);
            doctorId = prefs.getString("userId", "");
        } catch (Exception ignored) { }

        Bundle bundle = new Bundle();
        bundle.putString("patientId", p.patientId != null ? p.patientId : "");
        bundle.putString("patientName", p.fullName != null ? p.fullName : "Patient");
        bundle.putInt("patientAge", p.age);
        bundle.putString("patientGender", p.gender != null ? p.gender : "");
        bundle.putString("photoUrl", p.photoUrl != null ? p.photoUrl : "");
        bundle.putString("testsOrdered", p.testsOrdered != null ? p.testsOrdered : "");

        bundle.putString("doctorId", !TextUtils.isEmpty(doctorId) ? doctorId : "");
        bundle.putString("doctorName", ""); // optional
        bundle.putString("contactNumber", p.contactNumber != null ? p.contactNumber : "");
        bundle.putString("diagnosis", p.diagnosis != null ? p.diagnosis : "");
        bundle.putString("wardRoom", p.wardRoom != null ? p.wardRoom : "");

        // ✅ real-world: the active case workspace
        bundle.putString("caseId", p.activeCaseId != null ? p.activeCaseId : "");

        // ✅ extra improvement: show assignment instantly in details
        bundle.putString("labTechId", p.labTechId != null ? p.labTechId : "");
        bundle.putString("status", p.status != null ? p.status : "Stable");

        DocPatientsDataFragment fragment = new DocPatientsDataFragment();
        fragment.setArguments(bundle);

        requireActivity().getSupportFragmentManager()
                .beginTransaction()
                .replace(R.id.fragment_container, fragment)
                .addToBackStack(null)
                .commit();
    }

    private void updateCountsFromMap() {
        mainHandler.post(() -> {
            int total;
            int active;
            int critical = 0;
            synchronized (patientMap) {
                total = patientMap.size();
                active = patientMap.size();
                for (Patient p : patientMap.values()) {
                    if (p != null && "Critical".equalsIgnoreCase(p.status)) critical++;
                }
            }
            if (valueCritical != null) valueCritical.setText(String.valueOf(critical));
            if (valueActive != null) valueActive.setText(String.valueOf(active));
            if (valueTotal != null) valueTotal.setText(String.valueOf(total));
        });
    }

    private void updateEmptyStateVisibility() {
        mainHandler.post(() -> {
            boolean empty;
            synchronized (patientMap) { empty = patientMap.isEmpty(); }
            if (emptyStateView != null) emptyStateView.setVisibility(empty ? View.VISIBLE : View.GONE);
            if (rvPatients != null) rvPatients.setVisibility(empty ? View.GONE : View.VISIBLE);
        });
    }

    // ======= LAB TECH PICKER (unchanged UI) =======

    private void showAssignLabTechSheet(Patient patient) {
        if (!isAdded()) return;
        com.google.android.material.bottomsheet.BottomSheetDialog dialog =
                new com.google.android.material.bottomsheet.BottomSheetDialog(requireContext(), R.style.BottomSheetTheme);
        View sheet = LayoutInflater.from(requireContext()).inflate(R.layout.dialog_labtech_picker, null);
        dialog.setContentView(sheet);
        RecyclerView rv = sheet.findViewById(R.id.rvLabtechs);
        View empty = sheet.findViewById(R.id.tvEmptyLabtechs);
        rv.setLayoutManager(new LinearLayoutManager(requireContext()));

        List<LabTechRow> rows = new ArrayList<>();
        LabTechAdapter adapter = new LabTechAdapter(rows, row -> {
            dialog.dismiss();
            assignLabTech(patient, row.labTechId, row.name);
        });
        rv.setAdapter(adapter);

        DatabaseReference ref = FirebaseDatabase.getInstance().getReference("users").child("labtechs");
        ref.addListenerForSingleValueEvent(new ValueEventListener() {
            @Override public void onDataChange(@NonNull DataSnapshot snapshot) {
                rows.clear();
                for (DataSnapshot child : snapshot.getChildren()) {
                    String id = child.getKey();
                    String name = child.child("name").getValue(String.class);
                    String dept = child.child("department").getValue(String.class);
                    if (TextUtils.isEmpty(id) || TextUtils.isEmpty(name)) continue;
                    rows.add(new LabTechRow(id, name, dept));
                }
                adapter.notifyDataSetChanged();
                if (empty != null) empty.setVisibility(rows.isEmpty() ? View.VISIBLE : View.GONE);
            }
            @Override public void onCancelled(@NonNull DatabaseError error) { }
        });

        dialog.show();
    }

    /**
     * UPDATED: assigns labtech at patient-level (compat) + at CASE-level (real world).
     * No UI changes.
     */
    private void assignLabTech(Patient patient, String labTechId, String labTechName) {
        if (TextUtils.isEmpty(patient.patientId) || TextUtils.isEmpty(labTechId)) return;

        String docId = (patientsRef != null && patientsRef.getParent() != null) ? patientsRef.getParent().getKey() : "";
        String caseId = patient.activeCaseId;

        Map<String, Object> updates = new HashMap<>();

        // Existing behavior (keep)
        if (!TextUtils.isEmpty(docId)) {
            updates.put("patients/" + docId + "/" + patient.patientId + "/labTech", labTechId);
        }
        updates.put("patients_all/" + patient.patientId + "/labTech", labTechId);

        // Real-world: case assignment
        if (!TextUtils.isEmpty(caseId)) {
            updates.put("cases/" + patient.patientId + "/" + caseId + "/labAssignedTo", labTechId);
            updates.put("cases/" + patient.patientId + "/" + caseId + "/labStatus", "ASSIGNED");
            updates.put("cases/" + patient.patientId + "/" + caseId + "/labAssignedAt", System.currentTimeMillis());
        }

        FirebaseDatabase.getInstance().getReference().updateChildren(updates)
                .addOnSuccessListener(v -> {
                    synchronized (patientMap) {
                        Patient local = patientMap.get(patient.patientId);
                        if (local != null) local.labTechId = labTechId;
                    }
                    mainHandler.post(applyListRunnable);
                    Toast.makeText(requireContext(), "Assigned " + labTechName, Toast.LENGTH_SHORT).show();
                })
                .addOnFailureListener(e ->
                        Toast.makeText(requireContext(), "Failed: " + e.getMessage(), Toast.LENGTH_SHORT).show());
    }

    // ===== Helpers / UI / Models =====

    private View createEmptyStateView() {
        LinearLayout layout = new LinearLayout(requireContext());
        layout.setId(View.generateViewId());
        layout.setOrientation(LinearLayout.VERTICAL);
        layout.setGravity(Gravity.CENTER);
        int pad = dpToPx(24);
        layout.setPadding(pad, pad, pad, pad);

        ImageView iv = new ImageView(requireContext());
        int drawableId = getDrawableIdIfExists("ic_no_patients");
        if (drawableId == 0) drawableId = android.R.drawable.ic_menu_help;
        iv.setImageResource(drawableId);

        LinearLayout.LayoutParams ivlp = new LinearLayout.LayoutParams(dpToPx(120), dpToPx(120));
        ivlp.gravity = Gravity.CENTER;
        iv.setLayoutParams(ivlp);

        TextView tv = new TextView(requireContext());
        tv.setText("No patients available");
        tv.setTextSize(16f);
        LinearLayout.LayoutParams tvlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
        );
        tvlp.topMargin = dpToPx(12);
        tv.setLayoutParams(tvlp);

        layout.addView(iv);
        layout.addView(tv);
        layout.setVisibility(View.GONE);
        return layout;
    }

    private int getDrawableIdIfExists(String name) {
        try {
            return requireContext().getResources().getIdentifier(name, "drawable", requireContext().getPackageName());
        } catch (Exception e) {
            return 0;
        }
    }

    private int dpToPx(int dp) {
        float scale = requireContext().getResources().getDisplayMetrics().density;
        return Math.round(dp * scale);
    }

    private void createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && getContext() != null) {
            NotificationChannel channel = new NotificationChannel(
                    CHANNEL_ID,
                    "Critical Alerts",
                    NotificationManager.IMPORTANCE_HIGH
            );
            channel.setDescription("Important patient critical alerts");
            channel.enableLights(true);
            channel.enableVibration(true);
            channel.setVibrationPattern(new long[]{0, 1000});
            channel.setLockscreenVisibility(android.app.Notification.VISIBILITY_PRIVATE);

            NotificationManager nm = (NotificationManager) requireContext().getSystemService(NotificationManager.class);
            if (nm != null) nm.createNotificationChannel(channel);
        }
    }

    private void showPendingNotificationsNow() {
        synchronized (pendingNotifList) {
            if (pendingNotifList.isEmpty()) return;
            List<CriticalNotification> toShow = new ArrayList<>(pendingNotifList);
            pendingNotifList.clear();
            showSystemNotification(toShow);
            vibrateDevice();
            showCustomNotificationDialog(toShow);
        }
    }

    private void showCustomNotificationDialog(List<CriticalNotification> notifications) {
        if (!isAdded() || getContext() == null) return;

        if (activeNotifDialog != null && activeNotifDialog.isShowing()) {
            activeNotifDialog.dismiss();
        }

        LayoutInflater inflater = LayoutInflater.from(getContext());
        View dialogView = inflater.inflate(R.layout.dialog_critical_notifications, null);

        RecyclerView rvNotifications = dialogView.findViewById(R.id.rv_notifications);
        MaterialButton btnViewAlerts = dialogView.findViewById(R.id.btn_view_alerts);
        MaterialButton btnDismiss = dialogView.findViewById(R.id.btn_dismiss);
        ImageView ivClose = dialogView.findViewById(R.id.iv_dialog_close);

        if (rvNotifications != null) {
            rvNotifications.setLayoutManager(new LinearLayoutManager(getContext()));
            rvNotifications.setHasFixedSize(true);
            CriticalNotificationAdapter adapter = new CriticalNotificationAdapter(notifications);
            rvNotifications.setAdapter(adapter);
        }

        AlertDialog.Builder builder = new AlertDialog.Builder(getContext(), R.style.CustomDialogTheme);
        builder.setView(dialogView);
        final AlertDialog dialog = builder.create();
        dialog.setCancelable(true);
        activeNotifDialog = dialog;

        if (btnViewAlerts != null) {
            btnViewAlerts.setOnClickListener(v -> {
                dialog.dismiss();
                loadFragment(new DocAlertsFragment(), R.id.nav_alerts);
            });
        }
        if (btnDismiss != null) btnDismiss.setOnClickListener(v -> dialog.dismiss());
        if (ivClose != null) ivClose.setOnClickListener(v -> dialog.dismiss());

        dialog.show();
    }
    private void showSystemNotification(List<CriticalNotification> notifications) {
        if (getContext() == null || notifications == null || notifications.isEmpty()) return;

        String title = notifications.size() == 1 ? "Critical Notification" : notifications.size() + " Critical Alerts";

        StringBuilder bigText = new StringBuilder();
        for (int i = 0; i < notifications.size() && i < 5; i++) {
            bigText.append("• ").append(notifications.get(i).getMessage()).append("\n\n");
        }
        if (notifications.size() > 5) {
            bigText.append("And ").append(notifications.size() - 5).append(" more...");
        }

        Intent intent = new Intent(requireContext(), DoctorActivity.class);
        intent.putExtra("navigateTo", R.id.nav_alerts);
        intent.setFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);

        // FIX: PendingIntent flags (Android 12+)
        int flags = PendingIntent.FLAG_UPDATE_CURRENT;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) flags |= PendingIntent.FLAG_IMMUTABLE;

        PendingIntent pendingIntent = PendingIntent.getActivity(
                requireContext(),
                (int) System.currentTimeMillis(),
                intent,
                flags
        );

        NotificationCompat.Builder builder = new NotificationCompat.Builder(requireContext(), CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_bell)
                .setContentTitle(title)
                .setContentText(notifications.get(0).getMessage())
                .setStyle(new NotificationCompat.BigTextStyle().bigText(bigText.toString()))
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setCategory(NotificationCompat.CATEGORY_ALARM)
                .setContentIntent(pendingIntent)
                .setAutoCancel(true)
                .setSound(RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION))
                .setVibrate(new long[]{0, 1000})
                .setDefaults(NotificationCompat.DEFAULT_ALL);

        if (ContextCompat.checkSelfPermission(requireContext(), android.Manifest.permission.POST_NOTIFICATIONS)
                == PackageManager.PERMISSION_GRANTED) {
            NotificationManagerCompat.from(requireContext())
                    .notify((int) System.currentTimeMillis(), builder.build());
        } else {
            ActivityCompat.requestPermissions(
                    requireActivity(),
                    new String[]{android.Manifest.permission.POST_NOTIFICATIONS},
                    REQUEST_CODE_POST_NOTIFICATIONS
            );
        }
    }

    private static class CriticalNotificationAdapter extends RecyclerView.Adapter<CriticalNotificationAdapter.ViewHolder> {
        private final List<CriticalNotification> notifications;

        CriticalNotificationAdapter(List<CriticalNotification> notifications) {
            this.notifications = notifications != null ? notifications : new ArrayList<>();
        }

        @NonNull
        @Override
        public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            View v = LayoutInflater.from(parent.getContext()).inflate(R.layout.item_notification_dialog, parent, false);
            return new ViewHolder(v);
        }

        @Override
        public void onBindViewHolder(@NonNull ViewHolder holder, int position) {
            CriticalNotification n = notifications.get(position);
            holder.tvMessage.setText(n.getMessage());
            holder.divider.setVisibility(position == notifications.size() - 1 ? View.GONE : View.VISIBLE);
        }

        @Override
        public int getItemCount() {
            return notifications.size();
        }

        static class ViewHolder extends RecyclerView.ViewHolder {
            final View divider;
            final TextView tvMessage;

            ViewHolder(View itemView) {
                super(itemView);
                tvMessage = itemView.findViewById(R.id.tv_notification_message);
                divider = itemView.findViewById(R.id.divider);
            }
        }
    }
    private void vibrateDevice() {
        if (getContext() == null) return;
        Vibrator v = (Vibrator) requireContext().getSystemService(Context.VIBRATOR_SERVICE);
        if (v == null) return;

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            v.vibrate(VibrationEffect.createOneShot(1000L, VibrationEffect.DEFAULT_AMPLITUDE));
        } else {
            //noinspection deprecation
            v.vibrate(1000L);
        }
    }
    private void loadFragment(Fragment fragment, int navId) {
        FragmentTransaction transaction = getParentFragmentManager().beginTransaction();
        transaction.replace(R.id.fragment_container, fragment);
        transaction.addToBackStack(null);
        transaction.commit();

        if (getActivity() instanceof DoctorActivity) {
            ((DoctorActivity) getActivity()).updateNavState(navId);
        }
    }

    private void updateViewState(View activeView, View... inactiveViews) {
        if (activeView != null) {
            if (activeView.getId() == R.id.avatar_container || activeView.getId() == R.id.add_patient_container) {
                activeView.setBackgroundResource(R.drawable.bg_brand_circle_dark);
                activeView.setForeground(null);
            } else if (getContext() != null) {
                TransitionDrawable transition = (TransitionDrawable) getContext().getDrawable(R.drawable.bottom_nav_transition);
                activeView.setBackground(transition);
                if (transition != null) transition.startTransition(200);
            }

            if (activeView instanceof FrameLayout) {
                int iconId =
                        activeView.getId() == R.id.avatar_container ? R.id.ic_person_circle :
                                activeView.getId() == R.id.bell_container ? R.id.ic_bell :
                                        activeView.getId() == R.id.add_patient_container ? R.id.ic_add_patient :
                                                0;

                ImageView icon = activeView.findViewById(iconId);
                if (icon != null) icon.setColorFilter(ContextCompat.getColor(requireContext(), COLOR_ACTIVE));
            } else if (activeView instanceof TextView) {
                ((TextView) activeView).setTextColor(ContextCompat.getColor(requireContext(), COLOR_ACTIVE));
            }
        }

        for (View view : inactiveViews) {
            if (view == null) continue;

            if (view.getId() == R.id.avatar_container || view.getId() == R.id.add_patient_container) {
                view.setBackgroundResource(R.drawable.bg_brand_circle_dark);
                view.setForeground(null);
            } else {
                view.setBackground(null);
            }

            if (view instanceof FrameLayout) {
                int iconId =
                        view.getId() == R.id.avatar_container ? R.id.ic_person_circle :
                                view.getId() == R.id.bell_container ? R.id.ic_bell :
                                        view.getId() == R.id.add_patient_container ? R.id.ic_add_patient :
                                                0;

                ImageView icon = view.findViewById(iconId);
                if (icon != null) icon.setColorFilter(ContextCompat.getColor(requireContext(), COLOR_INACTIVE));
            } else if (view instanceof TextView) {
                ((TextView) view).setTextColor(ContextCompat.getColor(requireContext(), COLOR_INACTIVE));
            }
        }
    }

    private void applyClickAnimation(View view) {
        AnimationSet animationSet = new AnimationSet(true);

        ScaleAnimation scaleDown = new ScaleAnimation(
                1f, 0.96f, 1f, 0.96f,
                Animation.RELATIVE_TO_SELF, 0.5f,
                Animation.RELATIVE_TO_SELF, 0.5f
        );
        scaleDown.setDuration(ANIMATION_DURATION);

        ScaleAnimation scaleUp = new ScaleAnimation(
                0.96f, 1f, 0.96f, 1f,
                Animation.RELATIVE_TO_SELF, 0.5f,
                Animation.RELATIVE_TO_SELF, 0.5f
        );
        scaleUp.setDuration(ANIMATION_DURATION);
        scaleUp.setStartOffset(ANIMATION_DURATION);

        animationSet.addAnimation(scaleDown);
        animationSet.addAnimation(scaleUp);

        view.startAnimation(animationSet);
    }


    private List<CriticalNotification> extractNotificationsFromSnapshot(DataSnapshot notifSnapshot) {
        List<CriticalNotification> out = new ArrayList<>();

        String patientId = notifSnapshot.child("patientId").getValue(String.class);
        String patientName = notifSnapshot.child("patientName").getValue(String.class);

        // FIX: timestamp can be Long/String and might be stored under "timestamp"
        Object tsObj = notifSnapshot.child("timestamp").getValue();

        String timestamp;
        if (tsObj instanceof Long) {
            timestamp = new SimpleDateFormat(
                    "dd MMM yyyy, hh:mm a",
                    Locale.getDefault()
            ).format(new Date((Long) tsObj));
        } else if (tsObj != null) {
            timestamp = tsObj.toString();
        } else {
            timestamp = "";
        }


        DataSnapshot criticalResultsSnapshot = notifSnapshot.child("criticalResults");
        for (DataSnapshot resultSnapshot : criticalResultsSnapshot.getChildren()) {
            String testName = resultSnapshot.child("testName").getValue(String.class);
            String value = resultSnapshot.child("value").getValue(String.class);
            String alertMessage = resultSnapshot.child("alertMessage").getValue(String.class);
            String category = resultSnapshot.child("category").getValue(String.class);

            if (patientId != null && patientName != null && testName != null && value != null && alertMessage != null) {
                String message = String.format(Locale.getDefault(),
                        "Patient: %s (ID: %s) — %s\n%s: %s • %s\nTime: %s",
                        patientName, patientId, category, testName, value, alertMessage, timestamp);
                out.add(new CriticalNotification(message));
            }
        }
        return out;
    }
    // ===== Models / Adapters =====

    private static class CriticalNotification {
        private final String message;
        CriticalNotification(String message) { this.message = message; }
        String getMessage() { return message; }
    }

    private static class Patient {
        final int age;
        final String contactNumber;
        final String diagnosis;
        final boolean discharged;
        final String fullName;
        final String gender;
        final String patientId;
        final String photoUrl;
        String status;
        final String testsOrdered;
        final String wardRoom;
        final String activeCaseId;
        String labTechId;

        Patient(String patientId, String fullName, String photoUrl, int age, String gender, String contactNumber,
                String diagnosis, String wardRoom, String testsOrdered, String status, boolean discharged,
                String activeCaseId, String labTechId) {
            this.patientId = patientId;
            this.fullName = fullName;
            this.photoUrl = photoUrl;
            this.age = age;
            this.gender = gender;
            this.contactNumber = contactNumber;
            this.diagnosis = diagnosis;
            this.wardRoom = wardRoom;
            this.testsOrdered = testsOrdered;
            this.status = status;
            this.discharged = discharged;
            this.activeCaseId = activeCaseId;
            this.labTechId = labTechId;
        }
    }

    private static class LabTechRow {
        final String labTechId;
        final String name;
        final String dept;
        LabTechRow(String id, String name, String dept) {
            this.labTechId = id;
            this.name = name;
            this.dept = dept;
        }
    }

    private static class LabTechAdapter extends RecyclerView.Adapter<LabTechAdapter.VH> {
        interface PickListener { void onPick(LabTechRow row); }
        private final List<LabTechRow> items;
        private final PickListener listener;
        LabTechAdapter(List<LabTechRow> items, PickListener listener) {
            this.items = items;
            this.listener = listener;
        }
        @NonNull @Override public VH onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            View v = LayoutInflater.from(parent.getContext()).inflate(R.layout.item_labtech_pick, parent, false);
            return new VH(v);
        }
        @Override public void onBindViewHolder(@NonNull VH holder, int position) { holder.bind(items.get(position)); }
        @Override public int getItemCount() { return items.size(); }
        class VH extends RecyclerView.ViewHolder {
            TextView tvName, tvDept;
            VH(View item) {
                super(item);
                tvName = item.findViewById(R.id.tvLabtechName);
                tvDept = item.findViewById(R.id.tvLabtechDept);
            }
            void bind(LabTechRow row) {
                tvName.setText(row.name);
                tvDept.setText(TextUtils.isEmpty(row.dept) ? "Lab Technician" : row.dept);
                itemView.setOnClickListener(v -> listener.onPick(row));
            }
        }
    }

    private class PatientAdapter extends ListAdapter<Patient, PatientAdapter.PatientViewHolder> {
        private final String doctorId;

        PatientAdapter(String doctorId) {
            super(new DiffUtil.ItemCallback<Patient>() {
                @Override public boolean areItemsTheSame(@NonNull Patient oldItem, @NonNull Patient newItem) {
                    return oldItem.patientId.equals(newItem.patientId);
                }
                @Override public boolean areContentsTheSame(@NonNull Patient o, @NonNull Patient n) {
                    return o.patientId.equals(n.patientId)
                            && o.fullName.equals(n.fullName)
                            && ((o.photoUrl != null) ? o.photoUrl.equals(n.photoUrl) : n.photoUrl == null)
                            && o.age == n.age
                            && ((o.gender != null) ? o.gender.equals(n.gender) : n.gender == null)
                            && ((o.contactNumber != null) ? o.contactNumber.equals(n.contactNumber) : n.contactNumber == null)
                            && ((o.diagnosis != null) ? o.diagnosis.equals(n.diagnosis) : n.diagnosis == null)
                            && ((o.wardRoom != null) ? o.wardRoom.equals(n.wardRoom) : n.wardRoom == null)
                            && ((o.testsOrdered != null) ? o.testsOrdered.equals(n.testsOrdered) : n.testsOrdered == null)
                            && ((o.activeCaseId != null) ? o.activeCaseId.equals(n.activeCaseId) : n.activeCaseId == null)
                            && ((o.labTechId != null) ? o.labTechId.equals(n.labTechId) : n.labTechId == null)
                            && o.status.equals(n.status)
                            && o.discharged == n.discharged;
                }
            });
            this.doctorId = doctorId;
        }

        @NonNull @Override public PatientViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            View v = LayoutInflater.from(parent.getContext()).inflate(R.layout.item_patient, parent, false);
            return new PatientViewHolder(v);
        }

        @Override
        public void onBindViewHolder(@NonNull PatientViewHolder holder, int position) {
            final Patient p = getItem(position);
            if (p == null) return;

            holder.nameText.setText(p.fullName != null ? p.fullName : "Patient");
            holder.idText.setText("ID: " + (p.patientId != null ? p.patientId : "N/A"));
            holder.statusText.setText(p.status != null ? p.status : "Stable");

            // Avatar not used; guard against null and hide
            if (holder.ivAvatar != null) {
                holder.ivAvatar.setVisibility(View.GONE);
            }

            // Status dot + color
            int statusDrawable;
            int statusColorRes;

            String st = (p.status == null) ? "" : p.status;
            if ("Critical".equalsIgnoreCase(st)) {
                statusDrawable = R.drawable.bg_status_dot_red_dark;
                statusColorRes = R.color.urgent;
            } else if ("Recovering".equalsIgnoreCase(st)) {
                statusDrawable = R.drawable.bg_status_dot_blue_dark;
                statusColorRes = R.color.blue_500;
            } else {
                statusDrawable = R.drawable.bg_status_dot_green_dark;
                statusColorRes = R.color.green_500;
            }

            holder.statusDot.setBackgroundResource(statusDrawable);
            holder.statusText.setTextColor(ContextCompat.getColor(holder.itemView.getContext(), statusColorRes));

            bindReportBadge(holder.reportStatus, p.patientId, p.testsOrdered);

            // ✅ Real workflow: click opens details workspace always
            holder.itemView.setOnClickListener(v -> openPatientDetails(p));

            // Optional shortcut: long press = assign lab tech
            holder.itemView.setOnLongClickListener(v -> {
                showAssignLabTechSheet(p);
                return true;
            });
        }


        class PatientViewHolder extends RecyclerView.ViewHolder {
            final TextView idText;
            final ShapeableImageView ivAvatar;
            final TextView nameText;
            final View statusDot;
            final TextView statusText;
            final TextView reportStatus;

            PatientViewHolder(@NonNull View itemView) {
                super(itemView);
                ivAvatar = itemView.findViewById(R.id.iv_avatar);
                nameText = itemView.findViewById(R.id.patient_name);
                idText = itemView.findViewById(R.id.patient_id);
                statusDot = itemView.findViewById(R.id.status_dot);
                statusText = itemView.findViewById(R.id.status_text);
                reportStatus = itemView.findViewById(R.id.report_status);
            }
        }
    }

    private void bindReportBadge(@Nullable TextView badge, @Nullable String patientId, @Nullable String testsOrdered) {
        if (badge == null) return;
        if (TextUtils.isEmpty(patientId)) {
            badge.setVisibility(View.GONE);
            return;
        }

        String cached = latestReportLabels.get(patientId);
        if (cached != null) {
            if (cached.isEmpty()) {
                badge.setVisibility(View.VISIBLE);
                badge.setText(TextUtils.isEmpty(testsOrdered)
                        ? "Awaiting results"
                        : "Awaiting results for " + testsOrdered);
            } else {
                badge.setVisibility(View.VISIBLE);
                badge.setText(cached);
            }
            return;
        }

        // Default while fetching
        badge.setVisibility(View.VISIBLE);
        badge.setText(TextUtils.isEmpty(testsOrdered)
                ? "Awaiting results"
                : "Awaiting results for " + testsOrdered);
        fetchLatestReportLabel(patientId, testsOrdered, badge);
    }
}
