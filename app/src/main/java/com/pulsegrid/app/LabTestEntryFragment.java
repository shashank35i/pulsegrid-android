package com.pulsegrid.app;

import static com.pulsegrid.app.TestEntryPlaceholderFragment.getParameterNamesForTestCard;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.text.TextUtils;
import android.util.Log;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.RadioButton;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.fragment.app.Fragment;

import com.google.android.material.button.MaterialButton;
import com.google.android.material.card.MaterialCardView;
import com.google.firebase.database.DatabaseReference;
import com.google.firebase.database.FirebaseDatabase;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

public class LabTestEntryFragment extends Fragment {

    private static final String TAG = "LabTestEntryFragment";

    private TextView tvTitle;
    private ImageButton btnBack;
    private MaterialButton btnProceed;

    private String labTechId;
    private String orderId;
    private String caseId;

    private String patientId;
    private String patientName;
    private int patientAge;
    private String patientGender;
    private String photoUrl;
    private String testsOrdered;
    private String doctorId;
    private String doctorName;

    private final Set<String> selectedTests = new HashSet<>();
    private final List<String> orderedTests = new ArrayList<>();

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        View view = inflater.inflate(R.layout.fragment_lab_test_entry, container, false);
        tvTitle = view.findViewById(R.id.title);
        btnBack = view.findViewById(R.id.btnBack);
        btnProceed = view.findViewById(R.id.btn_proceed);
        return view;
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);

        Bundle args = getArguments();
        if (args == null) {
            tvTitle.setText("Error: Missing order");
            btnProceed.setEnabled(false);
            return;
        }

        // Required for workflow
        orderId = args.getString("orderId", "");
        labTechId = args.getString("labTechId", "");
        caseId = args.getString("caseId", "");

        if (labTechId == null || labTechId.trim().isEmpty()) {
            labTechId = getCurrentUserId(requireContext());
        }

        patientId = args.getString("patientId", "");
        patientName = args.getString("patientName", "");
        patientAge = args.getInt("patientAge", 0);
        patientGender = args.getString("patientGender", "");
        photoUrl = args.getString("photoUrl", "");

        doctorId = args.getString("doctorId", "");
        doctorName = args.getString("doctorName", "");

        testsOrdered = args.getString("testsOrdered", "");

        // Also support passing an explicit list
        ArrayList<String> list = args.getStringArrayList("orderedTests");
        if (list != null && !list.isEmpty()) {
            orderedTests.addAll(list);
        } else {
            orderedTests.addAll(parseTestsOrdered(testsOrdered));
        }

        tvTitle.setText("Ordered Tests");

        btnBack.setOnClickListener(v -> requireActivity().getSupportFragmentManager().popBackStack());

        LinearLayout testContainer = view.findViewById(R.id.test_selection_container);
        TextView sectionLabel = view.findViewById(R.id.section_label);

        testContainer.removeAllViews();
        sectionLabel.setVisibility(View.VISIBLE);
        testContainer.setVisibility(View.VISIBLE);

        if (orderedTests.isEmpty()) {
            sectionLabel.setText("No tests in this order");
            btnProceed.setEnabled(false);
            btnProceed.setVisibility(View.GONE);
            return;
        } else {
            sectionLabel.setText("Select tests to perform");
        }

        // Mark order IN_PROGRESS when opened (only if NEW/ORDERED)

        for (String test : orderedTests) {
            addTestCard(testContainer, test);
        }

        btnProceed.setVisibility(View.GONE);
        btnProceed.setOnClickListener(v -> proceedToTestEntry());

        // Default behavior: none selected until user taps
        updateProceedButtonVisibility();
    }


    private void addTestCard(LinearLayout testContainer, String testNameRaw) {
        String testName = (testNameRaw == null) ? "" : testNameRaw.trim();
        if (testName.isEmpty()) return;

        LayoutInflater inflater = LayoutInflater.from(requireContext());
        View cardView = inflater.inflate(R.layout.item_test_card, testContainer, false);

        MaterialCardView card = cardView.findViewById(R.id.card_view);
        TextView tvTitle = cardView.findViewById(R.id.tv_test_title);
        TextView tvSubtitle = cardView.findViewById(R.id.tv_test_sub);
        LinearLayout chipsLayout = cardView.findViewById(R.id.chips_container);
        RadioButton radioButton = cardView.findViewById(R.id.rb_test);

        tvTitle.setText(testName);
        radioButton.setId(View.generateViewId());
        try {
            radioButton.setButtonTintList(ContextCompat.getColorStateList(requireContext(), R.color.ink_400));
        } catch (Exception ignored) { }

        radioButton.setOnClickListener(v -> handleTestSelection(testName, radioButton.getId()));
        card.setOnClickListener(v -> radioButton.performClick());

        // subtitle mapping (your switch)
        tvSubtitle.setText(getTestSubtitle(testName));

        // chips from parameters mapping (your previous mapping)
        List<String> parameterNames = getParametersForTest(testName);
        addChipsForTest(chipsLayout, parameterNames);

        testContainer.addView(cardView);
    }

    private String getTestSubtitle(String testName) {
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
        }
        return "";
    }

    private void handleTestSelection(String testName, int radioButtonId) {
        RadioButton rb = requireView().findViewById(radioButtonId);
        if (rb != null && rb.isChecked()) {
            selectedTests.add(testName);
        } else {
            selectedTests.remove(testName);
        }
        updateProceedButtonVisibility();
    }

    private void updateProceedButtonVisibility() {
        btnProceed.setVisibility(selectedTests.isEmpty() ? View.GONE : View.VISIBLE);
    }

    private void proceedToTestEntry() {
        Bundle bundle = new Bundle();

        // carry order context
        bundle.putString("orderId", orderId);
        bundle.putString("caseId", caseId);
        bundle.putString("labTechId", labTechId);

        // patient context
        bundle.putString("patientId", patientId);
        bundle.putString("patientName", patientName);
        bundle.putInt("patientAge", patientAge);
        bundle.putString("patientGender", patientGender);
        bundle.putString("photoUrl", photoUrl);

        // doctor context
        bundle.putString("doctorId", doctorId);
        bundle.putString("doctorName", doctorName);

        // ✅ CRITICAL: pass selected tests explicitly
        bundle.putStringArrayList("selectedTests", new ArrayList<>(selectedTests));

        // optional display string
        bundle.putString("testsOrdered", TextUtils.join(", ", selectedTests));

        Log.d(TAG, "Proceed → TestEntry selectedTests=" + selectedTests);

        TestEntryPlaceholderFragment fragment = new TestEntryPlaceholderFragment();
        fragment.setArguments(bundle);

        requireActivity().getSupportFragmentManager()
                .beginTransaction()
                .replace(R.id.fragment_container, fragment)
                .addToBackStack(null)
                .commit();
    }
    @NonNull
    private List<TestEntryPlaceholderFragment.TestParameter> loadParametersForCategory(@Nullable String ignoredCategory) {

        List<TestEntryPlaceholderFragment.TestParameter> out = new ArrayList<>();

        // ✅ build parameters ONLY from selected tests
        if (selectedTests == null || selectedTests.isEmpty()) {
            Log.w(TAG, "No selected tests → no parameters");
            return out;
        }

        for (String testName : selectedTests) {
            List<String> paramNames = getParameterNamesForTestCard(testName);

            for (String param : paramNames) {
                if (TextUtils.isEmpty(param)) continue;

                out.add(TestEntryPlaceholderFragment.defaultParam(param));
            }
        }

        Log.d(TAG, "Loaded parameters count=" + out.size());
        return out;
    }


    // --------- Test parsing ---------

    private List<String> parseTestsOrdered(String raw) {
        List<String> out = new ArrayList<>();
        if (raw == null) return out;

        // support comma/semicolon/newline separated
        String normalized = raw.replace("\n", ",").replace(";", ",");
        String[] parts = normalized.split(",");
        for (String p : parts) {
            if (p == null) continue;
            String t = p.trim();
            if (!t.isEmpty()) out.add(t);
        }
        return out;
    }

    // --------- Chips UI (same style) ---------

    private TextView createChip(String text, boolean outlineStyle) {
        TextView chip = new TextView(requireContext());
        float d = getResources().getDisplayMetrics().density;
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                (int) (28 * d)
        );
        lp.setMargins(0, 0, (int) (8 * d), 0);
        chip.setLayoutParams(lp);
        chip.setText(text);
        chip.setTextSize(11);
        try {
            chip.setTextColor(ContextCompat.getColor(requireContext(), R.color.ink_400));
        } catch (Exception ignored) { }
        chip.setGravity(Gravity.CENTER);
        chip.setPadding((int) (10 * d), 0, (int) (10 * d), 0);
        chip.setBackgroundResource(outlineStyle ? R.drawable.bg_chip_outline_dark : R.drawable.bg_chip_pill_dark);
        chip.setClickable(false);
        chip.setFocusable(false);
        return chip;
    }

    private void addChipsForTest(LinearLayout chipsContainer, List<String> parameterNames) {
        chipsContainer.removeAllViews();
        if (parameterNames == null || parameterNames.isEmpty()) return;

        int maxVisibleChips = 3;
        float d = getResources().getDisplayMetrics().density;

        final List<TextView> allChips = new ArrayList<>();
        for (String paramName : parameterNames) {
            if (paramName != null && !paramName.trim().isEmpty()) {
                allChips.add(createChip(paramName.trim(), false));
            }
        }
        if (allChips.isEmpty()) return;

        LinearLayout firstRow = new LinearLayout(requireContext());
        firstRow.setOrientation(LinearLayout.HORIZONTAL);
        firstRow.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
        ));
        for (int i = 0; i < Math.min(maxVisibleChips, allChips.size()); i++) {
            firstRow.addView(allChips.get(i));
        }
        chipsContainer.addView(firstRow);

        if (allChips.size() > maxVisibleChips) {
            final int hiddenCount = allChips.size() - maxVisibleChips;
            TextView moreChip = createChip("+" + hiddenCount + " more", true);

            LinearLayout secondRow = new LinearLayout(requireContext());
            secondRow.setOrientation(LinearLayout.HORIZONTAL);
            LinearLayout.LayoutParams secondLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
            );
            secondLp.setMargins(0, (int) (6 * d), 0, 0);
            secondRow.setLayoutParams(secondLp);
            secondRow.addView(moreChip);
            chipsContainer.addView(secondRow);

            moreChip.setOnClickListener(v -> {
                chipsContainer.removeAllViews();
                WrapLayout wrapLayout = new WrapLayout(requireContext(), (int) (8 * d), (int) (8 * d));
                wrapLayout.setLayoutParams(new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT
                ));

                for (TextView chip : allChips) {
                    if (chip.getParent() instanceof ViewGroup) {
                        ((ViewGroup) chip.getParent()).removeView(chip);
                    }
                    ViewGroup.MarginLayoutParams mlp = new ViewGroup.MarginLayoutParams(
                            ViewGroup.LayoutParams.WRAP_CONTENT,
                            (int) (28 * d)
                    );
                    mlp.setMargins(0, 0, (int) (8 * d), (int) (8 * d));
                    wrapLayout.addView(chip, mlp);
                }
                chipsContainer.addView(wrapLayout);
            });
        }
    }

    // --------- Parameter mapping (your same mapping) ---------

    private List<String> getParametersForTest(String testName) {
        List<String> parameterNames = new ArrayList<>();
        switch (testName) {
            case "Complete Blood Count (CBC)":
                parameterNames.addAll(Arrays.asList("Hemoglobin", "Hematocrit", "Platelets", "WBC", "ANC"));
                break;
            case "ESR":
                parameterNames.add("ESR");
                break;
            case "Blood Grouping":
                parameterNames.addAll(Arrays.asList("ABO Group", "Rh Factor"));
                break;

            case "Electrolytes":
                parameterNames.addAll(Arrays.asList("Sodium", "Potassium", "Calcium (Total)", "Calcium (Ionized)", "Magnesium", "Phosphorus"));
                break;
            case "Basic Chemistry":
                parameterNames.addAll(Arrays.asList("Glucose", "Lactate", "Bicarbonate", "Chloride", "Urea", "Creatinine"));
                break;

            case "Renal Function Tests (RFT)":
                parameterNames.addAll(Arrays.asList("Urea", "Creatinine", "Uric Acid"));
                break;
            case "Liver Function Tests (LFT)":
                parameterNames.addAll(Arrays.asList("Total Bilirubin", "Direct Bilirubin", "AST (SGOT)", "ALT (SGPT)", "ALP", "GGT"));
                break;

            case "Blood Culture":
                parameterNames.add("Blood Culture");
                break;
            case "CSF Culture":
                parameterNames.add("CSF Culture / Gram Stain");
                break;
            case "TB Smear":
                parameterNames.add("TB Smear / NAT");
                break;

            case "PT":
                parameterNames.add("PT");
                break;
            case "INR":
                parameterNames.add("INR");
                break;
            case "APTT":
                parameterNames.add("APTT");
                break;

            case "Malignant Cells":
                parameterNames.add("Malignant Cells");
                break;
            case "Pathogens on Smear":
                parameterNames.add("Pathogens on Smear");
                break;

            case "pH":
                parameterNames.add("pH");
                break;
            case "pCO₂":
                parameterNames.add("pCO₂");
                break;
            case "pO₂":
                parameterNames.add("pO₂");
                break;

            case "Tension Pneumothorax":
                parameterNames.add("Tension Pneumothorax");
                break;
            case "Pulmonary Embolism":
                parameterNames.add("Pulmonary Embolism");
                break;
            case "Aortic Dissection":
                parameterNames.add("Aortic Dissection");
                break;
            case "New Pneumoperitoneum":
                parameterNames.add("New Pneumoperitoneum");
                break;
            case "Pulmonary Edema":
                parameterNames.add("Pulmonary Edema");
                break;

            default:
                break;
        }
        return parameterNames;
    }

    // --------- WrapLayout (your same) ---------

    private static class WrapLayout extends ViewGroup {
        private final int horizontalSpacing;
        private final int verticalSpacing;

        WrapLayout(Context context, int horizontalSpacing, int verticalSpacing) {
            super(context);
            this.horizontalSpacing = horizontalSpacing;
            this.verticalSpacing = verticalSpacing;
        }

        @Override
        protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
            int maxWidth = MeasureSpec.getSize(widthMeasureSpec);
            int widthMode = MeasureSpec.getMode(widthMeasureSpec);
            int widthUsed = getPaddingLeft() + getPaddingRight();
            int heightUsed = getPaddingTop();
            int lineHeight = 0;
            int currentLineWidth = getPaddingLeft();

            for (int i = 0; i < getChildCount(); i++) {
                View child = getChildAt(i);
                if (child.getVisibility() == GONE) continue;
                measureChildWithMargins(child, widthMeasureSpec, 0, heightMeasureSpec, 0);
                ViewGroup.MarginLayoutParams lp = (ViewGroup.MarginLayoutParams) child.getLayoutParams();
                int childWidth = child.getMeasuredWidth() + lp.leftMargin + lp.rightMargin;
                int childHeight = child.getMeasuredHeight() + lp.topMargin + lp.bottomMargin;

                if (currentLineWidth + childWidth + getPaddingRight() > maxWidth && currentLineWidth > getPaddingLeft()) {
                    heightUsed += lineHeight + verticalSpacing;
                    widthUsed = Math.max(widthUsed, currentLineWidth);
                    currentLineWidth = getPaddingLeft();
                    lineHeight = 0;
                }

                currentLineWidth += childWidth + horizontalSpacing;
                lineHeight = Math.max(lineHeight, childHeight);
            }

            heightUsed += lineHeight + getPaddingBottom();
            widthUsed = Math.max(widthUsed, currentLineWidth);
            if (widthMode == MeasureSpec.EXACTLY) widthUsed = maxWidth;

            setMeasuredDimension(resolveSize(widthUsed, widthMeasureSpec), resolveSize(heightUsed, heightMeasureSpec));
        }

        @Override
        protected void onLayout(boolean changed, int l, int t, int r, int b) {
            int lineTop = getPaddingTop();
            int currentLeft = getPaddingLeft();
            int maxWidth = r - l;
            int lineHeight = 0;

            for (int i = 0; i < getChildCount(); i++) {
                View child = getChildAt(i);
                if (child.getVisibility() == GONE) continue;
                ViewGroup.MarginLayoutParams lp = (ViewGroup.MarginLayoutParams) child.getLayoutParams();
                int childWidth = child.getMeasuredWidth();
                int childHeight = child.getMeasuredHeight();

                if (currentLeft + lp.leftMargin + childWidth + lp.rightMargin + getPaddingRight() > maxWidth && currentLeft > getPaddingLeft()) {
                    lineTop += lineHeight + verticalSpacing;
                    currentLeft = getPaddingLeft();
                    lineHeight = 0;
                }

                int left = currentLeft + lp.leftMargin;
                int top = lineTop + lp.topMargin;
                int right = left + childWidth;
                int bottom = top + childHeight;
                child.layout(left, top, right, bottom);

                currentLeft += childWidth + lp.leftMargin + lp.rightMargin + horizontalSpacing;
                lineHeight = Math.max(lineHeight, childHeight + lp.topMargin + lp.bottomMargin);
            }
        }

        @Override
        protected ViewGroup.LayoutParams generateDefaultLayoutParams() {
            return new ViewGroup.MarginLayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
            );
        }

        @Override
        protected ViewGroup.LayoutParams generateLayoutParams(ViewGroup.LayoutParams lp) {
            return new ViewGroup.MarginLayoutParams(lp);
        }

        @Override
        protected boolean checkLayoutParams(ViewGroup.LayoutParams lp) {
            return lp instanceof ViewGroup.MarginLayoutParams;
        }
    }

    // --------- SharedPrefs fallback for labTechId ---------

    private static String getCurrentUserId(Context ctx) {
        try {
            SharedPreferences sp = ctx.getSharedPreferences("UserPrefs", Context.MODE_PRIVATE);
            String v = sp.getString("userId", null);
            if (v == null || v.trim().isEmpty()) v = sp.getString("uid", null);
            if (v == null || v.trim().isEmpty()) v = sp.getString("doctorId", null);
            if (v == null || v.trim().isEmpty()) v = "LAB001";
            return v;
        } catch (Exception e) {
            return "LAB001";
        }
    }
}
