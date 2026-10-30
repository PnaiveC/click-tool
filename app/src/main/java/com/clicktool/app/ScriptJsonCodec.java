package com.clicktool.app;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import org.json.JSONTokener;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

public final class ScriptJsonCodec {
    public static final int MAX_FILE_BYTES = 1_048_576;
    public static final int MAX_SCRIPTS = 100;
    public static final String FORMAT = "click-tool-scripts";

    private ScriptJsonCodec() {
    }

    public static String encode(ClickScript script) throws JSONException {
        return encodeMany(Collections.singletonList(script));
    }

    public static String encodeMany(List<ClickScript> scripts) throws JSONException {
        JSONObject root = new JSONObject();
        root.put("format", FORMAT);
        root.put("schemaVersion", ClickScript.SCHEMA_VERSION);
        JSONArray array = new JSONArray();
        for (ClickScript script : scripts) {
            array.put(script.toJson());
        }
        root.put("scripts", array);
        return root.toString(2);
    }

    public static List<ClickScript> decode(String raw, int densityDpi)
            throws JSONException {
        if (raw == null || raw.getBytes(StandardCharsets.UTF_8).length > MAX_FILE_BYTES) {
            throw new JSONException("File too large");
        }
        Object value = new JSONTokener(raw).nextValue();
        JSONArray scriptArray;
        if (value instanceof JSONArray) {
            scriptArray = (JSONArray) value;
        } else if (value instanceof JSONObject) {
            JSONObject root = (JSONObject) value;
            if (root.has("scripts")) {
                int schemaVersion = root.optInt("schemaVersion", 0);
                if (schemaVersion < ClickScript.MIN_SUPPORTED_SCHEMA_VERSION
                        || schemaVersion > ClickScript.SCHEMA_VERSION) {
                    throw new JSONException("Unsupported schema version");
                }
                scriptArray = root.getJSONArray("scripts");
            } else {
                scriptArray = new JSONArray().put(root);
            }
        } else {
            throw new JSONException("Invalid JSON document");
        }

        if (scriptArray.length() == 0 || scriptArray.length() > MAX_SCRIPTS) {
            throw new JSONException("Invalid script count");
        }
        List<ClickScript> scripts = new ArrayList<>();
        Set<String> ids = new HashSet<>();
        for (int index = 0; index < scriptArray.length(); index++) {
            ClickScript script = ClickScript.fromJson(scriptArray.getJSONObject(index));
            if (!ids.add(script.getId())) {
                throw new JSONException("Duplicate script id");
            }
            if (script.validate(densityDpi) != ClickScript.ValidationError.NONE) {
                throw new JSONException("Invalid script geometry");
            }
            scripts.add(script);
        }
        return scripts;
    }

    public static List<ClickScript> prepareForImport(
            List<ClickScript> imported,
            Set<String> existingIds
    ) {
        List<ClickScript> result = new ArrayList<>();
        Set<String> usedIds = new HashSet<>(existingIds);
        for (ClickScript script : imported) {
            ClickScript candidate = usedIds.contains(script.getId())
                    ? script.copyForImport()
                    : script.copy();
            while (usedIds.contains(candidate.getId())) {
                candidate = candidate.copyForImport();
            }
            usedIds.add(candidate.getId());
            result.add(candidate);
        }
        return result;
    }
}
