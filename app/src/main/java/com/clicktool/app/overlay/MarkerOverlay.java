package com.clicktool.app.overlay;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.PixelFormat;
import android.graphics.Point;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import android.widget.TextView;

import com.clicktool.app.R;

public final class MarkerOverlay {
    public interface PositionListener {
        boolean onPositionChanged(int x, int y);

        void onSelected();

        void onPositionRejected();
    }

    private final Context context;
    private final WindowManager windowManager;
    private final int windowType;
    private final PositionListener positionListener;
    private final int touchTargetPx;

    private View rootView;
    private TextView markerVisual;
    private WindowManager.LayoutParams layoutParams;
    private boolean touchable;
    private boolean selected;
    private boolean always;
    private int centerX;
    private int centerY;
    private int lastAcceptedX;
    private int lastAcceptedY;
    private int diameterPx;
    private int order;
    private boolean rejectedDuringDrag;

    public MarkerOverlay(
            Context context,
            int windowType,
            PositionListener positionListener
    ) {
        this.context = context;
        this.windowType = windowType;
        this.positionListener = positionListener;
        this.windowManager =
                (WindowManager) context.getSystemService(Context.WINDOW_SERVICE);
        this.touchTargetPx = OverlayGeometry.dp(context, 48);
        this.diameterPx = OverlayGeometry.dp(context, 24);
    }

    public boolean isShowing() {
        return rootView != null;
    }

    @SuppressLint("InflateParams")
    public boolean show(
            int x,
            int y,
            boolean touchable,
            int diameterPx,
            int order,
            boolean selected,
            boolean always
    ) {
        this.centerX = x;
        this.centerY = y;
        this.lastAcceptedX = x;
        this.lastAcceptedY = y;
        this.touchable = touchable;
        this.diameterPx = Math.max(1, diameterPx);
        this.order = order;
        this.selected = selected;
        this.always = always;

        if (rootView != null) {
            updateLayoutFlags();
            updateVisual();
            updateViewPosition();
            return true;
        }
        if (windowManager == null) {
            return false;
        }

        View marker = LayoutInflater.from(context).inflate(R.layout.overlay_marker, null);
        markerVisual = marker.findViewById(R.id.markerVisual);
        WindowManager.LayoutParams params = new WindowManager.LayoutParams(
                touchTargetPx,
                touchTargetPx,
                windowType,
                windowFlags(),
                PixelFormat.TRANSLUCENT
        );
        params.gravity = Gravity.TOP | Gravity.START;
        setLayoutPosition(params, centerX, centerY);
        installTouchHandler(marker);

        try {
            windowManager.addView(marker, params);
        } catch (RuntimeException error) {
            return false;
        }
        rootView = marker;
        layoutParams = params;
        updateVisual();
        clampAndUpdate();
        return true;
    }

    public void setTouchable(boolean touchable) {
        if (this.touchable == touchable) {
            return;
        }
        this.touchable = touchable;
        updateLayoutFlags();
    }

    public void setPosition(int x, int y) {
        centerX = x;
        centerY = y;
        lastAcceptedX = x;
        lastAcceptedY = y;
        if (rootView != null) {
            clampAndUpdate();
        }
    }

    public void remove() {
        if (rootView == null) {
            return;
        }
        View view = rootView;
        rootView = null;
        layoutParams = null;
        try {
            windowManager.removeViewImmediate(view);
        } catch (RuntimeException ignored) {
            // The window may already have been detached by the system.
        }
    }

    private void updateVisual() {
        if (markerVisual == null) {
            return;
        }
        markerVisual.setText(String.valueOf(order));
        markerVisual.setTextSize(TypedValue.COMPLEX_UNIT_PX, diameterPx * 0.42f);
        markerVisual.setBackgroundResource(markerBackground());
        android.view.ViewGroup.LayoutParams params = markerVisual.getLayoutParams();
        params.width = diameterPx;
        params.height = diameterPx;
        markerVisual.setLayoutParams(params);
    }

    private int markerBackground() {
        if (always) {
            return selected
                    ? R.drawable.bg_marker_always_selected
                    : R.drawable.bg_marker_always;
        }
        return selected
                ? R.drawable.bg_marker_selected
                : R.drawable.bg_marker_visual;
    }

    private void installTouchHandler(View marker) {
        marker.setOnTouchListener(new View.OnTouchListener() {
            private float downRawX;
            private float downRawY;
            private int startX;
            private int startY;

            @Override
            public boolean onTouch(View view, MotionEvent event) {
                if (!touchable || layoutParams == null || rootView == null) {
                    return false;
                }
                switch (event.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN:
                        downRawX = event.getRawX();
                        downRawY = event.getRawY();
                        startX = centerX;
                        startY = centerY;
                        lastAcceptedX = centerX;
                        lastAcceptedY = centerY;
                        rejectedDuringDrag = false;
                        if (positionListener != null) {
                            positionListener.onSelected();
                        }
                        return true;
                    case MotionEvent.ACTION_MOVE:
                        Point screen = OverlayGeometry.screenSize(context);
                        int proposedX = clamp(
                                startX + Math.round(event.getRawX() - downRawX),
                                0,
                                screen.x
                        );
                        int proposedY = clamp(
                                startY + Math.round(event.getRawY() - downRawY),
                                0,
                                screen.y
                        );
                        if (positionListener != null
                                && !positionListener.onPositionChanged(proposedX, proposedY)) {
                            rejectedDuringDrag = true;
                            centerX = lastAcceptedX;
                            centerY = lastAcceptedY;
                        } else {
                            centerX = proposedX;
                            centerY = proposedY;
                            lastAcceptedX = centerX;
                            lastAcceptedY = centerY;
                        }
                        updateViewPosition();
                        return true;
                    case MotionEvent.ACTION_UP:
                        if (rejectedDuringDrag && positionListener != null) {
                            positionListener.onPositionRejected();
                        }
                        view.performClick();
                        return true;
                    case MotionEvent.ACTION_CANCEL:
                        return true;
                    default:
                        return false;
                }
            }
        });
    }

    private int windowFlags() {
        int flags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
                | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN;
        if (!touchable) {
            flags |= WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE;
        }
        return flags;
    }

    private void updateLayoutFlags() {
        if (layoutParams == null || rootView == null) {
            return;
        }
        layoutParams.flags = windowFlags();
        try {
            windowManager.updateViewLayout(rootView, layoutParams);
        } catch (RuntimeException ignored) {
            // The service may be shutting down.
        }
    }

    private void clampAndUpdate() {
        Point screen = OverlayGeometry.screenSize(context);
        centerX = clamp(
                centerX,
                0,
                screen.x
        );
        centerY = clamp(
                centerY,
                0,
                screen.y
        );
        lastAcceptedX = centerX;
        lastAcceptedY = centerY;
        updateViewPosition();
    }

    private void updateViewPosition() {
        if (layoutParams == null || rootView == null) {
            return;
        }
        setLayoutPosition(layoutParams, centerX, centerY);
        try {
            windowManager.updateViewLayout(rootView, layoutParams);
        } catch (RuntimeException ignored) {
            // The marker can be removed while a move event is still pending.
        }
    }

    private void setLayoutPosition(WindowManager.LayoutParams params, int x, int y) {
        params.x = x - touchTargetPx / 2;
        params.y = y - touchTargetPx / 2;
    }

    private static int clamp(int value, int minimum, int maximum) {
        return Math.max(minimum, Math.min(maximum, value));
    }
}
