package com.clicktool.app;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

public final class CoordinateMapperTest {
    @Test
    public void sameRotationScalesWithCurrentScreen() {
        CoordinateMapper.MappedPoint point = CoordinateMapper.map(
                540,
                1200,
                1080,
                2400,
                0,
                720,
                1600,
                0
        );

        assertEquals(360, point.getX());
        assertEquals(800, point.getY());
    }

    @Test
    public void clockwiseRotationSwapsAxesAndPreservesCenter() {
        CoordinateMapper.MappedPoint point = CoordinateMapper.map(
                540,
                1200,
                1080,
                2400,
                0,
                2400,
                1080,
                90
        );

        assertEquals(1200, point.getX());
        assertEquals(540, point.getY());
    }

    @Test
    public void counterClockwiseRotationUsesOppositeMapping() {
        CoordinateMapper.MappedPoint point = CoordinateMapper.map(
                0,
                0,
                1080,
                2400,
                0,
                2400,
                1080,
                270
        );

        assertEquals(0, point.getX());
        assertEquals(1080, point.getY());
    }

    @Test
    public void normalizedCoordinatesAreClampedToScreen() {
        CoordinateMapper.MappedPoint point = CoordinateMapper.map(
                -10,
                2500,
                1080,
                2400,
                0,
                1080,
                2400,
                0
        );

        assertEquals(0, point.getX());
        assertEquals(2400, point.getY());
    }
}
