package com.clicktool.app.overlay;

import android.annotation.SuppressLint;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.PixelFormat;
import android.graphics.Point;
import android.graphics.Rect;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.TextView;

import com.clicktool.app.R;

public final class FloatingOverlay {
    public interface Listener {
        void onExit();

        void onPrimaryAction();

        void onSecondaryAction();

        void onAddPoint();

        void onDeletePoint();

        void onChangeMarkerSize();

        void onClearPoints();

        void onPointSettings();

        void onInteractionChanged(boolean interacting);
    }

    private static final String POSITION_PREFERENCES = "overlay_position";
    private static final String KEY_X = "x";
    private static final String KEY_Y = "y";

    private final Context context;
    private final WindowManager windowManager;
    private final int windowType;
    private final Listener listener;
    private final SharedPreferences positionPreferences;
    private final int touchSlop;

    private View rootView;
    private View expandedPanel;
    private View collapsedIcon;
    private TextView titleView;
    private TextView statusView;
    private TextView hintView;
    private Button primaryButton;
    private Button secondaryButton;
    private View markerTools;
    private Button addPointButton;
    private Button deletePointButton;
    private Button markerSizeButton;
    private Button clearPointsButton;
    private Button pointSettingsButton;
    private WindowManager.LayoutParams layoutParams;
    private boolean collapsed;

    public FloatingOverlay(
            Context context,
            int windowType,
            Listener listener
    ) {
        this.context = context;
        this.windowType = windowType;
        this.listener = listener;
        this.windowManager =
                (WindowManager) context.getSystemService(Context.WINDOW_SERVICE);
        this.positionPreferences =
                context.getSharedPreferences(POSITION_PREFERENCES, Context.MODE_PRIVATE);
        this.touchSlop = ViewConfiguration.get(context).getScaledTouchSlop();
    }

    @SuppressLint("InflateParams")
    public boolean show() {
        if (rootView != null) {
            return true;
        }
        if (windowManager == null) {
            return false;
        }

        View content = LayoutInflater.from(context).inflate(R.layout.overlay_control, null);
        InteractionFrameLayout overlay = new InteractionFrameLayout(context, listener);
        overlay.addView(content, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.WRAP_CONTENT
        ));
        rootView = overlay;
        expandedPanel = overlay.findViewById(R.id.expandedPanel);
        collapsedIcon = overlay.findViewById(R.id.collapsedIcon);
        titleView = overlay.findViewById(R.id.overlayTitle);
        statusView = overlay.findViewById(R.id.overlayStatus);
        hintView = overlay.findViewById(R.id.overlayHint);
        primaryButton = overlay.findViewById(R.id.primaryActionButton);
        secondaryButton = overlay.findViewById(R.id.secondaryActionButton);
        markerTools = overlay.findViewById(R.id.markerTools);
        addPointButton = overlay.findViewById(R.id.addPointButton);
        deletePointButton = overlay.findViewById(R.id.deletePointButton);
        markerSizeButton = overlay.findViewById(R.id.markerSizeButton);
        clearPointsButton = overlay.findViewById(R.id.clearPointsButton);
        pointSettingsButton = overlay.findViewById(R.id.pointSettingsButton);
        View dragHandle = overlay.findViewById(R.id.dragHandle);
        View collapseButton = overlay.findViewById(R.id.collapseButton);
        View closeButton = overlay.findViewById(R.id.closeButton);

