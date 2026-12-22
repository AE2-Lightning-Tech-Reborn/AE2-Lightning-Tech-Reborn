package com.moakiee.ae2lt.blockentity;

import java.util.List;
import java.util.UUID;

import org.jetbrains.annotations.Nullable;

import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.UUIDUtil;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.api.distmarker.Dist;

import appeng.api.implementations.blockentities.IWirelessAccessPoint;
import appeng.api.networking.IGrid;
import appeng.api.networking.IGridNode;
import appeng.api.util.DimensionalBlockPos;
import appeng.blockentity.grid.AENetworkedBlockEntity;
import appeng.menu.MenuOpener;
import appeng.menu.locator.MenuHostLocator;
import appeng.util.inv.AppEngInternalInventory;
import appeng.util.inv.InternalInventoryHost;

import com.moakiee.ae2lt.blockentity.workbench.DeviceWorkbenchAdapter;
import com.moakiee.ae2lt.blockentity.workbench.DeviceWorkbenchAdapters;
import com.moakiee.ae2lt.blockentity.workbench.StructuralSlotSpec;
import com.moakiee.ae2lt.menu.OverloadDeviceWorkbenchMenu;
import com.moakiee.ae2lt.registry.ModBlockEntities;
import com.moakiee.ae2lt.registry.ModBlocks;
import com.moakiee.ae2lt.registry.ModDataComponents;
import com.moakiee.ae2lt.registry.ModItems;
import com.moakiee.ae2lt.tiangong.Gear;
import com.moakiee.ae2lt.tiangong.ModuleInventory;
import com.moakiee.ae2lt.tiangong.PhaseResolver;
import com.moakiee.ae2lt.tiangong.PhaseRuntime;
import com.moakiee.ae2lt.tiangong.PhaseSession;

