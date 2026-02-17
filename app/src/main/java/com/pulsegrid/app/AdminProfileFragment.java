package com.pulsegrid.app;

import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;

import com.google.firebase.database.DataSnapshot;
import com.google.firebase.database.DatabaseError;
import com.google.firebase.database.DatabaseReference;
import com.google.firebase.database.FirebaseDatabase;
import com.google.firebase.database.ValueEventListener;

public class AdminProfileFragment extends Fragment {

    private TextView tvName, tvEmail, tvPhone, tvOrg, tvAvatarEmoji;
    private Switch swNotifications;
    private SharedPreferences prefs;
    private static final String PREF_NAME = "UserPrefs";
    private static final String KEY_USER_ID = "userId";
    private static final String KEY_ROLE = "role";

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater,
                             @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        return inflater.inflate(R.layout.frag_admin_profile, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        tvName = view.findViewById(R.id.tvName);
        tvEmail = view.findViewById(R.id.tvEmailOrId);
        tvPhone = view.findViewById(R.id.tvPhone);
        tvOrg = view.findViewById(R.id.tvOrg);
        tvAvatarEmoji = view.findViewById(R.id.tvAvatarEmoji);
        swNotifications = view.findViewById(R.id.swNotifications);
        View btnLogout = view.findViewById(R.id.btnLogout);
        if (btnLogout != null) btnLogout.setOnClickListener(v -> performLogout());

        prefs = requireContext().getSharedPreferences(PREF_NAME, android.content.Context.MODE_PRIVATE);
        loadProfile();
    }

    private void loadProfile() {
        String userId = prefs.getString(KEY_USER_ID, "");
        String role = prefs.getString(KEY_ROLE, "");
        if (!"Admin".equalsIgnoreCase(role) || userId.isEmpty()) {
            Toast.makeText(requireContext(), "Session expired. Please login again.", Toast.LENGTH_SHORT).show();
            performLogout();
            return;
        }
        DatabaseReference ref = FirebaseDatabase.getInstance()
                .getReference("users")
                .child("admins")
                .child(userId);
        ref.addListenerForSingleValueEvent(new ValueEventListener() {
            @Override
            public void onDataChange(@NonNull DataSnapshot snapshot) {
                if (!snapshot.exists()) {
                    Toast.makeText(requireContext(), "Admin not found", Toast.LENGTH_SHORT).show();
                    performLogout();
                    return;
                }
                String name = snapshot.child("name").getValue(String.class);
                String email = snapshot.child("email").getValue(String.class);
                String phone = snapshot.child("phone").getValue(String.class);
                String org = snapshot.child("organization").getValue(String.class);
                if (tvName != null) tvName.setText(name == null ? userId : name);
                if (tvEmail != null) tvEmail.setText(email == null ? userId : email);
                if (tvPhone != null) tvPhone.setText(phone == null ? "+--" : phone);
                if (tvOrg != null) tvOrg.setText(org == null ? "Organization" : org);
                if (tvAvatarEmoji != null) tvAvatarEmoji.setText("👤");
            }

            @Override
            public void onCancelled(@NonNull DatabaseError error) { }
        });
    }

    private void performLogout() {
        if (prefs != null) prefs.edit().clear().apply();
        Intent intent = new Intent(requireContext(), LoginActivity.class);
        intent.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
        startActivity(intent);
        requireActivity().finish();
    }
}
