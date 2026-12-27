package com.moakiee.ae2lt.client.tianshu;

import appeng.api.stacks.AEFluidKey;
import appeng.api.stacks.AEItemKey;
import appeng.api.stacks.AEKey;
import appeng.client.gui.widgets.AECheckbox;
import appeng.client.gui.widgets.AETextField;
import appeng.items.tools.powered.WirelessTerminalItem;
import com.moakiee.ae2lt.client.gui.GuiSprite;
import com.moakiee.ae2lt.client.widgets.Ae2ScrollbarWidget;
import com.moakiee.ae2lt.item.ImportFilter;
import com.moakiee.ae2lt.item.OverloadedFilterComponentItem.Rules;
import com.moakiee.ae2lt.logic.tianshu.terminal.ExperienceBalance;
import com.moakiee.ae2lt.logic.tianshu.terminal.PersonalSupply;
import com.moakiee.ae2lt.logic.tianshu.terminal.SupplyFluids;
import com.moakiee.ae2lt.menu.TianshuCraftingTermMenu;
import com.moakiee.ae2lt.menu.TianshuWirelessCraftingTermMenu;
import com.moakiee.ae2lt.registry.LiquidExperience;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.renderer.Rect2i;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.TagParser;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.material.Fluids;

public final class SupplyPanel extends SmartFilterSamplePanel {
    private static final int PULL = 1, PUT = 2, CRAFT = 4, ENABLED = 16, FUZZY = 32, EACH = 64, CONTENTS = 128;
    private static final int CURSOR = -1, NETWORK = -2, JEI = -3;
    private static final int LIST_TOP = 50, ROW_HEIGHT = 19, VISIBLE_ROWS = 5;
    private static final int FOOTER = 219;

    private record Draft(String low, String goal, String high, int flags) {}
    private record Pending(String op, int version, int size) {}

    private final TianshuCraftingTermMenu menu;
    private final SupplySlots slots = new SupplySlots();
    private final List<PanelButton> slotButtons = new ArrayList<>();
    private CompoundTag data = new CompoundTag();
    private ListTag rows = new ListTag();
    private String previous;
    private int index, offset, flags;
    private boolean xp, creating, loaded;
    private Draft itemDraft, xpDraft;
    private Pending pending;
    private int waitTicks;
    private boolean rejected;

    private int source = CURSOR;
    private AEFluidKey contents;
    private boolean useContents, picking, invalidFilter;
    private AETextField low, goal, high;
    private AECheckbox pull, put, craft, fuzzy;
    private PanelButton master, regular, configured, experience, save, add, once, toggle, drop, up, down, fluidMode, cancel;
    private Ae2ScrollbarWidget scrollbar;

    public SupplyPanel(TianshuCraftingTermMenu menu, AEKey key) {
        super(menu, "supply", 304, 240);
        this.menu = menu;
        creating = key != null;
        if (creating) stage(NETWORK, key);
        menu.supplyPage(page());
    }

    public SupplyPanel(TianshuCraftingTermMenu menu) { this(menu, null); }

    @Override public Component getTitle() { return creating ? text("supply.newRule") : super.getTitle(); }

    @Override protected int titleMaxWidth(int titleX) { return (creating ? 222 : 84) - titleX; }

    private int page() { return creating ? PersonalSupply.NEW_RULE_PAGE : xp ? PersonalSupply.XP_PAGE : index; }
    private boolean listing() { return !xp && !creating; }
    private CompoundTag rule() { return data.getCompoundOrEmpty("rule"); }
    private boolean ready() { return data.contains("index") && data.getIntOr("index", 0) == page() && !menu.supplyState.isEmpty(); }
    private boolean online() { return ready() && data.getBooleanOr("online", false); }
    private boolean selected() { return listing() && ready() && data.contains("rule"); }
    private boolean editable() { return pending == null && (creating || selected() && loaded); }
    private boolean active() { return data.getBooleanOr("active", false); }
    private boolean has(int bit) { return (flags & bit) != 0; }
    private AEKey marker() { return useContents ? contents : sample; }
    private boolean fluid() { return sample != null ? marker() instanceof AEFluidKey : selected() && data.getBooleanOr("fluid", false); }
    private boolean filter() { return sample != null ? isFilter(sample) : selected() && data.getBooleanOr("filter", false); }
    private boolean canOrder() { return has(PULL) && !has(FUZZY) && !fluid() && !filter(); }

    private static boolean isFilter(AEKey key) {
        return key instanceof AEItemKey item && item.getItem() instanceof ImportFilter;
    }

    private static AEKey basicKey(Identifier id, boolean fluid) {
        if (id == null) return null;
        if (fluid) {
            var value = BuiltInRegistries.FLUID.getValue(id);
            return value == Fluids.EMPTY ? null : AEFluidKey.of(value);
        }
        var item = BuiltInRegistries.ITEM.getValue(id);
        return item == Items.AIR ? null : AEItemKey.of(item);
    }

    private static AEKey icon(CompoundTag row) {
        return basicKey(Identifier.tryParse(row.getStringOr("name", "")), row.getBooleanOr("fluid", false));
    }

    @Override public Rect2i target() { return new Rect2i(x + (creating ? 8 : 134), y + (creating ? 31 : 48), 18, 18); }

    @Override public boolean acceptsMark(ItemStack stack) {
        if (!editable() || stack.isEmpty()) return false;
        var key = sampleKey(stack);
        return key instanceof AEFluidKey || key instanceof AEItemKey item
                && !isFilter(item) && !(item.getItem() instanceof WirelessTerminalItem);
    }

