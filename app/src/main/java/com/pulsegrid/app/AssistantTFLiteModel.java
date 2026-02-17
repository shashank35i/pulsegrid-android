package com.pulsegrid.app;

import android.content.Context;
import android.content.res.AssetFileDescriptor;
import android.text.TextUtils;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import org.tensorflow.lite.Interpreter;

import java.io.FileInputStream;
import java.nio.MappedByteBuffer;
import java.nio.channels.FileChannel;
import java.util.Locale;

public final class AssistantTFLiteModel {

    private static volatile AssistantTFLiteModel instance;
    private Interpreter tflite;

    private AssistantTFLiteModel() {}

    public static AssistantTFLiteModel getInstance() {
        if (instance == null) {
            synchronized (AssistantTFLiteModel.class) {
                if (instance == null) instance = new AssistantTFLiteModel();
            }
        }
        return instance;
    }

    public void init(@NonNull Context ctx) throws Exception {
        if (tflite != null) return;
        MappedByteBuffer model = loadModelFile(ctx, "assistant_intent.tflite");
        Interpreter.Options opts = new Interpreter.Options();
        opts.setNumThreads(2);
        tflite = new Interpreter(model, opts);
    }

    public void close() {
        if (tflite != null) {
            tflite.close();
            tflite = null;
        }
    }

    /**
     * @return templateId (maps to AssistantReplyComposer)
     */
    public int predictTemplateId(@NonNull String userText,
                                 @NonNull String riskLevel,
                                 @Nullable String category) {

        if (tflite == null) return AssistantReplyComposer.TPL_UNKNOWN;

        float[] features = FeatureHasher.featurize(userText, riskLevel, category);
        float[][] input = new float[][]{features};   // [1, D]
        float[][] out = new float[1][FeatureHasher.NUM_CLASSES]; // [1, C]

        tflite.run(input, out);

        int best = 0;
        float bestVal = out[0][0];
        for (int i = 1; i < out[0].length; i++) {
            if (out[0][i] > bestVal) {
                bestVal = out[0][i];
                best = i;
            }
        }
        return FeatureHasher.classIndexToTemplate(best);
    }

    private MappedByteBuffer loadModelFile(Context context, String assetName) throws Exception {
        AssetFileDescriptor fileDescriptor = context.getAssets().openFd(assetName);
        FileInputStream inputStream = new FileInputStream(fileDescriptor.getFileDescriptor());
        FileChannel fileChannel = inputStream.getChannel();
        long startOffset = fileDescriptor.getStartOffset();
        long declaredLength = fileDescriptor.getDeclaredLength();
        return fileChannel.map(FileChannel.MapMode.READ_ONLY, startOffset, declaredLength);
    }
}
