package com.moakiee.ae2lt.mixin;

import java.util.concurrent.Future;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import appeng.api.networking.IGrid;
import appeng.api.stacks.AEKey;
import appeng.api.storage.ISubMenuHost;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import appeng.api.networking.crafting.ICraftingPlan;
import appeng.menu.guisync.GuiSync;
import appeng.menu.me.crafting.CraftConfirmMenu;

import com.moakiee.ae2lt.crafting.report.CraftingReportDiagnostics;
import com.moakiee.ae2lt.crafting.report.CraftingReportMenuState;
import com.moakiee.ae2lt.crafting.report.CraftingPlanningReportState;
import com.moakiee.ae2lt.crafting.report.CraftingPlanningFailurePresentation;
import com.moakiee.thunderbolt.api.crafting.PlanningOutcome;
import com.moakiee.thunderbolt.api.crafting.ExactCraftingPlan;
import com.moakiee.ae2lt.crafting.report.MissingSeedSync;
import com.moakiee.ae2lt.crafting.report.UnencodedLoopDiagnostics;
import com.moakiee.ae2lt.crafting.report.UnencodedLoopEncoder;
import com.moakiee.ae2lt.crafting.report.UnencodedLoopSync;
import com.moakiee.ae2lt.crafting.timewheel.TimeWheelCraftingCPU;
import com.moakiee.ae2lt.crafting.timewheel.TimeWheelCraftingCpuPool;
import com.moakiee.thunderbolt.api.crafting.CraftingPlanningEngines;
import com.moakiee.thunderbolt.core.crafting.algorithm.CraftingAlgorithmCalculationStatus;

@Mixin(value = CraftConfirmMenu.class, remap = false, priority = 1100)
public abstract class CraftConfirmMenuReportMixin implements CraftingReportMenuState {
    @Unique private final CraftingPlanningReportState ae2lt$planning = new CraftingPlanningReportState();
    @Unique @GuiSync(30_102) private String ae2lt$planningStatus = "";
    @Unique @GuiSync(30_103) private String ae2lt$planningReasons = "";
    @Unique @GuiSync(30_104) private long ae2lt$planningRevision;
    @Shadow public abstract void setPlan(appeng.menu.me.crafting.CraftingPlanSummary plan);

    @Override public PlanningOutcome ae2lt$getPlanningOutcome() {
        return CraftingPlanningReportState.decode(ae2lt$planningStatus, ae2lt$planningReasons);
    }
    @Override public long ae2lt$getPlanningRevision() { return ae2lt$planningRevision; }
    @Override public boolean ae2lt$isPlanningManaged() { return ae2lt$shouldShowReport(); }

    @Unique private void ae2lt$syncPlanningState() {
        ae2lt$planningStatus = ae2lt$planning.statusName();
        ae2lt$planningReasons = ae2lt$planning.reasonNames();
        ae2lt$planningRevision = ae2lt$planning.revision();
    }

    @Unique private void ae2lt$readPlanningOutcome() {
        if (!ae2lt$serverMenu || job == null) return;
        var current = job;
        long revision = ae2lt$planning.observe(current);
        if (current.isDone()) {
            try {
                var finished = current.isCancelled() ? null : current.get();
                var snapshot = CraftingAlgorithmCalculationStatus.outcome(current);
                var outcome = finished instanceof ExactCraftingPlan exact ? exact.planningOutcome()
                        : snapshot == null ? PlanningOutcome.unclassified() : snapshot.outcome();
                if (job == current) ae2lt$planning.complete(current, revision, finished, outcome);
                if (current.isCancelled() && job == current && ae2lt$isPlanningManaged()) {
                    CraftingAlgorithmCalculationStatus.forget(current);
                    job = null;
                    result = null;
                    setPlan(null);
                }
            } catch (java.util.concurrent.ExecutionException | java.util.concurrent.CancellationException error) {
                var cause = CraftingPlanningFailurePresentation.unwrap(error);
                if (cause instanceof Error fatal && !(fatal instanceof StackOverflowError)) throw fatal;
                if (job == current) {
                    if (CraftingPlanningFailurePresentation.failure(error).status() == PlanningOutcome.Status.INTERNAL_ERROR)
                        com.mojang.logging.LogUtils.getLogger().error("Crafting calculation failed", cause);
                    ae2lt$planning.complete(current, revision, null, CraftingPlanningFailurePresentation.failure(error));
                    if (ae2lt$isPlanningManaged()) {
                        // Preserve typed failure in our report instead of the native generic error/close path.
                        CraftingAlgorithmCalculationStatus.forget(current);
                        job = null;
                        result = null;
                        setPlan(null);
                    }
                }
            } catch (InterruptedException error) {
                Thread.currentThread().interrupt();
                current.cancel(true);
                ae2lt$planning.complete(current, revision, null, CraftingPlanningFailurePresentation.failure(error));
            }
        }
        ae2lt$syncPlanningState();
    }

