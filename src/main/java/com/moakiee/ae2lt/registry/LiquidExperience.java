package com.moakiee.ae2lt.registry;

import appeng.api.stacks.AEFluidKey;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.level.material.Fluid;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.fluids.BaseFlowingFluid;
import net.neoforged.neoforge.fluids.FluidType;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.NeoForgeRegistries;
import java.util.function.Supplier;

public final class LiquidExperience {
    public static final int MB = 20;
    private static final DeferredRegister<FluidType> TYPES = DeferredRegister.create(NeoForgeRegistries.FLUID_TYPES, "ae2lt");
    private static final DeferredRegister<Fluid> FLUIDS = DeferredRegister.create(Registries.FLUID, "ae2lt");
    public static final Supplier<FluidType> TYPE = TYPES.register("liquid_experience",
            () -> new FluidType(FluidType.Properties.create().lightLevel(7).descriptionId("fluid.ae2lt.liquid_experience")));
    public static final Supplier<Fluid> SOURCE = FLUIDS.register("liquid_experience", () -> new BaseFlowingFluid.Source(properties()));
    private static final Supplier<Fluid> FLOWING = FLUIDS.register("flowing_liquid_experience", () -> new BaseFlowingFluid.Flowing(properties()));
    private static BaseFlowingFluid.Properties properties() { return new BaseFlowingFluid.Properties(TYPE, SOURCE, FLOWING); }
    public static void register(IEventBus bus) { TYPES.register(bus); FLUIDS.register(bus); }
    public static AEFluidKey key() { return AEFluidKey.of(SOURCE.get()); }
    private LiquidExperience() {}
}
