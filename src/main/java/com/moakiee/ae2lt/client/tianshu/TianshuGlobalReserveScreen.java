package com.moakiee.ae2lt.client.tianshu;

import com.moakiee.ae2lt.client.ldlib.LdlibScreens;
import com.moakiee.ae2lt.client.tianshu.TianshuReserveEditorDetails.Variant;
import com.lowdragmc.lowdraglib2.gui.ui.UIElement;
import com.lowdragmc.lowdraglib2.gui.ui.data.Horizontal;
import com.lowdragmc.lowdraglib2.gui.ui.elements.Label;
import appeng.api.stacks.AEKey;
import appeng.api.stacks.AmountFormat;
import appeng.api.stacks.GenericStack;
import appeng.core.localization.GuiText;
import com.moakiee.ae2lt.client.gui.AE2GuiPalette;
import com.moakiee.ae2lt.logic.tianshu.maintenance.InventoryMaintenanceBadge;
import com.moakiee.ae2lt.logic.tianshu.maintenance.InventoryMaintenanceStatus;
import com.moakiee.ae2lt.logic.tianshu.maintenance.ReservedStockMatchMode;
import com.moakiee.ae2lt.menu.Ae2ltSlotSemantics;
import com.moakiee.ae2lt.menu.TianshuMaintenanceMenu;
import appeng.menu.me.common.MEStorageMenu;
import appeng.client.gui.style.PaletteColor;
import com.moakiee.ae2lt.network.tianshu.MaintenanceSummarySyncPacket;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import guideme.PageAnchor;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.Rect2i;
import net.minecraft.network.chat.Component;
import com.lowdragmc.lowdraglib2.gui.ui.elements.TextField;

