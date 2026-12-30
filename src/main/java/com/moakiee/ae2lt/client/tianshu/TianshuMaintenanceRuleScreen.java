package com.moakiee.ae2lt.client.tianshu;

import com.moakiee.ae2lt.client.ldlib.LdlibScreens;
import com.moakiee.ae2lt.client.tianshu.TianshuReserveEditorDetails.Variant;
import com.lowdragmc.lowdraglib2.gui.ui.UIElement;
import com.lowdragmc.lowdraglib2.gui.ui.data.Horizontal;
import com.lowdragmc.lowdraglib2.gui.ui.elements.Label;
import appeng.api.stacks.AEKey;
import appeng.api.stacks.AmountFormat;
import appeng.client.gui.AEBaseScreen;
import guideme.PageAnchor;
import appeng.menu.SlotSemantics;
import com.moakiee.ae2lt.client.gui.AE2GuiPalette;
import com.moakiee.ae2lt.logic.tianshu.maintenance.InventoryMaintenanceBadge;
import com.moakiee.ae2lt.logic.tianshu.maintenance.InventoryMaintenanceStatus;
import com.moakiee.ae2lt.logic.tianshu.maintenance.ReservedStockMatchMode;
import com.moakiee.ae2lt.logic.tianshu.terminal.MaintenanceEditorData;
import com.moakiee.ae2lt.menu.TianshuMaintenanceMenu;
import appeng.menu.me.common.MEStorageMenu;
import appeng.client.gui.style.PaletteColor;
import com.moakiee.ae2lt.network.tianshu.SaveMaintenanceRulePacket;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.Rect2i;
import net.minecraft.network.chat.Component;
import net.minecraft.world.inventory.Slot;
import com.lowdragmc.lowdraglib2.gui.ui.elements.TextField;

