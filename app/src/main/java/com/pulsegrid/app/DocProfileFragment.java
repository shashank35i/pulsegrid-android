package com.pulsegrid.app;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.os.Bundle;
import android.util.Log;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.Animation;
import android.view.animation.AnimationSet;
import android.view.animation.ScaleAnimation;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AlertDialog;
import androidx.fragment.app.DialogFragment;
import androidx.fragment.app.Fragment;

import com.google.android.material.textfield.TextInputEditText;
import com.google.android.material.textfield.TextInputLayout;
import com.google.firebase.database.DataSnapshot;
import com.google.firebase.database.DatabaseError;
import com.google.firebase.database.DatabaseReference;
import com.google.firebase.database.FirebaseDatabase;
import com.google.firebase.database.ValueEventListener;

public class DocProfileFragment extends Fragment {
    private static final String PREFS_NAME = "UserPrefs";
    private static final String TAG = "DocProfileFragment";
    private static final int ANIMATION_DURATION = 100;

    private TextView nameText, departmentText, idText, emailText, phoneText, locationText;
    private ImageView profileImageView;
    private String userId;

    @Override
    public View onCreateView(LayoutInflater inflater, ViewGroup container, Bundle savedInstanceState) {
        View view = inflater.inflate(R.layout.fragment_doc_profile, container, false);

        // Initialize views
        profileImageView = view.findViewById(R.id.profile_image);
        nameText = view.findViewById(R.id.name_text);
        departmentText = view.findViewById(R.id.department_text);
        idText = view.findViewById(R.id.id_text);
        emailText = view.findViewById(R.id.email_text);
        phoneText = view.findViewById(R.id.phone_text);
        locationText = view.findViewById(R.id.location_text);
        LinearLayout logoutLayout = view.findViewById(R.id.logout_layout);
        LinearLayout editProfileLayout = view.findViewById(R.id.edit_profile_layout);
        LinearLayout changePasswordLayout = view.findViewById(R.id.change_password_layout);

        // Get SharedPreferences
        SharedPreferences prefs = requireContext().getSharedPreferences(PREFS_NAME, requireContext().MODE_PRIVATE);
        userId = prefs.getString("userId", null);

        if (userId != null && !userId.isEmpty()) {
            // Try to load from SharedPreferences first
            String name = prefs.getString("name", "Dr. Unknown");
            String department = prefs.getString("department", "N/A");
            String email = prefs.getString("email", "N/A");
            String phone = prefs.getString("phone", "N/A");
            String location = prefs.getString("location", "N/A");
            String profileImage = prefs.getString("profileImage", null);

            // Check if SharedPreferences has valid data
            if (!name.equals("Dr. Unknown") || !department.equals("N/A")) {
                populateProfileData(name, department, userId, email, phone, location, profileImage);
            } else {
                // Fetch from Firebase if SharedPreferences is empty or has default values
                fetchFromFirebase(userId);
            }
        } else {
            // No userId, fall back to Firebase with default DOC001
            userId = "DOC001";
            fetchFromFirebase(userId);
        }

        // Handle logout
        if (logoutLayout != null) {
            logoutLayout.setOnClickListener(v -> {
                applyClickAnimation(v);
                prefs.edit().clear().apply();
                startActivity(new Intent(requireContext(), LoginActivity.class));
                requireActivity().finish();
            });
        } else {
            Log.e(TAG, "Cannot set OnClickListener: logoutLayout is null");
        }

        // Handle edit profile
        if (editProfileLayout != null) {
            editProfileLayout.setOnClickListener(v -> {
                applyClickAnimation(v);
                showEditProfileDialog();
            });
        } else {
            Log.e(TAG, "Cannot set OnClickListener: editProfileLayout is null");
        }
// Handle notification preferences
        LinearLayout notificationPreferencesLayout = view.findViewById(R.id.notification_preferences_layout);
        if (notificationPreferencesLayout != null) {
            notificationPreferencesLayout.setOnClickListener(v -> {
                applyClickAnimation(v);
                showNotificationPreferencesDialog();
            });
        } else {
            Log.e(TAG, "Cannot set OnClickListener: notificationPreferencesLayout is null");
        }
        // Handle change password
        if (changePasswordLayout != null) {
            changePasswordLayout.setOnClickListener(v -> {
                applyClickAnimation(v);
                showChangePasswordDialog();
            });
        } else {
            Log.e(TAG, "Cannot set OnClickListener: changePasswordLayout is null");
        }

        return view;
    }
    private void showNotificationPreferencesDialog() {
        if (!isAdded() || getContext() == null || userId == null) {
            Log.w(TAG, "Cannot show dialog: Fragment not attached or user not logged in");
            return;
        }
        NotificationPreferencesDialogFragment dialog = new NotificationPreferencesDialogFragment();
        dialog.show(getParentFragmentManager(), "NotificationPreferencesDialog");
    }
    private void fetchFromFirebase(String userId) {
        DatabaseReference ref = FirebaseDatabase.getInstance().getReference("users/doctors/" + userId);
        SharedPreferences prefs = requireContext().getSharedPreferences(PREFS_NAME, requireContext().MODE_PRIVATE);
        SharedPreferences.Editor editor = prefs.edit();

        ref.addListenerForSingleValueEvent(new ValueEventListener() {
            @Override
            public void onDataChange(@NonNull DataSnapshot snapshot) {
                if (snapshot.exists()) {
                    String name = snapshot.child("name").getValue(String.class);
                    String department = snapshot.child("department").getValue(String.class);
                    String email = snapshot.child("email").getValue(String.class);
                    String phone = snapshot.child("phone").getValue(String.class);
                    String location = snapshot.child("location").getValue(String.class);
                    String profileImage = snapshot.child("profileImage").getValue(String.class);

                    // Save to SharedPreferences
                    editor.putString("name", name != null ? name : "Dr. Unknown");
                    editor.putString("department", department != null ? department : "N/A");
                    editor.putString("userId", userId);
                    editor.putString("email", email != null ? email : "N/A");
                    editor.putString("phone", phone != null ? phone : "N/A");
                    editor.putString("location", location != null ? location : "N/A");
                    editor.putString("profileImage", profileImage);
                    editor.apply();

                    // Populate UI
                    populateProfileData(name, department, userId, email, phone, location, profileImage);
                } else {
                    Log.w(TAG, "Firebase data not found for userId: " + userId);
                    populateProfileData("Dr. Unknown", "N/A", userId, "N/A", "N/A", "N/A", null);
                }
            }

            @Override
            public void onCancelled(@NonNull DatabaseError error) {
                Log.e(TAG, "Firebase fetch cancelled: " + error.getMessage());
                populateProfileData("Dr. Unknown", "N/A", userId, "N/A", "N/A", "N/A", null);
            }
        });
    }

