package com.moakiee.ae2lt.client.tianshu;

import appeng.api.stacks.GenericStack;
import appeng.menu.SlotSemantics;
import com.lowdragmc.lowdraglib2.gui.ui.elements.Button;
import com.moakiee.ae2lt.client.ldlib.LdlibForm;
import com.moakiee.ae2lt.client.ldlib.LdlibScreens;
import com.moakiee.ae2lt.logic.tianshu.terminal.ProcessingPatternEncodingType;
import com.moakiee.ae2lt.menu.TianshuPatternEncodingTermMenu;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.Nullable;

/** Popup arming the next processing encode as an overload pattern with per-slot match modes. */
final class TianshuOverloadPatternConfigScreen<M extends TianshuPatternEncodingTermMenu>
        extends TianshuPatternConfigScreen<M> {
    private static final int TOGGLE_LEFT = 120;
    private static final int TOGGLE_Y_OFFSET = 4;
    private static final int TOGGLE_WIDTH = 46;
    private static final int TOGGLE_HEIGHT = 16;

    private final List<Row> rows = new ArrayList<>();
    private final Button[] toggleButtons = new Button[TianshuPatternConfigLayout.VISIBLE_ROWS];

    TianshuOverloadPatternConfigScreen(TianshuPatternEncodingTermScreen<M> parent) {
        super(parent, "/screens/tianshu_overload_pattern_config.json");
        collectRows();
    }

    private void collectRows() {
        var config = menu.getOverloadEncodingConfig();
        var inputRows = new ArrayList<Row>();
        var inputs = menu.getProcessingInputSlots();
        for (int i = 0; i < inputs.length; i++) {
            var stack = GenericStack.fromItemStack(inputs[i].getItem());
            if (stack == null || stack.what() == null) continue;
            inputRows.add(Row.slot(false, i, stack,
                    config != null && config.isInputIdOnly(i)));
        }
        var outputRows = new ArrayList<Row>();
        var outputs = menu.getProcessingOutputSlots();
        for (int i = 0; i < outputs.length; i++) {
            var stack = GenericStack.fromItemStack(outputs[i].getItem());
            if (stack == null || stack.what() == null) continue;
            outputRows.add(Row.slot(true, i, stack,
                    config != null && config.isOutputIdOnly(i)));
        }
        if (!inputRows.isEmpty()) {
            rows.add(Row.header(Component.translatable("ae2lt.tianshu.overload_config.inputs")));
            rows.addAll(inputRows);
        }
        if (!outputRows.isEmpty()) {
            rows.add(Row.header(Component.translatable("ae2lt.tianshu.overload_config.outputs")));
            rows.addAll(outputRows);
        }
    }

    @Override
    protected void init() {
        int scroll = releasePreviewScroll();
        super.init();
        var entries = rows.stream().<TianshuPatternConfigPreview.Entry>map(row -> row.header == null
                ? new TianshuPatternConfigPreview.Slot(row.stack.what())
                : new TianshuPatternConfigPreview.Header(row.header)).toList();
        preview = new TianshuPatternConfigPreview(style,
                TOGGLE_LEFT - TianshuPatternConfigLayout.ROW_LEFT - 24
                        - TianshuPatternConfigLayout.ROW_CONTENT_X_OFFSET,
                entries, scroll, this::updateToggles, this::confirm, this::returnToParent);
        var modeTooltip = Component.translatable("ae2lt.tianshu.overload_config.mode.tooltip");
        for (int i = 0; i < TianshuPatternConfigLayout.VISIBLE_ROWS; i++) {
            int visibleIndex = i;
            var button = new Button();
            LdlibForm.styleButton(button, () -> Component.translatable(
                    rows.get(preview.scrollOffset() + visibleIndex).idOnly
                            ? "ae2lt.tianshu.overload_config.id_only"
                            : "ae2lt.tianshu.overload_config.strict"), () -> toggleRow(visibleIndex));
            LdlibScreens.tooltip(button, () -> List.of(modeTooltip));
            preview.addChild(LdlibScreens.at(button, TOGGLE_LEFT,
                    TianshuPatternConfigLayout.rowY(i) + TOGGLE_Y_OFFSET, TOGGLE_WIDTH, TOGGLE_HEIGHT));
            toggleButtons[i] = button;
        }
        mountPreview(preview);
        setSlotsHidden(SlotSemantics.TOOLBOX, true);
    }

    private void toggleRow(int visibleIndex) {
        int index = preview.scrollOffset() + visibleIndex;
        if (index < 0 || index >= rows.size()) return;
        var row = rows.get(index);
        if (row.header != null) return;
        row.idOnly = !row.idOnly;
    }

    private void confirm() {
        var inputIdOnly = new ArrayList<Integer>();
        var outputIdOnly = new ArrayList<Integer>();
        boolean hasSlots = false;
        for (var row : rows) {
            if (row.header != null) continue;
            hasSlots = true;
            if (!row.idOnly) continue;
            (row.output ? outputIdOnly : inputIdOnly).add(row.slotIndex);
        }
        if (hasSlots) {
            menu.armOverloadEncoding(new ProcessingPatternEncodingType.OverloadConfig(
                    toArray(inputIdOnly), toArray(outputIdOnly)));
        }
        returnToParent();
    }

    private static int[] toArray(List<Integer> values) {
        var result = new int[values.size()];
        for (int i = 0; i < result.length; i++) result[i] = values.get(i);
        return result;
    }

    private void updateToggles(int scroll) {
        for (int visible = 0; visible < TianshuPatternConfigLayout.VISIBLE_ROWS; visible++) {
            int index = scroll + visible;
            toggleButtons[visible].setVisible(index < rows.size() && rows.get(index).header == null);
        }
    }

    private static final class Row {
        @Nullable final Component header;
        final boolean output;
        final int slotIndex;
        final GenericStack stack;
        boolean idOnly;

        private Row(@Nullable Component header, boolean output, int slotIndex,
                    GenericStack stack, boolean idOnly) {
            this.header = header;
            this.output = output;
            this.slotIndex = slotIndex;
            this.stack = stack;
            this.idOnly = idOnly;
        }

        static Row header(Component text) {
            return new Row(text, false, -1, null, false);
        }

        static Row slot(boolean output, int slotIndex, GenericStack stack, boolean idOnly) {
            return new Row(null, output, slotIndex, stack, idOnly);
        }
    }
}
