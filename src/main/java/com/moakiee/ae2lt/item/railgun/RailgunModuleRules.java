package com.moakiee.ae2lt.item.railgun;

import java.util.List;
import java.util.Set;

import com.moakiee.ae2lt.device.DeviceKind;
import com.moakiee.ae2lt.device.DeviceSlotType;
import com.moakiee.ae2lt.device.capability.DeviceCapability;
import com.moakiee.ae2lt.device.energy.LightningCompensationPolicy;

/** Pure installation and capability rules kept independent from Minecraft item bootstrap. */
final class RailgunModuleRules {
    private static final Set<DeviceKind> RAILGUN_ONLY = Set.of(DeviceKind.RAILGUN);
    private static final Set<DeviceKind> HANDHELD = Set.of(DeviceKind.RAILGUN, DeviceKind.TIANGONG);
    private static final Set<DeviceKind> TUNING = Set.of(
            DeviceKind.RAILGUN,
            DeviceKind.TIANGONG,
            DeviceKind.CELESTWEAVE_CORE,
            DeviceKind.CELESTWEAVE_CONDUIT,
            DeviceKind.CELESTWEAVE_STRIDE);
    private static final Set<DeviceKind> ALL_DEVICES = Set.of(DeviceKind.values());

    private RailgunModuleRules() {
    }

    static int maxInstallAmount(RailgunModuleType type) {
        return switch (type) {
            case CHARGE, LIGHTNING_COMPENSATION, OVERLOAD_EXECUTION, MULTIDIMENSIONAL_EXECUTION, EHV_BEAM, MAGNET -> 1;
            case COMPUTE, SPEED, DISTANCE -> 2;
        };
    }

    static Set<DeviceKind> acceptableDevices(RailgunModuleType type) {
        return switch (type) {
            case COMPUTE, OVERLOAD_EXECUTION, MULTIDIMENSIONAL_EXECUTION, MAGNET -> HANDHELD;
            case LIGHTNING_COMPENSATION -> ALL_DEVICES;
            case SPEED, DISTANCE -> TUNING;
            case CHARGE, EHV_BEAM -> RAILGUN_ONLY;
        };
    }

    static DeviceSlotType acceptableSlot(RailgunModuleType type) {
        return switch (type) {
            case CHARGE -> DeviceSlotType.CHARGE;
            case LIGHTNING_COMPENSATION -> DeviceSlotType.COMPENSATION;
            case COMPUTE -> DeviceSlotType.COMPUTE;
            case SPEED -> DeviceSlotType.ACCELERATION;
            case DISTANCE -> DeviceSlotType.RANGE;
            case EHV_BEAM -> DeviceSlotType.EHV_BEAM;
            case MAGNET -> DeviceSlotType.MAGNET;
            case OVERLOAD_EXECUTION, MULTIDIMENSIONAL_EXECUTION -> DeviceSlotType.OVERLOAD_EXECUTION;
        };
    }

    static boolean accepts(RailgunModuleType type, DeviceKind deviceKind, DeviceSlotType slotType) {
        return deviceKind != null
                && acceptableDevices(type).contains(deviceKind)
                && slotType == deviceKind.moduleSlot(acceptableSlot(type));
    }

    static int installLimit(RailgunModuleType type, DeviceKind target) {
        if (target == null || !accepts(type, target, target.moduleSlot(acceptableSlot(type)))) {
            return 0;
        }
        return HANDHELD.contains(target) ? maxInstallAmount(type) : 1;
    }

    static List<DeviceCapability> capabilitiesFor(RailgunModuleType type) {
        return switch (type) {
            case CHARGE -> List.of();
            case LIGHTNING_COMPENSATION -> List.of(new DeviceCapability.LightningCompensation(
                    LightningCompensationPolicy.DEFAULT_HIGH_VOLTAGE_PER_EXTREME_HIGH_VOLTAGE));
            case COMPUTE -> List.of(
                    new DeviceCapability.ChainTuning(2, 1, 0),
                    new DeviceCapability.PulseTuning(1.5D, 1.0D));
            case SPEED -> List.of(new DeviceCapability.AccelerationFactor(0.30D));
            case DISTANCE -> List.of(new DeviceCapability.RangeMultiplier(2.0D));
            case OVERLOAD_EXECUTION -> List.of(new DeviceCapability.OverloadExecutionTuning(0.02D, 200, 8));
            case MULTIDIMENSIONAL_EXECUTION, EHV_BEAM, MAGNET -> List.of();
        };
    }
}
