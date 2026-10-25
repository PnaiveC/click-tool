package com.clicktool.app.overlay;

import android.annotation.SuppressLint;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.PixelFormat;
import android.graphics.Point;
import android.os.Build;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import android.widget.TextView;

import com.clicktool.app.R;

public final class FloatingOverlay {
    private static final String POSITION_PREFERENCES = "overlay_position";
    private static final String KEY_X = "x";
    private static final String KEY_Y = "y";

    private final Context context;
    private final WindowManager windowManager;
    private final int windowType;
    private final String modeLabel;
    private final Runnable closeAction;
    private final SharedPreferences positionPreferences;

    private View rootView;
    private WindowManager.LayoutParams layoutParams;

    public FloatingOverlay(
            Context context,
            int windowType,
            String modeLabel,
            Runnable closeAction
    ) {
        this.context = context;
        this.windowType = windowType;
        this.modeLabel = modeLabel;
        this.closeAction = closeAction;
        this.windowManager =
                (WindowManager) context.getSystemService(Context.WINDOW_SERVICE);
        this.positionPreferences =
                context.getSharedPreferences(POSITION_PREFERENCES, Context.MODE_PRIVATE);
    }

    @SuppressLint("InflateParams")
    public boolean show() {
        if (rootView != null) {
            return true;
        }
        if (windowManager == null) {
            return false;
        }

        View overlay = LayoutInflater.from(context).inflate(R.layout.overlay_control, null);
        TextView modeView = overlay.findViewById(R.id.overlayMode);
        TextView closeButton = overlay.findViewById(R.id.closeButton);
        View dragHandle = overlay.findViewById(R.id.dragHandle);

        modeView.setText(modeLabel);
        closeButton.setOnClickListener(view -> close());
        installDragHandler(dragHandle);

        int flags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
                | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN;
        WindowManager.LayoutParams params = new WindowManager.LayoutParams(
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.WRAP_CONTENT,
                windowType,
                flags,
                PixelFormat.TRANSLUCENT
        );
        params.gravity = Gravity.TOP | Gravity.START;
        params.x = Math.max(0, positionPreferences.getInt(KEY_X, dp(20)));
        params.y = Math.max(0, positionPreferences.getInt(KEY_Y, dp(88)));

        try {
            windowManager.addView(overlay, params);
        } catch (RuntimeException error) {
            return false;
        }

        rootView = overlay;
        layoutParams = params;
        overlay.post(this::clampIntoBounds);
        return true;
    }

    public void close() {
        boolean wasShowing = remove();
        if (wasShowing && closeAction != null) {
            closeAction.run();
        }
    }

    public boolean remove() {
        if (rootView == null) {
            return false;
        }
        View view = rootView;
        rootView = null;
        layoutParams = null;
        try {
            windowManager.removeViewImmediate(view);
        } catch (RuntimeException ignored) {
            // The window may already have been detached by the system.
        }
        return true;
    }

    private void installDragHandler(View dragHandle) {
        dragHandle.setOnTouchListener(new View.OnTouchListener() {
            private float downRawX;
            private float downRawY;
            private int startX;
            private int startY;

            @Override
            public boolean onTouch(View view, MotionEvent event) {
                if (layoutParams == null || rootView == null) {
                    return false;
                }
                switch (event.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN:
                        downRawX = event.getRawX();
                        downRawY = event.getRawY();
                        startX = layoutParams.x;
                        startY = layoutParams.y;
                        return true;
                    case MotionEvent.ACTION_MOVE:
                        Point screen = screenSize();
                        int maxX = Math.max(0, screen.x - rootView.getWidth());
                        int maxY = Math.max(0, screen.y - rootView.getHeight());
                        layoutParams.x = clamp(
                                startX + Math.round(event.getRawX() - downRawX),
                                0,
                                maxX
                        );
                        layoutParams.y = clamp(
                                startY + Math.round(event.getRawY() - downRawY),
                                0,
                                maxY
                        );
                        windowManager.updateViewLayout(rootView, layoutParams);
                        return true;
                    case MotionEvent.ACTION_UP:
                        savePosition();
                        view.performClick();
                        return true;
                    case MotionEvent.ACTION_CANCEL:
                        savePosition();
                        return true;
                    default:
                        return false;
                }
            }
        });
    }

    private void clampIntoBounds() {
        if (rootView == null || layoutParams == null) {
            return;
        }
        Point screen = screenSize();
        layoutParams.x = clamp(
                layoutParams.x,
                0,
                Math.max(0, screen.x - rootView.getWidth())
        );
        layoutParams.y = clamp(
                layoutParams.y,
                0,
                Math.max(0, screen.y - rootView.getHeight())
        );
        try {
            windowManager.updateViewLayout(rootView, layoutParams);
        } catch (RuntimeException ignored) {
            // The service may be shutting down while the first layout is pending.
        }
        savePosition();
    }

    private void savePosition() {
        if (layoutParams == null) {
            return;
        }
        positionPreferences.edit()
                .putInt(KEY_X, layoutParams.x)
                .putInt(KEY_Y, layoutParams.y)
                .apply();
    }

    private Point screenSize() {
        Point size = new Point();
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            android.graphics.Rect bounds =
                    windowManager.getMaximumWindowMetrics().getBounds();
            size.set(bounds.width(), bounds.height());
        } else {
            windowManager.getDefaultDisplay().getRealSize(size);
        }
        return size;
    }

    private int dp(int value) {
        return Math.round(value * context.getResources().getDisplayMetrics().density);
    }

    private static int clamp(int value, int minimum, int maximum) {
        return Math.max(minimum, Math.min(maximum, value));
    }
}
