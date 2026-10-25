package com.clicktool.app;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.view.View;
import android.view.Window;
import android.view.WindowInsets;
import android.widget.Button;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.TextView;
import android.widget.Toast;

import com.clicktool.app.service.ClickAccessibilityService;
import com.clicktool.app.service.OverlayService;
import com.clicktool.app.session.ClickSessionController;

public final class MainActivity extends Activity {
    private static final int REQUEST_NOTIFICATIONS = 2201;
    private static final int ACCESSIBILITY_RETRY_COUNT = 20;
    private static final long ACCESSIBILITY_RETRY_DELAY_MS = 250L;

    private enum LaunchAction {
        EDIT,
        RUN
    }

    private final Handler handler = new Handler(Looper.getMainLooper());

    private RadioGroup modeGroup;
    private TextView modeHint;
    private TextView permissionStatus;
    private TextView testStatus;
    private TextView scriptName;
    private TextView scriptTarget;
    private TextView scriptDetails;
    private Button startButton;
    private Button editScriptButton;
    private Button stopButton;

    private ClickScript script;
    private LaunchAction pendingAction;
    private boolean waitingForAccessibilityPermission;
    private boolean waitingForOverlayPermission;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        configureWindow();
        setContentView(R.layout.activity_main);
        applySystemBarInsets();
        bindViews();
        restoreMode();
        installListeners();
    }

    @Override
    protected void onResume() {
        super.onResume();
        ClickSessionController.getInstance().setStateListener(this::refreshState);
        refreshState();
        resumePendingLaunch();
    }

    @Override
    protected void onPause() {
        ClickSessionController.getInstance().setStateListener(null);
        super.onPause();
    }

    @Override
    protected void onDestroy() {
        handler.removeCallbacksAndMessages(null);
        super.onDestroy();
    }

    @Override
    public void onRequestPermissionsResult(
            int requestCode,
            String[] permissions,
            int[] grantResults
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode != REQUEST_NOTIFICATIONS) {
            return;
        }
        AppPreferences.markNotificationsAsked(this);
        if (grantResults.length == 0
                || grantResults[0] != PackageManager.PERMISSION_GRANTED) {
            Toast.makeText(
                    this,
                    R.string.notification_denied_hint,
                    Toast.LENGTH_LONG
            ).show();
        }
        continuePendingLaunch();
    }

    private void configureWindow() {
        Window window = getWindow();
        window.setStatusBarColor(android.graphics.Color.TRANSPARENT);
        window.setNavigationBarColor(getColor(R.color.surface_soft));
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            window.setStatusBarContrastEnforced(false);
            window.setNavigationBarContrastEnforced(false);
        }
        int systemUiFlags = View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            systemUiFlags |= View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
        }
        window.getDecorView().setSystemUiVisibility(systemUiFlags);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            window.setDecorFitsSystemWindows(false);
        }
    }

    private void applySystemBarInsets() {
        View root = findViewById(R.id.rootContainer);
        root.setOnApplyWindowInsetsListener((view, insets) -> {
            int top;
            int bottom;
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                android.graphics.Insets bars =
                        insets.getInsets(WindowInsets.Type.systemBars());
                top = bars.top;
                bottom = bars.bottom;
            } else {
                top = insets.getSystemWindowInsetTop();
                bottom = insets.getSystemWindowInsetBottom();
            }
            view.setPadding(0, top, 0, bottom);
            return insets;
        });
        root.requestApplyInsets();
    }

    private void bindViews() {
        modeGroup = findViewById(R.id.modeGroup);
        modeHint = findViewById(R.id.modeHint);
        permissionStatus = findViewById(R.id.permissionStatus);
        testStatus = findViewById(R.id.testStatus);
        scriptName = findViewById(R.id.scriptName);
        scriptTarget = findViewById(R.id.scriptTarget);
        scriptDetails = findViewById(R.id.scriptDetails);
        startButton = findViewById(R.id.startButton);
        editScriptButton = findViewById(R.id.editScriptButton);
        stopButton = findViewById(R.id.stopButton);
    }

    private void restoreMode() {
        if (AppPreferences.getOverlayMode(this) == OverlayMode.APPLICATION) {
            modeGroup.check(R.id.modeApplication);
        } else {
            modeGroup.check(R.id.modeAccessibility);
        }
    }

    private void installListeners() {
        modeGroup.setOnCheckedChangeListener((group, checkedId) -> {
            pendingAction = null;
            waitingForAccessibilityPermission = false;
            waitingForOverlayPermission = false;
            OverlayMode mode = checkedId == R.id.modeApplication
                    ? OverlayMode.APPLICATION
                    : OverlayMode.ACCESSIBILITY;
            AppPreferences.setOverlayMode(this, mode);
            refreshState();
        });

        startButton.setOnClickListener(view -> {
            if (script == null) {
                requestLaunch(LaunchAction.EDIT);
            } else {
                requestLaunch(LaunchAction.RUN);
            }
        });
        editScriptButton.setOnClickListener(view -> requestLaunch(LaunchAction.EDIT));
        stopButton.setOnClickListener(view -> stopActiveSession());
        findViewById(R.id.helpButton).setOnClickListener(view -> showModeHelp());
    }

    private OverlayMode selectedMode() {
        return modeGroup.getCheckedRadioButtonId() == R.id.modeApplication
                ? OverlayMode.APPLICATION
                : OverlayMode.ACCESSIBILITY;
    }

    private void requestLaunch(LaunchAction action) {
        if (hasActiveSession()) {
            Toast.makeText(this, R.string.close_existing_session_first, Toast.LENGTH_SHORT).show();
            refreshState();
            return;
        }
        pendingAction = action;
        waitingForAccessibilityPermission = false;
        waitingForOverlayPermission = false;
        continuePendingLaunch();
    }

    private void continuePendingLaunch() {
        if (pendingAction == null) {
            return;
        }
        if (!PermissionUtils.isAccessibilityServiceEnabled(this)) {
            waitingForAccessibilityPermission = true;
            Toast.makeText(
                    this,
                    R.string.accessibility_settings_hint,
                    Toast.LENGTH_LONG
            ).show();
            openAccessibilitySettings();
            return;
        }
        waitingForAccessibilityPermission = false;

        if (selectedMode() == OverlayMode.APPLICATION
                && !PermissionUtils.canDrawOverlays(this)) {
            waitingForOverlayPermission = true;
            Toast.makeText(
                    this,
                    R.string.overlay_settings_hint,
                    Toast.LENGTH_LONG
            ).show();
            openOverlaySettings();
            return;
        }
        waitingForOverlayPermission = false;

        if (selectedMode() == OverlayMode.APPLICATION) {
            requestNotificationIfNeededThenLaunch();
        } else {
            launchAccessibilitySession(pendingAction, 0);
        }
    }

    private void resumePendingLaunch() {
        if (pendingAction == null) {
            return;
        }
        boolean accessibilityReady = PermissionUtils.isAccessibilityServiceEnabled(this);
        boolean overlayReady = selectedMode() != OverlayMode.APPLICATION
                || PermissionUtils.canDrawOverlays(this);

        if (waitingForAccessibilityPermission) {
            if (!accessibilityReady) {
                return;
            }
            waitingForAccessibilityPermission = false;
        }
        if (waitingForOverlayPermission) {
            if (!overlayReady) {
                return;
            }
            waitingForOverlayPermission = false;
        }
        if (accessibilityReady && overlayReady) {
            continuePendingLaunch();
        }
    }

    private void requestNotificationIfNeededThenLaunch() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU
                || PermissionUtils.hasNotificationPermission(this)
                || AppPreferences.hasAskedForNotifications(this)) {
            launchApplicationSession();
            return;
        }

        AppPreferences.markNotificationsAsked(this);
        requestPermissions(
                new String[]{Manifest.permission.POST_NOTIFICATIONS},
                REQUEST_NOTIFICATIONS
        );
    }

    private void launchAccessibilitySession(LaunchAction action, int attempt) {
        if (pendingAction != action) {
            return;
        }
        ClickAccessibilityService service = ClickAccessibilityService.getInstance();
        if (service == null) {
            if (attempt < ACCESSIBILITY_RETRY_COUNT) {
                handler.postDelayed(
                        () -> launchAccessibilitySession(action, attempt + 1),
                        ACCESSIBILITY_RETRY_DELAY_MS
                );
            } else {
                Toast.makeText(this, R.string.accessibility_connecting, Toast.LENGTH_LONG).show();
                pendingAction = null;
            }
            return;
        }

        ClickScript currentScript = ScriptStore.load(this);
        boolean started = action == LaunchAction.EDIT
                ? service.showEditSession(currentScript)
                : currentScript != null && service.showRunSession(currentScript);
        finishLaunch(started);
    }

    private void launchApplicationSession() {
        String action = pendingAction == LaunchAction.EDIT
                ? OverlayService.ACTION_START_EDIT
                : OverlayService.ACTION_START_RUN;
        Intent intent = new Intent(this, OverlayService.class).setAction(action);
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                startForegroundService(intent);
            } else {
                startService(intent);
            }
            finishLaunch(true);
        } catch (RuntimeException error) {
            finishLaunch(false);
        }
    }

    private void finishLaunch(boolean started) {
        if (!started) {
            pendingAction = null;
            Toast.makeText(this, R.string.start_unavailable, Toast.LENGTH_LONG).show();
            refreshState();
            return;
        }
        pendingAction = null;
        Toast.makeText(this, R.string.session_started, Toast.LENGTH_SHORT).show();
        handler.postDelayed(() -> {
            if (!isFinishing()) {
                moveTaskToBack(true);
            }
        }, 300L);
    }

    private void stopActiveSession() {
        ClickSessionController controller = ClickSessionController.getInstance();
        if (controller.isActive()) {
            controller.stopSession();
        }
        if (OverlayService.isRunning()) {
            Intent intent = new Intent(this, OverlayService.class)
                    .setAction(OverlayService.ACTION_EXIT);
            startService(intent);
        }
        Toast.makeText(this, R.string.session_stopped, Toast.LENGTH_SHORT).show();
        handler.postDelayed(this::refreshState, 250L);
    }

    private boolean hasActiveSession() {
        return ClickSessionController.getInstance().isActive() || OverlayService.isRunning();
    }

    private void refreshState() {
        script = ScriptStore.load(this);
        refreshScriptCard();
        refreshPermissions();
        refreshSessionState();
    }

    private void refreshScriptCard() {
        if (script == null) {
            scriptName.setText(R.string.script_empty_title);
            scriptTarget.setText(R.string.script_empty_hint);
            scriptDetails.setText(R.string.script_empty_details);
            startButton.setText(R.string.create_script_action);
            editScriptButton.setVisibility(View.GONE);
            return;
        }
        scriptName.setText(script.getName());
        scriptTarget.setText(getString(R.string.script_target_format, script.getTargetPackage()));
        scriptDetails.setText(getString(
                R.string.script_details_format,
                script.getIntervalMs(),
                script.getX(),
                script.getY(),
                script.getReferenceWidth(),
                script.getReferenceHeight()
        ));
        startButton.setText(R.string.run_script_action);
        editScriptButton.setVisibility(View.VISIBLE);
    }

    private void refreshPermissions() {
        boolean accessibilityEnabled =
                PermissionUtils.isAccessibilityServiceEnabled(this);
        boolean accessibilityConnected =
                ClickAccessibilityService.getInstance() != null;
        String accessibilityLine = accessibilityEnabled
                ? (accessibilityConnected
                ? getString(R.string.status_accessibility_on)
                : getString(R.string.status_accessibility_enabled_not_connected))
                : getString(R.string.status_accessibility_off);

        if (selectedMode() == OverlayMode.ACCESSIBILITY) {
            permissionStatus.setText(accessibilityLine);
            modeHint.setText(R.string.mode_accessibility_short);
        } else {
            String overlayLine = PermissionUtils.canDrawOverlays(this)
                    ? getString(R.string.status_overlay_on)
                    : getString(R.string.status_overlay_off);
            String notificationLine;
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
                notificationLine = getString(R.string.status_notification_not_needed);
            } else {
                notificationLine = PermissionUtils.hasNotificationPermission(this)
                        ? getString(R.string.status_notification_on)
                        : getString(R.string.status_notification_off);
            }
            permissionStatus.setText(getString(
                    R.string.permission_lines,
                    accessibilityLine,
                    overlayLine,
                    notificationLine
            ));
            modeHint.setText(R.string.mode_application_short);
        }
    }

    private void refreshSessionState() {
        boolean active = hasActiveSession();
        ClickSessionController controller = ClickSessionController.getInstance();
        if (active) {
            ClickSessionController.State state = controller.getState();
            testStatus.setText(state == null
                    ? getString(R.string.status_service_active)
                    : sessionStateText(state));
        } else {
            testStatus.setText(R.string.status_idle);
        }

        startButton.setVisibility(active ? View.GONE : View.VISIBLE);
        editScriptButton.setVisibility(active || script == null ? View.GONE : View.VISIBLE);
        stopButton.setVisibility(active ? View.VISIBLE : View.GONE);
        setModeSelectionEnabled(!active);
    }

    private String sessionStateText(ClickSessionController.State state) {
        switch (state) {
            case EDIT_BINDING:
            case EDITING:
            case EDIT_BROWSING:
                return getString(R.string.status_session_editing);
            case READY:
                return getString(R.string.status_session_ready);
            case COUNTDOWN:
            case COUNTDOWN_PAUSED:
                return getString(R.string.status_session_countdown);
            case RUNNING:
                return getString(R.string.status_session_running);
            case STOPPED:
                return getString(R.string.status_session_stopped);
            default:
                return getString(R.string.status_service_active);
        }
    }

    private void setModeSelectionEnabled(boolean enabled) {
        for (int index = 0; index < modeGroup.getChildCount(); index++) {
            View child = modeGroup.getChildAt(index);
            child.setEnabled(enabled);
            if (child instanceof RadioButton) {
                ((RadioButton) child).setAlpha(enabled ? 1f : 0.55f);
            }
        }
    }

    private void openAccessibilitySettings() {
        try {
            startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS));
        } catch (RuntimeException error) {
            startActivity(new Intent(Settings.ACTION_SETTINGS));
        }
    }

    private void openOverlaySettings() {
        try {
            Intent intent = new Intent(
                    Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                    Uri.parse("package:" + getPackageName())
            );
            startActivity(intent);
        } catch (RuntimeException error) {
            startActivity(new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION));
        }
    }

    private void showModeHelp() {
        new AlertDialog.Builder(this)
                .setTitle(R.string.help_title)
                .setMessage(R.string.help_body)
                .setPositiveButton(R.string.ok, null)
                .show();
    }
}
