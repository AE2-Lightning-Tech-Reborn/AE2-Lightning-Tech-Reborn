package com.moakiee.ae2lt.client.phase;

import static com.moakiee.ae2lt.client.phase.PhaseScreen.tr;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;

import com.moakiee.ae2lt.registry.ModDataComponents;
import com.moakiee.ae2lt.tiangong.Gear;
import com.moakiee.ae2lt.tiangong.MagnetFilters;
import com.moakiee.ae2lt.tiangong.PhasePackets;

final class MagnetFilterDialog {
    private static final String SLOT = "magnet:slot:";
    private static final int CONTROLS = 116;
    private final PhaseScreen screen;
    private final Item device;
    private int action;
    private int selected = -1;

    MagnetFilterDialog(PhaseScreen screen, Item device, int action) {
        this.screen = screen;
        this.device = device;
        this.action = action;
    }

    boolean refresh(PhasePackets.View view) {
        for (var row : view.rows()) {
            if (row.page() != PhasePackets.Page.MODULES) continue;
            for (var button : row.buttons()) {
                if (button.label().equals(MagnetFilters.BUTTON)) {
                    action = button.action();
                    return true;
                }
            }
        }
        return false;
    }

    void clear(String hit) {
        if (hit.startsWith(SLOT)) screen.send(action, "", Integer.parseInt(hit.substring(SLOT.length())));
    }

    void draw(PhaseUi ui, GuiGraphicsExtractor graphics, int centerX, int centerY, Runnable close) {
        var player = Minecraft.getInstance().player;
        if (player == null) return;
        var filters = MagnetFilters.DEFAULT;
        for (var hand : InteractionHand.values()) {
            var held = player.getItemInHand(hand);
            if (held.is(device)) {
                filters = held.getOrDefault(ModDataComponents.MAGNET_FILTERS, MagnetFilters.DEFAULT);
                break;
            }
        }
        int left = centerX - 152, top = centerY - 113;
        ui.frame(graphics, left, top, 304, 226);
        ui.text(graphics, tr("magnet.title", Gear.label(device)), left + 9, top + 9, 222, ui.dark);
        ui.button(graphics, "magnet:back", left + 239, top + 5, 56, tr("b.back"), false, close, null);
        ui.rule(graphics, left + 8, top + 22, 288);

        var inventory = player.getInventory().getNonEquipmentItems();
        if (selected >= 0 && inventory.get(selected).isEmpty()) selected = -1;
        String sample = selected < 0 ? "" : BuiltInRegistries.ITEM.getKey(inventory.get(selected).getItem()).toString();
        grid(ui, graphics, left + 9, top + 27, filters.pickup(), true, sample);
        grid(ui, graphics, left + 9, top + 85, filters.insert(), false, sample);
        ui.divider(graphics, left + 9, top + 141, 286);
        for (int index = 0; index < 36; index++) {
            int slot = (index + 9) % 36;
            var stack = inventory.get(slot);
            int rowTop = top + 145 + index / 9 * 18 + (slot < 9 ? 2 : 0);
            ui.slot(graphics, "magnet:sample:" + slot, left + 9 + index % 9 * 18, rowTop,
                    stack.getItem(), selected == slot, false, () -> selected = selected == slot || stack.isEmpty() ? -1 : slot,
                    stack.isEmpty() ? null : Gear.label(stack.getItem()));
        }
        int right = left + 179;
        ui.button(graphics, "magnet:swap", right, top + 145, CONTROLS, tr("magnet.swap"), false,
                () -> screen.send(action, "", MagnetFilters.SWAP), tr("magnet.copy_hint"));
        int line = top + 166;
        for (var text : ui.font.split(tr("magnet.instructions"), CONTROLS)) {
            graphics.text(ui.font, text, right, line, ui.dark, false);
            line += 10;
        }
    }

    private void grid(PhaseUi ui, GuiGraphicsExtractor graphics, int left, int top, MagnetFilters.Rule rule,
                      boolean pickup, String sample) {
        var hint = tr(pickup ? "magnet.pickup_hint" : "magnet.insert_hint");
        for (int index = 0; index < MagnetFilters.SIZE; index++) {
            int slot = pickup ? index : MagnetFilters.SIZE + index;
            var id = rule.item(index);
            var icon = BuiltInRegistries.ITEM.getValue(id);
            var tip = id.equals(MagnetFilters.EMPTY) ? hint : icon == Items.AIR ? Component.literal(id.toString()) : Gear.label(icon);
            ui.slot(graphics, SLOT + slot, left + index % 9 * 18, top + index / 9 * 18, icon, false, false,
                    sample.isEmpty() ? null : () -> screen.send(action, sample, slot), tip);
        }
        int right = left + 170;
        String name = pickup ? "magnet.pickup" : "magnet.insert";
        ui.centered(graphics, tr(name), right, top + 2, CONTROLS, ui.dark);
        ui.area(name, right, top, CONTROLS, 14, null, hint);
        ui.button(graphics, name + ":mode", right, top + 15, CONTROLS,
                tr(rule.whitelist() ? "magnet.whitelist" : "magnet.blacklist"), rule.whitelist(),
                () -> screen.send(action, "", pickup ? MagnetFilters.TOGGLE_PICKUP : MagnetFilters.TOGGLE_INSERT),
                tr(rule.whitelist() ? "magnet.whitelist_hint" : "magnet.blacklist_hint"));
        ui.button(graphics, name + ":copy", right, top + 35, CONTROLS,
                tr(pickup ? "magnet.copy_down" : "magnet.copy_up"), false,
                () -> screen.send(action, "", pickup ? MagnetFilters.COPY_TO_INSERT : MagnetFilters.COPY_TO_PICKUP),
                tr("magnet.copy_hint"));
    }
}
