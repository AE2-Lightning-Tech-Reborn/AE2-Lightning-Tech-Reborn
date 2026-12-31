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

import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.MenuType;

import appeng.api.config.CpuSelectionMode;
import appeng.api.networking.crafting.ICraftingCPU;
import appeng.api.stacks.AEKey;
import appeng.api.stacks.KeyCounter;
import appeng.core.sync.BasePacket;
import appeng.core.sync.packets.CraftingStatusPacket;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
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
        if (isClientSide()) sendClientAction("ltLocate",new DispatchWaitMenu.Request(
                ae2lt$selectedSerial(),serial,index,ae2lt$waitRevision));
    }

    @Inject(method = "<init>", at = @At("RETURN"))
    private void ae2lt$initWait(MenuType<?> type,int id,Inventory inventory,Object host,CallbackInfo ci) {
        registerClientAction("ltLocate", DispatchWaitMenu.Request.class, this::ae2lt$locateServer);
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
    public CpuSelectionMode schedulingMode;

    @Shadow
    public boolean cantStoreItems;

    @Unique
    private TimeWheelCraftingCPU thunderbolt$timeWheelCpu;

    @Unique
    private boolean thunderbolt$jobPresent;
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

    // Wrapping also detaches the previous time-wheel listener when another mod cancels at HEAD.
    @WrapMethod(method = "setCPU(Lappeng/api/networking/crafting/ICraftingCPU;)V")
    private void ae2lt$switchCpu(ICraftingCPU selected, Operation<Void> original) {
        boolean leavingCustomCpu = thunderbolt$timeWheelCpu != null || ae2lt$bigCpu != null;
        ae2lt$recoveringCpu = -1;
        if (this.thunderbolt$timeWheelCpu != null) {
            this.thunderbolt$timeWheelCpu.getCraftingLogic().removeListener(cpuChangeListener);
            this.thunderbolt$timeWheelCpu = null;
            this.thunderbolt$jobPresent = false;
        }

        ae2lt$bigCpu = null;
        original.call(selected);
        if (selected == null && leavingCustomCpu) {
            incrementalUpdateHelper.reset();
            sendPacketToClient(new CraftingStatusPacket(containerId, CraftingStatus.EMPTY));
            return;
        }
        if (selected instanceof com.moakiee.ae2lt.crafting.big.BigCraftingCpu big) {
            incrementalUpdateHelper.reset();
            ae2lt$bigCpu = big;
            ae2lt$bigStatusTicks = 0;
            return;
        }
        if (!(selected instanceof TimeWheelCraftingCPU timeWheelCpu)) {
            return;
        }

        this.incrementalUpdateHelper.reset();
        this.thunderbolt$timeWheelCpu = timeWheelCpu;
        this.thunderbolt$jobPresent = timeWheelCpu.getCraftingLogic().hasJob();

        thunderbolt$queueAllItems(timeWheelCpu.getCraftingLogic());
        timeWheelCpu.getCraftingLogic().addListener(cpuChangeListener);
    }

    // AE2 15 clears unknown CPUs immediately. A virtual CPU supplies its own full snapshot on broadcast.
    @WrapOperation(method = "setCPU", at = @At(value = "INVOKE",
            target = "Lappeng/menu/me/crafting/CraftingCPUMenu;sendPacketToClient(Lappeng/core/sync/BasePacket;)V"))
    private void ae2lt$clearNativeStatus(CraftingCPUMenu menu, BasePacket packet, Operation<Void> send,
                                         ICraftingCPU selected) {
        if (!(selected instanceof TimeWheelCraftingCPU)
                && !(selected instanceof com.moakiee.ae2lt.crafting.big.BigCraftingCpu)) {
            send.call(menu, packet);
        }
    }

    @Inject(method = "cancelCrafting", at = @At("TAIL"))
    private void thunderbolt$cancelTimeWheelCrafting(CallbackInfo ci) {
        if (!isClientSide() && ae2lt$bigCpu != null) ae2lt$bigCpu.cancelJob();
        if (!isClientSide() && this.thunderbolt$timeWheelCpu != null) {
            this.thunderbolt$timeWheelCpu.cancelJob();
        }
    }

    @Inject(method = "removed(Lnet/minecraft/world/entity/player/Player;)V", at = @At("TAIL"), remap = true)
    private void thunderbolt$removed(Player player, CallbackInfo ci) {
        if (this.thunderbolt$timeWheelCpu != null) {
            this.thunderbolt$timeWheelCpu.getCraftingLogic().removeListener(cpuChangeListener);
        }
    }

    @Inject(method = "broadcastChanges()V", at = @At("HEAD"), remap = true)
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

        boolean jobPresent = logic.hasJob();
        if (this.thunderbolt$jobPresent && !jobPresent) {
            // The selected virtual CPU may leave the pool as soon as its job finishes. Preserve
            // the 1.21 runtime semantics, but replace the 1.20 client's incremental view once at
            // that lifecycle boundary so it cannot retain planned entries from the old job.
            this.incrementalUpdateHelper.reset();
            thunderbolt$queueAllItems(logic);
        }
        this.thunderbolt$jobPresent = jobPresent;

        if (this.incrementalUpdateHelper.hasChanges()) {
            var status = thunderbolt$createStatus(this.incrementalUpdateHelper, logic);
            this.incrementalUpdateHelper.commitChanges();
            sendPacketToClient(new CraftingStatusPacket(containerId, status));
        }
    }

    @Unique
    private void thunderbolt$queueAllItems(Ae2LtTimeWheelCraftingCpuLogic logic) {
        var allItems = new KeyCounter();
        logic.getAllItems(allItems);
        for (var entry : allItems) {
            this.incrementalUpdateHelper.addChange(entry.getKey());
        }
    }

    @SuppressWarnings("removal")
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
                entries);
    }
}
