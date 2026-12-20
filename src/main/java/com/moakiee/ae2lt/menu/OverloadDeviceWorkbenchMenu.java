package com.moakiee.ae2lt.menu;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import net.minecraft.core.RegistryAccess;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

import appeng.api.inventories.InternalInventory;
import appeng.menu.AEBaseMenu;
import appeng.menu.SlotSemantic;
import appeng.menu.SlotSemantics;
import appeng.menu.guisync.GuiSync;
import appeng.menu.implementations.MenuTypeBuilder;
import appeng.menu.slot.AppEngSlot;

import com.moakiee.ae2lt.blockentity.OverloadDeviceWorkbenchBlockEntity;
import com.moakiee.ae2lt.blockentity.workbench.StructuralSlotSpec;
import com.moakiee.ae2lt.device.DeviceKind;
import com.moakiee.ae2lt.device.DeviceSlotType;
import com.moakiee.ae2lt.logic.world.PlayerWorldActions;
import com.moakiee.ae2lt.menu.hub.DeviceHubDisplayRules;
import com.moakiee.ae2lt.registry.ModDataComponents;
import com.moakiee.ae2lt.registry.ModItems;
import com.moakiee.ae2lt.tiangong.ModuleInventory;
import com.moakiee.ae2lt.tiangong.PhaseSession;
import com.moakiee.ae2lt.tiangong.PhaseStorage;
import com.moakiee.ae2lt.util.SlotPositionAccess;

public class OverloadDeviceWorkbenchMenu extends AEBaseMenu {
    public static final MenuType<OverloadDeviceWorkbenchMenu> TYPE = MenuTypeBuilder
            .create(OverloadDeviceWorkbenchMenu::new, OverloadDeviceWorkbenchBlockEntity.class)
            .withMenuTitle(OverloadDeviceWorkbenchBlockEntity::getName)
            .build("overload_device_workbench");

    public static final int DEVICE_X = 13;
    public static final int DEVICE_Y = 20;
    public static final int STRUCTURAL_X = 13;
    public static final int STRUCTURAL_Y = 48;
    public static final int STRUCTURAL_SPACING = 20;
    public static final int MAX_STRUCTURAL_SLOTS = 1;

    public static final int INPUT_X = 13;
    public static final int INPUT_Y = 74;

    public static final int INVENTORY_X = 8;
    public static final int INVENTORY_Y = 161;
    public static final int HOTBAR_Y = 219;

    @GuiSync(0)
    public int devicePresent;
    @GuiSync(1)
    public int moduleTypeCount;
    @GuiSync(2)
    public long energyCapacity;
    @GuiSync(3)
    public int coreInstalled;
    @GuiSync(4)
    public long energyStored;
    @GuiSync(5)
    public int installProgress;
    @GuiSync(6)
    public int gridConnected;
    @GuiSync(7)
    public int railgunDevice;
    @GuiSync(8)
    public int moduleUnitCount;
    @GuiSync(9)
    public String managedId = "";
    @GuiSync(10)
    public int revision;
    public static final int INSTALL_TICKS = 20;

    private static final List<SlotSemantic> STRUCTURAL_SEMANTICS = List.of(
            Ae2ltSlotSemantics.OVERLOAD_DEVICE_WORKBENCH_CORE);

    public record RowRequest(int revision, int index, boolean all) {}

    private final OverloadDeviceWorkbenchBlockEntity host;
    private ItemStack observedDevice = ItemStack.EMPTY;
    private ItemStack deviceSnapshot = ItemStack.EMPTY;
    private ItemStack inputDevice = ItemStack.EMPTY;
    private ItemStack phaseTarget = ItemStack.EMPTY;
    private UUID inputBank;
    private long lastPhaseTick;
    private final Slot deviceSlot;
    private final List<Slot> structuralSlots = new ArrayList<>(MAX_STRUCTURAL_SLOTS);
    private final Slot inputSlot;
    private final SimpleContainer inputContainer = new SimpleContainer(1);

