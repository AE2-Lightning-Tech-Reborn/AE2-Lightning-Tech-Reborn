package com.moakiee.ae2lt.item;

import com.moakiee.ae2lt.grid.FrequencyDisplayName;
import com.moakiee.ae2lt.logic.energy.AppFluxBridge;
import com.moakiee.ae2lt.network.FrequencyCardUsePacket;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;

import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.fml.loading.FMLEnvironment;

import appeng.items.materials.UpgradeCardItem;

public class OverloadedFrequencyCardItem extends UpgradeCardItem {
    private static final String TAG_FREQUENCY_ID = "FrequencyId";
    private static final String TAG_MANUAL_MODE = "ManualConnectionMode";
    private static final String TAG_AUTO_CONNECT = "AutoConnect";
    private static final String TAG_AUTO_CONNECT_ENERGY = "AutoConnectEnergy";
    private static final String TAG_BOUND_CONTROLLER_DIM = "BoundControllerDim";
    private static final String TAG_BOUND_CONTROLLER_POS = "BoundControllerPos";
    private static final String TAG_OWNER_UUID = "OwnerUuid";

    public OverloadedFrequencyCardItem(Properties properties) {
        super(properties.stacksTo(1));
    }

    @Override
    public InteractionResult onItemUseFirst(ItemStack stack, UseOnContext context) {
        return handleBlockUse(context);
    }

    @Override
    public InteractionResult useOn(UseOnContext context) {
        return handleBlockUse(context);
    }

    private InteractionResult handleBlockUse(UseOnContext context) {
        var player = context.getPlayer();
        if (player == null) {
            return InteractionResult.PASS;
        }

        var level = context.getLevel();
        if (level.getBlockEntity(context.getClickedPos()) == null) {
            return use(level, player, context.getHand());
        }
        if (level.isClientSide()) {
            Vec3 hit = context.getClickLocation();
            net.neoforged.neoforge.client.network.ClientPacketDistributor.sendToServer(new FrequencyCardUsePacket(
                    context.getHand(),
                    context.getClickedPos(),
                    context.getClickedFace(),
                    hit.x,
                    hit.y,
                    hit.z,
                    net.minecraft.client.Minecraft.getInstance().hasShiftDown(),
                    com.moakiee.ae2lt.client.frequency.FrequencyCardBulkInput.controlDown()));
            return InteractionResult.SUCCESS.withoutItem();
        }

        return InteractionResult.SUCCESS;
    }

    @Override
    public InteractionResult use(Level level, Player player, InteractionHand hand) {
        var stack = player.getItemInHand(hand);
        if (!player.isShiftKeyDown()) {
            if (player instanceof net.minecraft.server.level.ServerPlayer serverPlayer
                    && !com.moakiee.ae2lt.menu.FrequencyMenu.openHeldCard(serverPlayer, hand)) return InteractionResult.FAIL;
            return level.isClientSide() ? InteractionResult.SUCCESS : InteractionResult.SUCCESS_SERVER;
        }

        if (!level.isClientSide()) {
            var data = getData(stack);
            if (data.isBound() && !data.canBeUsedBy(player.getUUID())) {
                com.moakiee.ae2lt.recipe.compat.LegacyPlayerMessages.display(player,
                        Component.translatable("ae2lt.frequency_card.card_owner_mismatch")
                                .withStyle(ChatFormatting.RED),
                        true);
                return InteractionResult.FAIL;
            }
            setData(stack, data.clearFrequency());
            com.moakiee.ae2lt.recipe.compat.LegacyPlayerMessages.display(player,
                    Component.translatable("ae2lt.frequency_card.cleared").withStyle(ChatFormatting.GREEN),
                    true);
        }
        return (level.isClientSide() ? InteractionResult.SUCCESS : InteractionResult.SUCCESS_SERVER);
    }

    @Override
    public void appendHoverText(
            ItemStack stack,
            TooltipContext context,
            net.minecraft.world.item.component.TooltipDisplay display, java.util.function.Consumer<Component> tooltip,
            TooltipFlag tooltipFlag) {
        var data = getData(stack);
        if (data.isBound()) {
            tooltip.accept(Component.translatable("tooltip.ae2lt.frequency_card.frequency", tooltipFrequencyName(data.frequencyId()))
                    .withStyle(ChatFormatting.AQUA));
        } else {
            tooltip.accept(Component.translatable("tooltip.ae2lt.frequency_card.unbound")
                    .withStyle(ChatFormatting.GRAY));
        }

        boolean fe = AppFluxBridge.canUseEnergyHandler();
        tooltip.accept(manualModeLabel(data.manualMode()));
        var meState = autoState("ME", true, data.autoConnect());
        var feState = autoState("FE", fe, data.autoConnectEnergy());
        tooltip.accept(Component.translatable("tooltip.ae2lt.frequency_card.automatic", meState, feState)
                .withStyle(ChatFormatting.GRAY));

        boolean details = FMLEnvironment.getDist() == Dist.CLIENT
                && net.minecraft.client.Minecraft.getInstance().hasShiftDown();
        appendControls(tooltip, data, fe, details);
        if (details) super.appendHoverText(stack, context, display, tooltip, tooltipFlag);
    }

