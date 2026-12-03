package com.moakiee.ae2lt.client.crafting;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

import net.minecraft.ChatFormatting;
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

import com.moakiee.ae2lt.crafting.report.UnencodedLoopSync;
import com.moakiee.thunderbolt.ae2.crafting.ExactPlanPresentation;

/** AE2 plan cells fitted to the resizable AE2LT report texture. */
final class AE2LtCraftConfirmTableRenderer
        extends AbstractTableRenderer<CraftingPlanSummaryEntry> {
    private static final int MAX_TOOLTIP_MEMBERS = 6;

    private final Supplier<UnencodedLoopSync> unencodedLoops;

    AE2LtCraftConfirmTableRenderer(AEBaseScreen<?> screen, int rows,
            Supplier<UnencodedLoopSync> unencodedLoops) {
        super(screen, 9, 27, rows);
        this.unencodedLoops = unencodedLoops;
    }

    UnencodedLoopSync.Entry unencodedLoop(CraftingPlanSummaryEntry entry) {
        return entry.getMissingAmount() > 0 ? unencodedLoops.get().find(entry.getWhat()) : null;
    }

    @Override
    protected List<Component> getEntryDescription(CraftingPlanSummaryEntry entry) {
        var lines = describe(entry);
        if (unencodedLoop(entry) != null) {
            lines = new ArrayList<>(lines);
            lines.add(Component.translatable("gui.ae2lt.crafting_report.unencoded_loop.short")
                    .withStyle(ChatFormatting.GOLD));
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
        var lines = tooltip(entry);
        var loop = unencodedLoop(entry);
        if (loop != null) {
            lines = new ArrayList<>(lines);
            appendLoopTooltip(lines, loop);
        }
        return lines;
    }

    private static void appendLoopTooltip(List<Component> lines, UnencodedLoopSync.Entry entry) {
        var loop = entry.first();
        lines.add(Component.translatable("gui.ae2lt.crafting_report.unencoded_loop.title")
                .withStyle(ChatFormatting.GOLD));
        lines.add(Component.translatable("gui.ae2lt.crafting_report.unencoded_loop.hint")
                .withStyle(ChatFormatting.GRAY));
        lines.add(Component.translatable("gui.ae2lt.crafting_report.unencoded_loop.members",
                loop.members().size()).withStyle(ChatFormatting.YELLOW));
        int shown = Math.min(loop.members().size(), MAX_TOOLTIP_MEMBERS);
        for (int i = 0; i < shown; i++) {
            var member = loop.members().get(i);
            lines.add(Component.translatable("gui.ae2lt.crafting_report.unencoded_loop.member",
                    member.copiesPerCycle(), joinStacks(member.inputs()), joinStacks(member.outputs()))
                    .withStyle(ChatFormatting.GRAY));
        }
        if (loop.members().size() > shown) {
            lines.add(Component.translatable("gui.ae2lt.crafting_report.unencoded_loop.more",
                    loop.members().size() - shown).withStyle(ChatFormatting.DARK_GRAY));
        }
        if (!loop.seeds().isEmpty()) {
            lines.add(Component.translatable("gui.ae2lt.crafting_report.unencoded_loop.seeds",
                    joinStacks(loop.seeds())).withStyle(ChatFormatting.AQUA));
        }
        if (entry.candidateCount() > 1) {
            lines.add(Component.translatable("gui.ae2lt.crafting_report.unencoded_loop.candidates",
                    entry.candidateCount()).withStyle(ChatFormatting.DARK_GRAY));
        }
        lines.add(Component.translatable("gui.ae2lt.crafting_report.unencoded_loop.open")
                .withStyle(ChatFormatting.GREEN));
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
    protected int getEntryOverlayColor(CraftingPlanSummaryEntry entry) {
        if (entry.getMissingAmount() <= 0) return 0;
        // Amber separates "encode this loop" from genuinely absent materials.
        return unencodedLoop(entry) != null ? 0x26FFAA00 : 0x1AFF0000;
    }
}
