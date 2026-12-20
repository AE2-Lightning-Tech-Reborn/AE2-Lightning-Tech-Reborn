package com.moakiee.ae2lt.client.frequency;

import com.moakiee.ae2lt.AE2LightningTech;
import com.moakiee.ae2lt.grid.FrequencyDisplayName;
import com.moakiee.ae2lt.item.OverloadedFrequencyCardData;
import com.moakiee.ae2lt.item.OverloadedFrequencyCardItem;
import com.moakiee.ae2lt.logic.energy.AppFluxBridge;
import com.mojang.datafixers.util.Either;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.tooltip.ClientTooltipComponent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.world.inventory.tooltip.TooltipComponent;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RegisterClientTooltipComponentFactoriesEvent;
import net.minecraftforge.client.event.RenderTooltipEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid = AE2LightningTech.MODID, bus = Mod.EventBusSubscriber.Bus.FORGE, value = Dist.CLIENT)
public final class FrequencyCardTooltip implements TooltipComponent, ClientTooltipComponent {
    private static final String PREFIX = "tooltip.ae2lt.frequency_card.";
    private static final int ME = 0xC8AEFF;
    private static final int FE = 0xFFD187;
    private final OverloadedFrequencyCardData data;
    private final boolean energy = AppFluxBridge.canUseEnergyHandler();
    private final Component manual = label("manual");
    private final Component automatic = label("auto");
    private final Component frequency;
    private final List<Control> controls = new ArrayList<>();

    private record Control(Component input, Component action) {
        int width(Font font) {
            return font.width(input) + 14 + font.width(action);
        }
    }

    private FrequencyCardTooltip(OverloadedFrequencyCardData data) {
        this.data = data;
        frequency = data.isBound() ? Component.literal(FrequencyDisplayName.of(data.frequencyId(),
                FrequencyCardClientNames.frequencyName(data.frequencyId()))) : label("unbound");
    }

    private static Component label(String name) {
        return Component.translatable(PREFIX + "label." + name);
    }

