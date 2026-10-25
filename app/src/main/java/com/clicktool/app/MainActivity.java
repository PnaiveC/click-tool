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
import android.view.WindowManager;
import android.widget.Button;
import android.widget.RadioGroup;
import android.widget.TextView;
import android.widget.Toast;

import com.clicktool.app.service.ClickAccessibilityService;
import com.clicktool.app.service.OverlayService;

public final class MainActivity extends Activity {
    private static final int REQUEST_NOTIFICATIONS = 2201;
    private static final int ACCESSIBILITY_RETRY_COUNT = 12;
    private static final long ACCESSIBILITY_RETRY_DELAY_MS = 250L;

    private final Handler handler = new Handler(Looper.getMainLooper());

    private RadioGroup modeGroup;
    private TextView modeHint;
    private TextView permissionStatus;
    private TextView testStatus;
    private Button startButton;
    private Button stopButton;

    private boolean startAfterPermissionGrant;
    private OverlayMode pendingMode;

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
        refreshState();
        resumePendingStart();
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
        startApplicationTestNow();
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
        startButton = findViewById(R.id.startButton);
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
            startAfterPermissionGrant = false;
            pendingMode = null;
            OverlayMode mode = checkedId == R.id.modeApplication
                    ? OverlayMode.APPLICATION
                    : OverlayMode.ACCESSIBILITY;
            AppPreferences.setOverlayMode(this, mode);
            refreshState();
        });

        startButton.setOnClickListener(view -> handleStartRequest());
        stopButton.setOnClickListener(view -> closeActiveOverlays());
        findViewById(R.id.helpButton).setOnClickListener(view -> showModeHelp());
    }

    private OverlayMode selectedMode() {
        return modeGroup.getCheckedRadioButtonId() == R.id.modeApplication
                ? OverlayMode.APPLICATION
                : OverlayMode.ACCESSIBILITY;
    }

    private void handleStartRequest() {
        OverlayMode mode = selectedMode();
        AppPreferences.setOverlayMode(this, mode);

        if (hasActiveOverlay()) {
            Toast.makeText(this, R.string.close_existing_overlay_first, Toast.LENGTH_SHORT).show();
            refreshState();
            return;
        }

        if (mode == OverlayMode.ACCESSIBILITY) {
            if (!PermissionUtils.isAccessibilityServiceEnabled(this)) {
                beginPendingStart(mode);
                Toast.makeText(
                        this,
                        R.string.accessibility_settings_hint,
                        Toast.LENGTH_LONG
                ).show();
                openAccessibilitySettings();
                return;
            }
            startAccessibilityTestWithRetry(0);
            return;
        }

        if (!PermissionUtils.canDrawOverlays(this)) {
            beginPendingStart(mode);
            Toast.makeText(
                    this,
                    R.string.overlay_settings_hint,
                    Toast.LENGTH_LONG
            ).show();
            openOverlaySettings();
            return;
        }
        requestNotificationIfNeededThenStart();
    }

    private void beginPendingStart(OverlayMode mode) {
        pendingMode = mode;
        startAfterPermissionGrant = true;
    }

    private void resumePendingStart() {
        if (!startAfterPermissionGrant) {
            return;
        }

        OverlayMode mode = pendingMode == null ? selectedMode() : pendingMode;
        boolean permissionNowGranted =
                mode == OverlayMode.ACCESSIBILITY
                        ? PermissionUtils.isAccessibilityServiceEnabled(this)
                        : PermissionUtils.canDrawOverlays(this);
        if (!permissionNowGranted) {
            return;
        }

        startAfterPermissionGrant = false;
        pendingMode = null;
        if (mode == OverlayMode.ACCESSIBILITY) {
            startAccessibilityTestWithRetry(0);
        } else {
            requestNotificationIfNeededThenStart();
        }
    }

    private void requestNotificationIfNeededThenStart() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU
                || PermissionUtils.hasNotificationPermission(this)
                || AppPreferences.hasAskedForNotifications(this)) {
            startApplicationTestNow();
            return;
        }

        AppPreferences.markNotificationsAsked(this);
        requestPermissions(
                new String[]{Manifest.permission.POST_NOTIFICATIONS},
                REQUEST_NOTIFICATIONS
        );
    }

    private void startAccessibilityTestWithRetry(int attempt) {
        ClickAccessibilityService service = ClickAccessibilityService.getInstance();
        if (service != null) {
            boolean started = service.showTestOverlay();
            refreshState();
            if (started) {
                Toast.makeText(this, R.string.service_started, Toast.LENGTH_SHORT).show();
                handler.postDelayed(() -> moveTaskToBack(true), 250L);
            } else {
                Toast.makeText(this, R.string.start_unavailable, Toast.LENGTH_LONG).show();
            }
            return;
        }

        if (attempt < ACCESSIBILITY_RETRY_COUNT) {
            handler.postDelayed(
                    () -> startAccessibilityTestWithRetry(attempt + 1),
                    ACCESSIBILITY_RETRY_DELAY_MS
            );
            return;
        }
        Toast.makeText(this, R.string.accessibility_connecting, Toast.LENGTH_LONG).show();
        refreshState();
    }

    private void startApplicationTestNow() {
        if (hasActiveOverlay()) {
            Toast.makeText(this, R.string.close_existing_overlay_first, Toast.LENGTH_SHORT).show();
            refreshState();
            return;
        }

        Intent intent = new Intent(this, OverlayService.class)
                .setAction(OverlayService.ACTION_START);
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                startForegroundService(intent);
            } else {
                startService(intent);
            }
            Toast.makeText(this, R.string.service_started, Toast.LENGTH_SHORT).show();
            handler.postDelayed(() -> moveTaskToBack(true), 350L);
        } catch (RuntimeException error) {
            Toast.makeText(this, R.string.start_unavailable, Toast.LENGTH_LONG).show();
        }
    }

    private void closeActiveOverlays() {
        ClickAccessibilityService accessibilityService =
                ClickAccessibilityService.getInstance();
        if (accessibilityService != null) {
            accessibilityService.hideTestOverlay();
        }
        if (OverlayService.isRunning()) {
            Intent intent = new Intent(this, OverlayService.class)
                    .setAction(OverlayService.ACTION_STOP);
            startService(intent);
        }
        Toast.makeText(this, R.string.overlay_closed, Toast.LENGTH_SHORT).show();
        handler.postDelayed(this::refreshState, 250L);
    }

    private boolean hasActiveOverlay() {
        ClickAccessibilityService service = ClickAccessibilityService.getInstance();
        return (service != null && service.isOverlayVisible()) || OverlayService.isRunning();
    }

    private void refreshState() {
        OverlayMode mode = selectedMode();
        if (mode == OverlayMode.ACCESSIBILITY) {
            boolean enabled = PermissionUtils.isAccessibilityServiceEnabled(this);
            boolean connected = ClickAccessibilityService.getInstance() != null;
            String accessibilityLine;
            if (enabled && connected) {
                accessibilityLine = getString(R.string.status_accessibility_on);
            } else if (enabled) {
                accessibilityLine = getString(R.string.status_accessibility_enabled_not_connected);
            } else {
                accessibilityLine = getString(R.string.status_accessibility_off);
            }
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
            permissionStatus.setText(
                    getString(R.string.permission_lines, overlayLine, notificationLine)
            );
            modeHint.setText(R.string.mode_application_short);
        }

        ClickAccessibilityService service = ClickAccessibilityService.getInstance();
        boolean accessibilityOverlayVisible =
                service != null && service.isOverlayVisible();
        boolean applicationOverlayVisible = OverlayService.isRunning();
        if (accessibilityOverlayVisible) {
            testStatus.setText(R.string.status_active_accessibility);
        } else if (applicationOverlayVisible) {
            testStatus.setText(R.string.status_active_application);
        } else {
            testStatus.setText(R.string.status_idle);
        }
        stopButton.setVisibility(hasActiveOverlay() ? View.VISIBLE : View.GONE);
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
