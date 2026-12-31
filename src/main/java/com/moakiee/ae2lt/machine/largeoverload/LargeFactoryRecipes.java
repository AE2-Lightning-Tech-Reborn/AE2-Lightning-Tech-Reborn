package com.moakiee.ae2lt.machine.largeoverload;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.lang.ref.WeakReference;
import java.util.WeakHashMap;
import net.minecraft.world.item.crafting.RecipeType;

import appeng.api.config.PowerUnit;
import appeng.api.stacks.AEFluidKey;
import appeng.api.stacks.AEItemKey;
import appeng.api.stacks.AEKey;
import com.moakiee.ae2lt.machine.crystalcatalyzer.recipe.CrystalCatalyzerRecipe;
import com.moakiee.ae2lt.machine.firmament.recipe.FirmamentConversionRecipe;
import com.moakiee.ae2lt.machine.lightningassembly.recipe.LightningAssemblyRecipe;
import com.moakiee.ae2lt.machine.lightningchamber.recipe.LightningSimulationRecipe;
import com.moakiee.ae2lt.machine.overloadfactory.recipe.OverloadProcessingRecipeCatalog;
import com.moakiee.ae2lt.me.key.LightningKey;
import com.mojang.logging.LogUtils;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.RecipeManager;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.crafting.SizedIngredient;
import net.neoforged.neoforge.event.TagsUpdatedEvent;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.crafting.SizedFluidIngredient;

import static com.moakiee.ae2lt.machine.largeoverload.LargeFactoryRecipeAccess.Process.*;

/** Factory-local adapters. Optional mods are inspected only for explicitly supported exact recipe classes. */
@EventBusSubscriber(modid = "ae2lt")
public final class LargeFactoryRecipes {
    private static final Map<RecipeManager, Snapshot> CACHE = new WeakHashMap<>();
    private static WeakReference<RecipeManager> lastManager;
    private static Snapshot lastSnapshot;
    private static long generation;
    public record Snapshot(Collection<RecipeHolder<?>> sources, long generation, double aeToFE, double nativeMultiplier,
            List<LargeFactoryRecipe> recipes, Map<AEKey, List<LargeFactoryRecipe>> byOutput, List<LargeFactoryRecipe> catalysts) {
        public List<LargeFactoryRecipe> candidates(AEKey output) { return byOutput.getOrDefault(output, List.of()); }
    }
    private LargeFactoryRecipes() { }

    @SubscribeEvent
    public static void tagsUpdated(TagsUpdatedEvent event) {
        if (event.getUpdateCause() == TagsUpdatedEvent.UpdateCause.SERVER_DATA_LOAD) {
            invalidate();
        }
    }

    public static synchronized void invalidate() {
        CACHE.clear();
        lastManager = null;
        lastSnapshot = null;
        generation++;
    }

    public static synchronized boolean isCurrent(RecipeManager manager, long expectedGeneration) {
        var cached = lookup(manager);
        if (cached == null || cached.generation() != expectedGeneration) return false;
        return cached.sources() == manager.getRecipes()
                && cached.aeToFE() == PowerUnit.AE.convertTo(PowerUnit.FE, 1)
                && cached.nativeMultiplier() == appeng.api.config.PowerMultiplier.CONFIG.multiplier;
    }

    private static Snapshot lookup(RecipeManager manager) {
        var ref = lastManager;
        if (ref != null) {
            var current = ref.get();
            if (current == manager) return lastSnapshot;
            if (current == null) {
                lastManager = null;
                lastSnapshot = null;
            }
        }
        return CACHE.get(manager);
    }

