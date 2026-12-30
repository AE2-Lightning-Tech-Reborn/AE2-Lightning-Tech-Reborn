package com.moakiee.ae2lt.client.tianshu;

import appeng.client.gui.Icon;
import com.lowdragmc.lowdraglib2.gui.texture.IGuiTexture;
import com.lowdragmc.lowdraglib2.gui.ui.UIElement;
import com.lowdragmc.lowdraglib2.gui.ui.elements.Button;
import com.moakiee.ae2lt.client.ldlib.LdlibAe2Icons;
import com.moakiee.ae2lt.client.ldlib.LdlibScreens;
import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;

/** Controls belonging to the terminal's single encoding tree. */
final class TianshuEncodingControls {
    private TianshuEncodingControls() {
    }

    static UIElement icon(Supplier<Icon> glyph, Runnable action, Supplier<List<Component>> tooltip) {
        var button = new Button().noText();
        var face = IGuiTexture.dynamic(() -> LdlibAe2Icons.texture(glyph.get()));
        button.buttonStyle(s -> s.baseTexture(face).hoverTexture(face).pressedTexture(face));
        button.setOnClick(event -> {
            event.stopPropagation();
            action.run();
        });
        LdlibScreens.tooltip(button, tooltip);
        return button;
    }

    static UIElement tab(IGuiTexture icon, BooleanSupplier selected, Component tooltip, Runnable action) {
        var button = new Button().noText();
        button.setOverflowVisible(true);
        var face = IGuiTexture.dynamic(() -> LdlibAe2Icons.texture(button.isFocused()
                ? Icon.HORIZONTAL_TAB_FOCUS : selected.getAsBoolean()
                        ? Icon.HORIZONTAL_TAB_SELECTED : Icon.HORIZONTAL_TAB));
        button.buttonStyle(s -> s.baseTexture(face).hoverTexture(face).pressedTexture(face));
        button.setOnClick(event -> {
            event.stopPropagation();
            action.run();
        });
        var image = new UIElement().setAllowHitTest(false).style(s -> s.background(icon));
        button.addChild(LdlibScreens.at(image, 3, 2, 16, 16));
        LdlibScreens.tooltip(button, () -> List.of(tooltip));
        return button;
    }

    static IGuiTexture tabItem(ItemStack stack) {
        return (graphics, mouseX, mouseY, x, y, width, height, ticks) -> {
            graphics.flush();
            var pose = graphics.pose();
            pose.pushPose();
            try {
                pose.translate(0, 0, 100);
                graphics.renderItem(stack, (int) x, (int) y);
                graphics.renderItemDecorations(Minecraft.getInstance().font, stack, (int) x, (int) y);
            } finally {
                pose.popPose();
            }
        };
    }
}
