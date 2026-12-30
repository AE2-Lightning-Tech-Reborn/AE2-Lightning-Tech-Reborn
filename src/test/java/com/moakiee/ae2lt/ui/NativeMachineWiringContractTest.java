package com.moakiee.ae2lt.ui;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;

class NativeMachineWiringContractTest {
    private static final String MAIN = "src/main/java/com/moakiee/ae2lt/";
    private static String read(String relative) throws Exception {
        return Files.readString(Path.of(MAIN + relative));
    }

    @Test
    void assemblerUsesOnlyTheNativeMenu() throws Exception {
        assertTrue(read("block/PigmeeMolecularAssemblerBlock.java").contains("NativeUi.open(player, blockEntity)"));
        assertFalse(read("registry/ModMenuTypes.java").contains("PigmeeMolecularAssemblerMenu"));
        assertFalse(read("client/ModScreens.java").contains("PigmeeMolecularAssemblerScreen"));
    }

    @Test
    void nativeOnlyMachinesOpenWithoutAnAe2Fallback() throws Exception {
        for (String name : List.of("AtmosphericIonizer", "LightningCollector", "TeslaCoil", "LightningAssemblyChamber",
                "LightningSimulationChamber", "MiningFactory", "CrystalCatalyzer", "OverloadProcessingFactory",
                "OverloadedPowerSupply", "PigmeePatternProvider", "TianshuSeedStorage", "TianshuPatternStorage",
                "OverloadDeviceWorkbench")) {
            String entity = read("blockentity/" + name + "BlockEntity.java");
            assertTrue(entity.contains("NativeUi.open(player, this)"), name);
            assertFalse(entity.contains("NativeUi.enabled()"), name);
            assertFalse(read("registry/ModMenuTypes.java").contains(name + "Menu"), name);
            assertFalse(read("client/ModScreens.java").contains(name + "Screen"), name);
        }
    }

    @Test
    void ioPortUsesLdlibLocallyAndRemotely() throws Exception {
        String block = read("block/OverloadedIOPortBlock.java");
        assertTrue(block.contains("NativeUi.open(player, be)"));
        assertFalse(block.contains("MenuOpener"));
        assertTrue(read("logic/management/RemoteDeviceSession.java").contains("new RemoteMachineUi(locator).open(player)"));
        assertFalse(read("logic/management/RemoteDeviceMenus.java").contains("OverloadedIOPortMenu.TYPE"));
    }

    @Test
    void theOverloadedInterfaceReusesAe2FakeSlotsAndTheSharedStorageClickCode() throws Exception {
        String ui = read("ui/machine/OverloadedInterfaceUi.java");
        String slot = read("ui/NativeProxiedStorageSlot.java");
        String settings = read("ui/NativeInterfaceSettings.java");
        String entity = read("blockentity/OverloadedInterfaceBlockEntity.java");

        // Ghost cells are AE2's own FakeSlot; stock clicks and settings stay native on the same menu.
        assertTrue(ui.contains("new FakeSlot(wrapper, i)"));
        assertTrue(ui.contains("new NativeProxiedStorageSlot(proxy, index,"));
        assertTrue(slot.contains("ProxiedStorageClicks.pickup("));
        assertTrue(ui.contains("new NativeInterfaceSettings(ui, host)"));
        assertTrue(settings.contains("host.toggleSlotUnlimited(index)"));
        assertFalse(ui.contains("SetStockAmountMenu.open("));
        assertTrue(entity.contains("toggleSlotUnlimited"));
        assertTrue(entity.contains("NativeUi.open(player, this)"));
        assertTrue(entity.contains("instanceof com.moakiee.ae2lt.logic.management.RemoteDeviceLocator"));
        assertFalse(entity.contains("MenuOpener.open(OverloadedInterfaceMenu.TYPE"));
        assertTrue(ui.contains("ui.onServerRootEvent(UIEvents.MOUSE_WHEEL"));
    }

    @Test
    void craftAmountScreenUsesOnlyLdlibWithoutLegacyNumberEntryFallback() throws Exception {
        String mixin = read("mixin/client/BigCraftAmountScreenMixin.java");
        String mixinsJson = Files.readString(Path.of("src/main/resources/ae2lt.mixins.json"));

        assertTrue(mixin.contains("AE2LtCraftAmountScreen"));
        assertFalse(mixinsJson.contains("BigNumberEntryWidgetMixin"));
        assertFalse(Files.exists(Path.of(MAIN + "mixin/client/BigNumberEntryWidgetMixin.java")));
        assertFalse(Files.exists(Path.of(MAIN + "client/widgets/BigNumberEntry.java")));
    }

    @Test
    void patternEncoderUsesHeldItemNativeLdlibWithoutAe2MenuOrDummyPreviewSlots() throws Exception {
        String item = read("item/OverloadPatternEncoderItem.java");
        String ui = read("ui/machine/OverloadPatternEncoderUi.java");

        assertTrue(item.contains("implements HeldItemUIMenuType.HeldItemUI"));
        assertTrue(item.contains("HeldItemUIMenuType.openUI("));
        assertFalse(item.contains("MenuOpener"));
        assertTrue(ui.contains("ui.syncTag(session::writeEntries)"));
        assertFalse(Files.exists(Path.of(MAIN + "menu/OverloadPatternEncoderMenu.java")));
        assertFalse(Files.exists(Path.of(MAIN + "menu/OverloadPatternEncoderHost.java")));
        assertFalse(Files.exists(Path.of(MAIN + "client/machine/OverloadPatternEncoderScreen.java")));
    }

    @Test
    void nativeMenusAreDefaultAndThePublicFrequencyApiIsUntouched() throws Exception {
        String nativeUi = read("ui/NativeUi.java");
        assertFalse(nativeUi.contains("ae2lt.nativeMenus"));
        assertFalse(nativeUi.contains("legacyMenus"));

        // The frozen public API still describes AE2 menus; only the internal packet gained a reusable entry.
        String marker = read("api/frequency/FrequencyBindingMenuHost.java");
        assertTrue(marker.contains("public interface FrequencyBindingMenuHost {"));
        String packet = read("network/OpenFrequencyMenuPacket.java");
        assertTrue(packet.contains("player.containerMenu instanceof AEBaseMenu parentMenu"));
        assertTrue(packet.contains("public static void openForHost("));
    }

    @Test
    void nativeUiBuilderResolvesPositionsFromTheAe2StyleOnTheClientOnly() throws Exception {
        String builder = read("ui/MachineUiBuilder.java");
        assertTrue(builder.contains("NativeUiClient.slotPosition("));
        assertTrue(builder.contains("addServerEventListener(UIEvents.MOUSE_DOWN"));
        // Client-only classes stay out of the server-safe builder.
        assertFalse(builder.contains("import com.moakiee.ae2lt.client.ldlib.LdlibScreens"));
    }

    @Test
    void theOutputConfigurationIsASecondPageOfTheSameUiAndEscapeStepsBackFirst() throws Exception {
        String builder = read("ui/MachineUiBuilder.java");
        String page = read("ui/NativeOutputPage.java");
        String client = read("ui/NativeUiClient.java");

        assertTrue(builder.contains("shouldCloseOnEsc(false)"));
        assertTrue(page.contains("builder.showOutputPage(false)"));
        assertTrue(client.contains("builder.outputPageShown()"));
    }
}
