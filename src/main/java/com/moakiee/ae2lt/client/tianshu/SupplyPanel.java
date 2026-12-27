package com.moakiee.ae2lt.client.tianshu;

import appeng.api.stacks.AEItemKey;
import appeng.client.gui.widgets.AECheckbox;
import appeng.client.gui.widgets.AETextField;
import com.moakiee.ae2lt.client.gui.GuiSprite;
import com.moakiee.ae2lt.logic.tianshu.terminal.ExperienceBalance;
import com.moakiee.ae2lt.logic.tianshu.terminal.PersonalSupply;
import com.moakiee.ae2lt.menu.TianshuCraftingTermMenu;
import com.moakiee.ae2lt.menu.TianshuWirelessCraftingTermMenu;
import com.moakiee.ae2lt.registry.LiquidExperience;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.TagParser;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

public final class SupplyPanel extends TerminalPanel {
    private static final int GRID_X = 9;
    private static final int GRID_Y = 31;

    private final TianshuCraftingTermMenu menu;
    private int slot = -1, index, flags;
    private AETextField low, target, high;
    private String previous;
    private boolean xp;
    private PanelButton save, resume, master, prevPage, nextPage, once, toggle, drop;
    private AECheckbox pullBox, putBox, craftBox, barBox;
    private record Draft(String low, String target, String high, int flags, boolean loaded) {}
    private Draft itemDraft, xpDraft;
    private AEItemKey networkSample;
    private boolean loaded;
    private CompoundTag data = new CompoundTag();

    public SupplyPanel(TianshuCraftingTermMenu menu, AEItemKey sample) {
        this(menu);
        networkSample = sample;
        slot = -2;
    }

    public SupplyPanel(TianshuCraftingTermMenu menu) {
        super(menu, "supply", 286, 224);
        this.menu = menu;
        menu.supplyPage(0);
    }

    private int pageIndex() { return xp ? PersonalSupply.XP_PAGE : index; }

    private void switchRules() {
        var draft = new Draft(low.getValue(), target.getValue(), high.getValue(), flags, loaded);
        if (xp) xpDraft = draft;
        else itemDraft = draft;
        xp = !xp;
        data = new CompoundTag();
        menu.supplyPage(pageIndex());
        rebuildWidgets();
    }

    private boolean ready() {
        return data.contains("index") && data.getInt("index") == pageIndex() && !menu.supplyState.isEmpty();
    }

    private boolean online() {
        return ready() && data.getBoolean("online");
    }

    private Component waitingMessage() {
        return text(menu instanceof TianshuWirelessCraftingTermMenu || menu.getLinkStatus().connected()
                ? "syncRules" : "offline");
    }

    private boolean editingRule() {
        return slot == -1 && menu.getCarried().isEmpty() && data.contains("rule");
    }

    private void updateItemControls() {
        boolean selected = ready() && data.contains("rule");
        toggle.active = drop.active = selected;
        once.active = online();
        master.active = online() || ready() && data.getBoolean("active");
        save.active = ready() && (slot != -2 || online());
    }

    private boolean validXp() {
        int min = number(low), goal = number(target), max = number(high);
        return min >= 0 && goal >= 0 && max >= 0 && Math.max(goal, Math.max(min, max)) <= ExperienceBalance.MAX_LEVEL
                && ((flags & 1) == 0 || min <= goal) && ((flags & 2) == 0 || goal < max);
    }

    private boolean dirtyXp() {
        return flags != data.getInt("flags") || number(low) != data.getInt("low")
                || number(target) != data.getInt("target") || number(high) != data.getInt("high");
    }

    private int number(AETextField box) {
        try { return Integer.parseInt(box.getValue()); } catch (NumberFormatException ex) { return -1; }
    }

    private void edit(String op) {
        if (!ready() || op.equals("xp") && (!loaded || !validXp())) return;
        if (op.equals("drop")) {
            loaded = false;
            slot = -1;
        }
        menu.supply(new PersonalSupply.Edit(op, slot, number(low), number(target), number(high), flags, pageIndex(), data.getInt("revision")));
    }

    private PanelButton action(int left, int top, int w, String op) {
        return button(left, top, w, 16, () -> text(op), () -> edit(op));
    }

