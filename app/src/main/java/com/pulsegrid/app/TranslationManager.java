package com.pulsegrid.app;

import android.content.Context;
import android.content.SharedPreferences;
import android.text.TextUtils;
import android.view.View;

import java.lang.ref.WeakReference;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Minimal language preference manager.
 *
 * ✅ Stores patient language in SharedPreferences (UserPrefs/patient_lang)
 * ✅ Notifies listeners when language changes
 * ✅ Keeps old TranslationManager APIs so older code compiles
 *
 * NOTE: This class does NOT translate app UI anymore.
 * If you want translation in chat, use OnDeviceTranslator (ML Kit) separately.
 */
public final class TranslationManager {

    private TranslationManager() {}

    public static final String LANG_EN = "en";
    public static final String LANG_HI = "hi";
    public static final String LANG_TA = "ta";
    public static final String LANG_TE = "te";
    public static final String LANG_KN = "kn";
    public static final String LANG_ML = "ml";

    public static final String[] SUPPORTED = new String[]{
            LANG_EN, LANG_HI, LANG_TA, LANG_TE, LANG_KN, LANG_ML
    };

    private static final String PREFS = "UserPrefs";
    private static final String PREF_KEY_LANG = "patient_lang";

    // -------------------------
    // Language getters / setters
    // -------------------------

    /** Current language code (default = "en") */
    public static String currentLang(Context ctx) {
        if (ctx == null) return LANG_EN;
        SharedPreferences prefs = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        String lang = prefs.getString(PREF_KEY_LANG, LANG_EN);
        return sanitizeLang(lang);
    }

    /** ✅ Expected by other code */
    public static String getPatientLang(Context ctx) {
        return currentLang(ctx);
    }

    /** Set patient language (persists + notifies listeners) */
    public static void setLang(Context ctx, String lang) {
        if (ctx == null) return;
        String safe = sanitizeLang(lang);
        SharedPreferences prefs = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        prefs.edit().putString(PREF_KEY_LANG, safe).apply();
        notifyLangChanged(safe);
    }

    /** Optional alias */
    public static void setPatientLang(Context ctx, String lang) {
        setLang(ctx, lang);
    }

    public static String displayName(String lang) {
        switch (sanitizeLang(lang)) {
            case LANG_HI: return "Hindi";
            case LANG_TA: return "Tamil";
            case LANG_TE: return "Telugu";
            case LANG_KN: return "Kannada";
            case LANG_ML: return "Malayalam";
            default: return "English";
        }
    }

    // -------------------------
    // Listener support
    // -------------------------

    public interface LangListener {
        void onLangChanged(String lang);
    }

    private static final CopyOnWriteArrayList<WeakReference<LangListener>> LANG_LISTENERS =
            new CopyOnWriteArrayList<>();

    public static void addLangListener(LangListener listener) {
        if (listener == null) return;
        LANG_LISTENERS.addIfAbsent(new WeakReference<>(listener));
    }

    public static void removeLangListener(LangListener listener) {
        if (listener == null) return;
        for (WeakReference<LangListener> ref : LANG_LISTENERS) {
            LangListener l = ref.get();
            if (l == null || l == listener) {
                LANG_LISTENERS.remove(ref);
            }
        }
    }

    private static void notifyLangChanged(String lang) {
        for (WeakReference<LangListener> ref : LANG_LISTENERS) {
            LangListener l = ref.get();
            if (l == null) {
                LANG_LISTENERS.remove(ref);
            } else {
                l.onLangChanged(lang);
            }
        }
    }

    // -------------------------
    // Translation APIs (compatibility)
    // -------------------------

    /**
     * Compatibility method: returns original text.
     * (App UI translations removed intentionally.)
     */
    public static String t(Context ctx, String text) {
        return text == null ? "" : text;
    }

    /**
     * Compatibility overload: returns original text.
     */
    public static String t(String text, String lang) {
        return text == null ? "" : text;
    }

    /**
     * ✅ Your project calls this from PatientHomeFragment/PatientRiskFragment.
     * Keep it for compatibility. No translation now; just returns input.
     */
    public static String translateWithContext(Context ctx, String text) {
        return text == null ? "" : text;
    }

    /**
     * Compatibility method: no-op now, kept so call sites compile.
     */
    public static void apply(View root, Context ctx) {
        // no-op intentionally
    }

    // -------------------------
    // Helpers
    // -------------------------

    private static String sanitizeLang(String lang) {
        if (TextUtils.isEmpty(lang)) return LANG_EN;
        String l = lang.trim().toLowerCase();

        for (String s : SUPPORTED) {
            if (s.equals(l)) return l;
        }
        return LANG_EN;
    }
}
