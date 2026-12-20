package com.moakiee.ae2lt.tiangong;

import java.util.Map;

import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import com.moakiee.ae2lt.AE2LightningTech;
import com.moakiee.ae2lt.registry.ModDataComponents;
import com.moakiee.ae2lt.registry.ModItems;

@Mod.EventBusSubscriber(modid = AE2LightningTech.MODID)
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
            if (settings.a() < ToolSettings.BASE_A && !ModDataComponents.PHASE_ENCHANTMENTS.has(stack)) {
                boolean local = !ModDataComponents.PHASE_OWNER.has(stack);
                boolean constant = local && ModDataComponents.TIANGONG_MODULES.getOrDefault(stack, TiangongModuleEntries.EMPTY)
                        .entries().stream().anyMatch(item -> item.is(ModItems.CONSTANT_MINING_MODULE.get()));
                var levels = local ? PhaseEnchantments.resolve(Gear.TOOL, settings, Map.of(),
                        PhaseEnchantments.effective(stack)) : Map.<net.minecraft.world.item.enchantment.Enchantment, Integer>of();
                settings = settings.forMining(PhaseResolver.minimumA(levels, constant));
            }
            event.setNewSpeed(speedFor(hardness, settings.ticks(hardness)));
        }
    }

    static float speedFor(float hardness, int ticks) {
        double step = 1.0 / ticks;
        if (ticks > 1) step += Math.min(Math.ulp(0.5f) / 2, step * step / 4);
        float speed = (float) (30.0 * hardness * step);
        while (speed / hardness / 30 < step) speed = Math.nextUp(speed);
        return speed;
    }
}
