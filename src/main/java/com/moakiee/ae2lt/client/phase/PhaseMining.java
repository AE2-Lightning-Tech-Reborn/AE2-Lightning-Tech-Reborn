package com.moakiee.ae2lt.client.phase;

import static com.moakiee.ae2lt.client.phase.PhaseScreen.tr;

import java.util.List;

import com.lowdragmc.lowdraglib2.gui.ui.UIElement;
import com.lowdragmc.lowdraglib2.gui.ui.elements.TextField;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;

import com.moakiee.ae2lt.client.gui.GuiSprite;
import com.moakiee.ae2lt.tiangong.PhasePackets.Page;
import com.moakiee.ae2lt.tiangong.PhasePackets.Row;
import com.moakiee.ae2lt.tiangong.PhasePackets.View;
import com.moakiee.ae2lt.tiangong.ToolSettings;

final class PhaseMining {
    private static final class Parameter {
        final TextField field;
        final String key;
        final int maximum;
        final boolean decimal;
        double minimum;
        double original;
        double displayed;
        String displayedText;
        String minimumText;
        int trackLeft;
        int trackWidth;

        Parameter(TextField field, String key, int maximum) {
            this.field = field;
            this.key = key;
            this.maximum = maximum;
            decimal = maximum == 1;
            int maxLen = decimal ? 26 : 18;
            String pattern = decimal ? "-?[0-9]*[.]?[0-9]*" : "-?[0-9]*";
            field.setTextValidator(text -> text.length() <= maxLen && text.matches(pattern));
        }

        String format(double number) {
            return decimal ? ToolSettings.formatA(number) : Integer.toString((int) number);
        }

        void load(double number, double minimum, boolean keepInput) {
            this.minimum = minimum;
            original = Math.clamp(number, minimum, maximum);
            minimumText = format(minimum);
            if (!keepInput) reset();
        }

        void show(double number) {
            displayed = number;
            displayedText = format(number);
            field.setText(displayedText, false);
        }

        void reset() {
            show(original);
        }

        double value() {
            var text = field.getRawText();
            if (text.isEmpty() || text.equals("-") || text.equals(".") || text.equals("-.")) return original;
            if (text.equals(displayedText)) return Math.clamp(displayed, minimum, maximum);
            if (text.equals(minimumText)) return minimum;
            double parsed = Double.parseDouble(text);
            return decimal
                    ? Math.clamp(ToolSettings.quantizeA(parsed), minimum, maximum)
                    : Math.clamp(Math.round(parsed), minimum, maximum);
        }

        double scale() {
            return decimal ? Math.max(ToolSettings.STEP_A, minimum) : 1;
        }

        double fraction(double number) {
            return Math.log1p((number - minimum) / scale()) / Math.log1p((maximum - minimum) / scale());
        }

        void slide(double mouseX) {
            double fraction = Math.clamp((mouseX - trackLeft) / trackWidth, 0.0, 1.0);
            if (fraction == 0) show(minimum);
            else if (fraction == 1) show(maximum);
            else {
                double value = minimum + scale() * Math.expm1(Math.log1p((maximum - minimum) / scale()) * fraction);
                show(decimal ? Math.clamp(ToolSettings.quantizeA(value), minimum, maximum) : Math.round(value));
            }
        }
    }

    private final PhaseScreen screen;
    private final Parameter hardness;
    private final Parameter fixed;
    private Parameter dragging;
    private boolean submitAfterUpdate;
    private Row row;

    PhaseMining(PhaseScreen screen) {
        this.screen = screen;
        hardness = new Parameter(screen.bodyField(), "hardness", 1);
        fixed = new Parameter(screen.bodyField(), "fixed", ToolSettings.MAX_B);
    }

    void attachTo(UIElement parent) {
        parent.addChild(hardness.field);
        parent.addChild(fixed.field);
    }

    void hideFields() {
        hardness.field.setVisible(false);
        fixed.field.setVisible(false);
    }

    void update(View view) {
        row = view.rows().stream().filter(item -> item.page() == Page.MINING && item.section().equals("time"))
                .findFirst().orElse(null);
        hardness.load(view.a(), view.minimumA(), hardness.field.isFocused() || dragging == hardness);
        fixed.load(view.b(), 0, fixed.field.isFocused() || dragging == fixed);
        if (submitAfterUpdate && editing()) commit();
        submitAfterUpdate = false;
    }

    void deferCommit() {
        submitAfterUpdate = true;
    }

    boolean editing() {
        return hardness.field.isFocused() || fixed.field.isFocused();
    }

    void cancel() {
        submitAfterUpdate = false;
        dragging = null;
        screen.focusField(null);
        hardness.reset();
        fixed.reset();
    }

    void commit() {
        screen.focusField(null);
        double coefficient = hardness.value();
        int ticks = (int) fixed.value();
        hardness.show(coefficient);
        fixed.show(ticks);
        if (row != null && (coefficient != hardness.original || ticks != fixed.original)) {
            screen.send(row.action(), ToolSettings.formatA(coefficient) + "," + ticks, 0);
        }
    }

    boolean focus(double mouseX, double mouseY, int button) {
        for (var parameter : List.of(hardness, fixed)) {
            var field = parameter.field;
            if (!field.isVisible() || !field.isMouseOverElement((float) mouseX, (float) mouseY)) continue;
            if (!field.isFocused() && editing()) commit();
            boolean select = !field.isFocused();
            screen.clickField(field, mouseX, mouseY, button);
            if (select) PhaseScreen.selectAll(field);
            return true;
        }
        return false;
    }

