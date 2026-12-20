package com.moakiee.ae2lt.item;
import com.moakiee.ae2lt.network.NetworkInit;

import com.moakiee.ae2lt.grid.FrequencyDisplayName;
import com.moakiee.ae2lt.logic.energy.AppFluxBridge;
import com.moakiee.ae2lt.network.FrequencyCardUsePacket;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.jetbrains.annotations.Nullable;

import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.loading.FMLEnvironment;

import appeng.items.materials.UpgradeCardItem;

import com.moakiee.ae2lt.util.ItemStackTagSupport;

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
            return use(level, player, context.getHand()).getResult();
        }
        if (level.isClientSide()) {
            Vec3 hit = context.getClickLocation();
            NetworkInit.sendToServer(new FrequencyCardUsePacket(
                    context.getHand(),
                    context.getClickedPos(),
                    context.getClickedFace(),
                    hit.x,
                    hit.y,
                    hit.z,
                    net.minecraft.client.gui.screens.Screen.hasShiftDown(),
                    com.moakiee.ae2lt.client.frequency.FrequencyCardBulkInput.controlDown()));
            return InteractionResult.SUCCESS;
        }

        return InteractionResult.SUCCESS;
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        var stack = player.getItemInHand(hand);
        if (!player.isShiftKeyDown()) {
            if (player instanceof net.minecraft.server.level.ServerPlayer serverPlayer
                    && !com.moakiee.ae2lt.menu.FrequencyMenu.openHeldCard(serverPlayer, hand))
                return InteractionResultHolder.fail(stack);
            return InteractionResultHolder.sidedSuccess(stack, level.isClientSide());
        }

        if (!level.isClientSide()) {
            var data = getData(stack);
            if (data.isBound() && !data.canBeUsedBy(player.getUUID())) {
                player.displayClientMessage(
                        Component.translatable("ae2lt.frequency_card.card_owner_mismatch")
                                .withStyle(ChatFormatting.RED),
                        true);
                return InteractionResultHolder.fail(stack);
            }
            setData(stack, data.clearFrequency());
            player.displayClientMessage(
                    Component.translatable("ae2lt.frequency_card.cleared").withStyle(ChatFormatting.GREEN),
                    true);
        }
        return InteractionResultHolder.sidedSuccess(stack, level.isClientSide());
    }

    @Override
    // 1.20.1 hover text signature: the TooltipContext argument is replaced by a nullable Level.
    public void appendHoverText(
            ItemStack stack,
            @Nullable Level level,
            List<Component> tooltip,
            TooltipFlag tooltipFlag) {
        var data = getData(stack);
        if (data.isBound()) {
            tooltip.add(Component.translatable("tooltip.ae2lt.frequency_card.frequency", tooltipFrequencyName(data.frequencyId()))
                    .withStyle(ChatFormatting.AQUA));
        } else {
            tooltip.add(Component.translatable("tooltip.ae2lt.frequency_card.unbound")
                    .withStyle(ChatFormatting.GRAY));
        }

        boolean fe = AppFluxBridge.canUseEnergyHandler();
        tooltip.add(manualModeLabel(data.manualMode()));
        var meState = autoState("ME", true, data.autoConnect());
        var feState = autoState("FE", fe, data.autoConnectEnergy());
        tooltip.add(Component.translatable("tooltip.ae2lt.frequency_card.automatic", meState, feState)
                .withStyle(ChatFormatting.GRAY));

        boolean details = FMLEnvironment.dist == Dist.CLIENT && net.minecraft.client.gui.screens.Screen.hasShiftDown();
        appendControls(tooltip, data, fe, details);
        if (details) super.appendHoverText(stack, level, tooltip, tooltipFlag);
    }

    private static void appendControls(List<Component> tooltip, OverloadedFrequencyCardData data, boolean fe, boolean details) {
        if (!data.isBound()) tooltip.add(hint("bind_hint", "shift_click"));
        if (data.manualMode().canCycle(fe)) {
            tooltip.add(hint("scroll", "shift_scroll"));
        } else if (!details) {
            tooltip.add(hint("details", "shift"));
        }
        if (details) {
            if (data.isBound()) {
                tooltip.add(hint("bound_hint", "click"));
                if (fe) tooltip.add(hint("bulk_power", "ctrl_click"));
            }
            tooltip.add(hint("settings", "air"));
            if (data.isBound()) tooltip.add(hint("clear", "shift_air"));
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
        // 1.20.1 has no DataComponent system: card state lives directly in the stack NBT.
        CompoundTag tag = stack.getTag();
        return fromTag(tag == null ? new CompoundTag() : tag);
    }

    public static void setData(ItemStack stack, OverloadedFrequencyCardData data) {
        // Overwrite the whole tag; an empty result clears it (ItemStackTagSupport handles both).
        ItemStackTagSupport.setTag(stack, toTag(data));
    }

    public static void bindFrequency(
            ItemStack stack,
            int frequencyId,
            ResourceKey<Level> dimension,
            BlockPos pos,
            UUID ownerUuid) {
        setData(stack, getData(stack).bindFrequency(
                frequencyId,
                dimension.location().toString(),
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
        String frequencyName = FMLEnvironment.dist == Dist.CLIENT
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
        for (int slot = 0; slot < inventory.items.size(); slot++) {
            if (slot == inventory.selected) continue;
            addCard(cards, slot < 9 ? FrequencyCardCandidateSelector.Source.HOTBAR
                    : FrequencyCardCandidateSelector.Source.BACKPACK, inventory.items.get(slot));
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
                ? tag.getInt(TAG_FREQUENCY_ID)
                : OverloadedFrequencyCardData.NO_FREQUENCY;
        boolean autoConnect = tag.getBoolean(TAG_AUTO_CONNECT);
        Optional<String> dim = tag.contains(TAG_BOUND_CONTROLLER_DIM)
                ? Optional.of(tag.getString(TAG_BOUND_CONTROLLER_DIM))
                : Optional.empty();
        Optional<Long> pos = tag.contains(TAG_BOUND_CONTROLLER_POS)
                ? Optional.of(tag.getLong(TAG_BOUND_CONTROLLER_POS))
                : Optional.empty();
        Optional<UUID> owner = Optional.empty();
        if (tag.contains(TAG_OWNER_UUID)) {
            try {
                owner = Optional.of(UUID.fromString(tag.getString(TAG_OWNER_UUID)));
            } catch (IllegalArgumentException ignored) {
                owner = Optional.empty();
            }
        }
        return new OverloadedFrequencyCardData(frequencyId, autoConnect,
                tag.getBoolean(TAG_AUTO_CONNECT_ENERGY), ManualConnectionMode.fromTag(tag.getString(TAG_MANUAL_MODE)),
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
