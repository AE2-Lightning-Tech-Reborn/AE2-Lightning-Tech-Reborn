package com.moakiee.ae2lt.menu;

import appeng.api.networking.IGridNode;
import appeng.api.config.IncludeExclude;
import appeng.helpers.InventoryAction;
import appeng.menu.guisync.GuiSync;
import appeng.menu.SlotSemantics;
import com.moakiee.ae2lt.integration.ae2wtlib.TianshuMagnetMenu;
import com.moakiee.ae2lt.integration.ae2wtlib.TianshuEnhancedWirelessCraftingMenu.WirelessPage;
import com.moakiee.ae2lt.integration.ae2wtlib.TianshuEnhancedWirelessCraftingMenu.WirelessSettings;
import de.mari_023.ae2wtlib.wct.CraftingTerminalHandler;
import de.mari_023.ae2wtlib.wct.magnet_card.MagnetHandler;
import de.mari_023.ae2wtlib.wct.magnet_card.MagnetMode;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.inventory.ClickType;
import appeng.menu.implementations.MenuTypeBuilder;
import appeng.menu.slot.RestrictedInputSlot;
import com.moakiee.ae2lt.AE2LightningTech;
import com.moakiee.ae2lt.integration.ae2wtlib.TianshuWTMenuHost;
import de.mari_023.ae2wtlib.AE2wtlibSlotSemantics;
import de.mari_023.ae2wtlib.terminal.WTMenuHost;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.inventory.Slot;

