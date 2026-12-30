/*
 * Derived from Applied Energistics 2's SetProcessingPatternAmountScreen.
 * Copyright (c) 2013-2014 AlgorithmX2 and Applied Energistics 2 contributors.
 * SPDX-License-Identifier: LGPL-3.0-or-later
 */

package com.moakiee.ae2lt.client.tianshu;

import appeng.api.stacks.GenericStack;
import appeng.client.gui.Icon;
import appeng.client.gui.NumberEntryType;
import appeng.client.gui.me.common.ClientDisplaySlot;
import appeng.core.localization.GuiText;
import appeng.menu.SlotSemantics;
import com.lowdragmc.lowdraglib2.gui.ui.UIElement;
import com.lowdragmc.lowdraglib2.gui.ui.elements.Button;
import com.moakiee.ae2lt.client.ldlib.LdlibAeSubScreen;
import com.moakiee.ae2lt.client.ldlib.LdlibAmountInput;
import com.moakiee.ae2lt.client.ldlib.LdlibForm;
import com.moakiee.ae2lt.client.ldlib.LdlibScreens;
import com.moakiee.ae2lt.client.ldlib.LdlibToolbarButton;
import com.moakiee.ae2lt.menu.TianshuPatternEncodingTermMenu;
import guideme.PageAnchor;
import java.math.BigInteger;
import java.util.function.Consumer;
import net.minecraft.client.renderer.Rect2i;

final class TianshuSetProcessingPatternAmountScreen<M extends TianshuPatternEncodingTermMenu>
        extends LdlibAeSubScreen<M, TianshuPatternEncodingTermScreen<M>> {
    private final GenericStack currentStack;
    private final Consumer<GenericStack> setter;
    private LdlibAmountInput amount;

    TianshuSetProcessingPatternAmountScreen(TianshuPatternEncodingTermScreen<M> parentScreen,
            GenericStack currentStack, Consumer<GenericStack> setter) {
        super(parentScreen, "/screens/set_processing_pattern_amount.json");
        this.currentStack = currentStack;
        this.setter = setter;
        addClientSideSlot(new ClientDisplaySlot(currentStack), SlotSemantics.MACHINE_OUTPUT);
    }

    @Override
    protected PageAnchor getHelpTopic() {
        return getParent().getHelpTopic();
    }

    @Override
    protected void init() {
        LdlibAmountInput.release(amount);
        super.init();
        setSlotsHidden(SlotSemantics.TOOLBOX, true);
        var screen = new Rect2i(0, 0, imageWidth, imageHeight);
        var root = new UIElement().setAllowHitTest(false).setOverflowVisible(true);
        root.layout(l -> l.width(imageWidth).height(imageHeight));
        installBackground(root);
        var maximum = BigInteger.valueOf(999999L * currentStack.what().getAmountPerUnit());
        var previous = amount;
        amount = new LdlibAmountInput(root, style, screen, "amountToStock", "amountToStockInput",
                NumberEntryType.of(currentStack.what()), 0, () -> maximum, false, BigInteger.valueOf(currentStack.amount()));
        amount.restoreDraft(previous);

        var save = new Button();
        LdlibForm.styleButton(save, GuiText.Set::text, this::confirm);
        LdlibScreens.at(root, style, screen, "save", save, 0, 0).setId("amountConfirm");
        LdlibScreens.at(root, style, screen, "back", LdlibToolbarButton.sideTab(Icon.BACK, this::returnToParent,
                menu.getHost().getMainMenuIcon().getHoverName()), 20, 20);
        amount.attach(LdlibScreens.embed(this, root, this::addRenderableWidget), this::setInitialFocus);
    }

    private void confirm() {
        var value = amount.amount();
        if (value == null) return;
        setter.accept(value.signum() == 0 ? null : new GenericStack(currentStack.what(), value.longValueExact()));
        returnToParent();
    }

    @Override
    public boolean mouseClicked(double x, double y, int button) {
        amount.prepareMouseClick(x, y);
        return super.mouseClicked(x, y, button);
    }

    @Override
    public boolean mouseScrolled(double x, double y, double scrollX, double scrollY) {
        return amount.mouseScrolled(x, y, scrollX, scrollY) || super.mouseScrolled(x, y, scrollX, scrollY);
    }

    @Override
    public boolean keyPressed(int key, int scan, int modifiers) {
        return amount.keyPressed(key, scan, modifiers, this::confirm) || super.keyPressed(key, scan, modifiers);
    }

    @Override
    public void removed() {
        try {
            LdlibAmountInput.release(amount);
        } finally {
            super.removed();
        }
    }
}