    private static void appendControls(java.util.function.Consumer<Component> tooltip, OverloadedFrequencyCardData data, boolean fe, boolean details) {
        if (!data.isBound()) tooltip.accept(hint("bind_hint", "shift_click"));
        if (data.manualMode().canCycle(fe)) {
            tooltip.accept(hint("scroll", "shift_scroll"));
        } else if (!details) {
            tooltip.accept(hint("details", "shift"));
        }
        if (details) {
            if (data.isBound()) {
                tooltip.accept(hint("bound_hint", "click"));
                if (fe) tooltip.accept(hint("bulk_power", "ctrl_click"));
            }
            tooltip.accept(hint("settings", "air"));
            if (data.isBound()) tooltip.accept(hint("clear", "shift_air"));
        }
    }

    private static Component autoState(String channel, boolean available, boolean enabled) {
        String state = !available ? "unavailable" : enabled ? "on" : "off";
        return Component.translatable("tooltip.ae2lt.frequency_card." + state, channel)
                .withStyle(available && enabled ? ChatFormatting.GREEN : ChatFormatting.DARK_GRAY);
    }

    private static Component hint(String action, String key) {
        var input = Component.translatable("tooltip.ae2lt.frequency_card.key." + key)
                .withStyle(style -> style.withColor(0xB6C9EF));
        var description = Component.translatable("tooltip.ae2lt.frequency_card." + action)
                .withStyle(style -> style.withColor(0xB2ABC4));
        return Component.translatable("tooltip.ae2lt.frequency_card.control", input, description);
    }

    public static Component manualModeLabel(ManualConnectionMode mode) {
        boolean fe = AppFluxBridge.canUseEnergyHandler();
        var value = switch (mode) {
            case ME -> Component.literal("ME").withStyle(ChatFormatting.LIGHT_PURPLE);
            case FE -> fe ? Component.literal("FE").withStyle(ChatFormatting.GOLD)
                    : Component.translatable("ae2lt.gui.home.auto_energy_unavailable").withStyle(ChatFormatting.DARK_GRAY);
            case BOTH -> fe ? Component.literal("ME + FE").withStyle(ChatFormatting.GREEN)
                    : Component.literal("ME").withStyle(ChatFormatting.LIGHT_PURPLE);
        };
        return Component.translatable("tooltip.ae2lt.frequency_card.manual", value).withStyle(ChatFormatting.GRAY);
    }

    public static OverloadedFrequencyCardData getData(ItemStack stack) {
        var tag = stack.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag();
        return fromTag(tag);
    }

    public static void setData(ItemStack stack, OverloadedFrequencyCardData data) {
        stack.set(DataComponents.CUSTOM_DATA, CustomData.of(toTag(data)));
    }

    public static void bindFrequency(
            ItemStack stack,
            int frequencyId,
            ResourceKey<Level> dimension,
            BlockPos pos,
            UUID ownerUuid) {
        setData(stack, getData(stack).bindFrequency(
                frequencyId,
                dimension.identifier().toString(),
                pos.asLong(),
                ownerUuid));
    }

    public static ItemStack heldCard(ItemStack held) {
        return held.getItem() instanceof OverloadedFrequencyCardItem ? held : TerminalCardAccess.findCard(held);
    }

    public static Optional<ItemStack> findAutoConnectCard(Player player) {
        return selectAutoConnectCard(player).selected();
    }

    public static Optional<ItemStack> findAutoConnectEnergyCard(Player player) {
        if (!isAutoConnectEnergyAvailable()) return Optional.empty();
        return cards(player).select(OverloadedFrequencyCardData::autoConnectEnergy).selected();
    }

    public static boolean isAutoConnectEnergyAvailable() {
        return AppFluxBridge.canUseEnergyHandler();
    }

    private static String tooltipFrequencyName(int frequencyId) {
        String frequencyName = FMLEnvironment.getDist() == Dist.CLIENT
                ? com.moakiee.ae2lt.client.frequency.FrequencyCardClientNames.frequencyName(frequencyId)
                : null;
        return FrequencyDisplayName.of(frequencyId, frequencyName);
    }

