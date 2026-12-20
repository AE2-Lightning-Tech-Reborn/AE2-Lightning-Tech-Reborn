package com.moakiee.ae2lt.logic.energy;

import appeng.api.networking.IGridNode;
import appeng.api.networking.IGridService;
import appeng.api.networking.IGridServiceProvider;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.entity.BlockEntity;

/** Node-owned claims move on split/merge; balances are never copied into either grid. */
public final class WirelessEnergyGridService implements IGridService, IGridServiceProvider {
    private static final String CLAIM = "ae2ltEnergyClaim";
    private static final String TICK_BUDGET = "ae2ltEnergyTickBudget";
    private final Map<IGridNode, UUID> claims = Collections.synchronizedMap(new IdentityHashMap<>());
    private EnergyTickBudget budget;
    private appeng.api.networking.IGrid grid;
    private long topologyTick = Long.MIN_VALUE;
    private long topologyRevision;
    private boolean supplementing;

    @Override public void addNode(IGridNode node, CompoundTag data) {
        topologyTick = node.getLevel().getServer().getTickCount();
        topologyRevision++;
        grid = node.getGrid();
        if (data != null && data.read(TICK_BUDGET, net.minecraft.core.UUIDUtil.CODEC).isPresent()) {
            var inherited = WirelessEnergyLedger.get(node.getLevel().getServer())
                    .transferredBudget(topologyTick, data.read(TICK_BUDGET, net.minecraft.core.UUIDUtil.CODEC).orElseThrow());
            if (inherited != null) budget(topologyTick).merge(inherited);
        }
        if (data != null && data.read(CLAIM, net.minecraft.core.UUIDUtil.CODEC).isPresent()) claims.put(node, data.read(CLAIM, net.minecraft.core.UUIDUtil.CODEC).orElseThrow());
    }
    @Override public void saveNodeData(IGridNode node, CompoundTag data) {
        UUID id = claims.get(node);
        if (id != null) data.store(CLAIM, net.minecraft.core.UUIDUtil.CODEC, id);
        // Preview and worker-thread saves may export a claim, but only the server owns the ledger.
        if (!(node.getLevel() instanceof ServerLevel serverLevel)) return;
        var server = serverLevel.getServer();
        if (!server.isSameThread()) return;
        // AE2 calls saveNodeData before removing a migrating node from its old grid.
        var current = budget(server.getTickCount());
        WirelessEnergyLedger.get(server).registerBudget(current);
        data.store(TICK_BUDGET, net.minecraft.core.UUIDUtil.CODEC, current.id);
    }
    @Override public void removeNode(IGridNode node) {
        topologyTick = node.getLevel().getServer().getTickCount();
        topologyRevision++;
        claims.remove(node);
    }

    public EnergyEscrow escrow(IGridNode node) {
        return WirelessEnergyLedger.get(node.getLevel().getServer()).claim(claimId(node), node);
    }
    private UUID claimId(IGridNode node) {
        return claims.computeIfAbsent(node, ignored -> {
            if (node.getOwner() instanceof BlockEntity be) be.setChanged();
            else if (node.getOwner() instanceof appeng.parts.AEBasePart part) part.getBlockEntity().setChanged();
            return UUID.randomUUID();
        });
    }
    public AeEnergyBalance aeBalance(IGridNode node) {
        return WirelessEnergyLedger.get(node.getLevel().getServer()).aeAccount(claimId(node));
    }
    EnergyEscrow peekEscrow(IGridNode node) {
        return WirelessEnergyLedger.get(node.getLevel().getServer()).peekAccount(claims.get(node));
    }
    AeEnergyBalance peekAeBalance(IGridNode node) {
        return WirelessEnergyLedger.get(node.getLevel().getServer()).peekAeAccount(claims.get(node));
    }
    boolean beginSupplement() { if (supplementing) return false; supplementing = true; return true; }
    void endSupplement() { supplementing = false; }
    long topologyRevision() { return topologyRevision; }
    private EnergyTickBudget budget(long tick) {
        if (budget == null || budget.tick != tick) budget = new EnergyTickBudget(tick);
        return budget;
    }
    /** Conservative maintenance allowance, shared with all output and request attempts. */
    long maintenanceReserveFe() {
        if (grid == null
                || !grid.getEnergyService().isNetworkPowered()
                || !hasEnabledController()) return 0;
        double rate = appeng.api.config.PowerUnit.FE.convertTo(appeng.api.config.PowerUnit.AE, 1);
        double raw = appeng.api.config.PowerMultiplier.CONFIG.multiply(Math.max(.1, grid.getEnergyService().getIdlePowerUsage()));
        if (!(rate > 0) || !Double.isFinite(rate) || !(raw > 0) || !Double.isFinite(raw)) return Long.MAX_VALUE;
        // Normal AE, including energy shared through an overlay grid, takes priority.
        // Do not count the FE fallback itself as normal power in this read-only check.
        double normal = WirelessAeFallback.simulateNormalAe(grid, raw);
        if (!Double.isFinite(normal) || normal < 0) return Long.MAX_VALUE;
        if (normal >= raw) return 0;
        return new AeEnergyBalance("0", () -> {}).neededFe(raw - normal, rate);
    }
    private boolean hasEnabledController() {
        if (grid == null) return false;
        for (var controller : grid.getActiveMachines(com.moakiee.ae2lt.blockentity.AdvancedWirelessOverloadedControllerBlockEntity.class)) {
            if (!controller.isRemoved() && controller.isFeToAeEnabled()) return true;
        }
        return false;
    }
    long previewFallback(long tick, long request, int targetLimit, boolean maintenance) {
        var current = budget != null && budget.tick == tick ? budget : new EnergyTickBudget(tick);
        return current.previewVisits(request, targetLimit, !maintenance && hasEnabledController() ? 1 : 0);
    }
    long reserveFallback(long tick, long request, int targetLimit, boolean maintenance) {
        return budget(tick).reserveVisits(request, targetLimit, !maintenance && hasEnabledController() ? 1 : 0);
    }
    long preview(long tick, long request, long feLimit, int targetLimit) {
        if (topologyPaused(tick)) return 0;
        return previewAe(tick, request, feLimit, targetLimit, false);
    }
    long previewAe(long tick, long request, long feLimit, int targetLimit, boolean maintenance) {
        long reserved = maintenance ? 0 : maintenanceReserveFe();
        var current = budget != null && budget.tick == tick ? budget : new EnergyTickBudget(tick);
        return current.preview(request, feLimit, targetLimit, reserved, reserved > 0 ? 1 : 0);
    }
    long reserveAe(long tick, long request, long feLimit, int targetLimit, boolean maintenance) {
        long reserved = maintenance ? 0 : maintenanceReserveFe();
        return budget(tick).reserve(request, feLimit, targetLimit, reserved, reserved > 0 ? 1 : 0);
    }
    /** Shared, charged before callbacks. Multiple controllers cannot each get a full allowance. */
    boolean topologyPaused(long tick) { return tick == topologyTick; }
    public long reserve(long tick, long request, long feLimit, int targetLimit) {
        // A topology change pauses output for the remainder of this server tick.
        // This prevents split/merge from resetting a spent budget into several fresh allowances.
        if (tick == topologyTick) return 0;
        return reserveAe(tick, request, feLimit, targetLimit, false);
    }
}
