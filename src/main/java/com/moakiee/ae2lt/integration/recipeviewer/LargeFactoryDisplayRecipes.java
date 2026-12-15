package com.moakiee.ae2lt.integration.recipeviewer;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.IdentityHashMap;
import java.util.List;

import appeng.api.config.PowerMultiplier;
import appeng.api.config.PowerUnit;
import appeng.api.stacks.AEFluidKey;
import appeng.api.stacks.AEItemKey;
import com.moakiee.ae2lt.api.largefactory.LargeFactoryRecipeDefinition;
import com.moakiee.ae2lt.machine.crystalcatalyzer.recipe.CrystalCatalyzerRecipe;
import com.moakiee.ae2lt.machine.firmament.recipe.FirmamentConversionRecipe;
import com.moakiee.ae2lt.machine.largeoverload.LargeFactoryConfig;
import com.moakiee.ae2lt.machine.largeoverload.LargeFactoryLightningCost;
import com.moakiee.ae2lt.machine.largeoverload.LargeFactoryProcessRegistry;
import com.moakiee.ae2lt.machine.largeoverload.LargeFactoryRecipeAccess;
import com.moakiee.ae2lt.machine.lightningassembly.recipe.LightningAssemblyRecipe;
import com.moakiee.ae2lt.machine.lightningchamber.recipe.LightningSimulationRecipe;
import com.moakiee.ae2lt.machine.overloadfactory.recipe.OverloadProcessingRecipe;
import com.moakiee.ae2lt.machine.overloadfactory.recipe.OverloadProcessingRecipeCatalog;
import com.moakiee.ae2lt.me.key.LightningKey;
import com.mojang.logging.LogUtils;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.RecipeManager;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.level.material.Fluids;
import net.neoforged.neoforge.common.crafting.SizedIngredient;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.crafting.SizedFluidIngredient;

import static com.moakiee.ae2lt.machine.largeoverload.LargeFactoryRecipeAccess.Process.*;

/**
 * Builds the unified JEI/EMI recipe catalog for the Large Overload Processing Factory,
 * covering all built-in processes as well as external RecipeType adapters and custom recipes.
 */
public final class LargeFactoryDisplayRecipes {
    private LargeFactoryDisplayRecipes() {
    }

