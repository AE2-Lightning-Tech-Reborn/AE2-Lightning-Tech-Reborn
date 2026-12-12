package com.moakiee.ae2lt.api.client;

import java.util.List;
import java.util.function.BooleanSupplier;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

import appeng.util.Icon;
import appeng.client.gui.style.Blitter;
import appeng.client.gui.widgets.IconButton;

import com.moakiee.ae2lt.AE2LightningTech;

/** Client-only paging toolbar button with AE2-aware left/right click handling. */
public class PageNavigationButton extends IconButton {
    private static final Identifier ICON_TEXTURE = Identifier.fromNamespaceAndPath(
            AE2LightningTech.MODID, "textures/gui/buttons/page_navigation.png");

    private final BooleanSupplier handlingRightClick;
    private final Runnable previous;
    private final Runnable next;
    private boolean canGoPrevious;
    private boolean canGoNext;

    public PageNavigationButton(BooleanSupplier handlingRightClick, Runnable previous, Runnable next) {
        super(button -> {});
        this.handlingRightClick = handlingRightClick;
        this.previous = previous;
        this.next = next;
        setMessage(Component.translatable("ae2lt.gui.page.navigate"));
    }

    public void setPage(int page, int totalPages) {
        boolean paginated = totalPages > 1;
        setVisibility(paginated);
        active = paginated;
        canGoPrevious = paginated && page > 0;
        canGoNext = paginated && page < totalPages - 1;
    }

    @Override
    public boolean mouseClicked(net.minecraft.client.input.MouseButtonEvent event, boolean doubleClick) {
            double mouseX = event.x(), mouseY = event.y();
            int button = event.button();
        if (!active || !visible || !isMouseOver(mouseX, mouseY)) {
            return false;
        }

        boolean rightClickRemapped = handlingRightClick.getAsBoolean();
        if (PageInput.isNextClick(button, rightClickRemapped) && canGoNext) {
            playDownSound(Minecraft.getInstance().getSoundManager());
            next.run();
            return true;
        }
        if (PageInput.isPreviousClick(button, rightClickRemapped) && canGoPrevious) {
            playDownSound(Minecraft.getInstance().getSoundManager());
            previous.run();
            return true;
        }
        return false;
    }

    @Override
    public void onPress(net.minecraft.client.input.InputWithModifiers input) {
        if (canGoNext) {
            next.run();
        }
    }

    @Override
    protected Icon getIcon() {
        return null;
    }

    @Override
    public void extractContents(GuiGraphicsExtractor guiGraphics, int mouseX, int mouseY, float partialTick) {
        super.extractContents(guiGraphics, mouseX, mouseY, partialTick);
        if (!visible) {
            return;
        }

        int yOffset = isHovered() ? 1 : 0;
        var blitter = Blitter.texture(ICON_TEXTURE, 16, 16)
                .src(0, 0, 16, 16);
        if (!active) {
            blitter.opacity(0.5F);
        }
        blitter.dest(getX(), getY() + 1 + yOffset)

                .blit(guiGraphics);
    }

    @Override
    public List<Component> getTooltipMessage() {
        return List.of(
                Component.translatable("ae2lt.gui.page.next_left_click"),
                Component.translatable("ae2lt.gui.page.previous_right_click"));
    }
}
