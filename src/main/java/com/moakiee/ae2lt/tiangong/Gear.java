package com.moakiee.ae2lt.tiangong;

import java.util.EnumMap;
import java.util.Map;
import java.util.function.Supplier;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

import com.moakiee.ae2lt.celestweave.phase.CelestweaveEquipmentAccess;
import com.moakiee.ae2lt.celestweave.state.ArmorPersistentData;
import com.moakiee.ae2lt.device.DeviceKind;
import com.moakiee.ae2lt.item.railgun.RailgunStructuralCore;
import com.moakiee.ae2lt.registry.ModItems;

public enum Gear {
    TOOL(() -> ModItems.TIANGONG.get(), null),
    HEAD(() -> ModItems.CELESTWEAVE_OCULUS.get(), EquipmentSlot.HEAD),
    CHEST(() -> ModItems.CELESTWEAVE_CORE.get(), EquipmentSlot.CHEST),
    LEGS(() -> ModItems.CELESTWEAVE_CONDUIT.get(), EquipmentSlot.LEGS),
    FEET(() -> ModItems.CELESTWEAVE_STRIDE.get(), EquipmentSlot.FEET),
    GUN(() -> ModItems.ELECTROMAGNETIC_RAILGUN.get(), null);

    private final Supplier<? extends Item> item;
    private final EquipmentSlot slot;

    Gear(Supplier<? extends Item> item, EquipmentSlot slot) {
        this.item = item;
        this.slot = slot;
    }

    public Item item() {
        return item.get();
    }

    public static net.minecraft.network.chat.Component label(Item item) {
        return net.minecraft.network.chat.Component.translatable(item.getDescriptionId());
    }

    DeviceKind deviceKind() {
        return switch (this) {
            case TOOL -> DeviceKind.TIANGONG;
            case GUN -> DeviceKind.RAILGUN;
            case HEAD -> DeviceKind.CELESTWEAVE_OCULUS;
            case CHEST -> DeviceKind.CELESTWEAVE_CORE;
            case LEGS -> DeviceKind.CELESTWEAVE_CONDUIT;
            case FEET -> DeviceKind.CELESTWEAVE_STRIDE;
        };
    }

    public boolean armor() {
        return slot != null;
    }

    public boolean hasCore(ItemStack stack) {
        return armor() ? ArmorPersistentData.hasStructuralCore(stack) : RailgunStructuralCore.hasCore(stack);
    }

    public static Gear of(ItemStack stack) {
        for (var gear : values()) if (stack.is(gear.item())) return gear;
        return null;
    }

    public ItemStack find(ServerPlayer player) {
        if (armor()) return CelestweaveEquipmentAccess.findArmor(player, slot);
        if (player.getMainHandItem().is(item())) return player.getMainHandItem();
        if (player.getOffhandItem().is(item())) return player.getOffhandItem();
        return ItemStack.EMPTY;
    }

    public static Map<Gear, ItemStack> equipped(ServerPlayer player) {
        var result = new EnumMap<Gear, ItemStack>(Gear.class);
        for (Gear gear : values()) {
            var stack = gear.find(player);
            if (!stack.isEmpty()) result.put(gear, stack);
        }
        return result;
    }
}