    public static FrequencyCardCandidateSelector.Selection<ItemStack> selectLinkCard(Player player) {
        return cards(player).select(data -> true);
    }

    public static FrequencyCardCandidateSelector.Selection<ItemStack> selectAutoConnectCard(Player player) {
        return cards(player).select(OverloadedFrequencyCardData::autoConnect);
    }

    public static FrequencyCardCandidateSelector.AutoFrequencies placementFrequencies(Player player) {
        return cards(player).automatic(isAutoConnectEnergyAvailable());
    }

    private static FrequencyCardCandidateSelector<ItemStack> cards(Player player) {
        var cards = new FrequencyCardCandidateSelector<ItemStack>(player.getUUID());
        addCard(cards, FrequencyCardCandidateSelector.Source.MAIN_HAND, player.getMainHandItem());
        addCard(cards, FrequencyCardCandidateSelector.Source.OFF_HAND, player.getOffhandItem());
        for (var stack : CuriosFrequencyCardFinder.findFrequencyCards(player)) {
            addCard(cards, FrequencyCardCandidateSelector.Source.CURIOS, stack);
        }
        var inventory = player.getInventory();
        var items = inventory.getNonEquipmentItems();
        int selected = inventory.getSelectedSlot();
        for (int slot = 0; slot < items.size(); slot++) {
            if (slot == selected) continue;
            addCard(cards, slot < 9 ? FrequencyCardCandidateSelector.Source.HOTBAR
                    : FrequencyCardCandidateSelector.Source.BACKPACK, items.get(slot));
        }
        for (var card : TerminalFrequencyCardFinder.findFrequencyCards(player)) {
            addCard(cards, FrequencyCardCandidateSelector.Source.WIRELESS_TERMINAL, card);
        }
        return cards;
    }

    private static void addCard(FrequencyCardCandidateSelector<ItemStack> cards,
                                FrequencyCardCandidateSelector.Source source, ItemStack stack) {
        if (stack.getItem() instanceof OverloadedFrequencyCardItem) {
            cards.add(source, stack, getData(stack));
        }
    }

    private static OverloadedFrequencyCardData fromTag(CompoundTag tag) {
        int frequencyId = tag.contains(TAG_FREQUENCY_ID)
                ? tag.getIntOr(TAG_FREQUENCY_ID, 0)
                : OverloadedFrequencyCardData.NO_FREQUENCY;
        boolean autoConnect = tag.getBooleanOr(TAG_AUTO_CONNECT, false);
        Optional<String> dim = tag.contains(TAG_BOUND_CONTROLLER_DIM)
                ? Optional.of(tag.getStringOr(TAG_BOUND_CONTROLLER_DIM, ""))
                : Optional.empty();
        Optional<Long> pos = tag.contains(TAG_BOUND_CONTROLLER_POS)
                ? Optional.of(tag.getLongOr(TAG_BOUND_CONTROLLER_POS, 0L))
                : Optional.empty();
        Optional<UUID> owner = Optional.empty();
        if (tag.contains(TAG_OWNER_UUID)) {
            try {
                owner = Optional.of(UUID.fromString(tag.getStringOr(TAG_OWNER_UUID, "")));
            } catch (IllegalArgumentException ignored) {
                owner = Optional.empty();
            }
        }
        return new OverloadedFrequencyCardData(frequencyId, autoConnect,
                tag.getBooleanOr(TAG_AUTO_CONNECT_ENERGY, false),
                ManualConnectionMode.fromTag(tag.getStringOr(TAG_MANUAL_MODE, "")),
                dim, pos, owner);
    }

    private static CompoundTag toTag(OverloadedFrequencyCardData data) {
        var tag = new CompoundTag();
        if (data.isBound()) {
            tag.putInt(TAG_FREQUENCY_ID, data.frequencyId());
        }
        if (data.autoConnect()) {
            tag.putBoolean(TAG_AUTO_CONNECT, true);
        }
        tag.putBoolean(TAG_AUTO_CONNECT_ENERGY, data.autoConnectEnergy());
        if (data.manualMode() != ManualConnectionMode.BOTH) {
            tag.putString(TAG_MANUAL_MODE, data.manualMode().name());
        }
        data.boundControllerDimension().ifPresent(value -> tag.putString(TAG_BOUND_CONTROLLER_DIM, value));
        data.boundControllerPos().ifPresent(value -> tag.putLong(TAG_BOUND_CONTROLLER_POS, value));
        data.ownerUuid().ifPresent(value -> tag.putString(TAG_OWNER_UUID, value.toString()));
        return tag;
    }
}
