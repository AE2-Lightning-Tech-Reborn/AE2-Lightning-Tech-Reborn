package com.moakiee.ae2lt.mixin;

import com.moakiee.ae2lt.crafting.report.AutoLoopSummary;
import com.moakiee.ae2lt.crafting.report.CraftingSubmitDiagnostics;
import java.util.concurrent.Future;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import appeng.api.networking.IGrid;
import appeng.api.networking.security.IActionSource;
import appeng.menu.AEBaseMenu;
import net.minecraft.world.inventory.MenuType;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.moakiee.ae2lt.crafting.runtime.OrderPriority;
import com.moakiee.ae2lt.network.tianshu.EncodeUnencodedLoopPacket;
import net.minecraft.server.level.ServerPlayer;
import appeng.api.storage.ISubMenuHost;
import net.minecraft.world.entity.player.Inventory;
import appeng.api.networking.crafting.ICraftingPlan;
import appeng.api.networking.crafting.ICraftingCPU;
import appeng.api.networking.crafting.ICraftingRequester;
import appeng.api.networking.crafting.ICraftingService;
import appeng.api.networking.crafting.ICraftingSubmitResult;
import net.minecraft.network.chat.Component;
import appeng.menu.guisync.GuiSync;
import appeng.menu.me.crafting.CraftConfirmMenu;

import com.moakiee.ae2lt.crafting.report.CraftingReportDiagnostics;
import com.moakiee.ae2lt.crafting.report.CraftingReportMenuState;
import com.moakiee.ae2lt.crafting.report.MissingSeedSync;
import com.moakiee.ae2lt.crafting.report.UnencodedLoopDiagnostics;
import com.moakiee.ae2lt.crafting.report.UnencodedLoopEncoder;
import com.moakiee.ae2lt.crafting.report.UnencodedLoopSync;
import com.moakiee.ae2lt.crafting.timewheel.TimeWheelCraftingCPU;
import com.moakiee.ae2lt.crafting.timewheel.TimeWheelCraftingCpuPool;
import com.moakiee.thunderbolt.api.crafting.CraftingPlanningEngines;
import com.moakiee.thunderbolt.core.crafting.algorithm.CraftingAlgorithmCalculationStatus;

// Data Energistics merges an additional long-amount entry point at priority 1000.
@Mixin(value = CraftConfirmMenu.class, remap = false, priority = 1100)
public abstract class CraftConfirmMenuReportMixin extends AEBaseMenu implements CraftingReportMenuState {
    protected CraftConfirmMenuReportMixin(MenuType<?> type, int id, Inventory inventory, Object host) {
        super(type, id, inventory, host);
    }

    @Unique
    @GuiSync(30_106)
    private boolean ae2lt$hasOrderPriority;

    @Unique
    private int ae2lt$orderPriority;

    @Override
    public boolean ae2lt$hasOrderPriority() {
        return ae2lt$hasOrderPriority;
    }

    @Override
    public int ae2lt$orderPriority() {
        return ae2lt$orderPriority;
    }

    @Override
    public void ae2lt$setOrderPriority(int value) {
        if (ae2lt$orderPriority == value) return;
        ae2lt$orderPriority = value;
        if (isClientSide()) sendClientAction(new appeng.menu.guisync.ClientActionKey<Integer>("ae2lt_order_priority"), value);
    }

    @ModifyExpressionValue(method = "startJob", at = @At(value = "INVOKE",
            target = "Lappeng/menu/me/crafting/CraftConfirmMenu;getActionSrc()Lappeng/api/networking/security/IActionSource;"))
    private IActionSource ae2lt$attachOrderPriority(IActionSource source) {
        return ae2lt$orderPriority == OrderPriority.MANUAL ? source : OrderPriority.manual(source, ae2lt$orderPriority);
    }

    @Unique
    @GuiSync(30_107)
    private Component ae2lt$submitErrorText = Component.empty();

    @Override
    public Component ae2lt$getSubmitErrorText() {
        return ae2lt$submitErrorText;
    }

    @Inject(method = "clearError", at = @At("HEAD"))
    private void ae2lt$clearSubmitErrorText(CallbackInfo ci) {
        ae2lt$submitErrorText = Component.empty();
    }

