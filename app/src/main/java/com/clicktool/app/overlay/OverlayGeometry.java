package com.clicktool.app.overlay;

import android.content.Context;
import android.content.res.Configuration;
import android.graphics.Point;
import android.graphics.Rect;
import android.os.Build;
import android.view.Display;
import android.view.Surface;
import android.view.WindowManager;

public final class OverlayGeometry {
    private OverlayGeometry() {
    }

    public static Point screenSize(Context context) {
        WindowManager windowManager =
                (WindowManager) context.getSystemService(Context.WINDOW_SERVICE);
        Point size = new Point();
        if (windowManager == null) {
            return size;
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            Rect bounds = windowManager.getCurrentWindowMetrics().getBounds();
            size.set(bounds.width(), bounds.height());
        } else {
            windowManager.getDefaultDisplay().getRealSize(size);
        }
        return size;
    }

    public static int orientation(Context context) {
        Point size = screenSize(context);
        return size.x > size.y
                ? Configuration.ORIENTATION_LANDSCAPE
                : Configuration.ORIENTATION_PORTRAIT;
    }

    public static int displayRotation(Context context) {
        WindowManager windowManager =
                (WindowManager) context.getSystemService(Context.WINDOW_SERVICE);
        if (windowManager == null) {
            return Surface.ROTATION_0;
        }
        int rotation = windowManager.getDefaultDisplay().getRotation();
        switch (rotation) {
            case Surface.ROTATION_90:
                return 90;
            case Surface.ROTATION_180:
                return 180;
            case Surface.ROTATION_270:
                return 270;
            default:
                return 0;
        }
    }

    public static boolean isRiskRegionY(Context context, int y) {
        return y < dp(context, 96);
    }

    public static boolean isFullScreenWindow(
            int left,
            int top,
            int right,
            int bottom,
            int displayWidth,
            int displayHeight
    ) {
        if (displayWidth <= 0 || displayHeight <= 0
                || right <= left || bottom <= top) {
            return false;
        }
        long windowArea = (long) (right - left) * (bottom - top);
        long displayArea = (long) displayWidth * displayHeight;
        float widthRatio = (right - left) / (float) displayWidth;
        float heightRatio = (bottom - top) / (float) displayHeight;
        return windowArea >= displayArea * 0.8f
                && widthRatio >= 0.8f
                && heightRatio >= 0.8f;
    }

    public static int dp(Context context, int value) {
        return Math.round(value * context.getResources().getDisplayMetrics().density);
    }
}
