package com.clicktool.app.session;

import android.app.KeyguardManager;
import android.content.Context;
import android.content.Intent;
import android.content.res.Configuration;
import android.graphics.Point;
import android.graphics.Rect;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;
import android.os.SystemClock;
import android.provider.Settings;
import android.view.WindowManager;
import android.widget.Toast;

import com.clicktool.app.AppInfoResolver;
import com.clicktool.app.ClickPoint;
import com.clicktool.app.ClickPointMode;
import com.clicktool.app.ClickScript;
import com.clicktool.app.ClickTimeline;
import com.clicktool.app.CoordinateMapper;
import com.clicktool.app.MainActivity;
import com.clicktool.app.MarkerSize;
import com.clicktool.app.OverlayMode;
import com.clicktool.app.PointPlacement;
import com.clicktool.app.R;
import com.clicktool.app.ScriptStore;
import com.clicktool.app.overlay.FloatingOverlay;
import com.clicktool.app.overlay.MarkerOverlay;
import com.clicktool.app.overlay.OverlayGeometry;
import com.clicktool.app.overlay.PointSettingsDialog;
import com.clicktool.app.service.ClickAccessibilityService;

import java.util.LinkedHashMap;
import java.util.Map;

public final class ClickSessionController implements FloatingOverlay.Listener {
    public interface Host {
        Context getOverlayContext();

        OverlayMode getOverlayMode();

        void onSessionEnded();

        default void onSessionStateChanged(State state) {
        }
    }

    public interface StateListener {
        void onSessionStateChanged();
    }

    public enum State {
        EDIT_BINDING,
        EDITING,
        EDIT_BROWSING,
        READY,
        COUNTDOWN,
        COUNTDOWN_PAUSED,
        RUNNING,
        STOPPED
    }

    private static final int COUNTDOWN_DURATION_MS = 3_000;
    private static final int COUNTDOWN_TICK_MS = 100;
    private static final long FOREGROUND_CHECK_DELAY_MS = 300L;
    private static final ClickSessionController INSTANCE = new ClickSessionController();

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Map<String, MarkerOverlay> markerOverlays = new LinkedHashMap<>();

    private Host host;
    private FloatingOverlay controlOverlay;
    private ClickScript draft;
    private State state;
    private String foregroundPackage;
    private String targetLabel;
    private String selectedPointId;
    private String stopReason;
    private int remainingCountdownMs;
    private int clickGeneration;
    private ClickTimeline clickTimeline;
    private ClickPoint lastDispatchedPoint;
    private String lastDispatchSummary;
    private StateListener stateListener;
    private Runnable scheduledDispatch;
    private boolean interactionHeld;
    private boolean rotationMappingAllowed;
    private boolean resumeWhenTargetReturns;
    private int foregroundCheckGeneration;
    private int resumeCheckGeneration;

    private final Runnable countdownTick = new Runnable() {
        @Override
        public void run() {
            if (state != State.COUNTDOWN) {
                return;
            }
            int previousSeconds = countdownSeconds();
            remainingCountdownMs -= COUNTDOWN_TICK_MS;
            if (remainingCountdownMs <= 0) {
                remainingCountdownMs = 0;
                startRunning();
                return;
            }
            if (countdownSeconds() != previousSeconds) {
                render();
            }
            handler.postDelayed(this, COUNTDOWN_TICK_MS);
        }
    };

    private ClickSessionController() {
    }

    public static ClickSessionController getInstance() {
        return INSTANCE;
    }

    public boolean isActive() {
        return host != null && state != null;
    }

    public boolean isHostedBy(Host candidate) {
        return host == candidate;
    }

    public State getState() {
        return state;
    }

    public String getActiveScriptId() {
        return draft == null ? null : draft.getId();
    }

    public String getActiveScriptName() {
        return draft == null ? null : draft.getName();
    }

    public void setStateListener(StateListener listener) {
        stateListener = listener;
    }

    public boolean startEditing(Host newHost, ClickScript currentScript) {
        if (!beginHost(newHost)) {
            return false;
        }
        String defaultName = newHost.getOverlayContext().getString(R.string.default_script_name);
        draft = currentScript == null ? ClickScript.createNew(defaultName) : currentScript.copy();
        state = State.EDIT_BINDING;
        stopReason = null;
        selectedPointId = firstPointId();
        refreshTargetLabel();
        if (!showControlOverlay()) {
            clearSession();
            return false;
        }
        render();
        return true;
    }

    public boolean startRunning(Host newHost, ClickScript script) {
        if (script == null || !script.isComplete() || !beginHost(newHost)) {
            return false;
        }
        draft = script.copy();
        state = State.READY;
        stopReason = null;
        selectedPointId = firstPointId();
        refreshTargetLabel();
        if (!showControlOverlay()) {
            clearSession();
            return false;
        }
        render();
        return true;
    }

