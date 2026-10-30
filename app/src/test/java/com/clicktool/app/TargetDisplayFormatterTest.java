package com.clicktool.app;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.Map;

public final class TargetDisplayFormatterTest {
    @Test
    public void uniqueApplicationNameDoesNotShowPackage() {
        Map<String, String> labels = new LinkedHashMap<>();
        labels.put("com.one.editor", "编辑器");
        labels.put("com.two.camera", "相机");

        Map<String, String> result = TargetDisplayFormatter.format(
                Arrays.asList("com.one.editor", "com.two.camera"),
                labels
        );

        assertEquals("编辑器", result.get("com.one.editor"));
        assertEquals("相机", result.get("com.two.camera"));
    }

    @Test
    public void duplicateNamesWithDifferentPackagesShowPackages() {
        Map<String, String> labels = new LinkedHashMap<>();
        labels.put("com.one.editor", "编辑器");
        labels.put("com.two.editor", "编辑器");

        Map<String, String> result = TargetDisplayFormatter.format(
                Arrays.asList("com.one.editor", "com.two.editor"),
                labels
        );

        assertEquals("编辑器（com.one.editor）", result.get("com.one.editor"));
        assertEquals("编辑器（com.two.editor）", result.get("com.two.editor"));
    }

    @Test
    public void samePackageUsedByMultipleScriptsIsNotTreatedAsConflict() {
        Map<String, String> labels = new LinkedHashMap<>();
        labels.put("com.one.editor", "编辑器");

        Map<String, String> result = TargetDisplayFormatter.format(
                Arrays.asList("com.one.editor", "com.one.editor"),
                labels
        );

        assertEquals("编辑器", result.get("com.one.editor"));
    }
}
