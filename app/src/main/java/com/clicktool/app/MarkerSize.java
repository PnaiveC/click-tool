package com.clicktool.app;

public enum MarkerSize {
    SMALL("small", 16),
    MEDIUM("medium", 24),
    LARGE("large", 32);

    private final String storedValue;
    private final int diameterDp;

    MarkerSize(String storedValue, int diameterDp) {
        this.storedValue = storedValue;
        this.diameterDp = diameterDp;
    }

    public String getStoredValue() {
        return storedValue;
    }

    public int getDiameterDp() {
        return diameterDp;
    }

    public int diameterPx(int densityDpi) {
        return Math.max(1, Math.round(diameterDp * densityDpi / 160f));
    }

    public MarkerSize next() {
        MarkerSize[] values = values();
        return values[(ordinal() + 1) % values.length];
    }

    public static MarkerSize fromStoredValue(String value) {
        if (value != null) {
            for (MarkerSize size : values()) {
                if (size.storedValue.equals(value)) {
                    return size;
                }
            }
        }
        return MEDIUM;
    }

    public static MarkerSize fromJsonValue(String value) {
        if (value != null) {
            for (MarkerSize size : values()) {
                if (size.storedValue.equals(value)) {
                    return size;
                }
            }
        }
        throw new IllegalArgumentException("Unsupported marker size");
    }
}
