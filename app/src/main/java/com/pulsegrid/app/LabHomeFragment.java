package com.pulsegrid.app;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.util.Log;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.DiffUtil;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.textfield.TextInputEditText;
import com.google.firebase.database.DataSnapshot;
import com.google.firebase.database.DatabaseError;
import com.google.firebase.database.DatabaseReference;
import com.google.firebase.database.FirebaseDatabase;
import com.google.firebase.database.Query;
import com.google.firebase.database.ValueEventListener;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

public class LabHomeFragment extends Fragment {

    private static final String PREF_NAME = "TestResultsPrefs";
    private static final String USER_PREF_NAME = "UserPrefs";
    private static final String TAG = "LabHomeFragment";
    private static final String KEY_USER_ID = "userId";

    // UI
    private TextView tvWelcome;
    private TextView tvSub;
    private TextView tvPatientsAssigned;
    private TextView tvReportsSubmitted;
    private TextView tvPendingReports;
    private TextView tvPatientsCount;
    private RecyclerView recyclerView;
    private FrameLayout notificationsLayout;
    private TextInputEditText searchEditText;

    // Empty / progress
    private View emptyStateContainer;
    private ImageView ivEmptyDrawable;
    private TextView tvEmptyMessage;
    private ProgressBar progressBar;

    // Data
    private LabTechPatientAdapter adapter;
    private final List<LabReportsFragment.LabTechPatient> patients = new ArrayList<>();
    private final List<LabReportsFragment.LabTechPatient> allPatients = new ArrayList<>();
    private String currentSearchQuery = "";