/** Inventory-maintenance and Tianshu-wide reserved-stock overview. */
public final class TianshuGlobalReserveScreen<M extends MEStorageMenu & TianshuMaintenanceMenu>
        extends TianshuMaintenanceSubScreen<M, TianshuMaintenanceTermScreen<M>> {
    private Label valueColumn;
    private Label emptyMessage;
    private Label addHint;
    private Label overflowMessage;
    private TianshuMaintenanceList<OverviewEntry> entryList;

    @Override
    protected PageAnchor getHelpTopic() {
        return TianshuMaintenanceTermScreen.terminalHelpTopic(menu,
                view == View.RESERVES ? "global-reserves" : "inventory-maintenance");
    }

    private static final int LIST_LEFT = 9;
    private static final int LIST_RIGHT = 187;
    private static final int CONTENT_TEXT_LEFT = 37;
    private static final int STOCK_COLUMN_RIGHT = 143;
    private static final int VALUE_COLUMN_RIGHT = 184;
    private static final int FIRST_ROW = 64;
    private static final int ROW_HEIGHT = 20;
    private static final int VISIBLE_ROWS = 6;
    private static final int EMPTY_TEXT_Y = 121;

    private final TextField search;
    private final TextField reserveAmount;
    private final FormButton addReserveButton;
    private final boolean restoreMaintainableView;
    private View view = View.RULES;
    private Integer requestedRuleEditorRevision;
    private long displayedSummaryRevision;

    public TianshuGlobalReserveScreen(TianshuMaintenanceTermScreen<M> parent) {
        super(parent, "/screens/tianshu_inventory_overview.json");
        restoreMaintainableView = menu.isMaintainableView();
        if (restoreMaintainableView) menu.setMaintainableView(false);

        search = textField("search");
        search.textFieldStyle(style -> style.placeholder(GuiText.SearchPlaceholder.text()));
        search.setTextResponder(ignored -> {
            if (entryList != null) {
                entryList.scrollToStart();
                refreshEntries();
            }
        });
        textButton("rules", () -> tabLabel(View.RULES), () -> selectView(View.RULES));
        textButton("reserves", () -> tabLabel(View.RESERVES), () -> selectView(View.RESERVES));
        reserveAmount = textField("reserveAmount");
        reserveAmount.setTextValidator(value -> value.length() <= 19 && validAddAmountDraft(value));
        reserveAmount.textFieldStyle(style -> style.placeholder(Component.translatable(
                "ae2lt.tianshu.reserve.add_amount")));
        reserveAmount.setText("1");
        addReserveButton = textButton("addReserve",
                Component.translatable("ae2lt.tianshu.reserve.add"), this::addMarkedReserve);
        backButton(this::returnToParent);
    }

    @Override
    public void init() {
        // Slot positions belong to the shared menu. Defer hiding until switchToScreen has saved
        // the terminal's positions so returning can restore them.
        hideSlots();
        super.init();
        var bounds = new Rect2i(LIST_LEFT, FIRST_ROW, LIST_RIGHT - LIST_LEFT, ROW_HEIGHT * VISIBLE_ROWS);
        if (entryList == null) {
            entryList = new TianshuMaintenanceList<>(bounds, ROW_HEIGHT, widgetBounds("scrollbar"),
                    OverviewRow::new, this::openEntry, this::entryTooltip, this::isHandlingRightClick);
        }
        initForeground();
        refreshEntries();
        updateAddControls();
    }

    private void initForeground() {
        int textColor = style.getColor(PaletteColor.DEFAULT_TEXT_COLOR).toARGB();
        var root = new UIElement();
        root.addChild(entryList);
        LdlibScreens.addLabel(root, Component.translatable("ae2lt.tianshu.maintenance.overview_title"),
                textColor, 10, 9, 158);
        LdlibScreens.addLabel(root, Component.translatable("ae2lt.tianshu.maintenance.column.item"),
                textColor, CONTENT_TEXT_LEFT, 53, 72);
        var stock = LdlibScreens.addLabel(root, Component.translatable("ae2lt.tianshu.maintenance.column.stock"),
                textColor, 0, 53, STOCK_COLUMN_RIGHT);
        stock.textStyle(style -> style.textAlignHorizontal(Horizontal.RIGHT));
        valueColumn = LdlibScreens.addLabel(root, Component.translatable(view == View.RULES
                ? "ae2lt.tianshu.maintenance.column.target" : "ae2lt.tianshu.maintenance.column.reserve"),
                textColor, 0, 53, VALUE_COLUMN_RIGHT);
        valueColumn.textStyle(style -> style.textAlignHorizontal(Horizontal.RIGHT));
        var divider = new UIElement().setAllowHitTest(false).style(style ->
                style.background(LdlibScreens.solid(() -> 0x335D646D)));
        root.addChild(LdlibScreens.at(divider, LIST_LEFT + 1, FIRST_ROW - 1, LIST_RIGHT - LIST_LEFT - 2, 1));
        emptyMessage = LdlibScreens.addLabel(root, Component.empty(), textColor,
                LIST_LEFT, EMPTY_TEXT_Y, LIST_RIGHT - LIST_LEFT);
        emptyMessage.textStyle(style -> style.textAlignHorizontal(Horizontal.CENTER).textShadow(true));
        addHint = LdlibScreens.addLabel(root, Component.translatable("ae2lt.tianshu.reserve.add_hint"),
                textColor, 10, 190, 188);
        overflowMessage = LdlibScreens.addLabel(root,
                Component.translatable("ae2lt.tianshu.maintenance.summary_too_large"), style.getColor(PaletteColor.ERROR).toARGB(), 10, 232, 187);
        setForeground(root);
    }

    @Override
    protected void onReturnToParent() {
        if (restoreMaintainableView) menu.setMaintainableView(true);
        super.onReturnToParent();
    }

    void hideSlots() {
        for (var slot : menu.slots) {
            var semantic = menu.getSlotSemantic(slot);
            if (semantic != null && semantic != Ae2ltSlotSemantics.TIANSHU_GLOBAL_RESERVE_MARK) setSlotsHidden(semantic, true);
        }
    }

    private void selectView(View selected) {
        if (view == selected) return;
        view = selected;
        valueColumn.setText(Component.translatable(view == View.RULES
                ? "ae2lt.tianshu.maintenance.column.target" : "ae2lt.tianshu.maintenance.column.reserve"));
        entryList.scrollToStart();
        refreshEntries();
        updateAddControls();
    }

    private Component tabLabel(View tab) {
        return Component.translatable(tab.translationKey)
                .withStyle(tab == view ? ChatFormatting.AQUA : ChatFormatting.WHITE);
    }

    @Override
    protected void updateBeforeRender() {
        super.updateBeforeRender();
        if (requestedRuleEditorRevision != null
                && menu.getMaintenanceEditorRevision() != requestedRuleEditorRevision
                && menu.getMaintenanceEditorData() != null) {
            requestedRuleEditorRevision = null;
            switchToScreen(new TianshuMaintenanceRuleScreen<>(
                    this, menu.getMaintenanceEditorData()));
            return;
        }
        // The terminal repository has no maintenance-page change event; search must keep following it.
        if (displayedSummaryRevision != menu.getMaintenanceSummaryRevision()
                || view == View.RESERVES && !search.getValue().isBlank()) {
            refreshEntries();
        }
        updateAddControls();
        boolean available = menu.isMaintenanceAvailable();
        boolean empty = entryList.isEmpty();
        emptyMessage.setVisible(!available || empty);
        if (!available) {
            emptyMessage.setText(Component.translatable("ae2lt.tianshu.maintenance.unavailable"));
            emptyMessage.getTextStyle().textColor(style.getColor(PaletteColor.ERROR).toARGB());
        } else if (empty) {
            emptyMessage.setText(Component.translatable(view == View.RULES
                    ? "ae2lt.tianshu.maintenance.empty"
                    : search.getValue().isBlank() ? "ae2lt.tianshu.reserve.empty" : "ae2lt.tianshu.reserve.no_match"));
            emptyMessage.getTextStyle().textColor(style.getColor(PaletteColor.DEFAULT_TEXT_COLOR).toARGB());
        }
        addHint.setVisible(view == View.RESERVES && available);
        overflowMessage.setVisible(menu.isMaintenanceSummaryOverflow());
    }

    private void refreshEntries() {
        entryList.setEntries(entries());
        displayedSummaryRevision = menu.getMaintenanceSummaryRevision();
    }

    private void updateAddControls() {
        boolean visible = view == View.RESERVES;
        reserveAmount.setVisible(visible);
        addReserveButton.setVisible(visible);
        var markSlot = menu.getGlobalReserveMarkSlot();
        markSlot.setActive(visible);
        setSlotsHidden(Ae2ltSlotSemantics.TIANSHU_GLOBAL_RESERVE_MARK, !visible);
        addReserveButton.setActive(visible
                && menu.isMaintenanceAvailable()
                && markedReserveKey() != null
                && parsedAddAmount() != Long.MIN_VALUE);
    }

    private static boolean validAddAmountDraft(String value) {
        if (value.isEmpty() || value.equals("-1")) return true;
        try {
            return Long.parseLong(value) > 0L;
        } catch (NumberFormatException ignored) {
            return false;
        }
    }

    private long parsedAddAmount() {
        try {
            long value = Long.parseLong(reserveAmount.getValue());
            return value == -1L || value > 0L ? value : Long.MIN_VALUE;
        } catch (NumberFormatException ignored) {
            return Long.MIN_VALUE;
        }
    }

    private AEKey markedReserveKey() {
        var marked = GenericStack.fromItemStack(menu.getGlobalReserveMarkSlot().getItem());
        return marked != null ? marked.what() : null;
    }

    private void addMarkedReserve() {
        var key = markedReserveKey();
        long value = parsedAddAmount();
        if (key == null || value == Long.MIN_VALUE || !menu.isMaintenanceAvailable()) return;
        menu.sendGlobalReserve(key, value, ReservedStockMatchMode.EXACT);
        menu.getGlobalReserveMarkSlot().setFilterTo(
                net.minecraft.world.item.ItemStack.EMPTY);
        reserveAmount.setText("1");
    }

    private List<OverviewEntry> entries() {
        String needle = search.getValue().strip().toLowerCase(Locale.ROOT);
        var summaries = menu.getMaintenanceSummary();
        var merged = new LinkedHashMap<AEKey, MaintenanceSummarySyncPacket.Entry>();

        if (view == View.RULES) {
            summaries.values().stream()
                    .filter(MaintenanceSummarySyncPacket.Entry::ruleConfigured)
                    .forEach(entry -> merged.put(entry.key(), entry));
        } else {
            summaries.values().stream()
                    .filter(entry -> entry.globalReserveConfigured() || !needle.isEmpty())
                    .forEach(entry -> merged.put(entry.key(), entry));

            // Searching the reserve view doubles as the explicit "add" flow. Reuse AE2's
            // synchronized terminal repository so no second imitation inventory list is built.
            if (!needle.isEmpty()) {
                for (var networkEntry : getParent().getNetworkEntriesForMaintenance()) {
                    var key = networkEntry.getWhat();
                    if (key == null || merged.containsKey(key)) continue;
                    merged.put(key, new MaintenanceSummarySyncPacket.Entry(
                            key, false, InventoryMaintenanceStatus.IDLE,
                            Math.max(0L, networkEntry.getStoredAmount()),
                            0L, 0L, 0L, 0L, ReservedStockMatchMode.EXACT,
                            false, networkEntry.isCraftable(), false));
                }
            }
        }

        var result = new ArrayList<OverviewEntry>();
        for (var entry : merged.values()) {
            String displayName = entry.key().getDisplayName().getString();
            if (!needle.isEmpty()
                    && !displayName.toLowerCase(Locale.ROOT).contains(needle)
                    && !entry.key().getId().toString().toLowerCase(Locale.ROOT).contains(needle)) {
                continue;
            }
            result.add(new OverviewEntry(entry, displayName, view));
        }
        result.sort(Comparator.comparing(OverviewEntry::displayName, String.CASE_INSENSITIVE_ORDER)
                .thenComparing(entry -> entry.summary().key().getId().toString()));
        return result;
    }

    private final class OverviewRow extends TianshuMaintenanceList.Row {
        private final Label name = label(CONTENT_TEXT_LEFT - LIST_LEFT, 6, 71, Horizontal.LEFT);
        private final Label stock = label(0, 6, STOCK_COLUMN_RIGHT - LIST_LEFT, Horizontal.RIGHT);
        private final Label value = label(0, 6, VALUE_COLUMN_RIGHT - LIST_LEFT, Horizontal.RIGHT);
        private OverviewRow(OverviewEntry entry) {
            super(LIST_RIGHT - LIST_LEFT, ROW_HEIGHT);
            var summary = entry.summary();
            int textColor = style.getColor(PaletteColor.DEFAULT_TEXT_COLOR).toARGB();
            int color = badgeColor(summary);
            add(new UIElement().style(style -> style.background(LdlibScreens.solid(() -> color))),
                    12 - LIST_LEFT, 8, 4, 4);
            item(summary.key().wrapForDisplayOrFilter(), 18 - LIST_LEFT, 2);
            text(name, Component.literal(font.plainSubstrByWidth(entry.displayName(), 70)),
                    summary.ruleConfigured() && !summary.craftable() ? style.getColor(PaletteColor.ERROR).toARGB() : textColor);
            text(stock, Component.literal(compactAmount(summary.key(), summary.storedAmount())), textColor);
            String amount = entry.view() == View.RULES ? compactAmount(summary.key(), summary.upperThreshold())
                    : formatReserve(summary.globalReserve());
            text(value, Component.literal(amount),
                    entry.view() == View.RESERVES && summary.globalReserve() != 0L
                            ? AE2GuiPalette.accent(style, 0x245E91) : textColor);
        }
    }

    private void openEntry(OverviewEntry entry) {
        var summary = entry.summary();
        if (view == View.RULES) {
            requestRuleEditor(summary.key());
        } else {
            switchToScreen(new GlobalReserveEditScreen<>(this, summary, variantsFor(summary.key())));
        }
    }

    private void requestRuleEditor(AEKey key) {
        if (key == null || requestedRuleEditorRevision != null) return;
        requestedRuleEditorRevision = menu.getMaintenanceEditorRevision();
        menu.requestMaintenanceEditor(key);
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

    private List<Component> entryTooltip(OverviewEntry entry) {
        var summary = entry.summary();
        var lines = new ArrayList<Component>();
        lines.add(summary.key().getDisplayName());
        lines.add(Component.translatable("ae2lt.tianshu.maintenance.tooltip.stock",
                compactAmount(summary.key(), summary.storedAmount())).withStyle(ChatFormatting.GRAY));
        if (summary.ruleConfigured()) {
            lines.add(Component.translatable("ae2lt.tianshu.maintenance.tooltip.thresholds",
                    summary.lowerThreshold(), summary.upperThreshold())
                    .withStyle(ChatFormatting.GRAY));
            lines.add(Component.translatable("ae2lt.tianshu.maintenance.tooltip.batch",
                    summary.amountPerJob()).withStyle(ChatFormatting.GRAY));
            lines.add(Component.translatable("ae2lt.tianshu.maintenance.status."
                    + summary.status().name().toLowerCase(Locale.ROOT))
                    .withStyle(statusFormatting(summary.status())));
        }
        if (summary.globalReserve() != 0L) {
            lines.add(Component.translatable("ae2lt.tianshu.maintenance.tooltip.reserve",
                    formatReserve(summary.globalReserve()),
                    Component.translatable(summary.globalMode() == ReservedStockMatchMode.EXACT
                            ? "ae2lt.tianshu.reserve.exact"
                            : "ae2lt.tianshu.reserve.ignore_nbt"))
                    .withStyle(ChatFormatting.DARK_AQUA));
        }
        lines.add(Component.translatable(entry.view() == View.RULES
                ? "ae2lt.tianshu.maintenance.click_edit_rule"
                : "ae2lt.tianshu.maintenance.click_edit_reserve")
                .withStyle(ChatFormatting.DARK_GRAY));
        return lines;
    }

    private static int badgeColor(MaintenanceSummarySyncPacket.Entry entry) {
        if (!entry.ruleConfigured()) return entry.globalReserve() == 0L ? 0xFF8A9199 : 0xFF3E7FB5;
        return switch (InventoryMaintenanceBadge.from(entry.status())) {
            case GREEN -> 0xFF3E9B4F;
            case YELLOW -> 0xFFD09A2B;
            case RED -> 0xFFC84646;
            case GRAY -> 0xFF8A9199;
        };
    }

    private static ChatFormatting statusFormatting(InventoryMaintenanceStatus status) {
        return switch (InventoryMaintenanceBadge.from(status)) {
            case GREEN -> ChatFormatting.GREEN;
            case YELLOW -> ChatFormatting.GOLD;
            case RED -> ChatFormatting.RED;
            case GRAY -> ChatFormatting.GRAY;
        };
    }

    private static String compactAmount(AEKey key, long amount) {
        return key.formatAmount(Math.max(0L, amount), AmountFormat.SLOT);
    }

    private static String formatReserve(long amount) {
        return amount < 0L ? "∞" : Long.toString(amount);
    }

    private List<Variant> variantsFor(AEKey selected) {
        var identity = selected.dropSecondary();
        var variants = new LinkedHashMap<AEKey, Variant>();
        for (var networkEntry : getParent().getNetworkEntriesForMaintenance()) {
            var candidate = networkEntry.getWhat();
            if (candidate == null || !identity.equals(candidate.dropSecondary())) continue;
            var summary = menu.getMaintenanceSummaryEntry(candidate);
            boolean exactReserve = summary != null && summary.globalReserveConfigured()
                    && summary.globalMode() == ReservedStockMatchMode.EXACT;
            var variant = new Variant(candidate,
                    Math.max(0L, networkEntry.getStoredAmount()), networkEntry.isCraftable(), exactReserve);
            variants.merge(candidate, variant, (left, right) -> new Variant(
                    candidate, Math.max(left.storedAmount(), right.storedAmount()),
                    left.craftable() || right.craftable(),
                    left.exactReserveConfigured() || right.exactReserveConfigured()));
        }
        var selectedSummary = menu.getMaintenanceSummaryEntry(selected);
        variants.putIfAbsent(selected, new Variant(selected,
                selectedSummary != null ? selectedSummary.storedAmount() : 0L,
                selectedSummary != null && selectedSummary.craftable(),
                selectedSummary != null && selectedSummary.globalReserveConfigured()
                        && selectedSummary.globalMode() == ReservedStockMatchMode.EXACT));
        return variants.values().stream()
                .sorted(Comparator.comparing(
                                (Variant variant) -> variant.key().getDisplayName().getString(),
                                String.CASE_INSENSITIVE_ORDER)
                        .thenComparing(variant -> variant.key().getId().toString()))
                .toList();
    }

    private enum View {
        RULES("ae2lt.tianshu.maintenance.rules_tab"),
        RESERVES("ae2lt.tianshu.maintenance.reserves_tab");

        private final String translationKey;

        View(String translationKey) {
            this.translationKey = translationKey;
        }
    }

    // The view distinguishes otherwise equal row snapshots so changing tabs rebuilds their columns.
    private record OverviewEntry(MaintenanceSummarySyncPacket.Entry summary, String displayName, View view) {
    }

    private static final class GlobalReserveEditScreen<M extends MEStorageMenu & TianshuMaintenanceMenu>
            extends TianshuMaintenanceSubScreen<M, TianshuGlobalReserveScreen<M>> {

        @Override
        protected PageAnchor getHelpTopic() {
            return TianshuMaintenanceTermScreen.terminalHelpTopic(menu, "global-reserves");
        }

        private final MaintenanceSummarySyncPacket.Entry entry;
        private final List<Variant> variants;
        private final TextField amount;
        private TianshuReserveEditorDetails details;
        private final ReservedStockMatchMode mode;

        GlobalReserveEditScreen(
                TianshuGlobalReserveScreen<M> parent,
                MaintenanceSummarySyncPacket.Entry entry,
                List<Variant> variants) {
            this(parent, entry, variants,
                    entry.globalReserve(), entry.globalMode());
        }

        private GlobalReserveEditScreen(
                TianshuGlobalReserveScreen<M> parent,
                MaintenanceSummarySyncPacket.Entry entry,
                List<Variant> variants,
                long initialAmount, ReservedStockMatchMode mode) {
            super(parent, mode == ReservedStockMatchMode.IGNORE_SECONDARY
                    ? "/screens/tianshu_reserve_edit_expanded.json"
                    : "/screens/tianshu_reserve_edit.json");
            this.entry = entry;
            this.variants = variants;
            this.mode = mode;

            amount = textField("amount");
            amount.setTextValidator(value -> value.length() <= 19 && validDraft(value));
            amount.setText(Long.toString(initialAmount));
            var scopeButton = textButton("scope",
                    Component.translatable("ae2lt.tianshu.reserve.global"), () -> { });
            scopeButton.setActive(false);
            textButton("mode", Component.translatable(mode == ReservedStockMatchMode.EXACT
                    ? "ae2lt.tianshu.reserve.exact" : "ae2lt.tianshu.reserve.ignore_nbt"), this::toggleMode);
            textButton("zero", Component.literal("0"), () -> amount.setText("0"));
            textButton("stack", Component.literal("64"), () -> amount.setText("64"));
            textButton("infinite", Component.literal("∞"), () -> amount.setText("-1"));
            var deleteButton = textButton("delete",
                    Component.translatable("ae2lt.tianshu.reserve.delete"), this::delete);
            var saveButton = textButton("save", Component.translatable("gui.done"), this::save);
            textButton("cancel", Component.translatable("gui.cancel"), this::returnToParent);
            backButton(this::returnToParent);
            deleteButton.setActive(entry.globalReserveConfigured());
            saveButton.setActive(parsedAmount() != Long.MIN_VALUE);
            amount.registerValueListener(ignored -> saveButton.setActive(parsedAmount() != Long.MIN_VALUE));
        }

        @Override
        public void init() {
            super.init();
            if (details == null) {
                details = new TianshuReserveEditorDetails(imageWidth, font, style, entry.key(),
                        mode == ReservedStockMatchMode.IGNORE_SECONDARY,
                        variants, widgetBounds("scrollbar"), this::stockText, this::isHandlingRightClick);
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

        private void toggleMode() {
            long parsed = parsedAmount();
            if (parsed == Long.MIN_VALUE) return;
            var nextMode = mode == ReservedStockMatchMode.EXACT
                    ? ReservedStockMatchMode.IGNORE_SECONDARY : ReservedStockMatchMode.EXACT;
            var next = new GlobalReserveEditScreen<>(
                    getParent(), entry, variants, parsed, nextMode);
            releaseMountedUi();
            switchToScreen(next);
        }

        private void save() {
            long parsed = parsedAmount();
            if (parsed == Long.MIN_VALUE) return;
            menu.sendGlobalReserve(entry.key(), parsed, mode);
            returnToParent();
        }

        private void delete() {
            menu.sendGlobalReserve(entry.key(), 0L, entry.globalMode());
            returnToParent();
        }

        private long visibleStock() {
            if (mode == ReservedStockMatchMode.EXACT) return entry.storedAmount();
            long total = 0L;
            for (var variant : variants) {
                if (variant.exactReserveConfigured()) continue;
                if (Long.MAX_VALUE - total < variant.storedAmount()) return Long.MAX_VALUE;
                total += variant.storedAmount();
            }
            return total;
        }

        private Component stockText() {
            long stock = visibleStock();
            long configured = parsedAmount();
            long protectedAmount = configured == Long.MIN_VALUE || configured == 0L ? 0L
                    : configured < 0L ? stock : Math.min(stock, configured);
            var text = Component.translatable("ae2lt.tianshu.reserve.current_protected",
                    compactAmount(entry.key(), stock), compactAmount(entry.key(), protectedAmount));
            return Component.literal(font.plainSubstrByWidth(text.getString(), 187));
        }


    }
}
