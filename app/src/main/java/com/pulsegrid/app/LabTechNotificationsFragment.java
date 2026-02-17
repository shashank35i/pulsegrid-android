package com.pulsegrid.app;

import android.content.SharedPreferences;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.text.TextUtils;
import android.util.TypedValue;
import android.util.Log;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.cardview.widget.CardView;
import androidx.constraintlayout.widget.ConstraintLayout;
import androidx.core.app.NotificationCompat;
import androidx.core.app.NotificationManagerCompat;
import androidx.core.content.ContextCompat;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.facebook.shimmer.ShimmerFrameLayout;
import com.google.firebase.database.DataSnapshot;
import com.google.firebase.database.DatabaseError;
import com.google.firebase.database.DatabaseReference;
import com.google.firebase.database.FirebaseDatabase;
import com.google.firebase.database.ValueEventListener;

import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Robust LabTechNotificationsFragment
 * - avoids NPEs by using XML when valid, otherwise programmatic fallback rows
 * - preserves shimmer & no-notifications behavior
 * - requires: implementation 'com.facebook.shimmer:shimmer:0.5.0' (if using shimmer)
 */
public class LabTechNotificationsFragment extends Fragment {

    private static final String TAG = "LabTechNotificationsFragment";
    private static final String LABTECH_NOTIF_PREF = "LabTechNotificationsPrefs";

    private ConstraintLayout rootLayout;
    private RecyclerView recyclerView;
    private ImageButton btnBack;
    private TextView tvNoNotifications;
    private ImageView ivNoNotifications;
    private LinearLayout noNotificationsContainer;
    private NotificationAdapter adapter;
    private String labTechnicianId;

    private DatabaseReference notificationsRef;
    private ValueEventListener notificationsListener;
    private long lastSeenTimestampMs = 0L;

    // Shimmer control
    private ShimmerFrameLayout shimmerContainer;
    private boolean shimmerAdded = false;
    private boolean shimmerRequested = false;
    private Runnable shimmerCreateRunnable = null;

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater,
                             @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        View view = inflater.inflate(R.layout.fragment_lab_tech_notifications, container, false);

        rootLayout = view.findViewById(R.id.root);
        recyclerView = view.findViewById(R.id.recycler_view_notifications);
        btnBack = view.findViewById(R.id.btnBack);
        tvNoNotifications = view.findViewById(R.id.tv_no_notifications);
        ivNoNotifications = view.findViewById(R.id.iv_no_notifications);
        noNotificationsContainer = view.findViewById(R.id.no_notifications_container);

        if (recyclerView != null) {
            recyclerView.setLayoutManager(new LinearLayoutManager(requireContext()));
            recyclerView.setHasFixedSize(true);
        }

