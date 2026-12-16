package com.moakiee.ae2lt.logic.tianshu.loop;

import static org.junit.jupiter.api.Assertions.*;

import appeng.api.config.CpuSelectionMode;
import appeng.api.crafting.IPatternDetails;
import appeng.api.networking.IGrid;
import appeng.api.networking.crafting.ICraftingCPU;
import appeng.api.networking.crafting.ICraftingService;
import appeng.api.networking.security.IActionSource;
import appeng.api.stacks.GenericStack;
import appeng.api.stacks.KeyCounter;
import appeng.crafting.CraftingPlan;
import appeng.crafting.execution.CraftingSubmitResult;
import com.google.common.collect.ImmutableSet;
import com.moakiee.ae2lt.blockentity.TianshuSupercomputerControllerBlockEntity;
import com.moakiee.ae2lt.crafting.report.CraftingSubmitDiagnostics;
import com.moakiee.ae2lt.crafting.timewheel.TimeWheelCraftingCpuPool;
import com.moakiee.thunderbolt.core.crafting.algorithm.menu.AutoLoopSettings;
import com.moakiee.thunderbolt.core.crafting.plan.LoopCraftingPlan;
import java.lang.reflect.Proxy;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class AutoLoopCpuDiagnosticsTest {
    private ClosedLoopAdaptiveSeedPatternTest.Fixture fixture;
    private UUID owner;
    private LoopCraftingPlan plan;
    private Controller controller;
    private TimeWheelCraftingCpuPool pool;
    private IGrid grid;
    private final IActionSource source = proxy(IActionSource.class, (method, args) -> switch (method) {
        case "player", "machine", "context" -> Optional.empty();
        default -> throw new UnsupportedOperationException(method);
    });

    @BeforeEach
    void setup() throws Exception {
        fixture = ClosedLoopAdaptiveSeedPatternTest.fixture(1);
        owner = UUID.randomUUID();
        var settings = new AutoLoopSettings(true, 1);
        var macro = new Ae2ClosedLoopPatternDetails(fixture.macro().getDefinition(),
                fixture.macro().closedLoopPayload(), fixture.level(), owner, ignored -> Map.of(),
                List.of(fixture.raw()), settings);
        var delegate = new CraftingPlan(new GenericStack(fixture.seed(), 8), 100, false, false,
                new KeyCounter(), new KeyCounter(), new KeyCounter(), Map.of(macro, 1L));
        plan = (LoopCraftingPlan) LoopCraftingPlan.wrapIfNeeded(delegate);
        controller = allocate(Controller.class);
        controller.id = owner;
        controller.settings = settings;
        controller.active = true;
        controller.patternsAvailable = true;
        controller.selectionMode = CpuSelectionMode.ANY;
        pool = new TimeWheelCraftingCpuPool(controller, 100, 0, 1, false);
        grid = grid(pool);
        controller.grid = grid;
    }

    @Test
    void distinguishesUnsupportedCpuFromTheWrongTianshu() {
        var nativeCpu = proxy(ICraftingCPU.class, (method, args) -> null);
        assertReason("unsupported_cpu", nativeCpu);
        controller.id = UUID.randomUUID();
        assertReason("wrong_tianshu", pool);
        assertFalse(pool.canHandle(plan));
    }

    @Test
    void identifiesTheSettingThatInvalidatedThePlan() {
        controller.settings = new AutoLoopSettings(false, 1);
        assertReason("auto_loop_disabled", pool);
        controller.settings = new AutoLoopSettings(true, 2);
        assertReason("settings_changed", pool);
        controller.settings = new AutoLoopSettings(true, 1);
        controller.patternsAvailable = false;
        assertReason("members_unavailable", pool);
        assertFalse(pool.canHandle(plan));
    }

    @Test
    void anOfflineMatchingCpuKeepsTheNativeOfflineMessage() {
        controller.active = false;
        assertTrue(describe(pool).getString().isEmpty());
        controller.active = true;
        controller.grid = grid();
        assertReason("cpu_disconnected", pool);
    }

    @Test
    void automaticSelectionReportsOnlyTheMatchingHostsFailure() throws Exception {
        var unrelated = allocate(Controller.class);
        unrelated.id = UUID.randomUUID();
        unrelated.active = true;
        unrelated.selectionMode = CpuSelectionMode.ANY;
        var unrelatedPool = new TimeWheelCraftingCpuPool(unrelated, 1000, 0, 1, false);
        pool.reconfigure(99, 0, 1, false);
        grid = grid(unrelatedPool, pool);
        controller.grid = grid;
        assertReason("matching_cpu_too_small", null);
        pool.reconfigure(100, 0, 1, false);
        controller.selectionMode = CpuSelectionMode.PLAYER_ONLY;
        assertReason("selection_excluded", null);
        controller.settings = new AutoLoopSettings(true, 2);
        assertReason("settings_changed", null);
        grid = grid(unrelatedPool);
        assertReason("no_matching_cpu", null);
    }

    @Test
    void aCompatiblePlanAndOtherNativeErrorsKeepTheirOriginalMessages() {
        assertTrue(pool.canHandle(plan));
        for (var result : List.of(CraftingSubmitResult.CPU_BUSY, CraftingSubmitResult.CPU_TOO_SMALL,
                CraftingSubmitResult.missingIngredient(new GenericStack(fixture.seed(), 1)),
                CraftingSubmitResult.successful(null), CraftingSubmitResult.INCOMPLETE_PLAN)) {
            assertTrue(CraftingSubmitDiagnostics.describe(result, plan, pool, grid, source).getString().isEmpty());
        }
        assertTrue(CraftingSubmitDiagnostics.describe(CraftingSubmitResult.CPU_OFFLINE,
                plan.delegate(), pool, grid, source).getString().isEmpty());
    }

    private Component describe(ICraftingCPU target) {
        return CraftingSubmitDiagnostics.describe(CraftingSubmitResult.CPU_OFFLINE, plan, target, grid, source);
    }

    private void assertReason(String reason, ICraftingCPU target) {
        var contents = assertInstanceOf(TranslatableContents.class, describe(target).getContents());
        assertEquals("gui.ae2lt.crafting_error." + reason, contents.getKey());
    }

    private static IGrid grid(TimeWheelCraftingCpuPool... pools) {
        var cpus = ImmutableSet.<ICraftingCPU>copyOf(pools);
        var crafting = proxy(ICraftingService.class, (method, args) -> switch (method) {
            case "getCpus" -> cpus;
            case "hasCpu" -> cpus.contains(args[0]);
            default -> throw new UnsupportedOperationException(method);
        });
        return proxy(IGrid.class, (method, args) -> switch (method) {
            case "getCraftingService" -> crafting;
            default -> throw new UnsupportedOperationException(method);
        });
    }

    private interface Invocation {
        Object invoke(String method, Object[] args);
    }

    private static <T> T proxy(Class<T> type, Invocation invocation) {
        return type.cast(Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[] {type},
                (proxy, method, args) -> invocation.invoke(method.getName(), args)));
    }

    private static <T> T allocate(Class<T> type) throws Exception {
        var unsafeType = Class.forName("sun.misc.Unsafe");
        var field = unsafeType.getDeclaredField("theUnsafe");
        field.setAccessible(true);
        return type.cast(unsafeType.getMethod("allocateInstance", Class.class).invoke(field.get(null), type));
    }

    private static final class Controller extends TianshuSupercomputerControllerBlockEntity {
        private UUID id;
        private AutoLoopSettings settings;
        private boolean active;
        private boolean patternsAvailable;
        private CpuSelectionMode selectionMode;
        private IGrid grid;

        private Controller() { super(BlockPos.ZERO, null); }
        @Override public UUID getTianshuId() { return id; }
        @Override public boolean allowsAutoLoop() { return settings.enabled(); }
        @Override public AutoLoopSettings autoLoopSettings() { return settings; }
        @Override public boolean membersAreAvailable(List<IPatternDetails> members) { return patternsAvailable; }
        @Override public boolean isCpuActive() { return active; }
        @Override public CpuSelectionMode getSelectionMode() { return selectionMode; }
        @Override public IGrid getGrid() { return grid; }
    }
}
