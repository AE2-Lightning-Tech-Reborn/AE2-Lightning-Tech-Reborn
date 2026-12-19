package com.moakiee.ae2lt.crafting.big;

import appeng.api.config.Actionable;
import appeng.api.crafting.*;
import appeng.api.networking.crafting.ICraftingProvider;
import appeng.api.networking.energy.IEnergyService;
import appeng.api.stacks.*;
import com.moakiee.thunderbolt.api.crafting.batch.*;
import com.moakiee.thunderbolt.ae2.crafting.*;
import com.moakiee.thunderbolt.core.crafting.big.*;
import com.moakiee.thunderbolt.core.crafting.planner.*;
import com.moakiee.ae2lt.crafting.runtime.api.DeferredCraftingProvider;
import io.netty.buffer.Unpooled;
import net.minecraft.gametest.framework.*;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.gametest.*;
import java.lang.reflect.Proxy;
import java.math.BigInteger;
import java.util.*;

@GameTestHolder("ae2lt_bigint")
@PrefixGameTestTemplate(false)
public final class BigMixedProviderGameTests {
    private static final BigInteger N = BigInteger.TEN.pow(100);
    private static AEKey raw() { return AEItemKey.of(Items.IRON_INGOT); }
    private static AEKey output() { return AEItemKey.of(Items.GOLD_INGOT); }
    private static void require(boolean condition, String message) { if (!condition) throw new AssertionError(message); }

    private static IPatternDetails details(GameTestHelper h) {
        return PatternDetailsHelper.decodePattern(PatternDetailsHelper.encodeProcessingPattern(
                List.of(new GenericStack(raw(), 2)), List.of(new GenericStack(output(), 3))), h.getLevel());
    }
    private static BigProviderRecipe recipe(GameTestHelper h, IPatternDetails pattern) {
        return Objects.requireNonNull(BigProviderRecipe.capture(pattern, List.of(Map.of(raw(), 2L)), h.getLevel()));
    }
    private static BigCraftingJob job(BigProviderRecipe recipe, BigInteger copies) {
        var program = BigExecutionProgram.of(List.of(BigExecutionProgram.block(
                List.of(new BigExecutionProgram.Step<>(recipe.pattern(), copies)), BigInteger.ONE)));
        var job = new BigCraftingJob(output(), copies.multiply(BigInteger.valueOf(3)), program);
        job.escrow.putAll(program.required());
        job.beginStreaming();
        return job;
    }
    private static IEnergyService power(double maximum) {
        return (IEnergyService) Proxy.newProxyInstance(IEnergyService.class.getClassLoader(),
                new Class<?>[] {IEnergyService.class}, (p, m, args) -> {
                    if (m.getName().equals("extractAEPower")) return Math.min(maximum, (double) args[0]);
                    throw new AssertionError("Unexpected energy call " + m);
                });
    }
    private static class Provider implements ICraftingProvider {
        final IPatternDetails pattern;
        boolean accept = true, fail;
        int calls;
        Provider(IPatternDetails pattern) { this.pattern = pattern; }
        public List<IPatternDetails> getAvailablePatterns() { return List.of(pattern); }
        public boolean isBusy() { return false; }
        public boolean pushPattern(IPatternDetails details, KeyCounter[] inputs) {
            require(inputs.length == 1 && inputs[0].get(raw()) == 2, "single-copy input changed");
            calls++;
            if (fail) throw new IllegalStateException("provider failed after taking ownership");
            return accept;
        }
    }