    @WrapOperation(method = "broadcastChanges", remap = true,
            at = @At(value = "INVOKE", target = "Ljava/util/concurrent/Future;isDone()Z", remap = false))
    private boolean ae2lt$readTerminalBeforeNativeGet(Future<ICraftingPlan> checked, Operation<Boolean> original) {
        boolean done = original.call(checked);
        if (done && job == checked) ae2lt$readPlanningOutcome();
        // A failure may complete after the HEAD hook. Retire it before native get/close as well.
        return done && job == checked;
    }

    @Inject(method = "startJob", at = @At("HEAD"), cancellable = true)
    private void ae2lt$guardPlanningOutcome(CallbackInfo ci) {
        if (ae2lt$serverMenu && ae2lt$isPlanningManaged() && !ae2lt$planning.canStart(result, job)) ci.cancel();
    }

    @Inject(method = "removed", at = @At("HEAD"), remap = true)
    private void ae2lt$retirePlanning(net.minecraft.world.entity.player.Player player, CallbackInfo ci) {
        if (!ae2lt$serverMenu) return;
        if (job != null) job.cancel(true);
        ae2lt$planning.reset();
        ae2lt$syncPlanningState();
    }

    @Inject(method = "setJob", at = @At("HEAD"))
    private void ae2lt$replacePlanningJob(Future<ICraftingPlan> replacement, CallbackInfo ci) {
        if (job != replacement) {
            CraftingAlgorithmCalculationStatus.forget(job);
            if (job != null) job.cancel(true);
            ae2lt$planning.reset();
            ae2lt$syncPlanningState();
        }
    }
    @Shadow
    private IGrid getGrid() {
        throw new AssertionError();
    }

    @Unique
    private boolean ae2lt$serverMenu;

    @Unique
    @GuiSync(30_101)
    private boolean ae2lt$showReport;

    @Unique
    private int ae2lt$replanDelay;

    @Inject(method = "<init>", at = @At("RETURN"))
    private void ae2lt$captureMenuSide(int id, Inventory inventory, ISubMenuHost host, CallbackInfo ci) {
        ae2lt$serverMenu = !inventory.player.level().isClientSide();
    }

    @Inject(method = "broadcastChanges()V", at = @At("HEAD"), remap = true)
    private void ae2lt$syncReportAvailability(CallbackInfo ci) {
        if (!ae2lt$serverMenu) {
            return;
        }
        if (ae2lt$replanDelay > 0 && --ae2lt$replanDelay == 0) {
            ((CraftConfirmMenu) (Object) this).replan();
        }
        IGrid grid = getGrid();
        boolean hasTianshu = false;
        if (grid != null) {
            for (var cpu : grid.getCraftingService().getCpus()) {
                hasTianshu |= cpu instanceof TimeWheelCraftingCPU || cpu instanceof TimeWheelCraftingCpuPool;
            }
        }
        // The report belongs to Thunderbolt-proxied planning. Merely having a Tianshu CPU
        // on the grid must not replace AE2's native confirmation screen when the player
        // explicitly selected the vanilla planner.
        var selectedPlanner = CraftingAlgorithmCalculationStatus.selected(job);
        // AE2 clears the completed Future after building the summary. Once that happens the
        // calculation-status lookup returns null, so retain the last resolved choice instead of
        // resetting the client back to the native screen on the following broadcast tick.
        if (selectedPlanner != null) {
            ae2lt$showReport = hasTianshu
                    && !CraftingPlanningEngines.VANILLA_ID.equals(selectedPlanner);
        }
        ae2lt$readPlanningOutcome();
    }

    @Override
    public boolean ae2lt$shouldShowReport() {
        return ae2lt$showReport || ((Object)this instanceof com.moakiee.thunderbolt.api.crafting.CraftingRequestMenu big && big.thunderbolt$isExactRequest());
    }

    @Shadow
    private Future<ICraftingPlan> job;

    @Shadow
    private ICraftingPlan result;

    @Unique
    @GuiSync(30_100)
    private long ae2lt$calculationNanos;

    @Unique
    private long ae2lt$calculationStartedNanos;

