package com.moakiee.ae2lt.menu;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

import appeng.api.inventories.InternalInventory;
import appeng.menu.AEBaseMenu;
import appeng.menu.SlotSemantic;
import appeng.menu.SlotSemantics;
import appeng.menu.guisync.ClientActionKey;
import appeng.menu.guisync.GuiSync;
import appeng.menu.implementations.MenuTypeBuilder;
import appeng.menu.slot.AppEngSlot;

import com.moakiee.ae2lt.AE2LightningTech;
import com.moakiee.ae2lt.blockentity.OverloadDeviceWorkbenchBlockEntity;
import com.moakiee.ae2lt.blockentity.workbench.StructuralSlotSpec;
import com.moakiee.ae2lt.device.DeviceKind;
import com.moakiee.ae2lt.device.DeviceSlotType;
import com.moakiee.ae2lt.item.PhaseLockProjectionItem;
import com.moakiee.ae2lt.logic.world.PlayerWorldActions;
import com.moakiee.ae2lt.menu.hub.DeviceHubDisplayRules;
import com.moakiee.ae2lt.registry.ModDataComponents;
import com.moakiee.ae2lt.registry.ModItems;
import com.moakiee.ae2lt.tiangong.ModuleInventory;
import com.moakiee.ae2lt.tiangong.PhasePackets;
import com.moakiee.ae2lt.tiangong.PhaseSession;
import com.moakiee.ae2lt.tiangong.WorkbenchStorage;

public class OverloadDeviceWorkbenchMenu extends AEBaseMenu {
    public static final MenuType<OverloadDeviceWorkbenchMenu> TYPE = MenuTypeBuilder
            .create(OverloadDeviceWorkbenchMenu::new, OverloadDeviceWorkbenchBlockEntity.class)
            .withMenuTitle(OverloadDeviceWorkbenchBlockEntity::getName)
            .buildUnregistered(Identifier.fromNamespaceAndPath(
                    AE2LightningTech.MODID, "overload_device_workbench"));

    public static final int DEVICE_X = 13;
    public static final int DEVICE_Y = 48;
    public static final int STRUCTURAL_X = 13;
    public static final int STRUCTURAL_Y = 76;
    public static final int STRUCTURAL_SPACING = 20;
    public static final int MAX_STRUCTURAL_SLOTS = 1;

    public static final int INPUT_X = 13;
    public static final int INPUT_Y = 104;

    public static final int INVENTORY_X = 87;
    public static final int INVENTORY_Y = 140;
    public static final int HOTBAR_Y = 198;
    public static final int GRID_X = 87, GRID_Y = 57, GRID_START = 39, PAGE_SIZE = 36;
    public static final int ARMOR_START = GRID_START + PAGE_SIZE;
    private static final int ARMOR_X = 9, ARMOR_Y = 175;
    public static final int ASSEMBLY = 0, LIBRARY = 1, ORDERS = 2;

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
    @GuiSync(11) public int tab;
    @GuiSync(12) public int page;
    @GuiSync(13) public int parent = -1;
    @GuiSync(14) public int forging;
    @GuiSync(15) public int recovering;
    @GuiSync(16) public int used;
    @GuiSync(17) public int capacity;
    @GuiSync(18) public int usable;
    @GuiSync(19) public int editable;
    @GuiSync(20) public int moduleItem;
    @GuiSync(21) public int bankAccess;
    @GuiSync(22) public int linkedHere;
    @GuiSync(23) public int mythicAvailable;
    public PhasePackets.View stationView;
    private final WorkbenchStorage storage;
    public static final int INSTALL_TICKS = 20;

    private static final List<SlotSemantic> STRUCTURAL_SEMANTICS = List.of(
            Ae2ltSlotSemantics.OVERLOAD_DEVICE_WORKBENCH_CORE);

