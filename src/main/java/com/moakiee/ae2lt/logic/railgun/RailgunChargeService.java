package com.moakiee.ae2lt.logic.railgun;

import java.util.Map;
import java.util.WeakHashMap;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;

import com.moakiee.ae2lt.config.RailgunDefaults;
import com.moakiee.ae2lt.item.railgun.RailgunChargeTier;
import com.moakiee.ae2lt.item.railgun.RailgunEnergyRules;
import com.moakiee.ae2lt.item.railgun.RailgunModuleStorage;
import com.moakiee.ae2lt.item.railgun.RailgunStructuralCore;
import com.moakiee.ae2lt.me.key.LightningKey;
import com.moakiee.ae2lt.registry.ModDataComponents;

/** Server-side charges belong to one use of one stack. Synced HUD ticks never authorize a shot. */
public final class RailgunChargeService {
    private static final Map<ServerPlayer, Charge> ACTIVE = new WeakHashMap<>();

    private static final class Charge {
        final ItemStack stack;
        long ticks;
        RailgunChargeTier tier = RailgunChargeTier.HV;
        AmmoCost paid = new AmmoCost(0, 0);
        boolean locked;

        Charge(ItemStack stack) {
            this.stack = stack;
        }
    }

    private RailgunChargeService() {}

    public static void begin(ServerPlayer player, ItemStack stack) {
        ACTIVE.put(player, new Charge(stack));
        stack.set(ModDataComponents.RAILGUN_CHARGE_TICKS.get(), 0L);
    }

    public static void tick(ServerPlayer player, ItemStack stack) {
        Charge charge = ACTIVE.get(player);
        if (charge == null || charge.stack != stack) {
            player.stopUsingItem();
            return;
        }
        var mods = RailgunModuleStorage.effective(stack);
        if (!RailgunModuleStorage.canCharge(stack) || !RailgunStructuralCore.hasCore(stack)) {
            if (RailgunModuleStorage.canCharge(stack)) {
                RailgunFireService.sendFail(player, "ae2lt.railgun.structural_core_required");
            } else {
                com.moakiee.ae2lt.recipe.compat.LegacyPlayerMessages.display(
                        player, RailgunModuleStorage.missingChargeMessage(stack), true);
            }
            player.stopUsingItem();
            return;
        }
        if (charge.locked) return;

        // The continuous charging drain is separate from the cumulative tier price.
        // Before the first lock the original charging rate is already EHV1.
        long drain = RailgunEnergyRules.chargeCostPerTickFe(
                charge.tier == RailgunChargeTier.HV ? RailgunChargeTier.EHV1 : charge.tier);
        RailgunEnergyBuffer.refillFromNetwork(stack, player, Math.max(0L, drain - RailgunEnergyBuffer.read(stack)));
        if (!RailgunEnergyBuffer.tryConsume(stack, player, drain)) {
            RailgunFireService.sendFail(player, "ae2lt.railgun.fail.no_fe");
            holdPaidTierOrStop(player, charge);
            return;
        }

        long next = charge.ticks + 1L + RailgunFireService.countAccelerationModules(mods);
        RailgunChargeTier nextTier = RailgunFireService.tierForCharge(next, mods);
        if (nextTier != charge.tier) {
            var due = AmmoCost.forCharged(nextTier, mods).additionalAfter(charge.paid);
            if (!RailgunPayment.tryPay(player, stack, mods, LightningKey.EXTREME_HIGH_VOLTAGE, due.ehv(), due.feEnergy())) {
                holdPaidTierOrStop(player, charge);
                return;
            }
            charge.paid = new AmmoCost(charge.paid.feEnergy() + due.feEnergy(), charge.paid.ehv() + due.ehv());
            charge.tier = nextTier;
        }
        charge.ticks = next;
        stack.set(ModDataComponents.RAILGUN_CHARGE_TICKS.get(), next);
    }

    private static void holdPaidTierOrStop(ServerPlayer player, Charge charge) {
        if (charge.tier == RailgunChargeTier.HV) {
            player.stopUsingItem();
            return;
        }
        // No repeated payment attempts while held. Release still fires the last paid tier.
        charge.locked = true;
        long paidTicks = switch (charge.tier) {
            case EHV1 -> RailgunDefaults.CHARGE_TICKS_TIER1;
            case EHV2 -> RailgunDefaults.CHARGE_TICKS_TIER2;
            case EHV3 -> RailgunDefaults.CHARGE_TICKS_TIER3;
            default -> 0;
        };
        charge.stack.set(ModDataComponents.RAILGUN_CHARGE_TICKS.get(), paidTicks);
    }

    public static RailgunChargeTier finish(ServerPlayer player, ItemStack stack) {
        Charge charge = ACTIVE.remove(player);
        stack.remove(ModDataComponents.RAILGUN_CHARGE_TICKS.get());
        if (charge == null) return RailgunChargeTier.HV;
        if (charge.stack != stack) {
            charge.stack.remove(ModDataComponents.RAILGUN_CHARGE_TICKS.get());
            return RailgunChargeTier.HV;
        }
        return charge.tier;
    }
}
