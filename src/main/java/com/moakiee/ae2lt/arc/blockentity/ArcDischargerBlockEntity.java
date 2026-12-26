package com.moakiee.ae2lt.arc.blockentity;

import appeng.api.config.Actionable;
import appeng.api.networking.GridFlags;
import appeng.api.networking.GridHelper;
import appeng.api.networking.IGridNode;
import appeng.api.networking.IGridNodeListener;
import appeng.api.networking.IManagedGridNode;
import appeng.api.networking.security.IActionHost;
import appeng.api.networking.security.IActionSource;
import appeng.api.storage.MEStorage;
import appeng.api.util.AECableType;
import com.moakiee.ae2lt.api.AE2LTCapabilities;
import com.moakiee.ae2lt.api.lightning.ILightningEnergyHandler;
import com.moakiee.ae2lt.api.lightning.LightningTier;
import com.moakiee.ae2lt.me.GridLightningEnergyHandler;
import net.minecraftforge.common.capabilities.Capability;
import net.minecraftforge.common.capabilities.ForgeCapabilities;
import net.minecraftforge.common.util.LazyOptional;
import com.moakiee.ae2lt.arc.ArcProcessingConfig;
import com.moakiee.ae2lt.arc.ArcRegistration;
import com.moakiee.ae2lt.arc.engine.ArcConstants;
import com.moakiee.ae2lt.arc.engine.ArcHit;
import com.moakiee.ae2lt.arc.engine.ArcRouteSelector;
import com.moakiee.ae2lt.arc.world.ArcTopologyHooks;
import com.moakiee.ae2lt.logic.energy.AppFluxHelper;
import com.moakiee.ae2lt.me.key.LightningKey;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.energy.IEnergyStorage;
import org.jetbrains.annotations.Nullable;

import java.util.UUID;

/**
 * High-voltage Arc Discharger block entity.
 * Acts as a unique circuit identity (keyed by BlockPos) for World Arc Processing.
 * Each recharge point requires both FE and prepaid EHV lightning credit.
 */
