package com.moakiee.ae2lt.arc.recipe;

import com.moakiee.ae2lt.api.largefactory.LargeFactoryRecipeDefinition;
import com.moakiee.ae2lt.arc.engine.ArcProgram;
import net.minecraft.resources.ResourceLocation;

import java.util.ArrayList;
import java.util.List;

/** Explicit orders only. The factory has no dependency on arc paths, progress or callback execution. */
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

    public static List<LargeFactoryRecipeDefinition> compile(ResourceLocation source, ArcProgram program) {
        var definitions = new ArrayList<LargeFactoryRecipeDefinition>();
        for (int i = 0; i < program.factory().size(); i++) {
            var spec = program.factory().get(i);
            var id = ResourceLocation.fromNamespaceAndPath("ae2lt", "arc_order/" + source.getNamespace() + "/" + source.getPath() + "/" + i);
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
