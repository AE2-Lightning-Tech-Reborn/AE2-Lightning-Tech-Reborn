package com.moakiee.ae2lt.client.compat;

import appeng.menu.SlotSemantics;
import com.illusivesoulworks.polymorph.api.client.widgets.PlayerRecipesWidget;
import com.moakiee.ae2lt.client.tianshu.TianshuCraftingTermScreen;
import com.moakiee.ae2lt.logic.tianshu.terminal.TianshuWorkPage;
import com.moakiee.ae2lt.menu.Ae2ltSlotSemantics;
import com.mojang.datafixers.util.Pair;
import java.util.Collections;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.WidgetSprites;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.inventory.Slot;

/** Polymorph recipe selector for the custom Tianshu crafting-terminal screen. */
final class TianshuCraftingTerminalWidget extends PlayerRecipesWidget {
    private static final WidgetSprites OUTPUT = sprites("output_button");
    private static final WidgetSprites CURRENT_OUTPUT = sprites("current_output");
    private static final WidgetSprites SELECTOR = sprites("selector_button");

    private final TianshuCraftingTermScreen<?> screen;
    private final boolean polyengLoaded;
    private final Slot craftingResultSlot;
    private final Slot smithingResultSlot;
    private TianshuWorkPage lastWorkPage;
    private int lastSlotX = Integer.MIN_VALUE;
    private int lastSlotY = Integer.MIN_VALUE;

    TianshuCraftingTerminalWidget(TianshuCraftingTermScreen<?> screen, boolean polyengLoaded) {
        super(screen, screen.getMenu().getSlots(SlotSemantics.CRAFTING_RESULT).getFirst());
        this.screen = screen;
        this.polyengLoaded = polyengLoaded;
        this.craftingResultSlot = screen.getMenu().getSlots(SlotSemantics.CRAFTING_RESULT).getFirst();
        this.smithingResultSlot = screen.getMenu().getSlots(Ae2ltSlotSemantics.TIANSHU_SMITHING).getLast();
        this.lastWorkPage = screen.getMenu().workPage;
    }

    @Override
    public Slot getOutputSlot() {
        return screen.getMenu().workPage == TianshuWorkPage.SMITHING ? smithingResultSlot : craftingResultSlot;
    }

    @Override
    public int getYPos() {
        var slot = getOutputSlot();
        // Compact WCT crafting and the smithing page place clear buttons directly above the output slot.
        return screen.getMenu().workPage == TianshuWorkPage.SMITHING || screen.getMenu().hasCompactWorkArea()
                ? slot.y - WIDGET_Y_OFFSET - 7
                : super.getYPos();
    }

    @Override
    public void selectRecipe(ResourceLocation id) {
        super.selectRecipe(id);
        var page = screen.getMenu().workPage;
        if (!isPageSupported(page)) return;
        screen.getMenu().getPlayer().level().getRecipeManager().byKey(id)
                .ifPresent(recipe -> screen.getMenu().refreshPolymorphRecipe(page));
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        if (syncState()) super.render(graphics, mouseX, mouseY, partialTick);
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        return syncState() && super.mouseClicked(mouseX, mouseY, button);
    }

    @Override
    public Pair<WidgetSprites, WidgetSprites> getOutputSprites() {
        return polyengLoaded ? Pair.of(OUTPUT, CURRENT_OUTPUT) : super.getOutputSprites();
    }

    @Override
    public WidgetSprites getSelectorSprites() {
        return polyengLoaded ? SELECTOR : super.getSelectorSprites();
    }

    private boolean syncState() {
        var menu = screen.getMenu();
        var page = menu.workPage;
        if (page != lastWorkPage) {
            lastWorkPage = page;
            if (selectionWidget != null) selectionWidget.setActive(false);
            if (openButton != null && selectionWidget != null) setRecipesList(Collections.emptySet(), null);
            if (menu.canUseWorkstations() && isPageSupported(page)) {
                menu.refreshPolymorphRecipe(page);
            }
        }
        if (!menu.canUseWorkstations() || !isPageSupported(page)) {
            if (selectionWidget != null) selectionWidget.setActive(false);
            return false;
        }
        var slot = getOutputSlot();
        if (!slot.isActive() || slot.x < 0 || slot.y < 0 || (slot.x == 0 && slot.y == 0)) {
            if (selectionWidget != null) selectionWidget.setActive(false);
            return false;
        }
        if (slot.x != lastSlotX || slot.y != lastSlotY) {
            lastSlotX = slot.x;
            lastSlotY = slot.y;
            if (openButton != null && selectionWidget != null) resetWidgetOffsets();
        }
        return true;
    }

    private boolean isPageSupported(TianshuWorkPage page) {
        return (page == TianshuWorkPage.CRAFTING && polyengLoaded) || page == TianshuWorkPage.SMITHING;
    }

    private static WidgetSprites sprites(String name) {
        return new WidgetSprites(
                ResourceLocation.fromNamespaceAndPath("polyeng", name),
                ResourceLocation.fromNamespaceAndPath("polyeng", name + "_highlighted"));
    }
}
