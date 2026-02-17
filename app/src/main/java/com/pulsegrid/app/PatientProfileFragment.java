package com.pulsegrid.app;

import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;
import android.content.SharedPreferences;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import com.google.android.material.button.MaterialButton;

public class PatientProfileFragment extends Fragment {

    private static final String ARG_PATIENT = "arg_patient";
    private static final String ARG_DOCTOR = "arg_doctor";
    private static final String PREF_NAME = "UserPrefs";

    public static PatientProfileFragment newInstance(String patientId, String doctorId) {
        PatientProfileFragment fragment = new PatientProfileFragment();
        Bundle args = new Bundle();
        args.putString(ARG_PATIENT, patientId);
        args.putString(ARG_DOCTOR, doctorId);
        fragment.setArguments(args);
        return fragment;
    }

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle savedInstanceState) {
        return inflater.inflate(R.layout.fragment_patient_profile, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        String patientId = getArguments() != null ? getArguments().getString(ARG_PATIENT, "") : "";
        String doctorId = getArguments() != null ? getArguments().getString(ARG_DOCTOR, "") : "";

        TextView tvPatientId = view.findViewById(R.id.tvProfilePatientId);
        TextView tvDoctorId = view.findViewById(R.id.tvProfileDoctorId);
        TextView tvProfileName = view.findViewById(R.id.tvProfileName);
        TextView tvProfileStatus = view.findViewById(R.id.tvProfileStatus);
        MaterialButton btnLogout = view.findViewById(R.id.btnPatientLogout);

        SharedPreferences prefs = requireContext().getSharedPreferences(PREF_NAME, requireContext().MODE_PRIVATE);

        tvPatientId.setText(patientId);
        tvDoctorId.setText(doctorId);
        if (tvProfileName != null) tvProfileName.setText("Patient " + (patientId.isEmpty() ? "" : patientId));
        if (tvProfileStatus != null) tvProfileStatus.setText("Status • Active");

        btnLogout.setOnClickListener(v -> {
            prefs.edit().clear().apply();
            try { com.google.firebase.auth.FirebaseAuth.getInstance().signOut(); } catch (Exception ignored) {}
            startActivity(new Intent(requireContext(), LoginActivity.class));
            requireActivity().finish();
        });

        TranslationManager.apply(view, requireContext());
    }

    private SharedPreferences prefs;
    private SharedPreferences.OnSharedPreferenceChangeListener langListener;
    private TranslationManager.LangListener tmLangListener;

    @Override
    public void onStart() {
        super.onStart();
        if (prefs == null) {
            prefs = requireContext().getSharedPreferences(PREF_NAME, android.content.Context.MODE_PRIVATE);
        }
        if (langListener == null) {
            langListener = (sp, key) -> {
                if ("patient_lang".equals(key)) {
                    if (getView() != null) TranslationManager.apply(getView(), requireContext());
                }
            };
        }
        prefs.registerOnSharedPreferenceChangeListener(langListener);
        if (tmLangListener == null) {
            tmLangListener = lang -> {
                if (!isAdded()) return;
                if (getView() != null) TranslationManager.apply(getView(), requireContext());
            };
        }
        TranslationManager.addLangListener(tmLangListener);
    }

    @Override
    public void onStop() {
        super.onStop();
        if (prefs != null && langListener != null) {
            prefs.unregisterOnSharedPreferenceChangeListener(langListener);
        }
        if (tmLangListener != null) {
            TranslationManager.removeLangListener(tmLangListener);
        }
    }
}
