package com.pulsegrid.app;

import android.content.Context;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AlertDialog;
import androidx.recyclerview.widget.RecyclerView;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import android.text.TextUtils;

public class PatientHistoryAdapter extends RecyclerView.Adapter<PatientHistoryAdapter.ViewHolder> {

    private final List<PatientLabEntry> history = new ArrayList<>();

    public void setHistory(List<PatientLabEntry> list) {
        history.clear();
        if (list != null) history.addAll(list);
        notifyDataSetChanged();
    }

    @NonNull
    @Override
    public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View view = LayoutInflater.from(parent.getContext()).inflate(R.layout.item_patient_history, parent, false);
        return new ViewHolder(view);
    }

    @Override
    public void onBindViewHolder(@NonNull ViewHolder holder, int position) {
        holder.bind(history.get(position));
    }

    @Override
    public int getItemCount() {
        return history.size();
    }

    static class ViewHolder extends RecyclerView.ViewHolder {
        private final TextView tvCategory;
        private final TextView tvTimestamp;
        private final TextView tvTag;

        ViewHolder(@NonNull View itemView) {
            super(itemView);
            tvCategory = itemView.findViewById(R.id.tvHistCategory);
            tvTimestamp = itemView.findViewById(R.id.tvHistTimestamp);
            tvTag = itemView.findViewById(R.id.tagBadge);
        }

        void bind(PatientLabEntry entry) {
            Context ctx = itemView.getContext();
            tvCategory.setText(TranslationManager.t(ctx, entry.category != null ? entry.category : "Lab Report"));
            tvTimestamp.setText(entry.timestamp != null ? entry.timestamp : "");
            if (tvTag != null) {
                String badge = TranslationManager.t(ctx, "Labs");
                if (entry.results != null && entry.results.size() > 3) {
                    badge = entry.results.size() + " " + TranslationManager.t(ctx, "params");
                } else if (!TextUtils.isEmpty(entry.category)) {
                    badge = TranslationManager.t(ctx, entry.category);
                }
                tvTag.setText(badge);
            }
            itemView.setOnClickListener(v -> showDetails(v.getContext(), entry));
        }

        private void showDetails(Context ctx, PatientLabEntry entry) {
            View dialogView = LayoutInflater.from(ctx).inflate(R.layout.dialog_lab_history_details, null, false);
            TextView title = dialogView.findViewById(R.id.tvDialogTitle);
            TextView subtitle = dialogView.findViewById(R.id.tvDialogSubtitle);
            TextView meta = dialogView.findViewById(R.id.tvDialogMeta);
            ViewGroup container = dialogView.findViewById(R.id.containerResults);
            TextView btnClose = dialogView.findViewById(R.id.btnCloseDialog);

            title.setText(TranslationManager.t(ctx, entry.category != null ? entry.category : "Lab Report"));
            subtitle.setText(entry.timestamp != null ? entry.timestamp : "");
            int paramCount = entry.results != null ? entry.results.size() : 0;
            if (meta != null) meta.setText(paramCount + " " + TranslationManager.t(ctx, "params"));

            List<Map.Entry<String, String>> sorted = new ArrayList<>(entry.results.entrySet());
            sorted.sort(Comparator.comparing(Map.Entry::getKey));

            if (sorted.isEmpty()) {
                addRow(container, TranslationManager.t(ctx, "No parameters"), "—", false);
            } else {
                for (Map.Entry<String, String> kv : sorted) {
                    String unit = entry.units != null ? entry.units.get(kv.getKey()) : "";
                    String value = kv.getValue();
                    if (unit != null && !unit.isEmpty()) value = value + " " + unit;
                    boolean isCritical = entry.criticalFlags != null && Boolean.TRUE.equals(entry.criticalFlags.get(kv.getKey()));
                    addRow(container, kv.getKey(), value, isCritical);
                }
            }

            AlertDialog dialog = new AlertDialog.Builder(ctx, R.style.CustomDialogTheme)
                    .setView(dialogView)
                    .create();
            if (btnClose != null) {
                btnClose.setText(TranslationManager.t(ctx, "Close"));
                btnClose.setOnClickListener(v -> dialog.dismiss());
            }
            TranslationManager.apply(dialogView, ctx);
            dialog.show();
        }

        private void addRow(ViewGroup container, String label, String value, boolean critical) {
            View row = LayoutInflater.from(container.getContext())
                    .inflate(R.layout.item_lab_result_row, container, false);
            TextView tvLabel = row.findViewById(R.id.tvLabName);
            TextView tvValue = row.findViewById(R.id.tvLabValue);
            tvLabel.setText(label);
            tvValue.setText(value);
            if (critical) {
                tvValue.setTextColor(container.getResources().getColor(R.color.urgent));
            }
            container.addView(row);
        }
    }
}
