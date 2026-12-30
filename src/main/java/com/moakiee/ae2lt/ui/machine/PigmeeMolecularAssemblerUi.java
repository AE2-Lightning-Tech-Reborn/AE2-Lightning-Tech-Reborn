package com.moakiee.ae2lt.ui.machine;

import appeng.api.stacks.AEItemKey;
import appeng.menu.interfaces.IProgressProvider;
import com.lowdragmc.lowdraglib2.gui.ui.ModularUI;
import com.moakiee.ae2lt.AE2LightningTech;
import com.moakiee.ae2lt.blockentity.PigmeeMolecularAssemblerBlockEntity;
import com.moakiee.ae2lt.client.ldlib.MachineGauges;
import com.moakiee.ae2lt.ui.InternalInventoryHandler;
import com.moakiee.ae2lt.ui.MachineUiBuilder;
import java.util.List;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Player;

/** The Pigmee Molecular Assembler GUI on LDLib's native menu; layout from {@code /screens/pigmee_molecular_assembler.json}. */
public final class PigmeeMolecularAssemblerUi {
    private static final ResourceLocation BACKGROUND = ResourceLocation.fromNamespaceAndPath(
            AE2LightningTech.MODID, "textures/gui/pigmee_molecular_assembler.png");
    private static final int MAX_CRAFT_PROGRESS = 100;

    private PigmeeMolecularAssemblerUi() {
    }

    public static ModularUI create(PigmeeMolecularAssemblerBlockEntity host, Player player) {
        var ui = new MachineUiBuilder(player, 176, 199)
                .outlinedSlotHover()
                .style("/screens/pigmee_molecular_assembler.json")
                .background(BACKGROUND, 0, 0);
        ui.guide(host);

        var progress = ui.syncInt(host::getCraftingProgress);

        // The crafting grid and pattern slot frames are part of the texture atlas, not the background.
        ui.decoration(BACKGROUND, 179, 2, 52, 52, 29, 43);
        ui.decoration(BACKGROUND, 179, 57, 16, 16, 126, 29);

        var inventory = InternalInventoryHandler.of(host.getSubInventory(PigmeeMolecularAssemblerBlockEntity.INV_MAIN));
        for (int i = 0; i < 9; i++) {
            final int cell = i;
            var slot = ui.slotAt("MACHINE_CRAFTING_GRID", i, inventory, i, null, handlerSlot -> handlerSlot
                    .setCanPlace(stack -> {
                        var pattern = host.getCurrentPattern();
                        return pattern != null
                                && pattern.isItemValid(cell, AEItemKey.of(stack), host.getLevel());
                    }));
            // A grid cell is shown while it holds an item or the pattern uses it, as the AE2 slot did.
            ui.onFrame(() -> slot.setVisible(cellEnabled(host, cell, inventory)));
        }
        // As AE2's RestrictedInputSlot for MOLECULAR_ASSEMBLER_PATTERN: only encoded patterns the assembler can craft.
        ui.slotAt("ENCODED_PATTERN", 0, inventory, 10, null, handlerSlot -> handlerSlot.setCanPlace(stack ->
                appeng.api.crafting.PatternDetailsHelper.decodePattern(stack, host.getLevel())
                        instanceof appeng.blockentity.crafting.IMolecularAssemblerSupportedPattern));
        ui.slotAt("MACHINE_OUTPUT", 0, inventory, 9, null, handlerSlot -> handlerSlot.setCanPlace(stack -> false));
        ui.playerInventory();

        IProgressProvider provider = new IProgressProvider() {
            @Override
            public int getCurrentProgress() {
                return progress.get();
            }

            @Override
            public int getMaxProgress() {
                return MAX_CRAFT_PROGRESS;
            }
        };
        ui.gauge("progressBar", images -> MachineGauges.verticalFilledProgress(images.apply("progressBar"), provider,
                () -> List.of(Component.literal(progress.get() + "%"))));

        return ui.build();
    }

    private static boolean cellEnabled(PigmeeMolecularAssemblerBlockEntity host, int cell,
            net.neoforged.neoforge.items.IItemHandlerModifiable inventory) {
        if (!inventory.getStackInSlot(cell).isEmpty()) {
            return true;
        }
        var pattern = host.getCurrentPattern();
        return pattern != null && pattern.isSlotEnabled(cell);
    }
}
