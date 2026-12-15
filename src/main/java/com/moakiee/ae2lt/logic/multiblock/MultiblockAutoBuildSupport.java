package com.moakiee.ae2lt.logic.multiblock;

import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Predicate;

import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;

/** Shared inventory, ordering, sound and formatting utilities for multiblock auto-builders. */
public final class MultiblockAutoBuildSupport {
    private static final int MAX_LISTED_ENTRIES = 4;

    private MultiblockAutoBuildSupport() {
    }

    public record NamedCount(Component name, int count) {
        public NamedCount {
            Objects.requireNonNull(name, "name");
        }
    }

    /** Deterministic bottom-to-top order, expanding outward from the controller on each layer. */
    public static Comparator<BlockPos> buildOrder(BlockPos controllerLocal) {
        Objects.requireNonNull(controllerLocal, "controllerLocal");
        int cx = controllerLocal.getX();
        int cz = controllerLocal.getZ();
        return Comparator
                .<BlockPos>comparingInt(BlockPos::getY)
                .thenComparingInt(pos -> Math.abs(pos.getX() - cx) + Math.abs(pos.getZ() - cz))
                .thenComparingInt(pos -> Math.abs(pos.getZ() - cz))
                .thenComparingInt(BlockPos::getX)
                .thenComparingInt(BlockPos::getZ);
    }

    public static int countItem(Player player, Item item) {
        int count = 0;
        var inventory = player.getInventory();
        for (int i = 0; i < inventory.getContainerSize(); i++) {
            ItemStack stack = inventory.getItem(i);
            if (stack.is(item)) {
                count += stack.getCount();
            }
        }
        return count;
    }

    public static int countMatching(Player player, Predicate<Item> predicate) {
        int count = 0;
        var inventory = player.getInventory();
        for (int i = 0; i < inventory.getContainerSize(); i++) {
            ItemStack stack = inventory.getItem(i);
            if (!stack.isEmpty() && predicate.test(stack.getItem())) {
                count += stack.getCount();
            }
        }
        return count;
    }

    @Nullable
    public static Item findFirstMatching(Player player, Predicate<Item> predicate) {
        var inventory = player.getInventory();
        for (int i = 0; i < inventory.getContainerSize(); i++) {
            ItemStack stack = inventory.getItem(i);
            if (!stack.isEmpty() && predicate.test(stack.getItem())) {
                return stack.getItem();
            }
        }
        return null;
    }

    public static int consumeItem(Player player, Item item, int amount) {
        int remaining = Math.max(0, amount);
        var inventory = player.getInventory();
        for (int i = 0; i < inventory.getContainerSize() && remaining > 0; i++) {
            var stack = inventory.getItem(i);
            if (!stack.is(item)) {
                continue;
            }
            int consumed = Math.min(remaining, stack.getCount());
            stack.shrink(consumed);
            if (stack.isEmpty()) {
                inventory.setItem(i, ItemStack.EMPTY);
            }
            remaining -= consumed;
        }
        return amount - remaining;
    }

    public static Map<Item, Integer> findMissingRequirements(Player player, Map<Item, Integer> requirements) {
        var missing = new LinkedHashMap<Item, Integer>();
        for (var entry : requirements.entrySet()) {
            int available = countItem(player, entry.getKey());
            if (available < entry.getValue()) {
                missing.put(entry.getKey(), entry.getValue() - available);
            }
        }
        return missing;
    }

    public static Component describeMissing(Map<Item, Integer> missing) {
        return describeMissing(missing, List.of());
    }

    public static Component describeMissing(Map<Item, Integer> missing, List<NamedCount> extraMissing) {
        MutableComponent result = Component.empty();
        int totalEntries = missing.size() + (int) extraMissing.stream().filter(e -> e.count() > 0).count();
        int visible = 0;
        for (var extra : extraMissing) {
            if (extra.count() <= 0) {
                continue;
            }
            appendEntry(result, extra.name(), extra.count(), visible++);
            if (visible >= MAX_LISTED_ENTRIES && totalEntries > visible) {
                result.append(", ...");
                return result;
            }
        }
        for (var entry : missing.entrySet()) {
            appendEntry(result, entry.getKey().getName(entry.getKey().getDefaultInstance()), entry.getValue(), visible++);
            if (visible >= MAX_LISTED_ENTRIES && totalEntries > visible) {
                result.append(", ...");
                break;
            }
        }
        return result;
    }

    public static Component describePositions(List<BlockPos> worldPositions) {
        MutableComponent result = Component.empty();
        int visible = Math.min(worldPositions.size(), MAX_LISTED_ENTRIES);
        for (int i = 0; i < visible; i++) {
            if (i > 0) {
                result.append(", ");
            }
            result.append(describePosition(worldPositions.get(i)));
        }
        if (worldPositions.size() > visible) {
            result.append(", ...");
        }
        return result;
    }

    public static Component describePosition(BlockPos pos) {
        return Component.literal("[" + pos.getX() + ", " + pos.getY() + ", " + pos.getZ() + "]");
    }

    public static void playPlaceSound(Level level, Player player, BlockPos pos, BlockState state) {
        var soundType = state.getSoundType(level, pos, player);
        float volume = (soundType.getVolume() + 1.0F) / 4.0F;
        float pitch = soundType.getPitch() * (0.82F + level.getRandom().nextFloat() * 0.12F);
        level.playSound(null, pos, soundType.getPlaceSound(), SoundSource.BLOCKS, volume, pitch);
    }

    private static void appendEntry(MutableComponent result, Component name, int count, int index) {
        if (index > 0) {
            result.append(", ");
        }
        result.append(name).append(" x").append(Integer.toString(count));
    }
}
