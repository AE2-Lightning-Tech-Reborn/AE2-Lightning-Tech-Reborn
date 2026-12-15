package com.moakiee.ae2lt.integration.industrialforegoing;

import java.util.List;
import java.util.function.Supplier;

import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.transfer.ResourceHandler;
import net.neoforged.neoforge.transfer.fluid.FluidResource;
import net.neoforged.neoforge.transfer.transaction.TransactionContext;

import appeng.api.storage.MEStorage;
import appeng.me.storage.ExternalStorageFacade;

import com.hrznstudio.titanium.block.tile.ActiveTile;
import com.hrznstudio.titanium.component.fluid.FluidTankComponent;
import com.hrznstudio.titanium.component.fluid.MultiTankComponent;
import com.hrznstudio.titanium.component.sideness.IFacingComponent;
import com.hrznstudio.titanium.util.FacingUtil;

/** AUTO-only view of Industrial Foregoing's product tanks, not its extractable inputs. */
public final class IndustrialForegoingOutputFluidHandler implements ResourceHandler<FluidResource> {
    private final Supplier<List<FluidTankComponent<?>>> outputs;

    IndustrialForegoingOutputFluidHandler(Supplier<List<FluidTankComponent<?>>> outputs) {
        this.outputs = outputs;
    }

    /** Loaded only behind the Industrial Foregoing + Titanium mod-presence gates. */
    public static MEStorage restrict(BlockEntity blockEntity, Direction face, MEStorage fallback) {
        var id = BuiltInRegistries.BLOCK.getKey(blockEntity.getBlockState().getBlock());
        if (!id.getNamespace().equals("industrialforegoing") || !(blockEntity instanceof ActiveTile<?> tile)
                || tile.getMultiTankComponent() == null) {
            // No reliable role metadata: retain the ordinary capability behavior.
            return fallback;
        }
        boolean stockAccess = usesStockFluidAccess(tile);
        return ExternalStorageFacade.ofFluidHandler(new IndustrialForegoingOutputFluidHandler(
                () -> stockAccess ? exposedOutputs(tile, face, id) : List.of()));
    }

    private static boolean usesStockFluidAccess(ActiveTile<?> tile) {
        try {
            // An override can return a stock-shaped handler with a restricted subset.
            // Its role/permission mapping is not proven by the handler class alone.
            return tile.getClass().getMethod("getFluidHandler", Direction.class).getDeclaringClass() == ActiveTile.class;
        } catch (NoSuchMethodException e) {
            return false;
        }
    }

    private static List<FluidTankComponent<?>> exposedOutputs(
            ActiveTile<?> tile, Direction face, Identifier id) {
        var level = tile.getLevel();
        if (level == null || tile.isRemoved()) return List.of();
        var exposed = level.getCapability(Capabilities.Fluid.BLOCK,
                tile.getBlockPos(), tile.getBlockState(), tile, face);
        // Titanium's exact stock handler delegates straight to these components.
        // Never bypass a missing capability, security wrapper, or custom handler.
        // For a recognized machine with an unverifiable view, fail closed for fluids.
        if (exposed == null || exposed.getClass() != MultiTankComponent.MultiTankCapabilityHandler.class
                || exposed != tile.getFluidHandler(face)) return List.of();

        var side = FacingUtil.getFacingRelative(tile.getFacingDirection(), face);
        return tile.getMultiTankComponent().getTanks().stream()
                .filter(tank -> isProduct(id, tank))
                .filter(tank -> !(tank instanceof IFacingComponent sided)
                        || sided.getFacingModes().get(side) != null
                        && sided.getFacingModes().get(side).allowsConnection())
                .<FluidTankComponent<?>>map(tank -> tank)
                .toList();
    }

    static boolean isProduct(Identifier machine, FluidTankComponent<?> tank) {
        // Type is only a GUI size in Titanium. Action.DRAIN is explicit output intent;
        // BOTH is ambiguous (e.g. dissolution input, latex/water, enchantment essence).
        // Animal Rancher's milk output is the audited exception that defaults to BOTH.
        return tank.getTankAction() == FluidTankComponent.Action.DRAIN
                || machine.equals(Identifier.parse("industrialforegoing:animal_rancher"))
                && tank.getName().equals("fluid_output")
                && tank.getTankAction() == FluidTankComponent.Action.BOTH;
    }

    private FluidTankComponent<?> tank(int index) {
        var current = outputs.get();
        return index >= 0 && index < current.size() ? current.get(index) : null;
    }
    @Override public int size() { return outputs.get().size(); }
    @Override public FluidResource getResource(int index) {
        var tank = tank(index); return tank == null ? FluidResource.EMPTY : tank.getResource(0);
    }
    @Override public long getAmountAsLong(int index) {
        var tank = tank(index); return tank == null ? 0 : tank.getAmountAsLong(0);
    }
    @Override public long getCapacityAsLong(int index, FluidResource resource) {
        var tank = tank(index); return tank == null ? 0 : tank.getCapacityAsLong(0, resource);
    }
    @Override public boolean isValid(int index, FluidResource resource) {
        var tank = tank(index); return tank != null && tank.isValid(0, resource);
    }
    @Override public int insert(int index, FluidResource resource, int amount, TransactionContext transaction) {
        var tank = tank(index); return tank == null ? 0 : tank.insert(0, resource, amount, transaction);
    }
    @Override public int extract(int index, FluidResource resource, int amount, TransactionContext transaction) {
        var tank = tank(index); return tank == null ? 0 : tank.extract(0, resource, amount, transaction);
    }
}
