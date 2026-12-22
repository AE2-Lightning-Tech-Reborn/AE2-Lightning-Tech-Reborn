package com.moakiee.ae2lt.tiangong;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

import net.minecraft.world.item.ItemStack;

import com.moakiee.ae2lt.device.DeviceKind;
import com.moakiee.ae2lt.device.module.DeviceModuleStorage;
import com.moakiee.ae2lt.registry.ModDataComponents;
import com.moakiee.ae2lt.registry.ModItems;

public final class TiangongModuleStorage implements DeviceModuleStorage {
    public static final TiangongModuleStorage INSTANCE = new TiangongModuleStorage();

    private TiangongModuleStorage() {}

    @Override
    public DeviceKind deviceKind() {
        return DeviceKind.TIANGONG;
    }

    @Override
    public List<ItemStack> listEntries(ItemStack device) {
        var entries = new ArrayList<>(ModDataComponents.TIANGONG_MODULES
                .getOrDefault(device, TiangongModuleEntries.EMPTY).copies());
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
        if (!Gear.TOOL.hasCore(device) || candidate == null || candidate.isEmpty()
                || ModDataComponents.PHASE_OWNER.has(device) || candidate.is(ModItems.PHASE_MODULE.get())) return false;
        String id = moduleTypeId(candidate);
        if (!simpleModule(candidate) && !candidate.is(ModItems.ENCHANTMENT_MODULE.get())) return false;
        return getCount(device, id) < 1;
    }

    @Override
    public boolean installOne(ItemStack device, ItemStack candidate) {
        if (!canInstallOne(device, candidate)) return false;
        if (candidate.is(ModItems.ENCHANTMENT_MODULE.get())) return ModuleInventory.install(device, candidate);
        if (ModuleInventory.mythic(candidate)) MythicIntegration.seal(device);
        var entries = new ArrayList<>(ModDataComponents.TIANGONG_MODULES
                .getOrDefault(device, TiangongModuleEntries.EMPTY).copies());
        entries.add(candidate.copyWithCount(1));
        ModDataComponents.TIANGONG_MODULES.set(device, new TiangongModuleEntries(entries));
        return true;
    }

    @Override
    public ItemStack uninstallOne(ItemStack device, String typeId) {
        if (typeId == null || typeId.isBlank()) return ItemStack.EMPTY;
        if (typeId.equals(TiangongModuleEntries.id(ModItems.ENCHANTMENT_MODULE.get().getDefaultInstance())))
            return ModuleInventory.remove(device, typeId);
        var entries = new ArrayList<>(ModDataComponents.TIANGONG_MODULES
                .getOrDefault(device, TiangongModuleEntries.EMPTY).copies());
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
        var entries = new ArrayList<>(ModDataComponents.TIANGONG_MODULES
                .getOrDefault(device, TiangongModuleEntries.EMPTY).copies());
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
        return simpleModule(stack) || stack.is(ModItems.ENCHANTMENT_MODULE.get()) ? 1 : 0;
    }

    private boolean simpleModule(ItemStack stack) {
        return stack.is(ModItems.CONSTANT_MINING_MODULE.get())
                || stack.is(ModItems.MAGNET_MODULE.get())
                || stack.is(ModItems.TRIDENT_FORM_MODULE.get())
                || stack.is(ModItems.RAILGUN_FORM_MODULE.get())
                || ModItems.MYTHIC_MODULE != null && stack.is(ModItems.MYTHIC_MODULE.get());
    }
}
