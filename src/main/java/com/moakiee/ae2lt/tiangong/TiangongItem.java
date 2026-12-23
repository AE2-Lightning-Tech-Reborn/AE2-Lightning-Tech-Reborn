package com.moakiee.ae2lt.tiangong;

import java.util.List;

import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlotGroup;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.UseAnim;
import net.minecraft.world.item.component.ItemAttributeModifiers;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.stats.Stats;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.entity.projectile.ThrownTrident;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.EnchantmentEffectComponents;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.item.enchantment.ItemEnchantments;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.ItemAbilities;
import net.neoforged.neoforge.common.ItemAbility;
import net.neoforged.neoforge.event.AnvilUpdateEvent;
import net.neoforged.neoforge.event.ModifyDefaultComponentsEvent;

import com.moakiee.ae2lt.registry.ModDataComponents;
import com.moakiee.ae2lt.registry.ModItems;
import com.moakiee.ae2lt.device.DeviceItem;
import com.moakiee.ae2lt.device.DeviceKind;
import com.moakiee.ae2lt.logic.railgun.RailgunEnergyBuffer;
import com.moakiee.ae2lt.util.EnergyText;

@EventBusSubscriber(modid = "ae2lt")
public final class TiangongItem extends Item implements DeviceItem {
    @SubscribeEvent
    public static void defaults(ModifyDefaultComponentsEvent event) {
        event.modify(ModItems.TIANGONG, patch -> patch.remove(DataComponents.ENCHANTMENTS));
        event.modify(ModItems.ENCHANTMENT_MODULE, patch -> patch.remove(DataComponents.ENCHANTMENTS));
    }

    @SubscribeEvent
    public static void rename(AnvilUpdateEvent event) {
        var left = event.getLeft();
        if (!PhaseEnchantments.managed(left) || !event.getRight().isEmpty()) return;
        String name = event.getName();
        var result = left.copy();
        if (name == null || name.isBlank()) {
            if (!left.has(DataComponents.CUSTOM_NAME)) return;
            result.remove(DataComponents.CUSTOM_NAME);
        } else {
            if (name.equals(left.getHoverName().getString())) return;
            result.set(DataComponents.CUSTOM_NAME, Component.literal(name));
        }
        event.setCost(Math.min(39, 1L + left.getOrDefault(DataComponents.REPAIR_COST, 0)));
        event.setOutput(result);
    }

    public TiangongItem(Properties properties) {
        super(properties);
    }

    @Override
    public DeviceKind deviceKind() {
        return DeviceKind.TIANGONG;
    }

    public static ToolSettings settings(ItemStack stack) {
        return stack.getOrDefault(ModDataComponents.TIANGONG.get(), ToolSettings.DEFAULT);
    }

    @Override
    public float getDestroySpeed(ItemStack stack, BlockState state) {
        Form selected = settings(stack).select(state);
        if (selected == Form.AUTO) return 1;
        var tool = selected.item().components().get(DataComponents.TOOL);
        return tool == null ? 1 : tool.getMiningSpeed(state);
    }

    @Override
    public boolean isCorrectToolForDrops(ItemStack stack, BlockState state) {
        Form selected = settings(stack).select(state);
        if (selected == Form.AUTO) return false;
        var tool = selected.item().components().get(DataComponents.TOOL);
        return tool != null && tool.isCorrectForDrops(state);
    }

