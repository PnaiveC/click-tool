package com.clicktool.app;

public enum OverlayMode {
    ACCESSIBILITY("accessibility"),
    APPLICATION("application");

    private final String preferenceValue;

    OverlayMode(String preferenceValue) {
        this.preferenceValue = preferenceValue;
    }

    public String getPreferenceValue() {
        return preferenceValue;
    }

    public static OverlayMode fromPreference(String value) {
        for (OverlayMode mode : values()) {
            if (mode.preferenceValue.equals(value)) {
                return mode;
            }
        }
        return ACCESSIBILITY;
    }
}
