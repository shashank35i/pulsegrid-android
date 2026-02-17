package com.pulsegrid.app;

import android.content.Context;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

public class PatientLatestAdapter extends RecyclerView.Adapter<PatientLatestAdapter.ViewHolder> {

    private final List<PatientLabEntry> entries = new ArrayList<>();

    public void setEntries(List<PatientLabEntry> list) {
        entries.clear();
        if (list != null) entries.addAll(list);
        notifyDataSetChanged();
    }

    @NonNull
    @Override
    public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View view = LayoutInflater.from(parent.getContext()).inflate(R.layout.item_patient_latest, parent, false);
        return new ViewHolder(view);
    }

    @Override
    public void onBindViewHolder(@NonNull ViewHolder holder, int position) {
        PatientLabEntry entry = entries.get(position);
        holder.bind(entry);
    }

    @Override
    public int getItemCount() {
        return entries.size();
    }

    static class ViewHolder extends RecyclerView.ViewHolder {
        private final TextView tvCategory;
        private final TextView tvTimestamp;
        private final LinearLayout resultsContainer;

        ViewHolder(@NonNull View itemView) {
            super(itemView);
            tvCategory = itemView.findViewById(R.id.tvCategory);
            tvTimestamp = itemView.findViewById(R.id.tvTimestamp);
            resultsContainer = itemView.findViewById(R.id.resultsContainer);
        }

        void bind(PatientLabEntry entry) {
            tvCategory.setText(entry.category != null ? entry.category : "Latest Result");
            tvTimestamp.setText(entry.timestamp != null ? entry.timestamp : "");

            resultsContainer.removeAllViews();
            Context ctx = resultsContainer.getContext();
            LayoutInflater inflater = LayoutInflater.from(ctx);
            int limit = 0;
            if (entry.resultsList != null && !entry.resultsList.isEmpty()) {
                for (Map<String, Object> m : entry.resultsList) {
                    if (limit++ >= 3) break;
                    String name = safe(m.get("testName"));
                    String val = safe(m.get("value"));
                    String unit = safe(m.get("unit"));
                    String cat = safe(m.get("category"));
                    addRow(inflater, name, val, unit, cat);
                }
            } else {
                for (Map.Entry<String, String> kv : entry.results.entrySet()) {
                    if (limit++ >= 3) break;
                    String unit = entry.units != null ? entry.units.get(kv.getKey()) : "";
                    addRow(inflater, kv.getKey(), kv.getValue(), unit, entry.criticalFlags.get(kv.getKey()) != null && entry.criticalFlags.get(kv.getKey()) ? "CRITICAL" : "");
                }
            }

            // Latest lab cards are display-only in this screen.
            itemView.setOnClickListener(null);
            itemView.setClickable(false);
            itemView.setFocusable(false);
            itemView.setLongClickable(false);
        }

        private void addRow(LayoutInflater inflater, String name, String value, String unit, String category) {
            View row = inflater.inflate(R.layout.item_result_row, resultsContainer, false);
            TextView nameTv = row.findViewById(R.id.tvResultName);
            TextView valueTv = row.findViewById(R.id.tvResultValue);
            nameTv.setText(name);
            String valText = unit != null && !unit.isEmpty()
                    ? String.format(Locale.getDefault(), "%s %s", value, unit)
                    : value;
            valueTv.setText(valText);
            if ("CRITICAL".equalsIgnoreCase(category)) {
                valueTv.setTextColor(row.getResources().getColor(R.color.urgent));
                valueTv.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
            } else if ("HIGH".equalsIgnoreCase(category)) {
                valueTv.setTextColor(row.getResources().getColor(R.color.warning_yellow));
            }
            resultsContainer.addView(row);
        }

        private String safe(Object o) {
            return o == null ? "" : o.toString();
        }

    }
}
