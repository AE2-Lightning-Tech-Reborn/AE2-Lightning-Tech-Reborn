package com.moakiee.ae2lt.arc.recipe;

import com.moakiee.ae2lt.arc.engine.*;
import com.moakiee.ae2lt.registry.ModRecipeTypes;
import com.mojang.serialization.MapCodec;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.RecipeInput;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import org.jetbrains.annotations.Nullable;

import java.util.List;

public final class ArcProcessingRecipe implements Recipe<RecipeInput> {
    private final ArcProgram program;
    private final ArcFactoryOrders.Resolved factory;
    private final ResourceLocation id;
    private final String version;

    public ArcProcessingRecipe(ArcProgram program) {
        this(null, program);
    }

    public ArcProcessingRecipe(ResourceLocation id, ArcProgram program) {
        this(id, program, new ArcFactoryOrders.Resolved(List.of(), ""));
    }

    public ArcProcessingRecipe(ResourceLocation id, ArcProgram program, ArcFactoryOrders.Resolved factory) {
        this.id = id;
        this.program = program;
        this.factory = factory;
        this.version = java.util.UUID.nameUUIDFromBytes((id + "/" + program.source()
                + (program.scripted() ? ArcScripts.generation() : ""))
                .getBytes(java.nio.charset.StandardCharsets.UTF_8)).toString();
    }

    public ArcProgram program() { return program; }
    public ArcFactoryOrders.Resolved factory() { return factory; }
    public ResourceLocation id() { return id; }
    public String version() { return version; }

    public Block resolveInputBlock() {
        return BuiltInRegistries.BLOCK.get(program.input());
    }

    public @Nullable Block resolveOutputBlock() {
        if (program.results().size() != 1 || program.scripted()) return null;
        return BuiltInRegistries.BLOCK.get(program.results().values().iterator().next());
    }

    @Override
    public boolean matches(RecipeInput input, Level level) {
        return false; // World-space block transformation, not crafting table input
    }

    @Override
    public ItemStack assemble(RecipeInput input, HolderLookup.Provider registries) {
        return getResultItem(registries);
    }

    @Override
    public boolean canCraftInDimensions(int width, int height) {
        return true;
    }

    @Override
    public ItemStack getResultItem(HolderLookup.Provider registries) {
        Block out = resolveOutputBlock();
        return out == null ? ItemStack.EMPTY : new ItemStack(out);
    }

    @Override
    public boolean isSpecial() {
        return true;
    }

    @Override
    public RecipeSerializer<?> getSerializer() {
        return ModRecipeTypes.ARC_PROCESSING_SERIALIZER.get();
    }

    @Override
    public RecipeType<?> getType() {
        return ModRecipeTypes.ARC_PROCESSING_TYPE.get();
    }

    public static final class Serializer implements RecipeSerializer<ArcProcessingRecipe> {
        public static final MapCodec<ArcProcessingRecipe> CODEC =
                ArcRecipeRuleCodec.MAP_CODEC.xmap(ArcProcessingRecipe::new, ArcProcessingRecipe::program);

        public static final StreamCodec<RegistryFriendlyByteBuf, ArcProcessingRecipe> STREAM_CODEC =
                StreamCodec.of((buf, recipe) -> ArcProgramCodec.write(buf, recipe.program),
                        buf -> new ArcProcessingRecipe(ArcProgramCodec.read(buf)));

        @Override
        public MapCodec<ArcProcessingRecipe> codec() {
            return CODEC;
        }

        @Override
        public StreamCodec<RegistryFriendlyByteBuf, ArcProcessingRecipe> streamCodec() {
            return STREAM_CODEC;
        }
    }
}
