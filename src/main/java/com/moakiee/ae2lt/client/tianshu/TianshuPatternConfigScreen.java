package com.moakiee.ae2lt.client.tianshu;

import com.moakiee.ae2lt.client.ldlib.LdlibAeSubScreen;
import com.moakiee.ae2lt.client.ldlib.LdlibScreens;
import com.moakiee.ae2lt.menu.TianshuPatternEncodingTermMenu;
import net.minecraft.client.gui.GuiGraphics;

/** Shared lifecycle and input forwarding for preview-backed processing-pattern popups. */
abstract class TianshuPatternConfigScreen<M extends TianshuPatternEncodingTermMenu>
        extends LdlibAeSubScreen<M, TianshuPatternEncodingTermScreen<M>> {
    protected TianshuPatternConfigPreview preview;

    protected TianshuPatternConfigScreen(TianshuPatternEncodingTermScreen<M> parent, String stylePath) {
        super(parent, stylePath);
        imageWidth = TianshuPatternConfigLayout.GUI_WIDTH;
        imageHeight = TianshuPatternConfigLayout.GUI_HEIGHT;
    }

    protected final int releasePreviewScroll() {
        int scroll = preview == null ? 0 : preview.scrollOffset();
        releaseMountedUi();
        return scroll;
    }

    protected final void mountPreview(TianshuPatternConfigPreview next) {
        preview = next;
        mountWidgetUi(next);
        next.syncRows();
    }

    @Override
    public void drawFG(GuiGraphics graphics, int offsetX, int offsetY, int mouseX, int mouseY) {
        LdlibScreens.renderForeground(mountedUi(), graphics, offsetX, offsetY, mouseX, mouseY);
    }

    @Override
    public boolean mouseDragged(double mouseX, double mouseY, int button, double dx, double dy) {
        return mountedUi().getWidget().mouseDragged(mouseX, mouseY, button, dx, dy)
                || super.mouseDragged(mouseX, mouseY, button, dx, dy);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double deltaX, double deltaY) {
        return preview.wheel(deltaY) || super.mouseScrolled(mouseX, mouseY, deltaX, deltaY);
    }

    @Override
    public void onClose() {
        returnToParent();
    }
}
