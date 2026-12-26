package com.moakiee.ae2lt.client.tianshu;

import appeng.api.stacks.*;
import appeng.client.gui.widgets.AECheckbox;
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
    private static final int PAGE = SmartFilterEditor.PAGE_SIZE;

    private final SmartFilterEditor.View menu;
    private int offset, selected = -1, group, kind, op, slot = -1, choice, version = -1;
    private boolean fluid, reverse, confirm;
    private String lastTag = "", query = "", previous = "", tagHint = "";
    private int epoch = -1;
    private ItemStack seen = ItemStack.EMPTY;
    private AETextField search, field, value;
    private CompoundTag data = new CompoundTag();
    private ListTag rows = new ListTag();
    private String preview = "";
    private AEKey networkSample;
    private int[] groups = {}, counts = {};
    private boolean collapsed, choosing;
    private String pendingAction = "";
    private int actionGroup = -1;
    private int first;
    private AECheckbox inverseBox;
    private PanelButton prev, next, add, replace, remove, compare, newGroup;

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

    private void request() {
        confirm = false;
        selected = -1;
        version = menu.revision();
        epoch = SmartFilterItem.epoch();
        previous = "";
        menu.smart(new SmartFilterEditor.Edit(version, "page", offset, group, slot, "", reverse, query, "", ""));
    }

    private void edit(String action) {
        if (!ready()) return;
        actionGroup = -1;
        pendingAction = "";
        if ((action.equals("removeGroup") || action.equals("remove") && data.getInt("total") == 1) && !confirm) {
            confirm = true;
            return;
        }
        confirm = false;
        if (action.equals("add") || action.equals("removeGroup")) {
            pendingAction = action;
            actionGroup = group;
        }
        menu.smart(new SmartFilterEditor.Edit(version, action, selected, group, slot, kind == 0 ? "sample" : TYPES[kind],
                fluid, kind == 0 ? "" : field.getValue(), kind < 3 ? "" : OPS[op], hasValue() ? value.getValue() : ""));
    }

    private boolean ready() {
        return version == menu.revision() && data.contains("version") && version == data.getInt("version")
                && data.getInt("group") == group && data.getInt("offset") == offset && data.getInt("slot") == slot
                && data.getBoolean("reverse") == reverse && query.equals(data.getString("query"));
    }

    private boolean hasValue() { return kind >= 3 && op >= 3 && op <= 7; }

    private void find() {
        query = query.isEmpty() ? search.getValue().strip() : "";
        if (query.isEmpty()) search.setValue("");
        first = offset = 0;
        collapsed = false;
        request();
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
                () -> { reverse = !reverse; offset = first = 0; request(); });

        inverseBox = checkbox(10, 32, 58, text("inverse"), data.getBoolean("inverse"), () -> edit("inverse"));
        button(70, 30, 75, 16, this::fuzzyLabel, () -> edit("fuzzy"))
                .accent(() -> data.getString("fuzzy").isEmpty() ? null : GuiSprite.COMMON_ACCENT_SKY);
        button(151, 30, 61, 16, () -> text("outer", text(data.getBoolean("all") ? "and" : "or")), () -> edit("all"))
                .accent(() -> data.getBoolean("all") ? GuiSprite.COMMON_ACCENT_BLUE : null);
        newGroup = button(214, 30, 64, 16, () -> text("newGroup"), () -> {
            group = data.getInt("free");
            query = "";
            search.setValue("");
            offset = 0;
            int insertion = Math.max(0, -Arrays.binarySearch(groups, group) - 1);
            first = insertion / PAGE * PAGE;
            collapsed = false;
            request();
        });

        button(151, 50, 61, 16, () -> text("group", group + 1), () -> { collapsed = !collapsed; first = offset = 0; request(); });
        button(214, 50, 64, 16, () -> text("inner", text(data.getBoolean("and") ? "and" : "or")), () -> edit("and"))
                .accent(() -> data.getBoolean("and") ? GuiSprite.COMMON_ACCENT_BLUE : null);
        button(151, 69, 51, 16, () -> text(fluid ? "fluid" : "itemType"), () -> { fluid = !fluid; choice = 0; })
                .accent(() -> fluid ? GuiSprite.COMMON_ACCENT_SKY : null);
        button(204, 69, 74, 16, () -> text(TYPES[kind]), () -> {
            kind = Math.floorMod(kind + (hasShiftDown() ? -1 : 1), TYPES.length);
            choice = 0;
        }).tip(() -> List.of(
                tipTitle(text(TYPES[kind])),
                tipHint(Component.literal("Shift + ").append(text("clickLeft")).append(" · ").append(text("reverseCycle")))));
        field = field(151, 89, 126, "", 160);
        field.setPlaceholder(text("field"));
        compare = button(151, 106, 58, 16, () -> text(OPS[op]),
                () -> op = Math.floorMod(op + (hasShiftDown() ? -1 : 1), OPS.length))
                .tip(() -> compare.active ? List.of(
                        tipTitle(text(OPS[op])),
                        tipHint(Component.literal("Shift + ").append(text("clickLeft")).append(" · ").append(text("reverseCycle"))))
                        : List.of());
        value = field(211, 108, 67, "", 192);
        value.setPlaceholder(Component.literal("—").withColor(0x6D7088));

        button(151, 126, 70, 16,
                () -> slot == -2 ? Component.literal("ME") : slot == -1 ? text("pickSample") : text("choose", slot + 1),
                () -> choosing = true);
        button(223, 126, 55, 16, () -> text("derive"), this::derive);

        add = button(151, 146, 47, 16, () -> text("addNode"), () -> edit("add"))
                .accent(() -> GuiSprite.COMMON_ACCENT_EMERALD);
        replace = button(200, 146, 37, 16, () -> text("replace"), () -> edit("replace"));
        remove = button(239, 146, 39, 16, () -> text(confirm ? "confirm" : "removeRule"),
                () -> edit(selected < 0 ? "removeGroup" : "remove"))
                .accent(() -> confirm ? GuiSprite.COMMON_ACCENT_RED : null)
                .tip(() -> remove.active ? List.of(tipTitle(text(selected < 0 ? "delGroup" : "removeRule"))) : List.of());

        prev = button(8, 168, 21, 16, () -> Component.literal("<"), () -> move(-1));
        next = button(124, 168, 21, 16, () -> Component.literal(">"), () -> move(1));
        button(151, 166, 127, 16, () -> text("newNode"), () -> {
            selected = -1;
            confirm = false;
            field.setValue("");
            value.setValue("");
            collapsed = false;
        });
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
        if (key == org.lwjgl.glfw.GLFW.GLFW_KEY_ENTER && search.isFocused()) { find(); return true; }
        return super.keyPressed(key, scan, mods);
    }

    private int branch() { return Arrays.binarySearch(groups, group); }
    private int childrenCount() { return collapsed || branch() < 0 ? 0 : data.getInt("matches"); }
    private int treeSize() { return groups.length + childrenCount(); }

    private void move(int direction) {
        int start = Math.clamp(first + direction * PAGE, 0, Math.max(0, (treeSize() - 1) / PAGE * PAGE));
        int child = Math.max(0, start - branch() - 1);
        first = start;
        if (child != offset && childrenCount() > 0 && child < childrenCount()) {
            offset = child;
            request();
        }
    }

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
        if (mx >= x + 10 && mx < x + 28 && my >= y + 190 && my < y + 208) { choosing = true; return true; }
        if (!inTree(mx, my)) return super.mouseClicked(mx, my, button);
        if (!ready()) return true;
        int index = first + ((int) my - y - 49) / 16;
        int child = index - branch() - 1;
        if (child >= 0 && child < childrenCount()) {
            if (child >= offset && child < offset + rows.size()) select(child - offset);
        } else {
            int header = index <= branch() ? index : index - childrenCount();
            if (header < 0 || header >= groups.length) return true;
            collapsed = group == groups[header] && !collapsed;
            group = groups[header];
            first = header / PAGE * PAGE;
            offset = 0;
            request();
        }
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
        if (groups.length == 0) centered(g, 12, 98, 129, text("treeEmpty"), ink, false);
        int branch = branch(), count = childrenCount();
        List<Component> hover = null;
        for (int n = 0; n < PAGE && n + first < treeSize(); n++) {
            int index = first + n, child = index - branch - 1, top = y + 49 + n * 16;
            boolean leaf = child >= 0 && child < count;
            Component title;
            boolean active;
            int left = x + 14;
            if (leaf) {
                if (child < offset || child >= offset + rows.size()) continue;
                var row = rows.getCompound(child - offset);
                active = selected == row.getInt("index");
                var type = row.getString("kind");
                String raw = type.equals("sample") ? row.getString("id") : row.getString("field");
                String path = raw.startsWith("minecraft:") ? raw.substring(10) : raw;
                title = text(type.equals("sample") ? "sampleKey" : type).copy().append(" ").append(path);
                if (!row.getString("op").isEmpty()) {
                    var opPart = text(row.getString("op"));
                    var valPart = row.getString("value");
                    title = title.copy().append(" ").append(opPart);
                    if (!valPart.isEmpty()) title = title.copy().append(" " + valPart);
                }
                left += 8;
            } else {
                int header = index <= branch ? index : index - count;
                active = header == branch;
                title = Component.literal(active && !collapsed ? "▼ " : "▶ ")
                        .append(text("group", groups[header] + 1))
                        .append(" (" + counts[header] + ")");
                if (active) title = title.copy().append(" · ").append(text(data.getBoolean("and") ? "and" : "or"));
            }
            boolean over = !choosing && inTree(mx, my) && my >= top && my < top + 16;
            if (over) {
                GuiSprite.COMMON_ROW_HOVER.draw(g, x + 10, top, 133, 15);
            } else if (active) {
                GuiSprite.COMMON_ROW_SELECTED.draw(g, x + 10, top, 133, 15);
            } else {
                drawAe2Inset(g, x + 10, top, 133, 15);
            }
            GuiSprite bar = leaf
                    ? (active ? GuiSprite.COMMON_ACCENT_EMERALD : GuiSprite.COMMON_ACCENT_SKY)
                    : (active ? GuiSprite.COMMON_ACCENT_BLUE : GuiSprite.COMMON_ACCENT_GRAY);
            bar.draw(g, x + 10, top, 2, 15);

            String label = title.getString();
            int avail = x + 140 - left;
            if (font.width(label) > avail) label = font.plainSubstrByWidth(label, Math.max(0, avail - font.width("…"))) + "…";
            int textColor = (over || active) ? 0xff102840 : ink;
            g.drawString(font, label, left, top + 4, textColor, false);
            if (over) {
                if (leaf) {
                    var row = rows.getCompound(child - offset);
                    String detail = row.contains("id") ? row.getString("id") : row.getString("field");
                    var lines = new ArrayList<Component>(3);
                    lines.add(tipTitle(title));
                    if (!detail.isEmpty() && !title.getString().contains(detail)) {
                        lines.add(tipInfo(Component.literal(detail)));
                    }
                    lines.add(tipMuted(text(row.getBoolean("fluid") ? "fluid" : "itemType")));
                    hover = lines;
                } else {
                    hover = List.of(tipTitle(title), tipHint(text("treeTip")));
                }
            }
        }
        if (!choosing && hover != null) g.renderComponentTooltip(font, hover, mx, my);
    }

    private void select(int index) {
        var row = rows.getCompound(index);
        selected = row.getInt("index");
        confirm = false;
        fluid = row.getBoolean("fluid");
        kind = Math.max(0, Arrays.asList(TYPES).indexOf(row.getString("kind")));
        op = Math.max(0, Arrays.asList(OPS).indexOf(row.getString("op")));
        field.setValue(row.getString("field"));
        value.setValue(row.getString("value"));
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
            if (version != menu.revision() && actionGroup == group) {
                if ("add".equals(pendingAction)) {
                    collapsed = false;
                    if (!query.isEmpty()) {
                        query = "";
                        search.setValue("");
                        first = offset = 0;
                    } else {
                        first = reverse ? 0 : (Math.max(0, branch()) + 1 + data.getInt("matches")) / PAGE * PAGE;
                        offset = Math.max(0, first - branch() - 1);
                    }
                } else if ("removeGroup".equals(pendingAction)) {
                    offset = first = 0;
                    for (int id : groups) if (id != group) { group = id; break; }
                    collapsed = false;
                }
                actionGroup = -1;
                pendingAction = "";
            }
            seen = stack().copy();
            request();
        }
        if (!previous.equals(menu.page())) {
            previous = menu.page();
            try {
                var nextTag = TagParser.parseTag(previous);
                if (nextTag.getInt("version") == version && nextTag.getInt("offset") == offset && nextTag.getInt("group") == group
                        && nextTag.getString("query").equals(query) && nextTag.getBoolean("reverse") == reverse && nextTag.getInt("slot") == slot) {
                    data = nextTag;
                    rows = data.getList("rows", Tag.TAG_COMPOUND);
                    groups = data.getIntArray("groups");
                    counts = data.getIntArray("counts");
                    if (groups.length > 0 && branch() < 0) {
                        group = groups[0]; offset = first = 0; request();
                    } else {
                        first = Math.min(first, Math.max(0, (treeSize() - 1) / PAGE * PAGE));
                        int start = Math.max(0, first - branch() - 1);
                        if (childrenCount() > 0 && start < childrenCount() && offset != start) { offset = start; request(); }
                    }
                }
            } catch (com.mojang.brigadier.exceptions.CommandSyntaxException ignored) { return; }
        }
        if (inverseBox != null) inverseBox.setSelected(data.getBoolean("inverse"));
        compare.active = kind >= 3;
        boolean needValue = hasValue();
        value.setEditable(needValue);
        value.setPlaceholder(needValue ? text("value") : Component.literal("—").withColor(0x6D7088));
        prev.active = first > 0;
        next.active = first + PAGE < treeSize();
        newGroup.active = ready() && data.getInt("free") < 4096 && (data.getInt("matches") > 0 || !query.isEmpty());
        replace.active = ready() && selected >= 0;
        add.active = ready();
        remove.active = ready() && (selected >= 0 || query.isEmpty() && data.getInt("matches") > 0);
        preview = menu.invalid() || data.getBoolean("invalid") ? "invalid"
                : !data.contains("allow") ? "hint" : data.getBoolean("allow") ? "allow" : "reject";
        String pattern = field.getValue();
        String tagKey = kind + "/" + fluid + "/" + pattern + "/" + epoch;
        if (!tagKey.equals(lastTag) && kind == 2 && !pattern.isBlank()) {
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

    @Override
    public void renderBackground(GuiGraphics g, int mx, int my, float t) {
        super.renderBackground(g, mx, my, t);
        GuiSprite.COMMON_SEPARATOR_V.draw(g, x + 147, y + 48, 2, 135);
        inset(g, 31, 168, 91, 16);
        centered(g, 31, 172, 91,
                Component.literal((1 + first / PAGE) + "/" + Math.max(1, (treeSize() + PAGE - 1) / PAGE) + " · ")
                        .append(text("nodes", data.getInt("total"))),
                ink, false);

        rule(g, 8, 186, panelWidth - 16);
        boolean slotHover = !choosing && mx >= x + 10 && mx < x + 28 && my >= y + 190 && my < y + 208;
        drawAe2Slot(g, x + 10, y + 190, slotHover, false);
        if (!stack().isEmpty()) g.renderItem(stack(), x + 11, y + 191);

        inset(g, 31, 190, 247, 18);
        if (confirm) {
            line(g, 36, 195, 238, text(data.getInt("matches") == data.getInt("total") || selected >= 0 ? "emptyRule" : "groupWarn"),
                    INK_WARN, false);
        } else if (!tagHint.isEmpty() && field.isFocused()) {
            line(g, 36, 195, 238, Component.literal(tagHint), INK_ACCENT, false);
        } else if (kind == 1 && field.isFocused()) {
            line(g, 36, 195, 238, text("wild"), INK_MUTED, false);
        } else if (!preview.isEmpty()) {
            var result = text(preview).copy();
            int color = switch (preview) {
                case "allow" -> INK_GOOD;
                case "reject", "invalid" -> INK_BAD;
                default -> INK_MUTED;
            };
            if (data.contains("hit") && !preview.equals("invalid")) {
                result.append(" · ").append(text(data.getBoolean("hit") ? "hit" : "miss"));
            }
            line(g, 36, 195, 238, result, color, false);
        }
    }

    @Override
    public void render(GuiGraphics g, int mx, int my, float t) {
        super.render(g, mx, my, t);
        tree(g, mx, my);
        if (choosing) drawSamples(g, mx, my);
        else if (mx >= x + 10 && mx < x + 28 && my >= y + 190 && my < y + 208) {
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