    public OverloadDeviceWorkbenchMenu(int id, Inventory playerInventory, OverloadDeviceWorkbenchBlockEntity host) {
        super(TYPE, id, playerInventory, host);
        this.host = host;

        var structuralContainer = new StructuralSlotContainer();
        deviceSlot = addSlot(
                new WorkbenchDeviceSlot(host.getDeviceInventory(), 0, DEVICE_X, DEVICE_Y),
                Ae2ltSlotSemantics.OVERLOAD_DEVICE_WORKBENCH_DEVICE);

        for (int i = 0; i < MAX_STRUCTURAL_SLOTS; i++) {
            var slot = addSlot(
                    new StructuralSlot(
                            structuralContainer,
                            i,
                            STRUCTURAL_X,
                            STRUCTURAL_Y + i * STRUCTURAL_SPACING),
                    STRUCTURAL_SEMANTICS.get(i));
            structuralSlots.add(slot);
        }

        inputSlot = addSlot(
                new ModuleInputSlot(inputContainer, 0, INPUT_X, INPUT_Y),
                Ae2ltSlotSemantics.OVERLOAD_DEVICE_WORKBENCH_MODULE);

        addPlayerInventorySlots(playerInventory);

        registerClientAction("uninstall", RowRequest.class, this::uninstall);
        registerClientAction("manage", RowRequest.class, this::manage);
        registerClientAction("withdraw", RowRequest.class, this::withdraw);
        registerClientAction("back", this::back);
        registerClientAction("openForge", this::openForge);
        registerClientAction("openPhase", this::openPhase);

        updateSnapshot();
    }

    @Override
    public void broadcastChanges() {
        if (isServerSide()) {
            tickInstallProgress();
            updateSnapshot();
        }
        super.broadcastChanges();
    }

    @Override
    public void removed(Player player) {
        if (isServerSide()) {
            var residual = inputContainer.removeItemNoUpdate(0);
            if (!residual.isEmpty()) giveToPlayer(residual);
        }
        super.removed(player);
    }

    @Override
    public ItemStack quickMoveStack(Player player, int index) {
        if (isClientSide() || index < 0 || index >= slots.size()) {
            return ItemStack.EMPTY;
        }

        Slot sourceSlot = getSlot(index);
        if (!sourceSlot.hasItem() || !sourceSlot.mayPickup(player)) {
            return ItemStack.EMPTY;
        }

        ItemStack sourceStack = sourceSlot.getItem();
        ItemStack original = sourceStack.copy();
        ItemStack remainder;

        if (isPlayerSideSlot(sourceSlot)) {
            var destinations = getWorkbenchDestinationSlots(sourceStack);
            if (destinations.isEmpty()) {
                return ItemStack.EMPTY;
            }
            remainder = moveIntoSlots(sourceStack.copy(), destinations);
        } else {
            remainder = moveIntoSlots(sourceStack.copy(), getPlayerDestinationSlots());
        }

        int moved = original.getCount() - remainder.getCount();
        if (moved <= 0) {
            return ItemStack.EMPTY;
        }

        sourceSlot.remove(moved);
        sourceSlot.setChanged();
        return original;
    }

    @Override
    public boolean stillValid(Player player) {
        if (getLocator() instanceof com.moakiee.ae2lt.logic.management.RemoteDeviceLocator remote) return remote.valid(player);
        if (host.isRemoved() || host.getLevel() == null) {
            return false;
        }

        return host.getLevel().getBlockEntity(host.getBlockPos()) == host
                && player.level() == host.getLevel()
                && player.distanceToSqr(
                        host.getBlockPos().getX() + 0.5D,
                        host.getBlockPos().getY() + 0.5D,
                        host.getBlockPos().getZ() + 0.5D) <= 64.0D;
    }

    public boolean hasDeviceInserted() {
        return devicePresent != 0;
    }

    public boolean hasCoreInstalled() {
        return coreInstalled != 0;
    }

    public boolean isRailgunDevice() {
        return railgunDevice != 0;
    }

    public List<StructuralSlotSpec> getStructuralSlotSpecs() {
        return host.getStructuralSlots();
    }

    public int getModuleMaxInstallAmount(ItemStack stack) {
        return host.moduleMaxInstallAmount(stack);
    }

    public Component getStatusText() {
        if (!hasDeviceInserted()) {
            return Component.translatable("ae2lt.overload_device_workbench.status.no_device");
        }
        if (requiresCore() && !hasCoreInstalled()) {
            return Component.translatable("ae2lt.celestweave.status.missing_core");
        }
        if (ModDataComponents.PHASE_OWNER.has(host.getInstalledDevice())) return Component.translatable("ae2lt.phase.bound");
        return Component.translatable("ae2lt.overload_device_workbench.status.ready");
    }