    public static List<LargeFactoryDisplayRecipe> collect(RecipeManager manager) {
        var result = new ArrayList<LargeFactoryDisplayRecipe>();

        // 1. Base overload processing + borrowed AdvancedAE reaction recipes.
        for (var holder : OverloadProcessingRecipeCatalog.recipes(manager)) {
            try {
                var r = holder.value();
                var inputs = new ArrayList<LargeFactoryDisplayRecipe.DisplayInput>();
                for (var in : r.itemInputs()) {
                    addItemInput(inputs, in.ingredient(), in.count());
                }
                if (r.inputFluidAmount() > 0) {
                    var fluids = new ArrayList<FluidStack>();
                    for (var f : r.fluidInputAlternatives()) {
                        if (f != null && !f.isEmpty()) fluids.add(f.copyWithAmount(r.inputFluidAmount()));
                    }
                    if (fluids.isEmpty()) continue;
                    inputs.add(new LargeFactoryDisplayRecipe.FluidInput(fluids, r.inputFluidAmount()));
                }
                var outputs = buildOutputs(r.itemResults(), r.fluidResult());
                if (inputs.isEmpty() || outputs.isEmpty()) continue;
                var original = manager.byKey(holder.id()).orElse(null);
                var process = original != null && original.value() instanceof OverloadProcessingRecipe
                        ? OVERLOAD : REACTION;
                var lightning = LargeFactoryLightningCost.ordinary(r.lightningTier(), r.lightningCost());
                result.add(makeDisplay(holder.id(), process.type(), inputs, outputs,
                        r.totalEnergy(), lightning.highVoltage(), lightning.extremeHighVoltage(), List.of()));
            } catch (RuntimeException failure) {
                LogUtils.getLogger().warn("Large factory viewer skipped recipe {}: {}", holder.id(), failure.toString());
            }
        }

        // 2. Built-in process-core & firmament recipes + external RecipeType adapters.
        var processByType = new IdentityHashMap<RecipeType<?>, LargeFactoryRecipeAccess.Process>();
        for (var process : LargeFactoryRecipeAccess.Process.values()) {
            if (process.base()) continue;
            var type = BuiltInRegistries.RECIPE_TYPE.get(process.type());
            if (type != null) processByType.put(type, process);
        }
        var externalAdapters = new IdentityHashMap<RecipeType<?>, List<LargeFactoryProcessRegistry.AdapterBinding>>();
        for (var entry : LargeFactoryProcessRegistry.adapterBindingsSnapshot().entrySet()) {
            var type = BuiltInRegistries.RECIPE_TYPE.get(entry.getKey());
            if (type != null) externalAdapters.put(type, entry.getValue());
        }
        for (var holder : manager.getRecipes()) {
            var recipeType = holder.value().getType();
            var builtIn = processByType.get(recipeType);
            if (builtIn != null) {
                try {
                    var view = convertBuiltIn(holder, builtIn);
                    if (view != null) result.add(view);
                } catch (ReflectiveOperationException | RuntimeException failure) {
                    LogUtils.getLogger().warn("Large factory viewer skipped recipe {}: {}", holder.id(), failure.toString());
                }
            }
            var adapters = externalAdapters.get(recipeType);
            if (adapters != null) {
                for (var binding : adapters) {
                    try {
                        var def = binding.adapter().adapt(holder, manager);
                        if (def != null) {
                            var view = convertDefinition(binding.processId(), def);
                            if (view != null) result.add(view);
                        }
                    } catch (RuntimeException failure) {
                        LogUtils.getLogger().warn("Large factory viewer external adapter {} skipped {}: {}",
                                binding.processId(), holder.id(), failure.toString());
                    }
                }
            }
        }

        // 3. Process-bound custom recipes registered via LargeFactoryApi.addRecipe.
        for (var entry : LargeFactoryProcessRegistry.customRecipesSnapshot()) {
            try {
                var view = convertDefinition(entry.getKey(), entry.getValue());
                if (view != null) result.add(view);
            } catch (RuntimeException failure) {
                LogUtils.getLogger().warn("Large factory viewer skipped custom recipe {}: {}",
                        entry.getValue().id(), failure.toString());
            }
        }

        result.sort(Comparator.comparingInt((LargeFactoryDisplayRecipe r) -> {
                    var builtIn = LargeFactoryRecipeAccess.builtInProcess(r.processId());
                    return builtIn != null ? builtIn.ordinal() : LargeFactoryRecipeAccess.Process.values().length;
                })
                .thenComparing(r -> r.processId().toString())
                .thenComparing(r -> r.sourceId().toString()));
        return List.copyOf(result);
    }

