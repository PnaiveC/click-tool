package com.clicktool.app;

import org.json.JSONException;
import org.json.JSONObject;

public final class ClickPoint {
    public static final int MAX_ID_LENGTH = 128;
    public static final int DEFAULT_INTERVAL_MS = 200;
    public static final int MIN_INTERVAL_MS = 10;
    public static final int MAX_INTERVAL_MS = 60_000;

    private final String id;
    private int order;
    private int x;
    private int y;
    private ClickPointMode mode;
    private int intervalMs;

    public ClickPoint(String id, int order, int x, int y) {
        this(id, order, x, y, ClickPointMode.LOOP, DEFAULT_INTERVAL_MS);
    }

    public ClickPoint(
            String id,
            int order,
            int x,
            int y,
            ClickPointMode mode,
            int intervalMs
    ) {
        this.id = id;
        this.order = order;
        this.x = x;
        this.y = y;
        this.mode = mode == null ? ClickPointMode.LOOP : mode;
        this.intervalMs = clamp(intervalMs, MIN_INTERVAL_MS, MAX_INTERVAL_MS);
    }

    public ClickPoint copy() {
        return new ClickPoint(id, order, x, y, mode, intervalMs);
    }

    public ClickPoint copyWithNewId(String newId) {
        return new ClickPoint(newId, order, x, y, mode, intervalMs);
    }

    public String getId() {
        return id;
    }

    public int getOrder() {
        return order;
    }

    public int getX() {
        return x;
    }

    public int getY() {
        return y;
    }

    public ClickPointMode getMode() {
        return mode;
    }

    public boolean isAlways() {
        return mode == ClickPointMode.ALWAYS;
    }

    public int getIntervalMs() {
        return intervalMs;
    }

    public void setOrder(int order) {
        this.order = order;
    }

    public void setPosition(int x, int y) {
        this.x = x;
        this.y = y;
    }

    public void setMode(ClickPointMode mode) {
        this.mode = mode == null ? ClickPointMode.LOOP : mode;
    }

    public void setIntervalMs(int intervalMs) {
        this.intervalMs = clamp(intervalMs, MIN_INTERVAL_MS, MAX_INTERVAL_MS);
    }

    public JSONObject toJson() throws JSONException {
        JSONObject json = new JSONObject();
        json.put("id", id);
        json.put("order", order);
        json.put("x", x);
        json.put("y", y);
        json.put("mode", mode.getStoredValue());
        json.put("intervalMs", intervalMs);
        return json;
    }

    public static ClickPoint fromJson(JSONObject json, int schemaVersion)
            throws JSONException {
        String id = json.getString("id");
        if (id.trim().isEmpty() || id.length() > MAX_ID_LENGTH) {
            throw new JSONException("Invalid point id");
        }
        int order = json.getInt("order");
        int x = json.getInt("x");
        int y = json.getInt("y");
        if (order < 1 || x < 0 || y < 0) {
            throw new JSONException("Invalid point");
        }

        ClickPointMode mode = ClickPointMode.LOOP;
        int intervalMs = DEFAULT_INTERVAL_MS;
        if (schemaVersion >= 2) {
            try {
                mode = ClickPointMode.fromJsonValue(
                        json.optString("mode", ClickPointMode.LOOP.getStoredValue())
                );
            } catch (IllegalArgumentException error) {
                throw new JSONException("Invalid point mode");
            }
            intervalMs = json.optInt("intervalMs", DEFAULT_INTERVAL_MS);
        }
        if (intervalMs < MIN_INTERVAL_MS || intervalMs > MAX_INTERVAL_MS) {
            throw new JSONException("Invalid point interval");
        }
        return new ClickPoint(id, order, x, y, mode, intervalMs);
    }

    private static int clamp(int value, int minimum, int maximum) {
        return Math.max(minimum, Math.min(maximum, value));
    }
}