    @Override protected void setSample(AEKey key) {
        if (editable()) stage(JEI, key == null ? null : basicKey(key.getId(), key instanceof AEFluidKey));
    }

    private void stage(int slot, AEKey key) {
        boolean wasFluid = fluid();
        picking = useContents = invalidFilter = rejected = false;
        source = key == null ? CURSOR : slot;
        sample = key;
        contents = null;
        if (key instanceof AEItemKey item) {
            if (isFilter(key)) {
                var rules = ImportFilter.read(item.toStack(), menu.getPlayer().registryAccess());
                invalidFilter = rules == Rules.ALL || rules == Rules.INVALID;
            } else if (slot >= CURSOR) contents = SupplyFluids.sample(item.toStack());
        }
        if (low != null && !xp) markerChanged(wasFluid);
    }

    private void markerChanged(boolean wasFluid) {
        if (creating && loaded && wasFluid != fluid() && number(low) == (wasFluid ? 1000 : 32)
                && number(goal) == (wasFluid ? 1000 : 64) && number(high) == number(goal)) {
            low.setValue(fluid() ? "1000" : "32");
            goal.setValue(fluid() ? "1000" : "64");
            high.setValue(goal.getValue());
        }
        updateControls();
    }

    private boolean sourceUnchanged() {
        if (sample == null || source < CURSOR) return true;
        var stack = source == CURSOR ? menu.getCarried() : menu.getPlayer().getInventory().getItem(source);
        return sample instanceof AEItemKey item && item.matches(stack);
    }

    private static int number(AETextField box) {
        try { return Integer.parseInt(box.getValue()); }
        catch (NumberFormatException ignored) { return -1; }
    }

    private int limit() { return xp ? ExperienceBalance.MAX_LEVEL : fluid() || filter() ? 1_000_000_000 : 65536; }

    private boolean validRange() {
        int min = number(low), target = number(goal), max = number(high);
        return min >= 0 && target >= 0 && max >= 0 && Math.max(target, Math.max(min, max)) <= limit()
                && (!has(PULL) || min <= target) && (!has(PUT) || (xp ? target < max : target <= max));
    }

    private boolean dirtyXp() {
        return flags != data.getIntOr("flags", 0) || number(low) != data.getIntOr("low", 0)
                || number(goal) != data.getIntOr("target", 0) || number(high) != data.getIntOr("high", 0);
    }

    private Component problem() {
        if (!ready()) return waitingMessage();
        if (pending != null) return text("syncRules");
        if (creating && rows.size() >= PersonalSupply.MAX_RULES) return text("supply.maxRules");
        if (source == NETWORK && !online()) return text("sampleOffline");
        if (invalidFilter) return text("supply.invalidFilter");
        if (sample instanceof AEItemKey item && item.getItem() instanceof WirelessTerminalItem) return text("supply.terminal");
        if (!sourceUnchanged()) return text("supply.changed");
        if (slots.mask == 0) return text("supply.noSlots");
        if (!has(PULL | PUT)) return text("supply.noDirection");
        if (!validRange()) return text("supply.range", limit());
        return null;
    }

    private void edit(String op) {
        if (!ready() || pending != null || creating != op.equals("item")) return;
        int version = data.getIntOr("revision", 0);
        rejected = false;
        if (op.equals("item") || op.equals("replace") || op.equals("update")) {
            if (!editable() || problem() != null || (sample == null) != op.equals("update")) return;
            int options = flags | (creating ? ENABLED : 0) | (useContents ? CONTENTS : 0);
            if (filter()) options &= ~FUZZY;
            if (!canOrder()) options &= ~CRAFT;
            String marker = source == JEI ? (fluid() ? "f:" : "i:") + sample.getId() : "";
            menu.supply(new PersonalSupply.Edit(op, source, number(low), number(goal), number(high),
                    options, page(), version, slots.mask, marker));
        } else if (op.equals("xp")) {
            if (!loaded || !validRange()) return;
            menu.supply(new PersonalSupply.Edit(op, CURSOR, number(low), number(goal), number(high), flags, page(), version));
        } else {
            menu.supply(new PersonalSupply.Edit(op, CURSOR, 0, 0, 0, 0, page(), version));
        }
        pending = new Pending(op, version, rows.size());
        waitTicks = 60;
        updateControls();
    }

    private void remember() {
        if (!loaded || low == null) return;
        var draft = new Draft(low.getValue(), goal.getValue(), high.getValue(), flags);
        if (xp) xpDraft = draft;
        else itemDraft = draft;
    }

    private void switchPage() {
        if (creating || pending != null) return;
        remember();
        low = null;
        xp = !xp;
        picking = false;
        data = new CompoundTag();
        menu.supplyPage(page());
        rebuildWidgets();
    }

    private void select(int position) {
        if (xp || pending != null) return;
        creating = position == PersonalSupply.NEW_RULE_PAGE;
        if (!creating) index = position;
        low = null;
        itemDraft = null;
        stage(CURSOR, null);
        slots.mask = SupplySlots.BAG;
        data = new CompoundTag();
        menu.supplyPage(page());
        rebuildWidgets();
    }

