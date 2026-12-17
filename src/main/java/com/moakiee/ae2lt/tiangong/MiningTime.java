package com.moakiee.ae2lt.tiangong;

import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;

import com.moakiee.ae2lt.AE2LightningTech;

@EventBusSubscriber(modid = AE2LightningTech.MODID)
public final class MiningTime {
    private MiningTime() {}

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void speed(PlayerEvent.BreakSpeed event) {
        var player = event.getEntity();
        var stack = player.getMainHandItem();
        if (!(stack.getItem() instanceof TiangongItem) || event.getNewSpeed() <= 0 || event.getPosition().isEmpty()) return;
        var state = event.getState();
        var settings = TiangongItem.settings(stack);
        var selected = settings.select(state);
        if (selected == Form.AUTO || !selected.effective(state)) return;
        float hardness = state.getDestroySpeed(player.level(), event.getPosition().get());
        if (hardness > 0 && Float.isFinite(hardness)) {
            // Vanilla divides the final speed by hardness and 30 for a harvestable block.
            event.setNewSpeed(30 * hardness / settings.ticks(hardness));
        }
    }
}
