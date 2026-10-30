package com.clicktool.app;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public final class ClickTimelineTest {
    @Test
    public void loopTaskUsesSharedIntervalAndAdvancesInOrder() {
        ClickScript script = threePoints();
        String first = script.getPoints().get(0).getId();
        String second = script.getPoints().get(1).getId();
        script.setLoopIntervalMs(10);
        ClickTimeline timeline = new ClickTimeline(script, 1_000);

        ClickTimeline.Task firstTask = timeline.peek(1_000);
        assertNotNull(firstTask);
        assertEquals(first, firstTask.getPoint().getId());
        assertTrue(firstTask.isLoopTask());
        timeline.markDispatched(firstTask, 1_000);

        ClickTimeline.Task secondTask = timeline.peek(1_010);
        assertEquals(second, secondTask.getPoint().getId());
        assertEquals(1_010, secondTask.getDueAtMs());
    }

    @Test
    public void alwaysPointsKeepIndependentIntervals() {
        ClickScript script = threePoints();
        ClickPoint first = script.getPoints().get(0);
        ClickPoint second = script.getPoints().get(1);
        ClickPoint third = script.getPoints().get(2);
        script.setPointMode(first.getId(), ClickPointMode.ALWAYS);
        script.setPointIntervalMs(first.getId(), 300);
        script.setPointMode(second.getId(), ClickPointMode.ALWAYS);
        script.setPointIntervalMs(second.getId(), 250);
        script.setPointMode(third.getId(), ClickPointMode.ALWAYS);

        ClickTimeline timeline = new ClickTimeline(script, 2_000);

        ClickTimeline.Task initialTask = timeline.peek(2_000);
        assertEquals(first.getId(), initialTask.getPoint().getId());
        timeline.markDispatched(initialTask, 2_000);

        ClickTimeline.Task thirdTask = timeline.peek(2_000);
        assertEquals(third.getId(), thirdTask.getPoint().getId());
        assertEquals(2_200, thirdTask.getDueAtMs());
        timeline.markDispatched(thirdTask, 2_200);

        ClickTimeline.Task secondAlways = timeline.peek(2_250);
        assertEquals(second.getId(), secondAlways.getPoint().getId());
        assertEquals(2_250, secondAlways.getDueAtMs());
        assertFalse(secondAlways.isLoopTask());
        timeline.markDispatched(secondAlways, 2_250);

        ClickTimeline.Task firstAlways = timeline.peek(2_300);
        assertEquals(first.getId(), firstAlways.getPoint().getId());
        assertEquals(2_300, firstAlways.getDueAtMs());
    }

    @Test
    public void overdueTaskDoesNotCatchUpWithBursts() {
        ClickScript script = ClickScript.createNew("迟到测试");
        script.bindTarget("com.example.app", 400, 400, 1);
        ClickPoint loopPoint = script.getPoints().get(0);
        script.setPointMode(loopPoint.getId(), ClickPointMode.ALWAYS);
        script.setPointIntervalMs(loopPoint.getId(), 100);
        ClickTimeline timeline = new ClickTimeline(script, 5_000);

        ClickTimeline.Task always = timeline.peek(5_000);
        assertEquals(loopPoint.getId(), always.getPoint().getId());
        timeline.markDispatched(always, 5_000);

        ClickTimeline.Task overdue = timeline.peek(5_500);
        assertEquals(loopPoint.getId(), overdue.getPoint().getId());
        assertEquals(5_100, overdue.getDueAtMs());
        timeline.markDispatched(overdue, 5_500);

        ClickTimeline.Task next = timeline.peek(5_500);
        assertEquals(5_600, next.getDueAtMs());
    }

    @Test
    public void equalDueTimesUsePointOrder() {
        ClickScript script = threePoints();
        ClickPoint first = script.getPoints().get(0);
        ClickPoint second = script.getPoints().get(1);
        ClickPoint third = script.getPoints().get(2);
        script.setPointMode(first.getId(), ClickPointMode.ALWAYS);
        script.setPointIntervalMs(first.getId(), 100);
        script.setPointMode(second.getId(), ClickPointMode.ALWAYS);
        script.setPointIntervalMs(second.getId(), 100);
        script.setPointMode(third.getId(), ClickPointMode.LOOP);
        script.setLoopIntervalMs(100);

        ClickTimeline timeline = new ClickTimeline(script, 10_000);
        ClickTimeline.Task loopTask = timeline.peek(10_000);
        assertEquals(third.getId(), loopTask.getPoint().getId());
        timeline.markDispatched(loopTask, 10_000);

        ClickTimeline.Task firstTask = timeline.peek(10_000);
        assertEquals(first.getId(), firstTask.getPoint().getId());
        assertEquals(10_100, firstTask.getDueAtMs());
        timeline.markDispatched(firstTask, 10_100);

        ClickTimeline.Task secondTask = timeline.peek(10_100);
        assertEquals(second.getId(), secondTask.getPoint().getId());
        assertEquals(10_100, secondTask.getDueAtMs());
    }

    private static ClickScript threePoints() {
        ClickScript script = ClickScript.createNew("调度测试");
        script.bindTarget("com.example.app", 400, 400, 1);
        script.removePoint(script.getPoints().get(0).getId());
        assertTrue(script.addPointAt(50, 50, 160));
        assertTrue(script.addPointAt(150, 50, 160));
        assertTrue(script.addPointAt(250, 50, 160));
        return script;
    }
}
