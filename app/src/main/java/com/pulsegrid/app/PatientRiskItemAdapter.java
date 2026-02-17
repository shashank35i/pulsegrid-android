package com.pulsegrid.app;

import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public class PatientRiskItemAdapter extends RecyclerView.Adapter<PatientRiskItemAdapter.ViewHolder> {

    private final List<PredictedAlertRepository.PredictedItem> items = new ArrayList<>();

    public void setItems(List<PredictedAlertRepository.PredictedItem> newItems) {
        items.clear();
        if (newItems != null) items.addAll(newItems);
        notifyDataSetChanged();
    }

    @NonNull
    @Override
    public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View view = LayoutInflater.from(parent.getContext()).inflate(R.layout.item_patient_risk_row, parent, false);
        return new ViewHolder(view);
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
        private final TextView tvName;
        private final TextView tvValue;
        private final TextView tvRule;

        ViewHolder(@NonNull View itemView) {
            super(itemView);
            tvName = itemView.findViewById(R.id.tvRiskName);
            tvValue = itemView.findViewById(R.id.tvRiskValue);
            tvRule = itemView.findViewById(R.id.tvRiskRule);
        }

        void bind(PredictedAlertRepository.PredictedItem item) {
            tvName.setText(item.name);
            String valueText = String.format(Locale.getDefault(), "%.2f", item.predictedValue);
            tvValue.setText(valueText + " (" + Math.round(item.confidence * 100) + "%)");
            tvRule.setText(item.thresholdRule != null ? item.thresholdRule : "");
        }
    }
}
