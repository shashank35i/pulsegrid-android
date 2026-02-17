package com.pulsegrid.app;

import android.Manifest;
import android.animation.ValueAnimator;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.speech.RecognitionListener;
import android.speech.RecognizerIntent;
import android.speech.SpeechRecognizer;
import android.speech.tts.TextToSpeech;
import android.text.TextUtils;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.collection.LruCache;
import androidx.core.content.ContextCompat;
import androidx.fragment.app.FragmentManager;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.airbnb.lottie.LottieAnimationView;
import com.airbnb.lottie.LottieDrawable;
import com.facebook.shimmer.ShimmerFrameLayout;
import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.google.android.material.bottomsheet.BottomSheetDialogFragment;
import com.google.android.material.button.MaterialButton;
import com.google.firebase.database.DataSnapshot;
import com.google.firebase.database.FirebaseDatabase;

import com.pulsegrid.app.ai.AiMotionKit;
import com.pulsegrid.app.ai.StreamingTextRenderer;
import com.pulsegrid.app.ai.TypingDotsView;
import com.pulsegrid.app.ai.VoiceWaveView;
import com.pulsegrid.app.ai.ListeningController;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

@SuppressWarnings("unchecked")
public class PatientOfflineChatBottomSheet extends BottomSheetDialogFragment {

    private static final String ARG_PATIENT = "arg_patient";
    private static final String ARG_DOCTOR = "arg_doctor";
    private static final String ARG_CATEGORY = "arg_category";
    private static final String ARG_RISK = "arg_risk";
    private static final String ARG_ITEMS = "arg_items";
    private static final String ARG_LAST_LABS = "arg_last_labs";
    private static final String ARG_INITIAL_PROMPT = "arg_initial_prompt";

    private static final int REQ_RECORD_AUDIO = 7001;

    private String patientId;
    private String doctorId;
    private String category;
    private String riskLevel;
    private ArrayList<PredictedAlertRepository.PredictedItem> predictedItems;
    private HashMap<String, String> lastLabs;

    private PatientChatAdapter chatAdapter;
    private OfflineChatStore chatStore;
    private LabClient labClient;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private StreamingTextRenderer streamingRenderer;
    private ValueAnimator headerGlowAnimator;

    private View aiStateRow;
    private VoiceWaveView voiceWaveView;
    private TypingDotsView typingDotsView;
    private ShimmerFrameLayout shimmerAnalyzing;
    private LottieAnimationView lottieListening;
    private LottieAnimationView lottieThinking;
    private TextView listeningLabel;
    private TextView tvDisclaimer;
    private TextView tvAnalyzing;

    private EditText etInput;
    private LinearLayout chipsContainer;
    private MaterialButton sendButton;
    private MaterialButton btnMic;
    private MaterialButton btnClear;

    private RecyclerView rvChat;

    private ListeningController listeningController;

    private String initialPrompt = "";
    private String patientSummary = "";

    // Busy state: true while AI thinking OR voice listening
    private boolean isBusy = false;

    // Composer watcher
    private android.text.TextWatcher composerWatcher;

    // SpeechRecognizer
    private SpeechRecognizer speechRecognizer;
    private Intent speechIntent;
    private boolean voiceListening = false;
    private boolean voiceStopRequested = false;
    private String lastPartialVoice = "";

    // TTS (on-device)
    private TextToSpeech tts;
    private boolean ttsReady = false;

    // Lang listeners
    private SharedPreferences prefs;
    private SharedPreferences.OnSharedPreferenceChangeListener langListener;
    private TranslationManager.LangListener tmLangListener;
    private final List<TextView> chipViews = new ArrayList<>();

    // Cheap Gemini: cache recent responses (avoid repeat credits)
    private final LruCache<String, String> geminiCache = new LruCache<>(60);

    private final Runnable voiceFinalizeFallback = new Runnable() {
        @Override public void run() {
            if (!isAdded()) return;
            if (!voiceStopRequested) return;
            if (!TextUtils.isEmpty(lastPartialVoice)) {
                finalizeVoiceAndSend(lastPartialVoice);
            } else {
                stopVoiceUiOnly();
            }
        }
    };

    private static final String[] CHIP_TEXTS = new String[]{
            "Explain my risk",
            "Explain my latest labs",
            "What should I do today?",
            "When to contact doctor?"
    };

