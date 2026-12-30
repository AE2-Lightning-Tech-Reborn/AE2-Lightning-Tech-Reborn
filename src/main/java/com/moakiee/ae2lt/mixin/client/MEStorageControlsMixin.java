package com.moakiee.ae2lt.mixin.client;

import appeng.client.gui.AEBaseScreen;
import appeng.client.gui.WidgetContainer;
import appeng.client.gui.me.common.MEStorageScreen;
import appeng.client.gui.style.ScreenStyle;
import appeng.client.gui.widgets.IScrollSource;
import appeng.client.gui.widgets.Scrollbar;
import appeng.core.AEConfig;
import appeng.menu.me.common.MEStorageMenu;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.moakiee.ae2lt.client.gui.LargeStackCountRenderer;
import com.moakiee.ae2lt.client.ldlib.LdlibTerminalScrollbar;
import com.moakiee.ae2lt.client.ldlib.LdlibToolbarHost;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.Rect2i;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * LDLib-hosted terminals give Repo a native LDLib scroll source and keep AE2's slot input.
 * The drawFG/renderSlot quantity-label hooks are independent of the scrolling path.
 */
@Mixin(value = MEStorageScreen.class, remap = false)
public abstract class MEStorageControlsMixin extends AEBaseScreen<MEStorageMenu>
        implements LdlibTerminalScrollbar.Host {
    @Unique private LdlibTerminalScrollbar ae2lt$scrollbar;

    protected MEStorageControlsMixin(MEStorageMenu menu, Inventory inventory, Component title, ScreenStyle style) {
        super(menu, inventory, title, style);
    }

    @WrapOperation(method = "<init>", at = @At(value = "INVOKE",
            target = "Lappeng/client/gui/WidgetContainer;addScrollBar(Ljava/lang/String;Lappeng/client/gui/widgets/Scrollbar$Style;)Lappeng/client/gui/widgets/Scrollbar;"))
    private Scrollbar ae2lt$createScrollbar(WidgetContainer widgets, String id, Scrollbar.Style style,
                                          Operation<Scrollbar> original) {
        if (!ae2lt$hasLdlibControls()) return original.call(widgets, id, style);
        ae2lt$scrollbar = new LdlibTerminalScrollbar(style);
        ae2lt$scrollbar.setId(id);
        // The inherited field stays empty: neither an AE2 widget nor a second row state is registered.
        return null;
    }

    @ModifyArg(method = "<init>", at = @At(value = "INVOKE",
            target = "Lappeng/client/gui/me/common/Repo;<init>(Lappeng/client/gui/widgets/IScrollSource;Lappeng/client/gui/widgets/ISortSource;)V"), index = 0)
    private IScrollSource ae2lt$scrollSource(IScrollSource original) {
        return ae2lt$scrollbar == null ? original : ae2lt$scrollbar;
    }

    @Override
    public LdlibTerminalScrollbar ae2lt$getTerminalScrollbar() {
        return ae2lt$scrollbar;
    }

    @WrapOperation(method = "updateScrollbar", at = @At(value = "INVOKE",
            target = "Lappeng/client/gui/widgets/Scrollbar;setHeight(I)Lappeng/client/gui/widgets/Scrollbar;"))
    private Scrollbar ae2lt$setScrollHeight(Scrollbar scrollbar, int height, Operation<Scrollbar> original) {
        if (ae2lt$scrollbar == null) return original.call(scrollbar, height);
        var bounds = new Rect2i(0, 0, imageWidth, imageHeight);
        var position = getStyle().getWidget("scrollbar").resolve(bounds);
        ae2lt$scrollbar.setGeometry(position.getX(), position.getY(), Math.max(0, height));
        return null;
    }

    @WrapOperation(method = "updateScrollbar", at = @At(value = "INVOKE",
            target = "Lappeng/client/gui/widgets/Scrollbar;setRange(III)V"))
    private void ae2lt$setScrollRange(Scrollbar scrollbar, int min, int max, int pageSize, Operation<Void> original) {
        if (ae2lt$scrollbar == null) original.call(scrollbar, min, max, pageSize);
        else ae2lt$scrollbar.setRange(min, max, pageSize);
    }

    @Inject(method = "mouseScrolled", at = @At("HEAD"), cancellable = true)
    private void ae2lt$scrollHoveredControl(double x, double y, double deltaX, double deltaY,
                                           CallbackInfoReturnable<Boolean> cir) {
        if (ae2lt$scrollbar == null) return;
        var target = ae2lt$scrollbar.scrollTarget(x, y);
        if (target != null) {
            cir.setReturnValue(ae2lt$scrollbar.mouseScrolled(target, x, y, deltaX, deltaY));
        }
    }

    @WrapOperation(method = "mouseScrolled", at = @At(value = "INVOKE",
            target = "Lappeng/client/gui/AEBaseScreen;mouseScrolled(DDDD)Z"))
    private boolean ae2lt$scrollRows(AEBaseScreen<?> screen, double x, double y, double deltaX, double deltaY,
                                    Operation<Boolean> original) {
        return ae2lt$scrollbar == null ? original.call(screen, x, y, deltaX, deltaY)
                : ae2lt$scrollbar.mouseScrolled(null, x, y, deltaX, deltaY);
    }

    @WrapOperation(method = {"drawFG", "renderSlot"}, at = @At(value = "INVOKE",
            target = "Lappeng/client/gui/me/common/StackSizeRenderer;renderSizeLabel(Lnet/minecraft/client/gui/GuiGraphics;Lnet/minecraft/client/gui/Font;FFLjava/lang/String;)V"))
    private void ae2lt$drawCount(GuiGraphics graphics, Font font, float x, float y, String count,
                                 Operation<Void> original) {
        if (ae2lt$hasLdlibControls()) {
            LargeStackCountRenderer.renderTerminalLabel(graphics, font, x, y, count, AEConfig.instance().isUseLargeFonts());
        } else {
            original.call(graphics, font, x, y, count);
        }
    }

    @WrapOperation(method = "renderSlot", at = @At(value = "INVOKE",
            target = "Lappeng/client/gui/me/common/StackSizeRenderer;renderSizeLabel(Lnet/minecraft/client/gui/GuiGraphics;Lnet/minecraft/client/gui/Font;FFLjava/lang/String;Z)V"))
    private void ae2lt$drawCountWithFont(GuiGraphics graphics, Font font, float x, float y, String count,
                                         boolean largeFont, Operation<Void> original) {
        if (ae2lt$hasLdlibControls()) {
            LargeStackCountRenderer.renderTerminalLabel(graphics, font, x, y, count, largeFont);
        } else {
            original.call(graphics, font, x, y, count, largeFont);
        }
    }

    @Unique
    private boolean ae2lt$hasLdlibControls() {
        return (Object) this instanceof LdlibToolbarHost;
    }
}
