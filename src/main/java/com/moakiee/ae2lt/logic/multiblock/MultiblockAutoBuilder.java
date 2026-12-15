package com.moakiee.ae2lt.logic.multiblock;

import java.util.List;
import java.util.Objects;
import java.util.UUID;

import com.moakiee.ae2lt.logic.world.PlayerWorldActions;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;

/**
 * Shared progressive server-side auto-build session used by AE2LT multiblocks.
 *
 * <p>Handles player validation, chunk availability, placement protection via
 * {@link PlayerWorldActions#placeBlock}, survival inventory consumption, creative placement,
 * sound feedback and session lifecycle while leaving structure-specific block mapping to
 * {@link Host}.</p>
 */
public final class MultiblockAutoBuilder<T> {
    public record Step<T>(BlockPos localPos, T target) {
        public Step {
            localPos = Objects.requireNonNull(localPos, "localPos").immutable();
            Objects.requireNonNull(target, "target");
        }
    }

    public record ResolvedPlacement(
            @Nullable BlockState state,
            @Nullable Item consumedItem,
            @Nullable Component missingName) {
        public static ResolvedPlacement of(BlockState state) {
            return new ResolvedPlacement(state, state.getBlock().asItem(), null);
        }

        public static ResolvedPlacement of(BlockState state, @Nullable Item consumedItem) {
            return new ResolvedPlacement(state, consumedItem, null);
        }

        public static ResolvedPlacement missing(Component missingName) {
            return new ResolvedPlacement(null, null, missingName);
        }
    }

    public record Policy(
            int blocksPerTick,
            int intervalTicks,
            int chunkRecheckTicks,
            double maxPlayerDistanceSqr,
            boolean abortOnBlocked,
            boolean abortOnMissing,
            boolean playSound) {
        public static final Policy STEP_BY_STEP = new Policy(
                1, 1, 20, Double.POSITIVE_INFINITY, true, true, true);
        public static final Policy BATCH_BEST_EFFORT = new Policy(
                16, 0, 20, 64.0, false, false, true);

        public Policy {
            if (blocksPerTick <= 0) {
                throw new IllegalArgumentException("blocksPerTick must be positive");
            }
            if (intervalTicks < 0 || chunkRecheckTicks <= 0) {
                throw new IllegalArgumentException("Invalid tick intervals");
            }
        }
    }

    public interface Host<T> {
        BlockPos anchorPos();

        BlockPos worldPos(BlockPos localPos, Direction facing);

        boolean isSatisfied(Level level, BlockPos worldPos, T target);

        default boolean isAirForPlacement(Level level, BlockPos worldPos) {
            return level.getBlockState(worldPos).isAir();
        }

        @Nullable
        ResolvedPlacement resolvePlacement(ServerPlayer player, BlockPos worldPos, Direction facing, T target);

        default boolean takeWorkBudget() {
            return true;
        }

        default void onSessionChanged() {
        }

        default void onPlayerUnavailable() {
        }

        default void onFinished(ServerPlayer player, int placedBlocks) {
        }

        default void onBlocked(ServerPlayer player, BlockPos worldPos) {
        }

        default void onMissingItem(ServerPlayer player, Component missingName) {
        }
    }

    private final Policy policy;
    private List<Step<T>> steps = List.of();
    @Nullable
    private UUID playerId;
    private Direction facing = Direction.NORTH;
    private int index;
    private int placedBlocks;
    private long nextTick;

    public MultiblockAutoBuilder(Policy policy) {
        this.policy = Objects.requireNonNull(policy, "policy");
    }

    public boolean active() {
        return playerId != null && index < steps.size();
    }

    public void start(Level level, ServerPlayer player, Direction facing, List<Step<T>> steps, Host<T> host) {
        Objects.requireNonNull(level, "level");
        Objects.requireNonNull(player, "player");
        Objects.requireNonNull(facing, "facing");
        Objects.requireNonNull(steps, "steps");
        Objects.requireNonNull(host, "host");
        if (steps.isEmpty()) {
            clear();
            host.onSessionChanged();
            host.onFinished(player, 0);
            return;
        }
        this.steps = List.copyOf(steps);
        this.playerId = player.getUUID();
        this.facing = facing;
        this.index = 0;
        this.placedBlocks = 0;
        this.nextTick = level.getGameTime() + policy.intervalTicks();
        host.onSessionChanged();
    }