    private void populateProfileData(String name, String department, String userId, String email, String phone,
                                     String location, String profileImage) {
        if (profileImage != null) {
            int resId = getResources().getIdentifier(profileImage, "drawable", requireContext().getPackageName());
            if (resId != 0) {
                profileImageView.setImageResource(resId);
            }
        }
        nameText.setText(name != null ? name : "Dr. Unknown");
        departmentText.setText(department != null ? department : "N/A");
        idText.setText("ID: " + (userId != null ? userId : "N/A"));
        emailText.setText(email != null ? email : "N/A");
        phoneText.setText(phone != null ? phone : "N/A");
        locationText.setText(location != null ? location : "N/A");
    }

    private void applyClickAnimation(View view) {
        AnimationSet animationSet = new AnimationSet(true);
        ScaleAnimation scaleDown = new ScaleAnimation(1f, 0.9f, 1f, 0.9f,
                Animation.RELATIVE_TO_SELF, 0.5f, Animation.RELATIVE_TO_SELF, 0.5f);
        scaleDown.setDuration(ANIMATION_DURATION);
        ScaleAnimation scaleUp = new ScaleAnimation(0.9f, 1f, 0.9f, 1f,
                Animation.RELATIVE_TO_SELF, 0.5f, Animation.RELATIVE_TO_SELF, 0.5f);
        scaleUp.setDuration(ANIMATION_DURATION);
        scaleUp.setStartOffset(ANIMATION_DURATION);
        animationSet.addAnimation(scaleDown);
        animationSet.addAnimation(scaleUp);
        view.startAnimation(animationSet);
    }

