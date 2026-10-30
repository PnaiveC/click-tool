package com.clicktool.app;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

public final class ClickScript {
    public static final int SCHEMA_VERSION = 3;
    public static final int MIN_SUPPORTED_SCHEMA_VERSION = 1;
    public static final int DEFAULT_INTERVAL_MS = ClickPoint.DEFAULT_INTERVAL_MS;
    public static final int MIN_INTERVAL_MS = ClickPoint.MIN_INTERVAL_MS;
    public static final int MAX_INTERVAL_MS = ClickPoint.MAX_INTERVAL_MS;
    public static final int MAX_POINTS = 10;
    public static final int MAX_NAME_LENGTH = 80;
    public static final int MAX_PACKAGE_LENGTH = 255;
    public static final int UNKNOWN_ROTATION = -1;

    public enum ValidationError {
        NONE,
        MISSING_TARGET,
        NO_POINTS,
        TOO_MANY_POINTS,
        INVALID_REFERENCE,
        INVALID_ORIENTATION,
        OUT_OF_BOUNDS,
        OVERLAP
    }

    private final String id;
    private String name;
    private String targetPackage;
    private final List<ClickPoint> points;
    private int loopIntervalMs;
    private MarkerSize markerSize;
    private int referenceWidth;
    private int referenceHeight;
    private int referenceOrientation;
    private int referenceRotation;
    private final long createdAt;
    private long updatedAt;

    private ClickScript(
            String id,
            String name,
            String targetPackage,
            List<ClickPoint> points,
            int loopIntervalMs,
            MarkerSize markerSize,
            int referenceWidth,
            int referenceHeight,
            int referenceOrientation,
            int referenceRotation,
            long createdAt,
            long updatedAt
    ) {
        this.id = id;
        this.name = name;
        this.targetPackage = targetPackage;
        this.points = new ArrayList<>(points);
        this.loopIntervalMs = loopIntervalMs;
        this.markerSize = markerSize;
        this.referenceWidth = referenceWidth;
        this.referenceHeight = referenceHeight;
        this.referenceOrientation = referenceOrientation;
        this.referenceRotation = normalizeReferenceRotation(referenceRotation);
        this.createdAt = createdAt;
        this.updatedAt = updatedAt;
        normalizeOrder();
    }

    public static ClickScript createNew(String defaultName) {
        long now = System.currentTimeMillis();
        return new ClickScript(
                UUID.randomUUID().toString(),
                defaultName,
                "",
                Collections.emptyList(),
                DEFAULT_INTERVAL_MS,
                MarkerSize.MEDIUM,
                0,
                0,
                0,
                0,
                now,
                now
        );
    }

    public ClickScript copy() {
        List<ClickPoint> copiedPoints = new ArrayList<>();
        for (ClickPoint point : points) {
            copiedPoints.add(point.copy());
        }
        return new ClickScript(
                id,
                name,
                targetPackage,
                copiedPoints,
                loopIntervalMs,
                markerSize,
                referenceWidth,
                referenceHeight,
                referenceOrientation,
                referenceRotation,
                createdAt,
                updatedAt
        );
    }

    public ClickScript duplicate(String duplicateName) {
        long now = System.currentTimeMillis();
        List<ClickPoint> duplicatedPoints = new ArrayList<>();
        for (ClickPoint point : points) {
            duplicatedPoints.add(new ClickPoint(
                    UUID.randomUUID().toString(),
                    point.getOrder(),
                    point.getX(),
                    point.getY(),
                    point.getMode(),
                    point.getIntervalMs()
            ));
        }
        return new ClickScript(
                UUID.randomUUID().toString(),
                duplicateName,
                targetPackage,
                duplicatedPoints,
                loopIntervalMs,
                markerSize,
                referenceWidth,
                referenceHeight,
                referenceOrientation,
                referenceRotation,
                now,
                now
        );
    }

    public ClickScript copyForImport() {
        long now = System.currentTimeMillis();
        List<ClickPoint> importedPoints = new ArrayList<>();
        for (ClickPoint point : points) {
            importedPoints.add(new ClickPoint(
                    UUID.randomUUID().toString(),
                    point.getOrder(),
                    point.getX(),
                    point.getY(),
                    point.getMode(),
                    point.getIntervalMs()
            ));
        }
        return new ClickScript(
                UUID.randomUUID().toString(),
                name,
                targetPackage,
                importedPoints,
                loopIntervalMs,
                markerSize,
                referenceWidth,
                referenceHeight,
                referenceOrientation,
                referenceRotation,
                now,
                now
        );
    }