        collapseButton.setOnClickListener(view -> setCollapsed(true));
        closeButton.setOnClickListener(view -> close());
        primaryButton.setOnClickListener(view -> listener.onPrimaryAction());
        secondaryButton.setOnClickListener(view -> listener.onSecondaryAction());
        addPointButton.setOnClickListener(view -> listener.onAddPoint());
        deletePointButton.setOnClickListener(view -> listener.onDeletePoint());
        markerSizeButton.setOnClickListener(view -> listener.onChangeMarkerSize());
        clearPointsButton.setOnClickListener(view -> listener.onClearPoints());
        pointSettingsButton.setOnClickListener(view -> listener.onPointSettings());
        installHeaderDragHandler(dragHandle);
        installCollapsedHandler(collapsedIcon);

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
        params.x = Math.max(0, positionPreferences.getInt(KEY_X, OverlayGeometry.dp(context, 20)));
        params.y = Math.max(0, positionPreferences.getInt(KEY_Y, OverlayGeometry.dp(context, 88)));

        layoutParams = params;
        try {
            windowManager.addView(overlay, params);
        } catch (RuntimeException error) {
            rootView = null;
            layoutParams = null;
            return false;
        }

        applyCollapsedState();
        overlay.post(this::clampIntoBounds);
        return true;
    }

    public void setContent(
            String title,
            String status,
            String hint,
            String primaryText,
            String secondaryText
    ) {
        if (rootView == null) {
            return;
        }
        titleView.setText(title);
        statusView.setText(status);
        hintView.setText(hint);

        boolean showPrimary = primaryText != null && !primaryText.isEmpty();
        primaryButton.setText(primaryText);
        primaryButton.setVisibility(showPrimary ? View.VISIBLE : View.GONE);

        boolean showSecondary = secondaryText != null && !secondaryText.isEmpty();
        secondaryButton.setText(secondaryText);
        secondaryButton.setVisibility(showSecondary ? View.VISIBLE : View.GONE);
        resizeWindowToContent();
    }

    public void setCollapsed(boolean collapsed) {
        if (this.collapsed == collapsed) {
            return;
        }
        this.collapsed = collapsed;
        if (rootView == null) {
            return;
        }
        applyCollapsedState();
        resizeWindowToContent();
    }

    public void setEditingControls(
            boolean visible,
            String markerSizeText,
            boolean canDelete
    ) {
        if (rootView == null) {
            return;
        }
        markerTools.setVisibility(visible ? View.VISIBLE : View.GONE);
        markerSizeButton.setText(markerSizeText);
        deletePointButton.setEnabled(canDelete);
        deletePointButton.setAlpha(canDelete ? 1f : 0.45f);
        pointSettingsButton.setEnabled(canDelete);
        pointSettingsButton.setAlpha(canDelete ? 1f : 0.45f);
        resizeWindowToContent();
    }

    public Rect getBoundsOnScreen() {
        if (rootView == null || rootView.getWidth() <= 0 || rootView.getHeight() <= 0) {
            return null;
        }
        int[] location = new int[2];
        rootView.getLocationOnScreen(location);
        return new Rect(
                location[0],
                location[1],
                location[0] + rootView.getWidth(),
                location[1] + rootView.getHeight()
        );
    }

    public boolean isCollapsed() {
        return collapsed;
    }

    public void close() {
        boolean wasShowing = remove();
        if (wasShowing && listener != null) {
            listener.onExit();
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

    private void applyCollapsedState() {
        expandedPanel.setVisibility(collapsed ? View.GONE : View.VISIBLE);
        collapsedIcon.setVisibility(collapsed ? View.VISIBLE : View.GONE);
        collapsedIcon.setContentDescription(context.getString(
                R.string.overlay_expand_description
        ));
    }

    private void resizeWindowToContent() {
        if (rootView == null || layoutParams == null) {
            return;
        }
        rootView.requestLayout();
        rootView.post(() -> {
            if (rootView == null || layoutParams == null) {
                return;
            }
            layoutParams.width = WindowManager.LayoutParams.WRAP_CONTENT;
            layoutParams.height = WindowManager.LayoutParams.WRAP_CONTENT;
            try {
                windowManager.updateViewLayout(rootView, layoutParams);
            } catch (RuntimeException ignored) {
                return;
            }
            clampIntoBounds();
        });
    }

    private void installHeaderDragHandler(View dragHandle) {
        dragHandle.setOnTouchListener(new View.OnTouchListener() {
            private float downRawX;
            private float downRawY;
            private int startX;
            private int startY;
            private boolean dragged;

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
                        dragged = false;
                        return true;
                    case MotionEvent.ACTION_MOVE:
                        if (!dragged
                                && (Math.abs(event.getRawX() - downRawX) > touchSlop
                                || Math.abs(event.getRawY() - downRawY) > touchSlop)) {
                            dragged = true;
                        }
                        moveWindow(
                                startX + Math.round(event.getRawX() - downRawX),
                                startY + Math.round(event.getRawY() - downRawY)
                        );
                        return true;
                    case MotionEvent.ACTION_UP:
                        if (!dragged) {
                            view.performClick();
                        }
                        savePosition();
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

    private void installCollapsedHandler(View icon) {
        icon.setOnTouchListener(new View.OnTouchListener() {
            private float downRawX;
            private float downRawY;
            private int startX;
            private int startY;
            private boolean dragged;

            @Override
            public boolean onTouch(View view, MotionEvent event) {
                if (!collapsed || layoutParams == null || rootView == null) {
                    return false;
                }
                switch (event.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN:
                        downRawX = event.getRawX();
                        downRawY = event.getRawY();
                        startX = layoutParams.x;
                        startY = layoutParams.y;
                        dragged = false;
                        return true;
                    case MotionEvent.ACTION_MOVE:
                        float deltaX = event.getRawX() - downRawX;
                        float deltaY = event.getRawY() - downRawY;
                        if (!dragged
                                && (Math.abs(deltaX) > touchSlop
                                || Math.abs(deltaY) > touchSlop)) {
                            dragged = true;
                        }
                        if (dragged) {
                            moveWindow(startX + Math.round(deltaX), startY + Math.round(deltaY));
                        }
                        return true;
                    case MotionEvent.ACTION_UP:
                        if (dragged) {
                            savePosition();
                        } else {
                            view.performClick();
                        }
                        return true;
                    case MotionEvent.ACTION_CANCEL:
                        savePosition();
                        return true;
                    default:
                        return false;
                }
            }
        });
        icon.setOnClickListener(view -> setCollapsed(false));
    }

    private void moveWindow(int x, int y) {
        if (layoutParams == null || rootView == null) {
            return;
        }
        Point screen = OverlayGeometry.screenSize(context);
        layoutParams.x = clamp(x, 0, Math.max(0, screen.x - rootView.getWidth()));
        layoutParams.y = clamp(y, 0, Math.max(0, screen.y - rootView.getHeight()));
        try {
            windowManager.updateViewLayout(rootView, layoutParams);
        } catch (RuntimeException ignored) {
            // The service may be shutting down while a move event is pending.
        }
    }

    private void clampIntoBounds() {
        if (rootView == null || layoutParams == null) {
            return;
        }
        Point screen = OverlayGeometry.screenSize(context);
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

    private static int clamp(int value, int minimum, int maximum) {
        return Math.max(minimum, Math.min(maximum, value));
    }

    private static final class InteractionFrameLayout extends FrameLayout {
        private final Listener listener;
        private boolean interacting;

        private InteractionFrameLayout(Context context, Listener listener) {
            super(context);
            this.listener = listener;
        }

        @Override
        public boolean dispatchTouchEvent(MotionEvent event) {
            if (event.getActionMasked() == MotionEvent.ACTION_DOWN && !interacting) {
                interacting = true;
                listener.onInteractionChanged(true);
            }
            boolean handled = super.dispatchTouchEvent(event);
            if (interacting
                    && (event.getActionMasked() == MotionEvent.ACTION_UP
                    || event.getActionMasked() == MotionEvent.ACTION_CANCEL)) {
                interacting = false;
                listener.onInteractionChanged(false);
            }
            return handled;
        }
    }
}