    // ✅ keep extra fields here (since LabTechPatient model may not have getters/setters)
    private final Map<String, String> diagnosisByPatientId = new HashMap<>();
    private final Map<String, String> wardRoomByPatientId = new HashMap<>();
    private final Map<String, String> reportStatusByPatientId = new HashMap<>();

    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, ViewGroup container, Bundle savedInstanceState) {
        View view = inflater.inflate(R.layout.fragment_lab_home, container, false);

        tvWelcome = view.findViewById(R.id.tvWelcome);
        tvSub = view.findViewById(R.id.tvSub);
        tvPatientsAssigned = view.findViewById(R.id.tvPatientsAssigned);
        tvReportsSubmitted = view.findViewById(R.id.tvReportsSubmitted);
        tvPendingReports = view.findViewById(R.id.tvPendingReports);
        tvPatientsCount = view.findViewById(R.id.tvPatientsCount);

        recyclerView = view.findViewById(R.id.recyclerViewPatients);
        recyclerView.setLayoutManager(new LinearLayoutManager(getContext()));
        recyclerView.setHasFixedSize(true);
        recyclerView.setItemViewCacheSize(20);

        emptyStateContainer = view.findViewById(R.id.emptyStateContainer);
        ivEmptyDrawable = view.findViewById(R.id.ivEmptyDrawable);
        tvEmptyMessage = view.findViewById(R.id.tvEmptyMessage);
        progressBar = view.findViewById(R.id.progressBar);

        notificationsLayout = view.findViewById(R.id.notifications);
        searchEditText = view.findViewById(R.id.searchEditText);
        setupSearch();

        adapter = new LabTechPatientAdapter(patients, patient -> {
            String pid = patient.getPatientId();

            Bundle b = new Bundle();
            b.putString("patientId", patient.getPatientId());
            b.putString("patientName", patient.getFullName());
            b.putInt("patientAge", patient.getAge());
            b.putString("patientGender", patient.getGender());
            b.putString("photoUrl", patient.getPhotoUrl());
            b.putString("testsOrdered", patient.getTestsOrdered());
            b.putString("doctorId", patient.getDoctorId());
            b.putString("doctorName", safe(patient.getDoctorName()));
            b.putString("contactNumber", patient.getContactNumber());

            // ✅ These were crashing because LabTechPatient may not have getDiagnosis()/setDiagnosis()
            b.putString("diagnosis", safe(diagnosisByPatientId.get(pid)));
            b.putString("wardRoom", safe(wardRoomByPatientId.get(pid)));

            Log.d(TAG, "Navigate -> LabPatientsDataFragment patientId=" + pid + " doctorId=" + patient.getDoctorId());
            LabPatientsDataFragment fragment = new LabPatientsDataFragment();
            fragment.setArguments(b);

            requireActivity().getSupportFragmentManager().beginTransaction()
                    .replace(R.id.fragment_container, fragment)
                    .addToBackStack(null)
                    .commit();
        });

        recyclerView.setAdapter(adapter);
        return view;
    }

    private void setupSearch() {
        if (searchEditText == null) return;
        searchEditText.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {}
            @Override
            public void afterTextChanged(Editable s) {
                currentSearchQuery = s == null ? "" : s.toString();
                applySearchFilterInternal(false);
            }
        });
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);

        String name;
        String department;
        String labTechnicianId;

        Bundle bundle = getArguments();
        if (bundle != null && bundle.containsKey("name") && bundle.containsKey("department") && bundle.containsKey("userId")) {
            name = bundle.getString("name", "Unknown Lab Technician");
            department = bundle.getString("department", "N/A");
            labTechnicianId = bundle.getString("userId", "");
        } else {
            SharedPreferences prefs = requireContext().getSharedPreferences(USER_PREF_NAME, requireContext().MODE_PRIVATE);
            name = prefs.getString("name", "Unknown Lab Technician");
            department = prefs.getString("department", "N/A");
            labTechnicianId = prefs.getString(KEY_USER_ID, "");
        }

        if (tvWelcome != null) tvWelcome.setText("Welcome, " + name);
        if (tvSub != null) {
            tvSub.setText(department + " • " + new SimpleDateFormat("EEEE, MMMM d", Locale.getDefault()).format(new Date()));
        }

        if (notificationsLayout != null) {
            notificationsLayout.setOnClickListener(v -> {
                try {
                    LabTechNotificationsFragment fragment = new LabTechNotificationsFragment();
                    requireActivity().getSupportFragmentManager().beginTransaction()
                            .replace(R.id.fragment_container, fragment)
                            .addToBackStack("LabTechNotificationsFragment")
                            .commit();
                } catch (Exception e) {
                    Log.e(TAG, "Navigation error", e);
                    Toast.makeText(getContext(), "Navigation error: " + e.getMessage(), Toast.LENGTH_SHORT).show();
                }
            });
        }

        if (!TextUtils.isEmpty(labTechnicianId) && !"N/A".equals(department)) {
            List<LabReportsFragment.LabTechPatient> cached = loadCacheFromPrefs(labTechnicianId);
            if (!cached.isEmpty()) {
                allPatients.clear();
                allPatients.addAll(cached);
                applySearchFilterInternal(false);
            } else {
                showLoading(true);
            }
            fetchPatientsForLabTechnician(labTechnicianId, department);
        } else {
            Toast.makeText(getContext(), "Error: Lab Technician ID or department not found", Toast.LENGTH_LONG).show();
            tvPatientsAssigned.setText("0");
            tvReportsSubmitted.setText("0");
            tvPendingReports.setText("0");
            tvPatientsCount.setText("0 patients");
            updatePatientList(new ArrayList<>());
            toggleEmptyState(true, "No patients");
        }
    }

    private void showLoading(boolean loading) {
        if (progressBar == null || recyclerView == null || emptyStateContainer == null) return;
        if (loading) {
            progressBar.setVisibility(View.VISIBLE);
            recyclerView.setVisibility(View.GONE);
            emptyStateContainer.setVisibility(View.VISIBLE);
            if (ivEmptyDrawable != null) ivEmptyDrawable.setVisibility(View.GONE);
            if (tvEmptyMessage != null) tvEmptyMessage.setVisibility(View.GONE);
        } else {
            progressBar.setVisibility(View.GONE);
            emptyStateContainer.setVisibility(View.GONE);
            recyclerView.setVisibility(View.VISIBLE);
        }
    }

    private void toggleEmptyState(boolean show, String message) {
        if (emptyStateContainer == null || recyclerView == null) return;
        if (show) {
            emptyStateContainer.setVisibility(View.VISIBLE);
            if (ivEmptyDrawable != null) ivEmptyDrawable.setVisibility(View.VISIBLE);
            if (tvEmptyMessage != null) {
                tvEmptyMessage.setVisibility(View.VISIBLE);
                tvEmptyMessage.setText(message);
            }
            if (progressBar != null) progressBar.setVisibility(View.GONE);
            recyclerView.setVisibility(View.GONE);
        } else {
            emptyStateContainer.setVisibility(View.GONE);
            recyclerView.setVisibility(View.VISIBLE);
        }
    }

    private void fetchPatientsForLabTechnician(String labTechnicianId, String department) {
        // submitted today (local cache)
        int submittedTodayCount = 0;
        SharedPreferences resultsPrefs = requireContext().getSharedPreferences(PREF_NAME, requireContext().MODE_PRIVATE);
        SimpleDateFormat dateFormat = new SimpleDateFormat("yyyy-MM-dd", Locale.getDefault());
        String today = dateFormat.format(new Date());

        for (Map.Entry<String, ?> entry : resultsPrefs.getAll().entrySet()) {
            String key = entry.getKey();
            if (key != null && key.startsWith(labTechnicianId + "_")) {
                try {
                    Object raw = entry.getValue();
                    if (!(raw instanceof String)) continue;
                    JSONObject resultJson = new JSONObject((String) raw);
                    String timestamp = resultJson.optString("timestamp", "");
                    if (timestamp.startsWith(today)) submittedTodayCount++;
                } catch (Exception ignored) {}
            }
        }

        // supplement with server-side notifications of submitted reports (source of truth)
        DatabaseReference notifRef = FirebaseDatabase.getInstance()
                .getReference("lab_notifications")
                .child(labTechnicianId);

        final int baseSubmittedToday = submittedTodayCount;
        notifRef.addListenerForSingleValueEvent(new ValueEventListener() {
            @Override public void onDataChange(@NonNull DataSnapshot snapshot) {
                int serverCount = 0;
                for (DataSnapshot child : snapshot.getChildren()) {
                    String type = child.child("type").getValue(String.class);
                    Object tsObj = child.child("timestampMs").getValue();
                    long ts = 0L;
                    if (tsObj instanceof Long) ts = (Long) tsObj;
                    else if (tsObj instanceof String) { try { ts = Long.parseLong((String) tsObj); } catch (Exception ignored) {} }
                    if (!"RESULT_SUBMITTED".equalsIgnoreCase(type)) continue;
                    if (ts <= 0) continue;
                    String day = dateFormat.format(new Date(ts));
                    if (today.equals(day)) serverCount++;
                }
                int total = baseSubmittedToday + serverCount;
                if (tvReportsSubmitted != null) tvReportsSubmitted.setText(String.valueOf(total));
            }
            @Override public void onCancelled(@NonNull DatabaseError error) {
                if (tvReportsSubmitted != null) tvReportsSubmitted.setText(String.valueOf(baseSubmittedToday));
            }
        });

        DatabaseReference patientsRef = FirebaseDatabase.getInstance().getReference("patients");
        int finalSubmittedTodayCount = submittedTodayCount;

        patientsRef.addValueEventListener(new ValueEventListener() {
            @Override
            public void onDataChange(@NonNull DataSnapshot snapshot) {
                List<LabReportsFragment.LabTechPatient> newPatients = new ArrayList<>();
                diagnosisByPatientId.clear();
                wardRoomByPatientId.clear();

                int assignedCount = 0;
                int pendingCount = 0;
                int labTechPatientCount = 0;
                int submittedCount = 0;

                for (DataSnapshot doctorSnapshot : snapshot.getChildren()) {
                    String doctorId = doctorSnapshot.getKey();
                    for (DataSnapshot patientSnapshot : doctorSnapshot.getChildren()) {
                        try {
                            String patientId = patientSnapshot.child("patientId").getValue(String.class);
                            String fullName = patientSnapshot.child("fullName").getValue(String.class);
                            Integer age = patientSnapshot.child("age").getValue(Integer.class);
                            String gender = patientSnapshot.child("gender").getValue(String.class);

                            String contactNumber = safe(patientSnapshot.child("contactNumber").getValue(String.class));
                            String diagnosis = safe(patientSnapshot.child("diagnosis").getValue(String.class));
                            String photoUrl = safe(patientSnapshot.child("photoUrl").getValue(String.class));
                            String wardRoom = safe(patientSnapshot.child("wardRoom").getValue(String.class));
                            String testsOrdered = safe(patientSnapshot.child("testsOrdered").getValue(String.class));

                            if (TextUtils.isEmpty(patientId) || TextUtils.isEmpty(fullName) || age == null || TextUtils.isEmpty(gender) || TextUtils.isEmpty(doctorId)) {
                                continue;
                            }

                            assignedCount++;

                            // scope to this lab tech using available patient data:
                            boolean assignedToThisLabTech = false;
                            // direct fields
                            String pLabTech = patientSnapshot.child("labTechId").getValue(String.class);
                            if (TextUtils.isEmpty(pLabTech)) pLabTech = patientSnapshot.child("labTech").getValue(String.class);
                            if (labTechnicianId.equals(pLabTech)) assignedToThisLabTech = true;
                            // active case
                            String activeCaseLabTech = patientSnapshot.child("activeCase").child("labTechId").getValue(String.class);
                            if (!assignedToThisLabTech && labTechnicianId.equals(activeCaseLabTech)) assignedToThisLabTech = true;
                            // orders under this patient (cases/{patient}/labOrders)
                            if (!assignedToThisLabTech && patientSnapshot.child("labOrders").exists()) {
                                for (DataSnapshot order : patientSnapshot.child("labOrders").getChildren()) {
                                    String lt = order.child("labTechId").getValue(String.class);
                                    if (labTechnicianId.equals(lt)) {
                                        assignedToThisLabTech = true;
                                        break;
                                    }
                                }
                            }
                            // testResults keyed by labTechId
                            if (!assignedToThisLabTech && patientSnapshot.child("testResults").child(labTechnicianId).exists()) {
                                assignedToThisLabTech = true;
                            }
                            if (!assignedToThisLabTech) continue;

                            // pending logic based on test orders for this patient+department
                            boolean hasDepartment = false;
                            boolean hasOrderForDept = patientSnapshot.child("tests").exists()
                                    || patientSnapshot.child("labOrders").exists();

                            DataSnapshot testResultsSnapshot = patientSnapshot.child("testResults");
                            if (testResultsSnapshot.exists()) {
                                for (DataSnapshot labTechSnapshot : testResultsSnapshot.getChildren()) {
                                    for (DataSnapshot categorySnapshot : labTechSnapshot.getChildren()) {
                                        String cat = categorySnapshot.getKey();
                                        if (!TextUtils.isEmpty(cat) && !TextUtils.isEmpty(department) && cat.equalsIgnoreCase(department)) {
                                            hasDepartment = true;
                                            break;
                                        }
                                    }
                                    if (hasDepartment) break;
                                }
                            }

                            // Only count as pending if an order exists for this patient/department but no submitted result yet
                            if (hasOrderForDept && !hasDepartment) pendingCount++;

                            // Only show patients who have some testResults node (any labtech) OR keep all? (your old logic showed only reported)
                            if (testResultsSnapshot.exists()) {
                                submittedCount++;
                                labTechPatientCount++;

                                LabReportsFragment.LabTechPatient p = new LabReportsFragment.LabTechPatient(
                                        doctorId,
                                        patientId,
                                        fullName,
                                        age,
                                        gender,
                                        contactNumber,
                                        testsOrdered,
                                        photoUrl,
                                        wardRoom,
                                        "Unknown Doctor"
                                );

                                // ✅ store extra fields externally (no get/set methods needed)
                                diagnosisByPatientId.put(patientId, diagnosis);
                                wardRoomByPatientId.put(patientId, wardRoom);
                                fetchLatestReportLabel(p);

                                newPatients.add(p);

                                // hydrate lifetime tests asynchronously
                                fetchLifetimeTestsForPatient(p);
                            }

                        } catch (Exception e) {
                            Log.w(TAG, "Failed to read patient: " + patientSnapshot.getKey(), e);
                        }
                    }
                }

                if (tvPatientsAssigned != null) tvPatientsAssigned.setText(String.valueOf(assignedCount));
                if (tvReportsSubmitted != null) {
                    int total = Math.max(submittedCount, finalSubmittedTodayCount);
                    tvReportsSubmitted.setText(String.valueOf(total));
                }
                if (tvPendingReports != null) tvPendingReports.setText(String.valueOf(pendingCount));
                if (tvPatientsCount != null) tvPatientsCount.setText(labTechPatientCount + " patients");

                allPatients.clear();
                allPatients.addAll(newPatients);
                applySearchFilterInternal(true);

                // Replace pending with authoritative inbox count

                saveCacheToPrefs(labTechnicianId, newPatients);
            }

            @Override
            public void onCancelled(@NonNull DatabaseError error) {
                Log.e(TAG, "Error fetching patients", error.toException());
                Toast.makeText(getContext(), "Error fetching patients: " + error.getMessage(), Toast.LENGTH_LONG).show();
                if (tvPatientsAssigned != null) tvPatientsAssigned.setText("0");
                if (tvReportsSubmitted != null) tvReportsSubmitted.setText("0");
                if (tvPendingReports != null) tvPendingReports.setText("0");
                if (tvPatientsCount != null) tvPatientsCount.setText("0 patients");
                updatePatientList(new ArrayList<>());
                showLoading(false);
                toggleEmptyState(true, "Failed to load patients");
            }
        });
    }

    private void updatePatientList(List<LabReportsFragment.LabTechPatient> newList) {
        final List<LabReportsFragment.LabTechPatient> oldList = new ArrayList<>(patients);

        DiffUtil.DiffResult diffResult = DiffUtil.calculateDiff(new DiffUtil.Callback() {
            @Override public int getOldListSize() { return oldList.size(); }
            @Override public int getNewListSize() { return newList.size(); }

            @Override
            public boolean areItemsTheSame(int oldItemPosition, int newItemPosition) {
                return safe(oldList.get(oldItemPosition).getPatientId())
                        .equals(safe(newList.get(newItemPosition).getPatientId()));
            }

            @Override
            public boolean areContentsTheSame(int oldItemPosition, int newItemPosition) {
                LabReportsFragment.LabTechPatient a = oldList.get(oldItemPosition);
                LabReportsFragment.LabTechPatient b = newList.get(newItemPosition);

                return safe(a.getFullName()).equals(safe(b.getFullName()))
                        && a.getAge() == b.getAge()
                        && safe(a.getGender()).equals(safe(b.getGender()))
                        && safe(a.getTestsOrdered()).equals(safe(b.getTestsOrdered()))
                        && safe(a.getWardRoom()).equals(safe(b.getWardRoom()))
                        && safe(a.getPhotoUrl()).equals(safe(b.getPhotoUrl()));
            }
        });

        patients.clear();
        patients.addAll(newList);
        diffResult.dispatchUpdatesTo(adapter);
        showLoading(false);
    }

    private void applySearchFilterInternal(boolean showMessage) {
        String q = currentSearchQuery == null ? "" : currentSearchQuery.trim().toLowerCase(Locale.ROOT);
        List<LabReportsFragment.LabTechPatient> filtered = new ArrayList<>();

        for (LabReportsFragment.LabTechPatient p : allPatients) {
            if (matchesSearch(p, q)) filtered.add(p);
        }

        updatePatientList(filtered);

        if (showMessage) {
            toggleEmptyState(filtered.isEmpty(), filtered.isEmpty() ? "No patient's reports submitted yet" : "");
        } else if (allPatients.isEmpty()) {
            toggleEmptyState(true, "No patient's reports submitted yet");
        } else {
            toggleEmptyState(filtered.isEmpty(), filtered.isEmpty() ? "No matching patients" : "");
        }
    }

    private boolean matchesSearch(LabReportsFragment.LabTechPatient patient, String query) {
        if (patient == null) return false;
        if (TextUtils.isEmpty(query)) return true;

        if (safe(patient.getFullName()).toLowerCase(Locale.ROOT).contains(query)) return true;
        if (safe(patient.getPatientId()).toLowerCase(Locale.ROOT).contains(query)) return true;
        if (safe(patient.getTestsOrdered()).toLowerCase(Locale.ROOT).contains(query)) return true;

        // ✅ search diagnosis too (stored externally)
        String diag = diagnosisByPatientId.get(patient.getPatientId());
        if (!TextUtils.isEmpty(diag) && diag.toLowerCase(Locale.ROOT).contains(query)) return true;

        String ward = wardRoomByPatientId.get(patient.getPatientId());
        if (!TextUtils.isEmpty(ward) && ward.toLowerCase(Locale.ROOT).contains(query)) return true;

        return false;
    }

    private void saveCacheToPrefs(String labTechId, List<LabReportsFragment.LabTechPatient> list) {
        if (!isAdded() || getContext() == null) return;

        SharedPreferences prefs = getContext().getSharedPreferences("LabCachePrefs", Context.MODE_PRIVATE);
        SharedPreferences.Editor editor = prefs.edit();

        JSONArray arr = new JSONArray();
        try {
            for (LabReportsFragment.LabTechPatient p : list) {
                JSONObject o = new JSONObject();
                o.put("patientId", safe(p.getPatientId()));
                o.put("fullName", safe(p.getFullName()));
                o.put("age", p.getAge());
                o.put("gender", safe(p.getGender()));
                o.put("doctorId", safe(p.getDoctorId()));
                o.put("testsOrdered", safe(p.getTestsOrdered()));
                o.put("photoUrl", safe(p.getPhotoUrl()));
                o.put("wardRoom", safe(p.getWardRoom()));
                o.put("contactNumber", safe(p.getContactNumber()));

                // ✅ from external maps
                o.put("diagnosis", safe(diagnosisByPatientId.get(p.getPatientId())));

                arr.put(o);
            }
            editor.putString("labCache_" + labTechId, arr.toString());
            editor.apply();
        } catch (JSONException e) {
            Log.w(TAG, "Failed to save cache", e);
        }
    }

    private List<LabReportsFragment.LabTechPatient> loadCacheFromPrefs(String labTechId) {
        List<LabReportsFragment.LabTechPatient> out = new ArrayList<>();
        diagnosisByPatientId.clear();
        wardRoomByPatientId.clear();

        SharedPreferences prefs = requireContext().getSharedPreferences("LabCachePrefs", Context.MODE_PRIVATE);
        String json = prefs.getString("labCache_" + labTechId, null);
        if (json == null) return out;

        try {
            JSONArray arr = new JSONArray(json);
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.getJSONObject(i);

                String doctorId = o.optString("doctorId", "unknown");
                String patientId = o.optString("patientId", "");
                String fullName = o.optString("fullName", "Unknown");
                int age = o.optInt("age", 0);
                String gender = o.optString("gender", "");
                String contactNumber = o.optString("contactNumber", "");
                String testsOrdered = o.optString("testsOrdered", "");
                String photoUrl = o.optString("photoUrl", "");
                String wardRoom = o.optString("wardRoom", "");
                String diagnosis = o.optString("diagnosis", "");

                LabReportsFragment.LabTechPatient p = new LabReportsFragment.LabTechPatient(
                        doctorId, patientId, fullName, age, gender,
                        contactNumber, testsOrdered, photoUrl, wardRoom,
                        "Unknown Doctor"
                );

                diagnosisByPatientId.put(patientId, diagnosis);
                wardRoomByPatientId.put(patientId, wardRoom);

                out.add(p);
            }
        } catch (JSONException e) {
            Log.w(TAG, "Failed to parse cache", e);
        }

        return out;
    }

    private static String safe(String s) {
        return s == null ? "" : s.trim();
    }

    /**
     * Populates the testsOrdered field with a lifetime set of test names from lab_history/{patientId}.
     */
    private void fetchLifetimeTestsForPatient(@NonNull LabReportsFragment.LabTechPatient patient) {
        String pid = patient.getPatientId();
        if (TextUtils.isEmpty(pid)) return;

        FirebaseDatabase.getInstance()
                .getReference("lab_history")
                .child(pid)
                .addListenerForSingleValueEvent(new ValueEventListener() {
                    @Override public void onDataChange(@NonNull DataSnapshot snapshot) {
                        if (!snapshot.exists()) return;
                        java.util.Set<String> tests = new java.util.HashSet<>();
                        for (DataSnapshot child : snapshot.getChildren()) {
                            DataSnapshot listNode = child.child("resultsList");
                            if (listNode.exists()) {
                                for (DataSnapshot r : listNode.getChildren()) {
                                    String name = r.child("testName").getValue(String.class);
                                    if (!TextUtils.isEmpty(name)) tests.add(name);
                                }
                            } else {
                                DataSnapshot res = child.child("results");
                                for (DataSnapshot r : res.getChildren()) {
                                    String name = r.getKey();
                                    if (!TextUtils.isEmpty(name)) tests.add(name);
                                }
                            }
                        }
                        if (!tests.isEmpty()) {
                            String joined = TextUtils.join(", ", tests);
                            patient.setTestsOrdered(joined);
                            adapter.notifyDataSetChanged();
                        }
                    }
                    @Override public void onCancelled(@NonNull DatabaseError error) { }
                });
    }

    private void fetchLatestReportLabel(@NonNull LabReportsFragment.LabTechPatient patient) {
        String pid = patient.getPatientId();
        if (TextUtils.isEmpty(pid)) return;

        if (reportStatusByPatientId.containsKey(pid)) {
            patient.setReportStatus(reportStatusByPatientId.get(pid));
            return;
        }

        FirebaseDatabase.getInstance()
                .getReference("lab_latest")
                .child(pid)
                .orderByChild("timestampMs")
                .limitToLast(1)
                .addListenerForSingleValueEvent(new ValueEventListener() {
                    @Override
                    public void onDataChange(@NonNull DataSnapshot snapshot) {
                        long ts = 0L;
                        String cat = "";
                        for (DataSnapshot child : snapshot.getChildren()) {
                            Long t = child.child("timestampMs").getValue(Long.class);
                            if (t != null && t > ts) ts = t;
                            String c = child.child("category").getValue(String.class);
                            if (!TextUtils.isEmpty(c)) cat = c;
                        }

                        String label;
                        if (ts > 0) {
                            String when = new SimpleDateFormat("MMM d, h:mm a", Locale.getDefault()).format(new Date(ts));
                            label = "Report submitted " + when + (TextUtils.isEmpty(cat) ? "" : " • " + cat);
                        } else {
                            label = TextUtils.isEmpty(patient.getTestsOrdered()) ? "No tests ordered" : "Awaiting report submission";
                        }
                        reportStatusByPatientId.put(pid, label);
                        patient.setReportStatus(label);
                        adapter.notifyDataSetChanged();
                    }

                    @Override
                    public void onCancelled(@NonNull DatabaseError error) { }
                });
    }
}
