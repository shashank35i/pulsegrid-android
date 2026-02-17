package com.pulsegrid.app;

import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.button.MaterialButton;

import java.util.ArrayList;
import java.util.List;

public class AdminPendingAdapter extends RecyclerView.Adapter<AdminPendingAdapter.Holder> {

    public interface OnApproveListener {
        void onApprove(@NonNull PendingPatient patient);
    }

    public static class PendingPatient {
        public final String patientId;
        public final String name;
        public final String phone;

        public PendingPatient(@NonNull String patientId, @NonNull String name, @NonNull String phone) {
            this.patientId = patientId;
            this.name = name;
            this.phone = phone;
        }
    }

    private final List<PendingPatient> items = new ArrayList<>();
    private final OnApproveListener listener;

    public AdminPendingAdapter(@NonNull OnApproveListener listener) {
        this.listener = listener;
    }

    public void setItems(@NonNull List<PendingPatient> list) {
        items.clear();
        items.addAll(list);
        notifyDataSetChanged();
    }

    @NonNull
    @Override
    public Holder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View v = LayoutInflater.from(parent.getContext())
                .inflate(R.layout.item_pending_patient, parent, false);
        return new Holder(v);
    }

    @Override
    public void onBindViewHolder(@NonNull Holder h, int position) {
        PendingPatient item = items.get(position);
        h.name.setText(item.name);
        h.id.setText("ID: " + item.patientId);
        h.phone.setText("Phone: " + (item.phone == null ? "—" : item.phone));
        h.approve.setOnClickListener(v -> listener.onApprove(item));
    }

    @Override
    public int getItemCount() {
        return items.size();
    }

    static class Holder extends RecyclerView.ViewHolder {
        final TextView name;
        final TextView id;
        final TextView phone;
        final MaterialButton approve;

        Holder(@NonNull View itemView) {
            super(itemView);
            name = itemView.findViewById(R.id.tvPendingName);
            id = itemView.findViewById(R.id.tvPendingId);
            phone = itemView.findViewById(R.id.tvPendingPhone);
            approve = itemView.findViewById(R.id.btnApprove);
        }
    }
}