    public void stopForHost(Host expectedHost) {
        if (host != expectedHost) {
            return;
        }
        finishSession(true);
    }

    public void stopSession() {
        finishSession(true);
    }

    public void toggleRunningFromNotification() {
        if (state == State.RUNNING) {
            stopRunning();
        } else if (state == State.STOPPED) {
            resumeWhenTargetReturns = true;
            stopReason = getContext().getString(R.string.overlay_waiting_target_resume);
            if (isTargetForeground() && isDeviceInteractiveAndUnlocked()) {
                resumeWhenTargetReturns = false;
                resumeRunning();
            } else {
                render();
            }
        }
    }

    public void onHostActivityOpened() {
        if (isActive()) {
            onForegroundPackageChanged(null);
        }
    }

    public void onAccessibilityUnavailable() {
        if (!isActive()) {
            return;
        }
        stopReason = getContext().getString(R.string.overlay_accessibility_disconnected);
        finishSession(true);
    }

    public void onAccessibilityInterrupted() {
        if (!isActive()) {
            return;
        }
        if (state == State.COUNTDOWN || state == State.COUNTDOWN_PAUSED) {
            cancelCountdown();
            stopReason = getContext().getString(R.string.overlay_accessibility_interrupted);
            render();
        } else if (state == State.RUNNING) {
            failRunning(R.string.overlay_accessibility_interrupted);
        }
    }

    public void onScreenLocked() {
        if (!isActive()) {
            return;
        }
        if (state == State.COUNTDOWN || state == State.COUNTDOWN_PAUSED) {
            cancelCountdown();
            stopReason = getContext().getString(R.string.overlay_screen_locked);
            render();
        } else if (state == State.RUNNING) {
            failRunning(R.string.overlay_screen_locked);
        }
    }

    public void onHostPermissionsChanged() {
        if (!isActive()
                || host.getOverlayMode() != OverlayMode.APPLICATION
                || Settings.canDrawOverlays(getContext())) {
            return;
        }
        Context appContext = getContext().getApplicationContext();
        finishSession(true);
        Toast.makeText(
                appContext,
                R.string.overlay_permission_revoked,
                Toast.LENGTH_LONG
        ).show();
    }

    public void onForegroundPackageChanged(String packageName) {
        if (isActive() && host.getOverlayMode() == OverlayMode.APPLICATION
                && !Settings.canDrawOverlays(getContext())) {
            onHostPermissionsChanged();
            return;
        }
        foregroundPackage = packageName;
        if (!isActive()) {
            return;
        }

        boolean targetVisible = isTargetForeground();
        if (resumeWhenTargetReturns && state == State.STOPPED && targetVisible) {
            schedulePendingResumeCheck();
            return;
        }
        if ((state == State.COUNTDOWN || state == State.COUNTDOWN_PAUSED)
                && !isDeviceInteractiveAndUnlocked()) {
            cancelCountdown();
            stopReason = getContext().getString(R.string.overlay_screen_locked);
        } else if (state == State.RUNNING && !isDeviceInteractiveAndUnlocked()) {
            failRunning(R.string.overlay_screen_locked);
        } else if (state == State.COUNTDOWN
                || state == State.COUNTDOWN_PAUSED
                || state == State.RUNNING) {
            scheduleForegroundCheck(targetVisible);
        }
        render();
    }

    private void schedulePendingResumeCheck() {
        int generation = ++resumeCheckGeneration;
        handler.postDelayed(() -> {
            if (generation != resumeCheckGeneration
                    || !resumeWhenTargetReturns
                    || state != State.STOPPED) {
                return;
            }
            refreshForegroundPackage();
            if (!isTargetForeground()
                    || !isDeviceInteractiveAndUnlocked()
                    || !isTargetWindowFullScreen()) {
                return;
            }
            resumeWhenTargetReturns = false;
            resumeRunning();
        }, FOREGROUND_CHECK_DELAY_MS);
    }

    private void scheduleForegroundCheck(boolean targetVisible) {
        int generation = ++foregroundCheckGeneration;
        handler.postDelayed(() -> {
            if (generation != foregroundCheckGeneration || !isActive()) {
                return;
            }
            refreshForegroundPackage();
            boolean currentTargetVisible = isTargetForeground();
            if (state == State.RUNNING && !currentTargetVisible) {
                failRunning(R.string.overlay_target_left_running);
                return;
            }
            if ((state == State.COUNTDOWN || state == State.COUNTDOWN_PAUSED)
                    && !currentTargetVisible) {
                cancelCountdown();
                stopReason = getContext().getString(R.string.overlay_target_left_before_start);
                render();
                return;
            }
            if (currentTargetVisible && !isTargetWindowFullScreen()) {
                if (state == State.RUNNING) {
                    failRunning(R.string.overlay_split_screen);
                } else if (state == State.COUNTDOWN || state == State.COUNTDOWN_PAUSED) {
                    cancelCountdown();
                    stopReason = getContext().getString(R.string.overlay_split_screen);
                    render();
                }
            } else if (currentTargetVisible) {
                stopReason = null;
            }
        }, FOREGROUND_CHECK_DELAY_MS);
        if (!targetVisible) {
            stopReason = getContext().getString(
                    state == State.RUNNING
                            ? R.string.overlay_target_left_running
                            : R.string.overlay_target_left_before_start
            );
        }
    }

