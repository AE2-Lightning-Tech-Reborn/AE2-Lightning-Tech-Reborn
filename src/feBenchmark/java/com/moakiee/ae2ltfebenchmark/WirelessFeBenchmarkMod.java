package com.moakiee.ae2ltfebenchmark;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.function.Consumer;

import com.moakiee.ae2lt.blockentity.*;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.Holder;
import net.minecraft.gametest.framework.FunctionGameTestInstance;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.TestData;
import net.minecraft.gametest.framework.TestEnvironmentDefinition;
import net.minecraft.resources.Identifier;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

/** Development-only registration for wireless interface and overload I/O GameTests. */
@Mod(WirelessFeBenchmarkMod.MODID)
public final class WirelessFeBenchmarkMod {
    public static final String MODID = "ae2lt_fe_benchmark";
    private static final DeferredRegister<Consumer<GameTestHelper>> FUNCTIONS =
            DeferredRegister.create(BuiltInRegistries.TEST_FUNCTION, MODID);
    private static final List<TestSpec> TESTS = new ArrayList<>();

    static {
        add("appflux_absent", "appflux_absent", 100, helper -> {
            helper.assertTrue(!com.moakiee.ae2lt.registry.ModBlocks.hasOverloadedPowerSupply(), "supply is hidden without Applied Flux");
            helper.assertTrue(!com.moakiee.ae2lt.logic.energy.AppFluxBridge.isAvailable(), "FE bridge is inactive without Applied Flux");
            helper.succeed();
        });
        add("bench01supplynormalactive256", "fe_bench_01", 4000, com.moakiee.ae2lt.logic.energy.WirelessFeAllPathsBenchmarkGameTests::bench01SupplyNormalActive256);
        add("bench02supplynormalsaturated256", "fe_bench_02", 4000, com.moakiee.ae2lt.logic.energy.WirelessFeAllPathsBenchmarkGameTests::bench02SupplyNormalSaturated256);
        add("bench03supplynormalwakeup64", "fe_bench_03", 4000, com.moakiee.ae2lt.logic.energy.WirelessFeAllPathsBenchmarkGameTests::bench03SupplyNormalWakeup64);
        add("bench04supplynormalnofe256", "fe_bench_04", 4000, com.moakiee.ae2lt.logic.energy.WirelessFeAllPathsBenchmarkGameTests::bench04SupplyNormalNoFe256);
        add("bench05supplyoverloadactive64", "fe_bench_05", 4000, com.moakiee.ae2lt.logic.energy.WirelessFeAllPathsBenchmarkGameTests::bench05SupplyOverloadActive64);
        add("bench06supplyoverloadmixed64", "fe_bench_06", 4000, com.moakiee.ae2lt.logic.energy.WirelessFeAllPathsBenchmarkGameTests::bench06SupplyOverloadMixed64);
        add("bench07supplyoverloadsaturated64", "fe_bench_07", 4000, com.moakiee.ae2lt.logic.energy.WirelessFeAllPathsBenchmarkGameTests::bench07SupplyOverloadSaturated64);
        add("bench18supplyoverloadnofe64", "fe_bench_18", 4000, com.moakiee.ae2lt.logic.energy.WirelessFeAllPathsBenchmarkGameTests::bench18SupplyOverloadNoFe64);
        add("bench08interfacewirelessactive256", "fe_bench_08", 4000, com.moakiee.ae2lt.logic.energy.WirelessFeAllPathsBenchmarkGameTests::bench08InterfaceWirelessActive256);
        add("bench09interfacewirelesssaturated256", "fe_bench_09", 4000, com.moakiee.ae2lt.logic.energy.WirelessFeAllPathsBenchmarkGameTests::bench09InterfaceWirelessSaturated256);
        add("bench10interfacedirectedactive64", "fe_bench_10", 4000, com.moakiee.ae2lt.logic.energy.WirelessFeAllPathsBenchmarkGameTests::bench10InterfaceDirectedActive64);
        add("bench11interfacedirectedsaturated64", "fe_bench_11", 4000, com.moakiee.ae2lt.logic.energy.WirelessFeAllPathsBenchmarkGameTests::bench11InterfaceDirectedSaturated64);
        add("bench12providerwirelessactive256", "fe_bench_12", 4000, com.moakiee.ae2lt.logic.energy.WirelessFeAllPathsBenchmarkGameTests::bench12ProviderWirelessActive256);
        add("bench13providerwirelesssaturated256", "fe_bench_13", 4000, com.moakiee.ae2lt.logic.energy.WirelessFeAllPathsBenchmarkGameTests::bench13ProviderWirelessSaturated256);
        add("bench14controlleractive512", "fe_bench_14", 4000, com.moakiee.ae2lt.logic.energy.WirelessFeAllPathsBenchmarkGameTests::bench14ControllerActive512);
        add("bench15controlleractive1024", "fe_bench_15", 4000, com.moakiee.ae2lt.logic.energy.WirelessFeAllPathsBenchmarkGameTests::bench15ControllerActive1024);
        add("bench16controllermixed1024", "fe_bench_16", 4000, com.moakiee.ae2lt.logic.energy.WirelessFeAllPathsBenchmarkGameTests::bench16ControllerMixed1024);
        add("bench17controllersaturated1024", "fe_bench_17", 4000, com.moakiee.ae2lt.logic.energy.WirelessFeAllPathsBenchmarkGameTests::bench17ControllerSaturated1024);
    }

    private static void add(String name, String batch, int ticks, Consumer<GameTestHelper> action) {
        var function = FUNCTIONS.register(name, () -> action);
        TESTS.add(new TestSpec(name, batch, ticks, function));
    }

    public WirelessFeBenchmarkMod(IEventBus modEventBus) {
        FUNCTIONS.register(modEventBus);
        modEventBus.addListener(this::registerTests);
    }

    private void registerTests(RegisterGameTestsEvent event) {
        var batches = new LinkedHashMap<String, Holder<TestEnvironmentDefinition<?>>>();
        var template = Identifier.fromNamespaceAndPath("ae2lt", "wireless_io_empty");
        for (var spec : TESTS) {
            boolean present = net.neoforged.fml.ModList.get().isLoaded("appflux");
            if (spec.name.equals("appflux_absent") == present) continue;
            var environment = batches.computeIfAbsent(spec.batch, batch ->
                    event.registerEnvironment(id(batch), new TestEnvironmentDefinition.AllOf(List.of())));
            event.registerTest(id(spec.name), new FunctionGameTestInstance(
                    spec.function.getKey(), new TestData<>(environment, template, spec.ticks, 0, true)));
        }
    }

    private static Identifier id(String path) {
        return Identifier.fromNamespaceAndPath(MODID, path);
    }

    private record TestSpec(String name, String batch, int ticks,
            DeferredHolder<Consumer<GameTestHelper>, Consumer<GameTestHelper>> function) {}
}
