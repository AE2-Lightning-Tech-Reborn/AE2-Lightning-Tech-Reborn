package com.moakiee.ae2lt.mixin.thunderbolt;

import java.util.ArrayList;
import java.util.function.Consumer;

import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.MenuType;

import appeng.api.config.CpuSelectionMode;
import appeng.api.networking.crafting.ICraftingCPU;
import appeng.api.stacks.AEKey;
import appeng.api.stacks.KeyCounter;
import appeng.core.network.clientbound.CraftingStatusPacket;
import appeng.me.cluster.implementations.CraftingCPUCluster;
import appeng.menu.AEBaseMenu;
import appeng.menu.guisync.GuiSync;
import appeng.menu.me.common.IncrementalUpdateHelper;
import appeng.menu.me.crafting.CraftingCPUMenu;
import appeng.menu.me.crafting.CraftingStatus;
import appeng.menu.me.crafting.CraftingStatusEntry;
import appeng.menu.me.crafting.CraftingStatusMenu;

import com.moakiee.ae2lt.crafting.timewheel.Ae2LtTimeWheelCraftingCpuLogic;
import com.moakiee.ae2lt.crafting.timewheel.SeedRecoveryMenuState;
import com.moakiee.ae2lt.crafting.timewheel.DispatchWait;
import com.moakiee.ae2lt.crafting.timewheel.DispatchWaitMenu;
import com.moakiee.ae2lt.crafting.timewheel.TimeWheelCraftingCPU;

@Mixin(value = CraftingCPUMenu.class, remap = false)
public abstract class TimeWheelCraftingCPUMenuMixin extends AEBaseMenu implements SeedRecoveryMenuState, DispatchWaitMenu {
    @Shadow @Final private appeng.api.networking.IGrid grid;
    @Unique @GuiSync(30301) private String ae2lt$waitRows = "";
    @Unique @GuiSync(30302) private int ae2lt$waitRevision;
    @Unique @GuiSync(30303) private String ae2lt$located = "";
    @Unique private java.util.Map<Long, DispatchWait> ae2lt$observations = java.util.Map.of();
    @Unique private long ae2lt$nextRefresh;

    @Override public String ae2lt$waits() {
        String prefix = ae2lt$selectedSerial() + "/";
        return ae2lt$waitRows.startsWith(prefix) ? ae2lt$waitRows.substring(prefix.length()) : "";
    }
    @Override public int ae2lt$revision() { return ae2lt$waitRevision; }
    @Override public String ae2lt$location() { return ae2lt$located; }
    @Override public void ae2lt$locate(long serial, int index) {
        if (isClientSide()) sendClientAction(new appeng.menu.guisync.ClientActionKey<DispatchWaitMenu.Request>("ltLocate"),new DispatchWaitMenu.Request(
                ae2lt$selectedSerial(),serial,index,ae2lt$waitRevision));
    }

    @Inject(method = "<init>", at = @At("RETURN"))
    private void ae2lt$initWait(MenuType<?> type,int id,Inventory inventory,Object host,CallbackInfo ci) {
        registerClientAction(new appeng.menu.guisync.ClientActionKey<DispatchWaitMenu.Request>("ltLocate"), DispatchWaitMenu.Request.STREAM_CODEC, this::ae2lt$locateServer);
    }

    @Unique private void ae2lt$locateServer(DispatchWaitMenu.Request request) {
        if (request == null || request.cpu() != ae2lt$selectedSerial() || request.revision() != ae2lt$waitRevision
                || !isValidMenu() || !stillValid(getPlayer()) || getPlayer().containerMenu != this) return;
        var previous = ae2lt$observations.get(request.serial());
        if (previous == null || previous.providers().isEmpty()) return;
        var current = ae2lt$collectWaits().get(request.serial());
        if (!previous.equals(current)) return;
        var location = current.location(request.index(),grid);
        if (location != null) ae2lt$located = System.nanoTime() + "/" + location.pos().asLong() + "/" + location.face() + "/" + location.dimension();
    }

    @Unique private java.util.Map<Long, DispatchWait> ae2lt$collectWaits() {
        var rows = new java.util.LinkedHashMap<Long, DispatchWait>();
        if (thunderbolt$timeWheelCpu != null && thunderbolt$timeWheelCpu.getGrid() == grid) {
            var waits = thunderbolt$timeWheelCpu.getCraftingLogic().dispatchWaits(appeng.hooks.ticking.TickHandler.instance().getCurrentTick());
            waits.forEach((key,wait) -> {
                var serial = incrementalUpdateHelper.getSerial(key);
                if (serial != null) rows.put(serial,wait);
            });
        } else if (ae2lt$bigCpu != null && ae2lt$bigCpu.isBusy()) {
            var job = ae2lt$bigCpu.job();
            if (job.dispatchWait != null && job.waitKey != null && !job.returning && !job.suspended && !job.dispatchFailed) {
                var status = com.moakiee.ae2lt.crafting.big.BigCraftingStatus.create(ae2lt$bigCpu);
                for (var entry : status.getEntries())
                    if (job.waitKey.equals(entry.getWhat())) rows.put(entry.getSerial(),job.dispatchWait);
            }
        }
        return rows;
    }

