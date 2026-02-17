package com.pulsegrid.app;

import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.os.Bundle;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.CompoundButton;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.bottomsheet.BottomSheetDialogFragment;
import com.google.android.material.card.MaterialCardView;
import com.google.android.material.checkbox.MaterialCheckBox;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

public class OrderLabsBottomSheet extends BottomSheetDialogFragment {

    public interface Listener {
        void onLabsOrdered(List<String> selectedTests, String testsOrderedCsv);
    }

    private Listener listener;
    public void setListener(Listener l) { this.listener = l; }

    private final Set<String> selected = new LinkedHashSet<>();

    // ✅ Keep strings aligned with subtitleFor() cases
    private final Map<String, List<String>> catalog = new LinkedHashMap<String, List<String>>() {{
        put("Hematology", Arrays.asList(
                "Complete Blood Count (CBC)",
                "ESR",
                "Blood Grouping"
        ));
        put("Biochemistry", Arrays.asList(
                "Electrolytes",
                "Basic Chemistry",
                "Renal Function Tests (RFT)",
                "Liver Function Tests (LFT)"
        ));
        put("Microbiology", Arrays.asList(
                "Blood Culture",
                "CSF Culture",
                "TB Smear"
        ));
        put("Coagulation", Arrays.asList(
                "PT",
                "INR",
                "APTT"
        ));
        put("Cytology", Arrays.asList(
                "Malignant Cells",
                "Pathogens on Smear"
        ));
        put("ABG", Arrays.asList(
                "pH",
                "pCO₂",
                "pO₂"
        ));
        put("Radiology", Arrays.asList(
                "Tension Pneumothorax",
                "Pulmonary Embolism",
                "Aortic Dissection",
                "New Pneumoperitoneum",
                "Pulmonary Edema"
        ));
    }};

    private TextView tvHeader;
    private TextView tvMeta;
    private RecyclerView rv;
    private View btnCancel;
    private View btnAssign;

    private final List<Row> rows = new ArrayList<>();
    private LabsAdapter adapter;

