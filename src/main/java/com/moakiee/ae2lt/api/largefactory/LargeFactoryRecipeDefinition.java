package com.moakiee.ae2lt.api.largefactory;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.function.Predicate;

import org.jetbrains.annotations.Nullable;

import appeng.api.stacks.AEFluidKey;
import appeng.api.stacks.AEItemKey;
import appeng.api.stacks.AEKey;
import com.moakiee.ae2lt.api.lightning.LightningTier;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.level.ItemLike;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.Fluids;
import net.neoforged.neoforge.common.crafting.SizedIngredient;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.crafting.FluidIngredient;
import net.neoforged.neoforge.fluids.crafting.SizedFluidIngredient;

/**
 * Immutable specification of a single operation executable by the Large Overload Processing Factory.
 *
 * <p>String-based item, fluid, and tag entries are resolved lazily when the factory builds its recipe
 * catalog, so definitions can safely be constructed during mod startup or KubeJS {@code StartupEvents}
 * before registries or tags are finalized.
 */
public final class LargeFactoryRecipeDefinition {
    private final ResourceLocation id;
    private final List<InputEntry> inputs;
    private final List<OutputEntry> outputs;
    private final long energy;
    private final long highVoltage;
    private final long extremeHighVoltage;

    private LargeFactoryRecipeDefinition(
            ResourceLocation id,
            List<InputEntry> inputs,
            List<OutputEntry> outputs,
            long energy,
            long highVoltage,
            long extremeHighVoltage) {
        this.id = Objects.requireNonNull(id, "id");
        this.inputs = List.copyOf(inputs);
        this.outputs = List.copyOf(outputs);
        this.energy = energy;
        this.highVoltage = highVoltage;
        this.extremeHighVoltage = extremeHighVoltage;
        if (this.inputs.isEmpty() || this.inputs.size() > 32) {
            throw new IllegalArgumentException("Recipe must have between 1 and 32 inputs: " + id);
        }
        if (this.outputs.isEmpty() || this.outputs.size() > 8) {
            throw new IllegalArgumentException("Recipe must have between 1 and 8 outputs: " + id);
        }
        if (energy < 0) {
            throw new IllegalArgumentException("Energy cannot be negative: " + energy);
        }
        if (highVoltage < 0 || extremeHighVoltage < 0) {
            throw new IllegalArgumentException("Lightning cost cannot be negative");
        }
    }

    public static Builder builder(ResourceLocation id) {
        return new Builder(id);
    }

    public static Builder builder(String id) {
        return new Builder(ResourceLocation.parse(Objects.requireNonNull(id, "id")));
    }

    public ResourceLocation id() {
        return id;
    }

    public List<InputEntry> inputs() {
        return inputs;
    }

    public List<OutputEntry> outputs() {
        return outputs;
    }

    /** Base FE cost per operation before the factory's configured energy multiplier. */
    public long energy() {
        return energy;
    }

    /** High-voltage lightning cost per operation (0 if none explicitly set). */
    public long highVoltage() {
        return highVoltage;
    }

    /** Extreme high-voltage lightning cost per operation (supports 4 HV -> 1 EHV substitution). */
    public long extremeHighVoltage() {
        return extremeHighVoltage;
    }

    /**
     * Input matcher entry. Returned {@link Predicate} may be resolved lazily from item/fluid/tag IDs.
     */
    public sealed interface InputEntry permits DirectInput, ItemIdInput, ItemTagInput, FluidIdInput, FluidTagInput {
        long amount();

        @Nullable
        Predicate<AEKey> resolveMatcher();
    }

    public record DirectInput(
            Predicate<AEKey> accepts,
            long amount,
            List<ItemStack> displayItems,
            List<FluidStack> displayFluids,
            List<AEKey> displayKeys) implements InputEntry {
        public DirectInput(Predicate<AEKey> accepts, long amount) {
            this(accepts, amount, List.of(), List.of(), List.of());
        }

        public DirectInput(
                Predicate<AEKey> accepts,
                long amount,
                List<ItemStack> displayItems,
                List<FluidStack> displayFluids) {
            this(accepts, amount, displayItems, displayFluids, List.of());
        }

        public DirectInput {
            Objects.requireNonNull(accepts, "accepts");
            if (amount <= 0) throw new IllegalArgumentException("Input amount must be positive: " + amount);
            displayItems = List.copyOf(Objects.requireNonNull(displayItems, "displayItems"));
            displayFluids = List.copyOf(Objects.requireNonNull(displayFluids, "displayFluids"));
            displayKeys = List.copyOf(Objects.requireNonNull(displayKeys, "displayKeys"));
        }

        @Override
        public Predicate<AEKey> resolveMatcher() {
            return accepts;
        }
    }

