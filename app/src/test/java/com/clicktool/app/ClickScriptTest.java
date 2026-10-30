package com.clicktool.app;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import org.junit.Test;

public final class ClickScriptTest {
    @Test
    public void roundTripPreservesPointsOrderAndMarkerSize() throws JSONException {
        ClickScript script = completeScript();
        script.setMarkerSize(MarkerSize.LARGE);

        ClickScript restored = ClickScript.fromJson(script.toJson());

        assertEquals(3, restored.getPointCount());
        assertEquals(10, restored.getPoints().get(0).getX());
        assertEquals(50, restored.getPoints().get(1).getX());
        assertEquals(90, restored.getPoints().get(2).getX());
        assertEquals(MarkerSize.LARGE, restored.getMarkerSize());
        assertEquals(ClickScript.ValidationError.NONE, restored.validate(160));
    }

    @Test
    public void legacySinglePointJsonIsMigrated() throws JSONException {
        JSONObject legacy = new JSONObject()
                .put("schemaVersion", 1)
                .put("id", "legacy-script")
                .put("name", "旧脚本")
                .put("targetPackage", "com.example.old")
                .put("x", 30)
                .put("y", 50)
                .put("intervalMs", 200)
                .put("referenceWidth", 100)
                .put("referenceHeight", 100)
                .put("referenceOrientation", 1)
                .put("createdAt", 1)
                .put("updatedAt", 2);

        ClickScript restored = ClickScript.fromJson(legacy);

        assertEquals(1, restored.getPointCount());
        assertEquals(30, restored.getPoints().get(0).getX());
        assertEquals(MarkerSize.MEDIUM, restored.getMarkerSize());
    }

    @Test
    public void overlapDetectionUsesMarkerSizeAndEightDpGap() {
        ClickScript script = ClickScript.createNew("测试");
        script.bindTarget("com.example.app", 200, 200, 1);
        script.removePoint(script.getPoints().get(0).getId());
        assertTrue(script.addPointAt(55, 100, 160));
        assertTrue(script.addPointAt(90, 100, 160));

        assertEquals(ClickScript.ValidationError.NONE, script.validate(160));

        script.setMarkerSize(MarkerSize.LARGE);
        assertEquals(ClickScript.ValidationError.OVERLAP, script.validate(160));
    }

    @Test
    public void pointCountIsLimitedToTen() {
        ClickScript script = ClickScript.createNew("测试");
        script.bindTarget("com.example.app", 1_000, 1_000, 1);
        for (int index = 1; index < ClickScript.MAX_POINTS; index++) {
            assertTrue(script.addPointAt(40 + index * 40, 40 + index * 40, 160));
        }

        assertFalse(script.addPointAt(800, 100, 160));
        assertEquals(ClickScript.MAX_POINTS, script.getPointCount());
    }

    @Test
    public void invalidIntervalAndUnknownMarkerSizeAreRejected() throws JSONException {
        ClickScript script = completeScript();
        JSONObject invalidInterval = script.toJson().put("loopIntervalMs", 9);
        try {
            ClickScript.fromJson(invalidInterval);
            fail("Expected invalid interval");
        } catch (JSONException expected) {
            assertNotNull(expected.getMessage());
        }

        JSONObject invalidSize = script.toJson().put("markerSize", "huge");
        try {
            ClickScript.fromJson(invalidSize);
            fail("Expected invalid marker size");
        } catch (JSONException expected) {
            assertNotNull(expected.getMessage());
        }
    }

