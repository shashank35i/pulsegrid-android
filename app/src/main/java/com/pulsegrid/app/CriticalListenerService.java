package com.pulsegrid.app;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.ServiceInfo;
import android.media.RingtoneManager;
import android.os.Build;
import android.os.IBinder;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.util.Log;

import androidx.annotation.Nullable;
import androidx.core.app.NotificationCompat;
import androidx.core.app.NotificationManagerCompat;
import androidx.core.app.ServiceCompat;
import androidx.core.content.ContextCompat;

import com.google.firebase.database.ChildEventListener;
import com.google.firebase.database.DataSnapshot;
import com.google.firebase.database.DatabaseError;
import com.google.firebase.database.DatabaseReference;
import com.google.firebase.database.FirebaseDatabase;
import com.google.firebase.database.ValueEventListener;

import java.text.DateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

public class PulseGridistenerService extends Service {

    private static final String TAG = "PulseGridistenerService";

    private static final String FOREGROUND_CHANNEL_ID = "critical_listener_channel";
    private static final String ALERT_CHANNEL_ID = "critical_alerts_channel_v1";
    private static final int FOREGROUND_NOTIFICATION_ID = 999;

    private static final String PREFS_NAME = "UserPrefs";
    private static final String PREF_KEY_PROCESSED = "processed_notifications_set";

    private DatabaseReference notificationsRef;
    private ChildEventListener childListener;
    private ValueEventListener tokenListener;

    @Override
    public void onCreate() {
        super.onCreate();

        SharedPreferences prefs = getSharedPreferences(PREFS_NAME, MODE_PRIVATE);
        if (!"Doctor".equals(prefs.getString("role", "")) || prefs.getString("userId", "").isEmpty()) {
            stopSelf();
            return;
        }

        createNotificationChannels();

        ServiceCompat.startForeground(
                this,
                FOREGROUND_NOTIFICATION_ID,
                createForegroundNotification(),
                Build.VERSION.SDK_INT >= 34
                        ? ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
                        : 0
        );

        startListening();
    }

    private void startListening() {
        SharedPreferences prefs = getSharedPreferences(PREFS_NAME, MODE_PRIVATE);

        if (!"Doctor".equals(prefs.getString("role", ""))) {
            stopSelf();
            return;
        }

        String doctorId = prefs.getString("userId", "");
        if (doctorId.isEmpty()) {
            stopSelf();
            return;
        }

        notificationsRef = FirebaseDatabase.getInstance()
                .getReference("criticalNotifications")
                .child(doctorId);

        Set<String> processed =
                new HashSet<>(prefs.getStringSet(PREF_KEY_PROCESSED, new HashSet<>()));

        childListener = new ChildEventListener() {
            @Override
            public void onChildAdded(DataSnapshot snapshot, @Nullable String prev) {
                handleSnapshot(snapshot, processed);
            }

            @Override
            public void onChildChanged(DataSnapshot snapshot, @Nullable String prev) {
                handleSnapshot(snapshot, processed);
            }

            @Override
            public void onChildRemoved(DataSnapshot snapshot) {
                showResolvedNotification();
            }

            @Override public void onChildMoved(DataSnapshot s, @Nullable String p) {}
            @Override public void onCancelled(DatabaseError e) {
                Log.e(TAG, "Listener cancelled", e.toException());
            }
        };

        notificationsRef.addChildEventListener(childListener);
    }

    private void handleSnapshot(DataSnapshot snapshot, Set<String> processed) {
        String key = snapshot.getKey();
        if (key == null || processed.contains(key)) return;

        Boolean resolved = snapshot.child("isResolved").getValue(Boolean.class);
        if (Boolean.TRUE.equals(resolved)) {
            markProcessed(processed, key);
            return;
        }

        List<CriticalNotification> alerts = extractAlerts(snapshot);
        if (alerts.isEmpty()) return;

        markProcessed(processed, key);
        showAlertNotification(alerts);
        vibrate();
    }

    private void markProcessed(Set<String> processed, String key) {
        processed.add(key);
        getSharedPreferences(PREFS_NAME, MODE_PRIVATE)
                .edit()
                .putStringSet(PREF_KEY_PROCESSED, new HashSet<>(processed))
                .apply();
    }

