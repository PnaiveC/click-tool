package com.clicktool.app;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import org.json.JSONException;
import org.junit.Test;

import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

public final class ScriptJsonCodecTest {
    @Test
    public void collectionRoundTripPreservesAllScripts() throws JSONException {
        ClickScript first = completeScript("一号", "com.example.one", 100);
        ClickScript second = completeScript("二号", "com.example.two", 110);

        String raw = ScriptJsonCodec.encodeMany(
                java.util.Arrays.asList(first, second)
        );
        List<ClickScript> decoded = ScriptJsonCodec.decode(raw, 160);

        assertEquals(2, decoded.size());
        assertEquals("一号", decoded.get(0).getName());
        assertEquals("二号", decoded.get(1).getName());
    }

    @Test
    public void invalidGeometryRejectsWholeImport() throws JSONException {
        ClickScript script = completeScript("测试", "com.example.app", 100);
        assertTrue(script.addPointAt(135, 100, 160));
        script.setMarkerSize(MarkerSize.LARGE);
        assertTrue(script.validate(160) == ClickScript.ValidationError.OVERLAP);

        String raw = ScriptJsonCodec.encode(script);
        try {
            ScriptJsonCodec.decode(raw, 160);
            fail("Expected the whole file to be rejected");
        } catch (JSONException expected) {
            assertTrue(expected.getMessage().contains("geometry"));
        }
    }

    @Test
    public void oversizedImportIsRejected() {
        String raw = new String(new char[ScriptJsonCodec.MAX_FILE_BYTES + 1])
                .replace('\0', ' ');
        try {
            ScriptJsonCodec.decode(raw, 160);
            fail("Expected size limit rejection");
        } catch (JSONException expected) {
            assertTrue(expected.getMessage().contains("large"));
        }
    }

    @Test
    public void importCollisionGetsNewIdWithoutOverwritingExisting() {
        ClickScript imported = completeScript("导入", "com.example.app", 100);
        List<ClickScript> prepared = ScriptJsonCodec.prepareForImport(
                Collections.singletonList(imported),
                new HashSet<>(Collections.singletonList(imported.getId()))
        );

        assertEquals(1, prepared.size());
        assertNotEquals(imported.getId(), prepared.get(0).getId());
    }

    @Test
    public void unsupportedSchemaIsRejected() throws JSONException {
        ClickScript script = completeScript("测试", "com.example.app", 100);
        String raw = ScriptJsonCodec.encode(script)
                .replace("\"schemaVersion\": 3", "\"schemaVersion\": 4");

        try {
            ScriptJsonCodec.decode(raw, 160);
            fail("Expected unsupported schema rejection");
        } catch (JSONException expected) {
            assertTrue(expected.getMessage().contains("schema"));
        }
    }

    private static ClickScript completeScript(String name, String packageName, int x) {
        ClickScript script = ClickScript.createNew(name);
        script.bindTarget(packageName, 200, 200, 1);
        script.movePoint(script.getPoints().get(0).getId(), x, 100, 160);
        return script;
    }
}
