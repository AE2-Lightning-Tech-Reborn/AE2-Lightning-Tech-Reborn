package com.moakiee.ae2lt.client.tianshu;

import com.moakiee.ae2lt.client.ldlib.LdlibIntegerRows;

import com.lowdragmc.lowdraglib2.gui.texture.IGuiTexture;
import com.lowdragmc.lowdraglib2.gui.texture.SpriteTexture;
import com.lowdragmc.lowdraglib2.gui.ui.UIElement;
import com.lowdragmc.lowdraglib2.gui.ui.data.Horizontal;
import com.lowdragmc.lowdraglib2.gui.ui.data.TextWrap;
import com.lowdragmc.lowdraglib2.gui.ui.elements.Button;
import com.lowdragmc.lowdraglib2.gui.ui.elements.Label;
import com.lowdragmc.lowdraglib2.gui.ui.elements.TextField;
import com.lowdragmc.lowdraglib2.gui.ui.event.UIEvents;
import com.moakiee.ae2lt.client.ldlib.LdlibAe2Icons;
import com.moakiee.ae2lt.client.ldlib.LdlibForm;
import com.moakiee.ae2lt.client.ldlib.LdlibScreens;
import com.moakiee.ae2lt.client.ldlib.LdlibStyleSprite;
import com.moakiee.ae2lt.client.ldlib.LdlibToolbarButton;
import appeng.core.localization.ButtonToolTips;
import appeng.api.config.FuzzyMode;
import appeng.api.config.CopyMode;
import appeng.api.config.Settings;
import appeng.client.gui.Icon;
import appeng.client.gui.style.PaletteColor;
import appeng.client.gui.style.ScreenStyle;
import appeng.core.AEConfig;
import appeng.core.localization.GuiText;
import appeng.core.definitions.AEBlocks;
import appeng.core.network.serverbound.InventoryActionPacket;
import appeng.helpers.InventoryAction;
import com.mojang.blaze3d.platform.InputConstants;
import appeng.menu.SlotSemantic;
import appeng.menu.SlotSemantics;
import com.moakiee.ae2lt.logic.tianshu.terminal.TianshuWorkPage;
import com.moakiee.ae2lt.menu.Ae2ltSlotSemantics;
import com.moakiee.ae2lt.menu.TianshuCraftingTermMenu;
import com.moakiee.ae2lt.registry.ModBlocks;
import java.util.ArrayList;
import java.util.List;
import java.util.function.IntConsumer;
import java.util.function.IntPredicate;
import java.util.function.Supplier;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.Rect2i;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.inventory.ClickType;
import net.neoforged.neoforge.network.PacketDistributor;
import org.anti_ad.mc.ipn.api.IPNIgnore;
import org.lwjgl.glfw.GLFW;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.StonecutterRecipe;

/**
 * Crafting terminal with Tianshu work pages. Page tabs, setting buttons, the anvil name editor and the
 * work-area artwork join the maintenance and wireless controls in the terminal's single LDLib tree.
 * The existing menu retains real slots and synchronization; recipe-viewer hooks retain their API.
 */
@IPNIgnore
public class TianshuCraftingTermScreen<M extends TianshuCraftingTermMenu> extends TianshuMaintenanceTermScreen<M> {
    private static final int ANVIL_NAME_LIMIT = 50;
    private static final LdlibStyleSprite CRAFTING_ATLAS = new LdlibStyleSprite(
            ResourceLocation.parse("ae2:textures/guis/crafting.png"), 256, 256);
    private static final SpriteTexture SMITHING_BACKGROUND =
            TianshuEncodingModePanel.PATTERN_MODES_ATLAS.slice(128, 70, 124, 66);
    private static final SpriteTexture STONE_BACKGROUND =
            TianshuEncodingModePanel.PATTERN_MODES_ATLAS.slice(0, 140, 124, 66);
    private static final SpriteTexture STONE_SCROLLBAR_TRACK =
            TianshuEncodingModePanel.PATTERN_MODES_ATLAS.slice(110, 150, 5, 46);
    private static final SpriteTexture WORK_SLOT = patternSprite(6, 164, 18, 18);
    private static final IGuiTexture CELL_SLOT = LdlibAe2Icons.texture(Icon.SLOT_BACKGROUND);
    private static final IGuiTexture CELL_SLOT_DISABLED = LdlibAe2Icons.sprite(Icon.SLOT_BACKGROUND)
            .setColor(0x33FFFFFF);
    private static final List<SpriteTexture> SMITHING_HINTS = List.of(
            patternSprite(135, 95, 16, 16), patternSprite(153, 95, 16, 16), patternSprite(171, 95, 16, 16));
    private static final SpriteTexture FRAME_INTERIOR = craftingSprite(9, 88, 1, 1);
    private static final SpriteTexture FRAME_TOP = craftingSprite(7, 85, 162, 1);
    private static final SpriteTexture FRAME_SHADOW = craftingSprite(8, 86, 160, 2);
    private static final SpriteTexture FRAME_BOTTOM = craftingSprite(7, 152, 162, 1);
    private static final SpriteTexture FRAME_LEFT = craftingSprite(7, 86, 1, 66);
    private static final SpriteTexture FRAME_RIGHT = craftingSprite(168, 86, 1, 66);
    private static final SpriteTexture WORK_ARROW = craftingSprite(110, 111, 16, 16);
    private static final IGuiTexture WORK_ARROW_DOWN = craftingSprite(110, 111, 16, 16).rotate(90);
    private static final List<SlotSemantic> WORK_SLOTS = List.of(SlotSemantics.CRAFTING_GRID, SlotSemantics.CRAFTING_RESULT,
            Ae2ltSlotSemantics.TIANSHU_SMITHING, Ae2ltSlotSemantics.TIANSHU_ANVIL,
            Ae2ltSlotSemantics.TIANSHU_STONECUTTING, Ae2ltSlotSemantics.TIANSHU_CELL,
            Ae2ltSlotSemantics.TIANSHU_CELL_UPGRADE, Ae2ltSlotSemantics.TIANSHU_CELL_CONFIG);
    private final List<Rect2i> tabs = new ArrayList<>();
    private TianshuStonecuttingRecipeGrid stoneRecipes;
    private LdlibIntegerRows stoneScrollbar;
    private Rect2i stoneScrollbarBounds;
    private final ExperienceWorkPage experience;
    private final TianshuAnvilCostView anvilCostView;
    private ItemStack observedAnvilInput = ItemStack.EMPTY;
    private ItemStack observedStoneInput = ItemStack.EMPTY;
    private UIElement workArea;
    private UIElement cellConfigSlots, cellUpgradeSlots;
    private int workAreaSpriteCount;
    private UIElement clearGrid, clearToPlayer, previousCell, nextCell, previousUpgrade, nextUpgrade, fuzzy, keepCellConfig;
    private UIElement topUp, smartButton, keepName;
    private TextField anvilName;
    private boolean anvilEditable;
    private Label cellRange;
    private Label anvilPlus;
    private UIElement anvilCost;

