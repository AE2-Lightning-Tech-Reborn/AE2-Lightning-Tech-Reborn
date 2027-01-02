package com.moakiee.ae2lt.item.railgun;

import java.util.List;
import java.util.Set;
import java.util.function.Consumer;

import org.jetbrains.annotations.Nullable;

import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;

import com.moakiee.ae2lt.celestweave.ArmorOverloadRules;
import com.moakiee.ae2lt.celestweave.ArmorPart;
import com.moakiee.ae2lt.celestweave.module.ArmorFunctions;
import com.moakiee.ae2lt.celestweave.module.CelestweaveArmorSubmodule;
import com.moakiee.ae2lt.celestweave.module.DashSubmodule;
import com.moakiee.ae2lt.celestweave.module.EquipmentTuningSubmodule;
import com.moakiee.ae2lt.celestweave.module.ReachSubmodule;
import com.moakiee.ae2lt.device.DeviceKind;
import com.moakiee.ae2lt.device.DeviceSlotType;
import com.moakiee.ae2lt.device.capability.DeviceCapability;
import com.moakiee.ae2lt.device.module.ModuleTooltip;
import com.moakiee.ae2lt.tiangong.MeleeSettings;

public class RailgunModuleItem extends Item implements ArmorFunctions {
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
        return RailgunModuleRules.maxInstallAmount(type);
    }

    @Override
    public Set<DeviceKind> acceptableDevices() {
        return RailgunModuleRules.acceptableDevices(type);
    }

    @Override
    public DeviceSlotType acceptableSlot() {
        return RailgunModuleRules.acceptableSlot(type);
    }

    @Override
    public boolean accepts(DeviceKind deviceKind, DeviceSlotType slotType) {
        return accepts(type, deviceKind, slotType);
    }

    static boolean accepts(RailgunModuleType type, DeviceKind deviceKind, DeviceSlotType slotType) {
        return RailgunModuleRules.accepts(type, deviceKind, slotType);
    }

    @Override
    public int installLimit(ItemStack stack, DeviceKind target) {
        return RailgunModuleRules.installLimit(type, target);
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
        return RailgunModuleRules.capabilitiesFor(type);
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
    // 1.20.1 hover text signature: the TooltipContext argument is replaced by a nullable Level.
    public void appendHoverText(ItemStack stack, @Nullable Level level, List<Component> tooltip, TooltipFlag flag) {
        super.appendHoverText(stack, level, tooltip, flag);
        ModuleTooltip.appendInstallInfo(this, tooltip);
        if (type == RailgunModuleType.COMPUTE) {
            tooltip.add(Component.translatable("ae2lt.phase.melee.compute"));
        } else if (type == RailgunModuleType.SPEED) {
            tooltip.add(Component.translatable("ae2lt.phase.melee.speed_tooltip"));
        } else if (type == RailgunModuleType.OVERLOAD_EXECUTION || type == RailgunModuleType.MULTIDIMENSIONAL_EXECUTION) {
            tooltip.add(Component.translatable("ae2lt.phase.melee.execution",
                    type == RailgunModuleType.OVERLOAD_EXECUTION ? MeleeSettings.OVERLOAD_BASE_DAMAGE : "∞"));
        }
        if (type == RailgunModuleType.CHARGE || type == RailgunModuleType.LIGHTNING_COMPENSATION || type == RailgunModuleType.DISTANCE) {
            tooltip.add(Component.translatable("ae2lt.railgun." + type.getSerializedName() + ".tooltip"));
        } else if (type == RailgunModuleType.MAGNET) {
            tooltip.add(Component.translatable("ae2lt.phase.magnet_hint"));
        } else if (type == RailgunModuleType.EHV_BEAM) {
            tooltip.add(Component.translatable("ae2lt.railgun.ehv_beam.tooltip"));
        } else if (type == RailgunModuleType.OVERLOAD_EXECUTION) {
            tooltip.add(Component.translatable("ae2lt.railgun.percentage.tooltip"));
        }
    }
}
