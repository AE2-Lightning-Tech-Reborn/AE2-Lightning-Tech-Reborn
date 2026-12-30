package com.moakiee.ae2lt.ui;

import appeng.api.config.Setting;
import appeng.api.util.IConfigManager;
import appeng.util.EnumCycler;

/** Server-side setting cycling for native machine UIs, equivalent to AE2's config button packet. */
public final class NativeSettings {
    private NativeSettings() {
    }

    public static <T extends Enum<T>> void cycle(IConfigManager manager, Setting<T> setting, boolean backwards) {
        var next = EnumCycler.rotateEnum(manager.getSetting(setting), backwards, setting.getValues());
        manager.putSetting(setting, next);
    }
}
