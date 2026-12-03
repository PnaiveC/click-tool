package com.clicktool.app.session;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public final class TapDispatchGateTest {
    @Test
    public void overdueTapWaitsForTouchWindowAfterCompletion() {
        TapDispatchGate gate = new TapDispatchGate();
        int tap = gate.beginTap();
        assertFalse(gate.isOpen());

        assertTrue(gate.finishTap(tap, 100));
        assertTrue(gate.isOpen());
        assertEquals(100 + TapDispatchGate.TOUCH_WINDOW_MS, gate.earliestTapAt(90));
        assertEquals(300, gate.earliestTapAt(300));
    }

    @Test
    public void holdingOverlayBlocksTheNextTapEvenAfterTheCurrentTapFinishes() {
        TapDispatchGate gate = new TapDispatchGate();
        int tap = gate.beginTap();
        gate.setInteractionHeld(true, 100);

        assertTrue(gate.finishTap(tap, 110));
        assertFalse(gate.isOpen());
        gate.setInteractionHeld(false, 400);
        assertTrue(gate.isOpen());
        assertEquals(400 + TapDispatchGate.TOUCH_WINDOW_MS, gate.earliestTapAt(90));
    }

    @Test
    public void releasingOverlayDoesNotAllowTwoTapsInFlight() {
        TapDispatchGate gate = new TapDispatchGate();
        int tap = gate.beginTap();
        gate.setInteractionHeld(true, 100);
        gate.setInteractionHeld(false, 120);
        assertFalse(gate.isOpen());

        assertTrue(gate.finishTap(tap, 130));
        assertTrue(gate.isOpen());
        assertEquals(130 + TapDispatchGate.TOUCH_WINDOW_MS, gate.earliestTapAt(90));
    }

    @Test
    public void lateCallbackCannotReleaseTapFromReconnectedService() {
        TapDispatchGate gate = new TapDispatchGate();
        int oldTap = gate.beginTap();
        gate.onServiceDisconnected();
        int newTap = gate.beginTap();

        assertFalse(gate.finishTap(oldTap, 100));
        assertFalse(gate.isOpen());
        assertTrue(gate.finishTap(newTap, 120));
        assertTrue(gate.isOpen());
    }
}
