package com.moakiee.ae2lt.arc.world;

import appeng.api.parts.IPartHost;
import appeng.core.definitions.AEBlocks;
import com.moakiee.ae2lt.AE2LightningTech;
import com.moakiee.ae2lt.arc.ArcRegistration;
import com.moakiee.ae2lt.arc.block.ArcBlankBlock;
import com.moakiee.ae2lt.arc.block.ArcDeflectorBlock;
import com.moakiee.ae2lt.arc.block.ArcElectrodeBlock;
import com.moakiee.ae2lt.arc.block.ArcFirmamentCoreBlock;
import com.moakiee.ae2lt.arc.block.ArcPrismBlock;
import com.moakiee.ae2lt.arc.block.ArcProductBlock;
import com.moakiee.ae2lt.arc.block.ArcScorchedBlock;
import com.moakiee.ae2lt.arc.block.ArcTopologyBlock;
import com.moakiee.ae2lt.arc.engine.ArcBlockReason;
import com.moakiee.ae2lt.arc.engine.ArcConstants;
import com.moakiee.ae2lt.arc.engine.ArcDirection;
import com.moakiee.ae2lt.arc.engine.ArcPrismKind;
import com.moakiee.ae2lt.arc.engine.ArcProductBehavior;
import com.moakiee.ae2lt.arc.engine.ArcRayStep;
import com.moakiee.ae2lt.arc.recipe.ArcRecipeIndex;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.piston.PistonBaseBlock;
import net.minecraft.world.level.block.piston.PistonMovingBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import org.jetbrains.annotations.Nullable;

/**
 * Unified Minecraft 1.21.1 block permeability & conductivity classifier for World Arc Processing.
 * - Resolves MovingPistonBlockEntity to its moved BlockState proactively to prevent piston-transition arc leaks.
 * - Allows AE2 CableBus / Formation & Annihilation Planes to pass arcs as normal cold air (R=2, cold=1, cost=1).
 */
public final class WorldArcMediumClassifier {
    private static final TagKey<Block> BRIDGE = tag("conductor_bridge");
    static final TagKey<Block> CATALYST = tag("ionizing_catalyst");
    private static final TagKey<Block> INSULATOR = tag("insulator");
    private static final TagKey<Block> PHASE_PRISM = tag("phase_prism");
    private static final TagKey<Block> COLD_GAP_EXEMPT = tag("cold_gap_exempt");

    private static TagKey<Block> tag(String name) {
        return TagKey.create(Registries.BLOCK, ResourceLocation.fromNamespaceAndPath(AE2LightningTech.MODID, "arc/" + name));
    }

    public enum MediumType {
        PASS_THROUGH,
        PRISM,
        NEGATIVE_ELECTRODE,
        BLOCKED
    }

    public static final class ProbeResult {
        public MediumType type;
        public ArcRayStep.StepKind stepKind;
        public @Nullable ArcPrismKind prismKind;
        public boolean phasePrism;
        public int resistance;
        public int coldGap;
        public @Nullable ArcDirection negFacing;
        public ArcBlockReason blockReason;

        private void setAir(boolean ionized) {
            type = MediumType.PASS_THROUGH;
            stepKind = ArcRayStep.StepKind.AIR;
            resistance = ionized ? ArcConstants.RESISTANCE_IONIZED : ArcConstants.RESISTANCE_COLD;
            coldGap = ionized ? 0 : 1;
        }
    }

    private WorldArcMediumClassifier() {
    }

    /**
     * Resolves MovingPistonBlockEntity transition state if present; otherwise returns the current state.
     */
    public static BlockState resolveEffectiveState(ServerLevel level, BlockPos pos) {
        BlockState state = level.getBlockState(pos);
        if (state.is(Blocks.MOVING_PISTON) && level.getBlockEntity(pos) instanceof PistonMovingBlockEntity moving) {
            BlockState moved = moving.getMovedState();
            if (moved != null && !moved.isAir()) {
                return moved;
            }
        }
        return state;
    }

    static @Nullable ArcProductBehavior taggedBehavior(BlockState state) {
        if (state.isAir() || state.getBlock() instanceof ArcTopologyBlock || !state.getFluidState().isEmpty()
                || state.is(Blocks.PISTON_HEAD) || state.is(Blocks.MOVING_PISTON)
                || state.getBlock() instanceof PistonBaseBlock || state.is(AEBlocks.CABLE_BUS.block())) return null;
        if (state.is(INSULATOR)) return ArcProductBehavior.INSULATOR;
        if (state.is(PHASE_PRISM)) return ArcProductBehavior.PHASE_PRISM;
        if (state.is(CATALYST)) return ArcProductBehavior.IONIZING_CATALYST;
        if (state.is(BRIDGE)) return ArcProductBehavior.CONDUCTOR_BRIDGE;
        return null;
    }