    @Override
    public boolean canPerformAction(ItemStack stack, ItemAbility ability) {
        ToolSettings settings = settings(stack);
        if (settings.form() != Form.AUTO) {
            return settings.form().item().canPerformAction(stack, ability);
        }
        if (ability == ItemAbilities.PICKAXE_DIG) return settings.mining().contains(Form.PICK);
        if (ability == ItemAbilities.AXE_DIG) return settings.mining().contains(Form.AXE);
        if (ability == ItemAbilities.SHOVEL_DIG) return settings.mining().contains(Form.SHOVEL);
        if (ability == ItemAbilities.HOE_DIG) return settings.mining().contains(Form.HOE);
        if (ability == ItemAbilities.SWORD_DIG) return settings.mining().contains(Form.SWORD);
        if (ability == ItemAbilities.SHEARS_DIG) return settings.mining().contains(Form.SHEARS);
        for (Form form : settings.use()) {
            if (form.item().canPerformAction(stack, ability)) return true;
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
    public ItemAttributeModifiers getDefaultAttributeModifiers(ItemStack stack) {
        var settings = settings(stack);
        var attributes = settings.form().item().components().getOrDefault(DataComponents.ATTRIBUTE_MODIFIERS,
                ItemAttributeModifiers.EMPTY);
        if (settings.form() == Form.RAILGUN) return attributes;
        var modules = TiangongModuleStorage.effective(stack);
        var melee = settings.melee();
        int damage = melee.damageBonus(modules.computeCount());
        double speed = melee.speedBonus(modules.accelerationCount());
        if (!modules.hasMultidimensionalExecution() && (modules.hasOverloadExecution() || damage > 0)) {
            double base = modules.hasOverloadExecution() ? MeleeSettings.OVERLOAD_BASE_DAMAGE - 1
                    : baseModifier(attributes, Attributes.ATTACK_DAMAGE, BASE_ATTACK_DAMAGE_ID);
            attributes = attributes.withModifierAdded(Attributes.ATTACK_DAMAGE,
                    new AttributeModifier(BASE_ATTACK_DAMAGE_ID, base + damage, AttributeModifier.Operation.ADD_VALUE),
                    EquipmentSlotGroup.MAINHAND);
        }
        if (speed > 0) {
            double base = baseModifier(attributes, Attributes.ATTACK_SPEED, BASE_ATTACK_SPEED_ID);
            attributes = attributes.withModifierAdded(Attributes.ATTACK_SPEED,
                    new AttributeModifier(BASE_ATTACK_SPEED_ID, base + speed, AttributeModifier.Operation.ADD_VALUE),
                    EquipmentSlotGroup.MAINHAND);
        }
        return attributes;
    }

    private static double baseModifier(ItemAttributeModifiers attributes, Holder<Attribute> attribute, ResourceLocation id) {
        for (var entry : attributes.modifiers()) {
            if (entry.matches(attribute, id)) return entry.modifier().amount();
        }
        return 0;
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
    public float getAttackDamageBonus(Entity target, float damage, DamageSource source) {
        if (source.getEntity() instanceof LivingEntity user && user.getMainHandItem().is(this)) {
            return Form.of(user.getMainHandItem()).item().getAttackDamageBonus(target, damage, source);
        }
        return 0;
    }

    @Override
    public boolean hurtEnemy(ItemStack stack, LivingEntity target, LivingEntity attacker) {
        return Form.of(stack).item().hurtEnemy(stack, target, attacker);
    }

    @Override
    public void postHurtEnemy(ItemStack stack, LivingEntity target, LivingEntity attacker) {
        Form.of(stack).item().postHurtEnemy(stack, target, attacker);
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
    public int getUseDuration(ItemStack stack, LivingEntity user) {
        return Form.of(stack).item().getUseDuration(stack, user);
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
                && EnchantmentHelper.getTridentSpinAttackStrength(stack, player) <= 0) {
            if (getUseDuration(stack, user) - remaining >= 10) throwProjection(stack, level, player);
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
        var levels = new ItemEnchantments.Mutable(PhaseEnchantments.effective(stack));
        // Nothing has to come back, and a returning trident would hand its item to the thrower.
        levels.removeIf(enchantment -> enchantment.is(Enchantments.LOYALTY));
        var projection = new ItemStack(Items.TRIDENT);
        EnchantmentHelper.setEnchantments(projection, levels.toImmutable());
        var thrown = new ThrownTrident(level, player, projection);
        MagnetDrops.markTrident(stack, thrown);
        thrown.shootFromRotation(player, player.getXRot(), player.getYRot(), 0, 2.5F, 1);
        thrown.pickup = AbstractArrow.Pickup.DISALLOWED;
        level.addFreshEntity(thrown);
        level.playSound(null, thrown, EnchantmentHelper.pickHighestLevel(stack, EnchantmentEffectComponents.TRIDENT_SOUND)
                .orElse(SoundEvents.TRIDENT_THROW).value(), SoundSource.PLAYERS, 1, 1);
    }

    @Override
    public int getEnchantmentLevel(ItemStack stack, Holder<Enchantment> enchantment) {
        return PhaseEnchantments.effective(stack).getLevel(enchantment);
    }

    @Override
    public ItemEnchantments getAllEnchantments(ItemStack stack, HolderLookup.RegistryLookup<Enchantment> lookup) {
        return PhaseEnchantments.effective(stack);
    }

    @Override
    public boolean isEnchantable(ItemStack stack) {
        return false;
    }

    @Override
    public boolean supportsEnchantment(ItemStack stack, Holder<Enchantment> enchantment) {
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
        return net.minecraft.util.Mth.clamp((int) Math.round(filled * 13), 0, 13);
    }

    @Override
    public int getBarColor(ItemStack stack) {
        return net.minecraft.util.Mth.hsvToRgb(1 / 3.0F, 1.0F, 1.0F);
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> lines, TooltipFlag flag) {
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
        PhaseTooltip.append(stack, context, lines);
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
