package com.moakiee.ae2lt.block;

import appeng.api.features.GridLinkables;
import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;

import com.moakiee.ae2lt.blockentity.WirelessOverloadedControllerBlockEntity;
import com.moakiee.ae2lt.grid.FrequencySecurityLevel;
import com.moakiee.ae2lt.grid.WirelessFrequencyManager;
import com.moakiee.ae2lt.menu.FrequencyMenu;

/**
 * Block for the Wireless Overloaded Controller (normal version).
 * Opens the frequency management GUI on right-click.
 */
public class WirelessOverloadedControllerBlock extends OverloadedControllerBlock {

    @Override
    protected InteractionResult useItemOn(ItemStack stack,
            BlockState state, Level level, BlockPos pos, Player player,
            InteractionHand hand, BlockHitResult hit) {
        var handler = GridLinkables.get(stack.getItem());
        if (handler == null || !handler.canLink(stack)) {
            return super.useItemOn(stack, state, level, pos, player, hand, hit);
        }
        if (!level.isClientSide() && player instanceof ServerPlayer sp
                && level.getBlockEntity(pos) instanceof WirelessOverloadedControllerBlockEntity be) {
            if (player.isSpectator() || !player.mayBuild() || !level.mayInteract(player, pos)) {
                return InteractionResult.FAIL;
            }
            var manager = WirelessFrequencyManager.get();
            var frequency = manager == null ? null : manager.getFrequency(be.getFrequencyId());
            if (frequency != null && !frequency.getPlayerAccess(sp).canUse()) {
                sp.sendOverlayMessage(Component.translatable("ae2lt.gui.error.no_access")
                        .withStyle(ChatFormatting.RED));
                return InteractionResult.FAIL;
            }
            handler.link(stack, GlobalPos.of(level.dimension(), pos));
            player.getInventory().setChanged();
            sp.sendOverlayMessage(Component.translatable("ae2lt.wireless_coverage.bound")
                    .withStyle(ChatFormatting.GREEN));
        }
        return InteractionResult.SUCCESS;
    }

    @Override
    public void appendHoverText(ItemStack stack, Item.TooltipContext context, java.util.function.Consumer<Component> lines,
            TooltipFlag flag) {
        super.appendHoverText(stack, context, lines, flag);
        lines.accept(Component.translatable(this instanceof AdvancedWirelessOverloadedControllerBlock
                ? "tooltip.ae2lt.wireless_coverage.all_dimensions"
                : "tooltip.ae2lt.wireless_coverage.same_dimension").withStyle(ChatFormatting.AQUA));
        lines.accept(Component.translatable("tooltip.ae2lt.wireless_coverage.bind").withStyle(ChatFormatting.GRAY));
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player,
                                               BlockHitResult hitResult) {
        if (level.getBlockEntity(pos) instanceof WirelessOverloadedControllerBlockEntity be) {
            if (!level.isClientSide() && player instanceof ServerPlayer sp) {
                // Same membership gate as the receiver: a bound
                // controller rejects non-members on PRIVATE, but
                // ENCRYPTED still opens so strangers can type the
                // password in the Selection tab (and be enrolled via
                // {@code enrollAsUser} on a hash match). Unbound
                // controllers stay open so the placer can configure.
                int freqId = be.getFrequencyId();
                if (freqId > 0) {
                    var manager = WirelessFrequencyManager.get();
                    var freq = manager == null ? null : manager.getFrequency(freqId);
                    if (freq != null
                            && !freq.getPlayerAccess(sp).canUse()
                            && freq.getSecurity() != FrequencySecurityLevel.ENCRYPTED) {
                        com.moakiee.ae2lt.recipe.compat.LegacyPlayerMessages.display(sp,
                                Component.translatable("ae2lt.gui.error.no_access")
                                        .withStyle(ChatFormatting.RED),
                                true);
                        return (false ? InteractionResult.SUCCESS : InteractionResult.SUCCESS_SERVER);
                    }
                }
                sp.openMenu(new net.minecraft.world.SimpleMenuProvider(
                        (id, inv, p) -> new FrequencyMenu(id, inv, be),
                        be.getBlockState().getBlock().getName()
                ), buf -> FrequencyMenu.writeExtraData(buf, be, false));
            }
            return (level.isClientSide() ? InteractionResult.SUCCESS : InteractionResult.SUCCESS_SERVER);
        }

        return super.useWithoutItem(state, level, pos, player, hitResult);
    }
}