public class ArcDischargerBlockEntity extends BlockEntity
        implements IActionHost, appeng.api.networking.IInWorldGridNodeHost, MenuProvider {

    public enum RedstoneMode implements StringRepresentable {
        HIGH("high"),
        LOW("low"),
        ALWAYS("always"),
        SINGLE_PULSE("single_pulse");

        public static final RedstoneMode[] VALUES = values();
        private final String serializedName;

        RedstoneMode(String serializedName) {
            this.serializedName = serializedName;
        }

        @Override
        public String getSerializedName() {
            return serializedName;
        }

        public RedstoneMode next() {
            return VALUES[(ordinal() + 1) % VALUES.length];
        }
    }

    private static final int MAX_FE_BUFFER = 1_000_000;

    private final IManagedGridNode mainNode;
    private final IActionSource actionSource = IActionSource.ofMachine(this);
    private final IEnergyStorage feStorage = new IEnergyStorage() {
        @Override
        public int receiveEnergy(int toReceive, boolean simulate) {
            if (toReceive <= 0) return 0;
            int space = MAX_FE_BUFFER - feBuffer;
            int accepted = Math.min(space, toReceive);
            if (!simulate && accepted > 0) {
                feBuffer += accepted;
                setChanged();
            }
            return accepted;
        }

        @Override
        public int extractEnergy(int toExtract, boolean simulate) {
            return 0;
        }

        @Override
        public int getEnergyStored() {
            return feBuffer;
        }

        @Override
        public int getMaxEnergyStored() {
            return MAX_FE_BUFFER;
        }

        @Override
        public boolean canExtract() {
            return false;
        }

        @Override
        public boolean canReceive() {
            return true;
        }
    };

    private int energy;
    private int maxEnergy;
    private int chargeRate;
    private int maxPower;
    private @Nullable UUID placedBy;
    private RedstoneMode redstoneMode = RedstoneMode.HIGH;

    // Runtime discharge & pulse state (persisted across save/reload)
    private boolean arcActive;
    private long ignitionArcTick = -1L;
    private int pulseRemainingTicks;
    private boolean lastRedstoneHigh;
    private int feBuffer;
    private int lightningCredit;
    private int lastRecharge;
    private boolean meOnline;
    private boolean missingFe;
    private boolean missingLightning;

    // Diagnostic telemetry from latest settled arc tick
    private ArcRouteSelector.CircuitStatus lastStatus = ArcRouteSelector.CircuitStatus.REDSTONE_OFF;
    private int lastMatrixCount;
    private boolean lastShorted;
    private boolean lastPartialUnloaded;
    private int lastTickCost;
    private int lastFiredCount;
    private int lastAge = -1;
    private int lastDetailRequired;
    private int lastDetailLimit;

    public ArcDischargerBlockEntity(BlockPos pos, BlockState state) {
        super(ArcRegistration.ARC_DISCHARGER_BE.get(), pos, state);
        this.maxEnergy = ArcProcessingConfig.dischargerDefaultMaxEnergy();
        this.chargeRate = ArcProcessingConfig.dischargerDefaultChargeRate();
        this.maxPower = ArcProcessingConfig.dischargerDefaultMaxPower();
        this.mainNode = GridHelper.createManagedNode(this, new IGridNodeListener<ArcDischargerBlockEntity>() {
            @Override
            public void onSaveChanges(ArcDischargerBlockEntity nodeOwner, IGridNode node) {
                nodeOwner.setChanged();
            }

            @Override
            public void onStateChanged(ArcDischargerBlockEntity nodeOwner, IGridNode node, State state) {
                nodeOwner.setChanged();
            }
        });
        this.mainNode.setInWorldNode(true);
        this.mainNode.setFlags(GridFlags.REQUIRE_CHANNEL);
        this.mainNode.setIdlePowerUsage(1.0D);
        this.mainNode.setVisualRepresentation(ArcRegistration.ARC_DISCHARGER.get());
    }

    @Override
    public void onLoad() {
        super.onLoad();
        if (level != null && !level.isClientSide) {
            mainNode.create(level, worldPosition);
            lastRedstoneHigh = level.hasNeighborSignal(worldPosition);
            ArcTopologyHooks.notifyDischargerLoaded(level, worldPosition);
        }
    }

    @Override
    public void setRemoved() {
        super.setRemoved();
        mainNode.destroy();
        if (level != null && !level.isClientSide) {
            ArcTopologyHooks.notifyDischargerUnloaded(level, worldPosition);
        }
    }

    @Override
    public void onChunkUnloaded() {
        super.onChunkUnloaded();
        mainNode.destroy();
        if (level != null && !level.isClientSide) {
            ArcTopologyHooks.notifyDischargerUnloaded(level, worldPosition);
        }
    }

    @Override
    public @Nullable IGridNode getGridNode(Direction dir) {
        return mainNode.getNode();
    }

    @Override
    public AECableType getCableConnectionType(Direction dir) {
        return AECableType.SMART;
    }

    @Override
    public @Nullable IGridNode getActionableNode() {
        return mainNode.getNode();
    }

    public IEnergyStorage getEnergyStorage() {
        return feStorage;
    }

    public void setPlacedBy(UUID player) {
        placedBy = player;
        setChanged();
    }

    public @Nullable UUID getPlacedBy() {
        return placedBy;
    }

    public void onNeighborRedstoneChanged(boolean nowPowered) {
        if (nowPowered != lastRedstoneHigh && redstoneMode != RedstoneMode.ALWAYS
                && (redstoneMode != RedstoneMode.SINGLE_PULSE || nowPowered)) {
            ArcTopologyHooks.notifyDischargerControlChanged(level, worldPosition);
        }
        if (redstoneMode == RedstoneMode.SINGLE_PULSE && nowPowered && !lastRedstoneHigh) {
            // Rising edge latches a complete 5-arc-tick cycle: 1 ignition tick + 4 surge ticks
            pulseRemainingTicks = ArcConstants.PULSE_TOTAL_TICKS;
            setChanged();
            syncToClient();
        }
        lastRedstoneHigh = nowPowered;
    }

    /**
     * Evaluates whether this discharger should fire on the current arc tick.
     * Consumes 1 tick from pulseRemainingTicks if in SINGLE_PULSE mode.
     */
    public boolean consumeRedstoneEnableForArcTick(boolean currentlyPowered) {
        return switch (redstoneMode) {
            case ALWAYS -> true;
            case HIGH -> currentlyPowered;
            case LOW -> !currentlyPowered;
            case SINGLE_PULSE -> {
                if (pulseRemainingTicks > 0) {
                    pulseRemainingTicks--;
                    setChanged();
                    yield true;
                }
                yield false;
            }
        };
    }

    /** Recharge after discharge. Only whole points debit both local balances. */
    public void rechargeOneArcTick(int matrixCount) {
        lastMatrixCount = matrixCount;
        int capacity = getEffectiveMaxEnergy(matrixCount);
        energy = Math.min(energy, capacity);
        int demand = Math.min(chargeRate, capacity - energy);
        IGridNode node = mainNode.getNode();
        meOnline = node != null && node.isActive();
        lastRecharge = 0;
        missingFe = false;
        missingLightning = false;
        if (demand <= 0) return;

        MEStorage inventory = meOnline ? node.getGrid().getStorageService().getInventory() : null;
        int price = ArcProcessingConfig.fePerArcEnergy();
        int pointsPerUnit = ArcProcessingConfig.arcEnergyPerEhvLightning();
        var lightning = LightningKey.of(LightningTier.EXTREME_HIGH_VOLTAGE);
        var fe = AppFluxHelper.isAvailable() ? AppFluxHelper.FE_KEY : null;

        // Simulate both resources before drawing either. Bound FE by this beat and buffer space.
        int availableFe = feBuffer;
        int availableCredit = lightningCredit;
        if (inventory != null) {
            int gap = (int) Math.min(MAX_FE_BUFFER, (long) demand * price) - feBuffer;
            if (gap > 0 && fe != null) {
                availableFe += (int) inventory.extract(fe, gap, Actionable.SIMULATE, actionSource);
            }
            if (demand > lightningCredit) {
                int units = ((demand - lightningCredit) + (pointsPerUnit) - 1) / (pointsPerUnit);
                availableCredit += (int) inventory.extract(lightning, units, Actionable.SIMULATE, actionSource) * pointsPerUnit;
            }
        }

        int target = Math.min(demand, Math.min(availableFe / price, availableCredit));
        missingFe = availableFe / price < demand;
        missingLightning = availableCredit < demand;
        if (target == 0) return;

        // A competing machine can invalidate either estimate. Keep partial receipts in the buffers.
        if (inventory != null && fe != null && target * price > feBuffer) {
            feBuffer += (int) inventory.extract(fe, target * price - feBuffer, Actionable.MODULATE, actionSource);
        }
        int affordable = Math.min(target, feBuffer / price);
        missingFe |= affordable < target;
        if (inventory != null && affordable > lightningCredit) {
            int units = ((affordable - lightningCredit) + (pointsPerUnit) - 1) / (pointsPerUnit);
            lightningCredit += (int) inventory.extract(lightning, units, Actionable.MODULATE, actionSource) * pointsPerUnit;
        }
        lastRecharge = Math.min(affordable, lightningCredit);
        missingLightning |= lastRecharge < affordable;
        feBuffer -= lastRecharge * price;
        lightningCredit -= lastRecharge;
        energy += lastRecharge;
        setChanged();
    }

    public int getLightningCredit() {
        return lightningCredit;
    }

    public int getLastRecharge() {
        return lastRecharge;
    }

    public boolean isMeOnline() {
        return meOnline;
    }

    public boolean isMissingFe() {
        return missingFe;
    }

    public boolean isMissingLightning() {
        return missingLightning;
    }

    public void applyTickSettlement(
            ArcRouteSelector.SelectionResult sel,
            int matrixCount,
            boolean shorted,
            boolean partialUnloaded
    ) {
        int cap = getEffectiveMaxEnergy(matrixCount);
        if (energy > cap) {
            energy = cap;
        }
        if (sel.status() == ArcRouteSelector.CircuitStatus.FIRING) {
            energy = Math.max(0, energy - sel.totalCost());
        }
        this.arcActive = sel.nextActive();
        this.ignitionArcTick = sel.nextIgnitionTick();
        this.lastStatus = sel.status();
        this.lastMatrixCount = matrixCount;
        this.lastShorted = shorted;
        this.lastPartialUnloaded = partialUnloaded;
        this.lastTickCost = sel.totalCost();
        this.lastFiredCount = sel.firedPaths().size();
        this.lastAge = sel.age();
        this.lastDetailRequired = sel.detailRequired();
        this.lastDetailLimit = sel.detailLimit();
        setChanged();
    }

    public void syncToClient() {
        if (level != null && !level.isClientSide) {
            BlockState state = getBlockState();
            level.sendBlockUpdated(worldPosition, state, state, Block.UPDATE_CLIENTS);
        }
    }

    // --- Accessors & configuration setters ---

    public int getEnergy() {
        return energy;
    }

    public void setEnergy(int energy) {
        this.energy = Math.max(0, Math.min(getEffectiveMaxEnergy(), energy));
        setChanged();
        syncToClient();
    }

    public int getBaseMaxEnergy() {
        return maxEnergy;
    }

    public int getEffectiveMaxEnergy() {
        return getEffectiveMaxEnergy(lastMatrixCount);
    }

    public int getEffectiveMaxEnergy(int matrixCount) {
        return maxEnergy + matrixCount * ArcConstants.MATRIX_BONUS_ENERGY;
    }

    public int getChargeRate() {
        return chargeRate;
    }

    public int getBaseMaxPower() {
        return maxPower;
    }

    public int getEffectiveMaxPower() {
        return getEffectiveMaxPower(lastMatrixCount);
    }

    public int getEffectiveMaxPower(int matrixCount) {
        return maxPower + matrixCount * ArcConstants.MATRIX_BONUS_POWER;
    }

    public RedstoneMode getRedstoneMode() {
        return redstoneMode;
    }

    public void setRedstoneMode(RedstoneMode mode) {
        if (mode != null && this.redstoneMode != mode) {
            ArcTopologyHooks.notifyDischargerControlChanged(level, worldPosition);
            this.redstoneMode = mode;
            if (mode != RedstoneMode.SINGLE_PULSE) {
                this.pulseRemainingTicks = 0;
            }
            setChanged();
            syncToClient();
        }
    }

    public void configureLimits(int maxEnergy, int chargeRate, int maxPower) {
        this.maxEnergy = Math.max(8, Math.min(4096, maxEnergy));
        this.chargeRate = Math.max(0, Math.min(512, chargeRate));
        this.maxPower = Math.max(4, Math.min(1024, maxPower));
        this.energy = Math.min(this.energy, getEffectiveMaxEnergy());
        setChanged();
        syncToClient();
    }

    public boolean isArcActive() {
        return arcActive;
    }

    public long getIgnitionArcTick() {
        return ignitionArcTick;
    }

    public boolean isInSurge() {
        return arcActive && ArcHit.isSurgeAge(lastAge);
    }

    public int getLastAge() {
        return lastAge;
    }

    public int getPulseRemainingTicks() {
        return pulseRemainingTicks;
    }

    public ArcRouteSelector.CircuitStatus getLastStatus() {
        return lastStatus;
    }

    public int getLastMatrixCount() {
        return lastMatrixCount;
    }

    public boolean isLastShorted() {
        return lastShorted;
    }

    public boolean isLastPartialUnloaded() {
        return lastPartialUnloaded;
    }

    public int getLastTickCost() {
        return lastTickCost;
    }

    public int getLastFiredCount() {
        return lastFiredCount;
    }

    public int getLastDetailRequired() {
        return lastDetailRequired;
    }

    public int getLastDetailLimit() {
        return lastDetailLimit;
    }

    public int getFeBuffer() {
        return feBuffer;
    }

    // --- Serialization ---

    @Override
    protected void saveAdditional(CompoundTag tag) {
        super.saveAdditional(tag);
        mainNode.saveToNBT(tag);
        if (placedBy != null) tag.putUUID("PlacedBy", placedBy);
        tag.putInt("Energy", energy);
        tag.putInt("MaxEnergy", maxEnergy);
        tag.putInt("ChargeRate", chargeRate);
        tag.putInt("MaxPower", maxPower);
        tag.putString("RedstoneMode", redstoneMode.getSerializedName());
        tag.putBoolean("ArcActive", arcActive);
        tag.putLong("IgnitionArcTick", ignitionArcTick);
        tag.putInt("PulseRemaining", pulseRemainingTicks);
        tag.putBoolean("LastRedstoneHigh", lastRedstoneHigh);
        tag.putInt("FeBuffer", feBuffer);
        tag.putInt("LightningCredit", lightningCredit);
        tag.putInt("LastRecharge", lastRecharge);
        tag.putBoolean("MeOnline", meOnline);
        tag.putBoolean("MissingFe", missingFe);
        tag.putBoolean("MissingLightning", missingLightning);
        tag.putString("LastStatus", lastStatus.name());
        tag.putInt("LastMatrixCount", lastMatrixCount);
        tag.putBoolean("LastShorted", lastShorted);
        tag.putBoolean("LastPartialUnloaded", lastPartialUnloaded);
        tag.putInt("LastTickCost", lastTickCost);
        tag.putInt("LastFiredCount", lastFiredCount);
        tag.putInt("LastAge", lastAge);
        tag.putInt("LastDetailRequired", lastDetailRequired);
        tag.putInt("LastDetailLimit", lastDetailLimit);
    }

    @Override
    public void load(CompoundTag tag) {
        super.load(tag);
        mainNode.loadFromNBT(tag);
        placedBy = tag.hasUUID("PlacedBy") ? tag.getUUID("PlacedBy") : null;
        maxEnergy = tag.contains("MaxEnergy") ? Math.max(8, tag.getInt("MaxEnergy")) : ArcProcessingConfig.dischargerDefaultMaxEnergy();
        chargeRate = tag.contains("ChargeRate") ? Math.max(0, tag.getInt("ChargeRate")) : ArcProcessingConfig.dischargerDefaultChargeRate();
        maxPower = tag.contains("MaxPower") ? Math.max(4, tag.getInt("MaxPower")) : ArcProcessingConfig.dischargerDefaultMaxPower();
        lastMatrixCount = Math.max(0, tag.getInt("LastMatrixCount"));
        energy = Math.max(0, Math.min(getEffectiveMaxEnergy(), tag.getInt("Energy")));
        String modeStr = tag.getString("RedstoneMode");
        redstoneMode = RedstoneMode.HIGH;
        for (RedstoneMode m : RedstoneMode.VALUES) {
            if (m.getSerializedName().equals(modeStr)) {
                redstoneMode = m;
                break;
            }
        }
        arcActive = tag.getBoolean("ArcActive");
        ignitionArcTick = tag.contains("IgnitionArcTick") ? tag.getLong("IgnitionArcTick") : -1L;
        pulseRemainingTicks = Math.max(0, tag.getInt("PulseRemaining"));
        lastRedstoneHigh = tag.getBoolean("LastRedstoneHigh");
        feBuffer = Math.max(0, Math.min(MAX_FE_BUFFER, tag.getInt("FeBuffer")));
        lightningCredit = Math.max(0, tag.getInt("LightningCredit"));
        lastRecharge = tag.getInt("LastRecharge");
        meOnline = tag.getBoolean("MeOnline");
        missingFe = tag.getBoolean("MissingFe");
        missingLightning = tag.getBoolean("MissingLightning");
        try {
            if (tag.contains("LastStatus")) {
                lastStatus = ArcRouteSelector.CircuitStatus.valueOf(tag.getString("LastStatus"));
            }
        } catch (IllegalArgumentException ignored) {
            lastStatus = ArcRouteSelector.CircuitStatus.REDSTONE_OFF;
        }
        lastShorted = tag.getBoolean("LastShorted");
        lastPartialUnloaded = tag.getBoolean("LastPartialUnloaded");
        lastTickCost = tag.getInt("LastTickCost");
        lastFiredCount = tag.getInt("LastFiredCount");
        lastAge = tag.contains("LastAge") ? tag.getInt("LastAge") : -1;
        lastDetailRequired = tag.getInt("LastDetailRequired");
        lastDetailLimit = tag.getInt("LastDetailLimit");
    }

    @Override
    public CompoundTag getUpdateTag() {
        return saveWithoutMetadata();
    }

    @Override
    public @Nullable Packet<ClientGamePacketListener> getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }

    // --- MenuProvider ---

    @Override
    public Component getDisplayName() {
        return Component.translatable("block.ae2lt.arc_discharger");
    }

    @Override
    public @Nullable AbstractContainerMenu createMenu(int containerId, Inventory playerInventory, Player player) {
        return ArcRegistration.createDischargerMenu(containerId, playerInventory, this);
    }

    private LazyOptional<IEnergyStorage> energyCap = LazyOptional.of(() -> feStorage);
    private LazyOptional<appeng.api.networking.IInWorldGridNodeHost> gridNodeCap = LazyOptional.of(() -> this);
    private LazyOptional<ILightningEnergyHandler> lightningCap = LazyOptional.of(() -> new GridLightningEnergyHandler(this));

    @Override
    public <T> LazyOptional<T> getCapability(Capability<T> cap, @Nullable Direction side) {
        if (cap == ForgeCapabilities.ENERGY) {
            return energyCap.cast();
        }
        if (cap == appeng.capabilities.Capabilities.IN_WORLD_GRID_NODE_HOST) {
            return gridNodeCap.cast();
        }
        if (cap == AE2LTCapabilities.LIGHTNING_ENERGY_BLOCK) {
            return lightningCap.cast();
        }
        return super.getCapability(cap, side);
    }

    @Override
    public void invalidateCaps() {
        super.invalidateCaps();
        energyCap.invalidate();
        gridNodeCap.invalidate();
        lightningCap.invalidate();
    }

    @Override
    public void reviveCaps() {
        super.reviveCaps();
        energyCap = LazyOptional.of(() -> feStorage);
        gridNodeCap = LazyOptional.of(() -> this);
        lightningCap = LazyOptional.of(() -> new GridLightningEnergyHandler(this));
    }
}
