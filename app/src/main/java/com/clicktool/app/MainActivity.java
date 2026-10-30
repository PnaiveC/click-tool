package com.clicktool.app;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.drawable.Drawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.text.InputType;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowInsets;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import com.clicktool.app.service.ClickAccessibilityService;
import com.clicktool.app.service.OverlayService;
import com.clicktool.app.session.ClickSessionController;
import com.clicktool.app.overlay.OverlayGeometry;

import org.json.JSONException;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

public final class MainActivity extends Activity {
    private static final int REQUEST_NOTIFICATIONS = 2201;
    private static final int REQUEST_IMPORT_JSON = 2202;
    private static final int REQUEST_EXPORT_JSON = 2203;
    private static final int ACCESSIBILITY_RETRY_COUNT = 20;
    private static final long ACCESSIBILITY_RETRY_DELAY_MS = 250L;

    private enum LaunchAction {
        EDIT,
        RUN
    }

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final List<ClickScript> scripts = new ArrayList<>();

    private RadioGroup modeGroup;
    private TextView modeHint;
    private TextView permissionStatus;
    private TextView scriptCount;
    private LinearLayout scriptList;
    private LinearLayout emptyState;
    private View sessionCard;
    private TextView sessionScriptName;
    private TextView sessionStatus;
    private Button newScriptButton;
    private Button stopButton;