    private boolean requiresCore() {
        return host.getStructuralSlots().stream().anyMatch(spec -> spec.slotType() == DeviceSlotType.CORE);
    }

    public List<ItemStack> getInstalledModuleList() {
        return host.getModuleList(registryAccess());
    }

    public boolean isPhaseWorkbench() {
        return host.isPhaseWorkbench();
    }

    public boolean standalone() {
        return ModuleInventory.managed(host.getInstalledDevice());
    }

    public boolean canManage(ItemStack module) {
        return ModuleInventory.managed(module) && module.getCount() == 1
                && !ModDataComponents.PHASE_OWNER.has(host.getInstalledDevice());
    }

    public ItemStack managedModule() {
        var device = host.getInstalledDevice();
        if (standalone()) return device;
        if (managedId.isEmpty() || !host.hasInstalledDevice()) return ItemStack.EMPTY;
        for (var module : ModuleInventory.installed(device)) {
            if (canManage(module) && managedId.equals(host.moduleTypeId(module))) return module;
        }
        return ItemStack.EMPTY;
    }

    public boolean inputOccupied() {
        return inputSlot.hasItem();
    }

    public boolean installingPhase() {
        return inputSlot.getItem().is(ModItems.PHASE_MODULE.get());
    }

    public boolean isCoreSlot(Slot slot) {
        return slot != null && structuralSlots.contains(slot) && slot.isActive();
    }

    public boolean isInputSlot(Slot slot) {
        return slot == inputSlot;
    }

    private boolean canEdit() {
        return isValidMenu() && getPlayer() instanceof ServerPlayer player && player.containerMenu == this && player.isAlive()
                && stillValid(player)
                && PlayerWorldActions.mayConfigure(player, player.serverLevel(), host.getBlockPos());
    }

    private boolean current(RowRequest request) {
        return request != null && request.index() >= 0 && request.revision() == revision && canEdit()
                && observedDevice == host.getInstalledDevice() && ItemStack.matches(observedDevice, deviceSnapshot);
    }

    private ItemStack installedRow(RowRequest request) {
        if (!current(request) || standalone() || !managedId.isEmpty()) return ItemStack.EMPTY;
        var rows = getInstalledModuleList();
        return request.index() < rows.size() ? rows.get(request.index()) : ItemStack.EMPTY;
    }

    public void requestManage(int index) {
        sendClientAction("manage", new RowRequest(revision, index, false));
    }

    private void manage(RowRequest request) {
        var module = installedRow(request);
        if (inputOccupied() || !canManage(module)) return;
        managedId = host.moduleTypeId(module);
        installProgress = 0;
        revision++;
    }

    public void back() {
        if (isClientSide()) {
            sendClientAction("back");
        } else if (!managedId.isEmpty() && !inputOccupied() && canEdit()) {
            managedId = "";
            revision++;
        }
    }

    public void requestWithdraw(int index) {
        sendClientAction("withdraw", new RowRequest(revision, index, false));
    }

    private void withdraw(RowRequest request) {
        if (!current(request)) return;
        var module = managedModule().copy();
        if (!canManage(module)) return;
        var contents = new ArrayList<>(ModuleInventory.contents(module));
        if (request.index() >= contents.size()) return;
        var original = contents.remove(request.index());
        if (!hasRoom(original)) return;
        ModuleInventory.setContents(module, contents);
        saveModule(module);
        giveToPlayer(original);
    }

    private void saveModule(ItemStack module) {
        ModuleInventory.write(host.getInstalledDevice(), module);
        host.saveChangedInventory(host.getDeviceInventory());
    }

    public void requestUninstall(int index, boolean all) {
        sendClientAction("uninstall", new RowRequest(revision, index, all));
    }