    public record RowRequest(int revision, int index, boolean all) {
        public static final StreamCodec<RegistryFriendlyByteBuf, RowRequest> STREAM_CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, RowRequest::revision,
                ByteBufCodecs.VAR_INT, RowRequest::index,
                ByteBufCodecs.BOOL, RowRequest::all,
                RowRequest::new);
    }

    public record Navigation(int revision, String action, int index) {
        public static final StreamCodec<RegistryFriendlyByteBuf, Navigation> STREAM_CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, Navigation::revision,
                ByteBufCodecs.STRING_UTF8, Navigation::action,
                ByteBufCodecs.VAR_INT, Navigation::index,
                Navigation::new);
    }

    public record Transfer(int revision, int slot, int button, boolean shift) {
        public static final StreamCodec<RegistryFriendlyByteBuf, Transfer> STREAM_CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, Transfer::revision,
                ByteBufCodecs.VAR_INT, Transfer::slot,
                ByteBufCodecs.VAR_INT, Transfer::button,
                ByteBufCodecs.BOOL, Transfer::shift,
                Transfer::new);
    }

    private static final ClientActionKey<RowRequest> UNINSTALL_ACTION = new ClientActionKey<>("uninstall");
    private static final ClientActionKey<Navigation> NAVIGATE_ACTION = new ClientActionKey<>("navigate");
    private static final ClientActionKey<Transfer> TRANSFER_ACTION = new ClientActionKey<>("transfer");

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
        storage = new WorkbenchStorage(this, host, playerInventory.player);
        for (int cell = 0; cell < PAGE_SIZE; cell++) {
            addSlot(storage.slot(cell), Ae2ltSlotSemantics.OVERLOAD_DEVICE_WORKBENCH_GRID);
        }
        for (int part = 0; part < InventoryMenu.ARMOR_SLOT_COUNT; part++) {
            var worn = playerInventory.player.inventoryMenu.getSlot(InventoryMenu.ARMOR_SLOT_START + part);
            addSlot(new WornArmorSlot(worn, part), Ae2ltSlotSemantics.OVERLOAD_DEVICE_WORKBENCH_ARMOR);
        }

        registerClientAction(UNINSTALL_ACTION, RowRequest.STREAM_CODEC, this::uninstall);
        registerClientAction(NAVIGATE_ACTION, Navigation.STREAM_CODEC, this::navigate);
        registerClientAction(TRANSFER_ACTION, Transfer.STREAM_CODEC, this::transfer);

        updateSnapshot();
    }

    @Override
    public void broadcastChanges() {
        if (isServerSide()) {
            tickInstallProgress();
            updateSnapshot();
            if (getPlayer().containerMenu == this) storage.refresh(false);
        }
        super.broadcastChanges();
    }

    @Override
    public void removed(Player player) {
        if (isServerSide()) {
            storage.close();
            var residual = inputContainer.removeItemNoUpdate(0);
            if (!residual.isEmpty()) giveToPlayer(residual);
        }
        super.removed(player);
    }

    public static boolean isGridSlot(int index) {
        return index >= GRID_START && index < ARMOR_START;
    }

    @Override
    public void clicked(int index, int button, ContainerInput type, Player player) {
        if (index >= slots.size() || isGridSlot(index) || index >= 0 && !getSlot(index).isActive() || confirming()) return;
        if (index >= 0 && index < 3 && isServerSide() && !canEdit()) return;
        super.clicked(index, button, type, player);
    }

    @Override
    public ItemStack quickMoveStack(Player player, int index) {
        boolean worn = index >= ARMOR_START;
        if (isClientSide() || index < 0 || index >= slots.size() || isGridSlot(index) || confirming() || !canEdit()
                || !worn && !assemblyRoot() && !(index == 0 && standalone() && deviceSlot.isActive())) {
            return ItemStack.EMPTY;
        }

        Slot sourceSlot = getSlot(index);
        if (!sourceSlot.hasItem() || !sourceSlot.mayPickup(player)) {
            return ItemStack.EMPTY;
        }

        ItemStack sourceStack = sourceSlot.getItem();
        ItemStack original = sourceStack.copy();
        List<Slot> destinations;
        if (worn) {
            destinations = assemblyRoot() && !deviceSlot.hasItem() && deviceSlot.mayPlace(sourceStack)
                    ? List.of(deviceSlot) : getPlayerDestinationSlots();
        } else if (isPlayerSideSlot(sourceSlot)) {
            destinations = getWorkbenchDestinationSlots(sourceStack);
        } else {
            destinations = getPlayerDestinationSlots();
            if (sourceSlot == deviceSlot) {
                destinations.addAll(0, getSlots(Ae2ltSlotSemantics.OVERLOAD_DEVICE_WORKBENCH_ARMOR));
            }
        }

        ItemStack remainder = moveIntoSlots(sourceStack.copy(), destinations);
        int moved = original.getCount() - remainder.getCount();
        if (moved <= 0) {
            return ItemStack.EMPTY;
        }

        if (worn) {
            sourceSlot.setByPlayer(remainder, original);
        } else {
            sourceSlot.remove(moved);
            sourceSlot.setChanged();
        }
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
        if (host.getInstalledDevice().has(ModDataComponents.PHASE_OWNER)) return Component.translatable("ae2lt.phase.bound");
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
                && !host.getInstalledDevice().has(ModDataComponents.PHASE_OWNER);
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
        return inputSlot.getItem().is(ModItems.PHASE_MODULE);
    }

    public boolean isCoreSlot(Slot slot) {
        return slot != null && structuralSlots.contains(slot) && slot.isActive();
    }

    public boolean isInputSlot(Slot slot) {
        return slot == inputSlot;
    }

    public boolean canEdit() {
        return isValidMenu() && getPlayer() instanceof ServerPlayer player && player.containerMenu == this && player.isAlive()
                && !player.isSpectator() && !player.hasDisconnected()
                && stillValid(player) && player.isWithinBlockInteractionRange(host.getBlockPos(), 0)
                && PlayerWorldActions.mayConfigure(player, player.level(), host.getBlockPos());
    }

    private boolean current(RowRequest request) {
        return request != null && request.index() >= 0 && request.revision() == revision && canEdit()
                && observedDevice == host.getInstalledDevice() && ItemStack.matches(observedDevice, deviceSnapshot);
    }

    private ItemStack installedRow(RowRequest request) {
        if (!current(request) || !assemblyRoot() || inputOccupied() || !getCarried().isEmpty()) return ItemStack.EMPTY;
        var rows = getInstalledModuleList();
        return request.index() < rows.size() ? rows.get(request.index()) : ItemStack.EMPTY;
    }

    public boolean assemblyRoot() {
        return tab == ASSEMBLY && parent < 0 && managedId.isEmpty() && !standalone() && recovering == 0;
    }

    public boolean gridVisible() {
        return tab != ORDERS && recovering == 0 && forging == 0 && !assemblyRoot();
    }

    public boolean confirming() {
        return stationView != null && !stationView.prompt().getString().isEmpty();
    }

    public boolean acceptsAction(PhaseSession session, int action) {
        return canEdit() && !inputOccupied() && getCarried().isEmpty() && storage.acceptsAction(session, action);
    }

    public void navigate(String action, int index) {
        var request = new Navigation(revision, action, index);
        if (isClientSide()) sendClientAction(NAVIGATE_ACTION, request);
        else navigate(request);
    }

    private void navigate(Navigation request) {
        if (request == null || request.action() == null || !canEdit() || confirming() || !storage.current(request.revision())) return;
        if (inputOccupied() || !getCarried().isEmpty() && !request.action().equals("page")) {
            storage.hint(inputOccupied() ? "busy" : "carried");
            return;
        }
        boolean forge = request.action().equals("forge");
        if (request.action().equals("manage") || forge && assemblyRoot()) {
            var module = installedRow(new RowRequest(revision, request.index(), false));
            if (!canManage(module) || forge && !ModuleInventory.mythic(module)) return;
            managedId = host.moduleTypeId(module);
            forging = forge ? 1 : 0;
            page = 0;
        } else if (!storage.navigate(request.action(), request.index())) return;
        storage.refresh(true);
    }

    public void transfer(int index, int button, boolean shift) {
        var request = new Transfer(revision, index, button, shift);
        if (isClientSide()) sendClientAction(TRANSFER_ACTION, request);
        else transfer(request);
    }

    public void transfer(Transfer request) {
        if (request == null || !canEdit() || !gridVisible() || confirming() || !storage.current(request.revision())) return;
        if (storage.transfer(request)) {
            updateSnapshot();
            storage.refresh(true);
        }
    }

    public boolean deviceUnchanged() {
        return observedDevice == host.getInstalledDevice() && ItemStack.matches(deviceSnapshot, observedDevice);
    }

    public void requestUninstall(int index, boolean all) {
        sendClientAction(UNINSTALL_ACTION, new RowRequest(revision, index, all));
    }

    private void uninstall(RowRequest request) {
        var stack = installedRow(request);
        if (stack.isEmpty()) return;
        if (stack.is(ModItems.PHASE_MODULE)) {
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
            if (!slot.mayPlace(stack) || (!current.isEmpty() && !ItemStack.isSameItemSameComponents(current, stack))) {
                continue;
            }
            needed -= Math.max(0, slot.getMaxStackSize(stack) - current.getCount());
            if (needed <= 0) return true;
        }
        return false;
    }

    public void giveToPlayer(ItemStack stack) {
        var remaining = moveIntoSlots(stack, getPlayerDestinationSlots());
        if (!remaining.isEmpty()) getPlayer().drop(remaining, false, net.minecraft.util.Prediction.SERVER_ONLY);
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
        if (!assemblyRoot()) {
            cancelInput(stack);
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

    private static final class WornArmorSlot extends Slot {
        private final Slot worn;

        private WornArmorSlot(Slot worn, int part) {
            super(worn.container, worn.getContainerSlot(), ARMOR_X + part % 2 * 18, ARMOR_Y + part / 2 * 18);
            this.worn = worn;
        }

        @Override public int getMaxStackSize() { return worn.getMaxStackSize(); }
        @Override public Identifier getNoItemIcon() { return worn.getNoItemIcon(); }
        @Override public void setByPlayer(ItemStack stack, ItemStack previous) { worn.setByPlayer(stack, previous); }

        @Override public boolean mayPlace(ItemStack stack) {
            return !(stack.getItem() instanceof PhaseLockProjectionItem) && worn.mayPlace(stack);
        }

        @Override public boolean mayPickup(Player player) {
            return !(getItem().getItem() instanceof PhaseLockProjectionItem) && worn.mayPickup(player);
        }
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

    private final class WorkbenchDeviceSlot extends AppEngSlot {
        @Override public boolean isActive() {
            return tab == ASSEMBLY && parent < 0 && managedId.isEmpty() && forging == 0 && recovering == 0;
        }

        @Override public boolean mayPickup(Player player) {
            return isActive() && !inputOccupied() && super.mayPickup(player);
        }

        @Override public boolean mayPlace(ItemStack stack) {
            return isActive() && !inputOccupied() && super.mayPlace(stack);
        }

        private WorkbenchDeviceSlot(InternalInventory inventory, int invSlot, int x, int y) {
            super(inventory, invSlot);
            this.x = x;
            this.y = y;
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
            return assemblyRoot() && specForSlot(getContainerSlot()) != null;
        }

        @Override
        public boolean mayPlace(ItemStack stack) {
            var spec = specForSlot(getContainerSlot());
            return isActive() && spec != null && host.canPlaceStructural(registryAccess(), spec, stack);
        }

        @Override
        public boolean mayPickup(Player player) {
            var spec = specForSlot(getContainerSlot());
            return isActive() && spec != null
                    && host.mayPickupStructural(registryAccess(), spec, player, getCarried())
                    && super.mayPickup(player);
        }

        @Override
        public int getMaxStackSize() {
            return 1;
        }
    }

    private final class ModuleInputSlot extends Slot {
        @Override public boolean isActive() { return assemblyRoot(); }
        @Override public boolean mayPickup(Player player) { return isActive(); }

        private ModuleInputSlot(SimpleContainer container, int slot, int x, int y) {
            super(container, slot, x, y);
        }

        @Override
        public void set(ItemStack stack) {
            resetInput();
            inputDevice = host.getInstalledDevice();
            if (stack.is(ModItems.PHASE_MODULE) && getPlayer() instanceof ServerPlayer player) {
                phaseTarget = inputDevice.copy();
                inputBank = PhaseSession.moduleBank(player, host);
                lastPhaseTick = player.level().getGameTime();
            }
            super.set(stack);
        }

        @Override
        public boolean mayPlace(ItemStack stack) {
            if (!isActive()) return false;
            if (!host.canInstallOneModule(registryAccess(), stack)) return false;
            if (!stack.is(ModItems.PHASE_MODULE)) return true;
            if (hasItem()) return false;
            return isClientSide() || canEdit() && getPlayer() instanceof ServerPlayer player
                    && PhaseSession.moduleBank(player, host) != null;
        }

        @Override
        public int getMaxStackSize(ItemStack stack) {
            return stack.is(ModItems.PHASE_MODULE) ? 1 : super.getMaxStackSize(stack);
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
