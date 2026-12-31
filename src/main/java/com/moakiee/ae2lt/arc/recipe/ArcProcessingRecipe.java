package com.moakiee.ae2lt.arc.recipe;

import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.mojang.serialization.JsonOps;
import com.moakiee.ae2lt.arc.engine.*;
import com.moakiee.ae2lt.registry.ModRecipeTypes;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.Container;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import org.jetbrains.annotations.Nullable;

import java.util.List;

public final class ArcProcessingRecipe implements Recipe<Container> {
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
    public ResourceLocation getId() {
        return id;
    }

    @Override
    public boolean matches(Container input, Level level) {
        return false;
    }

    @Override
    public ItemStack assemble(Container input, RegistryAccess registries) {
        return getResultItem(registries);
    }

    @Override
    public boolean canCraftInDimensions(int width, int height) {
        return true;
    }

    @Override
    public ItemStack getResultItem(RegistryAccess registries) {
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
        @Override
        public ArcProcessingRecipe fromJson(ResourceLocation id, JsonObject json) {
            var program = ArcRecipeRuleCodec.MAP_CODEC.codec().parse(JsonOps.INSTANCE, json)
                    .getOrThrow(false, message -> { throw new JsonParseException(id + ": " + message); });
            return new ArcProcessingRecipe(id, program);
        }

        @Override
        public ArcProcessingRecipe fromNetwork(ResourceLocation id, FriendlyByteBuf buf) {
            return new ArcProcessingRecipe(id, ArcProgramCodec.read(buf));
        }

        @Override
        public void toNetwork(FriendlyByteBuf buf, ArcProcessingRecipe recipe) {
            ArcProgramCodec.write(buf, recipe.program);
        }
    }
}
