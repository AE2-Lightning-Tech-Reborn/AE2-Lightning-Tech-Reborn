package com.moakiee.ae2lt.logic.provider;

import java.util.ArrayList;
import java.util.List;

import org.jetbrains.annotations.Nullable;

import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;

import appeng.api.config.Actionable;
import appeng.api.networking.IManagedGridNode;
import appeng.api.networking.security.IActionSource;
import appeng.api.stacks.AEKey;
import appeng.helpers.patternprovider.PatternProviderReturnInventory;

import com.moakiee.ae2lt.blockentity.OverloadedPatternProviderBlockEntity;
import com.moakiee.ae2lt.blockentity.OverloadedPatternProviderBlockEntity.ProviderMode;
import com.moakiee.ae2lt.blockentity.OverloadedPatternProviderBlockEntity.ReturnMode;
import com.moakiee.ae2lt.blockentity.OverloadedPatternProviderBlockEntity.WirelessConnection;
import com.moakiee.ae2lt.blockentity.OverloadedPatternProviderBlockEntity.WirelessSpeedMode;
import com.moakiee.ae2lt.logic.energy.PowerCostUtil;

/** Complete normal and wireless output-return subsystem. */
final class OverloadedAutoReturnController {
    private static final int MAX_RETURN_POLLS_PER_TICK = 64;

    private final Environment environment;
    private final ProviderReturnSweep sweep = new ProviderReturnSweep();

    OverloadedAutoReturnController(Environment environment) {
        this.environment = environment;
    }

    void tick() {
        var provider = environment.provider();
        if (provider.getReturnMode() != ReturnMode.AUTO
                || !environment.gridNode().isActive()) {
            return;
        }
        var allowedOutputs = environment.outputFilter();
        if (allowedOutputs.isEmpty()) {
            return;
        }
        if (!(provider.getLevel() instanceof ServerLevel level)) {
            return;
        }

        long gameTick = level.getGameTime();
        var targets = currentTargets(level, gameTick);
        sweep.synchronize(targets, gameTick);

        for (int scans = 0; scans < MAX_RETURN_POLLS_PER_TICK; scans++) {
            var target = sweep.pollDue(gameTick);
            if (target == null) {
                break;
            }
            var targetLevel = resolveTargetLevel(level, target);
            OutputReturnResult result;
            if (targetLevel == null) {
                result = OutputReturnResult.UNAVAILABLE;
            } else if (!target.claimOutputReturnScan(gameTick)) {
                sweep.recordDispatch(target, gameTick, fast());
                continue;
            } else {
                result = target.returnOutputs(
                        targetLevel,
                        allowedOutputs,
                        environment.actionSource(),
                        outputSink,
                        provider.isMachineAdaptationEnabled());
            }
            sweep.recordScan(target, gameTick, result, fast());
        }
    }

    /**
     * Pulls completed outputs once immediately before this target receives new
     * work. This is part of AUTO mode; EJECT remains a purely passive virtual
     * output endpoint.
     */
    void beforeDispatch(ServerLevel targetLevel, ProviderTarget target) {
        if (environment.provider().getReturnMode() != ReturnMode.AUTO
                || !environment.gridNode().isActive()) {
            return;
        }

        var allowedOutputs = environment.outputFilter();
        if (allowedOutputs.isEmpty()) {
            return;
        }
        long gameTick = targetLevel.getGameTime();
        if (target.claimOutputReturnScan(gameTick)) {
            if (!sweep.initialized()) {
                sweep.synchronize(currentTargets(targetLevel, gameTick), gameTick);
            }
            var result = target.returnOutputs(
                    targetLevel,
                    allowedOutputs,
                    environment.actionSource(),
                    outputSink,
                    environment.provider().isMachineAdaptationEnabled());
            sweep.recordScan(target, gameTick, result, fast());
        }
    }

    private boolean fast() {
        var provider = environment.provider();
        return provider.getProviderMode() == ProviderMode.WIRELESS
                && provider.getWirelessSpeedMode() == WirelessSpeedMode.FAST;
    }

    void dispatched(ServerLevel level, ProviderTarget target) {
        if (environment.provider().getReturnMode() == ReturnMode.AUTO) {
            sweep.recordDispatch(target, level.getGameTime(), fast());
        }
    }

    long nextPollTick(ServerLevel providerLevel) {
        long gameTick = providerLevel.getGameTime();
        sweep.synchronize(currentTargets(providerLevel, gameTick), gameTick);
        return sweep.nextDueTick();
    }

    void clear() {
        sweep.clear();
    }

    void clearSchedule() {
        sweep.clear();
    }

    private List<? extends ProviderTarget> currentTargets(
            ServerLevel providerLevel, long gameTick) {
        if (environment.provider().getProviderMode() == ProviderMode.WIRELESS) {
            return environment.validConnections(providerLevel, gameTick);
        }
        var targets = new ArrayList<ProviderTarget>();
        for (var direction : environment.normalTargetDirections()) {
            targets.add(environment.normalTarget(providerLevel, direction));
        }
        return targets;
    }

    @Nullable
    private ServerLevel resolveTargetLevel(
            ServerLevel providerLevel, ProviderTarget target) {
        return target instanceof WirelessConnection connection
                ? environment.resolveTargetLevel(providerLevel, connection)
                : providerLevel;
    }

    private final MachineAdapter.OutputSink outputSink =
            new MachineAdapter.OutputSink() {
                @Override
                public long maxAccept(AEKey what, long available) {
                    long affordable = PowerCostUtil.maxAffordable(
                            environment.gridNode().getGrid(), what, available);
                    if (affordable <= 0L) {
                        return 0L;
                    }
                    return environment.returnInventory().insert(
                            0, what, affordable, Actionable.SIMULATE);
                }

                @Override
                public long accept(AEKey what, long amount) {
                    long inserted = environment.returnInventory().insert(
                            0, what, amount, Actionable.MODULATE);
                    if (inserted > 0L) {
                        PowerCostUtil.consume(
                                environment.gridNode().getGrid(), what, inserted);
                    }
                    return inserted;
                }

                @Override
                public void acceptOverflow(AEKey what, long amount) {
                    environment.recoverOutput(what, amount);
                }
            };

    interface Environment {
        OverloadedPatternProviderBlockEntity provider();

        IManagedGridNode gridNode();

        IActionSource actionSource();

        AllowedOutputFilter outputFilter();

        PatternProviderReturnInventory returnInventory();

        List<WirelessConnection> validConnections(
                ServerLevel providerLevel, long gameTick);

        @Nullable
        ServerLevel resolveTargetLevel(
                ServerLevel providerLevel, WirelessConnection connection);

        ProviderTarget normalTarget(
                ServerLevel level, Direction pushDirection);

        List<Direction> normalTargetDirections();

        void recoverOutput(AEKey what, long amount);
    }

}
