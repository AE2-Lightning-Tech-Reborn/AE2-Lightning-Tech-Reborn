package com.moakiee.ae2lt.ui.machine;

import appeng.api.crafting.PatternDetailsHelper;
import com.lowdragmc.lowdraglib2.gui.ui.ModularUI;
import com.moakiee.ae2lt.AE2LightningTech;
import com.moakiee.ae2lt.blockentity.PigmeePatternProviderBlockEntity;
import com.moakiee.ae2lt.logic.provider.PigmeePatternProviderReturnInventory;
import com.moakiee.ae2lt.ui.InternalInventoryHandler;
import com.moakiee.ae2lt.ui.MachineUiBuilder;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Player;

/** Pigmee Pattern Provider GUI on LDLib's native menu; layout from {@code /screens/pigmee_pattern_provider.json}. */
public final class PigmeePatternProviderUi {
    private static final ResourceLocation BACKGROUND = ResourceLocation.fromNamespaceAndPath(
            AE2LightningTech.MODID, "textures/gui/pigmee_pattern_provider.png");

    private PigmeePatternProviderUi() {
    }

    public static ModularUI create(PigmeePatternProviderBlockEntity host, Player player) {
        var ui = new MachineUiBuilder(player, 176, 223)
                .outlinedSlotHover()
                .style("/screens/pigmee_pattern_provider.json")
                .background(BACKGROUND, 0, 0);

        var patterns = InternalInventoryHandler.of(host.getPatternInventory());
        for (int i = 0; i < PigmeePatternProviderBlockEntity.PATTERN_SLOT_COUNT; i++) {
            ui.patternSlotAt("ENCODED_PATTERN", i, patterns, i,
                    slot -> slot.setCanPlace(PatternDetailsHelper::isEncodedPattern));
        }

        var returnInv = InternalInventoryHandler.of(host.getReturnInventory().createMenuWrapper());
        for (int i = 0; i < PigmeePatternProviderReturnInventory.SLOT_COUNT; i++) {
            ui.slotAt("STORAGE", i, returnInv, i, null);
        }

        ui.playerInventory();
        return ui.build();
    }
}
