package com.moakiee.ae2lt.arc.client;

import com.moakiee.ae2lt.arc.blockentity.ArcSequencerBlockEntity;
import com.moakiee.ae2lt.arc.engine.ArcSchedule;
import com.moakiee.ae2lt.arc.menu.ArcSequencerMenu;
import com.moakiee.ae2lt.arc.network.ArcDeviceConfigPacket;
import net.minecraft.client.gui.components.Button;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;

/**
 * Configuration screen for ArcSequencer (cycle beat map + 6-face redstone output toggles).
 */
public class ArcSequencerScreen extends ArcScheduleScreen<ArcSequencerMenu> {
    private static final String[] FACE_SHORT = {"D", "U", "N", "S", "W", "E"};
    private final Button[] faceButtons = new Button[6];

    public ArcSequencerScreen(ArcSequencerMenu menu, Inventory inv, Component title) {
        super(menu, inv, title, 248, 166);
    }

    @Override
    protected BlockPos getDevicePos() {
        return menu.getBlockPos();
    }

    @Override
    protected ArcSchedule getSchedule() {
        ArcSequencerBlockEntity be = menu.getBlockEntity();
        return be != null ? be.getSchedule() : ArcSchedule.always();
    }

    @Override
    protected Component getFooterHint() {
        return Component.translatable("gui.ae2lt.arc.sequencer.hint");
    }

    @Override
    protected void initExtraWidgets() {
        int x = leftPos + 12;
        int y = getExtraControlsY();
        Direction[] dirs = Direction.values();
        for (int i = 0; i < dirs.length; i++) {
            final int idx = i;
            faceButtons[i] = addRenderableWidget(Button.builder(Component.literal(FACE_SHORT[i]), b ->
                    sendConfig(ArcDeviceConfigPacket.Action.TOGGLE_OUTPUT_FACE, idx))
                    .bounds(x + i * 37, y, 34, 20).build());
        }
    }

    @Override
    protected void refreshWidgets() {
        super.refreshWidgets();
        ArcSequencerBlockEntity be = menu.getBlockEntity();
        if (be == null) return;
        Direction[] dirs = Direction.values();
        for (int i = 0; i < dirs.length; i++) {
            Button btn = faceButtons[i];
            if (btn == null) continue;
            boolean on = be.isFaceEnabled(dirs[i]);
            btn.setMessage(Component.literal(on ? (FACE_SHORT[i] + ":ON") : (FACE_SHORT[i] + ":-")));
        }
    }
}