    public void clear() {
        steps = List.of();
        playerId = null;
        index = 0;
        placedBlocks = 0;
        nextTick = 0L;
    }

    public void clear(Host<T> host) {
        clear();
        host.onSessionChanged();
    }

    public void tick(Level level, Host<T> host) {
        if (!active() || !(level instanceof ServerLevel serverLevel) || level.getGameTime() < nextTick) {
            return;
        }
        var server = serverLevel.getServer();
        var player = server.getPlayerList().getPlayer(playerId);
        if (player == null
                || !player.isAlive()
                || player.isSpectator()
                || !player.getAbilities().mayBuild
                || player.level() != serverLevel
                || (Double.isFinite(policy.maxPlayerDistanceSqr())
                    && player.distanceToSqr(net.minecraft.world.phys.Vec3.atCenterOf(host.anchorPos())) > policy.maxPlayerDistanceSqr())) {
            clear(host);
            host.onPlayerUnavailable();
            return;
        }

        boolean inventoryChanged = false;
        int work = 0;
        while (index < steps.size() && work < policy.blocksPerTick()) {
            if (!host.takeWorkBudget()) {
                break;
            }
            work++;

            var step = steps.get(index);
            var pos = host.worldPos(step.localPos(), facing);
            if (!level.isLoaded(pos)) {
                if (policy.abortOnBlocked()) {
                    nextTick = level.getGameTime() + policy.chunkRecheckTicks();
                    return;
                }
                index++;
                continue;
            }
            if (host.isSatisfied(level, pos, step.target())) {
                index++;
                continue;
            }
            if (!host.isAirForPlacement(level, pos)) {
                if (policy.abortOnBlocked()) {
                    clear(host);
                    host.onBlocked(player, pos);
                    return;
                }
                index++;
                continue;
            }

            boolean creative = player.getAbilities().instabuild;
            var resolved = host.resolvePlacement(player, pos, facing, step.target());
            if (resolved == null || resolved.state() == null || resolved.state().isAir()) {
                if (resolved != null && resolved.missingName() != null) {
                    if (policy.abortOnMissing()) {
                        clear(host);
                        host.onMissingItem(player, resolved.missingName());
                        return;
                    }
                } else if (policy.abortOnBlocked()) {
                    clear(host);
                    host.onBlocked(player, pos);
                    return;
                }
                index++;
                continue;
            }

            Item consumedItem = creative ? null : resolved.consumedItem();
            if (!creative && consumedItem != null) {
                if (consumedItem == Items.AIR || MultiblockAutoBuildSupport.countItem(player, consumedItem) <= 0) {
                    if (policy.abortOnMissing()) {
                        Component missingName = resolved.missingName() != null
                                ? resolved.missingName()
                                : consumedItem.getName(consumedItem.getDefaultInstance());
                        clear(host);
                        host.onMissingItem(player, missingName);
                        return;
                    }
                    index++;
                    continue;
                }
            }

            if (!PlayerWorldActions.placeBlock(player, level, pos, resolved.state())) {
                if (policy.abortOnBlocked()) {
                    clear(host);
                    host.onBlocked(player, pos);
                    return;
                }
                index++;
                continue;
            }

            if (consumedItem != null) {
                MultiblockAutoBuildSupport.consumeItem(player, consumedItem, 1);
                inventoryChanged = true;
            }
            if (policy.playSound()) {
                MultiblockAutoBuildSupport.playPlaceSound(level, player, pos, resolved.state());
            }
            placedBlocks++;
            index++;
        }

        if (inventoryChanged) {
            player.getInventory().setChanged();
        }
        if (index >= steps.size()) {
            int totalPlaced = placedBlocks;
            clear(host);
            host.onFinished(player, totalPlaced);
        } else if (policy.intervalTicks() > 0) {
            nextTick = level.getGameTime() + policy.intervalTicks();
        }
    }
}
