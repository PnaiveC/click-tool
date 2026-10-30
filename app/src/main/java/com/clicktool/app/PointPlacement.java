package com.clicktool.app;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

public final class PointPlacement {
    public static final int MIN_GAP_DP = 8;

    private PointPlacement() {
    }

    public static int[] findAvailable(
            int width,
            int height,
            List<ClickPoint> points,
            MarkerSize markerSize,
            int densityDpi
    ) {
        if (width <= 0 || height <= 0 || markerSize == null) {
            return null;
        }
        int diameter = markerSize.diameterPx(densityDpi);
        int minimumDistance = minimumDistancePx(markerSize, densityDpi);
        int edge = Math.max(1, (diameter + 1) / 2);
        int maxX = Math.max(edge, width - edge);
        int maxY = Math.max(edge, height - edge);
        int step = Math.max(1, diameter + dpToPx(MIN_GAP_DP, densityDpi));

        List<int[]> candidates = new ArrayList<>();
        for (int y = edge; y <= maxY; y += step) {
            for (int x = edge; x <= maxX; x += step) {
                candidates.add(new int[]{x, y});
            }
        }
        candidates.add(new int[]{width / 2, height / 2});
        candidates.sort(Comparator.comparingLong(
                point -> distanceSquared(point[0], point[1], width / 2, height / 2)
        ));

        for (int[] candidate : candidates) {
            if (isFarEnough(
                    candidate[0],
                    candidate[1],
                    points,
                    null,
                    minimumDistance
            )) {
                return candidate;
            }
        }
        return null;
    }

    public static boolean isFarEnough(
            int x,
            int y,
            List<ClickPoint> points,
            String ignoredPointId,
            int minimumDistance
    ) {
        long minimumSquared = (long) minimumDistance * minimumDistance;
        for (ClickPoint point : points) {
            if (ignoredPointId != null && ignoredPointId.equals(point.getId())) {
                continue;
            }
            if (distanceSquared(x, y, point.getX(), point.getY()) < minimumSquared) {
                return false;
            }
        }
        return true;
    }

    public static int minimumDistancePx(MarkerSize markerSize, int densityDpi) {
        return markerSize.diameterPx(densityDpi) + dpToPx(MIN_GAP_DP, densityDpi);
    }

    private static long distanceSquared(int x1, int y1, int x2, int y2) {
        long dx = (long) x1 - x2;
        long dy = (long) y1 - y2;
        return dx * dx + dy * dy;
    }

    private static int dpToPx(int dp, int densityDpi) {
        return Math.max(1, Math.round(dp * densityDpi / 160f));
    }
}
