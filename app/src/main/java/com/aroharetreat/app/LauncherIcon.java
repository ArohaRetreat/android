package com.aroharetreat.app;

import android.content.ComponentName;
import android.content.Context;
import android.content.pm.PackageManager;
import android.os.Build;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

final class LauncherIcon {
    private static final List<String> OPTIONS = Arrays.asList(
            "auto", "midnight", "porcelain", "grove", "lagoon", "orchid", "clay");
    private final Context context;
    private final PackageManager manager;

    LauncherIcon(Context context) {
        this.context = context;
        manager = context.getPackageManager();
    }

    private ComponentName alias(String name) {
        // The emulator application ID has a suffix. Component classes use the source namespace.
        return new ComponentName(context, "com.aroharetreat.app.Launcher_" + name);
    }

    String current() {
        for (String name : OPTIONS) {
            if (manager.getComponentEnabledSetting(alias(name)) ==
                    PackageManager.COMPONENT_ENABLED_STATE_ENABLED) return name;
        }
        return "auto";
    }

    void select(String name) {
        if (!OPTIONS.contains(name)) throw new IllegalArgumentException("Unknown launcher icon");
        int enabled = PackageManager.COMPONENT_ENABLED_STATE_ENABLED;
        int disabled = PackageManager.COMPONENT_ENABLED_STATE_DISABLED;
        int flags = PackageManager.DONT_KILL_APP;
        if (Build.VERSION.SDK_INT >= 33) {
            List<PackageManager.ComponentEnabledSetting> changes = new ArrayList<>();
            for (String option : OPTIONS) {
                changes.add(new PackageManager.ComponentEnabledSetting(alias(option),
                        name.equals(option) ? enabled : disabled, flags));
            }
            manager.setComponentEnabledSettings(changes);
        } else {
            // Keep a launcher entry available throughout a non-atomic switch.
            manager.setComponentEnabledSetting(alias(name), enabled, flags);
            for (String option : OPTIONS) {
                if (!option.equals(name)) manager.setComponentEnabledSetting(alias(option), disabled, flags);
            }
        }
    }
}
