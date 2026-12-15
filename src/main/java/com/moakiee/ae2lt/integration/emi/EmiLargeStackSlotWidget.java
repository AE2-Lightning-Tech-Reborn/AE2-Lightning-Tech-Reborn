package com.moakiee.ae2lt.integration.emi;

import java.util.List;

import org.jetbrains.annotations.Nullable;

import appeng.api.stacks.AEItemKey;
import appeng.api.stacks.AEKey;
import com.moakiee.ae2lt.client.gui.LargeStackCountRenderer;
import dev.emi.emi.api.stack.EmiIngredient;
import dev.emi.emi.api.widget.SlotWidget;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.inventory.tooltip.ClientTooltipComponent;
import net.minecraft.network.chat.Component;

/** EMI counterpart of {@code LargeStackJeiItemRenderer}, supporting items and arbitrary {@link AEKey} amounts. */
final class EmiLargeStackSlotWidget extends SlotWidget {
    private final @Nullable AEKey displayKey;
    private final long displayAmount;

    EmiLargeStackSlotWidget(EmiIngredient stack, int x, int y) {
        this(stack, x, y, null, stack.getAmount());
    }

    EmiLargeStackSlotWidget(EmiIngredient stack, int x, int y, @Nullable AEKey displayKey, long displayAmount) {
        super(stack, x, y);
        this.displayKey = displayKey;
        this.displayAmount = displayAmount;
    }

    @Override
    public void drawStack(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta) {
        var bounds = getBounds();
        int iconX = bounds.x() + (bounds.width() - 16) / 2;
        int iconY = bounds.y() + (bounds.height() - 16) / 2;

        // EMI normally prints the raw long amount for items and omits corner badges for fluids/chemicals.
        // Render only the icon here, then draw our unified compact 0.75-scale AEKey counter.
        getStack().render(
                graphics,
                iconX,
                iconY,
                delta,
                EmiIngredient.RENDER_ICON
                        | EmiIngredient.RENDER_INGREDIENT
                        | EmiIngredient.RENDER_REMAINDER);
        var font = Minecraft.getInstance().font;
        if (displayKey != null) {
            LargeStackCountRenderer.renderAmountAt(graphics, font, iconX, iconY, displayKey, displayAmount);
        } else {
            LargeStackCountRenderer.renderCountAt(graphics, font, iconX, iconY, getStack().getAmount());
        }
    }

    @Override
    protected void addSlotTooltip(List<ClientTooltipComponent> tooltip) {
        if (displayKey == null || displayKey instanceof AEItemKey) {
            long count = displayKey != null ? displayAmount : getStack().getAmount();
            if (count > 1) {
                var line = Component.translatable("ae2lt.gui.slot_count", String.format("%,d", count))
                        .withStyle(ChatFormatting.GRAY);
                tooltip.add(ClientTooltipComponent.create(line.getVisualOrderText()));
            }
        }
        super.addSlotTooltip(tooltip);
    }
}
