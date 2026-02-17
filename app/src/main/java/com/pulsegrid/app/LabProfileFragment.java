package com.pulsegrid.app;

import android.app.AlertDialog;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.util.TypedValue;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.AlphaAnimation;
import android.view.animation.Animation;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.fragment.app.Fragment;

import com.google.firebase.database.DataSnapshot;
import com.google.firebase.database.DatabaseError;
import com.google.firebase.database.DatabaseReference;
import com.google.firebase.database.FirebaseDatabase;
import com.google.firebase.database.ValueEventListener;

/**
 * LabProfileFragment — revised:
 * - safe Firebase listener attachment/detachment (no UI work when not attached)
 * - immediate cached display from SharedPreferences
 * - robust caching on every update
 * - simple built-in shimmer-like preloader (no external dependency required)
 *
 * Drop this file in to replace your existing LabProfileFragment.java
 */
public class LabProfileFragment extends Fragment {
    private static final String PREFS = "UserPrefs";
    private static final String TAG = "LabProfileFragment";

    // Firebase
    private DatabaseReference dbRef;
    private ValueEventListener profileListener;

    // Shared prefs & user id
    private SharedPreferences sharedPreferences;
    private String userId;

    // Views (fragment UI)
    private ImageView profileImageView;
    private TextView nameText, departmentText, idText, shiftText, supervisorText;
    private LinearLayout editProfileLayout, changePasswordLayout, logoutLayout;

