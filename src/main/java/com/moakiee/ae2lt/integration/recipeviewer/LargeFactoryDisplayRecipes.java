package com.moakiee.ae2lt.integration.recipeviewer;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.IdentityHashMap;
import java.util.List;

import appeng.api.config.PowerMultiplier;
import appeng.api.config.PowerUnit;
import appeng.api.stacks.AEFluidKey;
import appeng.api.stacks.AEItemKey;
import appeng.api.stacks.AEKey;
import com.moakiee.ae2lt.api.largefactory.LargeFactoryRecipeDefinition;
import com.moakiee.ae2lt.machine.crystalcatalyzer.recipe.CrystalCatalyzerRecipe;
import com.moakiee.ae2lt.machine.firmament.recipe.FirmamentConversionRecipe;
import com.moakiee.ae2lt.machine.largeoverload.CrystalScienceRecipe;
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
import net.minecraft.resources.Identifier;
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
                    var fluids = new ArrayList<AEKey>();
                    for (var f : r.fluidInputAlternatives()) {
                        if (f != null && !f.isEmpty()) {
                            var key = AEFluidKey.of(f);
                            if (key != null) fluids.add(key);
                        }
                    }
                    if (fluids.isEmpty()) continue;
                    inputs.add(new LargeFactoryDisplayRecipe.DisplayInput(fluids, r.inputFluidAmount()));
                }
                var outputs = buildOutputs(r.itemResults(), r.fluidResult());
                if (inputs.isEmpty() || outputs.isEmpty()) continue;
                var original = manager.byKey(holder.id()).orElse(null);
                var process = original != null && original.value() instanceof OverloadProcessingRecipe
                        ? OVERLOAD : REACTION;
                var lightning = LargeFactoryLightningCost.ordinary(r.lightningTier(), r.lightningCost());
                result.add(makeDisplay(holder.id().identifier(), process.type(), inputs, outputs,
                        r.totalEnergy(), lightning.highVoltage(), lightning.extremeHighVoltage(), List.of()));
            } catch (RuntimeException failure) {
                LogUtils.getLogger().warn("Large factory viewer skipped recipe {}: {}", holder.id(), failure.toString());
            }
        }

        // 2. Built-in process-core & firmament recipes + external RecipeType adapters.
        var processByType = new IdentityHashMap<RecipeType<?>, LargeFactoryRecipeAccess.Process>();
        for (var process : LargeFactoryRecipeAccess.Process.values()) {
            if (process.base() || !LargeFactoryProcessRegistry.isRegistered(process.type())) continue;
            var type = BuiltInRegistries.RECIPE_TYPE.getValue(process.type());
            if (type != null) processByType.put(type, process);
        }
        var externalAdapters = new IdentityHashMap<RecipeType<?>, List<LargeFactoryProcessRegistry.AdapterBinding>>();
        for (var entry : LargeFactoryProcessRegistry.adapterBindingsSnapshot().entrySet()) {
            var type = BuiltInRegistries.RECIPE_TYPE.getValue(entry.getKey());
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
        for (var definition : com.moakiee.ae2lt.arc.recipe.ArcRecipeIndex.get(manager).orders()) {
            var view = convertDefinition(com.moakiee.ae2lt.arc.recipe.ArcFactoryOrders.PROCESS, definition);
            if (view != null) result.add(view);
        }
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
                var key = AEFluidKey.of(fluid);
                if (key != null) {
                    inputs.add(new LargeFactoryDisplayRecipe.DisplayInput(List.of(key), fluid.getAmount()));
                }
            }
            outputs = buildOutputs(List.of(recipe.getOutputTemplate()), FluidStack.EMPTY);
            energy = recipe.energyPerCycle();
            lightning = LargeFactoryLightningCost.ordinary(recipe.lightningTier(), recipe.lightningCost());
            catalysts = recipe.catalyst()
                    .map(ing -> expandItems(ing, Math.max(1, recipe.catalystCount())))
                    .orElse(List.of());
        } else if (process.type().getNamespace().equals("ae2cs")) {
            var recipe = CrystalScienceRecipe.read(process, r);
            for (var input : recipe.inputs()) addItemInput(inputs, input.ingredient(), input.count());
            if (recipe.fluidInput() != null) addFluidInput(inputs, recipe.fluidInput());
            if (inputs.size() != recipe.inputs().size() + (recipe.fluidInput() == null ? 0 : 1)) return null;
            outputs = buildOutputs(recipe.outputs(), recipe.fluidOutput());
            energy = aeEnergyToFE(recipe.energyAE(), false);
        } else {
            String expected = switch (process) {
                case INTEGRATED_WORKSTATION -> "cn.dancingsnow.neoecoae.recipe.IntegratedWorkingStationRecipe";
                case CRYSTAL_ASSEMBLER -> "com.glodblock.github.extendedae.recipe.CrystalAssemblerRecipe";
                default -> "";
            };
            if (!r.getClass().getName().equals(expected)) return null;
            if (process == INTEGRATED_WORKSTATION) {
                for (Object value : (List<?>) call(r, "inputItems")) {
                    var sized = (SizedIngredient) value;
                    addItemInput(inputs, sized.ingredient(), sized.count());
                }
                var fluid = unpackFluidIngredient(call(r, "inputFluid"));
                if (fluid != null && fluid.amount() > 0) addFluidInput(inputs, fluid);
                outputs = buildOutputs(List.of(unpackItemStack(call(r, "itemOutput"))), (FluidStack) call(r, "fluidOutput"));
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
                outputs = buildOutputs(List.of(unpackItemStack(r.getClass().getField("output").get(r))), FluidStack.EMPTY);
                energy = aeEnergyToFE(readLongField(r, "energy", 2_000L), true);
            } else {
                return null;
            }
        }
        if (inputs.isEmpty() || outputs.isEmpty()) return null;
        return makeDisplay(holder.id().identifier(), process.type(), inputs, outputs,
                energy, lightning.highVoltage(), lightning.extremeHighVoltage(), catalysts);
    }

    public static LargeFactoryDisplayRecipe convertDefinition(
            Identifier processId, LargeFactoryRecipeDefinition def) {
        var inputs = extractDefinitionInputs(def);
        if (inputs == null || inputs.isEmpty()) return null;
        var outputs = extractDefinitionOutputs(def);
        if (outputs == null || outputs.isEmpty()) return null;
        boolean firmament = LargeFactoryProcessRegistry.isFirmamentProcess(processId);
        long hv = firmament ? 0 : (def.highVoltage() == 0 && def.extremeHighVoltage() == 0 ? 1 : def.highVoltage());
        long ehv = firmament ? 1 : def.extremeHighVoltage();
        return makeDisplay(def.id(), processId, inputs, outputs, firmament ? 0 : def.energy(), hv, ehv, List.of());
    }

    public static List<LargeFactoryDisplayRecipe.DisplayInput> extractDefinitionInputs(
            LargeFactoryRecipeDefinition def) {
        var inputs = new ArrayList<LargeFactoryDisplayRecipe.DisplayInput>();
        for (var entry : def.inputs()) {
            long amount = entry.amount();
            if (entry instanceof LargeFactoryRecipeDefinition.ItemIdInput itemId) {
                if (!BuiltInRegistries.ITEM.containsKey(itemId.itemId())) return null;
                var key = AEItemKey.of(BuiltInRegistries.ITEM.getValue(itemId.itemId()));
                if (key == null) return null;
                inputs.add(new LargeFactoryDisplayRecipe.DisplayInput(List.of(key), amount));
            } else if (entry instanceof LargeFactoryRecipeDefinition.ItemTagInput tagInput) {
                var items = expandItemKeys(Ingredient.of(BuiltInRegistries.ITEM.getOrThrow(tagInput.tag())));
                if (items.isEmpty()) return null;
                inputs.add(new LargeFactoryDisplayRecipe.DisplayInput(items, amount));
            } else if (entry instanceof LargeFactoryRecipeDefinition.FluidIdInput fluidId) {
                if (!BuiltInRegistries.FLUID.containsKey(fluidId.fluidId())) return null;
                var fluid = BuiltInRegistries.FLUID.getValue(fluidId.fluidId());
                if (fluid == Fluids.EMPTY) return null;
                var key = AEFluidKey.of(fluid);
                if (key == null) return null;
                inputs.add(new LargeFactoryDisplayRecipe.DisplayInput(List.of(key), amount));
            } else if (entry instanceof LargeFactoryRecipeDefinition.FluidTagInput fluidTag) {
                var fluids = new ArrayList<AEKey>();
                BuiltInRegistries.FLUID.getTagOrEmpty(fluidTag.tag()).forEach(holder -> {
                    if (holder.value() != Fluids.EMPTY) {
                        var key = AEFluidKey.of(holder.value());
                        if (key != null) fluids.add(key);
                    }
                });
                if (fluids.isEmpty()) return null;
                inputs.add(new LargeFactoryDisplayRecipe.DisplayInput(fluids, amount));
            } else if (entry instanceof LargeFactoryRecipeDefinition.DirectInput direct) {
                if (!direct.displayKeys().isEmpty()) {
                    inputs.add(new LargeFactoryDisplayRecipe.DisplayInput(direct.displayKeys(), amount));
                } else if (!direct.displayItems().isEmpty()) {
                    var items = direct.displayItems().stream()
                            .filter(s -> !s.isEmpty())
                            .map(AEItemKey::of)
                            .filter(k -> k != null)
                            .map(k -> (AEKey) k)
                            .toList();
                    if (!items.isEmpty()) inputs.add(new LargeFactoryDisplayRecipe.DisplayInput(items, amount));
                } else if (!direct.displayFluids().isEmpty()) {
                    var fluids = direct.displayFluids().stream()
                            .filter(f -> !f.isEmpty())
                            .map(AEFluidKey::of)
                            .filter(k -> k != null)
                            .map(k -> (AEKey) k)
                            .toList();
                    if (!fluids.isEmpty()) inputs.add(new LargeFactoryDisplayRecipe.DisplayInput(fluids, amount));
                }
            }
        }
        return inputs;
    }

    public static List<LargeFactoryDisplayRecipe.DisplayOutput> extractDefinitionOutputs(
            LargeFactoryRecipeDefinition def) {
        var outputs = new ArrayList<LargeFactoryDisplayRecipe.DisplayOutput>();
        for (var entry : def.outputs()) {
            var key = entry.resolveKey();
            if (key == null) return null;
            outputs.add(new LargeFactoryDisplayRecipe.DisplayOutput(key, entry.amount()));
        }
        return outputs;
    }

    private static LargeFactoryDisplayRecipe makeDisplay(
            Identifier sourceId,
            Identifier processId,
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
        var keys = expandItemKeys(ingredient);
        if (!keys.isEmpty()) {
            out.add(new LargeFactoryDisplayRecipe.DisplayInput(keys, amount));
        }
    }

    private static void addFluidInput(
            List<LargeFactoryDisplayRecipe.DisplayInput> out, SizedFluidIngredient ingredient) {
        int amount = ingredient.amount();
        var keys = ingredient.ingredient().fluids().stream().map(fluid -> new FluidStack(fluid, ingredient.amount()))
                .filter(f -> !f.isEmpty())
                .map(AEFluidKey::of)
                .filter(k -> k != null)
                .map(k -> (AEKey) k)
                .toList();
        if (!keys.isEmpty()) {
            out.add(new LargeFactoryDisplayRecipe.DisplayInput(keys, amount));
        }
    }

    private static List<AEKey> expandItemKeys(Ingredient ingredient) {
        return ingredient.items().map(ItemStack::new)
                .filter(s -> !s.isEmpty())
                .map(AEItemKey::of)
                .filter(k -> k != null)
                .map(k -> (AEKey) k)
                .toList();
    }

    private static List<ItemStack> expandItems(Ingredient ingredient, long amount) {
        int count = clampInt(amount);
        return ingredient.items().map(ItemStack::new)
                .filter(s -> !s.isEmpty())
                .map(s -> s.copyWithCount(count))
                .toList();
    }

    private static List<LargeFactoryDisplayRecipe.DisplayOutput> buildOutputs(
            List<ItemStack> items, FluidStack fluid) {
        var out = new ArrayList<LargeFactoryDisplayRecipe.DisplayOutput>();
        for (var stack : items) {
            if (stack != null && !stack.isEmpty()) {
                var key = AEItemKey.of(stack);
                if (key != null) {
                    out.add(new LargeFactoryDisplayRecipe.DisplayOutput(key, stack.getCount()));
                }
            }
        }
        if (fluid != null && !fluid.isEmpty()) {
            var key = AEFluidKey.of(fluid);
            if (key != null) {
                out.add(new LargeFactoryDisplayRecipe.DisplayOutput(key, fluid.getAmount()));
            }
        }
        return out;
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
