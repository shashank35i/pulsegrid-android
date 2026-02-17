package com.pulsegrid.app;

import android.content.Context;
import android.graphics.Typeface;
import android.text.TextUtils;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Patient-facing lab history timeline (uses the same card layout as doctor history).
 */
public class PatientLabHistoryAdapter extends RecyclerView.Adapter<PatientLabHistoryAdapter.VH> {

    public static class HistoryEntry {
        public String id;
        public long timestampMs;
        public String timestampRaw;
        public String category;
        public String source;
        public List<ResultRow> rows = new ArrayList<>();
    }

    public static class ResultRow {
        public String testName;
        public String value;
        public String unit;
        public String category;
        public String alertMessage;
    }

    private final List<HistoryEntry> items = new ArrayList<>();
    private final SimpleDateFormat timeFmt = new SimpleDateFormat("h:mm a", Locale.getDefault());
    private final SimpleDateFormat dateFmt = new SimpleDateFormat("MMM dd", Locale.getDefault());

    public void setItems(List<HistoryEntry> list) {
        items.clear();
        if (list != null) items.addAll(list);
        notifyDataSetChanged();
    }

    @NonNull
    @Override
    public VH onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View v = LayoutInflater.from(parent.getContext())
                .inflate(R.layout.item_test_history_entry, parent, false);
        return new VH(v);
    }

    @Override
    public void onBindViewHolder(@NonNull VH holder, int position) {
        holder.bind(items.get(position));
    }

    @Override
    public int getItemCount() {
        return items.size();
    }

    class VH extends RecyclerView.ViewHolder {
        final TextView tvHeader, tvSource, tvRaw, tvSummary;
        final LinearLayout details;
        final TextView btnToggle;

        VH(@NonNull View itemView) {
            super(itemView);
            tvHeader = itemView.findViewById(R.id.tv_history_header);
            tvSource = itemView.findViewById(R.id.tv_history_source);
            tvRaw = itemView.findViewById(R.id.tv_history_raw);
            tvSummary = itemView.findViewById(R.id.tv_history_summary);
            details = itemView.findViewById(R.id.ll_history_details);
            btnToggle = itemView.findViewById(R.id.btn_history_toggle);
        }

        void bind(@NonNull HistoryEntry e) {
            String when = formatHistoryTime(e.timestampMs);
            tvHeader.setText(when);
            tvSource.setText(TextUtils.isEmpty(e.source) ? "Lab report" : e.source);
            tvRaw.setText(!TextUtils.isEmpty(e.timestampRaw) ? e.timestampRaw : when);
            tvSummary.setText(buildSummary(e.rows));

            details.setVisibility(View.GONE);
            btnToggle.setText("View details");
            btnToggle.setOnClickListener(v -> toggle(e));
            itemView.setOnClickListener(v -> toggle(e));
        }

        private void toggle(@NonNull HistoryEntry e) {
            boolean show = details.getVisibility() != View.VISIBLE;
            details.setVisibility(show ? View.VISIBLE : View.GONE);
            btnToggle.setText(show ? "Hide details" : "View details");
            if (show) populateDetails(details, e.rows);
        }
    }

    private void populateDetails(@NonNull LinearLayout container, @NonNull List<ResultRow> rows) {
        container.removeAllViews();
        Context ctx = container.getContext();
        LayoutInflater inf = LayoutInflater.from(ctx);
        for (ResultRow r : rows) {
            View row = inf.inflate(R.layout.item_result_row, container, false);
            TextView name = row.findViewById(R.id.tvResultName);
            TextView val = row.findViewById(R.id.tvResultValue);
            name.setText(r.testName);
            String textVal = r.value;
            if (!TextUtils.isEmpty(r.unit)) textVal = textVal + " " + r.unit;
            val.setText(textVal);
            if ("CRITICAL".equalsIgnoreCase(r.category)) {
                val.setTextColor(ctx.getResources().getColor(R.color.urgent));
                val.setTypeface(Typeface.DEFAULT_BOLD);
            } else if ("HIGH".equalsIgnoreCase(r.category)) {
                val.setTextColor(ctx.getResources().getColor(R.color.warning_yellow));
            }
            container.addView(row);
            if (!TextUtils.isEmpty(r.alertMessage)) {
                TextView alert = new TextView(ctx);
                alert.setText(r.alertMessage);
                alert.setTextColor(ctx.getResources().getColor(R.color.gray_light));
                alert.setTextSize(12f);
                alert.setPadding(0, dp(ctx, 2), 0, dp(ctx, 4));
                container.addView(alert);
            }
        }
    }

    private String buildSummary(List<ResultRow> rows) {
        if (rows == null || rows.isEmpty()) return "No results";
        StringBuilder sb = new StringBuilder();
        int n = Math.min(2, rows.size());
        for (int i = 0; i < n; i++) {
            ResultRow r = rows.get(i);
            if (i > 0) sb.append("  •  ");
            sb.append(r.testName).append(": ").append(r.value);
            if (!TextUtils.isEmpty(r.unit)) sb.append(" ").append(r.unit);
        }
        if (rows.size() > 2) sb.append("  +").append(rows.size() - 2).append(" more tests");
        return sb.toString();
    }

    private String formatHistoryTime(long tsMs) {
        Calendar cal = Calendar.getInstance();
        cal.setTimeInMillis(tsMs);
        Calendar now = Calendar.getInstance();

        String time = timeFmt.format(cal.getTime());
        String date;

        if (cal.get(Calendar.YEAR) == now.get(Calendar.YEAR) &&
                cal.get(Calendar.DAY_OF_YEAR) == now.get(Calendar.DAY_OF_YEAR)) {
            date = "Today";
        } else if (cal.get(Calendar.YEAR) == now.get(Calendar.YEAR) &&
                cal.get(Calendar.DAY_OF_YEAR) == now.get(Calendar.DAY_OF_YEAR) - 1) {
            date = "Yesterday";
        } else {
            date = dateFmt.format(cal.getTime());
        }
        return date + " • " + time;
    }

    private int dp(Context ctx, int v) {
        float d = ctx.getResources().getDisplayMetrics().density;
        return Math.round(v * d);
    }
}