    private static LargeFactoryDisplayRecipe convertBuiltIn(
            RecipeHolder<?> holder, LargeFactoryRecipeAccess.Process process) throws ReflectiveOperationException {
        var r = holder.value();
        var inputs = new ArrayList<LargeFactoryDisplayRecipe.DisplayInput>();
        List<LargeFactoryDisplayRecipe.DisplayOutput> outputs;
        long energy;
        var lightning = LargeFactoryLightningCost.ordinary(LightningKey.Tier.HIGH_VOLTAGE, 0);
        List<ItemStack> catalysts = List.of();

        if (r instanceof LightningSimulationRecipe recipe) {
            for (var i : recipe.inputs()) addItemInput(inputs, i.ingredient(), i.count());
            outputs = buildOutputs(List.of(recipe.getResultStack()), FluidStack.EMPTY);
            energy = recipe.totalEnergy();
            lightning = LargeFactoryLightningCost.ordinary(recipe.lightningTier(), recipe.lightningCost());
        } else if (r instanceof LightningAssemblyRecipe recipe) {
            for (var i : recipe.inputs()) addItemInput(inputs, i.ingredient(), i.count());
            outputs = buildOutputs(List.of(recipe.getResultStack()), FluidStack.EMPTY);
            energy = recipe.totalEnergy();
            lightning = LargeFactoryLightningCost.ordinary(recipe.lightningTier(), recipe.lightningCost());
        } else if (r instanceof FirmamentConversionRecipe recipe) {
            for (var i : recipe.inputs()) addItemInput(inputs, i.ingredient(), i.count());
            outputs = buildOutputs(recipe.getResultStacks(), FluidStack.EMPTY);
            energy = 0;
            lightning = LargeFactoryLightningCost.FIRMAMENT;
        } else if (r instanceof CrystalCatalyzerRecipe recipe) {
            var fluid = recipe.fluidInput();
            if (!fluid.isEmpty()) {
                inputs.add(new LargeFactoryDisplayRecipe.FluidInput(List.of(fluid), fluid.getAmount()));
            }
            outputs = buildOutputs(List.of(recipe.getOutputTemplate()), FluidStack.EMPTY);
            energy = recipe.energyPerCycle();
            lightning = LargeFactoryLightningCost.ordinary(recipe.lightningTier(), recipe.lightningCost());
            catalysts = recipe.catalyst()
                    .map(ing -> expandItems(ing, Math.max(1, recipe.catalystCount())))
                    .orElse(List.of());
        } else {
            String expected = switch (process) {
                case INTEGRATED_WORKSTATION -> "cn.dancingsnow.neoecoae.recipe.IntegratedWorkingStationRecipe";
                case CRYSTAL_AGGREGATOR -> "io.github.lounode.ae2cs.common.recipe.crystal_aggregator.CrystalAggregatorRecipe";
                case CRYSTAL_PULVERIZER -> "io.github.lounode.ae2cs.common.recipe.crystal_pulverizer.CrystalPulverizerRecipe";
                case CIRCUIT_ETCHER -> "io.github.lounode.ae2cs.common.recipe.circuit_etcher.CircuitEtcherRecipe";
                case CRYSTAL_ASSEMBLER -> "com.glodblock.github.extendedae.recipe.CrystalAssemblerRecipe";
                default -> "";
            };
            if (!r.getClass().getName().equals(expected)) return null;
            if (process == INTEGRATED_WORKSTATION) {
                for (Object value : (List<?>) call(r, "inputItems")) {
                    var sized = (SizedIngredient) value;
                    addItemInput(inputs, sized.ingredient(), sized.count());
                }
                var fluid = (SizedFluidIngredient) call(r, "inputFluid");
                if (fluid != null && fluid.amount() > 0) addFluidInput(inputs, fluid);
                outputs = buildOutputs(List.of((ItemStack) call(r, "itemOutput")), (FluidStack) call(r, "fluidOutput"));
                energy = aeEnergyToFE(((Number) call(r, "energy")).longValue(), true);
            } else if (process == CRYSTAL_ASSEMBLER) {
                for (Object value : (List<?>) call(r, "getInputs")) {
                    addItemInput(inputs, (Ingredient) call(value, "getIngredient"), ((Number) call(value, "getAmount")).longValue());
                }
                var fluid = call(r, "getFluid");
                if (fluid != null) {
                    addFluidInput(inputs, new SizedFluidIngredient(
                            (net.neoforged.neoforge.fluids.crafting.FluidIngredient) call(fluid, "getIngredient"),
                            ((Number) call(fluid, "getAmount")).intValue()));
                }
                outputs = buildOutputs(List.of((ItemStack) r.getClass().getField("output").get(r)), FluidStack.EMPTY);
                energy = aeEnergyToFE(2_000, true);
            } else {
                if (process == CRYSTAL_PULVERIZER) {
                    var sized = (SizedIngredient) call(r, "input");
                    addItemInput(inputs, sized.ingredient(), sized.count());
                } else {
                    for (Object value : (List<?>) call(r, "required")) {
                        var sized = (SizedIngredient) value;
                        addItemInput(inputs, sized.ingredient(), sized.count());
                    }
                }
                outputs = buildOutputs(List.of((ItemStack) call(r, "result")), FluidStack.EMPTY);
                energy = aeEnergyToFE(((Number) call(r, "energyCost")).longValue(), false);
            }
        }
        if (inputs.isEmpty() || outputs.isEmpty()) return null;
        return makeDisplay(holder.id(), process.type(), inputs, outputs,
                energy, lightning.highVoltage(), lightning.extremeHighVoltage(), catalysts);
    }

