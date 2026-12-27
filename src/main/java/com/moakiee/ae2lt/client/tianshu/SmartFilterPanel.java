package com.moakiee.ae2lt.client.tianshu;

import appeng.api.stacks.*;
import appeng.client.gui.widgets.AETextField;
import com.moakiee.ae2lt.client.gui.GuiSprite;
import com.moakiee.ae2lt.client.widgets.Ae2ScrollbarWidget;
import com.moakiee.ae2lt.item.*;
import com.moakiee.ae2lt.menu.*;
import com.moakiee.ae2lt.menu.SmartFilterEditor.Edit;
import com.moakiee.ae2lt.registry.ModItems;
import java.util.*;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.Rect2i;
import net.minecraft.nbt.*;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;

public class SmartFilterPanel extends SmartFilterSamplePanel {
    public static final class Hand extends SmartFilterPanel
            implements net.minecraft.client.gui.screens.inventory.MenuAccess<SmartFilterMenu> {
        public Hand(SmartFilterMenu menu, net.minecraft.world.entity.player.Inventory inventory, Component title) { super(menu); }
        @Override public SmartFilterMenu getMenu() { return (SmartFilterMenu) owner; }
        @Override public void onClose() { if (minecraft.player != null && minecraft.player.containerMenu == owner) minecraft.player.closeContainer(); }
    }

    private static final List<String> TABS = List.of("logic", "id", "nbt");
    private static final List<String> OPS = SmartFilterItem.NBT_OPERATORS;
    private static final String[] LOGIC = {"and", "or", "not"};
    private static final int PAGE = SmartFilterEditor.PAGE_SIZE;
    private static final int TREE_TOP = 50;
    private static final int ROW_HEIGHT = 16;

    private enum Mode { NODE, ADD }
    private final SmartFilterEditor.View menu;
    private final List<AEKeyType> keyTypes = AEKeyTypes.getAll().stream()
            .sorted(Comparator.comparing((AEKeyType type) -> type != AEKeyType.items()).thenComparing(AEKeyType::getId))
            .toList();
    private AEKeyType keyType = AEKeyType.items();
    private int offset, selected, op, version = -1, requestId, epoch = -1;
    private boolean reverse, confirm, follow, newRule;
    private String lastTag = "", query = "", previous = "", tagHint = "", tab = "id";
    private AETextField search, idField, path, value;
    private CompoundTag data = new CompoundTag();
    private ListTag rows = new ListTag();
    private Mode mode = Mode.NODE;
    private final PanelButton[] logicButtons = new PanelButton[LOGIC.length];
    private final PanelButton[] tabs = new PanelButton[TABS.size()];
    private PanelButton add, apply, remove, compare, unwrap, parent, cancel, child, scope;
    private PanelButton takeId, pickTag, pickPath;
    private Ae2ScrollbarWidget scrollbar;
    private int scrollTarget = -1;
    private CompoundTag selectedRow = new CompoundTag();
    private CompoundTag pressed;
    private double pressX, pressY;
    private boolean dragging;

    public SmartFilterPanel(SmartFilterEditor.View menu) {
        super((net.minecraft.world.inventory.AbstractContainerMenu) menu, "smart", 286, 234);
        this.menu = menu;
        headerIcon(new ItemStack(ModItems.SMART_FILTER.get()));
    }

    @Override
    protected int titleMaxWidth(int titleX) {
        return 112 - titleX;
    }

    private void request() { request(""); }

    private void request(String mode) {
        confirm = false;
        scrollTarget = -1;
        if (mode.equals("focus") || mode.equals("follow")) this.mode = Mode.NODE;
        follow = mode.equals("follow") || mode.equals("focus");
        version = menu.revision();
        epoch = SmartFilterItem.epoch();
        menu.smart(Edit.page(version, selected, offset, mode, reverse, query, ++requestId));
    }

    private CompoundTag selection() {
        return selectedRow;
    }

    private void edit(String action, String type) {
        if (!ready()) return;
        if (action.equals("remove") && !confirm) {
            confirm = true;
            return;
        }
        confirm = false;
        menu.smart(Edit.node(version, action, selected, type));
    }

