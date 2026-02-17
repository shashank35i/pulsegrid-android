package com.pulsegrid.app.ai;

import android.content.Context;
import android.content.res.AssetFileDescriptor;
import android.content.res.AssetManager;
import android.util.Log;

import org.json.JSONException;
import org.json.JSONObject;
import org.tensorflow.lite.Interpreter;

import java.io.ByteArrayOutputStream;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

public final class PulseGridabPredictor {
    private static final String TAG = "PulseGridabPredictor";
    private static final String MODEL_DIR = "pulsegrid_model";
    private static final String MODEL_FILE = "pulsegrid_universal.tflite";
    private static final String META_FILE = "pulsegrid_model_meta.json";

    private static volatile PulseGridabPredictor INSTANCE;

    private final Interpreter interpreter;
    private final int maxHistory;
    private final float eps;
    private final float clipRatio;
    private final String modelVersion;
    private final float[][] inputBuffer;
    private final float[][] outputBuffer;

    private PulseGridabPredictor(Context context) throws IOException {
        Context appContext = context.getApplicationContext();
        JSONObject meta = loadMeta(appContext.getAssets());
        this.maxHistory = Math.max(1, meta.optInt("max_history", 8));
        this.eps = (float) meta.optDouble("eps", 1e-3);
        this.clipRatio = (float) meta.optDouble("clip_ratio", 0.5);
        this.modelVersion = meta.optString("model_version", "tflite");
        ByteBuffer modelBuffer = loadModelFile(appContext);
        this.interpreter = new Interpreter(modelBuffer);
        this.inputBuffer = new float[1][maxHistory];
        this.outputBuffer = new float[1][1];
        selfTest();
    }

    public static PulseGridabPredictor getInstance(Context context) {
        if (context == null) return null;
        if (INSTANCE == null) {
            synchronized (PulseGridabPredictor.class) {
                if (INSTANCE == null) {
                    try {
                        INSTANCE = new PulseGridabPredictor(context);
                    } catch (IOException e) {
                    Log.e(TAG, "Failed to create PulseGridabPredictor", e);
                        return null;
                    }
                }
            }
        }
        return INSTANCE;
    }

    public static Map<String, PredictionResult> predictForParameterHistories(Map<String, List<Double>> histories) {
        PulseGridabPredictor predictor = INSTANCE;
        if (predictor == null || histories == null) return Collections.emptyMap();
        return predictor.computePredictions(histories);
    }

    public static Map<String, PredictionResult> predictForParameterHistories(Context context,
                                                                             Map<String, List<Double>> histories) {
        PulseGridabPredictor predictor = getInstance(context);
        if (predictor == null || histories == null) return Collections.emptyMap();
        return predictor.computePredictions(histories);
    }

    private Map<String, PredictionResult> computePredictions(Map<String, List<Double>> histories) {
        Map<String, PredictionResult> predictions = new HashMap<>();
        for (Map.Entry<String, List<Double>> entry : histories.entrySet()) {
            PredictionResult result = predictNext(entry.getValue());
            if (result != null) {
                predictions.put(entry.getKey(), result);
            }
        }
        return predictions;
    }

    public PredictionResult predictNext(List<Double> historyValues) {
        if (historyValues == null) {
            return null;
        }
        List<Double> cleaned = new ArrayList<>(historyValues.size());
        for (Double value : historyValues) {
            if (value == null || value.isInfinite() || value.isNaN()) continue;
            cleaned.add(value);
        }
        if (cleaned.isEmpty()) {
            return null;
        }

        int historyCount = cleaned.size();
        double last = cleaned.get(historyCount - 1);
        double denom = Math.max(Math.abs(last), eps);
        int toCopy = Math.min(historyCount, maxHistory);
        int padCount = maxHistory - toCopy;
        for (int i = 0; i < padCount; i++) {
            inputBuffer[0][i] = 0f;
        }
        for (int i = 0; i < toCopy; i++) {
            double value = cleaned.get(historyCount - toCopy + i);
            inputBuffer[0][padCount + i] = (float) ((value - last) / denom);
        }

        double predictedRatio;
        synchronized (interpreter) {
            interpreter.run(inputBuffer, outputBuffer);
            predictedRatio = outputBuffer[0][0];
        }
        double predictedNext = last + predictedRatio * denom;
        double variance = computeVariance(cleaned);
        double confidence = computeConfidence(variance, historyCount);
        String debug = String.format(Locale.US,
                "model=%s count=%d variance=%.4f ratio=%.4f denom=%.4f",
                modelVersion,
                historyCount,
                variance,
                predictedRatio,
                denom);
        return new PredictionResult(predictedNext, confidence, modelVersion, historyCount, debug);
    }

    public void close() {
        synchronized (PulseGridabPredictor.class) {
            interpreter.close();
            INSTANCE = null;
        }
    }

    private void selfTest() {
        List<Double> dummy = new ArrayList<>(maxHistory);
        double value = 1.0;
        for (int i = 0; i < maxHistory; i++) {
            dummy.add(value);
        }
        PredictionResult result = predictNext(dummy);
        if (result != null) {
            Log.d(TAG, "PulseGridabPredictor selfTest result=" + result.predictedValue);
        }
    }

    private double computeVariance(List<Double> values) {
        if (values == null || values.isEmpty()) return 0d;
        double mean = 0d;
        for (Double v : values) {
            mean += v;
        }
        mean /= values.size();
        double sum = 0d;
        for (Double v : values) {
            double delta = v - mean;
            sum += delta * delta;
        }
        return sum / values.size();
    }

    private double computeConfidence(double variance, int count) {
        if (count < 2) return 0.3d;
        double base = count >= maxHistory ? 0.7d : 0.4d;
        double bonus = Math.max(0d, 0.2d - Math.min(variance, 0.2d));
        return Math.min(0.95d, base + bonus);
    }

    private static JSONObject loadMeta(AssetManager assets) throws IOException {
        try (InputStream is = assets.open(MODEL_DIR + "/" + META_FILE);
             ByteArrayOutputStream baos = new ByteArrayOutputStream()) {
            byte[] tmp = new byte[1024];
            int read;
            while ((read = is.read(tmp)) != -1) {
                baos.write(tmp, 0, read);
            }
            try {
                return new JSONObject(baos.toString(StandardCharsets.UTF_8));
            } catch (JSONException e) {
                throw new IOException("Failed to parse meta JSON", e);
            }
        }
    }

    private static ByteBuffer loadModelFile(Context context) throws IOException {
        AssetManager assets = context.getAssets();
        try (AssetFileDescriptor afd = assets.openFd(MODEL_DIR + "/" + MODEL_FILE);
             FileInputStream fis = new FileInputStream(afd.getFileDescriptor())) {
            FileChannel channel = fis.getChannel();
            return channel.map(FileChannel.MapMode.READ_ONLY, afd.getStartOffset(), afd.getDeclaredLength());
        }
    }
}
