package com.moakiee.ae2lt.client.machine;

import java.util.List;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

import appeng.api.config.ActionItems;
import appeng.client.gui.Icon;
import appeng.client.gui.style.Blitter;
import appeng.client.gui.style.ScreenStyle;
import appeng.client.gui.widgets.ActionButton;
import appeng.client.gui.widgets.ToggleButton;

import com.moakiee.ae2lt.AE2LightningTech;
import com.moakiee.ae2lt.client.frequency.FrequencyBindingClient;
import com.moakiee.ae2lt.client.gui.LargeStackCountRenderer;
import com.moakiee.ae2lt.client.gui.LightningStatusIconWidget;
import com.moakiee.ae2lt.client.gui.LightningStatusLines;
import com.moakiee.ae2lt.client.widgets.MachineEnergyBar;
import com.moakiee.ae2lt.client.widgets.MachineFluidTankWidget;
import com.moakiee.ae2lt.client.widgets.MachineProgressBar;
import com.moakiee.ae2lt.client.widgets.TextureToggleButton;
import com.moakiee.ae2lt.machine.crystalcatalyzer.recipe.Mode;
import com.moakiee.ae2lt.menu.CrystalCatalyzerMenu;

public class CrystalCatalyzerScreen extends RedstoneMachineScreen<CrystalCatalyzerMenu> {
    private static final ResourceLocation BACKGROUND_TEXTURE = new ResourceLocation(
            AE2LightningTech.MODID, "textures/guis/crystal_catalyzer.png");
    private static final int TANK_SRC_X = 26;
    private static final int TANK_SRC_Y = 18;
    private static final int[] MINOR_TICK_SRC_YS = { 21, 31, 41, 51, 61 };
    private static final int[] MAJOR_TICK_SRC_YS = { 26, 36, 46, 56, 66 };

    private final ToggleButton autoExportButton;
    private final ActionButton configureOutputButton;
    private final TextureToggleButton modeButton;
    private final TextureToggleButton frequencyButton;
    private final MachineFluidTankWidget fluidWidget;

    public CrystalCatalyzerScreen(
            CrystalCatalyzerMenu menu, Inventory playerInventory, Component title, ScreenStyle style) {
        super(menu, playerInventory, title, style);
        this.imageWidth = 176;
        this.imageHeight = 190;

        this.frequencyButton = FrequencyBindingClient.createToolbarButton(menu);
        addToLeftToolbar(this.frequencyButton);

        widgets.add("energyBar", new MachineEnergyBar(
                menu::getStoredEnergy,
                menu::getEnergyCapacity,
                style.getImage("energyBar"),
                "ae2lt.gui.crystal_catalyzer.energy.tooltip",
                () -> !menu.getSettings().energyFree()));
        this.fluidWidget = new MachineFluidTankWidget(
                16,
                53,
                menu::getFluid,
                menu::getFluidCapacity,
                "ae2lt.gui.crystal_catalyzer.fluid.tooltip",
                false,
                menu::clientExtractFluid,
                menu::clientInsertFluid,
                menu::clientClearFluidTank,
                CrystalCatalyzerScreen::drawTankTicks);
        widgets.add("fluidBar", this.fluidWidget);
        widgets.add("processArea", new MachineProgressBar(
                menu::getProgress, style.getImage("processOverlay"), MachineProgressBar.FillMode.HORIZONTAL_ROUND));

        this.autoExportButton = new ToggleButton(
                Icon.AUTO_EXPORT_ON,
                Icon.AUTO_EXPORT_OFF,
                state -> menu.clientToggleAutoExport());
        this.autoExportButton.setTooltipOn(List.of(
                Component.translatable("ae2lt.gui.crystal_catalyzer.auto_export.title"),
                Component.translatable("ae2lt.gui.crystal_catalyzer.auto_export.on")));
        this.autoExportButton.setTooltipOff(List.of(
                Component.translatable("ae2lt.gui.crystal_catalyzer.auto_export.title"),
                Component.translatable("ae2lt.gui.crystal_catalyzer.auto_export.off")));
        addToLeftToolbar(this.autoExportButton);

        this.configureOutputButton = new ActionButton(
                ActionItems.TERMINAL_SETTINGS,
                () -> switchToScreen(createOutputConfigScreen()));
        this.configureOutputButton.setMessage(
                Component.translatable("ae2lt.gui.crystal_catalyzer.configure_output"));
        addToLeftToolbar(this.configureOutputButton);

        this.modeButton = new TextureToggleButton(
                TextureToggleButton.ButtonType.CRYSTAL_CATALYZER_MODE, btn -> menu.clientCycleMode());
        this.modeButton.setTooltipOff(List.of(
                Component.translatable("ae2lt.gui.crystal_catalyzer.mode.title"),
                Component.translatable("ae2lt.gui.crystal_catalyzer.mode.crystal"),
                Component.translatable("ae2lt.gui.crystal_catalyzer.mode.tooltip.crystal")));
        this.modeButton.setTooltipOn(List.of(
                Component.translatable("ae2lt.gui.crystal_catalyzer.mode.title"),
                Component.translatable("ae2lt.gui.crystal_catalyzer.mode.dust"),
                Component.translatable("ae2lt.gui.crystal_catalyzer.mode.tooltip.dust")));
        addToLeftToolbar(this.modeButton);

        widgets.add("lightningStatus", new LightningStatusIconWidget(() -> menu.getSettings().energyFree()
                ? List.of(
                        LightningStatusLines.title(),
                        LightningStatusLines.status(menu.isWorking()),
                        LightningStatusLines.progress(menu.getProgress()))
                : List.of(
                        LightningStatusLines.title(),
                        menu.redstonePaused
                                ? Component.translatable("ae2lt.gui.status.label",
                                        Component.translatable("ae2lt.gui.status.redstone_paused"))
                                : LightningStatusLines.status(menu.isWorking()),
                        LightningStatusLines.progress(menu.getProgress()),
                        LightningStatusLines.energy(menu.getStoredEnergy(), menu.getEnergyCapacity()),
                        LightningStatusLines.highVoltage(menu.getHighVoltageAvailable()),
                        LightningStatusLines.extremeHighVoltage(menu.getExtremeHighVoltageAvailable()))));
    }