    public static synchronized Snapshot get(RecipeManager manager) {
        var old = lookup(manager);
        double aeToFE = PowerUnit.AE.convertTo(PowerUnit.FE, 1);
        double nativeMultiplier = appeng.api.config.PowerMultiplier.CONFIG.multiplier;
        if (old != null && old.sources() == manager.getRecipes() && old.aeToFE() == aeToFE
                && old.nativeMultiplier() == nativeMultiplier) {
            if (lastManager == null || lastManager.get() != manager) {
                lastManager = new WeakReference<>(manager);
            }
            lastSnapshot = old;
            return old;
        }
        var result = new ArrayList<LargeFactoryRecipe>();
        for (var holder : OverloadProcessingRecipeCatalog.recipes(manager)) {
            try {
                var r = holder.value();
                var inputs = new ArrayList<LargeFactoryRecipe.Requirement>();
                r.itemInputs().forEach(i -> inputs.add(item(i.ingredient(), i.count())));
                if (r.inputFluidAmount() > 0) {
                    var alternatives = new ArrayList<AEFluidKey>();
                    for (var fluidStack : r.fluidInputAlternatives()) {
                        if (fluidStack != null && !fluidStack.isEmpty()) {
                            var key = AEFluidKey.of(fluidStack);
                            if (key != null) alternatives.add(key);
                        }
                    }
                    if (alternatives.isEmpty()) continue;
                    var acceptedFluids = List.copyOf(alternatives);
                    inputs.add(new LargeFactoryRecipe.Requirement(k -> k instanceof AEFluidKey fluid
                            && acceptedFluids.contains(fluid), r.inputFluidAmount()));
                }
                var outputs = outputs(r.itemResults(), r.fluidResult());
                if (inputs.isEmpty() || outputs.isEmpty()) continue;
                var original = manager.byKey(holder.id()).orElse(null);
                var process = original != null && original.value() instanceof com.moakiee.ae2lt.machine.overloadfactory.recipe.OverloadProcessingRecipe
                        ? OVERLOAD : REACTION;
                result.add(new LargeFactoryRecipe(holder.id().identifier(), process, inputs, outputs, r.totalEnergy(),
                        LargeFactoryLightningCost.ordinary(r.lightningTier(), r.lightningCost()), null));
            } catch (RuntimeException failure) {
                LogUtils.getLogger().warn("Large overload factory skipped unsupported recipe {}: {}", holder.id(), failure.toString());
            }
        }
        var processByType = new IdentityHashMap<RecipeType<?>, LargeFactoryRecipeAccess.Process>();
        for (var process : LargeFactoryRecipeAccess.Process.values()) {
            if (process.base() || !LargeFactoryProcessRegistry.isRegistered(process.type())) continue;
            var type = BuiltInRegistries.RECIPE_TYPE.getValue(process.type());
            if (type != null) processByType.put(type, process);
        }
        var externalAdaptersByType = new IdentityHashMap<RecipeType<?>, List<LargeFactoryProcessRegistry.AdapterBinding>>();
        for (var entry : LargeFactoryProcessRegistry.adapterBindingsSnapshot().entrySet()) {
            var type = BuiltInRegistries.RECIPE_TYPE.getValue(entry.getKey());
            if (type != null) externalAdaptersByType.put(type, entry.getValue());
        }
        for (var holder : manager.getRecipes()) {
            var recipeType = holder.value().getType();
            var process = processByType.get(recipeType);
            if (process != null) {
                try {
                    var view = convert(holder, process);
                    if (view != null) result.add(view);
                } catch (ReflectiveOperationException | RuntimeException failure) {
                    LogUtils.getLogger().warn("Large overload factory skipped unsupported recipe {}: {}", holder.id(), failure.toString());
                }
            }
            var adapters = externalAdaptersByType.get(recipeType);
            if (adapters != null) {
                for (var binding : adapters) {
                    try {
                        var definition = binding.adapter().adapt(holder, manager);
                        if (definition != null) {
                            var view = convertDefinition(binding.processId(), definition);
                            if (view != null) result.add(view);
                        }
                    } catch (RuntimeException failure) {
                        LogUtils.getLogger().warn("Large overload factory external adapter {} skipped recipe {}: {}",
                                binding.processId(), holder.id(), failure.toString());
                    }
                }
            }
        }
        for (var definition : com.moakiee.ae2lt.arc.recipe.ArcRecipeIndex.get(manager).orders()) {
            var view = convertDefinition(com.moakiee.ae2lt.arc.recipe.ArcFactoryOrders.PROCESS, definition);
            if (view != null) result.add(view);
        }
        for (var entry : LargeFactoryProcessRegistry.customRecipesSnapshot()) {
            try {
                var view = convertDefinition(entry.getKey(), entry.getValue());
                if (view != null) result.add(view);
            } catch (RuntimeException failure) {
                LogUtils.getLogger().warn("Large overload factory skipped custom recipe {} under {}: {}",
                        entry.getValue().id(), entry.getKey(), failure.toString());
            }
        }
        result.sort(Comparator.comparingInt((LargeFactoryRecipe r) -> {
                    var builtIn = r.process();
                    return builtIn != null ? builtIn.ordinal() : LargeFactoryRecipeAccess.Process.values().length;
                })
                .thenComparing(r -> r.processId().toString())
                .thenComparing(r -> r.id().toString()));
        var byOutput = new java.util.HashMap<AEKey, List<LargeFactoryRecipe>>();
        for (var recipe : result) for (var key : recipe.outputs().keySet())
            byOutput.computeIfAbsent(key, ignored -> new ArrayList<>()).add(recipe);
        byOutput.replaceAll((key, candidates) -> List.copyOf(candidates));
        var snapshot = new Snapshot(manager.getRecipes(), ++generation, aeToFE, nativeMultiplier, List.copyOf(result), Map.copyOf(byOutput),
                result.stream().filter(r -> r.catalyst() != null).toList());
        CACHE.put(manager, snapshot);
        lastManager = new WeakReference<>(manager);
        lastSnapshot = snapshot;
        return snapshot;
    }

