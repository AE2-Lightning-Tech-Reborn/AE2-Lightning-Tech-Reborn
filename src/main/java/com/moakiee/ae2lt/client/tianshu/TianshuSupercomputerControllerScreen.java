package com.moakiee.ae2lt.client.tianshu;

import com.moakiee.ae2lt.AE2LightningTech;
import com.moakiee.ae2lt.block.TianshuSupercomputerControllerBlock;
import com.moakiee.ae2lt.client.machine.MultiblockControllerScreen;
import com.moakiee.ae2lt.client.multiblock.MultiblockPreviewScreen;
import com.moakiee.ae2lt.client.widgets.TextureToggleButton;
import com.moakiee.ae2lt.integration.recipeviewer.multiblock.MultiblockStructureRecipes;

import com.moakiee.ae2lt.logic.tianshu.CpuInternalCoreCalculator;
import com.moakiee.ae2lt.logic.tianshu.CpuMainCoreTier;
import com.moakiee.ae2lt.logic.tianshu.TianshuMultiblockScanIssue;
import com.moakiee.ae2lt.registry.ModBlocks;
import com.moakiee.ae2lt.menu.TianshuSupercomputerControllerMenu;
import com.moakiee.ae2lt.network.TianshuControllerActionPacket;
import com.moakiee.ae2lt.network.NetworkInit;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;

import net.minecraft.ChatFormatting;
import net.minecraft.core.Direction;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.world.entity.player.Inventory;

import appeng.core.sync.network.NetworkHandler;
import appeng.core.sync.packets.SwitchGuisPacket;
import appeng.menu.implementations.PriorityMenu;

