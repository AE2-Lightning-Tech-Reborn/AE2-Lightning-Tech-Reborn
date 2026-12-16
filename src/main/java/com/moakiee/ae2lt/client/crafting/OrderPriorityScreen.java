package com.moakiee.ae2lt.client.crafting;

import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.network.chat.Component;

import appeng.client.gui.AESubScreen;
import appeng.client.gui.Icon;
import appeng.client.gui.NumberEntryType;
import appeng.client.gui.me.crafting.CraftConfirmScreen;
import appeng.client.gui.widgets.IconButton;
import appeng.client.gui.widgets.TabButton;
import appeng.menu.me.crafting.CraftConfirmMenu;

import com.moakiee.ae2lt.crafting.report.CraftingReportMenuState;

/** Uses AE2's signed priority editor without leaving the current confirmation menu. */
public final class OrderPriorityScreen extends AESubScreen<CraftConfirmMenu, CraftConfirmScreen> {
    public OrderPriorityScreen(CraftConfirmScreen parent) {
        super(parent, "/screens/priority.json");
        var state = (CraftingReportMenuState) getMenu();
        setTextContent(TEXT_ID_DIALOG_TITLE, Component.translatable("gui.ae2lt.order_priority"));
        setTextContent("priority_insertion_hint", Component.translatable("gui.ae2lt.order_priority.hint"));
        setTextContent("priority_extraction_hint", Component.translatable("gui.ae2lt.order_priority.defaults"));
        widgets.add("back", new TabButton(Icon.ARROW_LEFT, parent.getTitle(), button -> returnToParent()));
        var priority = widgets.addNumberEntryWidget("priority", NumberEntryType.UNITLESS);
        priority.setTextFieldStyle(style.getWidget("priorityInput"));
        priority.setMinValue(Integer.MIN_VALUE);
        priority.setMaxValue(Integer.MAX_VALUE);
        priority.setLongValue(state.ae2lt$orderPriority());
        priority.setOnChange(() -> priority.getIntValue().ifPresent(state::ae2lt$setOrderPriority));
        priority.setOnConfirm(this::returnToParent);
    }

    @Override
    public void onClose() {
        returnToParent();
    }

    public static final class PriorityButton extends IconButton {
        private int value;

        public PriorityButton(OnPress onPress) {
            super(onPress);
            visible = false;
        }

        public void update(CraftingReportMenuState state) {
            if (state.ae2lt$hasOrderPriority() && (!visible || value != state.ae2lt$orderPriority())) {
                value = state.ae2lt$orderPriority();
                var label = Component.translatable("gui.ae2lt.order_priority.current", value);
                setMessage(label);
                setTooltip(Tooltip.create(label));
            }
            visible = state.ae2lt$hasOrderPriority();
        }

        @Override
        protected Icon getIcon() {
            return Icon.SORT_BY_AMOUNT;
        }
    }
}
