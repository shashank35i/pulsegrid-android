package com.pulsegrid.app;

import android.app.ActivityManager;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.media.RingtoneManager;
import android.os.Build;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.core.app.NotificationCompat;
import androidx.core.app.NotificationManagerCompat;
import androidx.core.content.ContextCompat;
import androidx.work.Constraints;
import androidx.work.ExistingWorkPolicy;
import androidx.work.NetworkType;
import androidx.work.OneTimeWorkRequest;
import androidx.work.OutOfQuotaPolicy;
import androidx.work.WorkManager;

import com.google.android.gms.tasks.OnFailureListener;
import com.google.firebase.database.FirebaseDatabase;
import com.google.firebase.messaging.FirebaseMessagingService;
import com.google.firebase.messaging.RemoteMessage;

import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

public class CriticalAlertMessagingService extends FirebaseMessagingService {

    private static final String TAG = "CriticalAlertService";
    private static final String CHANNEL_ID = "critical_alerts_channel_v1";
    private static final String PREFS_NAME = "UserPrefs";
    private static final String PREF_KEY_PROCESSED_NOTIFS = "processed_notifications_set";

    @Override
    public void onMessageReceived(@NonNull RemoteMessage remoteMessage) {
        super.onMessageReceived(remoteMessage);

        SharedPreferences prefs =
                getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);

        String role = prefs.getString("role", "");
        if (!"Doctor".equals(role)) {
            Log.w(TAG, "Not a doctor. Ignoring FCM.");
            return;
        }

        if (remoteMessage.getData().isEmpty()) {
            return;
        }

        Map<String, String> data = remoteMessage.getData();
        if (!"critical".equals(data.get("type"))) {
            return;
        }

        String patientId = data.get("patientId");
        String patientName = data.get("patientName");
        String testName = data.get("testName");
        String value = data.get("value");
        String alertMessage = data.get("alertMessage");
        String category = data.get("category");
        String timestamp = data.get("timestamp"); // ✅ CORRECT
        String notifKey = data.get("notifKey");

        if (patientId == null ||
                patientName == null ||
                testName == null ||
                value == null ||
                alertMessage == null ||
                category == null ||
                timestamp == null) {
            Log.w(TAG, "Missing critical payload fields");
            return;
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

        CriticalNotification notif =
                new CriticalNotification(message);

        List<CriticalNotification> notifs =
                Collections.singletonList(notif);

        vibrateDevice();

        if (!isAppInForeground(this)) {
            showSystemNotificationStatic(this, notifs);
        }

        markNotificationProcessed(notifKey);
        updatePatientStatusToCriticalWithRetry(patientId, 1);
        triggerImmediateCriticalCheck();
    }

    /* ===================== Notifications ===================== */

    public static void triggerNotification(
            Context context,
            List<CriticalNotification> notifications
    ) {
        if (context == null || notifications == null || notifications.isEmpty()) {
            return;
        }
        vibrateDeviceStatic(context);
        showSystemNotificationStatic(context, notifications);
    }

    private static void showSystemNotificationStatic(
            Context context,
            List<CriticalNotification> notifications
    ) {
        createNotificationChannel(context);

        String title =
                notifications.size() == 1
                        ? "Critical Alert"
                        : notifications.size() + " Critical Alerts";

        StringBuilder bigText = new StringBuilder();
        for (int i = 0; i < notifications.size() && i < 5; i++) {
            bigText.append("• ")
                    .append(notifications.get(i).getMessage())
                    .append("\n\n");
        }

        if (notifications.size() > 5) {
            bigText.append("And ")
                    .append(notifications.size() - 5)
                    .append(" more…");
        }

        Intent intent = new Intent(context, DoctorActivity.class);
        intent.putExtra("navigateTo", R.id.nav_alerts);
        intent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);

        PendingIntent pendingIntent = PendingIntent.getActivity(
                context,
                (int) System.currentTimeMillis(),
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE
        );

