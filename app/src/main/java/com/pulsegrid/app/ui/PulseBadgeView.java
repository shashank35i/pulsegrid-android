package com.pulsegrid.app.ui;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.util.AttributeSet;
import android.view.View;

import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;

import com.pulsegrid.app.R;

public class PulseBadgeView extends View {
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private float scale = 1f;
    private ValueAnimator animator;

    public PulseBadgeView(Context context) { super(context); init(); }
    public PulseBadgeView(Context context, @Nullable AttributeSet attrs) { super(context, attrs); init(); }
    public PulseBadgeView(Context context, @Nullable AttributeSet attrs, int defStyleAttr) { super(context, attrs, defStyleAttr); init(); }

    private void init() {
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(ContextCompat.getColor(getContext(), R.color.urgent));
        start();
    }

    private void start() {
        animator = ValueAnimator.ofFloat(1f, 1.4f);
        animator.setDuration(900);
        animator.setRepeatMode(ValueAnimator.REVERSE);
        animator.setRepeatCount(ValueAnimator.INFINITE);
        animator.addUpdateListener(a -> {
            scale = (float) a.getAnimatedValue();
            invalidate();
        });
        animator.start();
    }

    @Override
    protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        if (animator != null) animator.cancel();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        float r = Math.min(getWidth(), getHeight()) / 2f;
        float cx = getWidth() / 2f;
        float cy = getHeight() / 2f;
        paint.setAlpha(70);
        canvas.drawCircle(cx, cy, r * scale, paint);
        paint.setAlpha(255);
        canvas.drawCircle(cx, cy, r * 0.7f, paint);
    }
}
