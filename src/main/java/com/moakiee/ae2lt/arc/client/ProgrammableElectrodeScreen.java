package com.moakiee.ae2lt.arc.client;

import com.moakiee.ae2lt.arc.blockentity.ProgrammableElectrodeBlockEntity;
import com.moakiee.ae2lt.arc.engine.ArcSchedule;
import com.moakiee.ae2lt.arc.menu.ProgrammableElectrodeMenu;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;

/**
 * Configuration screen for Programmable Arc Electrode (prog_pos).
 */
public class ProgrammableElectrodeScreen extends ArcScheduleScreen<ProgrammableElectrodeMenu> {
    public ProgrammableElectrodeScreen(ProgrammableElectrodeMenu menu, Inventory inv, Component title) {
        super(menu, inv, title, 248, 138);
    }

    @Override
    protected BlockPos getDevicePos() {
        return menu.getBlockPos();
    }

    @Override
    protected ArcSchedule getSchedule() {
        ProgrammableElectrodeBlockEntity be = menu.getBlockEntity();
        return be != null ? be.getSchedule() : ArcSchedule.always();
    }

    @Override
    protected Component getFooterHint() {
        return Component.translatable("gui.ae2lt.arc.prog_electrode.hint");
    }
}
