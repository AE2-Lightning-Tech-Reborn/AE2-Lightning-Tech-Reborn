package com.moakiee.ae2lt.arc.recipe;

import com.moakiee.ae2lt.arc.engine.ArcPreheatSpec;
import com.moakiee.ae2lt.arc.engine.ArcProductBehavior;
import com.moakiee.ae2lt.arc.engine.ArcRecipeRule;
import com.moakiee.ae2lt.arc.engine.ArcRecipeRuleCodec;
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
import net.minecraft.world.level.block.Blocks;
import org.jetbrains.annotations.Nullable;

/**
 * Standard NeoForge datapack recipe for World Arc Processing (ae2lt:arc_processing).
 * Matches the v4 JSON schema in Minecraft接入与性能概览.md section 7.
 */
public final class ArcProcessingRecipe implements Recipe<RecipeInput> {
    private final ArcRecipeRule rule;

    public ArcProcessingRecipe(ArcRecipeRule rule) {
        this.rule = rule;
    }

    public ArcProcessingRecipe(
            ResourceLocation inputBlockId,
            ResourceLocation outputBlockId,
            int minLength,
            boolean requireSurge,
            int minAxes,
            boolean allowSteppedAxes,
            boolean coldGapExempt,
            @Nullable ArcPreheatSpec preheat,
            ArcProductBehavior productBehavior
    ) {
        this(new ArcRecipeRule(
                ArcRecipeRuleCodec.DEFAULT_RULE_ID,
                inputBlockId,
                outputBlockId,
                minLength,
                requireSurge,
                minAxes,
                allowSteppedAxes,
                coldGapExempt,
                preheat,
                productBehavior
        ));
    }

    public ResourceLocation inputBlockId() {
        return rule.inputBlockId();
    }

    public ResourceLocation outputBlockId() {
        return rule.outputBlockId();
    }

    public int minLength() {
        return rule.minLength();
    }

    public boolean requireSurge() {
        return rule.requireSurge();
    }

    public int minAxes() {
        return rule.minAxes();
    }

    public boolean allowSteppedAxes() {
        return rule.allowSteppedAxes();
    }

    public boolean coldGapExempt() {
        return rule.coldGapExempt();
    }

    public @Nullable ArcPreheatSpec preheat() {
        return rule.preheat();
    }

    public ArcProductBehavior productBehavior() {
        return rule.productBehavior();
    }

    public ArcRecipeRule toRule() {
        return rule;
    }

    public @Nullable Block resolveInputBlock() {
        Block block = BuiltInRegistries.BLOCK.get(rule.inputBlockId());
        return block == Blocks.AIR ? null : block;
    }

    public @Nullable Block resolveOutputBlock() {
        Block block = BuiltInRegistries.BLOCK.get(rule.outputBlockId());
        return block == Blocks.AIR ? null : block;
    }

    public @Nullable Block resolveScorchedBlock() {
        if (rule.preheat() == null) {
            return null;
        }
        Block block = BuiltInRegistries.BLOCK.get(rule.preheat().scorchedBlockId());
        return block == Blocks.AIR ? null : block;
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
                ArcRecipeRuleCodec.MAP_CODEC.xmap(ArcProcessingRecipe::new, ArcProcessingRecipe::toRule);

        public static final StreamCodec<RegistryFriendlyByteBuf, ArcProcessingRecipe> STREAM_CODEC =
                StreamCodec.of(Serializer::toNetwork, Serializer::fromNetwork);

        private static void toNetwork(RegistryFriendlyByteBuf buf, ArcProcessingRecipe recipe) {
            buf.writeResourceLocation(recipe.inputBlockId());
            buf.writeResourceLocation(recipe.outputBlockId());
            buf.writeVarInt(recipe.minLength());
            buf.writeBoolean(recipe.requireSurge());
            buf.writeVarInt(recipe.minAxes());
            buf.writeBoolean(recipe.allowSteppedAxes());
            buf.writeBoolean(recipe.coldGapExempt());
            buf.writeEnum(recipe.productBehavior());
            ArcPreheatSpec preheat = recipe.preheat();
            buf.writeBoolean(preheat != null);
            if (preheat != null) {
                buf.writeVarInt(preheat.minLength());
                buf.writeVarInt(preheat.maxLength());
                buf.writeVarInt(preheat.ticks());
                buf.writeVarInt(preheat.maxHold());
                buf.writeResourceLocation(preheat.scorchedBlockId());
            }
        }

        private static ArcProcessingRecipe fromNetwork(RegistryFriendlyByteBuf buf) {
            ResourceLocation input = buf.readResourceLocation();
            ResourceLocation output = buf.readResourceLocation();
            int minLength = buf.readVarInt();
            boolean requireSurge = buf.readBoolean();
            int minAxes = buf.readVarInt();
            boolean allowStepped = buf.readBoolean();
            boolean coldExempt = buf.readBoolean();
            ArcProductBehavior behavior = buf.readEnum(ArcProductBehavior.class);
            ArcPreheatSpec preheat = null;
            if (buf.readBoolean()) {
                preheat = new ArcPreheatSpec(
                        buf.readVarInt(),
                        buf.readVarInt(),
                        buf.readVarInt(),
                        buf.readVarInt(),
                        buf.readResourceLocation()
                );
            }
            return new ArcProcessingRecipe(input, output, minLength, requireSurge, minAxes, allowStepped, coldExempt, preheat, behavior);
        }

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