    @Override public Rect2i target() { return new Rect2i(x + 8, y + 208, 18, 18); }

    private void openInventory() {
        confirm = false;
        setFocused(null);
        minecraft.gui.pushScreenLayer(new SmartFilterMarkScreen(this));
    }

    @Override protected void setSample(AEKey key) {
        boolean autoFill = idField.visible && (idField.getValue().isBlank() || newRule && sample != null
                && keyType == sample.getType() && idField.getValue().equals(sample.getId().toString()));
        super.setSample(key);
        confirm = false;
        if (autoFill && sample != null) useId(sample.getId().toString());
        updateControls();
    }

    private void useId(String id) {
        keyType = sample.getType();
        idField.setValue(id);
        updateControls();
    }

    private void chooseValue(boolean tags) {
        if (sample == null || !ready()) return;
        confirm = false;
        setFocused(null);
        var choices = tags ? SmartFilterValueScreen.tags(sample) : SmartFilterValueScreen.paths(sample, minecraft.player.registryAccess());
        minecraft.gui.pushScreenLayer(new SmartFilterValueScreen(owner, tags ? "pickTag" : "pickPath", choices, choice -> {
            if (tags) useId(choice.field());
            else {
                path.setValue(choice.field());
                op = OPS.indexOf(choice.op());
                value.setValue(choice.value());
                updateControls();
            }
        }));
    }

    private void save() {
        if (!ready()) return;
        confirm = false;
        boolean id = tab.equals("id");
        menu.smart(Edit.condition(version, newRule ? "add" : "replace", selected, tab,
                id ? keyType.getId().toString() : "", id ? idField.getValue() : path.getValue(),
                id ? "" : OPS.get(op), !id && hasValue() ? value.getValue() : ""));
    }

    private boolean ready() {
        return version == menu.revision() && version == data.getIntOr("version", 0)
                && Integer.toString(requestId).equals(data.getStringOr("request", ""));
    }

    private boolean hasValue() { return !OPS.get(op).equals("exists") && !OPS.get(op).equals("missing"); }

    private void find() {
        query = query.isEmpty() ? search.getValue().strip() : "";
        if (query.isEmpty()) search.setValue("");
        offset = selected = 0;
        mode = Mode.NODE;
        request();
    }

    private static Component logicTip(String type) {
        return text(switch (type) {
            case "and" -> "andTip";
            case "or" -> "orTip";
            case "not" -> "notTip";
            default -> "rootTip";
        });
    }

    private Component cycleTip() {
        return tipHint(Component.literal("Shift + ").append(text("clickLeft")).append(" · ").append(text("reverseCycle")));
    }