/** Shift-middle-click inventory-maintenance rule editor, backed by the menu-bound Tianshu. */
public final class TianshuMaintenanceRuleScreen<M extends MEStorageMenu & TianshuMaintenanceMenu>
        extends TianshuMaintenanceSubScreen<M, AEBaseScreen<M>> {
    private Label topologyCaption;
    private List<Label> topologyColumns;
    private TianshuMaintenanceList<ReserveDraft> entryList;

    @Override
    protected PageAnchor getHelpTopic() {
        return TianshuMaintenanceTermScreen.terminalHelpTopic(menu, "inventory-maintenance");
    }

    private static final int LIST_LEFT = 9;
    private static final int LIST_RIGHT = 187;
    private static final int FIRST_ROW_Y = 134;
    private static final int ROW_HEIGHT = 17;
    private static final int VISIBLE_ROWS = 3;

    private final Draft draft;
    private final TextField lower;
    private final TextField upper;
    private final TextField perJob;
    private final com.lowdragmc.lowdraglib2.gui.ui.elements.Toggle enabled;
    private final FormButton saveButton;
    private boolean deleteArmed;

    public TianshuMaintenanceRuleScreen(
            AEBaseScreen<M> parent, MaintenanceEditorData data) {
        super(parent, "/screens/tianshu_maintenance_rule.json");
        draft = new Draft(data);

        lower = numberField("lower", data.lowerThreshold());
        upper = numberField("upper", data.upperThreshold());
        perJob = numberField("perJob", data.amountPerJob());
        enabled = checkbox("enabled",
                Component.translatable("ae2lt.tianshu.maintenance.enabled"));
        enabled.setOn(data.enabled(), false);

        var checkButton = textButton("check",
                Component.translatable("ae2lt.tianshu.maintenance.check_now"), this::checkNow);
        var cancelJobButton = textButton("cancelJob",
                Component.translatable("ae2lt.tianshu.maintenance.cancel_job"), this::cancelJob);
        var deleteButton = textButton("delete",
                () -> Component.translatable(deleteArmed
                        ? "ae2lt.tianshu.maintenance.confirm_delete" : "ae2lt.tianshu.maintenance.delete"), this::delete);
        textButton("cancel", Component.translatable("gui.cancel"), this::returnToParent);
        saveButton = textButton("save", Component.translatable("gui.done"), this::save);
        backButton(this::returnToParent);
        boolean existing = data.ruleId() != null;
        deleteButton.setVisible(existing);
        deleteButton.setActive(existing);
        checkButton.setVisible(existing);
        checkButton.setActive(existing && data.status() != InventoryMaintenanceStatus.CRAFTING
                && data.status() != InventoryMaintenanceStatus.CANCELLING);
        cancelJobButton.setVisible(existing);
        cancelJobButton.setActive(existing && (data.status() == InventoryMaintenanceStatus.CRAFTING
                || data.status() == InventoryMaintenanceStatus.CANCELLING));
        lower.registerValueListener(ignored -> refreshValidation());
        upper.registerValueListener(ignored -> refreshValidation());
        perJob.registerValueListener(ignored -> refreshValidation());
    }

    @Override
    public void init() {
        // Preserve the parent terminal's slot positions before this sub-screen hides them.
        hideTerminalSlots();
        super.init();
        var bounds = new Rect2i(LIST_LEFT, FIRST_ROW_Y, LIST_RIGHT - LIST_LEFT, ROW_HEIGHT * VISIBLE_ROWS);
        boolean rebind = entryList != null;
        if (!rebind) {
            entryList = new TianshuMaintenanceList<>(bounds, ROW_HEIGHT, widgetBounds("scrollbar"),
                    TopologyRow::new, this::openEntry, this::entryTooltip, this::isHandlingRightClick);
            entryList.setEntries(draft.reserves);
        }
        initForeground();
        if (rebind) entryList.refreshRows();
    }

    private void initForeground() {
        int textColor = style.getColor(PaletteColor.DEFAULT_TEXT_COLOR).toARGB();
        var root = new UIElement();
        root.addChild(entryList);
        LdlibScreens.addLabel(root, Component.translatable(draft.data.ruleId() == null
                        ? "ae2lt.tianshu.maintenance.create_title" : "ae2lt.tianshu.maintenance.edit_title"),
                textColor, 10, 9, 158);
        var target = draft.data.target();
        var icon = LdlibScreens.unadornedItemIcon(target.wrapForDisplayOrFilter());
        root.addChild(LdlibScreens.at(icon, 16, 32, 16, 16));
        LdlibScreens.addLabel(root, Component.literal(font.plainSubstrByWidth(target.getDisplayName().getString(), 147)),
                textColor, 39, 29, 148);
        var stockAndStatus = Component.translatable("ae2lt.tianshu.maintenance.stock_and_status",
                compactAmount(target, draft.data.currentStock()), Component.translatable(statusKey(draft.data.status())));
        LdlibScreens.addLabel(root, Component.literal(font.plainSubstrByWidth(stockAndStatus.getString(), 147)),
                0xFF000000 | statusColor(draft.data.status()), 39, 41, 148);
        LdlibScreens.addLabel(root, Component.translatable("ae2lt.tianshu.maintenance.lower"),
                textColor, 10, 57, 61);
        LdlibScreens.addLabel(root, Component.translatable("ae2lt.tianshu.maintenance.upper"),
                textColor, 73, 57, 62);
        LdlibScreens.addLabel(root, Component.translatable("ae2lt.tianshu.maintenance.batch"),
                textColor, 137, 57, 60);
        topologyCaption = LdlibScreens.addLabel(root, Component.empty(), textColor, 10, 116, 181);
        topologyCaption.textStyle(s -> s.textWrap(com.lowdragmc.lowdraglib2.gui.ui.data.TextWrap.NONE));
        topologyColumns = List.of(topologyColumn(root, "stock", 117, textColor),
                topologyColumn(root, "global_short", 151, textColor),
                topologyColumn(root, "rule_short", 179, textColor));
        setForeground(root);
        refreshValidation();
    }

    private Label topologyColumn(UIElement root, String key, int center, int textColor) {
        var caption = Component.translatable("ae2lt.tianshu.maintenance.column." + key);
        int width = font.width(caption);
        return LdlibScreens.addLabel(root, caption, textColor, center - width / 2, 116, width + 1);
    }

    private TextField numberField(String id, long initialValue) {
        var field = textField(id);
        field.setTextValidator(value -> value.length() <= 19 && isNonNegativeIntegerDraft(value));
        field.setText(Long.toString(initialValue));
        return field;
    }

    private static boolean isNonNegativeIntegerDraft(String value) {
        if (value.isEmpty()) return true;
        try {
            return Long.parseLong(value) >= 0L;
        } catch (NumberFormatException ignored) {
            return false;
        }
    }

    private void hideTerminalSlots() {
        for (var slot : menu.slots) {
            var semantic = menu.getSlotSemantic(slot);
            if (semantic != null) setSlotsHidden(semantic, true);
        }
    }

    @Override
    public void renderSlot(GuiGraphics graphics, Slot slot) {
        // This screen renders its target and topology itself. The shared menu's
        // processing-pattern draft slots must never bleed through this sub-screen,
        // even if another screen or compatibility mod repositions them.
    }

    @Override
    protected boolean isHovering(Slot slot, double mouseX, double mouseY) {
        return false;
    }

    private void refreshValidation() {
        Component error = validationError();
        saveButton.setActive(error == null);
        boolean topology = error == null && !draft.data.recoveryPage();
        topologyCaption.setText(error != null
                ? Component.literal(font.plainSubstrByWidth(error.getString(), 181))
                : Component.translatable(topology
                        ? "ae2lt.tianshu.maintenance.topology" : "ae2lt.tianshu.maintenance.recovery_page"));
        topologyCaption.getTextStyle().textColor(style.getColor(
                topology ? PaletteColor.DEFAULT_TEXT_COLOR : PaletteColor.ERROR).toARGB());
        for (var column : topologyColumns) column.setVisible(topology);
    }

    private static Component reserveText(long amount, ReservedStockMatchMode mode) {
        String value = amount < 0L ? "∞" : Long.toString(amount);
        return Component.literal(value + (mode == ReservedStockMatchMode.IGNORE_SECONDARY ? "*" : ""));
    }

    private final class TopologyRow extends TianshuMaintenanceList.Row {
        private final Label name = label(31 - LIST_LEFT, 4, 70, Horizontal.LEFT);
        private final Label stock = label(0, 4, 125 - LIST_LEFT, Horizontal.RIGHT);
        private final Label global = label(0, 4, 158 - LIST_LEFT, Horizontal.RIGHT);
        private final Label rule = label(0, 4, 185 - LIST_LEFT, Horizontal.RIGHT);

        private TopologyRow(ReserveDraft entry) {
            super(LIST_RIGHT - LIST_LEFT, ROW_HEIGHT);
            int indent = Math.min(4, entry.depth) * 4;
            int textColor = style.getColor(PaletteColor.DEFAULT_TEXT_COLOR).toARGB();
            item(entry.key.wrapForDisplayOrFilter(), 11 - LIST_LEFT + indent, 1);
            name.layout(layout -> layout.left(31 - LIST_LEFT + indent));
            text(name, Component.literal(font.plainSubstrByWidth(entry.key.getDisplayName().getString(),
                    69 - indent)), entry.craftable ? textColor : style.getColor(PaletteColor.ERROR).toARGB());
            text(stock, Component.literal(compactAmount(entry.key, entry.storedAmount)), textColor);
            text(global, reserveText(entry.globalAmount, entry.globalMode),
                    entry.globalAmount == 0L ? textColor : AE2GuiPalette.accent(style, 0x245E91));
            text(rule, reserveText(entry.ruleAmount, entry.ruleMode),
                    entry.ruleAmount == 0L ? textColor : AE2GuiPalette.accent(style, 0x794D91));
        }
    }

    private void openEntry(ReserveDraft reserve) {
        switchToScreen(new ReserveEditorScreen<>(this, reserve,
                draft.data.target().equals(reserve.key) ? draft.data.variants().stream()
                        .map(variant -> new Variant(variant.key(), variant.storedAmount(), variant.craftable(), false))
                        .toList() : List.of()));
    }

    @Override
    protected void renderTooltip(GuiGraphics graphics, int x, int y) {
        var lines = entryList.tooltipTextsAt(x - leftPos, y - topPos);
        if (!lines.isEmpty()) {
            drawTooltip(graphics, x, y, lines);
            return;
        }
        super.renderTooltip(graphics, x, y);
    }

    private List<Component> entryTooltip(ReserveDraft reserve) {
        var lines = new ArrayList<Component>();
        lines.add(reserve.key.getDisplayName());
        lines.add(Component.translatable("ae2lt.tianshu.maintenance.tooltip.stock",
                compactAmount(reserve.key, reserve.storedAmount)).withStyle(ChatFormatting.GRAY));
        lines.add(Component.translatable("ae2lt.tianshu.reserve.global_value",
                formatReserve(reserve.globalAmount), modeLabel(reserve.globalMode))
                .withStyle(ChatFormatting.BLUE));
        lines.add(Component.translatable("ae2lt.tianshu.reserve.rule_value",
                formatReserve(reserve.ruleAmount), modeLabel(reserve.ruleMode))
                .withStyle(ChatFormatting.DARK_PURPLE));
        lines.add(Component.translatable("ae2lt.tianshu.maintenance.click_edit_reserve")
                .withStyle(ChatFormatting.DARK_GRAY));
        return lines;
    }

    private Component validationError() {
        Long parsedLower = parse(lower);
        Long parsedUpper = parse(upper);
        Long parsedPerJob = parse(perJob);
        if (parsedLower == null || parsedUpper == null || parsedPerJob == null) {
            return Component.translatable("ae2lt.tianshu.maintenance.error.number");
        }
        if (parsedUpper < parsedLower) {
            return Component.translatable("ae2lt.tianshu.maintenance.error.thresholds");
        }
        if (parsedPerJob <= 0L) {
            return Component.translatable("ae2lt.tianshu.maintenance.error.batch");
        }
        return null;
    }

    private void save() {
        if (validationError() != null) return;
        long parsedLower = parse(lower);
        long parsedUpper = parse(upper);
        long parsedPerJob = parse(perJob);
        var edits = draft.reserves.stream().map(entry -> new SaveMaintenanceRulePacket.ReserveEdit(
                entry.key, entry.globalAmount, entry.globalMode,
                entry.ruleAmount, entry.ruleMode)).toList();
        menu.sendMaintenanceSave(new SaveMaintenanceRulePacket(
                menu.containerId, menu.getTianshuSelectionRevision(), draft.data.target(),
                draft.data.ruleId(), false, parsedLower, parsedUpper, parsedPerJob,
                enabled.isOn(), edits));
        returnToParent();
    }

    private void delete() {
        if (draft.data.ruleId() == null) return;
        if (!deleteArmed) {
            deleteArmed = true;
            return;
        }
        menu.sendMaintenanceSave(new SaveMaintenanceRulePacket(
                menu.containerId, menu.getTianshuSelectionRevision(), draft.data.target(),
                draft.data.ruleId(), true, 0L, 1L, 1L, false, List.of()));
        returnToParent();
    }

    private void checkNow() {
        if (draft.data.ruleId() == null) return;
        menu.runMaintenanceAction(draft.data.ruleId(), false);
        returnToParent();
    }

    private void cancelJob() {
        if (draft.data.ruleId() == null) return;
        menu.runMaintenanceAction(draft.data.ruleId(), true);
        returnToParent();
    }

    private static Long parse(TextField field) {
        try {
            return Long.parseLong(field.getValue());
        } catch (NumberFormatException ignored) {
            return null;
        }
    }


    private static String compactAmount(AEKey key, long amount) {
        return key.formatAmount(Math.max(0L, amount), AmountFormat.SLOT);
    }

    private static String formatReserve(long amount) {
        return amount < 0L ? "∞" : Long.toString(amount);
    }

    private static Component modeLabel(ReservedStockMatchMode mode) {
        return Component.translatable(mode == ReservedStockMatchMode.EXACT
                ? "ae2lt.tianshu.reserve.exact" : "ae2lt.tianshu.reserve.ignore_nbt");
    }

    private static String statusKey(InventoryMaintenanceStatus status) {
        return "ae2lt.tianshu.maintenance.status." + status.name().toLowerCase(Locale.ROOT);
    }

    private int statusColor(InventoryMaintenanceStatus status) {
        return switch (InventoryMaintenanceBadge.from(status)) {
            case GREEN -> AE2GuiPalette.accent(style, 0x2B8E43);
            case YELLOW -> AE2GuiPalette.accent(style, 0x9B6A16);
            case RED -> style.getColor(PaletteColor.ERROR).toARGB();
            case GRAY -> style.getColor(PaletteColor.DEFAULT_TEXT_COLOR).toARGB();
        };
    }

    private static final class Draft {
        final MaintenanceEditorData data;
        final List<ReserveDraft> reserves = new ArrayList<>();

        Draft(MaintenanceEditorData data) {
            this.data = data;
            for (var entry : data.topology()) reserves.add(new ReserveDraft(entry));
        }
    }

    private static final class ReserveDraft {
        final AEKey key;
        final int depth;
        final boolean craftable;
        final long storedAmount;
        long globalAmount;
        ReservedStockMatchMode globalMode;
        long ruleAmount;
        ReservedStockMatchMode ruleMode;

        ReserveDraft(MaintenanceEditorData.TopologyEntry entry) {
            key = entry.key();
            depth = entry.depth();
            craftable = entry.craftable();
            storedAmount = entry.storedAmount();
            globalAmount = entry.globalReserve();
            globalMode = entry.globalMode();
            ruleAmount = entry.ruleReserve();
            ruleMode = entry.ruleMode();
        }
    }

    /** Second-level editor. Values are committed to the parent draft only when Done is pressed. */
    private static final class ReserveEditorScreen<M extends MEStorageMenu & TianshuMaintenanceMenu>
            extends TianshuMaintenanceSubScreen<M, TianshuMaintenanceRuleScreen<M>> {

        @Override
        protected PageAnchor getHelpTopic() {
            return TianshuMaintenanceTermScreen.terminalHelpTopic(menu,
                    draft.global ? "global-reserves" : "inventory-maintenance");
        }

        private final ReserveDraft reserve;
        private final List<Variant> variants;
        private final TextField amount;
        private TianshuReserveEditorDetails details;
        private final ReserveEditDraft draft;

        ReserveEditorScreen(
                TianshuMaintenanceRuleScreen<M> parent,
                ReserveDraft reserve,
                List<Variant> variants) {
            this(parent, reserve, variants, new ReserveEditDraft(reserve));
        }

        private ReserveEditorScreen(
                TianshuMaintenanceRuleScreen<M> parent,
                ReserveDraft reserve,
                List<Variant> variants,
                ReserveEditDraft state) {
            super(parent, state.selectedMode() == ReservedStockMatchMode.IGNORE_SECONDARY
                    ? "/screens/tianshu_reserve_edit_expanded.json"
                    : "/screens/tianshu_reserve_edit.json");
            this.reserve = reserve;
            this.variants = variants;
            this.draft = state;

            amount = textField("amount");
            amount.setTextValidator(value -> value.length() <= 19 && validDraft(value));
            amount.setText(Long.toString(draft.selectedAmount()));
            textButton("scope", () -> Component.translatable(draft.global
                    ? "ae2lt.tianshu.reserve.global" : "ae2lt.tianshu.reserve.rule"), this::toggleScope);
            textButton("mode", () -> TianshuMaintenanceRuleScreen.modeLabel(draft.selectedMode()), this::toggleMode);
            textButton("zero", Component.literal("0"), () -> amount.setText("0"));
            textButton("stack", Component.literal("64"), () -> amount.setText("64"));
            textButton("infinite", Component.literal("∞"), () -> amount.setText("-1"));
            var deleteButton = textButton("delete",
                    Component.translatable("ae2lt.tianshu.reserve.delete"), this::delete);
            textButton("cancel", Component.translatable("gui.cancel"), this::returnToParent);
            var saveButton = textButton("save", Component.translatable("gui.done"), this::save);
            backButton(this::returnToParent);
            deleteButton.setActive(draft.selectedAmount() != 0L);
            saveButton.setActive(parsedAmount() != Long.MIN_VALUE);
            amount.registerValueListener(ignored -> saveButton.setActive(parsedAmount() != Long.MIN_VALUE));
        }

        @Override
        public void renderSlot(GuiGraphics graphics, Slot slot) {
            // The reserve editor also uses only manually rendered item previews.
        }

        @Override
        protected boolean isHovering(Slot slot, double mouseX, double mouseY) {
            return false;
        }

        @Override
        public void init() {
            super.init();
            if (details == null) {
                details = new TianshuReserveEditorDetails(imageWidth, font, style, reserve.key,
                        draft.selectedMode() == ReservedStockMatchMode.IGNORE_SECONDARY,
                        variants, widgetBounds("scrollbar"),
                        () -> Component.translatable("ae2lt.tianshu.reserve.current_stock",
                                compactAmount(reserve.key, reserve.storedAmount)), this::isHandlingRightClick);
            }
            setForeground(details);
        }

        private static boolean validDraft(String value) {
            if (value.isEmpty() || value.equals("-1")) return true;
            try {
                return Long.parseLong(value) >= 0L;
            } catch (NumberFormatException ignored) {
                return false;
            }
        }

        private long parsedAmount() {
            try {
                long value = Long.parseLong(amount.getValue());
                return value >= -1L ? value : Long.MIN_VALUE;
            } catch (NumberFormatException ignored) {
                return Long.MIN_VALUE;
            }
        }

        private boolean storeVisibleDraft() {
            long parsed = parsedAmount();
            if (parsed == Long.MIN_VALUE) return false;
            if (draft.global) draft.globalAmount = parsed;
            else draft.ruleAmount = parsed;
            return true;
        }

        private void toggleScope() {
            if (!storeVisibleDraft()) return;
            draft.global = !draft.global;
            reopen();
        }

        private void toggleMode() {
            if (!storeVisibleDraft()) return;
            if (draft.global) {
                draft.globalMode = draft.globalMode == ReservedStockMatchMode.EXACT
                        ? ReservedStockMatchMode.IGNORE_SECONDARY : ReservedStockMatchMode.EXACT;
            } else {
                draft.ruleMode = draft.ruleMode == ReservedStockMatchMode.EXACT
                        ? ReservedStockMatchMode.IGNORE_SECONDARY : ReservedStockMatchMode.EXACT;
            }
            reopen();
        }

        private void reopen() {
            var next = new ReserveEditorScreen<>(getParent(), reserve, variants, draft);
            releaseMountedUi();
            switchToScreen(next);
        }

        private void save() {
            if (!storeVisibleDraft()) return;
            commit();
        }

        private void delete() {
            if (draft.global) draft.globalAmount = 0L;
            else draft.ruleAmount = 0L;
            commit();
        }

        private void commit() {
            reserve.globalAmount = draft.globalAmount;
            reserve.globalMode = draft.globalMode;
            reserve.ruleAmount = draft.ruleAmount;
            reserve.ruleMode = draft.ruleMode;
            returnToParent();
        }


        /** One edit transaction, retained across scope and layout changes until commit. */
        private static final class ReserveEditDraft {
            boolean global = true;
            long globalAmount;
            ReservedStockMatchMode globalMode;
            long ruleAmount;
            ReservedStockMatchMode ruleMode;

            ReserveEditDraft(ReserveDraft reserve) {
                globalAmount = reserve.globalAmount;
                globalMode = reserve.globalMode;
                ruleAmount = reserve.ruleAmount;
                ruleMode = reserve.ruleMode;
            }

            ReservedStockMatchMode selectedMode() {
                return global ? globalMode : ruleMode;
            }

            long selectedAmount() {
                return global ? globalAmount : ruleAmount;
            }
        }
    }
}
