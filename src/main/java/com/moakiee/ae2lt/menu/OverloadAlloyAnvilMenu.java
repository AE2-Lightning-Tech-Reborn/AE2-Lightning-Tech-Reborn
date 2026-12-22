package com.moakiee.ae2lt.menu;

import com.moakiee.ae2lt.AE2LightningTech;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AnvilMenu;
import net.minecraft.world.inventory.ContainerLevelAccess;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.AnvilRepairEvent;

/** Uses the native anvil recipe, level cost, repair penalty and NeoForge callbacks. */
@EventBusSubscriber(modid = AE2LightningTech.MODID)
public final class OverloadAlloyAnvilMenu extends AnvilMenu {
    private static final ThreadLocal<Boolean> SUPPRESS_WEAR = ThreadLocal.withInitial(() -> Boolean.FALSE);

    public OverloadAlloyAnvilMenu(int id, Inventory inventory, ContainerLevelAccess access) {
        super(id, inventory, access);
    }

    @Override
    protected void onTake(Player player, ItemStack stack) {
        Boolean previous = SUPPRESS_WEAR.get();
        SUPPRESS_WEAR.set(Boolean.TRUE);
        try {
            super.onTake(player, stack);
        } finally {
            if (Boolean.TRUE.equals(previous)) {
                SUPPRESS_WEAR.set(Boolean.TRUE);
            } else {
                SUPPRESS_WEAR.remove();
            }
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onAnvilRepair(AnvilRepairEvent event) {
        if (Boolean.TRUE.equals(SUPPRESS_WEAR.get())) {
            event.setBreakChance(0.0F);
        }
    }
}
