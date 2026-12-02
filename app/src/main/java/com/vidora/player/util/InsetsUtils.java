package com.vidora.player.util;

import android.view.View;

import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

public final class InsetsUtils {

    private InsetsUtils() {
    }

    /**
     * Keeps a full-screen activity's content clear of the status and navigation bars.
     * Applies the bar sizes as top/bottom padding on the root layout.
     */
    public static void applySystemBars(View root) {
        if (root == null) return;
        final int left = root.getPaddingLeft();
        final int right = root.getPaddingRight();
        ViewCompat.setOnApplyWindowInsetsListener(root, (view, insets) -> {
            Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            view.setPadding(left + bars.left, bars.top, right + bars.right, bars.bottom);
            return insets;
        });
        ViewCompat.requestApplyInsets(root);
    }
}
