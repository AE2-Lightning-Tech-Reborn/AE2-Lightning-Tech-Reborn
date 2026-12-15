package com.moakiee.ae2lt.machine.largeoverload;

import java.util.List;
import java.util.UUID;
import com.moakiee.ae2lt.logic.world.PlayerWorldActions;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.UseOnContext;

/** A one-time ledger reference, so copying item NBT cannot duplicate stored fluid/lightning/products. */
public final class LargeFactoryRecoveryItem extends Item {
    public LargeFactoryRecoveryItem(Properties properties) { super(properties); }
    public static ItemStack create(UUID account) {
        var stack = new ItemStack(LargeFactoryRegistration.RECOVERY.get());
        stack.getOrCreateTag().putUUID("FactoryAccount", account);
        return stack;
    }
    @Override public InteractionResult onItemUseFirst(ItemStack stack, UseOnContext context) {
        return tryRecover(context);
    }
    @Override public InteractionResult useOn(UseOnContext context) {
        return tryRecover(context);
    }
    private InteractionResult tryRecover(UseOnContext context) {
        var tag = context.getItemInHand().getTag();
        if (tag == null || !tag.hasUUID("FactoryAccount") || !(context.getLevel().getBlockEntity(context.getClickedPos()) instanceof LargeFactoryHatchBlockEntity hatch)) return InteractionResult.PASS;
        var player = context.getPlayer();
        if (player != null && player.isSpectator()) return InteractionResult.FAIL;
        if (!context.getLevel().isClientSide) {
            if (player != null && !PlayerWorldActions.mayInteract(player, context.getLevel(), context.getClickedPos(),
                    context.getHand(), context.getClickedFace(), context.getClickLocation())) {
                return InteractionResult.FAIL;
            }
            boolean complete = hatch.recoverParcel(tag.getUUID("FactoryAccount"));
            if (complete) context.getItemInHand().shrink(1);
            if (player != null) player.displayClientMessage(Component.translatable(
                    complete ? "ae2lt.large_factory.recovery_complete" : "ae2lt.large_factory.recovery_pending"), true);
        }
        return InteractionResult.sidedSuccess(context.getLevel().isClientSide);
    }
    @Override public void appendHoverText(ItemStack stack, net.minecraft.world.level.Level level, List<Component> tooltip, TooltipFlag flag) {
        tooltip.add(Component.translatable("ae2lt.large_factory.recovery_hint"));
    }
}
