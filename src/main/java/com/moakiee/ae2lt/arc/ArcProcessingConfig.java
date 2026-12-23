package com.moakiee.ae2lt.arc;

import com.moakiee.ae2lt.arc.engine.ArcConstants;
import net.neoforged.neoforge.common.ModConfigSpec;

/**
 * Common/server configuration for World Arc Processing (v4).
 */
public final class ArcProcessingConfig {
    private static ModConfigSpec.IntValue arcTickInterval;
    private static ModConfigSpec.IntValue maxNetworkNodes;
    private static ModConfigSpec.IntValue dischargerDefaultMaxEnergy;
    private static ModConfigSpec.IntValue dischargerDefaultChargeRate;
    private static ModConfigSpec.IntValue dischargerDefaultMaxPower;
    private static ModConfigSpec.IntValue fePerArcEnergy;
    private static ModConfigSpec.IntValue hvLightningPerArcEnergy;
    private static ModConfigSpec.IntValue lightningStrikeRechargeAmount;
    private static ModConfigSpec.BooleanValue allowBaseElectrostaticRecharge;
    private static ModConfigSpec.BooleanValue enableArcEntityDamage;
    private static ModConfigSpec.DoubleValue arcEntityDamageAmount;
    private static ModConfigSpec.IntValue visualSyncRangeBlocks;

    private ArcProcessingConfig() {
    }

    public static void define(ModConfigSpec.Builder builder) {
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
                .comment("Forge Energy (FE) consumed per 1 unit of arc energy when recharging via FE.")
                .defineInRange("fePerArcEnergy", 1000, 0, 1_000_000);
        hvLightningPerArcEnergy = builder
                .comment("High-Voltage Lightning units extracted from AE2 grid per 1 unit of arc energy when available.")
                .defineInRange("hvLightningPerArcEnergy", 1, 0, 1024);
        lightningStrikeRechargeAmount = builder
                .comment("Arc energy restored directly to nearby dischargers when struck by world lightning.")
                .defineInRange("lightningStrikeRechargeAmount", 80, 0, 4096);
        allowBaseElectrostaticRecharge = builder
                .comment("When true, dischargers recharge at their base rate even without external FE/ME supply (preferring ME lightning and FE when present).")
                .define("allowBaseElectrostaticRecharge", true);
        enableArcEntityDamage = builder
                .comment("Whether living entities inside active arc beam cells take shock damage (item entities are never harmed).")
                .define("enableArcEntityDamage", true);
        arcEntityDamageAmount = builder
                .comment("Shock damage dealt per arc tick to unprotected living entities standing inside an active arc.")
                .defineInRange("arcEntityDamageAmount", 2.0D, 0.0D, 100.0D);
        visualSyncRangeBlocks = builder
                .comment("Range in blocks within which players receive active arc polyline visual packets.")
                .defineInRange("visualSyncRangeBlocks", 64, 16, 256);
        builder.pop();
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

    public static int hvLightningPerArcEnergy() {
        return hvLightningPerArcEnergy != null ? hvLightningPerArcEnergy.get() : 1;
    }

    public static int lightningStrikeRechargeAmount() {
        return lightningStrikeRechargeAmount != null ? lightningStrikeRechargeAmount.get() : 80;
    }

    public static boolean allowBaseElectrostaticRecharge() {
        return allowBaseElectrostaticRecharge == null || allowBaseElectrostaticRecharge.get();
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