    private void uninstall(RowRequest request) {
        var stack = installedRow(request);
        if (stack.isEmpty()) return;
        if (stack.is(ModItems.PHASE_MODULE.get())) {
            if (!hasRoom(stack) || !(getPlayer() instanceof ServerPlayer player)) return;
            var detached = host.uninstallPhaseModule(player, observedDevice);
            if (!detached.isEmpty()) giveToPlayer(detached);
            return;
        }
        String id = host.moduleTypeId(stack);
        if (id.isBlank() || !hasRoom(request.all() ? stack : stack.copyWithCount(1))) return;
        var detached = request.all() ? host.uninstallAllOfModule(registryAccess(), id)
                : host.uninstallOneModule(registryAccess(), id);
        if (!detached.isEmpty()) giveToPlayer(detached);
    }

    public boolean hasRoom(ItemStack stack) {
        int needed = stack.getCount();
        for (var slot : getPlayerDestinationSlots()) {
            var current = slot.getItem();
            if (!slot.mayPlace(stack) || (!current.isEmpty() && !ItemStack.isSameItemSameTags(current, stack))) {
                continue;
            }
            needed -= Math.max(0, slot.getMaxStackSize(stack) - current.getCount());
            if (needed <= 0) return true;
        }
        return false;
    }

    /**
     * 1.20.1: AbstractContainerMenu has no registryAccess(); resolve it from the player.
     */
    private RegistryAccess registryAccess() {
        return getPlayer().level().registryAccess();
    }

    /**
     * 1.20.1: AEBaseMenu.isPlayerSideSlot is private; re-implement via slot semantics.
     */
    private boolean isPlayerSideSlot(Slot slot) {
        return getSlots(SlotSemantics.PLAYER_INVENTORY).contains(slot)
                || getSlots(SlotSemantics.PLAYER_HOTBAR).contains(slot);
    }

    private void giveToPlayer(ItemStack stack) {
        var remaining = moveIntoSlots(stack, getPlayerDestinationSlots());
        if (!remaining.isEmpty()) getPlayer().drop(remaining, false);
    }

    private void resetInput() {
        installProgress = 0;
        inputBank = null;
        phaseTarget = ItemStack.EMPTY;
        inputDevice = ItemStack.EMPTY;
    }

    private void cancelInput(ItemStack stack) {
        resetInput();
        if (hasRoom(stack)) giveToPlayer(inputContainer.removeItemNoUpdate(0));
    }

    private void tickInstallProgress() {
        var stack = inputContainer.getItem(0);
        if (stack.isEmpty()) {
            resetInput();
            return;
        }
        boolean phase = installingPhase();
        if (inputDevice != host.getInstalledDevice() || phase && (inputBank == null || !ItemStack.matches(inputDevice, phaseTarget))) {
            cancelInput(stack);
            return;
        }
        if (standalone() || !managedId.isEmpty()) {
            installProgress = 0;
            var module = managedModule().copy();
            if (canManage(module) && ModuleInventory.accepts(module, stack) && canEdit()
                    && inputDevice == host.getInstalledDevice() && ModuleInventory.insert(module, stack)) {
                saveModule(module);
                inputContainer.setItem(0, stack.isEmpty() ? ItemStack.EMPTY : stack);
            }
            return;
        }
        if (!host.canInstallOneModule(registryAccess(), stack)) {
            installProgress = 0;
            return;
        }
        if (phase) {
            long now = getPlayer().level().getGameTime();
            if (lastPhaseTick == now) return;
            lastPhaseTick = now;
        }
        installProgress++;
        if (installProgress < INSTALL_TICKS) return;
        installProgress = 0;
        boolean allowed = canEdit();
        if (inputContainer.getItem(0) != stack) return;
        if (phase) {
            if (!allowed || !(getPlayer() instanceof ServerPlayer player) || !ItemStack.matches(inputDevice, phaseTarget)
                    || !host.installPhaseModule(player, inputDevice, inputBank, stack)) {
                cancelInput(stack);
                return;
            }
        } else {
            if (!allowed || inputDevice != host.getInstalledDevice()
                    || !host.installOneModule(registryAccess(), stack.copyWithCount(1))) return;
            stack.shrink(1);
        }
        inputContainer.setItem(0, stack.isEmpty() ? ItemStack.EMPTY : stack);
    }

    public void openPhase() {
        if (!isPhaseWorkbench() || installingPhase()) return;
        if (isClientSide()) {
            sendClientAction("openPhase");
        } else if (getPlayer() instanceof ServerPlayer player && canEdit()) {
            player.closeContainer();
            PhaseSession.open(player, host, false);
        }
    }