    @GameTest(template = "empty", timeoutTicks = 20)
    public static void neoEcoExactDispatchSettlesOnlyConfirmedOwnership(GameTestHelper h) throws Exception {
        if (!net.neoforged.fml.ModList.get().isLoaded("neoecoae")) { h.succeed(); return; }
        var input = AEItemKey.of(Items.OAK_LOG);
        var output = AEItemKey.of(Items.OAK_PLANKS);
        var holder = h.getLevel().getRecipeManager().byKey(net.minecraft.resources.ResourceLocation.withDefaultNamespace("oak_planks")).orElseThrow();
        var slots = new net.minecraft.world.item.ItemStack[9];
        Arrays.fill(slots, net.minecraft.world.item.ItemStack.EMPTY);
        slots[0] = new net.minecraft.world.item.ItemStack(Items.OAK_LOG);
        var encoded = PatternDetailsHelper.encodeCraftingPattern(new net.minecraft.world.item.crafting.RecipeHolder<>(
                holder.id(), (net.minecraft.world.item.crafting.CraftingRecipe) holder.value()), slots,
                new net.minecraft.world.item.ItemStack(Items.OAK_PLANKS, 4), false, false);
        var details = PatternDetailsHelper.decodePattern(encoded, h.getLevel());
        var recipe = Objects.requireNonNull(BigProviderRecipe.capture(details, List.of(Map.of(input, 1L)), h.getLevel()));
        var requested = BigInteger.valueOf(Long.MAX_VALUE).add(BigInteger.valueOf(17));
        var admitted = requested.subtract(BigInteger.ONE);
        var program = BigExecutionProgram.of(List.of(BigExecutionProgram.block(
                List.of(new BigExecutionProgram.Step<>(recipe.pattern(), requested)), BigInteger.ONE)));
        var providerType = Class.forName("cn.dancingsnow.neoecoae.api.me.provider.ECOFastPathDispatchProvider");
        var preparation = Class.forName(providerType.getName() + "$ExactPreparation")
                .getConstructor(BigInteger.class, java.util.function.BooleanSupplier.class);
        for (var outcome : List.of("accepted", "rejected", "uncertain")) {
            var task = new BigCraftingJob(output, requested.multiply(BigInteger.valueOf(4)), program);
            task.escrow.putAll(program.required());
            task.beginStreaming();
            var originalInputs = task.escrow.get(input);
            var offered = BigCraftingTransfer.of(recipe, admitted);
            java.util.function.BooleanSupplier submit = () -> {
                require(task.escrow.get(input).equals(originalInputs.subtract(offered.inputs().get(input)))
                        && task.waiting.equals(offered.outputs()), "ownership must be reserved before FX submission");
                if (outcome.equals("uncertain")) throw new IllegalStateException("FX submission receipt unavailable");
                return outcome.equals("accepted");
            };
            var provider = (ICraftingProvider) Proxy.newProxyInstance(providerType.getClassLoader(),
                    new Class<?>[]{ICraftingProvider.class, providerType}, (proxy, method, args) -> switch (method.getName()) {
                        case "eco$prepareExactFastPath" -> {
                            require(requested.equals(args[1]), "ECO received truncated allocation");
                            yield preparation.newInstance(admitted, submit);
                        }
                        case "pushPattern" -> throw new AssertionError("native push instead of FX");
                        default -> BigServiceTestFixture.defaultValue(method.getReturnType());
                    });
            boolean accepted = NeoEcoBigIntegerCompat.dispatch(task, recipe, details, provider,
                    h.getLevel(), power(Double.MAX_VALUE), () -> {});
            switch (outcome) {
                case "accepted" -> {
                    require(accepted && task.acceptedCopies.equals(admitted) && task.waiting.equals(offered.outputs()),
                            "settlement differs from admitted count");
                    require(task.receiveBig(output, offered.outputs().get(output), Actionable.MODULATE)
                            .equals(offered.outputs().get(output)) && task.waiting.isEmpty(), "exact output receipt was truncated");
                }
                case "rejected" -> require(!accepted && !task.dispatchFailed && task.waiting.isEmpty()
                        && task.escrow.get(input).equals(originalInputs), "confirmed rejection must refund once");
                case "uncertain" -> require(!accepted && task.dispatchFailed && task.acceptedCopies.signum() == 0
                        && task.escrow.get(input).equals(originalInputs.subtract(offered.inputs().get(input))),
                        "unknown receipt must not invent acceptance or refund");
            }
        }
        System.out.println("AE2LT_NEOECO_EXACT_RECEIPT_PASS");
        h.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 20)
    public static void deferredSingleProviderReturnsAfterExactDispatchAccounting(GameTestHelper h) {
        var details = details(h); var recipe = recipe(h, details); var job = job(recipe, BigInteger.ONE);
        class Deferred extends Provider implements DeferredCraftingProvider {
            Deferred() { super(details); }
            public boolean pushPattern(IPatternDetails p, KeyCounter[] input, OutputSink sink) {
                require(job.acceptedCopies.signum() == 0, "count committed before provider result");
                var outputs = new KeyCounter(); outputs.add(output(), 3);
                require(sink.enqueue(outputs), "deferred output rejected");
                require(!job.escrow.containsKey(output()), "output delivered before dispatch committed");
                return true;
            }
            public boolean pushPattern(IPatternDetails p, KeyCounter[] input) {
                throw new AssertionError("deferred single contract bypassed");
            }
        }
        long tick = h.getLevel().getGameTime();
        require(new BigProviderDispatcher().dispatch(job, recipe, details, new Deferred(), h.getLevel(),
                power(100), tick, () -> {}) == 1, "single deferred dispatch failed");
        require(job.acceptedCopies.equals(BigInteger.ONE) && job.waiting.isEmpty(), "return missing after accounting");
        require(job.advanceStreaming() && job.returning, "completed single dispatch still waiting");
        require(job.escrow.equals(Map.of(output(), BigInteger.valueOf(3))), "deferred output changed");
        require(tick == h.getLevel().getGameTime(), "return crossed tick");
        h.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 20)
    public static void deferredPartialBatchAndCancellationRetainEveryPhysicalOutput(GameTestHelper h) {
        var details = details(h); var recipe = recipe(h, details); var job = job(recipe, N);
        class DeferredBatch extends Provider implements IBatchCraftingProvider {
            DeferredBatch() { super(details); }
            public long getBatchCapacity(IPatternDetails p) { return 10; }
            public long pushBatch(IPatternDetails p, KeyCounter[] input, long count) {
                throw new AssertionError("job context was lost");
            }
            public long pushBatch(IPatternDetails p, KeyCounter[] input, long count, BatchJobView view) {
                require(view instanceof DeferredCraftingProvider.Job, "exact job cannot receive deferred output");
                var sink = ((DeferredCraftingProvider.Job) view).deferredOutputSink();
                var outputs = new KeyCounter(); outputs.add(output(), 21);
                require(sink != null && sink.enqueue(outputs), "batch output rejected");
                require(!job.escrow.containsKey(output()), "batch returned before partial acceptance settled");
                job.cancel();
                return count - 7;
            }
        }
        require(new BigProviderDispatcher().dispatch(job, recipe, details, new DeferredBatch(), h.getLevel(),
                power(1000), 1, () -> {}) == 7, "cancel during dispatch broke settlement");
        require(job.returning && !job.dispatchFailed, "cancelled batch became indeterminate");
        require(job.escrow.get(raw()).equals(N.multiply(BigInteger.TWO).subtract(BigInteger.valueOf(14))),
                "cancel refunded accepted input");
        require(job.escrow.get(output()).equals(BigInteger.valueOf(21)), "cancel lost deferred physical output");
        require(job.waiting.isEmpty(), "cancelled batch recreated waiting ownership");
        var restored = BigCraftingJob.load(job.save(h.getLevel().registryAccess()), h.getLevel().registryAccess());
        require(restored.escrow.equals(job.escrow), "cancelled physical output lost after reload");
        h.succeed();
    }
    private static final class Batch extends Provider implements IBatchCraftingProvider {
        long offered, accepted = 7;
        BigCraftingJob synchronous;
        Batch(IPatternDetails p) { super(p); }
        public long getBatchCapacity(IPatternDetails p) { return Long.MAX_VALUE; }
        public long pushBatch(IPatternDetails p, KeyCounter[] template, long count) {
            require(template[0].get(raw()) == 2, "batch template was scaled");
            offered = count;
            if (synchronous != null) require(synchronous.receive(output(), accepted * 3, Actionable.MODULATE)
                    == accepted * 3, "synchronous receipt lost");
            return count - accepted;
        }
    }

