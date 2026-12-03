package com.moakiee.ae2lt.mixin.ae2wtlib;

import java.util.HashMap;
import java.util.Map;
import java.util.Objects;

import appeng.api.networking.IGrid;
import appeng.api.upgrades.UpgradeInventories;
import appeng.items.tools.powered.WirelessTerminalItem;
import appeng.menu.locator.MenuLocator;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.moakiee.ae2lt.integration.ae2wtlib.Ae2wtlibIntegration;
import com.moakiee.ae2lt.integration.ae2wtlib.HudTerminalSelection;
import com.moakiee.ae2lt.integration.ae2wtlib.RestockHudSnapshot;
import com.moakiee.ae2lt.integration.ae2wtlib.TianshuMagnetConfigContext;
import de.mari_023.ae2wtlib.AE2wtlib;
import de.mari_023.ae2wtlib.terminal.ItemWT;
import de.mari_023.ae2wtlib.terminal.WTMenuHost;
import de.mari_023.ae2wtlib.wct.CraftingTerminalHandler;
import de.mari_023.ae2wtlib.wct.magnet_card.MagnetHost;
import de.mari_023.ae2wtlib.wut.WUTHandler;
import net.minecraft.core.GlobalPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = CraftingTerminalHandler.class, remap = false)
public abstract class CraftingTerminalHandlerMixin implements HudTerminalSelection {
    @Shadow private ItemStack craftingTerminal;
    @Shadow private WTMenuHost menuHost;
    @Shadow private MenuLocator locator;
    @Shadow @Final private Player player;
    @Shadow public abstract void invalidateCache();
    @Shadow private WTMenuHost getMenuHost() { throw new AssertionError(); }
    @Unique private boolean ae2lt$tianshuFallback;
    @Unique private GlobalPos ae2lt$cachedLinkedPosition;
    @Unique private long ae2lt$cachedQuantumFrequency;
    @Unique private int ae2lt$lastNativeLookupTick = -1;
    @Unique private int ae2lt$lastSelectionRefreshTick = -1;
    @Unique private WTMenuHost ae2lt$hudHost;
    @Unique private IGrid ae2lt$hudGrid;
    @Unique private volatile RestockHudSnapshot ae2lt$hud = RestockHudSnapshot.EMPTY;

    @WrapOperation(method = "getMenuHost()Lde/mari_023/ae2wtlib/terminal/WTMenuHost;",
            at = @At(value = "INVOKE", target = "Lde/mari_023/ae2wtlib/wut/WUTHandler;findTerminal(Lnet/minecraft/world/entity/player/Player;Ljava/lang/String;)Lappeng/menu/locator/MenuLocator;"),
            require = 1)
    private MenuLocator ae2lt$findTianshuAfterNative(Player player, String terminal,
            Operation<MenuLocator> original) {
        MenuLocator nativeLocator = original.call(player, terminal);
        MenuLocator selected = nativeLocator != null ? nativeLocator
                : WUTHandler.findTerminal(player, Ae2wtlibIntegration.TIANSHU_TERMINAL_NAME);
        boolean fallback = nativeLocator == null && selected != null;
        if (!craftingTerminal.isEmpty() && (selected == null || fallback != ae2lt$tianshuFallback
                || WUTHandler.getItemStackFromLocator(player, selected) != craftingTerminal)) {
            invalidateCache();
        }
        ae2lt$tianshuFallback = fallback;
        return selected;
    }

    @Inject(method = "getCraftingTerminal()Lnet/minecraft/world/item/ItemStack;",
            at = @At("HEAD"), cancellable = true, require = 1)
    private void ae2lt$fixedConfigOrNativeCache(CallbackInfoReturnable<ItemStack> cir) {
        if (ae2lt$offServerThread()) {
            cir.setReturnValue(ae2lt$hud.terminal());
            return;
        }
        var self = (CraftingTerminalHandler) (Object) this;
        var binding = TianshuMagnetConfigContext.binding(self);
        if (binding != null) {
            cir.setReturnValue(binding.requireStack());
        } else ae2lt$refreshCachedSelection();
    }