    private void showEditProfileDialog() {
        if (!isAdded() || getContext() == null || userId == null) {
            Log.w(TAG, "Cannot show dialog: Fragment not attached or user not logged in");
            return;
        }

        AlertDialog.Builder builder = new AlertDialog.Builder(getContext());
        View dialogView = LayoutInflater.from(getContext()).inflate(R.layout.dialog_doc_editprofile, null);
        builder.setView(dialogView);

        AlertDialog dialog = builder.create();
        dialog.getWindow().setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));

        // Initialize dialog views
        TextInputEditText nameEdit = dialogView.findViewById(R.id.edit_name);
        TextInputEditText departmentEdit = dialogView.findViewById(R.id.edit_department);
        TextInputEditText emailEdit = dialogView.findViewById(R.id.edit_email);
        TextInputEditText phoneEdit = dialogView.findViewById(R.id.edit_phone);
        TextInputEditText locationEdit = dialogView.findViewById(R.id.edit_location);
        TextInputLayout tilName = dialogView.findViewById(R.id.til_name);
        TextInputLayout tilDepartment = dialogView.findViewById(R.id.til_department);
        TextInputLayout tilEmail = dialogView.findViewById(R.id.til_email);
        Button saveButton = dialogView.findViewById(R.id.save_button);
        Button cancelButton = dialogView.findViewById(R.id.cancel_button);

        // Pre-fill with current data
        SharedPreferences prefs = getContext().getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        nameEdit.setText(prefs.getString("name", ""));
        departmentEdit.setText(prefs.getString("department", ""));
        emailEdit.setText(prefs.getString("email", ""));
        phoneEdit.setText(prefs.getString("phone", ""));
        locationEdit.setText(prefs.getString("location", ""));

        saveButton.setOnClickListener(v -> {
            if (!isAdded() || getContext() == null) {
                Log.w(TAG, "Cannot save profile: Fragment not attached");
                return;
            }
            applyClickAnimation(v);
            String newName = nameEdit.getText().toString().trim();
            String newDepartment = departmentEdit.getText().toString().trim();
            String newEmail = emailEdit.getText().toString().trim();
            String newPhone = phoneEdit.getText().toString().trim();
            String newLocation = locationEdit.getText().toString().trim();

            // Validation
            boolean isValid = true;
            if (newName.isEmpty()) {
                tilName.setError("Name cannot be empty");
                isValid = false;
            } else {
                tilName.setError(null);
            }
            if (newDepartment.isEmpty()) {
                tilDepartment.setError("Department cannot be empty");
                isValid = false;
            } else {
                tilDepartment.setError(null);
            }
            if (newEmail.isEmpty() || !android.util.Patterns.EMAIL_ADDRESS.matcher(newEmail).matches()) {
                tilEmail.setError("Enter a valid email");
                isValid = false;
            } else {
                tilEmail.setError(null);
            }

            if (isValid) {
                DatabaseReference ref = FirebaseDatabase.getInstance().getReference("users/doctors/" + userId);
                ref.child("name").setValue(newName);
                ref.child("department").setValue(newDepartment);
                ref.child("email").setValue(newEmail);
                ref.child("phone").setValue(newPhone);
                ref.child("location").setValue(newLocation).addOnCompleteListener(task -> {
                    if (!isAdded() || getContext() == null) {
                        Log.w(TAG, "Cannot update UI: Fragment not attached");
                        return;
                    }
                    if (task.isSuccessful()) {
                        SharedPreferences.Editor editor = prefs.edit();
                        editor.putString("name", newName);
                        editor.putString("department", newDepartment);
                        editor.putString("email", newEmail);
                        editor.putString("phone", newPhone);
                        editor.putString("location", newLocation);
                        editor.apply();
                        fetchFromFirebase(userId); // Refresh UI
                        Toast.makeText(getContext(), "Profile updated", Toast.LENGTH_SHORT).show();
                        dialog.dismiss();
                    } else {
                        Toast.makeText(getContext(), "Failed to update profile", Toast.LENGTH_SHORT).show();
                    }
                });
            }
        });

        cancelButton.setOnClickListener(v -> {
            if (!isAdded() || getContext() == null) {
                Log.w(TAG, "Cannot dismiss dialog: Fragment not attached");
                return;
            }
            applyClickAnimation(v);
            dialog.dismiss();
        });

        dialog.show();
        // Set dialog size
        dialog.getWindow().setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
    }

    private void showChangePasswordDialog() {
        if (!isAdded() || getContext() == null || userId == null) {
            Log.w(TAG, "Cannot show dialog: Fragment not attached or user not logged in");
            return;
        }

        AlertDialog.Builder builder = new AlertDialog.Builder(getContext());
        View dialogView = LayoutInflater.from(getContext()).inflate(R.layout.dialog_doc_changepassword, null);
        builder.setView(dialogView);

        AlertDialog dialog = builder.create();
        dialog.getWindow().setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));

        // Initialize dialog views
        TextInputEditText oldPasswordEdit = dialogView.findViewById(R.id.edit_old_password);
        TextInputEditText newPasswordEdit = dialogView.findViewById(R.id.edit_new_password);
        TextInputEditText confirmPasswordEdit = dialogView.findViewById(R.id.edit_confirm_password);
        TextInputLayout tilOld = dialogView.findViewById(R.id.til_old);
        TextInputLayout tilNew = dialogView.findViewById(R.id.til_new);
        TextInputLayout tilConfirm = dialogView.findViewById(R.id.til_confirm);
        Button saveButton = dialogView.findViewById(R.id.save_button);
        Button cancelButton = dialogView.findViewById(R.id.cancel_button);

        saveButton.setOnClickListener(v -> {
            if (!isAdded() || getContext() == null) {
                Log.w(TAG, "Cannot save password: Fragment not attached");
                return;
            }
            applyClickAnimation(v);
            String oldPass = oldPasswordEdit.getText().toString().trim();
            String newPass = newPasswordEdit.getText().toString().trim();
            String confirmPass = confirmPasswordEdit.getText().toString().trim();

            // Validation
            boolean isValid = true;
            if (oldPass.isEmpty()) {
                tilOld.setError("Old password cannot be empty");
                isValid = false;
            } else {
                tilOld.setError(null);
            }
            if (newPass.isEmpty() || newPass.length() < 8) {
                tilNew.setError("New password must be at least 8 characters");
                isValid = false;
            } else {
                tilNew.setError(null);
            }
            if (!newPass.equals(confirmPass)) {
                tilConfirm.setError("Passwords do not match");
                isValid = false;
            } else {
                tilConfirm.setError(null);
            }

            if (isValid) {
                DatabaseReference ref = FirebaseDatabase.getInstance().getReference("users/doctors/" + userId);
                ref.child("password").addListenerForSingleValueEvent(new ValueEventListener() {
                    @Override
                    public void onDataChange(@NonNull DataSnapshot snapshot) {
                        if (!isAdded() || getContext() == null) {
                            Log.w(TAG, "Cannot update password: Fragment not attached");
                            return;
                        }
                        String currentPass = snapshot.getValue(String.class);
                        if (currentPass != null && currentPass.equals(oldPass)) {
                            ref.child("password").setValue(newPass).addOnCompleteListener(task -> {
                                if (!isAdded() || getContext() == null) {
                                    Log.w(TAG, "Cannot show toast: Fragment not attached");
                                    return;
                                }
                                if (task.isSuccessful()) {
                                    Toast.makeText(getContext(), "Password updated", Toast.LENGTH_SHORT).show();
                                    dialog.dismiss();
                                } else {
                                    Toast.makeText(getContext(), "Failed to update password", Toast.LENGTH_SHORT).show();
                                }
                            });
                        } else {
                            tilOld.setError("Incorrect old password");
                        }
                    }

                    @Override
                    public void onCancelled(@NonNull DatabaseError error) {
                        if (!isAdded() || getContext() == null) {
                            Log.w(TAG, "Cannot show error: Fragment not attached");
                            return;
                        }
                        Toast.makeText(getContext(), "Error: " + error.getMessage(), Toast.LENGTH_SHORT).show();
                    }
                });
            }
        });

        cancelButton.setOnClickListener(v -> {
            if (!isAdded() || getContext() == null) {
                Log.w(TAG, "Cannot dismiss dialog: Fragment not attached");
                return;
            }
            applyClickAnimation(v);
            dialog.dismiss();
        });

        dialog.show();
        // Set dialog size
        dialog.getWindow().setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
    }



    public static class EditProfileDialogFragment extends DialogFragment {
        private ProfileUpdateListener listener;

        public void setProfileUpdateListener(ProfileUpdateListener listener) {
            this.listener = listener;
        }

        @Override
        public View onCreateView(LayoutInflater inflater, ViewGroup container, Bundle savedInstanceState) {
            View view = inflater.inflate(R.layout.dialog_doc_editprofile, container, false);

            TextInputEditText editName = view.findViewById(R.id.edit_name);
            TextInputEditText editDepartment = view.findViewById(R.id.edit_department);
            TextInputEditText editShift = view.findViewById(R.id.edit_shift);
            TextInputEditText editSupervisor = view.findViewById(R.id.edit_supervisor);
            TextInputLayout tilName = view.findViewById(R.id.til_name);
            TextInputLayout tilDepartment = view.findViewById(R.id.til_department);

            // Load current profile data
            SharedPreferences prefs = requireContext().getSharedPreferences(PREFS_NAME, requireContext().MODE_PRIVATE);
            String userId = prefs.getString("userId", "DOC001");
            editName.setText(prefs.getString("name", ""));
            editDepartment.setText(prefs.getString("department", ""));
            editShift.setText(prefs.getString("shift", ""));
            editSupervisor.setText(prefs.getString("supervisor", ""));

            // Handle Save button
            view.findViewById(R.id.save_button).setOnClickListener(v -> {
                String name = editName.getText().toString().trim();
                String department = editDepartment.getText().toString().trim();
                String shift = editShift.getText().toString().trim();
                String supervisor = editSupervisor.getText().toString().trim();

                // Basic validation
                boolean isValid = true;
                if (name.isEmpty()) {
                    tilName.setError("Name cannot be empty");
                    isValid = false;
                } else {
                    tilName.setError(null);
                }
                if (department.isEmpty()) {
                    tilDepartment.setError("Department cannot be empty");
                    isValid = false;
                } else {
                    tilDepartment.setError(null);
                }

                if (isValid) {
                    // Update Firebase
                    DatabaseReference ref = FirebaseDatabase.getInstance().getReference("users/doctors/" + userId);
                    ref.child("name").setValue(name);
                    ref.child("department").setValue(department);
                    ref.child("shift").setValue(shift);
                    ref.child("supervisor").setValue(supervisor).addOnCompleteListener(task -> {
                        if (task.isSuccessful()) {
                            // Update SharedPreferences
                            SharedPreferences.Editor editor = prefs.edit();
                            editor.putString("name", name);
                            editor.putString("department", department);
                            editor.putString("shift", shift);
                            editor.putString("supervisor", supervisor);
                            editor.apply();
                            Toast.makeText(requireContext(), "Profile updated successfully", Toast.LENGTH_SHORT).show();
                            if (listener != null) {
                                listener.onProfileUpdated();
                            }
                            dismiss();
                        } else {
                            Toast.makeText(requireContext(), "Failed to update profile", Toast.LENGTH_SHORT).show();
                        }
                    });
                }
            });

            // Handle Cancel button
            view.findViewById(R.id.cancel_button).setOnClickListener(v -> dismiss());

            return view;
        }
    }

    public static class ChangePasswordDialogFragment extends DialogFragment {
        @Override
        public View onCreateView(LayoutInflater inflater, ViewGroup container, Bundle savedInstanceState) {
            View view = inflater.inflate(R.layout.dialog_doc_changepassword, container, false);

            TextInputEditText editOldPassword = view.findViewById(R.id.edit_old_password);
            TextInputEditText editNewPassword = view.findViewById(R.id.edit_new_password);
            TextInputEditText editConfirmPassword = view.findViewById(R.id.edit_confirm_password);
            TextInputLayout tilOld = view.findViewById(R.id.til_old);
            TextInputLayout tilNew = view.findViewById(R.id.til_new);
            TextInputLayout tilConfirm = view.findViewById(R.id.til_confirm);

            // Handle Save button
            view.findViewById(R.id.save_button).setOnClickListener(v -> {
                String oldPassword = editOldPassword.getText().toString().trim();
                String newPassword = editNewPassword.getText().toString().trim();
                String confirmPassword = editConfirmPassword.getText().toString().trim();

                // Validation
                boolean isValid = true;
                if (oldPassword.isEmpty()) {
                    tilOld.setError("Old password cannot be empty");
                    isValid = false;
                } else {
                    tilOld.setError(null);
                }
                if (newPassword.isEmpty() || newPassword.length() < 8) {
                    tilNew.setError("New password must be at least 8 characters");
                    isValid = false;
                } else {
                    tilNew.setError(null);
                }
                if (!newPassword.equals(confirmPassword)) {
                    tilConfirm.setError("Passwords do not match");
                    isValid = false;
                } else {
                    tilConfirm.setError(null);
                }

                if (isValid) {
                    // Verify old password with Firebase
                    SharedPreferences prefs = requireContext().getSharedPreferences(PREFS_NAME, requireContext().MODE_PRIVATE);
                    String userId = prefs.getString("userId", "DOC001");
                    DatabaseReference ref = FirebaseDatabase.getInstance().getReference("users/doctors/" + userId);
                    ref.child("password").addListenerForSingleValueEvent(new ValueEventListener() {
                        @Override
                        public void onDataChange(@NonNull DataSnapshot snapshot) {
                            String storedPassword = snapshot.getValue(String.class);
                            if (storedPassword != null && storedPassword.equals(oldPassword)) {
                                // Update password in Firebase
                                ref.child("password").setValue(newPassword).addOnCompleteListener(task -> {
                                    if (task.isSuccessful()) {
                                        Toast.makeText(requireContext(), "Password updated successfully", Toast.LENGTH_SHORT).show();
                                        dismiss();
                                    } else {
                                        Toast.makeText(requireContext(), "Failed to update password", Toast.LENGTH_SHORT).show();
                                    }
                                });
                            } else {
                                tilOld.setError("Incorrect old password");
                            }
                        }

                        @Override
                        public void onCancelled(@NonNull DatabaseError error) {
                            Log.e(TAG, "Firebase password check cancelled: " + error.getMessage());
                            Toast.makeText(requireContext(), "Error checking password", Toast.LENGTH_SHORT).show();
                        }
                    });
                }
            });

            // Handle Cancel button
            view.findViewById(R.id.cancel_button).setOnClickListener(v -> dismiss());

            return view;
        }
    }

    public interface ProfileUpdateListener {
        void onProfileUpdated();
    }
}
