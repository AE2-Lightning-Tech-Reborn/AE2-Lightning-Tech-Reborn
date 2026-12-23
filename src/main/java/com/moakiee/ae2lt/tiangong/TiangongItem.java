package com.moakiee.ae2lt.tiangong;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

import com.google.common.collect.ImmutableMultimap;
import com.google.common.collect.Multimap;
import org.jetbrains.annotations.Nullable;

import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.stats.Stats;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.entity.projectile.ThrownTrident;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.UseAnim;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.client.extensions.common.IClientItemExtensions;
import net.minecraftforge.common.ToolAction;
import net.minecraftforge.common.ToolActions;
import net.minecraftforge.event.AnvilUpdateEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import com.moakiee.ae2lt.AE2LightningTech;
import com.moakiee.ae2lt.client.railgun.RailgunClientExtensions;
import com.moakiee.ae2lt.device.DeviceItem;
import com.moakiee.ae2lt.device.DeviceKind;
import com.moakiee.ae2lt.logic.railgun.RailgunEnergyBuffer;
import com.moakiee.ae2lt.registry.ModDataComponents;
import com.moakiee.ae2lt.util.EnergyText;

@Mod.EventBusSubscriber(modid = AE2LightningTech.MODID)
public final class TiangongItem extends Item implements DeviceItem {
    @SubscribeEvent
    public static void rename(AnvilUpdateEvent event) {
        var left = event.getLeft();
        if (!PhaseEnchantments.managed(left) || !event.getRight().isEmpty()) return;
        String name = event.getName();
        var result = left.copy();
        if (name == null || name.isBlank()) {
            if (!left.hasCustomHoverName()) return;
            result.resetHoverName();
        } else {
            if (name.equals(left.getHoverName().getString())) return;
            result.setHoverName(Component.literal(name));
        }
        event.setCost((int) Math.min(39, 1L + left.getBaseRepairCost()));
        event.setOutput(result);
    }

    public TiangongItem(Properties properties) {
        super(properties);
    }

    @Override
    public void initializeClient(Consumer<IClientItemExtensions> consumer) {
        consumer.accept(RailgunClientExtensions.INSTANCE);
    }

    @Override
    public DeviceKind deviceKind() {
        return DeviceKind.TIANGONG;
    }

    public static ToolSettings settings(ItemStack stack) {
        return ModDataComponents.TIANGONG.getOrDefault(stack, ToolSettings.DEFAULT);
    }

    @Override
    public boolean isDamageable(ItemStack stack) {
        return false;
    }

    @Override
    public boolean isRepairable(ItemStack stack) {
        return false;
    }

    @Override
    public void setDamage(ItemStack stack, int damage) {
        // Unbreakable tool.
    }

    @Override
    public float getDestroySpeed(ItemStack stack, BlockState state) {
        Form selected = settings(stack).select(state);
        if (selected == Form.AUTO) return 1.0F;
        var sample = selected.item().getDefaultInstance();
        return selected.item().getDestroySpeed(sample, state);
    }

    @Override
    public boolean isCorrectToolForDrops(ItemStack stack, BlockState state) {
        Form selected = settings(stack).select(state);
        if (selected == Form.AUTO) return false;
        var sample = selected.item().getDefaultInstance();
        return selected.item().isCorrectToolForDrops(sample, state);
    }

    @Override
    public boolean canPerformAction(ItemStack stack, ToolAction action) {
        ToolSettings settings = settings(stack);
        if (settings.form() != Form.AUTO) {
            return settings.form().item().canPerformAction(settings.form().item().getDefaultInstance(), action);
        }
        if (action == ToolActions.PICKAXE_DIG) return settings.mining().contains(Form.PICK);
        if (action == ToolActions.AXE_DIG) return settings.mining().contains(Form.AXE);
        if (action == ToolActions.SHOVEL_DIG) return settings.mining().contains(Form.SHOVEL);
        if (action == ToolActions.HOE_DIG) return settings.mining().contains(Form.HOE);
        if (action == ToolActions.SWORD_DIG) return settings.mining().contains(Form.SWORD);
        if (action == ToolActions.SHEARS_DIG) return settings.mining().contains(Form.SHEARS);
        for (Form form : settings.use()) {
            if (form.item().canPerformAction(form.item().getDefaultInstance(), action)) return true;
        }
        return false;
    }

    @Override
    public boolean canDisableShield(ItemStack stack, ItemStack shield, LivingEntity entity, LivingEntity attacker) {
        return Form.of(stack).item().canDisableShield(stack, shield, entity, attacker);
    }

