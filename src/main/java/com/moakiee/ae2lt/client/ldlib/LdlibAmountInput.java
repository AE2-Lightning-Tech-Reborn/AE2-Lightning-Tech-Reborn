/*
 * Quantity layout and stepping derived from Applied Energistics 2's NumberEntryWidget.
 * Copyright (c) 2013-2014 AlgorithmX2 and Applied Energistics 2 contributors.
 * SPDX-License-Identifier: LGPL-3.0-or-later
 */

package com.moakiee.ae2lt.client.ldlib;

import appeng.client.gui.MathExpressionParser;
import appeng.client.gui.NumberEntryType;
import appeng.client.gui.style.PaletteColor;
import appeng.client.gui.style.ScreenStyle;
import appeng.core.localization.GuiText;
import com.lowdragmc.lowdraglib2.gui.ui.ModularUI;
import com.lowdragmc.lowdraglib2.gui.ui.UIElement;
import com.lowdragmc.lowdraglib2.gui.ui.elements.Button;
import com.lowdragmc.lowdraglib2.gui.ui.elements.TextField;
import com.lowdragmc.lowdraglib2.gui.ui.event.UIEvent;
import com.lowdragmc.lowdraglib2.gui.ui.event.UIEvents;
import com.moakiee.ae2lt.client.widgets.AmountInputValues;
import java.math.BigDecimal;
import java.math.BigInteger;
import java.math.RoundingMode;
import java.text.DecimalFormat;
import java.text.ParsePosition;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.Supplier;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.renderer.Rect2i;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.glfw.GLFW;

/** Native LDLib quantity controls using AE2's expression parser and display units. */
public final class LdlibAmountInput {
    private static final int[] STEPS = {1, 10, 100, 1000};
    private static final int[] STACK_STEPS = {1, 16, 32, 64};
    private static final int[] STEP_X = {0, 28, 62, 100};
    private static final int[] STEP_WIDTH = {22, 28, 32, 38};
    private static final BigInteger INT_MAX = BigInteger.valueOf(Integer.MAX_VALUE);

    private final DecimalFormat format = new DecimalFormat("#.######");
    private final TextField field = new TextField();
    private ModularUI editorUi;
    private final NumberEntryType type;
    private final BigInteger minimum;
    private final Supplier<BigInteger> maximum;
    private final boolean extended;
    private final int normalColor;
    private final int errorColor;
    private BigDecimal parsed;
    private BigInteger amount;
    private BigInteger validatedMaximum;
    private Component hint;
    private @Nullable Consumer<BigInteger> onChange;

