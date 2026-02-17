package com.pulsegrid.app;

import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.CheckBox;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public class AiSuggestionAdapter extends RecyclerView.Adapter<AiSuggestionAdapter.ViewHolder> {

    public static class Item {
        public final String name;
        public final String currentValue;
        public final String suggestedValue;
        public final String confidenceLabel;
        public final String reason;
        public final String explainability;
        public final String responseMode;
        public final boolean selectable;
        public boolean selected;

        public Item(String name, String currentValue, String suggestedValue, String confidenceLabel, String reason, String explainability) {
            this(name, currentValue, suggestedValue, confidenceLabel, reason, explainability, true, "PREDICT");
        }

        public Item(String name, String currentValue, String suggestedValue, String confidenceLabel, String reason, String explainability, boolean selectable, String responseMode) {
            this.name = name;
            this.currentValue = currentValue;
            this.suggestedValue = suggestedValue;
            this.confidenceLabel = confidenceLabel;
            this.reason = reason;
            this.explainability = explainability;
            this.responseMode = responseMode == null ? "" : responseMode;
            this.selectable = selectable;
            this.selected = true;
        }
    }

    private final List<Item> items = new ArrayList<>();
    private int lastAnimatedPosition = -1;

    public void setItems(List<Item> list) {
        items.clear();
        if (list != null) items.addAll(list);
        notifyDataSetChanged();
    }

    public Map<String, String> getSelectedMap() {
        Map<String, String> map = new HashMap<>();
        for (Item i : items) {
            if (i.selectable && i.selected) {
                map.put(i.name, i.suggestedValue);
            }
        }
        return map;
    }

    @NonNull
    @Override
    public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View view = LayoutInflater.from(parent.getContext()).inflate(R.layout.item_ai_suggestion, parent, false);
        return new ViewHolder(view);
    }

    @Override
    public void onBindViewHolder(@NonNull ViewHolder holder, int position) {
        Item item = items.get(position);
        holder.bind(item);
        animateItem(holder.itemView, position);
    }

    @Override
    public int getItemCount() {
        return items.size();
    }

    static class ViewHolder extends RecyclerView.ViewHolder {
        private final TextView tvName;
        private final TextView tvCurrent;
        private final TextView tvSuggested;
        private final TextView tvConfidence;
        private final TextView tvReason;
        private final TextView tvExplain;
        private final CheckBox cbSelect;

        ViewHolder(@NonNull View itemView) {
            super(itemView);
            tvName = itemView.findViewById(R.id.tvParamName);
            tvCurrent = itemView.findViewById(R.id.tvCurrentValue);
            tvSuggested = itemView.findViewById(R.id.tvSuggestedValue);
            tvConfidence = itemView.findViewById(R.id.tvConfidence);
            tvReason = itemView.findViewById(R.id.tvReason);
            tvExplain = itemView.findViewById(R.id.tvExplainability);
            cbSelect = itemView.findViewById(R.id.cbSelect);
        }

        void bind(Item item) {
            tvName.setText(item.name);
            boolean isOffline = "OFFLINE_QA".equalsIgnoreCase(item.responseMode);
            if (isOffline) {
                tvCurrent.setText(item.currentValue == null || item.currentValue.isEmpty() ? "Q: -" : "Q: " + item.currentValue);
                tvSuggested.setText(item.suggestedValue == null || item.suggestedValue.isEmpty() ? "A: -" : "A: " + item.suggestedValue);
            } else {
                tvCurrent.setText(item.currentValue == null || item.currentValue.isEmpty() ? "Current: -" : "Current: " + item.currentValue);
                tvSuggested.setText("Suggested: " + item.suggestedValue);
            }
            tvConfidence.setText(formatConfidence(item.responseMode, item.confidenceLabel));
            tvReason.setText(item.reason == null ? "" : item.reason);
            if (tvExplain != null) {
                tvExplain.setText(item.explainability == null ? "" : item.explainability);
                tvExplain.setVisibility(item.explainability == null || item.explainability.isEmpty() ? View.GONE : View.VISIBLE);
            }
            if (cbSelect != null) {
                cbSelect.setOnCheckedChangeListener(null);
                cbSelect.setChecked(item.selected);
                cbSelect.setEnabled(item.selectable);
                cbSelect.setVisibility(item.selectable ? View.VISIBLE : View.GONE);
                if (item.selectable) {
                    itemView.setOnClickListener(v -> cbSelect.performClick());
                    cbSelect.setOnCheckedChangeListener((buttonView, isChecked) -> item.selected = isChecked);
                } else {
                    itemView.setOnClickListener(null);
                }
            }
        }
    }

    private void animateItem(View view, int position) {
        if (view == null || position <= lastAnimatedPosition) return;
        lastAnimatedPosition = position;
        float offset = view.getResources().getDisplayMetrics().density * 8f;
        view.setTranslationY(offset);
        view.setAlpha(0f);
        view.animate()
                .translationY(0f)
                .alpha(1f)
                .setStartDelay(0L)
                .setDuration(160L)
                .start();
    }

    private static String formatConfidence(String mode, String label) {
        String safeMode = mode == null ? "" : mode.trim();
        String safeLabel = label == null ? "" : label.trim();
        if (safeMode.isEmpty()) return safeLabel;
        if (safeLabel.isEmpty()) return safeMode;
        return safeMode + " - " + safeLabel;
    }
}
