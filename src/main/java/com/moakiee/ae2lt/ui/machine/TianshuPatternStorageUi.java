package com.moakiee.ae2lt.ui.machine;

import appeng.util.inv.AppEngInternalInventory;
import com.lowdragmc.lowdraglib2.gui.slot.ItemHandlerSlot;
import com.lowdragmc.lowdraglib2.gui.ui.ModularUI;
import com.moakiee.ae2lt.blockentity.TianshuPatternStorageBlockEntity;
import com.moakiee.ae2lt.logic.tianshu.TianshuFunctionProfile;
import com.moakiee.ae2lt.ui.InternalInventoryHandler;
import com.moakiee.ae2lt.ui.MachineUiBuilder;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.Slot;

/** Closed-loop pattern warehouse GUI on LDLib's native menu with standard chest layout. */
public final class TianshuPatternStorageUi {
    public static final int PATTERN_SLOTS = TianshuFunctionProfile.PATTERNS_PER_CLOSED_LOOP_STORAGE;
    public static final int ROWS = PATTERN_SLOTS / 9;
    private static final int PANEL_WIDTH = 176;
    private static final int PANEL_HEIGHT = ROWS * 18 + 114;
    private static final int STORAGE_HEIGHT = ROWS * 18 + 17;
    private static final ResourceLocation CHEST_TEXTURE = ResourceLocation.withDefaultNamespace(
            "textures/gui/container/generic_54.png");

    private TianshuPatternStorageUi() {
    }

    public static ModularUI create(TianshuPatternStorageBlockEntity host, Player player) {
        var ui = new MachineUiBuilder(player, PANEL_WIDTH, PANEL_HEIGHT);
        ui.decoration(CHEST_TEXTURE, 0, 0, PANEL_WIDTH, STORAGE_HEIGHT, 0, 0);
        ui.decoration(CHEST_TEXTURE, 0, 126, PANEL_WIDTH, 96, 0, STORAGE_HEIGHT);
        ui.label(Component.translatable("ae2lt.tianshu.pattern_storage.title"), 0xFF404040, 8, 6, 160);
        ui.label(player.getInventory().getDisplayName(), 0xFF404040, 8, PANEL_HEIGHT - 94, 160);

        // Client slot synchronization must not mutate the block entity's logical repository.
        var patterns = InternalInventoryHandler.of(ui.isClient()
                ? new AppEngInternalInventory(null, PATTERN_SLOTS, 1)
                : host.getTerminalPatternInventory());
        for (int i = 0; i < PATTERN_SLOTS; i++) {
            ui.placeSlot(8 + (i % 9) * 18, 18 + (i / 9) * 18, new ItemHandlerSlot(patterns, i), false);
        }

        var inventory = player.getInventory();
        for (int i = 0; i < 27; i++) {
            ui.placeSlot(8 + (i % 9) * 18, ROWS * 18 + 31 + (i / 9) * 18, new Slot(inventory, 9 + i, 0, 0), true);
        }
        for (int i = 0; i < 9; i++) {
            ui.placeSlot(8 + i * 18, ROWS * 18 + 89, new Slot(inventory, i, 0, 0), true);
        }
        return ui.build();
    }
}
