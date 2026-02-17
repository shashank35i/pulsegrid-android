package com.pulsegrid.app;

import android.text.TextUtils;

import java.util.Locale;

public final class FeatureHasher {

    // Must match training script
    public static final int DIM = 512;
    public static final int NUM_CLASSES = 7;

    private FeatureHasher() {}

    public static float[] featurize(String userText, String risk, String category) {
        float[] x = new float[DIM];

        String t = userText == null ? "" : userText.toLowerCase(Locale.ROOT);
        String r = risk == null ? "" : risk.toLowerCase(Locale.ROOT);
        String c = category == null ? "" : category.toLowerCase(Locale.ROOT);

        hashAdd(x, t);
        hashAdd(x, "risk_" + r);
        if (!TextUtils.isEmpty(c)) hashAdd(x, "cat_" + c);

        // normalize
        float norm = 0f;
        for (float v : x) norm += v * v;
        norm = (float) Math.sqrt(Math.max(1e-6, norm));
        for (int i = 0; i < x.length; i++) x[i] /= norm;

        return x;
    }

    private static void hashAdd(float[] x, String text) {
        String[] parts = text.split("[^a-z0-9\\u0c00-\\u0c7f]+");
        for (String p : parts) {
            if (p == null) continue;
            p = p.trim();
            if (p.isEmpty()) continue;

            int h = murmur(p);
            int idx = Math.floorMod(h, DIM);
            // signed hashing
            x[idx] += ((h & 1) == 0) ? 1f : -1f;
        }
    }

    private static int murmur(String s) {
        byte[] data = s.getBytes();
        int h = 0x9747b28c;
        int len = data.length;
        int i = 0;
        while (len >= 4) {
            int k = (data[i] & 0xff) | ((data[i+1] & 0xff) << 8) | ((data[i+2] & 0xff) << 16) | ((data[i+3] & 0xff) << 24);
            k *= 0x5bd1e995;
            k ^= k >>> 24;
            k *= 0x5bd1e995;

            h *= 0x5bd1e995;
            h ^= k;

            i += 4;
            len -= 4;
        }
        switch (len) {
            case 3: h ^= (data[i+2] & 0xff) << 16;
            case 2: h ^= (data[i+1] & 0xff) << 8;
            case 1: h ^= (data[i] & 0xff);
                h *= 0x5bd1e995;
        }
        h ^= h >>> 13;
        h *= 0x5bd1e995;
        h ^= h >>> 15;
        return h;
    }

    /**
     * This mapping must match the training label mapping.
     */
    public static int classIndexToTemplate(int idx) {
        switch (idx) {
            case 0: return AssistantReplyComposer.TPL_GREETING;
            case 1: return AssistantReplyComposer.TPL_RISK_EXPLAIN;
            case 2: return AssistantReplyComposer.TPL_TODAY_ACTIONS;
            case 3: return AssistantReplyComposer.TPL_DIET;
            case 4: return AssistantReplyComposer.TPL_CONTACT;
            case 5: return AssistantReplyComposer.TPL_LAB_EXPLAIN;
            default: return AssistantReplyComposer.TPL_UNKNOWN;
        }
    }
}
