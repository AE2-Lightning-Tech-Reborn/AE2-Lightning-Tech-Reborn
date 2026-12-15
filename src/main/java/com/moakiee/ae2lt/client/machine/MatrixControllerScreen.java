package com.moakiee.ae2lt.client.machine;

import com.moakiee.ae2lt.block.MatrixMultiblockDirectionalBlock;
import com.moakiee.ae2lt.client.multiblock.MultiblockPreviewScreen;
import com.moakiee.ae2lt.client.widgets.TextureToggleButton;
import com.moakiee.ae2lt.integration.recipeviewer.multiblock.MultiblockStructureRecipes;

import com.moakiee.ae2lt.logic.compute.ComputeTier;
import com.moakiee.ae2lt.logic.craft.MatrixCoreMode;
import com.moakiee.ae2lt.logic.craft.MatrixCraftingMath;
import com.moakiee.ae2lt.registry.ModBlocks;
import com.moakiee.ae2lt.logic.craft.MatrixMultiblockScanIssue;
import com.moakiee.ae2lt.menu.MatrixControllerMenu;
import com.moakiee.ae2lt.network.MatrixControllerActionPacket;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.core.Direction;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.world.entity.player.Inventory;
import net.neoforged.neoforge.client.network.ClientPacketDistributor;

public class MatrixControllerScreen extends MultiblockControllerScreen<MatrixControllerMenu> {
    private MatrixMigrationWidget migration;

    public MatrixControllerScreen(MatrixControllerMenu menu, Inventory playerInventory, Component title) {
        super(menu, playerInventory, title, "matrix_controller", 4);
    }

    @Override
    protected void init() {
        super.init();
        var build = new TextureToggleButton(
                TextureToggleButton.ButtonType.QUICK_BUILD,
                state -> sendAction(MatrixControllerActionPacket.Action.AUTO_BUILD));
        build.setTooltip(Tooltip.create(Component.translatable("ae2lt.multiblock.gui.auto_build")
                .append("\n")
                .append(Component.translatable("ae2lt.multiblock.gui.auto_build_hint")
                        .withStyle(ChatFormatting.GRAY))));
        addToSideBar(build);

        var preview = new TextureToggleButton(
                TextureToggleButton.ButtonType.STRUCTURE_PREVIEW,
                state -> openStructurePreview());
        preview.setTooltip(Tooltip.create(Component.translatable("ae2lt.multiblock.gui.preview")));
        addToSideBar(preview);

        var scan = new TextureToggleButton(
                TextureToggleButton.ButtonType.STRUCTURE_SCAN,
                state -> sendAction(MatrixControllerActionPacket.Action.RESCAN));
        scan.setTooltip(Tooltip.create(Component.translatable("ae2lt.multiblock.gui.scan")
                .append("\n")
                .append(Component.translatable("ae2lt.multiblock.gui.scan_hint")
                        .withStyle(ChatFormatting.GRAY))));
        addToSideBar(scan);

        var upgrade = new TextureToggleButton(
                TextureToggleButton.ButtonType.PATTERN_STORAGE_UPGRADE,
                state -> sendAction(MatrixControllerActionPacket.Action.UPGRADE_PATTERN_STORAGE));
        upgrade.setTooltip(Tooltip.create(Component.translatable("ae2lt.matrix.gui.upgrade")));
        addToSideBar(upgrade);
        migration = new MatrixMigrationWidget(menu);
        addToSideBar(migration.button);
    }

    @Override protected void containerTick() {
        super.containerTick();
        if (migration != null) migration.update();
    }

    private void openStructurePreview() {
        if (minecraft == null || minecraft.level == null) {
            return;
        }
        var pos = menu.getBlockPos();
        var state = minecraft.level.getBlockState(pos);
        Direction facing = state.hasProperty(MatrixMultiblockDirectionalBlock.FACING)
                ? state.getValue(MatrixMultiblockDirectionalBlock.FACING)
                : Direction.EAST;
        if (facing.getAxis() == Direction.Axis.Y) {
            facing = Direction.EAST;
        }
        minecraft.gui.setScreen(new MultiblockPreviewScreen(
                this,
                MultiblockStructureRecipes.matrix(),
                pos,
                facing,
                () -> sendAction(MatrixControllerActionPacket.Action.AUTO_BUILD)));
    }

    private void sendAction(MatrixControllerActionPacket.Action action) {
        ClientPacketDistributor.sendToServer(
                new MatrixControllerActionPacket(menu.token(), menu.getBlockPos(), action));
    }

