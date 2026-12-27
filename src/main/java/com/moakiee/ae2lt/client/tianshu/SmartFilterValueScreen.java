package com.moakiee.ae2lt.client.tianshu;

import appeng.api.stacks.AEKey;
import appeng.client.gui.widgets.AETextField;
import com.moakiee.ae2lt.client.gui.GuiSprite;
import com.moakiee.ae2lt.client.widgets.Ae2ScrollbarWidget;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;
import net.minecraft.client.gui.GuiGraphicsExtractor;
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
    private static final int LIST_TOP = 32;
    private static final int ROW_HEIGHT = 20;
    private final List<Choice> choices;
    private final Consumer<Choice> select;
    private List<Choice> results;
    private AETextField search;
    private Ae2ScrollbarWidget scrollbar;
    private int offset;

    SmartFilterValueScreen(AbstractContainerMenu owner, String title, List<Choice> choices, Consumer<Choice> select) {
        super(owner, title, 278, 201);
        this.choices = choices;
        this.results = choices;
        this.select = select;
    }

    @Override
    protected int titleMaxWidth(int titleX) {
        return 120 - titleX;
    }

    static List<Choice> tags(AEKey key) {
        return key.getType().getTagNames().filter(key::isTagged).map(tag -> "#" + tag.location())
                .filter(name -> name.length() <= 160).sorted().map(name -> new Choice(name, "", "")).toList();
    }

    static List<Choice> paths(AEKey key, HolderLookup.Provider registries) {
        var choices = new ArrayList<Choice>();
        collect(com.moakiee.ae2lt.item.SmartFilterItem.keyData(key, registries), "", 0, choices);
        return choices;
    }

    private static void collect(Tag tag, String path, int depth, List<Choice> choices) {
        if (path.length() > 160 || choices.size() >= 4096) return;
        if (depth > 0) {
            if (tag instanceof NumericTag number && Double.isFinite(number.doubleValue()))
                choices.add(new Choice(path, "number", number.box().toString()));
            else if (tag instanceof StringTag string && string.value().length() <= 192)
                choices.add(new Choice(path, "string", string.value()));
            else choices.add(new Choice(path, "exists", ""));
        }
        if (depth == 12) return;
        if (tag instanceof CompoundTag compound) {
            for (var name : compound.keySet().stream().sorted().toList()) {
                if (choices.size() >= 4096) break;
                if (name.isEmpty()) continue;
                String segment = name.replace("\\", "\\\\").replace(".", "\\.").replace("[", "\\[");
                collect(compound.get(name), path.isEmpty() ? segment : path + "." + segment, depth + 1, choices);
            }
        } else if (tag instanceof CollectionTag list) {
            for (int index = 0; index < list.size() && choices.size() < 4096; index++)
                collect(list.get(index), path + "[" + index + "]", depth + 1, choices);
        }
    }

    @Override protected void init() {
        super.init();
        search = field(124, 9, 126, search == null ? "" : search.getValue(), 160);
        search.setPlaceholder(text("ruleSearch"));
        scrollbar = addRenderableWidget(Ae2ScrollbarWidget.small(x + 263, y + 31, 141, results.size(), PAGE,
                offset, true, position -> offset = position));
        search.setResponder(raw -> {
            String query = raw.strip().toLowerCase(Locale.ROOT);
            results = query.isEmpty() ? choices : choices.stream().filter(choice ->
                    choice.field.toLowerCase(Locale.ROOT).contains(query) || choice.value.toLowerCase(Locale.ROOT).contains(query)).toList();
            offset = 0;
            syncScroll();
        });
        syncScroll();
        setFocused(search);
    }

    private void syncScroll() {
        int max = Math.max(0, results.size() - PAGE);
        offset = Math.clamp(offset, 0, max);
        scrollbar.visible = max > 0;
        scrollbar.setRange(0, max, 1);
        scrollbar.setCurrentScroll(offset);
    }

    private int rowWidth() {
        return scrollbar != null && scrollbar.visible ? 249 : 258;
    }

    private int hovered(double mouseX, double mouseY) {
        if (mouseX < x + 10 || mouseX >= x + 10 + rowWidth()
                || mouseY < y + LIST_TOP || mouseY >= y + LIST_TOP + PAGE * ROW_HEIGHT) return -1;
        int index = offset + ((int) mouseY - y - LIST_TOP) / ROW_HEIGHT;
        return index < results.size() ? index : -1;
    }

    @Override public void tick() {
        super.tick();
        if (scrollbar != null) scrollbar.tick();
    }

    @Override public boolean mouseScrolled(double mouseX, double mouseY, double deltaX, double deltaY) {
        if (scrollbar != null && scrollbar.visible && deltaY != 0) {
            scrollbar.handleScroll(deltaY);
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, deltaX, deltaY);
    }

    @Override public boolean mouseReleased(net.minecraft.client.input.MouseButtonEvent event) {
        double mouseX = event.x(), mouseY = event.y();
        int button = event.button();
        if (getFocused() == scrollbar && button == 0) {
            setDragging(false);
            setFocused(null);
            return scrollbar.mouseReleased(event);
        }
        return super.mouseReleased(event);
    }

    @Override public boolean mouseClicked(net.minecraft.client.input.MouseButtonEvent event, boolean doubleClick) {
        double mouseX = event.x(), mouseY = event.y();
        int button = event.button();
        int index = hovered(mouseX, mouseY);
        if (index < 0 || button != 0) return super.mouseClicked(event, doubleClick);
        var choice = results.get(index);
        onClose();
        select.accept(choice);
        return true;
    }

    @Override public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
        super.extractRenderState(graphics, mouseX, mouseY, partialTick);
        int width = rowWidth();
        int hover = hovered(mouseX, mouseY);
        panel(graphics, 8, 30, width + 4, 143);
        if (results.isEmpty()) centered(graphics, 10, 97, width, text("noSampleValues"), ink, false);
        for (int index = offset; index < Math.min(offset + PAGE, results.size()); index++) {
            int top = LIST_TOP + (index - offset) * ROW_HEIGHT;
            var choice = results.get(index);
            if (hover == index) GuiSprite.COMMON_ROW_HOVER.draw(graphics, x + 10, y + top, width, 19);
            else inset(graphics, 10, top, width, 19);
            boolean tag = choice.op.isEmpty();
            int fieldWidth = tag ? width - 8 : width - 81;
            line(graphics, 14, top + 5, fieldWidth, Component.literal(choice.field), ink, false);
            if (!tag) line(graphics, 14 + fieldWidth + 4, top + 5, 69, choice.op.equals("exists") ? text("exists")
                    : Component.literal("= " + choice.value), INK_ACCENT, false);
        }
        inset(graphics, 8, 177, 262, 16);
        int visibleEnd = Math.min(results.size(), offset + PAGE);
        Component summary = results.isEmpty() ? text("noSampleValues")
                : text("treeRows", offset + 1, visibleEnd).copy().append(" / " + results.size());
        centered(graphics, 8, 181, 262, summary, ink, false);
        if (hover >= 0) {
            var choice = results.get(hover);
            var tip = Component.literal(choice.field);
            if (!choice.op.isEmpty()) tip.append("\n").append(text(choice.op)).append(" " + choice.value);
            graphics.setTooltipForNextFrame(font, font.split(tip, Math.min(this.width - 32, 260)), mouseX, mouseY);
        }
    }
}
