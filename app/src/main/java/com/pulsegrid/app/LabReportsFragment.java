package com.pulsegrid.app;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.util.TypedValue;
import android.util.Log;
import android.text.TextUtils;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ArrayAdapter;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.facebook.shimmer.ShimmerFrameLayout;
import com.google.firebase.database.DataSnapshot;
import com.google.firebase.database.DatabaseError;
import com.google.firebase.database.DatabaseReference;
import com.google.firebase.database.FirebaseDatabase;
import com.google.firebase.database.ValueEventListener;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * LabReportsFragment (Order Inbox):
 * - Reads from: labOrdersInbox/{labTechId}
 * - Shows "orders" (still using LabTechPatientAdapter to avoid other file changes)
 * - Click -> LabTestEntryFragment (direct, bypass LabCategoryFragment)
 */
public class LabReportsFragment extends Fragment {

    private static final String TAG = "LabReportsFragment";

    // Views
    private RecyclerView recyclerView;
    private EditText searchBar;
    private Spinner sortSpinner;
    private ProgressBar progressBar;
    private TextView tvEmptyInbox;

    // Data + adapter
    private LabTechPatientAdapter adapter;
    private final List<LabTechPatient> orders = new ArrayList<>();
    private final List<LabTechPatient> filtered = new ArrayList<>();

    // Shimmer
    private ShimmerFrameLayout shimmerContainer;
    private Runnable shimmerCreateRunnable;
    private boolean shimmerAdded = false;
    private boolean shimmerRequested = false;

    // Firebase
    private DatabaseReference inboxRef;
    private ValueEventListener inboxListener;

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater,
                             @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        View view = inflater.inflate(R.layout.fragment_lab_reports, container, false);

        recyclerView = view.findViewById(R.id.recyclerViewLabtechpatients);
        searchBar = view.findViewById(R.id.search_bar);
        sortSpinner = view.findViewById(R.id.sort_spinner);
        progressBar = view.findViewById(R.id.progressBar);
        tvEmptyInbox = view.findViewById(R.id.tvEmptyInbox);

        recyclerView.setLayoutManager(new LinearLayoutManager(requireContext()));
        recyclerView.setHasFixedSize(true);

        adapter = new LabTechPatientAdapter(filtered, row -> {
            // Navigate directly to LabTestEntryFragment (order-based)
            Bundle b = new Bundle();
            b.putString("orderId", row.getOrderId());
            b.putString("caseId", row.getCaseId());
            b.putString("labTechId", getCurrentUserId(requireContext())); // current labtech
            b.putString("patientId", row.getPatientId());
            b.putString("patientName", row.getFullName());
            b.putInt("patientAge", row.getAge());
            b.putString("patientGender", row.getGender());
            b.putString("photoUrl", row.getPhotoUrl());
            b.putString("testsOrdered", row.getTestsOrdered());
            b.putString("doctorId", row.getDoctorId());
            b.putString("doctorName", row.getDoctorName());

            LabTestEntryFragment f = new LabTestEntryFragment();
            f.setArguments(b);

            requireActivity().getSupportFragmentManager().beginTransaction()
                    .replace(R.id.fragment_container, f)
                    .addToBackStack(null)
                    .commit();
        });
        recyclerView.setAdapter(adapter);

