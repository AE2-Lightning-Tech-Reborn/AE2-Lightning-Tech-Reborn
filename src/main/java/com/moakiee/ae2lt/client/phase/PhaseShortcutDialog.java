package com.moakiee.ae2lt.client.phase;

import static com.moakiee.ae2lt.client.phase.PhaseScreen.tr;

import java.util.List;

import org.lwjgl.glfw.GLFW;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.client.settings.KeyModifier;

import com.moakiee.ae2lt.tiangong.PhasePackets.Button;
import com.moakiee.ae2lt.tiangong.PhasePackets.Page;
import com.moakiee.ae2lt.tiangong.PhasePackets.Row;
import com.moakiee.ae2lt.tiangong.PhaseProfile;

final class PhaseShortcutDialog {
    private final List<Row> slots;
    private final Component target;
    private final Button pin;
    private int selected;
    private InputConstants.Key key;
    private KeyModifier modifier;
    private Component conflict;
    private boolean submitted;

    PhaseShortcutDialog(List<Row> rows, Row row, Button pin) {
        this.target = row.page() == Page.WHEEL && !row.title().getSiblings().isEmpty()
                ? row.title().getSiblings().getFirst() : row.title();
        this.pin = pin;
        slots = rows.stream().filter(r -> r.page() == Page.WHEEL && r.buttons().stream()
                .anyMatch(button -> button.label().equals("pin"))).limit(PhaseProfile.SHORTCUTS).toList();
        int preferred = pin.position() - 1;
        if (!pin.active()) {
            preferred = 0;
            while (preferred < slots.size() && !PhaseKeys.shortcut(preferred).isUnbound()) preferred++;
            if (preferred == PhaseProfile.SHORTCUTS) preferred = 0;
        }
        select(preferred);
    }

    private void select(int index) {
        selected = index;
        var mapping = PhaseKeys.shortcut(index);
        key = mapping.getKey();
        modifier = mapping.getKeyModifier();
        conflict = null;
    }

    void capture(InputConstants.Key input) {
        if (KeyModifier.isKeyCodeModifier(input)) return;
        key = input;
        modifier = key.equals(InputConstants.UNKNOWN) ? KeyModifier.NONE
                : KeyModifier.getActiveModifiers().stream().findFirst().orElse(KeyModifier.NONE);
        conflict = null;
        if (key.equals(InputConstants.UNKNOWN)) return;
        for (var mapping : Minecraft.getInstance().options.keyMappings) {
            if (mapping != PhaseKeys.shortcut(selected) && mapping.getKey().equals(key)
                    && mapping.getKeyModifier() == modifier) {
                conflict = tr("shortcut.conflict", Component.translatable(mapping.getName()));
                break;
            }
        }
    }

    void keyPressed(KeyEvent event) {
        capture(event.key() == GLFW.GLFW_KEY_DELETE ? InputConstants.UNKNOWN : InputConstants.getKey(event));
    }

    void submit(PhaseScreen screen) {
        if (conflict != null || submitted) return;
        submitted = true;
        screen.send(pin.action(), "", selected + 1);
    }

    // The profile owns the action order. Only update the client's controls after the server accepts it.
    void accepted() {
        if (!submitted) return;
        var mapping = PhaseKeys.shortcut(selected);
        if (mapping.getKey().equals(key) && mapping.getKeyModifier() == modifier) return;
        mapping.setKeyModifierAndCode(modifier, key);
        Minecraft.getInstance().options.save();
        KeyMapping.resetMapping();
    }

    void draw(PhaseUi ui, GuiGraphicsExtractor graphics, int centerX, int centerY, int width,
              Runnable confirm, Runnable cancel) {
        int left = centerX - width / 2, top = centerY - 83;
        ui.frame(graphics, left, top, width, 166);
        ui.text(graphics, tr("shortcut.title", target), left + 9, top + 8, width - 18, ui.dark);
        ui.rule(graphics, left + 8, top + 19, width - 16);
        int cell = (width - 20) / 2;
        for (int i = 0; i < PhaseProfile.SHORTCUTS; i++) {
            int index = i;
            int x = left + 9 + i % 2 * (cell + 2), y = top + 25 + i / 2 * 20;
            boolean available = i < slots.size() || i == slots.size() && pin.position() == 0;
            var title = i < slots.size() ? slots.get(i).title() : Component.literal((i + 1) + "  —");
            var mapping = PhaseKeys.shortcut(i);
            var name = mapping.isUnbound() ? tr("shortcut.unbound") : mapping.getTranslatedKeyMessage();
            int keyWidth = Math.min(cell / 2, Math.max(36, ui.font.width(name) + 6));
            boolean light = ui.row(graphics, x, y, cell, 19, selected == i, 0);
            int text = light ? PhaseUi.INK : PhaseUi.TEXT;
            ui.text(graphics, title, x + 5, y + 5, cell - keyWidth - 8, available ? text : ui.dark);
            ui.centered(graphics, name, x + cell - keyWidth, y + 5, keyWidth - 3, light ? PhaseUi.INK : PhaseUi.ACCENT);
            boolean clipped = ui.font.width(title) > cell - keyWidth - 8 || ui.font.width(name) > keyWidth - 3;
            ui.area("shortcut:" + i, x, y, cell, 19, available ? () -> select(index) : null,
                    clipped ? title.copy().append(" · ").append(name) : null);
        }
        var binding = key.equals(InputConstants.UNKNOWN) ? tr("shortcut.unbound")
                : modifier.getCombinedName(key, key::getDisplayName);
        var result = tr("shortcut.result", selected + 1, target, binding);
        ui.centered(graphics, result, left + 8, top + 108, width - 16, ui.dark);
        var hint = conflict == null ? tr("shortcut.hint") : conflict;
        ui.centered(graphics, hint, left + 8, top + 123, width - 16, conflict == null ? ui.dark : ui.error);
        if (ui.font.width(result) > width - 16 || ui.font.width(hint) > width - 16) {
            ui.area("shortcutHint", left + 8, top + 106, width - 16, 29, null, result.copy().append("\n").append(hint));
        }
        ui.button(graphics, "confirm", centerX - 72, top + 141, 68, tr("ui.save"), false,
                conflict == null ? confirm : null, null);
        ui.button(graphics, "cancel", centerX + 4, top + 141, 68, tr("b.cancel"), false, cancel, null);
    }
}
