package com.moakiee.ae2lt.crafting.big;

import static org.junit.jupiter.api.Assertions.*;

import appeng.api.networking.IGrid;
import appeng.api.networking.IGridNode;
import appeng.api.networking.crafting.ICraftingCPU;
import appeng.api.networking.crafting.ICraftingService;
import appeng.api.networking.security.IActionHost;
import com.google.common.collect.ImmutableSet;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.moakiee.ae2lt.blockentity.TianshuSupercomputerControllerBlockEntity;
import com.moakiee.ae2lt.blockentity.TianshuSupercomputerPortBlockEntity;
import com.moakiee.ae2lt.crafting.timewheel.TimeWheelCraftingCpuPool;
import com.moakiee.ae2lt.test.UntransformedMixinFixture;
import com.moakiee.thunderbolt.api.crafting.CraftingAlgorithmProvider;
import com.moakiee.thunderbolt.api.crafting.CraftingAlgorithmSelection;
import com.moakiee.thunderbolt.api.crafting.CraftingPlanningEngine;
import com.moakiee.thunderbolt.api.crafting.CraftingPlanningEngines;
import com.moakiee.thunderbolt.api.crafting.DefaultCraftingAlgorithmProviderState;
import com.moakiee.thunderbolt.api.crafting.ICraftingPlanningService;
import com.moakiee.thunderbolt.api.crafting.PlanningChoice;
import com.moakiee.thunderbolt.core.crafting.algorithm.CraftingPlanningService;
import com.moakiee.thunderbolt.core.crafting.algorithm.menu.AutoLoopSettings;
import com.moakiee.thunderbolt.core.crafting.planner.CpSatPlanningEngine;
import com.moakiee.thunderbolt.core.crafting.planner.ThunderboltPlanningEngine;
import com.moakiee.thunderbolt.core.crafting.planner.ThunderboltV2PlanningEngine;
import com.moakiee.thunderbolt.core.crafting.planner.ThunderboltV3PlanningEngine;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Proxy;
import java.util.List;
import java.util.Set;

class TianshuPlanningBoundaryTest extends com.moakiee.ae2lt.test.MinecraftComponentsTestBase {
    private static final PlanningChoice TIANSHU = PlanningChoice.engine(ThunderboltV3PlanningEngine.ID);
    private static final PlanningChoice V2 = PlanningChoice.engine(ThunderboltV2PlanningEngine.ID);
    private static final PlanningChoice ECO = PlanningChoice.engine(BigCraftingPlanningPolicy.ECO_PLANNER);
    private static final PlanningChoice OTHER = PlanningChoice.engine(
            Identifier.fromNamespaceAndPath("ae2lt_test", "other_planner"));

    @BeforeAll
    static void registerPrivateEngines() {
        ThunderboltPlanningEngine.register();
        for (var choice : List.of(ECO, OTHER)) {
            if (CraftingPlanningEngines.isKnown(choice.engineId())) continue;
            CraftingPlanningEngines.register(proxy(CraftingPlanningEngine.class, (method, args) -> switch (method) {
                case "id" -> choice.engineId();
                case "getName" -> Component.literal(choice.engineId().toString());
                default -> throw new AssertionError(method);
            }), 0, false);
        }
    }

    @Test
    void anotherCpuCannotEnableTianshuOrEvenQueryItsPlanningPolicy() {
        var other = proxy(ICraftingCPU.class, (method, args) -> null);
        var grid = grid(ImmutableSet.of(other), null);
        assertFalse(BigCraftingMenus.hasTianshu(grid));
        assertFalse(BigCraftingMenus.planningEnabled(grid));
        assertNull(BigCraftingMenus.planningContext(host(grid)));
    }

    @Test
    void fullCpuPoolStillEnablesTianshuPlanning() {
        // No remaining storage and no free virtual CPU are required to own planning.
        var pool = new TimeWheelCraftingCpuPool(null, 0, 0, 1, false);
        var choices = List.of(TIANSHU, PlanningChoice.VANILLA);
        var grid = grid(ImmutableSet.of(pool), choices);
        assertTrue(BigCraftingMenus.hasTianshu(grid));
        assertTrue(BigCraftingMenus.planningEnabled(grid));
        assertSame(grid, BigCraftingMenus.planningContext(host(grid)).grid());
    }

    @Test
    void vanillaOptOutDisablesBigInputDespiteAnOnlineTianshuPool() {
        var pool = new TimeWheelCraftingCpuPool(null, 1024, 0, 1, false);
        var choices = List.of(PlanningChoice.VANILLA);
        var grid = grid(ImmutableSet.of(pool), choices);
        assertTrue(BigCraftingMenus.hasTianshu(grid));
        assertFalse(BigCraftingMenus.planningEnabled(grid));
        assertNull(BigCraftingMenus.planningContext(host(grid)));
    }