    @Mod.EventBusSubscriber(modid = AE2LightningTech.MODID, bus = Mod.EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
    public static final class Registration {
        private Registration() {}

        @SubscribeEvent
        public static void register(RegisterClientTooltipComponentFactoriesEvent event) {
            event.register(FrequencyCardTooltip.class, tooltip -> tooltip);
        }
    }

    /** Keep the text version for consumers without support for custom tooltip components. */
    @SubscribeEvent
    public static void gather(RenderTooltipEvent.GatherComponents event) {
        var stack = event.getItemStack();
        if (!(stack.getItem() instanceof OverloadedFrequencyCardItem)) return;
        var lines = event.getTooltipElements();
        var data = OverloadedFrequencyCardItem.getData(stack);
        for (int i = 0; i + 2 < lines.size(); i++) {
            if (!isLine(lines.get(i).left().orElse(null), data.isBound() ? "frequency" : "unbound")
                    || !isLine(lines.get(i + 1).left().orElse(null), "manual")
                    || !isLine(lines.get(i + 2).left().orElse(null), "automatic")) continue;
            var panel = new FrequencyCardTooltip(data);
            int end = i + 3;
            while (end < lines.size() && panel.addControl(lines.get(end).left().orElse(null))) end++;
            lines.set(i, Either.right(panel));
            lines.subList(i + 1, end).clear();
            return;
        }
    }

    private boolean addControl(Object line) {
        if (!(line instanceof Component text) || !(text.getContents() instanceof TranslatableContents translation)
                || !translation.getKey().equals(PREFIX + "control")) return false;
        var args = translation.getArgs();
        if (args.length != 2 || !(args[0] instanceof Component input) || !(args[1] instanceof Component action)) return false;
        controls.add(new Control(input, action));
        return true;
    }

    private static boolean isLine(Object line, String key) {
        return line instanceof Component text && text.getContents() instanceof TranslatableContents translation
                && translation.getKey().equals(PREFIX + key);
    }

    @Override
    public int getHeight() {
        return controls.isEmpty() ? 48 : 52 + controls.size() * 12;
    }

    @Override
    public int getWidth(Font font) {
        int rows = Math.max(font.width(manual), font.width(automatic)) + 86;
        int width = Math.max(rows, 20 + font.width(label("frequency")) + font.width(frequency));
        // Reserve the widest shortcut even while collapsed to keep both columns in place.
        var clear = new Control(Component.translatable(PREFIX + "key.shift_air"), Component.translatable(PREFIX + "clear"));
        width = Math.max(width, clear.width(font));
        for (var control : controls) width = Math.max(width, control.width(font));
        return width;
    }

    @Override
    public void renderImage(Font font, int x, int y, GuiGraphics g) {
        int width = getWidth(font);
        int tint = data.isBound() ? 0x76E6DF : 0xACA8BC;
        for (int i = 0; i < 3; i++) {
            int left = x + 1 + 3 * i;
            g.fill(left, y + 9 - i * 2, left + 2, y + 12, 0xFF000000 | tint);
        }
        var label = label("frequency");
        g.drawString(font, label, x + 14, y + 4, 0xC6C3D4, false);
        g.drawString(font, frequency, x + 20 + font.width(label), y + 4, tint, false);
        g.fill(x, y + 15, x + width, y + 16, 0xFF453750);

        row(g, font, x, y + 19, width, manual,
                data.manualMode().includesMe(), data.manualMode().includesFe());
        row(g, font, x, y + 33, width, automatic, data.autoConnect(), data.autoConnectEnergy());
        if (controls.isEmpty()) return;
        g.fill(x, y + 48, x + width, y + 49, 0xFF453750);
        controls.sort(Comparator.comparingInt(control -> font.width(control.input())));
        int top = y + 53;
        for (var control : controls) {
            g.drawString(font, control.input(), x + 1, top, 0xFFFFFF, false);
            g.drawString(font, control.action(), x + width - 1 - font.width(control.action()), top, 0xFFFFFF, false);
            top += 12;
        }
    }

    private void row(GuiGraphics g, Font font, int x, int y, int width, Component title, boolean me, boolean fe) {
        g.drawString(font, title, x + 1, y + 2, 0xDED9ED, false);
        chip(g, font, x + width - 71, y, "ME", ME, me, true);
        chip(g, font, x + width - 34, y, "FE", FE, fe, energy);
    }

    private static void chip(GuiGraphics g, Font font, int x, int y, String name, int color,
                             boolean enabled, boolean available) {
        boolean active = enabled && available;
        int ink = active ? color : available ? 0xACA6BD : 0x80778F;
        int bg = active ? (color == ME ? 0xFF382655 : 0xFF493222) : 0xFF251E30;
        g.fill(x, y + 1, x + 34, y + 11, bg);
        g.fill(x + 1, y, x + 33, y + 12, bg);
        if (active) {
            for (int i = 0; i < 3; i++) g.fill(x + 4 + i, y + 5 + i, x + 5 + i, y + 7 + i, 0xFF000000 | ink);
            for (int i = 0; i < 5; i++) g.fill(x + 6 + i, y + 7 - i, x + 7 + i, y + 9 - i, 0xFF000000 | ink);
        } else if (!available) {
            for (int i = 0; i < 5; i++) {
                g.fill(x + 5 + i, y + 4 + i, x + 6 + i, y + 5 + i, 0xFF000000 | ink);
                g.fill(x + 5 + i, y + 8 - i, x + 6 + i, y + 9 - i, 0xFF000000 | ink);
            }
        } else {
            g.fill(x + 5, y + 5, x + 10, y + 7, 0xFF000000 | ink);
        }
        g.drawString(font, name, x + 15, y + 2, ink, false);
    }
}
