package com.pulsegrid.app.audit;

import android.os.Bundle;
import android.text.TextUtils;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.Spinner;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.pulsegrid.app.R;

import java.util.ArrayList;
import java.util.List;

public class AuditTrailFragment extends Fragment {

    private static final String ARG_PATIENT_ID = "arg_patient_id";

    private AuditStore store;
    private AuditTrailAdapter adapter;
    private Spinner typeFilter;
    private TextView emptyView;
    private String patientId;

    public static AuditTrailFragment newInstance(@Nullable String patientId) {
        AuditTrailFragment f = new AuditTrailFragment();
        Bundle b = new Bundle();
        b.putString(ARG_PATIENT_ID, patientId);
        f.setArguments(b);
        return f;
    }

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle savedInstanceState) {
        return inflater.inflate(R.layout.fragment_audit_trail, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        patientId = getArguments() != null ? getArguments().getString(ARG_PATIENT_ID, "") : "";

        store = new AuditStore(requireContext());
        adapter = new AuditTrailAdapter();

        RecyclerView rv = view.findViewById(R.id.rvAuditTrail);
        rv.setLayoutManager(new LinearLayoutManager(requireContext()));
        rv.setAdapter(adapter);

        typeFilter = view.findViewById(R.id.spinnerType);
        emptyView = view.findViewById(R.id.tvAuditEmpty);

        ArrayAdapter<String> spinAdapter = new ArrayAdapter<>(
                requireContext(),
                android.R.layout.simple_spinner_dropdown_item,
                typeLabels());
        typeFilter.setAdapter(spinAdapter);
        typeFilter.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override
            public void onItemSelected(AdapterView<?> parent, View view, int position, long id) {
                refresh();
            }

            @Override
            public void onNothingSelected(AdapterView<?> parent) { }
        });

        refresh();
    }

    private void refresh() {
        AuditEvent.Type type = selectedType();
        List<AuditEvent> list = store.load(patientId, type);
        adapter.setItems(list);
        emptyView.setVisibility(list.isEmpty() ? View.VISIBLE : View.GONE);
    }

    private AuditEvent.Type selectedType() {
        int pos = typeFilter.getSelectedItemPosition();
        if (pos <= 0) return null; // All
        return AuditEvent.Type.values()[pos - 1];
    }

    private List<String> typeLabels() {
        List<String> labels = new ArrayList<>();
        labels.add("All events");
        for (AuditEvent.Type t : AuditEvent.Type.values()) {
            switch (t) {
                case LAB_REPORT_SUBMITTED: labels.add("Lab submitted"); break;
                case PREDICTION_COMPUTED: labels.add("Prediction computed"); break;
                case CRITICAL_ALERT_TRIGGERED: labels.add("Critical alert"); break;
                case DOCTOR_ACKNOWLEDGED: labels.add("Doctor acknowledged"); break;
                case DOCTOR_RESOLVED: labels.add("Doctor resolved"); break;
                default: labels.add(t.name());
            }
        }
        return labels;
    }
}