    private List<CriticalNotification> extractAlerts(DataSnapshot snap) {
        List<CriticalNotification> list = new ArrayList<>();

        String patientId = snap.child("patientId").getValue(String.class);
        String patientName = snap.child("patientName").getValue(String.class);

        Long ts = parseTimestamp(snap.child("timestamp").getValue());
        String time = ts != null
                ? DateFormat.getDateTimeInstance().format(new Date(ts))
                : "Unknown time";

        for (DataSnapshot r : snap.child("criticalResults").getChildren()) {
            String test = r.child("testName").getValue(String.class);
            String value = r.child("value").getValue(String.class);
            String msg = r.child("alertMessage").getValue(String.class);
            String category = r.child("category").getValue(String.class);

            if (patientId == null || patientName == null ||
                    test == null || value == null || msg == null) continue;

            String text = String.format(
                    Locale.getDefault(),
                    "Patient: %s (ID: %s)\n%s\n%s: %s\n%s\nTime: %s",
                    patientName,
                    patientId,
                    category,
                    test,
                    value,
                    msg,
                    time
            );

            list.add(new CriticalNotification(text));
        }

        return list;
    }

    private static Long parseTimestamp(Object raw) {
        if (raw == null) return null;
        if (raw instanceof Number) return ((Number) raw).longValue();
        if (raw instanceof String) {
            try {
                return Long.parseLong((String) raw);
            } catch (NumberFormatException ignored) {}
        }
        return null;
    }

    private void showAlertNotification(List<CriticalNotification> alerts) {
        Intent intent = new Intent(this, DoctorActivity.class);
        intent.putExtra("navigateTo", R.id.nav_alerts);
        intent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);

        PendingIntent pi = PendingIntent.getActivity(
                this, 0, intent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE
        );

        StringBuilder big = new StringBuilder();
        for (int i = 0; i < Math.min(5, alerts.size()); i++) {
            big.append("• ").append(alerts.get(i).message).append("\n\n");
        }

        Notification n = new NotificationCompat.Builder(this, ALERT_CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_bell)
                .setContentTitle("Critical Alert")
                .setContentText(alerts.get(0).message)
                .setStyle(new NotificationCompat.BigTextStyle().bigText(big.toString()))
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setCategory(NotificationCompat.CATEGORY_ALARM)
                .setSound(RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM))
                .setContentIntent(pi)
                .setAutoCancel(true)
                .build();

        if (ContextCompat.checkSelfPermission(this,
                android.Manifest.permission.POST_NOTIFICATIONS)
                == android.content.pm.PackageManager.PERMISSION_GRANTED) {
            NotificationManagerCompat.from(this)
                    .notify((int) System.currentTimeMillis(), n);
        }
    }

    private void showResolvedNotification() {
        showAlertNotification(
                List.of(new CriticalNotification("Critical alert resolved."))
        );
    }

    private void vibrate() {
        Vibrator v = (Vibrator) getSystemService(VIBRATOR_SERVICE);
        if (v == null) return;

        if (Build.VERSION.SDK_INT >= 26) {
            v.vibrate(VibrationEffect.createOneShot(1000, VibrationEffect.DEFAULT_AMPLITUDE));
        } else {
            v.vibrate(1000);
        }
    }

    private Notification createForegroundNotification() {
        return new NotificationCompat.Builder(this, FOREGROUND_CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_bell)
                .setContentTitle("Critical Alerts Active")
                .setContentText("Monitoring patient emergencies")
                .setOngoing(true)
                .setPriority(NotificationCompat.PRIORITY_MIN)
                .build();
    }

    private void createNotificationChannels() {
        if (Build.VERSION.SDK_INT < 26) return;

        NotificationManager nm = getSystemService(NotificationManager.class);

        nm.createNotificationChannel(
                new NotificationChannel(
                        FOREGROUND_CHANNEL_ID,
                        "Critical Listener",
                        NotificationManager.IMPORTANCE_LOW
                )
        );

        nm.createNotificationChannel(
                new NotificationChannel(
                        ALERT_CHANNEL_ID,
                        "Critical Alerts",
                        NotificationManager.IMPORTANCE_HIGH
                )
        );
    }

    @Override public int onStartCommand(Intent i, int f, int id) {
        return START_STICKY;
    }

    @Nullable @Override public IBinder onBind(Intent i) { return null; }

    @Override
    public void onDestroy() {
        if (notificationsRef != null && childListener != null) {
            notificationsRef.removeEventListener(childListener);
        }
        super.onDestroy();
    }

    static class CriticalNotification {
        final String message;
        CriticalNotification(String m) { message = m; }
    }
}