    @WrapOperation(method = "startJob", at = @At(value = "INVOKE",
            target = "Lappeng/api/networking/crafting/ICraftingService;submitJob("
                    + "Lappeng/api/networking/crafting/ICraftingPlan;"
                    + "Lappeng/api/networking/crafting/ICraftingRequester;"
                    + "Lappeng/api/networking/crafting/ICraftingCPU;Z"
                    + "Lappeng/api/networking/security/IActionSource;)"
                    + "Lappeng/api/networking/crafting/ICraftingSubmitResult;"))
    private ICraftingSubmitResult ae2lt$describeSubmitFailure(ICraftingService service, ICraftingPlan plan,
            ICraftingRequester requester, ICraftingCPU target, boolean prioritizePower, IActionSource source,
            Operation<ICraftingSubmitResult> original) {
        var submitted = original.call(service, plan, requester, target, prioritizePower, source);
        ae2lt$submitErrorText = CraftingSubmitDiagnostics.describe(submitted, plan, target, getGrid(), source);
        return submitted;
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

    @Inject(method = "<init>", at = @At("RETURN"))
    private void ae2lt$captureMenuSide(int id, Inventory inventory, ISubMenuHost host, CallbackInfo ci) {
        ae2lt$serverMenu = !inventory.player.level().isClientSide();
        ae2lt$orderPriority = OrderPriority.MANUAL;
        registerClientAction(new appeng.menu.guisync.ClientActionKey<Integer>("ae2lt_order_priority"), net.minecraft.network.codec.ByteBufCodecs.INT, this::ae2lt$setOrderPriority);
    }

    @Unique
    private int ae2lt$replanDelay;

    @Unique
    private UnencodedLoopDiagnostics.Diagnosis ae2lt$diagnosis;

    @Inject(method = "broadcastChanges", at = @At("HEAD"))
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
        ae2lt$hasOrderPriority = hasTianshu;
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

    // Assigned in the constructor hook rather than by field initializers so they are never null
    // when AE2 first syncs the menu; a null PacketWritable makes sendAllDataToRemote throw.
    @Unique
    @GuiSync(30_102)
    private UnencodedLoopSync ae2lt$unencodedLoops;

    @Unique
    @GuiSync(30_104)
    private AutoLoopSummary ae2lt$autoLoop;

    @Unique
    @GuiSync(30_105)
    private boolean ae2lt$loopSearchLimit;

    @Unique
    @GuiSync(30_103)
    private MissingSeedSync ae2lt$missingSeeds;

    @Inject(method = "<init>", at = @At("RETURN"))
    private void ae2lt$initializeReportTimer(
            int id, Inventory inventory, ISubMenuHost host, CallbackInfo ci) {
        ae2lt$autoLoop = AutoLoopSummary.NONE;
        ae2lt$unencodedLoops = UnencodedLoopSync.none();
        ae2lt$missingSeeds = MissingSeedSync.none();
        // Some callers install a pre-started Future through setJob rather than planJob.
        // Start timing when the menu is created so that path cannot fall back to nanoTime() - 0.
        ae2lt$calculationStartedNanos = System.nanoTime();
    }

    @Inject(method = {"planJob", "data_energistics$planJob"}, at = @At("HEAD"))
    private void ae2lt$resetReportDiagnostics(
            CallbackInfoReturnable<Boolean> cir) {
        ae2lt$submitErrorText = Component.empty();
        ae2lt$loopSearchLimit = false;
        ae2lt$autoLoop = AutoLoopSummary.NONE;
        ae2lt$showReport = false;
        ae2lt$diagnosis = UnencodedLoopDiagnostics.Diagnosis.EMPTY;
        ae2lt$replanDelay = 0;
        ae2lt$calculationNanos = 0L;
        ae2lt$unencodedLoops = UnencodedLoopSync.none();
        ae2lt$missingSeeds = MissingSeedSync.none();
        ae2lt$calculationStartedNanos = System.nanoTime();
    }

    @Inject(
            method = "broadcastChanges",
            at = @At(
                    value = "INVOKE",
                    target = "Lappeng/menu/me/crafting/CraftingPlanSummary;fromJob("
                            + "Lappeng/api/networking/IGrid;"
                            + "Lappeng/api/networking/security/IActionSource;"
                            + "Lappeng/api/networking/crafting/ICraftingPlan;)"
                            + "Lappeng/menu/me/crafting/CraftingPlanSummary;"))
    private void ae2lt$captureReportDiagnostics(CallbackInfo ci) {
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
        if (result != null && ae2lt$serverMenu) {
            ae2lt$loopSearchLimit = CraftingReportDiagnostics.reachedLoopSearchLimit(result);
            ae2lt$autoLoop = AutoLoopSummary.of(result);
            ae2lt$diagnosis = UnencodedLoopDiagnostics.diagnose(
                    getGrid(), ((CraftConfirmMenu) (Object) this).getPlayer().level(), result);
            ae2lt$unencodedLoops = ae2lt$diagnosis.sync();
            if (ae2lt$shouldShowReport()) ae2lt$missingSeeds = MissingSeedSync.diagnose(result);
        }
    }

    @Override
    public boolean ae2lt$reachedLoopSearchLimit() {
        return ae2lt$loopSearchLimit;
    }

    @Override
    public AutoLoopSummary ae2lt$getAutoLoop() {
        return ae2lt$autoLoop;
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
    public void ae2lt$encodeUnencodedLoop(ServerPlayer player, EncodeUnencodedLoopPacket request) {
        var grid = getGrid();
        if (!ae2lt$serverMenu || grid == null || ae2lt$diagnosis == null || ae2lt$replanDelay > 0) return;
        var payload = ae2lt$diagnosis.resolve(request.what(), request.revision(), request.candidate());
        if (UnencodedLoopEncoder.encode(player, grid, payload, request)) {
            // AE2 rebuilds the craftable pattern index at the end of the grid tick.
            ae2lt$replanDelay = 2;
        }
    }
}
