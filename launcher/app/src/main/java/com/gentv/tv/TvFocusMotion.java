package com.gentv.tv;

import android.view.View;
import android.view.ViewGroup;
import android.view.animation.DecelerateInterpolator;
import android.widget.ScrollView;

/** Subtle depth for remote-focus controls outside the home app grid. */
final class TvFocusMotion {
    private TvFocusMotion() { }

    static void attach(View view) {
        view.setDefaultFocusHighlightEnabled(false);
        float elevation = 6f * view.getResources().getDisplayMetrics().density;
        view.setOnFocusChangeListener((target, focused) -> {
            target.animate().cancel();
            target.animate().scaleX(focused ? 1.04f : 1f).scaleY(focused ? 1.04f : 1f)
                    .translationZ(focused ? elevation : 0f)
                    .setDuration(focused ? 220 : 180)
                    .setInterpolator(new DecelerateInterpolator(1.35f))
                    .start();
        });
    }

    static void attachControls(View root) {
        if (root.isFocusable() && root.isClickable()) attach(root);
        if (root instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) root;
            if (!(group instanceof ScrollView)) {
                group.setClipChildren(false);
                group.setClipToPadding(false);
            }
            for (int i = 0; i < group.getChildCount(); i++) attachControls(group.getChildAt(i));
        }
    }
}
