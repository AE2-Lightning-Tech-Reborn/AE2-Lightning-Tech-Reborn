package com.moakiee.ae2lt.machine.largeoverload;

import java.util.Arrays;
import java.util.EnumSet;
import java.util.Objects;
import java.util.Set;
import java.util.function.Predicate;
import java.util.stream.Collectors;

import org.jetbrains.annotations.Nullable;

import com.moakiee.ae2lt.AE2LightningTech;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.fml.ModList;

/** Source recipe type controls access; the recipe ID namespace or output item never grants access. */
public final class LargeFactoryRecipeAccess {
    private final LargeFactoryComponent core;
    private final Set<ResourceLocation> unlockedIds;
    private final Set<Process> unlockedBuiltIns;

    public LargeFactoryRecipeAccess(LargeFactoryComponent core, Set<Process> unlocked) {
        this(core, Objects.requireNonNull(unlocked, "unlocked").stream()
                .map(Process::type)
                .collect(Collectors.toUnmodifiableSet()), true);
    }

    private LargeFactoryRecipeAccess(LargeFactoryComponent core, Set<ResourceLocation> unlockedIds, boolean ignored) {
        Objects.requireNonNull(core, "core");
        if (!core.isCore()) throw new IllegalArgumentException("Not a central factory core: " + core);
        this.core = core;
        this.unlockedIds = Set.copyOf(Objects.requireNonNull(unlockedIds, "unlockedIds"));
        var builtIns = EnumSet.noneOf(Process.class);
        for (var id : this.unlockedIds) {
            var builtIn = builtInProcess(id);
            if (builtIn != null) builtIns.add(builtIn);
        }
        this.unlockedBuiltIns = Set.copyOf(builtIns);
    }

    public static LargeFactoryRecipeAccess ofIds(LargeFactoryComponent core, Set<ResourceLocation> unlockedIds) {
        return new LargeFactoryRecipeAccess(core, unlockedIds, true);
    }

    public LargeFactoryComponent core() {
        return core;
    }

    public Set<Process> unlocked() {
        return unlockedBuiltIns;
    }

    public Set<ResourceLocation> unlockedIds() {
        return unlockedIds;
    }

    public boolean allows(ResourceLocation processId) {
        if (processId == null || !LargeFactoryProcessRegistry.isRegistered(processId)) return false;
        if (core == LargeFactoryComponent.FIRMAMENT_CORE) {
            return LargeFactoryProcessRegistry.isFirmamentProcess(processId);
        }
        if (LargeFactoryProcessRegistry.isFirmamentProcess(processId)) return false;
        return LargeFactoryProcessRegistry.isBaseProcess(processId) || unlockedIds.contains(processId);
    }

    public boolean allows(Process process) {
        Objects.requireNonNull(process, "process");
        return allows(process.type());
    }

    @Nullable
    public static Process builtInProcess(ResourceLocation id) {
        if (id == null) return null;
        return Arrays.stream(Process.values()).filter(p -> p.type().equals(id)).findFirst().orElse(null);
    }

    @Override
    public boolean equals(Object o) {
        return o instanceof LargeFactoryRecipeAccess other
                && core == other.core
                && unlockedIds.equals(other.unlockedIds);
    }

    @Override
    public int hashCode() {
        return Objects.hash(core, unlockedIds);
    }

    /** Built-in factory process identifiers. External addons may register additional IDs via {@code LargeFactoryApi}. */
    public enum Process {
        OVERLOAD("ae2lt:overload_processing", true),
        REACTION("advanced_ae:reaction", true),
        SIMULATION("ae2lt:lightning_simulation", false),
        ASSEMBLY("ae2lt:lightning_assembly", false),
        CATALYZER("ae2lt:crystal_catalyzer", false),
        INTEGRATED_WORKSTATION("neoecoae:integrated_working_station", false),
        CRYSTAL_AGGREGATOR("ae2cs:crystal_aggregator_recipe", false),
        CRYSTAL_PULVERIZER("ae2cs:crystal_pulverizer_recipe", false),
        CRYSTAL_INFUSER("ae2cs:crystal_infuser_recipe", false),
        PULSE_CENTRIFUGE("ae2cs:pulse_centrifuge_recipe", false),
        RESONATING_AGGREGATOR_FACTORY("ae2cs:resonating_aggregator_factory_recipe", false),
        CRYSTAL_ASSEMBLER("extendedae:crystal_assembler", false),
        FIRMAMENT("ae2lt:firmament_conversion", false);

        private final ResourceLocation type;
        private final boolean base;

        Process(String type, boolean base) {
            this.type = ResourceLocation.parse(type);
            this.base = base;
        }

        public ResourceLocation type() { return type; }
        public boolean base() { return base; }

        boolean hasProcessCore() {
            return !base && this != FIRMAMENT;
        }

        boolean enabled(Predicate<String> modLoaded) {
            return !hasProcessCore() || AE2LightningTech.MODID.equals(type.getNamespace())
                    || modLoaded.test(type.getNamespace());
        }

        boolean enabled() {
            var mods = ModList.get();
            if (mods == null) return true;
            if (!enabled(mods::isLoaded)) return false;
            return switch (this) {
                case CRYSTAL_INFUSER, PULSE_CENTRIFUGE, RESONATING_AGGREGATOR_FACTORY ->
                        CrystalScienceRecipe.hasImplementation(this);
                default -> true;
            };
        }
    }
}
