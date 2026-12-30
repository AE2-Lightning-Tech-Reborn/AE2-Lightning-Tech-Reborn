package com.moakiee.ae2lt.machine.largeoverload;

import java.util.Comparator;
import java.util.List;
import java.util.UUID;

import com.moakiee.ae2lt.logic.multiblock.MultiblockAutoBuildSupport;
import com.moakiee.ae2lt.logic.multiblock.MultiblockAutoBuilder;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;

/**
 * Places factory frames and casings into air through the shared {@link MultiblockAutoBuilder},
 * bounded by {@link LargeFactoryWorkBudget}.
 */
public final class LargeFactoryBuilder {
    private static final List<MultiblockAutoBuilder.Step<LargeFactoryComponent>> STEPS = buildSteps();

    private final MultiblockAutoBuilder<LargeFactoryComponent> autoBuilder =
            new MultiblockAutoBuilder<>(MultiblockAutoBuilder.Policy.BATCH_BEST_EFFORT);
    @Nullable
    private UUID pendingPlayer;

    public void start(ServerPlayer player) {
        autoBuilder.clear();
        pendingPlayer = player.getUUID();
    }

    public void clear() {
        pendingPlayer = null;
        autoBuilder.clear();
    }

    public boolean active() {
        return pendingPlayer != null || autoBuilder.active();
    }

    public void tick(LargeFactoryControllerBlockEntity controller) {
        if (!(controller.getLevel() instanceof ServerLevel level)) {
            return;
        }
        var host = hostFor(controller);
        if (pendingPlayer != null) {
            var actor = level.getServer().getPlayerList().getPlayer(pendingPlayer);
            pendingPlayer = null;
            if (actor == null) {
                return;
            }
            autoBuilder.start(level, actor, controller.facing(), STEPS, host);
        }
        autoBuilder.tick(level, host);
    }

    private static MultiblockAutoBuilder.Host<LargeFactoryComponent> hostFor(
            LargeFactoryControllerBlockEntity controller) {
        return new MultiblockAutoBuilder.Host<>() {
            @Override
            public BlockPos anchorPos() {
                return controller.getBlockPos();
            }

            @Override
            public BlockPos worldPos(BlockPos localPos, Direction facing) {
                return LargeFactoryStructure.worldPosition(controller.getBlockPos(), localPos, facing);
            }

            @Override
            public boolean isSatisfied(Level level, BlockPos worldPos, LargeFactoryComponent target) {
                return !level.getBlockState(worldPos).isAir();
            }

            @Override
            public MultiblockAutoBuilder.ResolvedPlacement resolvePlacement(
                    ServerPlayer player, BlockPos worldPos, Direction facing, LargeFactoryComponent target) {
                return MultiblockAutoBuilder.ResolvedPlacement.of(
                        LargeFactoryRegistration.block(target).defaultBlockState());
            }

            @Override
            public boolean takeWorkBudget() {
                return LargeFactoryWorkBudget.take(controller, LargeFactoryWorkBudget.Work.BUILD);
            }

            @Override
            public void onFinished(ServerPlayer player, int placedBlocks) {
                controller.requestScan();
            }
        };
    }

    private static List<MultiblockAutoBuilder.Step<LargeFactoryComponent>> buildSteps() {
        return LargeFactoryStructure.cells().stream()
                .map(cell -> {
                    var component = switch (cell.role()) {
                        case FRAME -> LargeFactoryComponent.FRAME;
                        case CASING, HATCH -> LargeFactoryComponent.CASING;
                        default -> null;
                    };
                    return component == null
                            ? null
                            : new MultiblockAutoBuilder.Step<>(cell.localPosition(), component);
                })
                .filter(step -> step != null)
                .sorted(Comparator.comparing(
                        MultiblockAutoBuilder.Step::localPos,
                        MultiblockAutoBuildSupport.buildOrder(LargeFactoryStructure.CONTROLLER)))
                .toList();
    }

    public static int[] missing(LargeFactoryControllerBlockEntity controller) {
        int[] counts = new int[2];
        var level = controller.getLevel();
        for (var cell : LargeFactoryStructure.cells()) {
            var pos = LargeFactoryStructure.worldPosition(
                    controller.getBlockPos(), cell.localPosition(), controller.facing());
            if (!level.isLoaded(pos) || !level.getBlockState(pos).isAir()) {
                continue;
            }
            if (cell.role() == LargeFactoryStructure.Role.FRAME) {
                counts[0]++;
            }
            if (cell.role() == LargeFactoryStructure.Role.CASING || cell.role() == LargeFactoryStructure.Role.HATCH) {
                counts[1]++;
            }
        }
        return counts;
    }
}
