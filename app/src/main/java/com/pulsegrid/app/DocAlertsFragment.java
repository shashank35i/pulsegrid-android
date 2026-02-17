package com.pulsegrid.app;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.os.Bundle;
import android.text.TextUtils;
import android.util.Base64;
import android.util.Log;
import android.util.TypedValue;
import android.view.HapticFeedbackConstants;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.Toast;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.constraintlayout.widget.ConstraintLayout;
import androidx.core.content.ContextCompat;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.bumptech.glide.Glide;
import com.facebook.shimmer.ShimmerFrameLayout;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.chip.Chip;
import com.google.android.material.chip.ChipGroup;
import com.google.android.material.imageview.ShapeableImageView;
import com.google.firebase.database.DataSnapshot;
import com.google.firebase.database.DatabaseError;
import com.google.firebase.database.DatabaseReference;
import com.google.firebase.database.FirebaseDatabase;
import com.google.firebase.database.ValueEventListener;
import com.google.firebase.database.Query;
import com.pulsegrid.app.ui.PulseBadgeView;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TimeZone;

public class DocAlertsFragment extends Fragment {
    private static final String PREFS_NAME = "UserPrefs";
    private static final String TAG = "DocAlertsFragment";
    private static final String STATUS_ACTIVE = "ACTIVE";
    private static final String STATUS_ACKNOWLEDGED = "ACKNOWLEDGED";
    private static final String STATUS_RESOLVED = "RESOLVED";
    private static final boolean REQUIRE_ACK_FOR_RX = true;

    private ConstraintLayout rootLayout;
    private RecyclerView recyclerView;
    private AlertAdapter alertAdapter;
    private final List<CriticalNotification> criticalNotifications = new ArrayList<>();
    private DatabaseReference notificationsRef;
    private DatabaseReference patientsRef;
    // ✅ Patient can be resolved ONLY after Rx is created
    private final Set<String> rxCreatedPatients = new HashSet<>();
    private final Set<String> fetchedPatients = new HashSet<>();
    private int lastAnimatedPosition = -1;

    private TextView activeBadge, bannerText;
    private View warningBanner;

    private LinearLayout noAlertsContainer;
    private TextView tvNoAlerts;
    private ImageView ivNoAlerts;

    private ChipGroup chipGroup;
    private Chip chipCritical;
    private Chip chipPredicted;
    private LinearLayout predictedSection;
    private RecyclerView predictedRecyclerView;
    private LinearLayout predictedEmptyContainer;
    private TextView tvPredictedEmpty;

    private final List<PredictedAlertRepository.PredictedAlert> predictedAlerts = new ArrayList<>();
    private PredictedAlertAdapter predictedAlertAdapter;
    private DatabaseReference predictedAlertsRef;
    private ValueEventListener predictedAlertsListener;

    private ShimmerFrameLayout shimmerContainer;
    private boolean shimmerAdded = false;

    private String doctorId;
    private final Set<String> rxCache = new HashSet<>();
    private final Set<String> actionNoteCache = new HashSet<>();