    public static LargeFactoryDisplayRecipe convertDefinition(
            ResourceLocation processId, LargeFactoryRecipeDefinition def) {
        var inputs = new ArrayList<LargeFactoryDisplayRecipe.DisplayInput>();
        for (var entry : def.inputs()) {
            long amount = entry.amount();
            int displayCount = clampInt(amount);
            if (entry instanceof LargeFactoryRecipeDefinition.ItemIdInput itemId) {
                if (!BuiltInRegistries.ITEM.containsKey(itemId.itemId())) return null;
                var stack = new ItemStack(BuiltInRegistries.ITEM.get(itemId.itemId()), displayCount);
                if (stack.isEmpty()) return null;
                inputs.add(new LargeFactoryDisplayRecipe.ItemInput(List.of(stack), amount));
            } else if (entry instanceof LargeFactoryRecipeDefinition.ItemTagInput tagInput) {
                var items = expandItems(Ingredient.of(tagInput.tag()), amount);
                if (items.isEmpty()) return null;
                inputs.add(new LargeFactoryDisplayRecipe.ItemInput(items, amount));
            } else if (entry instanceof LargeFactoryRecipeDefinition.FluidIdInput fluidId) {
                if (!BuiltInRegistries.FLUID.containsKey(fluidId.fluidId())) return null;
                var fluid = BuiltInRegistries.FLUID.get(fluidId.fluidId());
                if (fluid == Fluids.EMPTY) return null;
                inputs.add(new LargeFactoryDisplayRecipe.FluidInput(List.of(new FluidStack(fluid, displayCount)), amount));
            } else if (entry instanceof LargeFactoryRecipeDefinition.FluidTagInput fluidTag) {
                var fluids = new ArrayList<FluidStack>();
                BuiltInRegistries.FLUID.getTagOrEmpty(fluidTag.tag()).forEach(holder -> {
                    if (holder.value() != Fluids.EMPTY) fluids.add(new FluidStack(holder.value(), displayCount));
                });
                if (fluids.isEmpty()) return null;
                inputs.add(new LargeFactoryDisplayRecipe.FluidInput(fluids, amount));
            } else if (entry instanceof LargeFactoryRecipeDefinition.DirectInput direct) {
                if (!direct.displayItems().isEmpty()) {
                    var items = direct.displayItems().stream()
                            .filter(s -> !s.isEmpty())
                            .map(s -> s.copyWithCount(displayCount))
                            .toList();
                    if (!items.isEmpty()) inputs.add(new LargeFactoryDisplayRecipe.ItemInput(items, amount));
                } else if (!direct.displayFluids().isEmpty()) {
                    var fluids = direct.displayFluids().stream()
                            .filter(f -> !f.isEmpty())
                            .map(f -> f.copyWithAmount(displayCount))
                            .toList();
                    if (!fluids.isEmpty()) inputs.add(new LargeFactoryDisplayRecipe.FluidInput(fluids, amount));
                }
            }
        }
        var outputs = new ArrayList<LargeFactoryDisplayRecipe.DisplayOutput>();
        for (var entry : def.outputs()) {
            var key = entry.resolveKey();
            if (key == null) return null;
            long amount = entry.amount();
            int displayCount = clampInt(amount);
            if (key instanceof AEItemKey itemKey) {
                var stack = itemKey.toStack(displayCount);
                if (!stack.isEmpty()) outputs.add(new LargeFactoryDisplayRecipe.ItemOutput(stack, amount));
            } else if (key instanceof AEFluidKey fluidKey) {
                var stack = fluidKey.toStack(displayCount);
                if (!stack.isEmpty()) outputs.add(new LargeFactoryDisplayRecipe.FluidOutput(stack, amount));
            }
        }
        if (inputs.isEmpty() || outputs.isEmpty()) return null;
        boolean firmament = LargeFactoryProcessRegistry.isFirmamentProcess(processId);
        long hv = firmament ? 0 : (def.highVoltage() == 0 && def.extremeHighVoltage() == 0 ? 1 : def.highVoltage());
        long ehv = firmament ? 1 : def.extremeHighVoltage();
        return makeDisplay(def.id(), processId, inputs, outputs, firmament ? 0 : def.energy(), hv, ehv, List.of());
    }

