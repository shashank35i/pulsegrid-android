package com.pulsegrid.app;

import android.content.Context;
import android.content.SharedPreferences;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.google.android.gms.tasks.Task;
import com.google.android.gms.tasks.TaskCompletionSource;
import com.google.firebase.functions.FirebaseFunctions;
import com.google.firebase.functions.HttpsCallableResult;
import com.google.gson.Gson;
import com.google.gson.reflect.TypeToken;

import java.lang.reflect.Type;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public class PatientAiChatRepository {

    private static final String TAG = "PatientAiChatRepo";
    private static final String PREF_NAME = "PatientChatPrefs";

    private final FirebaseFunctions functions;
    private final SharedPreferences prefs;
    private final Gson gson = new Gson();
    private final String patientId;

    public PatientAiChatRepository(@NonNull Context ctx, @NonNull String patientId) {
        this.functions = FirebaseFunctions.getInstance();
        this.prefs = ctx.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE);
        this.patientId = patientId;
    }

    public List<PatientChatMessage> loadMessages() {
        String raw = prefs.getString(getKey(), null);
        if (raw == null) return new ArrayList<>();
        try {
            Type type = new TypeToken<List<PatientChatMessage>>() {}.getType();
            List<PatientChatMessage> list = gson.fromJson(raw, type);
            return list != null ? list : new ArrayList<>();
        } catch (Exception e) {
            Log.w(TAG, "Failed to parse chat history", e);
            return new ArrayList<>();
        }
    }

    public void persistMessages(List<PatientChatMessage> messages) {
        if (messages == null) return;
        List<PatientChatMessage> trimmed = new ArrayList<>();
        int start = Math.max(0, messages.size() - 10);
        for (int i = start; i < messages.size(); i++) trimmed.add(messages.get(i));
        prefs.edit().putString(getKey(), gson.toJson(trimmed)).apply();
    }

    public Task<AiReply> sendMessage(@NonNull String doctorId,
                                     @Nullable String category,
                                     @NonNull String riskLevel,
                                     @NonNull List<PredictedAlertRepository.PredictedItem> predictedItems,
                                     @NonNull Map<String, String> lastLabs,
                                     @NonNull String userMessage,
                                     @Nullable String conversationId) {

        Map<String, Object> data = new HashMap<>();
        data.put("patientId", patientId);
        data.put("doctorId", doctorId);
        data.put("category", category != null ? category : "");
        data.put("riskLevel", riskLevel);
        data.put("userMessage", userMessage);
        data.put("conversationId", conversationId);

        List<Map<String, Object>> compactItems = new ArrayList<>();
        for (PredictedAlertRepository.PredictedItem item : predictedItems) {
            if (item == null) continue;
            Map<String, Object> map = new HashMap<>();
            map.put("name", item.name);
            map.put("predictedValue", item.predictedValue);
            map.put("thresholdRule", item.thresholdRule);
            map.put("confidence", item.confidence);
            compactItems.add(map);
        }
        data.put("predictedItems", compactItems);
        data.put("lastLabs", lastLabs);

        TaskCompletionSource<AiReply> tcs = new TaskCompletionSource<>();
        functions
                .getHttpsCallable("patientAiChat")
                .call(data)
                .addOnSuccessListener(result -> {
                    AiReply reply = parseReply(result);
                    if (reply != null) {
                        tcs.setResult(reply);
                    } else {
                        tcs.setException(new IllegalStateException("Empty AI reply"));
                    }
                })
                .addOnFailureListener(tcs::setException);
        return tcs.getTask();
    }

    @Nullable
    private AiReply parseReply(@Nullable HttpsCallableResult result) {
        if (result == null || result.getData() == null) return null;
        try {
            @SuppressWarnings("unchecked")
            Map<String, Object> map = (Map<String, Object>) result.getData();
            String replyText = map.get("replyText") != null ? map.get("replyText").toString() : null;
            String convId = map.get("conversationId") != null ? map.get("conversationId").toString() : null;
            String safety = map.get("safetyTag") != null ? map.get("safetyTag").toString() : null;
            String model = map.get("modelVersion") != null ? map.get("modelVersion").toString() : null;
            if (replyText == null) return null;
            return new AiReply(replyText, convId, safety, model);
        } catch (Exception e) {
            Log.w(TAG, "Failed to parse AI reply", e);
            return null;
        }
    }

    private String getKey() {
        return "patient_chat_" + patientId;
    }

    public static class AiReply {
        public final String text;
        public final String conversationId;
        public final String safetyTag;
        public final String modelVersion;

        public AiReply(String text, String conversationId, String safetyTag, String modelVersion) {
            this.text = text;
            this.conversationId = conversationId;
            this.safetyTag = safetyTag;
            this.modelVersion = modelVersion;
        }
    }
}
