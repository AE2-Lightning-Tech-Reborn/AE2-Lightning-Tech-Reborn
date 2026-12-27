package com.moakiee.ae2lt.client.tianshu;

import appeng.api.stacks.*;
import appeng.client.gui.widgets.AETextField;
import com.moakiee.ae2lt.client.gui.GuiSprite;
import com.moakiee.ae2lt.item.*;
import com.moakiee.ae2lt.menu.*;
import com.moakiee.ae2lt.registry.ModItems;
import java.util.*;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.*;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;

public class SmartFilterPanel extends TerminalPanel {
    public static final class Hand extends SmartFilterPanel
            implements net.minecraft.client.gui.screens.inventory.MenuAccess<SmartFilterMenu> {
        public Hand(SmartFilterMenu menu, net.minecraft.world.entity.player.Inventory inventory, Component title) { super(menu); }
        @Override public SmartFilterMenu getMenu() { return (SmartFilterMenu) owner; }
        @Override public void onClose() { if (minecraft.player != null && minecraft.player.containerMenu == owner) minecraft.player.closeContainer(); }
    }

    private static final String[] TYPES = {"sampleKey", "id", "tag", "component", "nbt"};
    private static final String[] OPS = {"exists", "missing", "same", "number", "gt", "lt", "range", "string", "enchanted"};
    private static final String[] LOGIC = {"and", "or", "not"};
    private static final int PAGE = SmartFilterEditor.PAGE_SIZE;

    private final SmartFilterEditor.View menu;
    private int offset, selected, kind, op, slot = -1, choice, version = -1, requestId;
    private boolean fluid, reverse, confirm;
    private String lastTag = "", query = "", previous = "", tagHint = "";
    private int epoch = -1;
    private ItemStack seen = ItemStack.EMPTY;
    private AETextField search, field, value;
    private CompoundTag data = new CompoundTag();
    private ListTag rows = new ListTag();
    private String preview = "";
    private AEKey networkSample;
    private boolean choosing, follow;
    private enum Mode { NODE, ADD, WRAP }
    private Mode mode = Mode.NODE;
    private final PanelButton[] logicButtons = new PanelButton[LOGIC.length];
    private final PanelButton[] types = new PanelButton[TYPES.length];
    private PanelButton prev, next, add, apply, remove, compare, unwrap, parent, wrap, cancel, child, scope, read;
    private boolean form, newRule;

    public SmartFilterPanel(SmartFilterEditor.View menu, AEKey sample) {
        this(menu);
        networkSample = sample;
        slot = -2;
    }

    public SmartFilterPanel(SmartFilterEditor.View menu) {
        super((net.minecraft.world.inventory.AbstractContainerMenu) menu, "smart", 286, 214);
        this.menu = menu;
        headerIcon(new ItemStack(ModItems.SMART_FILTER.get()));
    }

    private void request() { request(""); }

    private void request(String mode) {
        confirm = false;
        if (mode.equals("focus") || mode.equals("follow")) this.mode = Mode.NODE;
        follow = mode.equals("follow") || mode.equals("focus");
        version = menu.revision();
        epoch = SmartFilterItem.epoch();
        menu.smart(SmartFilterEditor.Edit.page(version, selected, offset, slot, mode, reverse, query, ++requestId));
    }

    private CompoundTag selection() {
        for (int i = 0; i < rows.size(); i++) {
            var row = rows.getCompound(i);
            if (row.getInt("index") == selected) return row;
        }
        return new CompoundTag();
    }

    private void edit(String action, String type) {
        if (!ready()) return;
        if (action.equals("remove") && !confirm) {
            confirm = true;
            return;
        }
        confirm = false;
        menu.smart(new SmartFilterEditor.Edit(version, action, selected, 0, slot, type,
                fluid, kind == 0 ? "" : field.getValue(), kind < 3 ? "" : OPS[op], hasValue() ? value.getValue() : ""));
    }

    private boolean ready() {
        return version == menu.revision() && version == data.getInt("version")
                && Integer.toString(requestId).equals(data.getString("request"));
    }

    private boolean hasValue() { return kind >= 3 && op >= 3 && op <= 7; }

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

    private Component fuzzyLabel() {
        var mode = data.getString("fuzzy");
        if (mode.isEmpty()) return text("exact");
        if (mode.equals("IGNORE_ALL")) return text("allDamage");
        return Component.literal("≈ " + mode.replace("PERCENT_", "") + "%");
    }