    @Override
    public InteractionResult useOn(UseOnContext context) {
        ToolSettings settings = settings(context.getItemInHand());
        if (settings.form() != Form.AUTO) return settings.form().item().useOn(context);
        for (Form candidate : settings.use()) {
            InteractionResult result = candidate.item().useOn(context);
            if (result != InteractionResult.PASS) return result;
        }
        return InteractionResult.PASS;
    }

    @Override
    public InteractionResult interactLivingEntity(ItemStack stack, Player player, LivingEntity target, InteractionHand hand) {
        return settings(stack).uses(Form.SHEARS)
                ? Form.SHEARS.item().interactLivingEntity(stack, player, target, hand) : InteractionResult.PASS;
    }

    @Override
    public Multimap<Attribute, AttributeModifier> getAttributeModifiers(EquipmentSlot slot, ItemStack stack) {
        var settings = settings(stack);
        Item delegate = settings.form().item();
        var attributes = delegate.getAttributeModifiers(slot, delegate.getDefaultInstance());
        if (slot != EquipmentSlot.MAINHAND || settings.form() == Form.RAILGUN) return attributes;
        var modules = TiangongModuleStorage.effective(stack);
        var melee = settings.melee();
        int damage = melee.damageBonus(modules.computeCount());
        double speed = melee.speedBonus(modules.accelerationCount());
        boolean multi = modules.hasMultidimensionalExecution();
        boolean replaceDamage = !multi && (modules.hasOverloadExecution() || damage > 0);
        if (!multi && !replaceDamage && speed <= 0) return attributes;
        var builder = ImmutableMultimap.<Attribute, AttributeModifier>builder();
        double baseDamage = 0;
        double baseSpeed = 0;
        for (var entry : attributes.entries()) {
            var attr = entry.getKey();
            var mod = entry.getValue();
            if (attr == Attributes.ATTACK_DAMAGE && BASE_ATTACK_DAMAGE_UUID.equals(mod.getId())) {
                baseDamage = mod.getAmount();
                if (multi || replaceDamage) continue;
            } else if (attr == Attributes.ATTACK_SPEED && BASE_ATTACK_SPEED_UUID.equals(mod.getId())) {
                baseSpeed = mod.getAmount();
                if (speed > 0) continue;
            }
            builder.put(attr, mod);
        }
        if (replaceDamage) {
            double base = modules.hasOverloadExecution() ? MeleeSettings.OVERLOAD_BASE_DAMAGE - 1 : baseDamage;
            builder.put(Attributes.ATTACK_DAMAGE,
                    new AttributeModifier(BASE_ATTACK_DAMAGE_UUID, "Weapon modifier", base + damage, AttributeModifier.Operation.ADDITION));
        }
        if (speed > 0) {
            builder.put(Attributes.ATTACK_SPEED,
                    new AttributeModifier(BASE_ATTACK_SPEED_UUID, "Weapon modifier", baseSpeed + speed, AttributeModifier.Operation.ADDITION));
        }
        return builder.build();
    }

    public static boolean infiniteMelee(ItemStack stack) {
        return stack.getItem() instanceof TiangongItem && Form.of(stack) != Form.RAILGUN
                && TiangongModuleStorage.effective(stack).hasMultidimensionalExecution();
    }

    @Override
    public boolean canAttackBlock(BlockState state, Level level, BlockPos pos, Player player) {
        return Form.of(player.getMainHandItem()).item().canAttackBlock(state, level, pos, player);
    }

    @Override
    public boolean hurtEnemy(ItemStack stack, LivingEntity target, LivingEntity attacker) {
        return Form.of(stack).item().hurtEnemy(stack, target, attacker);
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        return Form.of(player.getItemInHand(hand)).item().use(level, player, hand);
    }

    @Override
    public UseAnim getUseAnimation(ItemStack stack) {
        return Form.of(stack).item().getUseAnimation(stack);
    }

    @Override
    public int getUseDuration(ItemStack stack) {
        return Form.of(stack).item().getUseDuration(stack);
    }

    @Override
    public boolean shouldCauseReequipAnimation(ItemStack oldStack, ItemStack newStack, boolean slotChanged) {
        // Each beam payment syncs FE. Keep the muzzle steady while the same gun is held.
        if (newStack.is(this) && Form.of(oldStack) == Form.RAILGUN && Form.of(newStack) == Form.RAILGUN) {
            return slotChanged;
        }
        return super.shouldCauseReequipAnimation(oldStack, newStack, slotChanged);
    }

    @Override
    public void inventoryTick(ItemStack stack, Level level, Entity entity, int slot, boolean selected) {
        if (!level.isClientSide) PhaseEnchantments.migrate(stack);
        if (Form.of(stack) == Form.RAILGUN) Form.RAILGUN.item().inventoryTick(stack, level, entity, slot, selected);
    }

    @Override
    public void onUseTick(Level level, LivingEntity user, ItemStack stack, int remaining) {
        Form.of(stack).item().onUseTick(level, user, stack, remaining);
    }