    private void load() {
        var settings = xp ? data : rule();
        if (xp || settings.contains("flags")) {
            flags = settings.getIntOr("flags", 0);
            if (!xp) slots.mask = settings.getLongOr("mask", 0L) & SupplySlots.ALL;
            low.setValue(Integer.toString(settings.getIntOr("low", 0)));
            goal.setValue(Integer.toString(settings.getIntOr("target", 0)));
            high.setValue(Integer.toString(settings.getIntOr("high", 0)));
        } else {
            flags = PULL | ENABLED;
            slots.mask = SupplySlots.BAG;
            low.setValue(fluid() ? "1000" : "32");
            goal.setValue(fluid() ? "1000" : "64");
            high.setValue(goal.getValue());
        }
        loaded = true;
    }

    private void readState() {
        if (menu.supplyState.equals(previous)) return;
        previous = menu.supplyState;
        try { data = TagParser.parseCompoundFully(previous); }
        catch (com.mojang.brigadier.exceptions.CommandSyntaxException ignored) { data = new CompoundTag(); return; }
        if (!ready()) return;
        if (!xp) rows = data.getListOrEmpty("rows");
        if (pending != null && data.getIntOr("revision", 0) != pending.version()) {
            var completed = pending;
            pending = null;
            switch (completed.op()) {
                case "item" -> {
                    if (rows.size() == completed.size() + 1) select(completed.size());
                    else rejected = true;
                    return;
                }
                case "replace", "drop", "up", "down" -> {
                    int next = switch (completed.op()) {
                        case "up" -> index - 1;
                        case "down" -> index + 1;
                        default -> index;
                    };
                    next = Math.clamp(next, 0, Math.max(0, rows.size() - 1));
                    if (next != index) { select(next); return; }
                    stage(CURSOR, null);
                    loaded = false;
                }
                case "update", "xp" -> loaded = false;
            }
        }
        if (creating) return;
        if (!xp && index > 0 && index >= rows.size()) { select(Math.max(0, rows.size() - 1)); return; }
        if (!loaded) {
            load();
            if (!xp) offset = Math.clamp(offset, Math.max(0, index - VISIBLE_ROWS + 1), index);
        }
        if (!xp) {
            if (selected()) flags = flags & ~ENABLED | rule().getIntOr("flags", 0) & ENABLED;
            int maxScroll = Math.max(0, rows.size() - VISIBLE_ROWS);
            offset = Math.min(offset, maxScroll);
            scrollbar.visible = maxScroll > 0;
            scrollbar.setRange(0, maxScroll, 1);
            scrollbar.setCurrentScroll(offset);
        }
    }

    @Override public void tick() {
        super.tick();
        if (minecraft.gui.screen() != this) return;
        readState();
        if (pending != null && --waitTicks <= 0) {
            pending = null;
            rejected = true;
        }
        if (listing() && scrollbar.visible) scrollbar.tick();
        updateControls();
    }

    @Override public void onClose() {
        if (creating && minecraft.player != null && minecraft.player.containerMenu == owner) {
            select(index);
            return;
        }
        menu.supplyPage(-1);
        super.onClose();
    }

    private Component waitingMessage() {
        return text(menu instanceof TianshuWirelessCraftingTermMenu || menu.getLinkStatus().connected()
                ? "syncRules" : "offline");
    }

    private PanelButton mode(int left, int width, String op, String name, String hint) {
        return button(left, 29, width, () -> text(name, text(data.getBooleanOr(op, false) ? "on" : "off")), () -> edit(op))
                .accent(() -> data.getBooleanOr(op, false) ? GuiSprite.COMMON_ACCENT_EMERALD : GuiSprite.COMMON_ACCENT_GRAY)
                .tip(() -> List.of(tipInfo(text(hint)), tipHint(text("supply.grant"))));
    }

    private AECheckbox option(int left, int top, int width, int bit, String name) {
        var box = checkbox(left, top, width, text(name), has(bit), () -> {
            flags ^= bit;
            if (bit == PULL && !has(PULL) || bit == FUZZY && has(FUZZY)) flags &= ~CRAFT;
            updateControls();
        });
        String hint = switch (bit) {
            case PULL -> "supply.pullTip";
            case PUT -> "supply.putTip";
            case CRAFT -> "supply.craftTip";
            default -> "supply.fuzzyTip";
        };
        widgetTip(box, () -> List.of(tipTitle(text(name)), tipInfo(xp
                ? text(bit == PULL ? "xpPull" : "xpPut", (bit == PULL ? low : high).getValue(), goal.getValue())
                : text(hint))));
        return box;
    }

    private void preset(int left, int width, String name, long mask) {
        slotButtons.add(button(left, 167, width, () -> text(name), () -> {
            slots.mask = mask;
            updateControls();
        }).tab(() -> slots.mask == mask).tip(() -> List.of(tipInfo(text("supply.preset", text(name))),
                tipHint(text("supply.paint")))));
    }