    @Test
    void extendedRequestsKeepAnExplicitCpSatSelection() {
        var pool = new TimeWheelCraftingCpuPool(null, 0, 0, 1, false);
        var choices = List.of(PlanningChoice.engine(CpSatPlanningEngine.ID), PlanningChoice.VANILLA);
        var grid = grid(ImmutableSet.of(pool), choices);
        assertSame(grid, BigCraftingMenus.planningContext(host(grid)).grid());
    }

    @Test
    void switchingPlannerChangesTheNextRequestAndSurvivesReload() throws Exception {
        var service = new CraftingPlanningService(grid(ImmutableSet.of(), null));
        var port = eligiblePort();
        addProvider(service, port);
        var algorithms = CraftingPlanningEngines.selectableFor(port.getProvidedAlgorithms());
        assertEquals(TIANSHU.engineId(), port.getProvidedAlgorithm());
        assertEquals(TIANSHU.engineId(), port.getSelectedAlgorithm());
        assertTrue(algorithms.containsAll(List.of(TIANSHU.engineId(), V2.engineId(), ECO.engineId())));
        assertTrue(algorithms.indexOf(TIANSHU.engineId()) < algorithms.indexOf(V2.engineId()));
        for (var choice : List.of(V2, TIANSHU)) {
            port.setSelection(new CraftingAlgorithmSelection(choice.engineId(), 17));
            assertEquals(List.of(choice, PlanningChoice.VANILLA), service.resolve());
            assertTrue(BigCraftingPlanningPolicy.enabled(true, service.resolve()));
            var loops = new AutoLoopSettings(true, choice == V2 ? 16 : 32);
            port.setAutoLoopSettings(loops);
            assertEquals(loops, port.autoLoopSettings());
            var saved = new CompoundTag();
            port.controller.provider.writeToNBT(saved);
            var restored = eligiblePort();
            restored.controller.provider.readFromNBT(saved);
            assertEquals(port.snapshot(), restored.snapshot());
            assertEquals(17, restored.getPriority());
        }
    }

    @Test
    void eligibleTianshuContributesOnlyItsSelectionAndPreservesCoreFallbacks() throws Exception {
        var service = new CraftingPlanningService(grid(ImmutableSet.of(), null));
        var port = eligiblePort();
        addProvider(service, port);
        assertEquals(List.of(TIANSHU, PlanningChoice.VANILLA), service.resolve());

        var other = new DefaultCraftingAlgorithmProviderState(OTHER.engineId(), 20, () -> {});
        addProvider(service, other);
        assertEquals(List.of(OTHER, TIANSHU, PlanningChoice.VANILLA), service.resolve());
        port.setSelection(new CraftingAlgorithmSelection(TIANSHU.engineId(), -1));
        assertEquals(List.of(OTHER, PlanningChoice.VANILLA), service.resolve());

        port.setSelection(new CraftingAlgorithmSelection(ECO.engineId(), 30));
        assertEquals(List.of(ECO, OTHER, PlanningChoice.VANILLA), service.resolve());
        assertFalse(BigCraftingPlanningPolicy.enabled(true, service.resolve()));
        port.setSelection(new CraftingAlgorithmSelection(CraftingPlanningEngines.VANILLA_ID, 30));
        assertEquals(List.of(PlanningChoice.VANILLA), service.resolve());
    }

    @Test
    void ineligiblePortWithdrawsOnlyItsOwnContributionAndCanResumeWithoutRemounting() throws Exception {
        var service = new CraftingPlanningService(grid(ImmutableSet.of(), null));
        var port = eligiblePort();
        var controller = port.controller;
        port.setSelection(new CraftingAlgorithmSelection(ECO.engineId(), 30));
        addProvider(service, port);
        var other = new DefaultCraftingAlgorithmProviderState(OTHER.engineId(), 20, () -> {});
        addProvider(service, other);
        var independentEco = addProvider(service,
                new DefaultCraftingAlgorithmProviderState(ECO.engineId(), 10, () -> {}));
        assertEquals(List.of(ECO, OTHER, PlanningChoice.VANILLA), service.resolve());

        controller.cpuActive = false;
        assertEquals(List.of(OTHER, ECO, PlanningChoice.VANILLA), service.resolve());
        service.removeNode(independentEco);
        assertEquals(List.of(OTHER, PlanningChoice.VANILLA), service.resolve());

        port.controller = null;
        assertEquals(List.of(OTHER, PlanningChoice.VANILLA), service.resolve());
        port.controller = controller;
        controller.cpuActive = true;
        assertEquals(List.of(ECO, OTHER, PlanningChoice.VANILLA), service.resolve());
    }