    public static OrderLabsBottomSheet newInstance(@Nullable String patientName, @Nullable String caseId) {
        OrderLabsBottomSheet s = new OrderLabsBottomSheet();
        Bundle b = new Bundle();
        b.putString("patientName", patientName);
        b.putString("caseId", caseId);
        s.setArguments(b);
        return s;
    }

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup parent, @Nullable Bundle savedInstanceState) {
        // Must have: tv_labs_header, tv_labs_meta, rv_tests, btnLabsCancel, btnLabsAssign
        return inflater.inflate(R.layout.bottom_sheet_order_labs, parent, false);
    }

    @Override
    public void onViewCreated(@NonNull View v, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(v, savedInstanceState);

        tvHeader = v.findViewById(R.id.tv_labs_header);
        tvMeta   = v.findViewById(R.id.tv_labs_meta);
        rv       = v.findViewById(R.id.rv_tests);
        btnCancel = v.findViewById(R.id.btnLabsCancel);
        btnAssign = v.findViewById(R.id.btnLabsAssign);

        if (tvHeader != null) {
            tvHeader.setText("Order labs");
            tvHeader.setTextColor(Color.WHITE);
        }

        String pName = "";
        String cId = "";
        if (getArguments() != null) {
            pName = safeStr(getArguments().getString("patientName"));
            cId   = safeStr(getArguments().getString("caseId"));
        }

        if (tvMeta != null) {
            if (!TextUtils.isEmpty(pName) && !TextUtils.isEmpty(cId)) tvMeta.setText(pName + " • Case " + cId);
            else if (!TextUtils.isEmpty(pName)) tvMeta.setText(pName);
            else if (!TextUtils.isEmpty(cId)) tvMeta.setText("Case " + cId);
            else tvMeta.setText("Select tests");
            tvMeta.setTextColor(0xFFCBD5E1);
        }

        if (btnCancel != null) btnCancel.setOnClickListener(x -> dismiss());

        if (btnAssign != null) {
            btnAssign.setOnClickListener(x -> {
                if (selected.isEmpty()) {
                    Toast.makeText(requireContext(), "Select at least one test", Toast.LENGTH_SHORT).show();
                    return;
                }
                List<String> list = new ArrayList<>(selected);
                String csv = joinCsv(list);
                if (listener != null) listener.onLabsOrdered(list, csv);
                dismiss();
            });
        }

        buildRows();

        adapter = new LabsAdapter(rows, selected);
        if (rv != null) {
            rv.setLayoutManager(new LinearLayoutManager(requireContext()));
            rv.setAdapter(adapter);
        }
    }

    // ---------------- rows ----------------

    private void buildRows() {
        rows.clear();
        for (String category : catalog.keySet()) {
            rows.add(Row.header(category));
            List<String> tests = catalog.get(category);
            if (tests == null) continue;
            for (String test : tests) {
                rows.add(Row.test(category, test, subtitleFor(test)));
            }
        }
    }

    private static class Row {
        static final int TYPE_HEADER = 0;
        static final int TYPE_TEST = 1;

        final int type;
        final String category;
        final String test;
        final String subtitle;

        private Row(int type, String category, String test, String subtitle) {
            this.type = type;
            this.category = category;
            this.test = test;
            this.subtitle = subtitle;
        }

        static Row header(String category) { return new Row(TYPE_HEADER, category, "", ""); }
        static Row test(String category, String test, String subtitle) { return new Row(TYPE_TEST, category, test, subtitle); }
    }

    // ---------------- adapter (NO item XML) ----------------

    private class LabsAdapter extends RecyclerView.Adapter<RecyclerView.ViewHolder> {

        private final List<Row> rows;
        private final Set<String> selected;

        LabsAdapter(List<Row> rows, Set<String> selected) {
            this.rows = rows;
            this.selected = selected;
        }

        @Override public int getItemViewType(int position) {
            return rows.get(position).type;
        }

        @NonNull
        @Override
        public RecyclerView.ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {

            if (viewType == Row.TYPE_HEADER) {
                TextView tv = new TextView(parent.getContext());
                tv.setLayoutParams(new RecyclerView.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT
                ));
                tv.setPadding(dp(4), dp(16), dp(4), dp(6));
                tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
                tv.setTypeface(Typeface.DEFAULT_BOLD);
                tv.setTextColor(Color.WHITE);
                return new HeaderVH(tv);
            }

            View view = LayoutInflater.from(parent.getContext())
                    .inflate(R.layout.item_lab_test, parent, false);
            return new TestVH(view);
        }


        @Override
        public void onBindViewHolder(@NonNull RecyclerView.ViewHolder holder, int position) {
            Row r = rows.get(position);

            if (holder instanceof HeaderVH) {
                ((HeaderVH) holder).tv.setText(r.category);
                return;
            }

            TestVH h = (TestVH) holder;

            h.cb.setOnCheckedChangeListener(null);
            h.cb.setText(r.test);
            h.cb.setChecked(selected.contains(r.test));

            if (TextUtils.isEmpty(r.subtitle)) {
                h.tvSub.setVisibility(View.GONE);
            } else {
                h.tvSub.setVisibility(View.VISIBLE);
                h.tvSub.setText(r.subtitle);
            }

            h.itemView.setOnClickListener(v ->
                    h.cb.setChecked(!h.cb.isChecked())
            );

            h.cb.setOnCheckedChangeListener((CompoundButton buttonView, boolean isChecked) -> {
                if (isChecked) selected.add(r.test);
                else selected.remove(r.test);
            });
        }



        @Override
        public int getItemCount() { return rows.size(); }

        class HeaderVH extends RecyclerView.ViewHolder {
            final TextView tv;
            HeaderVH(@NonNull View itemView) {
                super(itemView);
                tv = (TextView) itemView;
            }
        }

        class TestVH extends RecyclerView.ViewHolder {
            final MaterialCheckBox cb;
            final TextView tvSub;

            TestVH(@NonNull View itemView) {
                super(itemView);
                cb = itemView.findViewById(R.id.cbTest);
                tvSub = itemView.findViewById(R.id.tvSub);
            }
        }

    }

    // ---------------- subtitles ----------------

    private String subtitleFor(String testName) {
        switch (testName) {
            case "Complete Blood Count (CBC)": return "Full blood cell analysis";
            case "ESR": return "Erythrocyte sedimentation rate";
            case "Blood Grouping": return "ABO and Rh typing";

            case "Electrolytes": return "Electrolyte panel";
            case "Basic Chemistry": return "Basic metabolic panel";
            case "Renal Function Tests (RFT)": return "Renal panel";
            case "Liver Function Tests (LFT)": return "Liver panel";

            case "Blood Culture": return "Sterile site culture";
            case "CSF Culture": return "CSF microbial analysis";
            case "TB Smear": return "Tuberculosis screening";

            case "PT": return "Prothrombin time";
            case "INR": return "International normalized ratio";
            case "APTT": return "Activated partial thromboplastin time";

            case "Malignant Cells": return "Cytology for malignancy";
            case "Pathogens on Smear": return "Microbial smear analysis";

            case "pH": return "Arterial blood gas pH";
            case "pCO₂": return "Arterial carbon dioxide";
            case "pO₂": return "Arterial oxygen";

            case "Tension Pneumothorax": return "Chest imaging finding";
            case "Pulmonary Embolism": return "CT angiogram finding";
            case "Aortic Dissection": return "Imaging for aortic tear";
            case "New Pneumoperitoneum": return "Free air under diaphragm";
            case "Pulmonary Edema": return "Fluid overload on imaging";
            default: return "";
        }
    }

    // ---------------- helpers ----------------

    private String joinCsv(List<String> list) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < list.size(); i++) {
            sb.append(list.get(i));
            if (i < list.size() - 1) sb.append(", ");
        }
        return sb.toString();
    }

    private int dp(int v) {
        float d = requireContext().getResources().getDisplayMetrics().density;
        return Math.round(v * d);
    }

    private static String safeStr(@Nullable String s) {
        return s == null ? "" : s;
    }
}
