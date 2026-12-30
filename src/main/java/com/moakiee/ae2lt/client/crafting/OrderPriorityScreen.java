package com.moakiee.ae2lt.client.crafting;

import java.math.BigInteger;

import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.renderer.Rect2i;
import net.minecraft.network.chat.Component;

import appeng.client.gui.Icon;
import appeng.client.gui.NumberEntryType;
import appeng.client.gui.me.crafting.CraftConfirmScreen;
import appeng.client.gui.widgets.IconButton;
import appeng.menu.me.crafting.CraftConfirmMenu;

import com.lowdragmc.lowdraglib2.gui.ui.UIElement;
import com.moakiee.ae2lt.client.ldlib.LdlibAeSubScreen;
import com.moakiee.ae2lt.client.ldlib.LdlibAmountInput;
import com.moakiee.ae2lt.client.ldlib.LdlibScreens;
import com.moakiee.ae2lt.client.ldlib.LdlibToolbarButton;
import com.moakiee.ae2lt.crafting.report.CraftingReportMenuState;

/** LDLib signed priority editor without leaving the current confirmation menu. */
public final class OrderPriorityScreen extends LdlibAeSubScreen<CraftConfirmMenu, CraftConfirmScreen> {
    private LdlibAmountInput priority;

    public OrderPriorityScreen(CraftConfirmScreen parent) {
        super(parent, "/screens/priority.json");
        setTextContent(TEXT_ID_DIALOG_TITLE, Component.translatable("gui.ae2lt.order_priority"));
        setTextContent("priority_insertion_hint", Component.translatable("gui.ae2lt.order_priority.hint"));
        setTextContent("priority_extraction_hint", Component.translatable("gui.ae2lt.order_priority.defaults"));
    }

    @Override
    protected void init() {
        LdlibAmountInput.release(priority);
        super.init();
        var state = (CraftingReportMenuState) getMenu();
        var screen = new Rect2i(0, 0, imageWidth, imageHeight);
        var root = new UIElement().setAllowHitTest(false).setOverflowVisible(true);
        root.layout(l -> l.width(imageWidth).height(imageHeight));
        installBackground(root);

        var previous = priority;
        priority = new LdlibAmountInput(root, style, screen, "priority", "priorityInput",
                NumberEntryType.UNITLESS, Integer.MIN_VALUE,
                () -> BigInteger.valueOf(Integer.MAX_VALUE), false,
                BigInteger.valueOf(state.ae2lt$orderPriority()));
        priority.restoreDraft(previous);
        priority.setOnChange(value -> state.ae2lt$setOrderPriority(value.intValueExact()));

        LdlibScreens.at(root, style, screen, "back",
                LdlibToolbarButton.sideTab(Icon.BACK, this::returnToParent, getParent().getTitle()), 20, 20);
        priority.attach(LdlibScreens.embed(this, root, this::addRenderableWidget), this::setInitialFocus);
    }

    @Override
    public boolean mouseClicked(double x, double y, int button) {
        if (priority != null) priority.prepareMouseClick(x, y);
        return super.mouseClicked(x, y, button);
    }

    @Override
    public boolean mouseScrolled(double x, double y, double scrollX, double scrollY) {
        return (priority != null && priority.mouseScrolled(x, y, scrollX, scrollY))
                || super.mouseScrolled(x, y, scrollX, scrollY);
    }

    @Override
    public boolean keyPressed(int key, int scan, int modifiers) {
        return (priority != null && priority.keyPressed(key, scan, modifiers, this::returnToParent))
                || super.keyPressed(key, scan, modifiers);
    }

    @Override
    public void onClose() {
        returnToParent();
    }

    @Override
    public void removed() {
        try {
            LdlibAmountInput.release(priority);
        } finally {
            super.removed();
        }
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
            return Icon.PRIORITY;
        }
    }
}
