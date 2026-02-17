package com.pulsegrid.app;

import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.google.firebase.database.DataSnapshot;
import com.google.firebase.database.DatabaseError;
import com.google.firebase.database.DatabaseReference;
import com.google.firebase.database.FirebaseDatabase;
import com.google.firebase.database.Query;
import com.google.firebase.database.ValueEventListener;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public class AdminPendingFragment extends Fragment {

    private RecyclerView recyclerView;
    private ProgressBar progressBar;
    private TextView tvEmpty;
    private AdminPendingAdapter adapter;

    private Query pendingQuery;
    private ValueEventListener pendingListener;

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater,
                             @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        View view = inflater.inflate(R.layout.fragment_admin_pending, container, false);
        recyclerView = view.findViewById(R.id.rvPendingPatients);
        progressBar = view.findViewById(R.id.progressPending);
        tvEmpty = view.findViewById(R.id.tvPendingEmpty);

        recyclerView.setLayoutManager(new LinearLayoutManager(requireContext()));
        adapter = new AdminPendingAdapter(this::approvePatient);
        recyclerView.setAdapter(adapter);

        loadPending();
        return view;
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        if (pendingQuery != null && pendingListener != null) {
            pendingQuery.removeEventListener(pendingListener);
        }
    }

    private void loadPending() {
        progressBar.setVisibility(View.VISIBLE);
        DatabaseReference patientsRef = FirebaseDatabase.getInstance().getReference("patients");
        pendingQuery = patientsRef.orderByChild("status").equalTo("PENDING");
        pendingListener = pendingQuery.addValueEventListener(new ValueEventListener() {
            @Override
            public void onDataChange(@NonNull DataSnapshot snapshot) {
                List<AdminPendingAdapter.PendingPatient> list = new ArrayList<>();
                for (DataSnapshot child : snapshot.getChildren()) {
                    String patientId = child.child("patientId").getValue(String.class);
                    if (patientId == null || patientId.isEmpty()) patientId = child.getKey();
                    if (patientId == null) continue;
                    String name = child.child("name").getValue(String.class);
                    if (name == null || name.isEmpty()) {
                        name = child.child("fullName").getValue(String.class);
                    }
                    String phone = child.child("phone").getValue(String.class);
                    list.add(new AdminPendingAdapter.PendingPatient(
                            patientId,
                            name != null ? name : "Patient",
                            phone != null ? phone : ""
                    ));
                }
                adapter.setItems(list);
                progressBar.setVisibility(View.GONE);
                boolean empty = list.isEmpty();
                tvEmpty.setVisibility(empty ? View.VISIBLE : View.GONE);
                recyclerView.setVisibility(empty ? View.GONE : View.VISIBLE);
            }

            @Override
            public void onCancelled(@NonNull DatabaseError error) {
                progressBar.setVisibility(View.GONE);
                Toast.makeText(requireContext(), "Failed to load pending: " + error.getMessage(),
                        Toast.LENGTH_LONG).show();
            }
        });
    }

    private void approvePatient(@NonNull AdminPendingAdapter.PendingPatient patient) {
        DatabaseReference root = FirebaseDatabase.getInstance().getReference();
        Map<String, Object> updates = new HashMap<>();
        updates.put("patients/" + patient.patientId + "/status", "VERIFIED");
        updates.put("patients_all/" + patient.patientId + "/status", "VERIFIED");
        root.updateChildren(updates)
                .addOnSuccessListener(unused ->
                        Toast.makeText(requireContext(), "Approved " + patient.patientId, Toast.LENGTH_SHORT).show())
                .addOnFailureListener(e ->
                        Toast.makeText(requireContext(), "Approve failed: " + e.getMessage(), Toast.LENGTH_LONG).show());
    }
}
