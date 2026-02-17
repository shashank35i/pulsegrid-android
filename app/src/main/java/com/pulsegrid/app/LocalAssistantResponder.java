package com.pulsegrid.app;

import android.content.Context;
import android.text.TextUtils;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

public class LocalAssistantResponder {

    public static boolean isTargetLanguage(Context ctx, String reply) {
        String lang = TranslationManager.currentLang(ctx);
        if ("te".equals(lang)) return containsRange(reply, 0x0C00, 0x0C7F);
        if ("hi".equals(lang)) return containsRange(reply, 0x0900, 0x097F);
        if ("ta".equals(lang)) return containsRange(reply, 0x0B80, 0x0BFF);
        if ("kn".equals(lang)) return containsRange(reply, 0x0C80, 0x0CFF);
        if ("ml".equals(lang)) return containsRange(reply, 0x0D00, 0x0D7F);
        return true;
    }

    public static String tryRespond(Context ctx,
                                    String risk,
                                    String category,
                                    ArrayList<PredictedAlertRepository.PredictedItem> predicted,
                                    HashMap<String, String> labs,
                                    String patientSummary,
                                    String userMsg) {

        String q = safe(userMsg).toLowerCase(Locale.ROOT);

        boolean looksHealth = containsAny(q,
                "risk","precaution","labs","lab","doctor","seek care","today","diet","food",
                "exercise","sleep","bp","sugar","cholesterol","medicine","symptom","symptoms",
                "warning","emergency","care","appointment","high","low","medium");

        boolean isChip = equalsAny(q.trim(),
                "explain my risk",
                "explain my latest labs",
                "what should i do today?",
                "when to contact doctor?");

        if (!looksHealth && !isChip) return ""; // let Gemini handle open-domain

        return buildLocalAnswer(ctx, risk, category, labs);
    }

    public static String forceLanguageFallback(Context ctx,
                                               String risk,
                                               String category,
                                               ArrayList<PredictedAlertRepository.PredictedItem> predicted,
                                               HashMap<String, String> labs,
                                               String patientSummary,
                                               String userMsg) {
        return buildLocalAnswer(ctx, risk, category, labs);
    }

    private static String buildLocalAnswer(Context ctx, String risk, String category, HashMap<String, String> labs) {
        String lang = TranslationManager.currentLang(ctx);
        if ("te".equals(lang)) return buildTelugu(risk, category, labs);
        if ("hi".equals(lang)) return buildHindi(risk);
        if ("ta".equals(lang)) return buildTamil(risk);
        if ("kn".equals(lang)) return buildKannada(risk);
        if ("ml".equals(lang)) return buildMalayalam(risk);
        return buildEnglish(risk, category, labs);
    }

    private static String buildTelugu(String risk, String category, HashMap<String, String> labs) {
        StringBuilder sb = new StringBuilder();
        sb.append("• మీ రిస్క్ స్థాయి: ").append(riskLabelTe(risk)).append("\n");
        if (!TextUtils.isEmpty(category)) sb.append("• విభాగం: ").append(category).append("\n");

        if ("HIGH".equalsIgnoreCase(risk)) {
            sb.append("• ఇది HIGH రిస్క్. వెంటనే డాక్టర్‌ను సంప్రదించండి.\n");
        }

        sb.append("• ఇవాళ చేయాల్సింది:\n");
        sb.append("  - నీరు ఎక్కువ తాగండి, ఉప్పు/చక్కెర తగ్గించండి\n");
        sb.append("  - 7–8 గంటలు నిద్ర, 15–20 నిమిషాలు లైట్ నడక\n");

        if (labs != null && !labs.isEmpty()) {
            sb.append("• తాజా ల్యాబ్స్: ");
            int i = 0;
            for (Map.Entry<String, String> e : labs.entrySet()) {
                if (i++ >= 6) break;
                sb.append(e.getKey()).append("=").append(e.getValue());
                if (i < 6) sb.append(", ");
            }
            sb.append("\n");
        } else {
            sb.append("• తాజా ల్యాబ్స్: అందుబాటులో లేవు\n");
        }

        sb.append("• డాక్టర్‌ను ఎప్పుడు సంప్రదించాలి:\n");
        sb.append("  - ఛాతి నొప్పి / శ్వాస తీసుకోవడం కష్టం / మూర్చ\n");
        sb.append("  - లక్షణాలు సడన్‌గా పెరగడం లేదా HIGH అలర్ట్\n");
        return sb.toString().trim();
    }

    private static String buildEnglish(String risk, String category, HashMap<String, String> labs) {
        StringBuilder sb = new StringBuilder();
        sb.append("• Risk level: ").append(riskLabelEn(risk)).append("\n");
        if (!TextUtils.isEmpty(category)) sb.append("• Category: ").append(category).append("\n");
        if ("HIGH".equalsIgnoreCase(risk)) sb.append("• HIGH risk: contact your doctor urgently.\n");
        sb.append("• Today: hydrate, reduce salt/sugar, sleep 7–8h, light walk 15–20 min.\n");
        if (labs != null && !labs.isEmpty()) {
            sb.append("• Labs: ");
            int i = 0;
            for (Map.Entry<String, String> e : labs.entrySet()) {
                if (i++ >= 6) break;
                sb.append(e.getKey()).append("=").append(e.getValue());
                if (i < 6) sb.append(", ");
            }
            sb.append("\n");
        }
        sb.append("• Seek care if chest pain, breathing trouble, fainting, sudden worsening.\n");
        return sb.toString().trim();
    }

