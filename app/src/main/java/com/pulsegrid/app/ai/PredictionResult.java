package com.pulsegrid.app.ai;

import androidx.annotation.Nullable;

public final class PredictionResult {
    public final Double predictedValue;
    public final Double confidence;
    public final String modelVersion;
    public final int usedHistoryCount;
    @Nullable
    public final String debugInfo;

    public PredictionResult(Double predictedValue,
                            Double confidence,
                            String modelVersion,
                            int usedHistoryCount,
                            @Nullable String debugInfo) {
        this.predictedValue = predictedValue;
        this.confidence = confidence;
        this.modelVersion = modelVersion;
        this.usedHistoryCount = usedHistoryCount;
        this.debugInfo = debugInfo;
    }
}
