package com.clicktool.app.service;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.os.Build;
import android.os.IBinder;
import android.provider.Settings;
import android.widget.Toast;

import com.clicktool.app.ClickScript;
import com.clicktool.app.MainActivity;
import com.clicktool.app.OverlayMode;
import com.clicktool.app.R;
import com.clicktool.app.ScriptStore;
import com.clicktool.app.session.ClickSessionController;

public final class OverlayService extends Service implements ClickSessionController.Host {
    public static final String ACTION_START_EDIT =
            "com.clicktool.app.action.START_EDIT";
    public static final String ACTION_START_RUN =
            "com.clicktool.app.action.START_RUN";
    public static final String ACTION_EXIT =
            "com.clicktool.app.action.EXIT_SESSION";
    private static final String ACTION_PAUSE = "com.clicktool.app.action.PAUSE_RUNNING";
    private static final String ACTION_RESUME = "com.clicktool.app.action.RESUME_RUNNING";
    public static final String EXTRA_SCRIPT_ID =
            "com.clicktool.app.extra.SCRIPT_ID";

    private static final String NOTIFICATION_CHANNEL_ID = "overlay_foreground";
    private static final int NOTIFICATION_ID = 4101;

    private static volatile boolean running;
    private ClickSessionController.State lastNotificationState;

    public static boolean isRunning() {
        return running;
    }

    @Override
    public void onCreate() {
        super.onCreate();
        running = false;
        createNotificationChannel();
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        String action = intent == null ? null : intent.getAction();
        if (ACTION_EXIT.equals(action)) {
            ClickSessionController.getInstance().stopForHost(this);
            if (!ClickSessionController.getInstance().isHostedBy(this)) {
                stopSession();
            }
            return START_NOT_STICKY;
        }

        if (ACTION_PAUSE.equals(action) || ACTION_RESUME.equals(action)) {
            ClickSessionController controller = ClickSessionController.getInstance();
            if (controller.isHostedBy(this)) {
                controller.setRunningFromNotification(ACTION_RESUME.equals(action));
            } else {
                stopSelf(startId);
            }
            return START_NOT_STICKY;
        }

        if (!Settings.canDrawOverlays(this)) {
            Toast.makeText(
                    this,
                    R.string.overlay_permission_denied,
                    Toast.LENGTH_LONG
            ).show();
            stopSelf();
            return START_NOT_STICKY;
        }

        startAsForeground();
        ClickSessionController controller = ClickSessionController.getInstance();
        if (!controller.isActive()) {
            String scriptId = intent == null ? null : intent.getStringExtra(EXTRA_SCRIPT_ID);
            ClickScript script = ScriptStore.findById(this, scriptId);
            boolean started = ACTION_START_EDIT.equals(action)
                    ? controller.startEditing(this, script)
                    : script != null && controller.startRunning(this, script);
            if (!started) {
                Toast.makeText(this, R.string.start_unavailable, Toast.LENGTH_LONG).show();
                stopSession();
                return START_NOT_STICKY;
            }
        }
        running = true;
        return START_NOT_STICKY;
    }

    @Override
    public void onTaskRemoved(Intent rootIntent) {
        stopForHostIfOwned();
        stopSession();
        super.onTaskRemoved(rootIntent);
    }

    @Override
    public void onDestroy() {
        stopForHostIfOwned();
        running = false;
        stopForeground(STOP_FOREGROUND_REMOVE);
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    @Override
    public Context getOverlayContext() {
        return this;
    }

    @Override
    public OverlayMode getOverlayMode() {
        return OverlayMode.APPLICATION;
    }

    @Override
    public void onSessionEnded() {
        running = false;
        stopForeground(STOP_FOREGROUND_REMOVE);
        stopSelf();
    }

    @Override
    public void onSessionStateChanged(ClickSessionController.State state) {
        if (state == lastNotificationState) {
            return;
        }
        lastNotificationState = state;
        NotificationManager manager = getSystemService(NotificationManager.class);
        if (manager != null && running) {
            manager.notify(NOTIFICATION_ID, buildNotification());
        }
    }

    private void startAsForeground() {
        Notification notification = buildNotification();
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(
                    NOTIFICATION_ID,
                    notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
            );
        } else {
            startForeground(NOTIFICATION_ID, notification);
        }
    }

    private Notification buildNotification() {
        Intent openIntent = new Intent(this, MainActivity.class);
        openIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        PendingIntent openPendingIntent = PendingIntent.getActivity(
                this,
                1,
                openIntent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE
        );

        Intent exitIntent = new Intent(this, OverlayService.class)
                .setAction(ACTION_EXIT);
        PendingIntent exitPendingIntent = PendingIntent.getService(
                this,
                2,
                exitIntent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE
        );
        Notification.Builder builder = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
                ? new Notification.Builder(this, NOTIFICATION_CHANNEL_ID)
                : new Notification.Builder(this);
        builder.setSmallIcon(R.drawable.ic_notification)
                .setContentTitle(getString(notificationTitle()))
                .setContentText(getString(notificationText()))
                .setContentIntent(openPendingIntent)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setCategory(Notification.CATEGORY_SERVICE)
                .setPriority(Notification.PRIORITY_LOW);
        ClickSessionController.State state = ClickSessionController.getInstance().getState();
        if (state == ClickSessionController.State.RUNNING) {
            builder.addAction(
                    R.drawable.ic_notification,
                    getString(R.string.notification_stop),
                    runningAction(ACTION_PAUSE)
            );
        } else if (state == ClickSessionController.State.STOPPED) {
            builder.addAction(
                    R.drawable.ic_notification,
                    getString(R.string.notification_continue),
                    runningAction(ACTION_RESUME)
            );
        }
        builder.addAction(
                        R.drawable.ic_notification,
                        getString(R.string.notification_exit),
                        exitPendingIntent
                );
        return builder.build();
    }

    private PendingIntent runningAction(String action) {
        return PendingIntent.getService(
                this,
                3,
                new Intent(this, OverlayService.class).setAction(action),
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE
        );
    }

    private int notificationTitle() {
        ClickSessionController.State state = ClickSessionController.getInstance().getState();
        if (state == ClickSessionController.State.RUNNING) {
            return R.string.notification_title_running;
        }
        if (state == ClickSessionController.State.STOPPED) {
            return R.string.notification_title_stopped;
        }
        return R.string.notification_title;
    }

    private int notificationText() {
        ClickSessionController.State state = ClickSessionController.getInstance().getState();
        if (state == ClickSessionController.State.RUNNING) {
            return R.string.notification_text_running;
        }
        if (state == ClickSessionController.State.STOPPED) {
            return R.string.notification_text_stopped;
        }
        return R.string.notification_text;
    }

    private void createNotificationChannel() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) {
            return;
        }
        NotificationManager manager = getSystemService(NotificationManager.class);
        if (manager == null) {
            return;
        }
        NotificationChannel channel = new NotificationChannel(
                NOTIFICATION_CHANNEL_ID,
                getString(R.string.notification_channel_name),
                NotificationManager.IMPORTANCE_LOW
        );
        channel.setDescription(getString(R.string.notification_channel_description));
        channel.setShowBadge(false);
        manager.createNotificationChannel(channel);
    }

    private void stopForHostIfOwned() {
        ClickSessionController controller = ClickSessionController.getInstance();
        if (controller.isHostedBy(this)) {
            controller.stopForHost(this);
        }
    }

    private void stopSession() {
        running = false;
        stopForeground(STOP_FOREGROUND_REMOVE);
        stopSelf();
    }
}
