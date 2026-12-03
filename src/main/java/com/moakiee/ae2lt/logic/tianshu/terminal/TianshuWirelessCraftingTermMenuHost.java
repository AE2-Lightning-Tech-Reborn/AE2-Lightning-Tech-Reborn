package com.moakiee.ae2lt.logic.tianshu.terminal;

import appeng.menu.ISubMenu;
import de.mari_023.ae2wtlib.wct.WCTMenuHost;
import java.util.function.BiConsumer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

/** Uses WTLib's native crafting-grid NBT, shared with ordinary WUT crafting. */
public final class TianshuWirelessCraftingTermMenuHost extends WCTMenuHost implements TianshuCraftingTerminalHost {
    public static final String WORKSTATIONS_TAG = "ae2lt:tianshu_workstations";
    private final TianshuWorkstationStorage workstations;
    private final ItemStack workstationAnchor;
    private final com.moakiee.ae2lt.integration.ae2wtlib.TianshuTerminalSession session;
    private final Integer playerInventorySlot;
    public Integer getPlayerInventorySlot() { return playerInventorySlot; }

    public TianshuWirelessCraftingTermMenuHost(Player player, @Nullable Integer inventorySlot, ItemStack stack,
            BiConsumer<Player, ISubMenu> returnToMainMenu) {
        super(player, inventorySlot, stack, returnToMainMenu);
        playerInventorySlot = inventorySlot;
        workstationAnchor = getItemStack();
        session = new com.moakiee.ae2lt.integration.ae2wtlib.TianshuTerminalSession(this);
        workstations = new TianshuWorkstationStorage(data -> {
            if (data.isEmpty()) workstationAnchor.removeTagKey(WORKSTATIONS_TAG);
            else workstationAnchor.getOrCreateTag().put(WORKSTATIONS_TAG, data);
            player.getInventory().setChanged();
        });
        var tag = workstationAnchor.getTagElement(WORKSTATIONS_TAG);
        if (tag != null) workstations.load(tag);
    }

    @Override public TianshuWorkstationStorage getWorkstationStorage() { return workstations; }
    @Override public boolean stillValid() {
        return session != null && session.stillValid(this) && super.stillValid();
    }
    @Override public boolean onBroadcastChanges(net.minecraft.world.inventory.AbstractContainerMenu menu) {
        return (isClientSide() || stillValid()) && super.onBroadcastChanges(menu);
    }
}
