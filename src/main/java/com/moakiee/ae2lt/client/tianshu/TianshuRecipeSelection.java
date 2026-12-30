package com.moakiee.ae2lt.client.tianshu;

import com.lowdragmc.lowdraglib2.gui.texture.VanillaSpriteTexture;
import com.lowdragmc.lowdraglib2.gui.ui.UIElement;
import com.lowdragmc.lowdraglib2.gui.ui.elements.Button;
import com.lowdragmc.lowdraglib2.gui.ui.event.UIEvents;
import com.lowdragmc.lowdraglib2.gui.util.DrawerHelper;
import com.lowdragmc.lowdraglib2.gui.util.UISoundUtils;
import com.moakiee.ae2lt.client.ldlib.LdlibScreens;
import com.moakiee.ae2lt.logic.tianshu.terminal.TianshuEncodingMode;
import appeng.menu.SlotSemantics;
import java.util.List;
import java.util.function.Consumer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

/** Recipe choices in the terminal's existing tree; no optional-mod classes or separate UI host. */
public final class TianshuRecipeSelection extends UIElement {
    public record Recipe(ResourceLocation id, ItemStack output) {}

    private static final VanillaSpriteTexture IDLE = sprite("output_button");
    private static final VanillaSpriteTexture HOVER = sprite("output_button_highlighted");
    private static final VanillaSpriteTexture SELECTED = sprite("current_output");
    private static final VanillaSpriteTexture SELECTED_HOVER = sprite("current_output_highlighted");

    private final TianshuPatternEncodingTermScreen<?> screen;
    private final Button selector = new Button().noText();
    private final UIElement outputs = new UIElement().setAllowHitTest(false).setOverflowVisible(true);
    private final UIElement dismiss = new UIElement();
    private @Nullable ResourceLocation selected;

    TianshuRecipeSelection(TianshuPatternEncodingTermScreen<?> screen) {
        this.screen = screen;
        setAllowHitTest(false);
        setOverflowVisible(true);
        style(style -> style.zIndex(600));
        dismiss.style(style -> style.zIndex(-1));
        addEventListener(UIEvents.MOUSE_DOWN, event -> {
            if (outputs.isVisible()) {
                setExpanded(false);
                event.stopPropagation();
            }
        });
        var normal = sprite("selector_button");
        var hover = sprite("selector_button_highlighted");
        selector.buttonStyle(style -> style.baseTexture(normal).hoverTexture(hover).pressedTexture(hover));
        selector.setOnClick(event -> {
            setExpanded(!outputs.isVisible());
            event.stopPropagation();
        });
        selector.setVisible(false);
        setExpanded(false);
        addChildren(dismiss, selector, outputs);
    }

    public void setRecipes(List<Recipe> recipes, @Nullable ResourceLocation selected, boolean available,
            Consumer<ResourceLocation> select) {
        this.selected = selected;
        selector.setVisible(available);
        outputs.clearAllChildren();
        // Match Polymorph's centered 25px row, including the 13px offset for even counts.
        int left = -25 * (recipes.size() / 2) + (recipes.size() % 2 == 0 ? 13 : 0);
        for (var recipe : recipes) {
            var button = new Button().noText();
            button.buttonStyle(style -> style
                    .baseTexture(LdlibScreens.either(() -> recipe.id().equals(this.selected), SELECTED, IDLE))
                    .hoverTexture(LdlibScreens.either(() -> recipe.id().equals(this.selected), SELECTED_HOVER, HOVER))
                    .pressedTexture(LdlibScreens.either(() -> recipe.id().equals(this.selected), SELECTED_HOVER, HOVER)));
            Runnable choose = () -> {
                select.accept(recipe.id());
                setExpanded(false);
            };
            button.setOnClick(event -> {
                choose.run();
                event.stopPropagation();
            });
            button.addEventListener(UIEvents.MOUSE_DOWN, event -> {
                if (event.button == 1) {
                    UISoundUtils.playButtonClickSound();
                    choose.run();
                    event.stopPropagation();
                }
            });
            var item = new UIElement().setAllowHitTest(false);
            item.style(style -> style.background((graphics, mouseX, mouseY, x, y, width, height, ticks) -> {
                var pose = graphics.pose();
                pose.pushPose();
                try {
                    // Root frames are at 600; DrawerHelper adds 232, giving the original item depth 700.
                    pose.translate(0, 0, 700 - 600 - 232);
                    DrawerHelper.drawItemStack(graphics, recipe.output(), (int) x, (int) y, 0xFFFFFFFF, null);
                } finally {
                    pose.popPose();
                }
            }));
            button.addChild(LdlibScreens.at(item, 4, 4, 16, 16));
            LdlibScreens.itemTooltip(button, recipe::output);
            outputs.addChild(LdlibScreens.at(button, left, 0, 25, 25));
            left += 25;
        }
    }

    public void resetRecipes() {
        selector.setVisible(false);
        outputs.clearAllChildren();
        setExpanded(false);
        selected = null;
    }

    public void highlight(ResourceLocation id) {
        selected = id;
    }

    public boolean isExpanded() {
        return isVisible() && outputs.isVisible();
    }

    private void setExpanded(boolean expanded) {
        outputs.setVisible(expanded);
        dismiss.setVisible(expanded);
    }

    void update() {
        setVisible(screen.getMenu().tianshuMode == TianshuEncodingMode.CRAFTING);
        var slot = screen.getMenu().getSlots(SlotSemantics.CRAFTING_RESULT).getFirst();
        LdlibScreens.at(selector, slot.x, slot.y - 22, 16, 16);
        LdlibScreens.at(outputs, slot.x - 4, slot.y - 48, 0, 0);
        LdlibScreens.at(dismiss, -screen.getGuiLeft(), -screen.getGuiTop(), screen.width, screen.height);
    }

    private static VanillaSpriteTexture sprite(String name) {
        return VanillaSpriteTexture.of(ResourceLocation.fromNamespaceAndPath("polyeng", name));
    }
}
