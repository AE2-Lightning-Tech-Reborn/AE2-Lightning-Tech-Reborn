package com.moakiee.ae2lt.tiangong;

import java.util.EnumMap;
import java.util.Map;
import java.util.function.Supplier;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

import com.moakiee.ae2lt.celestweave.phase.CelestweaveEquipmentAccess;
import com.moakiee.ae2lt.registry.ModItems;

public enum Gear {
    TOOL(ModItems.TIANGONG, null),
    HEAD(ModItems.CELESTWEAVE_OCULUS, EquipmentSlot.HEAD),
    CHEST(ModItems.CELESTWEAVE_CORE, EquipmentSlot.CHEST),
    LEGS(ModItems.CELESTWEAVE_CONDUIT, EquipmentSlot.LEGS),
    FEET(ModItems.CELESTWEAVE_STRIDE, EquipmentSlot.FEET),
    GUN(ModItems.ELECTROMAGNETIC_RAILGUN, null);

    private final Supplier<? extends Item> item;
    private final EquipmentSlot slot;

    Gear(Supplier<? extends Item> item, EquipmentSlot slot) {
        this.item = item;
        this.slot = slot;
    }

    public Item item() {
        return item.get();
    }

    public boolean armor() {
        return slot != null;
    }

    public ItemStack find(ServerPlayer player) {
        if (armor()) return CelestweaveEquipmentAccess.findArmor(player, slot);
        for (var held : player.getHandSlots()) {
            if (held.is(item())) return held;
        }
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