        NotificationCompat.Builder builder =
                new NotificationCompat.Builder(context, CHANNEL_ID)
                        .setSmallIcon(R.drawable.ic_bell)
                        .setContentTitle(title)
                        .setContentText(notifications.get(0).getMessage())
                        .setStyle(new NotificationCompat.BigTextStyle().bigText(bigText.toString()))
                        .setPriority(NotificationCompat.PRIORITY_HIGH)
                        .setCategory(NotificationCompat.CATEGORY_ALARM)
                        .setAutoCancel(true)
                        .setSound(RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM))
                        .setContentIntent(pendingIntent);

        if (ContextCompat.checkSelfPermission(
                context,
                android.Manifest.permission.POST_NOTIFICATIONS
        ) == android.content.pm.PackageManager.PERMISSION_GRANTED) {

            NotificationManagerCompat.from(context)
                    .notify((int) System.currentTimeMillis(), builder.build());
        }
    }

    private static void createNotificationChannel(Context context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            NotificationChannel channel =
                    new NotificationChannel(
                            CHANNEL_ID,
                            "Critical Alerts",
                            NotificationManager.IMPORTANCE_HIGH
                    );

            channel.setDescription("Important patient critical alerts");
            channel.enableVibration(true);

            NotificationManager nm =
                    ContextCompat.getSystemService(context, NotificationManager.class);
            if (nm != null) {
                nm.createNotificationChannel(channel);
            }
        }
    }

    /* ===================== WorkManager ===================== */

    private void triggerImmediateCriticalCheck() {
        Constraints constraints =
                new Constraints.Builder()
                        .setRequiredNetworkType(NetworkType.CONNECTED)
                        .build();

        OneTimeWorkRequest request =
                new OneTimeWorkRequest.Builder(CriticalCheckWorker.class)
                        .setConstraints(constraints)
                        .setExpedited(
                                OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST
                        )
                        .build();

        WorkManager.getInstance(this)
                .enqueueUniqueWork(
                        "immediate_critical",
                        ExistingWorkPolicy.REPLACE,
                        request
                );
    }

    /* ===================== Helpers ===================== */

    public static boolean isAppInForeground(Context context) {
        ActivityManager am =
                (ActivityManager) context.getSystemService(Context.ACTIVITY_SERVICE);

        if (am == null) return false;

        List<ActivityManager.RunningAppProcessInfo> processes =
                am.getRunningAppProcesses();

        if (processes == null) return false;

        for (ActivityManager.RunningAppProcessInfo p : processes) {
            if (p.importance ==
                    ActivityManager.RunningAppProcessInfo.IMPORTANCE_FOREGROUND &&
                    p.processName.equals(context.getPackageName())) {
                return true;
            }
        }
        return false;
    }

    private void markNotificationProcessed(String notifKey) {
        if (notifKey == null) return;

        SharedPreferences prefs =
                getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);

        Set<String> processed =
                new HashSet<>(prefs.getStringSet(
                        PREF_KEY_PROCESSED_NOTIFS,
                        new HashSet<>()
                ));

        processed.add(notifKey);

        prefs.edit()
                .putStringSet(PREF_KEY_PROCESSED_NOTIFS, processed)
                .apply();
    }

    private void updatePatientStatusToCriticalWithRetry(
            final String patientId,
            final int retryCount
    ) {
        if (patientId == null) return;

        SharedPreferences prefs =
                getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);

        String doctorId = prefs.getString("userId", "");
        if (doctorId.isEmpty()) return;

        FirebaseDatabase.getInstance()
                .getReference("patients")
                .child(doctorId)
                .child(patientId)
                .child("status")
                .setValue("Critical")
                .addOnFailureListener(e -> {
                    if (retryCount < 3) {
                        try {
                            Thread.sleep((long) Math.pow(2, retryCount - 1) * 1000);
                        } catch (InterruptedException ex) {
                            Thread.currentThread().interrupt();
                        }
                        updatePatientStatusToCriticalWithRetry(
                                patientId,
                                retryCount + 1
                        );
                    }
                });
    }

    private static void vibrateDeviceStatic(Context context) {
        Vibrator v =
                (Vibrator) context.getSystemService(Context.VIBRATOR_SERVICE);

        if (v == null) return;

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            v.vibrate(
                    VibrationEffect.createOneShot(1000, VibrationEffect.DEFAULT_AMPLITUDE)
            );
        } else {
            v.vibrate(1000);
        }
    }

    private void vibrateDevice() {
        vibrateDeviceStatic(this);
    }

    /* ===================== Model ===================== */

    public static class CriticalNotification {

        private final String message;

        public CriticalNotification(String message) {
            this.message = message;
        }

        public String getMessage() {
            return message;
        }
    }
}