    @Override
    protected void init() {
        super.init();
        search = field(116, 9, 77, search == null ? query : search.getValue(), 160);
        search.setPlaceholder(text("ruleSearch"));
        button(195, 7, 36, 16, () -> query.isEmpty() ? text("searchGo") : Component.literal("×"), this::find);
        button(233, 7, 25, 16, () -> Component.literal(reverse ? "↓" : "↑"),
                () -> { reverse = !reverse; request("focus"); });

        parent = button(8, 30, 60, () -> text("parent"), () -> {
            selected = selection().getIntOr("parent", 0);
            request("focus");
        }).tip(() -> List.of(tipHint(text("parentTip"))));
        for (int index = 0; index < tabs.length; index++) {
            String name = TABS.get(index);
            tabs[index] = tabButton(151 + index * 43, 50, 41, () -> text(name), () -> tab.equals(name), () -> {
                tab = name;
                confirm = false;
                updateControls();
            });
        }
        scope = button(184, 74, 94, () -> keyType.getDescription(), () -> {
            int nextType = keyTypes.indexOf(keyType) + (minecraft.hasShiftDown() ? -1 : 1);
            keyType = keyTypes.get(Math.floorMod(nextType, keyTypes.size()));
        }).tip(() -> List.of(tipTitle(keyType.getDescription()), tipInfo(Component.literal(keyType.getId().toString())), cycleTip()));
        idField = field(151, 98, 126, idField == null ? "" : idField.getValue(), 160);
        idField.setPlaceholder(text("idExample"));
        path = field(151, 76, 126, path == null ? "" : path.getValue(), 160);
        path.setPlaceholder(text("field"));
        compare = button(151, 96, 58, () -> text(OPS.get(op)), () -> {
            op = Math.floorMod(op + (minecraft.hasShiftDown() ? -1 : 1), OPS.size());
            updateControls();
        }).tip(() -> List.of(tipTitle(text(OPS.get(op))), cycleTip()));
        value = field(211, 98, 67, value == null ? "" : value.getValue(), 192);
        value.setPlaceholder(text("value"));
        apply = button(151, 137, 127, () -> text(newRule ? "addNode" : "replace"), this::save)
                .accent(() -> apply.active ? GuiSprite.COMMON_ACCENT_EMERALD : null)
                .tip(() -> List.of(tipHint(text(newRule ? "addTip" : "replaceTip"))));
        for (int index = 0; index < LOGIC.length; index++) {
            String type = LOGIC[index];
            logicButtons[index] = tabButton(151 + 43 * index, 76, 41, () -> text(type),
                    () -> editingLogic() && selection().getStringOr("kind", "").equals(type),
                    () -> edit(newRule ? "add" : editingLogic() ? "replace" : "wrap", type))
                    .tip(() -> List.of(tipTitle(newRule ? text("addTip") : text(editingLogic() ? "changeTip" : "wrapTip", text(type))),
                            tipHint(logicTip(type))));
        }
        add = button(151, 104, 127, () -> text("addNode"), () -> {
            clearFields();
            switchMode(Mode.ADD);
        }).accent(() -> GuiSprite.COMMON_ACCENT_EMERALD);
        child = button(151, 104, 127, () -> text("selectChild"), () -> {
            // The only child of ROOT or NOT immediately follows it in preorder.
            query = "";
            search.setValue("");
            selected++;
            request("focus");
        });
        unwrap = button(151, 126, 127, () -> text("unwrap"), () -> edit("unwrap", ""))
                .tip(() -> List.of(tipHint(text("unwrapTip"))));
        remove = button(233, 166, 45, () -> text(confirm ? "confirm" : "removeRule"), () -> edit("remove", ""))
                .accent(() -> confirm ? GuiSprite.COMMON_ACCENT_RED : null)
                .tip(() -> List.of(tipHint(text("removeTip"))));
        cancel = button(151, 166, 127, () -> Component.translatable("gui.cancel"), () -> switchMode(Mode.NODE));

        button(29, 209, 52, () -> text("markTitle"), this::openInventory).tip(() -> List.of(tipHint(text("markHelp"))));
        takeId = button(174, 209, 48, () -> text("takeId"), () -> useId(sample.getId().toString()));
        pickTag = button(224, 209, 54, () -> text("pickTag"), () -> chooseValue(true));
        pickPath = button(174, 209, 104, () -> text("pickPath"), () -> chooseValue(false));
        scrollbar = addRenderableWidget(Ae2ScrollbarWidget.small(x + 138, y + 49, 113, treeSize(), PAGE,
                offset, true, position -> scrollTarget = position));
        scrollbar.visible = treeSize() > PAGE;
        updateControls();
    }

    private void switchMode(Mode nextMode) {
        confirm = false;
        mode = nextMode;
        setFocused(null);
        updateControls();
    }

    private void clearFields() {
        op = 0;
        tab = "id";
        keyType = AEKeyType.items();
        idField.setValue("");
        path.setValue("");
        value.setValue("");
    }

    private static void show(net.minecraft.client.gui.components.AbstractWidget widget, boolean visible, boolean enabled) {
        widget.visible = visible;
        widget.active = visible && enabled;
        if (!visible && widget.isFocused()) widget.setFocused(false);
    }

    private boolean editingLogic() {
        return mode == Mode.NODE && SmartFilterTree.isLogic(selection().getStringOr("kind", ""));
    }