    @Override protected void init() {
        remember();
        super.init();
        slotButtons.clear();
        slots.brush = -1;
        previous = null;
        var draft = xp ? xpDraft : itemDraft;
        loaded = creating || draft != null;
        if (draft == null) draft = xp ? new Draft("25", "30", "35", 0) : fluid()
                ? new Draft("1000", "1000", "1000", PULL | ENABLED) : new Draft("32", "64", "64", PULL | ENABLED);
        flags = draft.flags();
        if (!creating) {
            tabButton(140, 7, 65, () -> text("itemRules"), () -> !xp, this::switchPage).active = xp;
            tabButton(207, 7, 67, () -> text("xpRules"), () -> xp, this::switchPage).active = !xp;
            master = button(202, 29, 94, () -> text(active() ? "pause" : "enable"), () -> edit(active() ? "pause" : "enable"))
                    .accent(() -> active() ? GuiSprite.COMMON_ACCENT_EMERALD : null)
                    .tip(() -> List.of(tipInfo(text("supply.grant")), tipHint(text("supply.pauseTip"))));
        }
        if (xp) initExperience(draft);
        else {
            if (creating) initCreate(draft);
            else initSupplies(draft);
            initSlots();
        }
        for (var box : List.of(low, goal, high)) {
            box.setResponder(value -> updateControls());
            widgetTip(box, () -> List.of(tipTitle(text(box == goal ? "target" : box == low ? "low" : "high")),
                    tipInfo(text("supply.limit", limit())), tipHint(text(xp ? "supply.levelTip" : "supply.thresholdTip"))));
        }
        readState();
        updateControls();
    }

    private void initExperience(Draft draft) {
        experience = mode(8, 142, "experience", "supply.experience", "supply.experienceTip");
        low = field(8, 119, 94, draft.low(), 5);
        goal = field(105, 119, 94, draft.goal(), 5);
        high = field(202, 119, 94, draft.high(), 5);
        pull = option(8, 140, 94, PULL, "pull");
        put = option(202, 140, 94, PUT, "put");
        save = button(202, FOOTER, 94, () -> text(dirtyXp() ? "saveXP" : "saved"), () -> edit("xp"))
                .accent(() -> dirtyXp() && validRange() ? GuiSprite.COMMON_ACCENT_BLUE : null);
    }

    private void initCreate(Draft draft) {
        low = field(8, 69, 114, draft.low(), 10);
        goal = field(8, 98, 114, draft.goal(), 10);
        high = field(8, 127, 114, draft.high(), 10);
        pull = option(8, 149, 56, PULL, "pull");
        put = option(66, 149, 56, PUT, "put");
        craft = option(8, 168, 56, CRAFT, "craft");
        fuzzy = option(66, 168, 56, FUZZY, "fuzzy");
        cancel = button(8, FOOTER, 141, () -> text("supply.cancel"), this::onClose);
        save = button(155, FOOTER, 141, () -> text("supply.create"), () -> edit("item"))
                .accent(() -> sample == null ? null : GuiSprite.COMMON_ACCENT_EMERALD).tip(this::saveTip);
    }

    private void initSupplies(Draft draft) {
        regular = mode(8, 94, "regular", "supply.regular", "supply.regularTip");
        configured = mode(105, 94, "configured", "supply.configured", "supply.configuredTip");
        scrollbar = addRenderableWidget(Ae2ScrollbarWidget.small(x + 115, y + 48, 98,
                rows.size(), VISIBLE_ROWS, offset, true, position -> offset = position));
        scrollbar.visible = rows.size() > VISIBLE_ROWS;
        up = button(8, 148, 22, () -> Component.literal("↑"), () -> edit("up"))
                .tip(() -> List.of(tipTitle(text("supply.up")), tipHint(text("supply.priority"))));
        down = button(100, 148, 22, () -> Component.literal("↓"), () -> edit("down"))
                .tip(() -> List.of(tipTitle(text("supply.down")), tipHint(text("supply.priority"))));
        toggle = button(8, 167, 56, () -> text(has(ENABLED) ? "supply.disable" : "supply.enable"), () -> edit("toggle"));
        drop = button(66, 167, 56, () -> text("drop"), () -> edit("drop"));
        pull = option(8, 189, 56, PULL, "pull");
        put = option(66, 189, 56, PUT, "put");
        craft = option(124, 189, 58, CRAFT, "craft");
        fuzzy = option(184, 189, 58, FUZZY, "fuzzy");
        low = field(31, 204, 71, draft.low(), 10);
        goal = field(128, 204, 71, draft.goal(), 10);
        high = field(225, 204, 71, draft.high(), 10);
        add = button(8, FOOTER, 94, () -> text("item"), () -> select(PersonalSupply.NEW_RULE_PAGE))
                .accent(() -> GuiSprite.COMMON_ACCENT_EMERALD).tip(() -> List.of(tipInfo(text("supply.newTip"))));
        save = button(105, FOOTER, 94, () -> text(sample == null ? "updateRule" : "supply.replace"),
                () -> edit(sample == null ? "update" : "replace"))
                .accent(() -> selected() ? GuiSprite.COMMON_ACCENT_BLUE : null).tip(this::saveTip);
        once = button(202, FOOTER, 94, () -> text("once"), () -> edit("once"))
                .tip(() -> List.of(tipInfo(text("supply.onceTip")), tipHint(text("supply.savedOnly"))));
    }

    private void initSlots() {
        fluidMode = button(244, creating ? 32 : 49, 52, () -> text(useContents ? "itemType" : "fluid"), () -> {
            boolean wasFluid = fluid();
            useContents = !useContents;
            markerChanged(wasFluid);
        }).tip(() -> List.of(tipInfo(text("supply.contents")), tipHint(text("supply.noCost"))));
        slotButtons.add(button(232, 148, 64, () -> text(has(EACH) ? "supply.each" : "supply.total"), () -> {
            flags ^= EACH;
            updateControls();
        }).tab(() -> has(EACH)).tip(() -> List.of(tipInfo(text("supply.totalTip")), tipInfo(text("supply.eachTip")))));
        String[] presetKeys = {"supply.all", "supply.none", "supply.bag", "bar", "supply.offhand"};
        long[] presetMasks = {SupplySlots.ALL, 0L, SupplySlots.BAG, SupplySlots.BAR, 1L << 40};
        int[] widths = new int[presetKeys.length];
        int totalMin = 0;
        for (int i = 0; i < presetKeys.length; i++) {
            widths[i] = Math.max(18, font.width(text(presetKeys[i])) + 4);
            totalMin += widths[i];
        }
        int gap = 2;
        int spare = Math.max(0, 162 - gap * (presetKeys.length - 1) - totalMin);
        int extraEach = spare / presetKeys.length;
        int remainder = spare % presetKeys.length;
        int cursor = 134;
        for (int i = 0; i < presetKeys.length; i++) {
            int w = widths[i] + extraEach + (i < remainder ? 1 : 0);
            preset(cursor, w, presetKeys[i], presetMasks[i]);
            cursor += w + gap;
        }
    }

