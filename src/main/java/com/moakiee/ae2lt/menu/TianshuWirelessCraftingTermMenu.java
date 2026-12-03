package com.moakiee.ae2lt.menu;

import appeng.menu.implementations.MenuTypeBuilder;
import appeng.menu.slot.RestrictedInputSlot;
import com.moakiee.ae2lt.logic.tianshu.terminal.TianshuWirelessCraftingTermMenuHost;
import de.mari_023.ae2wtlib.AE2wtlibSlotSemantics;
import de.mari_023.ae2wtlib.wut.ItemWUT;
import de.mari_023.ae2wtlib.terminal.WTMenuHost;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.MenuType;
import net.minecraftforge.fml.ModList;

public class TianshuWirelessCraftingTermMenu extends TianshuCraftingTermMenu implements TianshuWirelessMenu {
    public static final MenuType<TianshuWirelessCraftingTermMenu> TYPE = Ae2ltMenuBuilder.buildUnregistered(MenuTypeBuilder
            .create(TianshuWirelessCraftingTermMenu::create, TianshuWirelessCraftingTermMenuHost.class)
            , new ResourceLocation("ae2lt", "wireless_tianshu_crafting_terminal"));
    protected final TianshuWirelessCraftingTermMenuHost wirelessHost;

    public TianshuWirelessCraftingTermMenu(int id, Inventory inventory, TianshuWirelessCraftingTermMenuHost host) {
        super(TYPE, id, inventory, host);
        wirelessHost = host;
        addSlot(new RestrictedInputSlot(RestrictedInputSlot.PlacableItemType.QE_SINGULARITY,
                host.getSubInventory(WTMenuHost.INV_SINGULARITY), 0), AE2wtlibSlotSemantics.SINGULARITY);
    }
    private static TianshuWirelessCraftingTermMenu create(int id, Inventory inventory, TianshuWirelessCraftingTermMenuHost host) {
        return com.moakiee.ae2lt.integration.ae2wtlib.TianshuWctIntegration.createMenu(id, inventory, host);
    }
    public boolean isWUT() { return wirelessHost.getItemStack().getItem() instanceof ItemWUT; }
    public TianshuWirelessCraftingTermMenuHost getWirelessHost() { return wirelessHost; }
    @Override public boolean stillValid(net.minecraft.world.entity.player.Player player) {
        // getTarget is assigned by AEBaseMenu before superclass constructors can call back here.
        return player == getPlayer() && super.stillValid(player)
                && (isClientSide() || getTarget() instanceof TianshuWirelessCraftingTermMenuHost host
                        && host.stillValid());
    }
    @Override protected boolean allowsSlot(int index) {
        return stillValid(getPlayer()) && super.allowsSlot(index);
    }
    @Override public void broadcastChanges() {
        if (isServerSide() && !stillValid(getPlayer())) {
            setValidMenu(false);
            return;
        }
        super.broadcastChanges();
    }
    @Override public appeng.api.networking.IGridNode getNetworkNode() {
        return wirelessHost == null ? super.getNetworkNode() : wirelessHost.getActionableNode();
    }
}