    private static LargeFactoryRecipe convert(RecipeHolder<?> holder, LargeFactoryRecipeAccess.Process process) throws ReflectiveOperationException {
        var r = holder.value();
        var inputs = new ArrayList<LargeFactoryRecipe.Requirement>();
        Map<AEKey, Long> outputs;
        long energy;
        var lightning = LargeFactoryLightningCost.ordinary(LightningKey.Tier.HIGH_VOLTAGE, 0);
        java.util.function.Predicate<ItemStack> catalyst = null;
        if (r instanceof LightningSimulationRecipe recipe) {
            recipe.inputs().forEach(i -> inputs.add(item(i.ingredient(), i.count())));
            outputs = outputs(List.of(recipe.getResultStack()), FluidStack.EMPTY);
            energy = recipe.totalEnergy();
            lightning = LargeFactoryLightningCost.ordinary(recipe.lightningTier(), recipe.lightningCost());
        } else if (r instanceof LightningAssemblyRecipe recipe) {
            recipe.inputs().forEach(i -> inputs.add(item(i.ingredient(), i.count())));
            outputs = outputs(List.of(recipe.getResultStack()), FluidStack.EMPTY);
            energy = recipe.totalEnergy();
            lightning = LargeFactoryLightningCost.ordinary(recipe.lightningTier(), recipe.lightningCost());
        } else if (r instanceof FirmamentConversionRecipe recipe) {
            recipe.inputs().forEach(i -> inputs.add(item(i.ingredient(), i.count())));
            outputs = outputs(recipe.getResultStacks(), FluidStack.EMPTY);
            energy = 0;
            lightning = LargeFactoryLightningCost.FIRMAMENT;
        } else if (r instanceof CrystalCatalyzerRecipe recipe) {
            var fluid = recipe.fluidInput();
            if (!fluid.isEmpty()) inputs.add(exact(AEFluidKey.of(fluid), fluid.getAmount()));
            outputs = outputs(List.of(recipe.getOutputTemplate()), FluidStack.EMPTY);
            energy = recipe.energyPerCycle();
            lightning = LargeFactoryLightningCost.ordinary(recipe.lightningTier(), recipe.lightningCost());
            catalyst = recipe::catalystMatches;
        } else if (process.type().getNamespace().equals("ae2cs")) {
            var recipe = CrystalScienceRecipe.read(process, r);
            for (var input : recipe.inputs()) inputs.add(sized(input));
            if (recipe.fluidInput() != null) inputs.add(fluid(recipe.fluidInput()));
            outputs = outputs(recipe.outputs(), recipe.fluidOutput());
            energy = aeEnergyToFE(recipe.energyAE(), false);
        } else {
            String expected = switch (process) {
                case INTEGRATED_WORKSTATION -> "cn.dancingsnow.neoecoae.recipe.IntegratedWorkingStationRecipe";
                case CRYSTAL_ASSEMBLER -> "com.glodblock.github.extendedae.recipe.CrystalAssemblerRecipe";
                default -> "";
            };
            if (!r.getClass().getName().equals(expected)) throw new IllegalArgumentException("unrecognized recipe implementation");
            if (process == INTEGRATED_WORKSTATION) {
                for (Object value : (List<?>) call(r, "inputItems")) inputs.add(sized((SizedIngredient) value));
                var fluid = unpackFluidIngredient(call(r, "inputFluid"));
                if (fluid != null && fluid.amount() > 0) inputs.add(fluid(fluid));
                outputs = outputs(List.of(unpackItemStack(call(r, "itemOutput"))), (FluidStack) call(r, "fluidOutput"));
                energy = aeEnergyToFE(((Number) call(r, "energy")).longValue(), true);
            } else if (process == CRYSTAL_ASSEMBLER) {
                for (Object value : (List<?>) call(r, "getInputs")) {
                    inputs.add(item((Ingredient) call(value, "getIngredient"), ((Number) call(value, "getAmount")).longValue()));
                }
                var fluid = call(r, "getFluid");
                if (fluid != null) inputs.add(fluid(new SizedFluidIngredient(
                        (net.neoforged.neoforge.fluids.crafting.FluidIngredient) call(fluid, "getIngredient"),
                        ((Number) call(fluid, "getAmount")).intValue())));
                outputs = outputs(List.of(unpackItemStack(r.getClass().getField("output").get(r))), FluidStack.EMPTY);
                long recipeEnergy = readLongField(r, "energy", 2_000L);
                energy = aeEnergyToFE(recipeEnergy, true);
            } else {
                return null;
            }
        }
        if (inputs.isEmpty() || outputs.isEmpty()) {
            return null;
        }
        return new LargeFactoryRecipe(holder.id().identifier(), process, inputs, outputs, energy, lightning, catalyst);
    }