    public void openForge() {
        var module = managedModule();
        if (!canManage(module) || !ModuleInventory.mythic(module) || inputOccupied()) return;
        if (isClientSide()) {
            sendClientAction("openForge");
        } else if (getPlayer() instanceof ServerPlayer player && canEdit()
                && host.getInstalledDevice() == observedDevice && ItemStack.matches(observedDevice, deviceSnapshot)) {
            player.closeContainer();
            PhaseSession.openForge(player, host);
        }
    }

    private void updateSnapshot() {
        gridConnected = host.isActive() ? 1 : 0;
        var device = host.getInstalledDevice();
        if (isServerSide() && (observedDevice != device || !ItemStack.matches(deviceSnapshot, device))) {
            if (observedDevice != device || managedModule().isEmpty()) managedId = "";
            observedDevice = device;
            deviceSnapshot = device.copy();
            revision++;
        }
        var adapter = host.currentAdapter();
        devicePresent = adapter == null ? 0 : 1;
        if (adapter == null || device.isEmpty()) {
            moduleTypeCount = 0;
            energyCapacity = 0L;
            coreInstalled = 0;
            energyStored = 0L;
            railgunDevice = 0;
            moduleUnitCount = 0;
            return;
        }

        railgunDevice = adapter.deviceKind() == DeviceKind.RAILGUN ? 1 : 0;
        var modules = host.getModuleList(registryAccess());
        moduleTypeCount = modules.size();
        moduleUnitCount = DeviceHubDisplayRules.countModuleUnits(
                modules.stream().map(ItemStack::getCount).toList());
        energyCapacity = adapter.energyBuffer().capacity(device);
        energyStored = adapter.energyBuffer().stored(device);

        coreInstalled = structuralInstalled(DeviceSlotType.CORE) ? 1 : 0;
    }

    private boolean structuralInstalled(DeviceSlotType type) {
        for (var spec : host.getStructuralSlots()) {
            if (spec.slotType() == type
                    && !host.getStructuralSlot(registryAccess(), spec).isEmpty()) {
                return true;
            }
        }
        return false;
    }

    private void addPlayerInventorySlots(Inventory playerInventory) {
        for (int row = 0; row < 3; row++) {
            for (int column = 0; column < 9; column++) {
                int slotIndex = column + row * 9 + 9;
                addSlot(new Slot(
                                playerInventory,
                                slotIndex,
                                INVENTORY_X + column * 18,
                                INVENTORY_Y + row * 18),
                        SlotSemantics.PLAYER_INVENTORY);
            }
        }

        for (int column = 0; column < 9; column++) {
            addSlot(new Slot(playerInventory, column, INVENTORY_X + column * 18, HOTBAR_Y),
                    SlotSemantics.PLAYER_HOTBAR);
        }
    }

    private List<Slot> getWorkbenchDestinationSlots(ItemStack stack) {
        if (!deviceSlot.hasItem() && deviceSlot.mayPlace(stack)) return List.of(deviceSlot);
        if (standalone() || !managedId.isEmpty()) {
            return inputSlot.mayPlace(stack) ? List.of(inputSlot) : List.of();
        }
        if (!host.hasInstalledDevice()) {
            return List.of();
        }
        var structural = structuralSlots.stream()
                .filter(slot -> slot.mayPlace(stack))
                .toList();
        if (!structural.isEmpty()) {
            return structural;
        }
        return List.of(inputSlot);
    }

    private List<Slot> getPlayerDestinationSlots() {
        var result = new ArrayList<Slot>(getSlots(SlotSemantics.PLAYER_INVENTORY));
        result.addAll(getSlots(SlotSemantics.PLAYER_HOTBAR));
        return result;
    }

    private static ItemStack moveIntoSlots(ItemStack stack, List<Slot> destinations) {
        ItemStack remainder = stack;
        for (Slot slot : destinations) {
            if (!slot.hasItem()) {
                continue;
            }
            remainder = slot.safeInsert(remainder);
            if (remainder.isEmpty()) {
                return ItemStack.EMPTY;
            }
        }
        for (Slot slot : destinations) {
            if (slot.hasItem()) {
                continue;
            }
            remainder = slot.safeInsert(remainder);
            if (remainder.isEmpty()) {
                return ItemStack.EMPTY;
            }
        }
        return remainder;
    }

