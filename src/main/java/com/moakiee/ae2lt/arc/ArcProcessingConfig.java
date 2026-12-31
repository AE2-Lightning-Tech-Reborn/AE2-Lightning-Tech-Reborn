package com.moakiee.ae2lt.arc;

import com.moakiee.ae2lt.arc.engine.ArcConstants;
import com.moakiee.ae2lt.arc.engine.ArcFactoryPlanner;
import net.minecraftforge.common.ForgeConfigSpec;

/**
 * Common/server configuration for World Arc Processing (v4).
 */
public final class ArcProcessingConfig {
    private static ForgeConfigSpec.IntValue arcTickInterval;
    private static ForgeConfigSpec.IntValue maxNetworkNodes;
    private static ForgeConfigSpec.IntValue dischargerDefaultMaxEnergy;
    private static ForgeConfigSpec.IntValue dischargerDefaultChargeRate;
    private static ForgeConfigSpec.IntValue dischargerDefaultMaxPower;
    private static ForgeConfigSpec.IntValue fePerArcEnergy;
    private static ForgeConfigSpec.IntValue arcEnergyPerEhvLightning;
    private static ForgeConfigSpec.BooleanValue enableArcEntityDamage;
    private static ForgeConfigSpec.DoubleValue arcEntityDamageAmount;
    private static ForgeConfigSpec.IntValue visualSyncRangeBlocks;
    private static ForgeConfigSpec.IntValue maxFactoryOrders;
    private static ForgeConfigSpec.IntValue maxFactoryRecords;
    private static ForgeConfigSpec.IntValue maxFactoryTransitions;
    private static ForgeConfigSpec.IntValue maxFactoryTrials;

    private ArcProcessingConfig() {
    }

    public static void define(ForgeConfigSpec.Builder builder) {
        builder.push("arcProcessing");
        arcTickInterval = builder
                .comment("Game ticks per global Arc Tick. Must be even and >= 4. Default 10 gt (0.5s = 5 redstone ticks).")
                .defineInRange("arcTickInterval", ArcConstants.DEFAULT_ARC_TICK_INTERVAL, ArcConstants.MIN_ARC_TICK_INTERVAL, 200);
        maxNetworkNodes = builder
                .comment("Maximum conductive nodes scanned in a single discharger network BFS.")
                .defineInRange("maxNetworkNodes", ArcConstants.DEFAULT_MAX_NETWORK_NODES, 32, 4096);
        dischargerDefaultMaxEnergy = builder
                .comment("Default base energy capacity of an Arc Discharger.")
                .defineInRange("dischargerDefaultMaxEnergy", 80, 16, 4096);
        dischargerDefaultChargeRate = builder
                .comment("Default energy recharged per Arc Tick by an Arc Discharger.")
                .defineInRange("dischargerDefaultChargeRate", 12, 1, 512);
        dischargerDefaultMaxPower = builder
                .comment("Default base peak power per Arc Tick of an Arc Discharger.")
                .defineInRange("dischargerDefaultMaxPower", 24, 4, 1024);
        fePerArcEnergy = builder
                .comment("FE consumed per point of arc energy restored.")
                .defineInRange("fePerArcEnergy", 1000, 1, 1_000_000);
        arcEnergyPerEhvLightning = builder
                .comment("Recharge points supplied by one unit of Extreme High-Voltage Lightning, in addition to FE.")
                .defineInRange("arcEnergyPerEhvLightning", 12, 1, 1024);
        enableArcEntityDamage = builder
                .comment("Whether living entities inside active arc beam cells take shock damage (item entities are never harmed).")
                .define("enableArcEntityDamage", true);
        arcEntityDamageAmount = builder
                .comment("Shock damage dealt per arc tick to unprotected living entities standing inside an active arc.")
                .defineInRange("arcEntityDamageAmount", 2.0D, 0.0D, 100.0D);
        visualSyncRangeBlocks = builder
                .comment("Range in blocks within which players receive active arc polyline visual packets.")
                .defineInRange("visualSyncRangeBlocks", 64, 16, 256);
        builder.push("automaticFactory");
        maxFactoryOrders = builder.defineInRange("ordersPerRecipe", 32, 1, 1024);
        maxFactoryRecords = builder.defineInRange("recordsPerState", 32, 1, 1024);
        maxFactoryTransitions = builder.defineInRange("transitionAttempts", 16384, 1, 1000000);
        maxFactoryTrials = builder.defineInRange("trialSteps", 65536, 1, 10000000);
        builder.pop();
        builder.pop();
    }

    public static ArcFactoryPlanner.Limits factoryLimits() {
        if (maxFactoryOrders == null) return ArcFactoryPlanner.Limits.DEFAULT;
        return new ArcFactoryPlanner.Limits(maxFactoryOrders.get(), maxFactoryRecords.get(),
                maxFactoryTransitions.get(), maxFactoryTrials.get());
    }

    /** Enforces the hard spec invariant: even integer >= 4 gt. */
    public static int arcTickInterval() {
        int raw = arcTickInterval != null ? arcTickInterval.get() : ArcConstants.DEFAULT_ARC_TICK_INTERVAL;
        int clamped = Math.max(ArcConstants.MIN_ARC_TICK_INTERVAL, raw);
        return (clamped & 1) == 0 ? clamped : clamped + 1;
    }

    public static int maxNetworkNodes() {
        return maxNetworkNodes != null ? maxNetworkNodes.get() : ArcConstants.DEFAULT_MAX_NETWORK_NODES;
    }

    public static int dischargerDefaultMaxEnergy() {
        return dischargerDefaultMaxEnergy != null ? dischargerDefaultMaxEnergy.get() : 80;
    }

    public static int dischargerDefaultChargeRate() {
        return dischargerDefaultChargeRate != null ? dischargerDefaultChargeRate.get() : 12;
    }

    public static int dischargerDefaultMaxPower() {
        return dischargerDefaultMaxPower != null ? dischargerDefaultMaxPower.get() : 24;
    }

    public static int fePerArcEnergy() {
        return fePerArcEnergy != null ? fePerArcEnergy.get() : 1000;
    }

    public static int arcEnergyPerEhvLightning() {
        return arcEnergyPerEhvLightning != null ? arcEnergyPerEhvLightning.get() : 12;
    }

    public static boolean enableArcEntityDamage() {
        return enableArcEntityDamage == null || enableArcEntityDamage.get();
    }

    public static float arcEntityDamageAmount() {
        return arcEntityDamageAmount != null ? arcEntityDamageAmount.get().floatValue() : 2.0F;
    }

    public static int visualSyncRangeBlocks() {
        return visualSyncRangeBlocks != null ? visualSyncRangeBlocks.get() : 64;
    }
}