    public record ItemIdInput(ResourceLocation itemId, long amount) implements InputEntry {
        public ItemIdInput {
            Objects.requireNonNull(itemId, "itemId");
            if (amount <= 0) throw new IllegalArgumentException("Input amount must be positive: " + amount);
        }

        @Override
        public @Nullable Predicate<AEKey> resolveMatcher() {
            if (!BuiltInRegistries.ITEM.containsKey(itemId)) return null;
            Item item = BuiltInRegistries.ITEM.get(itemId);
            AEItemKey key = AEItemKey.of(item);
            return key == null ? null : key::equals;
        }
    }

    public record ItemTagInput(TagKey<Item> tag, long amount) implements InputEntry {
        public ItemTagInput {
            Objects.requireNonNull(tag, "tag");
            if (amount <= 0) throw new IllegalArgumentException("Input amount must be positive: " + amount);
        }

        @Override
        public Predicate<AEKey> resolveMatcher() {
            return key -> key instanceof AEItemKey item && item.getItem().builtInRegistryHolder().is(tag);
        }
    }

    public record FluidIdInput(ResourceLocation fluidId, long amount) implements InputEntry {
        public FluidIdInput {
            Objects.requireNonNull(fluidId, "fluidId");
            if (amount <= 0) throw new IllegalArgumentException("Input amount must be positive: " + amount);
        }

        @Override
        public @Nullable Predicate<AEKey> resolveMatcher() {
            if (!BuiltInRegistries.FLUID.containsKey(fluidId)) return null;
            Fluid fluid = BuiltInRegistries.FLUID.get(fluidId);
            if (fluid == Fluids.EMPTY) return null;
            AEFluidKey key = AEFluidKey.of(fluid);
            return key == null ? null : key::equals;
        }
    }

    public record FluidTagInput(TagKey<Fluid> tag, long amount) implements InputEntry {
        public FluidTagInput {
            Objects.requireNonNull(tag, "tag");
            if (amount <= 0) throw new IllegalArgumentException("Input amount must be positive: " + amount);
        }

        @Override
        public Predicate<AEKey> resolveMatcher() {
            return key -> key instanceof AEFluidKey fluid && fluid.getFluid().builtInRegistryHolder().is(tag);
        }
    }

    /**
     * Output stack entry. String ID entries resolve lazily against registries when building the catalog.
     */
    public sealed interface OutputEntry permits DirectOutput, ItemIdOutput, FluidIdOutput {
        long amount();

        @Nullable
        AEKey resolveKey();
    }

    public record DirectOutput(AEKey key, long amount) implements OutputEntry {
        public DirectOutput {
            Objects.requireNonNull(key, "key");
            if (amount <= 0) throw new IllegalArgumentException("Output amount must be positive: " + amount);
        }

        @Override
        public AEKey resolveKey() {
            return key;
        }
    }

    public record ItemIdOutput(ResourceLocation itemId, long amount) implements OutputEntry {
        public ItemIdOutput {
            Objects.requireNonNull(itemId, "itemId");
            if (amount <= 0) throw new IllegalArgumentException("Output amount must be positive: " + amount);
        }

        @Override
        public @Nullable AEKey resolveKey() {
            if (!BuiltInRegistries.ITEM.containsKey(itemId)) return null;
            return AEItemKey.of(BuiltInRegistries.ITEM.get(itemId));
        }
    }

    public record FluidIdOutput(ResourceLocation fluidId, long amount) implements OutputEntry {
        public FluidIdOutput {
            Objects.requireNonNull(fluidId, "fluidId");
            if (amount <= 0) throw new IllegalArgumentException("Output amount must be positive: " + amount);
        }

        @Override
        public @Nullable AEKey resolveKey() {
            if (!BuiltInRegistries.FLUID.containsKey(fluidId)) return null;
            Fluid fluid = BuiltInRegistries.FLUID.get(fluidId);
            return fluid == Fluids.EMPTY ? null : AEFluidKey.of(fluid);
        }
    }

    public static final class Builder {
        private final ResourceLocation id;
        private final List<InputEntry> inputs = new ArrayList<>();
        private final List<OutputEntry> outputs = new ArrayList<>();
        private long energy;
        private long highVoltage;
        private long extremeHighVoltage;

        private Builder(ResourceLocation id) {
            this.id = Objects.requireNonNull(id, "id");
        }

        public Builder input(Predicate<AEKey> accepts, long amount) {
            inputs.add(new DirectInput(accepts, amount));
            return this;
        }