    private final class StructuralSlotContainer extends SimpleContainer {
        private StructuralSlotContainer() {
            super(MAX_STRUCTURAL_SLOTS);
        }

        @Override
        public ItemStack getItem(int slot) {
            var spec = specForSlot(slot);
            return spec == null ? ItemStack.EMPTY : host.getStructuralSlot(registryAccess(), spec);
        }

        @Override
        public ItemStack removeItem(int slot, int amount) {
            var spec = specForSlot(slot);
            return spec == null ? ItemStack.EMPTY : host.removeStructuralSlot(registryAccess(), spec, amount);
        }

        @Override
        public ItemStack removeItemNoUpdate(int slot) {
            var spec = specForSlot(slot);
            return spec == null
                    ? ItemStack.EMPTY
                    : host.removeStructuralSlot(registryAccess(), spec, Integer.MAX_VALUE);
        }

        @Override
        public void setItem(int slot, ItemStack stack) {
            var spec = specForSlot(slot);
            if (spec != null) {
                host.setStructuralSlot(registryAccess(), spec, stack);
            }
        }

        @Override
        public boolean stillValid(Player player) {
            return OverloadDeviceWorkbenchMenu.this.stillValid(player);
        }
    }

    private static final class WorkbenchDeviceSlot extends AppEngSlot {
        private WorkbenchDeviceSlot(InternalInventory inventory, int invSlot, int x, int y) {
            super(inventory, invSlot);
            // 1.20.1: Slot.x/y are final; use the shared reflection accessor.
            SlotPositionAccess.set(this, x, y);
        }

        @Override
        public int getMaxStackSize() {
            return 1;
        }
    }

    private final class StructuralSlot extends Slot {
        private StructuralSlot(StructuralSlotContainer container, int slot, int x, int y) {
            super(container, slot, x, y);
        }

        @Override
        public boolean isActive() {
            return specForSlot(getContainerSlot()) != null;
        }

        @Override
        public boolean mayPlace(ItemStack stack) {
            var spec = specForSlot(getContainerSlot());
            return spec != null && host.canPlaceStructural(registryAccess(), spec, stack);
        }

        @Override
        public boolean mayPickup(Player player) {
            var spec = specForSlot(getContainerSlot());
            return spec != null
                    && host.mayPickupStructural(registryAccess(), spec, player, getCarried())
                    && super.mayPickup(player);
        }

        @Override
        public int getMaxStackSize() {
            return 1;
        }
    }

    private final class ModuleInputSlot extends Slot {
        private ModuleInputSlot(SimpleContainer container, int slot, int x, int y) {
            super(container, slot, x, y);
        }

        @Override
        public void set(ItemStack stack) {
            resetInput();
            inputDevice = host.getInstalledDevice();
            if (stack.is(ModItems.PHASE_MODULE.get()) && getPlayer() instanceof ServerPlayer player) {
                phaseTarget = inputDevice.copy();
                inputBank = PhaseSession.moduleBank(player, host);
                lastPhaseTick = player.level().getGameTime();
            }
            super.set(stack);
        }

        @Override
        public boolean mayPlace(ItemStack stack) {
            if (standalone() || !managedId.isEmpty()) {
                var module = managedModule();
                return canManage(module) && ModuleInventory.accepts(module, stack)
                        && ModuleInventory.contents(module).size() < PhaseStorage.CAPACITY;
            }
            if (!host.canInstallOneModule(registryAccess(), stack)) return false;
            if (!stack.is(ModItems.PHASE_MODULE.get())) return true;
            if (hasItem()) return false;
            return isClientSide() || canEdit() && getPlayer() instanceof ServerPlayer player
                    && PhaseSession.moduleBank(player, host) != null;
        }

        @Override
        public int getMaxStackSize(ItemStack stack) {
            return stack.is(ModItems.PHASE_MODULE.get()) ? 1 : super.getMaxStackSize(stack);
        }

        @Override
        public int getMaxStackSize() {
            return standalone() || !managedId.isEmpty() ? 1 : 64;
        }
    }

    private StructuralSlotSpec specForSlot(int slot) {
        var specs = host.getStructuralSlots();
        return slot >= 0 && slot < specs.size() ? specs.get(slot) : null;
    }
}