    private static String buildHindi(String risk) {
        return "• जोखिम स्तर: " + riskLabelHi(risk) + "\n"
                + "• आज: पानी ज़्यादा, नमक/चीनी कम, 7–8 घंटे नींद, 15–20 मिनट हल्की वॉक\n"
                + ("HIGH".equalsIgnoreCase(risk) ? "• HIGH जोखिम: तुरंत डॉक्टर से संपर्क करें\n" : "")
                + "• कब डॉक्टर को दिखाएँ: छाती दर्द, सांस में तकलीफ, बेहोशी, अचानक लक्षण बढ़ना";
    }

    private static String buildTamil(String risk) {
        return "• அபாய நிலை: " + riskLabelTa(risk) + "\n"
                + "• இன்று: தண்ணீர் அதிகம், உப்பு/சர்க்கரை குறைவு, 7–8 மணி தூக்கம், 15–20 நிமிடம் லேசான நடை\n"
                + ("HIGH".equalsIgnoreCase(risk) ? "• HIGH அபாயம்: உடனே மருத்துவரை தொடர்பு கொள்ளுங்கள்\n" : "")
                + "• எப்போது: மார்வலி, மூச்சுத்திணறல், மயக்கம், திடீர் மோசமாதல்";
    }

    private static String buildKannada(String risk) {
        return "• ಅಪಾಯ ಮಟ್ಟ: " + riskLabelKn(risk) + "\n"
                + "• ಇಂದು: ಹೆಚ್ಚು ನೀರು, ಉಪ್ಪು/ಸಕ್ಕರೆ ಕಡಿಮೆ, 7–8 ಗಂಟೆ ನಿದ್ರೆ, 15–20 ನಿ. ಲಘು ನಡೆ\n"
                + ("HIGH".equalsIgnoreCase(risk) ? "• HIGH ಅಪಾಯ: ತಕ್ಷಣ ವೈದ್ಯರನ್ನು ಸಂಪರ್ಕಿಸಿ\n" : "")
                + "• ಯಾವಾಗ: ಎದೆನೋವು, ಉಸಿರಾಟ ಕಷ್ಟ, ಮೂರ್ಚೆ, ತಕ್ಷಣ ಕೆಡಲು";
    }

    private static String buildMalayalam(String risk) {
        return "• റിസ്‌ക് നില: " + riskLabelMl(risk) + "\n"
                + "• ഇന്ന്: വെള്ളം കൂടുതൽ, ഉപ്പ്/പഞ്ചസാര കുറയ്‌ക്കുക, 7–8 മണിക്കൂർ ഉറക്കം, 15–20 മിനിറ്റ് ലഘു നടക്കൽ\n"
                + ("HIGH".equalsIgnoreCase(risk) ? "• HIGH റിസ്‌ക്: ഉടൻ ഡോക്ടറെ ബന്ധപ്പെടുക\n" : "")
                + "• എപ്പോൾ: നെഞ്ചുവേദന, ശ്വാസക്കഷ്ടം, ബോധക്ഷയം, പെട്ടെന്ന് മോശമാകുക";
    }

    private static String riskLabelTe(String r) {
        if ("HIGH".equalsIgnoreCase(r)) return "అధికం (HIGH)";
        if ("MEDIUM".equalsIgnoreCase(r)) return "మధ్యస్థం (MEDIUM)";
        return "తక్కువ (LOW)";
    }
    private static String riskLabelEn(String r) {
        if ("HIGH".equalsIgnoreCase(r)) return "HIGH";
        if ("MEDIUM".equalsIgnoreCase(r)) return "MEDIUM";
        return "LOW";
    }
    private static String riskLabelHi(String r) {
        if ("HIGH".equalsIgnoreCase(r)) return "उच्च (HIGH)";
        if ("MEDIUM".equalsIgnoreCase(r)) return "मध्यम (MEDIUM)";
        return "कम (LOW)";
    }
    private static String riskLabelTa(String r) {
        if ("HIGH".equalsIgnoreCase(r)) return "அதிகம் (HIGH)";
        if ("MEDIUM".equalsIgnoreCase(r)) return "நடுத்தரம் (MEDIUM)";
        return "குறைவு (LOW)";
    }
    private static String riskLabelKn(String r) {
        if ("HIGH".equalsIgnoreCase(r)) return "ಹೆಚ್ಚು (HIGH)";
        if ("MEDIUM".equalsIgnoreCase(r)) return "ಮಧ್ಯಮ (MEDIUM)";
        return "ಕಡಿಮೆ (LOW)";
    }
    private static String riskLabelMl(String r) {
        if ("HIGH".equalsIgnoreCase(r)) return "ഉയരം (HIGH)";
        if ("MEDIUM".equalsIgnoreCase(r)) return "മധ്യം (MEDIUM)";
        return "കുറവ് (LOW)";
    }

    private static boolean containsRange(String s, int start, int end) {
        if (s == null) return false;
        for (int i = 0; i < s.length(); i++) {
            int cp = s.codePointAt(i);
            if (cp >= start && cp <= end) return true;
        }
        return false;
    }

    private static boolean containsAny(String s, String... keys) {
        if (s == null) return false;
        for (String k : keys) if (s.contains(k)) return true;
        return false;
    }

    private static boolean equalsAny(String s, String... keys) {
        for (String k : keys) if (s.equals(k)) return true;
        return false;
    }

    private static String safe(String s) { return s == null ? "" : s; }
}