    @Override
    public void releaseUsing(ItemStack stack, Level level, LivingEntity user, int remaining) {
        if (Form.of(stack) == Form.TRIDENT && user instanceof Player player
                && EnchantmentHelper.getRiptide(stack) <= 0) {
            if (getUseDuration(stack) - remaining >= 10) throwProjection(stack, level, player);
            return;
        }
        Form.of(stack).item().releaseUsing(stack, level, user, remaining);
    }

    @Override
    public void onStopUsing(ItemStack stack, LivingEntity user, int count) {
        Form.of(stack).item().onStopUsing(stack, user, count);
    }

    /**
     * A vanilla throw sends the whole stack away, and with it the phase module and everything the
     * bank lends. The tool stays in hand instead and a trident that cannot be picked up flies.
     */
    private static void throwProjection(ItemStack stack, Level level, Player player) {
        player.awardStat(Stats.ITEM_USED.get(stack.getItem()));
        if (level.isClientSide) return;
        var levels = new LinkedHashMap<>(PhaseEnchantments.effective(stack));
        // Nothing has to come back, and a returning trident would hand its item to the thrower.
        levels.remove(Enchantments.LOYALTY);
        var projection = new ItemStack(Items.TRIDENT);
        EnchantmentHelper.setEnchantments(levels, projection);
        var thrown = new ThrownTrident(level, player, projection);
        MagnetDrops.markTrident(stack, thrown);
        thrown.shootFromRotation(player, player.getXRot(), player.getYRot(), 0, 2.5F, 1);
        thrown.pickup = AbstractArrow.Pickup.DISALLOWED;
        level.addFreshEntity(thrown);
        level.playSound(null, thrown, SoundEvents.TRIDENT_THROW, SoundSource.PLAYERS, 1.0F, 1.0F);
    }

    @Override
    public int getEnchantmentLevel(ItemStack stack, Enchantment enchantment) {
        return PhaseEnchantments.effective(stack).getOrDefault(enchantment, 0);
    }

    @Override
    public Map<Enchantment, Integer> getAllEnchantments(ItemStack stack) {
        return PhaseEnchantments.effective(stack);
    }

    @Override
    public boolean isFoil(ItemStack stack) {
        return !PhaseEnchantments.effective(stack).isEmpty() || super.isFoil(stack);
    }

    @Override
    public boolean isEnchantable(ItemStack stack) {
        return false;
    }

    @Override
    public boolean canApplyAtEnchantingTable(ItemStack stack, Enchantment enchantment) {
        return false;
    }

    @Override
    public boolean isBookEnchantable(ItemStack stack, ItemStack book) {
        return false;
    }

    @Override
    public boolean isBarVisible(ItemStack stack) {
        return Form.of(stack) == Form.RAILGUN;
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
        return Mth.hsvToRgb(1 / 3.0F, 1.0F, 1.0F);
    }

    @Override
    public void appendHoverText(ItemStack stack, @Nullable Level level, List<Component> lines, TooltipFlag flag) {
        var settings = settings(stack);
        var form = settings.form();
        lines.add(Component.translatable("tooltip.ae2lt.experimental").withStyle(ChatFormatting.GOLD));
        lines.add(form.title());
        if (infiniteMelee(stack)) lines.add(Component.translatable("ae2lt.phase.melee.infinite").withStyle(ChatFormatting.LIGHT_PURPLE));
        if (form == Form.RAILGUN || TiangongModuleStorage.effective(stack).hasOverloadExecution()) {
            lines.add(EnergyText.storedFe(RailgunEnergyBuffer.read(stack), RailgunEnergyBuffer.capacity(stack)));
        }
        if (form == Form.TRIDENT) lines.add(Component.translatable("ae2lt.tiangong.thrown"));
        if (flag.isAdvanced()) {
            lines.add(Component.translatable("ae2lt.phase.time", ToolSettings.formatA(settings.a()), settings.b())
                    .withStyle(ChatFormatting.GRAY));
        }
        PhaseTooltip.append(stack, lines);
        if (!Gear.TOOL.hasCore(stack)) {
            lines.add(Component.translatable("ae2lt.tiangong.install_core").withStyle(ChatFormatting.YELLOW));
            return;
        }
        var wheel = Component.keybind("key.ae2lt.phase_wheel").withStyle(ChatFormatting.YELLOW);
        lines.add(Component.translatable("ae2lt.tiangong.hint",
                Component.keybind("key.ae2lt.open_config").withStyle(ChatFormatting.YELLOW), wheel)
                .withStyle(ChatFormatting.GRAY));
        lines.add(Component.translatable("ae2lt.tiangong.reset", wheel).withStyle(ChatFormatting.GRAY));
    }
}
