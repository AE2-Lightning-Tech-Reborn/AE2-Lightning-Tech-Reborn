package com.moakiee.ae2lt.ui;

import appeng.api.config.Actionable;
import appeng.api.stacks.AEItemKey;
import com.moakiee.ae2lt.logic.interfaces.OverloadedInterfaceLogic;
import com.moakiee.ae2lt.menu.ProxiedStorageClicks;
import java.util.function.BooleanSupplier;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

/** A network view, not a local inventory: clicks and quick insertion must operate on the proxy. */
public final class NativeProxiedStorageSlot extends Slot {
    private final OverloadedInterfaceLogic.ProxiedStorageInv proxy;
    private final int index;
    private final BooleanSupplier active;

    public NativeProxiedStorageSlot(OverloadedInterfaceLogic.ProxiedStorageInv proxy, int index,
            BooleanSupplier active) {
        super(new SimpleContainer(1), 0, 0, 0);
        this.proxy = proxy;
        this.index = index;
        this.active = active;
    }

    @Override
    public ItemStack getItem() {
        // The existing key/long-amount view draws the stock; never expose it as a movable local stack.
        return ItemStack.EMPTY;
    }

    @Override
    public boolean mayPlace(ItemStack stack) {
        // Vanilla drag/replacement writes cannot represent a network insertion receipt.
        return false;
    }

    @Override
    public boolean isActive() {
        return active.getAsBoolean();
    }

    @Override
    public boolean isHighlightable() {
        return false;
    }

    public boolean isQuickMoveDestination() {
        // One insertion destination for the whole network, independent of the displayed page/key.
        return index == 0;
    }

    @Override
    public ItemStack safeInsert(ItemStack stack, int increment) {
        if (!stack.isEmpty() && increment > 0) {
            long inserted = proxy.proxyInsert(AEItemKey.of(stack), Math.min(increment, stack.getCount()),
                    Actionable.MODULATE);
            stack.shrink((int) inserted);
        }
        return stack;
    }

    public void clicked(int button, ClickType click, Player player) {
        if (!isActive() || player.level().isClientSide()) {
            return;
        }
        switch (click) {
            case PICKUP -> {
                if (button == 0 || button == 1) ProxiedStorageClicks.pickup(proxy, index, button, player);
            }
            case QUICK_MOVE -> ProxiedStorageClicks.quickMove(proxy, index, player);
            case SWAP -> ProxiedStorageClicks.swap(proxy, index, button, player);
            case THROW -> ProxiedStorageClicks.drop(proxy, index, button, player);
            case CLONE -> ProxiedStorageClicks.clone(proxy, index, player);
            default -> { }
        }
    }
}
