package com.clicktool.app;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public final class ClickTimeline {
    public static final class Task {
        private final ClickPoint point;
        private final long dueAtMs;
        private final boolean loopTask;

        private Task(ClickPoint point, long dueAtMs, boolean loopTask) {
            this.point = point;
            this.dueAtMs = dueAtMs;
            this.loopTask = loopTask;
        }

        public ClickPoint getPoint() {
            return point;
        }

        public long getDueAtMs() {
            return dueAtMs;
        }

        public boolean isLoopTask() {
            return loopTask;
        }
    }

    private final List<ClickPoint> loopPoints;
    private final Map<String, ClickPoint> alwaysPoints;
    private final Map<String, Long> nextAlwaysDueMs;
    private final int loopIntervalMs;
    private int loopCursor;
    private long nextLoopDueMs;
    private boolean hasLoopTask;

    public ClickTimeline(ClickScript script, long startTimeMs) {
        loopPoints = new ArrayList<>();
        alwaysPoints = new LinkedHashMap<>();
        nextAlwaysDueMs = new LinkedHashMap<>();
        loopIntervalMs = script.getLoopIntervalMs();

        for (ClickPoint point : script.getPoints()) {
            if (point.isAlways()) {
                alwaysPoints.put(point.getId(), point);
            } else {
                loopPoints.add(point);
            }
        }
        hasLoopTask = !loopPoints.isEmpty();
        nextLoopDueMs = startTimeMs;

        boolean firstAlwaysAssigned = false;
        for (ClickPoint point : alwaysPoints.values()) {
            long due = startTimeMs + point.getIntervalMs();
            if (!hasLoopTask && !firstAlwaysAssigned) {
                due = startTimeMs;
                firstAlwaysAssigned = true;
            }
            nextAlwaysDueMs.put(point.getId(), due);
        }
    }

    public Task peek(long nowMs) {
        Task earliest = null;
        if (hasLoopTask) {
            ClickPoint loopPoint = loopPoints.get(loopCursor % loopPoints.size());
            earliest = new Task(loopPoint, nextLoopDueMs, true);
        }
        for (Map.Entry<String, ClickPoint> entry : alwaysPoints.entrySet()) {
            ClickPoint point = entry.getValue();
            long due = nextAlwaysDueMs.get(point.getId());
            if (earliest == null || due < earliest.dueAtMs
                    || (due == earliest.dueAtMs && point.getOrder() < earliest.point.getOrder())) {
                earliest = new Task(point, due, false);
            }
        }
        return earliest;
    }

    public void markDispatched(Task task, long dispatchedAtMs) {
        if (task == null) {
            return;
        }
        long interval = task.loopTask ? loopIntervalMs : task.point.getIntervalMs();
        long nextDue = task.dueAtMs + interval;
        if (nextDue <= dispatchedAtMs) {
            nextDue = dispatchedAtMs + interval;
        }
        if (task.loopTask) {
            nextLoopDueMs = nextDue;
            loopCursor = (loopCursor + 1) % Math.max(1, loopPoints.size());
        } else {
            nextAlwaysDueMs.put(task.point.getId(), nextDue);
        }
    }

    public int getAlwaysPointCount() {
        return alwaysPoints.size();
    }

    public int getLoopPointCount() {
        return loopPoints.size();
    }
}
