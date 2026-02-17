package com.pulsegrid.app;

import android.app.Dialog;
import android.content.Context;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.util.Log;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.Switch;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.google.android.material.bottomsheet.BottomSheetDialogFragment;
import com.google.firebase.database.DatabaseReference;
import com.google.firebase.database.FirebaseDatabase;

public class NotificationPreferencesDialogFragment extends BottomSheetDialogFragment {
    private static final String PREFS_NAME = "UserPrefs";
    private static final String TAG = "NotificationPrefsDialog";
    private String userId;

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle savedInstanceState) {
        View view = inflater.inflate(R.layout.dialog_notification_preferences, container, false);

        // Initialize views
        Switch emailSwitch = view.findViewById(R.id.email_notification_switch);
        Switch pushSwitch = view.findViewById(R.id.push_notification_switch);
        Switch smsSwitch = view.findViewById(R.id.sms_notification_switch);
        Button saveButton = view.findViewById(R.id.save_button);
        Button cancelButton = view.findViewById(R.id.cancel_button);

        // Get userId from SharedPreferences
        SharedPreferences prefs = requireContext().getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        userId = prefs.getString("userId", "DOC001");

        // Load current preferences
        emailSwitch.setChecked(prefs.getBoolean("email_notifications", true));
        pushSwitch.setChecked(prefs.getBoolean("push_notifications", true));
        smsSwitch.setChecked(prefs.getBoolean("sms_notifications", false));

        // Handle Save button
        saveButton.setOnClickListener(v -> {
            if (!isAdded() || getContext() == null) {
                Log.w(TAG, "Cannot save preferences: Fragment not attached");
                return;
            }

            boolean emailEnabled = emailSwitch.isChecked();
            boolean pushEnabled = pushSwitch.isChecked();
            boolean smsEnabled = smsSwitch.isChecked();

            // Update Firebase
            DatabaseReference ref = FirebaseDatabase.getInstance().getReference("users/doctors/" + userId + "/notification_preferences");
            ref.child("email").setValue(emailEnabled);
            ref.child("push").setValue(pushEnabled);
            ref.child("sms").setValue(smsEnabled).addOnCompleteListener(task -> {
                if (!isAdded() || getContext() == null) {
                    Log.w(TAG, "Cannot show toast: Fragment not attached");
                    return;
                }
                if (task.isSuccessful()) {
                    // Update SharedPreferences
                    SharedPreferences.Editor editor = prefs.edit();
                    editor.putBoolean("email_notifications", emailEnabled);
                    editor.putBoolean("push_notifications", pushEnabled);
                    editor.putBoolean("sms_notifications", smsEnabled);
                    editor.apply();
                    Toast.makeText(getContext(), "Notification preferences updated", Toast.LENGTH_SHORT).show();
                    dismiss();
                } else {
                    Toast.makeText(getContext(), "Failed to update preferences", Toast.LENGTH_SHORT).show();
                }
            });
        });

        // Handle Cancel button
        cancelButton.setOnClickListener(v -> dismiss());

        return view;
    }
    @NonNull
    @Override
    public Dialog onCreateDialog(@Nullable Bundle savedInstanceState) {
        BottomSheetDialog dialog = (BottomSheetDialog) super.onCreateDialog(savedInstanceState);
        dialog.setOnShowListener(dialogInterface -> {
            BottomSheetDialog d = (BottomSheetDialog) dialogInterface;
            FrameLayout bottomSheet = d.findViewById(com.google.android.material.R.id.design_bottom_sheet);
            if (bottomSheet != null) {
                // Make the container transparent so your layout drawable is visible
                bottomSheet.setBackgroundResource(android.R.color.transparent);
                // Optionally disable clipping if you need shadows/outlines to show
                bottomSheet.setClipToPadding(false);
            }
        });
        return dialog;
    }

}