    @Unique private void ae2lt$refreshWaits() {
        if (thunderbolt$timeWheelCpu == null && ae2lt$bigCpu == null) return;
        long now = getPlayer().level().getGameTime();
        if (now < ae2lt$nextRefresh) return;
        ae2lt$nextRefresh = now+5;
        var rows = ae2lt$collectWaits();
        var out = new StringBuilder().append(ae2lt$selectedSerial()).append('/');
        rows.forEach((serial,wait) -> out.append(serial).append('=').append(wait.providers().size()).append(','));
        if (!rows.equals(ae2lt$observations)) ae2lt$waitRevision++;
        ae2lt$observations = rows;
        ae2lt$waitRows = out.toString();
    }

    @Final
    @Shadow
    private IncrementalUpdateHelper incrementalUpdateHelper;

    @Final
    @Shadow
    private Consumer<AEKey> cpuChangeListener;

    @Shadow
    private boolean cachedSuspend;

    @Shadow
    private CraftingCPUCluster cpu;

    @Shadow
    public CpuSelectionMode schedulingMode;

    @Shadow
    public boolean cantStoreItems;

    @Unique
    private TimeWheelCraftingCPU thunderbolt$timeWheelCpu;

    // The terminal changes its selection locally before the server acknowledges the switch.
    @Unique
    @GuiSync(30_300)
    private int ae2lt$recoveringCpu = -1;

    @Unique
    private int ae2lt$selectedSerial() {
        return (Object) this instanceof CraftingStatusMenu status ? status.getSelectedCpuSerial() : 0;
    }

    @Override
    public boolean ae2lt$isRecoveringSeeds() {
        return ae2lt$recoveringCpu >= 0 && ae2lt$recoveringCpu == ae2lt$selectedSerial();
    }

    @Unique private com.moakiee.ae2lt.crafting.big.BigCraftingCpu ae2lt$bigCpu;
    @Unique private int ae2lt$bigStatusTicks;

    protected TimeWheelCraftingCPUMenuMixin(MenuType<?> menuType, int id, Inventory playerInventory, Object host) {
        super(menuType, id, playerInventory, host);
    }

    // AdvancedAE and NeoECOAE can cancel setCPU at HEAD. Detach before their hooks and
    // claim our CPUs afterwards so their previous listeners are detached as well.
    @Inject(method = "setCPU(Lappeng/api/networking/crafting/ICraftingCPU;)V", at = @At("HEAD"), order = 900)
    private void ae2lt$detachPreviousCpu(ICraftingCPU selected, CallbackInfo ci) {
        ae2lt$waitRows = "";
        ae2lt$observations = java.util.Map.of();
        ae2lt$waitRevision++;
        ae2lt$nextRefresh = 0;
        ae2lt$recoveringCpu = -1;
        if (this.thunderbolt$timeWheelCpu != null) {
            this.thunderbolt$timeWheelCpu.getCraftingLogic().removeListener(cpuChangeListener);
            this.thunderbolt$timeWheelCpu = null;
            this.cantStoreItems = false;
            if (selected == null) {
                this.incrementalUpdateHelper.reset();
                this.cachedSuspend = false;
                sendPacketToClient(new CraftingStatusPacket(containerId, CraftingStatus.EMPTY));
            }
        }

        ae2lt$bigCpu = null;
    }

    @Inject(method = "setCPU(Lappeng/api/networking/crafting/ICraftingCPU;)V", at = @At("HEAD"),
            order = 1100, cancellable = true)
    private void thunderbolt$setTimeWheelCpu(ICraftingCPU selected, CallbackInfo ci) {
        if (selected instanceof com.moakiee.ae2lt.crafting.big.BigCraftingCpu big) {
            if (cpu != null) { cpu.craftingLogic.removeListener(cpuChangeListener); cpu=null; }
            incrementalUpdateHelper.reset(); cachedSuspend=false;
            ae2lt$bigCpu=big; ae2lt$bigStatusTicks=0;
            ci.cancel(); return;
        }
        if (!(selected instanceof TimeWheelCraftingCPU timeWheelCpu)) {
            return;
        }

        if (this.cpu != null) {
            this.cpu.craftingLogic.removeListener(cpuChangeListener);
            this.cpu = null;
        }

        this.incrementalUpdateHelper.reset();
        this.cachedSuspend = false;
        this.thunderbolt$timeWheelCpu = timeWheelCpu;

        var allItems = new KeyCounter();
        timeWheelCpu.getCraftingLogic().getAllItems(allItems);
        for (var entry : allItems) {
            this.incrementalUpdateHelper.addChange(entry.getKey());
        }
        timeWheelCpu.getCraftingLogic().addListener(cpuChangeListener);

        ci.cancel();
    }

