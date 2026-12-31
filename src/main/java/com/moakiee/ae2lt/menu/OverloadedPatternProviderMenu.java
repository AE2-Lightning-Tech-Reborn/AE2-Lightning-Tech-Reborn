package com.moakiee.ae2lt.menu;

import java.util.List;

import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

import appeng.api.config.Settings;
import appeng.api.config.YesNo;
import appeng.api.upgrades.IUpgradeInventory;
import appeng.helpers.patternprovider.PatternProviderLogicHost;
import appeng.menu.SlotSemantics;
import appeng.menu.slot.AppEngSlot;
import appeng.menu.guisync.GuiSync;
import appeng.menu.implementations.MenuTypeBuilder;
import appeng.menu.implementations.PatternProviderMenu;

import com.moakiee.ae2lt.api.pattern.PatternProviderUiProfile;
import com.moakiee.ae2lt.api.patternprovider.PatternSlotPages;
import com.moakiee.ae2lt.AE2LightningTech;
import com.moakiee.ae2lt.blockentity.OverloadedPatternProviderBlockEntity;
import com.moakiee.ae2lt.blockentity.OverloadedPatternProviderBlockEntity.BlockingMode;
import com.moakiee.ae2lt.blockentity.OverloadedPatternProviderBlockEntity.ProviderMode;
import com.moakiee.ae2lt.blockentity.OverloadedPatternProviderBlockEntity.ReturnMode;
import com.moakiee.ae2lt.blockentity.OverloadedPatternProviderBlockEntity.WirelessDispatchMode;
import com.moakiee.ae2lt.blockentity.OverloadedPatternProviderBlockEntity.WirelessSpeedMode;
import com.moakiee.ae2lt.logic.provider.OverloadedPatternProviderLogic;
import com.moakiee.ae2lt.registry.LiquidExperience;

public class OverloadedPatternProviderMenu extends PatternProviderMenu implements FrequencyBindingMenu {

    public static final MenuType<OverloadedPatternProviderMenu> TYPE = MenuTypeBuilder
            .create((id, playerInventory, host) ->
                    new OverloadedPatternProviderMenu(id, playerInventory, host), PatternProviderLogicHost.class)
            .buildUnregistered(Identifier.fromNamespaceAndPath(
                    AE2LightningTech.MODID, "overloaded_pattern_provider"));

    private static final int PROFILE_PACKAGED = 1;
    private static final int PROFILE_MODE_SWITCH = 1 << 1;
    private static final int PROFILE_FILTERED_IMPORT = 1 << 2;
    private static final int PROFILE_WIRELESS_TUNING = 1 << 3;
    private static final int PROFILE_BLOCKING_MODE = 1 << 4;
    private static final int DEFAULT_PROFILE_FLAGS = PROFILE_MODE_SWITCH
            | PROFILE_FILTERED_IMPORT
            | PROFILE_WIRELESS_TUNING
            | PROFILE_BLOCKING_MODE;

    // Keep AE2LT fields in a dedicated high range. Pattern-provider addons commonly
    // inject low IDs into PatternProviderMenu (ExtendedAE Plus uses 20 and 21).
    @GuiSync(22000)
    public int providerMode;

    @GuiSync(22001)
    public int returnMode;

    @GuiSync(22002)
    public int filteredImport;

    @GuiSync(22003)
    public int wirelessDispatchMode;

    @GuiSync(22006)
    public int wirelessSpeedMode;

    @GuiSync(22007)
    public int uiProfileFlags = DEFAULT_PROFILE_FLAGS;

    @GuiSync(22008)
    public String titleTranslationKey = PatternProviderUiProfile.DEFAULT_TITLE_TRANSLATION_KEY;

    /** 0 = off, 1 = normal blocking, 2 = allow the same pattern. */
    @GuiSync(22009)
    public int blockingMode;

    @GuiSync(22010)
    public int adaptiveBatchEnabled;