    public TianshuCraftingTermScreen(M menu, Inventory inventory, Component title, ScreenStyle style) {
        super(menu, inventory, title, style);
        anvilCostView = new TianshuAnvilCostView(menu, inventory);
        experience = new ExperienceWorkPage(menu, font, style);
        terminalToolbar.add(() -> LdlibToolbarButton.sideButton(
                () -> LdlibAe2Icons.texture(Icon.AUTO_EXPORT_ON), () -> false,
                backwards -> getMinecraft().pushGuiLayer(new SupplyPanel(menu)),
                () -> List.of(TerminalPanel.text("supply")))
                .setId("personal-supply"));
    }

    private int stoneColumns() { return menu.hasCompactWorkArea() ? 3 : 4; }

    @Override protected void slotClicked(Slot slot, int index, int mouseButton, ClickType type) {
        if (menu.isWorkResult(slot)) {
            // Match AEBaseScreen's CraftingTermSlot gestures; vanilla menus still own actual consumption.
            var action = hasShiftDown() ? InventoryAction.CRAFT_SHIFT
                    : InputConstants.isKeyDown(getMinecraft().getWindow().getWindow(), GLFW.GLFW_KEY_SPACE)
                    ? InventoryAction.CRAFT_ALL : mouseButton == 1 ? InventoryAction.CRAFT_STACK : InventoryAction.CRAFT_ITEM;
            PacketDistributor.sendToServer(new InventoryActionPacket(action, index, menu.workPage == TianshuWorkPage.ANVIL ? menu.anvilRevision : 0));
        } else super.slotClicked(slot, index, mouseButton, type);
    }

    @Override public List<Rect2i> getExclusionZones() {
        var zones = super.getExclusionZones();
        for (var tab : tabs) {
            zones.add(new Rect2i(leftPos + tab.getX(), topPos + tab.getY(), tab.getWidth(), tab.getHeight()));
        }
        return zones;
    }

    @Override protected void updateBeforeRender() {
        super.updateBeforeRender();
        menu.updateSlotAccess();
        setSlotsHidden(Ae2ltSlotSemantics.TIANSHU_GLOBAL_RESERVE_MARK, true);
        var page = menu.workPage;
        boolean compact = menu.hasCompactWorkArea();
        setTextContent("crafting_grid_title", Component.translatable(page == TianshuWorkPage.CRAFTING
                ? "gui.ae2.CraftingTerminal" : page.translationKey()));
        setSlotsHidden(SlotSemantics.CRAFTING_GRID, page != TianshuWorkPage.CRAFTING);
        setSlotsHidden(SlotSemantics.CRAFTING_RESULT, page != TianshuWorkPage.CRAFTING);
        setSlotsHidden(Ae2ltSlotSemantics.TIANSHU_SMITHING, page != TianshuWorkPage.SMITHING);
        setSlotsHidden(Ae2ltSlotSemantics.TIANSHU_ANVIL, page != TianshuWorkPage.ANVIL);
        setSlotsHidden(Ae2ltSlotSemantics.TIANSHU_STONECUTTING, page != TianshuWorkPage.STONECUTTING);
        for (var semantic : List.of(Ae2ltSlotSemantics.TIANSHU_CELL, Ae2ltSlotSemantics.TIANSHU_CELL_CONFIG, Ae2ltSlotSemantics.TIANSHU_CELL_UPGRADE)) {
            setSlotsHidden(semantic, page != TianshuWorkPage.CELL);
        }
        if (page == TianshuWorkPage.SMITHING) positionRow(Ae2ltSlotSemantics.TIANSHU_SMITHING,
                compact ? new int[]{92, 110, 128, 165} : new int[]{15, 33, 51, 109}, imageHeight - (compact ? 142 : 140));
        if (page == TianshuWorkPage.ANVIL) positionRow(Ae2ltSlotSemantics.TIANSHU_ANVIL,
                compact ? new int[]{96, 124, 165} : new int[]{27, 76, 134}, imageHeight - (compact ? 137 : 133));
        if (page == TianshuWorkPage.STONECUTTING) {
            positionRow(Ae2ltSlotSemantics.TIANSHU_STONECUTTING,
                    compact ? new int[]{167, 167} : new int[]{15, 147}, imageHeight - (compact ? 156 : 140));
            if (compact) menu.getSlots(Ae2ltSlotSemantics.TIANSHU_STONECUTTING).getLast().y = imageHeight - 119;
        }
        if (page == TianshuWorkPage.CELL) {
            positionRow(Ae2ltSlotSemantics.TIANSHU_CELL, new int[]{compact ? 92 : 12}, imageHeight - 161);
            var marks = menu.getSlots(Ae2ltSlotSemantics.TIANSHU_CELL_CONFIG);
            for (int i = 0; i < marks.size(); i++) {
                var slot = marks.get(i);
                boolean visible = menu.isCellMarkVisible(i);
                slot.x = visible ? (compact ? 112 : 42) + (i % 3) * 18 : -10000;
                slot.y = visible ? imageHeight - 161 + (i / 3 - menu.cellConfigRow) * 18 : -10000;
            }
            var upgrades = menu.getSlots(Ae2ltSlotSemantics.TIANSHU_CELL_UPGRADE);
            for (int i = 0; i < upgrades.size(); i++) {
                boolean visible = menu.isCellUpgradeVisible(i);
                upgrades.get(i).x = visible ? (compact ? 168 : 119) : -10000;
                upgrades.get(i).y = visible ? imageHeight - 161 + (i - menu.cellUpgradeRow) * 18 : -10000;
            }
        }
        experience.update(imageHeight);
        if (terminalUi == null) return;
        updateWorkAreaControls();
        updateControls(page, compact);
        updateAnvilName(page);
        updateStonecutting(page == TianshuWorkPage.STONECUTTING);
        workArea.setVisible(page != TianshuWorkPage.CRAFTING);
        if (page != TianshuWorkPage.CRAFTING) {
            // The terminal style already supplies the crafting page's arrow and result frame.
            workAreaSpriteCount = 0;
            layoutWorkArea();
            var sprites = workArea.getChildren();
            for (int i = workAreaSpriteCount; i < sprites.size(); i++) sprites.get(i).setVisible(false);
        }
    }

