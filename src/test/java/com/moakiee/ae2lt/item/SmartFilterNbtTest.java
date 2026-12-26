package com.moakiee.ae2lt.item;

import static org.junit.jupiter.api.Assertions.*;

import java.util.List;
import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import appeng.api.stacks.AEItemKey;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.fml.loading.LoadingModList;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

class SmartFilterNbtTest {
    @BeforeAll
    static void bootstrapMinecraft() {
        if (LoadingModList.get() == null) {
            LoadingModList.of(List.of(), List.of(),
                    new net.minecraftforge.fml.loading.EarlyLoadingException("test", null, List.of()));
        }
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @Test
    void nestedTagsDistinguishStacksOfTheSameItem() {
        var row = new CompoundTag();
        row.putString("kind", "nbt");
        row.putString("field", "settings.charge");
        row.putString("op", "range");
        row.putString("value", "9..10");
        var rows = new ListTag();
        rows.add(row);
        var data = new CompoundTag();
        data.putInt("version", 1);
        data.put("rules", rows);
        var matcher = SmartFilterItem.compile(data, null).matcher();
        var stack = new ItemStack(Items.DIAMOND);
        assertFalse(matcher.test(AEItemKey.of(stack)));
        stack.getOrCreateTagElement("settings").putInt("charge", 9);
        assertTrue(matcher.test(AEItemKey.of(stack.copy())));
        stack.getOrCreateTagElement("settings").putInt("charge", 11);
        assertFalse(matcher.test(AEItemKey.of(stack)));
    }
}
