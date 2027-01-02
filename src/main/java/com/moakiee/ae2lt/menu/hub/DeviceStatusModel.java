package com.moakiee.ae2lt.menu.hub;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;

import com.moakiee.ae2lt.config.AE2LTCommonConfig;
import com.moakiee.ae2lt.item.railgun.RailgunModuleStorage;
import com.moakiee.ae2lt.item.railgun.RailgunModuleType;
import com.moakiee.ae2lt.item.railgun.RailgunExecutionMode;
import com.moakiee.ae2lt.item.railgun.RailgunSettings;
import com.moakiee.ae2lt.item.railgun.RailgunStructuralCore;
import com.moakiee.ae2lt.logic.energy.AppFluxBridge;
import com.moakiee.ae2lt.logic.railgun.RailgunBinding;
import com.moakiee.ae2lt.logic.railgun.RailgunEnergyBuffer;
import com.moakiee.ae2lt.celestweave.ArmorEnergyBuffer;
import com.moakiee.ae2lt.celestweave.BaseCelestweaveArmorItem;
import com.moakiee.ae2lt.celestweave.CelestweaveArmorState;
import com.moakiee.ae2lt.celestweave.module.CelestweaveArmorSubmoduleOptionUi;
import com.moakiee.ae2lt.device.network.ArmorNetworkBinding;
import com.moakiee.ae2lt.registry.ModDataComponents;
import com.moakiee.ae2lt.registry.ModItems;
import com.moakiee.ae2lt.tiangong.Form;
import com.moakiee.ae2lt.tiangong.TiangongItem;

/**
 * Immutable snapshot of a device's current status, built server-side and synced to the client.
 */