        public Builder input(AEKey key, long amount) {
            Objects.requireNonNull(key, "key");
            inputs.add(new DirectInput(key::equals, amount, List.of(), List.of(), List.of(key)));
            return this;
        }

        public Builder input(List<? extends AEKey> keys, long amount) {
            var copy = List.<AEKey>copyOf(Objects.requireNonNull(keys, "keys"));
            if (copy.isEmpty()) throw new IllegalArgumentException("Empty AEKey input list");
            inputs.add(new DirectInput(copy::contains, amount, List.of(), List.of(), copy));
            return this;
        }

        public Builder input(Predicate<AEKey> accepts, long amount, List<? extends AEKey> displayKeys) {
            var copy = List.<AEKey>copyOf(Objects.requireNonNull(displayKeys, "displayKeys"));
            inputs.add(new DirectInput(accepts, amount, List.of(), List.of(), copy));
            return this;
        }

        public Builder itemInput(Ingredient ingredient, long amount) {
            Objects.requireNonNull(ingredient, "ingredient");
            var samples = java.util.Arrays.stream(ingredient.getItems())
                    .filter(s -> !s.isEmpty())
                    .map(s -> s.copyWithCount(1))
                    .toList();
            inputs.add(new DirectInput(
                    key -> key instanceof AEItemKey item && ingredient.test(item.toStack()),
                    amount, samples, List.of()));
            return this;
        }

        public Builder itemInput(SizedIngredient ingredient) {
            Objects.requireNonNull(ingredient, "ingredient");
            return itemInput(ingredient.ingredient(), ingredient.count());
        }

        public Builder itemInput(ItemLike item, long amount) {
            Objects.requireNonNull(item, "item");
            var key = AEItemKey.of(item);
            if (key == null) throw new IllegalArgumentException("Empty item input");
            inputs.add(new DirectInput(key::equals, amount, List.of(new ItemStack(item)), List.of()));
            return this;
        }

        public Builder itemInput(ItemStack stack) {
            Objects.requireNonNull(stack, "stack");
            if (stack.isEmpty()) throw new IllegalArgumentException("Empty item input");
            var key = AEItemKey.of(stack);
            if (key == null) throw new IllegalArgumentException("Empty item input");
            inputs.add(new DirectInput(key::equals, stack.getCount(), List.of(stack.copyWithCount(1)), List.of()));
            return this;
        }

        public Builder itemInput(String itemId, long amount) {
            inputs.add(new ItemIdInput(ResourceLocation.parse(Objects.requireNonNull(itemId, "itemId")), amount));
            return this;
        }

        public Builder itemTagInput(String tagId, long amount) {
            String normalized = Objects.requireNonNull(tagId, "tagId");
            if (normalized.startsWith("#")) normalized = normalized.substring(1);
            inputs.add(new ItemTagInput(TagKey.create(Registries.ITEM, ResourceLocation.parse(normalized)), amount));
            return this;
        }

        public Builder itemTagInput(TagKey<Item> tag, long amount) {
            inputs.add(new ItemTagInput(tag, amount));
            return this;
        }

        public Builder fluidInput(Fluid fluid, long amount) {
            Objects.requireNonNull(fluid, "fluid");
            if (fluid == Fluids.EMPTY) throw new IllegalArgumentException("Empty fluid input");
            var key = AEFluidKey.of(fluid);
            if (key == null) throw new IllegalArgumentException("Empty fluid input");
            inputs.add(new DirectInput(key::equals, amount, List.of(), List.of(new FluidStack(fluid, 1))));
            return this;
        }

        public Builder fluidInput(FluidStack stack) {
            Objects.requireNonNull(stack, "stack");
            if (stack.isEmpty()) throw new IllegalArgumentException("Empty fluid input");
            var key = AEFluidKey.of(stack);
            if (key == null) throw new IllegalArgumentException("Empty fluid input");
            inputs.add(new DirectInput(key::equals, stack.getAmount(), List.of(), List.of(stack.copyWithAmount(1))));
            return this;
        }

        public Builder fluidInput(FluidIngredient ingredient, long amount) {
            Objects.requireNonNull(ingredient, "ingredient");
            var samples = java.util.Arrays.stream(ingredient.getStacks())
                    .filter(s -> !s.isEmpty())
                    .map(s -> s.copyWithAmount(1))
                    .toList();
            inputs.add(new DirectInput(
                    key -> key instanceof AEFluidKey fluid && ingredient.test(fluid.toStack(1)),
                    amount, List.of(), samples));
            return this;
        }

        public Builder fluidInput(SizedFluidIngredient ingredient) {
            Objects.requireNonNull(ingredient, "ingredient");
            return fluidInput(ingredient.ingredient(), ingredient.amount());
        }