    public boolean isComplete() {
        return hasTargetPackage()
                && referenceWidth > 0
                && referenceHeight > 0
                && (referenceOrientation == 1 || referenceOrientation == 2)
                && !points.isEmpty()
                && points.size() <= MAX_POINTS
                && allPointsInBounds();
    }

    public ValidationError validate(int densityDpi) {
        if (!hasTargetPackage()) {
            return ValidationError.MISSING_TARGET;
        }
        if (points.isEmpty()) {
            return ValidationError.NO_POINTS;
        }
        if (points.size() > MAX_POINTS) {
            return ValidationError.TOO_MANY_POINTS;
        }
        if (referenceWidth <= 0 || referenceHeight <= 0) {
            return ValidationError.INVALID_REFERENCE;
        }
        if (referenceOrientation != 1 && referenceOrientation != 2) {
            return ValidationError.INVALID_ORIENTATION;
        }
        if (!allPointsInBounds()) {
            return ValidationError.OUT_OF_BOUNDS;
        }
        int minimumDistance = PointPlacement.minimumDistancePx(markerSize, densityDpi);
        for (int first = 0; first < points.size(); first++) {
            for (int second = first + 1; second < points.size(); second++) {
                if (!PointPlacement.isFarEnough(
                        points.get(first).getX(),
                        points.get(first).getY(),
                        Collections.singletonList(points.get(second)),
                        null,
                        minimumDistance
                )) {
                    return ValidationError.OVERLAP;
                }
            }
        }
        return ValidationError.NONE;
    }

    public boolean hasTargetPackage() {
        return targetPackage != null && !targetPackage.trim().isEmpty();
    }

    public void bindTarget(
            String packageName,
            int width,
            int height,
            int orientation
    ) {
        bindTarget(packageName, width, height, orientation, 0);
    }

    public void bindTarget(
            String packageName,
            int width,
            int height,
            int orientation,
            int rotation
    ) {
        String nextPackage = packageName == null ? "" : packageName.trim();
        boolean sameTarget = !targetPackage.isEmpty() && targetPackage.equals(nextPackage);
        if (sameTarget && referenceWidth > 0 && referenceHeight > 0) {
            for (ClickPoint point : points) {
                point.setPosition(
                        scale(point.getX(), width, referenceWidth),
                        scale(point.getY(), height, referenceHeight)
                );
            }
        } else {
            points.clear();
            points.add(new ClickPoint(
                    UUID.randomUUID().toString(),
                    1,
                    width / 2,
                    height / 2
            ));
        }
        targetPackage = nextPackage;
        referenceWidth = width;
        referenceHeight = height;
        referenceOrientation = orientation;
        referenceRotation = normalizeReferenceRotation(rotation);
        normalizeOrder();
        touch();
    }

    public boolean addPointAt(int x, int y) {
        return addPointAt(x, y, 160);
    }

    public boolean addPointAt(int x, int y, int densityDpi) {
        if (points.size() >= MAX_POINTS
                || !isValidPointPosition(x, y, null, densityDpi)) {
            return false;
        }
        points.add(new ClickPoint(
                UUID.randomUUID().toString(),
                points.size() + 1,
                x,
                y
        ));
        normalizeOrder();
        touch();
        return true;
    }

    public boolean movePoint(String pointId, int x, int y) {
        return movePoint(pointId, x, y, 160);
    }

    public boolean movePoint(String pointId, int x, int y, int densityDpi) {
        ClickPoint point = findPoint(pointId);
        if (point == null || !isValidPointPosition(x, y, pointId, densityDpi)) {
            return false;
        }
        point.setPosition(x, y);
        touch();
        return true;
    }

    public boolean removePoint(String pointId) {
        if (pointId == null) {
            return false;
        }
        boolean removed = points.removeIf(point -> pointId.equals(point.getId()));
        if (removed) {
            normalizeOrder();
            touch();
        }
        return removed;
    }

    public void clearPoints() {
        if (!points.isEmpty()) {
            points.clear();
            touch();
        }
    }

    public void setMarkerSize(MarkerSize markerSize) {
        if (markerSize != null && this.markerSize != markerSize) {
            this.markerSize = markerSize;
            touch();
        }
    }

    public void setLoopIntervalMs(int loopIntervalMs) {
        this.loopIntervalMs = clamp(
                loopIntervalMs,
                MIN_INTERVAL_MS,
                MAX_INTERVAL_MS
        );
        touch();
    }

    public void setIntervalMs(int intervalMs) {
        setLoopIntervalMs(intervalMs);
    }

    public void setPointMode(String pointId, ClickPointMode mode) {
        ClickPoint point = findPoint(pointId);
        if (point != null && point.getMode() != mode) {
            point.setMode(mode);
            touch();
        }
    }