    static @Nullable ArcProductBehavior behavior(BlockState state, @Nullable ArcRecipeIndex.Snapshot recipes) {
        if (recipes != null && recipes.byInputBlock().containsKey(state.getBlock())) return null;
        if (state.getBlock() instanceof ArcProductBlock product) return product.behavior();
        if (state.getBlock() instanceof ArcFirmamentCoreBlock) return ArcProductBehavior.PHASE_PRISM;
        return taggedBehavior(state);
    }

    static ArcPrismKind phaseKind(BlockState state) {
        if (state.hasProperty(ArcPrismBlock.PRISM_KIND)) return state.getValue(ArcPrismBlock.PRISM_KIND);
        if (!state.hasProperty(BlockStateProperties.AXIS)) return ArcPrismKind.SLASH;
        return switch (state.getValue(BlockStateProperties.AXIS)) {
            case X -> ArcPrismKind.SLASH;
            case Z -> ArcPrismKind.BACKSLASH;
            case Y -> ArcPrismKind.XU;
        };
    }

    static BlockState orientPhasePrism(BlockState state, ArcPrismKind kind) {
        if (state.hasProperty(ArcPrismBlock.PRISM_KIND)) return state.setValue(ArcPrismBlock.PRISM_KIND, kind);
        if (!state.hasProperty(BlockStateProperties.AXIS)) return state;
        return state.setValue(BlockStateProperties.AXIS, switch (kind) {
            case SLASH -> Direction.Axis.X;
            case BACKSLASH -> Direction.Axis.Z;
            default -> Direction.Axis.Y;
        });
    }

    public static boolean isConductiveState(BlockState state, @Nullable ArcRecipeIndex.Snapshot recipes) {
        Block block = state.getBlock();
        return block == ArcRegistration.ARC_DISCHARGER.get()
                || block == ArcRegistration.ARC_CONDUCTOR.get()
                || block == ArcRegistration.ARC_POSITIVE_ELECTRODE.get()
                || block == ArcRegistration.ARC_NEGATIVE_ELECTRODE.get()
                || block == ArcRegistration.BREAKDOWN_ARC_ELECTRODE.get()
                || block == ArcRegistration.INSTANT_DISCHARGE_MATRIX.get()
                || behavior(state, recipes) == ArcProductBehavior.CONDUCTOR_BRIDGE;
    }

    public static boolean isConductive(ServerLevel level, BlockPos pos, ArcRecipeIndex.Snapshot recipes) {
        return isConductiveState(resolveEffectiveState(level, pos), recipes);
    }

    public static boolean isCatalyst(BlockState state, ArcRecipeIndex.Snapshot recipes) {
        return (state.getBlock() instanceof ArcProductBlock || state.is(CATALYST))
                && behavior(state, recipes) == ArcProductBehavior.IONIZING_CATALYST;
    }