    private static LargeFactoryDisplayRecipe makeDisplay(
            ResourceLocation sourceId,
            ResourceLocation processId,
            List<LargeFactoryDisplayRecipe.DisplayInput> inputs,
            List<LargeFactoryDisplayRecipe.DisplayOutput> outputs,
            long baseEnergy,
            long highVoltage,
            long extremeHighVoltage,
            List<ItemStack> catalysts) {
        String idPath = processId.getNamespace() + "/" + processId.getPath()
                + "/" + sourceId.getNamespace() + "/" + sourceId.getPath();
        long displayEnergy = LargeFactoryConfig.displayEnergy(processId, baseEnergy);
        ItemStack requiredCore = LargeFactoryProcessRegistry.displayCoreStack(processId);
        return new LargeFactoryDisplayRecipe(
                idPath, sourceId, processId, inputs, outputs,
                displayEnergy, highVoltage, extremeHighVoltage, requiredCore, catalysts);
    }

    private static void addItemInput(
            List<LargeFactoryDisplayRecipe.DisplayInput> out, Ingredient ingredient, long amount) {
        var stacks = expandItems(ingredient, amount);
        if (!stacks.isEmpty()) {
            out.add(new LargeFactoryDisplayRecipe.ItemInput(stacks, amount));
        }
    }

    private static void addFluidInput(
            List<LargeFactoryDisplayRecipe.DisplayInput> out, SizedFluidIngredient ingredient) {
        int amount = ingredient.amount();
        var stacks = Arrays.stream(ingredient.getFluids())
                .filter(f -> !f.isEmpty())
                .map(f -> f.copyWithAmount(amount))
                .toList();
        if (!stacks.isEmpty()) {
            out.add(new LargeFactoryDisplayRecipe.FluidInput(stacks, amount));
        }
    }

    private static List<ItemStack> expandItems(Ingredient ingredient, long amount) {
        int count = clampInt(amount);
        return Arrays.stream(ingredient.getItems())
                .filter(s -> !s.isEmpty())
                .map(s -> s.copyWithCount(count))
                .toList();
    }

    private static List<LargeFactoryDisplayRecipe.DisplayOutput> buildOutputs(
            List<ItemStack> items, FluidStack fluid) {
        var out = new ArrayList<LargeFactoryDisplayRecipe.DisplayOutput>();
        for (var stack : items) {
            if (stack != null && !stack.isEmpty()) {
                out.add(new LargeFactoryDisplayRecipe.ItemOutput(stack, stack.getCount()));
            }
        }
        if (fluid != null && !fluid.isEmpty()) {
            out.add(new LargeFactoryDisplayRecipe.FluidOutput(fluid, fluid.getAmount()));
        }
        return out;
    }

    private static Object call(Object receiver, String name) throws ReflectiveOperationException {
        return receiver.getClass().getMethod(name).invoke(receiver);
    }

    private static long aeEnergyToFE(long amount, boolean nativeConfigMultiplier) {
        double ae = nativeConfigMultiplier ? PowerMultiplier.CONFIG.multiply(amount) : amount;
        double fe = PowerUnit.AE.convertTo(PowerUnit.FE, ae);
        if (amount < 0 || !Double.isFinite(fe) || fe < 0 || fe >= 0x1p63) {
            throw new ArithmeticException("AE recipe cost exceeds finite FE range");
        }
        return (long) Math.ceil(fe);
    }

    private static int clampInt(long amount) {
        return (int) Math.max(1L, Math.min(Integer.MAX_VALUE, amount));
    }
}
