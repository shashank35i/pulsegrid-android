package com.pulsegrid.app;

import android.os.Bundle;
import android.text.TextUtils;
import android.util.Log;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.google.firebase.database.DataSnapshot;
import com.google.firebase.database.DatabaseError;
import com.google.firebase.database.FirebaseDatabase;
import com.google.firebase.database.ValueEventListener;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;
import java.util.Locale;

/**
 * LabPatientsDataFragment
 * Shows patient info, latest test results in table form, and lifetime history for lab technicians.
 */
public class LabPatientsDataFragment extends Fragment {

    private static final String TAG = "LabPatientsDataFragment";

    private ImageView btnBack;
    private ImageView ivPatientAvatar;
    private TextView tvPatientName;
    private TextView tvPatientDetails;
    private TextView tvContactNumber;
    private TextView tvDiagnosis;
    private TextView tvWardRoom;
    private RecyclerView rvLabHistory;
    private TextView tvLabHistoryEmpty;
    private LabHistoryAdapter labHistoryAdapter;

    private String patientId = "";
    private String doctorId = "";

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle savedInstanceState) {
        return inflater.inflate(R.layout.fragment_lab_patients_data, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);

        btnBack = view.findViewById(R.id.btnBack);
        ivPatientAvatar = view.findViewById(R.id.ivPatientAvatar);
        tvPatientName = view.findViewById(R.id.tvPatientName);
        tvPatientDetails = view.findViewById(R.id.tvPatientDetails);
        tvContactNumber = view.findViewById(R.id.tvContactNumber);
        tvDiagnosis = view.findViewById(R.id.tvDiagnosis);
        tvWardRoom = view.findViewById(R.id.tvWardRoom);
        // testsOrdered and legacy test results UI removed for lab view
        rvLabHistory = view.findViewById(R.id.rvLabHistory);
        tvLabHistoryEmpty = view.findViewById(R.id.tvLabHistoryEmpty);

        // no per-session test results card; only submitted history shown
        if (rvLabHistory != null) {
            rvLabHistory.setLayoutManager(new LinearLayoutManager(requireContext()));
            labHistoryAdapter = new LabHistoryAdapter();
            rvLabHistory.setAdapter(labHistoryAdapter);
            rvLabHistory.setNestedScrollingEnabled(false);
        }

        Bundle args = getArguments();
        patientId = args != null ? safe(args.getString("patientId")) : "";
        doctorId = args != null ? safe(args.getString("doctorId")) : "";
        String patientName = args != null ? safe(args.getString("patientName")) : "Unknown Patient";
        int patientAge = args != null ? args.getInt("patientAge", 0) : 0;
        String patientGender = args != null ? safe(args.getString("patientGender")) : "";
        String contactNumber = args != null ? safe(args.getString("contactNumber")) : "";
        String diagnosis = args != null ? safe(args.getString("diagnosis")) : "";
        String wardRoom = args != null ? safe(args.getString("wardRoom")) : "";
        String testsOrdered = args != null ? safe(args.getString("testsOrdered")) : "";

        tvPatientName.setText(patientName);
        tvPatientDetails.setText((patientId.isEmpty() ? "N/A" : patientId) + " • " + (patientAge > 0 ? patientAge + "y" : "N/A") + (patientGender.isEmpty() ? "" : ", " + patientGender));
        // Hide contact for lab technicians per requirement
        if (tvContactNumber != null) {
            View contactRow = (View) tvContactNumber.getParent();
            if (contactRow != null) contactRow.setVisibility(View.GONE);
        }
        tvDiagnosis.setText(!diagnosis.isEmpty() ? diagnosis : "N/A");
        tvWardRoom.setText(!wardRoom.isEmpty() ? wardRoom : "N/A");

        backfillProfile(patientId);
        fetchLabHistory();

        if (btnBack != null) btnBack.setOnClickListener(v -> requireActivity().getSupportFragmentManager().popBackStack());
    }

    private void backfillProfile(@NonNull String pid) {
        if (TextUtils.isEmpty(pid)) return;
        FirebaseDatabase.getInstance()
                .getReference("patients_all")
                .child(pid)
                .addListenerForSingleValueEvent(new ValueEventListener() {
                    @Override public void onDataChange(@NonNull DataSnapshot snap) {
                        String contact = safe(snap.child("contactNumber").getValue(String.class));
                        String diag = safe(snap.child("diagnosis").getValue(String.class));
                        String ward = safe(snap.child("wardRoom").getValue(String.class));
                        String name = safe(snap.child("name").getValue(String.class));
                        int age = getIntFlex(snap.child("age"));
                        String gender = safe(snap.child("gender").getValue(String.class));

                        if (!contact.isEmpty()) tvContactNumber.setText(contact);
                        if (!diag.isEmpty()) tvDiagnosis.setText(diag);
                        if (!ward.isEmpty()) tvWardRoom.setText(ward);
                        if (!name.isEmpty()) tvPatientName.setText(name);
                        if (!TextUtils.isEmpty(pid)) {
                            tvPatientDetails.setText(pid + " • " + (age > 0 ? age + "y" : "N/A") + (gender.isEmpty() ? "" : ", " + gender));
                        }
                    }
                    @Override public void onCancelled(@NonNull DatabaseError error) { }
                });
    }

    private void fetchLabHistory() {
        if (rvLabHistory == null || TextUtils.isEmpty(patientId)) return;
        FirebaseDatabase.getInstance()
                .getReference("lab_history")
                .child(patientId)
                .addListenerForSingleValueEvent(new ValueEventListener() {
                    @Override public void onDataChange(@NonNull DataSnapshot snapshot) {
                        List<HistoryEntry> list = new ArrayList<>();
                        for (DataSnapshot child : snapshot.getChildren()) {
                            HistoryEntry e = new HistoryEntry();
                            e.id = child.getKey();
                            Long ts = child.child("timestampMs").getValue(Long.class);
                            e.timestampMs = ts != null ? ts : 0L;
                            e.timestampRaw = child.child("timestamp").getValue(String.class);
                            e.orderId = child.child("orderId").getValue(String.class);
                            e.labTech = child.child("labTechnicianId").getValue(String.class);
                            e.rows = parseRows(child);
                            if (!e.rows.isEmpty()) list.add(e);
                        }
                        java.util.Collections.sort(list, (a, b) -> Long.compare(b.timestampMs, a.timestampMs));
                        if (labHistoryAdapter != null) labHistoryAdapter.setItems(list);
                        if (tvLabHistoryEmpty != null) tvLabHistoryEmpty.setVisibility(list.isEmpty() ? View.VISIBLE : View.GONE);
                        rvLabHistory.setVisibility(list.isEmpty() ? View.GONE : View.VISIBLE);
                    }
                    @Override public void onCancelled(@NonNull DatabaseError error) { }
                });
    }

    private List<TestResultRow> parseRows(@NonNull DataSnapshot snapshot) {
        List<TestResultRow> rows = new ArrayList<>();
        DataSnapshot listNode = snapshot.child("resultsList");
        if (listNode.exists()) {
            for (DataSnapshot r : listNode.getChildren()) {
                String name = r.child("testName").getValue(String.class);
                String val = r.child("value").getValue(String.class);
                String unit = r.child("unit").getValue(String.class);
                String cat = r.child("category").getValue(String.class);
                String alert = r.child("alertMessage").getValue(String.class);
                String range = r.child("normalRange").getValue(String.class);
                if (!TextUtils.isEmpty(name) && !TextUtils.isEmpty(val)) {
                    rows.add(new TestResultRow(name, val, unit, cat, alert, range));
                }
            }
        } else {
            rows.addAll(buildRowsFromMap(snapshot));
        }
        return rows;
    }

    private List<TestResultRow> buildRowsFromMap(@NonNull DataSnapshot node) {
        List<TestResultRow> rows = new ArrayList<>();
        DataSnapshot resultsNode = node.child("results");
        if (!resultsNode.exists()) return rows;
        DataSnapshot unitsNode = node.child("units");
        DataSnapshot normalNode = node.child("normalRanges");
        DataSnapshot crit = node.child("criticalFlags");
        DataSnapshot warn = node.child("warningFlags");
        for (DataSnapshot r : resultsNode.getChildren()) {
            String name = r.getKey();
            String val = r.getValue(String.class);
            if (name == null || val == null) continue;
            String unit = unitsNode.child(name).getValue(String.class);
            String range = normalNode.child(name).getValue(String.class);
            String cat = "";
            if (Boolean.TRUE.equals(crit.child(name).getValue(Boolean.class))) cat = "CRITICAL";
            else if (Boolean.TRUE.equals(warn.child(name).getValue(Boolean.class))) cat = "HIGH";
            rows.add(new TestResultRow(name, val, unit, cat, "", range));
        }
        return rows;
    }

    private String formatHistoryTime(long tsMs) {
        Calendar cal = Calendar.getInstance();
        cal.setTimeInMillis(tsMs);
        Calendar now = Calendar.getInstance();
        java.text.SimpleDateFormat timeFmt = new java.text.SimpleDateFormat("h:mm a", Locale.getDefault());
        java.text.SimpleDateFormat dateFmt = new java.text.SimpleDateFormat("MMM dd", Locale.getDefault());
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

    // Models
    private static class TestResultRow {
        final String testName, value, unit, category, alertMessage, normalRange;
        TestResultRow(String t, String v, String u, String c, String a, String n) {
            testName = t == null ? "" : t;
            value = v == null ? "" : v;
            unit = u == null ? "" : u;
            category = c == null ? "" : c;
            alertMessage = a == null ? "" : a;
            normalRange = n == null ? "" : n;
        }
    }


    private static class HistoryEntry {
        String id;
        long timestampMs;
        String timestampRaw;
        String orderId;
        String labTech;
        List<TestResultRow> rows = new ArrayList<>();
    }

    private class LabHistoryAdapter extends RecyclerView.Adapter<LabHistoryAdapter.VH> {
        private final List<HistoryEntry> items = new ArrayList<>();
        void setItems(List<HistoryEntry> list) { items.clear(); if (list != null) items.addAll(list); notifyDataSetChanged(); }
        @NonNull @Override public VH onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            View v = LayoutInflater.from(parent.getContext()).inflate(R.layout.item_test_history_entry, parent, false);
            return new VH(v);
        }
        @Override public void onBindViewHolder(@NonNull VH holder, int position) { holder.bind(items.get(position)); }
        @Override public int getItemCount() { return items.size(); }
        class VH extends RecyclerView.ViewHolder {
            final TextView header, source, raw, summary, toggle;
            final android.widget.LinearLayout details;
            VH(@NonNull View itemView) {
                super(itemView);
                header = itemView.findViewById(R.id.tv_history_header);
                source = itemView.findViewById(R.id.tv_history_source);
                raw = itemView.findViewById(R.id.tv_history_raw);
                summary = itemView.findViewById(R.id.tv_history_summary);
                toggle = itemView.findViewById(R.id.btn_history_toggle);
                details = itemView.findViewById(R.id.ll_history_details);
            }
            void bind(HistoryEntry e) {
                header.setText(formatHistoryTime(e.timestampMs));
                String src = "";
                if (!TextUtils.isEmpty(e.orderId)) src = "Order " + e.orderId;
                source.setText(TextUtils.isEmpty(src) ? "Lab report" : src);
                raw.setText(e.timestampRaw != null ? e.timestampRaw : "");
                summary.setText(buildSummary(e.rows));
                details.setVisibility(View.GONE);
                toggle.setText("View details");
                View.OnClickListener t = v -> toggleDetails(e);
                toggle.setOnClickListener(t);
                itemView.setOnClickListener(t);
            }
            private void toggleDetails(HistoryEntry e) {
                boolean show = details.getVisibility() != View.VISIBLE;
                details.setVisibility(show ? View.VISIBLE : View.GONE);
                toggle.setText(show ? "Hide details" : "View details");
                if (show) {
                    details.removeAllViews();
                    LayoutInflater inf = LayoutInflater.from(details.getContext());
                    for (TestResultRow r : e.rows) {
                        View row = inf.inflate(R.layout.item_result_row_detailed, details, false);
                        ((TextView) row.findViewById(R.id.tvResultName)).setText(r.testName);
                        ((TextView) row.findViewById(R.id.tvResultValue)).setText(r.value);
                        ((TextView) row.findViewById(R.id.tvResultUnit)).setText(r.unit);
                        ((TextView) row.findViewById(R.id.tvResultRange)).setText(r.normalRange);
                        TextView c = row.findViewById(R.id.tvResultComment);
                        if (TextUtils.isEmpty(r.alertMessage)) c.setVisibility(View.GONE); else {
                            c.setVisibility(View.VISIBLE);
                            c.setText(r.alertMessage);
                        }
                        details.addView(row);
                    }
                }
            }
            private String buildSummary(List<TestResultRow> rows) {
                if (rows == null || rows.isEmpty()) return "No results";
                StringBuilder sb = new StringBuilder();
                int n = Math.min(2, rows.size());
                for (int i = 0; i < n; i++) {
                    TestResultRow r = rows.get(i);
                    if (i > 0) sb.append("  •  ");
                    sb.append(r.testName).append(": ").append(r.value);
                    if (!TextUtils.isEmpty(r.unit)) sb.append(" ").append(r.unit);
                }
                if (rows.size() > 2) sb.append("  +").append(rows.size() - 2).append(" more");
                return sb.toString();
            }
        }
    }

    private static String safe(String s) { return s == null ? "" : s.trim(); }
    private int getIntFlex(@NonNull DataSnapshot snap) {
        Object v = snap.getValue();
        if (v instanceof Long) return ((Long) v).intValue();
        if (v instanceof Integer) return (Integer) v;
        if (v instanceof String) { try { return Integer.parseInt(((String)v).trim()); } catch (Exception ignored) {} }
        return 0;
    }
}
