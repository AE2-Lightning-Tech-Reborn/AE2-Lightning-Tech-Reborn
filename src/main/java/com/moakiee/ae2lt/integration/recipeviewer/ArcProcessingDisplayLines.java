package com.moakiee.ae2lt.integration.recipeviewer;

import com.moakiee.ae2lt.arc.engine.ArcProgram;
import com.moakiee.ae2lt.arc.recipe.ArcProcessingRecipe;
import com.moakiee.ae2lt.arc.recipe.ArcRecipeIndex;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.RecipeManager;

import java.util.*;
import java.util.stream.Collectors;

public final class ArcProcessingDisplayLines {
    public static final int WIDTH = 168, HEIGHT = 136;
    private static final int COLUMNS = 6;

    private ArcProcessingDisplayLines() {}

    public record Page(ResourceLocation id, ItemStack input, ItemStack output, List<Component> lines,
                       List<ArcProgram.Column> columns, String factoryWarning) {
        public static final int WARNING_LEFT = 128, WARNING_TOP = 4, WARNING_WIDTH = 40, WARNING_HEIGHT = 16;

        public int x(int index) { return WIDTH / 2 + (2 * index + 1 - columns.size()) * 13; }

        public List<Component> warningTooltip() {
            if (factoryWarning.isEmpty()) return List.of();
            var tooltip = new ArrayList<Component>();
            tooltip.add(label("factory_failure").withStyle(ChatFormatting.GOLD));
            var splitter = Minecraft.getInstance().font.getSplitter();
            for (var line : splitter.splitLines(factoryWarning, 220, Style.EMPTY)) {
                tooltip.add(Component.literal(line.getString()));
            }
            return tooltip;
        }

        public void draw(GuiGraphics graphics) {
            if (!factoryWarning.isEmpty()) {
                center(graphics, label("factory_warning"), WARNING_LEFT + WARNING_WIDTH / 2,
                        WARNING_TOP + 4, WARNING_WIDTH - 2, 0xA33216);
            }
            for (int i = 0; i < lines.size(); i++) {
                center(graphics, lines.get(i), WIDTH / 2, 23 + i * 11 - (i == 5 && !columns.isEmpty() ? 2 : 0), WIDTH - 4, i % 5 == 0 ? 0x215377 : 0x404040);
            }
            for (int i = 0; i < columns.size(); i++) {
                var col = columns.get(i);
                String action = col.keep() ? "keep" : col.output().equals(ArcProgram.AIR) ? "consume" : "change";
                center(graphics, label(action), x(i), 105, 24, 0x404040);
            }
        }
    }

    private static void center(GuiGraphics gui, Component line, int x, int y, int width, int color) {
        var font = Minecraft.getInstance().font;
        int w = font.width(line);
        float scale = Math.min(1f, width / (float) Math.max(1, w));
        gui.pose().pushPose();
        gui.pose().translate(x, y, 0);
        gui.pose().scale(scale, scale, 1);
        gui.drawString(font, line, -w / 2, 0, color, false);
        gui.pose().popPose();
    }

    public static ItemStack stack(ResourceLocation id) {
        return new ItemStack(BuiltInRegistries.ITEM.get(id));
    }

    public static List<Page> pages(RecipeManager manager) {
        var pages = new ArrayList<Page>();
        for (var recipe : ArcRecipeIndex.display(manager).all()) {
            if (recipe.program().scripted()) continue;
            int before = pages.size();
            for (var end : recipe.program().results().keySet()) addPages(pages, recipe, end);
            if (pages.size() == before) addPages(pages, recipe, null);
        }
        return List.copyOf(pages);
    }

    private record Step(String name, ArcProgram.Stage stage, ArcProgram.Transition transition) {}