    @GuiSync(22011)
    public int machineParallelism = 1;

    @GuiSync(22012)
    public int machineAdaptationEnabled = 1;

    @GuiSync(22004)
    public int currentPage;

    @GuiSync(22005)
    public int totalPages;

    private final PatternProviderLogicHost host;
    private final PatternSlotPages patternPages;

    private final IUpgradeInventory providerUpgrades;

    public IUpgradeInventory getProviderUpgrades() { return providerUpgrades; }

    @GuiSync(22013) public long vacuumState = -1;
    public void vacuum(int action) {
        if (isClientSide()) { sendClientAction(new appeng.menu.guisync.ClientActionKey<Integer>("vacuum"), action); return; }
        if (!(host instanceof OverloadedPatternProviderBlockEntity be) || !isValidMenu() || !stillValid(getPlayer())
                || getPlayer().containerMenu != this || getPlayer().isSpectator() || !be.hasVacuum()) return;
        if (be.vacuum.action(action)) {
            be.saveChanges();
            be.markForUpdate();
        }
    }

    public OverloadedPatternProviderMenu(int id, Inventory playerInventory, PatternProviderLogicHost host) {
        this(TYPE, id, playerInventory, host);
    }

    protected OverloadedPatternProviderMenu(MenuType<? extends OverloadedPatternProviderMenu> menuType,
                                            int id,
                                            Inventory playerInventory,
                                            PatternProviderLogicHost host) {
        super(menuType, id, playerInventory, host);
        this.host = host;
        if (host instanceof OverloadedPatternProviderBlockEntity device) {
            providerUpgrades = device.getUpgrades();
            if (getSlots(SlotSemantics.UPGRADE).stream().noneMatch(
                    slot -> slot instanceof AppEngSlot aeSlot && aeSlot.getInventory() == providerUpgrades)) {
                setupUpgrades(providerUpgrades);
            }
            registerClientAction(new appeng.menu.guisync.ClientActionKey<Integer>("vacuum"), net.minecraft.network.codec.ByteBufCodecs.VAR_INT, this::vacuum);
        } else {
            providerUpgrades = null;
        }

        registerClientAction(new appeng.menu.guisync.ClientActionKey<Void>("toggleMode"), this::toggleMode);
        registerClientAction(new appeng.menu.guisync.ClientActionKey<Void>("toggleAutoReturn"), this::toggleAutoReturn);
        registerClientAction(new appeng.menu.guisync.ClientActionKey<Void>("toggleWirelessDispatchMode"), this::toggleWirelessDispatchMode);
        registerClientAction(new appeng.menu.guisync.ClientActionKey<Void>("toggleWirelessSpeedMode"), this::toggleWirelessSpeedMode);
        registerClientAction(new appeng.menu.guisync.ClientActionKey<Void>("toggleFilteredImport"), this::toggleFilteredImport);
        registerClientAction(new appeng.menu.guisync.ClientActionKey<Void>("toggleMachineAdaptation"), this::toggleMachineAdaptation);
        registerClientAction(new appeng.menu.guisync.ClientActionKey<Void>("toggleAdaptiveBatch"), this::toggleAdaptiveBatch);
        registerClientAction(new appeng.menu.guisync.ClientActionKey<Integer>("setMachineParallelism"), net.minecraft.network.codec.ByteBufCodecs.VAR_INT, this::setMachineParallelism);
        registerClientAction(new appeng.menu.guisync.ClientActionKey<Void>("cycleBlockingMode"), this::cycleBlockingMode);
        registerClientAction(new appeng.menu.guisync.ClientActionKey<Void>("nextPage"), this::nextPage);
        registerClientAction(new appeng.menu.guisync.ClientActionKey<Void>("prevPage"), this::prevPage);

        patternPages = new PatternSlotPages(getSlots(SlotSemantics.ENCODED_PATTERN));
        showPage(0);
    }