public class OverloadDeviceWorkbenchBlockEntity extends AENetworkedBlockEntity
        implements InternalInventoryHost, IWirelessAccessPoint {
    private static final String TAG_DEVICE_INV = "DeviceInv";
    private static final String TAG_PHASE_BANK = "PhaseBank";
    @Nullable private UUID phaseBank;

    private final AppEngInternalInventory deviceInventory = new AppEngInternalInventory(this, 1, 1) {
        @Override
        public boolean isItemValid(int slot, ItemStack stack) {
            return DeviceWorkbenchAdapters.get(stack).isPresent() || ModuleInventory.managed(stack);
        }
    };

    public OverloadDeviceWorkbenchBlockEntity(BlockPos pos, BlockState blockState) {
        super(ModBlockEntities.OVERLOAD_DEVICE_WORKBENCH.get(), pos, blockState);
        getMainNode().setIdlePowerUsage(0.0D);
    }

    public boolean isPhaseWorkbench() {
        return getBlockState().is(ModBlocks.PHASE_DEVICE_WORKBENCH.get());
    }

    /** The phase bank kept by this workstation when its grid has no overload frequency. */
    public UUID phaseBank() {
        if (phaseBank == null) {
            phaseBank = UUID.randomUUID();
            saveChanges();
        }
        return phaseBank;
    }

    @Nullable
    public UUID phaseBankOrNull() {
        return phaseBank;
    }

    /** The overload frequency of this workstation's grid, or 0. */
    public int phaseFrequency() {
        var grid = getMainNode().getGrid();
        int found = 0;
        if (grid == null) return found;
        for (var type : List.of(WirelessOverloadedControllerBlockEntity.class,
                AdvancedWirelessOverloadedControllerBlockEntity.class)) {
            for (var controller : grid.getMachines(type)) {
                int id = controller.getFrequencyId();
                if (id > 0 && (found == 0 || id < found)) found = id;
            }
        }
        return found;
    }

    @Override
    public void exportSettings(appeng.util.SettingsFrom mode, net.minecraft.core.component.DataComponentMap.Builder builder,
                               @Nullable Player player) {
        super.exportSettings(mode, builder, player);
        if (mode == appeng.util.SettingsFrom.DISMANTLE_ITEM && phaseBank != null) {
            builder.set(ModDataComponents.PHASE_OWNER.get(), phaseBank);
        }
    }

    @Override
    public void importSettings(appeng.util.SettingsFrom mode, net.minecraft.core.component.DataComponentMap input,
                               @Nullable Player player) {
        super.importSettings(mode, input, player);
        var id = input.get(ModDataComponents.PHASE_OWNER.get());
        if (mode == appeng.util.SettingsFrom.DISMANTLE_ITEM && id != null) {
            phaseBank = id;
            saveChanges();
        }
    }

    public AppEngInternalInventory getDeviceInventory() {
        return deviceInventory;
    }

    public static void serverTick(Level level, BlockPos pos, BlockState state, OverloadDeviceWorkbenchBlockEntity be) {
        if (!(level instanceof net.minecraft.server.level.ServerLevel serverLevel) || !be.isActive()) return;
        var stack = be.getInstalledDevice();
        if (be.currentAdapter() instanceof com.moakiee.ae2lt.blockentity.workbench.AddonWorkbenchAdapter addon
                && addon.serverTick(stack, new com.moakiee.ae2lt.api.device.WorkbenchDevice.Context(serverLevel, pos, be.getGrid()))) {
            be.saveChanges();
            be.markForClientUpdate();
        }
    }

    public ItemStack getInstalledDevice() {
        return deviceInventory.getStackInSlot(0);
    }

    public boolean hasInstalledDevice() {
        return !getInstalledDevice().isEmpty() && currentAdapter() != null;
    }

    public @Nullable DeviceWorkbenchAdapter currentAdapter() {
        return DeviceWorkbenchAdapters.get(getInstalledDevice()).orElse(null);
    }

    public List<StructuralSlotSpec> getStructuralSlots() {
        var adapter = currentAdapter();
        return adapter == null ? List.of() : adapter.structuralSlots();
    }

    public ItemStack getStructuralSlot(HolderLookup.Provider registries, StructuralSlotSpec spec) {
        var adapter = currentAdapter();
        return adapter == null
                ? ItemStack.EMPTY
                : adapter.getStructuralSlot(getInstalledDevice(), registries, spec);
    }

    public boolean coreLocked(HolderLookup.Provider registries) {
        var device = getInstalledDevice();
        var gear = Gear.of(device);
        return gear != null && gear.hasCore(device)
                && (device.has(ModDataComponents.PHASE_OWNER) || PhaseSession.hasEntityModules(device, registries));
    }

    public boolean canPlaceStructural(
            HolderLookup.Provider registries,
            StructuralSlotSpec spec,
            ItemStack stack) {
        var adapter = currentAdapter();
        return adapter != null
                && !coreLocked(registries)
                && adapter.canPlaceStructural(getInstalledDevice(), registries, spec, stack);
    }

    public void setStructuralSlot(
            HolderLookup.Provider registries,
            StructuralSlotSpec spec,
            ItemStack stack) {
        var adapter = currentAdapter();
        if (adapter == null || coreLocked(registries)) {
            return;
        }
        adapter.setStructuralSlot(getInstalledDevice(), registries, spec, stack);
        adapter.onModulesChanged(getInstalledDevice(), registries, dist());
        saveChanges();
    }

    public ItemStack removeStructuralSlot(
            HolderLookup.Provider registries,
            StructuralSlotSpec spec,
            int amount) {
        var adapter = currentAdapter();
        if (adapter == null || amount <= 0 || coreLocked(registries)) {
            return ItemStack.EMPTY;
        }
        var removed = adapter.removeStructuralSlot(getInstalledDevice(), registries, spec, amount);
        if (!removed.isEmpty()) {
            adapter.onModulesChanged(getInstalledDevice(), registries, dist());
            saveChanges();
        }
        return removed;
    }

    public boolean mayPickupStructural(
            HolderLookup.Provider registries,
            StructuralSlotSpec spec,
            Player player,
            ItemStack carried) {
        var adapter = currentAdapter();
        return adapter != null
                && !coreLocked(registries)
                && adapter.mayPickupStructural(getInstalledDevice(), registries, spec, player, carried);
    }

    public List<ItemStack> getModuleList(HolderLookup.Provider registries) {
        var adapter = currentAdapter();
        var device = getInstalledDevice();
        if (adapter == null) return List.of();
        var modules = new java.util.ArrayList<>(adapter.listModuleEntries(device, registries));
        if (!device.is(ModItems.TIANGONG)) modules.addAll(ModuleInventory.installed(device));
        var phase = phaseModule(device);
        if (!phase.isEmpty()) modules.addFirst(phase);
        return modules;
    }

    private static boolean phaseDevice(ItemStack device) {
        return device.getCount() == 1 && Gear.of(device) != null && !device.has(ModDataComponents.PHASE_LOCK_PROJECTION_LINK);
    }

    private static ItemStack phaseModule(ItemStack device) {
        if (!device.has(ModDataComponents.PHASE_OWNER) || !phaseDevice(device)) return ItemStack.EMPTY;
        if (!device.has(ModDataComponents.MODULE_CONTENTS)) return ModItems.PHASE_MODULE.toStack();
        var originals = ModuleInventory.contents(device);
        if (originals.size() != 1) return ItemStack.EMPTY;
        var module = originals.getFirst();
        return module.is(ModItems.PHASE_MODULE) && module.getCount() == 1 ? module : ItemStack.EMPTY;
    }

    public boolean canInstallOneModule(HolderLookup.Provider registries, ItemStack candidate) {
        var adapter = currentAdapter();
        var device = getInstalledDevice();
        if (adapter == null || candidate == null || candidate.isEmpty() || device.has(ModDataComponents.PHASE_OWNER)) return false;
        if (candidate.is(ModItems.PHASE_MODULE)) return isPhaseWorkbench() && phaseDevice(device)
                && Gear.of(device).hasCore(device) && !device.has(ModDataComponents.MODULE_CONTENTS) && !PhaseSession.hasEntityModules(device, registries);
        if (ModuleInventory.managed(candidate)) return Gear.of(device) != null
                && ModuleInventory.canInstall(device, candidate);
        return adapter.canInstallOne(device, registries, candidate);
    }

    public boolean installPhaseModule(ServerPlayer player, ItemStack device, UUID bank, ItemStack module) {
        if (device != getInstalledDevice() || !module.is(ModItems.PHASE_MODULE) || module.getCount() != 1
                || !canInstallOneModule(player.registryAccess(), module)
                || bank == null || !bank.equals(PhaseSession.moduleBank(player, this))) return false;
        PhaseSession.initializeModuleProfile(player, bank, device);
        ModuleInventory.setContents(device, List.of(module.split(1)));
        device.set(ModDataComponents.PHASE_OWNER, bank);
        saveChangedInventory(deviceInventory);
        return true;
    }

    public ItemStack uninstallPhaseModule(ServerPlayer player, ItemStack device) {
        if (device != getInstalledDevice() || !PhaseSession.canAccessModule(player, this)) return ItemStack.EMPTY;
        var module = phaseModule(device);
        if (module.isEmpty()) return ItemStack.EMPTY;
        device.remove(ModDataComponents.MODULE_CONTENTS);
        device.remove(ModDataComponents.PHASE_OWNER);
        PhaseRuntime.clear(device);
        ModuleInventory.syncLinked(device, List.of());
        saveChangedInventory(deviceInventory);
        return module;
    }

    public boolean installOneModule(HolderLookup.Provider registries, ItemStack candidate) {
        var adapter = currentAdapter();
        if (adapter == null || candidate == null || candidate.isEmpty() || candidate.is(ModItems.PHASE_MODULE)) {
            return false;
        }
        var device = getInstalledDevice();
        if (!canInstallOneModule(registries, candidate)) return false;
        if (!(ModuleInventory.managed(candidate) ? ModuleInventory.install(device, candidate)
                : adapter.installOne(device, registries, candidate))) {
            return false;
        }
        adapter.onModulesChanged(device, registries, dist());
        saveChanges();
        return true;
    }

    public ItemStack uninstallOneModule(HolderLookup.Provider registries, String typeId) {
        var adapter = currentAdapter();
        if (adapter == null) {
            return ItemStack.EMPTY;
        }
        var device = getInstalledDevice();
        var detached = !device.is(ModItems.TIANGONG)
                && ModuleInventory.installed(device).stream().anyMatch(item -> PhaseResolver.id(item).equals(typeId))
                ? ModuleInventory.remove(device, typeId) : adapter.uninstallOne(device, registries, typeId);
        if (detached.isEmpty()) {
            return ItemStack.EMPTY;
        }
        adapter.onModulesChanged(device, registries, dist());
        saveChanges();
        return detached;
    }

    public ItemStack uninstallAllOfModule(HolderLookup.Provider registries, String typeId) {
        var adapter = currentAdapter();
        if (adapter == null) {
            return ItemStack.EMPTY;
        }
        var device = getInstalledDevice();
        var detached = !device.is(ModItems.TIANGONG)
                && ModuleInventory.installed(device).stream().anyMatch(item -> PhaseResolver.id(item).equals(typeId))
                ? ModuleInventory.remove(device, typeId) : adapter.uninstallAll(device, registries, typeId);
        if (detached.isEmpty()) {
            return ItemStack.EMPTY;
        }
        adapter.onModulesChanged(device, registries, dist());
        saveChanges();
        return detached;
    }

    public String moduleTypeId(ItemStack stack) {
        var adapter = currentAdapter();
        if (stack.is(ModItems.PHASE_MODULE) || ModuleInventory.managed(stack)) return PhaseResolver.id(stack);
        return adapter == null ? "" : adapter.moduleTypeId(stack);
    }

    public int moduleMaxInstallAmount(ItemStack stack) {
        var adapter = currentAdapter();
        if (stack.is(ModItems.PHASE_MODULE) || ModuleInventory.managed(stack)) return 1;
        return adapter == null ? 0 : adapter.maxInstallAmount(stack);
    }

    public void openMenu(Player player, MenuHostLocator locator) {
        MenuOpener.open(OverloadDeviceWorkbenchMenu.TYPE, player, locator);
    }

    @Override
    public void saveChangedInventory(AppEngInternalInventory inv) {
        saveChanges();
        markForClientUpdate();
    }

    @Override
    public void onChangeInventory(AppEngInternalInventory inv, int slot) {
        if (inv == deviceInventory) {
            bindInsertedDevice();
            saveChanges();
        }
    }

    @Override
    public boolean isClientSide() {
        return level != null && level.isClientSide();
    }

    @Override
    public void saveAdditional(net.minecraft.world.level.storage.ValueOutput output) {
        CompoundTag data = com.moakiee.ae2lt.recipe.compat.LegacyValueIo.writableTag(output);
        HolderLookup.Provider registries = this.level != null ? this.level.registryAccess() : net.minecraft.core.RegistryAccess.EMPTY;
        super.saveAdditional(output);
        deviceInventory.writeToNBT(com.moakiee.ae2lt.recipe.compat.LegacyValueIo.output(data, registries), TAG_DEVICE_INV);
        output.storeNullable(TAG_PHASE_BANK, UUIDUtil.CODEC, phaseBank);
    }

    @Override
    public void loadTag(net.minecraft.world.level.storage.ValueInput input) {
        CompoundTag data = com.moakiee.ae2lt.recipe.compat.LegacyValueIo.readableTag(input);
        HolderLookup.Provider registries = input.lookup();
        super.loadTag(input);
        deviceInventory.readFromNBT(com.moakiee.ae2lt.recipe.compat.LegacyValueIo.input(data, registries), TAG_DEVICE_INV);
        phaseBank = input.read(TAG_PHASE_BANK, UUIDUtil.CODEC).orElse(null);
        bindInsertedDevice();
    }

    @Override
    public void addAdditionalDrops(Level level, BlockPos pos, List<ItemStack> drops) {
        super.addAdditionalDrops(level, pos, drops);
        var device = getInstalledDevice();
        if (!device.isEmpty()) {
            drops.add(device.copy());
        }
    }

    @Override
    public void clearContent() {
        super.clearContent();
        deviceInventory.clear();
    }

    @Override
    protected net.minecraft.world.item.Item getItemFromBlockEntity() {
        return getBlockState().getBlock().asItem();
    }

    @Override
    public DimensionalBlockPos getLocation() {
        return new DimensionalBlockPos(level, worldPosition);
    }

    @Override
    public double getRange() {
        return Double.MAX_VALUE;
    }

    @Override
    public boolean isActive() {
        return getMainNode().isActive() && getMainNode().getGrid() != null;
    }

    @Override
    public IGrid getGrid() {
        return getMainNode().getGrid();
    }

    @Override
    public IGridNode getActionableNode() {
        return getMainNode().getNode();
    }

    private void bindInsertedDevice() {
        if (level == null || level.isClientSide()) {
            return;
        }
        var device = getInstalledDevice();
        var adapter = currentAdapter();
        if (device.isEmpty() || adapter == null) {
            return;
        }
        adapter.onDeviceInserted(device);
        adapter.networkBinding().bind(device, GlobalPos.of(level.dimension(), worldPosition));
    }

    private Dist dist() {
        return isClientSide() ? Dist.CLIENT : Dist.DEDICATED_SERVER;
    }
}