    private static IActionHost host(IGrid grid) {
        var node = proxy(IGridNode.class, (method, args) -> switch (method) {
            case "isActive" -> true;
            case "getGrid" -> grid;
            default -> null;
        });
        return proxy(IActionHost.class, (method, args) ->
                method.equals("getActionableNode") ? node : null);
    }

    private static IGridNode addProvider(CraftingPlanningService service, CraftingAlgorithmProvider provider)
            throws Exception {
        var hook = UntransformedMixinFixture.create("com.moakiee.ae2lt.mixin.thunderbolt.TianshuAlgorithmProviderEligibilityMixin");
        var method = hook.getClass().getDeclaredMethod(
                "ae2lt$canContributeSelection", IGridNode.class, Operation.class);
        method.setAccessible(true);
        var node = (IGridNode) Proxy.newProxyInstance(IGridNode.class.getClassLoader(),
                new Class<?>[] {IGridNode.class}, (self, called, args) -> switch (called.getName()) {
                    case "getService" -> provider;
                    case "isOnline" -> method.invoke(hook, self, (Operation<Boolean>) ignored -> true);
                    default -> throw new AssertionError(called);
                });
        service.addNode(node, null);
        return node;
    }

    private static TestPort eligiblePort() throws Exception {
        var port = allocateBlockEntity(TestPort.class);
        var controller = allocateBlockEntity(TestController.class);
        controller.provider = new DefaultCraftingAlgorithmProviderState(BigCraftingPlanningPolicy.DEFAULT_ENGINE,
                BigCraftingPlanningPolicy.selectablePrivateEngines(), 0, () -> {});
        controller.cpuActive = true;
        port.controller = controller;
        return port;
    }

    private static <T> T allocateBlockEntity(Class<T> type) throws Exception {
        var unsafeType = Class.forName("sun.misc.Unsafe");
        var field = unsafeType.getDeclaredField("theUnsafe");
        field.setAccessible(true);
        return type.cast(unsafeType.getMethod("allocateInstance", Class.class).invoke(field.get(null), type));
    }

    private static final class TestPort extends TianshuSupercomputerPortBlockEntity {
        private TestController controller;

        private TestPort() { super(null, null); }

        @Override public TianshuSupercomputerControllerBlockEntity getController() { return controller; }
    }

    private static final class TestController extends TianshuSupercomputerControllerBlockEntity {
        private DefaultCraftingAlgorithmProviderState provider;
        private boolean cpuActive;
        private AutoLoopSettings loops = AutoLoopSettings.DEFAULT;

        private TestController() { super(null, null); }

        @Override public boolean isCpuActive() { return cpuActive; }
        @Override public AutoLoopSettings autoLoopSettings() { return loops; }
        @Override public void setAutoLoopSettings(AutoLoopSettings settings) { loops = settings; }
        @Override public DefaultCraftingAlgorithmProviderState getCraftingAlgorithmProvider() { return provider; }
        @Override public int getCraftingAlgorithmPriority() { return provider.getPriority(); }
    }

    private static IGrid grid(ImmutableSet<ICraftingCPU> cpus, List<PlanningChoice> choices) {
        var service = proxy(ICraftingService.class, (method, args) ->
                method.equals("getCpus") ? cpus : null);
        var planning = proxy(ICraftingPlanningService.class, (method, args) -> {
            if (choices == null) fail("A grid without Tianshu must not enter its planning policy");
            return choices;
        });
        return proxy(IGrid.class, (method, args) -> switch (method) {
            case "getActiveMachines" -> Set.of();
            case "getCraftingService" -> service;
            case "getService" -> {
                assertSame(ICraftingPlanningService.class, args[0]);
                if (choices == null) fail("A grid without Tianshu must not query its planning policy");
                yield planning;
            }
            default -> null;
        });
    }

    private interface Call {
        Object invoke(String method, Object[] args);
    }

    private static <T> T proxy(Class<T> type, Call call) {
        return type.cast(Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[] {type},
                (instance, method, args) -> switch (method.getName()) {
                    case "hashCode" -> System.identityHashCode(instance);
                    case "equals" -> instance == args[0];
                    case "toString" -> type.getSimpleName();
                    default -> call.invoke(method.getName(), args);
                }));
    }
}
