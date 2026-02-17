package com.pulsegrid.app;

import android.content.Context;
import android.content.SharedPreferences;
import android.util.Log;

import androidx.security.crypto.EncryptedSharedPreferences;
import androidx.security.crypto.MasterKey;

import java.io.IOException;
import java.security.GeneralSecurityException;
import java.util.ArrayList;
import java.util.List;

public class PatientAiPrefs {
    private static final String TAG = "PatientAiPrefs";
    private static final String PREF_NAME = "patient_ai_prefs";
    private static final String KEY_API = "api_key";
    private static final String KEY_HISTORY_PREFIX = "chat_";

    private final SharedPreferences prefs;
    private final String patientId;

    public PatientAiPrefs(Context ctx, String patientId) {
        this.patientId = patientId;
        this.prefs = createPrefs(ctx);
    }

    private SharedPreferences createPrefs(Context ctx) {
        try {
            MasterKey masterKey = new MasterKey.Builder(ctx)
                    .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
                    .build();
            return EncryptedSharedPreferences.create(
                    ctx,
                    PREF_NAME,
                    masterKey,
                    EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
                    EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
            );
        } catch (GeneralSecurityException | IOException e) {
            Log.w(TAG, "Falling back to normal SharedPreferences", e);
            return ctx.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE);
        }
    }

    public void saveApiKey(String key) {
        prefs.edit().putString(KEY_API, key).apply();
    }

    public String getApiKey() {
        return prefs.getString(KEY_API, null);
    }

    public void clearApiKey() {
        prefs.edit().remove(KEY_API).apply();
    }

    public void saveMessages(List<PatientChatMessage> messages) {
        if (messages == null) return;
        List<PatientChatMessage> trimmed = new ArrayList<>();
        int start = Math.max(0, messages.size() - 20);
        for (int i = start; i < messages.size(); i++) trimmed.add(messages.get(i));
        prefs.edit().putString(KEY_HISTORY_PREFIX + patientId, new com.google.gson.Gson().toJson(trimmed)).apply();
    }

    public List<PatientChatMessage> loadMessages() {
        String raw = prefs.getString(KEY_HISTORY_PREFIX + patientId, null);
        if (raw == null) return new ArrayList<>();
        try {
            java.lang.reflect.Type type = new com.google.gson.reflect.TypeToken<List<PatientChatMessage>>() {}.getType();
            List<PatientChatMessage> list = new com.google.gson.Gson().fromJson(raw, type);
            return list != null ? list : new ArrayList<>();
        } catch (Exception e) {
            Log.w(TAG, "Failed to parse chat messages", e);
            return new ArrayList<>();
        }
    }

    public void clearMessages() {
        prefs.edit().remove(KEY_HISTORY_PREFIX + patientId).apply();
    }
}