    @Override
    protected void updateBeforeRender() {
        super.updateBeforeRender();
        setTextContent("dialog_title", getTitle());
        this.autoExportButton.setState(menu.isAutoExportEnabled());
        this.configureOutputButton.setVisibility(menu.isAutoExportEnabled());
        this.frequencyButton.setVisibility(!menu.getSettings().standalone());
        this.modeButton.setVisibility(menu.getSettings().modeSwitching());
        this.modeButton.setState(menu.getMode() == Mode.DUST);
    }

    @Override
    public void drawBG(GuiGraphics graphics, int offsetX, int offsetY,
                       int mouseX, int mouseY, float partialTicks) {
        super.drawBG(graphics, offsetX, offsetY, mouseX, mouseY, partialTicks);
        if (menu.getSettings().energyFree()) {
            graphics.blit(BACKGROUND_TEXTURE, offsetX + 138, offsetY + 28, 150, 28, 10, 22);
        }
        if (!menu.getSettings().scaleOutput()) {
            graphics.blit(BACKGROUND_TEXTURE, offsetX + 80, offsetY + 40, 150, 28, 24, 33);
        }
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (fluidWidget != null && fluidWidget.isMouseOver(mouseX, mouseY)) {
            if (fluidWidget.handleClick(button)) {
                return true;
            }
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    @Override
    public void renderSlot(GuiGraphics guiGraphics, Slot slot) {
        super.renderSlot(guiGraphics, slot);
        LargeStackCountRenderer.renderSlotCount(guiGraphics, font, slot);
    }

    public MachineOutputConfigScreen<CrystalCatalyzerMenu, CrystalCatalyzerScreen> createOutputConfigScreen() {
        return new MachineOutputConfigScreen<>(
                this,
                Component.translatable("block.ae2lt.crystal_catalyzer"),
                Component.translatable("ae2lt.gui.crystal_catalyzer.output_config"),
                "ae2lt.gui.crystal_catalyzer.output_side.clear",
                "ae2lt.gui.lightning_simulation.output_side");
    }

    private static void drawTankTicks(GuiGraphics guiGraphics, MachineFluidTankWidget tank) {
        for (int srcY : MINOR_TICK_SRC_YS) {
            Blitter.texture(BACKGROUND_TEXTURE)
                    .src(39, srcY, 3, 1)
                    .dest(tank.getX() + (39 - TANK_SRC_X), tank.getY() + (srcY - TANK_SRC_Y), 3, 1)
                    .blit(guiGraphics);
        }
        for (int srcY : MAJOR_TICK_SRC_YS) {
            Blitter.texture(BACKGROUND_TEXTURE)
                    .src(37, srcY, 5, 1)
                    .dest(tank.getX() + (37 - TANK_SRC_X), tank.getY() + (srcY - TANK_SRC_Y), 5, 1)
                    .blit(guiGraphics);
        }
    }

    @Override
    protected List<Component> getTooltipFromContainerItem(ItemStack stack) {
        var lines = super.getTooltipFromContainerItem(stack);
        LargeStackCountRenderer.appendCountTooltip(lines, hoveredSlot);
        return lines;
    }
}
