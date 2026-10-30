package com.clicktool.app;

import android.content.Context;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.graphics.drawable.Drawable;

import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.Map;

public final class AppInfoResolver {
    private AppInfoResolver() {
    }

    public static Map<String, String> resolveLabels(
            Context context,
            Collection<String> packages
    ) {
        Map<String, String> labels = new LinkedHashMap<>();
        for (String packageName : packages) {
            if (packageName == null || packageName.isEmpty()) {
                continue;
            }
            labels.put(packageName, resolveLabel(context, packageName));
        }
        return labels;
    }

    public static String resolveLabel(Context context, String packageName) {
        ApplicationInfo info = resolveApplicationInfo(context, packageName);
        if (info == null) {
            return context.getString(R.string.application_unavailable);
        }
        CharSequence label = context.getPackageManager().getApplicationLabel(info);
        if (label == null || label.toString().trim().isEmpty()) {
            return context.getString(R.string.application_unavailable);
        }
        return label.toString().trim();
    }

    public static Drawable resolveIcon(Context context, String packageName) {
        ApplicationInfo info = resolveApplicationInfo(context, packageName);
        Drawable icon = info == null ? null : context.getPackageManager().getApplicationIcon(info);
        return icon == null
                ? context.getDrawable(R.drawable.ic_launcher)
                : icon;
    }

    private static ApplicationInfo resolveApplicationInfo(Context context, String packageName) {
        if (packageName == null || packageName.isEmpty()) {
            return null;
        }
        try {
            return context.getPackageManager().getApplicationInfo(
                    packageName,
                    PackageManager.GET_META_DATA
            );
        } catch (PackageManager.NameNotFoundException error) {
            return null;
        } catch (RuntimeException error) {
            return null;
        }
    }
}
