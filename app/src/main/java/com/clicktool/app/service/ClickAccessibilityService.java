package com.clicktool.app.service;

import android.accessibilityservice.AccessibilityService;
import android.accessibilityservice.GestureDescription;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.res.Configuration;
import android.graphics.Path;
import android.graphics.Point;
import android.graphics.Rect;
import android.os.Build;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.accessibility.AccessibilityWindowInfo;

import com.clicktool.app.ClickScript;
import com.clicktool.app.OverlayMode;
import com.clicktool.app.overlay.OverlayGeometry;
import com.clicktool.app.session.ClickSessionController;

import java.util.List;

public final class ClickAccessibilityService extends AccessibilityService
        implements ClickSessionController.Host {
    public interface GestureCallback {
        void onCompleted();

        void onCancelled();
    }

    private static volatile ClickAccessibilityService instance;

    private volatile String foregroundPackage;
    private BroadcastReceiver screenReceiver;

    public static ClickAccessibilityService getInstance() {
        return instance;
    }

    @Override
    protected void onServiceConnected() {
        super.onServiceConnected();
        instance = this;
        registerScreenReceiver();
    }

    @Override
    public void onAccessibilityEvent(AccessibilityEvent event) {
        if (event == null) {
            return;
        }
        CharSequence packageName = event.getPackageName();
        if (packageName == null) {
            return;
        }
        String value = packageName.toString();
        if (value.equals(getPackageName())) {
            publishForegroundPackage(getCurrentForegroundPackage());
            return;
        }
        publishForegroundPackage(value);
    }

    @Override
    public void onInterrupt() {
        ClickSessionController.getInstance().onAccessibilityInterrupted();
    }

    @Override
    public void onConfigurationChanged(Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        ClickSessionController.getInstance().onConfigurationChanged();
    }

    public boolean showEditSession(ClickScript script) {
        return ClickSessionController.getInstance().startEditing(this, script);
    }

    public boolean showRunSession(ClickScript script) {
        return ClickSessionController.getInstance().startRunning(this, script);
    }

    public String getCurrentForegroundPackage() {
        String activePackage = readWindowPackage(getRootInActiveWindow());
        if (activePackage == null
                || activePackage.equals(getPackageName())
                || "com.android.systemui".equals(activePackage)
                || "com.android.systemui".equals(foregroundPackage)) {
            AccessibilityWindowInfo application = findForegroundApplicationWindow();
            if (application != null
                    && (application.isActive()
                    || activePackage == null
                    || activePackage.equals(getPackageName()))) {
                String applicationPackage = readWindowPackage(application.getRoot());
                if (applicationPackage != null) {
                    activePackage = applicationPackage;
                }
            }
        }
        if (activePackage != null) {
            foregroundPackage = activePackage.equals(getPackageName()) ? null : activePackage;
        }
        return foregroundPackage;
    }

    private AccessibilityWindowInfo findForegroundApplicationWindow() {
        List<AccessibilityWindowInfo> windows;
        try {
            windows = getWindows();
        } catch (RuntimeException error) {
            return null;
        }
        if (windows == null) {
            return null;
        }
        AccessibilityWindowInfo focusedApplication = null;
        for (AccessibilityWindowInfo window : windows) {
            if (window.getType() != AccessibilityWindowInfo.TYPE_APPLICATION) {
                continue;
            }
            if (window.isActive()) {
                return window;
            }
            if (window.isFocused()) {
                focusedApplication = window;
            }
        }
        // A non-focusable control overlay can own the active touch while the app keeps focus.
        return focusedApplication;
    }

    public boolean isTargetWindowFullScreen() {
        AccessibilityWindowInfo window = findForegroundApplicationWindow();
        if (window == null) {
            return false;
        }
        Point display = OverlayGeometry.screenSize(this);
        Rect bounds = new Rect();
        window.getBoundsInScreen(bounds);
        return OverlayGeometry.isFullScreenWindow(
                bounds.left,
                bounds.top,
                bounds.right,
                bounds.bottom,
                display.x,
                display.y
        );
    }

    private void registerScreenReceiver() {
        if (screenReceiver != null) {
            return;
        }
        screenReceiver = new BroadcastReceiver() {
            @Override
            public void onReceive(Context context, Intent intent) {
                if (intent != null
                        && Intent.ACTION_SCREEN_OFF.equals(intent.getAction())) {
                    ClickSessionController.getInstance().onScreenLocked();
                }
            }
        };
        IntentFilter filter = new IntentFilter(Intent.ACTION_SCREEN_OFF);
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                registerReceiver(screenReceiver, filter, Context.RECEIVER_EXPORTED);
            } else {
                registerReceiver(screenReceiver, filter);
            }
        } catch (RuntimeException error) {
            screenReceiver = null;
        }
    }

    private void publishForegroundPackage(String packageName) {
        foregroundPackage = packageName;
        ClickSessionController.getInstance().onForegroundPackageChanged(packageName);
    }

    private String readWindowPackage(AccessibilityNodeInfo root) {
        if (root == null) {
            return null;
        }
        try {
            CharSequence packageName = root.getPackageName();
            return packageName == null ? null : packageName.toString();
        } finally {
            root.recycle();
        }
    }

    public boolean dispatchSingleTap(int x, int y, GestureCallback callback) {
        int tapDurationMs = 1;
        Path path = new Path();
        path.moveTo(x, y);
        GestureDescription stroke = new GestureDescription.Builder()
                .addStroke(new GestureDescription.StrokeDescription(path, 0, tapDurationMs))
                .build();
        return dispatchGesture(
                stroke,
                new GestureResultCallback() {
                    @Override
                    public void onCompleted(GestureDescription gestureDescription) {
                        if (callback != null) {
                            callback.onCompleted();
                        }
                    }

                    @Override
                    public void onCancelled(GestureDescription gestureDescription) {
                        if (callback != null) {
                            callback.onCancelled();
                        }
                    }
                },
                null
        );
    }

    @Override
    public Context getOverlayContext() {
        return this;
    }

    @Override
    public OverlayMode getOverlayMode() {
        return OverlayMode.ACCESSIBILITY;
    }

    @Override
    public void onSessionEnded() {
        // Accessibility overlays are owned by the service and need no extra cleanup.
    }

    private void release() {
        ClickSessionController.getInstance().onAccessibilityUnavailable();
        if (screenReceiver != null) {
            try {
                unregisterReceiver(screenReceiver);
            } catch (IllegalArgumentException ignored) {
                // The receiver may already have been removed with the service.
            }
            screenReceiver = null;
        }
        if (instance == this) {
            instance = null;
        }
    }

    @Override
    public boolean onUnbind(Intent intent) {
        release();
        return super.onUnbind(intent);
    }

    @Override
    public void onDestroy() {
        release();
        super.onDestroy();
    }
}