    public static void show(FragmentManager fm,
                            String patientId,
                            String doctorId,
                            String category,
                            String riskLevel,
                            ArrayList<PredictedAlertRepository.PredictedItem> items,
                            HashMap<String, String> lastLabs) {
        show(fm, patientId, doctorId, category, riskLevel, items, lastLabs, "");
    }

    public static void show(FragmentManager fm,
                            String patientId,
                            String doctorId,
                            String category,
                            String riskLevel,
                            ArrayList<PredictedAlertRepository.PredictedItem> items,
                            HashMap<String, String> lastLabs,
                            String initialPrompt) {

        PatientOfflineChatBottomSheet sheet = new PatientOfflineChatBottomSheet();
        Bundle args = new Bundle();
        args.putString(ARG_PATIENT, patientId);
        args.putString(ARG_DOCTOR, doctorId);
        args.putString(ARG_CATEGORY, category);
        args.putString(ARG_RISK, riskLevel);
        args.putSerializable(ARG_ITEMS, items);
        args.putSerializable(ARG_LAST_LABS, lastLabs);
        args.putString(ARG_INITIAL_PROMPT, initialPrompt);
        sheet.setArguments(args);
        sheet.show(fm, "PatientOfflineChat");
    }

    @NonNull
    @Override
    public BottomSheetDialog onCreateDialog(@Nullable Bundle savedInstanceState) {
        return new BottomSheetDialog(requireContext(), getTheme());
    }

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater,
                             @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        return inflater.inflate(R.layout.bottomsheet_patient_offline_chat, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);

        Bundle a = getArguments();
        patientId = a != null ? a.getString(ARG_PATIENT, "") : "";
        doctorId = a != null ? a.getString(ARG_DOCTOR, "") : "";
        category = a != null ? a.getString(ARG_CATEGORY, "") : "";
        riskLevel = a != null ? a.getString(ARG_RISK, "LOW") : "LOW";
        predictedItems = (ArrayList<PredictedAlertRepository.PredictedItem>) (a != null ? a.getSerializable(ARG_ITEMS) : new ArrayList<>());
        lastLabs = (HashMap<String, String>) (a != null ? a.getSerializable(ARG_LAST_LABS) : new HashMap<>());
        initialPrompt = a != null ? a.getString(ARG_INITIAL_PROMPT, "") : "";

        chatStore = new OfflineChatStore(requireContext());
        labClient = new LabClient(requireContext());
        streamingRenderer = new StreamingTextRenderer();

        rvChat = view.findViewById(R.id.rvChatMessages);
        etInput = view.findViewById(R.id.etChatInput);
        sendButton = view.findViewById(R.id.btnSendChat);
        btnMic = view.findViewById(R.id.btnMic);
        chipsContainer = view.findViewById(R.id.chipSuggestions);
        btnClear = view.findViewById(R.id.btnClearChat);

        tvDisclaimer = view.findViewById(R.id.tvDisclaimer);
        View headerGlow = view.findViewById(R.id.aiHeaderGlow);
        View sheetRoot = view.findViewById(R.id.aiSheetRoot);

        aiStateRow = view.findViewById(R.id.aiStateRow);
        voiceWaveView = view.findViewById(R.id.voiceWaveView);
        typingDotsView = view.findViewById(R.id.typingDotsView);
        shimmerAnalyzing = view.findViewById(R.id.shimmerAnalyzing);
        listeningLabel = view.findViewById(R.id.listeningLabel);
        tvAnalyzing = view.findViewById(R.id.tvAnalyzing);

        // Hide placeholder speaker near input (we use per-message speaker)
        MaterialButton placeholderSpeaker = view.findViewById(R.id.btnSpeak);
        if (placeholderSpeaker != null) placeholderSpeaker.setVisibility(View.GONE);

        attachLottie(aiStateRow);

        listeningController = new ListeningController(voiceWaveView, listeningLabel, headerGlow);

        chatAdapter = new PatientChatAdapter(streamingRenderer);
        chatAdapter.setOnSpeakClickListener(this::speakMessageText);

        rvChat.setLayoutManager(new LinearLayoutManager(requireContext()));
        rvChat.setAdapter(chatAdapter);

        List<PatientChatMessage> history = chatStore.load(patientId);
        chatAdapter.setMessages(history);
        scrollToBottom(rvChat);

        initTts();
        setupComposerBehavior();

        applyTranslations();

        fetchPatientContext();
        fetchLatestLabsIfMissing();