    private void updateControls() {
        var row = selection();
        boolean active = ready() && !row.isEmpty();
        String type = row.getStringOr("kind", "");
        int count = row.getIntOr("children", 0);
        boolean normal = mode == Mode.NODE;
        boolean logic = editingLogic();
        boolean leaf = normal && selected != 0 && !logic && !row.isEmpty();
        boolean accepts = logic && (!type.equals("not") || count == 0);
        newRule = mode == Mode.ADD || type.equals("root") && count == 0;
        boolean form = !row.isEmpty() && (newRule || leaf);
        boolean id = form && tab.equals("id");
        boolean nbt = form && tab.equals("nbt");

        parent.active = active && selected != 0;
        for (var button : tabs) show(button, form, active);
        for (int index = 0; index < LOGIC.length; index++) {
            String operator = LOGIC[index];
            boolean allowed = !logic || !type.equals(operator) && (count <= 1 || !operator.equals("not"));
            show(logicButtons[index], logic || form && tab.equals("logic"), active && allowed);
        }
        show(add, accepts, active);
        show(child, normal && count == 1 && !accepts, active);
        show(unwrap, logic && count == 1, active);
        show(takeId, id, active && sample != null);
        show(pickTag, id, active && sample != null);
        show(pickPath, nbt, active && sample != null);
        show(remove, logic || leaf, active);
        show(cancel, !normal, true);
        show(scope, id, active && keyTypes.size() > 1);
        show(idField, id, active);
        show(path, nbt, active);
        show(compare, nbt, active);
        show(value, nbt && hasValue(), active);
        boolean complete = id ? !idField.getValue().isBlank() && !idField.getValue().equals("#")
                : !path.getValue().isBlank() && (!hasValue() || OPS.get(op).equals("string") || !value.getValue().isBlank());
        show(apply, id || nbt, active && complete);
    }

    @Override
    public boolean keyPressed(net.minecraft.client.input.KeyEvent event) {
        int key = event.key();
        if (key == 256 && (mode != Mode.NODE || confirm)) {
            switchMode(Mode.NODE);
            return true;
        }
        if (key == 257 && search.isFocused()) { find(); return true; }
        return super.keyPressed(event);
    }

    private int treeSize() { return data.getIntOr("matches", 0); }

    private int rowWidth() { return scrollbar.visible ? 124 : 133; }

    private static int indent(CompoundTag row) { return 14 + Math.min(8, row.getIntOr("depth", 0)) * 7; }

    private void drawGuides(GuiGraphicsExtractor graphics, CompoundTag row, int top) {
        int depth = row.getIntOr("depth", 0);
        int mask = row.getIntOr("guides", 0);
        String number = Integer.toString(depth);
        graphics.text(font, number, x + 25 - font.width(number), top + 4, INK_MUTED, false);
        int first = Math.max(0, depth - 8);
        for (int level = first; level < depth; level++) {
            boolean branch = level == depth - 1;
            boolean more = (mask & (1 << level)) != 0;
            if (!branch && !more) continue;
            int left = x + 30 + (level - first) * 7;
            GuiSprite.COMMON_ACCENT_WHITE.overlayTintedArgb(graphics, left, top, 1, more ? 16 : 8, INK_MUTED);
            if (branch) GuiSprite.COMMON_ACCENT_WHITE.overlayTintedArgb(graphics, left, top + 7, 4, 1, INK_MUTED);
        }
    }

    private String placement(CompoundTag target, int within) {
        int index = target.getIntOr("index", 0);
        if (!ready() || pressed == null || index >= pressed.getIntOr("index", 0) && index < pressed.getIntOr("end", 0)) return "";
        String kind = target.getStringOr("kind", "");
        boolean group = SmartFilterTree.isLogic(kind);
        if (group && (within >= 4 && within < 12 || !target.getBooleanOr("siblings", false))) {
            if (kind.equals("not") && target.getIntOr("children", 0) != 0) return "";
            return "inside";
        }
        if (!target.getBooleanOr("siblings", false)) return "";
        return within < 8 ? "before" : "after";
    }