public class TianshuSupercomputerControllerScreen
        extends MultiblockControllerScreen<TianshuSupercomputerControllerMenu> {

    private static final ResourceLocation SIDE_BAR = new ResourceLocation(
            AE2LightningTech.MODID, "textures/guis/tianshu_controller_sides.png"
    );
    private static final EnumMap<CpuMainCoreTier, Long> STORAGE_LIMITS = new EnumMap<>(CpuMainCoreTier.class);

    private TextureToggleButton adaptiveBatchButton;
    private boolean displayedAdaptiveBatch;
    private Tooltip adaptiveBatchTooltipOn;
    private Tooltip adaptiveBatchTooltipOff;

    public TianshuSupercomputerControllerScreen(
            TianshuSupercomputerControllerMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title, "tianshu_supercomputer_controller", 22);
    }

    @Override
    protected ResourceLocation sideBarTexture() {
        return SIDE_BAR;
    }

    @Override
    protected void init() {
        super.init();
        var build = new TextureToggleButton(
                TextureToggleButton.ButtonType.QUICK_BUILD,
                state -> sendAction(TianshuControllerActionPacket.Action.AUTO_BUILD));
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
                state -> sendAction(TianshuControllerActionPacket.Action.RESCAN));
        scan.setTooltip(Tooltip.create(Component.translatable("ae2lt.multiblock.gui.scan")
                .append("\n")
                .append(Component.translatable("ae2lt.multiblock.gui.scan_hint")
                        .withStyle(ChatFormatting.GRAY))));
        addToSideBar(scan);

        var selection = new TextureToggleButton(
                TextureToggleButton.ButtonType.CPU_SELECTION,
                state -> sendAction(TianshuControllerActionPacket.Action.OPEN_ALGORITHM_SELECTION));
        selection.setTooltip(Tooltip.create(Component.translatable(
                "ae2lt.tianshu.gui.algorithm_selection")));
        addToSideBar(selection);

        adaptiveBatchTooltipOn = Tooltip.create(
                Component.translatable("ae2lt.tianshu.gui.adaptive_batch.on")
                        .append("\n")
                        .append(Component.translatable("ae2lt.tianshu.gui.adaptive_batch.on.desc")
                                .withStyle(ChatFormatting.GRAY)));
        adaptiveBatchTooltipOff = Tooltip.create(
                Component.translatable("ae2lt.tianshu.gui.adaptive_batch.off")
                        .append("\n")
                        .append(Component.translatable("ae2lt.tianshu.gui.adaptive_batch.off.desc")
                                .withStyle(ChatFormatting.GRAY)));
        adaptiveBatchButton = new TextureToggleButton(
                TextureToggleButton.ButtonType.ADAPTIVE_BATCH,
                state -> sendAction(TianshuControllerActionPacket.Action.TOGGLE_ADAPTIVE_BATCH_NORMAL_PROVIDERS));
        displayedAdaptiveBatch = menu.isAdaptiveBatchNormalProvidersEnabled();
        applyAdaptiveBatchButtonState(displayedAdaptiveBatch);
        addToSideBar(adaptiveBatchButton);

        var cpuPriorityLabel = Component.translatable("ae2lt.tianshu.gui.cpu_priority");
        var priority = new Button(
                leftPos + imageWidth, topPos, 20, 20, cpuPriorityLabel,
                ignored -> NetworkHandler.instance().sendToServer(SwitchGuisPacket.openSubMenu(PriorityMenu.TYPE)),
                message -> message.get()
        ) {
            @Override
            protected void renderWidget(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
                int u = isFocused() ? 20 : 0;
                graphics.blit(SIDE_BAR, getX(), getY(), u, 28, 20, 20, 64, 64);
            }
        };
        priority.setTooltip(Tooltip.create(cpuPriorityLabel));
        addRenderableWidget(priority);
    }

    private void openStructurePreview() {
        if (minecraft == null || minecraft.level == null) {
            return;
        }
        var pos = menu.getBlockPos();
        var state = minecraft.level.getBlockState(pos);
        Direction facing = state.hasProperty(TianshuSupercomputerControllerBlock.FACING)
                ? state.getValue(TianshuSupercomputerControllerBlock.FACING)
                : Direction.WEST;
        if (facing.getAxis() == Direction.Axis.Y) {
            facing = Direction.WEST;
        }
        minecraft.setScreen(new MultiblockPreviewScreen(
                this,
                MultiblockStructureRecipes.all().get(1),
                pos,
                facing,
                () -> sendAction(TianshuControllerActionPacket.Action.AUTO_BUILD)));
    }

    private void sendAction(TianshuControllerActionPacket.Action action) {
        NetworkInit.sendToServer(
                new TianshuControllerActionPacket(menu.token(), menu.getBlockPos(), action));
    }

    private void applyAdaptiveBatchButtonState(boolean enabled) {
        adaptiveBatchButton.setState(enabled);
        adaptiveBatchButton.setTooltip(enabled ? adaptiveBatchTooltipOn : adaptiveBatchTooltipOff);
    }

    @Override
    protected void containerTick() {
        super.containerTick();
        if (adaptiveBatchButton != null) {
            boolean enabled = menu.isAdaptiveBatchNormalProvidersEnabled();
            if (enabled != displayedAdaptiveBatch) {
                displayedAdaptiveBatch = enabled;
                applyAdaptiveBatchButtonState(enabled);
            }
        }
    }

    @Override
    protected void renderLabels(GuiGraphics graphics, int mouseX, int mouseY) {
        var tier = menu.getTier();
        var core = tier == null ? null : switch (tier) {
            case BASELINE -> ModBlocks.BASELINE_SUPERCOMPUTING_UNIT.get();
            case QUANTUM -> ModBlocks.QUANTUM_SUPERCOMPUTING_UNIT.get();
            case OVERLOAD -> ModBlocks.OVERLOAD_SUPERCOMPUTING_UNIT.get();
            case MULTIDIMENSIONAL -> ModBlocks.MULTIDIMENSIONAL_SUPERCOMPUTING_UNIT.get();
        };
        boolean capped = menu.isCapped();
        drawHeader(graphics, tier == null ? null : tier.computeTier(), core, tierName(), menu.isFormed(), capped);
        if (!menu.isFormed() || tier == null) {
            drawUnformed(graphics, issueText());
            return;
        }
        var limits = tier.computeTier();
        long storage = menu.getStorageBytes();
        long maxStorage = STORAGE_LIMITS.computeIfAbsent(tier, CpuInternalCoreCalculator::maximumStorage);
        metric(graphics, 0, "ae2lt.tianshu.gui.label_storage",
                limits.multidimensional() ? "∞" : formatStorage(storage) + " / " + formatStorage(maxStorage),
                limits.multidimensional() ? Double.POSITIVE_INFINITY : (double) storage / maxStorage, BLUE);
        int dispatches = menu.getSuccessfulDispatchesPerTick();
        metric(graphics, 1, "ae2lt.tianshu.gui.label_dispatches",
                formatCount(dispatches) + " / " + formatCount(limits.dispatchCap()) + "/t" + (capped ? I18n.get("ae2lt.tianshu.gui.capped") : ""),
                (double) dispatches / limits.dispatchCap(), capped ? AMBER : GREEN);
        long copies = menu.getMaxCopiesPerTick();
        metric(graphics, 2, "ae2lt.tianshu.gui.label_batch",
                limits.multidimensional() ? "∞/t" : formatCount(copies) + " / " + formatCount(limits.copyCap()) + "/t",
                limits.multidimensional() ? Double.POSITIVE_INFINITY : (double) copies / limits.copyCap(), BLUE);
        text(graphics, I18n.get("ae2lt.tianshu.gui.label_loop") + ": " + I18n.get("ae2lt.tianshu.gui.value_loop",
                formatCount(menu.getClosedLoopPatternStorages()), formatCount(menu.getClosedLoopSeedStorages())), 16, 199, 154);
    }

    @Override
    protected List<Component> coreTooltip() {
        var tier = menu.getTier();
        if (tier == null) return List.of();
        var limits = tier.computeTier();
        long maxStorage = STORAGE_LIMITS.computeIfAbsent(tier, CpuInternalCoreCalculator::maximumStorage);
        var lines = new ArrayList<Component>();
        lines.add(tierName());
        for (var line : font.getSplitter().splitLines(Component.translatable(
                "ae2lt.tianshu.gui.core." + tier.name().toLowerCase(Locale.ROOT)), 200,
                Style.EMPTY)) {
            lines.add(Component.literal(line.getString()).withStyle(ChatFormatting.GRAY));
        }
        lines.add(limitLine("ae2lt.tianshu.gui.label_storage", formatStorage(maxStorage)));
        lines.add(limitLine("ae2lt.tianshu.gui.label_dispatches", formatCount(limits.dispatchCap()) + "/t"));
        lines.add(limitLine("ae2lt.tianshu.gui.label_batch", formatCount(limits.copyCap()) + "/t"));
        return lines;
    }

    private static Component limitLine(String label, String value) {
        return Component.translatable("ae2lt.gui.core_limit", Component.translatable(label), value)
                .withStyle(ChatFormatting.LIGHT_PURPLE);
    }

    private Component issueText() {
        int ordinal = menu.getIssue();
        var values = TianshuMultiblockScanIssue.values();
        String name = ordinal >= 0 && ordinal < values.length
                ? values[ordinal].name().toLowerCase(Locale.ROOT) : "unknown";
        return Component.translatable("ae2lt.tianshu.issue." + name);
    }

    private Component tierName() {
        var tier = menu.getTier();
        return tier == null ? Component.literal("—")
                : Component.translatable("ae2lt.tianshu.tier." + tier.name().toLowerCase(Locale.ROOT));
    }

    private static String formatStorage(long bytes) {
        if (bytes == Long.MAX_VALUE) return "∞";
        if (bytes >= 1024L * 1024L * 1024L) return String.format(Locale.ROOT, "%.2f GiB", bytes / (1024.0 * 1024 * 1024));
        return String.format(Locale.ROOT, "%.0f MiB", bytes / (1024.0 * 1024));
    }

}
