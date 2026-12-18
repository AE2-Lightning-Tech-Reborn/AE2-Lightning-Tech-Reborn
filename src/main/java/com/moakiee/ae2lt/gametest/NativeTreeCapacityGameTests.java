package com.moakiee.ae2lt.gametest;

import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Proxy;
import java.util.List;
import java.util.Map;

import appeng.api.crafting.IPatternDetails;
import appeng.api.networking.IGrid;
import appeng.api.networking.IGridNode;
import appeng.api.networking.crafting.CalculationStrategy;
import appeng.api.networking.crafting.ICraftingService;
import appeng.api.networking.crafting.ICraftingSimulationRequester;
import appeng.api.networking.security.IActionSource;
import appeng.api.stacks.AEItemKey;
import appeng.api.stacks.AEKey;
import appeng.api.stacks.GenericStack;
import appeng.crafting.CraftingCalculation;
import appeng.crafting.CraftingPlan;
import appeng.crafting.CraftingTreeNode;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

import com.moakiee.ae2lt.crafting.NativeCraftingTreeSize;

@GameTestHolder("ae2lt_native_tree")
@PrefixGameTestTemplate(false)
public final class NativeTreeCapacityGameTests {
    private NativeTreeCapacityGameTests() {
    }

    @GameTest(templateNamespace = "minecraft", template = "bastion/mobs/empty")
    public static void lazyBranchesPreserveNativeCapacityAcrossAttempts(GameTestHelper helper) throws Exception {
        var target = AEItemKey.of(Items.DIAMOND);
        var intermediate = AEItemKey.of(Items.IRON_INGOT);
        var raw = AEItemKey.of(Items.SAND);
        var primary = new Pattern(target, new Input(intermediate), new Input(intermediate));
        var alternative = new Pattern(target, new Input(AEItemKey.of(Items.GRAVEL)));
        var ingredient = new Pattern(intermediate, new Input(raw));
        var patterns = Map.of(target, List.of(primary, alternative), intermediate, List.of(ingredient));

        var runAttempt = CraftingCalculation.class.getDeclaredMethod("runCraftAttempt", boolean.class, long.class);
        runAttempt.setAccessible(true);
        var missing = calculation(helper, target, patterns, null);
        assertTreeSize(helper, missing, 1);
        helper.assertTrue(runAttempt.invoke(missing, false, 1L) == null, "Unfunded real attempt must fail");
        assertTreeSize(helper, missing, 5);
        var simulation = (CraftingPlan) runAttempt.invoke(missing, true, 1L);
        assertTreeSize(helper, missing, 6);
        helper.assertTrue(simulation.simulation() && simulation.missingItems().get(raw) == 2,
                "Simulation must report the two missing units");

        var funded = calculation(helper, target, patterns, raw);
        assertTreeSize(helper, funded, 1);
        var plan = (CraftingPlan) runAttempt.invoke(funded, false, 1L);
        assertTreeSize(helper, funded, 6);
        long expectedBytes = (long) Math.ceil(5 * 8.0 / raw.getType().getAmountPerByte() + 3 + 6 * 8);
        helper.assertTrue(!plan.simulation() && plan.missingItems().isEmpty(), "Funded plan must remain executable");
        helper.assertTrue(plan.patternTimes().equals(Map.of(primary, 1L, ingredient, 2L)),
                "Only the chosen patterns must run");
        helper.assertTrue(plan.emittedItems().get(raw) == 2, "Plan must emit the two raw units");
        helper.assertTrue(plan.bytes() == expectedBytes,
                "Expected native byte cost " + expectedBytes + ", got " + plan.bytes());
        helper.succeed();
    }

    private static CraftingCalculation calculation(GameTestHelper helper, AEItemKey target,
            Map<AEItemKey, List<Pattern>> patterns, AEKey emittable) throws ReflectiveOperationException {
        var service = proxy(ICraftingService.class, (proxy, method, args) -> switch (method.getName()) {
            case "getCraftingFor" -> patterns.getOrDefault(args[0], List.of());
            case "canEmitFor" -> args[0].equals(emittable);
            default -> null;
        });
        var grid = proxy(IGrid.class, (proxy, method, args) ->
                method.getName().equals("getCraftingService") ? service : null);
        var node = proxy(IGridNode.class, (proxy, method, args) -> method.getName().equals("getGrid") ? grid : null);
        var requester = new ICraftingSimulationRequester() {
            @Override
            public IActionSource getActionSource() {
                return null;
            }

            @Override
            public IGridNode getGridNode() {
                return node;
            }
        };
        var job = new CraftingCalculation(helper.getLevel(), grid, requester, new GenericStack(target, 1),
                CalculationStrategy.REPORT_MISSING_ITEMS);
        var pauseCounter = CraftingCalculation.class.getDeclaredField("incTime");
        pauseCounter.setAccessible(true);
        pauseCounter.setInt(job, 0);
        var nativeRoute = CraftingCalculation.class.getDeclaredField("thunderbolt$activeVanilla");
        nativeRoute.setAccessible(true);
        nativeRoute.setBoolean(job, true);
        return job;
    }

    private static void assertTreeSize(GameTestHelper helper, CraftingCalculation job, long expected)
            throws ReflectiveOperationException {
        var root = CraftingCalculation.class.getDeclaredField("tree");
        root.setAccessible(true);
        var recursiveCount = CraftingTreeNode.class.getDeclaredMethod("getNodeCount");
        recursiveCount.setAccessible(true);
        long nativeCount = (long) recursiveCount.invoke(root.get(job));
        long counted = ((NativeCraftingTreeSize) job).ae2lt$getNativeTreeNodeCount();
        helper.assertTrue(nativeCount == expected && counted == nativeCount,
                "Expected " + expected + " tree nodes; native=" + nativeCount + ", incremental=" + counted);
    }

    private static <T> T proxy(Class<T> type, InvocationHandler handler) {
        return type.cast(Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[] {type}, handler));
    }

    private record Pattern(AEItemKey output, Input... inputs) implements IPatternDetails {
        @Override
        public AEItemKey getDefinition() {
            return output;
        }

        @Override
        public IInput[] getInputs() {
            return inputs;
        }

        @Override
        public GenericStack[] getOutputs() {
            return new GenericStack[] {new GenericStack(output, 1)};
        }
    }

    private record Input(AEItemKey key) implements IPatternDetails.IInput {
        @Override
        public GenericStack[] getPossibleInputs() {
            return new GenericStack[] {new GenericStack(key, 1)};
        }

        @Override
        public long getMultiplier() {
            return 1;
        }

        @Override
        public boolean isValid(AEKey candidate, Level level) {
            return key.equals(candidate);
        }

        @Override
        public AEKey getRemainingKey(AEKey template) {
            return null;
        }
    }
}