    @Override
    public boolean mouseDragged(net.minecraft.client.input.MouseButtonEvent event, double deltaX, double deltaY) {
        double mouseX = event.x(), mouseY = event.y();
        int button = event.button();
        if (pressed == null || button != 0) return super.mouseDragged(event, deltaX, deltaY);
        if (Math.abs(mouseX - pressX) + Math.abs(mouseY - pressY) >= 3) dragging = true;
        return true;
    }

    @Override
    public boolean mouseReleased(net.minecraft.client.input.MouseButtonEvent event) {
        double mouseX = event.x(), mouseY = event.y();
        int button = event.button();
        if (getFocused() == scrollbar && button == 0) {
            setDragging(false);
            setFocused(null);
            return scrollbar.mouseReleased(event);
        }
        if (pressed == null || button != 0) return super.mouseReleased(event);
        if (dragging && inTree(mouseX, mouseY)) {
            int position = (int) mouseY - y - TREE_TOP;
            if (position / ROW_HEIGHT < rows.size()) {
                var target = rows.getCompoundOrEmpty(position / ROW_HEIGHT);
                String placement = placement(target, position % ROW_HEIGHT);
                if (!placement.isEmpty()) {
                    if (reverse && !placement.equals("inside")) placement = placement.equals("before") ? "after" : "before";
                    menu.smart(Edit.move(version, pressed.getIntOr("index", 0), target.getIntOr("index", 0), placement));
                }
            }
        }
        pressed = null;
        dragging = false;
        return true;
    }

    private boolean inTree(double mx, double my) {
        return mx >= x + 8 && mx < x + 12 + rowWidth() && my >= y + TREE_TOP && my < y + TREE_TOP + ROW_HEIGHT * PAGE;
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double dx, double dy) {
        if (!scrollbar.visible || dy == 0 || !inTree(mx, my) && !scrollbar.isMouseOver(mx, my))
            return super.mouseScrolled(mx, my, dx, dy);
        scrollbar.handleScroll(dy);
        return true;
    }

    @Override
    public boolean mouseClicked(net.minecraft.client.input.MouseButtonEvent event, boolean doubleClick) {
        double mx = event.x(), my = event.y();
        int button = event.button();
        pressed = null;
        dragging = false;
        if (target().contains((int) mx, (int) my)) {
            if (button == 1) setSample(null);
            else if (button == 0 && !owner.getCarried().isEmpty()) mark(owner.getCarried());
            else if (button == 0) openInventory();
            return true;
        }
        if (!inTree(mx, my)) {
            updateControls();
            return super.mouseClicked(event, doubleClick);
        }
        if (!ready()) return true;
        int index = ((int) my - y - TREE_TOP) / ROW_HEIGHT;
        if (index >= rows.size()) return true;
        var row = rows.getCompoundOrEmpty(index);
        setFocused(null);
        select(row);
        updateControls();
        int arrow = x + 14 + indent(row);
        if (row.getIntOr("children", 0) > 0 && query.isEmpty() && (button == 1 || mx >= arrow && mx < arrow + 11)) {
            request("fold");
        } else if (button == 0 && selected != 0) {
            pressed = row;
            pressX = mx;
            pressY = my;
        }
        return true;
    }

