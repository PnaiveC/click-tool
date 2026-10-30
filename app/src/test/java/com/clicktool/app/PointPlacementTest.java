package com.clicktool.app;

import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.ArrayList;
import java.util.List;

public final class PointPlacementTest {
    @Test
    public void generatedPositionDoesNotOverlapExistingPoint() {
        List<ClickPoint> points = new ArrayList<>();
        points.add(new ClickPoint("one", 1, 200, 200));

        int[] result = PointPlacement.findAvailable(
                400,
                400,
                points,
                MarkerSize.MEDIUM,
                160
        );

        assertNotNull(result);
        assertTrue(PointPlacement.isFarEnough(
                result[0],
                result[1],
                points,
                null,
                PointPlacement.minimumDistancePx(MarkerSize.MEDIUM, 160)
        ));
    }

    @Test
    public void exactMinimumGapIsAccepted() {
        int minimum = PointPlacement.minimumDistancePx(MarkerSize.SMALL, 160);
        List<ClickPoint> points = new ArrayList<>();
        points.add(new ClickPoint("one", 1, 100, 100));

        assertTrue(PointPlacement.isFarEnough(
                100 + minimum,
                100,
                points,
                null,
                minimum
        ));
    }
}
