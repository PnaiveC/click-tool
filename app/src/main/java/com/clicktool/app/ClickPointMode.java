package com.clicktool.app;

public enum ClickPointMode {
    LOOP("loop"),
    ALWAYS("always");

    private final String storedValue;

    ClickPointMode(String storedValue) {
        this.storedValue = storedValue;
    }

    public String getStoredValue() {
        return storedValue;
    }

    public static ClickPointMode fromJsonValue(String value) {
        if (value != null) {
            for (ClickPointMode mode : values()) {
                if (mode.storedValue.equals(value)) {
                    return mode;
                }
            }
        }
        throw new IllegalArgumentException("Unsupported point mode");
    }
}