    private void tree(GuiGraphicsExtractor g, int mx, int my) {
        int width = rowWidth();
        panel(g, 8, 48, width + 4, 115);
        if (rows.isEmpty()) centered(g, 10, 99, width, text("treeEmpty"), ink, false);
        else if (data.getIntOr("total", 0) == 0) {
            centered(g, 10, 82, width, text("allowAll"), INK_ACCENT, false);
            centered(g, 10, 97, width, text("startTree"), ink, false);
            centered(g, 10, 111, width, text("startChild"), ink, false);
        }
        List<Component> hover = null;
        for (int n = 0; n < rows.size(); n++) {
            var row = rows.getCompoundOrEmpty(n);
            int top = y + TREE_TOP + n * ROW_HEIGHT;
            boolean active = selected == row.getIntOr("index", 0);
            String type = row.getStringOr("kind", "");
            boolean leaf = !type.equals("root") && !SmartFilterTree.isLogic(type);
            int left = x + 14 + indent(row);
            Component title;
            if (leaf) {
                String raw = row.getStringOr("field", "");
                String path = raw.startsWith("minecraft:") ? raw.substring(10) : raw;
                title = text(type).copy().append(" ").append(path);
                if (!row.getStringOr("op", "").isEmpty()) {
                    title = title.copy().append(" ").append(text(row.getStringOr("op", "")));
                    if (!row.getStringOr("value", "").isEmpty()) title = title.copy().append(" " + row.getStringOr("value", ""));
                }
            } else {
                title = text(type);
                if (row.getIntOr("children", 0) > 0) {
                    title = Component.literal(row.getBooleanOr("folded", false) ? "▶ " : "▼ ").append(title)
                            .append(" (" + row.getIntOr("children", 0) + ")");
                }
                if (row.getBooleanOr("empty", false)) title = title.copy().append(" · ").append(text("ignored"));
            }
            boolean over = inTree(mx, my) && my >= top && my < top + 16;
            if (over) GuiSprite.COMMON_ROW_HOVER.draw(g, x + 10, top, width, 15);
            else if (active) GuiSprite.COMMON_ROW_SELECTED.draw(g, x + 10, top, width, 15);
            else drawAe2Inset(g, x + 10, top, width, 15);
            GuiSprite bar = leaf ? (active ? GuiSprite.COMMON_ACCENT_EMERALD : GuiSprite.COMMON_ACCENT_SKY)
                    : (active ? GuiSprite.COMMON_ACCENT_BLUE : GuiSprite.COMMON_ACCENT_GRAY);
            bar.draw(g, x + 10, top, 2, 15);
            drawGuides(g, row, top);
            if (dragging && over) {
                String drop = placement(row, (int) my - top);
                if (drop.equals("inside")) GuiSprite.COMMON_OUTLINE.overlayTintedArgb(g, x + 10, top, width, 15, INK_GOOD);
                else if (!drop.isEmpty()) GuiSprite.COMMON_ACCENT_BLUE.draw(g, left, top + (drop.equals("before") ? 0 : 13), x + 9 + width - left, 2);
                else GuiSprite.COMMON_OUTLINE.overlayTintedArgb(g, x + 10, top, width, 15, INK_BAD);
            }
            String label = title.getString();
            int avail = x + 7 + width - left;
            if (font.width(label) > avail) label = font.plainSubstrByWidth(label, Math.max(0, avail - font.width("…"))) + "…";
            g.text(font, label, left, top + 4, (over || active) ? 0xff102840 : ink, false);
            if (over && !dragging && (!active || font.width(title.getString()) > avail || minecraft.hasShiftDown())) {
                hover = new ArrayList<>();
                hover.add(tipTitle(title));
                hover.add(tipMuted(text("treeLevel", row.getIntOr("depth", 0))));
                if (leaf) {
                    String detail = row.getStringOr("field", "");
                    if (!detail.isEmpty() && !title.getString().contains(detail)) hover.add(tipInfo(Component.literal(detail)));
                    if (row.contains("keyType")) hover.add(tipMuted(Component.literal(row.getStringOr("keyType", ""))));
                } else {
                    hover.add(tipInfo(row.getBooleanOr("empty", false) ? text("ignoreEmpty") : logicTip(type)));
                    if (row.getIntOr("children", 0) > 0 && query.isEmpty()) hover.add(tipHint(text("treeTip")));
                }
                if (row.getIntOr("index", 0) != 0) hover.add(tipHint(text("dragTip")));
            }
        }
        if (hover != null) g.setComponentTooltipForNextFrame(font, hover, mx, my);
    }

    private void select(CompoundTag row) {
        selectedRow = row;
        selected = row.getIntOr("index", 0);
        mode = Mode.NODE;
        confirm = false;
        clearFields();
        if (row.getStringOr("kind", "").equals("id")) {
            keyType = keyTypes.stream().filter(type -> type.getId().toString().equals(row.getStringOr("keyType", "")))
                    .findFirst().orElse(AEKeyType.items());
            idField.setValue(row.getStringOr("field", ""));
        } else if (row.getStringOr("kind", "").equals("nbt")) {
            tab = "nbt";
            op = Math.max(0, OPS.indexOf(row.getStringOr("op", "")));
            path.setValue(row.getStringOr("field", ""));
            value.setValue(row.getStringOr("value", ""));
        }
    }