    private AECheckbox toggleBox(int left, int top, int w, int mask, String label) {
        return checkbox(left, top, w, text(label), (flags & mask) != 0, () -> {
            flags ^= mask;
            if (xp) updateXpControls();
        });
    }

    private void syncToggleBoxes() {
        if (pullBox != null) pullBox.setSelected((flags & 1) != 0);
        if (putBox != null) putBox.setSelected((flags & 2) != 0);
        if (craftBox != null) craftBox.setSelected((flags & 4) != 0);
        if (barBox != null) barBox.setSelected((flags & 8) != 0);
    }

    @Override
    protected void init() {
        super.init();
        previous = null;
        pullBox = putBox = craftBox = barBox = null;
        var draft = xp ? xpDraft : itemDraft;
        if (draft == null) draft = xp ? new Draft("25", "30", "35", 0, false) : new Draft("32", "64", "64", 17, false);
        loaded = draft.loaded();
        flags = draft.flags();

        tabButton(108, 7, 73, () -> text("itemRules"), () -> !xp, () -> { if (xp) switchRules(); }).active = xp;
        tabButton(183, 7, 73, () -> text("xpRules"), () -> xp, () -> { if (!xp) switchRules(); }).active = !xp;

        if (xp) {
            low = field(9, 102, 86, draft.low(), 5);
            target = field(100, 102, 86, draft.target(), 5);
            high = field(191, 102, 86, draft.high(), 5);
            for (var box : List.of(low, target, high)) {
                box.setFilter(value -> value.chars().allMatch(ch -> ch >= '0' && ch <= '9'));
            }
            pullBox = toggleBox(9, 123, 86, 1, "pull");
            widgetTip(pullBox, () -> List.of(
                    tipTitle(text("pull")),
                    tipInfo(text("xpPull", low.getValue(), target.getValue()))));
            putBox = toggleBox(191, 123, 86, 2, "put");
            widgetTip(putBox, () -> List.of(
                    tipTitle(text("put")),
                    tipInfo(text("xpPut", high.getValue(), target.getValue()))));
            master = button(9, 201, 86, 16, () -> text(data.getBoolean("active") ? "pause" : "enable"),
                    () -> edit(data.getBoolean("active") ? "pause" : "enable"))
                    .accent(() -> data.getBoolean("active") ? GuiSprite.COMMON_ACCENT_EMERALD : null);
            resume = button(100, 201, 86, 16, () -> text("resume"), () -> edit("resume"))
                    .accent(() -> GuiSprite.COMMON_ACCENT_AMBER);
            save = button(191, 201, 86, 16, () -> text(dirtyXp() ? "saveXP" : "saved"), () -> edit("xp"))
                    .accent(() -> dirtyXp() && validXp() ? GuiSprite.COMMON_ACCENT_BLUE : null);
            master.active = save.active = resume.active = resume.visible = false;
            return;
        }

        low = field(9, 127, 86, draft.low(), 5);
        target = field(100, 127, 86, draft.target(), 5);
        high = field(191, 127, 86, draft.high(), 5);
        for (var box : List.of(low, target, high)) {
            box.setFilter(value -> value.chars().allMatch(ch -> ch >= '0' && ch <= '9'));
        }
        pullBox = toggleBox(9, 145, 65, 1, "pull");
        putBox = toggleBox(77, 145, 65, 2, "put");
        craftBox = toggleBox(145, 145, 65, 4, "craft");
        barBox = toggleBox(213, 145, 64, 8, "bar");

        save = button(9, 164, 65, 16, () -> text(editingRule() ? "updateRule" : "item"),
                () -> edit(editingRule() ? "update" : "item"));
        toggle = button(77, 164, 65, 16,
                () -> text(data.getCompound("rule").getBoolean("hold") ? "resume" : "toggle"),
                () -> edit("toggle"))
                .accent(() -> data.getCompound("rule").getBoolean("hold") ? GuiSprite.COMMON_ACCENT_AMBER : null);
        drop = action(145, 164, 65, "drop");
        once = action(213, 164, 64, "once");

        prevPage = button(181, 35, 19, 16, () -> Component.literal("<"), () -> page(-1));
        nextPage = button(254, 35, 19, 16, () -> Component.literal(">"), () -> page(1));

        master = button(9, 201, 86, 16, () -> text(data.getBoolean("active") ? "pause" : "enable"),
                () -> edit(data.getBoolean("active") ? "pause" : "enable"))
                .accent(() -> data.getBoolean("active") ? GuiSprite.COMMON_ACCENT_EMERALD : null);
        action(100, 201, 86, "lock");
        button(191, 201, 86, 16, () -> text(data.getBoolean("bulkHeld") ? "bulkResume" : "clearBulk"),
                () -> edit(data.getBoolean("bulkHeld") ? "bulkResume" : "clearBulk"))
                .accent(() -> data.getBoolean("bulkHeld") ? GuiSprite.COMMON_ACCENT_AMBER
                        : data.getBoolean("bulk") ? GuiSprite.COMMON_ACCENT_BLUE : null);
        updateItemControls();
    }

