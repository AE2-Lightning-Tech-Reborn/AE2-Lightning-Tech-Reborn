package com.moakiee.ae2lt.ui.machine;

import com.lowdragmc.lowdraglib2.gui.ui.ModularUI;
import com.moakiee.ae2lt.blockentity.TianshuSeedStorageBlockEntity;
import com.moakiee.ae2lt.ui.InternalInventoryHandler;
import com.moakiee.ae2lt.ui.MachineUiBuilder;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Player;

/** Closed-loop seed drive GUI on LDLib's native menu; layout from {@code /screens/tianshu_seed_storage.json}. */
public final class TianshuSeedStorageUi {
    private static final ResourceLocation BACKGROUND = ResourceLocation.fromNamespaceAndPath("ae2",
            "textures/guis/drive.png");

    private TianshuSeedStorageUi() {
    }

    public static ModularUI create(TianshuSeedStorageBlockEntity host, Player player) {
        var ui = new MachineUiBuilder(player, 176, 201)
                .outlinedSlotHover()
                .style("/screens/tianshu_seed_storage.json")
                .background(BACKGROUND, 0, 0);

        var cells = InternalInventoryHandler.of(host.getCellInventory());
        for (int i = 0; i < TianshuSeedStorageBlockEntity.CELL_SLOTS; i++) {
            ui.slotAtIcon("STORAGE_CELL", i, cells, i, "BACKGROUND_STORAGE_CELL");
        }
        ui.playerInventory();
        return ui.build();
    }
}
