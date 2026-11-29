package com.moakiee.ae2lt.item;

import com.moakiee.ae2lt.grid.FrequencyDisplayName;
import com.moakiee.ae2lt.logic.energy.AppFluxBridge;
import com.moakiee.ae2lt.network.FrequencyCardUsePacket;
import java.util.ArrayList;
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

        tooltip.accept(Component.translatable(
                        data.autoConnect()
                                ? "tooltip.ae2lt.frequency_card.auto_on"
                                : "tooltip.ae2lt.frequency_card.auto_off")
                .withStyle(data.autoConnect() ? ChatFormatting.GREEN : ChatFormatting.DARK_GRAY));

        boolean energyAvailable = isAutoConnectEnergyAvailable();
        tooltip.accept(Component.translatable(!energyAvailable
                        ? "ae2lt.frequency_card.auto_energy_requires_appflux"
                        : data.autoConnectEnergy() ? "tooltip.ae2lt.frequency_card.auto_energy_on"
                        : "tooltip.ae2lt.frequency_card.auto_energy_off")
                .withStyle(energyAvailable && data.autoConnectEnergy() ? ChatFormatting.GREEN : ChatFormatting.DARK_GRAY));

        if (data.isBound()) {
            tooltip.accept(Component.translatable("tooltip.ae2lt.frequency_card.bound_hint")
                    .withStyle(ChatFormatting.GRAY));
        } else {
            tooltip.accept(Component.translatable("tooltip.ae2lt.frequency_card.bind_hint")
                    .withStyle(ChatFormatting.GRAY));
        }
        tooltip.accept(Component.translatable("tooltip.ae2lt.frequency_card.controls")
                .withStyle(ChatFormatting.DARK_GRAY));
        tooltip.accept(Component.translatable("tooltip.ae2lt.frequency_card.bulk_power").withStyle(ChatFormatting.DARK_GRAY));
        tooltip.accept(Component.translatable("tooltip.ae2lt.frequency_card.auto_controls").withStyle(ChatFormatting.DARK_GRAY));
        tooltip.accept(Component.translatable(
                        "tooltip.ae2lt.frequency_card.link_shortcut",
                        Component.keybind("key.ae2lt.toggle_frequency_card_link"))
                .withStyle(ChatFormatting.DARK_GRAY));
        super.appendHoverText(stack, context, display, tooltip, tooltipFlag);
    }

    public static OverloadedFrequencyCardData getData(ItemStack stack) {
        var tag = stack.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag();
        return fromTag(tag);
    }

    public static void setData(ItemStack stack, OverloadedFrequencyCardData data) {
        var tag = toTag(data);
        if (tag.isEmpty()) {
            stack.remove(DataComponents.CUSTOM_DATA);
        } else {
            stack.set(DataComponents.CUSTOM_DATA, CustomData.of(tag));
        }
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

    public static boolean toggleAutoConnect(ItemStack stack) {
        var data = getData(stack).toggleAutoConnect();
        setData(stack, data);
        return data.autoConnect();
    }

    public static Optional<ItemStack> findAutoConnectCard(Player player) {
        return selectAutoConnectCard(player).selected();
    }

    public static Optional<ItemStack> findAutoConnectEnergyCard(Player player) {
        if (!isAutoConnectEnergyAvailable()) return Optional.empty();
        return selectCard(player, true, true, true).selected();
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

    public static boolean hasMultipleAutoConnectCandidates(Player player) {
        return selectAutoConnectCard(player).ambiguous();
    }

    public static FrequencyCardCandidateSelector.Selection<ItemStack> selectToggleCard(Player player) {
        return selectCard(player, false, false);
    }

    public static FrequencyCardCandidateSelector.Selection<ItemStack> selectLinkCard(Player player) {
        return selectCard(player, false, true);
    }

    private static FrequencyCardCandidateSelector.Selection<ItemStack> selectAutoConnectCard(Player player) {
        return selectCard(player, true, true);
    }

    private static FrequencyCardCandidateSelector.Selection<ItemStack> selectCard(
            Player player,
            boolean requireAutoConnect,
            boolean requireBound) {
        return selectCard(player, requireAutoConnect, requireBound, false);
    }

    private static FrequencyCardCandidateSelector.Selection<ItemStack> selectCard(
            Player player, boolean requireAutoConnect, boolean requireBound, boolean energy) {
        UUID playerUuid = player.getUUID();
        var candidates = new ArrayList<FrequencyCardCandidateSelector.Candidate<ItemStack>>();

        var main = player.getMainHandItem();
        addCandidate(candidates, FrequencyCardCandidateSelector.Source.MAIN_HAND, main, playerUuid,
                requireAutoConnect, requireBound, energy);

        var offhand = player.getOffhandItem();
        addCandidate(candidates, FrequencyCardCandidateSelector.Source.OFF_HAND, offhand, playerUuid,
                requireAutoConnect, requireBound, energy);

        for (var stack : CuriosFrequencyCardFinder.findFrequencyCards(player)) {
            addCandidate(candidates, FrequencyCardCandidateSelector.Source.CURIOS, stack, playerUuid,
                    requireAutoConnect, requireBound, energy);
        }

        var inventory = player.getInventory();
        for (int slot = 0; slot < 9 && slot < inventory.getNonEquipmentItems().size(); slot++) {
            var stack = inventory.getNonEquipmentItems().get(slot);
            addCandidate(candidates, FrequencyCardCandidateSelector.Source.HOTBAR, stack, playerUuid,
                    requireAutoConnect, requireBound, energy);
        }

        for (int slot = 9; slot < inventory.getNonEquipmentItems().size(); slot++) {
            var stack = inventory.getNonEquipmentItems().get(slot);
            addCandidate(candidates, FrequencyCardCandidateSelector.Source.BACKPACK, stack, playerUuid,
                    requireAutoConnect, requireBound, energy);
        }

        // Both automatic and manual linking only read the bound card, so they
        // can use terminal upgrade snapshots. The toggle path must still skip
        // them: changing a snapshot would not persist into the terminal.
        if (requireBound) {
            for (var stack : TerminalFrequencyCardFinder.findFrequencyCards(player)) {
                addCandidate(candidates, FrequencyCardCandidateSelector.Source.WIRELESS_TERMINAL,
                        stack, playerUuid, requireAutoConnect, requireBound, energy);
            }
        }

        return FrequencyCardCandidateSelector.select(candidates);
    }

    private static void addCandidate(
            List<FrequencyCardCandidateSelector.Candidate<ItemStack>> candidates,
            FrequencyCardCandidateSelector.Source source,
            ItemStack stack,
            UUID playerUuid,
            boolean requireAutoConnect,
            boolean requireBound,
            boolean energy) {
        if ((requireAutoConnect ? isUsableAutoCard(stack, playerUuid, energy) : isToggleCandidate(stack, playerUuid))
                && (!requireBound || getData(stack).isBound())) {
            candidates.add(new FrequencyCardCandidateSelector.Candidate<>(source, stack));
        }
    }

    private static boolean isUsableAutoCard(ItemStack stack, UUID playerUuid, boolean energy) {
        if (!(stack.getItem() instanceof OverloadedFrequencyCardItem)) {
            return false;
        }
        var data = getData(stack);
        return data.isBound() && (energy ? data.autoConnectEnergy() : data.autoConnect()) && data.canBeUsedBy(playerUuid);
    }

    private static boolean isToggleCandidate(ItemStack stack, UUID playerUuid) {
        if (!(stack.getItem() instanceof OverloadedFrequencyCardItem)) {
            return false;
        }
        var data = getData(stack);
        return !data.isBound() || data.canBeUsedBy(playerUuid);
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
                tag.contains(TAG_AUTO_CONNECT_ENERGY) ? tag.getBooleanOr(TAG_AUTO_CONNECT_ENERGY, false) : autoConnect,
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
        data.boundControllerDimension().ifPresent(value -> tag.putString(TAG_BOUND_CONTROLLER_DIM, value));
        data.boundControllerPos().ifPresent(value -> tag.putLong(TAG_BOUND_CONTROLLER_POS, value));
        data.ownerUuid().ifPresent(value -> tag.putString(TAG_OWNER_UUID, value.toString()));
        return tag;
    }
}