    public void onConfigurationChanged() {
        if (!isActive()) {
            return;
        }
        if (state == State.COUNTDOWN || state == State.COUNTDOWN_PAUSED) {
            cancelCountdown();
            stopReason = getContext().getString(R.string.overlay_orientation_changed);
        } else if (state == State.RUNNING) {
            pauseRunningForRotation();
        } else if (state == State.EDITING || state == State.EDIT_BROWSING) {
            state = State.EDIT_BINDING;
            selectedPointId = null;
            stopReason = getContext().getString(R.string.overlay_rebind_after_rotation);
        }
        render();
        handler.postDelayed(this::render, 250L);
    }

    @Override
    public void onExit() {
        finishSession(true);
    }

    @Override
    public void onPrimaryAction() {
        if (!isActive()) {
            return;
        }
        switch (state) {
            case EDIT_BINDING:
                bindCurrentApplication();
                break;
            case EDITING:
            case EDIT_BROWSING:
                saveScript();
                break;
            case READY:
                beginCountdown();
                break;
            case COUNTDOWN:
                pauseCountdown();
                break;
            case COUNTDOWN_PAUSED:
                resumeCountdown();
                break;
            case RUNNING:
                stopRunning();
                break;
            case STOPPED:
                resumeRunning();
                break;
            default:
                break;
        }
    }

    @Override
    public void onSecondaryAction() {
        if (state == State.EDITING) {
            state = State.EDIT_BROWSING;
            render();
        } else if (state == State.EDIT_BROWSING) {
            state = State.EDITING;
            render();
        } else if (state == State.COUNTDOWN || state == State.COUNTDOWN_PAUSED) {
            cancelCountdown();
            render();
        }
    }

    @Override
    public void onInteractionChanged(boolean interacting) {
        if (interactionHeld == interacting) {
            return;
        }
        interactionHeld = interacting;
        if (interacting) {
            if (state == State.RUNNING) {
                cancelScheduledDispatch();
                clickGeneration++;
            }
            return;
        }
        handler.post(this::resumeAfterInteraction);
    }

    @Override
    public void onAddPoint() {
        if (state != State.EDITING || draft == null) {
            return;
        }
        if (draft.getPointCount() >= ClickScript.MAX_POINTS) {
            showToast(R.string.overlay_point_limit);
            return;
        }
        Point screen = OverlayGeometry.screenSize(getContext());
        int densityDpi = densityDpi();
        int[] position = PointPlacement.findAvailable(
                screen.x,
                screen.y,
                draft.getPoints(),
                draft.getMarkerSize(),
                densityDpi
        );
        if (position == null || !draft.addPointAt(position[0], position[1], densityDpi)) {
            showToast(R.string.overlay_no_space_for_point);
            return;
        }
        selectedPointId = draft.getPoints().get(draft.getPointCount() - 1).getId();
        render();
    }

    @Override
    public void onDeletePoint() {
        if (state != State.EDITING || draft == null || selectedPointId == null) {
            showToast(R.string.overlay_select_point_first);
            return;
        }
        int oldIndex = indexOfPoint(selectedPointId);
        if (!draft.removePoint(selectedPointId)) {
            return;
        }
        if (draft.getPoints().isEmpty()) {
            selectedPointId = null;
        } else {
            selectedPointId = draft.getPoints()
                    .get(Math.min(Math.max(oldIndex, 0), draft.getPointCount() - 1))
                    .getId();
        }
        render();
    }

    @Override
    public void onChangeMarkerSize() {
        if (state != State.EDITING || draft == null) {
            return;
        }
        MarkerSize nextSize = draft.getMarkerSize().next();
        ClickScript candidate = draft.copy();
        candidate.setMarkerSize(nextSize);
        if (candidate.validate(densityDpi()) == ClickScript.ValidationError.OVERLAP) {
            showToast(R.string.overlay_size_would_overlap);
            return;
        }
        draft.setMarkerSize(nextSize);
        render();
    }

    @Override
    public void onClearPoints() {
        if (state != State.EDITING || draft == null) {
            return;
        }
        draft.clearPoints();
        selectedPointId = null;
        render();
    }

