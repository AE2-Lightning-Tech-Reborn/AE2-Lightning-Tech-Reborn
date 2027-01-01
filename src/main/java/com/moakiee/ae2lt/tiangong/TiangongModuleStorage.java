package com.moakiee.ae2lt.tiangong;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

import net.minecraft.world.item.ItemStack;

import com.moakiee.ae2lt.celestweave.ArmorEnergyModuleItem;
import com.moakiee.ae2lt.device.DeviceKind;
import com.moakiee.ae2lt.device.module.DeviceModuleStorage;
import com.moakiee.ae2lt.item.railgun.RailgunModuleEntries;
import com.moakiee.ae2lt.item.railgun.RailgunModuleItem;
import com.moakiee.ae2lt.registry.ModDataComponents;
import com.moakiee.ae2lt.registry.ModItems;

public final class TiangongModuleStorage implements DeviceModuleStorage {
    public static final TiangongModuleStorage INSTANCE = new TiangongModuleStorage();

    private TiangongModuleStorage() {}

    public static boolean isSharedModule(ItemStack stack) {
        return sharedLimit(stack) > 0;
    }

    private static int sharedLimit(ItemStack stack) {
        if (stack.getItem() instanceof ArmorEnergyModuleItem) return 1;
        return stack.getItem() instanceof RailgunModuleItem module
                ? module.installLimit(stack, DeviceKind.TIANGONG) : 0;
    }

    private static TiangongModuleEntries physical(ItemStack device) {
        return ModDataComponents.TIANGONG_MODULES.getOrDefault(device, TiangongModuleEntries.EMPTY);
    }

    static boolean pausedInForm(ItemStack module, Form form) {
        return form != Form.RAILGUN && (module.is(ModItems.RAILGUN_MODULE_RANGE.get())
                || module.is(ModItems.MODULE_COMPENSATION.get()) || module.is(ModItems.RAILGUN_MODULE_EHV_BEAM.get()));
    }

    static boolean activeInForm(ItemStack module, Form form) {
        if (form == Form.RAILGUN && module.is(ModItems.RAILGUN_MODULE_EHV_BEAM.get())) return true;
        return isSharedModule(module) && !pausedInForm(module, form);
    }

    public static RailgunModuleEntries effective(ItemStack device) {
        if (!Gear.TOOL.hasCore(device) || !device.is(ModItems.TIANGONG.get())) return RailgunModuleEntries.EMPTY;
        if (ModDataComponents.PHASE_GUN.has(device)) return ModDataComponents.PHASE_GUN.get(device);
        if (ModDataComponents.PHASE_OWNER.has(device)) return RailgunModuleEntries.EMPTY;
        var entries = physical(device).entries();
        if (entries.isEmpty()) return RailgunModuleEntries.EMPTY;
        var form = Form.of(device);
        return new RailgunModuleEntries(entries.stream().filter(module -> activeInForm(module, form)).toList());
    }

    @Override
    public DeviceKind deviceKind() {
        return DeviceKind.TIANGONG;
    }

    @Override
    public List<ItemStack> listEntries(ItemStack device) {
        var entries = new ArrayList<>(physical(device).copies());
        var enchantment = ModuleInventory.enchantmentModule(device);
        if (!enchantment.isEmpty()) entries.add(enchantment);
        return List.copyOf(entries);
    }

    @Override
    public int getCount(ItemStack device, String typeId) {
        return listEntries(device).stream().filter(stack -> typeId.equals(moduleTypeId(stack)))
                .mapToInt(ItemStack::getCount).sum();
    }

