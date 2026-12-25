package com.moakiee.ae2lt.arc.client;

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
 * 1.20.1 vanilla-styled configuration screen for ArcSequencer.
 */
public class ArcSequencerScreen extends ArcScheduleScreen<ArcSequencerMenu> {
    private static final ResourceLocation TEXTURE =
            new ResourceLocation(AE2LightningTech.MODID, "textures/guis/arc_sequencer.png");

    private static final Direction[] DISPLAY_ORDER = {
            Direction.EAST, Direction.SOUTH, Direction.WEST, Direction.NORTH,
            Direction.UP, Direction.DOWN
    };

    private final FaceToggleButton[] faceButtons = new FaceToggleButton[DISPLAY_ORDER.length];

    public ArcSequencerScreen(ArcSequencerMenu menu, Inventory inv, Component title) {
        super(menu, inv, title, TEXTURE, 196, 140);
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
        int y = topPos + 107;
        for (int i = 0; i < DISPLAY_ORDER.length; i++) {
            int bx = i < 4
                    ? leftPos + 20 + i * 25
                    : leftPos + 131 + (i - 4) * 25;
            faceButtons[i] = addRenderableWidget(new FaceToggleButton(DISPLAY_ORDER[i], bx, y));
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
        private final Direction dir;

        FaceToggleButton(Direction dir, int x, int y) {
            super(x, y, TILE_W, TILE_H, Component.translatable("gui.ae2lt.arc.face_short." + dir.getName()));
            this.dir = dir;
        }

        private boolean isEnabled() {
            ArcSequencerBlockEntity be = menu.getBlockEntity();
            return be != null && be.isFaceEnabled(dir);
        }

        @Override
        public void onPress() {
            sendConfig(ArcDeviceConfigPacket.Action.TOGGLE_OUTPUT_FACE, dir.get3DDataValue());
        }

        @Override
        protected void renderWidget(GuiGraphics gui, int mouseX, int mouseY, float partialTick) {
            boolean on = isEnabled();
            boolean hover = isHovered();
            int yOffset = hover ? 1 : 0;
            int u = on ? (hover ? SPRITE_ON_HOVER_U : SPRITE_ON_U)
                    : (hover ? SPRITE_OFF_HOVER_U : SPRITE_OFF_U);
            gui.blit(TEXTURE, getX(), getY() + yOffset, u, SPRITE_Y, TILE_W, TILE_H, 256, 256);

            Component label = getMessage();
            int color = on ? 0xFF1A3A5C : AE2GuiPalette.color(PaletteColor.DEFAULT_TEXT_COLOR);
            gui.drawString(font, label, centeredTextX(getX(), width, font.width(label)),
                    getY() + 5 + yOffset, color, false);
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
