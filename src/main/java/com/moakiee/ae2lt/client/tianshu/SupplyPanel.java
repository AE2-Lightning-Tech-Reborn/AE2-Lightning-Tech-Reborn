package com.moakiee.ae2lt.client.tianshu;

import appeng.api.stacks.AEItemKey;
import appeng.client.gui.widgets.AETextField;
import com.moakiee.ae2lt.client.gui.GuiSprite;
import com.moakiee.ae2lt.logic.tianshu.terminal.ExperienceBalance;
import com.moakiee.ae2lt.logic.tianshu.terminal.PersonalSupply;
import com.moakiee.ae2lt.menu.TianshuCraftingTermMenu;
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
    private static final int GRID_X = 11;
    private static final int GRID_Y = 33;

    private final TianshuCraftingTermMenu menu;
    private int slot = -1, index, flags;
    private AETextField low, target, high;
    private String previous;
    private boolean xp;
    private PanelButton save, resume, master, prevPage, nextPage;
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
        if (op.equals("drop")) loaded = false;
        menu.supply(new PersonalSupply.Edit(op, slot, number(low), number(target), number(high), flags, pageIndex(), data.getInt("revision")));
    }

    private PanelButton action(int left, int top, int w, String op) {
        return button(left, top, w, 16, () -> text(op), () -> edit(op));
    }

    private PanelButton toggle(int left, int top, int w, int mask, String label) {
        return button(left, top, w, 16, () -> text(label, text((flags & mask) == 0 ? "off" : "on")),
                () -> { flags ^= mask; if (xp) updateXpControls(); })
                .accent(() -> (flags & mask) != 0 ? GuiSprite.COMMON_ACCENT_GREEN : GuiSprite.COMMON_ACCENT_GRAY);
    }

    @Override
    protected void init() {
        super.init();
        previous = null;
        var draft = xp ? xpDraft : itemDraft;
        if (draft == null) draft = xp ? new Draft("25", "30", "35", 0, false) : new Draft("32", "64", "64", 17, false);
        loaded = draft.loaded();
        flags = draft.flags();

        tabButton(106, 8, 73, () -> text("itemRules"), () -> !xp, () -> { if (xp) switchRules(); }).active = xp;
        tabButton(181, 8, 73, () -> text("xpRules"), () -> xp, () -> { if (!xp) switchRules(); }).active = !xp;

        if (xp) {
            low = field(14, 104, 82, draft.low(), 5);
            target = field(102, 104, 82, draft.target(), 5);
            high = field(190, 104, 82, draft.high(), 5);
            for (var box : List.of(low, target, high)) {
                box.setFilter(value -> value.chars().allMatch(ch -> ch >= '0' && ch <= '9'));
            }
            toggle(14, 123, 127, 1, "pull")
                    .tip(() -> List.of(
                            tipTitle(text("pull", text((flags & 1) == 0 ? "off" : "on"))),
                            tipInfo(text("xpPull", low.getValue(), target.getValue()))));
            toggle(145, 123, 127, 2, "put")
                    .tip(() -> List.of(
                            tipTitle(text("put", text((flags & 2) == 0 ? "off" : "on"))),
                            tipInfo(text("xpPut", high.getValue(), target.getValue()))));
            master = button(8, 202, 88, 16, () -> text(data.getBoolean("active") ? "pause" : "enable"),
                    () -> edit(data.getBoolean("active") ? "pause" : "enable"))
                    .accent(() -> data.getBoolean("active") ? GuiSprite.COMMON_ACCENT_GREEN : GuiSprite.COMMON_ACCENT_GRAY);
            resume = button(100, 202, 86, 16, () -> text("resume"), () -> edit("resume"))
                    .accent(() -> GuiSprite.COMMON_ACCENT_AMBER);
            save = button(190, 202, 88, 16, () -> text(dirtyXp() ? "saveXP" : "saved"), () -> edit("xp"))
                    .accent(() -> dirtyXp() && validXp() ? GuiSprite.COMMON_ACCENT_BLUE : null);
            master.active = save.active = resume.active = resume.visible = false;
            return;
        }

        low = field(14, 126, 82, draft.low(), 5);
        target = field(102, 126, 82, draft.target(), 5);
        high = field(190, 126, 82, draft.high(), 5);
        for (var box : List.of(low, target, high)) {
            box.setFilter(value -> value.chars().allMatch(ch -> ch >= '0' && ch <= '9'));
        }
        toggle(14, 143, 62, 1, "pull");
        toggle(79, 143, 62, 2, "put");
        toggle(144, 143, 62, 4, "craft");
        toggle(209, 143, 63, 8, "bar");

        action(8, 168, 65, "item");
        button(76, 168, 65, 16,
                () -> text(data.getCompound("rule").getBoolean("hold") ? "resume" : "toggle"),
                () -> edit("toggle"))
                .accent(() -> data.getCompound("rule").getBoolean("hold") ? GuiSprite.COMMON_ACCENT_AMBER : null);
        action(144, 168, 65, "drop");
        action(212, 168, 66, "once");

        prevPage = button(184, 34, 20, 16, () -> Component.literal("<"), () -> page(-1));
        nextPage = button(254, 34, 20, 16, () -> Component.literal(">"), () -> page(1));

        master = button(8, 202, 88, 16, () -> text(data.getBoolean("active") ? "pause" : "enable"),
                () -> edit(data.getBoolean("active") ? "pause" : "enable"))
                .accent(() -> data.getBoolean("active") ? GuiSprite.COMMON_ACCENT_GREEN : GuiSprite.COMMON_ACCENT_GRAY);
        action(99, 202, 88, "lock");
        button(190, 202, 88, 16, () -> text(data.getBoolean("bulkHeld") ? "bulkResume" : "clearBulk"),
                () -> edit(data.getBoolean("bulkHeld") ? "bulkResume" : "clearBulk"))
                .accent(() -> data.getBoolean("bulkHeld") ? GuiSprite.COMMON_ACCENT_AMBER
                        : data.getBoolean("bulk") ? GuiSprite.COMMON_ACCENT_BLUE : null);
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
        master.active = current && (!dirtyXp() || data.getBoolean("active"));
        resume.visible = current && data.getBoolean("hold");
        resume.active = resume.visible && !dirtyXp();
    }

    @Override
    public void tick() {
        super.tick();
        if (menu.supplyState.equals(previous)) {
            if (xp) updateXpControls();
            return;
        }
        previous = menu.supplyState;
        try { data = TagParser.parseTag(previous); }
        catch (Exception ignored) { data = new CompoundTag(); if (xp) updateXpControls(); return; }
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
        if (xp) updateXpControls();
    }

    private int hoveredSlot(double mx, double my) {
        if (!xp && mx >= x + GRID_X && mx < x + GRID_X + 9 * 18 && my >= y + GRID_Y && my < y + GRID_Y + 4 * 18) {
            return ((int) (mx - x - GRID_X) / 18 + 9 * ((int) (my - y - GRID_Y) / 18 + 1)) % 36;
        }
        return -1;
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        int picked = hoveredSlot(mx, my);
        if (picked >= 0) {
            slot = picked;
            if (button == 1) edit("lock");
            else flags |= 16;
            return true;
        }
        return super.mouseClicked(mx, my, button);
    }

    private static int statusColor(String st, boolean enabled) {
        if (!enabled) return MUTED_ON_DARK;
        return switch (st) {
            case "done", "on", "ordered" -> GOOD_LIGHT;
            case "waiting", "retry", "heldItem" -> WARN_LIGHT;
            default -> BAD_LIGHT;
        };
    }

    private static GuiSprite statusBar(String st, boolean enabled) {
        if (!enabled) return GuiSprite.COMMON_ACCENT_GRAY;
        return switch (st) {
            case "done", "on", "ordered" -> GuiSprite.COMMON_ACCENT_GREEN;
            case "waiting", "retry", "heldItem" -> GuiSprite.COMMON_ACCENT_AMBER;
            default -> GuiSprite.COMMON_ACCENT_RED;
        };
    }

    @Override
    public void renderBackground(GuiGraphics g, int mx, int my, float t) {
        super.renderBackground(g, mx, my, t);
        var player = minecraft.player;
        if (xp) {
            well(g, 8, 32, 270, 48);
            GuiSprite.COMMON_SLOT.draw(g, x + 14, y + 47, 18, 18);
            g.renderItem(new ItemStack(Items.EXPERIENCE_BOTTLE), x + 15, y + 48);
            int level = player.experienceLevel;
            long points = ExperienceBalance.points(level, player.experienceProgress);
            var summary = level < 0 || level > ExperienceBalance.MAX_LEVEL
                    ? Component.literal(level + " Lv · " + points + " XP")
                    : text("points", level, points - ExperienceBalance.start(level), ExperienceBalance.capacity(level), points);
            line(g, 38, 37, 234, summary, LIGHT, true);
            line(g, 38, 51, 234, text("liquid", data.getLong("network")), AQUA_LIGHT, true);
            long min = -Math.max(0, data.getLong("deposit")) / LiquidExperience.MB;
            long max = Math.max(0, data.getLong("network")) / LiquidExperience.MB;
            long delta = Math.clamp(data.getLong("autoXp"), min, max);
            if (!ready()) line(g, 38, 65, 234, text("offline"), BAD_LIGHT, true);
            else if (data.getBoolean("hold")) line(g, 38, 65, 234, text("held"), WARN_LIGHT, true);
            else if (dirtyXp()) line(g, 38, 65, 234, text(validXp() ? "unsavedXP" : "thresholds"),
                    validXp() ? WARN_LIGHT : BAD_LIGHT, true);
            else line(g, 38, 65, 234, text("quote", delta, delta * LiquidExperience.MB),
                    delta == 0 ? MUTED_ON_DARK : GOOD_LIGHT, delta != 0);

            panel(g, 8, 86, 270, 108);
            line(g, 14, 92, 82, text("xpLow"), LIGHT, true);
            line(g, 102, 92, 82, text("xpGoal"), LIGHT, true);
            line(g, 190, 92, 82, text("xpHigh"), LIGHT, true);
            divider(g, 14, 145, 258);
            well(g, 14, 151, 258, 36);
            boolean pullOn = (flags & 1) != 0;
            boolean putOn = (flags & 2) != 0;
            (pullOn ? GuiSprite.COMMON_ACCENT_GREEN : GuiSprite.COMMON_ACCENT_GRAY).draw(g, x + 20, y + 157, 3, 10);
            line(g, 27, 158, 238, text("xpPull", low.getValue(), target.getValue()), pullOn ? AQUA_LIGHT : MUTED_ON_DARK, pullOn);
            (putOn ? GuiSprite.COMMON_ACCENT_GREEN : GuiSprite.COMMON_ACCENT_GRAY).draw(g, x + 20, y + 172, 3, 10);
            line(g, 27, 173, 238, text("xpPut", high.getValue(), target.getValue()), putOn ? AQUA_LIGHT : MUTED_ON_DARK, putOn);
            return;
        }

        int size = data.getInt("size");
        if (prevPage != null) prevPage.active = size > 1 && index > 0;
        if (nextPage != null) nextPage.active = size > 1 && index + 1 < size;

        panel(g, 8, 30, 168, 78);
        int hovered = hoveredSlot(mx, my);
        long locks = data.getLong("locks");
        for (int i = 0; i < 36; i++) {
            int left = x + GRID_X + (i % 9) * 18;
            int top = y + GRID_Y + (i / 9 + 3) % 4 * 18;
            if (i == slot) GuiSprite.COMMON_SLOT_SELECTED.draw(g, left - 1, top - 1, 20, 20);
            else (i == hovered ? GuiSprite.COMMON_SLOT_HOVER : GuiSprite.COMMON_SLOT).draw(g, left, top, 18, 18);
            var stack = player.getInventory().getItem(i);
            if (!stack.isEmpty()) {
                g.renderItem(stack, left + 1, top + 1);
                g.renderItemDecorations(font, stack, left + 1, top + 1);
            }
            if ((locks & 1L << i) != 0) {
                g.pose().pushPose();
                g.pose().translate(0, 0, 250);
                GuiSprite.COMMON_ACCENT_RED.draw(g, left + 1, top + 1, 16, 2);
                g.pose().popPose();
            }
        }

        panel(g, 180, 30, 98, 78);
        centered(g, 205, 38, 48, Component.literal((size == 0 ? 0 : index + 1) + "/" + size), LIGHT, true);
        divider(g, 184, 52, 90);
        var rule = data.getCompound("rule");
        if (menu.supplyState.isEmpty()) {
            centered(g, 184, 72, 90, text("offline"), BAD_LIGHT, true);
        } else if (size > 0) {
            String rawId = data.getString("name");
            var rl = ResourceLocation.tryParse(rawId);
            var ruleIcon = rl != null ? new ItemStack(BuiltInRegistries.ITEM.get(rl)) : ItemStack.EMPTY;
            int textX = 185;
            if (!ruleIcon.isEmpty()) {
                GuiSprite.COMMON_SLOT.draw(g, x + 184, y + 57, 18, 18);
                g.renderItem(ruleIcon, x + 185, y + 58);
                textX = 205;
            }
            line(g, textX, 58, 274 - textX, Component.literal(rawId.replace("minecraft:", "")), LIGHT, true);
            line(g, textX, 68, 274 - textX, text("count", data.getInt("count"), rule.getInt("last")), MUTED_ON_DARK, false);
            boolean enabled = (rule.getInt("flags") & 16) != 0;
            String st = !enabled ? "off" : rule.contains("status") ? rule.getString("status") : "on";
            statusBar(st, enabled).draw(g, x + 185, y + 86, 3, 10);
            line(g, 191, 87, 83, text(st), statusColor(st, enabled), true);
        } else {
            centered(g, 184, 72, 90, text("emptyRules"), MUTED_ON_DARK, false);
        }

        panel(g, 8, 112, 270, 52);
        line(g, 14, 115, 82, text("low"), LIGHT, true);
        line(g, 102, 115, 82, text("target"), LIGHT, true);
        line(g, 190, 115, 82, text("high"), LIGHT, true);

        well(g, 8, 186, 270, 13);
        if (slot == -2 && networkSample != null) {
            line(g, 14, 189, 258, Component.literal("ME · " + networkSample.getId()), AQUA_LIGHT, true);
        } else if (data.getInt("pendingCount") > 0) {
            line(g, 14, 189, 258, text("pending", data.getInt("pendingCount")), WARN_LIGHT, true);
        } else if (size > 0 && slot < 0) {
            line(g, 14, 189, 258, text("plan", data.getLong("take"), data.getLong("give"), data.getLong("order")), AQUA_LIGHT, true);
        } else {
            boolean bulk = data.getBoolean("bulk");
            line(g, 14, 189, 258, text(bulk ? "bulk" : "sample"), bulk ? GOOD_LIGHT : MUTED_ON_DARK, bulk);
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