    void nextField() {
        var next = hardness.field.isFocused() ? fixed.field : hardness.field;
        if (editing()) commit();
        screen.focusField(next);
        PhaseScreen.selectAll(next);
    }

    boolean drag(double mouseX, boolean release) {
        if (dragging == null) return false;
        dragging.slide(mouseX);
        if (release) {
            dragging = null;
            commit();
        }
        return true;
    }

    void draw(PhaseUi ui, GuiGraphics graphics, int left, int top, int width, int height) {
        int step = Math.min(54, (height - 41) / 2);
        control(ui, graphics, hardness, left, top, width, step - 5);
        control(ui, graphics, fixed, left, top + step, width, step - 5);
        int preview = top + 2 * step;
        int remaining = height - 2 * step;
        ui.well(graphics, left, preview, width, remaining);
        ui.headerBar(graphics, left, preview, width, 20);
        ui.text(graphics, tr("ui.preview"), left + 7, preview + 6, width - 56, PhaseUi.TEXT);
        boolean modified = hardness.value() != ToolSettings.DEFAULT.a() || fixed.value() != ToolSettings.DEFAULT.b();
        int resetW = Math.max(36, ui.font.width(tr("ui.reset_default")) + 10);
        ui.button(graphics, "resetMining", left + width - resetW - 3, preview + 2, resetW, tr("ui.reset_default"), false,
                row != null && modified ? () -> {
                    hardness.show(ToolSettings.DEFAULT.a());
                    fixed.show(ToolSettings.DEFAULT.b());
                    screen.send(row.action(),
                            ToolSettings.formatA(ToolSettings.DEFAULT.a()) + "," + ToolSettings.DEFAULT.b(), 0);
                } : null, null);
        int center = preview + 20 + (remaining - 20) / 2;
        int third = width / 3;
        ui.vDivider(graphics, left + third, preview + 24, remaining - 28);
        ui.vDivider(graphics, left + 2 * third, preview + 24, remaining - 28);
        sample(ui, graphics, Items.STONE, 1.5, left, center, third);
        sample(ui, graphics, Items.DEEPSLATE, 3, left + third, center, third);
        sample(ui, graphics, Items.OBSIDIAN, 50, left + 2 * third, center, third);
    }

    private void control(PhaseUi ui, GuiGraphics graphics, Parameter parameter, int left, int top, int width, int height) {
        ui.panel(graphics, left, top, width, height);
        ui.headerBar(graphics, left, top, width, 18);
        var label = tr("ui." + parameter.key);
        String limits = parameter.minimumText + " – " + parameter.maximum;
        int limitsW = ui.font.width(limits);
        if (parameter == hardness) {
            int labelW = ui.font.width(label);
            String sep = " · ";
            int sepW = ui.font.width(sep);
            var state = tr(parameter.minimum == 0 ? "ui.constant_unlocked" : "ui.constant_locked");
            int maxStateW = Math.max(0, width - labelW - sepW - limitsW - 28);
            ui.text(graphics, label, left + 7, top + 5, Math.min(labelW, width - limitsW - 20), PhaseUi.TEXT);
            if (maxStateW > 12) {
                graphics.drawString(ui.font, sep, left + 7 + labelW, top + 5, PhaseUi.MUTED, false);
                ui.text(graphics, state, left + 7 + labelW + sepW, top + 5, maxStateW,
                        parameter.minimum == 0 ? PhaseUi.ACTIVE : PhaseUi.ACCENT);
            }
        } else {
            ui.text(graphics, label, left + 7, top + 5, width - limitsW - 20, PhaseUi.TEXT);
        }
        if (row != null) ui.area("parameter:" + parameter.key, left + 5, top + 2, width - 10, 14, null,
                tr("ui." + parameter.key + "_hint"));
        graphics.drawString(ui.font, limits, left + width - limitsW - 7, top + 5, PhaseUi.MUTED, false);
        int center = top + 18 + (height - 18) / 2;
        parameter.trackLeft = left + 10;
        int fieldWidth = 46;
        parameter.trackWidth = width - fieldWidth - 30;
        int start = parameter.trackLeft;
        int end = start + parameter.trackWidth;
        int thumb = start + (int) Math.round(parameter.fraction(parameter.value()) * parameter.trackWidth);
        GuiSprite.COMMON_SLIDER_TRACK.draw(graphics, start - 2, center - 2, parameter.trackWidth + 4, 5);
        if (thumb > start) GuiSprite.COMMON_ACCENT_SKY.draw(graphics, start - 1, center - 1, thumb - start + 1, 2);
        boolean hover = dragging == parameter || ui.over(start - 5, center - 8, end - start + 10, 16);
        ui.sliderThumb(graphics, thumb, center, hover);
        ui.area("slider:" + parameter.key, start - 5, center - 8, end - start + 10, 16, () -> {
            dragging = parameter;
            parameter.slide(ui.mouseX);
        }, null);
        ui.field(parameter.field, left + width - fieldWidth - 6, center - 6, fieldWidth);
    }

    private void sample(PhaseUi ui, GuiGraphics graphics, Item item, double resistance, int left, int center, int width) {
        double coefficient = hardness.value();
        int totalFixed = (int) fixed.value();
        int ticks = ToolSettings.ticks(coefficient, totalFixed, resistance);
        String value = ticks + " t";
        int start = left + (width - 20 - ui.font.width(value)) / 2;
        graphics.renderItem(item.getDefaultInstance(), start, center - 8);
        graphics.drawString(ui.font, value, start + 20, center - 4, PhaseUi.TEXT, false);
        ui.area("preview:" + resistance, left, center - 9, width, 18, null,
                tr("ui.example", item.getDescription(), resistance, hardness.format(coefficient), totalFixed, ticks));
    }
}