    private void updateControls(TianshuWorkPage page, boolean compact) {
        boolean cellPage = page == TianshuWorkPage.CELL;
        cellConfigSlots.setVisible(cellPage);
        cellUpgradeSlots.setVisible(cellPage);
        boolean clears = !cellPage && page != TianshuWorkPage.EXPERIENCE;
        clearGrid.setVisible(clears);
        clearToPlayer.setVisible(clears);
        if (page == TianshuWorkPage.CRAFTING) {
            var bounds = new Rect2i(0, 0, imageWidth, imageHeight);
            var clear = getStyle().getWidget("clearCraftingGrid").resolve(bounds);
            var player = getStyle().getWidget("clearToPlayerInv").resolve(bounds);
            LdlibScreens.at(clearGrid, clear.getX(), clear.getY(), 8, 8);
            LdlibScreens.at(clearToPlayer, player.getX(), player.getY(), 8, 8);
        } else if (clears) {
            var semantic = switch (page) {
                case SMITHING -> Ae2ltSlotSemantics.TIANSHU_SMITHING;
                case ANVIL -> Ae2ltSlotSemantics.TIANSHU_ANVIL;
                case STONECUTTING -> Ae2ltSlotSemantics.TIANSHU_STONECUTTING;
                default -> throw new IllegalStateException("No work slots for " + page);
            };
            var slots = menu.getSlots(semantic);
            // Two native 8px icons with a 2px gap span exactly one 18px slot frame.
            // The compact stonecutter puts its input above its output in the same column.
            var anchor = compact && page == TianshuWorkPage.STONECUTTING ? slots.getFirst() : slots.getLast();
            int clearX = anchor.x - 1;
            int clearY = anchor.y - 10;
            LdlibScreens.at(clearGrid, clearX, clearY, 8, 8);
            LdlibScreens.at(clearToPlayer, clearX + 10, clearY, 8, 8);
        }
        boolean configRows = cellPage && menu.getMaxCellConfigRow() > 0;
        previousCell.setVisible(configRows);
        nextCell.setVisible(configRows);
        previousCell.setActive(menu.cellConfigRow > 0);
        nextCell.setActive(menu.cellConfigRow < menu.getMaxCellConfigRow());
        boolean upgradeRows = cellPage && menu.getMaxCellUpgradeRow() > 0;
        previousUpgrade.setVisible(upgradeRows);
        nextUpgrade.setVisible(upgradeRows);
        previousUpgrade.setActive(menu.cellUpgradeRow > 0);
        nextUpgrade.setActive(menu.cellUpgradeRow < menu.getMaxCellUpgradeRow());
        boolean smart = menu.getCell().getItem() instanceof com.moakiee.ae2lt.item.SmartFilterItem;
        smartButton.setVisible(cellPage && smart);
        fuzzy.setVisible(cellPage && !smart);
        fuzzy.setActive(!menu.getCell().isEmpty());
        keepCellConfig.setVisible(cellPage && !smart);
        topUp.setVisible(page == TianshuWorkPage.ANVIL && menu.anvilCost > getMinecraft().player.experienceLevel
                && menu.getAnvil().getSlot(2).hasItem() && !getMinecraft().player.getAbilities().instabuild);
        keepName.setVisible(page == TianshuWorkPage.ANVIL);

        cellRange.setVisible(configRows);
        anvilPlus.setVisible(page == TianshuWorkPage.ANVIL);
        anvilCost.setVisible(page == TianshuWorkPage.ANVIL);
        LdlibScreens.at(anvilCost, compact ? 92 : 8, imageHeight - 109, compact ? 93 : 160, 9);
        if (configRows) {
            var rows = (menu.cellConfigRow + 1) + "–" + Math.min(menu.cellConfigRow + 3, menu.getCellConfigRows());
            cellRange.setText(Component.literal(rows));
        }
    }

    private void updateAnvilName(TianshuWorkPage page) {
        boolean hasInput = !menu.getAnvilInput().isEmpty();
        boolean anvilPage = page == TianshuWorkPage.ANVIL;
        anvilName.setVisible(anvilPage);
        boolean editable = anvilPage && hasInput;
        if (editable != anvilEditable) {
            anvilEditable = editable;
            anvilName.setActive(editable);
            if (!editable && anvilName.isFocused()) terminalUi.clearFocus();
        }
        boolean inputChanged = !ItemStack.matches(observedAnvilInput, menu.getAnvilInput());
        if (inputChanged) observedAnvilInput = menu.getAnvilInput().copy();
        if ((inputChanged || !anvilName.isFocused()) && !anvilName.getRawText().equals(menu.anvilItemName)) {
            // Synchronizing a reopened editor must not send the old input name back over a saved rename.
            anvilName.setText(menu.anvilItemName, false);
            int end = anvilName.getRawText().length();
            anvilName.setCursor(end);
            anvilName.setSelection(end, end);
        }
    }

