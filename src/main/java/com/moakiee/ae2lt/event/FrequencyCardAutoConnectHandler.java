package com.moakiee.ae2lt.event;

import appeng.api.implementations.parts.ICablePart;
import appeng.api.parts.IPartItem;
import appeng.parts.PartPlacement;
import appeng.util.InteractionUtil;
import com.moakiee.ae2lt.AE2LightningTech;
import com.moakiee.ae2lt.grid.wirelesslink.WirelessLinkRegistry;
import com.moakiee.ae2lt.item.FrequencyCardCandidateSelector.AutoFrequencies;
import com.moakiee.ae2lt.item.FrequencyCardConnections;
import com.moakiee.ae2lt.item.OverloadedFrequencyCardItem;
import com.moakiee.ae2lt.item.TerminalCardAccess;
import com.moakiee.ae2lt.logic.energy.WirelessEnergyAdmissions;
import com.moakiee.ae2lt.logic.world.PlayerWorldActions;
import com.moakiee.ae2lt.network.FrequencyCardUsePacket;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ServerLevelAccessor;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.event.level.block.BreakBlockEvent;

@EventBusSubscriber(modid = AE2LightningTech.MODID)
public final class FrequencyCardAutoConnectHandler {
    private FrequencyCardAutoConnectHandler() {
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onBlockPlaced(BlockEvent.EntityPlaceEvent event) {
        if (event.isCanceled()) return;
        if (!(event.getLevel() instanceof ServerLevelAccessor levelAccessor)) {
            return;
        }
        var registry = WirelessLinkRegistry.get();
        var level = levelAccessor.getLevel();
        ServerPlayer player = event.getEntity() instanceof ServerPlayer p && !p.isFakePlayer() ? p : null;
        var frequencies = player == null ? AutoFrequencies.NONE : OverloadedFrequencyCardItem.placementFrequencies(player);
        if (event instanceof BlockEvent.EntityMultiPlaceEvent multi) {
            // The inherited event position is only the first snapshot. Wands may report the entire placement here.
            var seen = new java.util.HashSet<BlockPos>();
            for (var snapshot : multi.getReplacedBlockSnapshots()) {
                if (seen.size() >= 8192) break;
                if (snapshot.getLevel() == level && seen.add(snapshot.getPos())) {
                    queuePlacedBlock(registry, player, level, snapshot.getPos(), frequencies);
                }
            }
        } else {
            queuePlacedBlock(registry, player, level, event.getPos(), frequencies);
        }
    }

    /** Compatibility entry for tools whose placement event precedes the actual world edit. */
    public static void onSuccessfulPlacement(ServerPlayer player, ServerLevel level, BlockPos pos) {
        if (player.isFakePlayer()) return;
        queuePlacedBlock(WirelessLinkRegistry.get(), player, level, pos,
                OverloadedFrequencyCardItem.placementFrequencies(player));
    }

    private static void queuePlacedBlock(WirelessLinkRegistry registry, ServerPlayer player, ServerLevel level,
                                         BlockPos pos, AutoFrequencies frequencies) {
        if (!level.isLoaded(pos)) return;
        if (registry != null && registry.isPotentialLinkTarget(level, pos)) {
            registry.queueClusterTopologyChange(level, pos);
            if (frequencies.me() > 0) registry.queuePlacedBlockAutoConnect(player, level, pos, frequencies.me());
        }
        if (frequencies.fe() > 0) WirelessEnergyAdmissions.placed(player, level, pos, frequencies.fe());
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onBlockBreak(BreakBlockEvent event) {
        if (event.isCanceled() || !(event.getLevel() instanceof ServerLevelAccessor levelAccessor)) {
            return;
        }
        var registry = WirelessLinkRegistry.get();
        if (registry != null) {
            registry.onBlockChanged(levelAccessor.getLevel(), event.getPos());
        }
    }

    /**
     * AE2 cable-bus parts can be removed without breaking their host block, so a
     * BlockEvent is not guaranteed. Snapshot the linked physical cluster before
     * the click; the delayed reconciliation is harmless if the click does not
     * actually change topology.
     */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onLeftClickBlock(PlayerInteractEvent.LeftClickBlock event) {
        if (!(event.getEntity() instanceof ServerPlayer player)
                || !(player.level() instanceof ServerLevel level)) {
            return;
        }
        var registry = WirelessLinkRegistry.get();
        if (registry != null && registry.isPotentialLinkTarget(level, event.getPos())) {
            registry.prepareClusterTopologyChange(level, event.getPos());
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onWrenchDisassemble(PlayerInteractEvent.RightClickBlock event) {
        if (PlayerWorldActions.isCheckingInteraction()) return;
        if (!(event.getEntity() instanceof ServerPlayer player)
                || !(player.level() instanceof ServerLevel level)
                || !InteractionUtil.isInAlternateUseMode(player)
                || !InteractionUtil.canWrenchDisassemble(event.getItemStack())) {
            return;
        }
        var registry = WirelessLinkRegistry.get();
        if (registry != null && registry.isPotentialLinkTarget(level, event.getPos())) {
            registry.prepareClusterTopologyChange(level, event.getPos());
        }
    }

    /** Leave the terminal and block GUIs alone when the selected mode cannot act on this target. */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onTerminalCardRightClick(PlayerInteractEvent.RightClickBlock event) {
        if (PlayerWorldActions.isCheckingInteraction()) return;
        if (!(event.getEntity() instanceof ServerPlayer player) || player.isShiftKeyDown()) {
            return;
        }
        ItemStack held = event.getItemStack();
        // The card-in-hand path is handled by the item itself.
        if (held.getItem() instanceof OverloadedFrequencyCardItem) {
            return;
        }
        ItemStack card = TerminalCardAccess.findCard(held);
        var face = event.getFace();
        if (card.isEmpty() || face == null || !(player.level() instanceof ServerLevel level)) return;
        var data = OverloadedFrequencyCardItem.getData(card);
        var pos = event.getPos();
        if (!data.isBound() || !FrequencyCardConnections.canTarget(data, level, pos, face)) return;
        event.setCanceled(true);
        event.setCancellationResult(InteractionResult.SUCCESS);
        FrequencyCardUsePacket.tryLinkWithCard(
                player, event.getHand(), card, level, pos, face, event.getHitVec().getLocation(), false);
    }

    @SubscribeEvent
    public static void onRightClickBlock(PlayerInteractEvent.RightClickBlock event) {
        if (PlayerWorldActions.isCheckingInteraction()) return;
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        if (!(event.getItemStack().getItem() instanceof IPartItem<?> partItem)) {
            return;
        }
        var clickedFace = event.getFace();
        if (clickedFace == null) {
            return;
        }
        var placement = PartPlacement.getPartPlacement(
                player,
                player.level(),
                event.getItemStack(),
                event.getPos(),
                clickedFace,
                event.getHitVec().getLocation());
        if (placement == null) {
            return;
        }
        var registry = WirelessLinkRegistry.get();
        if (registry == null) return;
        if (!(player.level() instanceof ServerLevel level)) return;
        var target = FrequencyCardAutoConnectTarget.fromPartPlacement(placement,
                ICablePart.class.isAssignableFrom(partItem.getPartClass()));
        registry.queueClusterTopologyChange(level, target.pos());
        registry.queuePartAutoConnect(player, target.pos(), target.side(),
                IPartItem.getId(partItem).toString(), target.storageSideName());
    }
}
