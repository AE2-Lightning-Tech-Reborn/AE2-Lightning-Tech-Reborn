package com.moakiee.ae2lt.registry;

import appeng.api.stacks.AEFluidKey;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.level.material.Fluid;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.fluids.ForgeFlowingFluid;
import net.minecraftforge.fluids.FluidType;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import java.util.function.Supplier;

public final class LiquidExperience {
    public static final int MB = 20;
    private static final DeferredRegister<FluidType> TYPES = DeferredRegister.create(ForgeRegistries.Keys.FLUID_TYPES, "ae2lt");
    private static final DeferredRegister<Fluid> FLUIDS = DeferredRegister.create(Registries.FLUID, "ae2lt");
    public static final Supplier<FluidType> TYPE = TYPES.register("liquid_experience",
            () -> new FluidType(FluidType.Properties.create().lightLevel(7).descriptionId("fluid.ae2lt.liquid_experience")) {
                @Override
                public void initializeClient(java.util.function.Consumer<net.minecraftforge.client.extensions.common.IClientFluidTypeExtensions> consumer) {
                    consumer.accept(new net.minecraftforge.client.extensions.common.IClientFluidTypeExtensions() {
                        @Override public net.minecraft.resources.ResourceLocation getStillTexture() {
                            return new net.minecraft.resources.ResourceLocation("block/water_still");
                        }
                        @Override public net.minecraft.resources.ResourceLocation getFlowingTexture() {
                            return new net.minecraft.resources.ResourceLocation("block/water_flow");
                        }
                        @Override public int getTintColor() { return 0xff9bef32; }
                    });
                }
            });
    public static final Supplier<Fluid> SOURCE = FLUIDS.register("liquid_experience", () -> new ForgeFlowingFluid.Source(properties()));
    private static final Supplier<Fluid> FLOWING = FLUIDS.register("flowing_liquid_experience", () -> new ForgeFlowingFluid.Flowing(properties()));
    private static ForgeFlowingFluid.Properties properties() { return new ForgeFlowingFluid.Properties(TYPE, SOURCE, FLOWING); }
    public static void register(IEventBus bus) { TYPES.register(bus); FLUIDS.register(bus); }
    public static AEFluidKey key() { return AEFluidKey.of(SOURCE.get()); }
    private LiquidExperience() {}
}
