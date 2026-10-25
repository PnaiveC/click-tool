package com.clicktool.app.service;

import android.accessibilityservice.AccessibilityService;
import android.view.WindowManager;
import android.view.accessibility.AccessibilityEvent;

import com.clicktool.app.R;
import com.clicktool.app.overlay.FloatingOverlay;

public final class ClickAccessibilityService extends AccessibilityService {
    private static volatile ClickAccessibilityService instance;

    private FloatingOverlay overlay;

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
        // Deliberately empty. This phase only verifies the accessibility overlay.
    }

    @Override
    public void onInterrupt() {
        hideTestOverlay();
    }

    public boolean showTestOverlay() {
        if (overlay != null) {
            return true;
        }

        FloatingOverlay candidate = new FloatingOverlay(
                this,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                getString(R.string.mode_accessibility),
                () -> {
                    if (overlay != null) {
                        overlay.remove();
                        overlay = null;
                    }
                }
        );
        if (!candidate.show()) {
            return false;
        }
        overlay = candidate;
        return true;
    }

    public void hideTestOverlay() {
        if (overlay != null) {
            overlay.remove();
            overlay = null;
        }
    }

    public boolean isOverlayVisible() {
        return overlay != null;
    }

    private void release() {
        hideTestOverlay();
        if (instance == this) {
            instance = null;
        }
    }

    @Override
    public boolean onUnbind(android.content.Intent intent) {
        release();
        return super.onUnbind(intent);
    }

    @Override
    public void onDestroy() {
        release();
        super.onDestroy();
    }
}
