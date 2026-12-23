package com.moakiee.ae2lt.item.railgun;

import java.util.List;
import java.util.Set;

import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;

import com.moakiee.ae2lt.device.DeviceKind;
import com.moakiee.ae2lt.device.DeviceSlotType;
import com.moakiee.ae2lt.device.capability.DeviceCapability;
import com.moakiee.ae2lt.device.energy.LightningCompensationPolicy;
import com.moakiee.ae2lt.device.module.ModuleTooltip;
import com.moakiee.ae2lt.device.module.OverloadDeviceModuleItem;
import com.moakiee.ae2lt.tiangong.MeleeSettings;

public class RailgunModuleItem extends Item implements OverloadDeviceModuleItem {
    private static final Set<DeviceKind> RAILGUN_ONLY = Set.of(DeviceKind.RAILGUN);
    private static final Set<DeviceKind> HANDHELD = Set.of(DeviceKind.RAILGUN, DeviceKind.TIANGONG);
    private static final Set<DeviceKind> CORE_ACCEPTS = Set.of(DeviceKind.RAILGUN, DeviceKind.CELESTWEAVE_CORE);

    private final RailgunModuleType type;

    public RailgunModuleItem(Properties properties, RailgunModuleType type) {
        super(properties);
        this.type = type;
    }

    public RailgunModuleType moduleType() {
        return type;
    }

    public int getMaxInstallAmount() {
        return maxInstallAmount(type);
    }

    static int maxInstallAmount(RailgunModuleType type) {
        return switch (type) {
            case CORE, OVERLOAD_EXECUTION, MULTIDIMENSIONAL_EXECUTION, EHV_BEAM, MAGNET -> 1;
            case COMPUTE, ACCELERATION, RANGE -> 2;
        };
    }

    @Override
    public Set<DeviceKind> acceptableDevices() {
        return devices(type);
    }

    private static Set<DeviceKind> devices(RailgunModuleType type) {
        return switch (type) {
            case COMPUTE, ACCELERATION, OVERLOAD_EXECUTION, MULTIDIMENSIONAL_EXECUTION, MAGNET -> HANDHELD;
            case CORE -> CORE_ACCEPTS;
            case RANGE, EHV_BEAM -> RAILGUN_ONLY;
        };
    }

    @Override
    public DeviceSlotType acceptableSlot() {
        return slot(type);
    }

    private static DeviceSlotType slot(RailgunModuleType type) {
        return switch (type) {
            case CORE -> DeviceSlotType.CORE;
            case COMPUTE -> DeviceSlotType.COMPUTE;
            case ACCELERATION -> DeviceSlotType.ACCELERATION;
            case RANGE -> DeviceSlotType.RANGE;
            case EHV_BEAM -> DeviceSlotType.EHV_BEAM;
            case MAGNET -> DeviceSlotType.MAGNET;
            case OVERLOAD_EXECUTION, MULTIDIMENSIONAL_EXECUTION -> DeviceSlotType.OVERLOAD_EXECUTION;
        };
    }

    @Override
    public boolean accepts(DeviceKind deviceKind, DeviceSlotType slotType) {
        return accepts(type, deviceKind, slotType);
    }

    static boolean accepts(RailgunModuleType type, DeviceKind deviceKind, DeviceSlotType slotType) {
        if (type == RailgunModuleType.CORE && deviceKind == DeviceKind.CELESTWEAVE_CORE) {
            return slotType == DeviceSlotType.CHEST_MODULE;
        }
        return deviceKind != null && slotType == slot(type) && devices(type).contains(deviceKind);
    }

    @Override
    public String moduleTypeId(ItemStack stack) {
        return type.getSerializedName();
    }

    @Override
    public List<DeviceCapability> capabilities(ItemStack stack) {
        return capabilitiesFor(type);
    }

    static List<DeviceCapability> capabilitiesFor(RailgunModuleType type) {
        // Per-stack contribution. Aggregation (count of N modules) is done by services
        // iterating the resolver output — the same way the legacy *Count() helpers worked.
        return switch (type) {
            case CORE -> List.of(new DeviceCapability.LightningCompensation(
                    LightningCompensationPolicy.DEFAULT_HIGH_VOLTAGE_PER_EXTREME_HIGH_VOLTAGE));
            case COMPUTE -> List.of(
                    new DeviceCapability.ChainTuning(2, 1, 0),
                    new DeviceCapability.PulseTuning(1.5D, 1.0D));
            case ACCELERATION -> List.of(new DeviceCapability.AccelerationFactor(0.30D));
            case RANGE -> List.of(new DeviceCapability.RangeMultiplier(2.0D));
            case OVERLOAD_EXECUTION -> List.of(new DeviceCapability.OverloadExecutionTuning(0.02D, 200, 8));
            case MULTIDIMENSIONAL_EXECUTION, EHV_BEAM, MAGNET -> List.of();
        };
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, net.minecraft.world.item.component.TooltipDisplay display, java.util.function.Consumer<Component> tooltip, TooltipFlag flag) {
        super.appendHoverText(stack, context, display, tooltip, flag);
        ModuleTooltip.appendInstallInfo(this, tooltip);
        if (type == RailgunModuleType.COMPUTE || type == RailgunModuleType.ACCELERATION) {
            tooltip.accept(Component.translatable("ae2lt.phase.melee." + type.getSerializedName()));
        } else if (type == RailgunModuleType.OVERLOAD_EXECUTION || type == RailgunModuleType.MULTIDIMENSIONAL_EXECUTION) {
            tooltip.accept(Component.translatable("ae2lt.phase.melee.execution",
                    type == RailgunModuleType.OVERLOAD_EXECUTION ? MeleeSettings.OVERLOAD_BASE_DAMAGE : "∞"));
        }
        if (type == RailgunModuleType.MAGNET) {
            tooltip.accept(Component.translatable("ae2lt.phase.magnet_hint"));
        } else if (type == RailgunModuleType.EHV_BEAM) {
            tooltip.accept(Component.translatable("ae2lt.railgun.ehv_beam.tooltip"));
        } else if (type == RailgunModuleType.OVERLOAD_EXECUTION) {
            tooltip.accept(Component.translatable("ae2lt.railgun.percentage.tooltip"));
        }
    }
}
