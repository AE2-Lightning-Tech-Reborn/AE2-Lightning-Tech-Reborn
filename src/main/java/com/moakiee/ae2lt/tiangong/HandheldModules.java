package com.moakiee.ae2lt.tiangong;

import java.util.LinkedHashMap;
import java.util.Map;

import com.moakiee.ae2lt.item.railgun.RailgunExecutionMode;
import com.moakiee.ae2lt.item.railgun.RailgunSettings;
import com.moakiee.ae2lt.item.railgun.RailgunSettings.MagnetMode;
import com.moakiee.ae2lt.tiangong.PhaseProfile.Setup;

final class HandheldModules {
    static final String MAGNET = "@magnet";
    static final String EXECUTION = "@execution";
    static final String COMPUTE = "@compute";
    static final String ACCELERATION = "@acceleration";
    static final String BEAM = "@ehv_beam";
    static final String DESTINATION = "magnet/destination";
    static final String MODE = "execution/mode";

    private HandheldModules() {}

    static MagnetMode destination(Setup setup) {
        var mode = setup.gun().magnetMode();
        if (mode != MagnetMode.OFF) return mode;
        return MagnetMode.INVENTORY.getSerializedName().equals(setup.options().get(DESTINATION))
                ? MagnetMode.INVENTORY : MagnetMode.NETWORK;
    }

    static RailgunExecutionMode execution(Setup setup) {
        var mode = setup.gun().executionMode();
        if (mode != RailgunExecutionMode.OFF) return mode;
        return switch (setup.options().getOrDefault(MODE, "")) {
            case "forced" -> RailgunExecutionMode.FORCED;
            case "percentage" -> RailgunExecutionMode.PERCENTAGE;
            default -> RailgunExecutionMode.NORMAL;
        };
    }

    static Setup toggle(Setup setup, String key, boolean enabled) {
        return switch (key) {
            case MAGNET -> magnet(setup, enabled, destination(setup));
            case EXECUTION -> execution(setup, enabled, execution(setup));
            case COMPUTE, ACCELERATION -> setup.tool(setup.tool().withMelee(
                    setup.tool().melee().toggle(key.equals(ACCELERATION), enabled)));
            case BEAM -> new Setup(setup.tool(), setup.modules(), setup.options(), setup.gun().withEhvBeam(enabled));
            default -> throw new IllegalArgumentException(key);
        };
    }

    static Setup magnet(Setup setup, boolean enabled, MagnetMode destination) {
        var gun = setup.gun().withMagnetMode(enabled ? destination : MagnetMode.OFF);
        return configure(setup, gun, DESTINATION, enabled ? null : destination.getSerializedName());
    }

    static Setup execution(Setup setup, boolean enabled, RailgunExecutionMode mode) {
        var gun = setup.gun().withExecutionMode(enabled ? mode : RailgunExecutionMode.OFF);
        return configure(setup, gun, MODE, enabled ? null : mode.getSerializedName());
    }

    private static Setup configure(Setup setup, RailgunSettings gun, String key, String paused) {
        var options = new LinkedHashMap<>(setup.options());
        if (paused == null) options.remove(key);
        else options.put(key, paused);
        return new Setup(setup.tool(), setup.modules(), options, gun);
    }

    static void retainPaused(Setup setup, Map<String, String> options) {
        if (setup.gun().magnetMode() == MagnetMode.OFF && setup.options().containsKey(DESTINATION))
            options.put(DESTINATION, destination(setup).getSerializedName());
        if (setup.gun().executionMode() == RailgunExecutionMode.OFF && setup.options().containsKey(MODE))
            options.put(MODE, execution(setup).getSerializedName());
    }
}