    @Override
    public void onPointSettings() {
        if (state != State.EDITING || draft == null || selectedPointId == null) {
            showToast(R.string.overlay_select_point_first);
            return;
        }
        ClickPoint point = draft.findPoint(selectedPointId);
        if (point == null) {
            return;
        }
        String pointId = point.getId();
        PointSettingsDialog.show(
                getContext(),
                overlayWindowType(),
                point,
                draft.getLoopIntervalMs(),
                (pointMode, pointIntervalMs, loopIntervalMs) -> {
                    if (!isActive() || draft == null || draft.findPoint(pointId) == null) {
                        return;
                    }
                    draft.setLoopIntervalMs(loopIntervalMs);
                    draft.setPointIntervalMs(pointId, pointIntervalMs);
                    draft.setPointMode(pointId, pointMode);
                    render();
                }
        );
    }

    private boolean beginHost(Host newHost) {
        if (newHost == null || isActive()) {
            return false;
        }
        host = newHost;
        ClickAccessibilityService service = ClickAccessibilityService.getInstance();
        foregroundPackage = service == null ? null : service.getCurrentForegroundPackage();
        return true;
    }

    private boolean showControlOverlay() {
        Context context = getContext();
        FloatingOverlay candidate = new FloatingOverlay(
                context,
                overlayWindowType(),
                this
        );
        if (!candidate.show()) {
            return false;
        }
        controlOverlay = candidate;
        return true;
    }

    private void bindCurrentApplication() {
        ClickAccessibilityService service = ClickAccessibilityService.getInstance();
        String packageName = service == null ? null : service.getCurrentForegroundPackage();
        if (packageName == null
                || packageName.isEmpty()
                || packageName.equals(getContext().getPackageName())) {
            showToast(R.string.overlay_open_target_first);
            return;
        }

        Point screen = OverlayGeometry.screenSize(getContext());
        int orientation = OverlayGeometry.orientation(getContext());
        draft.bindTarget(
                packageName,
                screen.x,
                screen.y,
                orientation,
                OverlayGeometry.displayRotation(getContext())
        );
        foregroundPackage = packageName;
        selectedPointId = firstPointId();
        state = State.EDITING;
        stopReason = null;
        refreshTargetLabel();
        render();
    }

