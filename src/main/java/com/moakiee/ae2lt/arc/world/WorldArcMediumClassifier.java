package com.moakiee.ae2lt.arc.world;

import appeng.api.parts.IPartHost;
import appeng.core.definitions.AEBlocks;
import com.moakiee.ae2lt.arc.ArcRegistration;
import com.moakiee.ae2lt.arc.block.ArcDeflectorBlock;
import com.moakiee.ae2lt.arc.block.ArcElectrodeBlock;
import com.moakiee.ae2lt.arc.block.ArcPrismBlock;
import com.moakiee.ae2lt.arc.block.ArcFirmamentCoreBlock;
import com.moakiee.ae2lt.arc.block.ArcScorchedBlock;
import com.moakiee.ae2lt.arc.engine.ArcBlockReason;
import com.moakiee.ae2lt.arc.engine.ArcConstants;
import com.moakiee.ae2lt.arc.engine.ArcDirection;
import com.moakiee.ae2lt.arc.engine.ArcPrismKind;
import com.moakiee.ae2lt.arc.engine.ArcProductBehavior;
import com.moakiee.ae2lt.arc.engine.ArcRayStep;
import com.moakiee.ae2lt.arc.recipe.ArcProcessingRecipe;
import com.moakiee.ae2lt.arc.recipe.ArcRecipeIndex;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.piston.PistonMovingBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;

/**
 * Unified Minecraft 1.21.1 block permeability & conductivity classifier for World Arc Processing.
 * - Resolves MovingPistonBlockEntity to its moved BlockState proactively to prevent piston-transition arc leaks.
 * - Allows AE2 CableBus / Formation & Annihilation Planes to pass arcs as normal cold air (R=2, cold=1, cost=1).
 * - Blocks all other solids, glass, fences, slabs, redstone wire, and fluids (water/lava).
 */
public final class WorldArcMediumClassifier {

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

    public static boolean isConductiveState(BlockState state, ArcRecipeIndex.Snapshot recipes) {
        Block block = state.getBlock();
        if (block == ArcRegistration.ARC_DISCHARGER.get()
                || block == ArcRegistration.ARC_CONDUCTOR.get()
                || block == ArcRegistration.ARC_POSITIVE_ELECTRODE.get()
                || block == ArcRegistration.ARC_NEGATIVE_ELECTRODE.get()
                || block == ArcRegistration.BREAKDOWN_ARC_ELECTRODE.get()
                || block == ArcRegistration.INSTANT_DISCHARGE_MATRIX.get()
                || block == ArcRegistration.IONIZED_ALLOY_BLOCK.get()) {
            return true;
        }
        return recipes.productBehaviors().get(block) == ArcProductBehavior.CONDUCTOR_BRIDGE;
    }

    public static boolean isConductive(ServerLevel level, BlockPos pos, ArcRecipeIndex.Snapshot recipes) {
        return isConductiveState(resolveEffectiveState(level, pos), recipes);
    }