    private void page(int by) {
        index = Math.clamp(index + by, 0, Math.max(0, data.getInt("size") - 1));
        slot = -1;
        loaded = false;
        previous = null;
        menu.supplyPage(index);
    }

    @Override
    public void onClose() {
        menu.supplyPage(-1);
        super.onClose();
    }

    private void updateXpControls() {
        boolean current = ready() && loaded;
        save.active = current && dirtyXp() && validXp();
        master.active = current && (data.getBoolean("active") || online() && !dirtyXp());
        resume.visible = current && data.getBoolean("hold");
        resume.active = resume.visible && !dirtyXp();
    }

    @Override
    public void tick() {
        super.tick();
        readState();
        if (xp) updateXpControls();
        else updateItemControls();
    }

    private void readState() {
        if (menu.supplyState.equals(previous)) return;
        previous = menu.supplyState;
        try { data = TagParser.parseTag(previous); }
        catch (com.mojang.brigadier.exceptions.CommandSyntaxException ignored) { data = new CompoundTag(); return; }
        if (!ready()) return;
        if (!xp && index > 0 && index >= data.getInt("size")) { page(-1); return; }
        var settings = xp ? data : data.getCompound("rule");
        if (!loaded && (xp || settings.contains("flags"))) {
            flags = settings.getInt("flags");
            low.setValue(Integer.toString(settings.getInt("low")));
            target.setValue(Integer.toString(settings.getInt("target")));
            high.setValue(Integer.toString(settings.getInt("high")));
            loaded = true;
        }
        if (!xp && editingRule()) flags = (flags & ~16) | (settings.getInt("flags") & 16);
        syncToggleBoxes();
    }

    private static int slotX(int i) {
        return GRID_X + (i % 9) * 18;
    }

    private static int slotY(int i) {
        return i < 9 ? GRID_Y + 58 : GRID_Y + (i / 9 - 1) * 18;
    }

    private int hoveredSlot(double mx, double my) {
        if (xp || mx < x + GRID_X || mx >= x + GRID_X + 162) return -1;
        int col = (int) (mx - x - GRID_X) / 18;
        if (my >= y + GRID_Y && my < y + GRID_Y + 54) {
            return 9 + ((int) (my - y - GRID_Y) / 18) * 9 + col;
        }
        if (my >= y + GRID_Y + 58 && my < y + GRID_Y + 76) {
            return col;
        }
        return -1;
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        int picked = hoveredSlot(mx, my);
        if (picked >= 0) {
            if (button == 1) {
                int previousSlot = slot;
                slot = picked;
                edit("lock");
                slot = previousSlot;
            } else {
                slot = slot == picked ? -1 : picked;
                flags = slot >= 0 || !data.contains("rule") ? flags | 16
                        : (flags & ~16) | (data.getCompound("rule").getInt("flags") & 16);
            }
            updateItemControls();
            return true;
        }
        return super.mouseClicked(mx, my, button);
    }

    private static int statusColor(String st, boolean enabled) {
        if (!enabled) return INK_MUTED;
        return switch (st) {
            case "done", "on", "ordered" -> INK_GOOD;
            case "waiting", "retry", "heldItem" -> INK_WARN;
            default -> INK_BAD;
        };
    }