    @Override
    public void tick() {
        super.tick();
        if (minecraft.player == null || minecraft.player.containerMenu != owner) return;
        if (owner instanceof TianshuCraftingTermMenu work && !(work.getCell().getItem() instanceof SmartFilterItem)) { onClose(); return; }
        if (version != menu.revision() || epoch != SmartFilterItem.epoch()) {
            boolean changed = version != menu.revision();
            if (changed) {
                pressed = null;
                dragging = false;
                query = "";
                search.setValue("");
            }
            request(changed ? "follow" : "");
        }
        if (!previous.equals(menu.page())) {
            previous = menu.page();
            try {
                var nextTag = TagParser.parseCompoundFully(previous);
                if (nextTag.getIntOr("version", 0) == version && Integer.toString(requestId).equals(nextTag.getStringOr("request", ""))
                        && nextTag.getStringOr("query", "").equals(query) && nextTag.getBooleanOr("reverse", false) == reverse) {
                    data = nextTag;
                    offset = data.getIntOr("offset", 0);
                    selected = data.getIntOr("selected", 0);
                    rows = data.getListOrEmpty("rows");
                    scrollbar.visible = treeSize() > PAGE;
                    scrollbar.setRange(0, Math.max(0, treeSize() - PAGE), 1);
                    if (scrollTarget < 0) scrollbar.setCurrentScroll(offset);
                    if (rows.isEmpty()) selectedRow = new CompoundTag();
                    else {
                        for (int index = 0; index < rows.size(); index++) {
                            var row = rows.getCompoundOrEmpty(index);
                            if (row.getIntOr("index", 0) != selected) continue;
                            if (follow || selectedRow.isEmpty() || selectedRow.getIntOr("index", 0) != selected) select(row);
                            else selectedRow = row;
                            break;
                        }
                    }
                }
            } catch (com.mojang.brigadier.exceptions.CommandSyntaxException ignored) { return; }
        }
        scrollbar.tick();
        if (ready() && scrollTarget >= 0) {
            int position = scrollTarget;
            scrollTarget = -1;
            if (position != offset) {
                follow = false;
                menu.smart(Edit.page(version, selected, position, "", reverse, query, ++requestId));
            }
        }
        updateControls();
        String pattern = idField.getValue();
        String tagKey = keyType.getId() + "/" + pattern + "/" + epoch;
        if (idField.visible && !lastTag.equals(tagKey)) {
            lastTag = tagKey;
            tagHint = "";
            if (!pattern.startsWith("#")) return;
            pattern = pattern.substring(1);
            if (!com.moakiee.thunderbolt.core.util.FastWildcardMatcher.isValidPattern(pattern)) {
                tagHint = text("invalid").getString();
                return;
            }
            var matcher = com.moakiee.thunderbolt.core.util.FastWildcardMatcher.compile(List.of(pattern));
            var tags = keyType.getTagNames().map(name -> name.location().toString()).filter(matcher::matches).toList();
            tagHint = text("tags", tags.size(), tags.isEmpty() ? "" : tags.getFirst()).getString();
        }
    }