    private void updateStonecutting(boolean visible) {
        var stonecutter = menu.getStonecutter();
        var stoneInput = stonecutter.getSlot(0).getItem();
        if (!ItemStack.isSameItemSameComponents(observedStoneInput, stoneInput)) {
            observedStoneInput = stoneInput.copy();
            stoneScrollbar.setCurrentScroll(0);
        }
        int maxRow = stoneRecipes.update(stonecutter.getRecipes(), stoneColumns(), stoneScrollbar.getCurrentScroll());
        stoneScrollbar.setRange(0, maxRow, TianshuStonecuttingRecipeGrid.VISIBLE_ROWS);
        if (!visible && stoneRecipes.element().isChildFocused()) terminalUi.clearFocus();
        stoneScrollbar.setVisible(visible);
    }

    private TianshuStonecuttingRecipeGrid.Cell stoneCell(TianshuStonecuttingRecipeGrid.Entry entry) {
        var cell = new TianshuStonecuttingRecipeGrid.Cell(() -> stoneResult(entry.recipe()),
                () -> entry.index() == menu.stoneRecipe, null);
        cell.setId("stoneRecipe" + entry.index());
        cell.setOnClick(event -> {
            menu.selectStoneRecipe(entry.index());
            event.stopPropagation();
        });
        LdlibScreens.tooltip(cell, () -> List.of(stoneResult(entry.recipe()).getHoverName()));
        return cell;
    }

    private UIElement cellSlots(int columns, IntPredicate enabled, IntConsumer scroll) {
        var area = new UIElement().setVisible(false);
        for (int i = 0; i < columns * 3; i++) {
            int index = i;
            var frame = new UIElement().setAllowHitTest(false).style(style -> style.background(
                    IGuiTexture.dynamic(() -> enabled.test(index) ? CELL_SLOT : CELL_SLOT_DISABLED)));
            area.addChild(LdlibScreens.at(frame, i % columns * 18, i / columns * 18,
                    Icon.SLOT_BACKGROUND.width, Icon.SLOT_BACKGROUND.height));
        }
        area.addEventListener(UIEvents.MOUSE_WHEEL, event -> {
            if (event.deltaY != 0) {
                scroll.accept(-(int) Math.signum(event.deltaY));
                event.stopPropagation();
            }
        });
        return area;
    }

    private void positionRow(SlotSemantic semantic, int[] xs, int y) {
        var slots = menu.getSlots(semantic);
        for (int i = 0; i < slots.size(); i++) { slots.get(i).x = xs[i]; slots.get(i).y = y; }
    }

    @Override public boolean mouseClicked(double x, double y, int button) {
        if (button==GLFW.GLFW_MOUSE_BUTTON_MIDDLE && hasAltDown() && menu.canUseWorkstations()
                && getSlotUnderMouse() instanceof appeng.client.gui.me.common.RepoSlot repo && repo.getEntry()!=null) {
            var entry=repo.getEntry();
            var key=entry.getWhat();
            if (key==null || entry.getSerial()<0) return true;
            if (menu.workPage == TianshuWorkPage.CELL && menu.getCell().getItem() instanceof com.moakiee.ae2lt.item.SmartFilterItem) {
                getMinecraft().pushGuiLayer(new SmartFilterPanel(menu));
            } else if (key instanceof appeng.api.stacks.AEItemKey || key instanceof appeng.api.stacks.AEFluidKey) {
                menu.sampleSerial(entry.getSerial());
                getMinecraft().pushGuiLayer(new SupplyPanel(menu,key));
            }
            return true;
        }
        if (handleMaintenanceClick(button)) return true;
        if (menu.workPage == TianshuWorkPage.CELL && hasControlDown()
                && button == org.lwjgl.glfw.GLFW.GLFW_MOUSE_BUTTON_MIDDLE
                && getSlotUnderMouse() instanceof appeng.client.gui.me.common.RepoSlot repoSlot) {
            var entry = repoSlot.getEntry();
            if (entry != null && entry.getWhat() != null) {
                var mark = appeng.api.stacks.GenericStack.wrapInItemStack(entry.getWhat(), 1);
                for (var slot : menu.getSlots(Ae2ltSlotSemantics.TIANSHU_CELL_CONFIG)) {
                    if (slot instanceof appeng.menu.slot.FakeSlot fake && fake.isSlotEnabled()
                            && fake.getItem().isEmpty() && fake.canSetFilterTo(mark)) {
                        fake.setFilterTo(mark);
                        break;
                    }
                }
            }
            return true;
        }
        return super.mouseClicked(x, y, button);
    }

    @Override
    public void drawBG(GuiGraphics graphics, int offsetX, int offsetY, int mouseX, int mouseY, float partialTicks) {
        super.drawBG(graphics, offsetX, offsetY, mouseX, mouseY, partialTicks);
    }

