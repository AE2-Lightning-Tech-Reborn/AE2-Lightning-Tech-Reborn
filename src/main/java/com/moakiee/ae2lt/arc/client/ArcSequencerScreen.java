package com.moakiee.ae2lt.arc.client;

import appeng.client.gui.style.Blitter;
import appeng.client.gui.style.PaletteColor;
import appeng.util.Icon;
import com.moakiee.ae2lt.AE2LightningTech;
import com.moakiee.ae2lt.arc.blockentity.ArcSequencerBlockEntity;
import com.moakiee.ae2lt.arc.engine.ArcSchedule;
import com.moakiee.ae2lt.arc.menu.ArcSequencerMenu;
import com.moakiee.ae2lt.arc.network.ArcDeviceConfigPacket;
import com.moakiee.ae2lt.client.gui.AE2GuiPalette;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractButton;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.input.InputWithModifiers;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.player.Inventory;

import java.util.List;

/**
 * AE2-styled configuration screen for ArcSequencer (cycle beat map + 6-face redstone output bar).
 */
public class ArcSequencerScreen extends ArcScheduleScreen<ArcSequencerMenu> {
    private static final Identifier TEXTURE =
            Identifier.fromNamespaceAndPath(AE2LightningTech.MODID, "textures/guis/arc_sequencer.png");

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
                    ? leftPos + 21 + i * 25
                    : leftPos + 132 + (i - 4) * 25;
            faceButtons[i] = addRenderableWidget(new FaceToggleButton(DISPLAY_ORDER[i], bx, y));
        }
    }

    @Override
    protected void renderExtraTooltips(GuiGraphicsExtractor gui, int mouseX, int mouseY) {
        for (FaceToggleButton btn : faceButtons) {
            if (btn != null && btn.isHovered()) {
                gui.setComponentTooltipForNextFrame(font, btn.tooltipLines(), mouseX, mouseY);
                return;
            }
        }
    }

    private final class FaceToggleButton extends AbstractButton {
        private final Direction dir;

        FaceToggleButton(Direction dir, int x, int y) {
            super(x, y, 18, 20, Component.translatable("gui.ae2lt.arc.face_short." + dir.getName()));
            this.dir = dir;
        }

        private boolean isEnabled() {
            ArcSequencerBlockEntity be = menu.getBlockEntity();
            return be != null && be.isFaceEnabled(dir);
        }

        @Override
        public void onPress(InputWithModifiers input) {
            sendConfig(ArcDeviceConfigPacket.Action.TOGGLE_OUTPUT_FACE, dir.get3DDataValue());
        }

        @Override
        protected void extractContents(GuiGraphicsExtractor gui, int mouseX, int mouseY, float partialTick) {
            boolean on = isEnabled();
            int yOffset = isHovered() ? 1 : 0;
            Icon bg = isHovered() ? Icon.TOOLBAR_BUTTON_BACKGROUND_HOVER
                    : on ? Icon.TOOLBAR_BUTTON_BACKGROUND_FOCUS : Icon.TOOLBAR_BUTTON_BACKGROUND;
            Blitter.icon(bg).dest(getX(), getY() + yOffset, 18, 20).blit(gui);

            Component label = getMessage();
            int color = on ? 0xFF1A3A5C : AE2GuiPalette.color(PaletteColor.DEFAULT_TEXT_COLOR);
            gui.text(font, label, centeredTextX(getX(), width, font.width(label)),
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