    @Override
    protected List<Slot> getQuickMoveDestinationSlots(ItemStack stack, boolean fromPlayer) {
        // Keep spare cards out of the return inventory even when all upgrade slots are full.
        if (fromPlayer && providerUpgrades != null && providerUpgrades.getMaxInstalled(stack.getItem()) > 0) {
            return getSlots(SlotSemantics.UPGRADE).stream()
                    .filter(slot -> isValidQuickMoveDestination(slot, stack, true)).toList();
        }
        return super.getQuickMoveDestinationSlots(stack, fromPlayer);
    }

    public void showPage(int page) {
        patternPages.showPage(page);
    }

    @Override
    public void broadcastChanges() {
        if (isServerSide() && host instanceof OverloadedPatternProviderBlockEntity be) {
            vacuumState = be.vacuum.status(be.hasVacuum(), be.vacuumAllows(LiquidExperience.key()));
            providerMode = be.getProviderMode().ordinal();
            returnMode = be.getReturnMode().ordinal();
            filteredImport = be.isFilteredImport() ? 1 : 0;
            machineAdaptationEnabled = be.isMachineAdaptationEnabled() ? 1 : 0;
            wirelessDispatchMode = be.getWirelessDispatchMode().ordinal();
            wirelessSpeedMode = be.getWirelessSpeedMode().ordinal();
            blockingMode = getBlockingState(be);
            adaptiveBatchEnabled = be.isAdaptiveBatchEnabled() ? 1 : 0;
            machineParallelism = be.getMachineParallelism();
            syncUiProfile(be);
            var logic = (OverloadedPatternProviderLogic) be.getLogic();
            currentPage = logic.getCurrentPage();
            totalPages = logic.getTotalPages();
            logic.syncReturnPageViewFromFull();
        }
        showPage(currentPage);
        super.broadcastChanges();
    }

    // -- Server-side action handlers --

    private void toggleMode() {
        if (isServerSide() && host instanceof OverloadedPatternProviderBlockEntity be) {
            if (!isModeSwitchVisible(be)) return;
            var current = be.getProviderMode();
            be.setProviderMode(current == ProviderMode.NORMAL ? ProviderMode.WIRELESS : ProviderMode.NORMAL);
        }
    }

    private void toggleAutoReturn() {
        if (isServerSide() && host instanceof OverloadedPatternProviderBlockEntity be) {
            var values = ReturnMode.values();
            var current = be.getReturnMode();
            be.setReturnMode(values[(current.ordinal() + 1) % values.length]);
        }
    }

    private void toggleWirelessDispatchMode() {
        if (isServerSide() && host instanceof OverloadedPatternProviderBlockEntity be) {
            if (!isWirelessTuningVisible(be)) return;
            var values = WirelessDispatchMode.values();
            var current = be.getWirelessDispatchMode();
            be.setWirelessDispatchMode(values[(current.ordinal() + 1) % values.length]);
        }
    }

    private void toggleWirelessSpeedMode() {
        if (isServerSide() && host instanceof OverloadedPatternProviderBlockEntity be) {
            if (!isWirelessTuningVisible(be)) return;
            var values = WirelessSpeedMode.values();
            var current = be.getWirelessSpeedMode();
            be.setWirelessSpeedMode(values[(current.ordinal() + 1) % values.length]);
        }
    }

    private void toggleMachineAdaptation() {
        if (isServerSide() && host instanceof OverloadedPatternProviderBlockEntity be) {
            be.setMachineAdaptationEnabled(!be.isMachineAdaptationEnabled());
        }
    }

    public void clientToggleMachineAdaptation() {
        sendClientAction(new appeng.menu.guisync.ClientActionKey<Void>("toggleMachineAdaptation"));
    }

    public boolean isMachineAdaptationEnabled() {
        return machineAdaptationEnabled != 0;
    }