    /**
     * Populates a reusable ProbeResult with zero heap allocation on hot raycast paths.
     */
    public static void classify(
            ServerLevel level,
            BlockPos pos,
            BlockState rawState,
            ArcRecipeIndex.Snapshot recipes,
            boolean ionized,
            ProbeResult out
    ) {
        BlockState state = rawState;
        if (state.is(Blocks.MOVING_PISTON) && level.getBlockEntity(pos) instanceof PistonMovingBlockEntity moving) {
            BlockState moved = moving.getMovedState();
            if (moved != null && !moved.isAir()) {
                state = moved;
            }
        }

        out.prismKind = null;
        out.phasePrism = false;
        out.negFacing = null;
        out.blockReason = ArcBlockReason.NONE;

        if (!state.getFluidState().isEmpty()) {
            out.type = MediumType.BLOCKED;
            out.blockReason = ArcBlockReason.FOREIGN_OBSTRUCTION;
            return;
        }

        // 1. Branch closures and air-equivalent devices
        if (state.is(ArcRegistration.ARC_INSULATOR.get())) {
            out.type = MediumType.BLOCKED;
            out.blockReason = ArcBlockReason.INSULATOR;
            return;
        }
        boolean breaker = state.is(ArcRegistration.ARC_BREAKER.get());
        if (breaker && level.hasNeighborSignal(pos)) {
            out.type = MediumType.BLOCKED;
            out.blockReason = ArcBlockReason.BREAKER_CLOSED;
            return;
        }
        if (state.isAir() || state.is(ArcRegistration.ARC_SENSOR.get()) || state.is(ArcRegistration.ARC_STAND.get()) || breaker) {
            out.setAir(ionized);
            return;
        }

        Block block = state.getBlock();

        // 2. Negative electrode (receiver)
        if (block == ArcRegistration.ARC_NEGATIVE_ELECTRODE.get()) {
            out.type = MediumType.NEGATIVE_ELECTRODE;
            Direction facing = state.getValue(ArcElectrodeBlock.FACING);
            out.negFacing = ArcDirection.fromMcDirection(facing);
            return;
        }

        // 3. Positive / breakdown electrode (blocks incoming ray)
        if (block == ArcRegistration.ARC_POSITIVE_ELECTRODE.get()
                || block == ArcRegistration.BREAKDOWN_ARC_ELECTRODE.get()) {
            out.type = MediumType.BLOCKED;
            out.blockReason = ArcBlockReason.HIT_POSITIVE_ELECTRODE;
            return;
        }

        if (block instanceof ArcPrismBlock) {
            out.type = MediumType.PRISM;
            out.stepKind = ArcRayStep.StepKind.PRISM;
            out.prismKind = state.getValue(ArcPrismBlock.PRISM_KIND);
            out.phasePrism = false;
            out.resistance = ArcConstants.RESISTANCE_COLD;
            out.coldGap = 1;
            return;
        }

        // 5. High-Resistance Lattice (ballast: R=6, cold=1, cost=1)
        if (block == ArcRegistration.ARC_HIGH_RESISTANCE_LATTICE.get()) {
            out.type = MediumType.PASS_THROUGH;
            out.stepKind = ArcRayStep.StepKind.BALLAST;
            out.resistance = ArcConstants.RESISTANCE_BALLAST;
            out.coldGap = 1;
            return;
        }

        // Keep the incident-axis guard for both modes. ACTIVE is visual state only.
        if (block instanceof ArcDeflectorBlock) {
            out.type = MediumType.PASS_THROUGH;
            out.prismKind = level.hasNeighborSignal(pos) ? state.getValue(ArcPrismBlock.PRISM_KIND) : null;
            out.stepKind = out.prismKind == null ? ArcRayStep.StepKind.DEFLECTOR_OFF : ArcRayStep.StepKind.DEFLECTOR_ON;
            return;
        }

        // 7. Scorched detuned blocks
        if (block instanceof ArcScorchedBlock) {
            out.type = MediumType.BLOCKED;
            out.blockReason = ArcBlockReason.SCORCHED_BLOCK;
            return;
        }

        // 8. Blanks (registered via datapack recipe index)
        if (recipes.byInputBlock().containsKey(block)) {
            out.type = MediumType.PASS_THROUGH;
            out.stepKind = ArcRayStep.StepKind.BLANK;
            out.resistance = ionized ? ArcConstants.RESISTANCE_IONIZED : ArcConstants.RESISTANCE_COLD;
            boolean exempt = state.is(COLD_GAP_EXEMPT) || block instanceof ArcBlankBlock blank && blank.coldGapExempt();
            out.coldGap = ionized || exempt ? 0 : 1;
            return;
        }

        var medium = behavior(state, recipes);
        if (medium == ArcProductBehavior.PHASE_PRISM) {
            out.type = MediumType.PRISM;
            out.stepKind = ArcRayStep.StepKind.PHASE_PRISM;
            out.prismKind = phaseKind(state);
            out.phasePrism = true;
            out.resistance = ArcConstants.RESISTANCE_COLD;
            out.coldGap = 1;
            return;
        }
        if (medium == ArcProductBehavior.CONDUCTOR_BRIDGE || medium == ArcProductBehavior.IONIZING_CATALYST) {
            boolean bridge = medium == ArcProductBehavior.CONDUCTOR_BRIDGE;
            out.type = MediumType.PASS_THROUGH;
            out.stepKind = bridge ? ArcRayStep.StepKind.ALLOY_BRIDGE : ArcRayStep.StepKind.CORE_CATALYST;
            out.resistance = ArcConstants.RESISTANCE_IONIZED;
            out.coldGap = bridge && !ionized ? 1 : 0;
            return;
        }
        if (state.is(Blocks.PISTON_HEAD) || state.is(Blocks.MOVING_PISTON)
                || block instanceof PistonBaseBlock || medium == ArcProductBehavior.INSULATOR) {
            out.type = MediumType.BLOCKED;
            out.blockReason = ArcBlockReason.PRODUCT_INSULATOR;
            return;
        }
        if (state.is(AEBlocks.CABLE_BUS.block())
                || (state.hasBlockEntity() && level.getBlockEntity(pos) instanceof IPartHost)
                || (!(block instanceof ArcTopologyBlock) && !state.isSolidRender(level, pos))) {
            out.setAir(ionized);
            return;
        }

        out.type = MediumType.BLOCKED;
        out.blockReason = block instanceof ArcTopologyBlock ? ArcBlockReason.FOREIGN_OBSTRUCTION : ArcBlockReason.INSULATOR;
    }
}
