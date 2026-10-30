package com.clicktool.app;

public final class CoordinateMapper {
    public static final class MappedPoint {
        private final int x;
        private final int y;

        public MappedPoint(int x, int y) {
            this.x = x;
            this.y = y;
        }

        public int getX() {
            return x;
        }

        public int getY() {
            return y;
        }
    }

    private CoordinateMapper() {
    }

    public static MappedPoint map(
            int x,
            int y,
            int referenceWidth,
            int referenceHeight,
            int referenceRotation,
            int currentWidth,
            int currentHeight,
            int currentRotation
    ) {
        if (referenceWidth <= 0 || referenceHeight <= 0
                || currentWidth <= 0 || currentHeight <= 0) {
            return new MappedPoint(0, 0);
        }

        float normalizedX = clamp01(x / (float) referenceWidth);
        float normalizedY = clamp01(y / (float) referenceHeight);
        int rotationDelta = normalizeRotation(currentRotation - referenceRotation);
        float mappedX;
        float mappedY;
        switch (rotationDelta) {
            case 90:
                mappedX = 1f - normalizedY;
                mappedY = normalizedX;
                break;
            case 180:
                mappedX = 1f - normalizedX;
                mappedY = 1f - normalizedY;
                break;
            case 270:
                mappedX = normalizedY;
                mappedY = 1f - normalizedX;
                break;
            default:
                mappedX = normalizedX;
                mappedY = normalizedY;
                break;
        }
        return new MappedPoint(
                clamp(Math.round(mappedX * currentWidth), 0, currentWidth),
                clamp(Math.round(mappedY * currentHeight), 0, currentHeight)
        );
    }

    public static int normalizeRotation(int rotation) {
        int normalized = rotation % 360;
        if (normalized < 0) {
            normalized += 360;
        }
        return (normalized / 90) * 90 % 360;
    }

    private static float clamp01(float value) {
        return Math.max(0f, Math.min(1f, value));
    }

    private static int clamp(int value, int minimum, int maximum) {
        return Math.max(minimum, Math.min(maximum, value));
    }
}