    static LargeFactoryRecipe convertDefinition(
            Identifier processId,
            com.moakiee.ae2lt.api.largefactory.LargeFactoryRecipeDefinition definition) {
        var inputs = new ArrayList<LargeFactoryRecipe.Requirement>(definition.inputs().size());
        for (var input : definition.inputs()) {
            var matcher = input.resolveMatcher();
            if (matcher == null) {
                LogUtils.getLogger().warn("Large overload factory skipped recipe {} due to unresolved input {}",
                        definition.id(), input);
                return null;
            }
            inputs.add(new LargeFactoryRecipe.Requirement(matcher, input.amount()));
        }
        var outputs = new LinkedHashMap<AEKey, Long>();
        for (var output : definition.outputs()) {
            var key = output.resolveKey();
            if (key == null) {
                LogUtils.getLogger().warn("Large overload factory skipped recipe {} due to unresolved output {}",
                        definition.id(), output);
                return null;
            }
            LargeFactoryAmounts.add(outputs, key, output.amount());
        }
        if (inputs.isEmpty() || outputs.isEmpty()) {
            return null;
        }
        boolean firmament = LargeFactoryProcessRegistry.isFirmamentProcess(processId);
        long energy = firmament ? 0 : definition.energy();
        var lightning = firmament
                ? LargeFactoryLightningCost.FIRMAMENT
                : (definition.highVoltage() == 0 && definition.extremeHighVoltage() == 0
                        ? new LargeFactoryLightningCost(1, 0)
                        : new LargeFactoryLightningCost(definition.highVoltage(), definition.extremeHighVoltage()));
        return new LargeFactoryRecipe(
                definition.id(), processId, inputs, outputs, energy, lightning, null);
    }

    private static Object call(Object receiver, String name) throws ReflectiveOperationException {
        return receiver.getClass().getMethod(name).invoke(receiver);
    }
    private static ItemStack unpackItemStack(Object value) {
        if (value instanceof ItemStack stack) return stack;
        if (value instanceof net.minecraft.world.item.ItemStackTemplate template) return template.create();
        return ItemStack.EMPTY;
    }
    private static SizedFluidIngredient unpackFluidIngredient(Object value) {
        if (value instanceof java.util.Optional<?> optional) {
            return optional.orElse(null) instanceof SizedFluidIngredient sfi ? sfi : null;
        }
        return value instanceof SizedFluidIngredient sfi ? sfi : null;
    }
    private static long readLongField(Object receiver, String name, long fallback) {
        try {
            Object value = receiver.getClass().getField(name).get(receiver);
            return value instanceof Number n ? n.longValue() : fallback;
        } catch (ReflectiveOperationException ignored) {
            return fallback;
        }
    }
    private static long aeEnergyToFE(long amount, boolean nativeConfigMultiplier) {
        // NeoECO/EAE extract with CONFIG; Crystal Science consumes unmultiplied AE from its own buffer.
        double ae = nativeConfigMultiplier ? appeng.api.config.PowerMultiplier.CONFIG.multiply(amount) : amount;
        double fe = PowerUnit.AE.convertTo(PowerUnit.FE, ae);
        if (amount < 0 || !Double.isFinite(fe) || fe < 0 || fe >= 0x1p63) throw new ArithmeticException("AE recipe cost exceeds finite FE range");
        return (long) Math.ceil(fe);
    }
    private static LargeFactoryRecipe.Requirement sized(SizedIngredient ingredient) {
        return item(ingredient.ingredient(), ingredient.count());
    }
    private static LargeFactoryRecipe.Requirement item(Ingredient ingredient, long count) {
        return new LargeFactoryRecipe.Requirement(k -> k instanceof AEItemKey item && ingredient.test(item.toStack()), count);
    }
    private static LargeFactoryRecipe.Requirement fluid(SizedFluidIngredient ingredient) {
        return new LargeFactoryRecipe.Requirement(k -> k instanceof AEFluidKey fluid
                && ingredient.ingredient().test(fluid.toStack(1)), ingredient.amount());
    }
    private static LargeFactoryRecipe.Requirement exact(AEKey key, long amount) {
        return new LargeFactoryRecipe.Requirement(key::equals, amount);
    }
    private static Map<AEKey, Long> outputs(List<ItemStack> items, FluidStack fluid) {
        var result = new LinkedHashMap<AEKey, Long>();
        for (var item : items) if (!item.isEmpty()) LargeFactoryAmounts.add(result, AEItemKey.of(item), item.getCount());
        if (!fluid.isEmpty()) LargeFactoryAmounts.add(result, AEFluidKey.of(fluid), fluid.getAmount());
        return result;
    }
}