    private void saveScript() {
        refreshForegroundPackage();
        if (draft == null || !draft.hasTargetPackage()) {
            state = State.EDIT_BINDING;
            render();
            return;
        }
        if (!isTargetForeground()) {
            showToast(getContext().getString(
                    R.string.overlay_target_mismatch,
                    targetDisplay()
            ));
            return;
        }
        ClickScript.ValidationError validation = draft.validate(densityDpi());
        if (validation != ClickScript.ValidationError.NONE) {
            showToast(validationMessage(validation));
            return;
        }
        Point screen = OverlayGeometry.screenSize(getContext());
        draft.updateReference(
                screen.x,
                screen.y,
                OverlayGeometry.orientation(getContext()),
                OverlayGeometry.displayRotation(getContext())
        );
        if (!ScriptStore.save(getContext(), draft)) {
            showToast(R.string.overlay_save_failed);
            return;
        }

        Context appContext = getContext().getApplicationContext();
        finishSession(true);
        Toast.makeText(appContext, R.string.overlay_script_saved, Toast.LENGTH_SHORT).show();
        Intent openList = new Intent(appContext, MainActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK
                        | Intent.FLAG_ACTIVITY_CLEAR_TOP
                        | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        appContext.startActivity(openList);
    }

    private void beginCountdown() {
        if (!validateReadyToStart(false)) {
            render();
            return;
        }
        remainingCountdownMs = COUNTDOWN_DURATION_MS;
        stopReason = null;
        rotationMappingAllowed = false;
        state = State.COUNTDOWN;
        handler.removeCallbacks(countdownTick);
        handler.postDelayed(countdownTick, COUNTDOWN_TICK_MS);
        render();
    }

    private void pauseCountdown() {
        if (state != State.COUNTDOWN) {
            return;
        }
        handler.removeCallbacks(countdownTick);
        state = State.COUNTDOWN_PAUSED;
        render();
    }

    private void resumeCountdown() {
        if (state != State.COUNTDOWN_PAUSED || remainingCountdownMs <= 0) {
            return;
        }
        if (!validateReadyToStart(false)) {
            state = State.READY;
            render();
            return;
        }
        state = State.COUNTDOWN;
        handler.removeCallbacks(countdownTick);
        handler.postDelayed(countdownTick, COUNTDOWN_TICK_MS);
        render();
    }

    private void cancelCountdown() {
        handler.removeCallbacks(countdownTick);
        remainingCountdownMs = COUNTDOWN_DURATION_MS;
        state = State.READY;
    }

    private void startRunning() {
        handler.removeCallbacks(countdownTick);
        remainingCountdownMs = 0;
        if (!validateReadyToStart(false)) {
            state = State.READY;
            render();
            return;
        }
        state = State.RUNNING;
        clickGeneration++;
        clickTimeline = new ClickTimeline(draft, SystemClock.uptimeMillis());
        lastDispatchedPoint = null;
        lastDispatchSummary = "";
        render();
        scheduleNextClick(clickGeneration);
    }

    private void resumeRunning() {
        if (!validateReadyToStart(rotationMappingAllowed)) {
            render();
            return;
        }
        stopReason = null;
        rotationMappingAllowed = false;
        state = State.RUNNING;
        clickGeneration++;
        clickTimeline = new ClickTimeline(draft, SystemClock.uptimeMillis());
        lastDispatchedPoint = null;
        lastDispatchSummary = "";
        render();
        scheduleNextClick(clickGeneration);
    }

    private void stopRunning() {
        cancelScheduledDispatch();
        clickGeneration++;
        rotationMappingAllowed = false;
        resumeWhenTargetReturns = false;
        state = State.STOPPED;
        render();
    }

    private void pauseRunningForRotation() {
        cancelScheduledDispatch();
        clickGeneration++;
        rotationMappingAllowed = true;
        state = State.STOPPED;
        stopReason = getContext().getString(R.string.overlay_orientation_paused);
        render();
    }

    private void resumeAfterInteraction() {
        if (interactionHeld || state != State.RUNNING || draft == null) {
            return;
        }
        clickGeneration++;
        clickTimeline = new ClickTimeline(draft, SystemClock.uptimeMillis());
        scheduleNextClick(clickGeneration);
    }

    private void scheduleNextClick(int generation) {
        if (state != State.RUNNING || generation != clickGeneration || draft == null) {
            return;
        }
        if (clickTimeline == null) {
            failRunning(R.string.overlay_script_incomplete);
            return;
        }
        long now = SystemClock.uptimeMillis();
        ClickTimeline.Task task = clickTimeline.peek(now);
        if (task == null) {
            failRunning(R.string.overlay_script_incomplete);
            return;
        }
        long delayMs = Math.max(0, task.getDueAtMs() - now);
        if (delayMs > 0) {
            scheduledDispatch = () -> {
                scheduledDispatch = null;
                dispatchClick(generation);
            };
            handler.postDelayed(scheduledDispatch, delayMs);
        } else {
            dispatchClick(generation);
        }
    }

    private void dispatchClick(int generation) {
        if (state != State.RUNNING || generation != clickGeneration || draft == null) {
            return;
        }
        if (!isTargetForeground()) {
            stopReason = getContext().getString(R.string.overlay_target_left_running);
            stopRunning();
            return;
        }
        if (!isDeviceInteractiveAndUnlocked()) {
            failRunning(R.string.overlay_screen_locked);
            return;
        }
        if (!isTargetWindowFullScreen()) {
            failRunning(R.string.overlay_split_screen);
            return;
        }
        if (clickTimeline == null) {
            failRunning(R.string.overlay_script_incomplete);
            return;
        }
        long dispatchedAtMs = SystemClock.uptimeMillis();
        ClickTimeline.Task task = clickTimeline.peek(dispatchedAtMs);
        if (task == null) {
            failRunning(R.string.overlay_script_incomplete);
            return;
        }
        if (task.getDueAtMs() > dispatchedAtMs) {
            scheduleNextClick(generation);
            return;
        }
        ClickPoint point = task.getPoint();
        clickTimeline.markDispatched(task, dispatchedAtMs);
        lastDispatchedPoint = point;
        lastDispatchSummary = getContext().getString(
                R.string.overlay_last_click_format,
                point.isAlways()
                        ? getContext().getString(R.string.point_mode_always_short)
                        : getContext().getString(R.string.point_mode_loop_short),
                point.isAlways() ? point.getIntervalMs() : draft.getLoopIntervalMs()
        );
        ClickAccessibilityService service = ClickAccessibilityService.getInstance();
        if (service == null) {
            failRunning(R.string.overlay_accessibility_disconnected_running);
            return;
        }
        CoordinateMapper.MappedPoint mapped = mapPoint(point);
        int x = mapped.getX();
        int y = mapped.getY();
        renderControl();
        boolean dispatched = service.dispatchSingleTap(
                x,
                y,
                new ClickAccessibilityService.GestureCallback() {
                    @Override
                    public void onCompleted() {
                        handler.post(() -> {
                            if (state == State.RUNNING && generation == clickGeneration) {
                                scheduleNextClick(generation);
                            }
                        });
                    }

                    @Override
                    public void onCancelled() {
                        handler.post(() -> {
                            if (generation == clickGeneration) {
                                failRunning(R.string.overlay_click_cancelled);
                            }
                        });
                    }
                }
        );
        if (!dispatched) {
            failRunning(R.string.overlay_click_unavailable);
        }
    }

    private void failRunning(int messageResource) {
        handler.removeCallbacksAndMessages(null);
        scheduledDispatch = null;
        clickGeneration++;
        rotationMappingAllowed = false;
        resumeWhenTargetReturns = false;
        state = State.STOPPED;
        stopReason = getContext().getString(messageResource);
        render();
    }

    private boolean validateReadyToStart(boolean allowRotationMapping) {
        refreshForegroundPackage();
        if (draft == null) {
            stopReason = getContext().getString(R.string.overlay_script_incomplete);
            return false;
        }
        ClickScript.ValidationError validation = draft.validate(densityDpi());
        if (validation != ClickScript.ValidationError.NONE) {
            stopReason = getContext().getString(validationMessage(validation));
            return false;
        }
        if (!isTargetForeground()) {
            stopReason = getContext().getString(
                    R.string.overlay_target_mismatch,
                    targetDisplay()
            );
            return false;
        }
        if (!isDeviceInteractiveAndUnlocked()) {
            stopReason = getContext().getString(R.string.overlay_screen_locked);
            return false;
        }
        if (!isTargetWindowFullScreen()) {
            stopReason = getContext().getString(R.string.overlay_split_screen);
            return false;
        }
        int orientation = OverlayGeometry.orientation(getContext());
        if (orientation != draft.getReferenceOrientation() && !allowRotationMapping) {
            stopReason = getContext().getString(R.string.overlay_orientation_mismatch);
            return false;
        }
        Point screen = OverlayGeometry.screenSize(getContext());
        Rect controlBounds = controlOverlay == null
                ? null
                : controlOverlay.getBoundsOnScreen();
        int radius = draft.getMarkerSize().diameterPx(densityDpi()) / 2;
        for (ClickPoint point : draft.getPoints()) {
            CoordinateMapper.MappedPoint mapped = mapPoint(point);
            int x = mapped.getX();
            int y = mapped.getY();
            if (x < 0 || y < 0 || x > screen.x || y > screen.y) {
                stopReason = getContext().getString(R.string.overlay_marker_out_of_bounds);
                return false;
            }
            if (controlBounds != null
                    && Rect.intersects(
                    controlBounds,
                    new Rect(x - radius, y - radius, x + radius, y + radius)
            )) {
                stopReason = getContext().getString(R.string.overlay_marker_under_control);
                return false;
            }
        }
        return true;
    }

    private boolean isTargetForeground() {
        return draft != null
                && draft.hasTargetPackage()
                && draft.getTargetPackage().equals(foregroundPackage);
    }

    private void refreshForegroundPackage() {
        ClickAccessibilityService service = ClickAccessibilityService.getInstance();
        if (service != null) {
            foregroundPackage = service.getCurrentForegroundPackage();
        }
    }

    private boolean isTargetWindowFullScreen() {
        ClickAccessibilityService service = ClickAccessibilityService.getInstance();
        return service != null && service.isTargetWindowFullScreen();
    }

    private boolean isDeviceInteractiveAndUnlocked() {
        PowerManager powerManager =
                (PowerManager) getContext().getSystemService(Context.POWER_SERVICE);
        if (powerManager != null && !powerManager.isInteractive()) {
            return false;
        }
        KeyguardManager keyguardManager =
                (KeyguardManager) getContext().getSystemService(Context.KEYGUARD_SERVICE);
        return keyguardManager == null || !keyguardManager.isKeyguardLocked();
    }

    private CoordinateMapper.MappedPoint mapPoint(ClickPoint point) {
        Point screen = OverlayGeometry.screenSize(getContext());
        int currentRotation = OverlayGeometry.displayRotation(getContext());
        int referenceRotation = draft.getReferenceRotation();
        if (referenceRotation == ClickScript.UNKNOWN_ROTATION) {
            int currentOrientation = OverlayGeometry.orientation(getContext());
            referenceRotation = currentOrientation == draft.getReferenceOrientation()
                    ? currentRotation
                    : draft.getReferenceOrientation() == Configuration.ORIENTATION_LANDSCAPE
                    ? 90
                    : 0;
        }
        return CoordinateMapper.map(
                point.getX(),
                point.getY(),
                draft.getReferenceWidth(),
                draft.getReferenceHeight(),
                referenceRotation,
                screen.x,
                screen.y,
                currentRotation
        );
    }

    private void cancelScheduledDispatch() {
        if (scheduledDispatch != null) {
            handler.removeCallbacks(scheduledDispatch);
            scheduledDispatch = null;
        }
    }

    private void render() {
        if (!isActive()) {
            return;
        }
        if (controlOverlay != null) {
            renderControl();
        }
        syncMarkers();
        notifyStateChanged();
    }

    private void renderControl() {
        Context context = getContext();
        String title = draft == null ? context.getString(R.string.overlay_session_title) : draft.getName();
        String status;
        String hint;
        String primary;
        String secondary = "";

        switch (state) {
            case EDIT_BINDING:
                status = context.getString(R.string.overlay_bind_status);
                hint = stopReason == null
                        ? context.getString(R.string.overlay_bind_hint)
                        : stopReason;
                primary = context.getString(R.string.overlay_bind_action);
                break;
            case EDITING:
                status = context.getString(R.string.overlay_edit_status);
                hint = appendRiskHint(context.getString(
                        R.string.overlay_edit_hint,
                        targetDisplay(),
                        draft.getPointCount()
                ));
                primary = context.getString(R.string.overlay_save_action);
                secondary = context.getString(R.string.overlay_browse_action);
                break;
            case EDIT_BROWSING:
                status = context.getString(R.string.overlay_browse_status);
                hint = appendRiskHint(context.getString(R.string.overlay_browse_hint));
                primary = context.getString(R.string.overlay_save_action);
                secondary = context.getString(R.string.overlay_edit_action);
                break;
            case READY:
                status = context.getString(R.string.overlay_ready_status);
                if (stopReason != null) {
                    hint = stopReason;
                } else if (OverlayGeometry.orientation(context)
                        != draft.getReferenceOrientation()) {
                    hint = context.getString(R.string.overlay_orientation_mismatch);
                } else {
                    hint = appendRiskHint(context.getString(
                            R.string.overlay_ready_hint,
                            targetDisplay()
                    ));
                }
                primary = context.getString(R.string.overlay_start_action);
                break;
            case COUNTDOWN:
                status = context.getString(
                        R.string.overlay_countdown_status,
                        countdownSeconds()
                );
                hint = context.getString(R.string.overlay_countdown_hint);
                primary = context.getString(R.string.overlay_pause_countdown_action);
                secondary = context.getString(R.string.overlay_cancel_action);
                break;
            case COUNTDOWN_PAUSED:
                status = context.getString(
                        R.string.overlay_countdown_paused_status,
                        countdownSeconds()
                );
                hint = context.getString(R.string.overlay_countdown_paused_hint);
                primary = context.getString(R.string.overlay_resume_countdown_action);
                secondary = context.getString(R.string.overlay_cancel_action);
                break;
            case RUNNING:
                status = context.getString(R.string.overlay_running_status);
                hint = appendRiskHint(context.getString(
                        R.string.overlay_running_hint,
                        draft.getLoopIntervalMs(),
                        draft.getAlwaysPointCount(),
                        lastDispatchedPoint == null ? 0 : lastDispatchedPoint.getOrder(),
                        lastDispatchSummary,
                        targetDisplay()
                ));
                primary = context.getString(R.string.overlay_stop_action);
                break;
            case STOPPED:
                status = context.getString(R.string.overlay_stopped_status);
                hint = stopReason == null
                        ? context.getString(R.string.overlay_stopped_hint)
                        : stopReason;
                primary = context.getString(R.string.overlay_continue_action);
                break;
            default:
                return;
        }
        controlOverlay.setContent(title, status, hint, primary, secondary);
        controlOverlay.setEditingControls(
                state == State.EDITING,
                getContext().getString(
                        R.string.overlay_marker_size_format,
                        markerSizeLabel()
                ),
                selectedPointId != null
        );
    }

    private String appendRiskHint(String hint) {
        if (draft == null) {
            return hint;
        }
        for (ClickPoint point : draft.getPoints()) {
            if (OverlayGeometry.isRiskRegionY(getContext(), mapPoint(point).getY())) {
                return hint + "\n" + getContext().getString(R.string.overlay_risk_region_hint);
            }
        }
        return hint;
    }

    private void syncMarkers() {
        if (draft == null || state == null) {
            removeAllMarkers();
            return;
        }

        boolean editState = state == State.EDITING;
        boolean scriptHasPoints = draft.hasTargetPackage()
                && draft.getPointCount() > 0
                && draft.getReferenceWidth() > 0
                && draft.getReferenceHeight() > 0;
        boolean orientationMatches = OverlayGeometry.orientation(getContext())
                == draft.getReferenceOrientation();
        boolean mappedRunning = state == State.RUNNING
                || (state == State.STOPPED && rotationMappingAllowed);
        boolean show = editState || (scriptHasPoints
                && (orientationMatches || mappedRunning)
                && isTargetForeground()
                && state != State.EDIT_BINDING
                && state != State.EDIT_BROWSING);
        if (!show) {
            removeAllMarkers();
            return;
        }

        Point screen = OverlayGeometry.screenSize(getContext());
        int densityDpi = densityDpi();
        int diameter = draft.getMarkerSize().diameterPx(densityDpi);
        Map<String, ClickPoint> currentPoints = new LinkedHashMap<>();
        for (ClickPoint point : draft.getPoints()) {
            currentPoints.put(point.getId(), point);
        }
        markerOverlays.entrySet().removeIf(entry -> {
            if (currentPoints.containsKey(entry.getKey())) {
                return false;
            }
            entry.getValue().remove();
            return true;
        });

        for (ClickPoint point : draft.getPoints()) {
            String pointId = point.getId();
            CoordinateMapper.MappedPoint mapped = editState
                    ? new CoordinateMapper.MappedPoint(point.getX(), point.getY())
                    : mapPoint(point);
            int x = mapped.getX();
            int y = mapped.getY();
            MarkerOverlay marker = markerOverlays.get(pointId);
            if (marker == null) {
                marker = new MarkerOverlay(
                        getContext(),
                        overlayWindowType(),
                        new MarkerOverlay.PositionListener() {
                            @Override
                            public boolean onPositionChanged(int markerX, int markerY) {
                                return state == State.EDITING
                                        && draft != null
                                        && draft.movePoint(
                                        pointId,
                                        markerX,
                                        markerY,
                                        densityDpi()
                                );
                            }

                            @Override
                            public void onSelected() {
                                selectedPointId = pointId;
                                renderControl();
                                syncMarkers();
                            }

                            @Override
                            public void onPositionRejected() {
                                showToast(R.string.overlay_points_overlap);
                            }
                        }
                );
                markerOverlays.put(pointId, marker);
            }
            boolean shown = marker.show(
                    x,
                    y,
                    editState,
                    diameter,
                    point.getOrder(),
                    pointId.equals(selectedPointId),
                    point.isAlways()
            );
            if (!shown) {
                showToast(R.string.overlay_window_failed);
                finishSession(true);
                return;
            }
        }
    }

    private void removeAllMarkers() {
        for (MarkerOverlay marker : markerOverlays.values()) {
            marker.remove();
        }
        markerOverlays.clear();
    }

    private int countdownSeconds() {
        return Math.max(1, (remainingCountdownMs + 999) / 1_000);
    }

    private int overlayWindowType() {
        if (host.getOverlayMode() == OverlayMode.APPLICATION) {
            return Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
                    ? WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
                    : WindowManager.LayoutParams.TYPE_PHONE;
        }
        return WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY;
    }

    private Context getContext() {
        return host.getOverlayContext();
    }

    private int densityDpi() {
        return getContext().getResources().getDisplayMetrics().densityDpi;
    }

    private String firstPointId() {
        return draft == null || draft.getPoints().isEmpty()
                ? null
                : draft.getPoints().get(0).getId();
    }

    private int indexOfPoint(String pointId) {
        if (draft == null) {
            return -1;
        }
        for (int index = 0; index < draft.getPointCount(); index++) {
            if (draft.getPoints().get(index).getId().equals(pointId)) {
                return index;
            }
        }
        return -1;
    }

    private void refreshTargetLabel() {
        targetLabel = draft == null || !draft.hasTargetPackage()
                ? ""
                : AppInfoResolver.resolveLabel(getContext(), draft.getTargetPackage());
    }

    private String targetDisplay() {
        if (targetLabel == null || targetLabel.isEmpty()) {
            refreshTargetLabel();
        }
        return targetLabel;
    }

    private String markerSizeLabel() {
        switch (draft.getMarkerSize()) {
            case SMALL:
                return getContext().getString(R.string.marker_size_small);
            case LARGE:
                return getContext().getString(R.string.marker_size_large);
            default:
                return getContext().getString(R.string.marker_size_medium);
        }
    }

    private int validationMessage(ClickScript.ValidationError error) {
        switch (error) {
            case NO_POINTS:
                return R.string.overlay_add_at_least_one_point;
            case OVERLAP:
                return R.string.overlay_points_overlap;
            case OUT_OF_BOUNDS:
                return R.string.overlay_marker_out_of_bounds;
            default:
                return R.string.overlay_script_incomplete;
        }
    }

    private void showToast(int messageResource) {
        Toast.makeText(getContext(), messageResource, Toast.LENGTH_SHORT).show();
    }

    private void showToast(String message) {
        Toast.makeText(getContext(), message, Toast.LENGTH_SHORT).show();
    }

    private void finishSession(boolean notifyHost) {
        handler.removeCallbacksAndMessages(null);
        scheduledDispatch = null;
        clickGeneration++;
        removeAllMarkers();
        if (controlOverlay != null) {
            controlOverlay.remove();
        }
        Host oldHost = host;
        clearSession();
        notifyStateChanged();
        if (notifyHost && oldHost != null) {
            oldHost.onSessionEnded();
        }
    }

    private void clearSession() {
        host = null;
        draft = null;
        state = null;
        foregroundPackage = null;
        targetLabel = null;
        selectedPointId = null;
        stopReason = null;
        controlOverlay = null;
        remainingCountdownMs = 0;
        clickTimeline = null;
        lastDispatchedPoint = null;
        lastDispatchSummary = null;
        markerOverlays.clear();
        scheduledDispatch = null;
        interactionHeld = false;
        rotationMappingAllowed = false;
        resumeWhenTargetReturns = false;
    }

    private void notifyStateChanged() {
        if (host != null) {
            host.onSessionStateChanged(state);
        }
        if (stateListener != null) {
            stateListener.onSessionStateChanged();
        }
    }
}
