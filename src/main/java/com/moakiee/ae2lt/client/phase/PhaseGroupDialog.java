package com.moakiee.ae2lt.client.phase;

import static com.moakiee.ae2lt.client.phase.PhaseScreen.tr;

import java.util.BitSet;
import java.util.Locale;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

import org.lwjgl.glfw.GLFW;

import appeng.client.gui.widgets.Scrollbar;
import com.lowdragmc.lowdraglib2.gui.ui.UIElement;
import com.lowdragmc.lowdraglib2.gui.ui.elements.TextField;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import com.moakiee.ae2lt.tiangong.PhasePackets.GroupPanel;

final class PhaseGroupDialog {
    private final PhaseScreen screen;
    private final TextField name;
    private final TextField search;
    private final BitSet checked = new BitSet();
    private final Scrollbar bar = new Scrollbar(Scrollbar.SMALL);
    private GroupPanel panel;
    private Component error;

    PhaseGroupDialog(PhaseScreen screen, GroupPanel panel) {
        this.screen = screen;
        this.panel = panel;
        name = screen.modalField();
        name.setTextValidator(value -> value.length() <= 32);
        screen.setPlaceholder(name, tr(panel.membership() ? "group.optional" : "group.name"));
        name.setText(panel.name(), false);
        name.setTextResponder(value -> error = null);
        search = screen.modalField();
        screen.setPlaceholder(search, tr("search"));
        search.setTextResponder(value -> bar.setCurrentScroll(0));
        for (int index = 0; index < panel.choices().size(); index++) checked.set(index, panel.choices().get(index).checked());
        if (panel.membership() ? panel.choices().isEmpty() : panel.name().isEmpty()) screen.focusField(name);
    }

    void attachTo(UIElement parent) {
        parent.addChild(name);
        parent.addChild(search);
    }

    void hideFields() {
        name.setVisible(false);
        search.setVisible(false);
    }

    void detach() {
        name.removeSelf();
        search.removeSelf();
    }

    void retry(GroupPanel next, Component reason) {
        if (!panel.choices().equals(next.choices())) {
            checked.clear();
            for (int index = 0; index < next.choices().size(); index++) checked.set(index, next.choices().get(index).checked());
        }
        panel = next;
        error = reason;
    }

    boolean focus(double mouseX, double mouseY, int button) {
        var field = name.isVisible() && name.isMouseOverElement((float) mouseX, (float) mouseY) ? name
                : search.isVisible() && search.isMouseOverElement((float) mouseX, (float) mouseY) ? search : null;
        if (field == null) {
            screen.focusField(null);
            return false;
        }
        return screen.clickField(field, mouseX, mouseY, button);
    }

    void keyPressed(int key, int scan, int modifiers) {
        if (key == GLFW.GLFW_KEY_TAB) screen.focusField(name.isFocused() ? search : name);
        else if (key == GLFW.GLFW_KEY_F && Screen.hasControlDown()) {
            screen.focusField(search);
            PhaseScreen.selectAll(search);
        } else screen.dispatchKeyToField(key, scan, modifiers);
    }

    private boolean valid() {
        if (panel.membership()) return !name.getRawText().isBlank() || !panel.choices().isEmpty();
        return !name.getRawText().isBlank() && !checked.isEmpty() && checked.cardinality() <= 64;
    }

    void submit() {
        if (!valid()) return;
        String indices = checked.stream().mapToObj(Integer::toString).collect(Collectors.joining(","));
        screen.send(panel.action(), name.getRawText().strip() + "\n" + indices, 0);
    }

    void draw(PhaseUi ui, GuiGraphics graphics, int centerX, int centerY, int width, int height) {
        int left = centerX - width / 2;
        int top = centerY - height / 2;
        int start = left + 10;
        int inner = width - 20;
        int bottom = top + height;
        ui.frame(graphics, left, top, width, height);
        ui.text(graphics, panel.title(), start, top + 9, inner - 52, ui.dark);
        ui.area("group:title", start, top + 5, inner - 52, 15, null, panel.title());
        int total = checked.cardinality() + (panel.membership() && !name.getRawText().isBlank() ? 1 : 0);
        ui.centered(graphics, Component.literal(total + (panel.membership() ? " / 32" : " / 64")),
                start + inner - 50, top + 9, 50, ui.dark);
        ui.rule(graphics, start, top + 21, inner);
        int fieldWidth = Math.min(126, (inner - 10) / 2);
        ui.field(panel.membership() ? search : name, start + 1, top + 27, fieldWidth);
        ui.field(panel.membership() ? name : search, start + inner - fieldWidth - 1, top + 27, fieldWidth);
        var options = panel.choices();
        String query = search.getRawText().strip().toLowerCase(Locale.ROOT);
        var visible = IntStream.range(0, options.size()).filter(index -> query.isEmpty()
                || options.get(index).label().getString().toLowerCase(Locale.ROOT).contains(query)).toArray();
        int listTop = top + 45;
        int rows = Math.max(1, (height - 89) / PhaseUi.ROW);
        int listHeight = rows * PhaseUi.ROW;
        int rowWidth = inner - (visible.length > rows ? 10 : 0);
        ui.panel(graphics, start, listTop, rowWidth, listHeight);
        int first = ui.scroll(graphics, bar, start, listTop, inner, listHeight, visible.length - rows);
        if (visible.length == 0) ui.centered(graphics, tr(panel.membership() && options.isEmpty() ? "group.first" : "nothing"),
                start + 4, listTop + listHeight / 2 - 4, inner - 8, PhaseUi.MUTED);
        for (int offset = 0; offset < rows && first + offset < visible.length; offset++) {
            int index = visible[first + offset];
            var choice = options.get(index);
            int line = listTop + offset * PhaseUi.ROW;
            boolean selected = checked.get(index);
            boolean light = ui.row(graphics, start, line, rowWidth, PhaseUi.ROW, false, choice.blocked() ? -1 : selected ? 1 : 0);
            graphics.renderItem(choice.icon().getDefaultInstance(), start + 4, line + 2);
            int text = choice.blocked() ? (light ? PhaseUi.MUTED_LIGHT : PhaseUi.MUTED) : (light ? PhaseUi.INK : PhaseUi.TEXT);
            ui.text(graphics, choice.label(), start + 24, line + 6, rowWidth - 62, text);
            if (choice.blocked()) graphics.drawString(ui.font, "!", start + rowWidth - 34, line + 6,
                    light ? PhaseUi.WARNING_LIGHT : PhaseUi.WARNING, false);
            ui.checkbox(graphics, start + rowWidth - 25, line + 4, selected);
            ui.area("group:choice:" + index, start, line, rowWidth, PhaseUi.ROW,
                    choice.blocked() && !choice.checked() ? null : () -> {
                        checked.flip(index);
                        error = null;
                    }, choice.hint().getString().isEmpty() ? (ui.font.width(choice.label()) > rowWidth - 62 ? choice.label() : null) : choice.hint());
        }
        var hint = error == null ? tr(panel.membership() ? "group.join_hint" : "group.edit_hint") : error;
        ui.text(graphics, hint, start, bottom - 39, inner, error == null ? ui.dark : ui.error);
        ui.area("group:hint", start, bottom - 42, inner, 15, null, hint);
        screen.choices(graphics, bottom - 24, tr("ui.save"), valid() ? this::submit : null, screen::closeGroups);
    }
}
