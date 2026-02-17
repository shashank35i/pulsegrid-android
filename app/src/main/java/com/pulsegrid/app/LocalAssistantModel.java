package com.pulsegrid.app;

import android.content.Context;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

public final class LocalAssistantModel {

    private static volatile LocalAssistantModel instance;
    private final Context appCtx;

    private LocalAssistantModel(Context ctx) {
        this.appCtx = ctx.getApplicationContext();
    }

    public static LocalAssistantModel getInstance(Context ctx) {
        if (instance == null) {
            synchronized (LocalAssistantModel.class) {
                if (instance == null) instance = new LocalAssistantModel(ctx);
            }
        }
        return instance;
    }

    /**
     * Generate assistant reply locally.
     *
     * @param systemPrompt strict instruction
     * @param payloadJson  JSON context (risk/labs/signals/userQuestion/lang)
     *
     * @return reply text OR null to indicate "no model available"
     */
    @Nullable
    public String generate(@NonNull String systemPrompt, @NonNull String payloadJson) throws Exception {
        // TODO: Replace with real offline model runtime.
        // Example (later):
        // return LlamaRunner.get(appCtx).generate(systemPrompt, payloadJson);

        return null; // offline model not wired yet -> fallback to OfflinePrecautionsEngine
    }
}
