package com.moakiee.ae2lt.menu.hub;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.Test;

final class DeviceHubModuleConfigContractTest {

    @Test
    void personalGearUsesPhaseSettingsWhileOwnedEntitiesKeepTheirOwnMenu() throws Exception {
        var root = Path.of("src/main/java/com/moakiee/ae2lt");
        var keys = Files.readString(root.resolve("client/hub/DeviceHubKeyMappings.java"));
        var host = Files.readString(root.resolve("menu/hub/DeviceHubHost.java"));
        var hub = Files.readString(root.resolve("ui/DeviceHubUi.java"));
        var screen = Files.readString(root.resolve("client/phase/PhaseScreen.java"));
        assertTrue(keys.contains("ArmorWearer.isOwnedBy(wearer, player)"));
        assertTrue(keys.contains("new OpenEntityDeviceHubPacket(wearer.getId())"));
        assertTrue(keys.contains("PhaseKeys.open()"));
        assertTrue(host.contains("PhaseSession.open(player, null, false)"));
        assertTrue(host.contains("DeviceHubUi.open(player, tab, wearer)"));
        assertFalse(hub.contains("PhaseKeys::open"));
        assertFalse(screen.contains("to_hub"));
    }

    @Test
    void hubSyncCarriesSelectedModuleConfigRowsWithoutLegacyPackets() throws Exception {
        String ui = Files.readString(Path.of(
                "src/main/java/com/moakiee/ae2lt/ui/DeviceHubUi.java"));

        assertTrue(ui.contains("selectedModuleIndex"));
        assertTrue(ui.contains("moduleConfigKeys"));
        assertTrue(ui.contains("moduleConfigEditable"));
        assertFalse(Files.exists(Path.of("src/main/java/com/moakiee/ae2lt/menu/hub/DeviceHubMenu.java")));
        assertFalse(Files.exists(Path.of("src/main/java/com/moakiee/ae2lt/client/hub/DeviceHubScreen.java")));
        assertFalse(Files.exists(Path.of("src/main/java/com/moakiee/ae2lt/network/hub/DeviceHubSyncPacket.java")));
        assertFalse(Files.exists(Path.of("src/main/java/com/moakiee/ae2lt/network/hub/DeviceHubActionPacket.java")));
    }

    @Test
    void hubHasGenericConfigCycleAction() throws Exception {
        String ui = Files.readString(Path.of(
                "src/main/java/com/moakiee/ae2lt/ui/DeviceHubUi.java"));

        assertTrue(ui.contains("ACTION_CYCLE_MODULE_CONFIG"));
        assertTrue(ui.contains("cycleSelectedModuleConfig"));
    }

    @Test
    void serverSessionKeepsSelectedModuleAlignedWithStatusSnapshot() throws Exception {
        String ui = Files.readString(Path.of(
                "src/main/java/com/moakiee/ae2lt/ui/DeviceHubUi.java"));

        assertTrue(ui.contains("selectedModuleIndex = status.selectedModuleIndex()"));
    }

    @Test
    void railgunGlobalSettingsOwnExecutionAndChargedSplashSwitches() throws Exception {
        String status = Files.readString(Path.of(
                "src/main/java/com/moakiee/ae2lt/menu/hub/DeviceStatusModel.java"));
        String ui = Files.readString(Path.of(
                "src/main/java/com/moakiee/ae2lt/ui/DeviceHubUi.java"));

        assertTrue(status.contains("settings.executionMode()"));
        assertTrue(status.contains("settings.chargedSplash()"));
        assertTrue(ui.contains("s.withExecutionMode(next)"));
        assertTrue(ui.contains("s.withChargedSplash(!s.chargedSplash())"));
        assertTrue(ui.contains("RAILGUN_SETTING_EXECUTION_MODE"));
        assertTrue(ui.contains("state.executionMode().translationKey()"));
        assertTrue(ui.contains("RAILGUN_SETTING_CHARGED_SPLASH"));
    }

    @Test
    void railgunChainDamageIsGlobalAndGatesBothFiringPaths() throws Exception {
        String ui = Files.readString(Path.of(
                "src/main/java/com/moakiee/ae2lt/ui/DeviceHubUi.java"));
        String fire = Files.readString(Path.of(
                "src/main/java/com/moakiee/ae2lt/logic/railgun/RailgunFireService.java"));
        String beam = Files.readString(Path.of(
                "src/main/java/com/moakiee/ae2lt/logic/railgun/RailgunBeamService.java"));

        assertTrue(ui.contains("RAILGUN_SETTING_CHAIN_DAMAGE"));
        assertTrue(fire.contains("if (settings.chainDamage())"));
        assertTrue(beam.contains("resolveChainFromPoint("));
        assertTrue(beam.contains("if (settings.chainDamage() && player.tickCount - s.lastChainTick >= chainThrottle)"));
    }

    @Test
    void settingsReuseTheModuleListsLeftScrollbarImplementation() throws Exception {
        String ui = Files.readString(Path.of(
                "src/main/java/com/moakiee/ae2lt/ui/DeviceHubUi.java"));
        int moduleListStart = ui.indexOf("moduleRows = new DeviceHubList<>(");
        int configListStart = ui.indexOf("configRows = new DeviceHubList<>(");
        int configHeaderStart = ui.indexOf("configHeader =", configListStart);
        assertTrue(moduleListStart >= 0 && configListStart > moduleListStart && configHeaderStart > configListStart);
        String moduleList = ui.substring(moduleListStart, configListStart);
        String configList = ui.substring(configListStart, configHeaderStart);

        assertTrue(ui.contains("private static final int CONFIG_ROW_X = MODULE_LIST_X"));
        assertTrue(moduleList.contains("SCROLL_X"));
        assertTrue(configList.contains("SCROLL_X"));
    }
}