    private String pendingScriptId;
    private String pendingExportScriptId;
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
        showHelpIfFirstLaunch();
    }

    @Override
    protected void onResume() {
        super.onResume();
        ClickSessionController controller = ClickSessionController.getInstance();
        controller.onHostPermissionsChanged();
        controller.setStateListener(this::refreshState);
        controller.onHostActivityOpened();
        refreshState();
        resumePendingLaunch();
    }

    @Override
    protected void onPause() {
        ClickSessionController.getInstance().setStateListener(null);
        super.onPause();
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        refreshState();
    }

    @Override
    protected void onDestroy() {
        handler.removeCallbacksAndMessages(null);
        if (isFinishing()) {
            ClickSessionController.getInstance().stopSession();
        }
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

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (resultCode != RESULT_OK || data == null || data.getData() == null) {
            pendingExportScriptId = null;
            return;
        }
        if (requestCode == REQUEST_IMPORT_JSON) {
            importScripts(data.getData());
        } else if (requestCode == REQUEST_EXPORT_JSON) {
            exportScript(data.getData());
        }
    }

    private void configureWindow() {
        Window window = getWindow();
        window.setStatusBarColor(Color.TRANSPARENT);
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
        scriptCount = findViewById(R.id.scriptCount);
        scriptList = findViewById(R.id.scriptList);
        emptyState = findViewById(R.id.emptyState);
        sessionCard = findViewById(R.id.sessionCard);
        sessionScriptName = findViewById(R.id.sessionScriptName);
        sessionStatus = findViewById(R.id.sessionStatus);
        newScriptButton = findViewById(R.id.newScriptButton);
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
            pendingScriptId = null;
            waitingForAccessibilityPermission = false;
            waitingForOverlayPermission = false;
            OverlayMode mode = checkedId == R.id.modeApplication
                    ? OverlayMode.APPLICATION
                    : OverlayMode.ACCESSIBILITY;
            AppPreferences.setOverlayMode(this, mode);
            refreshPermissions();
        });

        newScriptButton.setOnClickListener(view -> requestLaunch(LaunchAction.EDIT, null));
        findViewById(R.id.importButton).setOnClickListener(view -> openImportPicker());
        stopButton.setOnClickListener(view -> stopActiveSession());
        findViewById(R.id.helpButton).setOnClickListener(view -> showModeHelp());
    }

    private OverlayMode selectedMode() {
        return modeGroup.getCheckedRadioButtonId() == R.id.modeApplication
                ? OverlayMode.APPLICATION
                : OverlayMode.ACCESSIBILITY;
    }

    private void requestLaunch(LaunchAction action, String scriptId) {
        if (hasActiveSession()) {
            Toast.makeText(this, R.string.close_existing_session_first, Toast.LENGTH_SHORT).show();
            refreshState();
            return;
        }
        if (action == LaunchAction.RUN
                && (scriptId == null || ScriptStore.findById(this, scriptId) == null)) {
            Toast.makeText(this, R.string.start_unavailable, Toast.LENGTH_LONG).show();
            return;
        }
        pendingAction = action;
        pendingScriptId = scriptId;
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
                clearPendingLaunch();
            }
            return;
        }

        ClickScript selected = pendingScriptId == null
                ? null
                : ScriptStore.findById(this, pendingScriptId);
        boolean missingEditTarget = action == LaunchAction.EDIT
                && pendingScriptId != null
                && selected == null;
        boolean started = !missingEditTarget
                && (action == LaunchAction.EDIT
                ? service.showEditSession(selected)
                : selected != null && service.showRunSession(selected));
        finishLaunch(started);
    }

    private void launchApplicationSession() {
        String action = pendingAction == LaunchAction.EDIT
                ? OverlayService.ACTION_START_EDIT
                : OverlayService.ACTION_START_RUN;
        Intent intent = new Intent(this, OverlayService.class).setAction(action);
        if (pendingScriptId != null) {
            intent.putExtra(OverlayService.EXTRA_SCRIPT_ID, pendingScriptId);
        }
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
            clearPendingLaunch();
            Toast.makeText(this, R.string.start_unavailable, Toast.LENGTH_LONG).show();
            refreshState();
            return;
        }
        ClickScript launchScript = pendingAction == LaunchAction.RUN
                && pendingScriptId != null
                ? ScriptStore.findById(this, pendingScriptId)
                : null;
        String targetPackage = launchScript == null
                ? null
                : launchScript.getTargetPackage();
        clearPendingLaunch();
        Toast.makeText(this, R.string.session_started, Toast.LENGTH_SHORT).show();
        handler.postDelayed(() -> {
            if (!isFinishing()) {
                if (targetPackage == null || !openTargetApplication(targetPackage)) {
                    moveTaskToBack(true);
                }
            }
        }, 300L);
    }

    private boolean openTargetApplication(String packageName) {
        Intent launchIntent = getPackageManager().getLaunchIntentForPackage(packageName);
        if (launchIntent == null) {
            Toast.makeText(this, R.string.target_launch_failed, Toast.LENGTH_LONG).show();
            return false;
        }
        launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK
                | Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED);
        try {
            startActivity(launchIntent);
            return true;
        } catch (RuntimeException error) {
            Toast.makeText(this, R.string.target_launch_failed, Toast.LENGTH_LONG).show();
            return false;
        }
    }

    private void clearPendingLaunch() {
        pendingAction = null;
        pendingScriptId = null;
        waitingForAccessibilityPermission = false;
        waitingForOverlayPermission = false;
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
        ScriptStore.ensureInitialized(this);
        scripts.clear();
        scripts.addAll(ScriptStore.loadAll(this));
        refreshScriptList();
        refreshPermissions();
        refreshSessionState();
    }

    private void refreshScriptList() {
        scriptList.removeAllViews();
        scriptCount.setText(getString(R.string.script_count_format, scripts.size()));
        emptyState.setVisibility(scripts.isEmpty() ? View.VISIBLE : View.GONE);

        Set<String> targetPackages = new LinkedHashSet<>();
        for (ClickScript script : scripts) {
            if (script.hasTargetPackage()) {
                targetPackages.add(script.getTargetPackage());
            }
        }
        Map<String, String> labels = AppInfoResolver.resolveLabels(this, targetPackages);
        Map<String, String> displayTargets = TargetDisplayFormatter.format(
                targetPackages,
                labels
        );

        ClickSessionController controller = ClickSessionController.getInstance();
        boolean active = hasActiveSession();
        for (ClickScript script : scripts) {
            View item = getLayoutInflater().inflate(R.layout.item_script, scriptList, false);
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
            );
            params.bottomMargin = OverlayGeometry.dp(this, 10);
            item.setLayoutParams(params);

            TextView name = item.findViewById(R.id.itemScriptName);
            TextView target = item.findViewById(R.id.itemTarget);
            TextView details = item.findViewById(R.id.itemDetails);
            TextView status = item.findViewById(R.id.itemStatus);
            ImageView icon = item.findViewById(R.id.targetIcon);
            Button edit = item.findViewById(R.id.itemEditButton);
            Button run = item.findViewById(R.id.itemRunButton);
            Button more = item.findViewById(R.id.itemMoreButton);

            name.setText(script.getName());
            if (script.hasTargetPackage()) {
                String display = displayTargets.get(script.getTargetPackage());
                target.setText(getString(R.string.script_target_format, display));
                Drawable drawable = AppInfoResolver.resolveIcon(
                        this,
                        script.getTargetPackage()
                );
                icon.setImageDrawable(drawable);
            } else {
                target.setText(R.string.uncalibrated_target);
                icon.setImageResource(R.drawable.ic_launcher);
            }
            details.setText(scriptDetailsText(script));

            boolean ownsActiveSession = controller.isActive()
                    && script.getId().equals(controller.getActiveScriptId());
            if (ownsActiveSession) {
                status.setText(sessionStateText(controller.getState()));
            } else if (!script.isComplete()) {
                status.setText(R.string.script_status_uncalibrated);
            } else {
                status.setText(R.string.script_status_idle);
            }

            boolean canLaunch = !active && script.isComplete();
            setButtonEnabled(run, canLaunch);
            setButtonEnabled(edit, !active);
            if (!script.isComplete()) {
                run.setText(R.string.run_script_action);
            }
            edit.setOnClickListener(view -> requestLaunch(
                    LaunchAction.EDIT,
                    script.getId()
            ));
            run.setOnClickListener(view -> requestLaunch(
                    LaunchAction.RUN,
                    script.getId()
            ));
            more.setOnClickListener(view -> showScriptActions(script));
            scriptList.addView(item);
        }
    }

    private void setButtonEnabled(Button button, boolean enabled) {
        button.setEnabled(enabled);
        button.setAlpha(enabled ? 1f : 0.45f);
    }

    private void refreshSessionState() {
        boolean active = hasActiveSession();
        sessionCard.setVisibility(active ? View.VISIBLE : View.GONE);
        newScriptButton.setEnabled(!active);
        newScriptButton.setAlpha(active ? 0.45f : 1f);
        if (active) {
            ClickSessionController controller = ClickSessionController.getInstance();
            String name = controller.getActiveScriptName();
            sessionScriptName.setText(name == null
                    ? getString(R.string.active_session_unknown)
                    : name);
            sessionStatus.setText(controller.getState() == null
                    ? getString(R.string.status_service_active)
                    : sessionStateText(controller.getState()));
        }
        setModeSelectionEnabled(!active);
    }

    private String markerSizeDescription(MarkerSize markerSize) {
        switch (markerSize) {
            case SMALL:
                return getString(R.string.marker_size_small);
            case LARGE:
                return getString(R.string.marker_size_large);
            default:
                return getString(R.string.marker_size_medium);
        }
    }

    private String scriptDetailsText(ClickScript script) {
        int loopCount = script.getLoopPointCount();
        int alwaysCount = script.getAlwaysPointCount();
        if (loopCount > 0 && alwaysCount > 0) {
            return getString(
                    R.string.script_details_mixed_format,
                    script.getPointCount(),
                    script.getLoopIntervalMs(),
                    alwaysCount,
                    markerSizeDescription(script.getMarkerSize())
            );
        }
        if (loopCount == 0 && alwaysCount > 0) {
            return getString(
                    R.string.script_details_always_format,
                    script.getPointCount(),
                    markerSizeDescription(script.getMarkerSize())
            );
        }
        return getString(
                R.string.script_details_format,
                script.getPointCount(),
                script.getLoopIntervalMs(),
                markerSizeDescription(script.getMarkerSize())
        );
    }

    private String sessionStateText(ClickSessionController.State state) {
        if (state == null) {
            return getString(R.string.status_service_active);
        }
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

    private void setModeSelectionEnabled(boolean enabled) {
        for (int index = 0; index < modeGroup.getChildCount(); index++) {
            View child = modeGroup.getChildAt(index);
            child.setEnabled(enabled);
            if (child instanceof RadioButton) {
                ((RadioButton) child).setAlpha(enabled ? 1f : 0.55f);
            }
        }
    }

    private void showScriptActions(ClickScript script) {
        String[] actions = getResources().getStringArray(R.array.script_actions);
        new AlertDialog.Builder(this)
                .setTitle(R.string.more_actions_title)
                .setItems(actions, (dialog, which) -> {
                    switch (which) {
                        case 0:
                            requestLaunch(LaunchAction.EDIT, script.getId());
                            break;
                        case 1:
                            duplicateScript(script);
                            break;
                        case 2:
                            showRenameDialog(script);
                            break;
                        case 3:
                            openExportPicker(script);
                            break;
                        case 4:
                            confirmDelete(script);
                            break;
                        default:
                            break;
                    }
                })
                .show();
    }

    private void duplicateScript(ClickScript script) {
        String duplicateName = getString(R.string.copy_name_format, script.getName());
        if (duplicateName.length() > ClickScript.MAX_NAME_LENGTH) {
            duplicateName = duplicateName.substring(0, ClickScript.MAX_NAME_LENGTH);
        }
        if (!ScriptStore.save(this, script.duplicate(duplicateName))) {
            Toast.makeText(this, R.string.script_save_failed, Toast.LENGTH_SHORT).show();
            return;
        }
        Toast.makeText(this, R.string.script_duplicated, Toast.LENGTH_SHORT).show();
        refreshState();
    }

    private void showRenameDialog(ClickScript script) {
        EditText input = new EditText(this);
        input.setSingleLine(true);
        input.setInputType(InputType.TYPE_CLASS_TEXT);
        input.setHint(R.string.rename_script_hint);
        input.setText(script.getName());
        input.selectAll();
        int padding = OverlayGeometry.dp(this, 20);
        input.setPadding(padding, padding / 2, padding, padding / 2);

        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle(R.string.rename_script_title)
                .setView(input)
                .setNegativeButton(R.string.cancel_action, null)
                .setPositiveButton(R.string.save_action, null)
                .create();
        dialog.setOnShowListener(ignored ->
                dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(view -> {
                    String name = input.getText().toString().trim();
                    if (name.isEmpty()) {
                        input.setError(getString(R.string.rename_empty_error));
                        return;
                    }
                    if (name.length() > ClickScript.MAX_NAME_LENGTH) {
                        input.setError(getString(R.string.rename_too_long_error));
                        return;
                    }
                    ClickScript renamed = script.copy();
                    renamed.setName(name);
                    if (!ScriptStore.save(this, renamed)) {
                        Toast.makeText(
                                this,
                                R.string.script_save_failed,
                                Toast.LENGTH_SHORT
                        ).show();
                        return;
                    }
                    dialog.dismiss();
                    Toast.makeText(this, R.string.script_renamed, Toast.LENGTH_SHORT).show();
                    refreshState();
                })
        );
        dialog.show();
    }

    private void confirmDelete(ClickScript script) {
        ClickSessionController controller = ClickSessionController.getInstance();
        boolean activeScript = controller.isActive()
                && script.getId().equals(controller.getActiveScriptId());
        String message = getString(
                activeScript
                        ? R.string.delete_active_script_message
                        : R.string.delete_script_message,
                script.getName()
        );
        new AlertDialog.Builder(this)
                .setTitle(R.string.delete_script_title)
                .setMessage(message)
                .setNegativeButton(R.string.cancel_action, null)
                .setPositiveButton(R.string.delete_action, (dialog, which) -> {
                    if (activeScript) {
                        stopActiveSession();
                    }
                    if (ScriptStore.delete(this, script.getId())) {
                        Toast.makeText(this, R.string.script_deleted, Toast.LENGTH_SHORT).show();
                    } else {
                        Toast.makeText(
                                this,
                                R.string.script_save_failed,
                                Toast.LENGTH_SHORT
                        ).show();
                    }
                    refreshState();
                })
                .show();
    }

    private void openImportPicker() {
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT)
                .addCategory(Intent.CATEGORY_OPENABLE)
                .setType("*/*")
                .putExtra(Intent.EXTRA_MIME_TYPES, new String[]{
                        "application/json",
                        "text/json",
                        "text/plain"
                });
        try {
            startActivityForResult(intent, REQUEST_IMPORT_JSON);
        } catch (ActivityNotFoundException error) {
            Toast.makeText(this, R.string.import_failed, Toast.LENGTH_LONG).show();
        }
    }

    private void importScripts(Uri uri) {
        try {
            String raw = readUtf8(uri);
            List<ClickScript> imported = ScriptJsonCodec.decode(
                    raw,
                    getResources().getDisplayMetrics().densityDpi
            );
            List<ClickScript> prepared = ScriptJsonCodec.prepareForImport(
                    imported,
                    ScriptStore.ids(scripts)
            );
            if (scripts.size() + prepared.size() > ScriptJsonCodec.MAX_SCRIPTS) {
                Toast.makeText(this, R.string.import_limit_reached, Toast.LENGTH_LONG).show();
                return;
            }
            List<ClickScript> merged = new ArrayList<>(scripts);
            merged.addAll(prepared);
            if (!ScriptStore.saveAll(this, merged)) {
                throw new IOException("Unable to save imported scripts");
            }
            Toast.makeText(
                    this,
                    getString(R.string.import_success_format, prepared.size()),
                    Toast.LENGTH_SHORT
            ).show();
            refreshState();
        } catch (Exception error) {
            Toast.makeText(this, R.string.import_failed, Toast.LENGTH_LONG).show();
        }
    }

    private void openExportPicker(ClickScript script) {
        pendingExportScriptId = script.getId();
        String safeName = script.getName()
                .replaceAll("[\\\\/:*?\"<>|]", "_")
                .trim();
        if (safeName.isEmpty()) {
            safeName = "click-script";
        }
        Intent intent = new Intent(Intent.ACTION_CREATE_DOCUMENT)
                .addCategory(Intent.CATEGORY_OPENABLE)
                .setType("application/json")
                .putExtra(
                        Intent.EXTRA_TITLE,
                        getString(R.string.json_file_name_format, safeName)
                );
        try {
            startActivityForResult(intent, REQUEST_EXPORT_JSON);
        } catch (ActivityNotFoundException error) {
            pendingExportScriptId = null;
            Toast.makeText(this, R.string.export_failed, Toast.LENGTH_LONG).show();
        }
    }

    private void exportScript(Uri uri) {
        ClickScript script = ScriptStore.findById(this, pendingExportScriptId);
        pendingExportScriptId = null;
        if (script == null) {
            Toast.makeText(this, R.string.export_failed, Toast.LENGTH_LONG).show();
            return;
        }
        try {
            String json = ScriptJsonCodec.encode(script);
            try (OutputStream output = getContentResolver().openOutputStream(uri)) {
                if (output == null) {
                    throw new IOException("Unable to open output");
                }
                output.write(json.getBytes(StandardCharsets.UTF_8));
                output.flush();
            }
            Toast.makeText(this, R.string.export_success, Toast.LENGTH_SHORT).show();
        } catch (IOException | JSONException error) {
            Toast.makeText(this, R.string.export_failed, Toast.LENGTH_LONG).show();
        }
    }

    private String readUtf8(Uri uri) throws IOException {
        try (InputStream input = getContentResolver().openInputStream(uri)) {
            if (input == null) {
                throw new IOException("Unable to open input");
            }
            ByteArrayOutputStream output = new ByteArrayOutputStream();
            byte[] buffer = new byte[8192];
            int total = 0;
            int read;
            while ((read = input.read(buffer)) != -1) {
                total += read;
                if (total > ScriptJsonCodec.MAX_FILE_BYTES) {
                    throw new IOException("File too large");
                }
                output.write(buffer, 0, read);
            }
            return output.toString(StandardCharsets.UTF_8.name());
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

    private void showHelpIfFirstLaunch() {
        if (AppPreferences.hasShownHelp(this)) {
            return;
        }
        AppPreferences.markHelpShown(this);
        findViewById(R.id.helpButton).post(this::showModeHelp);
    }

    private void showModeHelp() {
        ScrollView scrollView = new ScrollView(this);
        TextView content = new TextView(this);
        int padding = OverlayGeometry.dp(this, 20);
        content.setPadding(padding, padding / 2, padding, 0);
        content.setText(R.string.help_body);
        content.setTextSize(15);
        content.setLineSpacing(OverlayGeometry.dp(this, 2), 1f);
        scrollView.addView(content);
        new AlertDialog.Builder(this)
                .setTitle(R.string.help_title)
                .setView(scrollView)
                .setPositiveButton(R.string.ok, null)
                .show();
    }
}
