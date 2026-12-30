package com.moakiee.ae2lt.arc.recipe;

import com.moakiee.ae2lt.api.largefactory.LargeFactoryRecipeDefinition;
import com.moakiee.ae2lt.arc.ArcProcessingConfig;
import com.moakiee.ae2lt.arc.engine.ArcFactoryPlanner;
import com.moakiee.ae2lt.arc.engine.ArcProgram;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Items;

import java.util.ArrayList;
import java.util.List;

public final class ArcFactoryOrders {
    public static final ResourceLocation PROCESS = ResourceLocation.parse("ae2lt:arc_processing");
    public static final ResourceLocation CORE = ResourceLocation.parse("ae2lt:large_factory_arc_process_core");

    private ArcFactoryOrders() {}

    public static void register() {
        com.moakiee.ae2lt.api.largefactory.LargeFactoryApi.registerProcessCore(PROCESS, CORE);
        // The first authorization core is made under the existing base process.
        com.moakiee.ae2lt.api.largefactory.LargeFactoryApi.addRecipe(ResourceLocation.parse("ae2lt:overload_processing"),
                LargeFactoryRecipeDefinition.builder(CORE)
                        .itemInput("ae2lt:celestial_singularity_core_block", 256)
                        .itemOutput(CORE.toString(), 1).build());
    }

    public record Resolved(List<ArcProgram.Order> orders, String warning) {}

    public static Resolved resolve(ResourceLocation source, ArcProgram program) {
        if (program.noFactory()) return new Resolved(List.of(), "");
        if (!program.factory().isEmpty()) return new Resolved(program.factory(), "");
        try {
            var orders = ArcFactoryPlanner.derive(program, ArcProcessingConfig.factoryLimits(), ArcFactoryOrders::blockItem);
            return new Resolved(orders, "");
        } catch (IllegalArgumentException failure) {
            com.mojang.logging.LogUtils.getLogger().warn("Arc factory skipped {}: {}", source, failure.getMessage());
            return new Resolved(List.of(), failure.getMessage());
        }
    }

    private static ResourceLocation blockItem(ResourceLocation block) {
        var item = BuiltInRegistries.BLOCK.get(block).asItem();
        if (item == Items.AIR) throw new IllegalArgumentException("block has no factory item: " + block);
        return BuiltInRegistries.ITEM.getKey(item);
    }

    public static List<LargeFactoryRecipeDefinition> compile(ResourceLocation source, ArcProgram program) {
        return compile(source, resolve(source, program).orders());
    }

    public static List<LargeFactoryRecipeDefinition> compile(ResourceLocation source, List<ArcProgram.Order> orders) {
        var definitions = new ArrayList<LargeFactoryRecipeDefinition>();
        for (int index = 0; index < orders.size(); index++) {
            var spec = orders.get(index);
            var id = ResourceLocation.fromNamespaceAndPath("ae2lt", "arc_order/" + source.getNamespace() + "/" + source.getPath() + "/" + index);
            var builder = LargeFactoryRecipeDefinition.builder(id);
            spec.inputs().forEach(a -> builder.itemInput(a.item().toString(), a.count()));
            spec.outputs().forEach(a -> builder.itemOutput(a.item().toString(), a.count()));
            if (spec.energy() != null) builder.energy(spec.energy());
            if (spec.highVoltage() != null) builder.highVoltage(spec.highVoltage());
            if (spec.extremeHighVoltage() != null) builder.extremeHighVoltage(spec.extremeHighVoltage());
            definitions.add(builder.build());
        }
        return List.copyOf(definitions);
    }
}
