package com.moakiee.ae2lt.mixin.client;

import appeng.client.gui.AEBaseScreen;
import appeng.client.gui.me.crafting.CraftConfirmScreen;
import appeng.client.gui.style.ScreenStyle;
import appeng.client.gui.style.StyleManager;
import appeng.core.definitions.AEItems;
import appeng.menu.me.crafting.CraftConfirmMenu;
import com.moakiee.ae2lt.client.crafting.AE2LtCraftConfirmScreen;
import com.moakiee.ae2lt.client.crafting.OrderPriorityScreen;
import com.moakiee.ae2lt.crafting.report.CraftingReportMenuState;
import com.moakiee.ae2lt.client.widgets.ItemIconButton;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Leaves other mods' confirmation constructors and routing intact. */
@Mixin(value = CraftConfirmScreen.class, remap = false)
public abstract class CraftConfirmReportRoutingMixin extends AEBaseScreen<CraftConfirmMenu> {
    @Unique
    private Inventory ae2lt$inventory;

    @Unique
    private Component ae2lt$title;

    @Unique
    private ItemIconButton ae2lt$loopReport;
    @Unique
    private OrderPriorityScreen.PriorityButton ae2lt$orderPriority;

    protected CraftConfirmReportRoutingMixin(
            CraftConfirmMenu menu, Inventory inventory, Component title, ScreenStyle style) {
        super(menu, inventory, title, style);
    }

    @Inject(method = "<init>", at = @At("RETURN"))
    private void ae2lt$captureReportContext(
            CraftConfirmMenu menu, Inventory inventory, Component title, ScreenStyle style, CallbackInfo ci) {
        ae2lt$inventory = inventory;
        ae2lt$title = title;
        ae2lt$orderPriority = new OrderPriorityScreen.PriorityButton(button ->
                switchToScreen(new OrderPriorityScreen((CraftConfirmScreen) (Object) this)));
        addToLeftToolbar(ae2lt$orderPriority);
        if (!((Object) this instanceof AE2LtCraftConfirmScreen)) {
            ae2lt$loopReport = new ItemIconButton(AEItems.BLANK_PATTERN.asItem(),
                    Component.translatable("gui.ae2lt.unencoded_loop.open"), button -> ae2lt$openReport());
            ae2lt$loopReport.setVisibility(false);
            addToLeftToolbar(ae2lt$loopReport);
        }
    }

    @Inject(method = "updateBeforeRender", at = @At("TAIL"))
    private void ae2lt$routeReport(CallbackInfo ci) {
        if (menu instanceof CraftingReportMenuState state) {
            ae2lt$orderPriority.update(state);
        }
        if (ae2lt$loopReport != null && menu instanceof CraftingReportMenuState state) {
            ae2lt$loopReport.setVisibility(!state.ae2lt$getUnencodedLoops().isEmpty());
            if (state.ae2lt$shouldShowReport()) ae2lt$openReport();
        }
    }

    @Unique
    private void ae2lt$openReport() {
        switchToScreen(new AE2LtCraftConfirmScreen(menu, ae2lt$inventory, ae2lt$title,
                StyleManager.loadStyleDoc("/screens/ae2lt_craft_confirm.json")));
    }

    /** Keep the guarded/Shift-force submission path on the inherited native start button. */
    @Inject(method = "start", at = @At("HEAD"), cancellable = true)
    private void ae2lt$startReportJob(CallbackInfo ci) {
        if ((Object) this instanceof AE2LtCraftConfirmScreen report) {
            report.startJob();
            ci.cancel();
        }
    }
}
