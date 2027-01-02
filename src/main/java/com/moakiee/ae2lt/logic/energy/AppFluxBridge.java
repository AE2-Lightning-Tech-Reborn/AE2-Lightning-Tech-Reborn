package com.moakiee.ae2lt.logic.energy;

import java.util.function.Supplier;

import org.jetbrains.annotations.Nullable;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraftforge.common.capabilities.ForgeCapabilities;

import appeng.api.networking.IGrid;
import appeng.api.networking.security.IActionSource;
import appeng.api.networking.storage.IStorageService;
import appeng.api.stacks.AEKey;
import appeng.api.storage.MEStorage;

/**
 * Bridge for Applied Flux. When AppFlux is present at runtime, delegates to
 * {@link AppFluxAccess} for direct (zero-reflection) API calls. When absent,
 * all methods return safe defaults (null / 0 / false).
 *
 * <p>This class intentionally contains NO AppFlux imports so it can always be
 * loaded by the JVM regardless of whether AppFlux is installed.
 */
public final class AppFluxBridge {

    private static final ResourceLocation INDUCTION_CARD_ID =
            new ResourceLocation("appflux", "induction_card");

    private static final boolean LOADED;

    @Nullable
    public static final AEKey FE_KEY;
    public static final long TRANSFER_RATE;

    static {
        boolean available = false;
        AEKey key = null;
        long rate = 0L;
        try {
            Class.forName("com.glodblock.github.appflux.api.IFluxCell", false,
                    AppFluxBridge.class.getClassLoader());
            key = AppFluxAccess.FE_KEY;
            rate = AppFluxAccess.TRANSFER_RATE;
            available = key != null && rate > 0L;
        } catch (ClassNotFoundException | LinkageError | RuntimeException unavailable) {
            // Publish the entire optional capability only after its API has initialized.
            key = null;
            rate = 0L;
        }
        LOADED = available;
        FE_KEY = available ? key : null;
        TRANSFER_RATE = available ? rate : 0L;
    }

    private AppFluxBridge() {}

    public static boolean isAvailable() {
        return FE_KEY != null && TRANSFER_RATE > 0;
    }

    public static boolean canUseEnergyHandler() {
        return LOADED && isAvailable();
    }

    @Nullable
    public static Item getInductionCard() {
        Item card = BuiltInRegistries.ITEM.get(INDUCTION_CARD_ID);
        return card != null && card != Items.AIR ? card : null;
    }

    public static boolean isInductionCard(Item item) {
        Item card = getInductionCard();
        return card != null && card == item;
    }

    public static boolean isFluxCell(ItemStack stack) {
        return LOADED && AppFluxAccess.isFluxCell(stack);
    }

    public static long getFluxCellCapacity(ItemStack stack) {
        return LOADED ? AppFluxAccess.getFluxCellCapacity(stack) : 0L;
    }

    public static void persistCellStorage(@Nullable MEStorage storage) {
        if (LOADED) {
            AppFluxAccess.persistCellStorage(storage);
        }
    }

    @Nullable
    public static Object createCapCache(ServerLevel level, BlockPos pos,
                                        Supplier<IGrid> gridSupplier) {
        return LOADED ? AppFluxAccess.createCapCache(level, pos, gridSupplier) : null;
    }

    @Nullable
    public static TargetAccess resolveEnergyTarget(@Nullable Object energyCapCache, Direction side) {
        return LOADED ? AppFluxAccess.resolveEnergyTarget(energyCapCache, side) : null;
    }

    public static long simulateTarget(@Nullable TargetAccess target, long maxFe) {
        return LOADED ? AppFluxAccess.simulateTarget(target, maxFe) : 0L;
    }

    public static long sendToTarget(@Nullable TargetAccess target, IStorageService storage,
                                    IActionSource source, long maxFe) {
        return LOADED ? com.moakiee.ae2lt.logic.management.PowerTelemetry.record(source, target, AppFluxAccess.sendToTarget(target, storage, source, maxFe)) : 0L;
    }

    public static long sendToTargetKnownDemand(@Nullable TargetAccess target, IStorageService storage,
                                               IActionSource source, long requested) {
        return LOADED ? com.moakiee.ae2lt.logic.management.PowerTelemetry.record(source, target, AppFluxAccess.sendToTargetKnownDemand(target, storage, source, requested)) : 0L;
    }

    public static long sendToTargetKnownDemand(@Nullable TargetAccess target, BufferedMEStorage buffer,
                                               IActionSource source, long requested) {
        return LOADED ? com.moakiee.ae2lt.logic.management.PowerTelemetry.record(source, target, AppFluxAccess.sendToTargetKnownDemand(target, buffer, source, requested)) : 0L;
    }

    static long sendToTargetKnownDemandUnmeasured(@Nullable TargetAccess target, BufferedMEStorage buffer,
                                                  IActionSource source, long requested) {
        return LOADED ? AppFluxAccess.sendToTargetKnownDemand(target, buffer, source, requested) : 0L;
    }

    public static long sendToTargetRepeatedOptimistic(@Nullable TargetAccess target, BufferedMEStorage buffer,
                                                      IActionSource source, long maxFe, int maxCalls) {
        return LOADED ? com.moakiee.ae2lt.logic.management.PowerTelemetry.record(source, target, AppFluxAccess.sendToTargetRepeatedOptimistic(target, buffer, source, maxFe, maxCalls)) : 0L;
    }

    /** Reused by a supply to distinguish a failed refill from a receiver declining FE. */
    static final class DirectSendFeedback {
        long maxAccepted;
        boolean sourceEmpty;
    }

    static long sendToTargetRepeatedOptimisticUnmeasured(@Nullable TargetAccess target, BufferedMEStorage buffer,
                                                         IActionSource source, long maxFe, int maxCalls,
                                                         long initialCallHint, DirectSendFeedback feedback) {
        feedback.maxAccepted = 0L;
        feedback.sourceEmpty = false;
        return LOADED ? AppFluxAccess.sendToTargetRepeatedOptimistic(
                target, buffer, source, maxFe, maxCalls, initialCallHint, feedback) : 0L;
    }

    public static void setCapabilityInvalidationListener(@Nullable Object cache, @Nullable Runnable listener) {
        if (LOADED) AppFluxAccess.setCapabilityInvalidationListener(cache, listener);
    }

    public static boolean hasEnergyCapability(ServerLevel level, BlockPos pos,
                                              Direction face) {
        var blockEntity = level.getBlockEntity(pos);
        return blockEntity != null && blockEntity.getCapability(ForgeCapabilities.ENERGY, face).isPresent();
    }
}

