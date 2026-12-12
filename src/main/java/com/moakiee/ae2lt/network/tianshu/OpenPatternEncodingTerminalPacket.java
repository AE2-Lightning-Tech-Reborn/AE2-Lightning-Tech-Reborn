package com.moakiee.ae2lt.network.tianshu;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.handling.IPayloadContext;

import appeng.menu.me.crafting.CraftConfirmMenu;

import de.mari_023.ae2wtlib.api.registration.WTDefinition;
import de.mari_023.ae2wtlib.api.terminal.ItemWT;
import de.mari_023.ae2wtlib.api.terminal.WUTHandler;

import com.moakiee.ae2lt.integration.ae2wtlib.Ae2wtlibIntegration;

/**
 * Sent from the crafting report: opens the Tianshu wireless pattern encoding terminal carried by
 * the player (inventory or Curios, standalone item or universal-terminal module).
 */
public record OpenPatternEncodingTerminalPacket(int menuId) implements CustomPacketPayload {
    public static final Type<OpenPatternEncodingTerminalPacket> TYPE =
            new Type<>(Identifier.parse("ae2lt:open_pattern_encoding_terminal"));
    public static final StreamCodec<RegistryFriendlyByteBuf, OpenPatternEncodingTerminalPacket> STREAM_CODEC =
            StreamCodec.ofMember((p, b) -> b.writeVarInt(p.menuId),
                    b -> new OpenPatternEncodingTerminalPacket(b.readVarInt()));

    @Override
    public Type<OpenPatternEncodingTerminalPacket> type() {
        return TYPE;
    }

    public static void handle(OpenPatternEncodingTerminalPacket packet, IPayloadContext context) {
        context.enqueueWork(() -> {
            if (!(context.player() instanceof ServerPlayer player)) {
                return;
            }
            var current = player.containerMenu;
            // Only honoured from the crafting report the client claims to be looking at.
            if (current.containerId != packet.menuId || !(current instanceof CraftConfirmMenu)) {
                return;
            }
            if (!open(player)) {
                player.sendOverlayMessage(
                        Component.translatable("gui.ae2lt.crafting_report.no_pattern_terminal"));
            }
        });
    }

    /**
     * @return false only when no terminal was found. Power/range failures are reported by the
     *         terminal's own open logic, so they still count as "found".
     */
    private static boolean open(ServerPlayer player) {
        if (!WTDefinition.exists(Ae2wtlibIntegration.TIANSHU_TERMINAL_NAME)) {
            return false;
        }
        var definition = WTDefinition.of(Ae2wtlibIntegration.TIANSHU_TERMINAL_NAME);
        var locator = WUTHandler.findTerminal(player, definition);
        if (locator == null) {
            return false;
        }
        var stack = locator.locateItem(player);
        if (stack.isEmpty() || !(stack.getItem() instanceof ItemWT item)) {
            return false;
        }
        if (item == definition.item()) {
            item.tryOpen(player, locator, false);
        } else {
            // Universal terminal: switch to the Tianshu module before opening.
            WUTHandler.setCurrentTerminal(player, locator, stack, definition);
            WUTHandler.open(player, locator, false);
        }
        return true;
    }
}
