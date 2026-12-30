package com.moakiee.ae2lt.arc.item;

import com.moakiee.ae2lt.arc.ArcRegistration;
import com.moakiee.ae2lt.arc.block.ArcDeflectorBlock;
import com.moakiee.ae2lt.arc.block.ArcPrismBlock;
import com.moakiee.ae2lt.arc.engine.ArcConstants;
import com.moakiee.ae2lt.arc.world.ArcTopologyHooks;
import com.moakiee.ae2lt.registry.ModDataComponents;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

import java.util.List;

/**
 * Arc Analyzer & prism orientation tool.
 * - Default auto-follow crosshair (no binding required)
 * - Right-click prism: rotate 6 orientations
 * - Right-click discharger or connected conductor/electrode/matrix: lock single circuit
 * - Shift+Right-click discharger/conductor/electrode/matrix: toggle in 4-circuit watch group
 * - Shift+Right-click air: clear bindings and return to auto-follow mode
 */
public class ArcAnalyzerItem extends Item {
    public ArcAnalyzerItem(Properties properties) {
        super(properties.stacksTo(1));
    }

    public static ArcAnalyzerBindings getBindings(ItemStack stack) {
        ArcAnalyzerBindings bindings = stack.get(ModDataComponents.ARC_ANALYZER_BINDINGS.get());
        return bindings == null ? ArcAnalyzerBindings.EMPTY : bindings;
    }

    public static void setBindings(ItemStack stack, ArcAnalyzerBindings bindings) {
        if (bindings == null || bindings.isEmpty()) {
            stack.remove(ModDataComponents.ARC_ANALYZER_BINDINGS.get());
        } else {
            stack.set(ModDataComponents.ARC_ANALYZER_BINDINGS.get(), bindings);
        }
    }

    @Override
    public InteractionResult useOn(UseOnContext context) {
        Level level = context.getLevel();
        BlockPos pos = context.getClickedPos();
        Player player = context.getPlayer();
        if (player == null) {
            return InteractionResult.PASS;
        }
        ItemStack stack = context.getItemInHand();
        BlockState state = level.getBlockState(pos);
        Block block = state.getBlock();
        boolean sneaking = player.isShiftKeyDown();

        // 1. Prism rotation on plain right-click (prisms are non-conductive, zero conflict with circuit locking)
        if (!sneaking && (block instanceof ArcPrismBlock || block instanceof ArcDeflectorBlock)) {
            return ArcPrismBlock.cycleOrientation(level, pos, state, player);
        }

        // 2. Conductive arc nodes (Discharger/Conductor/Electrodes/Matrix/Alloy):
        //    Right-click locks single circuit; Shift+Right-click toggles in 4-circuit watch group.
        if (isBindableConductiveBlock(block)) {
            if (level instanceof ServerLevel serverLevel) {
                BlockPos dischargerPos = block == ArcRegistration.ARC_DISCHARGER.get()
                        ? pos
                        : ArcTopologyHooks.resolveOwningDischarger(serverLevel, pos);
                if (dischargerPos == null) {
                    player.displayClientMessage(Component.translatable("message.ae2lt.arc.analyzer_unpowered"), true);
                    return InteractionResult.SUCCESS;
                }
                GlobalPos target = GlobalPos.of(serverLevel.dimension(), dischargerPos);
                ArcAnalyzerBindings current = getBindings(stack);
                if (sneaking) {
                    boolean wasBound = current.indexOf(target) >= 0;
                    ArcAnalyzerBindings next = current.toggle(target);
                    if (next == null) {
                        player.displayClientMessage(
                                Component.translatable("message.ae2lt.arc.analyzer_max_bound", ArcConstants.MAX_ANALYZER_BINDINGS),
                                true);
                    } else {
                        setBindings(stack, next);
                        player.displayClientMessage(
                                Component.translatable(wasBound
                                        ? "message.ae2lt.arc.analyzer_removed"
                                        : "message.ae2lt.arc.analyzer_added",
                                        dischargerPos.toShortString(), next.dischargers().size(), ArcConstants.MAX_ANALYZER_BINDINGS),
                                true);
                    }
                } else {
                    setBindings(stack, current.lockSingle(target));
                    player.displayClientMessage(
                            Component.translatable("message.ae2lt.arc.analyzer_locked", dischargerPos.toShortString()),
                            true);
                }
                level.playSound(null, pos, SoundEvents.EXPERIENCE_ORB_PICKUP, SoundSource.PLAYERS, 0.4F, 1.5F);
            }
            return InteractionResult.sidedSuccess(level.isClientSide);
        }

        return InteractionResult.PASS;
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (player.isShiftKeyDown()) {
            ArcAnalyzerBindings current = getBindings(stack);
            if (!current.isEmpty()) {
                if (!level.isClientSide) {
                    setBindings(stack, ArcAnalyzerBindings.EMPTY);
                    player.displayClientMessage(Component.translatable("message.ae2lt.arc.analyzer_cleared"), true);
                }
                return InteractionResultHolder.sidedSuccess(stack, level.isClientSide);
            }
        }
        return InteractionResultHolder.pass(stack);
    }

    private static boolean isBindableConductiveBlock(Block block) {
        return block == ArcRegistration.ARC_DISCHARGER.get()
                || block == ArcRegistration.ARC_CONDUCTOR.get()
                || block == ArcRegistration.ARC_POSITIVE_ELECTRODE.get()
                || block == ArcRegistration.ARC_NEGATIVE_ELECTRODE.get()
                || block == ArcRegistration.BREAKDOWN_ARC_ELECTRODE.get()
                || block == ArcRegistration.INSTANT_DISCHARGE_MATRIX.get()
                || block == ArcRegistration.IONIZED_ALLOY_BLOCK.get();
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltipComponents, TooltipFlag tooltipFlag) {
        ArcAnalyzerBindings bindings = getBindings(stack);
        if (bindings.isEmpty()) {
            tooltipComponents.add(Component.translatable("tooltip.ae2lt.arc_analyzer.mode_auto").withStyle(ChatFormatting.AQUA));
        } else {
            tooltipComponents.add(Component.translatable("tooltip.ae2lt.arc_analyzer.bound_count",
                    bindings.dischargers().size(), ArcConstants.MAX_ANALYZER_BINDINGS).withStyle(ChatFormatting.GOLD));
            for (int i = 0; i < bindings.dischargers().size(); i++) {
                GlobalPos gp = bindings.dischargers().get(i);
                tooltipComponents.add(Component.literal("  #" + (i + 1) + " " + gp.pos().toShortString())
                        .withStyle(ChatFormatting.GRAY));
            }
        }
        tooltipComponents.add(Component.translatable("tooltip.ae2lt.arc_analyzer.usage").withStyle(ChatFormatting.DARK_GRAY));
    }
}