    public static boolean isCatalyst(BlockState state, ArcRecipeIndex.Snapshot recipes) {
        Block block = state.getBlock();
        if (block == ArcRegistration.PHASE_CORE_BLOCK.get()) {
            return true;
        }
        return recipes.productBehaviors().get(block) == ArcProductBehavior.IONIZING_CATALYST;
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
        if (state.isAir() || state.is(ArcRegistration.ARC_SENSOR.get()) || breaker) {
            out.type = MediumType.PASS_THROUGH;
            out.stepKind = ArcRayStep.StepKind.AIR;
            out.resistance = ionized ? ArcConstants.RESISTANCE_IONIZED : ArcConstants.RESISTANCE_COLD;
            out.coldGap = ionized ? 0 : 1;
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

        // 4. Prisms (built-in 45° prism & T4 Firmament Arc Core phase-transformed prism)
        if (block instanceof ArcPrismBlock) {
            out.type = MediumType.PRISM;
            out.stepKind = ArcRayStep.StepKind.PRISM;
            out.prismKind = state.getValue(ArcPrismBlock.PRISM_KIND);
            out.phasePrism = false;
            out.resistance = ArcConstants.RESISTANCE_COLD;
            out.coldGap = 1;
            return;
        }
        if (block instanceof ArcFirmamentCoreBlock) {
            out.type = MediumType.PRISM;
            out.stepKind = ArcRayStep.StepKind.PHASE_PRISM;
            out.prismKind = state.getValue(ArcFirmamentCoreBlock.PRISM_KIND);
            out.phasePrism = true;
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
        ArcProcessingRecipe blankRecipe = recipes.byInputBlock().get(block);
        if (blankRecipe != null) {
            out.type = MediumType.PASS_THROUGH;
            out.stepKind = ArcRayStep.StepKind.BLANK;
            out.resistance = ionized ? ArcConstants.RESISTANCE_IONIZED : ArcConstants.RESISTANCE_COLD;
            out.coldGap = (ionized || blankRecipe.coldGapExempt()) ? 0 : 1;
            return;
        }

        // 9. Formed products (by product behavior, supporting both built-in and custom datapack outputs)
        ArcProductBehavior productBehavior = recipes.productBehaviors().get(block);
        if (productBehavior == null) {
            if (block == ArcRegistration.IONIZED_ALLOY_BLOCK.get()) {
                productBehavior = ArcProductBehavior.CONDUCTOR_BRIDGE;
            } else if (block == ArcRegistration.PHASE_CORE_BLOCK.get()) {
                productBehavior = ArcProductBehavior.IONIZING_CATALYST;
            } else if (block == ArcRegistration.PHASE_CRYSTAL_BLOCK.get()
                    || block == ArcRegistration.CELESTIAL_SINGULARITY_CORE_BLOCK.get()) {
                productBehavior = ArcProductBehavior.INSULATOR;
            }
        }
        if (productBehavior != null) {
            switch (productBehavior) {
                case CONDUCTOR_BRIDGE -> {
                    out.type = MediumType.PASS_THROUGH;
                    out.stepKind = ArcRayStep.StepKind.ALLOY_BRIDGE;
                    out.resistance = ArcConstants.RESISTANCE_IONIZED;
                    out.coldGap = ionized ? 0 : 1;
                    return;
                }
                case IONIZING_CATALYST -> {
                    out.type = MediumType.PASS_THROUGH;
                    out.stepKind = ArcRayStep.StepKind.CORE_CATALYST;
                    out.resistance = ArcConstants.RESISTANCE_IONIZED;
                    out.coldGap = 0;
                    return;
                }
                case PHASE_PRISM -> {
                    out.type = MediumType.PRISM;
                    out.stepKind = ArcRayStep.StepKind.PHASE_PRISM;
                    out.prismKind = state.hasProperty(ArcPrismBlock.PRISM_KIND)
                            ? state.getValue(ArcPrismBlock.PRISM_KIND) : ArcPrismKind.SLASH;
                    out.phasePrism = true;
                    out.resistance = ArcConstants.RESISTANCE_COLD;
                    out.coldGap = 1;
                    return;
                }
                case INSULATOR -> {
                    out.type = MediumType.BLOCKED;
                    out.blockReason = ArcBlockReason.PRODUCT_INSULATOR;
                    return;
                }
            }
        }

        // 10. AE2 CableBus / Formation & Annihilation Planes pass arcs like ordinary air (unlocks T5 6-face geometry)
        if (state.is(AEBlocks.CABLE_BUS.block()) || level.getBlockEntity(pos) instanceof IPartHost) {
            out.type = MediumType.PASS_THROUGH;
            out.stepKind = ArcRayStep.StepKind.AIR;
            out.resistance = ionized ? ArcConstants.RESISTANCE_IONIZED : ArcConstants.RESISTANCE_COLD;
            out.coldGap = ionized ? 0 : 1;
            return;
        }

        // 11. Replaceable collision-less dry blocks (tall grass, snow layer, etc.) pass arcs; fluids NEVER pass arcs
        if (state.canBeReplaced() && state.getCollisionShape(level, pos).isEmpty()) {
            out.type = MediumType.PASS_THROUGH;
            out.stepKind = ArcRayStep.StepKind.AIR;
            out.resistance = ionized ? ArcConstants.RESISTANCE_IONIZED : ArcConstants.RESISTANCE_COLD;
            out.coldGap = ionized ? 0 : 1;
            return;
        }

        // 12. All other solids, glass, fences, slabs, redstone wire, and fluids strictly block arcs
        out.type = MediumType.BLOCKED;
        out.blockReason = ArcBlockReason.FOREIGN_OBSTRUCTION;
    }
}