    // Simple shimmer skeleton container + animation
    private LinearLayout shimmerContainer;
    private Animation shimmerAnimation;
    private boolean shimmerShowing = false;

    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, ViewGroup container, Bundle savedInstanceState) {
        View view = inflater.inflate(R.layout.fragment_labtech_profile, container, false);

        // find views (IDs unchanged)
        profileImageView = view.findViewById(R.id.profile_image);
        nameText = view.findViewById(R.id.name_text);
        departmentText = view.findViewById(R.id.department_text);
        idText = view.findViewById(R.id.id_text);
        shiftText = view.findViewById(R.id.shift_text);
        supervisorText = view.findViewById(R.id.supervisor_text);

        editProfileLayout = view.findViewById(R.id.edit_profile_layout);
        changePasswordLayout = view.findViewById(R.id.change_password_layout);
        logoutLayout = view.findViewById(R.id.logout_layout);

        // shimmer container (we create it programmatically and attach/detach when needed)
        shimmerContainer = new LinearLayout(requireContext());
        shimmerContainer.setOrientation(LinearLayout.VERTICAL);
        shimmerContainer.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ));
        // small padding so placeholders align visually
        int pad = dpToPx(12);
        shimmerContainer.setPadding(pad, pad, pad, pad);

        sharedPreferences = requireActivity().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        userId = sharedPreferences.getString("userId", null);

        if (userId == null) {
            Toast.makeText(getContext(), "User not logged in", Toast.LENGTH_SHORT).show();
            startActivity(new Intent(getActivity(), LoginActivity.class));
            if (getActivity() != null) getActivity().finish();
            return view;
        }

        // Build DB ref
        dbRef = FirebaseDatabase.getInstance().getReference("users/labtechs/" + userId);

        // show cached data immediately if available (fast UI)
        loadFromCache();

        // click listeners
        editProfileLayout.setOnClickListener(v -> showEditProfileDialog());
        changePasswordLayout.setOnClickListener(v -> showChangePasswordDialog());
        logoutLayout.setOnClickListener(v -> {
            sharedPreferences.edit().clear().apply();
            startActivity(new Intent(getActivity(), LoginActivity.class));
            if (getActivity() != null) getActivity().finish();
        });

        return view;
    }

    @Override
    public void onStart() {
        super.onStart();
        // attach listener for live updates — safe attach handled inside method
        attachProfileListener();
    }

    @Override
    public void onStop() {
        super.onStop();
        // detach listener to avoid callbacks when fragment not attached
        detachProfileListener();
        // ensure shimmer is stopped/removed
        stopShimmer();
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        // extra defensive cleanup
        detachProfileListener();
        stopShimmer();
    }

    // --------- Cache loading & UI update helpers ---------

    private void loadFromCache() {
        String name = sharedPreferences.getString("cached_name", null);
        if (name != null) {
            // We have cached values — display them immediately
            String department = sharedPreferences.getString("cached_department", "N/A");
            String shift = sharedPreferences.getString("cached_shift", "N/A");
            String supervisor = sharedPreferences.getString("cached_supervisor", "N/A");
            String profileImage = sharedPreferences.getString("cached_profileImage", "ic_profile");
            safeSetProfileViews(name, department, shift, supervisor, profileImage);
        } else {
            // no cache -> show shimmer while first load
            startShimmer();
        }
    }

    /**
     * Very defensive UI update method — only touches views if fragment is still added.
     */
    private void safeSetProfileViews(String name, String department, String shift, String supervisor, String profileImage) {
        if (!isAdded() || getView() == null) return; // fragment not attached — skip

        try {
            // set image resource by name (if user stores a resource name). fallback to drawable id.
            int resId = getResources().getIdentifier(profileImage, "drawable", requireContext().getPackageName());
            profileImageView.setImageResource(resId != 0 ? resId : R.drawable.ic_profile);
        } catch (Exception e) {
            // in case requireContext() threw (shouldn't if isAdded() true) or resource missing
            try { profileImageView.setImageResource(R.drawable.ic_profile); } catch (Exception ignored) {}
        }

        try {
            nameText.setText(name != null ? name : "Unknown");
            departmentText.setText(department != null ? department : "N/A");
            idText.setText("ID: " + (userId != null ? userId : "N/A"));
            shiftText.setText("Shift: " + (shift != null ? shift : "N/A"));
            supervisorText.setText("Supervisor: " + (supervisor != null ? supervisor : "N/A"));
        } catch (Exception ignored) { /* defensive: avoid crashes if views unexpectedly null */ }

        // Stop shimmer once real UI shown
        stopShimmer();
    }

    // --------- Firebase listener lifecycle ---------

    private void attachProfileListener() {
        if (dbRef == null) return;

        // avoid adding more than once
        if (profileListener != null) return;

        // If we don't have cache, keep showing shimmer until first real value arrives.
        // If we have cache, we'll briefly show cached data and still attach live listener to update.

        profileListener = new ValueEventListener() {
            @Override
            public void onDataChange(@NonNull DataSnapshot snapshot) {
                // parse & cache even if fragment not attached (so next open is fast)
                String name = snapshot.child("name").getValue(String.class);
                String department = snapshot.child("department").getValue(String.class);
                String shift = snapshot.child("shift").getValue(String.class);
                String supervisor = snapshot.child("supervisor").getValue(String.class);
                String profileImage = snapshot.child("profileImage").getValue(String.class);

                // Persist into SharedPreferences (always keep latest)
                SharedPreferences.Editor editor = sharedPreferences.edit();
                editor.putString("cached_name", name != null ? name : "Unknown");
                editor.putString("cached_department", department != null ? department : "N/A");
                editor.putString("cached_shift", shift != null ? shift : "N/A");
                editor.putString("cached_supervisor", supervisor != null ? supervisor : "N/A");
                editor.putString("cached_profileImage", profileImage != null ? profileImage : "ic_profile");
                editor.apply();

                // Only update views if fragment is currently attached
                if (!isAdded() || getView() == null) {
                    // fragment detached — skip UI update (cache is saved)
                    return;
                }

                // run UI update on main thread (Firebase callbacks are on main thread but we keep defensive approach)
                if (getActivity() != null) {
                    getActivity().runOnUiThread(() -> safeSetProfileViews(
                            name != null ? name : "Unknown",
                            department != null ? department : "N/A",
                            shift != null ? shift : "N/A",
                            supervisor != null ? supervisor : "N/A",
                            profileImage != null ? profileImage : "ic_profile"
                    ));
                }
            }

            @Override
            public void onCancelled(@NonNull DatabaseError error) {
                // don't toast if fragment not attached
                if (!isAdded()) return;
                if (getActivity() != null) {
                    getActivity().runOnUiThread(() ->
                            Toast.makeText(requireContext(), "Failed to load profile: " + error.getMessage(), Toast.LENGTH_SHORT).show()
                    );
                }
                // ensure shimmer stopped so user can interact with fallback UI
                stopShimmer();
            }
        };

        // attach
        dbRef.addValueEventListener(profileListener);
    }

    private void detachProfileListener() {
        if (dbRef == null) return;
        if (profileListener != null) {
            try {
                dbRef.removeEventListener(profileListener);
            } catch (Exception ignored) {}
            profileListener = null;
        }
    }

    // --------- Simple shimmer implementation (no external lib) ---------

    private void startShimmer() {
        if (shimmerShowing) return;
        if (!isAdded() || getView() == null) return;

        // Build skeleton rows sized like your layout:
        shimmerContainer.removeAllViews();
        int rows = 3; // a few rows enough for profile area
        for (int i = 0; i < rows; i++) {
            LinearLayout row = new LinearLayout(requireContext());
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            row.setPadding(0, dpToPx(8), 0, dpToPx(8));

            // avatar placeholder (left)
            View avatar = new View(requireContext());
            LinearLayout.LayoutParams avLp = new LinearLayout.LayoutParams(dpToPx(64), dpToPx(64));
            avLp.setMargins(0, 0, dpToPx(12), 0);
            avatar.setLayoutParams(avLp);
            GradientDrawable avBg = new GradientDrawable();
            avBg.setCornerRadius(dpToPx(8));
            avBg.setColor(0xFF3A3A3A);
            avatar.setBackground(avBg);

            // text column placeholders
            LinearLayout col = new LinearLayout(requireContext());
            col.setOrientation(LinearLayout.VERTICAL);
            col.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

            View line1 = new View(requireContext());
            line1.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dpToPx(14)));
            GradientDrawable l1 = new GradientDrawable();
            l1.setCornerRadius(dpToPx(6));
            l1.setColor(0xFF3A3A3A);
            line1.setBackground(l1);

            View spacer = new View(requireContext());
            spacer.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dpToPx(8)));

            View line2 = new View(requireContext());
            LinearLayout.LayoutParams l2p = new LinearLayout.LayoutParams(dpToPx(200), dpToPx(12));
            line2.setLayoutParams(l2p);
            GradientDrawable l2 = new GradientDrawable();
            l2.setCornerRadius(dpToPx(6));
            l2.setColor(0xFF3A3A3A);
            line2.setBackground(l2);

            col.addView(line1);
            col.addView(spacer);
            col.addView(line2);

            row.addView(avatar);
            row.addView(col);

            shimmerContainer.addView(row);
        }

        // Add shimmerContainer to fragment's root view if not already attached
        View root = getView();
        if (root instanceof ViewGroup) {
            ViewGroup rootGroup = (ViewGroup) root;

            // avoid adding multiple times
            if (shimmerContainer.getParent() == null) {
                // Insert at top so it appears above other content (optional)
                rootGroup.addView(shimmerContainer, 0);
            }
        }

        // simple alpha animation to pulse skeletons
        shimmerAnimation = new AlphaAnimation(0.6f, 1.0f);
        shimmerAnimation.setDuration(700);
        shimmerAnimation.setRepeatMode(Animation.REVERSE);
        shimmerAnimation.setRepeatCount(Animation.INFINITE);
        shimmerContainer.startAnimation(shimmerAnimation);
        shimmerShowing = true;

        // hide real profile content while shimmering
        try {
            profileImageView.setVisibility(View.INVISIBLE);
            nameText.setVisibility(View.INVISIBLE);
            departmentText.setVisibility(View.INVISIBLE);
            idText.setVisibility(View.INVISIBLE);
            shiftText.setVisibility(View.INVISIBLE);
            supervisorText.setVisibility(View.INVISIBLE);
        } catch (Exception ignored) {}
    }

    private void stopShimmer() {
        if (!shimmerShowing) return;

        // remove animation & view safely
        try {
            if (shimmerContainer != null) {
                shimmerContainer.clearAnimation();
                ViewGroup parent = (ViewGroup) shimmerContainer.getParent();
                if (parent != null) parent.removeView(shimmerContainer);
            }
        } catch (Exception ignored) {}

        shimmerShowing = false;

        // restore real profile content visibility
        try {
            profileImageView.setVisibility(View.VISIBLE);
            nameText.setVisibility(View.VISIBLE);
            departmentText.setVisibility(View.VISIBLE);
            idText.setVisibility(View.VISIBLE);
            shiftText.setVisibility(View.VISIBLE);
            supervisorText.setVisibility(View.VISIBLE);
        } catch (Exception ignored) {}
    }

    // --------- Dialogs (edit & change password) — unchanged except defensive checks ---------

    private void showEditProfileDialog() {
        if (dbRef == null) {
            if (isAdded()) Toast.makeText(getContext(), "Database not available", Toast.LENGTH_SHORT).show();
            return;
        }

        if (!isAdded()) return;

        AlertDialog.Builder builder = new AlertDialog.Builder(requireContext());
        View dialogView = LayoutInflater.from(requireContext()).inflate(R.layout.dialog_edit_profile, null);
        builder.setView(dialogView);

        AlertDialog dialog = builder.create();
        if (dialog.getWindow() != null) dialog.getWindow().setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));

        TextView header = dialogView.findViewById(R.id.dialog_header);
        EditText nameEdit = dialogView.findViewById(R.id.edit_name);
        EditText departmentEdit = dialogView.findViewById(R.id.edit_department);
        EditText shiftEdit = dialogView.findViewById(R.id.edit_shift);
        EditText supervisorEdit = dialogView.findViewById(R.id.edit_supervisor);
        Button saveButton = dialogView.findViewById(R.id.save_button);
        Button cancelButton = dialogView.findViewById(R.id.cancel_button);

        header.setText("Edit Profile");

        // Pre-fill from cache (fast)
        nameEdit.setText(sharedPreferences.getString("cached_name", ""));
        departmentEdit.setText(sharedPreferences.getString("cached_department", ""));
        shiftEdit.setText(sharedPreferences.getString("cached_shift", ""));
        supervisorEdit.setText(sharedPreferences.getString("cached_supervisor", ""));

        saveButton.setOnClickListener(v -> {
            String newName = nameEdit.getText().toString().trim();
            String newDepartment = departmentEdit.getText().toString().trim();
            String newShift = shiftEdit.getText().toString().trim();
            String newSupervisor = supervisorEdit.getText().toString().trim();

            if (newName.isEmpty() || newDepartment.isEmpty() || newShift.isEmpty() || newSupervisor.isEmpty()) {
                if (isAdded()) Toast.makeText(getContext(), "All fields are required", Toast.LENGTH_SHORT).show();
                return;
            }

            // Update Firebase
            try {
                dbRef.child("name").setValue(newName);
                dbRef.child("department").setValue(newDepartment);
                dbRef.child("shift").setValue(newShift);
                dbRef.child("supervisor").setValue(newSupervisor);
            } catch (Exception e) {
                // fall back: still update cache so UI shows changes immediately
            }

            // Update cache immediately
            SharedPreferences.Editor editor = sharedPreferences.edit();
            editor.putString("cached_name", newName);
            editor.putString("cached_department", newDepartment);
            editor.putString("cached_shift", newShift);
            editor.putString("cached_supervisor", newSupervisor);
            editor.apply();

            safeSetProfileViews(newName, newDepartment, newShift, newSupervisor, sharedPreferences.getString("cached_profileImage", "ic_profile"));

            if (isAdded()) Toast.makeText(getContext(), "Profile updated", Toast.LENGTH_SHORT).show();
            dialog.dismiss();
        });

        cancelButton.setOnClickListener(v -> dialog.dismiss());

        dialog.show();
    }

    private void showChangePasswordDialog() {
        if (dbRef == null) {
            if (isAdded()) Toast.makeText(getContext(), "Database not available", Toast.LENGTH_SHORT).show();
            return;
        }

        if (!isAdded()) return;

        AlertDialog.Builder builder = new AlertDialog.Builder(requireContext());
        View dialogView = LayoutInflater.from(requireContext()).inflate(R.layout.dialog_change_password, null);
        builder.setView(dialogView);

        AlertDialog dialog = builder.create();
        if (dialog.getWindow() != null) dialog.getWindow().setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));

        TextView header = dialogView.findViewById(R.id.dialog_header);
        EditText oldPasswordEdit = dialogView.findViewById(R.id.edit_old_password);
        EditText newPasswordEdit = dialogView.findViewById(R.id.edit_new_password);
        EditText confirmPasswordEdit = dialogView.findViewById(R.id.edit_confirm_password);
        Button saveButton = dialogView.findViewById(R.id.save_button);
        Button cancelButton = dialogView.findViewById(R.id.cancel_button);

        header.setText("Change Password");

        saveButton.setOnClickListener(v -> {
            String oldPass = oldPasswordEdit.getText().toString().trim();
            String newPass = newPasswordEdit.getText().toString().trim();
            String confirmPass = confirmPasswordEdit.getText().toString().trim();

            if (oldPass.isEmpty() || newPass.isEmpty() || confirmPass.isEmpty()) {
                if (isAdded()) Toast.makeText(getContext(), "All fields are required", Toast.LENGTH_SHORT).show();
                return;
            }
            if (!newPass.equals(confirmPass)) {
                if (isAdded()) Toast.makeText(getContext(), "New passwords do not match", Toast.LENGTH_SHORT).show();
                return;
            }

            // verify old password from DB then update
            dbRef.child("password").addListenerForSingleValueEvent(new ValueEventListener() {
                @Override
                public void onDataChange(@NonNull DataSnapshot snapshot) {
                    String currentPass = snapshot.getValue(String.class);
                    if (currentPass != null && currentPass.equals(oldPass)) {
                        dbRef.child("password").setValue(newPass);
                        if (isAdded()) Toast.makeText(requireContext(), "Password updated", Toast.LENGTH_SHORT).show();
                        dialog.dismiss();
                    } else {
                        if (isAdded()) Toast.makeText(requireContext(), "Old password incorrect", Toast.LENGTH_SHORT).show();
                    }
                }

                @Override
                public void onCancelled(@NonNull DatabaseError error) {
                    if (isAdded()) Toast.makeText(requireContext(), "Error: " + error.getMessage(), Toast.LENGTH_SHORT).show();
                }
            });
        });

        cancelButton.setOnClickListener(v -> dialog.dismiss());

        dialog.show();
    }

    // --------- Utilities ---------

    private int dpToPx(int dp) {
        return (int) TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, dp, getResources().getDisplayMetrics());
    }
}
