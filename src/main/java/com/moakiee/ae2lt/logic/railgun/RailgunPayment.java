package com.moakiee.ae2lt.logic.railgun;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;

import appeng.api.config.Actionable;
import appeng.api.networking.security.IActionSource;

import com.moakiee.ae2lt.device.energy.LightningCompensationPolicy;
import com.moakiee.ae2lt.item.railgun.RailgunModuleEntries;
import com.moakiee.ae2lt.me.key.LightningKey;

/** Pay for one beam settlement or charged-tier increment before granting it. */
final class RailgunPayment {
    private RailgunPayment() {}

    static boolean tryPay(ServerPlayer player, ItemStack stack, RailgunModuleEntries mods,
                          LightningKey primaryKey, long primaryNeeded, long feCost) {
        var bound = RailgunBinding.resolve(stack, player);
        if (!bound.success()) {
            RailgunFireService.sendFail(player, RailgunBinding.failKey(bound.failure()));
            return false;
        }
        var inventory = bound.grid().getStorageService().getInventory();
        IActionSource src = IActionSource.ofPlayer(player);
        boolean ehv = primaryKey == LightningKey.EXTREME_HIGH_VOLTAGE;
        String failKey = ehv ? "ae2lt.railgun.fail.no_ehv" : "ae2lt.railgun.fail.no_hv";

        // SIMULATE phase: prove we can afford the shot, without committing anything,
        // so a later failure cannot leave FE deducted but ammo missing.
        long primaryAvail = 0L;
        long compensationHvNeeded = 0L;
        if (primaryNeeded > 0L) {
            primaryAvail = inventory.extract(
                    primaryKey, primaryNeeded, Actionable.SIMULATE, src);
            if (primaryAvail < primaryNeeded) {
                int ratio = ehv ? LightningCompensationPolicy.bestRatio(mods.capabilities()) : 0;
                if (ratio <= 0) {
                    RailgunFireService.sendFail(player, failKey);
                    return false;
                }
                // Plan only the EHV shortfall, then prove the actual HV payment.
                // The shared policy rejects overflow instead of allowing a capped underpayment.
                var payment = LightningCompensationPolicy.plan(0L, primaryNeeded, Long.MAX_VALUE, primaryAvail, ratio);
                compensationHvNeeded = payment.highVoltageToConsume();
                if (!payment.canPay() || inventory.extract(
                        LightningKey.HIGH_VOLTAGE, compensationHvNeeded, Actionable.SIMULATE, src) < compensationHvNeeded) {
                    RailgunFireService.sendFail(player, "ae2lt.railgun.fail.no_compensation_hv");
                    return false;
                }
            }
        }

        RailgunEnergyBuffer.refillFromNetwork(
                stack,
                player,
                Math.max(0L, feCost - RailgunEnergyBuffer.read(stack)));
        if (!RailgunEnergyBuffer.tryConsume(stack, player, feCost)) {
            RailgunFireService.sendFail(player, "ae2lt.railgun.fail.no_fe");
            return false;
        }

        // MODULATE phase: actually deduct. After a successful SIMULATE in the same
        // tick this should always succeed; if it doesn't, roll back everything we
        // committed for this payment.
        if (primaryNeeded > 0L) {
            long takePrimary = Math.min(primaryAvail, primaryNeeded);
            long gotPrimary = (takePrimary > 0L)
                    ? inventory.extract(primaryKey, takePrimary, Actionable.MODULATE, src)
                    : 0L;
            if (gotPrimary < takePrimary) {
                if (gotPrimary > 0L) {
                    inventory.insert(primaryKey, gotPrimary, Actionable.MODULATE, src);
                }
                RailgunEnergyBuffer.refund(stack, feCost);
                RailgunFireService.sendFail(player, failKey);
                return false;
            }
            if (compensationHvNeeded > 0L) {
                long gotHv = inventory.extract(
                        LightningKey.HIGH_VOLTAGE, compensationHvNeeded, Actionable.MODULATE, src);
                if (gotHv < compensationHvNeeded) {
                    if (gotPrimary > 0L) {
                        inventory.insert(primaryKey, gotPrimary, Actionable.MODULATE, src);
                    }
                    if (gotHv > 0L) {
                        inventory.insert(LightningKey.HIGH_VOLTAGE, gotHv, Actionable.MODULATE, src);
                    }
                    RailgunEnergyBuffer.refund(stack, feCost);
                    RailgunFireService.sendFail(player, "ae2lt.railgun.fail.no_compensation_hv");
                    return false;
                }
            }
        }

        return true;
    }
}