    private List<Component> saveTip() {
        var issue = problem();
        if (issue != null) return List.of(tipWarn(issue));
        if (creating && sample == null) return markTip();
        return List.of(tipInfo(text(creating ? "supply.addTip" : sample == null ? "supply.updateTip" : "supply.replaceTip")),
                tipHint(text("supply.noCost")));
    }

    private void updateControls() {
        boolean current = ready() && loaded && pending == null;
        if (!creating) master.active = current && (active() || online() && (!xp || !dirtyXp()));
        boolean show = !listing() || !rows.isEmpty();
        boolean edit = xp ? current : editable();
        pull.visible = put.visible = low.visible = goal.visible = high.visible = show;
        pull.active = put.active = low.active = goal.active = high.active = edit;
        pull.setSelected(has(PULL));
        put.setSelected(has(PUT));
        if (xp) {
            experience.active = current;
            save.active = current && dirtyXp() && validRange();
            return;
        }
        for (var button : slotButtons) {
            button.visible = show;
            button.active = edit;
        }
        fluidMode.visible = show && contents != null;
        fluidMode.active = edit && fluidMode.visible;
        fuzzy.visible = craft.visible = save.visible = show;
        fuzzy.active = edit && !filter();
        craft.active = edit && canOrder();
        fuzzy.setSelected(!filter() && has(FUZZY));
        craft.setSelected(canOrder() && has(CRAFT));
        save.active = edit && (!creating || sample != null) && problem() == null;
        if (creating) {
            cancel.active = pending == null;
            return;
        }
        regular.active = configured.active = current;
        toggle.visible = drop.visible = up.visible = down.visible = show;
        toggle.active = drop.active = edit;
        up.active = edit && index > 0;
        down.active = edit && index + 1 < rows.size();
        once.active = current && online() && menu.getCarried().isEmpty();
        add.active = current && rows.size() < PersonalSupply.MAX_RULES;
    }

    private int rowAt(double mouseX, double mouseY) {
        if (!listing()) return -1;
        double top = mouseY - y - LIST_TOP;
        int right = scrollbar.visible ? 112 : 120;
        if (mouseX < x + 10 || mouseX >= x + right || top < 0 || top >= ROW_HEIGHT * VISIBLE_ROWS)
            return -1;
        int row = offset + (int) top / ROW_HEIGHT;
        return row < rows.size() ? row : -1;
    }

    private boolean overMarker(double mouseX, double mouseY) {
        var area = target();
        return mouseX >= area.getX() && mouseX < x + (fluidMode.visible ? 242 : 296)
                && mouseY >= area.getY() - 1 && mouseY < area.getY() + 19;
    }

    @Override public boolean mouseClicked(net.minecraft.client.input.MouseButtonEvent event, boolean doubleClick) {
        double mouseX = event.x(), mouseY = event.y();
        int button = event.button();
        if (xp) return super.mouseClicked(event, doubleClick);
        slots.brush = -1;
        int row = rowAt(mouseX, mouseY);
        if (row >= 0 && button == 0) {
            if (ready()) select(row);
            return true;
        }
        if (editable() && overMarker(mouseX, mouseY)) {
            setFocused(null);
            if (button == 1) stage(CURSOR, null);
            else if (!menu.getCarried().isEmpty()) stage(CURSOR, AEItemKey.of(menu.getCarried()));
            else picking = !picking;
            return true;
        }
        int slot = SupplySlots.at(mouseX - x, mouseY - y);
        if (slot >= 0 && editable()) {
            setFocused(null);
            if (button == 2 || button == 0 && (minecraft.hasShiftDown() || picking)) {
                var stack = menu.getPlayer().getInventory().getItem(slot);
                if (!stack.isEmpty()) stage(slot, AEItemKey.of(stack));
            } else if (button == 0 || button == 1) {
                picking = false;
                slots.start(button, mouseX - x, mouseY - y);
                updateControls();
            }
            return true;
        }
        return super.mouseClicked(event, doubleClick);
    }

    @Override public boolean mouseDragged(net.minecraft.client.input.MouseButtonEvent event, double dx, double dy) {
        double mouseX = event.x(), mouseY = event.y();
        int button = event.button();
        if (editable() && slots.brush == button) {
            slots.paint(mouseX - x, mouseY - y);
            updateControls();
            return true;
        }
        return super.mouseDragged(event, dx, dy);
    }

    @Override public boolean mouseReleased(net.minecraft.client.input.MouseButtonEvent event) {
        double mouseX = event.x(), mouseY = event.y();
        int button = event.button();
        if (!xp && slots.brush == button) {
            slots.brush = -1;
            return true;
        }
        if (listing() && getFocused() == scrollbar && button == 0) {
            setDragging(false);
            setFocused(null);
            return scrollbar.mouseReleased(event);
        }
        return super.mouseReleased(event);
    }

