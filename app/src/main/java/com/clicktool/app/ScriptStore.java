package com.clicktool.app;

import android.annotation.SuppressLint;
import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

public final class ScriptStore {
    private static final String PREFERENCES_NAME = "click_scripts";
    private static final String KEY_SCRIPTS = "scripts";
    private static final String KEY_LEGACY_SCRIPT = "script";
    private static final String KEY_INITIALIZED = "initialized";
    private static final int MAX_SCRIPTS = 100;

    private ScriptStore() {
    }

    @SuppressLint("ApplySharedPref")
    public static void ensureInitialized(Context context) {
        SharedPreferences preferences = preferences(context);
        if (preferences.getBoolean(KEY_INITIALIZED, false)) {
            return;
        }

        List<ClickScript> scripts = new ArrayList<>();
        String legacy = preferences.getString(KEY_LEGACY_SCRIPT, null);
        if (legacy != null && !legacy.trim().isEmpty()) {
            try {
                scripts.add(ClickScript.fromJson(new JSONObject(legacy)));
            } catch (JSONException ignored) {
                // Corrupt legacy data must not prevent the app from opening.
            }
        }
        if (scripts.isEmpty()) {
            scripts.add(ClickScript.createNew(
                    context.getString(R.string.default_script_name)
            ));
        }
        preferences.edit()
                .putString(KEY_SCRIPTS, encode(scripts))
                .putBoolean(KEY_INITIALIZED, true)
                .remove(KEY_LEGACY_SCRIPT)
                .commit();
    }

    public static List<ClickScript> loadAll(Context context) {
        String raw = preferences(context).getString(KEY_SCRIPTS, null);
        if (raw == null || raw.trim().isEmpty()) {
            return new ArrayList<>();
        }
        List<ClickScript> scripts = new ArrayList<>();
        try {
            JSONArray array = new JSONArray(raw);
            for (int index = 0; index < array.length() && index < MAX_SCRIPTS; index++) {
                try {
                    scripts.add(ClickScript.fromJson(array.getJSONObject(index)));
                } catch (JSONException ignored) {
                    // Skip an invalid entry while preserving valid scripts.
                }
            }
        } catch (JSONException ignored) {
            return new ArrayList<>();
        }
        scripts.sort(Comparator.comparingLong(ClickScript::getUpdatedAt).reversed());
        return scripts;
    }

    public static ClickScript findById(Context context, String scriptId) {
        if (scriptId == null) {
            return null;
        }
        for (ClickScript script : loadAll(context)) {
            if (scriptId.equals(script.getId())) {
                return script;
            }
        }
        return null;
    }

    public static boolean save(Context context, ClickScript script) {
        if (script == null) {
            return false;
        }
        List<ClickScript> scripts = loadAll(context);
        boolean replaced = false;
        for (int index = 0; index < scripts.size(); index++) {
            if (scripts.get(index).getId().equals(script.getId())) {
                scripts.set(index, script.copy());
                replaced = true;
                break;
            }
        }
        if (!replaced) {
            if (scripts.size() >= MAX_SCRIPTS) {
                return false;
            }
            scripts.add(script.copy());
        }
        return saveAll(context, scripts);
    }

    @SuppressLint("ApplySharedPref")
    public static boolean saveAll(Context context, List<ClickScript> scripts) {
        if (scripts == null || scripts.size() > MAX_SCRIPTS) {
            return false;
        }
        return preferences(context)
                .edit()
                .putString(KEY_SCRIPTS, encode(scripts))
                .putBoolean(KEY_INITIALIZED, true)
                .commit();
    }

    public static boolean delete(Context context, String scriptId) {
        if (scriptId == null) {
            return false;
        }
        List<ClickScript> scripts = loadAll(context);
        boolean removed = scripts.removeIf(script -> scriptId.equals(script.getId()));
        return removed && saveAll(context, scripts);
    }

    public static Set<String> ids(List<ClickScript> scripts) {
        Set<String> ids = new HashSet<>();
        for (ClickScript script : scripts) {
            ids.add(script.getId());
        }
        return ids;
    }

    private static String encode(List<ClickScript> scripts) {
        JSONArray array = new JSONArray();
        for (ClickScript script : scripts) {
            try {
                array.put(script.toJson());
            } catch (JSONException error) {
                throw new IllegalStateException("Unable to serialize script", error);
            }
        }
        return array.toString();
    }

    private static SharedPreferences preferences(Context context) {
        return context.getSharedPreferences(PREFERENCES_NAME, Context.MODE_PRIVATE);
    }
}