        // Search
        searchBar.addTextChangedListener(new android.text.TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int st, int c, int a) {}
            @Override public void onTextChanged(CharSequence s, int st, int b, int c) {}
            @Override public void afterTextChanged(android.text.Editable s) {
                filterRows(s != null ? s.toString() : "");
            }
        });

        // Sort
        ArrayAdapter<CharSequence> spinnerAdapter = ArrayAdapter.createFromResource(
                requireContext(),
                R.array.sort_options,
                android.R.layout.simple_spinner_item
        );
        spinnerAdapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        sortSpinner.setAdapter(spinnerAdapter);
        sortSpinner.setOnItemSelectedListener(new android.widget.AdapterView.OnItemSelectedListener() {
            @Override public void onItemSelected(android.widget.AdapterView<?> parent, View view, int position, long id) {
                sortRows(position);
            }
            @Override public void onNothingSelected(android.widget.AdapterView<?> parent) {}
        });

        if (progressBar != null) progressBar.setVisibility(View.VISIBLE);
        recyclerView.setVisibility(View.GONE);

        return view;
    }

    @Override
    public void onStart() {
        super.onStart();
        attachInboxListener();
    }

    @Override
    public void onStop() {
        super.onStop();
        detachInboxListener();
        showShimmerSkeleton(false);
    }

    private void attachInboxListener() {
        final String labTechId = getCurrentUserId(requireContext());
        inboxRef = FirebaseDatabase.getInstance().getReference("labOrdersInbox").child(labTechId);

        showShimmerSkeleton(true);

        inboxListener = new ValueEventListener() {
            @Override
            public void onDataChange(@NonNull DataSnapshot snapshot) {
                if (!isAdded()) return;

                List<LabTechPatient> fresh = new ArrayList<>();

                for (DataSnapshot orderSnap : snapshot.getChildren()) {
                    try {
                        String orderId = orderSnap.getKey();
                        if (orderId == null) continue;

                        // ✅ FILTER: hide only terminal resolved/cancelled orders

                        String patientId = getStr(orderSnap, "patientId");
                        String patientName = getStr(orderSnap, "patientName");
                        int age = getIntFlex(orderSnap.child("patientAge"));
                        String gender = getStr(orderSnap, "patientGender");
                        String photoUrl = getStr(orderSnap, "photoUrl");

                        String doctorId = getStr(orderSnap, "doctorId");
                        String doctorName = getStr(orderSnap, "doctorName");

                        String caseId = getStr(orderSnap, "caseId");

                        // testsOrdered: support either "testsOrdered" string OR "tests" map/list
                        String testsOrdered = getStr(orderSnap, "testsOrdered");
                        if ((testsOrdered == null || testsOrdered.trim().isEmpty()) && orderSnap.child("tests").exists()) {
                            testsOrdered = flattenTestsNode(orderSnap.child("tests"));
                        }
                        if (testsOrdered == null) testsOrdered = "";

                        // Skip malformed rows (prevents phantom "Unknown Patient")
                        if (TextUtils.isEmpty(patientId)) continue;
                        if (TextUtils.isEmpty(patientName)) continue;

                        // Safe defaults
                        if (patientName == null) patientName = "Unknown Patient";
                        if (age < 0) age = 0;
                        if (gender == null) gender = "";
                        if (photoUrl == null) photoUrl = "";
                        if (doctorId == null) doctorId = "";
                        if (doctorName == null) doctorName = "";
                        if (caseId == null) caseId = "";

                        LabTechPatient row = new LabTechPatient(
                                doctorId,
                                patientId,
                                patientName,        // adapter expects fullName
                                age,
                                gender,
                                "",                 // contact
                                testsOrdered,       // testsOrdered
                                photoUrl,
                                "",                 // wardRoom
                                doctorName
                        );
                        row.setOrderId(orderId);
                        row.setCaseId(caseId);

                        fresh.add(row);

                    } catch (Exception e) {
                        Log.w(TAG, "Failed parsing inbox order row: " + orderSnap.getKey(), e);
                    }
                }

                if (!isAdded()) return;

                requireActivity().runOnUiThread(() -> {
                    showShimmerSkeleton(false);

                    orders.clear();
                    orders.addAll(fresh);

                    filtered.clear();
                    filtered.addAll(orders);

                    filterRows(searchBar.getText() != null ? searchBar.getText().toString() : "");
                    sortRows(sortSpinner.getSelectedItemPosition());

                    if (adapter != null) adapter.notifyDataSetChanged();

                    boolean empty = filtered.isEmpty();
                    recyclerView.setVisibility(empty ? View.GONE : View.VISIBLE);
                    if (tvEmptyInbox != null) tvEmptyInbox.setVisibility(empty ? View.VISIBLE : View.GONE);
                    if (progressBar != null) progressBar.setVisibility(View.GONE);
                });
            }

            @Override
            public void onCancelled(@NonNull DatabaseError error) {
                if (!isAdded()) return;

                requireActivity().runOnUiThread(() -> {
                    showShimmerSkeleton(false);
                    if (progressBar != null) progressBar.setVisibility(View.GONE);
                    recyclerView.setVisibility(View.GONE);
                    if (tvEmptyInbox != null) tvEmptyInbox.setVisibility(View.VISIBLE);
                    Toast.makeText(requireContext(), "Error loading inbox: " + error.getMessage(), Toast.LENGTH_SHORT).show();
                });
            }
        };

        inboxRef.addValueEventListener(inboxListener);
    }


    private void detachInboxListener() {
        if (inboxRef != null && inboxListener != null) {
            try { inboxRef.removeEventListener(inboxListener); } catch (Exception ignored) {}
        }
        inboxRef = null;
        inboxListener = null;
    }

    // ---------- Filtering / Sorting ----------

    private void filterRows(String query) {
        filtered.clear();
        if (query == null) query = "";
        String q = query.trim().toLowerCase();

        if (q.isEmpty()) {
            filtered.addAll(orders);
        } else {
            for (LabTechPatient row : orders) {
                String name = safe(row.getFullName()).toLowerCase();
                String pid = safe(row.getPatientId()).toLowerCase();
                String oid = safe(row.getOrderId()).toLowerCase();
                if (name.contains(q) || pid.contains(q) || oid.contains(q)) {
                    filtered.add(row);
                }
            }
        }

        sortRows(sortSpinner.getSelectedItemPosition());
        adapter.notifyDataSetChanged();
    }

    private void sortRows(int sortOption) {
        switch (sortOption) {
            case 0:
                Collections.sort(filtered, (a, b) -> safe(a.getFullName()).compareToIgnoreCase(safe(b.getFullName())));
                break;
            case 1:
                Collections.sort(filtered, (a, b) -> safe(b.getFullName()).compareToIgnoreCase(safe(a.getFullName())));
                break;
            case 2:
                Collections.sort(filtered, (a, b) -> safe(a.getPatientId()).compareToIgnoreCase(safe(b.getPatientId())));
                break;
            case 3:
                Collections.sort(filtered, Comparator.comparingInt(LabTechPatient::getAge));
                break;
            case 4:
                Collections.sort(filtered, (a, b) -> Integer.compare(b.getAge(), a.getAge()));
                break;
            default:
                break;
        }
        adapter.notifyDataSetChanged();
    }

    private static String safe(String s) { return s == null ? "" : s; }

    // ---------- Helpers ----------

    private static String getStr(DataSnapshot s, String key) {
        try { return s.child(key).getValue(String.class); } catch (Exception e) { return null; }
    }

    private int getIntFlex(@NonNull DataSnapshot snap) {
        Object v = snap.getValue();
        if (v instanceof Long) return ((Long) v).intValue();
        if (v instanceof Integer) return (Integer) v;
        if (v instanceof String) { try { return Integer.parseInt(((String)v).trim()); } catch (Exception ignored) {} }
        return 0;
    }


    /**
     * Supports tests node shaped like:
     *  - tests: ["CBC","ESR"]  (list)
     *  - tests: { "Hematology": ["CBC","ESR"], "Coagulation": ["INR"] } (map of lists)
     */
    private static String flattenTestsNode(DataSnapshot testsSnap) {
        if (testsSnap == null || !testsSnap.exists()) return "";
        StringBuilder sb = new StringBuilder();

        // Case 1: list
        boolean any = false;
        for (DataSnapshot child : testsSnap.getChildren()) {
            Object v = child.getValue();
            if (v instanceof String) {
                if (any) sb.append(", ");
                sb.append((String) v);
                any = true;
            } else if (child.exists() && child.hasChildren()) {
                // map style -> iterate nested list
                for (DataSnapshot inner : child.getChildren()) {
                    String s = inner.getValue(String.class);
                    if (s == null) continue;
                    if (any) sb.append(", ");
                    sb.append(s);
                    any = true;
                }
            }
        }
        return sb.toString();
    }

    /**
     * Get current user id (labTechId) from SharedPreferences safely.
     * If your app stores user id under a different key, update here ONLY.
     */
    private static String getCurrentUserId(Context ctx) {
        try {
            SharedPreferences sp = ctx.getSharedPreferences("UserPrefs", Context.MODE_PRIVATE);
            String v = sp.getString("userId", null);
            if (v == null || v.trim().isEmpty()) v = sp.getString("uid", null);
            if (v == null || v.trim().isEmpty()) v = sp.getString("doctorId", null); // fallback if reused
            if (v == null || v.trim().isEmpty()) v = "LAB001";
            return v;
        } catch (Exception e) {
            return "LAB001";
        }
    }

    // ---------- Model (kept for adapter compatibility) ----------
    public static class LabTechPatient {
        private String doctorId;
        private String patientId;
        private String fullName;
        private int age;
        private String gender;
        private String contactNumber;
        private String testsOrdered;
        private String photoUrl;
        private String wardRoom;
        private String doctorName;
        private String reportStatus;

        // Added for order workflow
        private String orderId;
        private String caseId;

        public LabTechPatient() {}

        public LabTechPatient(String doctorId, String patientId, String fullName, int age, String gender,
                              String contactNumber, String testsOrdered, String photoUrl, String wardRoom, String doctorName) {
            this.doctorId = doctorId;
            this.patientId = patientId;
            this.fullName = fullName;
            this.age = age;
            this.gender = gender;
            this.contactNumber = contactNumber;
            this.testsOrdered = testsOrdered;
            this.photoUrl = photoUrl;
            this.wardRoom = wardRoom;
            this.doctorName = doctorName;
        }

        public String getDoctorId() { return doctorId; }
        public String getPatientId() { return patientId; }
        public String getFullName() { return fullName; }
        public int getAge() { return age; }
        public String getGender() { return gender; }
        public String getContactNumber() { return contactNumber; }
        public String getTestsOrdered() { return testsOrdered; }
        public String getPhotoUrl() { return photoUrl; }
        public String getWardRoom() { return wardRoom; }
        public String getDoctorName() { return doctorName; }
        public void setTestsOrdered(String testsOrdered) { this.testsOrdered = testsOrdered; }
        public String getReportStatus() { return reportStatus; }
        public void setReportStatus(String reportStatus) { this.reportStatus = reportStatus; }

        // New getters/setters for order workflow
        public String getOrderId() { return orderId == null ? "" : orderId; }
        public void setOrderId(String orderId) { this.orderId = orderId; }

        public String getCaseId() { return caseId == null ? "" : caseId; }
        public void setCaseId(String caseId) { this.caseId = caseId; }



    }

    // ---------- Shimmer skeleton (same idea you had) ----------

    private void showShimmerSkeleton(final boolean show) {
        shimmerRequested = show;

        if (show) {
            if (shimmerAdded || shimmerCreateRunnable != null) return;

            View parent = (View) recyclerView.getParent();
            if (!(parent instanceof ViewGroup)) return;
            ViewGroup parentGroup = (ViewGroup) parent;

            shimmerCreateRunnable = () -> {
                shimmerCreateRunnable = null;
                if (!shimmerRequested) return;
                if (shimmerAdded) return;

                shimmerContainer = new ShimmerFrameLayout(requireContext());
                shimmerContainer.setClickable(false);
                shimmerContainer.setFocusable(false);

                LinearLayout column = new LinearLayout(requireContext());
                column.setOrientation(LinearLayout.VERTICAL);

                int top = recyclerView.getTop();
                int available = Math.max(parentGroup.getHeight() - top, dpToPx(300));
                int itemH = dpToPx(120);
                int count = Math.max(4, (available / itemH) + 2);

                for (int i = 0; i < count; i++) column.addView(createSkeletonRow());

                shimmerContainer.addView(column, new ViewGroup.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT
                ));

                int idx = parentGroup.indexOfChild(recyclerView);
                if (idx < 0) idx = parentGroup.getChildCount();
                parentGroup.addView(shimmerContainer, idx);

                recyclerView.setVisibility(View.INVISIBLE);
                shimmerContainer.startShimmer();
                shimmerAdded = true;
            };

            parentGroup.post(shimmerCreateRunnable);

        } else {
            View parent = (View) recyclerView.getParent();
            if (parent != null && shimmerCreateRunnable != null) {
                parent.removeCallbacks(shimmerCreateRunnable);
                shimmerCreateRunnable = null;
            }
            if (shimmerContainer != null) {
                try { shimmerContainer.stopShimmer(); } catch (Exception ignored) {}
                ViewGroup p = (ViewGroup) shimmerContainer.getParent();
                if (p != null) p.removeView(shimmerContainer);
                shimmerContainer = null;
            }
            shimmerAdded = false;
            recyclerView.setVisibility(View.VISIBLE);
        }
    }

    private View createSkeletonRow() {
        int padding = dpToPx(8);
        int avatarSize = dpToPx(106);

        LinearLayout row = new LinearLayout(requireContext());
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setPadding(padding, padding, padding, padding);
        row.setLayoutParams(new RecyclerView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
        ));

        View avatar = new View(requireContext());
        LinearLayout.LayoutParams avLp = new LinearLayout.LayoutParams(avatarSize, avatarSize);
        avLp.setMargins(0, 0, dpToPx(12), 0);
        avatar.setLayoutParams(avLp);
        GradientDrawable avBg = new GradientDrawable();
        avBg.setCornerRadius(dpToPx(6));
        avBg.setColor(0xFF3A3A3A);
        avatar.setBackground(avBg);

        LinearLayout col = new LinearLayout(requireContext());
        col.setOrientation(LinearLayout.VERTICAL);
        col.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
        ));

        View line1 = new View(requireContext());
        line1.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                dpToPx(16)
        ));
        GradientDrawable l1 = new GradientDrawable();
        l1.setCornerRadius(dpToPx(6));
        l1.setColor(0xFF3A3A3A);
        line1.setBackground(l1);

        View spacer = new View(requireContext());
        spacer.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                dpToPx(8)
        ));

        View line2 = new View(requireContext());
        LinearLayout.LayoutParams l2p = new LinearLayout.LayoutParams(dpToPx(220), dpToPx(12));
        line2.setLayoutParams(l2p);
        GradientDrawable l2 = new GradientDrawable();
        l2.setCornerRadius(dpToPx(6));
        l2.setColor(0xFF3A3A3A);
        line2.setBackground(l2);

        View spacer2 = new View(requireContext());
        spacer2.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                dpToPx(8)
        ));

        View line3 = new View(requireContext());
        line3.setLayoutParams(new LinearLayout.LayoutParams(dpToPx(160), dpToPx(12)));
        GradientDrawable l3 = new GradientDrawable();
        l3.setCornerRadius(dpToPx(6));
        l3.setColor(0xFF3A3A3A);
        line3.setBackground(l3);

        col.addView(line1);
        col.addView(spacer);
        col.addView(line2);
        col.addView(spacer2);
        col.addView(line3);

        row.addView(avatar);
        row.addView(col);

        return row;
    }

    private int dpToPx(int dp) {
        return (int) TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_DIP,
                dp,
                getResources().getDisplayMetrics()
        );
    }
}