    @Inject(method = "getMenuHost()Lde/mari_023/ae2wtlib/terminal/WTMenuHost;",
            at = @At("HEAD"), cancellable = true, require = 1)
    private void ae2lt$validateSelectionBeforeHost(CallbackInfoReturnable<WTMenuHost> cir) {
        if (ae2lt$offServerThread()) cir.setReturnValue(null);
        else ae2lt$invalidateStaleSelection();
    }

    @Inject(method = "getMenuHost()Lde/mari_023/ae2wtlib/terminal/WTMenuHost;",
            at = @At("RETURN"), require = 1)
    private void ae2lt$keepTerminalAndHostTogether(CallbackInfoReturnable<WTMenuHost> cir) {
        if (ae2lt$offServerThread()) return;
        var host = cir.getReturnValue();
        if (host != ae2lt$hudHost) ae2lt$clearHud();
        craftingTerminal = host == null ? ItemStack.EMPTY : host.getItemStack();
        ae2lt$cachedLinkedPosition = ae2lt$linkedPosition(craftingTerminal);
        ae2lt$cachedQuantumFrequency = ae2lt$quantumFrequency(craftingTerminal);
    }

    @Inject(method = "getMagnetHost()Lde/mari_023/ae2wtlib/wct/magnet_card/MagnetHost;",
            at = @At("HEAD"), cancellable = true, require = 1)
    private void ae2lt$refreshBeforeReadingFilters(CallbackInfoReturnable<MagnetHost> cir) {
        if (ae2lt$offServerThread()) cir.setReturnValue(null);
        else ae2lt$refreshCachedSelection();
    }

    @Unique
    private void ae2lt$refreshCachedSelection() {
        ae2lt$invalidateStaleSelection();
        if (!(player instanceof ServerPlayer serverPlayer) || !serverPlayer.server.isSameThread()) return;
        ae2lt$invalidateStaleSelection();
        int tick = serverPlayer.server.getTickCount();
        if (menuHost != null && ae2lt$lastSelectionRefreshTick != tick) {
            ae2lt$lastSelectionRefreshTick = tick;
            getMenuHost();
        }
    }

    @Unique
    private void ae2lt$invalidateStaleSelection() {
        if (menuHost == null) return;
        var target = menuHost.getItemStack();
        String terminal = ae2lt$tianshuFallback ? Ae2wtlibIntegration.TIANSHU_TERMINAL_NAME
                : Ae2wtlibIntegration.NATIVE_CRAFTING_TERMINAL_NAME;
        boolean valid = WUTHandler.hasTerminal(target, terminal);
        if (valid) {
            var slot = menuHost.getSlot();
            valid = slot != null ? slot >= 0 && slot < player.getInventory().getContainerSize()
                    && player.getInventory().getItem(slot) == target
                    : locator != null && WUTHandler.getItemStackFromLocator(player, locator) == target;
        }
        if (!valid || !Objects.equals(ae2lt$cachedLinkedPosition, ae2lt$linkedPosition(target))
                || ae2lt$cachedQuantumFrequency != ae2lt$quantumFrequency(target)
                || ae2lt$tianshuFallback && ae2lt$hasNativeTerminalThisTick()) invalidateCache();
    }

    @Unique
    private static GlobalPos ae2lt$linkedPosition(ItemStack stack) {
        return stack.getItem() instanceof WirelessTerminalItem terminal ? terminal.getLinkedPosition(stack) : null;
    }

    @Unique
    private static long ae2lt$quantumFrequency(ItemStack stack) {
        var tag = stack.getTag();
        if (tag == null || !tag.contains("singularity")) return 0;
        long frequency = ItemWT.getQEFrequency(stack, null);
        return frequency != 0 && UpgradeInventories.forItem(stack, WUTHandler.getUpgradeCardCount())
                .isInstalled(AE2wtlib.QUANTUM_BRIDGE_CARD) ? frequency : 0;
    }

