package com.moakiee.ae2lt.menu;

import appeng.menu.AEBaseMenu;
import appeng.menu.SlotSemantics;
import appeng.menu.implementations.MenuTypeBuilder;
import appeng.menu.slot.AppEngSlot;
import appeng.util.inv.AppEngInternalInventory;
import com.moakiee.ae2lt.blockentity.TianshuPatternStorageBlockEntity;
import com.moakiee.ae2lt.logic.tianshu.TianshuFunctionProfile;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

public final class TianshuPatternStorageMenu extends AEBaseMenu {
    public static final MenuType<TianshuPatternStorageMenu> TYPE = MenuTypeBuilder
            .create(TianshuPatternStorageMenu::new, TianshuPatternStorageBlockEntity.class)
            .withMenuTitle(host -> Component.translatable("ae2lt.tianshu.pattern_storage.title"))
            .build("closed_loop_pattern_storage");
    private static final int COLUMNS = 9;
    private static final int PATTERN_SLOTS = TianshuFunctionProfile.PATTERNS_PER_CLOSED_LOOP_STORAGE;
    public static final int ROWS = PATTERN_SLOTS / COLUMNS;

    private final TianshuPatternStorageBlockEntity host;
    private final List<Slot> patternSlots = new ArrayList<>(PATTERN_SLOTS);
    private final List<Slot> playerSlots = new ArrayList<>();

    public TianshuPatternStorageMenu(int id, Inventory inventory, TianshuPatternStorageBlockEntity host) {
        super(TYPE, id, inventory, host);
        this.host = host;
        var patterns = isClientSide() ? new AppEngInternalInventory(null, PATTERN_SLOTS, 1)
                : host.getTerminalPatternInventory();
        for (int index = 0; index < PATTERN_SLOTS; index++) {
            var slot = new AppEngSlot(patterns, index);
            slot.x = 8 + index % COLUMNS * 18;
            slot.y = 18 + index / COLUMNS * 18;
            patternSlots.add(addSlot(slot, SlotSemantics.ENCODED_PATTERN));
        }
        createPlayerInventorySlots(inventory);
        positionPlayerSlots(getSlots(SlotSemantics.PLAYER_INVENTORY), ROWS * 18 + 31);
        positionPlayerSlots(getSlots(SlotSemantics.PLAYER_HOTBAR), ROWS * 18 + 89);
    }

    private void positionPlayerSlots(List<Slot> inventorySlots, int top) {
        for (int index = 0; index < inventorySlots.size(); index++) {
            var slot = inventorySlots.get(index);
            slot.x = 8 + index % COLUMNS * 18;
            slot.y = top + index / COLUMNS * 18;
            playerSlots.add(slot);
        }
    }

    @Override
    public ItemStack quickMoveStack(Player player, int index) {
        if (isClientSide() || index < 0 || index >= slots.size() || !stillValid(player)) return ItemStack.EMPTY;
        var source = getSlot(index);
        if (!source.hasItem() || !source.mayPickup(player)) return ItemStack.EMPTY;
        var original = source.getItem().copy();
        var remainder = original.copy();
        var destinations = playerSlots.contains(source) ? patternSlots : playerSlots;
        for (boolean occupied : new boolean[] {true, false}) {
            for (var destination : destinations) {
                if (destination.hasItem() != occupied) continue;
                remainder = destination.safeInsert(remainder);
                if (remainder.isEmpty()) break;
            }
            if (remainder.isEmpty()) break;
        }
        int moved = original.getCount() - remainder.getCount();
        if (moved <= 0) return ItemStack.EMPTY;
        source.remove(moved);
        source.setChanged();
        return original;
    }

    @Override
    public boolean stillValid(Player player) {
        var level = host.getLevel();
        var pos = host.getBlockPos();
        return !host.isRemoved() && level != null && player.level() == level
                && player.distanceToSqr(pos.getCenter()) <= 64.0D && level.getBlockEntity(pos) == host;
    }
}