    public void setPointIntervalMs(String pointId, int intervalMs) {
        ClickPoint point = findPoint(pointId);
        if (point != null && point.getIntervalMs() != intervalMs) {
            point.setIntervalMs(intervalMs);
            touch();
        }
    }

    public void setName(String name) {
        this.name = name;
        touch();
    }

    public void updateReference(int width, int height, int orientation) {
        updateReference(width, height, orientation, referenceRotation);
    }

    public void updateReference(int width, int height, int orientation, int rotation) {
        referenceWidth = width;
        referenceHeight = height;
        referenceOrientation = orientation;
        referenceRotation = normalizeReferenceRotation(rotation);
        for (ClickPoint point : points) {
            point.setPosition(
                    clamp(point.getX(), 0, width),
                    clamp(point.getY(), 0, height)
            );
        }
        touch();
    }

    public ClickPoint findPoint(String pointId) {
        for (ClickPoint point : points) {
            if (point.getId().equals(pointId)) {
                return point;
            }
        }
        return null;
    }

    public int resolveX(ClickPoint point, int currentWidth) {
        if (referenceWidth <= 0 || point == null) {
            return 0;
        }
        return clamp(
                Math.round(point.getX() * (float) currentWidth / referenceWidth),
                0,
                currentWidth
        );
    }

    public int resolveY(ClickPoint point, int currentHeight) {
        if (referenceHeight <= 0 || point == null) {
            return 0;
        }
        return clamp(
                Math.round(point.getY() * (float) currentHeight / referenceHeight),
                0,
                currentHeight
        );
    }

    public boolean isValidPointPosition(int x, int y, String ignoredPointId) {
        if (x < 0 || y < 0 || x > referenceWidth || y > referenceHeight) {
            return false;
        }
        int densityDpi = 160;
        int minimumDistance = PointPlacement.minimumDistancePx(markerSize, densityDpi);
        return PointPlacement.isFarEnough(
                x,
                y,
                points,
                ignoredPointId,
                minimumDistance
        );
    }

    public boolean isValidPointPosition(
            int x,
            int y,
            String ignoredPointId,
            int densityDpi
    ) {
        if (x < 0 || y < 0 || x > referenceWidth || y > referenceHeight) {
            return false;
        }
        int minimumDistance = PointPlacement.minimumDistancePx(markerSize, densityDpi);
        return PointPlacement.isFarEnough(
                x,
                y,
                points,
                ignoredPointId,
                minimumDistance
        );
    }

    public String getId() {
        return id;
    }

    public String getName() {
        return name;
    }

    public String getTargetPackage() {
        return targetPackage;
    }

    public List<ClickPoint> getPoints() {
        return Collections.unmodifiableList(points);
    }

    public int getPointCount() {
        return points.size();
    }

    public int getLoopIntervalMs() {
        return loopIntervalMs;
    }

    public int getIntervalMs() {
        return loopIntervalMs;
    }

    public int getLoopPointCount() {
        int count = 0;
        for (ClickPoint point : points) {
            if (!point.isAlways()) {
                count++;
            }
        }
        return count;
    }

    public int getAlwaysPointCount() {
        return points.size() - getLoopPointCount();
    }

    public MarkerSize getMarkerSize() {
        return markerSize;
    }

    public int getReferenceWidth() {
        return referenceWidth;
    }

    public int getReferenceHeight() {
        return referenceHeight;
    }

    public int getReferenceOrientation() {
        return referenceOrientation;
    }

    public int getReferenceRotation() {
        return referenceRotation;
    }

    public long getCreatedAt() {
        return createdAt;
    }

    public long getUpdatedAt() {
        return updatedAt;
    }

    public JSONObject toJson() throws JSONException {
        JSONObject json = new JSONObject();
        json.put("schemaVersion", SCHEMA_VERSION);
        json.put("id", id);
        json.put("name", name);
        json.put("targetPackage", targetPackage);
        JSONArray pointArray = new JSONArray();
        for (ClickPoint point : points) {
            pointArray.put(point.toJson());
        }
        json.put("points", pointArray);
        json.put("loopIntervalMs", loopIntervalMs);
        json.put("markerSize", markerSize.getStoredValue());
        json.put("referenceWidth", referenceWidth);
        json.put("referenceHeight", referenceHeight);
        json.put("referenceOrientation", referenceOrientation);
        json.put("referenceRotation", referenceRotation);
        json.put("createdAt", createdAt);
        json.put("updatedAt", updatedAt);
        return json;
    }

