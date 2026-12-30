package com.moakiee.ae2lt.ui;

import appeng.api.client.AEKeyRendering;
import appeng.api.stacks.AEKey;
import appeng.api.stacks.AmountFormat;
import appeng.client.gui.Icon;
import appeng.client.gui.me.common.StackSizeRenderer;
import com.lowdragmc.lowdraglib2.gui.ui.UIElement;
import com.lowdragmc.lowdraglib2.gui.ui.data.Horizontal;
import com.lowdragmc.lowdraglib2.gui.ui.elements.Label;
import com.moakiee.ae2lt.client.ldlib.LdlibAe2Icons;
import com.moakiee.ae2lt.client.ldlib.LdlibScreens;
import java.util.ArrayList;
import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.Nullable;

/** Client-only drawing of the Overloaded Interface's ghost, proxy and amount widgets. */
public final class NativeInterfaceClient {
    private NativeInterfaceClient() {
    }

    /** What one cell shows: the key and its amount; {@code key} is null for an empty cell. */
    public record Cell(@Nullable AEKey key, long amount) {
        public static final Cell EMPTY = new Cell(null, 0);
    }

    /**
     * Draws {@code cell}'s key as AE2 draws a slot's stack, with its amount in the small corner label, and adds
     * the key's tooltip (plus {@code extraLines}). Items show their amount from two up; other types always.
     */
    public static void decorateCell(UIElement element, Supplier<Cell> cell, Supplier<List<Component>> extraLines) {
        element.style(s -> s.background((graphics, mouseX, mouseY, x, y, width, height, ticks) -> {
            var shown = cell.get();
            int left = (int) x;
            int top = (int) y;
            if (shown.key() != null) {
                var minecraft = Minecraft.getInstance();
                AEKeyRendering.drawInGui(minecraft, graphics, left, top, shown.key());
                boolean item = shown.key().getType() == appeng.api.stacks.AEKeyType.items();
                if (shown.amount() > (item ? 1 : 0)) {
                    StackSizeRenderer.renderSizeLabel(graphics, minecraft.font, left, top,
                            shown.key().formatAmount(shown.amount(), AmountFormat.SLOT));
                }
            }
            if (mouseX >= left && mouseX < left + 16 && mouseY >= top && mouseY < top + 16) {
                NativeUiClient.drawSlotHover(graphics, left, top, 16, 16);
            }
        }));
        LdlibScreens.tooltip(element, () -> {
            var shown = cell.get();
            if (shown.key() == null) {
                return List.of();
            }
            var lines = new ArrayList<>(AEKeyRendering.getTooltip(shown.key()));
            lines.addAll(extraLines.get());
            return lines;
        });
    }

    /** The cog that opens the amount menu; it drops one pixel while hovered, as the AE2 screen drew it. */
    public static void decorateAmountButton(UIElement element, Supplier<List<Component>> tooltip) {
        var focused = LdlibAe2Icons.texture(Icon.COG);
        var normal = LdlibAe2Icons.texture(Icon.COG_DISABLED);
        element.style(s -> s.background((graphics, mouseX, mouseY, x, y, width, height, ticks) -> {
            boolean hovered = mouseX >= x && mouseX < x + 16 && mouseY >= y && mouseY < y + 16;
            (hovered ? focused : normal).draw(graphics, mouseX, mouseY, x, y + 1 + (hovered ? 1 : 0), 16, 16, ticks);
        }));
        LdlibScreens.tooltip(element, tooltip);
        NativeUiClient.playClickSound(element);
    }

    /** The 20x20 priority tab; the native session handles its click on the server. */
    public static UIElement priorityTab() {
        return priorityTab(appeng.core.localization.GuiText.Priority.text());
    }

    public static UIElement priorityTab(Component tooltip) {
        return com.moakiee.ae2lt.client.ldlib.LdlibToolbarButton.tab(0, 0, Icon.PRIORITY, () -> { }, tooltip);
    }

    /** The green infinity mark above an unlimited slot. */
    public static Label unlimitedMark() {
        var label = LdlibScreens.label(Component.literal("∞"), 0xFF00FF00);
        label.setAllowHitTest(false);
        label.textStyle(textStyle -> textStyle.textShadow(true));
        return label;
    }

    /** The "page/total" label centred at the top of the cells. */
    public static Label pageIndicator(int color) {
        var label = LdlibScreens.label(Component.empty(), color);
        label.setAllowHitTest(false);
        label.textStyle(textStyle -> textStyle.textAlignHorizontal(Horizontal.CENTER));
        return label;
    }

    public static void setVisible(UIElement element, BooleanSupplier visible) {
        boolean show = visible.getAsBoolean();
        if (element.isVisible() != show) {
            element.setVisible(show);
        }
    }

    public static int textWidth(String text) {
        return Minecraft.getInstance().font.width(text);
    }

    /** Opens the Vacuum Card panel on the client and relays its actions through the LDLib root. */
    public static void attachVacuumPanel(UIElement button, net.minecraft.world.entity.player.Player player,
            UIElement root, java.util.function.LongSupplier state) {
        button.addEventListener(com.lowdragmc.lowdraglib2.gui.ui.event.UIEvents.MOUSE_DOWN, event -> {
            if (event.button != 0 || state.getAsLong() < 0) return;
            Minecraft.getInstance().pushGuiLayer(new com.moakiee.ae2lt.client.tianshu.VacuumPanel(
                    player.containerMenu, state, action -> {
                        var data = new net.minecraft.nbt.CompoundTag();
                        data.putInt("action", action);
                        root.sendMessage("vacuum", data);
                    }, false));
        });
    }
}
