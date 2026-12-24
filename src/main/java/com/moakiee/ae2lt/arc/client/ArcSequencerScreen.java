package com.moakiee.ae2lt.arc.client;

import appeng.client.gui.Icon;
import appeng.client.gui.style.PaletteColor;
import com.moakiee.ae2lt.AE2LightningTech;
import com.moakiee.ae2lt.arc.blockentity.ArcSequencerBlockEntity;
import com.moakiee.ae2lt.arc.engine.ArcSchedule;
import com.moakiee.ae2lt.arc.menu.ArcSequencerMenu;
import com.moakiee.ae2lt.arc.network.ArcDeviceConfigPacket;
import com.moakiee.ae2lt.client.gui.AE2GuiPalette;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractButton;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Inventory;

import java.util.List;

/**
 * AE2-styled configuration screen for ArcSequencer (cycle beat map + 6-face redstone output bar).
 * Uses textures/guis/arc_sequencer.png and AE2 toolbar button textures for face toggles.
 */
public class ArcSequencerScreen extends ArcScheduleScreen<ArcSequencerMenu> {
    private static final ResourceLocation TEXTURE =
            ResourceLocation.fromNamespaceAndPath(AE2LightningTech.MODID, "textures/guis/arc_sequencer.png");

    private final FaceToggleButton[] faceButtons = new FaceToggleButton[6];

    public ArcSequencerScreen(ArcSequencerMenu menu, Inventory inv, Component title) {
        super(menu, inv, title, TEXTURE, 196, 134);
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
    protected void initExtraWidgets() {
        Direction[] dirs = Direction.values();
        // 6 buttons of 18x20 spaced at 28px stride inside the (8, 95, 180, 31) recessed tray
        int startX = leftPos + 19;
        int y = topPos + 100;
        for (int i = 0; i < dirs.length; i++) {
            faceButtons[i] = addRenderableWidget(new FaceToggleButton(i, dirs[i], startX + i * 28, y));
        }
    }

    @Override
    protected void renderExtraTooltips(GuiGraphics gui, int mouseX, int mouseY) {
        for (FaceToggleButton btn : faceButtons) {
            if (btn != null && btn.isHovered()) {
                gui.renderComponentTooltip(font, btn.tooltipLines(), mouseX, mouseY);
                return;
            }
        }
    }

    private final class FaceToggleButton extends AbstractButton {
        private final int dirIdx;
        private final Direction dir;

        FaceToggleButton(int dirIdx, Direction dir, int x, int y) {
            super(x, y, 18, 20, Component.translatable("gui.ae2lt.arc.face_short." + dir.getName()));
            this.dirIdx = dirIdx;
            this.dir = dir;
        }

        private boolean isEnabled() {
            ArcSequencerBlockEntity be = menu.getBlockEntity();
            return be != null && be.isFaceEnabled(dir);
        }

        @Override
        public void onPress() {
            sendConfig(ArcDeviceConfigPacket.Action.TOGGLE_OUTPUT_FACE, dirIdx);
        }

        @Override
        protected void renderWidget(GuiGraphics gui, int mouseX, int mouseY, float partialTick) {
            boolean on = isEnabled();
            int yOffset = isHovered() ? 1 : 0;
            Icon bg = isHovered() ? Icon.TOOLBAR_BUTTON_BACKGROUND_HOVER
                    : on ? Icon.TOOLBAR_BUTTON_BACKGROUND_FOCUS : Icon.TOOLBAR_BUTTON_BACKGROUND;
            bg.getBlitter().dest(getX(), getY() + yOffset, 18, 20).zOffset(2).blit(gui);

            Component label = getMessage();
            int lw = font.width(label);
            int color = on ? 0xFF1A3A5C : AE2GuiPalette.color(PaletteColor.DEFAULT_TEXT_COLOR);
            gui.pose().pushPose();
            gui.pose().translate(0, 0, 4);
            gui.drawString(font, label, getX() + (18 - lw) / 2, getY() + 6 + yOffset, color, false);
            gui.pose().popPose();
        }

        List<Component> tooltipLines() {
            boolean on = isEnabled();
            return List.of(
                    Component.translatable("gui.ae2lt.arc.face." + dir.getName()),
                    Component.translatable(on ? "gui.ae2lt.arc.face.on" : "gui.ae2lt.arc.face.off")
            );
        }

        @Override
        protected void updateWidgetNarration(NarrationElementOutput narration) {
            defaultButtonNarrationText(narration);
        }
    }
}