    private void layoutWorkArea() {
        var frame = workAreaBounds();
        workAreaFrame(frame.getX(), frame.getY(), frame.getWidth(), frame.getHeight());
        if (menu.workPage == TianshuWorkPage.EXPERIENCE) return;
        boolean compact = menu.hasCompactWorkArea();
        if (menu.workPage == TianshuWorkPage.SMITHING && !compact) {
            workAreaSprite(SMITHING_BACKGROUND, 8, imageHeight - 165, 124, 66);
            return;
        }
        if (menu.workPage == TianshuWorkPage.STONECUTTING && !compact) {
            workAreaSprite(STONE_BACKGROUND, 8, imageHeight - 165, 124, 66);
        }
        if (compact && menu.workPage == TianshuWorkPage.STONECUTTING) {
            workAreaFrame(93, imageHeight - 157, 72, 48);
            // Match AE2's baked track: the 7px handle overhangs the 5px groove by one pixel on each side.
            var track = stoneScrollbarBounds;
            workAreaSprite(STONE_SCROLLBAR_TRACK, track.getX() + 1, track.getY() - 1,
                    5, track.getHeight() + 2);
            workAreaSprite(WORK_ARROW_DOWN, 167, imageHeight - 138, 16, 16);
        }
        if (menu.workPage == TianshuWorkPage.CELL) {
            cellSlot(compact ? 92 : 12, imageHeight - 143, !menu.getCell().isEmpty());
            workSlot(compact ? 92 : 12, imageHeight - 125);

        }
        for (var semantic : WORK_SLOTS) {
            if (semantic == Ae2ltSlotSemantics.TIANSHU_CELL_CONFIG || semantic == Ae2ltSlotSemantics.TIANSHU_CELL_UPGRADE) continue;
            for (var slot : menu.getSlots(semantic)) {
                if (slot.x < 0 || slot.y < 0 || !slot.isActive()) continue;
                workSlot(slot.x, slot.y);
            }
        }
        if (compact && menu.workPage == TianshuWorkPage.SMITHING) {
            // Keep the native template/base/addition empty-slot hints at full icon size.
            var smithingSlots = menu.getSlots(Ae2ltSlotSemantics.TIANSHU_SMITHING);
            for (int i = 0; i < 3; i++) {
                var slot = smithingSlots.get(i);
                workAreaSprite(SMITHING_HINTS.get(i), slot.x, slot.y, 16, 16);
            }
            workAreaSprite(WORK_ARROW, 146, imageHeight - 142, 16, 16);
        } else if (menu.workPage == TianshuWorkPage.ANVIL) {
            workAreaSprite(WORK_ARROW, compact ? 146 : 106, imageHeight - (compact ? 137 : 133), 16, 16);
        }
    }

    protected Rect2i workAreaBounds() {
        return new Rect2i(7, imageHeight - 166, 162, 68);
    }

    private void workAreaFrame(int x, int y, int width, int height) {
        // Reuse the terminal's frame and panel texture, including changes supplied by resource packs.
        workAreaSprite(FRAME_INTERIOR, x + 1, y + 1, width - 2, height - 2);
        workAreaSprite(FRAME_TOP, x, y, width, 1);
        // The native inset has a two-pixel shadow immediately below its white top edge.
        workAreaSprite(FRAME_SHADOW, x + 1, y + 1, width - 2, 2);
        workAreaSprite(FRAME_BOTTOM, x, y + height - 1, width, 1);
        workAreaSprite(FRAME_LEFT, x, y + 1, 1, height - 2);
        workAreaSprite(FRAME_RIGHT, x + width - 1, y + 1, 1, height - 2);
    }

    private void workAreaSprite(IGuiTexture texture, int x, int y, int width, int height) {
        int index = workAreaSpriteCount++;
        UIElement sprite;
        if (index == workArea.getChildren().size()) {
            sprite = new UIElement().setAllowHitTest(false);
            workArea.addChild(sprite);
        } else {
            sprite = workArea.getChildren().get(index);
        }
        sprite.setVisible(true);
        if (sprite.getStyle().backgroundTexture() != texture) {
            sprite.style(style -> style.background(texture));
        }
        LdlibScreens.at(sprite, x, y, width, height);
    }

    private static SpriteTexture patternSprite(int x, int y, int width, int height) {
        return TianshuEncodingModePanel.PATTERN_MODES_ATLAS.slice(x, y, width, height);
    }

    private static SpriteTexture craftingSprite(int x, int y, int width, int height) {
        return CRAFTING_ATLAS.slice(x, y, width, height);
    }

    private void workSlot(int x, int y) {
        // Use AE2's standalone slot; a grid cell includes its neighbours' shared border colors.
        workAreaSprite(WORK_SLOT, x - 1, y - 1, 18, 18);
    }

    private void cellSlot(int x, int y, boolean enabled) {
        // Same optional-slot texture and disabled opacity used by AE2's cell workbench.
        workAreaSprite(enabled ? CELL_SLOT : CELL_SLOT_DISABLED, x - 1, y - 1,
                Icon.SLOT_BACKGROUND.width, Icon.SLOT_BACKGROUND.height);
    }