    @Test
    public void pointModesAndIntervalsRoundTrip() throws JSONException {
        ClickScript script = completeScript();
        String alwaysPointId = script.getPoints().get(1).getId();
        script.setPointMode(alwaysPointId, ClickPointMode.ALWAYS);
        script.setPointIntervalMs(alwaysPointId, 10);
        script.setLoopIntervalMs(60000);

        ClickScript restored = ClickScript.fromJson(script.toJson());
        ClickPoint alwaysPoint = restored.findPoint(alwaysPointId);

        assertNotNull(alwaysPoint);
        assertEquals(ClickPointMode.ALWAYS, alwaysPoint.getMode());
        assertEquals(10, alwaysPoint.getIntervalMs());
        assertEquals(2, restored.getLoopPointCount());
        assertEquals(1, restored.getAlwaysPointCount());
        assertEquals(60000, restored.getLoopIntervalMs());
    }

    @Test
    public void alwaysPointRejectsIntervalBelowTenMilliseconds() throws JSONException {
        ClickScript script = completeScript();
        JSONObject json = script.toJson();
        JSONObject point = json.getJSONArray("points").getJSONObject(0);
        point.put("mode", "always");
        point.put("intervalMs", 9);

        try {
            ClickScript.fromJson(json);
            fail("Expected invalid point interval");
        } catch (JSONException expected) {
            assertNotNull(expected.getMessage());
        }
    }

    @Test
    public void schemaOnePointsMigrateToLoopMode() throws JSONException {
        JSONObject legacy = completeScript().toJson();
        legacy.put("schemaVersion", 1);
        legacy.put("intervalMs", 50);
        legacy.remove("loopIntervalMs");
        JSONArray points = legacy.getJSONArray("points");
        for (int index = 0; index < points.length(); index++) {
            JSONObject point = points.getJSONObject(index);
            point.remove("mode");
            point.remove("intervalMs");
        }

        ClickScript restored = ClickScript.fromJson(legacy);

        assertEquals(50, restored.getLoopIntervalMs());
        for (ClickPoint point : restored.getPoints()) {
            assertEquals(ClickPointMode.LOOP, point.getMode());
        }
    }

    @Test
    public void duplicateGetsFreshScriptAndPointIds() {
        ClickScript script = completeScript();

        ClickScript duplicate = script.duplicate("副本");

        assertNotEquals(script.getId(), duplicate.getId());
        assertNotEquals(
                script.getPoints().get(0).getId(),
                duplicate.getPoints().get(0).getId()
        );
        assertEquals(script.getPoints().size(), duplicate.getPoints().size());
    }

    @Test
    public void jsonRoundTripRejectsDuplicatePointOrder() throws JSONException {
        ClickScript script = completeScript();
        JSONObject json = script.toJson();
        JSONArray points = json.getJSONArray("points");
        points.getJSONObject(1).put("order", 1);

        try {
            ClickScript.fromJson(json);
            fail("Expected duplicate point orders to be rejected");
        } catch (JSONException expected) {
            assertNotNull(expected.getMessage());
        }
    }

    @Test
    public void referenceDisplayRotationRoundTrips() throws JSONException {
        ClickScript script = completeScript();
        script.updateReference(100, 100, 1, 270);

        ClickScript restored = ClickScript.fromJson(script.toJson());

        assertEquals(270, restored.getReferenceRotation());
    }

    @Test
    public void schemaTwoWithoutDisplayRotationMigratesSafely() throws JSONException {
        JSONObject legacy = completeScript().toJson();
        legacy.put("schemaVersion", 2);
        legacy.remove("referenceRotation");

        ClickScript restored = ClickScript.fromJson(legacy);

        assertEquals(ClickScript.UNKNOWN_ROTATION, restored.getReferenceRotation());
        assertEquals(ClickScript.ValidationError.NONE, restored.validate(160));
    }

    private static ClickScript completeScript() {
        ClickScript script = ClickScript.createNew("测试脚本");
        script.bindTarget("com.example.app", 100, 100, 1);
        script.getPoints().get(0);
        script.removePoint(script.getPoints().get(0).getId());
        assertTrue(script.addPointAt(10, 10, 160));
        assertTrue(script.addPointAt(50, 10, 160));
        assertTrue(script.addPointAt(90, 10, 160));
        return script;
    }
}