    public LdlibAmountInput(UIElement root, ScreenStyle style, Rect2i screen, String groupId, String inputId,
            NumberEntryType type, long minimum, Supplier<BigInteger> maximum, boolean extended, BigInteger initial) {
        this.type = type;
        this.minimum = BigInteger.valueOf(minimum);
        this.maximum = maximum;
        this.extended = extended;
        normalColor = style.getColor(PaletteColor.TEXTFIELD_TEXT).toARGB();
        errorColor = style.getColor(PaletteColor.TEXTFIELD_ERROR).toARGB();
        format.setParseBigDecimal(true);
        format.setNegativePrefix("-");
        if (extended) format.setMaximumIntegerDigits(5000);

        var group = style.getWidget(groupId).resolve(screen);
        for (int i = 0; i < STEPS.length; i++) {
            int index = i;
            for (boolean subtract : new boolean[]{false, true}) {
                var button = new Button();
                button.setId((subtract ? "amountMinus" : "amountPlus") + index);
                LdlibForm.styleButton(button, () -> Component.literal((subtract ? "-" : "+") + format.format(step(index))),
                        () -> addStep(subtract ? -step(index) : step(index)));
                root.addChild(LdlibScreens.at(button, group.getX() + STEP_X[i],
                        group.getY() + (subtract ? 42 : 0), STEP_WIDTH[i], 20));
            }
        }

        var bounds = style.getWidget(inputId);
        var position = bounds.resolve(screen);
        var font = Minecraft.getInstance().font;
        String unit = type.unit();
        int unitWidth = unit == null ? 0 : font.width(unit);
        int reserved = unit == null ? 0 : unitWidth + 3;
        int cursorWidth = font.width("_");
        int inputHeight = bounds.getHeight();
        if (unit != null) {
            var wheel = LdlibScreens.at(new UIElement(), position.getX() + bounds.getWidth() - reserved,
                    position.getY(), reserved, inputHeight);
            wheel.addEventListener(UIEvents.MOUSE_WHEEL, this::scroll);
            root.addChild(wheel);
        }
        field.setId("amountInput");
        field.setTextValidator(s -> s.length() <= (extended ? 5000 : 16));
        LdlibForm.styleField(field, inputHeight, () -> true);
        field.layout(layout -> layout.paddingLeft(1).paddingRight(1 + cursorWidth));
        field.textFieldStyle(s -> s.errorColor(errorColor));
        LdlibScreens.tooltip(field, () -> {
            if (field.isError()) return List.of(GuiText.InvalidNumber.text());
            return hint == null ? List.of() : List.of(hint);
        });
        field.setTextResponder(ignored -> parse());
        root.addChild(LdlibScreens.at(field, position.getX(), position.getY(), bounds.getWidth() - reserved, inputHeight));
        if (unit != null) {
            LdlibScreens.addLabel(root, Component.literal(unit), ChatFormatting.DARK_GRAY.getColor() | 0xFF000000,
                    position.getX() + bounds.getWidth() - unitWidth,
                    position.getY() + (inputHeight - 9) / 2 + 1, unitWidth);
        }

        field.addEventListener(UIEvents.MOUSE_WHEEL, this::scroll);
        setAmount(initial);
        field.setCursor(field.getValue().length());
        field.setSelection(0, field.getValue().length());
    }

    public void attach(ModularUI ui, Consumer<GuiEventListener> initialFocus) {
        editorUi = ui;
        initialFocus.accept(ui.getWidget());
        field.focus();
    }

    public static void release(@Nullable LdlibAmountInput input) {
        if (input != null && !input.editorUi.isRemoved()) input.editorUi.onRemoved();
    }

    /** AE2 must retain click dispatch, including its focus and right-click handling. */
    public void prepareMouseClick(double x, double y) {
        editorUi.refreshHoveredElement((float) x, (float) y);
    }

    /** AE2's wheel handler does not dispatch to Minecraft child widgets. */
    public boolean mouseScrolled(double x, double y, double scrollX, double scrollY) {
        editorUi.refreshHoveredElement((float) x, (float) y);
        return editorUi.getWidget().mouseScrolled(x, y, scrollX, scrollY);
    }

    /** Keep quantity typing ahead of AE2 hotkeys, but leave Tab and Escape to the host. */
    public boolean keyPressed(int key, int scan, int modifiers, Runnable confirm) {
        if (!field.isFocused() || key == GLFW.GLFW_KEY_ESCAPE || key == GLFW.GLFW_KEY_TAB) return false;
        if (key == GLFW.GLFW_KEY_ENTER || key == GLFW.GLFW_KEY_KP_ENTER) confirm.run();
        else editorUi.getWidget().keyPressed(key, scan, modifiers);
        return true;
    }

    private void scroll(UIEvent event) {
        if (parsed != null && event.deltaY != 0) {
            addStep(event.deltaY < 0 ? -1 : 1);
            event.stopPropagation();
        }
    }

    public TextField field() {
        return field;
    }

    public boolean startsWithEquals() {
        return field.getRawText().startsWith("=");
    }

    public BigInteger amount() {
        if (!maximum.get().equals(validatedMaximum)) parse();
        return currentAmount();
    }

    private BigInteger currentAmount() {
        return field.isError() ? null : amount;
    }

