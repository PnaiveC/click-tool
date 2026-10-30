package com.clicktool.app;

import android.content.Context;
import android.content.SharedPreferences;

public final class AppPreferences {
    private static final String PREFERENCES_NAME = "click_tool_preferences";
    private static final String KEY_OVERLAY_MODE = "overlay_mode";
    private static final String KEY_NOTIFICATION_ASKED = "notification_asked";
    private static final String KEY_HELP_SHOWN = "help_shown";

    private AppPreferences() {
    }

    public static OverlayMode getOverlayMode(Context context) {
        String value = preferences(context).getString(
                KEY_OVERLAY_MODE,
                OverlayMode.ACCESSIBILITY.getPreferenceValue()
        );
        return OverlayMode.fromPreference(value);
    }

    public static void setOverlayMode(Context context, OverlayMode mode) {
        preferences(context).edit().putString(KEY_OVERLAY_MODE, mode.getPreferenceValue()).apply();
    }

    public static boolean hasAskedForNotifications(Context context) {
        return preferences(context).getBoolean(KEY_NOTIFICATION_ASKED, false);
    }

    public static void markNotificationsAsked(Context context) {
        preferences(context).edit().putBoolean(KEY_NOTIFICATION_ASKED, true).apply();
    }

    public static boolean hasShownHelp(Context context) {
        return preferences(context).getBoolean(KEY_HELP_SHOWN, false);
    }

    public static void markHelpShown(Context context) {
        preferences(context).edit().putBoolean(KEY_HELP_SHOWN, true).apply();
    }

    private static SharedPreferences preferences(Context context) {
        return context.getSharedPreferences(PREFERENCES_NAME, Context.MODE_PRIVATE);
    }
}
