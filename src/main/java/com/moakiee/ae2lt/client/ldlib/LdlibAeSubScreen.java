package com.moakiee.ae2lt.client.ldlib;

import appeng.client.gui.AEBaseScreen;
import appeng.client.gui.AESubScreen;
import appeng.menu.AEBaseMenu;
import com.lowdragmc.lowdraglib2.gui.ui.ModularUI;
import com.lowdragmc.lowdraglib2.gui.ui.UIElement;
import com.moakiee.ae2lt.client.gui.RemoteDeviceMenuNavigation;
import java.util.List;
import net.minecraft.client.renderer.Rect2i;
import net.minecraft.client.gui.GuiGraphics;

public abstract class LdlibAeSubScreen<M extends AEBaseMenu, P extends AEBaseScreen<M>>
        extends AESubScreen<M, P> implements LdlibToolbarHost, RemoteDeviceMenuNavigation.RootNavigation {
    private UIElement background;
    private ModularUI mountedUi;

    protected LdlibAeSubScreen(P parent, String stylePath) {
        super(parent, stylePath);
    }

    protected final void installBackground(UIElement root) {
        background = LdlibScreens.background(root, LdlibStyleSprite.background(getStyle()), imageWidth, imageHeight);
        RemoteDeviceMenuNavigation.mount(this, root);
    }

    protected final ModularUI mountedUi() {
        return mountedUi;
    }

    protected final ModularUI mountUi(UIElement root) {
        releaseMountedUi();
        root.layout(layout -> layout.width(imageWidth).height(imageHeight));
        installBackground(root);
        mountedUi = LdlibScreens.embed(this, root, this::addRenderableWidget);
        return mountedUi;
    }

    protected final ModularUI mountWidgetUi(UIElement root) {
        releaseMountedUi();
        root.layout(layout -> layout.width(imageWidth).height(imageHeight));
        mountedUi = LdlibScreens.embed(this, root, this::addWidget);
        return mountedUi;
    }

    protected void releaseMountedUi() {
        if (mountedUi != null && !mountedUi.isRemoved()) {
            mountedUi.getDragHandler().stopDrag();
            removeWidget(mountedUi.getWidget());
            mountedUi.onRemoved();
        }
        mountedUi = null;
    }

    @Override
    public boolean mouseClicked(double x, double y, int button) {
        if (mountedUi != null && !mountedUi.isRemoved()) {
            mountedUi.refreshHoveredElementAtScreen((float) x, (float) y);
        }
        return super.mouseClicked(x, y, button);
    }

    @Override
    protected void onReturnToParent() {
        try {
            releaseMountedUi();
        } finally {
            super.onReturnToParent();
        }
    }

    @Override
    public void removed() {
        try {
            releaseMountedUi();
        } finally {
            super.removed();
        }
    }

    @Override
    public List<Rect2i> getExclusionZones() {
        return RemoteDeviceMenuNavigation.includeRootReturn(this, super.getExclusionZones());
    }

    @Override
    public void drawBG(GuiGraphics graphics, int x, int y, int mouseX, int mouseY, float ticks) {
        if (background != null) {
            LdlibScreens.renderBackground(background, graphics, x, y, imageWidth, imageHeight, mouseX, mouseY, ticks);
        }
    }
}