    public void restoreDraft(@Nullable LdlibAmountInput previous) {
        if (previous == null) return;
        var old = previous.field;
        field.setText(old.getRawText(), true);
        int length = field.getRawText().length();
        field.setCursor(Math.min(old.getCursorPos(), length));
        field.setSelection(Math.min(old.getSelectionStart(), length), Math.min(old.getSelectionEnd(), length));
    }

    public void setOnChange(@Nullable Consumer<BigInteger> onChange) {
        this.onChange = onChange;
    }

    public void setAmount(BigInteger value) {
        field.setText(display(value), false);
        parse();
    }

    private void updateColor() {
        int color = currentAmount() != null ? normalColor : errorColor;
        if (field.getTextFieldStyle().textColor() != color) field.textFieldStyle(s -> s.textColor(color));
    }

    private String display(BigInteger value) {
        return format.format(AmountInputValues.toDisplay(value, type.amountPerUnit()));
    }

    private void parse() {
        String raw = field.getRawText();
        validatedMaximum = maximum.get();
        boolean exact = extended && validatedMaximum.compareTo(INT_MAX) > 0;
        parsed = raw.length() > (extended ? 5000 : 16) ? null
                : MathExpressionParser.parse(startsWithEquals() ? raw.substring(1) : raw, format).orElse(null);
        amount = null;
        hint = GuiText.InvalidNumber.text();
        if (parsed != null) {
            if (!exact && type.amountPerUnit() == 1 && parsed.scale() > 0) {
                hint = GuiText.NumberNonInteger.text();
            } else {
                validateAmount(raw, exact);
            }
        }
        updateColor();
        if (onChange != null) {
            var current = currentAmount();
            if (current != null) onChange.accept(current);
        }
    }

    private void validateAmount(String raw, boolean exact) {
        BigInteger value;
        try {
            value = AmountInputValues.toStorage(parsed, type.amountPerUnit(),
                    exact ? RoundingMode.UNNECESSARY : RoundingMode.UP);
        } catch (ArithmeticException invalid) {
            return;
        }
        if (value.compareTo(minimum) < 0) {
            hint = GuiText.NumberLessThanMinValue.text(display(minimum));
        } else if (value.compareTo(validatedMaximum) > 0 || !AmountInputValues.withinBitLimit(value)) {
            hint = exact ? GuiText.InvalidNumber.text() : GuiText.NumberGreaterThanMaxValue.text(display(validatedMaximum));
        } else {
            amount = value;
            var position = new ParsePosition(0);
            String trimmed = raw.trim();
            format.parse(trimmed, position);
            hint = extended ? Component.literal(value.toString())
                    : position.getIndex() == trimmed.length() ? null : Component.literal("= " + format.format(parsed));
        }
    }

    private static int step(int index) {
        return (Screen.hasShiftDown() || Screen.hasControlDown() ? STACK_STEPS : STEPS)[index];
    }

    private void addStep(int step) {
        var unit = BigInteger.valueOf(type.amountPerUnit());
        if (extended && maximum.get().compareTo(INT_MAX) > 0) {
            var current = amount() == null ? BigInteger.ZERO : amount;
            var next = (step > 1 && current.equals(unit) ? BigInteger.ZERO : current)
                    .add(unit.multiply(BigInteger.valueOf(step))).max(minimum);
            if (AmountInputValues.withinBitLimit(next)) setAmount(next);
        } else {
            var current = parsed == null ? BigDecimal.ZERO : parsed;
            var lower = new BigDecimal(minimum).divide(new BigDecimal(unit), 0, RoundingMode.CEILING);
            var upper = new BigDecimal(maximum.get()).divide(new BigDecimal(unit), 0, RoundingMode.FLOOR);
            var next = current.add(BigDecimal.valueOf(step));
            if (next.compareTo(lower) >= 0 && next.compareTo(upper) <= 0 && step > 1
                    && current.compareTo(BigDecimal.ONE) == 0) next = next.subtract(BigDecimal.ONE);
            field.setText(format.format(next.max(lower).min(upper)), true);
        }
    }
}
