package com.pulsegrid.app.ui;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ObjectAnimator;
import android.view.View;

public class BottomSheetAnimator {

    public static void animateIn(View sheet, View dim) {
        if (sheet != null) {
            sheet.setTranslationY(sheet.getHeight() * 0.2f);
            sheet.setAlpha(0f);
            sheet.animate()
                    .translationY(0f)
                    .alpha(1f)
                    .setDuration(220)
                    .start();
        }
        if (dim != null) {
            dim.setAlpha(0f);
            dim.animate().alpha(0.6f).setDuration(200).start();
        }
    }

    public static void animateOut(View sheet, View dim, Runnable end) {
        if (sheet != null) {
            sheet.animate()
                    .translationY(sheet.getHeight() * 0.2f)
                    .alpha(0f)
                    .setDuration(180)
                    .setListener(new AnimatorListenerAdapter() {
                        @Override
                        public void onAnimationEnd(Animator animation) {
                            if (end != null) end.run();
                        }
                    })
                    .start();
        } else if (end != null) {
            end.run();
        }
        if (dim != null) {
            dim.animate().alpha(0f).setDuration(150).start();
        }
    }
}