    @Override
    protected void extractLabels(GuiGraphicsExtractor graphics, int mouseX, int mouseY) {
        var mode = menu.getMode();
        var tier = switch (mode) {
            case STABLE -> ComputeTier.BASELINE;
            case QUANTUM -> ComputeTier.QUANTUM;
            case OVERLOAD -> ComputeTier.OVERLOAD;
            case MULTIDIMENSIONAL -> ComputeTier.MULTIDIMENSIONAL;
            default -> null;
        };
        var core = switch (mode) {
            case STABLE -> ModBlocks.MATTER_WARPING_MATRIX_STABLE_MAIN_CORE.get();
            case QUANTUM -> ModBlocks.MATTER_WARPING_MATRIX_QUANTUM_MAIN_CORE.get();
            case OVERLOAD -> ModBlocks.MATTER_WARPING_MATRIX_OVERLOAD_MAIN_CORE.get();
            case MULTIDIMENSIONAL -> ModBlocks.MATTER_WARPING_MATRIX_MULTIDIMENSIONAL_MAIN_CORE.get();
            default -> null;
        };
        boolean formed = menu.isFormed();
        double heat = menu.getNormalizedHeat();
        boolean overload = mode == MatrixCoreMode.OVERLOAD;
        boolean multidimensional = mode == MatrixCoreMode.MULTIDIMENSIONAL;
        int heatColor = multidimensional ? BLUE : overload
                ? (heat < 0.42 ? BLUE : heat > 0.58 ? RED : GREEN)
                : (heat < 0.35 ? GREEN : heat < 0.70 ? AMBER : RED);
        boolean warning = !multidimensional && (heatColor == RED || heatColor == AMBER || overload && heatColor == BLUE);
        drawHeader(graphics, tier, core, modeName(), formed, warning);
        if (!formed || tier == null) {
            drawUnformed(graphics, issueText());
        } else {
            String heatState = switch (heatColor) {
                case BLUE -> "heat_cold";
                case RED -> "heat_hot";
                case AMBER -> "heat_warm";
                default -> overload ? "heat_sweet" : "heat_good";
            };
            String heatValue = multidimensional ? I18n.get("ae2lt.matrix.gui.heat_ignored")
                    : percent(heat) + " · " + I18n.get("ae2lt.matrix.gui." + heatState);
            metric(graphics, 0, "ae2lt.matrix.gui.label_heat", heatValue, multidimensional ? 0 : heat, heatColor);
            if (overload) markHeatRange(graphics, 0.42, 0.58);
            double efficiency = menu.getEfficiencyFactor();
            metric(graphics, 1, "ae2lt.matrix.gui.label_efficiency", percent(efficiency), efficiency, GREEN);
            long cap = switch (tier) {
                case BASELINE -> MatrixCraftingMath.STABLE_OPERATION_CAP;
                case QUANTUM -> MatrixCraftingMath.QUANTUM_OPERATION_CAP;
                default -> tier.copyCap();
            };
            String throughput = multidimensional ? "∞ op/t" : formatCount(menu.getOperationsPerTick()) + " / " + formatCount(cap) + " op/t";
            metric(graphics, 2, "ae2lt.matrix.gui.label_throughput", throughput,
                    multidimensional ? Double.POSITIVE_INFINITY : (double) menu.getOperationsPerTick() / cap, BLUE);
            text(graphics, I18n.get("ae2lt.matrix.gui.label_patterns") + ": " + I18n.get("ae2lt.matrix.gui.value_patterns",
                    formatCount(menu.getPatternStorageCount()), formatCount(menu.getPatternSlotCount())), 16, 195, 154);
        }
        if (migration != null) migration.extractRenderState(graphics, font, 16, 206, 154, textColor());
    }

    @Override
    protected List<Component> coreTooltip() {
        var mode = menu.getMode();
        String key = switch (mode) {
            case STABLE -> "stable";
            case QUANTUM -> "quantum";
            case OVERLOAD -> "overload";
            case MULTIDIMENSIONAL -> "multidimensional";
            default -> null;
        };
        if (key == null) return List.of();
        long cap = switch (mode) {
            case STABLE -> MatrixCraftingMath.STABLE_OPERATION_CAP;
            case QUANTUM -> MatrixCraftingMath.QUANTUM_OPERATION_CAP;
            case OVERLOAD -> ComputeTier.OVERLOAD.copyCap();
            default -> Long.MAX_VALUE;
        };
        var lines = new ArrayList<Component>();
        lines.add(modeName());
        for (var line : font.getSplitter().splitLines(Component.translatable("ae2lt.matrix.gui.core." + key), 200,
                Style.EMPTY)) {
            lines.add(Component.literal(line.getString()).withStyle(ChatFormatting.GRAY));
        }
        lines.add(Component.translatable("ae2lt.gui.core_limit",
                Component.translatable("ae2lt.matrix.gui.label_throughput"), formatCount(cap) + " op/t")
                .withStyle(ChatFormatting.LIGHT_PURPLE));
        return lines;
    }

    private Component modeName() {
        return Component.translatable("ae2lt.matrix.mode." + menu.getMode().name().toLowerCase(Locale.ROOT));
    }

    private Component issueText() {
        int ordinal = menu.getIssue();
        var values = MatrixMultiblockScanIssue.values();
        String name = ordinal >= 0 && ordinal < values.length
                ? values[ordinal].name().toLowerCase(Locale.ROOT)
                : "unknown";
        return Component.translatable("ae2lt.matrix.issue." + name);
    }
}
