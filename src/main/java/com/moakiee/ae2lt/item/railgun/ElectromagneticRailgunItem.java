package com.moakiee.ae2lt.item.railgun;

import java.util.List;
import java.util.Map;
import com.moakiee.ae2lt.tiangong.PhaseEnchantments;
import com.moakiee.ae2lt.tiangong.PhaseTooltip;

import org.jetbrains.annotations.Nullable;

import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.UseAnim;
import net.minecraft.world.level.Level;

import appeng.api.implementations.menuobjects.IMenuItem;
import appeng.api.implementations.menuobjects.ItemMenuHost;

import com.moakiee.ae2lt.config.RailgunDefaults;
import com.moakiee.ae2lt.device.DeviceItem;
import com.moakiee.ae2lt.device.DeviceKind;
import com.moakiee.ae2lt.logic.railgun.RailgunEnergyBuffer;
import com.moakiee.ae2lt.logic.railgun.RailgunFireService;
import com.moakiee.ae2lt.menu.railgun.RailgunHost;
import com.moakiee.ae2lt.registry.ModDataComponents;
import com.moakiee.ae2lt.util.DeviceHubTooltip;
import com.moakiee.ae2lt.util.EnergyText;

public class ElectromagneticRailgunItem extends Item implements IMenuItem, DeviceItem {

    /** Sentinel duration; we manage charging via {@link #onUseTick}. */
    private static final int USE_DURATION = 72_000;

    public ElectromagneticRailgunItem(Properties properties) {
        super(properties);
    }

    public static boolean active(ItemStack stack) {
        return stack.getItem() instanceof ElectromagneticRailgunItem
                || stack.getItem() instanceof com.moakiee.ae2lt.tiangong.TiangongItem
                && com.moakiee.ae2lt.tiangong.Form.of(stack) == com.moakiee.ae2lt.tiangong.Form.RAILGUN;
    }

    @Override
    public DeviceKind deviceKind() {
        return DeviceKind.RAILGUN;
    }

    @Override
    public boolean isBookEnchantable(ItemStack stack, ItemStack book) {
        return !PhaseEnchantments.managed(stack) && super.isBookEnchantable(stack, book);
    }

    @Override
    public boolean canApplyAtEnchantingTable(ItemStack stack, net.minecraft.world.item.enchantment.Enchantment enchantment) {
        return !PhaseEnchantments.managed(stack) && super.canApplyAtEnchantingTable(stack, enchantment);
    }

    @Override
    public int getEnchantmentLevel(ItemStack stack, net.minecraft.world.item.enchantment.Enchantment enchantment) {
        return Math.max(super.getEnchantmentLevel(stack, enchantment),
                PhaseEnchantments.effective(stack).getOrDefault(enchantment, 0));
    }

    @Override
    public Map<net.minecraft.world.item.enchantment.Enchantment, Integer> getAllEnchantments(ItemStack stack) {
        return PhaseEnchantments.mergeWithNative(stack, super.getAllEnchantments(stack));
    }

    @Override
    public boolean isFoil(ItemStack stack) {
        return !PhaseEnchantments.effective(stack).isEmpty() || super.isFoil(stack);
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (!RailgunStructuralCore.hasCore(stack)) {
            if (!level.isClientSide) {
                player.displayClientMessage(
                        Component.translatable("ae2lt.railgun.structural_core_required"), true);
            }
            return InteractionResultHolder.fail(stack);
        }
        if (!hasOverloadCoreModule(stack)) {
            if (!level.isClientSide) {
                player.displayClientMessage(RailgunModuleStorage.missingCoreModuleMessage(stack), true);
            }
            return InteractionResultHolder.fail(stack);
        }
        player.startUsingItem(hand);
        if (!level.isClientSide) {
            ModDataComponents.RAILGUN_CHARGE_TICKS.set(stack, 0L);
        }
        return new InteractionResultHolder<>(InteractionResult.CONSUME, stack);
    }

    @Override
    public UseAnim getUseAnimation(ItemStack stack) {
        return UseAnim.NONE;
    }

    @Override
    public int getUseDuration(ItemStack stack) {
        return USE_DURATION;
    }

    @Override
    public boolean shouldCauseReequipAnimation(ItemStack oldStack, ItemStack newStack, boolean slotChanged) {
        return oldStack.getItem() != newStack.getItem() || slotChanged;
    }

    @Override
    public void inventoryTick(ItemStack stack, Level level, Entity entity, int slotId, boolean isSelected) {
        super.inventoryTick(stack, level, entity, slotId, isSelected);
        if (!level.isClientSide) PhaseEnchantments.migrate(stack);
        if (level.isClientSide || !(entity instanceof Player player)) {
            return;
        }
        boolean inHand = isSelected || player.getOffhandItem() == stack;
        if (inHand) {
            if (player instanceof ServerPlayer serverPlayer) {
                refillFromBoundNetwork(stack, serverPlayer);
            }
        }
    }

