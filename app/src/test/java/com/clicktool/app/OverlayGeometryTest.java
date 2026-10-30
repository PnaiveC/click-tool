package com.clicktool.app;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import com.clicktool.app.overlay.OverlayGeometry;

public final class OverlayGeometryTest {
    @Test
    public void statusAndNavigationBarInsetsRemainFullScreen() {
        assertTrue(OverlayGeometry.isFullScreenWindow(
                0,
                72,
                1080,
                2328,
                1080,
                2400
        ));
    }

    @Test
    public void splitScreenAndFreeformWindowsAreRejected() {
        assertFalse(OverlayGeometry.isFullScreenWindow(
                0,
                0,
                1080,
                1200,
                1080,
                2400
        ));
        assertFalse(OverlayGeometry.isFullScreenWindow(
                80,
                180,
                760,
                1500,
                1080,
                2400
        ));
    }
}
