package com.pulsegrid.app;

import android.animation.ArgbEvaluator;
import android.animation.ObjectAnimator;
import android.animation.ValueAnimator;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.view.HapticFeedbackConstants;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewGroup.MarginLayoutParams;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.LinearLayout;
import android.content.SharedPreferences;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.floatingactionbutton.ExtendedFloatingActionButton;
import com.google.firebase.database.DataSnapshot;
import com.google.firebase.database.DatabaseError;
import com.google.firebase.database.DatabaseReference;
import com.google.firebase.database.FirebaseDatabase;
import com.google.firebase.database.ValueEventListener;
import com.pulsegrid.app.TranslationManager;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public class PatientRiskFragment extends Fragment {

    private static final String ARG_PATIENT = "arg_patient";
    private static final String ARG_DOCTOR = "arg_doctor";

    private String patientId;
    private String doctorId;

    private TextView tvRiskLevel;
    private TextView tvRiskTimestamp;
    private TextView tvPrecautions;
    private TextView tvTimelineValues;
    private TextView tvPredictedWindow;
    private TextView tvPrecautionsCard;
    private TextView tvPrecautionsCardTitle;
    private ProgressBar progressConfidence;
    private RecyclerView rvRiskItems;
    private PatientRiskItemAdapter riskAdapter;

    private View chipExplain;
    private View chipToday;
    private View chipContact;
    private View chipDiet;
    private View chipLabs;
    private View chipSideEffects;
    private TextView tvLangSwitchRisk;
    private String currentLang;
    private SharedPreferences prefs;
    private SharedPreferences.OnSharedPreferenceChangeListener langListener;
    private TranslationManager.LangListener tmLangListener;

    private View bottomChatBar;
    private View scrollContent;
    private View aiScanOverlay;

    private ValueEventListener riskListener;
    private DatabaseReference riskRef;

    private ExtendedFloatingActionButton fabChat;

    private PredictedAlertRepository.PredictedAlert currentAlert;
    private LinearLayout planContainer;
    private com.pulsegrid.app.patient.TodayPlanStore planStore;
    private final Map<String, String> lastLabs = new HashMap<>();
    private boolean hasRecentLabs = false;

    private final Handler mainHandler = new Handler(Looper.getMainLooper());

    public static PatientRiskFragment newInstance(String patientId, String doctorId) {
        PatientRiskFragment fragment = new PatientRiskFragment();
        Bundle args = new Bundle();
        args.putString(ARG_PATIENT, patientId);
        args.putString(ARG_DOCTOR, doctorId);
        fragment.setArguments(args);
        return fragment;
    }

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle savedInstanceState) {
        return inflater.inflate(R.layout.fragment_patient_risk, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);

        patientId = getArguments() != null ? getArguments().getString(ARG_PATIENT, "") : "";
        doctorId = getArguments() != null ? getArguments().getString(ARG_DOCTOR, "") : "";

        tvRiskLevel = view.findViewById(R.id.tvRiskLevel);
        tvRiskTimestamp = view.findViewById(R.id.tvRiskTimestamp);
        tvPrecautions = view.findViewById(R.id.tvRiskPrecautions);
        tvTimelineValues = view.findViewById(R.id.tvTimelineValues);
        tvPredictedWindow = view.findViewById(R.id.tvPredictedWindow);
        tvPrecautionsCard = view.findViewById(R.id.tvPrecautionsCard);
        tvPrecautionsCardTitle = view.findViewById(R.id.tvPrecautionsCardTitle);
        progressConfidence = view.findViewById(R.id.progressConfidence);
        rvRiskItems = view.findViewById(R.id.rvRiskItems);
        fabChat = view.findViewById(R.id.fabChatBot);
        View planView = safeFind(view, R.id.planContainer);
        if (planView instanceof LinearLayout) {
            planContainer = (LinearLayout) planView;
        }
        planStore = new com.pulsegrid.app.patient.TodayPlanStore(requireContext());
        currentLang = TranslationManager.currentLang(requireContext());

        // Optional (only if in XML)
        chipExplain = safeFind(view, R.id.chipExplain);
        chipToday = safeFind(view, R.id.chipToday);
        chipContact = safeFind(view, R.id.chipContact);
        chipDiet = safeFind(view, R.id.chipDiet);
        chipLabs = safeFind(view, R.id.chipLabs);
        chipSideEffects = safeFind(view, R.id.chipSideEffects);
        tvLangSwitchRisk = safeFindText(view, R.id.tvLangSwitchRisk);
        setupLanguageSwitcher();

        bottomChatBar = safeFind(view, R.id.bottomChatBar);
        scrollContent = safeFind(view, R.id.scrollContent);
        aiScanOverlay = safeFind(view, R.id.aiScanOverlay);

        rvRiskItems.setLayoutManager(new LinearLayoutManager(getContext()));
        riskAdapter = new PatientRiskItemAdapter();
        rvRiskItems.setAdapter(riskAdapter);

        applyBottomInsets(view);

        // Single CTA - all routes open the same assistant
        if (fabChat != null) {
            fabChat.setOnClickListener(v -> {
                v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
                pulseOnce(v);
                launchAiAssistant();
            });
        }

        if (chipExplain != null) chipExplain.setOnClickListener(v -> {
            v.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
            launchAiAssistantWithPrompt("Explain my risk");
        });
        if (chipToday != null) chipToday.setOnClickListener(v -> {
            v.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
            launchAiAssistantWithPrompt("What should I do today?");
        });
        if (chipContact != null) chipContact.setOnClickListener(v -> {
            v.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
            launchAiAssistantWithPrompt("When should I contact my doctor?");
        });
        if (chipDiet != null) chipDiet.setOnClickListener(v -> {
            v.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
            launchAiAssistantWithPrompt("Give me diet and hydration tips based on my labs");
        });
        if (chipLabs != null) chipLabs.setOnClickListener(v -> {
            v.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
            launchAiAssistantWithPrompt("Explain my latest lab results in simple terms");
        });
        if (chipSideEffects != null) chipSideEffects.setOnClickListener(v -> {
            v.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
            launchAiAssistantWithPrompt("What side effects should I watch for with my condition?");
        });

        TranslationManager.apply(view, requireContext());
        fetchRisk();
        if (planContainer != null) planContainer.setVisibility(View.GONE);
    }

    private View safeFind(View root, int id) {
        try {
            return root.findViewById(id);
        } catch (Throwable t) {
            return null;
        }
    }

    private TextView safeFindText(View root, int id) {
        View v = safeFind(root, id);
        return v instanceof TextView ? (TextView) v : null;
    }

    /**
     * Ensure sticky bottom bar stays above system nav + ABOVE your Activity bottom navigation.
     * We add a safe extra margin so it never becomes unclickable.
     */
    private void applyBottomInsets(View root) {
        ViewCompat.setOnApplyWindowInsetsListener(root, (v, insets) -> {
            WindowInsetsCompat sysInsets = insets;
            int bottom = sysInsets.getInsets(WindowInsetsCompat.Type.systemBars()).bottom;

            if (bottomChatBar != null) {
                ViewGroup.LayoutParams rawLp = bottomChatBar.getLayoutParams();
                if (rawLp instanceof MarginLayoutParams) {
                    MarginLayoutParams lp = (MarginLayoutParams) rawLp;
                    int extraForBottomNav = dp(74); // keeps above Activity bottom nav
                    lp.bottomMargin = dp(14) + bottom + extraForBottomNav;
                    bottomChatBar.setLayoutParams(lp);
                }
            }

            if (scrollContent != null) {
                int pad = dp(16) + bottom + dp(140);
                scrollContent.setPadding(
                        scrollContent.getPaddingLeft(),
                        scrollContent.getPaddingTop(),
                        scrollContent.getPaddingRight(),
                        pad
                );
            }

            return insets;
        });
    }

    private void fetchRisk() {
        if (TextUtils.isEmpty(patientId) || TextUtils.isEmpty(doctorId)) {
            bind(null);
            return;
        }

        riskRef = FirebaseDatabase.getInstance()
                .getReference("predictedAlerts")
                .child(doctorId)
                .child(patientId);

        riskListener = new ValueEventListener() {
            @Override
            public void onDataChange(@NonNull DataSnapshot snapshot) {
                PredictedAlertRepository.PredictedAlert alert = PredictedAlertRepository.fromSnapshot(snapshot);
                currentAlert = alert;
                bind(alert);
            }

            @Override
            public void onCancelled(@NonNull DatabaseError error) {
                // Keep UI stable even on error
                bind(currentAlert);
            }
        };

        riskRef.addValueEventListener(riskListener);
    }

    private void bind(@Nullable PredictedAlertRepository.PredictedAlert alert) {
        if (!isAdded()) return;

        if (tvRiskLevel == null || tvRiskTimestamp == null || tvPrecautions == null) return;

        if (alert == null) {
            setRiskBadge("LOW");
            tvRiskTimestamp.setText(translate("No predicted risks"));
            tvPrecautions.setText(translate(precautionHeadline("LOW")));
            bindTimeline(null);
            bindPrecautionsCard("LOW", null, null);
            riskAdapter.setItems(null);
            renderTodayPlan(null);
            return;
        }

        String risk = alert.riskLevel != null ? alert.riskLevel : "LOW";
        setRiskBadge(risk);

        tvRiskTimestamp.setText(alert.generatedAt != null ? alert.generatedAt : "");
        tvPrecautions.setText(translate(precautionHeadline(risk)));
        riskAdapter.setItems(alert.predictedItems);

        bindTimeline(alert);
        bindPrecautionsCard(risk, alert.predictedItems, alert.category);

        loadLatestForCategory(alert.category);
        renderTodayPlan(risk);
    }

    private void setRiskBadge(String risk) {
        if (!isAdded() || tvRiskLevel == null) return;

        String r = risk != null ? risk : "LOW";
        tvRiskLevel.setText(translate(r.toUpperCase()));

        int newColor = ContextCompat.getColor(requireContext(), getRiskColorRes(r));
        ColorStateList oldTint = tvRiskLevel.getBackgroundTintList();
        int oldColor = oldTint != null ? oldTint.getDefaultColor() : newColor;

        ValueAnimator anim = ValueAnimator.ofObject(new ArgbEvaluator(), oldColor, newColor);
        anim.setDuration(220);
        anim.addUpdateListener(a -> {
            int c = (int) a.getAnimatedValue();
            tvRiskLevel.setBackgroundTintList(ColorStateList.valueOf(c));
        });
        anim.start();
    }

    private int getRiskColorRes(String risk) {
        if ("HIGH".equalsIgnoreCase(risk)) return R.color.urgent;
        if ("MEDIUM".equalsIgnoreCase(risk)) return R.color.warning_yellow;
        return R.color.green_500;
    }

    private String precautionHeadline(String risk) {
        if ("HIGH".equalsIgnoreCase(risk)) {
            return "Higher risk detected. Stay calm, reduce exertion, and follow your doctor's guidance.";
        } else if ("MEDIUM".equalsIgnoreCase(risk)) {
            return "Moderate risk. Monitor symptoms and follow your care plan closely.";
        }
        return "Low risk. Continue routine care and stay hydrated.";
    }

    private void bindTimeline(@Nullable PredictedAlertRepository.PredictedAlert alert) {
        if (tvTimelineValues == null || progressConfidence == null || tvPredictedWindow == null) return;

        if (alert == null) {
            tvTimelineValues.setText("No forecast available");
            animateProgressTo(0);
            tvPredictedWindow.setText("");
            return;
        }

        PredictedAlertRepository.PredictedItem primary = null;
        if (alert.predictedItems != null && !alert.predictedItems.isEmpty()) {
            primary = alert.predictedItems.get(0);
        }

        if (primary != null && !Float.isNaN(primary.lastValue) && !Float.isNaN(primary.predictedValue)) {
            String dir = TextUtils.isEmpty(primary.direction) ? "" : (" (" + primary.direction + ")");
            String text = String.format("Last %.2f → Pred %.2f%s", primary.lastValue, primary.predictedValue, dir);
            tvTimelineValues.setText(text);
        } else {
            tvTimelineValues.setText("Trend → Forecast");
        }

        int pct = primary != null ? Math.round(primary.confidence * 100f) : 0;
        pct = Math.max(0, Math.min(100, pct));
        animateProgressTo(pct);

        if (alert.predictedWindowHours > 0) {
            tvPredictedWindow.setText(String.format("Prediction window: %.1f h", alert.predictedWindowHours));
        } else if (primary != null && primary.timeToThresholdHours != null) {
            tvPredictedWindow.setText(String.format("Time to threshold: %.1f h", primary.timeToThresholdHours));
        } else {
            tvPredictedWindow.setText("");
        }
    }

    private void animateProgressTo(int target) {
        if (progressConfidence == null) return;
        int start = progressConfidence.getProgress();
        ObjectAnimator anim = ObjectAnimator.ofInt(progressConfidence, "progress", start, target);
        anim.setDuration(360);
        anim.start();
    }

    private void bindPrecautionsCard(String risk,
                                     @Nullable List<PredictedAlertRepository.PredictedItem> items,
                                     @Nullable String category) {
        if (tvPrecautionsCard == null) return;

        StringBuilder sb = new StringBuilder();
        if (!TextUtils.isEmpty(category)) sb.append(category).append(" • ");
        sb.append("Risk: ").append(!TextUtils.isEmpty(risk) ? risk.toUpperCase() : "LOW").append("\n");

        if (items != null && !items.isEmpty()) {
            int count = 0;
            for (PredictedAlertRepository.PredictedItem i : items) {
                if (i == null) continue;
                if (!TextUtils.isEmpty(i.name)) sb.append("• ").append(i.name);

                if (!Float.isNaN(i.predictedValue)) {
                    sb.append(" → ").append(String.format("%.2f", i.predictedValue));
                }
                if (!TextUtils.isEmpty(i.thresholdRule)) {
                    sb.append(" (").append(i.thresholdRule).append(")");
                }
                if (!TextUtils.isEmpty(i.reason)) {
                    sb.append(" • ").append(i.reason);
                }
                sb.append("\n");

                if (++count >= 3) break;
            }
        }

        sb.append(actionLine(risk));
        tvPrecautionsCard.setText(sb.toString().trim());
    }

    private String actionLine(String risk) {
        if ("HIGH".equalsIgnoreCase(risk)) {
            return "Next steps: rest, monitor symptoms, and contact your doctor if you feel unwell.";
        } else if ("MEDIUM".equalsIgnoreCase(risk)) {
            return "Next steps: follow medication/diet plan and re-check labs as advised.";
        }
        return "Next steps: continue routine care and your prescribed schedule.";
    }

    private void launchAiAssistant() {
        playAiScan();
        mainHandler.postDelayed(this::openAiSheet, 320);
    }

    private void launchAiAssistantWithPrompt(String prompt) {
        playAiScan();
        mainHandler.postDelayed(() -> openAiSheet(prompt), 320);
    }

    private void playAiScan() {
        if (aiScanOverlay == null) return;

        aiScanOverlay.setVisibility(View.VISIBLE);
        aiScanOverlay.setAlpha(0f);
        aiScanOverlay.setTranslationY(-dp(220));

        aiScanOverlay.animate()
                .alpha(0.30f)
                .translationY(dp(220))
                .setDuration(320)
                .withEndAction(() -> aiScanOverlay.animate()
                        .alpha(0f)
                        .setDuration(160)
                        .withEndAction(() -> {
                            aiScanOverlay.setVisibility(View.GONE);
                            aiScanOverlay.setTranslationY(0f);
                        })
                        .start()
                )
                .start();
    }

    private void openAiSheet() {
        openAiSheet("");
    }

    private void openAiSheet(String initialPrompt) {
        ArrayList<PredictedAlertRepository.PredictedItem> items = new ArrayList<>();
        if (currentAlert != null && currentAlert.predictedItems != null) {
            items.addAll(currentAlert.predictedItems);
        }

        PatientOfflineChatBottomSheet.show(
                getParentFragmentManager(),
                patientId,
                doctorId,
                currentAlert != null ? currentAlert.category : "",
                currentAlert != null && currentAlert.riskLevel != null ? currentAlert.riskLevel : "LOW",
                items,
                new HashMap<>(lastLabs),
                initialPrompt
        );
    }

    private void loadLatestForCategory(String category) {
        if (TextUtils.isEmpty(patientId) || TextUtils.isEmpty(category)) return;

        DatabaseReference ref = FirebaseDatabase.getInstance()
                .getReference("lab_latest")
                .child(patientId)
                .child(category);

        ref.addListenerForSingleValueEvent(new ValueEventListener() {
            @Override
            public void onDataChange(@NonNull DataSnapshot snapshot) {
                lastLabs.clear();
                DataSnapshot results = snapshot.child("results");
                for (DataSnapshot child : results.getChildren()) {
                    Object raw = child.getValue();
                    if (raw != null && child.getKey() != null) {
                        lastLabs.put(child.getKey(), raw.toString());
                    }
                }
                hasRecentLabs = !lastLabs.isEmpty();
                renderTodayPlan(currentAlert != null ? currentAlert.riskLevel : null);
            }

            @Override
            public void onCancelled(@NonNull DatabaseError error) { }
        });
    }

    private int dp(int v) {
        float d = getResources().getDisplayMetrics().density;
        return (int) (v * d);
    }

    private void renderTodayPlan(String riskLevel) {
        if (planContainer == null) return;
        boolean hasRisk = !TextUtils.isEmpty(riskLevel);
        if (!hasRisk && !hasRecentLabs) {
            planContainer.setVisibility(View.GONE);
            planContainer.removeAllViews();
            return;
        }
        planContainer.setVisibility(View.VISIBLE);
        planContainer.removeAllViews();
        String risk = hasRisk ? riskLevel : "LOW";
        com.pulsegrid.app.patient.TodayPlanEngine.Plan plan =
                new com.pulsegrid.app.patient.TodayPlanEngine().generate(risk, lastLabs);
        addCaption();
        addSection(planContainer, translate("Today's plan"), translateList(plan.actions), true);
        addSection(planContainer, translate("When to contact doctor"), translateList(plan.triggers), false);
    }

    private void addCaption() {
        if (planContainer == null) return;
        android.content.Context ctx = requireContext();
        TextView cap = new TextView(ctx);
        cap.setText(translate(hasRecentLabs ? "Tailored from your latest labs and risk status." : "Based on your current risk status."));
        cap.setTextColor(ContextCompat.getColor(ctx, R.color.gray_light));
        cap.setTextSize(12f);
        cap.setPadding(0, 0, 0, dp(6));
        planContainer.addView(cap);
    }

    private void addSection(LinearLayout container, String title, java.util.List<String> items, boolean checklist) {
        android.content.Context ctx = requireContext();
        TextView header = new TextView(ctx);
        header.setText(title);
        header.setTextColor(ContextCompat.getColor(ctx, R.color.white));
        header.setTextSize(14f);
        header.setPadding(0, dp(6), 0, dp(4));
        container.addView(header);
        for (int i = 0; i < items.size(); i++) {
            final int idx = i;
            View row = LayoutInflater.from(ctx).inflate(R.layout.item_today_plan, container, false);
            TextView tv = row.findViewById(R.id.tvPlanText);
            View check = row.findViewById(R.id.ivCheck);
            tv.setText(items.get(i));
            if (checklist) {
                boolean checked = planStore.isChecked(patientId, idx);
                check.setVisibility(checked ? View.VISIBLE : View.INVISIBLE);
                row.setOnClickListener(v -> {
                    boolean newVal = !planStore.isChecked(patientId, idx);
                    planStore.setChecked(patientId, idx, newVal);
                    check.setVisibility(newVal ? View.VISIBLE : View.INVISIBLE);
                    v.animate().alpha(newVal ? 0.6f : 1f).setDuration(180).start();
                });
            } else {
                check.setVisibility(View.GONE);
            }
            container.addView(row);
        }
    }

    private void setupLanguageSwitcher() {
        if (tvLangSwitchRisk == null) return;
        tvLangSwitchRisk.setText("Language: " + TranslationManager.displayName(currentLang));
        tvLangSwitchRisk.setOnClickListener(v -> {
            cycleLang();
            v.animate().scaleX(1.05f).scaleY(1.05f).setDuration(100)
                    .withEndAction(() -> v.animate().scaleX(1f).scaleY(1f).setDuration(120).start())
                    .start();
        });
    }

    private void cycleLang() {
        String[] langs = TranslationManager.SUPPORTED;
        int idx = java.util.Arrays.asList(langs).indexOf(currentLang);
        idx = (idx + 1) % langs.length;
        currentLang = langs[idx];
        TranslationManager.setLang(requireContext(), currentLang);
        setupLanguageSwitcher();
        applyTranslations();
    }

    private void applyTranslations() {
        if (tvTimelineValues != null)
            tvTimelineValues.setText(translate("Trend") + " \u2192 " + translate("Forecast"));
        if (tvPredictedWindow != null) {
            String text = tvPredictedWindow.getText() != null ? tvPredictedWindow.getText().toString() : "";
            String[] parts = text.split(":");
            String suffix = parts.length > 1 ? parts[1].trim() : text;
            tvPredictedWindow.setText(translate("Prediction window") + (suffix.isEmpty() ? "" : ": " + suffix));
        }
        if (tvPrecautionsCardTitle != null)
            tvPrecautionsCardTitle.setText(translate("Precautions"));
        renderTodayPlan(currentAlert != null ? currentAlert.riskLevel : "LOW");
        if (getView() != null) TranslationManager.apply(getView(), requireContext());
    }

    private java.util.List<String> translateList(java.util.List<String> list) {
        java.util.List<String> out = new java.util.ArrayList<>();
        if (list == null) return out;
        for (String s : list) out.add(TranslationManager.translateWithContext(requireContext(), s));
        return out;
    }

    private String translate(String text) {
        return TranslationManager.t(requireContext(), text);
    }

    private void pulseOnce(View v) {
        if (v == null) return;
        v.animate().scaleX(1.08f).scaleY(1.08f).setDuration(120)
                .withEndAction(() -> v.animate().scaleX(1f).scaleY(1f).setDuration(140).start())
                .start();
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        if (riskListener != null && riskRef != null) {
            riskRef.removeEventListener(riskListener);
        }
        riskListener = null;
        riskRef = null;
    }

    @Override
    public void onResume() {
        super.onResume();
        setupLanguageSwitcher(); // refresh label in case location changed elsewhere
        currentLang = TranslationManager.currentLang(requireContext());
        applyTranslations();
    }

    @Override
    public void onStart() {
        super.onStart();
        if (prefs == null) {
            prefs = requireContext().getSharedPreferences("UserPrefs", android.content.Context.MODE_PRIVATE);
        }
        if (langListener == null) {
            langListener = (sp, key) -> {
                if ("patient_lang".equals(key)) {
                    currentLang = TranslationManager.currentLang(requireContext());
                    applyTranslations();
                    if (riskAdapter != null) riskAdapter.notifyDataSetChanged();
                }
            };
        }
        prefs.registerOnSharedPreferenceChangeListener(langListener);
        if (tmLangListener == null) {
            tmLangListener = lang -> {
                if (!isAdded()) return;
                currentLang = lang;
                applyTranslations();
                if (riskAdapter != null) riskAdapter.notifyDataSetChanged();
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




