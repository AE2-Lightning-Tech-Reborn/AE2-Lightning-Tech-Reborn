package com.moakiee.ae2lt.client.crafting;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;

import appeng.api.client.AEKeyRendering;
import appeng.api.stacks.AEKey;
import appeng.api.stacks.AmountFormat;
import appeng.api.stacks.GenericStack;
import appeng.client.gui.AEBaseScreen;
import appeng.client.gui.me.crafting.AbstractTableRenderer;
import appeng.core.localization.GuiText;
import appeng.menu.me.crafting.CraftingPlanSummaryEntry;

import com.moakiee.ae2lt.client.gui.AE2GuiPalette;
import com.moakiee.ae2lt.crafting.report.AutoLoopSummary;
import com.moakiee.ae2lt.crafting.report.MissingSeedSync;
import com.moakiee.ae2lt.crafting.report.UnencodedLoopSync;
import com.moakiee.thunderbolt.ae2.crafting.ExactPlanPresentation;
import org.jetbrains.annotations.Nullable;

/** AE2 plan cells fitted to the resizable AE2LT report texture. */
final class AE2LtCraftConfirmTableRenderer
        extends AbstractTableRenderer<CraftingPlanSummaryEntry> {
    private static final int LOOP_TEXT = 0x9A5800;
    private static final int LOOP_TINT = 0x33FFAA00;
    private static final int SEED_TEXT = 0x6A3FB5;
    private static final int SEED_TINT = 0x339966FF;
    private static final int AUTO_LOOP_TEXT = 0x0B7A75;
    private static final int AUTO_LOOP_TINT = 0x2622C7D6;

    private final Supplier<UnencodedLoopSync> unencodedLoops;
    private final Supplier<MissingSeedSync> missingSeeds;
    private final Supplier<AutoLoopSummary> autoLoops;

    AE2LtCraftConfirmTableRenderer(AEBaseScreen<?> screen, int rows,
            Supplier<UnencodedLoopSync> unencodedLoops, Supplier<MissingSeedSync> missingSeeds,
            Supplier<AutoLoopSummary> autoLoops) {
        super(screen, 9, 27, rows);
        this.unencodedLoops = unencodedLoops;
        this.missingSeeds = missingSeeds;
        this.autoLoops = autoLoops;
    }

    private boolean missingSeed(CraftingPlanSummaryEntry entry) {
        return entry.getMissingAmount() > 0 && missingSeeds.get().contains(entry.getWhat());
    }

    UnencodedLoopSync.Entry unencodedLoop(CraftingPlanSummaryEntry entry) {
        return entry.getMissingAmount() > 0 ? unencodedLoops.get().find(entry.getWhat()) : null;
    }

    private @Nullable AutoLoopSummary.Entry autoLoop(CraftingPlanSummaryEntry entry) {
        return entry.getCraftAmount() > 0 ? autoLoops.get().find(entry.getWhat()) : null;
    }

    @Override
    protected List<Component> getEntryDescription(CraftingPlanSummaryEntry entry) {
        var lines = describe(entry);
        if (unencodedLoop(entry) != null) {
            lines = new ArrayList<>(lines);
            int color = AE2GuiPalette.accent(screen.getStyle(), LOOP_TEXT);
            lines.add(Component.translatable("gui.ae2lt.crafting_report.unencoded_loop.short")
                    .withStyle(style -> style.withColor(color)));
        } else if (missingSeed(entry)) {
            lines = new ArrayList<>(lines);
            int color = AE2GuiPalette.accent(screen.getStyle(), SEED_TEXT);
            lines.add(Component.translatable("gui.ae2lt.crafting_report.missing_seed.short")
                    .withStyle(style -> style.withColor(color)));
        } else if (autoLoop(entry) != null) {
            lines = new ArrayList<>(lines);
            int color = AE2GuiPalette.accent(screen.getStyle(), AUTO_LOOP_TEXT);
            lines.add(Component.translatable("gui.ae2lt.crafting_report.auto_loop.short")
                    .withStyle(style -> style.withColor(color)));
        }
        return lines;
    }

    private List<Component> describe(CraftingPlanSummaryEntry entry) {
        var exact = ExactPlanPresentation.describe(entry, false);
        if (exact != null) return exact;
        List<Component> lines = new ArrayList<>(3);
        if (entry.getStoredAmount() > 0) {
            lines.add(GuiText.FromStorage.text(
                    entry.getWhat().formatAmount(entry.getStoredAmount(), AmountFormat.SLOT)));
        }
        if (entry.getMissingAmount() > 0) {
            lines.add(GuiText.Missing.text(
                    entry.getWhat().formatAmount(entry.getMissingAmount(), AmountFormat.SLOT)));
        }
        if (entry.getCraftAmount() > 0) {
            lines.add(GuiText.ToCraft.text(
                    entry.getWhat().formatAmount(entry.getCraftAmount(), AmountFormat.SLOT)));
        }
        return lines;
    }

    @Override
    protected AEKey getEntryStack(CraftingPlanSummaryEntry entry) {
        return entry.getWhat();
    }

    @Override
    protected List<Component> getEntryTooltip(CraftingPlanSummaryEntry entry) {
        var loop = unencodedLoop(entry);
        if (loop != null) return loopTooltip(entry, loop);
        var lines = tooltip(entry);
        if (missingSeed(entry)) {
            lines = new ArrayList<>(lines);
            lines.add(Component.translatable("gui.ae2lt.crafting_report.missing_seed.title")
                    .withStyle(ChatFormatting.LIGHT_PURPLE));
            lines.add(Component.translatable("gui.ae2lt.crafting_report.missing_seed.hint")
                    .withStyle(ChatFormatting.DARK_GRAY));
            return lines;
        }
        var auto = autoLoop(entry);
        if (auto != null) {
            return autoLoopTooltip(lines, autoLoops.get(), auto);
        }
        return lines;
    }

    private static List<Component> autoLoopTooltip(
            List<Component> baseLines, AutoLoopSummary summary, AutoLoopSummary.Entry auto) {
        var lines = new ArrayList<Component>(baseLines);
        int itemLines = lines.size();
        lines.add(Component.translatable("gui.ae2lt.auto_loop.toggle").withStyle(ChatFormatting.AQUA));
        lines.add(AE2LtCraftConfirmScreen.loopModeLine(summary, auto.cycles()));
        AE2LtCraftConfirmScreen.appendLoopRows(lines, "gui.ae2lt.auto_loop.seeds", auto.seeds(), true);
        AE2LtCraftConfirmScreen.appendLoopRows(lines, "gui.ae2lt.auto_loop.members", auto.members(), false);
        lines.add(itemLines, rule(lines, 180));
        return lines;
    }

    /** Item tooltip, then the shortage and the loop it needs, then how to open the loop graph. */
    private static List<Component> loopTooltip(CraftingPlanSummaryEntry entry, UnencodedLoopSync.Entry loop) {
        var lines = new ArrayList<Component>(AEKeyRendering.getTooltip(entry.getWhat()));
        int itemLines = lines.size();
        lines.add(Component.translatable(GuiText.Missing.getTranslationKey(),
                Component.literal(entry.getWhat().formatAmount(entry.getMissingAmount(), AmountFormat.FULL))
                        .withStyle(ChatFormatting.RED)).withStyle(ChatFormatting.GRAY));
        lines.add(Component.translatable("gui.ae2lt.crafting_report.unencoded_loop.title")
                .withStyle(ChatFormatting.GOLD));
        lines.add(Component.translatable("gui.ae2lt.crafting_report.unencoded_loop.involves",
                loop.first().members().size()).withStyle(ChatFormatting.DARK_GRAY));
        int detailEnd = lines.size();
        lines.add(Component.translatable("gui.ae2lt.crafting_report.unencoded_loop.open")
                .withStyle(ChatFormatting.GREEN));
        var rule = rule(lines, Integer.MAX_VALUE);
        lines.add(detailEnd, rule);
        lines.add(itemLines, rule);
        return lines;
    }

    /** Struck-through spaces as wide as the tooltip, the usual way to draw a divider in a text tooltip. */
    static Component rule(List<Component> lines, int maxWidth) {
        var font = Minecraft.getInstance().font;
        int width = 0;
        for (var line : lines) width = Math.max(width, font.width(line));
        int spaces = Math.max(1, Math.round(Math.min(width, maxWidth) / (float) Math.max(1, font.width(" "))));
        return Component.literal(" ".repeat(spaces))
                .withStyle(ChatFormatting.DARK_GRAY, ChatFormatting.STRIKETHROUGH);
    }

    static Component joinStacks(List<GenericStack> stacks) {
        MutableComponent result = Component.empty();
        for (int i = 0; i < stacks.size(); i++) {
            if (i > 0) result.append(" + ");
            var stack = stacks.get(i);
            result.append(stack.what().formatAmount(stack.amount(), AmountFormat.SLOT))
                    .append(" ").append(stack.what().getDisplayName());
        }
        return result;
    }

    private List<Component> tooltip(CraftingPlanSummaryEntry entry) {
        var exact = ExactPlanPresentation.describe(entry, true);
        if (exact != null) return exact;
        List<Component> lines = AEKeyRendering.getTooltip(entry.getWhat());
        if (entry.getStoredAmount() > 0) {
            lines.add(GuiText.FromStorage.text(
                    entry.getWhat().formatAmount(entry.getStoredAmount(), AmountFormat.FULL)));
        }
        if (entry.getMissingAmount() > 0) {
            lines.add(GuiText.Missing.text(
                    entry.getWhat().formatAmount(entry.getMissingAmount(), AmountFormat.FULL)));
        }
        if (entry.getCraftAmount() > 0) {
            lines.add(GuiText.ToCraft.text(
                    entry.getWhat().formatAmount(entry.getCraftAmount(), AmountFormat.FULL)));
        }
        return lines;
    }

    @Override
    protected int getEntryBackgroundColor(CraftingPlanSummaryEntry entry) {
        // Amber ("encode this loop"), violet ("refill seeds") and teal ("auto-loop") separate loop
        // states from genuinely absent materials. They are drawn under the text, since an overlay
        // would wash out the marker line.
        if (unencodedLoop(entry) != null) return LOOP_TINT;
        if (missingSeed(entry)) return SEED_TINT;
        return entry.getMissingAmount() == 0 && autoLoop(entry) != null ? AUTO_LOOP_TINT : 0;
    }

    @Override
    protected int getEntryOverlayColor(CraftingPlanSummaryEntry entry) {
        return entry.getMissingAmount() > 0 && unencodedLoop(entry) == null && !missingSeed(entry)
                ? 0x1AFF0000 : 0;
    }
}