    public static ClickScript fromJson(JSONObject json) throws JSONException {
        int schemaVersion = json.optInt("schemaVersion", 0);
        if (schemaVersion < MIN_SUPPORTED_SCHEMA_VERSION
                || schemaVersion > SCHEMA_VERSION) {
            throw new JSONException("Unsupported schema version: " + schemaVersion);
        }

        String id = json.getString("id");
        String name = json.getString("name");
        String targetPackage = json.optString("targetPackage", "");
        if (id.trim().isEmpty() || id.length() > ClickPoint.MAX_ID_LENGTH) {
            throw new JSONException("Invalid script id");
        }
        if (name.trim().isEmpty() || name.length() > MAX_NAME_LENGTH) {
            throw new JSONException("Invalid script name");
        }
        if (targetPackage.length() > MAX_PACKAGE_LENGTH) {
            throw new JSONException("Invalid target package");
        }

        int referenceWidth = json.getInt("referenceWidth");
        int referenceHeight = json.getInt("referenceHeight");
        int referenceOrientation = json.optInt("referenceOrientation", 0);
        int referenceRotation = json.optInt(
                "referenceRotation",
                UNKNOWN_ROTATION
        );
        if (referenceWidth < 0 || referenceHeight < 0) {
            throw new JSONException("Invalid reference size");
        }

        int loopIntervalMs = schemaVersion >= 2
                ? json.optInt(
                "loopIntervalMs",
                json.optInt("intervalMs", DEFAULT_INTERVAL_MS)
        )
                : json.optInt("intervalMs", DEFAULT_INTERVAL_MS);
        if (loopIntervalMs < MIN_INTERVAL_MS || loopIntervalMs > MAX_INTERVAL_MS) {
            throw new JSONException("Invalid loop interval");
        }

        MarkerSize markerSize;
        try {
            markerSize = MarkerSize.fromJsonValue(
                    json.optString("markerSize", MarkerSize.MEDIUM.getStoredValue())
            );
        } catch (IllegalArgumentException error) {
            throw new JSONException("Invalid marker size");
        }

        List<ClickPoint> points = new ArrayList<>();
        if (json.has("points")) {
            JSONArray pointArray = json.getJSONArray("points");
            if (pointArray.length() > MAX_POINTS) {
                throw new JSONException("Too many points");
            }
            Set<String> pointIds = new HashSet<>();
            Set<Integer> pointOrders = new HashSet<>();
            for (int index = 0; index < pointArray.length(); index++) {
                ClickPoint point = ClickPoint.fromJson(
                        pointArray.getJSONObject(index),
                        schemaVersion
                );
                if (!pointIds.add(point.getId()) || !pointOrders.add(point.getOrder())) {
                    throw new JSONException("Duplicate point");
                }
                if (point.getX() > referenceWidth || point.getY() > referenceHeight) {
                    throw new JSONException("Point out of bounds");
                }
                points.add(point);
            }
        } else if (referenceWidth > 0 && referenceHeight > 0) {
            int legacyX = clamp(json.optInt("x", 0), 0, referenceWidth);
            int legacyY = clamp(json.optInt("y", 0), 0, referenceHeight);
            points.add(new ClickPoint("legacy-" + id, 1, legacyX, legacyY));
        }

        points.sort(Comparator.comparingInt(ClickPoint::getOrder));
        return new ClickScript(
                id,
                name,
                targetPackage,
                points,
                loopIntervalMs,
                markerSize,
                referenceWidth,
                referenceHeight,
                referenceOrientation,
                referenceRotation,
                json.optLong("createdAt", System.currentTimeMillis()),
                json.optLong("updatedAt", System.currentTimeMillis())
        );
    }

    private boolean allPointsInBounds() {
        for (ClickPoint point : points) {
            if (point.getX() < 0 || point.getY() < 0
                    || point.getX() > referenceWidth
                    || point.getY() > referenceHeight) {
                return false;
            }
        }
        return true;
    }

    private void normalizeOrder() {
        for (int index = 0; index < points.size(); index++) {
            points.get(index).setOrder(index + 1);
        }
    }

    private void touch() {
        updatedAt = System.currentTimeMillis();
    }

    private static int scale(int value, int nextSize, int previousSize) {
        if (previousSize <= 0) {
            return nextSize / 2;
        }
        return clamp(Math.round(value * (float) nextSize / previousSize), 0, nextSize);
    }

    private static int normalizeReferenceRotation(int rotation) {
        return rotation < 0 ? UNKNOWN_ROTATION : CoordinateMapper.normalizeRotation(rotation);
    }

    private static int clamp(int value, int minimum, int maximum) {
        return Math.max(minimum, Math.min(maximum, value));
    }
}
