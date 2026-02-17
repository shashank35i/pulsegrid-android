package com.pulsegrid.app.audit;

import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.pulsegrid.app.R;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

public class AuditTrailAdapter extends RecyclerView.Adapter<AuditTrailAdapter.VH> {
    private final List<AuditEvent> items = new ArrayList<>();
    private final SimpleDateFormat fmt = new SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault());

    public void setItems(List<AuditEvent> data) {
        items.clear();
        if (data != null) items.addAll(data);
        notifyDataSetChanged();
    }

    @NonNull
    @Override
    public VH onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View view = LayoutInflater.from(parent.getContext()).inflate(R.layout.item_audit_event, parent, false);
        return new VH(view);
    }

    @Override
    public void onBindViewHolder(@NonNull VH holder, int position) {
        holder.bind(items.get(position), fmt);
    }

    @Override
    public int getItemCount() {
        return items.size();
    }

    static class VH extends RecyclerView.ViewHolder {
        private final TextView tvTitle;
        private final TextView tvMeta;
        private final TextView tvNote;

        VH(@NonNull View itemView) {
            super(itemView);
            tvTitle = itemView.findViewById(R.id.tvAuditTitle);
            tvMeta = itemView.findViewById(R.id.tvAuditMeta);
            tvNote = itemView.findViewById(R.id.tvAuditNote);
        }

        void bind(AuditEvent e, SimpleDateFormat fmt) {
            tvTitle.setText(label(e.type));
            String ts = fmt.format(new Date(e.timestampMs));
            tvMeta.setText(ts + " • " + safe(e.actorRole) + " " + safe(e.actorId));
            tvNote.setText(safe(e.notes));
            tvNote.setVisibility(tvNote.getText().length() == 0 ? View.GONE : View.VISIBLE);
        }

        private String label(AuditEvent.Type t) {
            if (t == null) return "Event";
            switch (t) {
                case LAB_REPORT_SUBMITTED: return "Lab report submitted";
                case PREDICTION_COMPUTED: return "Prediction computed";
                case CRITICAL_ALERT_TRIGGERED: return "Critical alert triggered";
                case DOCTOR_ACKNOWLEDGED: return "Doctor acknowledged";
                case DOCTOR_RESOLVED: return "Doctor resolved";
                default: return t.name();
            }
        }

        private String safe(String s) { return s == null ? "" : s; }
    }
}
