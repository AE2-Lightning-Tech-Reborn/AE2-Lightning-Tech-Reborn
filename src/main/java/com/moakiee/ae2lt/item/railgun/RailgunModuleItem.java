package com.moakiee.ae2lt.item.railgun;

import java.util.List;
import java.util.Set;
import java.util.function.Consumer;

import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;

import com.moakiee.ae2lt.device.DeviceKind;
import com.moakiee.ae2lt.device.DeviceSlotType;
import com.moakiee.ae2lt.device.capability.DeviceCapability;
import com.moakiee.ae2lt.device.energy.LightningCompensationPolicy;
import com.moakiee.ae2lt.device.module.ModuleTooltip;
import com.moakiee.ae2lt.celestweave.ArmorOverloadRules;
import com.moakiee.ae2lt.celestweave.ArmorPart;
import com.moakiee.ae2lt.celestweave.module.ArmorFunctions;
import com.moakiee.ae2lt.celestweave.module.CelestweaveArmorSubmodule;
import com.moakiee.ae2lt.celestweave.module.DashSubmodule;
import com.moakiee.ae2lt.celestweave.module.EquipmentTuningSubmodule;
import com.moakiee.ae2lt.celestweave.module.ReachSubmodule;
import com.moakiee.ae2lt.tiangong.MeleeSettings;

public class RailgunModuleItem extends Item implements ArmorFunctions {
    private static final Set<DeviceKind> RAILGUN_ONLY = Set.of(DeviceKind.RAILGUN);
    private static final Set<DeviceKind> HANDHELD = Set.of(DeviceKind.RAILGUN, DeviceKind.TIANGONG);
    private static final Set<DeviceKind> TUNING = Set.of(DeviceKind.RAILGUN, DeviceKind.TIANGONG,
            DeviceKind.CELESTWEAVE_CORE, DeviceKind.CELESTWEAVE_CONDUIT, DeviceKind.CELESTWEAVE_STRIDE);
    private static final Set<DeviceKind> ALL_DEVICES = Set.of(DeviceKind.values());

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
            case CHARGE, LIGHTNING_COMPENSATION, OVERLOAD_EXECUTION, MULTIDIMENSIONAL_EXECUTION, EHV_BEAM, MAGNET -> 1;
            case COMPUTE, SPEED, DISTANCE -> 2;
        };
    }

    @Override
    public Set<DeviceKind> acceptableDevices() {
        return devices(type);
    }

    private static Set<DeviceKind> devices(RailgunModuleType type) {
        return switch (type) {
            case COMPUTE, OVERLOAD_EXECUTION, MULTIDIMENSIONAL_EXECUTION, MAGNET -> HANDHELD;
            case LIGHTNING_COMPENSATION -> ALL_DEVICES;
            case SPEED, DISTANCE -> TUNING;
            case CHARGE, EHV_BEAM -> RAILGUN_ONLY;
        };
    }

    @Override
    public DeviceSlotType acceptableSlot() {
        return slot(type);
    }

    private static DeviceSlotType slot(RailgunModuleType type) {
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

    @Override
    public boolean accepts(DeviceKind deviceKind, DeviceSlotType slotType) {
        return accepts(type, deviceKind, slotType);
    }

    static boolean accepts(RailgunModuleType type, DeviceKind deviceKind, DeviceSlotType slotType) {
        return deviceKind != null && devices(type).contains(deviceKind) && slotType == deviceKind.moduleSlot(slot(type));
    }

    @Override
    public int installLimit(ItemStack stack, DeviceKind target) {
        return limit(type, target);
    }

    static int limit(RailgunModuleType type, DeviceKind target) {
        if (!accepts(type, target, target.moduleSlot(slot(type)))) return 0;
        return HANDHELD.contains(target) ? maxInstallAmount(type) : 1;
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

    @Override
    public void collectSubmodules(ArmorPart part, ItemStack stack, Consumer<CelestweaveArmorSubmodule> output) {
        if (!accepts(part.deviceKind(), part.moduleSlot())) return;
        switch (type) {
            case LIGHTNING_COMPENSATION -> output.accept(EquipmentTuningSubmodule.COMPENSATION);
            case SPEED -> output.accept(EquipmentTuningSubmodule.SPEED);
            case DISTANCE -> {
                switch (part) {
                    case CHEST -> output.accept(ReachSubmodule.INSTANCE);
                    case LEGS -> output.accept(EquipmentTuningSubmodule.DISTANCE);
                    case FEET -> output.accept(DashSubmodule.INSTANCE);
                    case HEAD -> {}
                }
            }
            default -> {}
        }
    }

    @Override
    public List<DeviceCapability> armorCapabilities(LivingEntity wearer, ItemStack armor, ItemStack module,
            CelestweaveArmorSubmodule function) {
        if (function == EquipmentTuningSubmodule.COMPENSATION) return capabilitiesFor(type);
        if (function == ReachSubmodule.INSTANCE) return List.of(new DeviceCapability.InteractionRange(),
                new DeviceCapability.PassiveDrain(ArmorOverloadRules.REACH_EXTENSION_PASSIVE_DRAIN_FE));
        if (function == DashSubmodule.INSTANCE) return List.of(new DeviceCapability.DashEffect(1.8D, 40),
                new DeviceCapability.ActiveCost("dash", ArmorOverloadRules.DASH_ACTIVE_COST_FE));
        return List.of(new DeviceCapability.MovementAssist(),
                new DeviceCapability.PassiveDrain(ArmorOverloadRules.MOVEMENT_ASSIST_PASSIVE_DRAIN_FE));
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, net.minecraft.world.item.component.TooltipDisplay display, java.util.function.Consumer<Component> tooltip, TooltipFlag flag) {
        super.appendHoverText(stack, context, display, tooltip, flag);
        ModuleTooltip.appendInstallInfo(this, tooltip);
        if (type == RailgunModuleType.COMPUTE) {
            tooltip.accept(Component.translatable("ae2lt.phase.melee.compute"));
        } else if (type == RailgunModuleType.SPEED) {
            tooltip.accept(Component.translatable("ae2lt.phase.melee.speed_tooltip"));
        } else if (type == RailgunModuleType.OVERLOAD_EXECUTION || type == RailgunModuleType.MULTIDIMENSIONAL_EXECUTION) {
            tooltip.accept(Component.translatable("ae2lt.phase.melee.execution",
                    type == RailgunModuleType.OVERLOAD_EXECUTION ? MeleeSettings.OVERLOAD_BASE_DAMAGE : "∞"));
        }
        if (type == RailgunModuleType.CHARGE || type == RailgunModuleType.LIGHTNING_COMPENSATION || type == RailgunModuleType.DISTANCE) {
            tooltip.accept(Component.translatable("ae2lt.railgun." + type.getSerializedName() + ".tooltip"));
        } else if (type == RailgunModuleType.MAGNET) {
            tooltip.accept(Component.translatable("ae2lt.phase.magnet_hint"));
        } else if (type == RailgunModuleType.EHV_BEAM) {
            tooltip.accept(Component.translatable("ae2lt.railgun.ehv_beam.tooltip"));
        } else if (type == RailgunModuleType.OVERLOAD_EXECUTION) {
            tooltip.accept(Component.translatable("ae2lt.railgun.percentage.tooltip"));
        }
    }
}