    // Reverse reachability groups declared steps by result without enumerating routes through cycles.
    private static void addPages(List<Page> pages, ArcProcessingRecipe recipe, String end) {
        var p = recipe.program();
        var reachable = new HashSet<String>();
        if (end == null) reachable.addAll(p.states().keySet());
        else reachable.add(end);
        boolean changed;
        do {
            int size = reachable.size();
            p.states().forEach((name, stage) -> {
                if (reachable.contains(stage.timeout()) || stage.transitions().stream().anyMatch(t -> reachable.contains(t.next())))
                    reachable.add(name);
            });
            changed = reachable.size() != size;
        } while (changed);
        var steps = new ArrayList<Step>();
        p.states().forEach((name, stage) -> {
            if (!reachable.contains(name)) return;
            for (var t : stage.transitions()) {
                if (t.next() == null || reachable.contains(t.next())) steps.add(new Step(name, stage, t));
            }
        });
        var input = new ItemStack(recipe.resolveInputBlock());
        var output = end == null ? ItemStack.EMPTY : new ItemStack(BuiltInRegistries.BLOCK.get(p.results().get(end)));
        var id = recipe.id().withPrefix("/arc/").withSuffix("/" + new ArrayList<>(p.results().keySet()).indexOf(end) + "/");
        int page = 0;
        for (int i = 0; i < steps.size(); i++) {
            var step = steps.get(i);
            var lines = describe(step);
            var t = step.transition();
            if (!t.hasMaterials()) {
                if (i + 1 < steps.size() && !steps.get(i + 1).transition().hasMaterials())
                    lines.addAll(describe(steps.get(++i)));
                pages.add(new Page(id.withSuffix(Integer.toString(page++)), input, output, List.copyOf(lines), List.of(),
                        recipe.factory().warning()));
            } else {
                for (int g = 0; g <= t.groups().size(); g++) {
                    boolean outer = g == t.groups().size();
                    var cols = outer ? t.columns() : t.groups().get(g).columns();
                    for (int from = 0; from < cols.size(); from += COLUMNS) {
                        var part = new ArrayList<>(lines);
                        part.add(outer ? label("any") : label("group", g + 1, range(t.groups().get(g))));
                        pages.add(new Page(id.withSuffix(Integer.toString(page++)), input, output, List.copyOf(part),
                                List.copyOf(cols.subList(from, Math.min(from + COLUMNS, cols.size()))), recipe.factory().warning()));
                    }
                }
            }
        }
    }

    private static ArrayList<Component> describe(Step step) {
        var t = step.transition();
        var stage = step.stage();
        var lines = new ArrayList<Component>();
        lines.add(Component.literal(step.name() + " #" + (t.index() + 1) + " → ")
                .append(t.next() == null ? label("reset") : Component.literal(t.next())));
        if (t.kind() == ArcProgram.Kind.NORMAL) {
            var ranges = t.groups().stream().map(ArcProcessingDisplayLines::range).collect(Collectors.joining(" / "));
            lines.add(label(t.contains() ? "contains" : "exact", t.groups().size(), ranges));
        } else lines.add(label(t.kind() == ArcProgram.Kind.IDLE ? "idle" : "fallback"));
        lines.add(label(t.surge() ? "surge" : "ticks", t.ticks(), t.priority())
                .append(t.groups().stream().anyMatch(g -> g.perfect() > 0) ? "   MSE " + t.minMse() + "–" + (Double.isFinite(t.maxMse()) ? t.maxMse() : "∞") : ""));
        lines.add(t.groups().size() < 2 ? Component.empty()
                : t.axisHold() > 0 ? label("hold", t.axisHold()) : label("same"));
        lines.add(label("timeout", stage.maxHold(), stage.timeout()));
        return lines;
    }

    private static String range(ArcProgram.Group g) {
        return g.min() + "–" + g.max() + (g.perfect() == 0 ? "" : " (★" + g.perfect() + ")");
    }

    private static net.minecraft.network.chat.MutableComponent label(String key, Object... args) {
        return Component.translatable("jei.ae2lt.arc.step." + key, args);
    }
}