    private void toggleFilteredImport() {
        if (isServerSide() && host instanceof OverloadedPatternProviderBlockEntity be) {
            if (!isFilteredImportVisible(be)) return;
            be.setFilteredImport(!be.isFilteredImport());
        }
    }

    private void setMachineParallelism(int value) {
        if (isServerSide() && host instanceof OverloadedPatternProviderBlockEntity be) {
            if (!isWirelessTuningVisible(be)) return;
            be.setMachineParallelism(value);
        }
    }

    public void clientSetMachineParallelism(int value) {
        sendClientAction(new appeng.menu.guisync.ClientActionKey<>("setMachineParallelism"), value);
    }

    private void toggleAdaptiveBatch() {
        if (isServerSide() && host instanceof OverloadedPatternProviderBlockEntity be) {
            be.setAdaptiveBatchEnabled(!be.isAdaptiveBatchEnabled());
        }
    }

    private void cycleBlockingMode() {
        if (isServerSide() && host instanceof OverloadedPatternProviderBlockEntity be) {
            if (!isBlockingModeVisible(be)) return;
            int next = (getBlockingState(be) + 1) % 3;
            var logic = be.getLogic();
            logic.getConfigManager().putSetting(
                    Settings.BLOCKING_MODE,
                    next == 0 ? YesNo.NO : YesNo.YES);
            be.setBlockingMode(next == 2 ? BlockingMode.SAME_PATTERN : BlockingMode.NORMAL);
        }
    }

    private static int getBlockingState(OverloadedPatternProviderBlockEntity be) {
        if (!be.getLogic().isBlocking()) {
            return 0;
        }
        return be.getBlockingMode() == BlockingMode.SAME_PATTERN ? 2 : 1;
    }

    private void syncUiProfile(OverloadedPatternProviderBlockEntity be) {
        var profile = be instanceof PatternProviderUiProfile uiProfile ? uiProfile : null;
        int flags = 0;
        if (profile != null && profile.ae2lt$isPackagedProviderUi()) flags |= PROFILE_PACKAGED;
        if (profile == null || profile.ae2lt$isModeSwitchVisible()) flags |= PROFILE_MODE_SWITCH;
        if (profile == null || profile.ae2lt$isFilteredImportVisible()) flags |= PROFILE_FILTERED_IMPORT;
        if (profile == null || profile.ae2lt$isWirelessTuningVisible()) flags |= PROFILE_WIRELESS_TUNING;
        if (profile == null || profile.ae2lt$isBlockingModeVisible()) flags |= PROFILE_BLOCKING_MODE;
        uiProfileFlags = flags;
        titleTranslationKey = profile == null
                ? PatternProviderUiProfile.DEFAULT_TITLE_TRANSLATION_KEY
                : profile.ae2lt$titleTranslationKey();
        if (titleTranslationKey == null || titleTranslationKey.isBlank()) {
            titleTranslationKey = PatternProviderUiProfile.DEFAULT_TITLE_TRANSLATION_KEY;
        }
    }

    private static boolean isModeSwitchVisible(OverloadedPatternProviderBlockEntity be) {
        return !(be instanceof PatternProviderUiProfile profile) || profile.ae2lt$isModeSwitchVisible();
    }

    private static boolean isFilteredImportVisible(OverloadedPatternProviderBlockEntity be) {
        return !(be instanceof PatternProviderUiProfile profile) || profile.ae2lt$isFilteredImportVisible();
    }

    private static boolean isWirelessTuningVisible(OverloadedPatternProviderBlockEntity be) {
        return !(be instanceof PatternProviderUiProfile profile) || profile.ae2lt$isWirelessTuningVisible();
    }

    private static boolean isBlockingModeVisible(OverloadedPatternProviderBlockEntity be) {
        return !(be instanceof PatternProviderUiProfile profile) || profile.ae2lt$isBlockingModeVisible();
    }