    @Override
    protected void buildTerminalControls(UIElement root, Rect2i screen) {
        var screenStyle = getStyle();

        tabs.clear();
        workAreaSpriteCount = 0;
        workArea = new UIElement().setAllowHitTest(false);
        root.addChild(LdlibScreens.at(workArea, 0, 0, imageWidth, imageHeight));
        cellConfigSlots = cellSlots(3, index -> menu.isCellMarkVisible(menu.cellConfigRow * 3 + index),
                delta -> menu.setCellConfigRow(menu.cellConfigRow + delta));
        cellUpgradeSlots = cellSlots(1, index -> menu.isCellUpgradeVisible(menu.cellUpgradeRow + index),
                delta -> menu.setCellUpgradeRow(menu.cellUpgradeRow + delta));
        boolean compactCell = menu.hasCompactWorkArea();
        root.addChild(LdlibScreens.at(cellConfigSlots, compactCell ? 111 : 41, imageHeight - 162, 54, 54));
        root.addChild(LdlibScreens.at(cellUpgradeSlots, compactCell ? 167 : 118, imageHeight - 162, 18, 54));

        int previousScroll = stoneScrollbar == null ? 0 : stoneScrollbar.getCurrentScroll();
        var scrollbarStyle = screenStyle.getWidget("stonecuttingPatternModeScrollbar");
        var scrollbarPosition = scrollbarStyle.resolve(screen);
        stoneScrollbar = new LdlibIntegerRows(scrollbarStyle.getHeight(), 1);
        stoneScrollbar.setId("stonecuttingPatternModeScrollbar");
        stoneScrollbarBounds = new Rect2i(scrollbarPosition.getX(), scrollbarPosition.getY(),
                stoneScrollbar.thumbWidth(), scrollbarStyle.getHeight());
        stoneRecipes = new TianshuStonecuttingRecipeGrid(this::stoneCell);
        boolean compactStone = menu.hasCompactWorkArea();
        int areaX = compactStone ? 93 : 33;
        int areaY = imageHeight - (compactStone ? 157 : 155);
        int areaWidth = compactStone ? 72 : 93;
        int areaHeight = compactStone ? 48 : 46;
        var firstRecipe = screenStyle.getWidget("stoneRecipe0").resolve(screen);
        int insetX = firstRecipe.getX() - areaX;
        int insetY = firstRecipe.getY() - areaY;
        int gridWidth = stoneColumns() * TianshuStonecuttingRecipeGrid.CELL_WIDTH;
        int gridHeight = TianshuStonecuttingRecipeGrid.VISIBLE_ROWS * TianshuStonecuttingRecipeGrid.CELL_HEIGHT;
        stoneRecipes.element().layout(layout -> layout.paddingLeft(insetX).paddingTop(insetY)
                .paddingRight(areaWidth - insetX - gridWidth).paddingBottom(areaHeight - insetY - gridHeight));
        stoneRecipes.element().addEventListener(UIEvents.MOUSE_DOWN, event -> event.stopPropagation());
        // Native wheel events bubble from the list to its row scrollbar; the thumb stays in front.
        stoneScrollbar.setOverflowVisible(true);
        stoneScrollbar.scrollContainer.setOverflowVisible(true);
        stoneScrollbar.scrollContainer.addChildAt(LdlibScreens.at(stoneRecipes.element(),
                areaX - scrollbarPosition.getX(), areaY - scrollbarPosition.getY(), areaWidth, areaHeight), 0);
        root.addChild(LdlibScreens.at(stoneScrollbar, stoneScrollbarBounds.getX(), stoneScrollbarBounds.getY(),
                stoneScrollbarBounds.getWidth(), stoneScrollbarBounds.getHeight()));
        stoneScrollbar.setRange(0, (menu.getStonecutter().getNumRecipes() + stoneColumns() - 1) / stoneColumns()
                - TianshuStonecuttingRecipeGrid.VISIBLE_ROWS, TianshuStonecuttingRecipeGrid.VISIBLE_ROWS);
        stoneScrollbar.setCurrentScroll(previousScroll);
        stoneScrollbar.setVisible(false);

        for (var page : TianshuWorkPage.values()) {
            var label = Component.translatable(page.translationKey());
            if (page == TianshuWorkPage.CELL) label.append("\n").append(Component.translatable("ae2lt.tianshu.work.cell_mark_hint"));
            var glyph = switch (page) {
                case CRAFTING -> LdlibAe2Icons.texture(Icon.TAB_CRAFTING);
                case SMITHING -> LdlibAe2Icons.texture(Icon.TAB_SMITHING);
                case STONECUTTING -> LdlibAe2Icons.texture(Icon.TAB_STONECUTTING);
                case ANVIL -> itemGlyph(new ItemStack(ModBlocks.OVERLOAD_ALLOY_ANVIL.get()));
                case EXPERIENCE -> itemGlyph(new ItemStack(Items.EXPERIENCE_BOTTLE));
                case CELL -> itemGlyph(AEBlocks.CELL_WORKBENCH.stack());
            };
            var bounds = screenStyle.getWidget("workTab" + page.ordinal());
            var at = bounds.resolve(screen);
            int width = bounds.getWidth() != 0 ? bounds.getWidth() : 22;
            int height = bounds.getHeight() != 0 ? bounds.getHeight() : 22;
            tabs.add(new Rect2i(at.getX(), at.getY(), width, height));
            addSpot(root, tab(page, glyph, height), at.getX(), at.getY(), width, height, () -> List.of(label));
        }

        var clearPosition = screenStyle.getWidget("clearCraftingGrid").resolve(screen);
        var playerPosition = screenStyle.getWidget("clearToPlayerInv").resolve(screen);
        var stash = ButtonToolTips.Stash.text().copy().append("\n").append(ButtonToolTips.StashDesc.text());
        var stashToPlayer = ButtonToolTips.StashToPlayer.text().copy()
                .append("\n").append(ButtonToolTips.StashToPlayerDesc.text());
        clearGrid = addSpot(root, smallButton(Icon.S_ARROW_UP, () -> menu.clearWorkInputs(false)),
                clearPosition.getX(), clearPosition.getY(), 8, 8, () -> List.of(stash));
        clearToPlayer = addSpot(root, smallButton(Icon.S_ARROW_DOWN, () -> menu.clearWorkInputs(true)),
                playerPosition.getX(), playerPosition.getY(), 8, 8, () -> List.of(stashToPlayer));
        var previous = Component.translatable("ae2lt.tianshu.work.previous_page");
        var next = Component.translatable("ae2lt.tianshu.work.next_page");
        previousCell = styledSpot(root, screen, "previousCell", smallButton(Icon.S_ARROW_UP,
                () -> menu.setCellConfigRow(menu.cellConfigRow - 1)), () -> List.of(previous));
        nextCell = styledSpot(root, screen, "nextCell", smallButton(Icon.S_ARROW_DOWN,
                () -> menu.setCellConfigRow(menu.cellConfigRow + 1)), () -> List.of(next));
        previousUpgrade = styledSpot(root, screen, "previousUpgrade", smallButton(Icon.S_ARROW_UP,
                () -> menu.setCellUpgradeRow(menu.cellUpgradeRow - 1)), () -> List.of(previous));
        nextUpgrade = styledSpot(root, screen, "nextUpgrade", smallButton(Icon.S_ARROW_DOWN,
                () -> menu.setCellUpgradeRow(menu.cellUpgradeRow + 1)), () -> List.of(next));
        fuzzy = styledSpot(root, screen, "cellFuzzy",
                iconButton(() -> fuzzyIcon(menu.cellFuzzyMode), this::cycleCellFuzzyMode),
                () -> List.of(ButtonToolTips.FuzzyMode.text(), fuzzyHint(menu.cellFuzzyMode).text()));
        keepCellConfig = styledSpot(root, screen, "cellKeepConfig", iconButton(
                () -> menu.cellCopyMode == CopyMode.CLEAR_ON_REMOVE ? Icon.COPY_MODE_ON : Icon.COPY_MODE_OFF,
                () -> menu.setCellCopyMode(menu.cellCopyMode == CopyMode.CLEAR_ON_REMOVE
                        ? CopyMode.KEEP_ON_REMOVE : CopyMode.CLEAR_ON_REMOVE)),
                () -> List.of(GuiText.CopyMode.text(), GuiText.CopyModeDesc.text(),
                        Component.translatable(menu.cellCopyMode == CopyMode.CLEAR_ON_REMOVE
                                ? "ae2lt.tianshu.work.cell_copy_clear" : "ae2lt.tianshu.work.cell_copy_keep")));
        topUp = LdlibScreens.at(root, screenStyle, screen, "topUp", LdlibToolbarButton.toolbar(0, 0,
                () -> LdlibAe2Icons.texture(Icon.S_ARROW_UP),
                () -> menu.supply(new com.moakiee.ae2lt.logic.tianshu.terminal.PersonalSupply.Edit("anvil", 0, 0, 0, 0, 0, 0, 0)),
                () -> List.of(TerminalPanel.text("anvil"))), 16, 16);
        smartButton = LdlibScreens.at(root, screenStyle, screen, "smartButton", LdlibToolbarButton.toolbar(0, 0,
                () -> LdlibAe2Icons.texture(Icon.COG),
                () -> getMinecraft().pushGuiLayer(new SmartFilterPanel(menu)),
                () -> List.of(TerminalPanel.text("smart"))), 16, 16);
        keepName = LdlibScreens.at(root, screenStyle, screen, "keepName", LdlibToolbarButton.toolbar(0, 0,
                () -> LdlibAe2Icons.texture(menu.keepAnvilName ? Icon.COPY_MODE_ON : Icon.COPY_MODE_OFF),
                menu::toggleKeepAnvilName,
                () -> List.of(Component.translatable(menu.keepAnvilName ? "ae2lt.tianshu.keep_on" : "ae2lt.tianshu.keep_off"))),
                16, 16);
        for (var spot : List.of(previousCell, nextCell, previousUpgrade, nextUpgrade, fuzzy, keepCellConfig,
                topUp, smartButton, keepName)) {
            spot.setVisible(false);
        }

        anvilName = new TextField();
        LdlibForm.styleField(anvilName, screenStyle.getWidget("anvilName").getHeight(), () -> true);
        int fieldColor = screenStyle.getColor(PaletteColor.TEXTFIELD_TEXT).toARGB();
        anvilName.textFieldStyle(fieldStyle -> fieldStyle.textColor(fieldColor));
        anvilName.setTextValidator(value -> value.length() <= ANVIL_NAME_LIMIT);
        anvilName.setTextResponder(value -> {
            if (anvilEditable) menu.setAnvilName(value);
        });
        anvilName.setActive(false);
        anvilName.setVisible(false);
        anvilEditable = false;
        var nameTip = Component.translatable("ae2lt.tianshu.work.anvil_name");
        styledSpot(root, screen, "anvilName", anvilName, () -> List.of(nameTip));
        experience.mount(root, screenStyle);

        int labelColor = screenStyle.getColor(PaletteColor.DEFAULT_TEXT_COLOR).toARGB();
        cellRange = LdlibScreens.label(Component.empty(), labelColor);
        cellRange.setAllowHitTest(false);
        cellRange.textStyle(textStyle -> textStyle.textAlignHorizontal(Horizontal.CENTER).textWrap(TextWrap.NONE));
        cellRange.setVisible(false);
        var previousBounds = screenStyle.getWidget("previousCell");
        var previousAt = previousBounds.resolve(screen);
        var nextAt = screenStyle.getWidget("nextCell").resolve(screen);
        int rangeLeft = previousAt.getX() + previousBounds.getWidth();
        root.addChild(LdlibScreens.at(cellRange, rangeLeft,
                previousAt.getY() + (previousBounds.getHeight() - font.lineHeight) / 2,
                Math.max(1, nextAt.getX() - rangeLeft), 9));
        anvilPlus = LdlibScreens.label(Component.literal("+"), labelColor);
        anvilPlus.setAllowHitTest(false);
        anvilPlus.setVisible(false);
        boolean compact = menu.hasCompactWorkArea();
        root.addChild(LdlibScreens.at(anvilPlus, compact ? 115 : 58,
                imageHeight - (compact ? 133 : 129), font.width("+") + 1, 9));

        anvilCost = new UIElement().setId("anvilCost").setAllowHitTest(false);
        anvilCost.style(style -> style.background((graphics, mouseX, mouseY, x, y, width, height, ticks) ->
                anvilCostView.renderCost(graphics, (int) x, (int) y, (int) width, (int) mouseX, (int) mouseY)));
        anvilCost.setVisible(false);
        root.addChild(LdlibScreens.at(anvilCost, compact ? 92 : 8, imageHeight - 109, compact ? 93 : 160, 9));

        mountWorkAreaControls(root, screen);
    }

