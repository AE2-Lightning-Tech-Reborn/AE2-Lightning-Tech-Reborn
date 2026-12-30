package com.moakiee.ae2lt.client.tianshu;

import appeng.client.gui.style.ScreenStyle;
import com.lowdragmc.lowdraglib2.gui.ui.UIElement;
import com.lowdragmc.lowdraglib2.gui.ui.elements.Button;
import com.lowdragmc.lowdraglib2.gui.ui.elements.TextField;
import com.moakiee.ae2lt.client.ldlib.LdlibForm;
import com.moakiee.ae2lt.client.ldlib.LdlibScreens;
import com.moakiee.ae2lt.menu.TianshuPatternEncodingTermMenu;
import java.util.function.Consumer;
import java.util.function.Predicate;
import java.util.function.Supplier;
import net.minecraft.client.renderer.Rect2i;
import net.minecraft.network.chat.Component;

/** Native controls shared only by the two closed-loop editors. */
final class TianshuClosedLoopControls {
    private TianshuClosedLoopControls() {
    }

    static TextField number(UIElement root, String id, int x, int y, int width, int height,
                            int maxLength, Predicate<String> valid, Consumer<String> changed) {
        var field = new TextField() {
            @Override
            public void insertText(String inserted) {
                String value = getRawText();
                int start = Math.min(getSelectionStart(), getSelectionEnd());
                int end = Math.max(getSelectionStart(), getSelectionEnd());
                if (start == end) start = end = getCursorPos();
                inserted = net.minecraft.util.StringUtil.filterText(inserted);
                int room = maxLength - (value.length() - (end - start));
                inserted = inserted.substring(0, Math.min(inserted.length(), Math.max(0, room)));
                String candidate = value.substring(0, start) + inserted + value.substring(end);
                if (valid.test(candidate)) super.insertText(inserted);
            }

            @Override
            protected void onRawTextUpdate() {
                if (getRawText().length() <= maxLength && valid.test(getRawText())) {
                    super.onRawTextUpdate();
                } else {
                    setText(getValue(), false);
                }
            }
        };
        field.setId(id);
        field.setTextValidator(value -> value.length() <= maxLength && valid.test(value));
        field.setTextResponder(value -> {
            if (!field.isError() && valid.test(value)) changed.accept(value);
        });
        LdlibForm.styleField(field, height, field::isActive);
        root.addChild(LdlibScreens.at(field, x, y, width, height));
        return field;
    }

    static final class Multipliers {
        private final TianshuPatternEncodingTermMenu menu;
        final TextField execution;
        final TextField stored;
        private boolean syncing;

        Multipliers(TianshuPatternEncodingTermMenu menu, UIElement root,
                    String executionId, Rect2i executionBounds, String storedId, Rect2i storedBounds) {
            this.menu = menu;
            execution = field(root, executionId, executionBounds);
            stored = field(root, storedId, storedBounds);
        }

        private TextField field(UIElement root, String id, Rect2i bounds) {
            return number(root, id, bounds.getX(), bounds.getY(), bounds.getWidth(), bounds.getHeight(),
                    9, Multipliers::isPositiveIntDraft, ignored -> submit());
        }

        void sync() {
            syncing = true;
            try {
                sync(execution, menu.closedLoopExecutionSeedMultiplier);
                sync(stored, menu.closedLoopStoredTaskMultiplier);
            } finally {
                syncing = false;
            }
        }

        private static void sync(TextField field, int multiplier) {
            if (field.isFocused()) return;
            String value = Integer.toString(multiplier);
            if (!field.getValue().equals(value)) field.setText(value, false);
        }

        boolean hasFocusedNumber() {
            return execution.isVisible() && execution.isFocused() || stored.isVisible() && stored.isFocused();
        }

        void blur() {
            execution.blur();
            stored.blur();
        }

        void setVisible(boolean visible) {
            if (!visible) blur();
            execution.setVisible(visible);
            stored.setVisible(visible);
        }

        private void submit() {
            if (syncing || execution.isError() || stored.isError()
                    || execution.getValue().isEmpty() || stored.getValue().isEmpty()) return;
            try {
                int executionValue = Integer.parseInt(execution.getValue());
                int storedValue = Integer.parseInt(stored.getValue());
                if (executionValue >= 1 && storedValue >= 1) {
                    menu.setClosedLoopMultipliers(executionValue, storedValue);
                }
            } catch (NumberFormatException ignored) {
            }
        }

        private static boolean isPositiveIntDraft(String value) {
            if (value.isEmpty()) return true;
            try {
                return Integer.parseInt(value) >= 1;
            } catch (NumberFormatException ignored) {
                return false;
            }
        }
    }

    static Button button(UIElement root, ScreenStyle style, Rect2i bounds, String id,
                         Supplier<Component> label, Runnable action) {
        var button = new Button();
        LdlibForm.styleButton(button, label, action);
        return LdlibScreens.at(root, style, bounds, id, button, 0, 0);
    }

}
