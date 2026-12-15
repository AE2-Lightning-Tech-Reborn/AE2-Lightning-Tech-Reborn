package com.moakiee.ae2lt.integration.neoeco;

import java.util.UUID;
import java.util.function.BiConsumer;
import java.util.function.BiFunction;
import java.util.function.BiPredicate;
import java.util.function.BooleanSupplier;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.function.ToLongFunction;

import org.jetbrains.annotations.Nullable;

import com.mojang.datafixers.util.Function4;
import com.mojang.datafixers.util.Function5;

import net.minecraft.core.Direction;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;

import appeng.api.crafting.IPatternDetails;
import appeng.api.implementations.blockentities.ICraftingMachine;
import appeng.api.networking.crafting.ICraftingPlan;
import appeng.api.networking.crafting.ICraftingProvider;
import appeng.api.stacks.KeyCounter;
import appeng.api.storage.MEStorage;
import appeng.api.storage.cells.ISaveProvider;
import appeng.api.storage.cells.StorageCell;

import com.moakiee.ae2lt.me.cell.BulkLightningCellInventory;
import com.moakiee.ae2lt.me.cell.FixedInfiniteCellInventory;
import com.moakiee.ae2lt.machine.largeoverload.LargeFactoryHatchBlockEntity;
import com.moakiee.thunderbolt.api.crafting.batch.IBatchCraftingProvider;

/** Optional ECO callbacks installed once during common setup. No dependency on ECO implementation classes. */
public final class NeoEcoIntegration {
    private NeoEcoIntegration() {}

    private static Predicate<ICraftingPlan> plans = plan -> true;
    private static BiConsumer<Level, UUID> start = (level, id) -> {};
    private static Function4<ICraftingProvider, IPatternDetails, KeyCounter[], UUID, Boolean> dispatch;
    private static Function4<Level, UUID, Boolean, BooleanSupplier, Void> finish;
    private static Predicate<ItemStack> cells = stack -> false;
    private static BiFunction<ItemStack, ISaveProvider, StorageCell> open = (stack, host) -> null;
    private static Function<Object, Boolean> wireless = owner -> null;
    private static BiPredicate<ICraftingMachine, IPatternDetails> batch = (machine, pattern) -> false;
    private static Function5<ICraftingMachine, IPatternDetails, KeyCounter[], Integer, Direction, Boolean> pushBatch;

    /** Null dispatch result declines handling before any transfer. False is a definitive rejection. */
    public static void registerCrafting(Predicate<ICraftingPlan> supportsPlan, BiConsumer<Level, UUID> onStart,
            Function4<ICraftingProvider, IPatternDetails, KeyCounter[], UUID, Boolean> push,
            Function4<Level, UUID, Boolean, BooleanSupplier, Void> onFinish) {
        plans = supportsPlan;
        start = onStart;
        dispatch = push;
        finish = onFinish;
    }

    public static boolean supportsPlan(ICraftingPlan plan) {
        return plans.test(plan);
    }

    public static void started(@Nullable Level level, UUID id) {
        start.accept(level, id);
    }

    public static void finished(@Nullable Level level, UUID id, boolean success, BooleanSupplier attached) {
        if (finish != null) finish.apply(level, id, success, attached);
    }

    public static boolean push(ICraftingProvider provider, IPatternDetails pattern, KeyCounter[] inputs, @Nullable UUID id) {
        if (dispatch != null && id != null) {
            var result = dispatch.apply(provider, pattern, inputs, id);
            if (result != null) return result;
        }
        return provider.pushPattern(pattern, inputs);
    }

    /** Returns a listing revision for ECO caches. Unknown inventories must always be enumerated. */
    public static ToLongFunction<MEStorage> registerStorage(Predicate<ItemStack> handles,
            BiFunction<ItemStack, ISaveProvider, StorageCell> inventory) {
        cells = handles;
        open = inventory;
        return storage -> {
            if (storage instanceof BulkLightningCellInventory bulk) return bulk.listingRevision();
            if (storage instanceof FixedInfiniteCellInventory fixed) return fixed.listingRevision();
            return Long.MIN_VALUE;
        };
    }

    public static boolean handlesCell(ItemStack stack) {
        return cells.test(stack);
    }

    public static @Nullable StorageCell openCell(ItemStack stack, ISaveProvider host) {
        return open.apply(stack, host);
    }

    /** A null decision delegates to the normal multiblock readiness check. */
    public static void registerWireless(Function<Object, Boolean> link) {
        wireless = link;
    }

    public static @Nullable Boolean canLink(Object owner) {
        return wireless.apply(owner);
    }

    /**
     * Direct ME processing providers that accept ECO's own batch size without an adaptive ramp.
     * The hatch takes a one-copy template and returns the number of unaccepted copies.
     * Physical machines behind a pattern provider use registerBatchMachine instead.
     */
    public static Function<ICraftingProvider, IBatchCraftingProvider> processingBatchProviders() {
        return provider -> provider instanceof LargeFactoryHatchBlockEntity hatch ? hatch : null;
    }

    public static void registerBatchMachine(BiPredicate<ICraftingMachine, IPatternDetails> supports,
            Function5<ICraftingMachine, IPatternDetails, KeyCounter[], Integer, Direction, Boolean> push) {
        pushBatch = push;
        batch = supports;
    }

    public static boolean supportsBatch(ICraftingMachine machine, IPatternDetails pattern) {
        return batch.test(machine, pattern);
    }

    public static boolean pushCopies(ICraftingMachine machine, IPatternDetails pattern, KeyCounter[] inputs,
                                     int copies, Direction face) {
        return pushBatch.apply(machine, pattern, inputs, copies, face);
    }
}