    private void nextPage() {
        if (isServerSide() && host instanceof OverloadedPatternProviderBlockEntity be) {
            var logic = (OverloadedPatternProviderLogic) be.getLogic();
            logic.setCurrentPage(logic.getCurrentPage() + 1);
        }
    }

    private void prevPage() {
        if (isServerSide() && host instanceof OverloadedPatternProviderBlockEntity be) {
            var logic = (OverloadedPatternProviderLogic) be.getLogic();
            logic.setCurrentPage(logic.getCurrentPage() - 1);
        }
    }

    // -- Public forwarding methods for Screen button callbacks --

    public void clientToggleMode() {
        sendClientAction(new appeng.menu.guisync.ClientActionKey<Void>("toggleMode"));
    }

    public void clientToggleAutoReturn() {
        sendClientAction(new appeng.menu.guisync.ClientActionKey<Void>("toggleAutoReturn"));
    }

    public void clientToggleWirelessDispatchMode() {
        sendClientAction(new appeng.menu.guisync.ClientActionKey<Void>("toggleWirelessDispatchMode"));
    }

    public void clientToggleWirelessSpeedMode() {
        sendClientAction(new appeng.menu.guisync.ClientActionKey<Void>("toggleWirelessSpeedMode"));
    }

    public void clientToggleFilteredImport() {
        sendClientAction(new appeng.menu.guisync.ClientActionKey<Void>("toggleFilteredImport"));
    }

    public void clientToggleAdaptiveBatch() {
        sendClientAction(new appeng.menu.guisync.ClientActionKey<Void>("toggleAdaptiveBatch"));
    }

    public void clientCycleBlockingMode() {
        sendClientAction(new appeng.menu.guisync.ClientActionKey<Void>("cycleBlockingMode"));
    }

    // -- Client helpers --

    public boolean isWirelessMode() {
        return providerMode == ProviderMode.WIRELESS.ordinal();
    }

    public boolean isAutoReturnEnabled() {
        return returnMode != ReturnMode.OFF.ordinal();
    }

    public int getReturnModeOrdinal() {
        return returnMode;
    }

    public boolean isFilteredImport() {
        return isFilteredImportVisible() && filteredImport != 0;
    }

    public boolean isEvenDistributionMode() {
        return wirelessDispatchMode == WirelessDispatchMode.EVEN_DISTRIBUTION.ordinal();
    }

    public boolean isFastSpeedMode() {
        return isWirelessTuningVisible() && wirelessSpeedMode == WirelessSpeedMode.FAST.ordinal();
    }

    public boolean isAdaptiveBatchEnabled() {
        return adaptiveBatchEnabled != 0;
    }

    public boolean isPackagedProviderUi() {
        return (uiProfileFlags & PROFILE_PACKAGED) != 0;
    }

    public boolean isModeSwitchVisible() {
        return (uiProfileFlags & PROFILE_MODE_SWITCH) != 0;
    }

    public boolean isFilteredImportVisible() {
        return (uiProfileFlags & PROFILE_FILTERED_IMPORT) != 0;
    }

    public boolean isWirelessTuningVisible() {
        return (uiProfileFlags & PROFILE_WIRELESS_TUNING) != 0;
    }

    public boolean isBlockingModeVisible() {
        return (uiProfileFlags & PROFILE_BLOCKING_MODE) != 0;
    }

    public int getBlockingModeOrdinal() {
        return blockingMode;
    }

    public String getTitleTranslationKey() {
        return titleTranslationKey;
    }

    public void clientNextPage() {
        sendClientAction(new appeng.menu.guisync.ClientActionKey<Void>("nextPage"));
    }

    public void clientPrevPage() {
        sendClientAction(new appeng.menu.guisync.ClientActionKey<Void>("prevPage"));
    }

    public int getCurrentPage() {
        return currentPage;
    }

    public int getTotalPages() {
        return totalPages;
    }
}
