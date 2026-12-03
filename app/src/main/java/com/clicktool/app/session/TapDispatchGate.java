package com.clicktool.app.session;

final class TapDispatchGate {
    // A new accessibility gesture can cancel a user's touch before it reaches the overlay.
    static final long TOUCH_WINDOW_MS = 50L;

    private int tapSequence;
    private boolean tapInFlight;
    private boolean interactionHeld;
    private long nextTapAtMs;

    boolean isOpen() {
        return !tapInFlight && !interactionHeld;
    }

    long earliestTapAt(long dueAtMs) {
        return Math.max(dueAtMs, nextTapAtMs);
    }

    int beginTap() {
        tapInFlight = true;
        return ++tapSequence;
    }

    boolean finishTap(int sequence, long nowMs) {
        if (!tapInFlight || sequence != tapSequence) {
            return false;
        }
        tapInFlight = false;
        reserveTouchWindow(nowMs);
        return true;
    }

    boolean setInteractionHeld(boolean held, long nowMs) {
        if (interactionHeld == held) {
            return false;
        }
        interactionHeld = held;
        if (!held) {
            reserveTouchWindow(nowMs);
        }
        return true;
    }

    void onServiceDisconnected() {
        tapInFlight = false;
    }

    private void reserveTouchWindow(long nowMs) {
        nextTapAtMs = nowMs + TOUCH_WINDOW_MS;
    }
}