        public Builder fluidInput(String fluidId, long amount) {
            inputs.add(new FluidIdInput(ResourceLocation.parse(Objects.requireNonNull(fluidId, "fluidId")), amount));
            return this;
        }

        public Builder fluidTagInput(String tagId, long amount) {
            String normalized = Objects.requireNonNull(tagId, "tagId");
            if (normalized.startsWith("#")) normalized = normalized.substring(1);
            inputs.add(new FluidTagInput(TagKey.create(Registries.FLUID, ResourceLocation.parse(normalized)), amount));
            return this;
        }

        public Builder fluidTagInput(TagKey<Fluid> tag, long amount) {
            inputs.add(new FluidTagInput(tag, amount));
            return this;
        }

        public Builder output(AEKey key, long amount) {
            outputs.add(new DirectOutput(key, amount));
            return this;
        }

        public Builder itemOutput(ItemLike item, long amount) {
            Objects.requireNonNull(item, "item");
            var key = AEItemKey.of(item);
            if (key == null) throw new IllegalArgumentException("Empty item output");
            outputs.add(new DirectOutput(key, amount));
            return this;
        }

        public Builder itemOutput(ItemStack stack) {
            Objects.requireNonNull(stack, "stack");
            if (stack.isEmpty()) throw new IllegalArgumentException("Empty item output");
            var key = AEItemKey.of(stack);
            if (key == null) throw new IllegalArgumentException("Empty item output");
            outputs.add(new DirectOutput(key, stack.getCount()));
            return this;
        }

        public Builder itemOutput(String itemId, long amount) {
            outputs.add(new ItemIdOutput(ResourceLocation.parse(Objects.requireNonNull(itemId, "itemId")), amount));
            return this;
        }

        public Builder fluidOutput(Fluid fluid, long amount) {
            Objects.requireNonNull(fluid, "fluid");
            if (fluid == Fluids.EMPTY) throw new IllegalArgumentException("Empty fluid output");
            var key = AEFluidKey.of(fluid);
            if (key == null) throw new IllegalArgumentException("Empty fluid output");
            outputs.add(new DirectOutput(key, amount));
            return this;
        }

        public Builder fluidOutput(FluidStack stack) {
            Objects.requireNonNull(stack, "stack");
            if (stack.isEmpty()) throw new IllegalArgumentException("Empty fluid output");
            var key = AEFluidKey.of(stack);
            if (key == null) throw new IllegalArgumentException("Empty fluid output");
            outputs.add(new DirectOutput(key, stack.getAmount()));
            return this;
        }

        public Builder fluidOutput(String fluidId, long amount) {
            outputs.add(new FluidIdOutput(ResourceLocation.parse(Objects.requireNonNull(fluidId, "fluidId")), amount));
            return this;
        }

        /** Base FE cost per operation before the factory's configured energy multiplier. */
        public Builder energy(long energy) {
            if (energy < 0) throw new IllegalArgumentException("Energy cannot be negative: " + energy);
            this.energy = energy;
            return this;
        }

        /** Set high-voltage lightning cost per operation. */
        public Builder highVoltage(long amount) {
            if (amount < 0) throw new IllegalArgumentException("High voltage cost cannot be negative: " + amount);
            this.highVoltage = amount;
            return this;
        }

        /** Set extreme high-voltage lightning cost per operation (supports 4 HV -> 1 EHV substitution). */
        public Builder extremeHighVoltage(long amount) {
            if (amount < 0) throw new IllegalArgumentException("Extreme high voltage cost cannot be negative: " + amount);
            this.extremeHighVoltage = amount;
            return this;
        }

        /** Set both high-voltage and extreme high-voltage lightning costs per operation. */
        public Builder lightning(long highVoltage, long extremeHighVoltage) {
            return highVoltage(highVoltage).extremeHighVoltage(extremeHighVoltage);
        }

        /** Set lightning cost using {@link LightningTier}. */
        public Builder lightning(LightningTier tier, long amount) {
            Objects.requireNonNull(tier, "tier");
            return tier == LightningTier.EXTREME_HIGH_VOLTAGE
                    ? lightning(0, amount)
                    : lightning(amount, 0);
        }

        /** Set lightning cost by tier name ("high_voltage" / "extreme_high_voltage", KubeJS-friendly). */
        public Builder lightning(String tierName, long amount) {
            return lightning(LightningTier.fromSerializedName(tierName), amount);
        }

        public LargeFactoryRecipeDefinition build() {
            return new LargeFactoryRecipeDefinition(
                    id, inputs, outputs, energy, highVoltage, extremeHighVoltage);
        }
    }
}
