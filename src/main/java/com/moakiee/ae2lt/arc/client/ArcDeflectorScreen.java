package com.moakiee.ae2lt.arc.client;

import com.moakiee.ae2lt.arc.blockentity.ArcDeflectorBlockEntity;
import com.moakiee.ae2lt.arc.engine.ArcSchedule;
import com.moakiee.ae2lt.arc.menu.ArcDeflectorMenu;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;

/**
 * Configuration screen for Arc Deflector.
 */
public class ArcDeflectorScreen extends ArcScheduleScreen<ArcDeflectorMenu> {
    public ArcDeflectorScreen(ArcDeflectorMenu menu, Inventory inv, Component title) {
        super(menu, inv, title, 248, 138);
    }

    @Override
    protected BlockPos getDevicePos() {
        return menu.getBlockPos();
    }

    @Override
    protected ArcSchedule getSchedule() {
        ArcDeflectorBlockEntity be = menu.getBlockEntity();
        return be != null ? be.getSchedule() : ArcSchedule.always();
    }

    @Override
    protected Component getFooterHint() {
        return Component.translatable("gui.ae2lt.arc.deflector.hint");
    }
}