    @Unique
    private boolean ae2lt$hasNativeTerminalThisTick() {
        if (!(player instanceof ServerPlayer serverPlayer) || !serverPlayer.server.isSameThread()) return false;
        int tick = serverPlayer.server.getTickCount();
        if (ae2lt$lastNativeLookupTick == tick) return false;
        ae2lt$lastNativeLookupTick = tick;
        return WUTHandler.findTerminal(player, Ae2wtlibIntegration.NATIVE_CRAFTING_TERMINAL_NAME) != null;
    }

    @Unique
    private boolean ae2lt$offServerThread() {
        return player instanceof ServerPlayer serverPlayer && !serverPlayer.server.isSameThread();
    }

    @Override
    public void ae2lt$checkHudSelection() {
        if (ae2lt$offServerThread() || ae2lt$hudHost == null) return;
        ae2lt$invalidateStaleSelection();
        if (ae2lt$hudHost != null && (menuHost != ae2lt$hudHost || !ItemWT.getBoolean(craftingTerminal, "restock")
                || !menuHost.rangeCheck() || ae2lt$grid(menuHost) != ae2lt$hudGrid)) {
            ae2lt$clearHud();
        }
    }

    @Override
    public void ae2lt$publishHudAmounts(Map<Item, Long> amounts) {
        if (ae2lt$offServerThread() || menuHost == null) return;
        var grid = ae2lt$grid(menuHost);
        if (grid == null || !ItemWT.getBoolean(craftingTerminal, "restock")) {
            ae2lt$clearHud();
            return;
        }
        ae2lt$hudHost = menuHost;
        ae2lt$hudGrid = grid;
        ae2lt$hud = new RestockHudSnapshot(craftingTerminal, amounts);
    }

    @Unique
    private static IGrid ae2lt$grid(WTMenuHost host) {
        var node = host.getActionableNode();
        return node == null ? null : node.getGrid();
    }

    @Unique
    private void ae2lt$clearHud() {
        ae2lt$hud = RestockHudSnapshot.EMPTY;
        ae2lt$hudHost = null;
        ae2lt$hudGrid = null;
    }

    @Inject(method = "inRange()Z", at = @At("HEAD"), cancellable = true, require = 1)
    private void ae2lt$readPublishedRange(CallbackInfoReturnable<Boolean> cir) {
        if (ae2lt$offServerThread()) cir.setReturnValue(ae2lt$hud.available());
    }

    @Inject(method = "setRestockAbleItems(Ljava/util/HashMap;)V", at = @At("HEAD"), cancellable = true, require = 1)
    private void ae2lt$receiveHudAmounts(HashMap<Item, Long> amounts, CallbackInfo ci) {
        if (ae2lt$offServerThread()) ci.cancel();
    }

    @Inject(method = "isRestockable(Lnet/minecraft/world/item/ItemStack;)Z",
            at = @At("HEAD"), cancellable = true, require = 1)
    private void ae2lt$readHudRestockable(ItemStack stack, CallbackInfoReturnable<Boolean> cir) {
        if (ae2lt$offServerThread()) {
            cir.setReturnValue(ae2lt$hud.isRestockable(stack));
        }
    }

    @Inject(method = "getAccessibleAmount(Lnet/minecraft/world/item/ItemStack;)J",
            at = @At("HEAD"), cancellable = true, require = 1)
    private void ae2lt$readHudAmount(ItemStack stack, CallbackInfoReturnable<Long> cir) {
        if (ae2lt$offServerThread()) {
            cir.setReturnValue(ae2lt$hud.accessibleAmount(stack));
        }
    }

    @Inject(method = "invalidateCache()V", at = @At("HEAD"), cancellable = true, require = 1)
    private void ae2lt$keepClientInvalidationLocal(CallbackInfo ci) {
        if (ae2lt$offServerThread()) ci.cancel();
    }

    @Inject(method = "invalidateCache()V", at = @At("TAIL"), require = 1)
    private void ae2lt$clearSelectionState(CallbackInfo ci) {
        ae2lt$tianshuFallback = false;
        ae2lt$cachedLinkedPosition = null;
        ae2lt$cachedQuantumFrequency = 0;
        ae2lt$clearHud();
    }
}