    private static GuiSprite statusBar(String st, boolean enabled) {
        if (!enabled) return GuiSprite.COMMON_ACCENT_GRAY;
        return switch (st) {
            case "done", "on", "ordered" -> GuiSprite.COMMON_ACCENT_EMERALD;
            case "waiting", "retry", "heldItem" -> GuiSprite.COMMON_ACCENT_AMBER;
            default -> GuiSprite.COMMON_ACCENT_RED;
        };
    }

    @Override
    public void renderBackground(GuiGraphics g, int mx, int my, float t) {
        super.renderBackground(g, mx, my, t);
        var player = minecraft.player;
        if (xp) {
            inset(g, 9, 32, 268, 48);
            drawAe2Slot(g, x + 17, y + 47, false, false);
            g.renderItem(new ItemStack(Items.EXPERIENCE_BOTTLE), x + 18, y + 48);
            int level = player.experienceLevel;
            long points = ExperienceBalance.points(level, player.experienceProgress);
            var summary = level < 0 || level > ExperienceBalance.MAX_LEVEL
                    ? Component.literal(level + " Lv · " + points + " XP")
                    : text("points", level, points - ExperienceBalance.start(level), ExperienceBalance.capacity(level), points);
            line(g, 42, 39, 230, summary, ink, false);
            if (online()) line(g, 42, 52, 230, text("liquid", data.getLong("network")), INK_ACCENT, false);
            else line(g, 42, 52, 230, ready() ? text("editOffline") : waitingMessage(), INK_WARN, false);
            long min = -Math.max(0, data.getLong("deposit")) / LiquidExperience.MB;
            long max = Math.max(0, data.getLong("network")) / LiquidExperience.MB;
            long delta = Math.clamp(data.getLong("autoXp"), min, max);
            if (data.getBoolean("hold")) line(g, 42, 65, 230, text("held"), INK_WARN, false);
            else if (ready() && dirtyXp()) line(g, 42, 65, 230, text(validXp() ? "unsavedXP" : "thresholds"),
                    validXp() ? INK_WARN : INK_BAD, false);
            else if (online()) line(g, 42, 65, 230, text("quote", delta, delta * LiquidExperience.MB),
                    delta == 0 ? INK_MUTED : INK_GOOD, false);

            line(g, 9, 90, 86, text("xpLow"), ink, false);
            line(g, 100, 90, 86, text("xpGoal"), ink, false);
            line(g, 191, 90, 86, text("xpHigh"), ink, false);

            inset(g, 9, 146, 268, 42);
            boolean pullOn = (flags & 1) != 0;
            boolean putOn = (flags & 2) != 0;
            (pullOn ? GuiSprite.COMMON_ACCENT_EMERALD : GuiSprite.COMMON_ACCENT_GRAY).draw(g, x + 16, y + 153, 3, 10);
            line(g, 23, 154, 246, text("xpPull", low.getValue(), target.getValue()), pullOn ? INK_ACCENT : INK_MUTED, false);
            (putOn ? GuiSprite.COMMON_ACCENT_EMERALD : GuiSprite.COMMON_ACCENT_GRAY).draw(g, x + 16, y + 170, 3, 10);
            line(g, 23, 171, 246, text("xpPut", high.getValue(), target.getValue()), putOn ? INK_ACCENT : INK_MUTED, false);
            rule(g, 8, 195, panelWidth - 16);
            return;
        }

        int size = data.getInt("size");
        if (prevPage != null) prevPage.active = size > 1 && index > 0;
        if (nextPage != null) nextPage.active = size > 1 && index + 1 < size;

        drawAe2InventoryGrid(g, x + GRID_X, y + GRID_Y);
        int hovered = hoveredSlot(mx, my);
        long locks = data.getLong("locks");
        for (int i = 0; i < 36; i++) {
            int left = x + slotX(i);
            int top = y + slotY(i);
            var stack = player.getInventory().getItem(i);
            if (!stack.isEmpty()) {
                g.renderItem(stack, left + 1, top + 1);
                g.renderItemDecorations(font, stack, left + 1, top + 1);
            }
            if (i == hovered || i == slot) {
                g.pose().pushPose();
                g.pose().translate(0, 0, 200);
                drawSlotOverlay(g, left, top, i == hovered, i == slot);
                g.pose().popPose();
            }
            if ((locks & 1L << i) != 0) {
                g.pose().pushPose();
                g.pose().translate(0, 0, 250);
                GuiSprite.COMMON_ACCENT_RED.draw(g, left + 1, top + 1, 16, 2);
                g.pose().popPose();
            }
        }

        inset(g, 177, 31, 100, 76);
        centered(g, 202, 39, 50, Component.literal((size == 0 ? 0 : index + 1) + "/" + size), ink, false);
        divider(g, 181, 54, 92);
        var rule = data.getCompound("rule");
        if (!ready()) {
            centered(g, 181, 74, 92, waitingMessage(), INK_MUTED, false);
        } else if (size > 0) {
            String rawId = data.getString("name");
            var rl = ResourceLocation.tryParse(rawId);
            var ruleIcon = rl != null ? new ItemStack(BuiltInRegistries.ITEM.get(rl)) : ItemStack.EMPTY;
            int textX = 182;
            if (!ruleIcon.isEmpty()) {
                drawAe2Slot(g, x + 181, y + 59, false, false);
                g.renderItem(ruleIcon, x + 182, y + 60);
                textX = 202;
            }
            line(g, textX, 60, 273 - textX, Component.literal(rawId.replace("minecraft:", "")), ink, false);
            line(g, textX, 70, 273 - textX, text("count", data.getInt("count"), rule.getInt("last")), INK_MUTED, false);
            boolean enabled = (rule.getInt("flags") & 16) != 0;
            String st = !enabled ? "off" : rule.contains("status") ? rule.getString("status") : "on";
            statusBar(st, enabled).draw(g, x + 182, y + 88, 3, 10);
            line(g, 188, 89, 85, text(st), statusColor(st, enabled), false);
        } else {
            centered(g, 181, 74, 92, text("emptyRules"), INK_MUTED, false);
        }

        rule(g, 8, 111, panelWidth - 16);
        line(g, 9, 116, 86, text("low"), ink, false);
        line(g, 100, 116, 86, text("target"), ink, false);
        line(g, 191, 116, 86, text("high"), ink, false);

        inset(g, 9, 184, 268, 13);
        if (ready() && !online()) {
            line(g, 14, 187, 258, text(slot == -2 ? "sampleOffline" : "editOffline"), INK_WARN, false);
        } else if (slot == -2 && networkSample != null) {
            line(g, 14, 187, 258, Component.literal("ME · " + networkSample.getId()), INK_ACCENT, false);
        } else if (data.getInt("pendingCount") > 0) {
            line(g, 14, 187, 258, text("pending", data.getInt("pendingCount")), INK_WARN, false);
        } else if (size > 0 && slot < 0) {
            line(g, 14, 187, 258, text("plan", data.getLong("take"), data.getLong("give"), data.getLong("order")), INK_ACCENT, false);
        } else {
            boolean bulk = data.getBoolean("bulk");
            line(g, 14, 187, 258, text(bulk ? "bulk" : "sample"), bulk ? INK_GOOD : INK_MUTED, false);
        }
    }

    @Override
    public void render(GuiGraphics g, int mx, int my, float t) {
        super.render(g, mx, my, t);
        if (!xp) {
            int hovered = hoveredSlot(mx, my);
            if (hovered >= 0) {
                var stack = minecraft.player.getInventory().getItem(hovered);
                boolean locked = (data.getLong("locks") & 1L << hovered) != 0;
                var lines = new ArrayList<Component>(3);
                lines.add(tipTitle(stack.isEmpty() ? text("choose", hovered + 1) : stack.getHoverName()));
                if (locked) lines.add(tipError(text("lock")));
                lines.add(tipHint(text("clickLeft").copy().append(" ").append(text("selectSlot"))
                        .append(" · ").append(text("clickRight")).append(" ").append(text("lock"))));
                g.renderComponentTooltip(font, lines, mx, my);
            }
        }
    }
}
