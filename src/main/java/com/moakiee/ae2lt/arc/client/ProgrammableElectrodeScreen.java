package com.moakiee.ae2lt.arc.client;

import com.moakiee.ae2lt.AE2LightningTech;
import com.moakiee.ae2lt.arc.blockentity.ProgrammableElectrodeBlockEntity;
import com.moakiee.ae2lt.arc.engine.ArcSchedule;
import com.moakiee.ae2lt.arc.menu.ProgrammableElectrodeMenu;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Inventory;

/**
 * AE2-styled configuration screen for Programmable Arc Electrode.
 */
public class ProgrammableElectrodeScreen extends ArcScheduleScreen<ProgrammableElectrodeMenu> {
    private static final ResourceLocation TEXTURE =
            ResourceLocation.fromNamespaceAndPath(AE2LightningTech.MODID, "textures/guis/arc_schedule.png");

    public ProgrammableElectrodeScreen(ProgrammableElectrodeMenu menu, Inventory inv, Component title) {
        super(menu, inv, title, TEXTURE, 196, 104);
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
}