    @Override
    public void onUseTick(Level level, LivingEntity user, ItemStack stack, int remaining) {
        if (level.isClientSide) {
            return;
        }
        if (!(user instanceof ServerPlayer player)) {
            return;
        }
        if (!hasOverloadCoreModule(stack)) {
            ModDataComponents.RAILGUN_CHARGE_TICKS.remove(stack);
            player.stopUsingItem();
            player.displayClientMessage(RailgunModuleStorage.missingCoreModuleMessage(stack), true);
            return;
        }
        long current = ModDataComponents.RAILGUN_CHARGE_TICKS.getOrDefault(stack, 0L);
        RailgunChargeTier chargingTier = chargingCostTier(current);
        long chargeCost = RailgunEnergyRules.chargeCostPerTickFe(chargingTier);
        refillMissingFe(stack, player, chargeCost);
        if (!RailgunEnergyBuffer.tryConsume(stack, player, chargeCost)) {
            ModDataComponents.RAILGUN_CHARGE_TICKS.remove(stack);
            player.stopUsingItem();
            player.displayClientMessage(Component.translatable("ae2lt.railgun.fail.no_fe"), true);
            return;
        }
        // ACCEL module step-up: each module adds +1 charge-ticks per real tick.
        //   0 modules → +1 / tick (baseline)
        //   1 module  → +2 / tick (2× speed)
        //   2 modules → +3 / tick (3× speed)
        // Thresholds (RailgunDefaults.CHARGE_TICKS_TIER1/2/3) stay fixed in
        // "charge units"; only the rate of accumulation changes.
        RailgunModuleEntries mods = RailgunModuleStorage.effective(stack);
        long step = 1L + RailgunFireService.countAccelerationModules(mods);
        ModDataComponents.RAILGUN_CHARGE_TICKS.set(stack, current + step);
    }

    @Override
    public void releaseUsing(ItemStack stack, Level level, LivingEntity user, int timeLeft) {
        if (level.isClientSide || !(user instanceof ServerPlayer player) || !(level instanceof ServerLevel sl)) {
            ModDataComponents.RAILGUN_CHARGE_TICKS.remove(stack);
            return;
        }
        long charged = ModDataComponents.RAILGUN_CHARGE_TICKS.getOrDefault(stack, 0L);
        ModDataComponents.RAILGUN_CHARGE_TICKS.remove(stack);
        RailgunModuleEntries mods = RailgunModuleStorage.effective(stack);
        RailgunChargeTier tier = RailgunFireService.tierForCharge(charged, mods);
        if (tier == RailgunChargeTier.HV) {
            return;
        }
        RailgunFireService.fireCharged(sl, player, stack, tier, charged);
    }

    @Override
    public @Nullable ItemMenuHost getMenuHost(
            Player player, int inventorySlot, ItemStack stack, @Nullable BlockPos pos) {
        return new RailgunHost(player, inventorySlot, stack);
    }

    @Override
    public void appendHoverText(ItemStack stack, @Nullable Level level,
                                List<Component> tooltip, TooltipFlag tooltipFlag) {
        // 1.20.1 Item#appendHoverText takes a nullable Level instead of Item.TooltipContext.
        super.appendHoverText(stack, level, tooltip, tooltipFlag);
        long current = RailgunEnergyBuffer.read(stack);
        long capacity = RailgunEnergyBuffer.capacity(stack);
        tooltip.add(EnergyText.storedFe(current, capacity));
        PhaseTooltip.append(stack, tooltip);
        tooltip.add(DeviceHubTooltip.openConfigHint());
    }

    @Override
    public boolean isBarVisible(ItemStack stack) {
        return true;
    }

    @Override
    public int getBarWidth(ItemStack stack) {
        long capacity = RailgunEnergyBuffer.capacity(stack);
        if (capacity <= 0L) {
            return 0;
        }
        double filled = (double) RailgunEnergyBuffer.read(stack) / (double) capacity;
        return Mth.clamp((int) Math.round(filled * 13), 0, 13);
    }

    @Override
    public int getBarColor(ItemStack stack) {
        // Standard green of full durability bars, matching AE2 wireless terminals
        return Mth.hsvToRgb(1 / 3.0F, 1.0F, 1.0F);
    }

    private static boolean hasOverloadCoreModule(ItemStack stack) {
        return RailgunModuleStorage.effective(stack).hasCore();
    }

    private static RailgunChargeTier chargingCostTier(long current) {
        if (current >= RailgunDefaults.CHARGE_TICKS_TIER3) {
            return RailgunChargeTier.EHV3;
        }
        if (current >= RailgunDefaults.CHARGE_TICKS_TIER2) {
            return RailgunChargeTier.EHV2;
        }
        return RailgunChargeTier.EHV1;
    }

    private static void refillFromBoundNetwork(ItemStack stack, ServerPlayer player) {
        RailgunEnergyBuffer.refillFromNetwork(stack, player, Long.MAX_VALUE);
    }

    private static void refillMissingFe(ItemStack stack, ServerPlayer player, long required) {
        if (required <= 0L) {
            return;
        }
        RailgunEnergyBuffer.refillFromNetwork(
                stack,
                player,
                Math.max(0L, required - RailgunEnergyBuffer.read(stack)));
    }
}