public record DeviceStatusModel(
        String displayName,
        boolean hasCore, boolean powered,
        List<ModuleInfo> modules,
        int selectedModuleIndex,
        List<ModuleConfigInfo> moduleConfigs,
        boolean terrainDestruction, boolean pvp, boolean soundEnabled,
        boolean chainDamage, RailgunExecutionMode executionMode, boolean chargedSplash, boolean ehvBeamEnabled
) {
    public static final String RAILGUN_OVERLOAD_MODULE_KEY =
            "ae2lt.device_hub.module.railgun.overload_execution";
    public static final String RAILGUN_MULTIDIMENSIONAL_MODULE_KEY =
            "ae2lt.device_hub.module.railgun.multidimensional_execution";

    public record ModuleInfo(String nameKey, int count, boolean enabled) {
    }

    public record ModuleConfigInfo(String key, String label, String value, boolean editable) {
    }

    public static final DeviceStatusModel EMPTY = new DeviceStatusModel(
            "", false, false, List.of(), -1, List.of(), false, false, false,
            false, RailgunExecutionMode.NORMAL, false, false);

    /** Build status snapshot from an armor stack worn by the player. */
    public static DeviceStatusModel fromArmorStack(ItemStack armor, LivingEntity player) {
        return fromArmorStack(armor, player, 0);
    }

    /** Build status snapshot from an armor stack worn by the player. */
    public static DeviceStatusModel fromArmorStack(ItemStack armor, LivingEntity player, int selectedModuleIndex) {
        if (armor == null || armor.isEmpty() || !(armor.getItem() instanceof BaseCelestweaveArmorItem armorItem)) {
            return EMPTY;
        }
        String name = armor.getHoverName().getString();

        var resolve = ArmorNetworkBinding.INSTANCE.resolve(armor, player);
        boolean gridReachable = resolve.success();
        boolean appFlux = AppFluxBridge.isAvailable();

        long stored = ArmorEnergyBuffer.read(armor, player.level().registryAccess());

        var snapshot = CelestweaveArmorState.snapshot(player, armor, player.level().registryAccess(), true);
        boolean powered = DeviceHubDisplayRules.powerAvailable(stored, gridReachable, appFlux);

        List<ModuleInfo> modules = new ArrayList<>();
        for (var entry : CelestweaveArmorState.collectInstalledSubmoduleEntries(armor, player.level().registryAccess())) {
            var sub = entry.submodule();
            modules.add(new ModuleInfo(sub.nameKey(), entry.count(), CelestweaveArmorState.isSubmoduleEnabled(armor, sub)));
        }
        int clampedModuleIndex = modules.isEmpty()
                ? -1
                : Math.max(0, Math.min(modules.size() - 1, selectedModuleIndex));
        List<ModuleConfigInfo> moduleConfigs = moduleConfigs(armor, player, clampedModuleIndex);

        return new DeviceStatusModel(
                name, snapshot.hasCore(), powered, modules, clampedModuleIndex, moduleConfigs, false, false, false,
                false, RailgunExecutionMode.NORMAL, false, false);
    }

    /** Build status snapshot from a railgun stack held by the player. */
    public static DeviceStatusModel fromRailgunStack(ItemStack railgun, ServerPlayer player) {
        return fromRailgunStack(railgun, player, -1);
    }

    /** Build status snapshot from a railgun stack held by the player. */
    public static DeviceStatusModel fromRailgunStack(
            ItemStack railgun,
            ServerPlayer player,
            int selectedModuleIndex) {
        if (railgun == null || railgun.isEmpty()) {
            return EMPTY;
        }
        String name = railgun.getHoverName().getString();

        var resolve = RailgunBinding.resolve(railgun, player);
        boolean gridReachable = resolve.success();
        boolean appFlux = AppFluxBridge.isAvailable();

        long stored = RailgunEnergyBuffer.read(railgun);

        boolean powered = DeviceHubDisplayRules.powerAvailable(stored, gridReachable, appFlux);

        var entries = RailgunModuleStorage.effective(railgun);
        var melee = railgun.getItem() instanceof TiangongItem && Form.of(railgun) != Form.RAILGUN
                ? TiangongItem.settings(railgun).melee() : null;
        RailgunSettings settings = ModDataComponents.RAILGUN_SETTINGS.getOrDefault(railgun, RailgunSettings.DEFAULT);
        boolean execution = settings.executionMode() != RailgunExecutionMode.OFF;
        boolean hasStructuralCore = RailgunStructuralCore.hasCore(railgun);
        List<ModuleInfo> modules = new ArrayList<>();
        if (RailgunModuleStorage.canCharge(railgun)) {
            modules.add(new ModuleInfo(ModItems.MODULE_CHARGE.get().getDescriptionId(), 1, true));
        }
        if (entries.getCount(RailgunModuleType.LIGHTNING_COMPENSATION) > 0) {
            modules.add(new ModuleInfo(ModItems.MODULE_LIGHTNING_COMPENSATION.get().getDescriptionId(), 1, true));
        }
        int range = entries.getCount(RailgunModuleType.DISTANCE);
        if (range > 0) modules.add(new ModuleInfo(ModItems.MODULE_DISTANCE.get().getDescriptionId(), range, true));
        if (entries.computeCount() > 0) {
            modules.add(new ModuleInfo(
                    "ae2lt.device_hub.module.railgun.compute",
                    entries.computeCount(),
                    melee == null || melee.compute()));
        }
        if (entries.accelerationCount() > 0) {
            modules.add(new ModuleInfo(
                    "ae2lt.device_hub.module.railgun.acceleration",
                    entries.accelerationCount(),
                    melee == null || melee.acceleration()));
        }
        if (entries.hasOverloadExecution()) {
            modules.add(new ModuleInfo(
                    RAILGUN_OVERLOAD_MODULE_KEY,
                    1,
                    execution));
        }
        if (entries.hasMultidimensionalExecution()) {
            modules.add(new ModuleInfo(
                    RAILGUN_MULTIDIMENSIONAL_MODULE_KEY,
                    1,
                    execution));
        }

        if (entries.hasEhvBeam()) {
            modules.add(new ModuleInfo("ae2lt.device_hub.module.railgun.ehv_beam", 1, settings.ehvBeamEnabled()));
        }
        boolean terrainAllowed = AE2LTCommonConfig.railgunTerrainDestructionEnabled();
        return new DeviceStatusModel(
                name, hasStructuralCore, powered, modules, -1, List.of(),
                terrainAllowed && settings.terrainDestruction(), settings.pvp(), settings.soundEnabled(),
                settings.chainDamage(), entries.hasMultidimensionalExecution()
                        ? settings.executionMode().forMultidimensional() : settings.executionMode(),
                settings.chargedSplash(), entries.hasEhvBeam() && settings.ehvBeamEnabled());
    }

    private static List<ModuleConfigInfo> moduleConfigs(ItemStack armor, LivingEntity player, int selectedModuleIndex) {
        var submodules = CelestweaveArmorState.collectSubmodules(armor, player.level().registryAccess());
        if (selectedModuleIndex < 0 || selectedModuleIndex >= submodules.size()) {
            return List.of();
        }
        var submodule = submodules.get(selectedModuleIndex);
        return submodule.getConfigUI(armor).stream()
                .filter(option -> submodule.supportsOption(player, option.key()))
                .map(DeviceStatusModel::moduleConfigInfo)
                .toList();
    }

    private static ModuleConfigInfo moduleConfigInfo(CelestweaveArmorSubmoduleOptionUi option) {
        return new ModuleConfigInfo(
                option.key(),
                option.label().getString(),
                option.value().getString(),
                option.editable());
    }
}