        return view;
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);

        // SharedPreferences: get lab tech id
        SharedPreferences prefs = requireContext().getSharedPreferences("UserPrefs", requireContext().MODE_PRIVATE);
        labTechnicianId = prefs.getString("userId", "");
        if (labTechnicianId == null || labTechnicianId.isEmpty()) {
            Toast.makeText(getContext(), "Error: Lab Technician ID not found", Toast.LENGTH_SHORT).show();
            Log.e(TAG, "Lab Technician ID is missing");
            return;
        }
        Log.d(TAG, "Lab Technician ID: " + labTechnicianId);

        lastSeenTimestampMs = prefs.getLong("labNotifLastSeenMs", 0L);
        ensureNotificationChannel();

        if (btnBack != null) {
            btnBack.setOnClickListener(v -> {
                try {
                    requireActivity().getSupportFragmentManager().popBackStack();
                } catch (Exception e) {
                    Log.e(TAG, "Error navigating back", e);
                }
            });
        }

        // request shimmer (safe lifecycle)
        showShimmerSkeleton(true);

        attachNotificationListener();
    }

    @Override
    public void onStop() {
        super.onStop();
        detachNotificationListener();
    }

    private void attachNotificationListener() {
        detachNotificationListener();

        notificationsRef = FirebaseDatabase.getInstance()
                .getReference("lab_notifications")
                .child(labTechnicianId);

        notificationsListener = new ValueEventListener() {
            @Override public void onDataChange(@NonNull DataSnapshot snapshot) {
                List<Notification> notifications = new ArrayList<>();
                long maxTs = lastSeenTimestampMs;

                for (DataSnapshot child : snapshot.getChildren()) {
                    Notification n = mapNotification(child);
                    if (n != null) {
                        notifications.add(n);
                        try {
                            long ts = Long.parseLong(n.getTimestamp());
                            if (ts > maxTs) maxTs = ts;
                            if (ts > lastSeenTimestampMs) {
                                showLocalPush(n);
                            }
                        } catch (Exception ignored) {}
                    }
                }

                persistCache(notifications, maxTs);
                renderNotifications(notifications);
            }
            @Override public void onCancelled(@NonNull DatabaseError error) {
                Log.w(TAG, "loadNotifications cancelled: " + error.getMessage());
                showShimmerSkeleton(false);
            }
        };

        notificationsRef.addValueEventListener(notificationsListener);
    }

    private void detachNotificationListener() {
        if (notificationsRef != null && notificationsListener != null) {
            try { notificationsRef.removeEventListener(notificationsListener); } catch (Exception ignored) {}
        }
        notificationsRef = null;
        notificationsListener = null;
    }

    private Notification mapNotification(@NonNull DataSnapshot snap) {
        try {
            String msg = snap.child("message").getValue(String.class);
            String patientId = snap.child("patientId").getValue(String.class);
            String patientName = snap.child("patientName").getValue(String.class);
            String doctorId = snap.child("doctorId").getValue(String.class);
            String doctorName = snap.child("doctorName").getValue(String.class);
            String orderId = snap.child("orderId").getValue(String.class);
            String testsOrdered = snap.child("testsOrdered").getValue(String.class);
            String patientGender = snap.child("patientGender").getValue(String.class);
            String caseId = snap.child("caseId").getValue(String.class);
            Integer ageInt = snap.child("patientAge").getValue(Integer.class);
            int patientAge = ageInt != null ? ageInt : 0;
            String type = snap.child("type").getValue(String.class);

            Object tsObj = snap.child("timestampMs").getValue();
            String tsStr = null;
            if (tsObj instanceof Long) tsStr = String.valueOf(tsObj);
            else if (tsObj instanceof String) tsStr = (String) tsObj;
            if (tsStr == null) tsStr = snap.child("timestamp").getValue(String.class);

            if (TextUtils.isEmpty(msg)) msg = "Lab update";
            if (TextUtils.isEmpty(patientId)) patientId = orderId;
            if (TextUtils.isEmpty(tsStr)) tsStr = "0";
            if (TextUtils.isEmpty(type)) type = "ORDER_CREATED";

            return new Notification(msg, patientId, patientName, doctorId, doctorName, orderId,
                    testsOrdered, patientAge, patientGender, caseId, tsStr, type);
        } catch (Exception e) {
            Log.w(TAG, "mapNotification failed", e);
            return null;
        }
    }

    private void persistCache(@NonNull List<Notification> notifications, long maxTs) {
        try {
            SharedPreferences notifPrefs = requireContext().getSharedPreferences(LABTECH_NOTIF_PREF, requireContext().MODE_PRIVATE);
            SharedPreferences.Editor editor = notifPrefs.edit();
            editor.clear();

            for (Notification n : notifications) {
                JSONObject json = new JSONObject();
                json.put("message", n.getMessage());
                json.put("patientId", n.getPatientId());
                json.put("patientName", n.getPatientName());
                json.put("doctorId", n.getDoctorId());
                json.put("doctorName", n.getDoctorName());
                json.put("orderId", n.getOrderId());
                json.put("testsOrdered", n.getTestsOrdered());
                json.put("patientAge", n.getPatientAge());
                json.put("patientGender", n.getPatientGender());
                json.put("caseId", n.getCaseId());
                json.put("type", n.getType());
                json.put("timestamp", n.getTimestamp());
                editor.putString(labTechnicianId + "_" + UUID.randomUUID(), json.toString());
            }
            editor.apply();

            requireContext().getSharedPreferences("UserPrefs", requireContext().MODE_PRIVATE)
                    .edit()
                    .putLong("labNotifLastSeenMs", maxTs)
                    .apply();

            lastSeenTimestampMs = maxTs;
        } catch (Exception e) {
            Log.w(TAG, "persistCache failed", e);
        }
    }

    private void renderNotifications(@NonNull List<Notification> notifications) {
        // Stop shimmer since we now have the latest data (or know it's empty)
        showShimmerSkeleton(false);

        // Sort newest-first if timestamps are numeric (best-effort)
        try {
            notifications.sort((a, b) -> {
                Long ta = null, tb = null;
                try { ta = Long.parseLong(a.getTimestamp()); } catch (Exception ignored) {}
                try { tb = Long.parseLong(b.getTimestamp()); } catch (Exception ignored) {}
                if (ta != null && tb != null) return tb.compareTo(ta);            // numeric: newest first
                // fallback: string compare (reverse)
                return b.getTimestamp().compareTo(a.getTimestamp());
            });
        } catch (Exception e) {
            Log.w(TAG, "Sorting notifications failed, continuing without sort", e);
        }

        Log.d(TAG, "Loaded notifications count: " + notifications.size());

        // Update UI on main thread (fragment methods are usually on UI thread, but be safe)
        if (getActivity() == null) return;
        getActivity().runOnUiThread(() -> {
            // If empty -> clear adapter & show empty state
            if (notifications.isEmpty()) {
                // completely remove adapter and clear pools so no stale rows remain
                if (recyclerView != null) {
                    try {
                        recyclerView.swapAdapter(null, true); // remove and recycle existing views
                        recyclerView.getRecycledViewPool().clear();
                        recyclerView.invalidate();
                    } catch (Exception ignored) {}
                }

                if (noNotificationsContainer != null) noNotificationsContainer.setVisibility(View.VISIBLE);
                if (tvNoNotifications != null) tvNoNotifications.setVisibility(View.VISIBLE);
                if (ivNoNotifications != null) ivNoNotifications.setVisibility(View.VISIBLE);
                if (recyclerView != null) recyclerView.setVisibility(View.GONE);

                adapter = null;
                return;
            }

            // Have items -> hide empty UI and set adapter fresh in a way that evicts old caches
            if (noNotificationsContainer != null) noNotificationsContainer.setVisibility(View.GONE);
            if (recyclerView != null) {
                recyclerView.setVisibility(View.VISIBLE);

                // create new adapter instance with fresh data
                NotificationAdapter newAdapter = new NotificationAdapter(notifications, this::openNotificationTarget);

                // swap adapters while removing & recycling old views to avoid any stale UI
                try {
                    recyclerView.swapAdapter(newAdapter, true);
                    recyclerView.getRecycledViewPool().clear();
                    recyclerView.invalidate();
                } catch (Exception e) {
                    // fallback: setAdapter
                    recyclerView.setAdapter(newAdapter);
                }

                // keep reference for later updates
                adapter = newAdapter;
            }
        });
    }


    // ---------------- Shimmer handling ----------------

    private void showShimmerSkeleton(final boolean show) {
        shimmerRequested = show;

        if (show) {
            if (shimmerAdded || shimmerCreateRunnable != null) return;
            if (rootLayout == null) return;

            shimmerCreateRunnable = () -> {
                shimmerCreateRunnable = null;
                if (!shimmerRequested) return;
                if (shimmerAdded) return;
                createShimmerOverlay();
                shimmerAdded = true;
            };

            rootLayout.post(shimmerCreateRunnable);
        } else {
            if (shimmerCreateRunnable != null && rootLayout != null) {
                rootLayout.removeCallbacks(shimmerCreateRunnable);
                shimmerCreateRunnable = null;
            }
            if (shimmerContainer != null && rootLayout != null) {
                try { shimmerContainer.stopShimmer(); } catch (Exception ignored) {}
                try { rootLayout.removeView(shimmerContainer); } catch (Exception ignored) {}
                shimmerContainer = null;
            }
            shimmerAdded = false;
            if (recyclerView != null) recyclerView.setVisibility(View.VISIBLE);
        }
    }

    private void createShimmerOverlay() {
        if (!shimmerRequested || rootLayout == null) return;

        shimmerContainer = new ShimmerFrameLayout(requireContext());
        shimmerContainer.setClickable(false);
        shimmerContainer.setFocusable(false);

        LinearLayout skeletonColumn = new LinearLayout(requireContext());
        skeletonColumn.setOrientation(LinearLayout.VERTICAL);
        skeletonColumn.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        View titleView = rootLayout.findViewById(R.id.tv_title);
        int top = 0;
        if (titleView != null) top = titleView.getBottom();
        int availableHeight = Math.max(0, rootLayout.getHeight() - top);
        int itemHeight = dpToPx(80);
        int count = Math.max(5, (availableHeight / itemHeight) + 2);

        for (int i = 0; i < count; i++) skeletonColumn.addView(createSkeletonRow());

        LinearLayout.LayoutParams colLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Math.max(availableHeight, ViewGroup.LayoutParams.MATCH_PARENT));
        skeletonColumn.setLayoutParams(colLp);

        shimmerContainer.addView(skeletonColumn, new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        ConstraintLayout.LayoutParams lp = new ConstraintLayout.LayoutParams(
                ConstraintLayout.LayoutParams.MATCH_CONSTRAINT,
                ConstraintLayout.LayoutParams.MATCH_CONSTRAINT
        );
        lp.startToStart = ConstraintLayout.LayoutParams.PARENT_ID;
        lp.endToEnd = ConstraintLayout.LayoutParams.PARENT_ID;
        lp.topToBottom = R.id.tv_title;
        lp.bottomToBottom = ConstraintLayout.LayoutParams.PARENT_ID;
        shimmerContainer.setLayoutParams(lp);

        if (recyclerView != null) recyclerView.setVisibility(View.INVISIBLE);

        rootLayout.addView(shimmerContainer);
        shimmerContainer.startShimmer();
    }

    private View createSkeletonRow() {
        int padding = dpToPx(12);
        int circleSize = dpToPx(44);

        LinearLayout container = new LinearLayout(requireContext());
        container.setOrientation(LinearLayout.HORIZONTAL);
        container.setPadding(padding, padding, padding, padding);
        container.setMinimumHeight(dpToPx(72));
        container.setLayoutParams(new RecyclerView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        View circle = new View(requireContext());
        LinearLayout.LayoutParams cLp = new LinearLayout.LayoutParams(circleSize, circleSize);
        cLp.setMargins(0, 0, dpToPx(12), 0);
        circle.setLayoutParams(cLp);
        GradientDrawable circleBg = new GradientDrawable();
        circleBg.setCornerRadius(circleSize / 2f);
        circleBg.setColor(getSkeletonColor());
        circle.setBackground(circleBg);

        LinearLayout col = new LinearLayout(requireContext());
        col.setOrientation(LinearLayout.VERTICAL);
        col.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        View line1 = new View(requireContext());
        LinearLayout.LayoutParams l1 = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dpToPx(14));
        line1.setLayoutParams(l1);
        GradientDrawable line1Bg = new GradientDrawable();
        line1Bg.setCornerRadius(dpToPx(6));
        line1Bg.setColor(getSkeletonColor());
        line1.setBackground(line1Bg);

        View spacer = new View(requireContext());
        spacer.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dpToPx(8)));

        View line2 = new View(requireContext());
        LinearLayout.LayoutParams l2 = new LinearLayout.LayoutParams(dpToPx(160), dpToPx(12));
        l2.topMargin = dpToPx(8);
        line2.setLayoutParams(l2);
        GradientDrawable line2Bg = new GradientDrawable();
        line2Bg.setCornerRadius(dpToPx(6));
        line2Bg.setColor(getSkeletonColor());
        line2.setBackground(line2Bg);

        col.addView(line1);
        col.addView(spacer);
        col.addView(line2);

        container.addView(circle);
        container.addView(col);

        return container;
    }

    private int getSkeletonColor() { return 0xFF3A3A3A; }
    private int dpToPx(int dp) { return (int) TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, dp, getResources().getDisplayMetrics()); }

    // ---------------- Notification model + robust adapter ----------------

    static class Notification {
        private final String message;
        private final String patientId;
        private final String patientName;
        private final String doctorId;
        private final String doctorName;
        private final String orderId;
        private final String testsOrdered;
        private final int patientAge;
        private final String patientGender;
        private final String caseId;
        private final String timestamp;
        private final String type;

        Notification(String message, String patientId, String patientName, String doctorId, String doctorName, String orderId,
                     String testsOrdered, int patientAge, String patientGender, String caseId,
                     String timestamp, String type) {
            this.message = message;
            this.patientId = patientId;
            this.patientName = patientName;
            this.doctorId = doctorId;
            this.doctorName = doctorName;
            this.orderId = orderId;
            this.testsOrdered = testsOrdered;
            this.patientAge = patientAge;
            this.patientGender = patientGender;
            this.caseId = caseId;
            this.timestamp = timestamp;
            this.type = type;
        }

        String getMessage() { return message; }
        String getPatientId() { return patientId; }
        String getPatientName() { return patientName; }
        String getDoctorId() { return doctorId; }
        String getDoctorName() { return doctorName; }
        String getOrderId() { return orderId; }
        String getTestsOrdered() { return testsOrdered; }
        int getPatientAge() { return patientAge; }
        String getPatientGender() { return patientGender; }
        String getCaseId() { return caseId; }
        String getTimestamp() { return timestamp; }
        String getType() { return type; }
    }

    class NotificationAdapter extends RecyclerView.Adapter<NotificationAdapter.NotificationViewHolder> {
        private final List<Notification> notifications;
        private final java.util.function.Consumer<Notification> onClick;

        NotificationAdapter(List<Notification> notifications, java.util.function.Consumer<Notification> onClick) {
            this.notifications = notifications != null ? notifications : new ArrayList<>();
            this.onClick = onClick;
        }

        @NonNull
        @Override
        public NotificationViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            LayoutInflater inflater = LayoutInflater.from(parent.getContext());

            // try to use your XML first
            View xmlItem = null;
            try {
                xmlItem = inflater.inflate(R.layout.item_notification, parent, false);
            } catch (Exception e) {
                Log.w(TAG, "Failed to inflate item_notification.xml — will use fallback", e);
            }

            if (xmlItem != null) {
                TextView tvMsg = xmlItem.findViewById(R.id.tv_notification_message);
                TextView tvPatient = xmlItem.findViewById(R.id.tv_patient_id);
                ImageView ivIcon = xmlItem.findViewById(R.id.iv_notification_icon);
                ImageView ivChevron = xmlItem.findViewById(R.id.iv_chevron);

                if (tvMsg != null && tvPatient != null) {
                    Log.d(TAG, "Using XML item layout for notification rows.");
                    return new NotificationViewHolder(xmlItem, tvMsg, tvPatient, ivIcon, ivChevron);
                } else {
                    Log.w(TAG, "XML item_notification missing required ids; falling back to programmatic row.");
                }
            } else {
                Log.w(TAG, "xmlItem was null (inflate failed) — using fallback row.");
            }

            // Programmatic fallback (guaranteed to contain required views)
            CardView card = new CardView(parent.getContext());
            RecyclerView.LayoutParams cardLp = new RecyclerView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            cardLp.bottomMargin = dpToPx(8);
            card.setLayoutParams(cardLp);
            card.setCardElevation(dpToPx(2));
            card.setRadius(dpToPx(8));
            card.setCardBackgroundColor(ContextCompat.getColor(parent.getContext(), R.color.card_bg_dark));
            card.setUseCompatPadding(true);

            LinearLayout root = new LinearLayout(parent.getContext());
            root.setOrientation(LinearLayout.HORIZONTAL);
            int padding = dpToPx(12);
            root.setPadding(padding, padding, padding, padding);
            root.setLayoutParams(new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            root.setBaselineAligned(false);

            ImageView ivIcon = new ImageView(parent.getContext());
            LinearLayout.LayoutParams iconLp = new LinearLayout.LayoutParams(dpToPx(44), dpToPx(44));
            iconLp.setMargins(0,0,dpToPx(12),0);
            ivIcon.setLayoutParams(iconLp);
            try { ivIcon.setImageResource(R.drawable.ic_bell); } catch (Exception ignored) {}

            LinearLayout col = new LinearLayout(parent.getContext());
            col.setOrientation(LinearLayout.VERTICAL);
            LinearLayout.LayoutParams colLpInner = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            col.setLayoutParams(colLpInner);

            TextView tvMsg = new TextView(parent.getContext());
            tvMsg.setTextSize(16f);
            tvMsg.setMaxLines(2);
            tvMsg.setEllipsize(android.text.TextUtils.TruncateAt.END);
            tvMsg.setTextColor(ContextCompat.getColor(parent.getContext(), R.color.white));

            TextView tvPatient = new TextView(parent.getContext());
            tvPatient.setTextSize(13f);
            tvPatient.setTextColor(ContextCompat.getColor(parent.getContext(), R.color.divider_gray));

            col.addView(tvMsg);
            col.addView(tvPatient);

            ImageView ivChevron = new ImageView(parent.getContext());
            LinearLayout.LayoutParams chevronLp = new LinearLayout.LayoutParams(dpToPx(20), dpToPx(20));
            chevronLp.setMargins(dpToPx(8), 0, 0, 0);
            ivChevron.setLayoutParams(chevronLp);
            try { ivChevron.setImageResource(R.drawable.ic_arrow_right); } catch (Exception ignored) {}

            root.addView(ivIcon);
            root.addView(col);
            root.addView(ivChevron);

            card.addView(root);

            // create holder with direct references so there is no chance of null TextViews
            return new NotificationViewHolder(card, tvMsg, tvPatient, ivIcon, ivChevron);
        }

        @Override
        public void onBindViewHolder(@NonNull NotificationViewHolder holder, int position) {
            Notification notification = notifications.get(position);
            holder.bind(notification);

            holder.itemView.setOnClickListener(v -> {
                if (onClick != null) onClick.accept(notification);
            });

            // hide divider for the last item for a polished look
            boolean isLast = position == getItemCount() - 1;
            View divider = holder.itemView.findViewById(R.id.divider);
            if (divider != null) {
                divider.setVisibility(isLast ? View.GONE : View.VISIBLE);
            }
        }


        @Override
        public int getItemCount() {
            return notifications.size();
        }

        // custom ViewHolder that receives direct references to child views (avoids findViewById surprises)
        class NotificationViewHolder extends RecyclerView.ViewHolder {
            final TextView tvMessage;
            final TextView tvPatient;
            final ImageView ivIcon;
            final ImageView ivChevron;

            NotificationViewHolder(@NonNull View itemView,
                                   TextView tvMessage,
                                   TextView tvPatient,
                                   ImageView ivIcon,
                                   ImageView ivChevron) {
                super(itemView);
                // if xml was used we got these from findViewById above; if fallback used we passed created views
                this.tvMessage = tvMessage;
                this.tvPatient = tvPatient;
                this.ivIcon = ivIcon;
                this.ivChevron = ivChevron;
            }

            void bind(Notification notification) {
                // defensive, but tvMessage/tvPatient are guaranteed non-null in both branches
                if (tvMessage != null) tvMessage.setText(notification.getMessage() != null ? notification.getMessage() : "");
                if (tvPatient != null) {
                    String patientPart = notification.getPatientId() != null ? "Patient ID: " + notification.getPatientId() : "Patient ID: Unknown";
                    String timePart = notification.getTimestamp() != null ? notification.getTimestamp() : "";
                    String combined = patientPart;
                    if (!timePart.isEmpty()) combined = patientPart + " · " + timePart;
                    tvPatient.setText(combined);
                }
                if (ivIcon != null) {
                    try { ivIcon.setImageResource(R.drawable.ic_bell); } catch (Exception ignored) {}
                }
                // chevron left as-is
            }
        }
    }

    private void showLocalPush(@NonNull Notification n) {
        try {
            NotificationCompat.Builder builder = new NotificationCompat.Builder(requireContext(), "lab_events")
                    .setSmallIcon(R.drawable.ic_alerts)
                    .setContentTitle("Lab update")
                    .setContentText(n.getMessage())
                    .setStyle(new NotificationCompat.BigTextStyle().bigText(n.getMessage()))
                    .setPriority(NotificationCompat.PRIORITY_HIGH)
                    .setAutoCancel(true);
            NotificationManagerCompat.from(requireContext()).notify((int) (System.currentTimeMillis() % Integer.MAX_VALUE), builder.build());
        } catch (Exception e) {
            Log.w(TAG, "showLocalPush failed", e);
        }
    }

    private void ensureNotificationChannel() {
        if (android.os.Build.VERSION.SDK_INT < android.os.Build.VERSION_CODES.O) return;
        android.app.NotificationChannel channel = new android.app.NotificationChannel(
                "lab_events",
                "Lab Events",
                android.app.NotificationManager.IMPORTANCE_HIGH
        );
        channel.setDescription("Lab orders and report submissions");
        android.app.NotificationManager manager = requireContext().getSystemService(android.app.NotificationManager.class);
        if (manager != null) manager.createNotificationChannel(channel);
    }

    private void openNotificationTarget(@NonNull Notification n) {
        if (!isAdded()) return;
        if (TextUtils.isEmpty(n.getOrderId())) {
            Toast.makeText(requireContext(), "No order details to open", Toast.LENGTH_SHORT).show();
            return;
        }

        Bundle b = new Bundle();
        b.putString("orderId", n.getOrderId());
        b.putString("caseId", n.getCaseId());
        b.putString("labTechId", labTechnicianId);
        b.putString("patientId", n.getPatientId());
        b.putString("patientName", n.getPatientName());
        b.putInt("patientAge", n.getPatientAge());
        b.putString("patientGender", n.getPatientGender());
        b.putString("doctorId", n.getDoctorId());
        b.putString("doctorName", n.getDoctorName());

        String testsStr = n.getTestsOrdered();
        b.putString("testsOrdered", testsStr);

        ArrayList<String> tests = new ArrayList<>();
        if (!TextUtils.isEmpty(testsStr)) {
            for (String part : testsStr.split(",")) {
                String t = part != null ? part.trim() : "";
                if (!t.isEmpty()) tests.add(t);
            }
        }
        b.putStringArrayList("selectedTests", tests);

        TestEntryPlaceholderFragment f = new TestEntryPlaceholderFragment();
        f.setArguments(b);

        requireActivity().getSupportFragmentManager()
                .beginTransaction()
                .replace(R.id.fragment_container, f)
                .addToBackStack(null)
                .commit();
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        shimmerRequested = false;
        if (rootLayout != null && shimmerCreateRunnable != null) {
            rootLayout.removeCallbacks(shimmerCreateRunnable);
            shimmerCreateRunnable = null;
        }
        if (shimmerContainer != null && rootLayout != null) {
            try { shimmerContainer.stopShimmer(); } catch (Exception ignored) {}
            try { rootLayout.removeView(shimmerContainer); } catch (Exception ignored) {}
            shimmerContainer = null;
        }
        shimmerAdded = false;
    }
}
