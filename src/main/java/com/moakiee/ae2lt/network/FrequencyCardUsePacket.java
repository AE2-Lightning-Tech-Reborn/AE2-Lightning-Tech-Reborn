package com.moakiee.ae2lt.network;

import com.moakiee.ae2lt.blockentity.AdvancedWirelessOverloadedControllerBlockEntity;
import com.moakiee.ae2lt.blockentity.WirelessOverloadedControllerBlockEntity;
import com.moakiee.ae2lt.grid.FrequencyDisplayName;
import com.moakiee.ae2lt.grid.WirelessFrequencyManager;
import com.moakiee.ae2lt.item.FrequencyCardConnections;
import com.moakiee.ae2lt.item.OverloadedFrequencyCardItem;
import com.moakiee.ae2lt.item.TerminalCardAccess;
import com.moakiee.ae2lt.logic.energy.AppFluxBridge;
import com.moakiee.ae2lt.logic.energy.WirelessEnergyEndpoints;
import com.moakiee.ae2lt.logic.world.PlayerWorldActions;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.handling.IPayloadContext;

public record FrequencyCardUsePacket(
        InteractionHand hand,
        BlockPos pos,
        Direction face,
        double hitX,
        double hitY,
        double hitZ,
        boolean shiftDown,
        boolean bulkPower
) implements CustomPacketPayload {
    public static final Type<FrequencyCardUsePacket> TYPE =
            new Type<>(NetworkInit.id("frequency_card_use"));

    public static final StreamCodec<RegistryFriendlyByteBuf, FrequencyCardUsePacket> STREAM_CODEC =
            StreamCodec.ofMember(FrequencyCardUsePacket::write, FrequencyCardUsePacket::decode);

    @Override
    public Type<FrequencyCardUsePacket> type() {
        return TYPE;
    }

    public static FrequencyCardUsePacket decode(RegistryFriendlyByteBuf buf) {
        return new FrequencyCardUsePacket(
                buf.readEnum(InteractionHand.class),
                buf.readBlockPos(),
                buf.readEnum(Direction.class),
                buf.readDouble(),
                buf.readDouble(),
                buf.readDouble(),
                buf.readBoolean(),
                buf.readBoolean());
    }

    public void write(RegistryFriendlyByteBuf buf) {
        buf.writeEnum(hand);
        buf.writeBlockPos(pos);
        buf.writeEnum(face);
        buf.writeDouble(hitX);
        buf.writeDouble(hitY);
        buf.writeDouble(hitZ);
        buf.writeBoolean(shiftDown);
        buf.writeBoolean(bulkPower);
    }

    public static void handle(FrequencyCardUsePacket payload, IPayloadContext context) {
        context.enqueueWork(() -> {
            if (context.player() instanceof ServerPlayer player) {
                payload.handleOnServer(player);
            }
        });
    }

    private void handleOnServer(ServerPlayer player) {
        if (!(player.level() instanceof ServerLevel level)) return;
        if (!level.isLoaded(pos) || player.isSpectator() || !player.mayBuild() || !level.mayInteract(player, pos)) return;
        if (!player.canInteractWithBlock(pos, 1.0D)) return;

        var stack = player.getItemInHand(hand);
        if (!(stack.getItem() instanceof OverloadedFrequencyCardItem)) {
            if (!bulkPower || shiftDown || player.isShiftKeyDown()) return;
            stack = TerminalCardAccess.findCard(stack);
            if (stack.isEmpty()) return;
        }

        var hit = new Vec3(hitX, hitY, hitZ);
        if (shiftDown || player.isShiftKeyDown()) {
            if (!PlayerWorldActions.mayInteract(player, level, pos, hand, face, hit)) return;
            var be = level.getBlockEntity(pos);
            var data = OverloadedFrequencyCardItem.getData(stack);
            if (data.isBound() && !data.canBeUsedBy(player.getUUID())) {
                message(player, "ae2lt.frequency_card.card_owner_mismatch", ChatFormatting.RED);
                return;
            }
            if (be instanceof AdvancedWirelessOverloadedControllerBlockEntity controller) {
                bindController(player, stack, level, controller);
            } else if (be instanceof WirelessOverloadedControllerBlockEntity) {
                message(player, "ae2lt.frequency_card.bind_requires_advanced", ChatFormatting.RED);
            } else {
                message(player, "ae2lt.frequency_card.not_advanced_controller", ChatFormatting.RED);
            }
            return;
        }

        tryLinkWithCard(player, hand, stack, level, pos, face, hit, bulkPower);
    }

    public static void tryLinkWithCard(ServerPlayer player, ItemStack card, ServerLevel level,
                                       BlockPos pos, Direction face, Vec3 hitVec) {
        tryLinkWithCard(player, InteractionHand.MAIN_HAND, card, level, pos, face, hitVec, false);
    }

    public static void tryLinkWithCard(ServerPlayer player, InteractionHand hand, ItemStack card,
                                       ServerLevel level, BlockPos pos, Direction face, Vec3 hitVec, boolean bulkPower) {
        if (!validInteraction(player, level, pos, face, hitVec)
                || !PlayerWorldActions.mayInteract(player, level, pos, hand, face, hitVec)) return;
        var data = OverloadedFrequencyCardItem.getData(card);
        if (!data.isBound()) {
            message(player, "ae2lt.frequency_card.unbound_message", ChatFormatting.RED);
            return;
        }
        if (!data.canBeUsedBy(player.getUUID())) {
            message(player, "ae2lt.frequency_card.card_owner_mismatch", ChatFormatting.RED);
            return;
        }

        var manager = WirelessFrequencyManager.get();
        var frequency = manager == null ? null : manager.getFrequency(data.frequencyId());
        if (frequency == null || !frequency.canPlayerAccess(player, "")) {
            message(player, "ae2lt.frequency_card.no_frequency_permission", ChatFormatting.RED);
            return;
        }

        if (bulkPower) {
            if (!AppFluxBridge.canUseEnergyHandler()) {
                message(player, "ae2lt.wireless_energy.unavailable", ChatFormatting.YELLOW);
                return;
            }
            var result = WirelessEnergyEndpoints.get(level.getServer()).toggleConnected(
                    player, data.frequencyId(), level, pos, face, completed -> displayBulkResult(player, completed));
            displayBulkResult(player, result);
            return;
        }
        player.displayClientMessage(FrequencyCardConnections.toggle(player, hand, data, level, pos, face, hitVec), true);
    }

    private static void displayBulkResult(ServerPlayer player,
                                          WirelessEnergyEndpoints.BulkResult result) {
        var style = result.skipped() > 0 && result.changed() + result.unchanged() == 0 ? ChatFormatting.RED
                : result.skipped() > 0 || result.unloaded() ? ChatFormatting.YELLOW : ChatFormatting.GREEN;
        Component feedback = result.error().isEmpty()
                ? Component.translatable("ae2lt.wireless_energy.bulk_" + (result.bind() ? "connected" : "disconnected"),
                        result.changed(), result.unchanged(), result.skipped()).withStyle(style)
                : Component.translatable("ae2lt.wireless_energy." + result.error()).withStyle(
                        result.error().equals("bulk_queued") ? ChatFormatting.YELLOW : ChatFormatting.RED);
        if (!result.skippedReasons().isEmpty()) {
            var reasons = Component.empty();
            result.skippedReasons().forEach((reason, count) -> {
                if (!reasons.getSiblings().isEmpty()) reasons.append(", ");
                reasons.append(Component.translatable("ae2lt.wireless_energy.bulk_reason_count",
                        Component.translatable("ae2lt.wireless_energy.bulk_reason." + reason), count));
            });
            feedback = Component.empty().append(feedback).append(" | ").append(reasons.withStyle(style));
        }
        if (result.unloaded()) feedback = Component.empty().append(feedback).append(" ")
                .append(Component.translatable("ae2lt.wireless_energy.bulk_unloaded").withStyle(ChatFormatting.YELLOW));
        player.displayClientMessage(feedback, true);
    }

    private static boolean validInteraction(ServerPlayer player, ServerLevel level, BlockPos pos, Direction face,
                                             Vec3 hit) {
        if (player.serverLevel() != level || player.isSpectator() || !player.mayBuild()
                || !level.isLoaded(pos) || !level.mayInteract(player, pos) || !player.canInteractWithBlock(pos, 1)
                || face == null || !Double.isFinite(hit.x) || !Double.isFinite(hit.y) || !Double.isFinite(hit.z)
                || hit.x < pos.getX() - 0.001 || hit.x > pos.getX() + 1.001
                || hit.y < pos.getY() - 0.001 || hit.y > pos.getY() + 1.001
                || hit.z < pos.getZ() - 0.001 || hit.z > pos.getZ() + 1.001) return false;
        var start = player.getEyePosition();
        var end = hit.add(hit.subtract(start).normalize().scale(0.01));
        var actual = level.clip(new ClipContext(start, end,
                ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, player));
        return actual.getType() == HitResult.Type.BLOCK
                && actual.getBlockPos().equals(pos) && actual.getDirection() == face;
    }

    private static void bindController(
            ServerPlayer player,
            ItemStack stack,
            ServerLevel level,
            AdvancedWirelessOverloadedControllerBlockEntity controller) {
        int frequencyId = controller.getFrequencyId();
        if (frequencyId <= 0) {
            message(player, "ae2lt.frequency_card.controller_no_frequency", ChatFormatting.RED);
            return;
        }

        var manager = WirelessFrequencyManager.get();
        var frequency = manager == null ? null : manager.getFrequency(frequencyId);
        if (frequency == null || !frequency.canPlayerAccess(player, "")) {
            message(player, "ae2lt.frequency_card.no_frequency_permission", ChatFormatting.RED);
            return;
        }

        OverloadedFrequencyCardItem.bindFrequency(
                stack,
                frequencyId,
                level.dimension(),
                controller.getBlockPos(),
                player.getUUID());
        player.displayClientMessage(
                Component.translatable(
                                "ae2lt.frequency_card.bound",
                                FrequencyDisplayName.of(frequencyId, frequency.getName()))
                        .withStyle(ChatFormatting.GREEN),
                true);
    }

    private static void message(ServerPlayer player, String key, ChatFormatting style) {
        player.displayClientMessage(Component.translatable(key).withStyle(style), true);
    }
}
