package com.moakiee.ae2lt.item;

import com.moakiee.ae2lt.grid.wirelesslink.WirelessLinkRegistry;
import com.moakiee.ae2lt.item.ManualConnectionMode.State;
import com.moakiee.ae2lt.logic.energy.AppFluxBridge;
import com.moakiee.ae2lt.logic.energy.WirelessEnergyEndpoints;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.phys.Vec3;

/** Manual interactions use the card's mode, independently of placement preferences. */
public final class FrequencyCardConnections {
    private FrequencyCardConnections() {}

    public static boolean canTarget(OverloadedFrequencyCardData card, ServerLevel level, BlockPos pos, Direction face) {
        if (card.manualMode().includesMe()
                && WirelessLinkRegistry.get(level.getServer()).isPotentialLinkTarget(level, pos)) return true;
        if (!card.manualMode().includesFe() || !AppFluxBridge.canUseEnergyHandler()) {
            return false;
        }
        var energy = WirelessEnergyEndpoints.get(level.getServer());
        return energy.isBound(level, pos, card.frequencyId()) || energy.isPotentialTarget(level, pos, face);
    }

    public static Component toggle(ServerPlayer player, InteractionHand hand, OverloadedFrequencyCardData card,
                                   ServerLevel level, BlockPos pos, Direction face, Vec3 hit) {
        var mode = card.manualMode();
        int frequency = card.frequencyId();
        var me = mode.includesMe() ? WirelessLinkRegistry.get(level.getServer())
                .prepareManualUse(player, frequency, level, pos, face, hit, hand) : null;
        var energy = mode.includesFe() && AppFluxBridge.canUseEnergyHandler()
                ? WirelessEnergyEndpoints.get(level.getServer()) : null;
        boolean powered = energy != null && energy.isBound(level, pos, frequency);
        var input = energy == null || powered ? null : energy.findInputFace(level, pos, face);
        var feState = powered ? State.LINKED : input != null ? State.MISSING : State.UNSUPPORTED;
        var plan = mode.plan(me == null ? State.UNSUPPORTED : me.state(), feState);

        if (!plan.changeMe() && !plan.changeFe()) {
            if (me != null) return meFeedback(me);
            return Component.translatable(energy == null ? "ae2lt.wireless_energy.unavailable"
                    : "ae2lt.wireless_energy.unsupported").withStyle(ChatFormatting.YELLOW);
        }
        var message = Component.empty();
        if (plan.changeMe()) message.append(meFeedback(me));
        if (plan.changeFe()) {
            String result = energy.setBound(player, frequency, level, pos, powered ? face : input, !powered);
            if (plan.changeMe()) message.append(" | ");
            message.append(Component.translatable("ae2lt.wireless_energy." + result)
                    .withStyle(result.equals("connected") || result.equals("disconnected")
                            ? ChatFormatting.GREEN : ChatFormatting.YELLOW));
        }
        return message;
    }

    private static Component meFeedback(WirelessLinkRegistry.ManualLink link) {
        var result = link.toggle();
        return Component.translatable(result.translationKey(), result.args()).withStyle(result.style());
    }
}
