package com.pulsegrid.app;

import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;
import android.text.TextUtils;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import java.util.ArrayList;
import java.util.List;

public class PatientPrescriptionAdapter extends RecyclerView.Adapter<PatientPrescriptionAdapter.ViewHolder> {

    public interface OnPrescriptionClick {
        void onClick(PrescriptionEntry entry);
    }

    private final List<PrescriptionEntry> items = new ArrayList<>();
    private final OnPrescriptionClick listener;

    public PatientPrescriptionAdapter(OnPrescriptionClick listener) {
        this.listener = listener;
    }

    public void setItems(List<PrescriptionEntry> list) {
        items.clear();
        if (list != null) items.addAll(list);
        notifyDataSetChanged();
    }

    @NonNull
    @Override
    public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View view = LayoutInflater.from(parent.getContext())
                .inflate(R.layout.item_patient_prescription, parent, false);
        return new ViewHolder(view, listener);
    }

    @Override
    public void onBindViewHolder(@NonNull ViewHolder holder, int position) {
        holder.bind(items.get(position));
    }

    @Override
    public int getItemCount() {
        return items.size();
    }

    static class ViewHolder extends RecyclerView.ViewHolder {
        private final TextView tvTitle;
        private final TextView tvDate;
        private final TextView tvSummary;
        private final TextView tvMeds;
        private final OnPrescriptionClick listener;
        private String forcedDoctorName = null;

        ViewHolder(@NonNull View itemView, OnPrescriptionClick listener) {
            super(itemView);
            this.listener = listener;
            tvTitle = itemView.findViewById(R.id.tvRxTitle);
            tvDate = itemView.findViewById(R.id.tvRxDate);
            tvSummary = itemView.findViewById(R.id.tvRxSummary);
            tvMeds = itemView.findViewById(R.id.tvRxMeds);
        }

        void bind(PrescriptionEntry entry) {
            if (entry == null) return;
            String title = entry.doctorName != null && !entry.doctorName.trim().isEmpty()
                    ? entry.doctorName
                    : "Prescription";
            if (!TextUtils.isEmpty(forcedDoctorName)) title = forcedDoctorName;
            if (tvTitle != null) tvTitle.setText(title);
            if (tvDate != null) tvDate.setText(entry.dateLabel != null ? entry.dateLabel : "");
            String diag = entry.diagnosis != null && !entry.diagnosis.trim().isEmpty()
                    ? entry.diagnosis
                    : "Not available";
            if (tvSummary != null) tvSummary.setText(diag);
            int medCount = entry.medicines != null ? entry.medicines.size() : 0;
            if (tvMeds != null) tvMeds.setText(medCount + " medicines");
            itemView.setOnClickListener(v -> {
                if (listener != null) listener.onClick(entry);
            });
        }

        void setForcedDoctorName(String name) {
            this.forcedDoctorName = name;
        }
    }

    public void updateDoctorName(String name) {
        if (TextUtils.isEmpty(name)) return;
        for (PrescriptionEntry e : items) {
            if (TextUtils.isEmpty(e.doctorName) || e.doctorName.equals(e.doctorId)) {
                e.doctorName = name;
            }
        }
        notifyDataSetChanged();
    }
}
