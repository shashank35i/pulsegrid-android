package com.pulsegrid.app.ui;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PathMeasure;
import android.graphics.RectF;
import android.util.AttributeSet;
import android.view.View;

import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;

import com.pulsegrid.app.R;

import java.util.ArrayList;
import java.util.List;

/**
 * Lightweight sparkline for risk trend.
 */
public class RiskSparklineView extends View {

    private final Paint linePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint dotPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private final Path animPath = new Path();
    private final List<Float> points = new ArrayList<>();
    private float animProgress = 1f;
    private boolean animatedOnce = false;

    public RiskSparklineView(Context context) {
        super(context); init();
    }

    public RiskSparklineView(Context context, @Nullable AttributeSet attrs) {
        super(context, attrs); init();
    }

    public RiskSparklineView(Context context, @Nullable AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr); init();
    }

    private void init() {
        linePaint.setStyle(Paint.Style.STROKE);
        linePaint.setStrokeWidth(dp(2));
        linePaint.setColor(ContextCompat.getColor(getContext(), R.color.brand_500));

        fillPaint.setStyle(Paint.Style.FILL);
        fillPaint.setColor(ContextCompat.getColor(getContext(), R.color.brand_500));
        fillPaint.setAlpha(60);

        dotPaint.setStyle(Paint.Style.FILL);
        dotPaint.setColor(ContextCompat.getColor(getContext(), R.color.white));
    }

    public void setPoints(List<Float> scores, boolean animate) {
        points.clear();
        if (scores != null) points.addAll(scores);
        buildPath();
        if (animate && !animatedOnce && points.size() > 1) {
            animatedOnce = true;
            startAnim();
        } else {
            animProgress = 1f;
            invalidate();
        }
    }

    private void buildPath() {
        path.reset();
        if (points.isEmpty()) return;
        float w = getWidth() - getPaddingStart() - getPaddingEnd();
        float h = getHeight() - getPaddingTop() - getPaddingBottom();
        if (w <= 0 || h <= 0) return;

        float dx = w / Math.max(1, points.size() - 1);
        float x = getPaddingStart();
        for (int i = 0; i < points.size(); i++) {
            float v = clamp(points.get(i), 0f, 1f);
            float y = getPaddingTop() + (1f - v) * h;
            if (i == 0) path.moveTo(x, y);
            else path.lineTo(x, y);
            x += dx;
        }
    }

    private void startAnim() {
        ValueAnimator anim = ValueAnimator.ofFloat(0f, 1f);
        anim.setDuration(600);
        anim.addUpdateListener(a -> {
            animProgress = (float) a.getAnimatedValue();
            invalidate();
        });
        anim.start();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        if (points.isEmpty()) return;
        if (path.isEmpty()) buildPath();
        if (path.isEmpty()) return;

        PathMeasure pm = new PathMeasure(path, false);
        animPath.reset();
        pm.getSegment(0, pm.getLength() * animProgress, animPath, true);
        canvas.drawPath(animPath, linePaint);

        // Dots
        float w = getWidth() - getPaddingStart() - getPaddingEnd();
        float h = getHeight() - getPaddingTop() - getPaddingBottom();
        float dx = w / Math.max(1, points.size() - 1);
        float x = getPaddingStart();
        float r = dp(3.2f);
        for (Float p : points) {
            float v = clamp(p, 0f, 1f);
            // gently exaggerate variation for better readability
            float y = getPaddingTop() + (1f - v) * h;
            canvas.drawCircle(x, y, r, dotPaint);
            x += dx;
        }
    }

    private float clamp(float v, float min, float max) {
        return Math.max(min, Math.min(max, v));
    }

    private float dp(float v) {
        return v * getResources().getDisplayMetrics().density;
    }
}
