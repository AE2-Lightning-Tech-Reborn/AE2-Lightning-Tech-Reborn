package com.moakiee.ae2lt.client;

import com.moakiee.ae2lt.client.machine.PigmeeSynthesisStationScreen;
import com.moakiee.ae2lt.client.provider.OverloadedPatternProviderScreen;
import com.moakiee.ae2lt.client.tianshu.TianshuCraftingTermScreen;
import com.moakiee.ae2lt.client.tianshu.TianshuPatternEncodingTermScreen;
import com.moakiee.ae2lt.client.tianshu.TianshuWirelessCraftingTermScreen;
import com.moakiee.ae2lt.client.tianshu.TianshuWirelessPatternEncodingTermScreen;

import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RegisterMenuScreensEvent;

import appeng.client.gui.style.StyleManager;

import com.moakiee.ae2lt.AE2LightningTech;
import com.moakiee.ae2lt.client.gui.FrequencyScreen;
import com.moakiee.ae2lt.menu.FrequencyMenu;
import com.moakiee.ae2lt.menu.OverloadedPatternProviderMenu;
import com.moakiee.ae2lt.menu.PigmeeSynthesisStationMenu;
import com.moakiee.ae2lt.menu.TianshuPatternEncodingTermMenu;
import com.moakiee.ae2lt.menu.TianshuWirelessPatternEncodingTermMenu;
import com.moakiee.ae2lt.ui.DeviceHubUi;

/**
 * Client event: binds MenuType to Screen.
 */
@EventBusSubscriber(modid = AE2LightningTech.MODID, bus = EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public class ModScreens {

    @SubscribeEvent
    public static void registerScreens(RegisterMenuScreensEvent event) {
        event.register(com.moakiee.ae2lt.registry.ModMenuTypes.REMOTE_MACHINE.get(),
                com.lowdragmc.lowdraglib2.gui.holder.ModularUIContainerScreen::new);
        event.register(OverloadedPatternProviderMenu.TYPE, ModScreens::createOverloadedPatternProviderScreen);
        event.register(PigmeeSynthesisStationMenu.TYPE, ModScreens::createPigmeeSynthesisStationScreen);
        event.register(FrequencyMenu.TYPE, FrequencyScreen::new);
        event.register(com.moakiee.ae2lt.menu.NetworkManagementMenu.TYPE, ModScreens::createNetworkManagementScreen);
        event.register(DeviceHubUi.TYPE, com.lowdragmc.lowdraglib2.gui.holder.ModularUIContainerScreen::new);
        event.register(TianshuPatternEncodingTermMenu.TYPE, ModScreens::createTianshuPatternEncodingTermScreen);
        event.register(com.moakiee.ae2lt.menu.TianshuCraftingTermMenu.TYPE, ModScreens::createTianshuCraftingTermScreen);
        event.register(com.moakiee.ae2lt.menu.TianshuWirelessCraftingTermMenu.TYPE, ModScreens::createTianshuWirelessCraftingTermScreen);
        event.register(TianshuWirelessPatternEncodingTermMenu.TYPE,
                ModScreens::createTianshuWirelessPatternEncodingTermScreen);
    }

    private static com.moakiee.ae2lt.client.gui.NetworkManagementScreen createNetworkManagementScreen(
            com.moakiee.ae2lt.menu.NetworkManagementMenu menu, Inventory inventory, Component title) {
        return new com.moakiee.ae2lt.client.gui.NetworkManagementScreen(menu, inventory, title,
                StyleManager.loadStyleDoc("/screens/network_management.json"));
    }

    private static TianshuCraftingTermScreen<com.moakiee.ae2lt.menu.TianshuCraftingTermMenu> createTianshuCraftingTermScreen(
            com.moakiee.ae2lt.menu.TianshuCraftingTermMenu menu, Inventory inventory, Component title) {
        return new TianshuCraftingTermScreen<>(menu, inventory, title,
                StyleManager.loadStyleDoc("/screens/terminals/tianshu_crafting_terminal.json"));
    }

    private static TianshuWirelessCraftingTermScreen<com.moakiee.ae2lt.menu.TianshuWirelessCraftingTermMenu> createTianshuWirelessCraftingTermScreen(
            com.moakiee.ae2lt.menu.TianshuWirelessCraftingTermMenu menu, Inventory inventory, Component title) {
        if (net.neoforged.fml.ModList.get().isLoaded("ae2wtlib")) {
            var style = StyleManager.loadStyleDoc("/screens/wireless_tianshu_enhanced_crafting_terminal.json");
            return new com.moakiee.ae2lt.integration.ae2wtlib.client.TianshuEnhancedWirelessCraftingScreen(menu, inventory, title, style);
        }
        var style = StyleManager.loadStyleDoc("/screens/wireless_tianshu_crafting_terminal.json");
        return new TianshuWirelessCraftingTermScreen<>(menu, inventory, title, style);
    }

    private static TianshuPatternEncodingTermScreen<TianshuPatternEncodingTermMenu> createTianshuPatternEncodingTermScreen(
            TianshuPatternEncodingTermMenu menu, Inventory inv, Component title) {
        var style = StyleManager.loadStyleDoc("/screens/terminals/tianshu_pattern_encoding_terminal.json");
        return new TianshuPatternEncodingTermScreen(menu, inv, title, style);
    }

    private static TianshuWirelessPatternEncodingTermScreen createTianshuWirelessPatternEncodingTermScreen(
            TianshuWirelessPatternEncodingTermMenu menu, Inventory inv, Component title) {
        var style = StyleManager.loadStyleDoc(
                "/screens/wireless_tianshu_pattern_encoding_terminal.json");
        return new TianshuWirelessPatternEncodingTermScreen(menu, inv, title, style);
    }

    private static OverloadedPatternProviderScreen<OverloadedPatternProviderMenu> createOverloadedPatternProviderScreen(
            OverloadedPatternProviderMenu menu, Inventory inv, Component title) {
        var style = StyleManager.loadStyleDoc("/screens/overloaded_pattern_provider.json");
        return new OverloadedPatternProviderScreen(menu, inv, title, style);
    }

    private static PigmeeSynthesisStationScreen createPigmeeSynthesisStationScreen(
            PigmeeSynthesisStationMenu menu, Inventory inv, Component title) {
        var style = StyleManager.loadStyleDoc("/screens/pigmee_synthesis_station.json");
        style.getTerminalStyle().setSupportsAutoCrafting(false);
        return new PigmeeSynthesisStationScreen(menu, inv, title, style);
    }
}
