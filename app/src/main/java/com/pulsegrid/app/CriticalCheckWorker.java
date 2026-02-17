package com.pulsegrid.app;

import android.content.Context;
import android.content.SharedPreferences;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.work.ListenableWorker;
import androidx.work.Worker;
import androidx.work.WorkerParameters;

import com.google.firebase.database.DataSnapshot;
import com.google.firebase.database.DatabaseError;
import com.google.firebase.database.FirebaseDatabase;
import com.google.firebase.database.Query;
import com.google.firebase.database.ValueEventListener;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

public class CriticalCheckWorker extends Worker {

    private static final String TAG = "CriticalCheckWorker";
    private static final String PREFS_NAME = "UserPrefs";
    private static final String PREF_KEY_PROCESSED_NOTIFS = "processed_notifications_set";

    public CriticalCheckWorker(
            @NonNull Context context,
            @NonNull WorkerParameters params
    ) {
        super(context, params);
    }

    @NonNull
    @Override
    public ListenableWorker.Result doWork() {

        final SharedPreferences prefs =
                getApplicationContext().getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);

        String role = prefs.getString("role", "");
        if (!"Doctor".equals(role)) {
            Log.w(TAG, "User is not Doctor. Skipping.");
            return Result.success();
        }

        String doctorId = prefs.getString("userId", "");
        if (doctorId == null || doctorId.isEmpty()) {
            Log.w(TAG, "Doctor ID missing. Skipping.");
            return Result.success();
        }

        Query unresolvedQuery = FirebaseDatabase.getInstance()
                .getReference("criticalNotifications")
                .child(doctorId)
                .orderByChild("isResolved")
                .equalTo(false);

        unresolvedQuery.addListenerForSingleValueEvent(new ValueEventListener() {

            @Override
            public void onDataChange(@NonNull DataSnapshot snapshot) {

                Set<String> processed =
                        new HashSet<>(prefs.getStringSet(
                                PREF_KEY_PROCESSED_NOTIFS,
                                new HashSet<>()
                        ));

                List<CriticalAlertMessagingService.CriticalNotification> newNotifications =
                        new ArrayList<>();

                for (DataSnapshot child : snapshot.getChildren()) {

                    String key = child.getKey();
                    if (key == null || processed.contains(key)) {
                        continue;
                    }

                    String patientId = child.child("patientId").getValue(String.class);
                    String patientName = child.child("patientName").getValue(String.class);

                    DataSnapshot results = child.child("criticalResults");
                    if (!results.hasChildren()) {
                        continue;
                    }

                    DataSnapshot result =
                            results.getChildren().iterator().next();

                    String testName =
                            result.child("testName").getValue(String.class);
                    String value =
                            result.child("value").getValue(String.class);
                    String alertMessage =
                            result.child("alertMessage").getValue(String.class);
                    String category =
                            result.child("category").getValue(String.class);

                    Object tsObj = child.child("timestamp").getValue();
                    String timestamp = tsObj != null ? tsObj.toString() : null;

                    if (patientId == null ||
                            patientName == null ||
                            testName == null ||
                            value == null ||
                            alertMessage == null ||
                            category == null ||
                            timestamp == null) {
                        continue;
                    }

                    String message = String.format(
                            Locale.getDefault(),
                            "Patient: %s (ID: %s) — %s\n%s: %s • %s\nTime: %s",
                            patientName,
                            patientId,
                            category,
                            testName,
                            value,
                            alertMessage,
                            timestamp
                    );

                    newNotifications.add(
                            new CriticalAlertMessagingService.CriticalNotification(message)
                    );

                    processed.add(key);
                }

                if (!newNotifications.isEmpty()) {
                    CriticalAlertMessagingService.triggerNotification(
                            getApplicationContext(),
                            newNotifications
                    );

                    prefs.edit()
                            .putStringSet(PREF_KEY_PROCESSED_NOTIFS, processed)
                            .apply();
                }
            }

            @Override
            public void onCancelled(@NonNull DatabaseError error) {
                Log.e(TAG, "Firebase query cancelled: " + error.getMessage());
            }
        });

        return Result.success();
    }
}