/** Wireless variant of the Tianshu pattern-encoding terminal menu. */
public final class TianshuWirelessPatternEncodingTermMenu extends TianshuPatternEncodingTermMenu
        implements com.moakiee.ae2lt.integration.ae2wtlib.TianshuWirelessTools, TianshuWirelessMenu {
    private static final MenuTypeBuilder.MenuFactory<
            TianshuWirelessPatternEncodingTermMenu, TianshuWTMenuHost> FACTORY =
                    TianshuWirelessPatternEncodingTermMenu::new;

    public static final MenuType<TianshuWirelessPatternEncodingTermMenu> TYPE = Ae2ltMenuBuilder
            .buildUnregistered(
                    MenuTypeBuilder.create(
                            FACTORY, TianshuWTMenuHost.class),
                    new ResourceLocation(AE2LightningTech.MODID, "wireless_tianshu_pattern_encoding_terminal"));

    private final TianshuWTMenuHost wirelessHost;
    private final TianshuMagnetMenu magnetMenu;
    @GuiSync(170) public WirelessPage wirelessPage = WirelessPage.MAIN;
    @GuiSync(171) public IncludeExclude pickupMode = IncludeExclude.BLACKLIST;
    @GuiSync(172) public IncludeExclude insertMode = IncludeExclude.BLACKLIST;

    public TianshuWirelessPatternEncodingTermMenu(
            int id, Inventory inventory, TianshuWTMenuHost host) {
        super(TYPE, id, inventory, host);
        this.wirelessHost = host;
        magnetMenu = new TianshuMagnetMenu(this, host);
        for (var semantic : java.util.List.of(AE2wtlibSlotSemantics.PICKUP_CONFIG, AE2wtlibSlotSemantics.INSERT_CONFIG)) {
            for (var slot : magnetMenu.getSlots(semantic)) addSlot(slot, semantic);
        }
        registerClientAction("wirelessSettings", WirelessSettings.class, this::setWirelessSettings);
        registerClientAction("wirelessPage", WirelessPage.class, this::setWirelessPage);
        for (var action : TianshuMagnetMenu.ACTIONS) registerClientAction(action, () -> {
            if (wirelessPage != WirelessPage.MAGNET || !canEditTools() || !hasMagnetCard()) return;
            var magnet = magnetMenu.getMagnetHost();
            switch (action) {
                case "togglepickupmode" -> magnet.togglePickupMode();
                case "toggleinsertmode" -> magnet.toggleInsertMode();
                case "copy_up" -> magnet.copyUp();
                case "copy_down" -> magnet.copyDown();
                case "switch" -> magnet.switchInsertPickup();
                default -> throw new IllegalArgumentException(action);
            }
            invalidateFilters();
            broadcastChanges();
        });

        // MEStorageMenu already contributes the normal upgrade and view-cell slots. AE2WTLib's
        // entangled singularity is an additional segmented inventory owned by WTMenuHost.
        addSlot(new RestrictedInputSlot(
                        RestrictedInputSlot.PlacableItemType.QE_SINGULARITY,
                        host.getSubInventory(WTMenuHost.INV_SINGULARITY), 0),
                AE2wtlibSlotSemantics.SINGULARITY);
    }

    /**
     * AE2 1.20 does not populate {@code MEStorageMenu.networkNode} for portable terminals.
     * Expose AE2WTLib's current actionable node explicitly, matching its native WET menu.
     */
    @Override
    public IGridNode getNetworkNode() {
        if (wirelessHost == null) return super.getNetworkNode();
        return wirelessHost.getActionableNode();
    }

    @Override public boolean stillValid(Player player) {
        return player == getPlayer() && super.stillValid(player)
                && (isClientSide() || getTarget() instanceof TianshuWTMenuHost host && host.stillValid());
    }

    public boolean isWUT() {
        return tianshuHost.isUniversalWirelessTerminal();
    }

    @Override public TianshuWTMenuHost getWirelessHost() { return wirelessHost; }
    @Override public TianshuMagnetMenu getMagnetMenu() { return magnetMenu; }
    @Override public WirelessPage getWirelessPage() { return wirelessPage; }
    @Override public boolean hasMagnetCard() {
        var mode = MagnetHandler.getMagnetMode(wirelessHost.getItemStack());
        return mode != MagnetMode.NO_CARD && mode != MagnetMode.INVALID;
    }
    private boolean canEditTools() { return isValidMenu() && stillValid(getPlayer()); }
    @Override public void setWirelessPage(WirelessPage page) {
        if (isClientSide()) {
            if (wirelessPage != page) resetQuickCraft();
            wirelessPage = page;
            sendClientAction("wirelessPage", page);
            return;
        }
        if (!canEditTools() || page != WirelessPage.MAIN && page != WirelessPage.SETTINGS && page != WirelessPage.MAGNET) return;
        if (page == WirelessPage.MAGNET && !hasMagnetCard()) return;
        if (wirelessPage != page) resetQuickCraft();
        wirelessPage = page;
        broadcastChanges();
    }
    @Override public void setWirelessSettings(WirelessSettings settings) {
        if (isClientSide()) { sendClientAction("wirelessSettings", settings); return; }
        if (wirelessPage != WirelessPage.SETTINGS || !canEditTools()) return;
        var stack = wirelessHost.getItemStack();
        var tag = stack.getOrCreateTag();
        tag.putBoolean("pick_block", settings.pickBlock());
        tag.putBoolean("craft_if_missing", settings.craftIfMissing());
        tag.putBoolean("restock", settings.restock());
        if (hasMagnetCard()) MagnetHandler.saveMagnetMode(stack,
                MagnetMode.OFF.set(settings.magnet(), settings.pickupToME()));
        invalidateFilters();
    }
    private void invalidateFilters() {
        getPlayerInventory().setChanged();
        if (isServerSide()) CraftingTerminalHandler.getCraftingTerminalHandler(getPlayer()).invalidateCache();
    }
    private boolean permitsToolSlot(int index) {
        if (index < 0 || index >= slots.size()) return wirelessPage == WirelessPage.MAIN;
        var semantic = getSlotSemantic(slots.get(index));
        if (semantic == AE2wtlibSlotSemantics.PICKUP_CONFIG || semantic == AE2wtlibSlotSemantics.INSERT_CONFIG)
            return wirelessPage == WirelessPage.MAGNET && hasMagnetCard();
        return wirelessPage == WirelessPage.MAIN || semantic == SlotSemantics.PLAYER_INVENTORY || semantic == SlotSemantics.PLAYER_HOTBAR;
    }
    @Override public ItemStack quickMoveStack(Player player, int index) {
        return stillValid(player) && wirelessPage == WirelessPage.MAIN && permitsToolSlot(index)
                ? super.quickMoveStack(player, index) : ItemStack.EMPTY;
    }
    @Override protected ItemStack transferStackToMenu(ItemStack stack) {
        return wirelessPage == WirelessPage.MAIN ? super.transferStackToMenu(stack) : stack;
    }
    @Override public void setFilter(int slot, ItemStack stack) {
        if (!stillValid(getPlayer()) || !permitsToolSlot(slot)) return;
        super.setFilter(slot, stack);
        invalidateFilters();
    }
    @Override public void doAction(ServerPlayer player, InventoryAction action, int slot, long id) {
        if (!stillValid(player) || !permitsToolSlot(slot)) return;
        super.doAction(player, action, slot, id);
        invalidateFilters();
    }
    @Override public void clicked(int slot, int button, ClickType type, Player player) {
        if (!stillValid(player) || !permitsToolSlot(slot)) return;
        super.clicked(slot, button, type, player);
        invalidateFilters();
    }
    @Override public boolean canDragTo(Slot slot) {
        return stillValid(getPlayer()) && permitsToolSlot(slot.index) && super.canDragTo(slot);
    }
    @Override public boolean canTakeItemForPickAll(ItemStack stack, Slot slot) {
        return stillValid(getPlayer()) && permitsToolSlot(slot.index) && super.canTakeItemForPickAll(stack, slot);
    }
    @Override protected void handleNetworkInteraction(ServerPlayer player, appeng.api.stacks.AEKey key, InventoryAction action) {
        if (wirelessPage == WirelessPage.MAIN && isValidMenu() && stillValid(player)) super.handleNetworkInteraction(player, key, action);
    }
    @Override public void broadcastChanges() {
        if (isServerSide() && !stillValid(getPlayer())) {
            setValidMenu(false);
            return;
        }
        if (isServerSide() && magnetMenu != null) {
            pickupMode = magnetMenu.getMagnetHost().getPickupMode();
            insertMode = magnetMenu.getMagnetHost().getInsertMode();
            if (wirelessPage == WirelessPage.MAGNET && !hasMagnetCard()) {
                resetQuickCraft();
                wirelessPage = WirelessPage.SETTINGS;
            }
        }
        super.broadcastChanges();
    }
    @Override public void onServerDataSync() {
        super.onServerDataSync();
        var tag = wirelessHost.getItemStack().getOrCreateTag();
        tag.putBoolean("pickupMode", pickupMode == IncludeExclude.WHITELIST);
        tag.putBoolean("insertMode", insertMode == IncludeExclude.WHITELIST);
    }
}
