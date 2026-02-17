package com.pulsegrid.app;

import android.os.Bundle;
import android.util.Log;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;

import com.google.android.material.card.MaterialCardView;

import java.util.ArrayList;
import java.util.List;

public class LabCategoryFragment extends Fragment {

    private ImageView btnBack;

    private MaterialCardView cardHematology;
    private MaterialCardView cardBiochemistry;
    private MaterialCardView cardMicrobiology;
    private MaterialCardView cardCoagulation;
    private MaterialCardView cardCytology;
    private MaterialCardView cardAbg;
    private MaterialCardView cardRadiology;

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle savedInstanceState) {
        View view = inflater.inflate(R.layout.fragment_lab_category, container, false);

        btnBack = view.findViewById(R.id.btnBack);

        cardHematology = view.findViewById(R.id.card_hematology);
        cardBiochemistry = view.findViewById(R.id.card_biochemistry);
        cardMicrobiology = view.findViewById(R.id.card_microbiology);
        cardCoagulation = view.findViewById(R.id.card_coagulation);
        cardCytology = view.findViewById(R.id.card_cytology);
        cardAbg = view.findViewById(R.id.card_abg);
        cardRadiology = view.findViewById(R.id.card_radiology);

        return view;
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);

        if (btnBack != null) {
            btnBack.setOnClickListener(v -> requireActivity().getSupportFragmentManager().popBackStack());
        }

        Bundle args = getArguments();
        String patientId = args != null ? args.getString("patientId", "") : "";
        String patientName = args != null ? args.getString("patientName", "") : "";
        int patientAge = args != null ? args.getInt("patientAge", 0) : 0;
        String patientGender = args != null ? args.getString("patientGender", "") : "";
        String photoUrl = args != null ? args.getString("photoUrl", "") : "";
        String testsOrdered = args != null ? args.getString("testsOrdered", "") : "";
        String doctorId = args != null ? args.getString("doctorId", "") : "";
        String doctorName = args != null ? args.getString("doctorName", "") : "";

        Log.d("LabCategoryFragment", "Received patientId=" + patientId + ", doctorId=" + doctorId);
        if (patientId.isEmpty()) Log.e("LabCategoryFragment", "Patient ID is empty");

        List<MaterialCardView> categoryCards = new ArrayList<>();
        List<String> categories = new ArrayList<>();

        categoryCards.add(cardHematology);  categories.add("Hematology");
        categoryCards.add(cardBiochemistry); categories.add("Biochemistry");
        categoryCards.add(cardMicrobiology); categories.add("Microbiology");
        categoryCards.add(cardCoagulation);  categories.add("Coagulation");
        categoryCards.add(cardCytology);     categories.add("Cytology");
        categoryCards.add(cardAbg);          categories.add("ABG");
        categoryCards.add(cardRadiology);    categories.add("Radiology");

        for (int i = 0; i < categoryCards.size(); i++) {
            MaterialCardView card = categoryCards.get(i);
            String category = categories.get(i);

            if (card == null) {
                Log.w("LabCategoryFragment", "Card is null for category: " + category + " (check XML id)");
                continue;
            }

            card.setOnClickListener(v -> {
                Bundle bundle = new Bundle();
                bundle.putString("patientId", patientId);
                bundle.putString("patientName", patientName);
                bundle.putInt("patientAge", patientAge);
                bundle.putString("patientGender", patientGender);
                bundle.putString("photoUrl", photoUrl);
                bundle.putString("testsOrdered", testsOrdered);
                bundle.putString("doctorId", doctorId);
                bundle.putString("doctorName", doctorName);
                bundle.putString("category", category);

                Log.d("LabCategoryFragment", "Navigating to LabTestEntryFragment category=" + category + " patientId=" + patientId);

                LabTestEntryFragment fragment = new LabTestEntryFragment();
                fragment.setArguments(bundle);

                requireActivity().getSupportFragmentManager().beginTransaction()
                        .replace(R.id.fragment_container, fragment)
                        .addToBackStack(null)
                        .commit();
            });
        }
    }
}