    @GameTest(template = "empty", timeoutTicks = 20)
    public static void ordinaryProviderKeepsHugeRemainderAndWaitsForActualOutput(GameTestHelper h) {
        var details = details(h); var recipe = recipe(h, details); var job = job(recipe, N);
        var provider = new Provider(details); var dispatcher = new BigProviderDispatcher();
        require(dispatcher.dispatch(job, recipe, details, provider, h.getLevel(), power(100), 1, () -> {}) == 1,
                "ordinary provider rejected because order exceeds long");
        require(job.remainingStepCopies().equals(N.subtract(BigInteger.ONE)), "remaining count truncated");
        require(job.escrow.get(raw()).equals(N.multiply(BigInteger.TWO).subtract(BigInteger.TWO)), "wrong input ownership");
        require(!job.escrow.containsKey(output()) && job.waiting.get(output()).equals(BigInteger.valueOf(3)), "fabricated output");
        require(!job.advanceStreaming(), "advanced before all copies and returns");
        var restored = BigCraftingJob.load(job.save(h.getLevel().registryAccess()), h.getLevel().registryAccess());
        require(restored.acceptedCopies.equals(BigInteger.ONE) && restored.waiting.equals(job.waiting), "restart lost in-flight work");
        require(restored.receive(output(), 10, Actionable.SIMULATE) == 3 && restored.waiting.equals(job.waiting), "simulation mutated");
        require(restored.receive(output(), 10, Actionable.MODULATE) == 3 && restored.waiting.isEmpty(), "return not capped at requested");
        restored.cancel();
        require(restored.escrow.get(raw()).equals(N.multiply(BigInteger.TWO).subtract(BigInteger.TWO)), "cancel duplicated machine inputs");
        require(restored.escrow.get(output()).equals(BigInteger.valueOf(3)), "cancel lost returned output");
        h.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 20)
    public static void longBatchPartialAcceptanceAndSynchronousReturnsAreExact(GameTestHelper h) {
        var details = details(h); var recipe = recipe(h, details); var job = job(recipe, N);
        var batch = new Batch(details); batch.synchronous = job;
        require(new BigProviderDispatcher().dispatch(job, recipe, details, batch, h.getLevel(), power(Double.MAX_VALUE), 1, () -> {}) == 7,
                "partial batch count lost");
        require(batch.offered == Long.MAX_VALUE / 3, "output transfer exceeded long boundary");
        require(job.acceptedCopies.equals(BigInteger.valueOf(7)) && job.waiting.isEmpty(), "partial/synchronous output mismatch");
        require(job.escrow.get(raw()).equals(N.multiply(BigInteger.TWO).subtract(BigInteger.valueOf(14))), "rejected inputs not refunded");
        require(job.escrow.get(output()).equals(BigInteger.valueOf(21)), "synchronous outputs changed");
        var restored = BigCraftingJob.load(job.save(h.getLevel().registryAccess()), h.getLevel().registryAccess());
        require(restored.escrow.equals(job.escrow), "partial batch changed after restart");
        h.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 20)
    public static void orderBeyondLongCompletesInBoundedPhysicalBatches(GameTestHelper h) {
        var details = details(h); var recipe = recipe(h, details);
        var copies = BigInteger.valueOf(Long.MAX_VALUE).add(BigInteger.TEN);
        var job = job(recipe, copies);
        int[] calls = {0};
        var provider = new IBatchCraftingProvider() {
            public List<IPatternDetails> getAvailablePatterns() { return List.of(details); }
            public boolean isBusy() { return false; }
            public long pushBatch(IPatternDetails p, KeyCounter[] template, long n) {
                require(n > 0 && n <= Long.MAX_VALUE / 3, "unbounded physical transfer");
                calls[0]++;
                return 0;
            }
        };
        var dispatcher = new BigProviderDispatcher();
        while (!job.returning && calls[0] < 5) {
            long n = dispatcher.dispatch(job, recipe, details, provider, h.getLevel(), power(Double.MAX_VALUE), 1, () -> {});
            require(n > 0 && !job.advanceStreaming(), "completed before real return");
            require(job.receive(output(), Math.multiplyExact(n, 3), Actionable.MODULATE) == n * 3, "return truncated");
            job.advanceStreaming();
        }
        require(job.returning && calls[0] == 4, "large order did not finish in four bounded calls");
        require(job.escrow.equals(Map.of(output(), copies.multiply(BigInteger.valueOf(3)))), "final exact inventory changed");
        h.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 20)
    public static void preparedAdmissionAndEnergyLimitOnlyAcceptedInputs(GameTestHelper h) {
        var details = details(h); var recipe = recipe(h, details); var job = job(recipe, BigInteger.TEN);
        long[] preparedOffer = {0};
        var provider = new IBatchCraftingProvider() {
            public List<IPatternDetails> getAvailablePatterns() { return List.of(details); }
            public boolean isBusy() { return false; }
            public long pushBatch(IPatternDetails p, KeyCounter[] template, long n) {
                throw new AssertionError("prepared admission bypassed");
            }
            public PreparedBatch prepareBatch(IPatternDetails p, KeyCounter[] template, long n, BatchJobView view) {
                preparedOffer[0] = n;
                return new PreparedBatch() {
                    public long capacity() { return 2; }
                    public long push(long n) { require(n == 2, "prepared capacity exceeded"); return 1; }
                };
            }
        };
        long received = new BigProviderDispatcher().dispatch(job, recipe, details, provider, h.getLevel(), power(7), 1, () -> {});
        require(preparedOffer[0] == 3 && received == 1, "energy/admission/partial acceptance mismatch");
        require(job.escrow.get(raw()).equals(BigInteger.valueOf(18))
                && job.waiting.get(output()).equals(BigInteger.valueOf(3)), "charged rejected work");
        h.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 20)
    public static void oneCopyBatchCapacityStillUsesItsJobAwareContract(GameTestHelper h) {
        var details = details(h); var recipe = recipe(h, details); var job = job(recipe, N);
        var provider = new IBatchCraftingProvider() {
            public List<IPatternDetails> getAvailablePatterns() { return List.of(details); }
            public boolean isBusy() { return false; }
            public long getBatchCapacity(IPatternDetails p) { return 1; }
            public long pushBatch(IPatternDetails p, KeyCounter[] template, long n) {
                throw new AssertionError("lost job context at one-copy capacity");
            }
            public long pushBatch(IPatternDetails p, KeyCounter[] template, long n, BatchJobView view) {
                require(n == 1 && view.craftingId().equals(job.id), "invalid one-copy batch context");
                return 0;
            }
        };
        require(new BigProviderDispatcher().dispatch(job, recipe, details, provider, h.getLevel(), power(100), 1, () -> {}) == 1,
                "one-copy batch refused");
        h.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 20)
    public static void rejectionRefundsButIndeterminateOwnershipDoesNotRetry(GameTestHelper h) {
        var details = details(h); var recipe = recipe(h, details); var job = job(recipe, BigInteger.TEN);
        var provider = new Provider(details); provider.accept = false;
        var dispatcher = new BigProviderDispatcher();
        dispatcher.dispatch(job, recipe, details, provider, h.getLevel(), power(100), 1, () -> {});
        require(job.waiting.isEmpty() && job.escrow.get(raw()).equals(BigInteger.valueOf(20)), "rejection lost stock");
        provider.fail = true;
        dispatcher.dispatch(job, recipe, details, provider, h.getLevel(), power(100), 2, () -> {});
        require(job.dispatchFailed && job.escrow.get(raw()).equals(BigInteger.valueOf(18)), "uncertain inputs refunded");
        dispatcher.dispatch(job, recipe, details, provider, h.getLevel(), power(100), 3, () -> {});
        require(provider.calls == 2, "indeterminate call was retried");
        job.cancel();
        require(job.waiting.isEmpty() && job.escrow.get(raw()).equals(BigInteger.valueOf(18)), "cancel duplicated uncertain input");
        h.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 20)
    public static void exactPlanDisplaySurvivesNativePacketWithoutPreviewOnlyFlag(GameTestHelper h) {
        var details = details(h); var recipe = recipe(h, details);
        var stock = Map.of(raw(), N.multiply(BigInteger.TWO));
        var result = BigCraftingPlanner.plan(CraftGraph.<AEKey>builder().stockExact(raw(), stock.get(raw()))
                .pattern(recipe.pattern()).build(), output(), N.multiply(BigInteger.valueOf(3)), stock);
        require(result.executable(), "ordinary provider graph is not executable");
        var plan = new BigCraftingPlan(output(), N.multiply(BigInteger.valueOf(3)), result, "");
        var report = ExactPlanReports.get(plan.summary());
        require(!report.previewOnly(), "executable report marked preview-only");
        require(report.entries().get(output()).crafting().equals(N.multiply(BigInteger.valueOf(3))), "display count truncated");
        var buffer = new RegistryFriendlyByteBuf(Unpooled.buffer(), h.getLevel().registryAccess());
        var packet = new appeng.core.network.clientbound.CraftConfirmPlanPacket(plan.summary());
        appeng.core.network.clientbound.CraftConfirmPlanPacket.STREAM_CODEC.encode(buffer, packet);
        var decoded = appeng.core.network.clientbound.CraftConfirmPlanPacket.STREAM_CODEC.decode(buffer);
        require(report.equals(ExactPlanReports.get(decoded.plan())), "native packet changed exact quantities or executable flag");
        require(!ExactPlanReports.isPreview(decoded.plan()), "native decoded plan became preview only");
        buffer.release();
        h.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 40)
    public static void overloadedProviderBatchDefaultsOnAndCanBeDisabled(GameTestHelper h) {
        var level = h.getLevel();
        var base = h.absolutePos(new net.minecraft.core.BlockPos(2, 2, 2));
        level.setBlockAndUpdate(base, appeng.core.definitions.AEBlocks.CREATIVE_ENERGY_CELL.block().defaultBlockState());
        var overloadedPos = base.west();
        level.setBlockAndUpdate(overloadedPos, com.moakiee.ae2lt.registry.ModBlocks.OVERLOADED_PATTERN_PROVIDER.get()
                .defaultBlockState().setValue(appeng.block.crafting.PatternProviderBlock.PUSH_DIRECTION,
                        appeng.block.crafting.PushDirection.DOWN));
        level.setBlockAndUpdate(overloadedPos.below(), net.minecraft.world.level.block.Blocks.BARREL.defaultBlockState());

        var overloadedBe = (com.moakiee.ae2lt.blockentity.OverloadedPatternProviderBlockEntity)
                level.getBlockEntity(overloadedPos);
        var barrel = (net.minecraft.world.Container) level.getBlockEntity(overloadedPos.below());
        require(overloadedBe.isAdaptiveBatchEnabled(), "new overloaded providers must default to adaptive batching ON");

        var encoded = PatternDetailsHelper.encodeProcessingPattern(
                List.of(new GenericStack(raw(), 2)), List.of(new GenericStack(output(), 3)));
        overloadedBe.getExposedPatternInventory().setItemDirect(0, encoded);
        overloadedBe.getLogic().updatePatterns();

        h.runAfterDelay(5, () -> {
            var details = overloadedBe.getLogic().getAvailablePatterns().getFirst();
            var recipe = recipe(h, details);
            var dispatcher = new BigProviderDispatcher();

            var enabledJob = job(recipe, BigInteger.valueOf(2_000));
            long enabledReceived = dispatcher.dispatch(enabledJob, recipe, details, overloadedBe.getLogic(),
                    level, power(Double.MAX_VALUE), 10, () -> {});
            require(enabledReceived > 1L, "default-on overloaded provider must dispatch multiple copies");

            barrel.clearContent();
            overloadedBe.setAdaptiveBatchEnabled(false);
            var disabledJob = job(recipe, BigInteger.valueOf(100));
            long disabledReceived = dispatcher.dispatch(disabledJob, recipe, details, overloadedBe.getLogic(),
                    level, power(Double.MAX_VALUE), 11, () -> {});
            require(disabledReceived == 1L, "per-provider OFF must restore one-copy dispatch");

            var oldSave = overloadedBe.saveWithoutMetadata(level.registryAccess());
            require(oldSave.contains("AdaptiveBatchEnabled") && !oldSave.getBoolean("AdaptiveBatchEnabled"),
                    "an explicitly disabled provider must save its OFF state");
            var loadedDisabled = new com.moakiee.ae2lt.blockentity.OverloadedPatternProviderBlockEntity(
                    overloadedPos, overloadedBe.getBlockState());
            loadedDisabled.loadWithComponents(oldSave, level.registryAccess());
            require(!loadedDisabled.isAdaptiveBatchEnabled(),
                    "loading an existing provider must preserve its explicitly saved OFF state");

            overloadedBe.setAdaptiveBatchEnabled(true);
            var enabledSave = overloadedBe.saveWithoutMetadata(level.registryAccess());
            var loadedEnabled = new com.moakiee.ae2lt.blockentity.OverloadedPatternProviderBlockEntity(
                    overloadedPos, overloadedBe.getBlockState());
            loadedEnabled.loadWithComponents(enabledSave, level.registryAccess());
            require(loadedEnabled.isAdaptiveBatchEnabled(),
                    "loading an existing provider must preserve its explicitly saved ON state");

            oldSave.remove("AdaptiveBatchEnabled");
            var loadedLegacy = new com.moakiee.ae2lt.blockentity.OverloadedPatternProviderBlockEntity(
                    overloadedPos, overloadedBe.getBlockState());
            loadedLegacy.loadWithComponents(oldSave, level.registryAccess());
            require(!loadedLegacy.isAdaptiveBatchEnabled(),
                    "legacy provider data without AdaptiveBatchEnabled must preserve the old OFF default");
            h.succeed();
        });
    }
}
