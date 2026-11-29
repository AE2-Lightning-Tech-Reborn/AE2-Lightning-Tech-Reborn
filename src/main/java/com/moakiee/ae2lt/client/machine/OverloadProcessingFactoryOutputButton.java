package com.moakiee.ae2lt.client.machine;

import com.moakiee.ae2lt.client.LegacyAe2IconBlitter;

import java.util.List;

import org.jetbrains.annotations.Nullable;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ItemLike;

import appeng.util.Icon;
import appeng.client.gui.widgets.IconButton;

public class OverloadProcessingFactoryOutputButton extends IconButton {
    private final Component sideLabel;
    private final String tooltipPrefix;
    private ItemStack display = ItemStack.EMPTY;
    private boolean on;

    public OverloadProcessingFactoryOutputButton(Component sideLabel, OnPress onPress) {
        this(sideLabel, onPress, "ae2lt.gui.overload_factory.output_side");
    }

    protected OverloadProcessingFactoryOutputButton(Component sideLabel, OnPress onPress, String tooltipPrefix) {
        super(onPress);
        this.sideLabel = sideLabel;
        this.tooltipPrefix = tooltipPrefix;
    }

    public void setDisplay(@Nullable ItemLike itemLike) {
        this.display = itemLike == null ? ItemStack.EMPTY : new ItemStack(itemLike);
    }

    public void setOn(boolean on) {
        this.on = on;
    }

    @Override
    protected Icon getIcon() {
        return null;
    }

    @Override
    protected Item getItemOverlay() {
        return display.isEmpty() ? null : display.getItem();
    }

    @Override
    public List<Component> getTooltipMessage() {
        return List.of(
                sideLabel,
                Component.translatable(tooltipPrefix + (on ? ".enabled" : ".disabled")));
    }

    @Override
    public void extractContents(GuiGraphicsExtractor guiGraphics, int mouseX, int mouseY, float partial) {
        if (!this.visible) {
            return;
        }

        var yOffset = isHovered() ? 1 : 0;
        Icon bgIcon = isHovered() ? Icon.TOOLBAR_BUTTON_BACKGROUND_HOVER
                : on ? Icon.TOOLBAR_BUTTON_BACKGROUND_FOCUS : Icon.TOOLBAR_BUTTON_BACKGROUND;
        com.moakiee.ae2lt.client.LegacyAe2IconBlitter.of(bgIcon)
                .dest(getX() - 1, getY() + yOffset, 18, 20)

                .blit(guiGraphics);

        if (!display.isEmpty()) {
            guiGraphics.item(display, getX(), getY() + 1 + yOffset);
        }
    }
}