    private void drawEditor(GuiGraphicsExtractor graphics) {
        var row = selection();
        if (row.isEmpty()) return;
        String title = newRule ? "newCondition" : selected == 0 ? "root"
                : editingLogic() ? "change" : tab.equals("logic") ? "combine" : "editCondition";
        line(graphics, 153, 34, 124, text(title), INK_ACCENT, false);
        if (scope.visible) {
            line(graphics, 153, 78, 30, text("keyType"), ink, false);
            line(graphics, 153, 118, 123, text("tagExample"), INK_MUTED, false);
        } else if (path.visible) {
            if (!value.visible) centered(graphics, 211, 100, 67, text("noValue"), INK_MUTED, false);
            line(graphics, 153, 118, 123, text("keyPath"), INK_MUTED, false);
        } else if (editingLogic()) {
            centered(graphics, 152, 55, 125, logicTip(row.getStringOr("kind", "")), ink, false);
        } else if (logicButtons[0].visible) {
            for (int index = 0; index < LOGIC.length; index++) {
                int top = 103 + index * 18;
                line(graphics, 154, top, 23, text(LOGIC[index]), INK_ACCENT, false);
                line(graphics, 181, top, 97, logicTip(LOGIC[index]), ink, false);
            }
        } else if (selected == 0) {
            centered(graphics, 152, 65, 125, text("rootFull"), ink, false);
            centered(graphics, 152, 79, 125, text("rootGuide"), INK_MUTED, false);
        }
        if (remove.visible || cancel.visible) rule(graphics, 151, 159, 127);
        if (remove.visible) line(graphics, 153, 170, 77, text("dragNode"), INK_MUTED, false);
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor g, int mx, int my, float t) {
        super.extractBackground(g, mx, my, t);
        GuiSprite.COMMON_SEPARATOR_V.draw(g, x + 147, y + 30, 2, 152);
        drawEditor(g);
        centered(g, 70, 34, 75, text("conditions", data.getIntOr("leaves", 0)), INK_MUTED, false);
        inset(g, 8, 166, 137, 16);
        var summary = text("nodes", data.getIntOr("total", 0)).copy();
        if (scrollbar.visible) summary.append(" · ").append(text("treeRows", offset + 1, offset + rows.size()));
        centered(g, 8, 170, 137, summary, ink, false);

        rule(g, 8, 185, panelWidth - 16);
        inset(g, 8, 189, 270, 16);
        var slot = target();
        drawAe2Slot(g, slot.getX(), slot.getY(), slot.contains(mx, my), sample != null);
        if (sample != null) g.item(sample.wrapForDisplayOrFilter(), slot.getX() + 1, slot.getY() + 1);
        inset(g, 83, 209, 88, 16);
        line(g, 87, 213, 80, sample == null ? text("emptySample") : sample.getDisplayName(), sample == null ? INK_MUTED : ink, false);
        if (!takeId.visible && !pickPath.visible) centered(g, 174, 213, 104, text("sampleUse"), INK_MUTED, false);
        var row = selection();
        if (dragging) {
            int position = my - y - TREE_TOP;
            String drop = inTree(mx, my) && position / ROW_HEIGHT < rows.size() ? placement(rows.getCompoundOrEmpty(position / ROW_HEIGHT), position % ROW_HEIGHT) : "";
            line(g, 13, 193, 260, text(drop.isEmpty() ? "dragCancel" : "drop_" + drop), drop.isEmpty() ? INK_WARN : INK_GOOD, false);
        } else if (confirm) {
            line(g, 13, 193, 260, text(row.getBooleanOr("clears", false) ? "emptyRule" : "deleteBranch"), INK_WARN, false);
        } else if (menu.invalid() || data.getBooleanOr("invalid", false)) {
            line(g, 13, 193, 260, text("invalid"), INK_BAD, false);
        } else if (row.getStringOr("kind", "").equals("legacy") && mode == Mode.NODE) {
            line(g, 13, 193, 260, text("legacyTip"), INK_WARN, false);
        } else if (idField.visible) {
            line(g, 13, 193, 260, tagHint.isEmpty() ? text("idHint") : Component.literal(tagHint), INK_ACCENT, false);
        } else if (path.visible) {
            line(g, 13, 193, 260, text("pathExample"), INK_ACCENT, false);
        } else {
            line(g, 13, 193, 260, text("ignoreEmpty"), INK_MUTED, false);
        }
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
        super.extractRenderState(graphics, mouseX, mouseY, partialTick);
        tree(graphics, mouseX, mouseY);
        if (target().contains(mouseX, mouseY)) {
            var lines = new ArrayList<Component>();
            if (sample != null) {
                lines.add(tipTitle(sample.getDisplayName()));
                lines.add(tipInfo(Component.literal(sample.getId().toString())));
            }
            lines.add(tipHint(text("markHelp")));
            lines.add(tipHint(text("markHint")));
            graphics.setComponentTooltipForNextFrame(font, lines, mouseX, mouseY);
        }
    }
}
