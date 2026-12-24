package com.moakiee.ae2lt.arc.client;

import com.moakiee.ae2lt.AE2LightningTech;
import com.moakiee.ae2lt.arc.blockentity.ArcDeflectorBlockEntity;
import com.moakiee.ae2lt.arc.engine.ArcSchedule;
import com.moakiee.ae2lt.arc.menu.ArcDeflectorMenu;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Inventory;

/**
 * AE2-styled configuration screen for Arc Deflector.
 */
public class ArcDeflectorScreen extends ArcScheduleScreen<ArcDeflectorMenu> {
    private static final ResourceLocation TEXTURE =
            ResourceLocation.fromNamespaceAndPath(AE2LightningTech.MODID, "textures/guis/arc_schedule.png");

    public ArcDeflectorScreen(ArcDeflectorMenu menu, Inventory inv, Component title) {
        super(menu, inv, title, TEXTURE, 196, 104);
    }

    @Override
    protected Component scheduleTitle() {
        ArcDeflectorBlockEntity be = menu.getBlockEntity();
        if (be == null) return title;
        var mirror = be.getMirror();
        return Component.translatable("gui.ae2lt.arc.deflector.turn", mirror.symbol(), mirror.plane());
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
}