    @Override public boolean mouseScrolled(double mouseX, double mouseY, double dx, double dy) {
        if (listing() && scrollbar.visible && dy != 0 && (rowAt(mouseX, mouseY) >= 0 || scrollbar.isMouseOver(mouseX, mouseY))) {
            scrollbar.handleScroll(dy);
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, dx, dy);
    }

    private void drawExperience(GuiGraphicsExtractor graphics) {
        var player = menu.getPlayer();
        inset(graphics, 8, 51, 288, 48);
        drawAe2Slot(graphics, x + 16, y + 66, false, false);
        graphics.item(new ItemStack(Items.EXPERIENCE_BOTTLE), x + 17, y + 67);
        int level = player.experienceLevel;
        long points = ExperienceBalance.points(level, player.experienceProgress);
        var summary = level < 0 || level > ExperienceBalance.MAX_LEVEL
                ? Component.literal(level + " Lv · " + points + " XP")
                : text("points", level, points - ExperienceBalance.start(level), ExperienceBalance.capacity(level), points);
        line(graphics, 41, 58, 248, summary, ink, false);
        line(graphics, 41, 71, 248, online() ? text("liquid", data.getLongOr("network", 0L)) : ready() ? text("editOffline") : waitingMessage(),
                online() ? INK_ACCENT : INK_WARN, false);
        long min = -Math.max(0, data.getLongOr("deposit", 0L)) / LiquidExperience.MB;
        long max = Math.max(0, data.getLongOr("network", 0L)) / LiquidExperience.MB;
        long delta = Math.clamp(data.getLongOr("autoXp", 0L), min, max);
        if (ready() && dirtyXp()) line(graphics, 41, 84, 248, text(validRange() ? "unsavedXP" : "thresholds"),
                validRange() ? INK_WARN : INK_BAD, false);
        else if (online() && data.getBooleanOr("experience", false)) line(graphics, 41, 84, 248,
                text("quote", delta, delta * LiquidExperience.MB), delta == 0 ? INK_MUTED : INK_GOOD, false);
        line(graphics, 8, 107, text("xpLow"));
        line(graphics, 105, 107, text("xpGoal"));
        line(graphics, 202, 107, text("xpHigh"));
        inset(graphics, 8, 161, 288, 44);
        (has(PULL) ? GuiSprite.COMMON_ACCENT_EMERALD : GuiSprite.COMMON_ACCENT_GRAY).draw(graphics, x + 15, y + 169, 3, 10);
        line(graphics, 22, 170, 266, text("xpPull", low.getValue(), goal.getValue()), has(PULL) ? INK_ACCENT : INK_MUTED, false);
        (has(PUT) ? GuiSprite.COMMON_ACCENT_EMERALD : GuiSprite.COMMON_ACCENT_GRAY).draw(graphics, x + 15, y + 186, 3, 10);
        line(graphics, 22, 187, 266, text("xpPut", high.getValue(), goal.getValue()), has(PUT) ? INK_ACCENT : INK_MUTED, false);
        rule(graphics, 8, 211, 288);
    }

    private void drawList(GuiGraphicsExtractor graphics, int mouseX, int mouseY) {
        int boxWidth = scrollbar.visible ? 106 : 114;
        int rowWidth = boxWidth - 4;
        panel(graphics, 8, 48, boxWidth, 98);
        int hover = rowAt(mouseX, mouseY);
        for (int position = offset; position < Math.min(rows.size(), offset + VISIBLE_ROWS); position++) {
            var row = rows.getCompoundOrEmpty(position);
            int top = LIST_TOP + (position - offset) * ROW_HEIGHT;
            boolean activeRow = position == index;
            boolean hoveredRow = position == hover;
            if (activeRow) GuiSprite.COMMON_ROW_SELECTED.draw(graphics, x + 10, y + top, rowWidth, ROW_HEIGHT - 1);
            else if (hoveredRow) GuiSprite.COMMON_ROW_HOVER.draw(graphics, x + 10, y + top, rowWidth, ROW_HEIGHT - 1);
            else drawAe2Inset(graphics, x + 10, y + top, rowWidth, ROW_HEIGHT - 1);
            boolean enabled = (row.getIntOr("flags", 0) & ENABLED) != 0;
            var stripe = !enabled ? GuiSprite.COMMON_ACCENT_GRAY : row.getBooleanOr("filter", false) ? GuiSprite.COMMON_ACCENT_AMBER
                    : row.getBooleanOr("fluid", false) ? GuiSprite.COMMON_ACCENT_BLUE : GuiSprite.COMMON_ACCENT_EMERALD;
            stripe.draw(graphics, x + 11, y + top + 2, 2, 14);
            var key = icon(row);
            if (key != null) graphics.item(key.wrapForDisplayOrFilter(), x + 15, y + top + 1);
            int rowInk = !enabled ? INK_MUTED : (activeRow || hoveredRow) ? 0xff102840 : ink;
            line(graphics, 34, top + 5, rowWidth - 26, key == null ? Component.literal(row.getStringOr("name", "")) : key.getDisplayName(),
                    rowInk, false);
        }
        inset(graphics, 33, 148, 64, 16);
        centered(graphics, 33, 152, 64, Component.literal((index + 1) + " / " + rows.size()), ink, false);
    }