    @Inject(method = "cancelCrafting", at = @At("TAIL"))
    private void thunderbolt$cancelTimeWheelCrafting(CallbackInfo ci) {
        if (!isClientSide() && ae2lt$bigCpu != null) ae2lt$bigCpu.cancelJob();
        if (!isClientSide() && this.thunderbolt$timeWheelCpu != null) {
            this.thunderbolt$timeWheelCpu.cancelJob();
        }
    }

    @Inject(method = "toggleScheduling", at = @At("TAIL"))
    private void thunderbolt$toggleTimeWheelScheduling(CallbackInfo ci) {
        if (!isClientSide() && ae2lt$bigCpu != null) ae2lt$bigCpu.toggleSuspended();
        if (!isClientSide() && this.thunderbolt$timeWheelCpu != null) {
            var logic = this.thunderbolt$timeWheelCpu.getCraftingLogic();
            boolean resuming = logic.isJobSuspended();
            logic.setJobSuspended(!resuming);
            if (resuming && logic.isJobSuspended()) {
                getPlayer().sendOverlayMessage(Component.translatable(
                        "gui.ae2lt.crafting_status.dispatch_failure"));
            }
        }
    }

    @Inject(method = "removed", at = @At("TAIL"))
    private void thunderbolt$removed(Player player, CallbackInfo ci) {
        if (this.thunderbolt$timeWheelCpu != null) {
            this.thunderbolt$timeWheelCpu.getCraftingLogic().removeListener(cpuChangeListener);
        }
    }

    @Inject(method = "broadcastChanges", at = @At("HEAD"))
    private void thunderbolt$broadcastTimeWheelStatus(CallbackInfo ci) {
        if (isServerSide()) ae2lt$refreshWaits();
        if (isServerSide() && ae2lt$bigCpu != null) {
            schedulingMode=ae2lt$bigCpu.getSelectionMode();
            cantStoreItems=ae2lt$bigCpu.isBusy() && ae2lt$bigCpu.job().returning;
            if (ae2lt$bigStatusTicks++ % 5 == 0)
                sendPacketToClient(new CraftingStatusPacket(containerId,com.moakiee.ae2lt.crafting.big.BigCraftingStatus.create(ae2lt$bigCpu)));
        }
        if (!isServerSide() || this.thunderbolt$timeWheelCpu == null) {
            return;
        }

        var logic = this.thunderbolt$timeWheelCpu.getCraftingLogic();
        ae2lt$recoveringCpu = logic.isSoftCancelling() ? ae2lt$selectedSerial() : -1;
        this.schedulingMode = this.thunderbolt$timeWheelCpu.getSelectionMode();
        this.cantStoreItems = logic.isCantStoreItems();

        if (this.incrementalUpdateHelper.hasChanges() || this.cachedSuspend != logic.isJobSuspended()) {
            var status = thunderbolt$createStatus(this.incrementalUpdateHelper, logic);
            this.incrementalUpdateHelper.commitChanges();
            this.cachedSuspend = status.isSuspended();
            sendPacketToClient(new CraftingStatusPacket(containerId, status));
        }
    }

    @Unique
    private static CraftingStatus thunderbolt$createStatus(IncrementalUpdateHelper changes,
                                                            Ae2LtTimeWheelCraftingCpuLogic logic) {
        boolean full = changes.isFullUpdate();
        var entries = new ArrayList<CraftingStatusEntry>();

        for (var what : changes) {
            long storedCount = logic.getStored(what);
            long activeCount = logic.getWaitingFor(what);
            long pendingCount = logic.getPendingOutputs(what);

            var sentStack = what;
            if (!full && changes.getSerial(what) != null) {
                sentStack = null;
            }

            var entry = new CraftingStatusEntry(
                    changes.getOrAssignSerial(what),
                    sentStack,
                    storedCount,
                    activeCount,
                    pendingCount);
            entries.add(entry);

            if (entry.isDeleted()) {
                changes.removeSerial(what);
            }
        }

        var tracker = logic.getElapsedTimeTracker();
        return new CraftingStatus(
                full,
                tracker.getElapsedTime(),
                tracker.getRemainingItemCount(),
                tracker.getStartItemCount(),
                entries,
                logic.isJobSuspended());
    }
}
