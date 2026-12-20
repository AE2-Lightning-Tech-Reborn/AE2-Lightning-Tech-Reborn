package com.moakiee.ae2lt.client.phase;

import static com.moakiee.ae2lt.client.phase.PhaseScreen.tr;

import java.util.List;

import appeng.client.gui.widgets.AETextField;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;

import com.moakiee.ae2lt.tiangong.PhasePackets.Page;
import com.moakiee.ae2lt.tiangong.PhasePackets.Row;
import com.moakiee.ae2lt.tiangong.PhasePackets.View;
import com.moakiee.ae2lt.tiangong.ToolSettings;

final class PhaseMining {
    private static final class Parameter {
        final AETextField field;
        final String key;
        final int maximum;
        int minimum;
        int original;
        int trackLeft;
        int trackWidth;

        Parameter(AETextField field, String key, int maximum) {
            this.field = field;
            this.key = key;
            this.maximum = maximum;
            field.setMaxLength(18);
            field.setFilter(text -> text.matches("-?[0-9]*"));
        }

        void load(int number, int minimum, boolean keepInput) {
            this.minimum = minimum;
            original = Math.clamp(number, minimum, maximum);
            if (!keepInput) reset();
        }

        void reset() {
            field.setValue(Integer.toString(original));
        }

        int value() {
            var text = field.getValue();
            if (text.isEmpty() || text.equals("-")) return original;
            return Math.clamp(Long.parseLong(text), minimum, maximum);
        }

        double span() {
            return Math.log1p(maximum - minimum);
        }

        void slide(double mouseX) {
            double fraction = Math.clamp((mouseX - trackLeft) / trackWidth, 0.0, 1.0);
            field.setValue(Integer.toString(minimum + (int) Math.round(Math.expm1(span() * fraction))));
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
        hardness = new Parameter(screen.field(), "hardness", 100);
        fixed = new Parameter(screen.field(), "fixed", 1200);
    }

    void update(View view) {
        row = view.rows().stream().filter(item -> item.page() == Page.MINING && item.section().equals("time"))
                .findFirst().orElse(null);
        hardness.load(view.a(), row != null && row.check() == 1 ? 0 : 1, hardness.field.isFocused() || dragging == hardness);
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
        screen.setFocused(null);
        hardness.reset();
        fixed.reset();
    }

    void commit() {
        screen.setFocused(null);
        int coefficient = hardness.value();
        int ticks = fixed.value();
        hardness.field.setValue(Integer.toString(coefficient));
        fixed.field.setValue(Integer.toString(ticks));
        if (row != null && (coefficient != hardness.original || ticks != fixed.original)) {
            screen.send(row.action(), coefficient + "," + ticks, 0);
        }
    }

    boolean focus(double mouseX, double mouseY, int button) {
        for (var parameter : List.of(hardness, fixed)) {
            var field = parameter.field;
            if (!field.isMouseOver(mouseX, mouseY)) continue;
            if (!field.isFocused() && editing()) commit();
            boolean select = !field.isFocused();
            screen.setFocused(field);
            field.mouseClicked(mouseX, mouseY, button);
            if (select) field.selectAll();
            return true;
        }
        return false;
    }

    void nextField() {
        var next = hardness.field.isFocused() ? fixed.field : hardness.field;
        if (editing()) commit();
        screen.setFocused(next);
        next.selectAll();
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
        ui.panel(graphics, left, preview, width, remaining);
        graphics.fill(left, preview, left + width, preview + 15, PhaseUi.HEADER);
        ui.text(graphics, tr("ui.preview"), left + 5, preview + 4, width - 10, PhaseUi.TEXT);
        int center = preview + 15 + (remaining - 15) / 2;
        int third = width / 3;
        sample(ui, graphics, Items.STONE, 1.5, left, center, third);
        sample(ui, graphics, Items.DEEPSLATE, 3, left + third, center, third);
        sample(ui, graphics, Items.OBSIDIAN, 50, left + 2 * third, center, third);
    }

    private void control(PhaseUi ui, GuiGraphics graphics, Parameter parameter, int left, int top, int width, int height) {
        ui.panel(graphics, left, top, width, height);
        var label = tr("ui." + parameter.key);
        ui.text(graphics, label, left + 7, top + 5, width - 79, PhaseUi.TEXT);
        if (row != null) ui.area("parameter:" + parameter.key, left + 5, top + 2, width - 10, 13, null, row.hint());
        String limits = parameter.minimum + " – " + parameter.maximum;
        graphics.drawString(ui.font, limits, left + width - ui.font.width(limits) - 7, top + 5, PhaseUi.MUTED, false);
        int center = top + (height + 13) / 2;
        parameter.trackLeft = left + 11;
        parameter.trackWidth = width - 76;
        int start = parameter.trackLeft;
        int end = start + parameter.trackWidth;
        int thumb = start + (int) Math.round(Math.log1p(parameter.value() - parameter.minimum)
                / parameter.span() * parameter.trackWidth);
        graphics.fill(start - 3, center - 2, end + 3, center + 3, 0xffcfd4e2);
        graphics.fill(start - 3, center - 2, end + 3, center + 2, PhaseUi.HEADER);
        graphics.fill(start - 2, center - 1, thumb, center + 1, PhaseUi.ACCENT);
        boolean hover = dragging == parameter || ui.over(start - 5, center - 8, end - start + 10, 16);
        graphics.fill(thumb - 4, center - 6, thumb + 4, center + 7, 0xff424d6d);
        graphics.fill(thumb - 3, center - 5, thumb + 3, center + 6, hover ? PhaseUi.ACCENT : PhaseUi.TEXT);
        graphics.fill(thumb - 1, center - 3, thumb + 1, center + 4, PhaseUi.HEADER);
        ui.area("slider:" + parameter.key, start - 5, center - 8, end - start + 10, 16, () -> {
            dragging = parameter;
            parameter.slide(ui.mouseX);
        }, null);
        ui.field(graphics, parameter.field, left + width - 52, center - 6, 46);
    }

    private void sample(PhaseUi ui, GuiGraphics graphics, Item item, double resistance, int left, int center, int width) {
        int ticks = ToolSettings.ticks(hardness.value(), fixed.value(), resistance);
        String value = ticks + " t";
        int start = left + (width - 20 - ui.font.width(value)) / 2;
        graphics.renderItem(item.getDefaultInstance(), start, center - 8);
        graphics.drawString(ui.font, value, start + 20, center - 4, PhaseUi.TEXT, false);
        ui.area("preview:" + resistance, left, center - 9, width, 18, null,
                tr("ui.example", item.getDescription(), resistance, hardness.value(), fixed.value(), ticks));
    }
}