    protected void mountWorkAreaControls(UIElement root, Rect2i bounds) {}

    protected void unmountWorkAreaControls() {}

    protected void updateWorkAreaControls() {}

    private UIElement addSpot(UIElement root, UIElement element, int x, int y, int width, int height,
            Supplier<List<Component>> lines) {
        LdlibScreens.tooltip(element, lines);
        root.addChild(LdlibScreens.at(element, x, y, width, height));
        return element;
    }

    private UIElement styledSpot(UIElement root, Rect2i screen, String id, UIElement element,
            Supplier<List<Component>> lines) {
        var bounds = getStyle().getWidget(id);
        var at = bounds.resolve(screen);
        return addSpot(root, element, at.getX(), at.getY(), bounds.getWidth(), bounds.getHeight(), lines);
    }

    private Button tab(TianshuWorkPage page, IGuiTexture glyph, int height) {
        var normal = LdlibAe2Icons.texture(Icon.HORIZONTAL_TAB);
        var selected = LdlibAe2Icons.texture(Icon.HORIZONTAL_TAB_SELECTED);
        IGuiTexture face = IGuiTexture.dynamic(() -> menu.workPage == page ? selected : normal);
        var button = new Button();
        button.noText();
        button.buttonStyle(buttonStyle -> buttonStyle.baseTexture(face).hoverTexture(face).pressedTexture(face));
        button.setOnClick(event -> menu.setWorkPage(page));
        var image = new UIElement().setAllowHitTest(false).style(style -> style.background(glyph));
        button.addChild(LdlibScreens.at(image, 1, (height - 16) / 2, 16, 16));
        return button;
    }