    public DocAlertsFragment() {}

    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, ViewGroup container, Bundle savedInstanceState) {
        View view = inflater.inflate(R.layout.fragment_doc_alerts, container, false);

        rootLayout = view.findViewById(R.id.root);
        recyclerView = view.findViewById(R.id.recycler_view_alerts);
        activeBadge = view.findViewById(R.id.activeBadge);
        bannerText = view.findViewById(R.id.banner_text);
        warningBanner = view.findViewById(R.id.warning_banner);

        noAlertsContainer = view.findViewById(R.id.no_alerts_container);
        tvNoAlerts = view.findViewById(R.id.tv_no_alerts);
        ivNoAlerts = view.findViewById(R.id.iv_no_alerts);

        chipGroup = view.findViewById(R.id.chip_group_sections);
        chipCritical = view.findViewById(R.id.chip_critical);
        chipPredicted = view.findViewById(R.id.chip_predicted);
        predictedSection = view.findViewById(R.id.predicted_section);
        predictedRecyclerView = view.findViewById(R.id.recycler_view_predicted);
        predictedEmptyContainer = view.findViewById(R.id.predicted_empty_container);
        tvPredictedEmpty = view.findViewById(R.id.tv_predicted_no_alerts);

        if (predictedRecyclerView != null) {
            predictedRecyclerView.setLayoutManager(new LinearLayoutManager(requireContext()));
            predictedAlertAdapter = new PredictedAlertAdapter(predictedAlerts);
            predictedRecyclerView.setAdapter(predictedAlertAdapter);
        }

        alertAdapter = new AlertAdapter(criticalNotifications);
        recyclerView.setLayoutManager(new LinearLayoutManager(requireContext()));
        recyclerView.setAdapter(alertAdapter);

        SharedPreferences prefs = requireContext().getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        doctorId = prefs.getString("userId", null);
        if (doctorId == null) {
            Toast.makeText(requireContext(), "Error: Doctor not logged in", Toast.LENGTH_SHORT).show();
            requireActivity().finish();
            return view;
        }

        notificationsRef = FirebaseDatabase.getInstance().getReference("criticalNotifications").child(doctorId);
        patientsRef = FirebaseDatabase.getInstance().getReference("patients").child(doctorId);
        preloadPrescriptionCache();

        if (chipGroup != null) {
            chipGroup.setOnCheckedChangeListener((group, checkedId) ->
                    showPredictedSection(checkedId == R.id.chip_predicted));
            showPredictedSection(chipGroup.getCheckedChipId() == R.id.chip_predicted);
        }

        showShimmerSkeleton(true);
        fetchCriticalNotifications();
        fetchPredictedAlerts();

        return view;
    }

    // -------------------- FETCH CRITICAL (FIXED TIMESTAMP) --------------------

    private void fetchCriticalNotifications() {
        if (notificationsRef == null) return;

        notificationsRef.addValueEventListener(new ValueEventListener() {
            @Override
            public void onDataChange(@NonNull DataSnapshot snapshot) {
                showShimmerSkeleton(false);

                criticalNotifications.clear();
                Map<String, CriticalNotification> latestByPatient = new HashMap<>();

                for (DataSnapshot notifSnapshot : snapshot.getChildren()) {
                    try {
                        String patientId = notifSnapshot.child("patientId").getValue(String.class);
                        String patientName = notifSnapshot.child("patientName").getValue(String.class);

                        // ✅ FIX: timestamp can be Long / String / Map
                        Object tsRaw = notifSnapshot.child("timestamp").getValue();
                        long tsMs = parseTsAny(tsRaw);
                        String tsDisplayRaw = toTsString(tsRaw);

                        String notificationId = notifSnapshot.getKey();

                        String status = deriveStatus(notifSnapshot);
                        Long acknowledgedAt = notifSnapshot.child("acknowledgedAt").getValue(Long.class);
                        String acknowledgedBy = notifSnapshot.child("acknowledgedBy").getValue(String.class);
                        String acknowledgedByName = notifSnapshot.child("acknowledgedByName").getValue(String.class);
                        Long resolvedAt = notifSnapshot.child("resolvedAt").getValue(Long.class);
                        String resolvedBy = notifSnapshot.child("resolvedBy").getValue(String.class);
                        String resolvedByName = notifSnapshot.child("resolvedByName").getValue(String.class);
                        String resolvedNote = notifSnapshot.child("resolvedNote").getValue(String.class);

                        List<CriticalResult> criticalResults = new ArrayList<>();
                        Set<String> resultKeys = new HashSet<>();

                        // criticalResults array (if present)
                        DataSnapshot criticalResultsSnapshot = notifSnapshot.child("criticalResults");
                        if (criticalResultsSnapshot.exists()) {
                            for (DataSnapshot resultSnapshot : criticalResultsSnapshot.getChildren()) {
                                String testName = resultSnapshot.child("testName").getValue(String.class);
                                String value = resultSnapshot.child("value").getValue(String.class);
                                String alertMessage = resultSnapshot.child("alertMessage").getValue(String.class);
                                String category = resultSnapshot.child("category").getValue(String.class);
                                String unit = resultSnapshot.child("unit").getValue(String.class);

                                if (!TextUtils.isEmpty(testName) && !TextUtils.isEmpty(value)) {
                                    if (TextUtils.isEmpty(alertMessage)) alertMessage = "Critical value detected";
                                    if (TextUtils.isEmpty(category)) category = "Lab";
                                    addUniqueResult(criticalResults, resultKeys,
                                            new CriticalResult(testName, value, alertMessage, category, unit));
                                }
                            }
                        }

                        // fullResults (all submitted values)
                        DataSnapshot fullResultsSnap = notifSnapshot.child("fullResults");
                        if (fullResultsSnap.exists()) {
                            for (DataSnapshot res : fullResultsSnap.getChildren()) {
                                String testName = res.child("testName").getValue(String.class);
                                String value = res.child("value").getValue(String.class);
                                String unit = res.child("unit").getValue(String.class);
                                String range = res.child("normalRange").getValue(String.class);
                                if (!TextUtils.isEmpty(testName) && !TextUtils.isEmpty(value)) {
                                    addUniqueResult(criticalResults, resultKeys,
                                            new CriticalResult(testName, value,
                                                    !TextUtils.isEmpty(range) ? ("Normal range: " + range) : "",
                                                    "Lab", unit));
                                }
                            }
                        }

                        // legacy criticalItems (fallback)
                        if (criticalResults.isEmpty() && notifSnapshot.child("criticalItems").exists()) {
                            for (DataSnapshot item : notifSnapshot.child("criticalItems").getChildren()) {
                                String testName = item.child("parameter").getValue(String.class);
                                String value = item.child("value").getValue(String.class);
                                String unit = item.child("unit").getValue(String.class);
                                if (!TextUtils.isEmpty(testName) && !TextUtils.isEmpty(value)) {
                                    addUniqueResult(criticalResults, resultKeys,
                                            new CriticalResult(testName, value, "Critical value detected", "Lab", unit));
                                }
                            }
                        }

                        if (!TextUtils.isEmpty(patientId) && notificationId != null) {
                            if (isResolvedStatus(status)) {
                                continue;
                            }
                            CriticalNotification existing = latestByPatient.get(patientId);
                            if (existing == null || existing.timestampMs < tsMs) {
                                CriticalNotification cn = new CriticalNotification(notificationId, patientId, patientName, tsDisplayRaw, tsMs, criticalResults);
                                cn.status = status;
                                cn.acknowledgedAt = acknowledgedAt;
                                cn.acknowledgedBy = acknowledgedBy;
                                cn.acknowledgedByName = acknowledgedByName;
                                cn.resolvedAt = resolvedAt;
                                cn.resolvedBy = resolvedBy;
                                cn.resolvedByName = resolvedByName;
                                cn.resolvedNote = resolvedNote;
                                cn.contactNumber = notifSnapshot.child("contactNumber").getValue(String.class);
                                latestByPatient.put(patientId, cn);
                            }
                        }
                        // if still empty, skip so it doesn't render blank dialog
                    } catch (Exception e) {
                        Log.w(TAG, "Error parsing notification: " + notifSnapshot.getKey(), e);
                    }
                }

                criticalNotifications.addAll(latestByPatient.values());

                // ✅ sort newest first using millis (safe)
                criticalNotifications.sort((a, b) -> Long.compare(b.timestampMs, a.timestampMs));

                updateUI();
                if (alertAdapter != null) alertAdapter.notifyDataSetChanged();
            }

            @Override
            public void onCancelled(@NonNull DatabaseError error) {
                showShimmerSkeleton(false);
                Toast.makeText(requireContext(), "Failed to load alerts: " + error.getMessage(), Toast.LENGTH_SHORT).show();
                Log.e(TAG, "Error fetching critical notifications", error.toException());
            }
        });
    }

    // -------------------- FETCH PREDICTED --------------------

    private void fetchPredictedAlerts() {
        if (doctorId == null) return;

        predictedAlertsRef = FirebaseDatabase.getInstance().getReference("predictedAlerts").child(doctorId);
        predictedAlertsListener = new ValueEventListener() {
            @Override
            public void onDataChange(@NonNull DataSnapshot snapshot) {
                predictedAlerts.clear();
                for (DataSnapshot child : snapshot.getChildren()) {
                    PredictedAlertRepository.PredictedAlert alert = PredictedAlertRepository.fromSnapshot(child);
                    if (alert != null) predictedAlerts.add(alert);
                }
                if (predictedAlertAdapter != null) predictedAlertAdapter.notifyDataSetChanged();
                updatePredictedUI();
            }

            @Override
            public void onCancelled(@NonNull DatabaseError error) {
                Log.w(TAG, "Failed to load predicted alerts: " + error.getMessage(), error.toException());
            }
        };
        predictedAlertsRef.addValueEventListener(predictedAlertsListener);
    }

    private String deriveStatus(@NonNull DataSnapshot snap) {
        String status = snap.child("status").getValue(String.class);
        if (!TextUtils.isEmpty(status)) {
            return status.trim().toUpperCase(Locale.ROOT);
        }
        Boolean isResolved = snap.child("isResolved").getValue(Boolean.class);
        if (Boolean.TRUE.equals(isResolved)) return STATUS_RESOLVED;
        Long ackAt = snap.child("acknowledgedAt").getValue(Long.class);
        if (ackAt != null && ackAt > 0) return STATUS_ACKNOWLEDGED;
        return STATUS_ACTIVE;
    }

    private boolean isResolvedStatus(@Nullable String status) {
        return STATUS_RESOLVED.equalsIgnoreCase(status);
    }

    private void addUniqueResult(@NonNull List<CriticalResult> list,
                                 @NonNull Set<String> keys,
                                 @NonNull CriticalResult result) {
        String key = buildResultKey(result);
        if (keys.contains(key)) return;
        keys.add(key);
        list.add(result);
    }

    private String buildResultKey(@NonNull CriticalResult r) {
        String n = r.testName != null ? r.testName.trim() : "";
        String v = r.value != null ? r.value.trim() : "";
        String u = r.unit != null ? r.unit.trim() : "";
        return n + "|" + v + "|" + u;
    }

    // -------------------- UI / SHIMMER --------------------

    private void showShimmerSkeleton(final boolean show) {
        if (!isAdded() || rootLayout == null || recyclerView == null) return;

        if (show) {
            if (shimmerAdded) return;
            rootLayout.post(() -> {
                if (shimmerAdded) return;
                createShimmerOverlay();
                shimmerAdded = true;
            });
        } else {
            if (!shimmerAdded) return;
            if (shimmerContainer != null) {
                shimmerContainer.stopShimmer();
                rootLayout.removeView(shimmerContainer);
                shimmerContainer = null;
            }
            shimmerAdded = false;
            recyclerView.setVisibility(View.VISIBLE);
        }
    }

    private void createShimmerOverlay() {
        shimmerContainer = new ShimmerFrameLayout(requireContext());
        shimmerContainer.setClickable(false);
        shimmerContainer.setFocusable(false);

        LinearLayout skeletonColumn = new LinearLayout(requireContext());
        skeletonColumn.setOrientation(LinearLayout.VERTICAL);
        skeletonColumn.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
        ));

        View recyclerTopView = rootLayout.findViewById(R.id.recycler_view_alerts);
        int top = 0;
        if (recyclerTopView != null) {
            top = recyclerTopView.getTop();
        } else {
            View warning = rootLayout.findViewById(R.id.warning_banner);
            top = warning != null ? warning.getBottom() : 0;
        }

        int availableHeight = Math.max(1, rootLayout.getHeight() - top);
        int itemHeight = dpToPx(108);
        int count = Math.max(4, (availableHeight / itemHeight) + 1);

        for (int i = 0; i < count; i++) {
            skeletonColumn.addView(createSkeletonRow());
        }

        shimmerContainer.addView(skeletonColumn, new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
        ));

        ConstraintLayout.LayoutParams lp = new ConstraintLayout.LayoutParams(
                ConstraintLayout.LayoutParams.MATCH_CONSTRAINT,
                ConstraintLayout.LayoutParams.MATCH_CONSTRAINT
        );
        lp.startToStart = ConstraintLayout.LayoutParams.PARENT_ID;
        lp.endToEnd = ConstraintLayout.LayoutParams.PARENT_ID;
        lp.topToBottom = R.id.warning_banner;
        lp.bottomToBottom = ConstraintLayout.LayoutParams.PARENT_ID;
        shimmerContainer.setLayoutParams(lp);

        recyclerView.setVisibility(View.INVISIBLE);
        rootLayout.addView(shimmerContainer);
        shimmerContainer.startShimmer();
    }

    private View createSkeletonRow() {
        int padding = dpToPx(12);
        int squareSize = dpToPx(56);

        ConstraintLayout container = new ConstraintLayout(requireContext());
        container.setPadding(padding, padding, 0, padding);
        container.setMinimumHeight(dpToPx(88));
        container.setLayoutParams(new RecyclerView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
        ));

        View accent = new View(requireContext());
        accent.setId(View.generateViewId());
        ConstraintLayout.LayoutParams aLp = new ConstraintLayout.LayoutParams(dpToPx(4), 0);
        aLp.startToStart = ConstraintLayout.LayoutParams.PARENT_ID;
        aLp.topToTop = ConstraintLayout.LayoutParams.PARENT_ID;
        aLp.bottomToBottom = ConstraintLayout.LayoutParams.PARENT_ID;
        accent.setLayoutParams(aLp);
        container.addView(accent);

        View square = new View(requireContext());
        square.setId(View.generateViewId());
        ConstraintLayout.LayoutParams sLp = new ConstraintLayout.LayoutParams(squareSize, squareSize);
        sLp.startToEnd = accent.getId();
        sLp.topToTop = ConstraintLayout.LayoutParams.PARENT_ID;
        sLp.setMarginStart(dpToPx(12));
        square.setLayoutParams(sLp);
        container.addView(square);

        LinearLayout col = new LinearLayout(requireContext());
        col.setId(View.generateViewId());
        ConstraintLayout.LayoutParams colLp = new ConstraintLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT);
        colLp.startToEnd = square.getId();
        colLp.topToTop = ConstraintLayout.LayoutParams.PARENT_ID;
        colLp.endToEnd = ConstraintLayout.LayoutParams.PARENT_ID;
        colLp.setMarginStart(dpToPx(16));
        col.setLayoutParams(colLp);
        col.setOrientation(LinearLayout.VERTICAL);

        View nameLine = new View(requireContext());
        nameLine.setLayoutParams(new LinearLayout.LayoutParams(0, dpToPx(18), 1f));
        col.addView(nameLine);

        View spacer = new View(requireContext());
        spacer.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dpToPx(32)
        ));
        col.addView(spacer);

        View actionsLine = new View(requireContext());
        LinearLayout.LayoutParams al = new LinearLayout.LayoutParams(dpToPx(240), dpToPx(14));
        al.topMargin = dpToPx(8);
        actionsLine.setLayoutParams(al);
        col.addView(actionsLine);

        container.addView(col);
        return container;
    }

    private int dpToPx(int dp) {
        return (int) TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_DIP,
                dp,
                getResources().getDisplayMetrics()
        );
    }

    private void updateUI() {
        int criticalCount = criticalNotifications.size();
        if (activeBadge != null) activeBadge.setText(criticalCount + " Active");
        if (bannerText != null) bannerText.setText(criticalCount + " critical alerts require immediate attention");
        if (warningBanner != null) warningBanner.setVisibility(criticalCount > 0 ? View.VISIBLE : View.GONE);
        if (recyclerView != null) recyclerView.setVisibility(criticalCount > 0 ? View.VISIBLE : View.GONE);

        if (noAlertsContainer != null) {
            if (criticalCount == 0) {
                noAlertsContainer.setVisibility(View.VISIBLE);
                if (tvNoAlerts != null) tvNoAlerts.setVisibility(View.VISIBLE);
                if (ivNoAlerts != null) ivNoAlerts.setVisibility(View.VISIBLE);
            } else {
                noAlertsContainer.setVisibility(View.GONE);
            }
        }
        updatePredictedUI();
    }

    private void updatePredictedUI() {
        boolean hasPredicted = !predictedAlerts.isEmpty();
        if (predictedRecyclerView != null) predictedRecyclerView.setVisibility(hasPredicted ? View.VISIBLE : View.GONE);
        if (predictedEmptyContainer != null) predictedEmptyContainer.setVisibility(hasPredicted ? View.GONE : View.VISIBLE);
    }

    private void showPredictedSection(boolean showPredicted) {
        if (predictedSection != null) predictedSection.setVisibility(showPredicted ? View.VISIBLE : View.GONE);
        if (recyclerView != null) recyclerView.setVisibility(showPredicted ? View.GONE : View.VISIBLE);

        if (noAlertsContainer != null) {
            noAlertsContainer.setVisibility(showPredicted ? View.GONE : (criticalNotifications.isEmpty() ? View.VISIBLE : View.GONE));
        }

        if (chipCritical != null && chipPredicted != null && isAdded()) {
            chipCritical.setTextColor(ContextCompat.getColor(requireContext(), showPredicted ? R.color.ink_400 : R.color.white));
            chipPredicted.setTextColor(ContextCompat.getColor(requireContext(), showPredicted ? R.color.white : R.color.ink_400));
        }
        updatePredictedUI();
    }

    // -------------------- DIALOGS --------------------

    private void showDetailedAlertDialog(CriticalNotification notification) {
        if (!isAdded() || notification == null) return;

        View dialogView = LayoutInflater.from(requireContext()).inflate(R.layout.dialog_detailed_alert, null);

        TextView tvPatientName = dialogView.findViewById(R.id.tv_patient_name);
        TextView tvPatientId = dialogView.findViewById(R.id.tv_patient_id);
        TextView tvTimestamp = dialogView.findViewById(R.id.tv_timestamp);
        TextView tvAlertStatus = dialogView.findViewById(R.id.tv_alert_status);
        TextView tvAlertMeta = dialogView.findViewById(R.id.tv_alert_meta);
        RecyclerView rvCriticalResults = dialogView.findViewById(R.id.rv_critical_results);

        MaterialButton btnClose = dialogView.findViewById(R.id.btn_close);
        MaterialButton btnCreateRx = dialogView.findViewById(R.id.btn_create_prescription);
        MaterialButton btnAcknowledge = dialogView.findViewById(R.id.btn_acknowledge_alert);
        MaterialButton btnResolveAlert = dialogView.findViewById(R.id.btn_resolve_alert);

        View cardPredicted = dialogView.findViewById(R.id.card_predicted_risk);
        View predictedContainer = dialogView.findViewById(R.id.predicted_risk_card_content);
        TextView tvPredictedSummary = dialogView.findViewById(R.id.tv_predicted_risk_summary_card);
        MaterialButton btnPredictedDetails = dialogView.findViewById(R.id.btn_predicted_risk_details_card);

        if (tvPatientName != null) tvPatientName.setText(!TextUtils.isEmpty(notification.patientName) ? notification.patientName : "Unknown Patient");
        if (tvPatientId != null) tvPatientId.setText("ID: " + (!TextUtils.isEmpty(notification.patientId) ? notification.patientId : "—"));

        // ✅ safer timestamp formatting
        if (tvTimestamp != null) {
            tvTimestamp.setText(formatTimestampSafe(notification.timestampRaw, notification.timestampMs));
        }

        String status = normalizeStatus(notification.status);
        if (tvAlertStatus != null) {
            tvAlertStatus.setText("Status: " + status);
        }
        if (tvAlertMeta != null) {
            String meta = buildAlertMeta(notification);
            if (!TextUtils.isEmpty(meta)) {
                tvAlertMeta.setText(meta);
                tvAlertMeta.setVisibility(View.VISIBLE);
            } else {
                tvAlertMeta.setVisibility(View.GONE);
            }
        }

        dialogView.setClickable(true);
        dialogView.setFocusable(true);

        if (rvCriticalResults != null) {
            rvCriticalResults.setLayoutManager(new LinearLayoutManager(requireContext()));
            rvCriticalResults.setHasFixedSize(true);
            rvCriticalResults.setNestedScrollingEnabled(false);
            rvCriticalResults.setClickable(false);
            rvCriticalResults.setFocusable(false);

            List<CriticalResult> rows = new ArrayList<>();
            if (notification.criticalResults != null) rows.addAll(notification.criticalResults);

            if (rows.isEmpty()) {
                rows.add(new CriticalResult("Loading", "…", "Fetching latest lab report", "Info", ""));
            }

            CriticalResultAdapter adapter = new CriticalResultAdapter(rows);
            rvCriticalResults.setAdapter(adapter);
            rvCriticalResults.setVisibility(View.VISIBLE);

            // Always merge in the freshest submitted lab report so doctors see something even if alert is empty
            fetchLatestResultsForPatient(notification.patientId, rvCriticalResults, rows);
        }

        AlertDialog dialog = new AlertDialog.Builder(requireContext(), R.style.CustomDialogTheme)
                .setView(dialogView)
                .create();

        dialog.setCancelable(true);
        if (dialog.getWindow() != null) {
            dialog.getWindow().clearFlags(android.view.WindowManager.LayoutParams.FLAG_DIM_BEHIND);
            dialog.getWindow().setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(android.graphics.Color.TRANSPARENT));
        }

        if (btnClose != null) btnClose.setOnClickListener(v -> dialog.dismiss());

        if (btnCreateRx != null) {
            // Hide until we know prescription status
            btnCreateRx.setVisibility(View.GONE);
            btnCreateRx.setEnabled(false);
            btnCreateRx.setText("Open patient case");

            resolvePrescriptionPresence(notification.patientId, hasRx -> {
                if (!isAdded()) return;
                btnCreateRx.setVisibility(View.VISIBLE);
                btnCreateRx.setEnabled(true);
                btnCreateRx.setText(hasRx ? "Open patient case" : "Create prescription");
                btnCreateRx.setOnClickListener(v -> {
                    if (REQUIRE_ACK_FOR_RX && STATUS_ACTIVE.equalsIgnoreCase(normalizeStatus(notification.status))) {
                        Toast.makeText(requireContext(), "Please acknowledge the alert before creating a prescription", Toast.LENGTH_SHORT).show();
                        return;
                    }
                    dialog.dismiss();
                    openPatientWorkspace(notification);
                });
            });
        }

        if (btnAcknowledge != null) {
            boolean canAck = STATUS_ACTIVE.equalsIgnoreCase(status);
            btnAcknowledge.setVisibility(canAck ? View.VISIBLE : View.GONE);
            btnAcknowledge.setOnClickListener(v -> acknowledgeAlert(notification, () -> {
                notification.status = STATUS_ACKNOWLEDGED;
                notification.acknowledgedAt = System.currentTimeMillis();
                if (tvAlertStatus != null) tvAlertStatus.setText("Status: " + STATUS_ACKNOWLEDGED);
                if (tvAlertMeta != null) {
                    tvAlertMeta.setText(buildAlertMeta(notification));
                    tvAlertMeta.setVisibility(View.VISIBLE);
                }
                btnAcknowledge.setVisibility(View.GONE);
                notifyPatientRowChanged(notification.patientId);
            }));
        }

        if (btnResolveAlert != null) {
            btnResolveAlert.setVisibility(View.GONE);
            if (!isResolvedStatus(status)) {
                resolvePrescriptionPresence(notification.patientId, hasRx -> {
                    if (!isAdded()) return;
                    if (hasRx) {
                        btnResolveAlert.setVisibility(View.VISIBLE);
                        btnResolveAlert.setOnClickListener(v -> {
                            dialog.dismiss();
                            markResolvedForPatient(notification, "Resolved after prescription");
                        });
                    } else {
                        checkActionNoteForResolve(notification, allowed -> {
                            if (!isAdded()) return;
                            if (allowed) {
                                btnResolveAlert.setVisibility(View.VISIBLE);
                                btnResolveAlert.setOnClickListener(v -> {
                                    dialog.dismiss();
                                    markResolvedForPatient(notification, "Resolved after action note");
                                });
                            } else {
                                btnResolveAlert.setVisibility(View.GONE);
                            }
                        });
                    }
                });
            }
        }

        dialog.show();

        if (cardPredicted != null) cardPredicted.setVisibility(View.GONE);
        if (predictedContainer != null) predictedContainer.setVisibility(View.GONE);
        if (btnPredictedDetails != null) btnPredictedDetails.setVisibility(View.GONE);

        registerPredictedSection(cardPredicted, predictedContainer, tvPredictedSummary, btnPredictedDetails, notification.patientId);
    }

    private void registerPredictedSection(View card,
                                          View container,
                                          TextView summary,
                                          MaterialButton details,
                                          String patientId) {
        if (card == null || container == null || summary == null || details == null) return;
        card.setVisibility(View.GONE);
        container.setVisibility(View.GONE);

        if (doctorId == null || doctorId.isEmpty() || TextUtils.isEmpty(patientId)) return;

        DatabaseReference predictedRef = FirebaseDatabase.getInstance()
                .getReference("predictedAlerts")
                .child(doctorId)
                .child(patientId);

        predictedRef.addListenerForSingleValueEvent(new ValueEventListener() {
            @Override
            public void onDataChange(@NonNull DataSnapshot snapshot) {
                PredictedAlertRepository.PredictedAlert alert = PredictedAlertRepository.fromSnapshot(snapshot);
                if (alert == null) return;

                card.setVisibility(View.VISIBLE);
                container.setVisibility(View.VISIBLE);
                summary.setText(formatPredictedSummary(alert));
                details.setOnClickListener(v -> showPredictedAlertDialog(alert));
                details.setVisibility(View.VISIBLE);
            }

            @Override
            public void onCancelled(@NonNull DatabaseError error) {
                Log.w(TAG, "Failed to load predicted alert for dialog", error.toException());
            }
        });
    }

    private String formatPredictedSummary(PredictedAlertRepository.PredictedAlert alert) {
        String level = alert.riskLevel != null ? alert.riskLevel : "LOW";
        StringBuilder sb = new StringBuilder(level).append(" risk");
        if (alert.predictedWindowHours > 0) sb.append(" in ").append(Math.round(alert.predictedWindowHours)).append("h");

        if (alert.predictedItems != null && !alert.predictedItems.isEmpty()) {
            PredictedAlertRepository.PredictedItem item = alert.predictedItems.get(0);
            sb.append(": ").append(item.name != null ? item.name : "Parameter");
            if (!Float.isNaN(item.predictedValue)) {
                sb.append(" ≈ ").append(String.format(Locale.getDefault(), "%.2f", item.predictedValue));
            }
        }
        return sb.toString();
    }

    private void showPredictedAlertDialog(PredictedAlertRepository.PredictedAlert alert) {
        if (!isAdded() || alert == null) return;

        View dialogView = LayoutInflater.from(requireContext()).inflate(R.layout.dialog_detailed_alert, null);

        TextView tvPatientName = dialogView.findViewById(R.id.tv_patient_name);
        TextView tvPatientId = dialogView.findViewById(R.id.tv_patient_id);
        TextView tvTimestamp = dialogView.findViewById(R.id.tv_timestamp);
        TextView tvAlertStatus = dialogView.findViewById(R.id.tv_alert_status);
        TextView tvAlertMeta = dialogView.findViewById(R.id.tv_alert_meta);
        RecyclerView rvPredictedResults = dialogView.findViewById(R.id.rv_critical_results);
        MaterialButton btnClose = dialogView.findViewById(R.id.btn_close);
        MaterialButton btnCreateRx = dialogView.findViewById(R.id.btn_create_prescription);
        MaterialButton btnAcknowledge = dialogView.findViewById(R.id.btn_acknowledge_alert);
        MaterialButton btnResolveAlert = dialogView.findViewById(R.id.btn_resolve_alert);

        if (tvPatientName != null) tvPatientName.setText(!TextUtils.isEmpty(alert.patientName) ? alert.patientName : "Unknown Patient");
        if (tvPatientId != null) tvPatientId.setText("ID: " + (alert.patientId != null ? alert.patientId : "n/a"));
        if (tvTimestamp != null) tvTimestamp.setText(alert.generatedAt != null ? alert.generatedAt : "");
        if (tvAlertStatus != null) tvAlertStatus.setVisibility(View.GONE);
        if (tvAlertMeta != null) tvAlertMeta.setVisibility(View.GONE);

        if (rvPredictedResults != null) {
            rvPredictedResults.setLayoutManager(new LinearLayoutManager(requireContext()));
            rvPredictedResults.setAdapter(new PredictedItemAdapter(alert.predictedItems));
        }

        if (btnCreateRx != null) btnCreateRx.setVisibility(View.GONE);
        if (btnAcknowledge != null) btnAcknowledge.setVisibility(View.GONE);
        if (btnResolveAlert != null) btnResolveAlert.setVisibility(View.GONE);

        AlertDialog dialog = new AlertDialog.Builder(requireContext(), R.style.CustomDialogTheme)
                .setView(dialogView)
                .create();

        dialog.setCancelable(true);
        if (dialog.getWindow() != null) {
            dialog.getWindow().clearFlags(android.view.WindowManager.LayoutParams.FLAG_DIM_BEHIND);
            dialog.getWindow().setDimAmount(0f);
            dialog.getWindow().setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(android.graphics.Color.TRANSPARENT));
        }

        if (btnClose != null) btnClose.setOnClickListener(v -> dialog.dismiss());
        dialog.show();
    }

    // Always merge in the latest submitted lab report so View Issue is never empty
    private void fetchLatestResultsForPatient(String patientId, @NonNull RecyclerView rv, @NonNull List<CriticalResult> currentRows) {
        if (TextUtils.isEmpty(patientId)) {
            List<CriticalResult> fallback = new ArrayList<>();
            fallback.add(new CriticalResult("No patient id", "—", "Cannot load lab results without patient reference", "Info", ""));
            rv.setAdapter(new CriticalResultAdapter(fallback));
            rv.setVisibility(View.VISIBLE);
            return;
        }

        Query q = FirebaseDatabase.getInstance()
                .getReference("lab_history")
                .child(patientId)
                .orderByChild("timestampMs")
                .limitToLast(1);

        ValueEventListener listener = new ValueEventListener() {
            @Override
            public void onDataChange(@NonNull DataSnapshot snapshot) {
                List<CriticalResult> merged = new ArrayList<>(currentRows);
                Set<String> keys = new HashSet<>();
                for (CriticalResult r : currentRows) {
                    if (r != null) keys.add(buildResultKey(r));
                }

                for (DataSnapshot entry : snapshot.getChildren()) {
                    // New schema: resultsList array
                    DataSnapshot listNode = entry.child("resultsList");
                    if (listNode.exists()) {
                        for (DataSnapshot r : listNode.getChildren()) {
                            String name = r.child("testName").getValue(String.class);
                            String val = r.child("value").getValue(String.class);
                            String unit = r.child("unit").getValue(String.class);
                            String range = r.child("normalRange").getValue(String.class);
                            if (!TextUtils.isEmpty(name) && !TextUtils.isEmpty(val)) {
                                String msg = !TextUtils.isEmpty(range) ? "Normal range: " + range : "Latest submitted value";
                                addUniqueResult(merged, keys, new CriticalResult(name, val, msg, "Lab", unit));
                            }
                        }
                    } else {
                        // Legacy schema: results map + units map
                        DataSnapshot res = entry.child("results");
                        DataSnapshot units = entry.child("units");
                        for (DataSnapshot r : res.getChildren()) {
                            String name = r.getKey();
                            String val = r.getValue(String.class);
                            if (!TextUtils.isEmpty(name) && !TextUtils.isEmpty(val)) {
                                String unit = units.child(name).getValue(String.class);
                                addUniqueResult(merged, keys, new CriticalResult(name, val, "Latest submitted value", "Lab", unit));
                            }
                        }
                    }
                    break; // only most recent entry
                }

                if (merged.isEmpty()) {
                    merged.add(new CriticalResult("No test values found", "—", "No recent lab report available", "Info", ""));
                }

                rv.setAdapter(new CriticalResultAdapter(merged));
                rv.setVisibility(View.VISIBLE);

                // If lab_history had nothing, try the mirrored doctor-facing history
                if (snapshot.getChildrenCount() == 0) {
                    fetchFromDoctorHistory(patientId, rv, merged);
                }
            }

            @Override
            public void onCancelled(@NonNull DatabaseError error) {
                List<CriticalResult> rows = new ArrayList<>();
                rows.add(new CriticalResult("Error", "—", error.getMessage(), "Info", ""));
                rv.setAdapter(new CriticalResultAdapter(rows));
                rv.setVisibility(View.VISIBLE);
            }
        };

        q.addListenerForSingleValueEvent(listener);
    }

    // Secondary fallback: doctor-scoped test_history mirror
    private void fetchFromDoctorHistory(String patientId, @NonNull RecyclerView rv, @NonNull List<CriticalResult> seed) {
        FirebaseDatabase.getInstance()
                .getReference("test_history")
                .child(patientId)
                .orderByChild("timestampMs")
                .limitToLast(1)
                .addListenerForSingleValueEvent(new ValueEventListener() {
                    @Override
                    public void onDataChange(@NonNull DataSnapshot snapshot) {
                        List<CriticalResult> merged = new ArrayList<>(seed);
                        Set<String> keys = new HashSet<>();
                        for (CriticalResult r : seed) {
                            if (r != null) keys.add(buildResultKey(r));
                        }

                        for (DataSnapshot entry : snapshot.getChildren()) {
                            DataSnapshot listNode = entry.child("resultsList");
                            if (listNode.exists()) {
                                for (DataSnapshot r : listNode.getChildren()) {
                                    String name = r.child("testName").getValue(String.class);
                                    String val = r.child("value").getValue(String.class);
                                    String unit = r.child("unit").getValue(String.class);
                                    String range = r.child("normalRange").getValue(String.class);
                                    if (!TextUtils.isEmpty(name) && !TextUtils.isEmpty(val)) {
                                        String msg = !TextUtils.isEmpty(range) ? "Normal range: " + range : "Latest submitted value";
                                        addUniqueResult(merged, keys, new CriticalResult(name, val, msg, "Lab", unit));
                                    }
                                }
                            }
                            break;
                        }

                        if (merged.isEmpty()) {
                            merged.add(new CriticalResult("No test values found", "—", "No recent lab report available", "Info", ""));
                        }
                        rv.setAdapter(new CriticalResultAdapter(merged));
                        rv.setVisibility(View.VISIBLE);
                    }

                    @Override
                    public void onCancelled(@NonNull DatabaseError error) {
                        // keep seed; no-op
                    }
                });
    }

    private void preloadPrescriptionCache() {
        if (TextUtils.isEmpty(doctorId)) return;
        FirebaseDatabase.getInstance()
                .getReference("prescriptions")
                .child(doctorId)
                .addListenerForSingleValueEvent(new ValueEventListener() {
                    @Override
                    public void onDataChange(@NonNull DataSnapshot snapshot) {
                        for (DataSnapshot patientNode : snapshot.getChildren()) {
                            String pid = patientNode.getKey();
                            if (!TextUtils.isEmpty(pid)) rxCache.add(pid);
                        }
                    }

                    @Override
                    public void onCancelled(@NonNull DatabaseError error) { }
                });
    }

    private void resolvePrescriptionPresence(@Nullable String patientId, @NonNull java.util.function.Consumer<Boolean> cb) {
        if (TextUtils.isEmpty(patientId)) {
            cb.accept(false);
            return;
        }
        // quick cache check
        if (rxCache.contains(patientId)) {
            cb.accept(true);
            return;
        }

        FirebaseDatabase.getInstance()
                .getReference("patient_prescriptions")
                .child(patientId)
                .limitToFirst(1)
                .addListenerForSingleValueEvent(new ValueEventListener() {
                    @Override public void onDataChange(@NonNull DataSnapshot snapshot) {
                        boolean exists = snapshot.exists();
                        if (exists) rxCache.add(patientId);
                        cb.accept(exists);
                    }
                    @Override public void onCancelled(@NonNull DatabaseError error) {
                        cb.accept(false);
                    }
                });
    }

    private void openPatientWorkspace(@NonNull CriticalNotification notification) {
        try {
            Bundle b = new Bundle();
            b.putString("patientId", notification.patientId);
            b.putString("patientName", notification.patientName != null ? notification.patientName : "Patient");
            b.putString("doctorId", doctorId);
            b.putString("status", "Stable");
            b.putString("contactNumber", notification.contactNumber);
            // pass latest category/ts if available
            if (notification.criticalResults != null && !notification.criticalResults.isEmpty()) {
                b.putString("category", notification.criticalResults.get(0).category);
            }

            // If contact missing, fetch quickly before navigating so UI shows phone instead of N/A
            if (TextUtils.isEmpty(notification.contactNumber)) {
                DatabaseReference root = FirebaseDatabase.getInstance().getReference();
                root.child("patients_all").child(notification.patientId)
                        .child("contactNumber")
                        .addListenerForSingleValueEvent(new ValueEventListener() {
                            @Override public void onDataChange(@NonNull DataSnapshot snapshot) {
                                String contact = snapshot.getValue(String.class);
                                if (TextUtils.isEmpty(contact) && !TextUtils.isEmpty(doctorId)) {
                                    // fallback to doctor scoped
                                    root.child("patients").child(doctorId).child(notification.patientId)
                                            .child("contactNumber")
                                            .addListenerForSingleValueEvent(new ValueEventListener() {
                                                @Override public void onDataChange(@NonNull DataSnapshot snap) {
                                                    String c2 = snap.getValue(String.class);
                                                    if (!TextUtils.isEmpty(c2)) b.putString("contactNumber", c2);
                                                    navigateToPatientFragment(b);
                                                }
                                                @Override public void onCancelled(@NonNull DatabaseError error) {
                                                    navigateToPatientFragment(b);
                                                }
                                            });
                                } else {
                                    if (!TextUtils.isEmpty(contact)) b.putString("contactNumber", contact);
                                    navigateToPatientFragment(b);
                                }
                            }
                            @Override public void onCancelled(@NonNull DatabaseError error) {
                                navigateToPatientFragment(b);
                            }
                        });
            } else {
                navigateToPatientFragment(b);
            }
        } catch (Exception e) {
            Toast.makeText(requireContext(), "Cannot open patient workspace", Toast.LENGTH_SHORT).show();
        }
    }

    private void navigateToPatientFragment(@NonNull Bundle args) {
        DocPatientsDataFragment frag = new DocPatientsDataFragment();
        frag.setArguments(args);

        requireActivity().getSupportFragmentManager()
                .beginTransaction()
                .replace(R.id.fragment_container, frag)
                .addToBackStack(null)
                .commit();
    }

    private void showCreatePrescriptionDialog(CriticalNotification notification) {
        if (!isAdded() || notification == null || TextUtils.isEmpty(notification.patientId)) {
            Toast.makeText(requireContext(), "Invalid patient", Toast.LENGTH_SHORT).show();
            return;
        }
        DatabaseReference ref = FirebaseDatabase.getInstance()
                .getReference("patients_all")
                .child(notification.patientId)
                .child("activeCaseId");
        ref.get().addOnSuccessListener(snap -> {
            String caseId = snap.getValue(String.class);
            launchRxIntent(notification, caseId);
        }).addOnFailureListener(e -> launchRxIntent(notification, ""));
    }

    private void launchRxIntent(@NonNull CriticalNotification notification, @Nullable String caseId) {
        Intent intent = new Intent(requireContext(), PrescriptionEntryActivity.class);
        intent.putExtra(PrescriptionEntryActivity.EXTRA_PATIENT_ID, notification.patientId);
        intent.putExtra(PrescriptionEntryActivity.EXTRA_PATIENT_NAME, notification.patientName);
        intent.putExtra(PrescriptionEntryActivity.EXTRA_PATIENT_GENDER, "");
        intent.putExtra(PrescriptionEntryActivity.EXTRA_PATIENT_AGE, 0);
        if (!TextUtils.isEmpty(caseId)) {
            intent.putExtra(PrescriptionEntryActivity.EXTRA_CASE_ID, caseId);
        }
        startActivity(intent);
    }

    private void savePrescription(CriticalNotification notification,
                                  String diagnosis,
                                  String medsRaw,
                                  String notes,
                                  String follow) {
        if (!isAdded()) return;

        if (doctorId == null || TextUtils.isEmpty(notification.patientId)) {
            Toast.makeText(requireContext(), "Missing doctor or patient", Toast.LENGTH_SHORT).show();
            return;
        }

        SharedPreferences prefs = requireContext().getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        String doctorName = prefs.getString("name", "Dr.");
        String doctorSpec = prefs.getString("department", "General Physician");
        String clinicLine = prefs.getString("location", "Clinic details");
        String regNo = prefs.getString("registrationNo", "Medical registration number not available");

        List<Map<String, Object>> meds = new ArrayList<>();
        if (!TextUtils.isEmpty(medsRaw)) {
            String[] lines = medsRaw.split("\\r?\\n");
            for (String line : lines) {
                String trimmed = line.trim();
                if (trimmed.isEmpty()) continue;

                String name = trimmed;
                String instruction = "";
                int idx = trimmed.indexOf("-");
                if (idx > 0) {
                    name = trimmed.substring(0, idx).trim();
                    instruction = trimmed.substring(idx + 1).trim();
                }

                if (!name.isEmpty()) {
                    Map<String, Object> med = new HashMap<>();
                    med.put("name", name);
                    med.put("instruction", instruction);
                    meds.add(med);
                }
            }
        }

        String ts = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault()).format(new Date());
        String rxId = "RX-" + System.currentTimeMillis();

        FirebaseDatabase.getInstance().getReference("patients_all").child(notification.patientId).get()
                .addOnSuccessListener(snap -> {
                    Integer ageInt = snap.child("age").getValue(Integer.class);
                    String age = ageInt != null ? String.valueOf(ageInt) : "";
                    String gender = snap.child("gender").getValue(String.class);
                    if (gender == null) gender = "";

                    Map<String, Object> payload = new HashMap<>();
                    payload.put("prescriptionId", rxId);
                    payload.put("patientId", notification.patientId);
                    payload.put("patientName", notification.patientName);
                    payload.put("doctorId", doctorId);
                    payload.put("doctorName", doctorName);
                    payload.put("doctorSpecialty", doctorSpec);
                    payload.put("clinicLine", clinicLine);
                    payload.put("registrationNo", regNo);
                    payload.put("patientMeta", (!age.isEmpty() || !gender.isEmpty()) ? (age + (gender.isEmpty() ? "" : ", " + gender)) : "");
                    payload.put("patientAge", age);
                    payload.put("patientGender", gender);
                    payload.put("diagnosis", diagnosis);
                    payload.put("notes", notes);
                    payload.put("signatureName", doctorName);
                    payload.put("timestamp", ts);
                    payload.put("timestampMs", System.currentTimeMillis());
                    payload.put("followUp", follow);
                    payload.put("medicines", meds);

                    writePrescriptionNode(notification, rxId, payload);
                    createInvoiceIfMissing(notification.patientId, rxId);
                })
                .addOnFailureListener(e -> {
                    Map<String, Object> payload = new HashMap<>();
                    payload.put("prescriptionId", rxId);
                    payload.put("patientId", notification.patientId);
                    payload.put("patientName", notification.patientName);
                    payload.put("doctorId", doctorId);
                    payload.put("doctorName", doctorName);
                    payload.put("doctorSpecialty", doctorSpec);
                    payload.put("clinicLine", clinicLine);
                    payload.put("registrationNo", regNo);
                    payload.put("patientMeta", "");
                    payload.put("diagnosis", diagnosis);
                    payload.put("notes", notes);
                    payload.put("signatureName", doctorName);
                    payload.put("timestamp", ts);
                    payload.put("timestampMs", System.currentTimeMillis());
                    payload.put("followUp", follow);
                    payload.put("medicines", meds);
                    writePrescriptionNode(notification, rxId, payload);
                    createInvoiceIfMissing(notification.patientId, rxId);
                });
    }

    private void writePrescriptionNode(CriticalNotification notification, String rxId, Map<String, Object> payload) {
        if (!isAdded()) return;

        if (notification == null || TextUtils.isEmpty(notification.patientId)) {
            Toast.makeText(requireContext(), "Invalid patient", Toast.LENGTH_SHORT).show();
            return;
        }
        if (TextUtils.isEmpty(doctorId)) {
            Toast.makeText(requireContext(), "Missing doctor", Toast.LENGTH_SHORT).show();
            return;
        }
        if (TextUtils.isEmpty(rxId) || payload == null) {
            Toast.makeText(requireContext(), "Invalid prescription data", Toast.LENGTH_SHORT).show();
            return;
        }

        Map<String, Object> updates = new HashMap<>();
        updates.put("prescriptions/" + doctorId + "/" + notification.patientId + "/" + rxId, payload);
        updates.put("patient_prescriptions/" + notification.patientId + "/" + rxId, payload);

        FirebaseDatabase.getInstance().getReference().updateChildren(updates)
                .addOnSuccessListener(v -> {
                    if (!isAdded()) return;

                    Toast.makeText(requireContext(), "Prescription saved", Toast.LENGTH_SHORT).show();

                    // ✅ ONLY NOW: allow resolve button to appear for this patient
                    rxCreatedPatients.add(notification.patientId);
                    rxCache.add(notification.patientId);
                    notifyPatientRowChanged(notification.patientId);

                    // Optional: ask user if they want to resolve right now
                    showResolveAfterRxDialog(notification);
                })
                .addOnFailureListener(e -> {
                    if (!isAdded()) return;
                    Toast.makeText(requireContext(),
                            "Failed to save prescription: " + (e != null ? e.getMessage() : "Unknown error"),
                            Toast.LENGTH_LONG).show();
                });
    }

    private void createInvoiceIfMissing(@NonNull String patientId, @NonNull String rxId) {
        DatabaseReference ref = FirebaseDatabase.getInstance()
                .getReference("invoices")
                .child(patientId)
                .child(rxId);

        ref.get().addOnSuccessListener(snap -> {
            if (snap.exists()) return;

            long amountPaise = 50000; // default consult fee
            long now = System.currentTimeMillis();

            Map<String, Object> inv = new HashMap<>();
            inv.put("invoiceId", rxId);
            inv.put("prescriptionId", rxId);
            inv.put("patientId", patientId);
            inv.put("doctorId", doctorId);
            inv.put("amountPaise", amountPaise);
            inv.put("status", "PENDING");
            inv.put("createdAt", now);
            inv.put("notes", "Consultation fee for prescription " + rxId);

            FirebaseDatabase.getInstance().getReference()
                    .child("invoices")
                    .child(patientId)
                    .child(rxId)
                    .setValue(inv);
        });
    }
    private void notifyPatientRowChanged(@NonNull String patientId) {
        if (alertAdapter == null) return;

        for (int i = 0; i < criticalNotifications.size(); i++) {
            CriticalNotification n = criticalNotifications.get(i);
            if (n != null && patientId.equals(n.patientId)) {
                alertAdapter.notifyItemChanged(i);
                return;
            }
        }
        // fallback if not found
        alertAdapter.notifyDataSetChanged();
    }


    private void showResolveAfterRxDialog(CriticalNotification notification) {
        if (!isAdded() || notification == null) return;

        new AlertDialog.Builder(requireContext())
                .setTitle("Resolve alert now?")
                .setMessage("You created a prescription. Do you also want to mark this patient’s alert(s) as resolved?")
                .setNegativeButton("Keep Open", null)
                .setPositiveButton("Resolve", (d, w) ->
                        markResolvedForPatient(notification, "Prescription created by doctor")
                )
                .show();
    }

    // -------------------- ACK / RESOLVE --------------------

    private void acknowledgeAlert(@NonNull CriticalNotification notification, @NonNull Runnable onDone) {
        if (!isAdded()) return;
        if (TextUtils.isEmpty(notification.notificationId) || TextUtils.isEmpty(doctorId)) {
            Toast.makeText(requireContext(), "Invalid alert", Toast.LENGTH_SHORT).show();
            return;
        }
        long now = System.currentTimeMillis();
        SharedPreferences prefs = requireContext().getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        String ackBy = prefs.getString("userId", doctorId);
        String ackByName = prefs.getString("name", "Doctor");

        Map<String, Object> updates = new HashMap<>();
        String base = "criticalNotifications/" + doctorId + "/" + notification.notificationId + "/";
        updates.put(base + "status", STATUS_ACKNOWLEDGED);
        updates.put(base + "acknowledgedAt", now);
        updates.put(base + "acknowledgedBy", ackBy);
        updates.put(base + "acknowledgedByName", ackByName);
        updates.put(base + "isResolved", false);

        FirebaseDatabase.getInstance().getReference().updateChildren(updates)
                .addOnSuccessListener(unused -> {
                    notification.status = STATUS_ACKNOWLEDGED;
                    notification.acknowledgedAt = now;
                    notification.acknowledgedBy = ackBy;
                    notification.acknowledgedByName = ackByName;
                    onDone.run();
                })
                .addOnFailureListener(e ->
                        Toast.makeText(requireContext(), "Failed to acknowledge: " + e.getMessage(), Toast.LENGTH_SHORT).show());
    }

    private void checkActionNoteForResolve(@NonNull CriticalNotification notification,
                                           @NonNull java.util.function.Consumer<Boolean> cb) {
        if (TextUtils.isEmpty(notification.patientId)) {
            cb.accept(false);
            return;
        }
        if (actionNoteCache.contains(notification.patientId)) {
            cb.accept(true);
            return;
        }
        long startAt = notification.timestampMs > 0 ? notification.timestampMs : 0L;
        FirebaseDatabase.getInstance()
                .getReference("audit")
                .child(notification.patientId)
                .orderByChild("timestamp")
                .startAt(startAt)
                .addListenerForSingleValueEvent(new ValueEventListener() {
                    @Override
                    public void onDataChange(@NonNull DataSnapshot snapshot) {
                        boolean found = false;
                        for (DataSnapshot child : snapshot.getChildren()) {
                            String type = child.child("type").getValue(String.class);
                            if (!TextUtils.isEmpty(type) && type.toUpperCase(Locale.ROOT).contains("ASSESSMENT")) {
                                found = true;
                                break;
                            }
                        }
                        if (found) actionNoteCache.add(notification.patientId);
                        cb.accept(found);
                    }

                    @Override
                    public void onCancelled(@NonNull DatabaseError error) {
                        cb.accept(false);
                    }
                });
    }

    private String normalizeStatus(@Nullable String status) {
        if (TextUtils.isEmpty(status)) return STATUS_ACTIVE;
        String s = status.trim().toUpperCase(Locale.ROOT);
        if (STATUS_ACKNOWLEDGED.equals(s) || STATUS_RESOLVED.equals(s) || STATUS_ACTIVE.equals(s)) return s;
        return STATUS_ACTIVE;
    }

    private String buildAlertMeta(@NonNull CriticalNotification notification) {
        String status = normalizeStatus(notification.status);
        if (STATUS_RESOLVED.equals(status)) {
            String by = !TextUtils.isEmpty(notification.resolvedByName) ? notification.resolvedByName : "Doctor";
            String time = notification.resolvedAt != null ? formatDateTime(new Date(notification.resolvedAt)) : "";
            if (!TextUtils.isEmpty(notification.resolvedNote)) {
                return "Resolved by " + by + " • " + time + " • " + notification.resolvedNote;
            }
            return "Resolved by " + by + (TextUtils.isEmpty(time) ? "" : " • " + time);
        }
        if (STATUS_ACKNOWLEDGED.equals(status)) {
            String by = !TextUtils.isEmpty(notification.acknowledgedByName) ? notification.acknowledgedByName : "Doctor";
            String time = notification.acknowledgedAt != null ? formatDateTime(new Date(notification.acknowledgedAt)) : "";
            return "Acknowledged by " + by + (TextUtils.isEmpty(time) ? "" : " • " + time);
        }
        return "";
    }

    private void markResolvedForPatient(final CriticalNotification notification) {
        markResolvedForPatient(notification, "Resolved by doctor");
    }

    private void markResolvedForPatient(final CriticalNotification notification, final String resolutionNote) {
        if (!isAdded()) return;

        if (notification == null || TextUtils.isEmpty(notification.patientId)) {
            Toast.makeText(requireContext(), "Invalid patient", Toast.LENGTH_SHORT).show();
            return;
        }
        if (notificationsRef == null || doctorId == null) {
            Toast.makeText(requireContext(), "Database reference unavailable", Toast.LENGTH_SHORT).show();
            return;
        }

        final String patientId = notification.patientId;

        notificationsRef.orderByChild("patientId").equalTo(patientId)
                .addListenerForSingleValueEvent(new ValueEventListener() {
                    @Override
                    public void onDataChange(@NonNull DataSnapshot snapshot) {
                        if (!snapshot.exists()) {
                            Toast.makeText(requireContext(), "No alerts found for patient", Toast.LENGTH_SHORT).show();
                            return;
                        }

                        SharedPreferences prefs = requireContext().getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
                        String resolvedBy = prefs.getString("userId", doctorId);
                        String resolvedByName = prefs.getString("name", "Doctor");

                        Map<String, Object> updates = new HashMap<>();
                        long nowMs = System.currentTimeMillis();

                        for (DataSnapshot child : snapshot.getChildren()) {
                            String notifId = child.getKey();
                            if (notifId == null) continue;

                            String base = "criticalNotifications/" + doctorId + "/" + notifId + "/";
                            updates.put(base + "status", STATUS_RESOLVED);
                            updates.put(base + "resolvedAt", nowMs);
                            updates.put(base + "resolvedBy", resolvedBy);
                            updates.put(base + "resolvedByName", resolvedByName);
                            updates.put(base + "resolvedNote", resolutionNote);
                            updates.put(base + "isResolved", true);
                        }

                        FirebaseDatabase.getInstance().getReference().updateChildren(updates)
                                .addOnSuccessListener(v -> {
                                    markPatientStable(patientId);
                                    removePatientAlertsFromList(patientId);

                                    Toast.makeText(requireContext(),
                                            "Resolved alerts for " + (!TextUtils.isEmpty(notification.patientName) ? notification.patientName : "patient"),
                                            Toast.LENGTH_SHORT).show();
                                })
                                .addOnFailureListener(err ->
                                        Toast.makeText(requireContext(), "Failed: " + err.getMessage(), Toast.LENGTH_LONG).show()
                                );
                    }

                    @Override
                    public void onCancelled(@NonNull DatabaseError error) {
                        Toast.makeText(requireContext(), "Failed: " + error.getMessage(), Toast.LENGTH_LONG).show();
                    }
                });
    }

    private void removePatientAlertsFromList(String patientId) {
        if (patientId == null || criticalNotifications.isEmpty()) return;

        boolean removed = false;
        for (int i = criticalNotifications.size() - 1; i >= 0; i--) {
            CriticalNotification n = criticalNotifications.get(i);
            if (n != null && patientId.equals(n.patientId)) {
                criticalNotifications.remove(i);
                removed = true;
            }
        }

        if (removed) {
            updateUI();
            if (alertAdapter != null) alertAdapter.notifyDataSetChanged();
        }
    }

    private void markPatientStable(String patientId) {
        if (patientId == null || patientsRef == null) return;
        patientsRef.child(patientId).child("status").setValue("Stable");
    }

    // -------------------- MODELS --------------------

    private static class CriticalNotification {
        final String notificationId;
        final String patientId;
        final String patientName;
        String contactNumber;

        // ✅ keep raw string + safe millis for sort
        final String timestampRaw;
        final long timestampMs;

        final List<CriticalResult> criticalResults;
        String photoUrl;
        String status = STATUS_ACTIVE;
        Long acknowledgedAt;
        String acknowledgedBy;
        String acknowledgedByName;
        Long resolvedAt;
        String resolvedBy;
        String resolvedByName;
        String resolvedNote;

        CriticalNotification(String notificationId,
                             String patientId,
                             String patientName,
                             String timestampRaw,
                             long timestampMs,
                             List<CriticalResult> criticalResults) {
            this.notificationId = notificationId;
            this.patientId = patientId;
            this.patientName = patientName;
            this.timestampRaw = timestampRaw;
            this.timestampMs = timestampMs;
            this.criticalResults = criticalResults;
        }
    }

    private static class CriticalResult {
        final String testName;
        final String value;
        final String alertMessage;
        final String category;
        final String unit;

        CriticalResult(String testName, String value, String alertMessage, String category, String unit) {
            this.testName = testName;
            this.value = value;
            this.alertMessage = alertMessage;
            this.category = category;
            this.unit = unit != null ? unit : "";
        }
    }

    // -------------------- ADAPTER: CRITICAL --------------------

    private class AlertAdapter extends RecyclerView.Adapter<AlertAdapter.AlertViewHolder> {

        private final List<CriticalNotification> notificationList;
        private final Set<String> fetchedPatients = new HashSet<>();
        private final Set<String> viewedPatients = new HashSet<>();
        private int lastAnimatedPosition = -1;

        AlertAdapter(List<CriticalNotification> notificationList) {
            this.notificationList = (notificationList != null) ? notificationList : new ArrayList<>();
        }

        @NonNull
        @Override
        public AlertViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            View view = LayoutInflater.from(parent.getContext()).inflate(R.layout.item_alert, parent, false);
            return new AlertViewHolder(view);
        }

        @Override
        public void onBindViewHolder(@NonNull AlertViewHolder holder, int position) {
            CriticalNotification notification = notificationList.get(position);
            if (notification == null) return;

            holder.nameText.setText(!TextUtils.isEmpty(notification.patientName) ? notification.patientName : "Unknown Patient");
            holder.idText.setText("(" + (!TextUtils.isEmpty(notification.patientId) ? notification.patientId : "—") + ")");

            holder.timeText.setText(formatTimestampSafe(notification.timestampRaw, notification.timestampMs));

            String status = normalizeStatus(notification.status);
            boolean isActive = STATUS_ACTIVE.equalsIgnoreCase(status);
            if (holder.pulseBadge != null) holder.pulseBadge.setVisibility(isActive ? View.VISIBLE : View.GONE);

            if (holder.tvViewedTag != null) {
                holder.tvViewedTag.setVisibility(View.VISIBLE);
                holder.tvViewedTag.setText(status);
            }

            // ✅ Resolve appears only after Rx or action note, and only if not resolved
            boolean canResolve = !isResolvedStatus(status)
                    && !TextUtils.isEmpty(notification.patientId)
                    && rxCache.contains(notification.patientId);
            if (holder.btnResolve != null) holder.btnResolve.setVisibility(canResolve ? View.VISIBLE : View.GONE);

            // ✅ View always visible
            if (holder.btnView != null) holder.btnView.setVisibility(View.VISIBLE);

            if (holder.btnView != null) {
                holder.btnView.setOnClickListener(v -> {
                    v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
                    showDetailedAlertDialog(notification);
                });
            }

            if (holder.btnResolve != null) {
                holder.btnResolve.setOnClickListener(v -> {
                    v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);

                    // Safety check (even if button visible)
                    if (TextUtils.isEmpty(notification.patientId) || !rxCache.contains(notification.patientId)) {
                        Toast.makeText(requireContext(), "Create prescription first to resolve", Toast.LENGTH_SHORT).show();
                        return;
                    }

                    // Resolve now (status update)
                    markResolvedForPatient(notification, "Prescription created by doctor");
                });
            }

            loadPatientPhoto(notification, holder.ivAvatar);
            animateItem(holder.itemView, position);
        }
        private void notifyPatientRowChanged(@NonNull String patientId) {
            if (alertAdapter == null) return;

            for (int i = 0; i < criticalNotifications.size(); i++) {
                CriticalNotification n = criticalNotifications.get(i);
                if (n != null && patientId.equals(n.patientId)) {
                    alertAdapter.notifyItemChanged(i);
                    return;
                }
            }
            // fallback if not found
            alertAdapter.notifyDataSetChanged();
        }


        @Override
        public int getItemCount() {
            return notificationList.size();
        }

        class AlertViewHolder extends RecyclerView.ViewHolder {
            ShapeableImageView ivAvatar;
            TextView nameText, idText, timeText;
            TextView tvViewedTag;
            androidx.appcompat.widget.AppCompatButton btnView, btnResolve;
            PulseBadgeView pulseBadge;

            AlertViewHolder(@NonNull View itemView) {
                super(itemView);
                ivAvatar = itemView.findViewById(R.id.iv_avatar);
                nameText = itemView.findViewById(R.id.name_text);
                idText = itemView.findViewById(R.id.id_text);
                timeText = itemView.findViewById(R.id.time_text);
                tvViewedTag = itemView.findViewById(R.id.tvViewedTag);
                btnView = itemView.findViewById(R.id.btnView);
                btnResolve = itemView.findViewById(R.id.btnResolve);
                pulseBadge = itemView.findViewById(R.id.pulseBadge);
            }
        }

        private void animateItem(View itemView, int position) {
            if (position <= lastAnimatedPosition) return;
            lastAnimatedPosition = position;
            itemView.setAlpha(0f);
            itemView.setTranslationY(dpToPx(12));
            long delay = 60L * position;
            itemView.animate()
                    .alpha(1f)
                    .translationY(0f)
                    .setStartDelay(delay)
                    .setDuration(220)
                    .start();
        }

        private void loadPatientPhoto(CriticalNotification notification, ShapeableImageView ivAvatar) {
            if (notification == null || ivAvatar == null) return;

            if (TextUtils.isEmpty(notification.patientId)) {
                ivAvatar.setImageResource(R.drawable.ic_person_circle);
                return;
            }

            if (!TextUtils.isEmpty(notification.photoUrl)) {
                loadImage(ivAvatar, notification.photoUrl);
                return;
            }

            if (fetchedPatients.contains(notification.patientId)) {
                ivAvatar.setImageResource(R.drawable.ic_person_circle);
                return;
            }

            fetchedPatients.add(notification.patientId);

            if (patientsRef == null) {
                fetchedPatients.remove(notification.patientId);
                ivAvatar.setImageResource(R.drawable.ic_person_circle);
                return;
            }

            patientsRef.child(notification.patientId).child("photoUrl")
                    .addListenerForSingleValueEvent(new ValueEventListener() {
                        @Override
                        public void onDataChange(@NonNull DataSnapshot snapshot) {
                            String photoUrl = snapshot.getValue(String.class);
                            notification.photoUrl = photoUrl;
                            fetchedPatients.remove(notification.patientId);

                            loadImage(ivAvatar, photoUrl);

                            int pos = notificationList.indexOf(notification);
                            if (pos != -1) notifyItemChanged(pos);
                        }

                        @Override
                        public void onCancelled(@NonNull DatabaseError error) {
                            fetchedPatients.remove(notification.patientId);
                            ivAvatar.setImageResource(R.drawable.ic_person_circle);
                            Log.w(TAG, "Failed to fetch photo for patient: " + notification.patientId, error.toException());
                        }
                    });
        }

        private void loadImage(ShapeableImageView iv, String urlOrBase64) {
            if (TextUtils.isEmpty(urlOrBase64)) {
                iv.setImageResource(R.drawable.ic_person_circle);
                return;
            }

            String data = urlOrBase64;
            if (data.contains(",")) {
                String possiblePrefix = data.substring(0, data.indexOf(','));
                if (possiblePrefix.startsWith("data:")) {
                    data = data.substring(data.indexOf(',') + 1);
                }
            }

            if (data.startsWith("http://") || data.startsWith("https://")) {
                Glide.with(iv.getContext())
                        .load(data)
                        .placeholder(R.drawable.ic_person_circle)
                        .error(R.drawable.ic_person_circle)
                        .circleCrop()
                        .into(iv);
                return;
            }

            try {
                byte[] decoded = Base64.decode(data, Base64.DEFAULT);
                Bitmap bmp = BitmapFactory.decodeByteArray(decoded, 0, decoded.length);
                if (bmp != null) {
                    Glide.with(iv.getContext())
                            .load(bmp)
                            .placeholder(R.drawable.ic_person_circle)
                            .error(R.drawable.ic_person_circle)
                            .circleCrop()
                            .into(iv);
                    return;
                }
            } catch (IllegalArgumentException ignored) {}

            Glide.with(iv.getContext())
                    .load(urlOrBase64)
                    .placeholder(R.drawable.ic_person_circle)
                    .error(R.drawable.ic_person_circle)
                    .circleCrop()
                    .into(iv);
        }
    }

    // -------------------- ADAPTERS: PREDICTED + RESULTS --------------------

    private void archivePredictedAlert(PredictedAlertRepository.PredictedAlert alert) {
        if (!isAdded() || alert == null) {
            Toast.makeText(requireContext(), "Invalid predicted alert", Toast.LENGTH_SHORT).show();
            return;
        }
        PredictedAlertRepository.archivePredictedAlert(doctorId, alert);
        predictedAlerts.remove(alert);
        if (predictedAlertAdapter != null) predictedAlertAdapter.notifyDataSetChanged();
        updatePredictedUI();
    }

    private class CriticalResultAdapter extends RecyclerView.Adapter<CriticalResultAdapter.ResultViewHolder> {
        private final List<CriticalResult> results;

        CriticalResultAdapter(List<CriticalResult> results) {
            this.results = results != null ? results : new ArrayList<>();
        }

        @NonNull
        @Override
        public ResultViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            View view = LayoutInflater.from(parent.getContext()).inflate(R.layout.item_critical_result, parent, false);
            return new ResultViewHolder(view);
        }

        @Override
        public void onBindViewHolder(@NonNull ResultViewHolder holder, int position) {
            CriticalResult result = results.get(position);

            holder.itemView.setClickable(false);
            holder.itemView.setFocusable(false);
            holder.itemView.setFocusableInTouchMode(false);

            holder.tvTestName.setText(result.testName);
            holder.tvValue.setText(result.value + " " + result.unit);
            // show a single banner message, not repeated per row
            if (position == 0) {
                holder.tvAlertMessage.setVisibility(View.VISIBLE);
                holder.tvAlertMessage.setText(TextUtils.isEmpty(result.alertMessage) ? "Critical value detected" : result.alertMessage);
            } else {
                holder.tvAlertMessage.setVisibility(View.GONE);
            }
            // hide category/label spam (was showing "Lab" per row)
            holder.tvCategory.setVisibility(View.GONE);
            holder.divider.setVisibility(position == results.size() - 1 ? View.GONE : View.VISIBLE);
        }

        @Override
        public int getItemCount() {
            return results.size();
        }

        class ResultViewHolder extends RecyclerView.ViewHolder {
            TextView tvTestName, tvValue, tvAlertMessage, tvCategory;
            View divider;

            ResultViewHolder(@NonNull View itemView) {
                super(itemView);
                tvTestName = itemView.findViewById(R.id.tv_test_name);
                tvValue = itemView.findViewById(R.id.tv_value);
                tvAlertMessage = itemView.findViewById(R.id.tv_alert_message);
                tvCategory = itemView.findViewById(R.id.tv_category);
                divider = itemView.findViewById(R.id.divider);
            }
        }
    }

    private class PredictedAlertAdapter extends RecyclerView.Adapter<PredictedAlertAdapter.PredictedViewHolder> {
        private final List<PredictedAlertRepository.PredictedAlert> items;
        private int lastAnimatedPosition = -1;

        PredictedAlertAdapter(List<PredictedAlertRepository.PredictedAlert> items) {
            this.items = items != null ? items : new ArrayList<>();
        }

        @NonNull
        @Override
        public PredictedViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            View view = LayoutInflater.from(parent.getContext()).inflate(R.layout.item_alert, parent, false);
            return new PredictedViewHolder(view);
        }

        @Override
        public void onBindViewHolder(@NonNull PredictedViewHolder holder, int position) {
            PredictedAlertRepository.PredictedAlert alert = items.get(position);
            if (alert == null) return;

            holder.nameText.setText(!TextUtils.isEmpty(alert.patientName) ? alert.patientName : "Unknown Patient");
            holder.idText.setText(alert.patientId != null ? alert.patientId : "");
            holder.timeText.setText(alert.generatedAt != null ? alert.generatedAt : "");
            holder.btnView.setText("Details");
            holder.btnResolve.setText("Dismiss");

            int colorRes = getRiskColor(alert.riskLevel);
            holder.accent.setBackgroundColor(ContextCompat.getColor(requireContext(), colorRes));

            if (holder.riskBadge != null) {
                holder.riskBadge.setText(alert.riskLevel != null ? alert.riskLevel.toUpperCase() : "LOW");
                holder.riskBadge.setBackgroundTintList(ContextCompat.getColorStateList(requireContext(), colorRes));
            }

            if (holder.pulseBadge != null) {
                boolean shouldPulse = "HIGH".equalsIgnoreCase(alert.riskLevel) || "CRITICAL".equalsIgnoreCase(alert.riskLevel);
                holder.pulseBadge.setVisibility(shouldPulse ? View.VISIBLE : View.GONE);
            }

            if (holder.predictedMetaRow != null) holder.predictedMetaRow.setVisibility(View.VISIBLE);

            if (holder.highlight != null) {
                if (alert.predictedItems != null && !alert.predictedItems.isEmpty()) {
                    PredictedAlertRepository.PredictedItem item = alert.predictedItems.get(0);
                    holder.highlight.setText(item.name + " -> " + Math.round(item.confidence * 100) + "%");
                } else {
                    holder.highlight.setText("Forecast monitor");
                }
            }

            holder.btnView.setOnClickListener(v -> showPredictedAlertDialog(alert));
            holder.btnResolve.setOnClickListener(v -> archivePredictedAlert(alert));
            holder.ivAvatar.setImageResource(R.drawable.ic_person_circle);

            animateItem(holder.itemView, position);
        }

        @Override
        public int getItemCount() {
            return items.size();
        }

        class PredictedViewHolder extends RecyclerView.ViewHolder {
            final View accent;
            final ShapeableImageView ivAvatar;
            final TextView nameText;
            final TextView idText;
            final TextView timeText;
            final androidx.appcompat.widget.AppCompatButton btnView;
            final androidx.appcompat.widget.AppCompatButton btnResolve;
            final TextView riskBadge;
            final TextView highlight;
            final View predictedMetaRow;
            final PulseBadgeView pulseBadge;

            PredictedViewHolder(@NonNull View itemView) {
                super(itemView);
                accent = itemView.findViewById(R.id.accent);
                ivAvatar = itemView.findViewById(R.id.iv_avatar);
                nameText = itemView.findViewById(R.id.name_text);
                idText = itemView.findViewById(R.id.id_text);
                timeText = itemView.findViewById(R.id.time_text);
                btnView = itemView.findViewById(R.id.btnView);
                btnResolve = itemView.findViewById(R.id.btnResolve);
                riskBadge = itemView.findViewById(R.id.tv_risk_badge);
                highlight = itemView.findViewById(R.id.tv_predicted_highlight);
                predictedMetaRow = itemView.findViewById(R.id.predicted_meta_row);
                pulseBadge = itemView.findViewById(R.id.pulseBadge);
            }
        }

        private void animateItem(View itemView, int position) {
            if (position <= lastAnimatedPosition) return;
            lastAnimatedPosition = position;
            itemView.setAlpha(0f);
            itemView.setTranslationY(dpToPx(12));
            long delay = 60L * position;
            itemView.animate()
                    .alpha(1f)
                    .translationY(0f)
                    .setStartDelay(delay)
                    .setDuration(220)
                    .start();
        }
    }

    private class PredictedItemAdapter extends RecyclerView.Adapter<PredictedItemAdapter.ItemViewHolder> {
        private final List<PredictedAlertRepository.PredictedItem> items;

        PredictedItemAdapter(List<PredictedAlertRepository.PredictedItem> items) {
            this.items = items != null ? items : new ArrayList<>();
        }

        @NonNull
        @Override
        public ItemViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            View view = LayoutInflater.from(parent.getContext()).inflate(R.layout.item_critical_result, parent, false);
            return new ItemViewHolder(view);
        }

        @Override
        public void onBindViewHolder(@NonNull ItemViewHolder holder, int position) {
            PredictedAlertRepository.PredictedItem item = items.get(position);
            if (item == null) return;

            holder.tvTestName.setText(item.name);
            holder.tvValue.setText(String.format(Locale.getDefault(), "%.2f", item.predictedValue));
            holder.tvAlertMessage.setText(item.reason);

            StringBuilder cat = new StringBuilder();
            cat.append("Confidence: ").append(Math.round(item.confidence * 100)).append("%");
            if (!TextUtils.isEmpty(item.thresholdRule)) {
                cat.append(" -> ").append(item.thresholdRule);
            }
            holder.tvCategory.setText(cat.toString());

            holder.divider.setVisibility(position == items.size() - 1 ? View.GONE : View.VISIBLE);
        }

        @Override
        public int getItemCount() {
            return items.size();
        }

        class ItemViewHolder extends RecyclerView.ViewHolder {
            final TextView tvTestName;
            final TextView tvValue;
            final TextView tvAlertMessage;
            final TextView tvCategory;
            final View divider;

            ItemViewHolder(@NonNull View itemView) {
                super(itemView);
                tvTestName = itemView.findViewById(R.id.tv_test_name);
                tvValue = itemView.findViewById(R.id.tv_value);
                tvAlertMessage = itemView.findViewById(R.id.tv_alert_message);
                tvCategory = itemView.findViewById(R.id.tv_category);
                divider = itemView.findViewById(R.id.divider);
            }
        }
    }

    private int getRiskColor(String level) {
        if ("HIGH".equalsIgnoreCase(level)) return R.color.urgent;
        if ("MEDIUM".equalsIgnoreCase(level)) return R.color.warning_yellow;
        return R.color.green_500;
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        if (shimmerContainer != null && rootLayout != null) {
            shimmerContainer.stopShimmer();
            rootLayout.removeView(shimmerContainer);
            shimmerContainer = null;
            shimmerAdded = false;
        }
        if (predictedAlertsRef != null && predictedAlertsListener != null) {
            predictedAlertsRef.removeEventListener(predictedAlertsListener);
        }
    }

    // -------------------- TIMESTAMP (SAFE) --------------------

    // ✅ raw object -> safe millis
    private long parseTsAny(Object raw) {
        if (raw == null) return 0L;

        try {
            if (raw instanceof Long) return (Long) raw;
            if (raw instanceof Integer) return ((Integer) raw).longValue();
            if (raw instanceof Double) return ((Double) raw).longValue();

            if (raw instanceof Map) {
                // ServerValue.TIMESTAMP placeholder or unexpected map
                return System.currentTimeMillis();
            }

            String s = String.valueOf(raw).trim();
            if (s.isEmpty()) return 0L;

            // epoch?
            try {
                long t = Long.parseLong(s);
                if (String.valueOf(t).length() == 10) t *= 1000L;
                return t;
            } catch (Exception ignored) {}

            // "yyyy-MM-dd HH:mm:ss"
            try {
                SimpleDateFormat sdf = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault());
                Date d = sdf.parse(s);
                if (d != null) return d.getTime();
            } catch (Exception ignored) {}

            // ISO "yyyy-MM-dd'T'HH:mm:ss'Z'"
            try {
                SimpleDateFormat iso = new SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.getDefault());
                iso.setTimeZone(TimeZone.getTimeZone("UTC"));
                Date d = iso.parse(s);
                if (d != null) return d.getTime();
            } catch (Exception ignored) {}

            // "HH.mm.ss" (fallback today)
            try {
                String[] parts = s.split("\\.");
                if (parts.length == 3) {
                    int h = Integer.parseInt(parts[0]);
                    int m = Integer.parseInt(parts[1]);
                    int sec = Integer.parseInt(parts[2]);
                    Calendar cal = Calendar.getInstance();
                    cal.set(Calendar.HOUR_OF_DAY, h);
                    cal.set(Calendar.MINUTE, m);
                    cal.set(Calendar.SECOND, sec);
                    cal.set(Calendar.MILLISECOND, 0);
                    return cal.getTimeInMillis();
                }
            } catch (Exception ignored) {}

        } catch (Exception ignored) {}

        return 0L;
    }

    // ✅ raw object -> string for legacy formatTimestamp if needed
    private String toTsString(Object raw) {
        if (raw == null) return "";
        if (raw instanceof Map) return ""; // avoid "HashMap" string junk
        return String.valueOf(raw);
    }

    // ✅ one place used everywhere (shows Today/Yesterday etc.)
    private String formatTimestampSafe(String rawString, long msFallback) {
        // If you have a good epoch millis, format that (best)
        if (msFallback > 0) {
            return formatDateTime(new Date(msFallback));
        }
        // Else fallback to your string parser
        return formatTimestamp(rawString);
    }

    // Your existing formatter (kept)
    private String formatTimestamp(String ts) {
        if (ts == null || ts.trim().isEmpty()) return "";

        // "yyyy-MM-dd HH:mm:ss"
        try {
            SimpleDateFormat sdf = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault());
            Date date = sdf.parse(ts);
            if (date != null) return formatDateTime(date);
        } catch (Exception ignored) {}

        // "HH.mm.ss"
        String[] parts = ts.split("\\.");
        if (parts.length == 3) {
            try {
                int hour = Integer.parseInt(parts[0].trim());
                int min = Integer.parseInt(parts[1].trim());
                int sec = Integer.parseInt(parts[2].trim());
                if (hour >= 0 && hour <= 23 && min >= 0 && min <= 59 && sec >= 0 && sec <= 59) {
                    Calendar cal = Calendar.getInstance();
                    cal.set(Calendar.HOUR_OF_DAY, hour);
                    cal.set(Calendar.MINUTE, min);
                    cal.set(Calendar.SECOND, sec);
                    return formatDateTime(cal.getTime());
                }
            } catch (Exception ignored) {}
        }

        // epoch
        try {
            long t = Long.parseLong(ts);
            if (String.valueOf(t).length() == 10) t = t * 1000L;
            return formatDateTime(new Date(t));
        } catch (Exception ignored) {}

        // ISO
        try {
            SimpleDateFormat iso = new SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.getDefault());
            iso.setTimeZone(TimeZone.getTimeZone("UTC"));
            Date d = iso.parse(ts);
            if (d != null) return formatDateTime(d);
        } catch (Exception ignored) {}

        if (ts.length() > 20) return ts.substring(0, 20) + "...";
        return ts;
    }

    private String formatDateTime(Date date) {
        Calendar cal = Calendar.getInstance();
        cal.setTime(date);
        Calendar now = Calendar.getInstance();

        SimpleDateFormat timeFormat = new SimpleDateFormat("h:mm a", Locale.getDefault());
        SimpleDateFormat dateFormat = new SimpleDateFormat("MMM dd", Locale.getDefault());

        String timeStr = timeFormat.format(date);
        String dateStr;

        if (cal.get(Calendar.YEAR) == now.get(Calendar.YEAR) &&
                cal.get(Calendar.DAY_OF_YEAR) == now.get(Calendar.DAY_OF_YEAR)) {
            dateStr = "Today";
        } else if (cal.get(Calendar.YEAR) == now.get(Calendar.YEAR) &&
                cal.get(Calendar.DAY_OF_YEAR) + 1 == now.get(Calendar.DAY_OF_YEAR)) {
            dateStr = "Yesterday";
        } else {
            dateStr = dateFormat.format(date);
        }

        return dateStr + "\n" + timeStr;
    }
}