    @Unique
    @GuiSync(30_105)
    private UnencodedLoopSync ae2lt$unencodedLoops;

    @Unique
    @GuiSync(30_106)
    private MissingSeedSync ae2lt$missingSeeds;

    @Inject(method = "<init>", at = @At("RETURN"))
    private void ae2lt$initializeReportTimer(
            int id, Inventory inventory, ISubMenuHost host, CallbackInfo ci) {
        ae2lt$clearLoopDiagnostics();
        // Some callers install a pre-started Future through setJob rather than planJob.
        // Start timing when the menu is created so that path cannot fall back to nanoTime() - 0.
        ae2lt$calculationStartedNanos = System.nanoTime();
    }

    @Inject(method = "planJob", at = @At("HEAD"))
    private void ae2lt$resetReportDiagnostics(
            CallbackInfoReturnable<Boolean> cir) {
        ae2lt$showReport = false;
        ae2lt$calculationNanos = 0L;
        ae2lt$replanDelay = 0;
        ae2lt$clearLoopDiagnostics();
        ae2lt$calculationStartedNanos = System.nanoTime();
        ae2lt$planning.reset();
        ae2lt$syncPlanningState();
    }

    @Unique
    private void ae2lt$clearLoopDiagnostics() {
        ae2lt$unencodedLoops = UnencodedLoopSync.none();
        ae2lt$missingSeeds = MissingSeedSync.none();
    }

    @Inject(
            method = "broadcastChanges()V", remap = true,
            at = @At(
                    value = "INVOKE",
                    remap = false, target = "Lappeng/menu/me/crafting/CraftingPlanSummary;fromJob("
                            + "Lappeng/api/networking/IGrid;"
                            + "Lappeng/api/networking/security/IActionSource;"
                            + "Lappeng/api/networking/crafting/ICraftingPlan;)"
                            + "Lappeng/menu/me/crafting/CraftingPlanSummary;"))
    private void ae2lt$captureReportDiagnostics(CallbackInfo ci) {
        // Core may upgrade an overflowing long request to a new exact job in its HEAD hook.
        ae2lt$readPlanningOutcome();
        if (ae2lt$calculationNanos == 0L && result != null && job != null && job.isDone()) {
            // AE2 clears job immediately after building the summary, so capture the finished
            // calculation before that write. The menu-wall-clock value covers planners that do
            // not execute CraftingCalculation and is only used when no worker measurement exists.
            long fallbackNanos = ae2lt$calculationStartedNanos > 0L
                    ? Math.max(0L, System.nanoTime() - ae2lt$calculationStartedNanos)
                    : 0L;
            long measuredNanos = CraftingReportDiagnostics.take(result, fallbackNanos);
            if (measuredNanos > 0L) {
                ae2lt$calculationNanos = measuredNanos;
            }
        }
        ae2lt$clearLoopDiagnostics();
        if (result != null && ae2lt$serverMenu && ae2lt$showReport) {
            var menu = (CraftConfirmMenu) (Object) this;
            ae2lt$unencodedLoops = UnencodedLoopDiagnostics.diagnose(getGrid(), menu.getPlayer().level(), result);
            ae2lt$missingSeeds = MissingSeedSync.diagnose(result);
        }
    }

    @Override
    public long ae2lt$getCalculationNanos() {
        return ae2lt$calculationNanos;
    }

    @Override
    public UnencodedLoopSync ae2lt$getUnencodedLoops() {
        return ae2lt$unencodedLoops;
    }

    @Override
    public MissingSeedSync ae2lt$getMissingSeeds() {
        return ae2lt$missingSeeds;
    }

    @Override
    public void ae2lt$encodeUnencodedLoop(ServerPlayer player, AEKey what, int candidate,
                                         int executionSeedMultiplier, int storedTaskMultiplier) {
        var grid = getGrid();
        var entry = ae2lt$unencodedLoops.find(what);
        var menu = (CraftConfirmMenu) (Object) this;
        if (!ae2lt$serverMenu || grid == null || job != null || ae2lt$replanDelay != 0
                || entry == null || candidate < 0 || candidate >= entry.loops().size()
                || !menu.stillValid(player)) {
            return;
        }
        if (UnencodedLoopEncoder.encodeAndUpload(player, grid, what, candidate,
                executionSeedMultiplier, storedTaskMultiplier)) {
            // Let AE2 refresh its craftable-pattern index before planning again.
            ae2lt$replanDelay = 2;
            ae2lt$clearLoopDiagnostics();
        }
    }
}
