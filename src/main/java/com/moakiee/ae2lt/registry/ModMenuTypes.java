package com.moakiee.ae2lt.registry;

import com.moakiee.ae2lt.AE2LightningTech;
import com.moakiee.ae2lt.menu.OverloadDeviceWorkbenchMenu;
import com.moakiee.ae2lt.menu.OverloadedPatternProviderMenu;
import com.moakiee.ae2lt.menu.TianshuPatternEncodingTermMenu;
import com.moakiee.ae2lt.menu.TianshuWirelessPatternEncodingTermMenu;
import com.moakiee.ae2lt.menu.FrequencyMenu;
import com.moakiee.ae2lt.ui.DeviceHubUi;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.inventory.MenuType;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class ModMenuTypes {
    public static final DeferredRegister<MenuType<?>> MENU_TYPES =
            DeferredRegister.create(Registries.MENU, AE2LightningTech.MODID);

    public static final DeferredHolder<MenuType<?>, MenuType<com.lowdragmc.lowdraglib2.gui.holder.ModularUIContainerMenu>>
            REMOTE_MACHINE = MENU_TYPES.register("remote_machine", () -> com.moakiee.ae2lt.ui.RemoteMachineUi.TYPE);

    public static final DeferredHolder<MenuType<?>, MenuType<OverloadedPatternProviderMenu>>
            OVERLOADED_PATTERN_PROVIDER = MENU_TYPES.register(
                    "overloaded_pattern_provider",
                    () -> OverloadedPatternProviderMenu.TYPE);

    public static final DeferredHolder<MenuType<?>, MenuType<OverloadDeviceWorkbenchMenu>>
            OVERLOAD_DEVICE_WORKBENCH = MENU_TYPES.register(
                    "overload_device_workbench",
                    () -> OverloadDeviceWorkbenchMenu.TYPE);

    public static final DeferredHolder<MenuType<?>, MenuType<com.moakiee.ae2lt.menu.NetworkManagementMenu>>
            NETWORK_MANAGEMENT = MENU_TYPES.register("network_management", () -> com.moakiee.ae2lt.menu.NetworkManagementMenu.TYPE);

    public static final DeferredHolder<MenuType<?>, MenuType<FrequencyMenu>>
            FREQUENCY_MENU = MENU_TYPES.register(
                    "frequency_menu",
                    () -> FrequencyMenu.TYPE);

    public static final DeferredHolder<MenuType<?>, MenuType<com.lowdragmc.lowdraglib2.gui.holder.ModularUIContainerMenu>>
            DEVICE_HUB = MENU_TYPES.register(
                    "device_hub",
                    () -> DeviceHubUi.TYPE);

    public static final DeferredHolder<MenuType<?>, MenuType<TianshuPatternEncodingTermMenu>>
            TIANSHU_PATTERN_ENCODING_TERMINAL = MENU_TYPES.register(
                    "tianshu_pattern_encoding_terminal",
                    () -> TianshuPatternEncodingTermMenu.TYPE);

    public static final DeferredHolder<MenuType<?>, MenuType<TianshuWirelessPatternEncodingTermMenu>>
            TIANSHU_WIRELESS_PATTERN_ENCODING_TERMINAL = MENU_TYPES.register(
                    "wireless_tianshu_pattern_encoding_terminal",
                    () -> TianshuWirelessPatternEncodingTermMenu.TYPE);

    public static final DeferredHolder<MenuType<?>, MenuType<com.moakiee.ae2lt.menu.SmartFilterMenu>>
            SMART_FILTER = MENU_TYPES.register("smart_filter", () -> com.moakiee.ae2lt.menu.SmartFilterMenu.TYPE);

    private ModMenuTypes() {
    }

    public static final DeferredHolder<MenuType<?>, MenuType<com.moakiee.ae2lt.menu.TianshuCraftingTermMenu>>
            TIANSHU_CRAFTING_TERMINAL = MENU_TYPES.register("tianshu_crafting_terminal",
                    () -> com.moakiee.ae2lt.menu.TianshuCraftingTermMenu.TYPE);
    public static final DeferredHolder<MenuType<?>, MenuType<com.moakiee.ae2lt.menu.TianshuWirelessCraftingTermMenu>>
            TIANSHU_WIRELESS_CRAFTING_TERMINAL = MENU_TYPES.register("wireless_tianshu_crafting_terminal",
                    () -> com.moakiee.ae2lt.menu.TianshuWirelessCraftingTermMenu.TYPE);
}