    private static IGuiTexture itemGlyph(ItemStack stack) {
        return (graphics, mouseX, mouseY, x, y, width, height, ticks) -> {
            graphics.flush();
            var pose = graphics.pose();
            pose.pushPose();
            try {
                // AE2 tabs draw their item at +100; DrawerHelper would change depth and clear the buffer.
                pose.translate(0, 0, 100);
                graphics.renderItem(stack, (int) x, (int) y);
            } finally {
                pose.popPose();
            }
        };
    }

    private static Button smallButton(Icon glyph, Runnable action) {
        var button = new Button();
        button.noText();
        IGuiTexture face = IGuiTexture.dynamic(() -> LdlibAe2Icons.texture(glyph, button.isActive()));
        button.buttonStyle(buttonStyle -> buttonStyle.baseTexture(face).hoverTexture(face).pressedTexture(face));
        button.setOnClick(event -> action.run());
        return button;
    }

    private static Button iconButton(Supplier<Icon> icon, Runnable action) {
        var button = new Button();
        button.noText();
        IGuiTexture face = IGuiTexture.dynamic(() -> LdlibAe2Icons.texture(icon.get()));
        button.buttonStyle(buttonStyle -> buttonStyle.baseTexture(face).hoverTexture(face).pressedTexture(face));
        button.setOnClick(event -> action.run());
        return button;
    }

    private static Icon fuzzyIcon(FuzzyMode mode) {
        return switch (mode) {
            case PERCENT_25 -> Icon.FUZZY_PERCENT_25;
            case PERCENT_50 -> Icon.FUZZY_PERCENT_50;
            case PERCENT_75 -> Icon.FUZZY_PERCENT_75;
            case PERCENT_99 -> Icon.FUZZY_PERCENT_99;
            case IGNORE_ALL -> Icon.FUZZY_IGNORE;
        };
    }

    private static ButtonToolTips fuzzyHint(FuzzyMode mode) {
        return switch (mode) {
            case PERCENT_25 -> ButtonToolTips.FZPercent_25;
            case PERCENT_50 -> ButtonToolTips.FZPercent_50;
            case PERCENT_75 -> ButtonToolTips.FZPercent_75;
            case PERCENT_99 -> ButtonToolTips.FZPercent_99;
            case IGNORE_ALL -> ButtonToolTips.FZIgnoreAll;
        };
    }

    @Override
    protected void releaseTerminalControls() {
        unmountWorkAreaControls();
        anvilName.blur();
    }

    @Override public void drawFG(GuiGraphics graphics, int offsetX, int offsetY, int mouseX, int mouseY) {
        super.drawFG(graphics, offsetX, offsetY, mouseX, mouseY);
        // The tree is drawn before the slots, so its hover text is drawn here, above them.
        var lines = terminalUi == null ? null : terminalUi.getTooltipTexts();
        if (lines != null && !lines.isEmpty()) {
            var pose = graphics.pose();
            pose.pushPose();
            try {
                pose.translate(-offsetX, -offsetY, 0);
                graphics.renderComponentTooltip(font, lines, mouseX, mouseY);
            } finally {
                pose.popPose();
            }
        }
    }

    private boolean editingAnvilName() {
        return terminalUi != null && anvilEditable && anvilName.isFocused();
    }

    @Override public boolean keyPressed(int key, int scanCode, int modifiers) {
        if ((experience.isTargetFocused() || editingAnvilName()) && key != GLFW.GLFW_KEY_ESCAPE) {
            terminalUi.getWidget().keyPressed(key, scanCode, modifiers);
            return true;
        }
        return super.keyPressed(key, scanCode, modifiers);
    }

    @Override public boolean charTyped(char character, int modifiers) {
        // MEStorageScreen consumes spaces while its search is empty; anvil/XP fields have their own editors.
        if (experience.isTargetFocused() || editingAnvilName()) return terminalUi.getWidget().charTyped(character, modifiers);
        return super.charTyped(character, modifiers);
    }

    @Override public void onClose() {
        if (AEConfig.instance().isClearGridOnClose()) {
            // AE2's close preference applies to its original 3x3 grid, even while another page is shown.
            menu.setWorkPage(TianshuWorkPage.CRAFTING);
            menu.clearCraftingGrid();
        }
        super.onClose();
    }

    List<Component> experienceButtonTooltip(int index) {
        return experience.buttonTooltip(index);
    }

    private ItemStack stoneResult(RecipeHolder<StonecutterRecipe> recipe) {
        return recipe.value().getResultItem(menu.getPlayer().registryAccess());
    }

    private void cycleCellFuzzyMode() {
        List<FuzzyMode> modes = List.copyOf(Settings.FUZZY_MODE.getValues());
        int step = isHandlingRightClick() ? -1 : 1;
        int next = Math.floorMod(modes.indexOf(menu.cellFuzzyMode) + step, modes.size());
        menu.setCellFuzzyMode(modes.get(next));
    }
}