    @Override
    public boolean canInstallOne(ItemStack device, ItemStack candidate) {
        if (!Gear.TOOL.hasCore(device) || !device.is(ModItems.TIANGONG.get()) || candidate == null || candidate.isEmpty()
                || ModDataComponents.PHASE_OWNER.has(device)) return false;
        int limit = maxInstallAmount(candidate);
        if (limit == 0) return false;
        if (candidate.is(ModItems.ENCHANTMENT_MODULE.get())) return ModuleInventory.canInstall(device, candidate);
        var entries = physical(device);
        if (candidate.getItem() instanceof ArmorEnergyModuleItem)
            return entries.entries().stream().noneMatch(entry -> entry.getItem() instanceof ArmorEnergyModuleItem);
        if (candidate.getItem() instanceof RailgunModuleItem incoming) {
            for (var entry : entries.entries()) {
                if (entry.getItem() instanceof RailgunModuleItem installed
                        && installed.acceptableSlot() == incoming.acceptableSlot()
                        && !ItemStack.isSameItemSameTags(entry, candidate)) return false;
            }
        }
        return entries.getCount(moduleTypeId(candidate)) < limit;
    }

    @Override
    public boolean installOne(ItemStack device, ItemStack candidate) {
        if (!canInstallOne(device, candidate)) return false;
        if (candidate.is(ModItems.ENCHANTMENT_MODULE.get())) return ModuleInventory.install(device, candidate);
        if (ModuleInventory.mythic(candidate)) MythicIntegration.seal(device);
        var entries = new ArrayList<>(physical(device).copies());
        entries.add(candidate.copyWithCount(1));
        ModDataComponents.TIANGONG_MODULES.set(device, new TiangongModuleEntries(entries));
        if (isSharedModule(candidate)) ModDataComponents.PHASE_GUN.remove(device);
        return true;
    }

    @Override
    public ItemStack uninstallOne(ItemStack device, String typeId) {
        if (typeId == null || typeId.isBlank()) return ItemStack.EMPTY;
        if (typeId.equals(TiangongModuleEntries.id(ModItems.ENCHANTMENT_MODULE.get().getDefaultInstance())))
            return ModuleInventory.remove(device, typeId);
        var entries = new ArrayList<>(physical(device).copies());
        for (int index = 0; index < entries.size(); index++) {
            var entry = entries.get(index);
            if (!typeId.equals(TiangongModuleEntries.id(entry))) continue;
            var removed = entry.copyWithCount(1);
            if (entry.getCount() == 1) entries.remove(index);
            else entry.shrink(1);
            ModDataComponents.TIANGONG_MODULES.set(device, new TiangongModuleEntries(entries));
            PhaseRuntime.clear(device);
            if (ModuleInventory.mythic(removed)) MythicIntegration.restore(device);
            return removed;
        }
        return ItemStack.EMPTY;
    }

    @Override
    public ItemStack uninstallAll(ItemStack device, String typeId) {
        if (typeId == null || typeId.isBlank()) return ItemStack.EMPTY;
        if (typeId.equals(TiangongModuleEntries.id(ModItems.ENCHANTMENT_MODULE.get().getDefaultInstance())))
            return uninstallOne(device, typeId);
        var entries = new ArrayList<>(physical(device).copies());
        for (int index = 0; index < entries.size(); index++) {
            var entry = entries.get(index);
            if (!typeId.equals(TiangongModuleEntries.id(entry))) continue;
            entries.remove(index);
            ModDataComponents.TIANGONG_MODULES.set(device, new TiangongModuleEntries(entries));
            PhaseRuntime.clear(device);
            if (ModuleInventory.mythic(entry)) MythicIntegration.restore(device);
            return entry;
        }
        return ItemStack.EMPTY;
    }

    @Override
    public boolean hasAnyInstalled(ItemStack device) {
        return !listEntries(device).isEmpty();
    }

    @Override
    public Stream<ItemStack> installedModuleStacks(ItemStack device) {
        return listEntries(device).stream().flatMap(stack -> Stream.generate(() -> stack.copyWithCount(1))
                .limit(stack.getCount()));
    }

    public String moduleTypeId(ItemStack stack) {
        return TiangongModuleEntries.id(stack);
    }

    public int maxInstallAmount(ItemStack stack) {
        if (stack.is(ModItems.ENCHANTMENT_MODULE.get())
                || stack.is(ModItems.CONSTANT_MINING_MODULE.get())
                || stack.is(ModItems.TRIDENT_FORM_MODULE.get())
                || stack.is(ModItems.RAILGUN_FORM_MODULE.get())
                || ModuleInventory.mythic(stack)) return 1;
        return sharedLimit(stack);
    }
}
