package com.moakiee.ae2lt.tiangong;

import net.minecraft.world.item.enchantment.ItemEnchantments;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;

import com.moakiee.ae2lt.AE2LightningTech;
import com.moakiee.ae2lt.registry.ModDataComponents;
import com.moakiee.ae2lt.registry.ModItems;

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
            if (settings.a() < ToolSettings.BASE_A && !stack.has(ModDataComponents.PHASE_ENCHANTMENTS)) {
                boolean local = !stack.has(ModDataComponents.PHASE_OWNER);
                boolean constant = local && stack.getOrDefault(ModDataComponents.TIANGONG_MODULES, TiangongModuleEntries.EMPTY)
                        .entries().stream().anyMatch(item -> item.is(ModItems.CONSTANT_MINING_MODULE));
                var levels = local ? PhaseEnchantments.resolve(Gear.TOOL, settings, ItemEnchantments.EMPTY,
                        PhaseEnchantments.effective(stack)) : ItemEnchantments.EMPTY;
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
