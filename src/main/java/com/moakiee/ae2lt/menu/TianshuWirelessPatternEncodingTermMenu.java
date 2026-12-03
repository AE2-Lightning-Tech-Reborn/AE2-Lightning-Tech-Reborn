package com.moakiee.ae2lt.menu;

import appeng.api.networking.IGridNode;
import appeng.menu.implementations.MenuTypeBuilder;
import appeng.menu.slot.RestrictedInputSlot;
import appeng.menu.MenuOpener;
import appeng.menu.locator.MenuLocator;
import com.moakiee.ae2lt.AE2LightningTech;
import com.moakiee.ae2lt.integration.ae2wtlib.TianshuMagnetConfigContext;
import com.moakiee.ae2lt.integration.ae2wtlib.TianshuWTMenuHost;
import de.mari_023.ae2wtlib.terminal.ItemWT;
import de.mari_023.ae2wtlib.wct.magnet_card.MagnetHandler;
import de.mari_023.ae2wtlib.wct.magnet_card.MagnetMode;
import de.mari_023.ae2wtlib.AE2wtlibSlotSemantics;
import de.mari_023.ae2wtlib.terminal.WTMenuHost;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.MenuType;

/** Wireless variant of the Tianshu pattern-encoding terminal menu. */
public final class TianshuWirelessPatternEncodingTermMenu extends TianshuPatternEncodingTermMenu {
    private static final MenuTypeBuilder.MenuFactory<
            TianshuWirelessPatternEncodingTermMenu, TianshuWTMenuHost> FACTORY =
                    TianshuWirelessPatternEncodingTermMenu::new;

    public static final MenuType<TianshuWirelessPatternEncodingTermMenu> TYPE = Ae2ltMenuBuilder
            .buildUnregistered(
                    MenuTypeBuilder.create(
                            FACTORY, TianshuWTMenuHost.class),
                    new ResourceLocation(AE2LightningTech.MODID, "wireless_tianshu_pattern_encoding_terminal"));

    private final TianshuWTMenuHost wirelessHost;
    private final TianshuMagnetConfigContext settingsContext;

    public TianshuWirelessPatternEncodingTermMenu(
            int id, Inventory inventory, TianshuWTMenuHost host) {
        super(TYPE, id, inventory, host);
        this.wirelessHost = host;
        settingsContext = new TianshuMagnetConfigContext(host, false);
        registerClientAction("tianshuWirelessSettings", WirelessSettings.class, this::setWirelessSettings);
        registerClientAction("tianshuMagnetConfig", this::openMagnetConfig);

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
        return wirelessHost.getActionableNode();
    }

    public boolean isWUT() {
        return tianshuHost.isUniversalWirelessTerminal();
    }

    @Override
    public void setLocator(MenuLocator locator) {
        super.setLocator(locator);
        if (settingsContext != null) settingsContext.setLocator(locator);
    }

    public MagnetMode getMagnetMode() {
        var stack = settingsContext.stack();
        return stack.isEmpty() ? MagnetMode.INVALID : MagnetHandler.getMagnetMode(stack);
    }

    public WirelessSettings getWirelessSettings() {
        var stack = settingsContext.stack();
        var mode = getMagnetMode();
        return new WirelessSettings(ItemWT.getBoolean(stack, "pick_block"),
                ItemWT.getBoolean(stack, "craft_if_missing"), ItemWT.getBoolean(stack, "restock"),
                mode.magnet(), mode.pickupToME());
    }

    public void setWirelessSettings(WirelessSettings settings) {
        if (settings == null || !settingsContext.isValid()) { setValidMenu(false); return; }
        if (isClientSide()) sendClientAction("tianshuWirelessSettings", settings);
        if (!settingsContext.change(() -> {
            var stack = settingsContext.stack();
            ItemWT.setBoolean(stack, settings.pickBlock(), "pick_block");
            ItemWT.setBoolean(stack, settings.craftIfMissing(), "craft_if_missing");
            ItemWT.setBoolean(stack, settings.restock(), "restock");
            var mode = MagnetHandler.getMagnetMode(stack);
            MagnetHandler.saveMagnetMode(stack, mode.set(settings.magnet(), settings.pickupToME()));
        })) setValidMenu(false);
    }

    public void openMagnetConfig() {
        var mode = getMagnetMode();
        if (!settingsContext.isValid() || mode == MagnetMode.INVALID || mode == MagnetMode.NO_CARD) return;
        if (isClientSide()) sendClientAction("tianshuMagnetConfig");
        else MenuOpener.open(TianshuMagnetConfigMenu.TYPE, getPlayer(), getLocator());
    }

    @Override
    public boolean stillValid(Player player) {
        // ItemMenuHost's normal check can restore its original stack over a same-item
        // replacement. Validate the fixed target first, as in the config submenu.
        return player == getPlayer() && settingsContext != null && settingsContext.isValid()
                && super.stillValid(player);
    }

    @Override
    public void broadcastChanges() {
        if (!settingsContext.isValid()) { setValidMenu(false); return; }
        super.broadcastChanges();
    }

    @Override
    public void removed(Player player) {
        settingsContext.close();
        super.removed(player);
    }

    public record WirelessSettings(boolean pickBlock, boolean craftIfMissing, boolean restock,
                                   boolean magnet, boolean pickupToME) { }
}
