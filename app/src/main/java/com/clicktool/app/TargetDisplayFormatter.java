package com.clicktool.app;

import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

public final class TargetDisplayFormatter {
    private TargetDisplayFormatter() {
    }

    public static Map<String, String> format(
            Collection<String> packages,
            Map<String, String> applicationNames
    ) {
        if (packages == null || packages.isEmpty()) {
            return Collections.emptyMap();
        }
        Map<String, String> names = applicationNames == null
                ? Collections.emptyMap()
                : applicationNames;
        Map<String, Set<String>> packagesByBaseName = new HashMap<>();
        for (String packageName : new HashSet<>(packages)) {
            if (packageName == null || packageName.isEmpty()) {
                continue;
            }
            String baseName = baseName(packageName, names);
            packagesByBaseName
                    .computeIfAbsent(baseName, ignored -> new HashSet<>())
                    .add(packageName);
        }

        Map<String, String> result = new LinkedHashMap<>();
        for (String packageName : packages) {
            if (packageName == null || packageName.isEmpty() || result.containsKey(packageName)) {
                continue;
            }
            String baseName = baseName(packageName, names);
            Set<String> conflicts = packagesByBaseName.get(baseName);
            result.put(
                    packageName,
                    conflicts != null && conflicts.size() > 1
                            ? baseName + "（" + packageName + "）"
                            : baseName
            );
        }
        return result;
    }

    private static String baseName(String packageName, Map<String, String> applicationNames) {
        String value = applicationNames.get(packageName);
        return value == null || value.trim().isEmpty() ? packageName : value.trim();
    }
}