    private String status() {
        if (!has(ENABLED)) return "off";
        return rule().contains("status") ? rule().getStringOr("status", "") : "on";
    }

    private int statusColor() {
        return switch (status()) {
            case "off" -> INK_MUTED;
            case "done", "on", "ordered" -> INK_GOOD;
            case "waiting", "retry" -> INK_WARN;
            default -> INK_BAD;
        };
    }

    private int statusBadgeLeft() { return creating ? 226 : 88; }

    private void drawStatusBadge(GuiGraphicsExtractor graphics) {
        int left = statusBadgeLeft();
        inset(graphics, left, 7, 48, 16);
        var accent = online() ? GuiSprite.COMMON_ACCENT_EMERALD
                : ready() ? GuiSprite.COMMON_ACCENT_AMBER : GuiSprite.COMMON_ACCENT_GRAY;
        accent.draw(graphics, x + left + 3, y + 10, 2, 10);
        centered(graphics, left + 6, 11, 40, text(!ready() ? "syncRules" : online() ? "supply.online" : "supply.offline"),
                online() ? INK_GOOD : ready() ? INK_WARN : INK_MUTED, false);
    }

    private void drawMarker(GuiGraphicsExtractor graphics, int mouseX, int mouseY) {
        var key = sample != null ? marker() : selected() ? icon(data) : null;
        var area = target();
        int left = area.getX() - x + 22, top = area.getY() - y;
        drawAe2Slot(graphics, area.getX(), area.getY(), overMarker(mouseX, mouseY), picking || sample != null);
        if (key != null) graphics.item(key.wrapForDisplayOrFilter(), area.getX() + 1, area.getY() + 1);
        else centered(graphics, left - 22, top + 5, 18, Component.literal("+"), INK_ACCENT, false);
        int width = (fluidMode.visible ? 240 : 296) - left;
        line(graphics, left, top, width, key == null ? text("markSlot") : key.getDisplayName(), sample == null ? ink : INK_ACCENT, false);
        top += 10;
        var issue = problem();
        if (picking) line(graphics, left, top, width, text("supply.pick"), INK_ACCENT, false);
        else if (issue != null) line(graphics, left, top, width, issue, ready() && pending == null ? INK_BAD : INK_MUTED, false);
        else if (rejected) line(graphics, left, top, width, text("supply.rejected"), INK_BAD, false);
        else if (!creating && data.getIntOr("pendingCount", 0) > 0) line(graphics, left, top, width, text("pending", data.getIntOr("pendingCount", 0)), INK_WARN, false);
        else if (sample != null) {
            var from = switch (source) {
                case JEI -> Component.literal("JEI");
                case NETWORK -> Component.literal("ME");
                case CURSOR -> text("supply.cursor");
                default -> SupplySlots.label(source);
            };
            line(graphics, left, top, width, from.copy().append(" · ").append(kind(fluid(), filter())), INK_ACCENT, false);
        } else if (selected()) {
            var count = Component.literal(data.getLongOr("count", 0L) + (fluid() ? " mB" : "")).append(" · ").append(text(status()));
            line(graphics, left, top, width, count, statusColor(), false);
        } else line(graphics, left, top, width, text("supply.mark"), INK_ACCENT, false);
    }

    private void drawCreate(GuiGraphicsExtractor graphics) {
        rule(graphics, 8, 52, 288);
        GuiSprite.COMMON_SEPARATOR_V.draw(graphics, x + 127, y + 57, 2, 126);
        int color = validRange() ? ink : INK_BAD;
        line(graphics, 8, 58, 114, text("low"), color, false);
        line(graphics, 8, 87, 114, text("target"), color, false);
        line(graphics, 8, 116, 114, text("high"), color, false);
        centered(graphics, 134, 57, 162, text("supply.slots", Long.bitCount(slots.mask)),
                slots.mask == 0 ? INK_BAD : INK_ACCENT, false);
        rule(graphics, 8, 188, 288);
        centered(graphics, 8, 199, 288, text(sample == null ? "supply.shortcuts" : "supply.paint"), INK_MUTED, false);
    }

    @Override public void extractBackground(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
        super.extractBackground(graphics, mouseX, mouseY, partialTick);
        drawStatusBadge(graphics);
        if (xp) {
            drawExperience(graphics);
            return;
        }
        if (creating) drawCreate(graphics);
        else if (rows.isEmpty()) {
            inset(graphics, 8, 48, 288, 164);
            centered(graphics, 12, 114, 280, ready() ? text("emptyRules") : waitingMessage(), ink, false);
            if (ready()) centered(graphics, 12, 131, 280, text("supply.emptyTip"), INK_ACCENT, false);
            return;
        } else {
            drawList(graphics, mouseX, mouseY);
            GuiSprite.COMMON_SEPARATOR_V.draw(graphics, x + 127, y + 48, 2, 135);
        }
        drawMarker(graphics, mouseX, mouseY);
        slots.draw(graphics, x, y, SupplySlots.at(mouseX - x, mouseY - y), source);
        if (creating) return;
        rule(graphics, 8, 185, 288);
        inset(graphics, 244, 189, 52, 12);
        centered(graphics, 244, 191, 52, Component.literal(Long.bitCount(slots.mask) + " / 41"),
                slots.mask == 0 ? INK_BAD : INK_ACCENT, false);
        int color = validRange() ? ink : INK_BAD;
        line(graphics, 8, 206, 22, text("low"), color, false);
        line(graphics, 105, 206, 22, text("supply.goal"), color, false);
        line(graphics, 202, 206, 22, text("high"), color, false);
    }