    @Override
    protected void init() {
        super.init();
        search = field(116, 9, 76, query, 160);
        search.setPlaceholder(text("ruleSearch"));
        button(194, 7, 36, 16, () -> query.isEmpty() ? text("searchGo") : Component.literal("×"), this::find);
        button(232, 7, 25, 16, () -> Component.literal(reverse ? "↓" : "↑"),
                () -> { reverse = !reverse; request("focus"); });

        parent = button(8, 30, 60, () -> text("parent"), () -> {
            selected = selection().getInt("parent");
            request("focus");
        }).tip(() -> List.of(tipHint(text("parentTip"))));
        button(70, 30, 75, this::fuzzyLabel, () -> edit("fuzzy", ""))
                .accent(() -> data.getString("fuzzy").isEmpty() ? null : GuiSprite.COMMON_ACCENT_SKY);
        scope = button(219, 30, 59, () -> text(fluid ? "fluid" : "itemType"), () -> { fluid = !fluid; choice = 0; })
                .accent(() -> fluid ? GuiSprite.COMMON_ACCENT_SKY : null);
        for (int i = 0; i < TYPES.length; i++) {
            int index = i;
            types[i] = tabButton(151 + i * 26, 50, 23, () -> text(switch (index) {
                case 0 -> "keyTab";
                case 3 -> "componentTab";
                default -> TYPES[index];
            }), () -> kind == index, () -> {
                if (kind == index) return;
                kind = index;
                clearFields();
                updateControls();
            }).tip(() -> List.of(tipTitle(text(TYPES[index]))));
        }
        field = field(151, 74, 126, field == null ? "" : field.getValue(), 160);
        compare = button(151, 92, 58, () -> text(OPS[op]), () -> {
            op = Math.floorMod(op + (hasShiftDown() ? -1 : 1), OPS.length);
            updateControls();
        }).tip(() -> List.of(tipTitle(text(OPS[op])),
                tipHint(Component.literal("Shift + ").append(text("clickLeft")).append(" · ").append(text("reverseCycle")))));
        value = field(211, 94, 67, value == null ? "" : value.getValue(), 192);
        value.setPlaceholder(text("value"));
        read = button(151, 113, 127, () -> text("derive", text(TYPES[kind])), this::derive);
        apply = button(151, 137, 127, () -> text(newRule ? "addNode" : "replace"),
                () -> edit(newRule ? "add" : "replace", kind == 0 ? "sample" : TYPES[kind]))
                .accent(() -> apply.active ? GuiSprite.COMMON_ACCENT_EMERALD : null)
                .tip(() -> List.of(tipHint(text(newRule ? "addTip" : "replaceTip"))));

        // Only one set of operators can be on screen. Inserting a parent is a separate,
        // cancellable step, so an edit to the current operator cannot accidentally nest it.
        for (int i = 0; i < LOGIC.length; i++) {
            var type = LOGIC[i];
            logicButtons[i] = tabButton(151 + 43 * i, 50, 41, () -> text(type),
                    () -> mode != Mode.WRAP && selection().getString("kind").equals(type),
                    () -> edit(mode == Mode.WRAP ? "wrap" : "replace", type))
                    .tip(() -> List.of(tipTitle(text(mode == Mode.WRAP ? "wrapTip" : "changeTip", text(type))),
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
        wrap = button(151, 166, 80, () -> text("wrap"), () -> switchMode(Mode.WRAP));
        remove = button(233, 166, 45, () -> text(confirm ? "confirm" : "removeRule"), () -> edit("remove", ""))
                .accent(() -> confirm ? GuiSprite.COMMON_ACCENT_RED : null)
                .tip(() -> List.of(tipHint(text("removeTip"))));
        cancel = button(151, 166, 127, () -> Component.translatable("gui.cancel"), () -> switchMode(Mode.NODE));

        prev = button(8, 166, 21, () -> Component.literal("<"), () -> move(-1));
        next = button(124, 166, 21, () -> Component.literal(">"), () -> move(1));
        button(29, 190, 61, 18,
                () -> slot == -2 ? Component.literal("ME") : slot == -1 ? text("pickSample") : text("choose", slot + 1),
                () -> choosing = true).tip(() -> List.of(tipHint(text("pickSample"))));
        updateControls();
    }

    private void switchMode(Mode nextMode) {
        confirm = false;
        mode = nextMode;
        setFocused(null);
        updateControls();
    }

    private void clearFields() {
        choice = op = 0;
        field.setValue("");
        value.setValue("");
    }

    private static void show(net.minecraft.client.gui.components.AbstractWidget widget, boolean visible, boolean enabled) {
        widget.visible = visible;
        widget.active = visible && enabled;
        if (!visible && widget.isFocused()) widget.setFocused(false);
    }

    private void updateControls() {
        var row = selection();
        boolean active = ready() && !row.isEmpty();
        String type = row.getString("kind");
        boolean logic = SmartFilterTree.isLogic(type);
        int count = row.getInt("children");
        boolean branch = logic && !type.equals("not");
        boolean leaf = selected != 0 && !logic && !row.isEmpty();
        boolean normal = mode == Mode.NODE;
        newRule = mode == Mode.ADD || type.equals("root") && count == 0;
        form = !row.isEmpty() && (newRule || normal && leaf);

        prev.active = ready() && offset > 0;
        next.active = ready() && offset + PAGE < treeSize();
        parent.active = active && selected != 0;
        for (int i = 0; i < LOGIC.length; i++) {
            boolean allowed = mode == Mode.WRAP || !type.equals(LOGIC[i]) && (count == 1 || !LOGIC[i].equals("not"));
            show(logicButtons[i], mode == Mode.WRAP || normal && logic, active && allowed);
        }
        show(add, normal && branch, active);
        show(child, normal && count == 1 && !branch, active);
        show(unwrap, normal && logic && count == 1, active);
        show(wrap, normal && (logic || leaf), active);
        show(remove, wrap.visible, active);
        show(cancel, !normal, true);

        for (var button : types) show(button, form, active);
        show(scope, form && kind != 0, active);
        show(field, form && kind != 0, active);
        show(compare, form && kind >= 3, active);
        show(value, form && hasValue(), active);
        boolean sample = !stack().isEmpty();
        show(read, form && kind != 0 && sample, active);
        boolean complete = kind == 0 ? sample : !field.getValue().isBlank()
                && (kind < 3 || op != 2 || sample) && (!hasValue() || OPS[op].equals("string") || !value.getValue().isBlank());
        show(apply, form, active && complete);
        if (field.visible) field.setPlaceholder(text(switch (kind) {
            case 1 -> "idExample";
            case 2 -> "tagExample";
            case 3 -> "componentExample";
            default -> "field";
        }));
    }

    @Override protected boolean suppressButtonTooltips() { return choosing; }

    @Override
    public boolean charTyped(char ch, int mods) {
        return choosing || super.charTyped(ch, mods);
    }

    @Override
    public boolean keyPressed(int key, int scan, int mods) {
        if (choosing) {
            if (key == org.lwjgl.glfw.GLFW.GLFW_KEY_ESCAPE) choosing = false;
            return true;
        }
        if (key == org.lwjgl.glfw.GLFW.GLFW_KEY_ESCAPE && (mode != Mode.NODE || confirm)) {
            switchMode(Mode.NODE);
            return true;
        }
        if (key == org.lwjgl.glfw.GLFW.GLFW_KEY_ENTER && search.isFocused()) { find(); return true; }
        return super.keyPressed(key, scan, mods);
    }

    private int treeSize() { return data.getInt("matches"); }

    private void move(int direction) {
        if (!ready()) return;
        int start = Math.clamp(offset + direction * PAGE, 0, Math.max(0, (treeSize() - 1) / PAGE * PAGE));
        if (start != offset) {
            offset = start;
            mode = Mode.NODE;
            request();
        }
    }

    private static int indent(CompoundTag row) { return Math.min(9, row.getInt("depth")) * 7; }

    private boolean inTree(double mx, double my) {
        return mx >= x + 8 && mx < x + 145 && my >= y + 49 && my < y + 49 + 16 * PAGE;
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double dx, double dy) {
        if (choosing) return true;
        if (!inTree(mx, my) || dy == 0) return super.mouseScrolled(mx, my, dx, dy);
        move(dy > 0 ? -1 : 1);
        return true;
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        if (choosing) {
            choosing = false;
            int pick = hoveredSample(mx, my);
            if (pick != -3) {
                slot = pick;
                choice = 0;
                request();
            }
            return true;
        }
        if (mx >= x + 8 && mx < x + 26 && my >= y + 190 && my < y + 208) { choosing = true; return true; }
        if (!inTree(mx, my)) {
            updateControls();
            return super.mouseClicked(mx, my, button);
        }
        if (!ready()) return true;
        int index = ((int) my - y - 49) / 16;
        if (index >= rows.size()) return true;
        var row = rows.getCompound(index);
        setFocused(null);
        select(row);
        updateControls();
        if (row.getInt("children") > 0 && query.isEmpty()
                && (button == 1 || mx < x + 25 + indent(row))) request("fold");
        return true;
    }

    private int hoveredSample(double mx, double my) {
        if (mx >= x + 62 && mx < x + 224) {
            int col = (int) (mx - x - 62) / 18;
            if (my >= y + 79 && my < y + 133) return 9 + ((int) (my - y - 79) / 18) * 9 + col;
            if (my >= y + 137 && my < y + 155) return col;
        }
        if (my >= y + 57 && my < y + 75) {
            if (mx >= x + 62 && mx < x + 140) return -1;
            if (networkSample != null && mx >= x + 145 && mx < x + 224) return -2;
        }
        return -3;
    }

    private void drawSamples(GuiGraphics g, int mx, int my) {
        g.pose().pushPose();
        g.pose().translate(0, 0, 250);
        GuiSprite.COMMON_DIMMER.draw(g, 0, 0, width, height);
        GuiSprite.COMMON_FRAME.draw(g, x + 52, y + 26, 182, 140);
        g.renderItem(new ItemStack(ModItems.SMART_FILTER.get()), x + 60, y + 32);
        line(g, 79, 36, 128, text("pickSample"), ink, false);
        centered(g, 212, 36, 14, Component.literal("×"), INK_MUTED, false);
        rule(g, 58, 51, 170);
        line(g, 83, 62, 55, text("cursor"), ink, false);
        if (networkSample != null) line(g, 166, 62, 55, Component.literal("ME"), INK_ACCENT, false);

        int hovered = hoveredSample(mx, my);
        drawAe2Slot(g, x + 62, y + 57, hovered == -1, false);
        if (networkSample != null) drawAe2Slot(g, x + 145, y + 57, hovered == -2, false);
        drawAe2InventoryGrid(g, x + 62, y + 79);

        ItemStack hover = ItemStack.EMPTY;
        for (int i = networkSample == null ? -1 : -2; i < 36; i++) {
            int left = x + (i == -2 ? 145 : 62) + (i < 0 ? 0 : (i % 9) * 18);
            int top = y + (i < 0 ? 57 : i < 9 ? 137 : 79 + (i / 9 - 1) * 18);
            var item = i == -2 ? GenericStack.wrapInItemStack(networkSample, 1)
                    : i == -1 ? owner.getCarried() : minecraft.player.getInventory().getItem(i);
            if (i == hovered) {
                hover = item;
                if (i >= 0) drawSlotOverlay(g, left, top, true, false);
            }
            if (!item.isEmpty()) g.renderItem(item, left + 1, top + 1);
        }
        if (!hover.isEmpty()) g.renderTooltip(font, hover, mx, my);
        g.pose().popPose();
    }

    private void tree(GuiGraphics g, int mx, int my) {
        panel(g, 8, 48, 137, 116);
        if (rows.isEmpty()) centered(g, 12, 98, 129, text("treeEmpty"), ink, false);
        else if (data.getInt("total") == 0) {
            centered(g, 12, 81, 129, text("allowAll"), INK_ACCENT, false);
            centered(g, 12, 96, 129, text("startTree"), ink, false);
            centered(g, 12, 110, 129, text("startChild"), ink, false);
        } else if (data.getInt("total") == 1 && selected != 0) {
            centered(g, 12, 110, 129, text("startWrap"), ink, false);
        }
        List<Component> hover = null;
        for (int n = 0; n < rows.size(); n++) {
            var row = rows.getCompound(n);
            int top = y + 49 + n * 16;
            boolean active = selected == row.getInt("index");
            String type = row.getString("kind");
            boolean leaf = !type.equals("root") && !SmartFilterTree.isLogic(type);
            int left = x + 14 + indent(row);
            Component title;
            if (leaf) {
                String raw = type.equals("sample") ? row.getString("id") : row.getString("field");
                String path = raw.startsWith("minecraft:") ? raw.substring(10) : raw;
                title = text(type.equals("sample") ? "sampleKey" : type).copy().append(" ").append(path);
                if (!row.getString("op").isEmpty()) {
                    title = title.copy().append(" ").append(text(row.getString("op")));
                    if (!row.getString("value").isEmpty()) title = title.copy().append(" " + row.getString("value"));
                }
            } else {
                title = text(type);
                if (row.getInt("children") > 0) {
                    title = Component.literal(row.getBoolean("folded") ? "▶ " : "▼ ").append(title)
                            .append(" (" + row.getInt("children") + ")");
                }
            }
            boolean over = !choosing && inTree(mx, my) && my >= top && my < top + 16;
            if (over) GuiSprite.COMMON_ROW_HOVER.draw(g, x + 10, top, 133, 15);
            else if (active) GuiSprite.COMMON_ROW_SELECTED.draw(g, x + 10, top, 133, 15);
            else drawAe2Inset(g, x + 10, top, 133, 15);
            GuiSprite bar = leaf ? (active ? GuiSprite.COMMON_ACCENT_EMERALD : GuiSprite.COMMON_ACCENT_SKY)
                    : (active ? GuiSprite.COMMON_ACCENT_BLUE : GuiSprite.COMMON_ACCENT_GRAY);
            bar.draw(g, x + 10, top, 2, 15);
            String label = title.getString();
            int avail = x + 140 - left;
            if (row.contains("hit")) {
                boolean hit = row.getBoolean("hit");
                g.drawString(font, hit ? "✓" : "×", x + 131, top + 4, hit ? INK_GOOD : INK_BAD, false);
                avail -= 11;
            }
            if (font.width(label) > avail) label = font.plainSubstrByWidth(label, Math.max(0, avail - font.width("…"))) + "…";
            g.drawString(font, label, left, top + 4, (over || active) ? 0xff102840 : ink, false);
            if (over && (!active || font.width(title.getString()) > avail || hasShiftDown())) {
                hover = new ArrayList<>();
                hover.add(tipTitle(title));
                if (leaf) {
                    String detail = row.contains("id") ? row.getString("id") : row.getString("field");
                    if (!detail.isEmpty() && !title.getString().contains(detail)) hover.add(tipInfo(Component.literal(detail)));
                    hover.add(tipMuted(text(row.getBoolean("fluid") ? "fluid" : "itemType")));
                    hover.add(tipHint(text("leafTip")));
                } else {
                    hover.add(tipInfo(logicTip(type)));
                    if (row.getInt("children") > 0 && query.isEmpty()) hover.add(tipHint(text("treeTip")));
                }
                if (row.contains("hit")) hover.add(row.getBoolean("hit") ? tipGood(text("hit")) : tipError(text("miss")));
            }
        }
        if (!choosing && hover != null) g.renderComponentTooltip(font, hover, mx, my);
    }

    private void select(CompoundTag row) {
        selected = row.getInt("index");
        mode = Mode.NODE;
        confirm = false;
        if (selected == 0 || SmartFilterTree.isLogic(row.getString("kind"))) {
            clearFields();
            return;
        }
        fluid = row.getBoolean("fluid");
        kind = Math.max(0, Arrays.asList(TYPES).indexOf(row.getString("kind")));
        op = Math.max(0, Arrays.asList(OPS).indexOf(row.getString("op")));
        field.setValue(row.getString("field"));
        value.setValue(row.getString("value"));
        choice = 0;
    }

    private ItemStack stack() {
        return slot == -2 ? GenericStack.wrapInItemStack(networkSample, 1)
                : slot < 0 ? owner.getCarried() : minecraft.player.getInventory().getItem(slot);
    }

    private AEKey sample() {
        var wrapped = GenericStack.unwrapItemStack(stack());
        return wrapped == null ? AEItemKey.of(stack()) : wrapped.what();
    }

    private void derive() {
        var key = sample();
        if (key == null) return;
        fluid = key instanceof AEFluidKey;
        List<String> choices = new ArrayList<>();
        if (kind == 2) {
            var registry = fluid ? BuiltInRegistries.FLUID : BuiltInRegistries.ITEM;
            registry.getTagNames().filter(key::isTagged).forEach(t -> choices.add(t.location().toString()));
        } else if (kind == 3) {
            for (var type : BuiltInRegistries.DATA_COMPONENT_TYPE)
                if (key.get(type) != null) choices.add(BuiltInRegistries.DATA_COMPONENT_TYPE.getKey(type).toString());
        } else if (kind == 4) {
            var custom = key.get(net.minecraft.core.component.DataComponents.CUSTOM_DATA);
            if (custom != null) collect(custom.getUnsafe(), "", choices, 0);
        } else choices.add(key.getId().toString());
        if (!choices.isEmpty()) field.setValue(choices.get(Math.floorMod(choice++, choices.size())));
    }

    private static void collect(Tag t, String path, List<String> out, int depth) {
        if (depth > 12 || out.size() >= 512) return;
        if (!path.isEmpty()) out.add(path);
        if (t instanceof CompoundTag tag) for (String k : tag.getAllKeys()) {
            if (out.size() >= 512) break;
            var segment = k.replace("\\", "\\\\").replace(".", "\\.").replace("[", "\\[");
            collect(tag.get(k), path.isEmpty() ? segment : path + "." + segment, out, depth + 1);
        } else if (t instanceof ListTag list) for (int i = 0; i < list.size() && out.size() < 512; i++)
            collect(list.get(i), path + "[" + i + "]", out, depth + 1);
    }

    @Override
    public void tick() {
        super.tick();
        if (minecraft.player == null || minecraft.player.containerMenu != owner) return;
        if (owner instanceof TianshuCraftingTermMenu work && !(work.getCell().getItem() instanceof SmartFilterItem)) { onClose(); return; }
        if (version != menu.revision() || epoch != SmartFilterItem.epoch() || !ItemStack.isSameItemSameComponents(seen, stack())) {
            boolean changed = version != menu.revision();
            if (changed) {
                query = "";
                search.setValue("");
            }
            seen = stack().copy();
            request(changed ? "follow" : "");
        }
        if (!previous.equals(menu.page())) {
            previous = menu.page();
            try {
                var nextTag = TagParser.parseTag(previous);
                if (nextTag.getInt("version") == version && Integer.toString(requestId).equals(nextTag.getString("request"))
                        && nextTag.getString("query").equals(query) && nextTag.getBoolean("reverse") == reverse
                        && nextTag.getInt("slot") == slot) {
                    data = nextTag;
                    offset = data.getInt("offset");
                    selected = data.getInt("selected");
                    rows = data.getList("rows", Tag.TAG_COMPOUND);
                    if (!rows.isEmpty()) {
                        var current = selection();
                        var target = current.isEmpty() ? rows.getCompound(0) : current;
                        if (follow || target.getInt("index") != selected) select(target);
                    }
                }
            } catch (com.mojang.brigadier.exceptions.CommandSyntaxException ignored) { return; }
        }
        updateControls();
        preview = menu.invalid() || data.getBoolean("invalid") ? "invalid"
                : !data.contains("allow") ? "hint" : data.getBoolean("allow") ? "allow" : "reject";
        String pattern = field.getValue();
        String tagKey = kind + "/" + fluid + "/" + pattern + "/" + epoch;
        if (!tagKey.equals(lastTag) && field.visible && kind == 2 && !pattern.isBlank()) {
            lastTag = tagKey;
            if (pattern.startsWith("#")) pattern = pattern.substring(1);
            if (!com.moakiee.thunderbolt.core.util.FastWildcardMatcher.isValidPattern(pattern)) {
                tagHint = text("invalid").getString();
                return;
            }
            var matcher = com.moakiee.thunderbolt.core.util.FastWildcardMatcher.compile(List.of(pattern));
            var registry = fluid ? BuiltInRegistries.FLUID : BuiltInRegistries.ITEM;
            var tags = registry.getTagNames().map(t -> t.location().toString()).filter(matcher::matches).toList();
            tagHint = text("tags", tags.size(), tags.isEmpty() ? "" : tags.getFirst()).getString();
        } else if (!lastTag.equals(tagKey)) { lastTag = tagKey; tagHint = ""; }
    }

    private void drawEditor(GuiGraphics g) {
        var row = selection();
        if (row.isEmpty()) return;
        String type = row.getString("kind");
        String title = mode == Mode.WRAP ? "wrap" : form ? (newRule ? "newCondition" : "editCondition")
                : selected == 0 ? "root" : "change";
        line(g, 153, 34, scope.visible ? 64 : 124, text(title), INK_ACCENT, false);
        if (form) {
            if (kind == 0) {
                var key = sample();
                String saved = row.getString("id");
                centered(g, 152, 83, 125, key == null ? text("sampleHint") : text("sampleKey"), ink, false);
                if (key != null || !saved.isEmpty()) centered(g, 152, 99, 125,
                        Component.literal(key != null ? key.getId().toString() : saved), INK_MUTED, false);
            } else if (kind <= 2) {
                line(g, 153, 95, 123, text("wild"), INK_MUTED, false);
            } else if (!value.visible) {
                centered(g, 211, 96, 67, text(OPS[op].equals("same") ? "sampleKey" : "noValue"), INK_MUTED, false);
            }
        } else if (mode == Mode.WRAP) {
            for (int i = 0; i < LOGIC.length; i++) {
                int top = 82 + i * 21;
                line(g, 154, top, 23, text(LOGIC[i]), INK_ACCENT, false);
                line(g, 181, top, 97, logicTip(LOGIC[i]), ink, false);
            }
        } else if (selected == 0) {
            centered(g, 152, 65, 125, text("rootFull"), ink, false);
            centered(g, 152, 79, 125, text("rootGuide"), INK_MUTED, false);
        } else {
            centered(g, 152, 75, 125, logicTip(type), ink, false);
            centered(g, 152, 88, 125, text("childCount", row.getInt("children")), INK_MUTED, false);
        }
        if (wrap.visible || cancel.visible) rule(g, 151, 159, 127);
    }

    @Override
    public void renderBackground(GuiGraphics g, int mx, int my, float t) {
        super.renderBackground(g, mx, my, t);
        GuiSprite.COMMON_SEPARATOR_V.draw(g, x + 147, y + 30, 2, 152);
        drawEditor(g);
        inset(g, 31, 166, 91, 16);
        centered(g, 31, 170, 91,
                Component.literal((1 + offset / PAGE) + "/" + Math.max(1, (treeSize() + PAGE - 1) / PAGE) + " · ")
                        .append(text("nodes", data.getInt("total"))),
                ink, false);

        rule(g, 8, 185, panelWidth - 16);
        boolean slotHover = !choosing && mx >= x + 8 && mx < x + 26 && my >= y + 190 && my < y + 208;
        drawAe2Slot(g, x + 8, y + 190, slotHover, false);
        if (!stack().isEmpty()) g.renderItem(stack(), x + 9, y + 191);

        inset(g, 92, 190, 186, 18);
        if (confirm) {
            line(g, 96, 195, 178, text(selection().getBoolean("clears") ? "emptyRule" : "deleteBranch"),
                    INK_WARN, false);
        } else if (!tagHint.isEmpty() && field.isFocused()) {
            line(g, 96, 195, 178, Component.literal(tagHint), INK_ACCENT, false);
        } else if (!preview.isEmpty()) {
            var result = text(preview);
            int color = switch (preview) {
                case "allow" -> INK_GOOD;
                case "reject", "invalid" -> INK_BAD;
                default -> INK_MUTED;
            };
            var row = selection();
            if (selected != 0 && row.contains("hit") && !preview.equals("invalid")) {
                boolean hit = row.getBoolean("hit");
                centered(g, 93, 195, 88, result, color, false);
                GuiSprite.COMMON_SEPARATOR_V.draw(g, x + 181, y + 193, 2, 12);
                centered(g, 184, 195, 92, text(hit ? "hit" : "miss"), hit ? INK_GOOD : INK_BAD, false);
            } else line(g, 96, 195, 178, result, color, false);
        }
    }

    @Override
    public void render(GuiGraphics g, int mx, int my, float t) {
        super.render(g, mx, my, t);
        tree(g, mx, my);
        if (choosing) drawSamples(g, mx, my);
        else if (mx >= x + 8 && mx < x + 26 && my >= y + 190 && my < y + 208) {
            var item = stack();
            var lines = new ArrayList<Component>(3);
            lines.add(tipTitle(item.isEmpty() ? text("pickSample") : item.getHoverName()));
            if (preview.equals("allow")) lines.add(tipGood(text("allow")));
            else if (preview.equals("reject")) lines.add(tipError(text("reject")));
            lines.add(tipHint(text("pickSample")));
            g.renderComponentTooltip(font, lines, mx, my);
        }
    }
}
