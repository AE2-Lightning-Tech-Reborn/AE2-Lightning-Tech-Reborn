package com.moakiee.ae2lt.mixin.big;

import appeng.api.storage.ISubMenuHost;
import appeng.menu.AEBaseMenu;
import appeng.menu.MenuOpener;
import appeng.menu.guisync.GuiSync;
import appeng.menu.me.crafting.*;

import com.moakiee.ae2lt.crafting.big.*;
import com.moakiee.thunderbolt.core.storage.big.*;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.MenuType;

import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.math.BigInteger;

@Mixin(value = CraftAmountMenu.class, remap = false)
public abstract class BigCraftAmountMenuMixin extends AEBaseMenu implements BigAmountMenu {
    @Shadow
    public abstract ISubMenuHost getHost();

    @Shadow
    public abstract appeng.api.stacks.GenericStack getWhatToCraft();

    @Unique
    @GuiSync(30200)
    private boolean ae2lt$bigAvailable;

    @Unique
    @GuiSync(30202)
    private boolean ae2lt$longAvailable;

    @Unique
    @GuiSync(30201)
    private String ae2lt$initialAmount = "";

    protected BigCraftAmountMenuMixin(MenuType<?> type, int id, Inventory inv, Object host) {
        super(type, id, inv, host);
    }

    @Inject(method = "<init>", at = @At("RETURN"))
    private void ae2lt$init(int id, Inventory inv, ISubMenuHost host, CallbackInfo ci) {
        ae2lt$refreshAvailability();
    }

    @Override
    public void broadcastChanges() {
        ae2lt$refreshAvailability();
        super.broadcastChanges();
    }

    @Unique
    private void ae2lt$refreshAvailability() {
        if (!isClientSide()) {
            ae2lt$longAvailable = BigCraftingMenus.planningContext(getHost()) != null;
            ae2lt$bigAvailable = ae2lt$longAvailable && BigCraftingMenus.available(getHost()) != null;
        }
    }

    public boolean ae2lt$longAvailable() {
        return ae2lt$longAvailable;
    }

    public boolean ae2lt$bigAvailable() {
        return ae2lt$bigAvailable;
    }

    public String ae2lt$initialAmount() {
        return ae2lt$initialAmount;
    }

    public void ae2lt$initialAmount(BigInteger amount) {
        ae2lt$initialAmount = amount.toString();
    }

    public void ae2lt$confirm(BigInteger amount, boolean missing, boolean autoStart) {
        var context = BigCraftingMenus.planningContext(getHost());
        if (!(getPlayer() instanceof ServerPlayer player)
                || !stillValid(player)
                || context == null
                || getWhatToCraft() == null) return;
        BigAmounts.nonNegative(amount);
        var key = getWhatToCraft().what();
        if (amount.signum() <= 0) return;
        if (missing) {
            var stock =
                    BigStorageOps.snapshot(
                            context.grid().getStorageService().getInventory(),
                            getActionSource());
            amount = amount.subtract(stock.getOrDefault(key, BigInteger.ZERO));
        }
        if (amount.signum() <= 0) {
            getHost().returnToMainMenu(player, (CraftAmountMenu) (Object) this);
            return;
        }
        boolean exact = amount.compareTo(BigInteger.valueOf(Long.MAX_VALUE)) > 0;
        if (exact && BigCraftingMenus.available(getHost()) == null) return;
        if (MenuOpener.open(CraftConfirmMenu.TYPE, player, getLocator())) {
            var confirm = (CraftConfirmMenu) player.containerMenu;
            confirm.setAutoStart(autoStart);
            if (!((com.moakiee.thunderbolt.api.crafting.CraftingRequestMenu) confirm)
                    .thunderbolt$planRequest(key, amount, appeng.api.networking.crafting.CalculationStrategy.REPORT_MISSING_ITEMS)) {
                confirm.goBack();
            }
        }
    }
}