    private static Component kind(boolean fluid, boolean filter) {
        return text(filter ? "supply.filter" : fluid ? "supply.mb" : "itemType");
    }

    private List<Component> markTip() {
        var lines = new ArrayList<Component>();
        var key = sample != null ? marker() : selected() ? icon(data) : null;
        lines.add(tipTitle(key == null ? text("markSlot") : key.getDisplayName()));
        if (source == JEI) lines.add(tipWarn(text("supply.baseId")));
        if (filter()) lines.add(tipInfo(text("supply.filterTip")));
        if (fluid()) lines.add(tipInfo(text("supply.fluidTip")));
        var issue = problem();
        if (issue != null) lines.add(tipWarn(issue));
        lines.add(tipInfo(text("supply.mark")));
        lines.add(tipInfo(text("supply.markTip")));
        lines.add(tipHint(text("supply.sources")));
        lines.add(tipHint(text("supply.fromME")));
        lines.add(tipHint(text("markHint")));
        return lines;
    }

    private List<Component> rowTip(int position) {
        var row = rows.getCompoundOrEmpty(position);
        var key = icon(row);
        var lines = new ArrayList<Component>();
        lines.add(tipTitle(Component.literal("#" + (position + 1) + " ").append(key == null ? Component.literal(row.getStringOr("name", "")) : key.getDisplayName())));
        lines.add(tipMuted(Component.literal(row.getStringOr("name", ""))));
        int options = row.getIntOr("flags", 0);
        lines.add(tipInfo(kind(row.getBooleanOr("fluid", false), row.getBooleanOr("filter", false)).copy().append(" · ")
                .append(text((options & EACH) == 0 ? "supply.total" : "supply.each")).append(" · ")
                .append(text((options & ENABLED) == 0 ? "off" : "on"))));
        if (position == index && selected()) {
            lines.add(tipInfo(text("count", data.getLongOr("count", 0L), rule().getLongOr("last", 0L))));
            if (online()) lines.add(tipGood(text("plan", data.getLongOr("take", 0L), data.getLongOr("give", 0L), data.getLongOr("order", 0L))));
            else lines.add(tipWarn(text("editOffline")));
        }
        lines.add(tipHint(text("supply.priority")));
        return lines;
    }

    private static boolean overDisabled(AbstractWidget widget, int mouseX, int mouseY) {
        return widget.visible && !widget.active && mouseX >= widget.getX() && mouseX < widget.getX() + widget.getWidth()
                && mouseY >= widget.getY() && mouseY < widget.getY() + widget.getHeight();
    }

    @Override protected void renderButtonTooltips(GuiGraphicsExtractor graphics, int mouseX, int mouseY) {
        if (slots.brush >= 0) return;
        if (!creating && !online() && (overDisabled(master, mouseX, mouseY) || !xp && overDisabled(once, mouseX, mouseY))) {
            graphics.setTooltipForNextFrame(font, ready() ? text("editOffline") : waitingMessage(), mouseX, mouseY);
        } else if (listing() && overDisabled(add, mouseX, mouseY)) {
            graphics.setTooltipForNextFrame(font, rows.size() >= PersonalSupply.MAX_RULES ? text("supply.maxRules") : waitingMessage(), mouseX, mouseY);
        } else if (!xp && overDisabled(save, mouseX, mouseY)) {
            graphics.setComponentTooltipForNextFrame(font, saveTip(), mouseX, mouseY);
        } else if (!xp && overDisabled(craft, mouseX, mouseY)) {
            graphics.setTooltipForNextFrame(font, text("supply.craftTip"), mouseX, mouseY);
        } else if (!xp && filter() && overDisabled(fuzzy, mouseX, mouseY)) {
            graphics.setTooltipForNextFrame(font, text("supply.filterTip"), mouseX, mouseY);
        } else super.renderButtonTooltips(graphics, mouseX, mouseY);
    }

    @Override public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
        super.extractRenderState(graphics, mouseX, mouseY, partialTick);
        int statusLeft = statusBadgeLeft();
        if (mouseX >= x + statusLeft && mouseX < x + statusLeft + 48 && mouseY >= y + 7 && mouseY < y + 23) {
            graphics.setTooltipForNextFrame(font, !ready() ? waitingMessage() : online() ? text("supply.grant") : text("editOffline"), mouseX, mouseY);
            return;
        }
        if (xp || listing() && rows.isEmpty() || slots.brush != -1) return;
        int slot = SupplySlots.at(mouseX - x, mouseY - y);
        int row = rowAt(mouseX, mouseY);
        if (slot >= 0) {
            var stack = menu.getPlayer().getInventory().getItem(slot);
            var title = SupplySlots.label(slot).copy();
            if (!stack.isEmpty()) title.append(" · ").append(stack.getHoverName());
            var tips = new ArrayList<Component>();
            tips.add(tipTitle(title));
            tips.add(tipInfo(text("supply.paint")));
            if (!stack.isEmpty()) tips.add(tipHint(text("supply.markTip")));
            graphics.setComponentTooltipForNextFrame(font, tips, mouseX, mouseY);
        } else if (row >= 0) graphics.setComponentTooltipForNextFrame(font, rowTip(row), mouseX, mouseY);
        else if (overMarker(mouseX, mouseY)) graphics.setComponentTooltipForNextFrame(font, markTip(), mouseX, mouseY);
    }
}
