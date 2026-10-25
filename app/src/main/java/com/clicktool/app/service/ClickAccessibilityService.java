package com.clicktool.app.service;

import android.accessibilityservice.AccessibilityService;
import android.accessibilityservice.GestureDescription;
import android.content.Context;
import android.content.Intent;
import android.content.res.Configuration;
import android.graphics.Path;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.accessibility.AccessibilityWindowInfo;

import com.clicktool.app.ClickScript;
import com.clicktool.app.OverlayMode;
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

    public static ClickAccessibilityService getInstance() {
        return instance;
    }

    @Override
    protected void onServiceConnected() {
        super.onServiceConnected();
        instance = this;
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
            String activePackage = readActiveWindowPackage();
            if (activePackage != null && !activePackage.equals(getPackageName())) {
                publishForegroundPackage(activePackage);
            } else if (isOwnActivityWindowActive()) {
                publishForegroundPackage(null);
            }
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
        String activePackage = readActiveWindowPackage();
        if (activePackage != null) {
            if (!activePackage.equals(getPackageName())) {
                foregroundPackage = activePackage;
            }
        }
        return foregroundPackage;
    }

    private void publishForegroundPackage(String packageName) {
        foregroundPackage = packageName;
        ClickSessionController.getInstance().onForegroundPackageChanged(packageName);
    }

    private boolean isOwnActivityWindowActive() {
        List<AccessibilityWindowInfo> windows = getWindows();
        if (windows == null) {
            return false;
        }
        for (AccessibilityWindowInfo window : windows) {
            if (!window.isActive()
                    || window.getType() != AccessibilityWindowInfo.TYPE_APPLICATION) {
                continue;
            }
            AccessibilityNodeInfo root = window.getRoot();
            if (root == null) {
                continue;
            }
            try {
                CharSequence packageName = root.getPackageName();
                return packageName != null
                        && getPackageName().contentEquals(packageName);
            } finally {
                root.recycle();
            }
        }
        return false;
    }

    private String readActiveWindowPackage() {
        AccessibilityNodeInfo root = getRootInActiveWindow();
        if (root != null) {
            try {
                CharSequence packageName = root.getPackageName();
                if (packageName != null) {
                    return packageName.toString();
                }
            } finally {
                root.recycle();
            }
        }
        return null;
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