        btnClear.setOnClickListener(v -> {
            chatStore.save(patientId, new ArrayList<>());
            chatAdapter.setMessages(new ArrayList<>());
        });

        // SEND button:
        // - when busy -> STOP (stop voice or stop thinking UI)
        // - when typing -> send typed
        sendButton.setOnClickListener(v -> {
            if (isBusy) {
                if (voiceListening) stopVoiceListening();
                else stopThinkingUiOnly();
                return;
            }

            String msg = etInput.getText() != null ? etInput.getText().toString().trim() : "";
            if (msg.isEmpty()) return;
            etInput.setText("");
            triggerPrompt(msg, rvChat);
        });

        // MIC button:
        // shows only when input empty; starts voice recognition
        btnMic.setOnClickListener(v -> {
            if (isBusy) return;
            String current = etInput.getText() != null ? etInput.getText().toString().trim() : "";
            if (!current.isEmpty()) return;
            startVoiceListening();
        });

        setupChips(chipsContainer, etInput, rvChat);
        animateSheetIn(sheetRoot);
        startHeaderGlow(headerGlow);

        if (!TextUtils.isEmpty(initialPrompt)) {
            handler.postDelayed(() -> triggerPrompt(initialPrompt, rvChat), 160);
        }

        syncComposerUi();
    }

    // -------------------------
    // Gemini (main responses + translation)
    // -------------------------

    private void triggerPrompt(String msg, RecyclerView rv) {
        addMessage(new PatientChatMessage(PatientChatMessage.Sender.PATIENT, msg, System.currentTimeMillis(), null), rv);

        showThinkingUi();

        String cacheKey = buildCacheKey(msg);
        String cached = geminiCache.get(cacheKey);
        if (!TextUtils.isEmpty(cached)) {
            handler.post(() -> {
                addMessage(new PatientChatMessage(PatientChatMessage.Sender.AI, cached, System.currentTimeMillis(), null), rv);
                hideBusyUi();
            });
            return;
        }

        // cheap prompt: minimal context; keeps Gemini tokens low
        String system = buildSystemPromptCheap();
        String payload = buildUserPayloadCheap(msg);

        labClient.sendText(system, payload, 220, new LabClient.Listener() {
            @Override public void onSuccess(@NonNull String replyText) {
                handler.post(() -> {
                    geminiCache.put(cacheKey, replyText);
                    addMessage(new PatientChatMessage(PatientChatMessage.Sender.AI, replyText, System.currentTimeMillis(), null), rv);
                    hideBusyUi();
                });
            }

            @Override public void onError(@NonNull String message) {
                handler.post(() -> {
                    // If Gemini fails, fallback to your offline engine (no translation guarantee)
                    String reply = OfflinePrecautionsEngine.generateReply(riskLevel, category, predictedItems, lastLabs, msg);
                    addMessage(new PatientChatMessage(PatientChatMessage.Sender.OFFLINE, reply, System.currentTimeMillis(), "Offline"), rv);
                    hideBusyUi();
                });
            }
        });
    }

    private String buildSystemPromptCheap() {
        // Gemeni handles translation: respond ONLY in current app language.
        // Keep short to reduce prompt tokens.
        return "You are a patient bedside assistant. "
                + "Be kind and simple. No diagnosis. "
                + "Use 4-6 bullets max. Under 120 words. "
                + "Do not invent lab values. "
                + "If risk is HIGH: tell user to contact doctor urgently. "
                + languageDirectiveStrict();
    }

    private String buildUserPayloadCheap(String msg) {
        // Keep payload small (cheap):
        // - risk+category
        // - top labs (few)
        // - user question
        StringBuilder sb = new StringBuilder();

        sb.append("Risk=").append(TextUtils.isEmpty(riskLevel) ? "LOW" : riskLevel).append("\n");
        sb.append("Category=").append(TextUtils.isEmpty(category) ? "General" : category).append("\n");

        if (lastLabs != null && !lastLabs.isEmpty()) {
            sb.append("Labs:\n");
            int i = 0;
            for (Map.Entry<String, String> e : lastLabs.entrySet()) {
                if (i++ >= 8) break;
                sb.append(e.getKey()).append("=").append(e.getValue()).append("\n");
            }
        } else {
            sb.append("Labs=none\n");
        }

        // Only include patientSummary when question clearly asks about "me"/context
        String q = msg.toLowerCase(Locale.ROOT);
        boolean needsProfile = q.contains("my") || q.contains("me") || q.contains("i ");
        if (needsProfile && !TextUtils.isEmpty(patientSummary)) {
            sb.append("Profile=").append(patientSummary).append("\n");
        }

        sb.append("Q=").append(msg);
        return sb.toString();
    }

    private String languageDirectiveStrict() {
        String lang = TranslationManager.currentLang(requireContext());
        if ("te".equals(lang)) return "Respond ONLY in Telugu (తెలుగు) script.";
        if ("hi".equals(lang)) return "Respond ONLY in Hindi (हिन्दी).";
        if ("ta".equals(lang)) return "Respond ONLY in Tamil (தமிழ்).";
        if ("kn".equals(lang)) return "Respond ONLY in Kannada (ಕನ್ನಡ).";
        if ("ml".equals(lang)) return "Respond ONLY in Malayalam (മലയാളം).";
        return "Respond in English.";
    }

    private String buildCacheKey(String msg) {
        String lang = TranslationManager.currentLang(requireContext());
        // Add small context key so cache doesn’t give wrong answers after risk/labs change
        String labsKey = (lastLabs != null ? String.valueOf(lastLabs.hashCode()) : "0");
        String riskKey = TextUtils.isEmpty(riskLevel) ? "LOW" : riskLevel;
        String catKey = TextUtils.isEmpty(category) ? "General" : category;
        return lang + "|" + riskKey + "|" + catKey + "|" + labsKey + "|" + msg.trim();
    }

    // -------------------------
    // Composer behavior (ChatGPT-like)
    // -------------------------

    private void setupComposerBehavior() {
        if (composerWatcher != null) return;

        composerWatcher = new android.text.TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) { }
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {
                if (!isAdded()) return;
                if (isBusy) return;
                syncComposerUi();
            }
            @Override public void afterTextChanged(android.text.Editable s) { }
        };
        if (etInput != null) etInput.addTextChangedListener(composerWatcher);
    }

    private void syncComposerUi() {
        if (etInput == null || btnMic == null || sendButton == null) return;

        boolean hasText = etInput.getText() != null && !TextUtils.isEmpty(etInput.getText().toString().trim());

        if (isBusy) {
            // busy => show STOP (send button), hide mic
            btnMic.setVisibility(View.GONE);
            sendButton.setVisibility(View.VISIBLE);
            setSendModeStop(true);
            return;
        }

        // empty => show mic, hide send
        // typing => show send, hide mic
        btnMic.setVisibility(hasText ? View.GONE : View.VISIBLE);
        sendButton.setVisibility(hasText ? View.VISIBLE : View.GONE);
        setSendModeStop(false);
    }

    private void setSendModeStop(boolean stop) {
        if (sendButton == null) return;
        sendButton.setText(""); // icon-only
        sendButton.setIconGravity(MaterialButton.ICON_GRAVITY_TEXT_START);

        if (stop) {
            sendButton.setIconResource(R.drawable.ic_stop_24);
            sendButton.setContentDescription(translate("Stop"));
        } else {
            sendButton.setIconResource(R.drawable.ic_send_24);
            sendButton.setContentDescription(translate("Send"));
        }
    }

    // -------------------------
    // Busy UI
    // -------------------------

    private void showThinkingUi() {
        isBusy = true;

        if (aiStateRow != null) aiStateRow.setVisibility(View.VISIBLE);
        if (voiceWaveView != null) voiceWaveView.setVisibility(View.GONE);
        if (listeningLabel != null) listeningLabel.setVisibility(View.GONE);

        if (typingDotsView != null) typingDotsView.setVisibility(View.VISIBLE);

        if (shimmerAnalyzing != null) {
            shimmerAnalyzing.setVisibility(View.VISIBLE);
            shimmerAnalyzing.startShimmer();
        }

        playLottie(lottieThinking, "lottie/assistant_thinking.json");
        stopLottie(lottieListening);

        AiMotionKit.startThinking(aiStateRow);

        syncComposerUi();
    }

    private void showListeningUi() {
        isBusy = true;

        if (aiStateRow != null) aiStateRow.setVisibility(View.VISIBLE);
        if (voiceWaveView != null) voiceWaveView.setVisibility(View.VISIBLE);
        if (listeningLabel != null) {
            listeningLabel.setVisibility(View.VISIBLE);
            listeningLabel.setText(translate("Listening..."));
        }

        if (typingDotsView != null) typingDotsView.setVisibility(View.GONE);
        if (shimmerAnalyzing != null) {
            shimmerAnalyzing.stopShimmer();
            shimmerAnalyzing.setVisibility(View.GONE);
        }

        playLottie(lottieListening, "lottie/assistant_listening.json");
        stopLottie(lottieThinking);

        syncComposerUi();
    }

    private void hideBusyUi() {
        isBusy = false;
        voiceListening = false;
        voiceStopRequested = false;

        if (aiStateRow != null) aiStateRow.setVisibility(View.GONE);
        if (shimmerAnalyzing != null) shimmerAnalyzing.stopShimmer();

        stopLottie(lottieListening);
        stopLottie(lottieThinking);

        AiMotionKit.stopAllIn(aiStateRow);

        syncComposerUi();
    }

    private void stopThinkingUiOnly() {
        // Stop UI only; keeps your current architecture minimal
        if (streamingRenderer != null) streamingRenderer.cancel();
        hideBusyUi();
    }

    private void stopVoiceUiOnly() {
        handler.removeCallbacks(voiceFinalizeFallback);
        voiceListening = false;
        voiceStopRequested = false;
        hideBusyUi();
    }

    // -------------------------
    // Voice input (on-device only)
    // -------------------------

    private boolean hasAudioPermission() {
        return ContextCompat.checkSelfPermission(requireContext(), Manifest.permission.RECORD_AUDIO)
                == PackageManager.PERMISSION_GRANTED;
    }

    private void requestAudioPermission() {
        requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, REQ_RECORD_AUDIO);
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, @NonNull String[] permissions, @NonNull int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == REQ_RECORD_AUDIO) {
            boolean granted = grantResults.length > 0 && grantResults[0] == PackageManager.PERMISSION_GRANTED;
            if (granted) startVoiceListening();
        }
    }

    private void ensureSpeechRecognizer() {
        if (!isAdded()) return;
        if (speechRecognizer != null) return;
        if (!SpeechRecognizer.isRecognitionAvailable(requireContext())) return;

        speechRecognizer = SpeechRecognizer.createSpeechRecognizer(requireContext());

        speechIntent = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
        speechIntent.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);

        Locale loc = localeForAppLanguage();
        String tag = toTag(loc);

        // Multi-language understanding: set recognizer language based on app language
        speechIntent.putExtra(RecognizerIntent.EXTRA_LANGUAGE, tag);
        speechIntent.putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, tag);
        speechIntent.putExtra(RecognizerIntent.EXTRA_ONLY_RETURN_LANGUAGE_PREFERENCE, true);

        speechIntent.putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true);
        speechIntent.putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3);

        speechRecognizer.setRecognitionListener(new RecognitionListener() {
            @Override public void onReadyForSpeech(Bundle params) { }
            @Override public void onBeginningOfSpeech() { }
            @Override public void onRmsChanged(float rmsdB) { }
            @Override public void onBufferReceived(byte[] buffer) { }
            @Override public void onEndOfSpeech() { }

            @Override public void onError(int error) {
                if (!isAdded()) return;
                // If user pressed stop, use partial; else just stop UI
                if (voiceStopRequested && !TextUtils.isEmpty(lastPartialVoice)) {
                    finalizeVoiceAndSend(lastPartialVoice);
                } else {
                    stopVoiceUiOnly();
                }
            }

            @Override public void onResults(Bundle results) {
                if (!isAdded()) return;
                ArrayList<String> matches = results.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
                String best = (matches != null && !matches.isEmpty()) ? matches.get(0) : "";

                if (!TextUtils.isEmpty(best)) finalizeVoiceAndSend(best);
                else if (!TextUtils.isEmpty(lastPartialVoice)) finalizeVoiceAndSend(lastPartialVoice);
                else stopVoiceUiOnly();
            }

            @Override public void onPartialResults(Bundle partialResults) {
                ArrayList<String> matches = partialResults.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
                String best = (matches != null && !matches.isEmpty()) ? matches.get(0) : "";
                if (!TextUtils.isEmpty(best)) lastPartialVoice = best;
            }

            @Override public void onEvent(int eventType, Bundle params) { }
        });
    }

    private void startVoiceListening() {
        if (!isAdded()) return;

        if (!hasAudioPermission()) {
            requestAudioPermission();
            return;
        }

        ensureSpeechRecognizer();
        if (speechRecognizer == null || speechIntent == null) return;

        lastPartialVoice = "";
        voiceStopRequested = false;

        showListeningUi();
        voiceListening = true;

        handler.removeCallbacks(voiceFinalizeFallback);

        try {
            speechRecognizer.cancel();
            speechRecognizer.startListening(speechIntent);
        } catch (Exception ignore) {
            stopVoiceUiOnly();
        }
    }

    private void stopVoiceListening() {
        if (!isAdded()) return;
        if (speechRecognizer == null) {
            stopVoiceUiOnly();
            return;
        }

        voiceStopRequested = true;
        if (listeningLabel != null) listeningLabel.setText(translate("Processing..."));

        try {
            speechRecognizer.stopListening();
        } catch (Exception ignore) {
            finalizeVoiceAndSend(lastPartialVoice);
            return;
        }

        // If final results don’t arrive, use partial in 1200ms
        handler.removeCallbacks(voiceFinalizeFallback);
        handler.postDelayed(voiceFinalizeFallback, 1200);
    }

    private void finalizeVoiceAndSend(String text) {
        handler.removeCallbacks(voiceFinalizeFallback);

        String cleaned = text != null ? text.trim() : "";
        if (cleaned.isEmpty()) {
            stopVoiceUiOnly();
            return;
        }

        voiceListening = false;
        voiceStopRequested = false;

        hideBusyUi();

        // Auto-send recognized text as prompt to Gemini (Gemini handles translations)
        triggerPrompt(cleaned, rvChat);
    }

    // -------------------------
    // TTS (on-device read aloud only)
    // -------------------------

    private void initTts() {
        if (!isAdded()) return;
        if (tts != null) return;

        ttsReady = false;
        tts = new TextToSpeech(requireContext().getApplicationContext(), status -> {
            if (!isAdded()) return;
            if (status == TextToSpeech.SUCCESS) {
                ttsReady = true;
                applyTtsLanguage();
            } else {
                ttsReady = false;
            }
        });
    }

    private void applyTtsLanguage() {
        if (tts == null) return;

        Locale locale = localeForAppLanguage();
        try {
            int res = tts.setLanguage(locale);
            if (res == TextToSpeech.LANG_MISSING_DATA || res == TextToSpeech.LANG_NOT_SUPPORTED) {
                tts.setLanguage(Locale.US);
            }
        } catch (Exception ignore) {
            try { tts.setLanguage(Locale.US); } catch (Exception ignored2) {}
        }
    }

    private void speakMessageText(@NonNull String text) {
        if (!isAdded()) return;
        if (TextUtils.isEmpty(text)) return;

        if (tts == null || !ttsReady) {
            initTts();
            return;
        }

        try { tts.stop(); } catch (Exception ignore) {}

        try {
            Bundle params = new Bundle();
            params.putFloat(TextToSpeech.Engine.KEY_PARAM_VOLUME, 1.0f);
            tts.speak(text, TextToSpeech.QUEUE_FLUSH, params, "msg_" + System.currentTimeMillis());
        } catch (Exception ignore) { }
    }

    private void shutdownTts() {
        try {
            if (tts != null) {
                tts.stop();
                tts.shutdown();
            }
        } catch (Exception ignore) {}
        tts = null;
        ttsReady = false;
    }

    // -------------------------
    // Chips
    // -------------------------

    private void setupChips(LinearLayout container, EditText input, RecyclerView rv) {
        if (container == null || input == null) return;
        chipViews.clear();
        container.removeAllViews();

        for (String text : CHIP_TEXTS) {
            TextView chip = (TextView) LayoutInflater.from(requireContext())
                    .inflate(R.layout.item_quick_chip, container, false);
            chip.setTag(text);
            chip.setText(translate(text));
            chip.setOnClickListener(v -> {
                input.setText("");
                triggerPrompt(text, rv);
            });
            container.addView(chip);
            chipViews.add(chip);
        }
        AiMotionKit.animateChips(container);
    }

    // -------------------------
    // Messages/store
    // -------------------------

    private void addMessage(PatientChatMessage message, RecyclerView rv) {
        chatAdapter.addMessage(message);
        List<PatientChatMessage> msgs = chatStore.load(patientId);
        msgs.add(message);
        chatStore.save(patientId, msgs);
        scrollToBottom(rv);
    }

    private void scrollToBottom(RecyclerView rv) {
        if (rv == null || rv.getAdapter() == null) return;
        rv.post(() -> {
            int n = rv.getAdapter().getItemCount();
            if (n > 0) rv.scrollToPosition(n - 1);
        });
    }

    // -------------------------
    // Firebase patient context/labs
    // -------------------------

    private void fetchLatestLabsIfMissing() {
        if (!isAdded()) return;
        if (lastLabs != null && !lastLabs.isEmpty()) return;

        FirebaseDatabase.getInstance()
                .getReference("lab_latest")
                .child(patientId)
                .addListenerForSingleValueEvent(new com.google.firebase.database.ValueEventListener() {
                    @Override public void onDataChange(@NonNull DataSnapshot snapshot) {
                        long bestTs = -1;
                        DataSnapshot best = null;

                        for (DataSnapshot cat : snapshot.getChildren()) {
                            Long ts = cat.child("timestampMs").getValue(Long.class);
                            long t = ts != null ? ts : 0L;
                            if (t > bestTs) {
                                bestTs = t;
                                best = cat;
                            }
                        }

                        HashMap<String, String> labs = new HashMap<>();
                        if (best != null) {
                            DataSnapshot results = best.child("results");
                            for (DataSnapshot r : results.getChildren()) {
                                Object v = r.getValue();
                                if (r.getKey() != null && v != null) labs.put(r.getKey(), v.toString());
                            }
                            if (TextUtils.isEmpty(category)) {
                                category = best.getKey() != null ? best.getKey() : "";
                            }
                        }

                        if (lastLabs == null) lastLabs = new HashMap<>();
                        lastLabs.clear();
                        lastLabs.putAll(labs);
                    }

                    @Override public void onCancelled(@NonNull com.google.firebase.database.DatabaseError error) { }
                });
    }

    private void fetchPatientContext() {
        if (TextUtils.isEmpty(patientId) || TextUtils.isEmpty(doctorId)) return;

        FirebaseDatabase.getInstance()
                .getReference("patients")
                .child(doctorId)
                .child(patientId)
                .addListenerForSingleValueEvent(new com.google.firebase.database.ValueEventListener() {
                    @Override public void onDataChange(@NonNull DataSnapshot snapshot) {
                        String name = valueAsString(snapshot.child("name"));
                        String age = valueAsString(snapshot.child("age"));
                        String gender = valueAsString(snapshot.child("gender"));
                        String status = valueAsString(snapshot.child("status"));

                        StringBuilder sb = new StringBuilder();
                        if (name != null) sb.append("Patient ").append(name).append(". ");
                        if (age != null) sb.append("Age ").append(age).append(". ");
                        if (gender != null) sb.append("Gender ").append(gender).append(". ");
                        if (status != null) sb.append("Status ").append(status).append(". ");
                        patientSummary = sb.toString().trim();
                    }

                    @Override public void onCancelled(@NonNull com.google.firebase.database.DatabaseError error) { }
                });
    }

    private String valueAsString(DataSnapshot snap) {
        if (snap == null || !snap.exists()) return null;
        Object v = snap.getValue();
        return v != null ? v.toString() : null;
    }

    // -------------------------
    // Translations
    // -------------------------

    private void applyTranslations() {
        if (!isAdded()) return;

        if (tvDisclaimer != null) tvDisclaimer.setText(translate("Not medical advice. Contact doctor for HIGH risk."));
        if (tvAnalyzing != null) tvAnalyzing.setText(translate("Analyzing..."));
        if (btnClear != null) btnClear.setText(translate("Clear chat"));
        if (etInput != null) etInput.setHint(translate("Ask about risk or precautions"));

        applyTtsLanguage();
        syncComposerUi();
    }

    private String translate(String text) {
        return TranslationManager.t(requireContext(), text);
    }

    // -------------------------
    // Lottie / Animations
    // -------------------------

    private void animateSheetIn(View root) {
        if (root == null) return;
        float dy = 24f * root.getResources().getDisplayMetrics().density;
        root.setTranslationY(dy);
        root.setAlpha(0f);
        root.animate()
                .translationY(0f)
                .alpha(1f)
                .setDuration(240L)
                .setInterpolator(android.view.animation.AnimationUtils.loadInterpolator(
                        requireContext(), android.R.interpolator.fast_out_slow_in))
                .start();
    }

    private void attachLottie(View stateRow) {
        if (!(stateRow instanceof ViewGroup)) return;
        ViewGroup vg = (ViewGroup) stateRow;
        lottieListening = createLottie(vg);
        lottieThinking = createLottie(vg);
        if (lottieListening != null) vg.addView(lottieListening, 0);
        if (lottieThinking != null) vg.addView(lottieThinking, 0);
        if (lottieListening != null) lottieListening.setVisibility(View.GONE);
        if (lottieThinking != null) lottieThinking.setVisibility(View.GONE);
    }

    private LottieAnimationView createLottie(ViewGroup parent) {
        try {
            LottieAnimationView v = new LottieAnimationView(parent.getContext());
            int size = (int) (parent.getResources().getDisplayMetrics().density * 120);
            ViewGroup.LayoutParams lp = new ViewGroup.LayoutParams(size, size);
            v.setLayoutParams(lp);
            v.setRepeatCount(LottieDrawable.INFINITE);
            v.setRepeatMode(LottieDrawable.RESTART);
            v.setScaleType(android.widget.ImageView.ScaleType.CENTER_INSIDE);
            v.setVisibility(View.GONE);
            return v;
        } catch (Exception e) {
            return null;
        }
    }

    private void playLottie(LottieAnimationView view, String asset) {
        if (view == null) return;
        try {
            view.setAnimation(asset);
            view.setVisibility(View.VISIBLE);
            view.playAnimation();
        } catch (Exception e) {
            view.setVisibility(View.GONE);
        }
    }

    private void stopLottie(LottieAnimationView view) {
        if (view == null) return;
        view.cancelAnimation();
        view.setVisibility(View.GONE);
    }

    private void startHeaderGlow(View headerGlow) {
        if (headerGlow == null) return;
        headerGlowAnimator = ValueAnimator.ofFloat(0.08f, 0.35f);
        headerGlowAnimator.setDuration(1800);
        headerGlowAnimator.setRepeatMode(ValueAnimator.REVERSE);
        headerGlowAnimator.setRepeatCount(ValueAnimator.INFINITE);
        headerGlowAnimator.addUpdateListener(animation ->
                headerGlow.setAlpha((float) animation.getAnimatedValue()));
        headerGlowAnimator.start();
    }

    // -------------------------
    // Cleanup
    // -------------------------

    private void cleanup() {
        handler.removeCallbacks(voiceFinalizeFallback);

        try {
            if (speechRecognizer != null) {
                speechRecognizer.cancel();
                speechRecognizer.destroy();
            }
        } catch (Exception ignore) {}
        speechRecognizer = null;
        speechIntent = null;

        if (headerGlowAnimator != null) headerGlowAnimator.cancel();
        if (streamingRenderer != null) streamingRenderer.cancel();
        if (listeningController != null) listeningController.cancel();

        if (etInput != null && composerWatcher != null) {
            try { etInput.removeTextChangedListener(composerWatcher); } catch (Exception ignore) {}
        }
        composerWatcher = null;

        shutdownTts();
        hideBusyUi();
    }

    @Override
    public void onDismiss(@NonNull android.content.DialogInterface dialog) {
        super.onDismiss(dialog);
        cleanup();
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
        cleanup();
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
                    if (getView() != null) TranslationManager.apply(getView(), requireContext());
                }
            };
        }
        prefs.registerOnSharedPreferenceChangeListener(langListener);

        if (tmLangListener == null) {
            tmLangListener = lang -> {
                if (!isAdded()) return;
                applyTranslations();
                if (getView() != null) TranslationManager.apply(getView(), requireContext());
            };
        }
        TranslationManager.addLangListener(tmLangListener);
    }

    // -------------------------
    // Locale helpers for voice + TTS
    // -------------------------

    private Locale localeForAppLanguage() {
        String lang = TranslationManager.currentLang(requireContext());
        if ("te".equals(lang)) return new Locale("te", "IN");
        if ("hi".equals(lang)) return new Locale("hi", "IN");
        if ("ta".equals(lang)) return new Locale("ta", "IN");
        if ("kn".equals(lang)) return new Locale("kn", "IN");
        if ("ml".equals(lang)) return new Locale("ml", "IN");
        return Locale.US;
    }

    private String toTag(Locale loc) {
        try { return loc.toLanguageTag(); } catch (Exception ignore) { }
        return loc.getLanguage() + (TextUtils.isEmpty(loc.getCountry()) ? "" : "-" + loc.getCountry());
    }
}
