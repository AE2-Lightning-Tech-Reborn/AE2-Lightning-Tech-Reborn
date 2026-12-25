package com.moakiee.ae2lt.machine.teslacoil;

import appeng.api.networking.IGridNode;
import appeng.api.networking.ticking.IGridTickable;
import appeng.api.networking.ticking.TickRateModulation;
import appeng.api.networking.ticking.TickingRequest;

import com.moakiee.ae2lt.blockentity.TeslaCoilBlockEntity;
import com.moakiee.ae2lt.logic.energy.AppFluxHelper;
import com.moakiee.ae2lt.logic.energy.MachineRechargeController;

public final class TeslaCoilLogic implements IGridTickable {
    private final TeslaCoilBlockEntity host;
    private final MachineRechargeController rechargeController = new MachineRechargeController();

    public TeslaCoilLogic(TeslaCoilBlockEntity host) {
        this.host = host;
    }

    @Override
    public TickingRequest getTickingRequest(IGridNode node) {
        // 加载 / grid 重组瞬间, storage 等服务可能尚未稳定, 此时基于当前状态
        // (尤其依赖 grid 的查找) 推断 sleeping 容易错判, 导致机器明明可以工作
        // 却卡在 sleeping。始终以 awake 入队, 首次 tick 自行评估,
        // 无工作时通过返回 SLEEP 自动转 sleeping。
        return new TickingRequest(1, 20, false);
    }

    @Override
    public TickRateModulation tickingRequest(IGridNode node, int ticksSinceLastCall) {
        if (host.isRemoved() || host.getLevel() == null || host.isClientSide()) {
            return TickRateModulation.SLEEP;
        }

        if (!host.getRedstoneControl().isEnabled()) {
            host.setWorking(false);
            // Both block halves forward neighbor updates to wake this node.
            return TickRateModulation.SLEEP;
        }

        if (!node.isActive() || !host.flushPending()) {
            host.setWorking(false);
            return TickRateModulation.SLOWER;
        }

        var batch = host.currentBatch();
        long demand = host.hasLockedMode() ? host.getRequiredEnergyForNextTick() : batch.firstPayment();
        boolean charging = rechargeFromAppliedFlux(demand);
        var result = tickProcessing(batch, demand);
        return charging ? TickRateModulation.URGENT : result;
    }

    private TickRateModulation tickProcessing(TeslaCoilBatch batch, long demand) {
        if (!host.hasLockedMode()) {
            if (!host.hasLocalResourcesForMinimumOperation()) {
                host.setWorking(false);
                return AppFluxHelper.isAvailable()
                        && host.getEnergyStorage().getStoredEnergyLong() < host.getEnergyStorage().getCapacityLong()
                                ? TickRateModulation.SLOWER : TickRateModulation.SLEEP;
            }
            // ME stock and free space can change without a local inventory callback.
            if (!host.lockSelectedMode(batch)) {
                host.setWorking(false);
                return TickRateModulation.SLOWER;
            }
        }

        if (!host.hasLockedModeLocalPrerequisites() || host.getEnergyStorage().getStoredEnergyLong() < demand) {
            host.setWorking(false);
            return TickRateModulation.SLOWER;
        }
        host.setWorking(true);
        if (!host.isReadyToCommit()) {
            host.advanceProgress(host.getEnergyStorage().extractInternal(demand, false));
        }
        if (host.isReadyToCommit() && !host.commitLockedMode()) {
            return TickRateModulation.SLOWER;
        }
        return TickRateModulation.URGENT;
    }

    public boolean hasGridTickWork() {
        return host.pendingAmount() > 0 || host.hasLockedMode() || host.hasLocalResourcesForMinimumOperation();
    }

    public void onStateChanged() {
        host.getMainNode().ifPresent((grid, node) -> grid.getTickManager().alertDevice(node));
    }

    private boolean rechargeFromAppliedFlux(long demand) {
        if (!AppFluxHelper.isAvailable()) {
            return false;
        }

        var energy = host.getEnergyStorage();
        if (!rechargeController.shouldRecharge(energy.getStoredEnergyLong(), energy.getCapacityLong(), demand,
                Math.min(Integer.MAX_VALUE, AppFluxHelper.TRANSFER_RATE), host.getLevel().getGameTime())) {
            return false;
        }

        var grid = host.getMainNode().getGrid();
        if (grid == null) return false;
        int received = AppFluxHelper.pullPowerFromNetwork(
                grid.getStorageService().getInventory(),
                host.getEnergyStorage(),
                appeng.api.networking.security.IActionSource.ofMachine(host));
        rechargeController.afterRecharge(energy.getStoredEnergyLong(), energy.getCapacityLong());
        return received > 0 && energy.getStoredEnergyLong() < energy.getCapacityLong();
    }
}
