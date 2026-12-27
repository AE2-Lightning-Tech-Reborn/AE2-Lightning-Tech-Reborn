package com.moakiee.ae2lt.client.tianshu;

import appeng.api.stacks.AEKey;
import appeng.client.gui.widgets.AETextField;
import com.moakiee.ae2lt.client.gui.GuiSprite;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CollectionTag;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NumericTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.inventory.AbstractContainerMenu;

final class SmartFilterValueScreen extends TerminalPanel {
    record Choice(String field, String op, String value) {}
    private static final int PAGE = 7;
    private final List<Choice> choices;
    private final Consumer<Choice> select;
    private List<Choice> results;
    private AETextField search;
    private PanelButton previous, next;
    private int offset;

    SmartFilterValueScreen(AbstractContainerMenu owner, String title, List<Choice> choices, Consumer<Choice> select) {
        super(owner, title, 278, 200);
        this.choices = choices;
        this.results = choices;
        this.select = select;
    }

    static List<Choice> tags(AEKey key) {
        return key.getType().getTagNames().filter(key::isTagged).map(tag -> "#" + tag.location())
                .filter(name -> name.length() <= 160).sorted().map(name -> new Choice(name, "", "")).toList();
    }

    static List<Choice> paths(AEKey key, HolderLookup.Provider registries) {
        var choices = new ArrayList<Choice>();
        collect(key.toTag(registries), "", 0, choices);
        return choices;
    }

    private static void collect(Tag tag, String path, int depth, List<Choice> choices) {
        if (path.length() > 160 || choices.size() >= 4096) return;
        if (depth > 0) {
            if (tag instanceof NumericTag number && Double.isFinite(number.getAsDouble()))
                choices.add(new Choice(path, "number", number.getAsNumber().toString()));
            else if (tag instanceof StringTag string && string.getAsString().length() <= 192)
                choices.add(new Choice(path, "string", string.getAsString()));
            else choices.add(new Choice(path, "exists", ""));
        }
        if (depth == 12) return;
        if (tag instanceof CompoundTag compound) {
            for (var name : compound.getAllKeys().stream().sorted().toList()) {
                if (choices.size() >= 4096) break;
                if (name.isEmpty()) continue;
                String segment = name.replace("\\", "\\\\").replace(".", "\\.").replace("[", "\\[");
                collect(compound.get(name), path.isEmpty() ? segment : path + "." + segment, depth + 1, choices);
            }
        } else if (tag instanceof CollectionTag<?> list) {
            for (int index = 0; index < list.size() && choices.size() < 4096; index++)
                collect(list.get(index), path + "[" + index + "]", depth + 1, choices);
        }
    }

    @Override protected void init() {
        super.init();
        search = field(118, 9, 126, search == null ? "" : search.getValue(), 160);
        search.setPlaceholder(text("ruleSearch"));
        previous = button(9, 176, 30, () -> Component.literal("<"), () -> move(-1));
        next = button(239, 176, 30, () -> Component.literal(">"), () -> move(1));
        search.setResponder(raw -> {
            String query = raw.strip().toLowerCase(Locale.ROOT);
            results = query.isEmpty() ? choices : choices.stream().filter(choice ->
                    choice.field.toLowerCase(Locale.ROOT).contains(query) || choice.value.toLowerCase(Locale.ROOT).contains(query)).toList();
            offset = 0;
            move(0);
        });
        move(0);
        setFocused(search);
    }

    private void move(int pages) {
        offset = Math.clamp(offset + pages * PAGE, 0, (results.size() - 1) / PAGE * PAGE);
        previous.active = offset > 0;
        next.active = offset + PAGE < results.size();
    }

    private int hovered(double mouseX, double mouseY) {
        if (mouseX < x + 9 || mouseX >= x + 269 || mouseY < y + 31 || mouseY >= y + 31 + PAGE * 20) return -1;
        int index = offset + ((int) mouseY - y - 31) / 20;
        return index < results.size() ? index : -1;
    }

    @Override public boolean mouseScrolled(double mouseX, double mouseY, double deltaX, double deltaY) {
        if (deltaY != 0) move(deltaY > 0 ? -1 : 1);
        return true;
    }

    @Override public boolean mouseClicked(double mouseX, double mouseY, int button) {
        int index = hovered(mouseX, mouseY);
        if (index < 0 || button != 0) return super.mouseClicked(mouseX, mouseY, button);
        var choice = results.get(index);
        onClose();
        select.accept(choice);
        return true;
    }

    @Override public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        super.render(graphics, mouseX, mouseY, partialTick);
        int hover = hovered(mouseX, mouseY);
        panel(graphics, 8, 30, 262, 142);
        if (results.isEmpty()) centered(graphics, 10, 96, 258, text("noSampleValues"), ink, false);
        for (int index = offset; index < Math.min(offset + PAGE, results.size()); index++) {
            int top = 31 + (index - offset) * 20;
            var choice = results.get(index);
            if (hover == index) GuiSprite.COMMON_ROW_HOVER.draw(graphics, x + 9, y + top, 260, 19);
            else inset(graphics, 9, top, 260, 19);
            boolean tag = choice.op.isEmpty();
            line(graphics, 13, top + 5, tag ? 252 : 179, Component.literal(choice.field), ink, false);
            if (!tag) line(graphics, 196, top + 5, 69, choice.op.equals("exists") ? text("exists")
                    : Component.literal("= " + choice.value), INK_ACCENT, false);
        }
        centered(graphics, 43, 180, 192, Component.literal((offset / PAGE + 1) + " / " + Math.max(1, (results.size() + PAGE - 1) / PAGE)), ink, false);
        if (hover >= 0) {
            var choice = results.get(hover);
            var tip = Component.literal(choice.field);
            if (!choice.op.isEmpty()) tip.append("\n").append(text(choice.op)).append(" " + choice.value);
            graphics.renderTooltip(font, font.split(tip, Math.min(width - 32, 260)), mouseX, mouseY);
        }
    }
}
